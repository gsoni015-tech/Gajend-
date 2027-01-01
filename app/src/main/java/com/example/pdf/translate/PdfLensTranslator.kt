package com.example.pdf.translate

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import com.example.pdf.ocr.OcrLanguageMode
import com.example.pdf.ocr.PdfOcrEngine
import com.example.pdf.text.NormalizedTextRect
import com.example.pdf.text.PageTextLayout
import com.example.util.KrutiDevConverter
import com.google.android.gms.tasks.Task
import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.nl.languageid.LanguageIdentification
import com.google.mlkit.nl.languageid.LanguageIdentificationOptions
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.Translator
import com.google.mlkit.nl.translate.TranslatorOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Metadata for one language supported by on-device Google ML Kit Translation.
 */
data class TranslateLanguageInfo(
    val tag: String,
    val englishName: String,
    val nativeName: String,
    val isRtl: Boolean = false
) {
    val label: String
        get() = if (nativeName.equals(englishName, ignoreCase = true) || tag == AUTO_TAG) {
            englishName
        } else {
            "$nativeName ($englishName)"
        }

    companion object {
        const val AUTO_TAG = "auto"
    }
}

/**
 * A single zoom-locked translated text line/segment placed precisely over its original box.
 */
data class TranslatedOverlayBlock(
    val rect: NormalizedTextRect,
    val originalText: String,
    val translatedText: String,
    val isRtl: Boolean = false,
    val backgroundColorArgb: Int = Color.WHITE,
    val textColorArgb: Int = 0xFF111827.toInt()
)

/**
 * Complete translation overlay payload for one rendered PDF page.
 */
data class TranslatedPageOverlay(
    val pageIndex: Int,
    val sourceLangTag: String,
    val targetLangTag: String,
    val blocks: List<TranslatedOverlayBlock>,
    val usedOcr: Boolean = false
)

/**
 * Extracted line segment before translation, keeping exact normalized page geometry.
 */
internal data class SourceLineSegment(
    val rect: NormalizedTextRect,
    val text: String
)

/**
 * Live status for the floating Google Lens–style Translate toolbar.
 */
sealed class TranslationUiStatus {
    data object Idle : TranslationUiStatus()
    data class DownloadingModel(val languagePairLabel: String) : TranslationUiStatus()
    data class RecognizingPage(val pageNumber: Int) : TranslationUiStatus()
    data class TranslatingPage(val pageNumber: Int) : TranslationUiStatus()
    data class Ready(
        val pageNumber: Int,
        val sourceLangTag: String,
        val targetLangTag: String,
        val blockCount: Int,
        val usedOcr: Boolean
    ) : TranslationUiStatus()
    data class Error(val message: String) : TranslationUiStatus()
}

/**
 * On-device Google Lens–style document translator powered by Google ML Kit Translation +
 * Language Identification + existing PDF text bounds / ML Kit OCR.
 *
 * Every translated block retains normalized [0..1] page coordinates so Compose renders it
 * inside the exact same transform container as the PDF bitmap — zero drift at any zoom level.
 */
object PdfLensTranslator {

    private const val MAX_RENDER_DIM_PX = 1600
    private const val MAX_CACHED_PAGES = 48
    private const val MAX_CACHED_TRANSLATORS = 4
    private const val MAX_CACHED_STRINGS = 1600

    val AUTO_LANGUAGE = TranslateLanguageInfo(
        tag = TranslateLanguageInfo.AUTO_TAG,
        englishName = "Auto Detect",
        nativeName = "Auto Detect"
    )

    val SUPPORTED_LANGUAGES: List<TranslateLanguageInfo> = listOf(
        TranslateLanguageInfo(TranslateLanguage.HINDI, "Hindi", "हिन्दी"),
        TranslateLanguageInfo(TranslateLanguage.ENGLISH, "English", "English"),
        TranslateLanguageInfo(TranslateLanguage.MARATHI, "Marathi", "मराठी"),
        TranslateLanguageInfo(TranslateLanguage.GUJARATI, "Gujarati", "ગુજરાતી"),
        TranslateLanguageInfo(TranslateLanguage.BENGALI, "Bengali", "বাংলা"),
        TranslateLanguageInfo(TranslateLanguage.TAMIL, "Tamil", "தமிழ்"),
        TranslateLanguageInfo(TranslateLanguage.TELUGU, "Telugu", "తెలుగు"),
        TranslateLanguageInfo(TranslateLanguage.KANNADA, "Kannada", "ಕನ್ನಡ"),
        TranslateLanguageInfo(TranslateLanguage.URDU, "Urdu", "اردو", isRtl = true),
        TranslateLanguageInfo(TranslateLanguage.SPANISH, "Spanish", "Español"),
        TranslateLanguageInfo(TranslateLanguage.FRENCH, "French", "Français"),
        TranslateLanguageInfo(TranslateLanguage.GERMAN, "German", "Deutsch"),
        TranslateLanguageInfo(TranslateLanguage.ARABIC, "Arabic", "العربية", isRtl = true),
        TranslateLanguageInfo(TranslateLanguage.RUSSIAN, "Russian", "Русский"),
        TranslateLanguageInfo(TranslateLanguage.CHINESE, "Chinese", "中文"),
        TranslateLanguageInfo(TranslateLanguage.JAPANESE, "Japanese", "日本語"),
        TranslateLanguageInfo(TranslateLanguage.KOREAN, "Korean", "한국어"),
        TranslateLanguageInfo(TranslateLanguage.PORTUGUESE, "Portuguese", "Português"),
        TranslateLanguageInfo(TranslateLanguage.ITALIAN, "Italian", "Italiano"),
        TranslateLanguageInfo(TranslateLanguage.DUTCH, "Dutch", "Nederlands"),
        TranslateLanguageInfo(TranslateLanguage.TURKISH, "Turkish", "Türkçe"),
        TranslateLanguageInfo(TranslateLanguage.INDONESIAN, "Indonesian", "Bahasa Indonesia"),
        TranslateLanguageInfo(TranslateLanguage.VIETNAMESE, "Vietnamese", "Tiếng Việt"),
        TranslateLanguageInfo(TranslateLanguage.THAI, "Thai", "ไทย"),
        TranslateLanguageInfo(TranslateLanguage.POLISH, "Polish", "Polski"),
        TranslateLanguageInfo(TranslateLanguage.UKRAINIAN, "Ukrainian", "Українська"),
        TranslateLanguageInfo(TranslateLanguage.GREEK, "Greek", "Ελληνικά"),
        TranslateLanguageInfo(TranslateLanguage.PERSIAN, "Persian", "فارسی", isRtl = true),
        TranslateLanguageInfo(TranslateLanguage.HEBREW, "Hebrew", "עברית", isRtl = true),
        TranslateLanguageInfo(TranslateLanguage.SWAHILI, "Swahili", "Kiswahili")
    )

    private val SUPPORTED_BY_TAG: Map<String, TranslateLanguageInfo> =
        SUPPORTED_LANGUAGES.associateBy { it.tag }

    private val languageIdentifier by lazy {
        LanguageIdentification.getClient(
            LanguageIdentificationOptions.Builder()
                .setConfidenceThreshold(0.35f)
                .build()
        )
    }

    private val translatorCache = object : LinkedHashMap<String, Translator>(6, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Translator>?): Boolean {
            if (size > MAX_CACHED_TRANSLATORS) {
                runCatching { eldest?.value?.close() }
                return true
            }
            return false
        }
    }

    private val pageOverlayCache =
        object : LinkedHashMap<String, TranslatedPageOverlay>(16, 0.75f, true) {
            override fun removeEldestEntry(
                eldest: MutableMap.MutableEntry<String, TranslatedPageOverlay>?
            ): Boolean = size > MAX_CACHED_PAGES
        }

    private val stringCache = object : LinkedHashMap<String, String>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, String>?): Boolean {
            return size > MAX_CACHED_STRINGS
        }
    }

    fun resolveLanguage(tag: String): TranslateLanguageInfo? {
        if (tag == TranslateLanguageInfo.AUTO_TAG) return AUTO_LANGUAGE
        return SUPPORTED_BY_TAG[tag]
    }

    fun displayNameFor(tag: String): String {
        return resolveLanguage(tag)?.englishName ?: tag.uppercase()
    }

    fun isRtlLanguage(tag: String): Boolean {
        return SUPPORTED_BY_TAG[tag]?.isRtl == true
    }

    fun clearCaches() {
        synchronized(pageOverlayCache) { pageOverlayCache.clear() }
        synchronized(stringCache) { stringCache.clear() }
        synchronized(translatorCache) {
            translatorCache.values.forEach { runCatching { it.close() } }
            translatorCache.clear()
        }
    }

    fun getCachedPageOverlay(
        docCacheKey: String,
        pageIndex: Int,
        sourceLangTag: String,
        targetLangTag: String
    ): TranslatedPageOverlay? {
        val key = buildPageCacheKey(docCacheKey, pageIndex, sourceLangTag, targetLangTag)
        return synchronized(pageOverlayCache) { pageOverlayCache[key] }
    }

    private fun buildPageCacheKey(
        docCacheKey: String,
        pageIndex: Int,
        sourceLangTag: String,
        targetLangTag: String
    ): String = "$docCacheKey|$pageIndex|$sourceLangTag|$targetLangTag"

    /**
     * Pure-Kotlin check: skips pure numbers, dates, currency symbols, and punctuation so
     * numeric tables and page numbers remain untouched in their original crisp typography.
     */
    internal fun shouldTranslateText(text: String): Boolean {
        val trimmed = text.trim()
        if (trimmed.length < 2) return false
        var hasLetter = false
        for (ch in trimmed) {
            if (ch.isLetter()) {
                hasLetter = true
                break
            }
        }
        return hasLetter
    }

    /**
     * Groups raw word/run spans from [PageTextLayout] into tight visual line segments.
     * Splits across wide horizontal gaps so multi-column PDFs and table cells remain
     * independent overlay boxes that never overwrite adjacent columns.
     */
    internal fun groupSpansIntoLineSegments(layout: PageTextLayout): List<SourceLineSegment> {
        val validEntries = layout.spans
            .map { it.span }
            .filter { it.text.isNotBlank() && it.rect.isValid() }
        if (validEntries.isEmpty()) return emptyList()

        // Sort top-to-bottom into baseline rows, then left-to-right within each row.
        val sortedByY = validEntries.sortedBy { it.rect.centerY }
        val rows = mutableListOf<MutableList<com.example.pdf.text.PdfTextSpan>>()

        for (span in sortedByY) {
            val matchingRow = rows.lastOrNull()?.let { lastRow ->
                val rowCenterY = lastRow.map { it.rect.centerY }.average().toFloat()
                val rowAvgH = lastRow.map { it.rect.height }.average().toFloat().coerceAtLeast(0.005f)
                val tolerance = max(min(rowAvgH, span.rect.height) * 0.65f, 0.004f)
                if (abs(span.rect.centerY - rowCenterY) <= tolerance) lastRow else null
            }
            if (matchingRow != null) {
                matchingRow.add(span)
            } else {
                rows.add(mutableListOf(span))
            }
        }

        val segments = mutableListOf<SourceLineSegment>()
        for (row in rows) {
            row.sortBy { it.rect.left }
            var currentText = StringBuilder()
            var currentRect: NormalizedTextRect? = null
            var lastHeight = 0.01f

            fun flush() {
                val rect = currentRect ?: return
                val raw = currentText.toString().replace(Regex("\\s+"), " ").trim()
                if (raw.isNotEmpty() && rect.isValid()) {
                    val decoded = if (KrutiDevConverter.isLikelyKrutiDev(raw)) {
                        KrutiDevConverter.krutiDevToUnicode(raw)
                    } else {
                        raw
                    }
                    if (shouldTranslateText(decoded)) {
                        segments.add(SourceLineSegment(rect = rect, text = decoded))
                    }
                }
                currentText = StringBuilder()
                currentRect = null
            }

            for (span in row) {
                val prev = currentRect
                val piece = span.text.trim()
                if (piece.isEmpty()) continue
                if (prev == null) {
                    currentText.append(piece)
                    currentRect = span.rect
                    lastHeight = span.rect.height.coerceAtLeast(0.005f)
                } else {
                    val avgH = ((lastHeight + span.rect.height) * 0.5f).coerceAtLeast(0.005f)
                    val gap = span.rect.left - prev.right
                    // Keep separate columns & table cells distinct.
                    val columnSplitThreshold = max(avgH * 2.2f, 0.032f)
                    if (gap > columnSplitThreshold) {
                        flush()
                        currentText.append(piece)
                        currentRect = span.rect
                        lastHeight = span.rect.height.coerceAtLeast(0.005f)
                    } else {
                        if (gap > avgH * 0.15f && !currentText.endsWith(" ")) {
                            currentText.append(' ')
                        } else if (!currentText.endsWith("-") && gap >= -avgH * 0.1f && !currentText.endsWith(" ")) {
                            // Add a space between adjacent word spans produced by OCR/PDF extraction
                            currentText.append(' ')
                        }
                        currentText.append(piece)
                        currentRect = NormalizedTextRect(
                            left = min(prev.left, span.rect.left),
                            top = min(prev.top, span.rect.top),
                            right = max(prev.right, span.rect.right),
                            bottom = max(prev.bottom, span.rect.bottom)
                        )
                        lastHeight = avgH
                    }
                }
            }
            flush()
        }

        return segments
    }

    /**
     * Heuristic fallback when ML Kit Language ID returns "und" or runs on short script text.
     */
    internal fun detectScriptLanguageFallback(text: String): String {
        var devanagari = 0
        var bengali = 0
        var gujarati = 0
        var tamil = 0
        var telugu = 0
        var kannada = 0
        var arabic = 0
        var cyrillic = 0
        var greek = 0
        var hebrew = 0
        var thai = 0
        var hangul = 0
        var kana = 0
        var han = 0
        var latin = 0

        for (ch in text) {
            when (ch.code) {
                in 0x0900..0x097F -> devanagari++
                in 0x0980..0x09FF -> bengali++
                in 0x0A80..0x0AFF -> gujarati++
                in 0x0B80..0x0BFF -> tamil++
                in 0x0C00..0x0C7F -> telugu++
                in 0x0C80..0x0CFF -> kannada++
                in 0x0600..0x06FF -> arabic++
                in 0x0400..0x04FF -> cyrillic++
                in 0x0370..0x03FF -> greek++
                in 0x0590..0x05FF -> hebrew++
                in 0x0E00..0x0E7F -> thai++
                in 0xAC00..0xD7AF -> hangul++
                in 0x3040..0x30FF -> kana++
                in 0x4E00..0x9FFF -> han++
                in 0x0041..0x007A, in 0x00C0..0x024F -> latin++
            }
        }

        val scores = listOf(
            TranslateLanguage.HINDI to devanagari,
            TranslateLanguage.BENGALI to bengali,
            TranslateLanguage.GUJARATI to gujarati,
            TranslateLanguage.TAMIL to tamil,
            TranslateLanguage.TELUGU to telugu,
            TranslateLanguage.KANNADA to kannada,
            TranslateLanguage.ARABIC to arabic,
            TranslateLanguage.RUSSIAN to cyrillic,
            TranslateLanguage.GREEK to greek,
            TranslateLanguage.HEBREW to hebrew,
            TranslateLanguage.THAI to thai,
            TranslateLanguage.KOREAN to hangul,
            TranslateLanguage.JAPANESE to kana,
            TranslateLanguage.CHINESE to han,
            TranslateLanguage.ENGLISH to latin
        )
        return scores.maxByOrNull { it.second }?.takeIf { it.second > 0 }?.first
            ?: TranslateLanguage.ENGLISH
    }

    /**
     * Identifies the dominant language of a page sample via ML Kit with script fallback.
     */
    suspend fun identifySourceLanguage(sampleText: String): String = withContext(Dispatchers.Default) {
        val clean = sampleText.take(600).trim()
        if (clean.isEmpty()) return@withContext TranslateLanguage.ENGLISH
        val mlTag = runCatching {
            languageIdentifier.identifyLanguage(clean).awaitTask()
        }.getOrNull()
        if (!mlTag.isNullOrBlank() && mlTag != "und" && SUPPORTED_BY_TAG.containsKey(mlTag)) {
            mlTag
        } else {
            detectScriptLanguageFallback(clean)
        }
    }

    /**
     * Samples real background and contrasting ink colors from the rendered PDF page bitmap
     * so translated overlays blend naturally into white paper, shaded tables, and colored banners.
     */
    internal fun sampleSegmentColors(bitmap: Bitmap?, rect: NormalizedTextRect): Pair<Int, Int> {
        if (bitmap == null || bitmap.isRecycled || bitmap.width < 4 || bitmap.height < 4) {
            return Color.WHITE to 0xFF111827.toInt()
        }
        val w = bitmap.width
        val h = bitmap.height
        val l = (rect.left * w).roundToInt().coerceIn(0, w - 1)
        val t = (rect.top * h).roundToInt().coerceIn(0, h - 1)
        val r = (rect.right * w).roundToInt().coerceIn(l, w - 1)
        val b = (rect.bottom * h).roundToInt().coerceIn(t, h - 1)

        // Sample border pixels around the box perimeter for clean paper/banner background color
        val borderColors = IntArray(16)
        var bc = 0
        fun addBorder(px: Int, py: Int) {
            if (bc < borderColors.size) {
                borderColors[bc++] = bitmap.getPixel(px.coerceIn(0, w - 1), py.coerceIn(0, h - 1))
            }
        }
        val midX = (l + r) / 2
        val midY = (t + b) / 2
        addBorder(l - 2, midY)
        addBorder(r + 2, midY)
        addBorder(midX, t - 2)
        addBorder(midX, b + 2)
        addBorder(l, t - 1)
        addBorder(r, t - 1)
        addBorder(l, b + 1)
        addBorder(r, b + 1)
        addBorder(l + (r - l) / 4, t - 1)
        addBorder(l + (r - l) * 3 / 4, t - 1)
        addBorder(l + (r - l) / 4, b + 1)
        addBorder(l + (r - l) * 3 / 4, b + 1)

        val bgColor = if (bc > 0) {
            val rs = IntArray(bc) { Color.red(borderColors[it]) }.apply { sort() }
            val gs = IntArray(bc) { Color.green(borderColors[it]) }.apply { sort() }
            val bs = IntArray(bc) { Color.blue(borderColors[it]) }.apply { sort() }
            Color.rgb(rs[bc / 2], gs[bc / 2], bs[bc / 2])
        } else {
            Color.WHITE
        }

        val bgLum = relativeLuminance(bgColor)
        // Pick the highest-contrast ink sample inside the text box, falling back to dark charcoal / white
        var bestInk = if (bgLum > 0.45) 0xFF111827.toInt() else Color.WHITE
        var bestDiff = 0.0
        val stepX = max(1, (r - l) / 8)
        val stepY = max(1, (b - t) / 4)
        var py = t
        while (py <= b) {
            var px = l
            while (px <= r) {
                val c = bitmap.getPixel(px, py)
                val diff = abs(relativeLuminance(c) - bgLum)
                if (diff > bestDiff) {
                    bestDiff = diff
                    bestInk = c
                }
                px += stepX
            }
            py += stepY
        }

        // Enforce crisp readability even on low-contrast scanned pages
        val finalText = if (bestDiff >= 0.30) {
            bestInk
        } else {
            if (bgLum > 0.45) 0xFF111827.toInt() else Color.WHITE
        }
        return bgColor to finalText
    }

    private fun relativeLuminance(color: Int): Double {
        val r = Color.red(color) / 255.0
        val g = Color.green(color) / 255.0
        val b = Color.blue(color) / 255.0
        return 0.2126 * r + 0.7152 * g + 0.0722 * b
    }

    /**
     * Translates a single PDF page in-place while preserving exact normalized [0..1] word/line positions.
     * Automatically falls back to on-device ML Kit OCR for scanned/image-only pages.
     */
    suspend fun translatePage(
        context: Context,
        docCacheKey: String,
        file: File?,
        uriString: String?,
        pageIndex: Int,
        existingLayout: PageTextLayout?,
        sourceLangTag: String,
        targetLangTag: String,
        onStatus: ((TranslationUiStatus) -> Unit)? = null
    ): Result<TranslatedPageOverlay> = withContext(Dispatchers.IO) {
        try {
            val cached = getCachedPageOverlay(docCacheKey, pageIndex, sourceLangTag, targetLangTag)
            if (cached != null) {
                onStatus?.invoke(
                    TranslationUiStatus.Ready(
                        pageNumber = pageIndex + 1,
                        sourceLangTag = cached.sourceLangTag,
                        targetLangTag = cached.targetLangTag,
                        blockCount = cached.blocks.size,
                        usedOcr = cached.usedOcr
                    )
                )
                return@withContext Result.success(cached)
            }

            coroutineContext.ensureActive()
            var renderedBitmap: Bitmap? = null
            var usedOcr = false
            try {
                // Render the page once for background color sampling (and OCR if needed).
                renderedBitmap = renderPageBitmapForTranslate(context, file, uriString, pageIndex)

                var activeLayout = existingLayout?.takeIf { it.spans.isNotEmpty() }
                var segments = activeLayout?.let { groupSpansIntoLineSegments(it) }.orEmpty()

                if (segments.isEmpty()) {
                    onStatus?.invoke(TranslationUiStatus.RecognizingPage(pageIndex + 1))
                    if (renderedBitmap != null) {
                        val ocrMode = if (sourceLangTag == TranslateLanguage.ENGLISH) {
                            OcrLanguageMode.ENGLISH_ONLY
                        } else {
                            OcrLanguageMode.HINDI_AND_ENGLISH
                        }
                        val (_, mlResult) = PdfOcrEngine.recognizeBitmapStructured(renderedBitmap, ocrMode)
                        if (mlResult != null) {
                            activeLayout = PdfOcrEngine.buildPageLayoutFromMlKit(
                                pageIndex = pageIndex,
                                result = mlResult,
                                bitmapWidth = renderedBitmap.width,
                                bitmapHeight = renderedBitmap.height
                            )
                            segments = groupSpansIntoLineSegments(activeLayout)
                            usedOcr = true
                        }
                    }
                }

                if (segments.isEmpty()) {
                    val emptyOverlay = TranslatedPageOverlay(
                        pageIndex = pageIndex,
                        sourceLangTag = if (sourceLangTag == TranslateLanguageInfo.AUTO_TAG) TranslateLanguage.ENGLISH else sourceLangTag,
                        targetLangTag = targetLangTag,
                        blocks = emptyList(),
                        usedOcr = usedOcr
                    )
                    return@withContext Result.success(emptyOverlay)
                }

                coroutineContext.ensureActive()
                val resolvedSource = if (sourceLangTag == TranslateLanguageInfo.AUTO_TAG) {
                    val sample = segments.take(18).joinToString(" ") { it.text }
                    identifySourceLanguage(sample)
                } else {
                    sourceLangTag
                }

                val isTargetRtl = isRtlLanguage(targetLangTag)

                // Short-circuit if source and target are already the same language
                if (resolvedSource == targetLangTag) {
                    val sameBlocks = segments.map { seg ->
                        val (bg, fg) = sampleSegmentColors(renderedBitmap, seg.rect)
                        TranslatedOverlayBlock(
                            rect = seg.rect,
                            originalText = seg.text,
                            translatedText = seg.text,
                            isRtl = isTargetRtl,
                            backgroundColorArgb = bg,
                            textColorArgb = fg
                        )
                    }
                    val overlay = TranslatedPageOverlay(
                        pageIndex = pageIndex,
                        sourceLangTag = resolvedSource,
                        targetLangTag = targetLangTag,
                        blocks = sameBlocks,
                        usedOcr = usedOcr
                    )
                    synchronized(pageOverlayCache) {
                        pageOverlayCache[buildPageCacheKey(docCacheKey, pageIndex, sourceLangTag, targetLangTag)] = overlay
                    }
                    onStatus?.invoke(
                        TranslationUiStatus.Ready(
                            pageNumber = pageIndex + 1,
                            sourceLangTag = resolvedSource,
                            targetLangTag = targetLangTag,
                            blockCount = sameBlocks.size,
                            usedOcr = usedOcr
                        )
                    )
                    return@withContext Result.success(overlay)
                }

                val translator = getOrCreateTranslator(resolvedSource, targetLangTag)
                val pairLabel = "${displayNameFor(resolvedSource)} → ${displayNameFor(targetLangTag)}"
                onStatus?.invoke(TranslationUiStatus.DownloadingModel(pairLabel))

                val conditions = DownloadConditions.Builder().build()
                try {
                    translator.downloadModelIfNeeded(conditions).awaitTask()
                } catch (e: Throwable) {
                    val msg = e.localizedMessage.orEmpty()
                    val friendly = if (msg.contains("network", ignoreCase = true) ||
                        msg.contains("internet", ignoreCase = true) ||
                        msg.contains("connect", ignoreCase = true) ||
                        msg.contains("download", ignoreCase = true)
                    ) {
                        "Connect to internet briefly once to download the $pairLabel language pack."
                    } else {
                        "Could not download $pairLabel model: ${msg.ifBlank { "please try again." }}"
                    }
                    onStatus?.invoke(TranslationUiStatus.Error(friendly))
                    return@withContext Result.failure(IllegalStateException(friendly, e))
                }

                coroutineContext.ensureActive()
                onStatus?.invoke(TranslationUiStatus.TranslatingPage(pageIndex + 1))

                val blocks = ArrayList<TranslatedOverlayBlock>(segments.size)
                for (seg in segments) {
                    coroutineContext.ensureActive()
                    val cacheKey = "$resolvedSource|$targetLangTag|${seg.text}"
                    val cachedStr = synchronized(stringCache) { stringCache[cacheKey] }
                    val translated = if (cachedStr != null) {
                        cachedStr
                    } else {
                        val out = runCatching { translator.translate(seg.text).awaitTask().trim() }
                            .getOrNull()
                            ?.takeIf { it.isNotBlank() }
                            ?: seg.text
                        synchronized(stringCache) { stringCache[cacheKey] = out }
                        out
                    }
                    val (bg, fg) = sampleSegmentColors(renderedBitmap, seg.rect)
                    blocks.add(
                        TranslatedOverlayBlock(
                            rect = seg.rect,
                            originalText = seg.text,
                            translatedText = translated,
                            isRtl = isTargetRtl,
                            backgroundColorArgb = bg,
                            textColorArgb = fg
                        )
                    )
                }

                val overlay = TranslatedPageOverlay(
                    pageIndex = pageIndex,
                    sourceLangTag = resolvedSource,
                    targetLangTag = targetLangTag,
                    blocks = blocks,
                    usedOcr = usedOcr
                )
                synchronized(pageOverlayCache) {
                    pageOverlayCache[buildPageCacheKey(docCacheKey, pageIndex, sourceLangTag, targetLangTag)] = overlay
                }
                onStatus?.invoke(
                    TranslationUiStatus.Ready(
                        pageNumber = pageIndex + 1,
                        sourceLangTag = resolvedSource,
                        targetLangTag = targetLangTag,
                        blockCount = blocks.size,
                        usedOcr = usedOcr
                    )
                )
                Result.success(overlay)
            } finally {
                if (renderedBitmap != null && !renderedBitmap.isRecycled) {
                    renderedBitmap.recycle()
                }
            }
        } catch (t: Throwable) {
            if (t is kotlinx.coroutines.CancellationException) throw t
            val msg = t.localizedMessage?.takeIf { it.isNotBlank() }
                ?: "Translation failed on page ${pageIndex + 1}."
            onStatus?.invoke(TranslationUiStatus.Error(msg))
            Result.failure(t)
        }
    }

    private fun getOrCreateTranslator(sourceTag: String, targetTag: String): Translator {
        val key = "$sourceTag->$targetTag"
        synchronized(translatorCache) {
            translatorCache[key]?.let { return it }
            val options = TranslatorOptions.Builder()
                .setSourceLanguage(sourceTag)
                .setTargetLanguage(targetTag)
                .build()
            val translator = Translation.getClient(options)
            translatorCache[key] = translator
            return translator
        }
    }

    private fun renderPageBitmapForTranslate(
        context: Context,
        file: File?,
        uriString: String?,
        pageIndex: Int
    ): Bitmap? {
        var pfd: ParcelFileDescriptor? = null
        var renderer: PdfRenderer? = null
        return try {
            pfd = openReadablePfd(context, file, uriString) ?: return null
            renderer = PdfRenderer(pfd)
            if (pageIndex !in 0 until renderer.pageCount) return null
            val page = renderer.openPage(pageIndex)
            try {
                val maxSide = max(page.width, page.height).coerceAtLeast(1)
                val scale = (MAX_RENDER_DIM_PX.toFloat() / maxSide).coerceIn(1.0f, 2.5f)
                val targetW = (page.width * scale).roundToInt().coerceAtLeast(64)
                val targetH = (page.height * scale).roundToInt().coerceAtLeast(64)
                val bmp = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
                bmp.eraseColor(Color.WHITE)
                page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_PRINT)
                bmp
            } finally {
                runCatching { page.close() }
            }
        } catch (_: Throwable) {
            null
        } finally {
            runCatching { renderer?.close() }
            runCatching { pfd?.close() }
        }
    }

    private fun openReadablePfd(
        context: Context,
        file: File?,
        uriString: String?
    ): ParcelFileDescriptor? {
        if (file != null && file.exists() && file.canRead() && file.length() > 0L) {
            runCatching {
                return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
            }
        }
        if (!uriString.isNullOrBlank()) {
            runCatching {
                context.contentResolver.openFileDescriptor(Uri.parse(uriString), "r")?.let { return it }
            }
        }
        return null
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
