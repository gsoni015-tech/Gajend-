package com.example.pdf.ocr

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import com.google.android.gms.tasks.Task
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.devanagari.DevanagariTextRecognizerOptions
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

enum class OcrLanguageMode {
    HINDI_AND_ENGLISH,
    ENGLISH_ONLY
}

data class OcrProgress(
    val currentPage: Int,
    val totalPages: Int,
    val currentPhase: String
)

/**
 * Lightweight on-device OCR pipeline powered by unbundled Google Play Services ML Kit
 * (Devanagari + Latin). Runs 100% locally with zero cloud uploads and tiny APK footprint.
 */
object PdfOcrEngine {

    private const val MAX_OCR_DIMENSION_PX = 1800

    private val latinRecognizer by lazy {
        TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    }

    private val devanagariRecognizer by lazy {
        TextRecognition.getClient(DevanagariTextRecognizerOptions.Builder().build())
    }

    suspend fun recognizeBitmap(
        bitmap: Bitmap,
        languageMode: OcrLanguageMode = OcrLanguageMode.HINDI_AND_ENGLISH
    ): String = withContext(Dispatchers.Default) {
        val image = InputImage.fromBitmap(bitmap, 0)
        when (languageMode) {
            OcrLanguageMode.ENGLISH_ONLY -> {
                latinRecognizer.process(image).awaitTask().text.trim()
            }
            OcrLanguageMode.HINDI_AND_ENGLISH -> {
                // Devanagari recognizer natively reads both Hindi script and embedded Latin words/numbers
                val devText = runCatching {
                    devanagariRecognizer.process(image).awaitTask().text.trim()
                }.getOrDefault("")
                if (devText.isNotBlank()) {
                    devText
                } else {
                    runCatching {
                        latinRecognizer.process(image).awaitTask().text.trim()
                    }.getOrDefault("")
                }
            }
        }
    }

    suspend fun recognizePdfPages(
        file: File,
        pageIndices: List<Int>,
        languageMode: OcrLanguageMode = OcrLanguageMode.HINDI_AND_ENGLISH,
        onProgress: ((OcrProgress) -> Unit)? = null
    ): Map<Int, String> = withContext(Dispatchers.IO) {
        if (!file.exists() || !file.canRead() || pageIndices.isEmpty()) return@withContext emptyMap()

        var pfd: ParcelFileDescriptor? = null
        var renderer: PdfRenderer? = null
        val results = LinkedHashMap<Int, String>()

        try {
            pfd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
            renderer = PdfRenderer(pfd)
            val totalDocPages = renderer.pageCount
            val validIndices = pageIndices.filter { it in 0 until totalDocPages }.distinct().sorted()

            validIndices.forEachIndexed { stepIdx, pageIndex ->
                coroutineContext.ensureActive()
                onProgress?.invoke(
                    OcrProgress(
                        currentPage = stepIdx + 1,
                        totalPages = validIndices.size,
                        currentPhase = "Reading page ${pageIndex + 1} (OCR)…"
                    )
                )

                val page = renderer.openPage(pageIndex)
                var bitmap: Bitmap? = null
                try {
                    val scale = (MAX_OCR_DIMENSION_PX.toFloat() / maxOf(page.width, page.height).coerceAtLeast(1))
                        .coerceIn(1.2f, 2.8f)
                    val targetW = (page.width * scale).toInt().coerceAtLeast(64)
                    val targetH = (page.height * scale).toInt().coerceAtLeast(64)
                    bitmap = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
                    bitmap.eraseColor(Color.WHITE)
                    page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_PRINT)
                } finally {
                    try { page.close() } catch (_: Exception) {}
                }

                if (bitmap != null) {
                    try {
                        val recognized = recognizeBitmap(bitmap, languageMode)
                        if (recognized.isNotBlank()) {
                            results[pageIndex] = recognized
                        }
                    } finally {
                        if (!bitmap.isRecycled) {
                            bitmap.recycle()
                        }
                    }
                }
            }
            results
        } finally {
            try { renderer?.close() } catch (_: Exception) {}
            try { pfd?.close() } catch (_: Exception) {}
        }
    }

    suspend fun recognizeImageUri(
        context: Context,
        uri: Uri,
        languageMode: OcrLanguageMode = OcrLanguageMode.HINDI_AND_ENGLISH
    ): String = withContext(Dispatchers.IO) {
        val decoded = context.contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream)
        } ?: return@withContext ""
        try {
            recognizeBitmap(decoded, languageMode)
        } finally {
            if (!decoded.isRecycled) decoded.recycle()
        }
    }

    private suspend fun <T> Task<T>.awaitTask(): T = suspendCancellableCoroutine { cont ->
        addOnSuccessListener { result ->
            if (cont.isActive) cont.resume(result)
        }
        addOnFailureListener { error ->
            if (cont.isActive) cont.resumeWithException(error)
        }
        addOnCanceledListener {
            if (cont.isActive) cont.cancel()
        }
    }
}
