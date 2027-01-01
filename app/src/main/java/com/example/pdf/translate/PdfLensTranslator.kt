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
import com.example.util.ScriptFontMapper
import com.google.android.gms.tasks.Task
import com.google.mlkit.nl.languageid.LanguageIdentification
import com.google.mlkit.nl.languageid.LanguageIdentificationOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.URLEncoder
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Metadata for one supported translation language (pure BCP-47 tag, zero bundled native model).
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
    val usedOcr: Boolean = false,
    val fromOfflineCache: Boolean = false,
    val missingLinesCount: Int = 0
) {
    val isComplete: Boolean get() = missingLinesCount == 0
}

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
    data class RecognizingPage(val pageNumber: Int) : TranslationUiStatus()
    data class TranslatingPage(val pageNumber: Int, val modeLabel: String = "Online") : TranslationUiStatus()
    data class Ready(
        val pageNumber: Int,
        val sourceLangTag: String,
        val targetLangTag: String,
        val blockCount: Int,
        val usedOcr: Boolean,
        val fromOfflineCache: Boolean = false,
        val missingLinesCount: Int = 0
    ) : TranslationUiStatus()
    data class Error(val message: String) : TranslationUiStatus()
}

/**
 * Lightweight Online + Offline hybrid Google Lens–style document translator (0 MB native engine!).
 *
 * - Online: Uses Google Translate neural API (with MyMemory fallback) over OkHttp in batched
 *   page requests for full sentence context and razor-sharp Indian language quality.
 * - Offline: Persistently caches every translated page overlay and phrase dictionary on disk so
 *   revisited pages and recurring phrases work 100% offline with zero native model bloat.
 * - Language Detection & OCR: Uses unbundled Google Play Services ML Kit (0 MB inside APK).
 */
object PdfLensTranslator {

    const val KRUTI_DEV_TAG = "kruti"
    private const val MAX_RENDER_DIM_PX = 1600
    private const val MAX_CACHED_PAGES = 100
    private const val MAX_CACHED_STRINGS = 6000
    private const val MAX_DISK_PAGE_FILES = 150
    private const val MAX_BATCH_CHARS = 1200
    private const val INTER_BATCH_DELAY_MS = 120L
    private const val CACHE_DIR_NAME = "translate_cache"
    private const val PAGES_DIR_NAME = "pages"
    private const val PHRASE_DICT_FILE = "phrases_v1.json"

    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .writeTimeout(12, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()
    }

    val AUTO_LANGUAGE = TranslateLanguageInfo(
        tag = TranslateLanguageInfo.AUTO_TAG,
        englishName = "Auto Detect",
        nativeName = "Auto Detect"
    )

    val SUPPORTED_LANGUAGES: List<TranslateLanguageInfo> = listOf(
        TranslateLanguageInfo("hi", "Hindi", "हिन्दी"),
        TranslateLanguageInfo("en", "English", "English"),
        TranslateLanguageInfo("gu", "Gujarati", "ગુજરાતી"),
        TranslateLanguageInfo(KRUTI_DEV_TAG, "Kruti Dev", "कृतिदेव 010")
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

    private val pageOverlayCache =
        object : LinkedHashMap<String, TranslatedPageOverlay>(16, 0.75f, true) {
            override fun removeEldestEntry(
                eldest: MutableMap.MutableEntry<String, TranslatedPageOverlay>?
            ): Boolean = size > MAX_CACHED_PAGES
        }

    private val stringCache = object : LinkedHashMap<String, String>(128, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, String>?): Boolean {
            return size > MAX_CACHED_STRINGS
        }
    }

    @Volatile
    private var phraseDictLoaded = false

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

    fun clearCaches(context: Context? = null) {
        synchronized(pageOverlayCache) { pageOverlayCache.clear() }
        synchronized(stringCache) {
            stringCache.clear()
            phraseDictLoaded = false
        }
        if (context != null) {
            runCatching { File(context.filesDir, CACHE_DIR_NAME).deleteRecursively() }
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

    internal fun isLikelyKrutiDevPage(lines: List<String>): Boolean {
        if (lines.isEmpty()) return false
        val combined = lines.take(25).joinToString(" ")
        if (containsDevanagariChar(combined)) return false
        if (KrutiDevConverter.isLikelyKrutiDev(combined)) return true
        var matches = 0
        var alphaLines = 0
        for (line in lines.take(40)) {
            if (line.any { it.isLetter() }) {
                alphaLines++
                if (KrutiDevConverter.isLikelyKrutiDev(line)) matches++
            }
        }
        return alphaLines > 0 && matches.toFloat() / alphaLines >= 0.25f
    }

    private fun containsDevanagariChar(text: String): Boolean {
        for (ch in text) {
            if (ch.code in 0x0900..0x097F) return true
        }
        return false
    }

    /**
     * Groups raw word/run spans from [PageTextLayout] into tight visual line segments.
     * Splits across wide horizontal gaps so multi-column PDFs and table cells remain
     * independent overlay boxes that never overwrite adjacent columns.
     */
    internal fun groupSpansIntoLineSegments(
        layout: PageTextLayout,
        forceKrutiDev: Boolean = false
    ): List<SourceLineSegment> {
        val validEntries = layout.spans
            .map { it.span }
            .filter { it.text.isNotBlank() && it.rect.isValid() }
        if (validEntries.isEmpty()) return emptyList()

        val pageLooksKruti = forceKrutiDev ||
            isLikelyKrutiDevPage(validEntries.map { it.text })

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
                    val decoded = if (pageLooksKruti || KrutiDevConverter.isLikelyKrutiDev(raw)) {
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
     * Heuristic fallback when Play Services Language ID returns "und" or is offline/unavailable.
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
            "hi" to devanagari,
            "bn" to bengali,
            "gu" to gujarati,
            "ta" to tamil,
            "te" to telugu,
            "kn" to kannada,
            "ar" to arabic,
            "ru" to cyrillic,
            "el" to greek,
            "he" to hebrew,
            "th" to thai,
            "ko" to hangul,
            "ja" to kana,
            "zh" to han,
            "en" to latin
        )
        return scores.maxByOrNull { it.second }?.takeIf { it.second > 0 }?.first ?: "en"
    }

    /**
     * Identifies the dominant language of a page sample via unbundled ML Kit with script fallback.
     */
    suspend fun identifySourceLanguage(sampleText: String): String = withContext(Dispatchers.Default) {
        val clean = sampleText.take(600).trim()
        if (clean.isEmpty()) return@withContext "en"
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

        val borderColors = IntArray(12)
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
     * Parses a Google Translate `client=gtx` JSON array response into a joined translated string.
     */
    internal fun parseGoogleTranslateResponse(jsonBody: String): String? {
        return runCatching {
            val root = JSONArray(jsonBody)
            val sentences = root.optJSONArray(0) ?: return null
            val sb = StringBuilder()
            for (i in 0 until sentences.length()) {
                val item = sentences.optJSONArray(i) ?: continue
                val piece = item.optString(0, "")
                sb.append(piece)
            }
            sb.toString().takeIf { it.isNotBlank() }
        }.getOrNull()
    }

    /**
     * Parses a Google Translate `client=gtx` JSON array response including detected source language.
     */
    private fun parseGoogleTranslateResponseWithDetectedLang(jsonBody: String): Pair<String, String?>? {
        return runCatching {
            val root = JSONArray(jsonBody)
            val text = parseGoogleTranslateResponse(jsonBody) ?: return null
            val detected = root.optString(2, "").takeIf { it.isNotBlank() }
            text to detected
        }.getOrNull()
    }

    /**
     * Parses a MyMemory backup translation API JSON response.
     */
    internal fun parseMyMemoryResponse(jsonBody: String): String? {
        return runCatching {
            val root = JSONObject(jsonBody)
            val data = root.optJSONObject("responseData") ?: return null
            val translated = data.optString("translatedText", "").trim()
            translated.takeIf { it.isNotBlank() && !it.startsWith("MYMEMORY WARNING", ignoreCase = true) }
        }.getOrNull()
    }

    /**
     * Splits a list of source lines into HTTP-friendly batches keeping each request compact.
     */
    internal fun buildTranslationBatches(lines: List<String>, maxChars: Int = MAX_BATCH_CHARS): List<List<String>> {
        if (lines.isEmpty()) return emptyList()
        val batches = mutableListOf<MutableList<String>>()
        var current = mutableListOf<String>()
        var currentLen = 0
        for (line in lines) {
            val addLen = line.length + 1
            if (current.isNotEmpty() && currentLen + addLen > maxChars) {
                batches.add(current)
                current = mutableListOf()
                currentLen = 0
            }
            current.add(line)
            currentLen += addLen
        }
        if (current.isNotEmpty()) batches.add(current)
        return batches
    }

    /**
     * Online + Offline hybrid page translation preserving exact normalized [0..1] word/line positions.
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
            ensurePhraseDictLoaded(context)

            val cacheKey = buildPageCacheKey(docCacheKey, pageIndex, sourceLangTag, targetLangTag)
            // 1. Memory cache hit (0ms)
            synchronized(pageOverlayCache) { pageOverlayCache[cacheKey] }?.let { cached ->
                onStatus?.invoke(
                    TranslationUiStatus.Ready(
                        pageNumber = pageIndex + 1,
                        sourceLangTag = cached.sourceLangTag,
                        targetLangTag = cached.targetLangTag,
                        blockCount = cached.blocks.size,
                        usedOcr = cached.usedOcr,
                        fromOfflineCache = cached.fromOfflineCache
                    )
                )
                return@withContext Result.success(cached)
            }

            // 2. Persistent offline disk cache hit (works 100% without internet!)
            readPageOverlayFromDisk(context, cacheKey)?.let { diskOverlay ->
                val offlineTagged = diskOverlay.copy(fromOfflineCache = true)
                synchronized(pageOverlayCache) { pageOverlayCache[cacheKey] = offlineTagged }
                onStatus?.invoke(
                    TranslationUiStatus.Ready(
                        pageNumber = pageIndex + 1,
                        sourceLangTag = offlineTagged.sourceLangTag,
                        targetLangTag = offlineTagged.targetLangTag,
                        blockCount = offlineTagged.blocks.size,
                        usedOcr = offlineTagged.usedOcr,
                        fromOfflineCache = true
                    )
                )
                return@withContext Result.success(offlineTagged)
            }

            coroutineContext.ensureActive()
            var renderedBitmap: Bitmap? = null
            var usedOcr = false
            try {
                renderedBitmap = renderPageBitmapForTranslate(context, file, uriString, pageIndex)

                var activeLayout = existingLayout?.takeIf { it.spans.isNotEmpty() }
                val forceKruti = sourceLangTag == KRUTI_DEV_TAG
                var segments = activeLayout?.let { groupSpansIntoLineSegments(it, forceKrutiDev = forceKruti) }.orEmpty()

                if (segments.isEmpty()) {
                    onStatus?.invoke(TranslationUiStatus.RecognizingPage(pageIndex + 1))
                    if (renderedBitmap != null) {
                        val ocrMode = if (sourceLangTag == "en") {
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
                            segments = groupSpansIntoLineSegments(activeLayout, forceKrutiDev = forceKruti)
                            usedOcr = true
                        }
                    }
                }

                if (segments.isEmpty()) {
                    val emptyOverlay = TranslatedPageOverlay(
                        pageIndex = pageIndex,
                        sourceLangTag = if (sourceLangTag == TranslateLanguageInfo.AUTO_TAG) "en" else sourceLangTag,
                        targetLangTag = targetLangTag,
                        blocks = emptyList(),
                        usedOcr = usedOcr
                    )
                    return@withContext Result.success(emptyOverlay)
                }

                coroutineContext.ensureActive()
                val detectedSource = when {
                    sourceLangTag == KRUTI_DEV_TAG -> KRUTI_DEV_TAG
                    sourceLangTag == TranslateLanguageInfo.AUTO_TAG -> {
                        val sample = segments.take(18).joinToString(" ") { it.text }
                        identifySourceLanguage(sample)
                    }
                    else -> sourceLangTag
                }
                val isTargetRtl = isRtlLanguage(targetLangTag)
                val isTargetKruti = targetLangTag == KRUTI_DEV_TAG
                val apiSourceTag = if (detectedSource == KRUTI_DEV_TAG) "hi" else detectedSource
                val apiTargetTag = if (isTargetKruti) "hi" else targetLangTag

                // Direct offline conversion for Kruti Dev <-> Hindi (or same language): 0ms, 100% offline!
                val isOfflineDirectPair = (detectedSource == targetLangTag) ||
                    (detectedSource == KRUTI_DEV_TAG && targetLangTag == "hi") ||
                    (detectedSource == "hi" && isTargetKruti)

                if (isOfflineDirectPair) {
                    val directBlocks = segments.map { seg ->
                        val (bg, fg) = sampleSegmentColors(renderedBitmap, seg.rect)
                        val outText = if (isTargetKruti) {
                            ScriptFontMapper.unicodeToKrutiDev(seg.text)
                        } else {
                            seg.text
                        }
                        TranslatedOverlayBlock(
                            rect = seg.rect,
                            originalText = seg.text,
                            translatedText = outText,
                            isRtl = isTargetRtl,
                            backgroundColorArgb = bg,
                            textColorArgb = fg
                        )
                    }
                    val overlay = TranslatedPageOverlay(
                        pageIndex = pageIndex,
                        sourceLangTag = detectedSource,
                        targetLangTag = targetLangTag,
                        blocks = directBlocks,
                        usedOcr = usedOcr,
                        fromOfflineCache = true
                    )
                    synchronized(pageOverlayCache) { pageOverlayCache[cacheKey] = overlay }
                    savePageOverlayToDisk(context, cacheKey, overlay)
                    onStatus?.invoke(
                        TranslationUiStatus.Ready(
                            pageNumber = pageIndex + 1,
                            sourceLangTag = detectedSource,
                            targetLangTag = targetLangTag,
                            blockCount = directBlocks.size,
                            usedOcr = usedOcr,
                            fromOfflineCache = true
                        )
                    )
                    return@withContext Result.success(overlay)
                }

                // 3. Check persistent offline phrase dictionary first (hits translate offline in 0ms)
                val translations = HashMap<String, String>(segments.size)
                val missingLines = mutableListOf<String>()
                val seenMissing = HashSet<String>()
                for (seg in segments) {
                    val phraseKey = "$apiSourceTag|$apiTargetTag|${seg.text}"
                    val cachedStr = synchronized(stringCache) { stringCache[phraseKey] }
                    if (cachedStr != null) {
                        translations[seg.text] = cachedStr
                    } else if (seenMissing.add(seg.text)) {
                        missingLines.add(seg.text)
                    }
                }

                var finalSource = detectedSource
                var usedOfflineOnly = missingLines.isEmpty()

                if (missingLines.isNotEmpty()) {
                    onStatus?.invoke(TranslationUiStatus.TranslatingPage(pageIndex + 1, modeLabel = "Google Translate"))
                    val batches = buildTranslationBatches(missingLines)
                    var anyNetworkSuccess = false
                    var lastFailure: Throwable? = null

                    batches.forEachIndexed { batchIdx, batch ->
                        coroutineContext.ensureActive()
                        if (batchIdx > 0) kotlinx.coroutines.delay(INTER_BATCH_DELAY_MS)
                        val onlineRes = translateBatchOnline(batch, apiSourceTag, apiTargetTag)
                        if (onlineRes != null) {
                            anyNetworkSuccess = true
                            val (batchMap, apiDetected) = onlineRes
                            if (!apiDetected.isNullOrBlank() && sourceLangTag == TranslateLanguageInfo.AUTO_TAG) {
                                finalSource = apiDetected
                            }
                            synchronized(stringCache) {
                                batchMap.forEach { (orig, tr) ->
                                    translations[orig] = tr
                                    stringCache["$apiSourceTag|$apiTargetTag|$orig"] = tr
                                    if (finalSource != apiSourceTag && finalSource != KRUTI_DEV_TAG) {
                                        stringCache["$finalSource|$apiTargetTag|$orig"] = tr
                                    }
                                }
                            }
                        } else {
                            lastFailure = IllegalStateException("Network unavailable")
                        }
                    }

                    if (anyNetworkSuccess) {
                        savePhraseDictToDisk(context)
                    } else if (translations.isEmpty()) {
                        val msg = "Offline: connect briefly to translate new pages. Previously translated pages work offline."
                        onStatus?.invoke(TranslationUiStatus.Error(msg))
                        return@withContext Result.failure(lastFailure ?: IllegalStateException(msg))
                    } else {
                        usedOfflineOnly = true
                    }
                }

                val missingCount = missingLines.count { !translations.containsKey(it) }
                val blocks = segments.map { seg ->
                    val (bg, fg) = sampleSegmentColors(renderedBitmap, seg.rect)
                    val rawOut = translations[seg.text] ?: seg.text
                    val finalOut = if (isTargetKruti && translations.containsKey(seg.text)) {
                        ScriptFontMapper.unicodeToKrutiDev(rawOut)
                    } else {
                        rawOut
                    }
                    TranslatedOverlayBlock(
                        rect = seg.rect,
                        originalText = seg.text,
                        translatedText = finalOut,
                        isRtl = isTargetRtl,
                        backgroundColorArgb = bg,
                        textColorArgb = fg
                    )
                }

                val overlay = TranslatedPageOverlay(
                    pageIndex = pageIndex,
                    sourceLangTag = finalSource,
                    targetLangTag = targetLangTag,
                    blocks = blocks,
                    usedOcr = usedOcr,
                    fromOfflineCache = usedOfflineOnly,
                    missingLinesCount = missingCount
                )

                // Save complete page overlay persistently when all lines succeeded
                if (missingCount == 0) {
                    synchronized(pageOverlayCache) { pageOverlayCache[cacheKey] = overlay }
                    savePageOverlayToDisk(context, cacheKey, overlay)
                }

                onStatus?.invoke(
                    TranslationUiStatus.Ready(
                        pageNumber = pageIndex + 1,
                        sourceLangTag = finalSource,
                        targetLangTag = targetLangTag,
                        blockCount = blocks.size,
                        usedOcr = usedOcr,
                        fromOfflineCache = usedOfflineOnly,
                        missingLinesCount = missingCount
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

    /**
     * Translates a batch of lines via Google Translate public endpoint (with retry/backoff),
     * falling back to individual lines + MyMemory API so no page lines are silently dropped.
     */
    private suspend fun translateBatchOnline(
        lines: List<String>,
        sourceTag: String,
        targetTag: String
    ): Pair<Map<String, String>, String?>? {
        if (lines.isEmpty()) return emptyMap<String, String>() to null
        val sanitized = lines.map { it.replace('\n', ' ').replace('\r', ' ').trim() }
        val joined = sanitized.joinToString("\n")
        val googleRes = callGoogleTranslateWithRetry(joined, sourceTag, targetTag)
        if (googleRes != null) {
            val (translatedBlob, detectedLang) = googleRes
            val splitOut = translatedBlob.split('\n').map { it.trim() }
            if (splitOut.size == lines.size) {
                val map = LinkedHashMap<String, String>(lines.size)
                for (i in lines.indices) {
                    map[lines[i]] = splitOut[i].ifBlank { lines[i] }
                }
                return map to detectedLang
            }
            // Line count differed -> translate each line individually for 100% alignment
            val fallbackMap = LinkedHashMap<String, String>(lines.size)
            var gotAny = false
            for (i in lines.indices) {
                if (i > 0) kotlinx.coroutines.delay(50L)
                val single = callGoogleTranslateWithRetry(sanitized[i], sourceTag, targetTag, maxAttempts = 2)?.first
                    ?: callMyMemoryWithRetry(sanitized[i], sourceTag, targetTag)
                if (!single.isNullOrBlank()) {
                    fallbackMap[lines[i]] = single
                    gotAny = true
                }
            }
            return if (gotAny) fallbackMap to detectedLang else null
        }

        // Primary failed -> try MyMemory backup per line with small pacing
        val backupMap = LinkedHashMap<String, String>(lines.size)
        var gotAny = false
        for (i in lines.indices) {
            if (i > 0) kotlinx.coroutines.delay(75L)
            val out = callMyMemoryWithRetry(sanitized[i], sourceTag, targetTag)
            if (!out.isNullOrBlank()) {
                backupMap[lines[i]] = out
                gotAny = true
            }
        }
        return if (gotAny) backupMap to null else null
    }

    private suspend fun callGoogleTranslateWithRetry(
        text: String,
        sourceTag: String,
        targetTag: String,
        maxAttempts: Int = 3
    ): Pair<String, String?>? {
        var attempt = 0
        while (attempt < maxAttempts) {
            val result = callGoogleTranslate(text, sourceTag, targetTag)
            if (result != null) return result
            attempt++
            if (attempt < maxAttempts) {
                kotlinx.coroutines.delay(380L * attempt)
            }
        }
        return null
    }

    private suspend fun callMyMemoryWithRetry(
        text: String,
        sourceTag: String,
        targetTag: String,
        maxAttempts: Int = 2
    ): String? {
        var attempt = 0
        while (attempt < maxAttempts) {
            val result = callMyMemory(text, sourceTag, targetTag)
            if (result != null) return result
            attempt++
            if (attempt < maxAttempts) {
                kotlinx.coroutines.delay(450L * attempt)
            }
        }
        return null
    }

    private fun callGoogleTranslate(text: String, sourceTag: String, targetTag: String): Pair<String, String?>? {
        return runCatching {
            val encoded = URLEncoder.encode(text, "UTF-8")
            val url = "https://translate.googleapis.com/translate_a/single?client=gtx&sl=$sourceTag&tl=$targetTag&dt=t&q=$encoded"
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", "Mozilla/5.0")
                .build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return null
                val body = resp.body?.string() ?: return null
                parseGoogleTranslateResponseWithDetectedLang(body)
            }
        }.getOrNull()
    }

    private fun callMyMemory(text: String, sourceTag: String, targetTag: String): String? {
        return runCatching {
            val encoded = URLEncoder.encode(text, "UTF-8")
            val pair = "${if (sourceTag == "auto") "en" else sourceTag}|$targetTag"
            val url = "https://api.mymemory.translated.net/get?q=$encoded&langpair=$pair"
            val req = Request.Builder().url(url).build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return null
                val body = resp.body?.string() ?: return null
                parseMyMemoryResponse(body)
            }
        }.getOrNull()
    }

    private fun ensurePhraseDictLoaded(context: Context) {
        synchronized(stringCache) {
            if (phraseDictLoaded) return
            phraseDictLoaded = true
            runCatching {
                val dictFile = File(File(context.filesDir, CACHE_DIR_NAME), PHRASE_DICT_FILE)
                if (!dictFile.exists()) return
                val obj = JSONObject(dictFile.readText())
                val keys = obj.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    val v = obj.optString(k, "")
                    if (v.isNotBlank()) stringCache[k] = v
                }
            }
        }
    }

    private fun savePhraseDictToDisk(context: Context) {
        runCatching {
            val dir = File(context.filesDir, CACHE_DIR_NAME).apply { mkdirs() }
            val dictFile = File(dir, PHRASE_DICT_FILE)
            val obj = JSONObject()
            synchronized(stringCache) {
                for ((k, v) in stringCache) {
                    obj.put(k, v)
                }
            }
            dictFile.writeText(obj.toString())
        }
    }

    private fun hashKey(key: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(key.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }.take(28)
    }

    private fun savePageOverlayToDisk(context: Context, key: String, overlay: TranslatedPageOverlay) {
        runCatching {
            val pagesDir = File(File(context.filesDir, CACHE_DIR_NAME), PAGES_DIR_NAME).apply { mkdirs() }
            val file = File(pagesDir, "${hashKey(key)}.json")
            val blocksArr = JSONArray()
            for (b in overlay.blocks) {
                blocksArr.put(
                    JSONObject().apply {
                        put("l", b.rect.left.toDouble())
                        put("t", b.rect.top.toDouble())
                        put("r", b.rect.right.toDouble())
                        put("b", b.rect.bottom.toDouble())
                        put("o", b.originalText)
                        put("tr", b.translatedText)
                        put("rtl", b.isRtl)
                        put("bg", b.backgroundColorArgb)
                        put("fg", b.textColorArgb)
                    }
                )
            }
            val root = JSONObject().apply {
                put("p", overlay.pageIndex)
                put("s", overlay.sourceLangTag)
                put("t", overlay.targetLangTag)
                put("ocr", overlay.usedOcr)
                put("blocks", blocksArr)
            }
            file.writeText(root.toString())

            // Enforce bounded offline disk cache
            val allFiles = pagesDir.listFiles()?.sortedBy { it.lastModified() }.orEmpty()
            if (allFiles.size > MAX_DISK_PAGE_FILES) {
                allFiles.take(allFiles.size - MAX_DISK_PAGE_FILES).forEach { runCatching { it.delete() } }
            }
        }
    }

    private fun readPageOverlayFromDisk(context: Context, key: String): TranslatedPageOverlay? {
        return runCatching {
            val pagesDir = File(File(context.filesDir, CACHE_DIR_NAME), PAGES_DIR_NAME)
            val file = File(pagesDir, "${hashKey(key)}.json")
            if (!file.exists()) return null
            val root = JSONObject(file.readText())
            val blocksArr = root.optJSONArray("blocks") ?: return null
            val blocks = ArrayList<TranslatedOverlayBlock>(blocksArr.length())
            for (i in 0 until blocksArr.length()) {
                val o = blocksArr.optJSONObject(i) ?: continue
                val rect = NormalizedTextRect(
                    left = o.optDouble("l", 0.0).toFloat(),
                    top = o.optDouble("t", 0.0).toFloat(),
                    right = o.optDouble("r", 0.0).toFloat(),
                    bottom = o.optDouble("b", 0.0).toFloat()
                )
                if (!rect.isValid()) continue
                blocks.add(
                    TranslatedOverlayBlock(
                        rect = rect,
                        originalText = o.optString("o", ""),
                        translatedText = o.optString("tr", ""),
                        isRtl = o.optBoolean("rtl", false),
                        backgroundColorArgb = o.optInt("bg", Color.WHITE),
                        textColorArgb = o.optInt("fg", 0xFF111827.toInt())
                    )
                )
            }
            TranslatedPageOverlay(
                pageIndex = root.optInt("p", 0),
                sourceLangTag = root.optString("s", "en"),
                targetLangTag = root.optString("t", "hi"),
                blocks = blocks,
                usedOcr = root.optBoolean("ocr", false),
                fromOfflineCache = true
            )
        }.getOrNull()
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
