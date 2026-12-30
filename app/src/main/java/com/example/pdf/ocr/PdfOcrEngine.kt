package com.example.pdf.ocr

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import com.example.pdf.text.IndexedTextSpan
import com.example.pdf.text.NormalizedTextRect
import com.example.pdf.text.PageTextLayout
import com.example.pdf.text.PdfTextSpan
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

data class OcrPageOutput(
    val text: String,
    val layout: PageTextLayout
)

data class OcrBatchResult(
    val pages: Map<Int, String>,
    val layouts: Map<Int, PageTextLayout>,
    val errorMessage: String? = null,
    val usedLatinFallback: Boolean = false
)

/**
 * Lightweight on-device OCR pipeline powered by unbundled Google Play Services ML Kit
 * (Devanagari + Latin). Captures exact word/line bounding boxes into [PageTextLayout] so
 * every search hit on a scanned PDF highlights directly on the page.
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
    ): String {
        val (text, _) = recognizeBitmapStructured(bitmap, languageMode)
        return text
    }

    suspend fun recognizeBitmapStructured(
        bitmap: Bitmap,
        languageMode: OcrLanguageMode = OcrLanguageMode.HINDI_AND_ENGLISH
    ): Pair<String, Text?> {
        val (text, mlResult, _) = recognizeBitmapWithResult(bitmap, languageMode)
        return text to mlResult
    }

    private suspend fun recognizeBitmapWithResult(
        bitmap: Bitmap,
        languageMode: OcrLanguageMode
    ): Triple<String, Text?, Boolean> = withContext(Dispatchers.Default) {
        val image = InputImage.fromBitmap(bitmap, 0)
        when (languageMode) {
            OcrLanguageMode.ENGLISH_ONLY -> {
                val res = latinRecognizer.process(image).awaitTask()
                Triple(res.text.trim(), res, false)
            }
            OcrLanguageMode.HINDI_AND_ENGLISH -> {
                var devError: Throwable? = null
                val devRes = try {
                    devanagariRecognizer.process(image).awaitTask()
                } catch (t: Throwable) {
                    devError = t
                    null
                }
                if (devRes != null && devRes.text.isNotBlank()) {
                    Triple(devRes.text.trim(), devRes, false)
                } else {
                    val latRes = try {
                        latinRecognizer.process(image).awaitTask()
                    } catch (t: Throwable) {
                        if (devError != null) throw devError else throw t
                    }
                    Triple(latRes.text.trim(), latRes, devRes == null)
                }
            }
        }
    }

    /**
     * Builds a normalized [PageTextLayout] from an ML Kit [Text] result so search
     * matches highlight the exact word boxes on scanned PDF pages.
     */
    internal fun buildPageLayoutFromMlKit(
        pageIndex: Int,
        result: Text,
        bitmapWidth: Int,
        bitmapHeight: Int
    ): PageTextLayout {
        val safeW = bitmapWidth.toFloat().coerceAtLeast(1f)
        val safeH = bitmapHeight.toFloat().coerceAtLeast(1f)
        val sb = StringBuilder()
        val spans = mutableListOf<IndexedTextSpan>()

        val orderedBlocks = result.textBlocks.sortedWith(
            compareBy<Text.TextBlock> { it.boundingBox?.top ?: 0 }
                .thenBy { it.boundingBox?.left ?: 0 }
        )

        for (block in orderedBlocks) {
            val orderedLines = block.lines.sortedWith(
                compareBy<Text.Line> { it.boundingBox?.top ?: 0 }
                    .thenBy { it.boundingBox?.left ?: 0 }
            )
            for (line in orderedLines) {
                val elements = line.elements
                if (elements.isNotEmpty()) {
                    for ((elIdx, element) in elements.withIndex()) {
                        val word = com.example.pdf.text.DocumentSearchUtils.normalizeUnicode(element.text.trim())
                        val box = element.boundingBox ?: continue
                        if (word.isEmpty()) continue
                        if (sb.isNotEmpty() && elIdx > 0) sb.append(' ')
                        val startChar = sb.length
                        sb.append(word)
                        val endChar = sb.length
                        val rect = NormalizedTextRect(
                            left = (box.left / safeW).coerceIn(0f, 1f),
                            top = (box.top / safeH).coerceIn(0f, 1f),
                            right = (box.right / safeW).coerceIn(0f, 1f),
                            bottom = (box.bottom / safeH).coerceIn(0f, 1f)
                        )
                        if (rect.isValid()) {
                            spans.add(IndexedTextSpan(startChar, endChar, PdfTextSpan(word, rect)))
                        }
                    }
                    if (sb.isNotEmpty()) sb.append('\n')
                } else {
                    val lineText = com.example.pdf.text.DocumentSearchUtils.normalizeUnicode(line.text.trim())
                    val box = line.boundingBox ?: continue
                    if (lineText.isEmpty()) continue
                    val startChar = sb.length
                    sb.append(lineText)
                    val endChar = sb.length
                    val rect = NormalizedTextRect(
                        left = (box.left / safeW).coerceIn(0f, 1f),
                        top = (box.top / safeH).coerceIn(0f, 1f),
                        right = (box.right / safeW).coerceIn(0f, 1f),
                        bottom = (box.bottom / safeH).coerceIn(0f, 1f)
                    )
                    if (rect.isValid()) {
                        spans.add(IndexedTextSpan(startChar, endChar, PdfTextSpan(lineText, rect)))
                    }
                    sb.append('\n')
                }
            }
        }

        return PageTextLayout(
            pageIndex = pageIndex,
            indexedText = sb.toString(),
            spans = spans
        )
    }

    suspend fun recognizePdfPages(
        file: File,
        pageIndices: List<Int>,
        languageMode: OcrLanguageMode = OcrLanguageMode.HINDI_AND_ENGLISH,
        onProgress: ((OcrProgress) -> Unit)? = null
    ): Map<Int, String> = recognizePdfPagesWithLayouts(
        context = null,
        file = file,
        uriString = null,
        pageIndices = pageIndices,
        languageMode = languageMode,
        onProgress = onProgress
    ).pages

    suspend fun recognizePdfPagesWithLayouts(
        context: Context?,
        file: File?,
        uriString: String?,
        pageIndices: List<Int>,
        languageMode: OcrLanguageMode = OcrLanguageMode.HINDI_AND_ENGLISH,
        onProgress: ((OcrProgress) -> Unit)? = null
    ): OcrBatchResult = withContext(Dispatchers.IO) {
        if (pageIndices.isEmpty()) {
            return@withContext OcrBatchResult(emptyMap(), emptyMap())
        }

        var pfd: ParcelFileDescriptor? = null
        var renderer: PdfRenderer? = null
        val textResults = LinkedHashMap<Int, String>()
        val layoutResults = LinkedHashMap<Int, PageTextLayout>()
        var usedLatinFallback = false
        var lastError: String? = null

        try {
            pfd = openReadablePfd(context, file, uriString)
                ?: return@withContext OcrBatchResult(
                    pages = emptyMap(),
                    layouts = emptyMap(),
                    errorMessage = "Could not open this PDF for OCR. Try re-opening it from Documents."
                )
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
                var targetW = 0
                var targetH = 0
                try {
                    val scale = (MAX_OCR_DIMENSION_PX.toFloat() / maxOf(page.width, page.height).coerceAtLeast(1))
                        .coerceIn(1.2f, 2.8f)
                    targetW = (page.width * scale).toInt().coerceAtLeast(64)
                    targetH = (page.height * scale).toInt().coerceAtLeast(64)
                    bitmap = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
                    bitmap.eraseColor(Color.WHITE)
                    page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_PRINT)
                } finally {
                    try { page.close() } catch (_: Exception) {}
                }

                if (bitmap != null) {
                    try {
                        val (recognized, mlKitResult, fellBack) = recognizeBitmapWithResult(bitmap, languageMode)
                        if (fellBack) usedLatinFallback = true
                        if (recognized.isNotBlank()) {
                            textResults[pageIndex] = recognized
                            if (mlKitResult != null) {
                                layoutResults[pageIndex] = buildPageLayoutFromMlKit(
                                    pageIndex = pageIndex,
                                    result = mlKitResult,
                                    bitmapWidth = targetW,
                                    bitmapHeight = targetH
                                )
                            }
                        }
                    } catch (e: Throwable) {
                        val rawMsg = e.localizedMessage.orEmpty()
                        lastError = if (rawMsg.contains("optional module", ignoreCase = true) ||
                            rawMsg.contains("download", ignoreCase = true) ||
                            rawMsg.contains("unavailable", ignoreCase = true)
                        ) {
                            "Hindi OCR model is downloading via Google Play Services. Keep internet on briefly and tap Run OCR again."
                        } else {
                            rawMsg.ifBlank { "OCR recognition failed on page ${pageIndex + 1}." }
                        }
                    } finally {
                        if (!bitmap.isRecycled) {
                            bitmap.recycle()
                        }
                    }
                }
            }

            OcrBatchResult(
                pages = textResults,
                layouts = layoutResults,
                errorMessage = if (textResults.isEmpty()) lastError else null,
                usedLatinFallback = usedLatinFallback
            )
        } catch (e: Throwable) {
            OcrBatchResult(
                pages = textResults,
                layouts = layoutResults,
                errorMessage = e.localizedMessage ?: "OCR failed to read PDF.",
                usedLatinFallback = usedLatinFallback
            )
        } finally {
            try { renderer?.close() } catch (_: Exception) {}
            try { pfd?.close() } catch (_: Exception) {}
        }
    }

    private fun openReadablePfd(
        context: Context?,
        file: File?,
        uriString: String?
    ): ParcelFileDescriptor? {
        if (file != null && file.exists() && file.canRead() && file.length() > 0L) {
            runCatching {
                return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
            }
        }
        if (context != null && !uriString.isNullOrBlank()) {
            runCatching {
                val uri = Uri.parse(uriString)
                context.contentResolver.openFileDescriptor(uri, "r")?.let { return it }
            }
        }
        return null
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
