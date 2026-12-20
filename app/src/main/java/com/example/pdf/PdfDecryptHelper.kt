package com.example.pdf

import android.content.Context
import android.net.Uri
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

sealed interface PdfDecryptResult {
    data class Success(val decryptedFile: File) : PdfDecryptResult
    data object InvalidPassword : PdfDecryptResult
    data class Error(val message: String) : PdfDecryptResult
}

/**
 * Memory-safe helper that unlocks password-protected PDFs (e.g., Aadhaar cards, bank statements)
 * into a temporary cache file using PdfBox-Android so [android.graphics.pdf.PdfRenderer] and text
 * extraction can open them on all Android versions (API 24+).
 *
 * Uses [MemoryUsageSetting.setupTempFileOnly] to keep scratch memory off the Java heap and avoid
 * OutOfMemoryError on lower-RAM devices.
 */
object PdfDecryptHelper {
    private const val TEMP_FILE_PREFIX = "decrypted_view_"
    private const val TEMP_FILE_SUFFIX = ".pdf"
    private const val STALE_TEMP_MAX_AGE_MS = 30L * 60L * 1000L

    @Volatile
    private var isInitialized = false

    private val initLock = Any()

    private fun ensureInitialized(context: Context) {
        if (isInitialized) return
        synchronized(initLock) {
            if (!isInitialized) {
                PDFBoxResourceLoader.init(context.applicationContext)
                isInitialized = true
            }
        }
    }

    /**
     * Decrypts a PDF using [password] into a temporary file under `context.cacheDir`.
     * Callers own the returned [PdfDecryptResult.Success.decryptedFile] and must delete it via
     * [deleteTempFileSafely] when the viewer closes or reloads.
     */
    suspend fun decryptToTempFile(
        context: Context,
        sourceFile: File,
        uriString: String?,
        password: String
    ): PdfDecryptResult = withContext(Dispatchers.IO) {
        val appContext = context.applicationContext
        cleanupStaleTempFiles(appContext)

        val outputFile = File(
            appContext.cacheDir,
            "$TEMP_FILE_PREFIX${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(8)}$TEMP_FILE_SUFFIX"
        )

        var document: PDDocument? = null
        try {
            ensureInitialized(appContext)
            val memSetting = MemoryUsageSetting.setupTempFileOnly().setTempDir(appContext.cacheDir)

            document = when {
                sourceFile.exists() && sourceFile.canRead() -> {
                    PDDocument.load(sourceFile, password, memSetting)
                }
                !uriString.isNullOrBlank() -> {
                    val uri = Uri.parse(uriString)
                    val input = appContext.contentResolver.openInputStream(uri)
                        ?: return@withContext PdfDecryptResult.Error(
                            "This file could not be read. It may have been moved or restricted."
                        )
                    input.use { stream ->
                        PDDocument.load(stream, password, memSetting)
                    }
                }
                else -> {
                    val uri = Uri.fromFile(sourceFile)
                    val input = appContext.contentResolver.openInputStream(uri)
                        ?: return@withContext PdfDecryptResult.Error(
                            "This file could not be read. It may have been moved or deleted."
                        )
                    input.use { stream ->
                        PDDocument.load(stream, password, memSetting)
                    }
                }
            }

            if (document.isEncrypted) {
                document.isAllSecurityToBeRemoved = true
            }

            if (document.numberOfPages <= 0) {
                deleteTempFileSafely(outputFile)
                return@withContext PdfDecryptResult.Error("This PDF contains no readable pages.")
            }

            document.save(outputFile)

            if (outputFile.exists() && outputFile.length() > 0L) {
                PdfDecryptResult.Success(outputFile)
            } else {
                deleteTempFileSafely(outputFile)
                PdfDecryptResult.Error("Unable to create a readable copy of this PDF.")
            }
        } catch (t: Throwable) {
            deleteTempFileSafely(outputFile)
            classifyDecryptError(t)
        } finally {
            try {
                document?.close()
            } catch (_: Throwable) {
            }
        }
    }

    internal fun classifyDecryptError(error: Throwable): PdfDecryptResult {
        if (containsInvalidPasswordCause(error)) {
            return PdfDecryptResult.InvalidPassword
        }
        if (containsOutOfMemoryCause(error)) {
            return PdfDecryptResult.Error(
                "Not enough memory to unlock this PDF right now. Close background apps and try again, or open it in an external PDF app."
            )
        }
        val msg = error.message.orEmpty()
        return if (looksLikePasswordFailureMessage(msg)) {
            PdfDecryptResult.InvalidPassword
        } else {
            PdfDecryptResult.Error(
                msg.ifBlank { "Unable to unlock this PDF. It may be corrupted or use an unsupported encryption method." }
            )
        }
    }

    internal fun looksLikePasswordFailureMessage(message: String): Boolean {
        if (message.isBlank()) return false
        return message.contains("password", ignoreCase = true) ||
            message.contains("cannot decrypt", ignoreCase = true) ||
            message.contains("incorrect user", ignoreCase = true) ||
            message.contains("wrong key", ignoreCase = true) ||
            message.contains("bad padding", ignoreCase = true)
    }

    private fun containsInvalidPasswordCause(error: Throwable): Boolean {
        var current: Throwable? = error
        var depth = 0
        while (current != null && depth < 8) {
            if (current is InvalidPasswordException) return true
            current = current.cause
            depth++
        }
        return false
    }

    private fun containsOutOfMemoryCause(error: Throwable): Boolean {
        var current: Throwable? = error
        var depth = 0
        while (current != null && depth < 8) {
            if (current is OutOfMemoryError) return true
            current = current.cause
            depth++
        }
        return false
    }

    fun deleteTempFileSafely(file: File?) {
        if (file == null) return
        try {
            if (file.name.startsWith(TEMP_FILE_PREFIX) && file.exists()) {
                file.delete()
            }
        } catch (_: Throwable) {
        }
    }

    fun cleanupStaleTempFiles(context: Context, maxAgeMs: Long = STALE_TEMP_MAX_AGE_MS) {
        try {
            val now = System.currentTimeMillis()
            val cacheDir = context.applicationContext.cacheDir ?: return
            cacheDir.listFiles { f ->
                f.isFile &&
                    f.name.startsWith(TEMP_FILE_PREFIX) &&
                    f.name.endsWith(TEMP_FILE_SUFFIX) &&
                    (now - f.lastModified()) > maxAgeMs
            }?.forEach { stale ->
                try {
                    stale.delete()
                } catch (_: Throwable) {
                }
            }
        } catch (_: Throwable) {
        }
    }
}
