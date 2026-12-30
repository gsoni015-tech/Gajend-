package com.example.pdf.word

import com.example.util.KrutiDevConverter
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Pure-JVM representation of one extracted PDF text chunk (word or styled glyph run).
 * Coordinates use top-left origin in PDF points.
 */
data class PdfExtractedChunk(
    val text: String,
    val x: Float,
    val y: Float,
    val width: Float,
    val height: Float,
    val fontName: String = "",
    val fontSizePt: Float = 11f,
    val isBold: Boolean = false,
    val isItalic: Boolean = false,
    val isUnderline: Boolean = false,
    val isStrike: Boolean = false,
    val colorRgbHex: String? = null,
    val bgRgbHex: String? = null,
    val hyperlinkUrl: String? = null,
    val verticalAlign: DocxVerticalAlign = DocxVerticalAlign.BASELINE
) {
    val right: Float get() = x + width.coerceAtLeast(0f)
    val bottom: Float get() = y + height.coerceAtLeast(0f)
    val centerX: Float get() = x + width.coerceAtLeast(0f) / 2f
    val centerY: Float get() = y + height.coerceAtLeast(0f) / 2f
}

/**
 * Filled rectangle extracted from PDF content stream (shading, cell fills, banners, highlights).
 */
data class PdfGraphicRect(
    val x: Float,
    val y: Float,
    val width: Float,
    val height: Float,
    val fillRgbHex: String
) {
    val right: Float get() = x + width
    val bottom: Float get() = y + height
}

/**
 * Horizontal or vertical stroke line extracted from PDF content stream (borders, underlines, rules).
 */
data class PdfGraphicLine(
    val x1: Float,
    val y1: Float,
    val x2: Float,
    val y2: Float,
    val strokeRgbHex: String = "94A3B8",
    val lineWidthPt: Float = 0.75f
) {
    val isHorizontal: Boolean get() = abs(y2 - y1) <= 1.6f && abs(x2 - x1) >= 6f
    val isVertical: Boolean get() = abs(x2 - x1) <= 1.6f && abs(y2 - y1) >= 6f
    val minX: Float get() = min(x1, x2)
    val maxX: Float get() = max(x1, x2)
    val minY: Float get() = min(y1, y2)
    val maxY: Float get() = max(y1, y2)
    val midY: Float get() = (y1 + y2) / 2f
    val midX: Float get() = (x1 + x2) / 2f
}

/**
 * Embedded raster image or cropped vector-diagram region with exact page bounding box (top-left PDF pt).
 */
data class PdfPositionedImage(
    val mediaBytes: ByteArray,
    val extension: String, // "jpg" or "png"
    val widthPx: Int,
    val heightPx: Int,
    val x: Float,
    val y: Float,
    val widthPt: Float,
    val heightPt: Float,
    val name: String = "Image"
) {
    val bottom: Float get() = y + heightPt
    val right: Float get() = x + widthPt
    val centerX: Float get() = x + widthPt / 2f
}

/**
 * Clickable URI annotation rectangle (top-left PDF pt).
 */
data class PdfLinkRect(
    val x: Float,
    val y: Float,
    val width: Float,
    val height: Float,
    val url: String
)

data class PdfLayoutLine(
    val y: Float,
    val height: Float,
    val chunks: List<PdfExtractedChunk>
) {
    val minX: Float get() = chunks.minOfOrNull { it.x } ?: 0f
    val maxX: Float get() = chunks.maxOfOrNull { it.right } ?: 0f
    val bottom: Float get() = y + height
    val fullText: String get() = chunks.joinToString(" ") { it.text }.trim()
    val avgFontSizePt: Float
        get() = if (chunks.isEmpty()) 11f else chunks.map { it.fontSizePt }.average().toFloat()
    val primaryColorHex: String?
        get() = chunks.firstOrNull { !it.colorRgbHex.isNullOrBlank() }?.colorRgbHex
}

data class PdfPageAnalysisResult(
    val elements: List<DocxBodyElement>,
    val tablesDetected: Int,
    val imagesPlaced: Int,
    val hasSubstantialText: Boolean
)

/**
 * Pure-JVM layout analyzer converting positioned PDF text chunks, vector rectangles/lines,
 * hyperlinks, and embedded images into structured, editable, reflowable Microsoft Word blocks.
 */
object PdfWordLayoutAnalyzer {

    private val BULLET_PREFIX_REGEX = Regex("^([•·▪▸►◆○●➢✓✔✦–—\\-*])\\s+(.+)$")
    private val NUMBER_PREFIX_REGEX = Regex("^(\\d{1,3}[.)]|\\(\\d{1,3}\\))\\s+(.+)$")
    private val NUMERIC_VALUE_REGEX = Regex("^[₹$€£¥+\\-]?[\\d,]+(\\.\\d+)?%?(\\s*/\\-)?$")
    private val URL_TOKEN_REGEX = Regex("^(https?://\\S+|www\\.\\S+\\.[a-zA-Z]{2,}\\S*)$", RegexOption.IGNORE_CASE)
    private val EMAIL_TOKEN_REGEX = Regex("^[A-Za-z0-9._%+\\-]+@[A-Za-z0-9.\\-]+\\.[A-Za-z]{2,}$")
    private val PAGE_NUM_TEMPLATE_REGEX = Regex("\\b\\d+\\b")
    private val PAGE_WORD_ONLY_REGEX = Regex("^(?:page|pg\\.?|पृष्ठ)\\s*\\d+(?:\\s*(?:of|/|में से)\\s*\\d+)?$", RegexOption.IGNORE_CASE)
    private val SENTENCE_END_CHARS = setOf('.', '?', '!', ':', '।', '॥', '۔', '؟')
    private val DEVA_RANGE = '\u0900'..'\u097F'

    fun containsRtlScript(text: String): Boolean {
        for (ch in text) {
            val code = ch.code
            if (code in 0x0590..0x05FF || // Hebrew
                code in 0x0600..0x06FF || // Arabic / Urdu / Persian
                code in 0x0750..0x077F || // Arabic Supplement
                code in 0x08A0..0x08FF || // Arabic Extended-A
                code in 0xFB50..0xFDFF || // Arabic Presentation Forms-A
                code in 0xFE70..0xFEFF    // Arabic Presentation Forms-B
            ) {
                return true
            }
        }
        return false
    }

    private fun autoLinkifyToken(token: String): String? {
        val cleaned = token.trim().trimEnd('.', ',', ';', ')', ']')
        if (cleaned.isEmpty()) return null
        return when {
            URL_TOKEN_REGEX.matches(cleaned) -> {
                if (cleaned.startsWith("http://", true) || cleaned.startsWith("https://", true)) cleaned
                else "https://$cleaned"
            }
            EMAIL_TOKEN_REGEX.matches(cleaned) -> "mailto:$cleaned"
            else -> null
        }
    }

    data class RepeatedHeaderFooterResult(
        val headerText: String? = null,
        val headerNormalized: String? = null,
        val footerText: String? = null,
        val footerNormalized: String? = null,
        val footerHasPageNumber: Boolean = false
    )

    data class PageBandCandidate(
        val topLineText: String? = null,
        val bottomLineText: String? = null
    )

    /**
     * Normalizes a header/footer candidate line so "Page 1 of 10" and "Page 2 of 10" collapse to the same key.
     */
    fun normalizeBandLine(raw: String): String {
        return raw.trim()
            .replace(Regex("\\s+"), " ")
            .replace(PAGE_NUM_TEMPLATE_REGEX, "#")
            .lowercase()
    }

    /**
     * Detects repeated header/footer text across multi-page documents.
     */
    fun detectRepeatedHeadersAndFooters(candidates: List<PageBandCandidate>): RepeatedHeaderFooterResult {
        if (candidates.size < 2) return RepeatedHeaderFooterResult()
        val threshold = max(2, kotlin.math.ceil(candidates.size * 0.5).toInt())

        fun pickRepeated(lines: List<String?>): Pair<String, String>? {
            val counts = LinkedHashMap<String, Pair<Int, String>>()
            for (raw in lines) {
                val trimmed = raw?.trim().orEmpty()
                if (trimmed.length !in 2..140) continue
                val key = normalizeBandLine(trimmed)
                val prev = counts[key]
                if (prev == null) {
                    counts[key] = 1 to trimmed
                } else {
                    counts[key] = (prev.first + 1) to prev.second
                }
            }
            val best = counts.entries
                .filter { it.value.first >= threshold }
                .maxByOrNull { it.value.first }
                ?: return null
            val displayText = best.value.second
            return keyToCleanDisplay(displayText) to best.key
        }

        val headerPick = pickRepeated(candidates.map { it.topLineText })
        val footerPick = pickRepeated(candidates.map { it.bottomLineText })
        val footerHasPageNum = footerPick?.let { (display, _) ->
            PAGE_WORD_ONLY_REGEX.matches(display) ||
                Regex("\\bpage\\s+\\d+", RegexOption.IGNORE_CASE).containsMatchIn(display)
        } ?: false
        val cleanedFooter = if (footerPick != null && PAGE_WORD_ONLY_REGEX.matches(footerPick.first)) {
            null
        } else {
            footerPick?.first
        }

        return RepeatedHeaderFooterResult(
            headerText = headerPick?.first,
            headerNormalized = headerPick?.second,
            footerText = cleanedFooter,
            footerNormalized = footerPick?.second,
            footerHasPageNumber = footerHasPageNum
        )
    }

    private fun keyToCleanDisplay(raw: String): String {
        return raw.trim().replace(Regex("\\s+"), " ")
    }

    /**
     * Estimates realistic page margins (top, bottom, left, right) in PDF points from content bounds.
     */
    fun estimatePageMargins(
        chunks: List<PdfExtractedChunk>,
        images: List<PdfPositionedImage>,
        pageWidthPt: Float,
        pageHeightPt: Float
    ): FloatArray {
        val hasChunks = chunks.isNotEmpty()
        val hasImgs = images.isNotEmpty()
        if (!hasChunks && !hasImgs) {
            return floatArrayOf(36f, 36f, 36f, 36f)
        }
        val minX = min(
            chunks.minOfOrNull { it.x } ?: pageWidthPt,
            images.minOfOrNull { it.x } ?: pageWidthPt
        )
        val maxX = max(
            chunks.maxOfOrNull { it.right } ?: 0f,
            images.maxOfOrNull { it.right } ?: 0f
        )
        val minY = min(
            chunks.minOfOrNull { it.y } ?: pageHeightPt,
            images.minOfOrNull { it.y } ?: pageHeightPt
        )
        val maxY = max(
            chunks.maxOfOrNull { it.bottom } ?: 0f,
            images.maxOfOrNull { it.bottom } ?: 0f
        )
        val left = minX.coerceIn(18f, min(90f, pageWidthPt * 0.18f))
        val right = (pageWidthPt - maxX).coerceIn(18f, min(90f, pageWidthPt * 0.18f))
        val top = minY.coerceIn(18f, min(86f, pageHeightPt * 0.15f))
        val bottom = (pageHeightPt - maxY).coerceIn(18f, min(86f, pageHeightPt * 0.15f))
        return floatArrayOf(top, bottom, left, right)
    }

    private data class GridTableRegion(
        val left: Float,
        val top: Float,
        val right: Float,
        val bottom: Float,
        val table: DocxBodyElement.Table
    )

    private data class PositionedElement(
        val y: Float,
        val bottom: Float,
        val element: DocxBodyElement
    )

    fun analyzePageChunks(
        chunks: List<PdfExtractedChunk>,
        pageWidthPt: Float,
        pageHeightPt: Float = 841.89f,
        printableWidthPt: Float = (pageWidthPt - 68f).coerceAtLeast(180f),
        convertKrutiDevToUnicode: Boolean = true,
        detectTables: Boolean = true,
        graphicRects: List<PdfGraphicRect> = emptyList(),
        graphicLines: List<PdfGraphicLine> = emptyList(),
        positionedImages: List<PdfPositionedImage> = emptyList(),
        linkRects: List<PdfLinkRect> = emptyList(),
        stripHeaderNormalized: String? = null,
        stripFooterNormalized: String? = null
    ): PdfPageAnalysisResult {
        val cleanChunks = chunks.filter { it.text.isNotBlank() }.toMutableList()
        if (cleanChunks.isEmpty() && positionedImages.isEmpty()) {
            return PdfPageAnalysisResult(emptyList(), 0, 0, hasSubstantialText = false)
        }

        // Strip repeated header/footer band chunks (they are written into real header1.xml/footer1.xml)
        if ((stripHeaderNormalized != null || stripFooterNormalized != null) && cleanChunks.isNotEmpty()) {
            val allLinesForBand = groupIntoLines(cleanChunks)
            val removeRefs = HashSet<PdfExtractedChunk>()
            val topBandLimit = pageHeightPt * 0.12f
            val botBandLimit = pageHeightPt * 0.88f
            for (line in allLinesForBand) {
                val norm = normalizeBandLine(line.fullText)
                if (stripHeaderNormalized != null && line.y <= topBandLimit && norm == stripHeaderNormalized) {
                    removeRefs.addAll(line.chunks)
                } else if (stripFooterNormalized != null && line.bottom >= botBandLimit && norm == stripFooterNormalized) {
                    removeRefs.addAll(line.chunks)
                }
            }
            if (removeRefs.isNotEmpty()) {
                cleanChunks.removeAll { it in removeRefs }
            }
        }

        // Normalize thin filled rects into horizontal/vertical graphic lines (common in PDFs!)
        val normalizedLines = mutableListOf<PdfGraphicLine>()
        val realFillRects = mutableListOf<PdfGraphicRect>()
        for (rect in graphicRects) {
            if (isNearWhite(rect.fillRgbHex)) continue
            if (rect.height <= 2.4f && rect.width >= 10f) {
                normalizedLines.add(
                    PdfGraphicLine(
                        x1 = rect.x,
                        y1 = rect.y + rect.height / 2f,
                        x2 = rect.right,
                        y2 = rect.y + rect.height / 2f,
                        strokeRgbHex = rect.fillRgbHex,
                        lineWidthPt = rect.height.coerceAtLeast(0.5f)
                    )
                )
            } else if (rect.width <= 2.4f && rect.height >= 10f) {
                normalizedLines.add(
                    PdfGraphicLine(
                        x1 = rect.x + rect.width / 2f,
                        y1 = rect.y,
                        x2 = rect.x + rect.width / 2f,
                        y2 = rect.bottom,
                        strokeRgbHex = rect.fillRgbHex,
                        lineWidthPt = rect.width.coerceAtLeast(0.5f)
                    )
                )
            } else if (rect.width >= 8f && rect.height >= 8f &&
                !(rect.width >= pageWidthPt * 0.94f && rect.height >= pageHeightPt * 0.92f)
            ) {
                // Skip full-page white/background sheet rectangles
                realFillRects.add(rect)
            }
        }
        normalizedLines.addAll(graphicLines.filter { !isNearWhite(it.strokeRgbHex) })

        // 1. Apply hyperlink URLs to overlapping chunks
        if (linkRects.isNotEmpty()) {
            for (idx in cleanChunks.indices) {
                val c = cleanChunks[idx]
                val matchedUrl = linkRects.firstOrNull { r ->
                    c.centerX in (r.x - 2f)..(r.x + r.width + 2f) &&
                        c.centerY in (r.y - 2f)..(r.y + r.height + 2f)
                }?.url
                if (!matchedUrl.isNullOrBlank()) {
                    cleanChunks[idx] = c.copy(hyperlinkUrl = matchedUrl)
                }
            }
        }

        // 2. Detect underline strokes directly beneath text chunks and consume those lines
        val consumedLineIndices = HashSet<Int>()
        for (lIdx in normalizedLines.indices) {
            val line = normalizedLines[lIdx]
            if (!line.isHorizontal || line.lineWidthPt > 2.2f) continue
            var matchedAny = false
            for (cIdx in cleanChunks.indices) {
                val c = cleanChunks[cIdx]
                val dy = line.midY - c.bottom
                if (dy in -2.5f..4.5f) {
                    val overlap = min(line.maxX, c.right) - max(line.minX, c.x)
                    if (overlap >= c.width * 0.65f && (line.maxX - line.minX) <= max(c.width * 1.45f, 180f)) {
                        cleanChunks[cIdx] = c.copy(isUnderline = true)
                        matchedAny = true
                    }
                }
            }
            if (matchedAny) {
                consumedLineIndices.add(lIdx)
            }
        }
        val availableLines = normalizedLines.filterIndexed { idx, _ -> idx !in consumedLineIndices }

        // 3. Apply tight inline highlight fills onto chunks (skip large box/cell fills)
        for (idx in cleanChunks.indices) {
            val c = cleanChunks[idx]
            if (c.bgRgbHex != null) continue
            val tightFill = realFillRects.firstOrNull { r ->
                r.height in (c.height * 0.7f)..(c.height * 2.1f) &&
                    r.width < pageWidthPt * 0.85f &&
                    c.centerX in r.x..r.right &&
                    c.centerY in r.y..r.bottom
            }
            if (tightFill != null) {
                cleanChunks[idx] = c.copy(bgRgbHex = tightFill.fillRgbHex)
            }
        }

        // 4. Stage A Table Detection: Vector Gridline-Based Bordered Tables
        val consumedChunkIndices = HashSet<Int>()
        val placedItems = mutableListOf<PositionedElement>()
        var tablesDetected = 0
        val tableRegions = mutableListOf<GridTableRegion>()

        if (detectTables && cleanChunks.isNotEmpty() && availableLines.isNotEmpty()) {
            val detectedGridTables = detectGridlineTables(
                chunks = cleanChunks,
                lines = availableLines,
                fillRects = realFillRects,
                printableWidthPt = printableWidthPt,
                convertKrutiDevToUnicode = convertKrutiDevToUnicode
            )
            for ((region, usedIndices) in detectedGridTables) {
                tableRegions.add(region)
                consumedChunkIndices.addAll(usedIndices)
                placedItems.add(PositionedElement(region.top, region.bottom, region.table))
                tablesDetected++
            }
        }

        // Remaining standalone horizontal rules (not consumed by underline or grid tables)
        val dividerRules = availableLines.filter { line ->
            line.isHorizontal &&
                (line.maxX - line.minX) >= pageWidthPt * 0.25f &&
                tableRegions.none { t ->
                    line.midY in (t.top - 4f)..(t.bottom + 4f) &&
                        line.minX >= t.left - 8f && line.maxX <= t.right + 8f
                }
        }

        // 5. Remaining non-table chunks: detect multi-column prose regions for accurate reading order
        val remainingChunks = cleanChunks.filterIndexed { idx, _ -> idx !in consumedChunkIndices }
        if (remainingChunks.isNotEmpty()) {
            val allVisualLines = groupIntoLines(remainingChunks)
            val globalMedianSize = computeMedian(allVisualLines.map { it.avgFontSizePt }).coerceIn(7.5f, 18f)
            val columnBands = splitIntoReadingOrderBands(
                chunks = remainingChunks,
                pageWidthPt = pageWidthPt,
                pageHeightPt = pageHeightPt,
                tableRegions = tableRegions,
                dividerRules = dividerRules
            )

            for (band in columnBands) {
                val bandLines = groupIntoLines(band.chunks)
                if (bandLines.isEmpty()) continue
                val bandLeft = band.minX.coerceAtLeast(0f)
                val contentRight = max(bandLines.maxOf { it.maxX }, band.maxX)
                val bandRight = if (band.isColumnSlice) {
                    contentRight
                } else {
                    max(contentRight, pageWidthPt - bandLeft)
                }
                val bandWidth = (bandRight - bandLeft).coerceAtLeast(140f)

                var i = 0
                while (i < bandLines.size) {
                    // Stage B Table Detection: Whitespace-aligned borderless tables (only inside full-width bands)
                    if (detectTables && band.allowBorderlessTables) {
                        val borderless = tryReadBorderlessTable(
                            lines = bandLines,
                            startIndex = i,
                            tableContentWidthPt = printableWidthPt,
                            sourceSpanPt = bandWidth,
                            fillRects = realFillRects,
                            convertKrutiDevToUnicode = convertKrutiDevToUnicode
                        )
                        if (borderless != null) {
                            val endLine = bandLines[borderless.nextIndex - 1]
                            placedItems.add(
                                PositionedElement(
                                    y = bandLines[i].y,
                                    bottom = endLine.bottom,
                                    element = borderless.table
                                )
                            )
                            tablesDetected++
                            i = borderless.nextIndex
                            continue
                        }
                    }

                    // Collect one logical flowing paragraph (merging wrapped prose lines!)
                    val paraLines = mutableListOf(bandLines[i])
                    var j = i + 1
                    while (j < bandLines.size) {
                        val prev = paraLines.last()
                        val curr = bandLines[j]
                        val hasBlockingRule = dividerRules.any { r -> r.midY in (prev.bottom - 1f)..(curr.y + 1f) }
                        val hasBlockingImage = positionedImages.any { img ->
                            img.y >= prev.bottom - 4f && img.y <= curr.y + 4f && img.widthPt >= 36f &&
                                !(img.right < bandLeft - 6f || img.x > bandRight + 6f)
                        }
                        val hasBlockingTable = tableRegions.any { tbl ->
                            tbl.top >= prev.bottom - 4f && tbl.top <= curr.y + 4f
                        }
                        if (hasBlockingRule || hasBlockingImage || hasBlockingTable) break
                        if (!shouldMergeIntoSameParagraph(
                                firstLineOfPara = paraLines.first(),
                                prevLine = prev,
                                currLine = curr,
                                medianSize = globalMedianSize,
                                leftMargin = bandLeft,
                                rightEdge = bandRight,
                                pageWidthPt = if (band.isColumnSlice) bandWidth else pageWidthPt
                            )
                        ) {
                            break
                        }
                        paraLines.add(curr)
                        j++
                    }

                    val paraTop = paraLines.first().y
                    val paraBottom = paraLines.last().bottom
                    val paraMaxRight = paraLines.maxOf { it.maxX }
                    val paraMinX = paraLines.minOf { it.minX }

                    val enclosingBox = realFillRects.firstOrNull { r ->
                        r.height >= (paraBottom - paraTop) * 0.85f &&
                            r.height <= max((paraBottom - paraTop) * 2.8f, 96f) &&
                            r.width >= (paraMaxRight - paraMinX) * 0.9f &&
                            paraMinX >= r.x - 10f && paraMaxRight <= r.right + 10f &&
                            paraTop >= r.y - 8f && paraBottom <= r.bottom + 8f &&
                            tableRegions.none { t -> r.x >= t.left - 6f && r.right <= t.right + 6f && r.y >= t.top - 6f && r.bottom <= t.bottom + 6f }
                    }

                    val ruleBelow = dividerRules.firstOrNull { r ->
                        r.midY in (paraBottom - 1.5f)..(paraBottom + 14f) &&
                            r.midY < (bandLines.getOrNull(j)?.y ?: Float.MAX_VALUE) &&
                            r.minX <= bandRight && r.maxX >= bandLeft
                    }

                    val prevBottom = bandLines.getOrNull(i - 1)?.bottom
                    val gapBeforePt = if (prevBottom != null) (paraTop - prevBottom).coerceAtLeast(0f) else 0f

                    val paragraph = buildParagraphFromLines(
                        paraLines = paraLines,
                        medianSize = globalMedianSize,
                        leftMargin = bandLeft,
                        rightEdge = bandRight,
                        pageWidthPt = if (band.isColumnSlice) bandWidth else pageWidthPt,
                        gapBeforePt = gapBeforePt,
                        enclosingBoxBgHex = enclosingBox?.fillRgbHex,
                        bottomRuleColorHex = ruleBelow?.strokeRgbHex,
                        bottomRuleSizeEighths = ruleBelow?.let { (it.lineWidthPt * 8f).roundToInt().coerceIn(2, 18) } ?: 6,
                        convertKrutiDevToUnicode = convertKrutiDevToUnicode
                    )
                    // Use band sort key so multi-column items stay strictly ordered (col 1 top→bottom, then col 2 top→bottom)
                    val sortY = if (band.isColumnSlice) band.regionTopY + (band.columnOrder * 0.001f) + (paraTop * 0.00001f) else paraTop
                    placedItems.add(PositionedElement(sortY, paraBottom, paragraph))
                    i = j
                }
            }
        }

        // 6. Interleave positioned images & cropped vector diagrams in exact Y-order
        var imagesPlaced = 0
        val printableH = (pageHeightPt - 96f).coerceAtLeast(240f)
        for (img in positionedImages) {
            if (img.mediaBytes.isEmpty()) continue
            val aspect = if (img.heightPt > 1f) {
                img.widthPt / img.heightPt
            } else {
                img.widthPx.toFloat() / img.heightPx.coerceAtLeast(1)
            }.coerceIn(0.15f, 8f)

            var drawW = img.widthPt.coerceAtLeast(28f)
            var drawH = drawW / aspect
            if (drawW > printableWidthPt) {
                drawW = printableWidthPt
                drawH = drawW / aspect
            }
            val maxImgH = printableH * 0.88f
            if (drawH > maxImgH) {
                drawH = maxImgH
                drawW = drawH * aspect
            }

            val imgAlign = when {
                drawW >= printableWidthPt * 0.72f -> DocxAlign.CENTER
                img.centerX < pageWidthPt * 0.36f -> DocxAlign.LEFT
                img.centerX > pageWidthPt * 0.64f -> DocxAlign.RIGHT
                else -> DocxAlign.CENTER
            }

            placedItems.add(
                PositionedElement(
                    y = img.y,
                    bottom = img.bottom,
                    element = DocxBodyElement.Image(
                        mediaBytes = img.mediaBytes,
                        extension = img.extension,
                        widthPt = drawW,
                        heightPt = drawH,
                        align = imgAlign,
                        name = img.name,
                        spaceBeforeTwips = 40,
                        spaceAfterTwips = 60
                    )
                )
            )
            imagesPlaced++
        }

        val orderedElements = placedItems
            .sortedWith(compareBy<PositionedElement> { it.y }.thenBy { it.bottom })
            .map { it.element }

        val totalChars = cleanChunks.sumOf { it.text.trim().length }
        return PdfPageAnalysisResult(
            elements = orderedElements,
            tablesDetected = tablesDetected,
            imagesPlaced = imagesPlaced,
            hasSubstantialText = totalChars >= 12
        )
    }

    /**
     * Converts plain lines (e.g. from ML Kit OCR or fallback text extractor) into clean,
     * reflowed, styled Word paragraphs with real bullets/numbered lists & Devanagari Mangal font.
     */
    fun paragraphsFromPlainText(
        rawText: String,
        convertKrutiDevToUnicode: Boolean = true
    ): List<DocxBodyElement.Paragraph> {
        val out = mutableListOf<DocxBodyElement.Paragraph>()
        val rawLines = rawText.replace("\r\n", "\n").split('\n')

        val paraBuffer = StringBuilder()
        fun flushBuffer() {
            val text = paraBuffer.toString().trim()
            paraBuffer.clear()
            if (text.isEmpty()) return
            val converted = maybeConvertKrutiDev(text, "", convertKrutiDevToUnicode)
            val isDeva = converted.any { it in DEVA_RANGE }
            val font = if (isDeva) "Mangal" else "Calibri"
            out.add(
                DocxBodyElement.Paragraph(
                    runs = listOf(
                        DocxRunSpec(
                            text = converted,
                            fontSizePt = 11f,
                            fontName = font,
                            colorRgbHex = "1E293B"
                        )
                    ),
                    spaceBeforeTwips = 0,
                    spaceAfterTwips = 80,
                    lineSpacingTwips = 276
                )
            )
        }

        for (rawLine in rawLines) {
            val trimmed = rawLine.trim()
            if (trimmed.isEmpty()) {
                flushBuffer()
                continue
            }
            val converted = maybeConvertKrutiDev(trimmed, "", convertKrutiDevToUnicode)
            val bulletMatch = BULLET_PREFIX_REGEX.matchEntire(converted)
            val numberMatch = NUMBER_PREFIX_REGEX.matchEntire(converted)
            val isDeva = converted.any { it in DEVA_RANGE }
            val font = if (isDeva) "Mangal" else "Calibri"

            val looksHeading = converted.length in 3..76 &&
                !converted.endsWith('.') &&
                !converted.endsWith('।') &&
                bulletMatch == null &&
                numberMatch == null &&
                ((converted == converted.uppercase() && converted.count { it.isLetter() } >= 3) ||
                    (converted.endsWith(':') && converted.length <= 40))

            if (looksHeading) {
                flushBuffer()
                out.add(
                    DocxBodyElement.Paragraph(
                        runs = listOf(
                            DocxRunSpec(
                                text = converted,
                                isBold = true,
                                fontSizePt = 13.5f,
                                fontName = font,
                                colorRgbHex = "0F172A"
                            )
                        ),
                        styleId = "Heading2",
                        spaceBeforeTwips = 140,
                        spaceAfterTwips = 60,
                        keepNext = true
                    )
                )
            } else if (bulletMatch != null) {
                flushBuffer()
                out.add(
                    DocxBodyElement.Paragraph(
                        runs = listOf(
                            DocxRunSpec(
                                text = bulletMatch.groupValues[2].trim(),
                                fontSizePt = 11f,
                                fontName = font,
                                colorRgbHex = "1E293B"
                            )
                        ),
                        styleId = "ListParagraph",
                        listType = DocxListType.BULLET,
                        listLevel = 0,
                        spaceBeforeTwips = 0,
                        spaceAfterTwips = 50,
                        lineSpacingTwips = 264
                    )
                )
            } else if (numberMatch != null) {
                flushBuffer()
                out.add(
                    DocxBodyElement.Paragraph(
                        runs = listOf(
                            DocxRunSpec(
                                text = numberMatch.groupValues[2].trim(),
                                fontSizePt = 11f,
                                fontName = font,
                                colorRgbHex = "1E293B"
                            )
                        ),
                        styleId = "ListParagraph",
                        listType = DocxListType.NUMBERED,
                        listLevel = 0,
                        spaceBeforeTwips = 0,
                        spaceAfterTwips = 50,
                        lineSpacingTwips = 264
                    )
                )
            } else {
                if (paraBuffer.isNotEmpty()) {
                    val lastChar = paraBuffer.last()
                    if (lastChar in SENTENCE_END_CHARS && trimmed.length < 48) {
                        flushBuffer()
                    } else {
                        paraBuffer.append(' ')
                    }
                }
                paraBuffer.append(converted)
                if (trimmed.length < 42 && trimmed.last() in SENTENCE_END_CHARS) {
                    flushBuffer()
                }
            }
        }
        flushBuffer()
        return out
    }

    private data class ReadingBand(
        val chunks: List<PdfExtractedChunk>,
        val minX: Float,
        val maxX: Float,
        val regionTopY: Float,
        val columnOrder: Int = 0,
        val isColumnSlice: Boolean = false,
        val allowBorderlessTables: Boolean = true
    )

    /**
     * Detects true 2- or 3-column prose layouts separated by empty vertical gutters,
     * preserving full-width title/header/footer bands and reading left-to-right (or right-to-left for RTL).
     */
    private fun splitIntoReadingOrderBands(
        chunks: List<PdfExtractedChunk>,
        pageWidthPt: Float,
        pageHeightPt: Float,
        tableRegions: List<GridTableRegion>,
        dividerRules: List<PdfGraphicLine>
    ): List<ReadingBand> {
        if (chunks.size < 6 || pageWidthPt < 260f) {
            return listOf(
                ReadingBand(
                    chunks = chunks,
                    minX = chunks.minOf { it.x },
                    maxX = chunks.maxOf { it.right },
                    regionTopY = chunks.minOf { it.y }
                )
            )
        }

        // First find potential vertical gutter X coordinate in the middle zone (28%..72% of page width)
        val rawLines = groupIntoLines(chunks)
        if (rawLines.size < 4) {
            return listOf(
                ReadingBand(
                    chunks = chunks,
                    minX = chunks.minOf { it.x },
                    maxX = chunks.maxOf { it.right },
                    regionTopY = chunks.minOf { it.y }
                )
            )
        }

        // Identify candidate multi-column lines: lines having a clear gap (>= 14pt) in the middle zone
        data class SplitCandidate(val line: PdfLayoutLine, val leftChunks: List<PdfExtractedChunk>, val rightChunks: List<PdfExtractedChunk>, val gapLeft: Float, val gapRight: Float)

        val midMin = pageWidthPt * 0.25f
        val midMax = pageWidthPt * 0.75f
        val pageCenter = pageWidthPt * 0.5f
        val splits = mutableListOf<SplitCandidate>()

        for (line in rawLines) {
            if (line.chunks.size < 2) continue
            val insideTable = tableRegions.any { t -> line.y >= t.top - 4f && line.bottom <= t.bottom + 4f }
            if (insideTable) continue
            var bestGapIdx = -1
            var bestScore = Float.MAX_VALUE
            for (k in 0 until line.chunks.lastIndex) {
                val a = line.chunks[k]
                val b = line.chunks[k + 1]
                val gap = b.x - a.right
                val gapMid = (a.right + b.x) / 2f
                if (gap >= 14f && a.right >= midMin && b.x <= midMax && gapMid in midMin..midMax) {
                    val score = abs(gapMid - pageCenter) - gap * 0.5f
                    if (score < bestScore) {
                        bestScore = score
                        bestGapIdx = k
                    }
                }
            }
            if (bestGapIdx >= 0) {
                val a = line.chunks[bestGapIdx]
                val b = line.chunks[bestGapIdx + 1]
                splits.add(SplitCandidate(line, line.chunks.subList(0, bestGapIdx + 1), line.chunks.subList(bestGapIdx + 1, line.chunks.size), a.right, b.x))
            }
        }

        // True spanning lines are those without a clean interior gutter split
        val splitLineSet = splits.map { it.line }.toHashSet()
        val spanningLines = rawLines.filter { it !in splitLineSet && (it.maxX - it.minX) >= pageWidthPt * 0.62f }
        val nonSpanLines = rawLines.filter { it !in spanningLines }

        // Also count single-column lines strictly on the left or right side of a gutter
        if (splits.size < 3) {
            // Try projecting occupancy onto horizontal buckets in middle 30%..70%
            val bucketSize = 2f
            val numBuckets = (pageWidthPt / bucketSize).toInt().coerceAtLeast(100)
            val occ = IntArray(numBuckets)
            for (line in nonSpanLines) {
                val insideTable = tableRegions.any { t -> line.y >= t.top - 4f && line.bottom <= t.bottom + 4f }
                if (insideTable) continue
                for (c in line.chunks) {
                    val b0 = (c.x / bucketSize).toInt().coerceIn(0, numBuckets - 1)
                    val b1 = (c.right / bucketSize).toInt().coerceIn(0, numBuckets - 1)
                    for (b in b0..b1) occ[b]++
                }
            }
            val startB = (numBuckets * 0.30f).toInt()
            val endB = (numBuckets * 0.70f).toInt()
            var bestRunStart = -1
            var bestRunLen = 0
            var curStart = -1
            var curLen = 0
            for (b in startB..endB) {
                if (occ[b] == 0) {
                    if (curStart == -1) curStart = b
                    curLen++
                    if (curLen > bestRunLen) {
                        bestRunLen = curLen
                        bestRunStart = curStart
                    }
                } else {
                    curStart = -1
                    curLen = 0
                }
            }
            val gutterWidthPt = bestRunLen * bucketSize
            if (gutterWidthPt < 14f || bestRunStart == -1) {
                return listOf(
                    ReadingBand(
                        chunks = chunks,
                        minX = chunks.minOf { it.x },
                        maxX = chunks.maxOf { it.right },
                        regionTopY = chunks.minOf { it.y }
                    )
                )
            }
            val gutterCenter = (bestRunStart + bestRunLen / 2f) * bucketSize
            val candidateChunks = chunks.filter { c ->
                spanningLines.none { s -> abs(s.y - c.y) <= s.height * 0.5f }
            }
            val leftCol = candidateChunks.filter { it.right <= gutterCenter + 4f }
            val rightCol = candidateChunks.filter { it.x >= gutterCenter - 4f }
            if (leftCol.size < 4 || rightCol.size < 4) {
                return listOf(
                    ReadingBand(
                        chunks = chunks,
                        minX = chunks.minOf { it.x },
                        maxX = chunks.maxOf { it.right },
                        regionTopY = chunks.minOf { it.y }
                    )
                )
            }
            val leftWords = leftCol.joinToString(" ") { it.text }.split(Regex("\\s+")).size
            val rightWords = rightCol.joinToString(" ") { it.text }.split(Regex("\\s+")).size
            val leftLineCount = groupIntoLines(leftCol).size
            val rightLineCount = groupIntoLines(rightCol).size
            // Guard against misclassifying a narrow 2-column table as prose columns
            if (leftLineCount < 3 || rightLineCount < 3 || (leftWords < leftLineCount * 2 && rightWords < rightLineCount * 2)) {
                return listOf(
                    ReadingBand(
                        chunks = chunks,
                        minX = chunks.minOf { it.x },
                        maxX = chunks.maxOf { it.right },
                        regionTopY = chunks.minOf { it.y }
                    )
                )
            }

            val topY = min(leftCol.minOf { it.y }, rightCol.minOf { it.y })
            val botY = max(leftCol.maxOf { it.bottom }, rightCol.maxOf { it.bottom })
            val topSpan = chunks.filter { it.bottom <= topY + 2f && it !in leftCol && it !in rightCol }
            val botSpan = chunks.filter { it.y >= botY - 2f && it !in leftCol && it !in rightCol }
            val isRtlPage = containsRtlScript(chunks.joinToString(" ") { it.text })
            val bands = mutableListOf<ReadingBand>()
            if (topSpan.isNotEmpty()) {
                bands.add(ReadingBand(topSpan, topSpan.minOf { it.x }, topSpan.maxOf { it.right }, topSpan.minOf { it.y }))
            }
            val firstCol = if (isRtlPage) rightCol else leftCol
            val secondCol = if (isRtlPage) leftCol else rightCol
            bands.add(ReadingBand(firstCol, firstCol.minOf { it.x }, firstCol.maxOf { it.right }, topY, columnOrder = 1, isColumnSlice = true, allowBorderlessTables = false))
            bands.add(ReadingBand(secondCol, secondCol.minOf { it.x }, secondCol.maxOf { it.right }, topY, columnOrder = 2, isColumnSlice = true, allowBorderlessTables = false))
            if (botSpan.isNotEmpty()) {
                bands.add(ReadingBand(botSpan, botSpan.minOf { it.x }, botSpan.maxOf { it.right }, botSpan.minOf { it.y }))
            }
            return bands
        }

        // Compute consistent gutter from split lines
        val medGapLeft = computeMedian(splits.map { it.gapLeft })
        val medGapRight = computeMedian(splits.map { it.gapRight })
        val gutterWidth = medGapRight - medGapLeft
        if (gutterWidth < 12f) {
            return listOf(
                ReadingBand(
                    chunks = chunks,
                    minX = chunks.minOf { it.x },
                    maxX = chunks.maxOf { it.right },
                    regionTopY = chunks.minOf { it.y }
                )
            )
        }
        val gutterX = (medGapLeft + medGapRight) / 2f

        // Distinguish real 2-column prose from a 2-column borderless table:
        // Prose columns usually contain longer lines (>= 3 words average per side)
        val avgLeftWords = splits.map { it.leftChunks.sumOf { c -> c.text.split(Regex("\\s+")).size } }.average()
        val avgRightWords = splits.map { it.rightChunks.sumOf { c -> c.text.split(Regex("\\s+")).size } }.average()
        if (avgLeftWords < 2.2 && avgRightWords < 2.2) {
            return listOf(
                ReadingBand(
                    chunks = chunks,
                    minX = chunks.minOf { it.x },
                    maxX = chunks.maxOf { it.right },
                    regionTopY = chunks.minOf { it.y }
                )
            )
        }

        val colStartY = splits.minOf { it.line.y } - 2f
        val colEndY = splits.maxOf { it.line.bottom } + 2f

        // Expand slightly to capture short trailing/leading lines belonging to either column
        val topChunks = mutableListOf<PdfExtractedChunk>()
        val midLeft = mutableListOf<PdfExtractedChunk>()
        val midRight = mutableListOf<PdfExtractedChunk>()
        val botChunks = mutableListOf<PdfExtractedChunk>()

        for (c in chunks) {
            val isSpanning = spanningLines.any { s -> abs(s.y - c.y) <= s.height * 0.5f }
            val crossesGutter = c.x < gutterX - 2f && c.right > gutterX + 2f
            if (isSpanning || crossesGutter || c.bottom <= colStartY - 8f) {
                if (c.y >= colEndY) botChunks.add(c) else topChunks.add(c)
            } else if (c.y > colEndY + 12f) {
                botChunks.add(c)
            } else if (c.right <= gutterX + 6f) {
                midLeft.add(c)
            } else {
                midRight.add(c)
            }
        }

        if (midLeft.size < 3 || midRight.size < 3) {
            return listOf(
                ReadingBand(
                    chunks = chunks,
                    minX = chunks.minOf { it.x },
                    maxX = chunks.maxOf { it.right },
                    regionTopY = chunks.minOf { it.y }
                )
            )
        }

        val isRtlPage = containsRtlScript(chunks.joinToString(" ") { it.text })
        val regionTop = min(midLeft.minOf { it.y }, midRight.minOf { it.y })
        val bands = mutableListOf<ReadingBand>()
        if (topChunks.isNotEmpty()) {
            bands.add(ReadingBand(topChunks, topChunks.minOf { it.x }, topChunks.maxOf { it.right }, topChunks.minOf { it.y }))
        }
        val firstCol = if (isRtlPage) midRight else midLeft
        val secondCol = if (isRtlPage) midLeft else midRight
        bands.add(ReadingBand(firstCol, firstCol.minOf { it.x }, firstCol.maxOf { it.right }, regionTop, columnOrder = 1, isColumnSlice = true, allowBorderlessTables = false))
        bands.add(ReadingBand(secondCol, secondCol.minOf { it.x }, secondCol.maxOf { it.right }, regionTop, columnOrder = 2, isColumnSlice = true, allowBorderlessTables = false))
        if (botChunks.isNotEmpty()) {
            bands.add(ReadingBand(botChunks, botChunks.minOf { it.x }, botChunks.maxOf { it.right }, botChunks.minOf { it.y }))
        }
        return bands
    }

    internal fun groupIntoLines(chunks: List<PdfExtractedChunk>): List<PdfLayoutLine> {
        val sorted = chunks.sortedWith(compareBy<PdfExtractedChunk> { it.y }.thenBy { it.x })
        val groups = mutableListOf<MutableList<PdfExtractedChunk>>()
        for (chunk in sorted) {
            val lastGroup = groups.lastOrNull()
            if (lastGroup == null) {
                groups.add(mutableListOf(chunk))
            } else {
                val refY = lastGroup.first().y
                val refH = max(lastGroup.first().height, chunk.height).coerceAtLeast(6f)
                val tolerance = refH * 0.52f
                if (abs(chunk.y - refY) <= tolerance) {
                    lastGroup.add(chunk)
                } else {
                    groups.add(mutableListOf(chunk))
                }
            }
        }
        return groups.map { group ->
            val ordered = group.sortedBy { it.x }
            PdfLayoutLine(
                y = ordered.minOf { it.y },
                height = ordered.maxOf { it.height }.coerceAtLeast(8f),
                chunks = ordered
            )
        }
    }

    /**
     * Stage A: Real PDF gridline-based table detector using horizontal & vertical vector strokes.
     * Supports empty cells, multi-line wrapped cells, shaded headers, and exact border colors.
     */
    private fun detectGridlineTables(
        chunks: List<PdfExtractedChunk>,
        lines: List<PdfGraphicLine>,
        fillRects: List<PdfGraphicRect>,
        printableWidthPt: Float,
        convertKrutiDevToUnicode: Boolean
    ): List<Pair<GridTableRegion, Set<Int>>> {
        val hLines = lines.filter { it.isHorizontal && (it.maxX - it.minX) >= 36f }
        val vLines = lines.filter { it.isVertical && (it.maxY - it.minY) >= 14f }
        if (hLines.size < 3 || vLines.size < 3) return emptyList()

        // Cluster horizontal lines into connected Y bands where vertical lines link them
        val hCoords = clusterCoords(hLines.map { it.midY }, tolerance = 3.5f)
        val vCoords = clusterCoords(vLines.map { it.midX }, tolerance = 3.5f)
        if (hCoords.size < 3 || vCoords.size < 3) return emptyList()

        // Group hLines belonging to contiguous grid blocks (gap <= 140pt with overlapping vLines)
        data class RawGrid(val rowYs: List<Float>, val colXs: List<Float>, val borderColor: String)

        val grids = mutableListOf<RawGrid>()
        var rStart = 0
        while (rStart < hCoords.size - 1) {
            var rEnd = rStart
            val blockHLines = mutableListOf<PdfGraphicLine>()
            while (rEnd < hCoords.size) {
                val y = hCoords[rEnd]
                val atY = hLines.filter { abs(it.midY - y) <= 4.0f }
                if (atY.isEmpty()) break
                if (rEnd > rStart) {
                    val prevY = hCoords[rEnd - 1]
                    val minXSpan = blockHLines.minOf { it.minX }
                    val maxXSpan = blockHLines.maxOf { it.maxX }
                    val bridged = vLines.any { vl ->
                        vl.midX in (minXSpan - 4f)..(maxXSpan + 4f) &&
                            vl.minY <= prevY + 6f && vl.maxY >= y - 6f
                    }
                    if (!bridged) break
                }
                blockHLines.addAll(atY)
                rEnd++
            }
            val blockRowYs = hCoords.subList(rStart, rEnd)
            if (blockRowYs.size >= 3) {
                val topY = blockRowYs.first()
                val botY = blockRowYs.last()
                val minX = blockHLines.minOf { it.minX }
                val maxX = blockHLines.maxOf { it.maxX }
                val blockVLines = vLines.filter { vl ->
                    vl.midX in (minX - 5f)..(maxX + 5f) &&
                        vl.maxY >= topY + 6f && vl.minY <= botY - 6f
                }
                val blockColXs = clusterCoords(blockVLines.map { it.midX }, tolerance = 3.5f)
                if (blockColXs.size >= 3 && blockColXs.size <= 13) {
                    val borderHex = blockHLines
                        .map { it.strokeRgbHex }
                        .groupingBy { it }
                        .eachCount()
                        .maxByOrNull { it.value }
                        ?.key ?: "64748B"
                    grids.add(RawGrid(blockRowYs.toList(), blockColXs, borderHex))
                }
            }
            rStart = max(rStart + 1, rEnd)
        }

        val results = mutableListOf<Pair<GridTableRegion, Set<Int>>>()
        val claimedChunks = HashSet<Int>()

        for (grid in grids) {
            val rowCount = grid.rowYs.size - 1
            val colCount = grid.colXs.size - 1
            if (rowCount < 2 || colCount < 2) continue

            val tLeft = grid.colXs.first()
            val tRight = grid.colXs.last()
            val tTop = grid.rowYs.first()
            val tBottom = grid.rowYs.last()

            // Determine exact presence of vertical & horizontal ruling lines for merged-cell detection
            val tableVLines = lines.filter { vl ->
                vl.isVertical && vl.midX in (tLeft - 5f)..(tRight + 5f) &&
                    vl.maxY >= tTop + 2f && vl.minY <= tBottom - 2f
            }
            val tableHLines = lines.filter { hl ->
                hl.isHorizontal && hl.midY in (tTop - 5f)..(tBottom + 5f) &&
                    hl.maxX >= tLeft + 2f && hl.minX <= tRight - 2f
            }

            fun hasVBorder(row: Int, colLineIdx: Int): Boolean {
                if (colLineIdx == 0 || colLineIdx == colCount) return true
                val x = grid.colXs[colLineIdx]
                val y0 = grid.rowYs[row]
                val y1 = grid.rowYs[row + 1]
                val rowH = (y1 - y0).coerceAtLeast(4f)
                return tableVLines.any { vl ->
                    abs(vl.midX - x) <= 4.5f &&
                        (min(vl.maxY, y1) - max(vl.minY, y0)) >= rowH * 0.55f
                }
            }

            fun hasHBorder(rowLineIdx: Int, col: Int): Boolean {
                if (rowLineIdx == 0 || rowLineIdx == rowCount) return true
                val y = grid.rowYs[rowLineIdx]
                val x0 = grid.colXs[col]
                val x1 = grid.colXs[col + 1]
                val colW = (x1 - x0).coerceAtLeast(4f)
                return tableHLines.any { hl ->
                    abs(hl.midY - y) <= 4.5f &&
                        (min(hl.maxX, x1) - max(hl.minX, x0)) >= colW * 0.55f
                }
            }

            // Compute gridSpan (horizontal merges) for every row
            val rowSpans = Array(rowCount) { mutableListOf<IntRange>() }
            for (r in 0 until rowCount) {
                var c = 0
                while (c < colCount) {
                    var spanEnd = c
                    while (spanEnd + 1 < colCount && !hasVBorder(r, spanEnd + 1)) {
                        spanEnd++
                    }
                    rowSpans[r].add(c..spanEnd)
                    c = spanEnd + 1
                }
            }

            // Compute vMerge ("restart" / "continue") when matching spans lack a horizontal stroke between rows
            val spanKeyToAnchor = HashMap<Pair<Int, IntRange>, Pair<Int, IntRange>>() // (r, span) -> anchor (r, span)
            val vMergeMap = HashMap<Pair<Int, IntRange>, String>()
            for (r in 0 until rowCount) {
                for (span in rowSpans[r]) {
                    if (r == 0) {
                        spanKeyToAnchor[r to span] = r to span
                        continue
                    }
                    val prevSameSpan = rowSpans[r - 1].firstOrNull { it == span }
                    val mergedUp = prevSameSpan != null && span.all { col -> !hasHBorder(r, col) }
                    if (mergedUp) {
                        val anchor = spanKeyToAnchor[(r - 1) to prevSameSpan] ?: ((r - 1) to prevSameSpan)
                        spanKeyToAnchor[r to span] = anchor
                        vMergeMap[anchor] = "restart"
                        vMergeMap[r to span] = "continue"
                    } else {
                        spanKeyToAnchor[r to span] = r to span
                    }
                }
            }

            val usedHere = HashSet<Int>()
            val anchorChunks = HashMap<Pair<Int, IntRange>, MutableList<PdfExtractedChunk>>()

            for (cIdx in chunks.indices) {
                if (cIdx in claimedChunks) continue
                val c = chunks[cIdx]
                if (c.centerX !in (tLeft - 2f)..(tRight + 2f) || c.centerY !in (tTop - 2f)..(tBottom + 2f)) continue
                val rIdx = (0 until rowCount).firstOrNull { r ->
                    c.centerY in (grid.rowYs[r] - 1.5f)..(grid.rowYs[r + 1] + 1.5f)
                } ?: continue
                val colIdx = (0 until colCount).firstOrNull { col ->
                    c.centerX in (grid.colXs[col] - 1.5f)..(grid.colXs[col + 1] + 1.5f)
                } ?: continue
                val span = rowSpans[rIdx].firstOrNull { colIdx in it } ?: continue
                val anchor = spanKeyToAnchor[rIdx to span] ?: (rIdx to span)
                anchorChunks.getOrPut(anchor) { mutableListOf() }.add(c)
                usedHere.add(cIdx)
            }

            // Skip empty decorative grids with fewer than 2 populated cells
            val populatedCells = anchorChunks.values.count { it.isNotEmpty() }
            if (populatedCells < 2) continue

            claimedChunks.addAll(usedHere)

            val totalTwips = (printableWidthPt * 20f).toInt().coerceIn(2880, 14400)
            val colWidthsTwips = normalizeColWidthsTwips(
                rawWidths = (0 until colCount).map { col ->
                    (grid.colXs[col + 1] - grid.colXs[col]).coerceAtLeast(12f)
                },
                targetTotalTwips = totalTwips
            )

            val borderSpec = DocxBorderSpec(colorRgbHex = grid.borderColor, sizeEighthsPt = 4)
            val docRows = (0 until rowCount).map { rIdx ->
                val yTop = grid.rowYs[rIdx]
                val yBot = grid.rowYs[rIdx + 1]
                val isHeader = rIdx == 0
                val cells = rowSpans[rIdx].map { span ->
                    val xLeft = grid.colXs[span.first]
                    val xRight = grid.colXs[span.last + 1]
                    val vMergeVal = vMergeMap[rIdx to span]
                    val isContinue = vMergeVal == "continue"

                    val cellFill = fillRects.firstOrNull { rect ->
                        val cx = (xLeft + xRight) / 2f
                        val cy = (yTop + yBot) / 2f
                        cx in rect.x..rect.right && cy in rect.y..rect.bottom &&
                            rect.width >= (xRight - xLeft) * 0.6f &&
                            rect.height >= (yBot - yTop) * 0.6f
                    }?.fillRgbHex

                    val cellParas = if (isContinue) {
                        listOf(
                            DocxBodyElement.Paragraph(
                                runs = emptyList(),
                                spaceBeforeTwips = 0,
                                spaceAfterTwips = 0,
                                lineSpacingTwips = 240
                            )
                        )
                    } else {
                        val cellChunks = anchorChunks[rIdx to span].orEmpty()
                        val cellLines = if (cellChunks.isNotEmpty()) groupIntoLines(cellChunks) else emptyList()
                        if (cellLines.isEmpty()) {
                            listOf(
                                DocxBodyElement.Paragraph(
                                    runs = emptyList(),
                                    spaceBeforeTwips = 0,
                                    spaceAfterTwips = 0,
                                    lineSpacingTwips = 240
                                )
                            )
                        } else {
                            val mergedRuns = mutableListOf<DocxRunSpec>()
                            cellLines.forEachIndexed { li, cl ->
                                if (li > 0 && mergedRuns.isNotEmpty()) {
                                    mergedRuns.add(DocxRunSpec(text = "\n"))
                                }
                                mergedRuns.addAll(
                                    mergeAdjacentRuns(
                                        chunks = cl.chunks,
                                        convertKrutiDevToUnicode = convertKrutiDevToUnicode,
                                        forceBold = isHeader && cellFill != null
                                    )
                                )
                            }
                            val plain = mergedRuns.joinToString("") { it.text }.trim()
                            val isRtlCell = containsRtlScript(plain)
                            val cellAlign = when {
                                isRtlCell -> DocxAlign.RIGHT
                                isNumericText(plain) -> DocxAlign.RIGHT
                                (isHeader || span.count() > 1) && plain.length <= 36 -> DocxAlign.CENTER
                                else -> DocxAlign.LEFT
                            }
                            listOf(
                                DocxBodyElement.Paragraph(
                                    runs = mergedRuns,
                                    align = cellAlign,
                                    spaceBeforeTwips = 0,
                                    spaceAfterTwips = 0,
                                    lineSpacingTwips = 240,
                                    isRtl = isRtlCell
                                )
                            )
                        }
                    }

                    val topBdr = if (isContinue) null else if (span.any { hasHBorder(rIdx, it) }) borderSpec else null
                    val botBdr = if (vMergeVal == "restart" || (rIdx + 1 < rowCount && rowSpans[rIdx + 1].any { it == span && vMergeMap[(rIdx + 1) to it] == "continue" })) {
                        null
                    } else {
                        if (span.any { hasHBorder(rIdx + 1, it) }) borderSpec else null
                    }
                    val leftBdr = if (hasVBorder(rIdx, span.first)) borderSpec else null
                    val rightBdr = if (hasVBorder(rIdx, span.last + 1)) borderSpec else null

                    DocxTableCellSpec(
                        paragraphs = cellParas,
                        bgRgbHex = cellFill,
                        gridSpan = span.count(),
                        vMerge = vMergeVal,
                        vAlign = if (isHeader || vMergeVal == "restart") "center" else "top",
                        borders = DocxCellBorders(
                            top = topBdr,
                            bottom = botBdr,
                            left = leftBdr,
                            right = rightBdr
                        )
                    )
                }
                DocxTableRowSpec(
                    cells = cells,
                    isHeader = isHeader,
                    minHeightTwips = ((yBot - yTop) * 16f).toInt().coerceIn(220, 1200)
                )
            }

            val table = DocxBodyElement.Table(
                rows = docRows,
                colWidthsTwips = colWidthsTwips,
                borderColorRgbHex = grid.borderColor,
                borderless = false,
                cellPadVertTwips = 50,
                cellPadHorizTwips = 75
            )
            results.add(GridTableRegion(tLeft, tTop, tRight, tBottom, table) to usedHere)
        }
        return results
    }

    private data class TableReadResult(val table: DocxBodyElement.Table, val nextIndex: Int)

    private fun splitLineIntoSegments(line: PdfLayoutLine): List<List<PdfExtractedChunk>> {
        if (line.chunks.size < 2) return listOf(line.chunks)
        val cells = mutableListOf<MutableList<PdfExtractedChunk>>()
        val current = mutableListOf(line.chunks.first())
        val gapThreshold = max(14f, line.avgFontSizePt * 1.4f)
        for (idx in 1 until line.chunks.size) {
            val prev = line.chunks[idx - 1]
            val next = line.chunks[idx]
            val gap = next.x - prev.right
            if (gap >= gapThreshold) {
                cells.add(current.toMutableList())
                current.clear()
            }
            current.add(next)
        }
        if (current.isNotEmpty()) cells.add(current)
        return cells
    }

    /**
     * Stage B: Borderless whitespace-aligned table detector using X-interval column projection.
     * Properly handles empty cells without shifting subsequent columns left!
     */
    private fun tryReadBorderlessTable(
        lines: List<PdfLayoutLine>,
        startIndex: Int,
        tableContentWidthPt: Float,
        sourceSpanPt: Float,
        fillRects: List<PdfGraphicRect>,
        convertKrutiDevToUnicode: Boolean
    ): TableReadResult? {
        val candidateLines = mutableListOf<Pair<PdfLayoutLine, List<List<PdfExtractedChunk>>>>()
        var j = startIndex
        while (j < lines.size) {
            val segs = splitLineIntoSegments(lines[j])
            if (segs.size < 2) break
            if (j > startIndex) {
                val prev = lines[j - 1]
                val gapY = lines[j].y - prev.bottom
                if (gapY > max(26f, prev.height * 2.2f)) break
            }
            candidateLines.add(lines[j] to segs)
            j++
        }

        if (candidateLines.size < 2) return null

        val segCounts = candidateLines.map { it.second.size }
        val dominantCols = segCounts.groupingBy { it }.eachCount().maxByOrNull { it.value }?.key ?: return null
        if (dominantCols < 2 || dominantCols > 10) return null

        val matchingRows = candidateLines.filter { it.second.size == dominantCols }
        if (matchingRows.size < 2) return null

        // Build column X-band intervals from dominant rows
        val colStarts = (0 until dominantCols).map { c ->
            matchingRows.map { it.second[c].first().x }.average().toFloat()
        }
        val colMaxDrift = (0 until dominantCols).maxOf { c ->
            val xs = matchingRows.map { it.second[c].first().x }
            (xs.maxOrNull() ?: 0f) - (xs.minOrNull() ?: 0f)
        }
        if (colMaxDrift > sourceSpanPt * 0.14f && matchingRows.size < 3) return null

        val colMinX = colStarts.first()
        val colMaxX = candidateLines.maxOf { it.second.last().last().right }.coerceAtLeast(colMinX + 120f)
        val colBands = (0 until dominantCols).map { c ->
            val start = if (c == 0) colMinX - 8f else (colStarts[c - 1] + colStarts[c]) / 2f
            val end = if (c == dominantCols - 1) colMaxX + 8f else (colStarts[c] + colStarts[c + 1]) / 2f
            start to end
        }

        // Keep consecutive rows whose segments map cleanly into the column bands
        val effectiveRows = mutableListOf<PdfLayoutLine>()
        for ((line, segs) in candidateLines) {
            if (segs.size in (dominantCols - 1)..(dominantCols + 1)) {
                effectiveRows.add(line)
            } else {
                break
            }
        }
        if (effectiveRows.size < 2) return null

        val totalTwips = (tableContentWidthPt * 20f).toInt().coerceIn(2880, 14400)
        val colWidthsTwips = normalizeColWidthsTwips(
            rawWidths = (0 until dominantCols).map { c ->
                val start = colStarts[c]
                val end = if (c < dominantCols - 1) colStarts[c + 1] else colMaxX
                (end - start).coerceAtLeast(16f)
            },
            targetTotalTwips = totalTwips
        )

        val docRows = effectiveRows.mapIndexed { rowIdx, line ->
            val isHeader = rowIdx == 0
            val buckets = Array(dominantCols) { mutableListOf<PdfExtractedChunk>() }
            for (chunk in line.chunks) {
                val bandIdx = colBands.indexOfFirst { (s, e) -> chunk.centerX in s..e }
                    .takeIf { it >= 0 }
                    ?: (dominantCols - 1)
                buckets[bandIdx].add(chunk)
            }

            val rowFill = fillRects.firstOrNull { r ->
                line.y >= r.y - 5f && line.bottom <= r.bottom + 5f &&
                    r.width >= (colMaxX - colMinX) * 0.7f
            }?.fillRgbHex

            val cells = (0 until dominantCols).map { colIdx ->
                val cellRuns = mergeAdjacentRuns(
                    chunks = buckets[colIdx],
                    convertKrutiDevToUnicode = convertKrutiDevToUnicode,
                    forceBold = isHeader
                )
                val plain = cellRuns.joinToString("") { it.text }.trim()
                val cellAlign = when {
                    isNumericText(plain) -> DocxAlign.RIGHT
                    isHeader && plain.length <= 24 -> DocxAlign.CENTER
                    else -> DocxAlign.LEFT
                }
                DocxTableCellSpec(
                    paragraphs = listOf(
                        DocxBodyElement.Paragraph(
                            runs = cellRuns,
                            align = cellAlign,
                            spaceBeforeTwips = 0,
                            spaceAfterTwips = 0,
                            lineSpacingTwips = 240
                        )
                    ),
                    bgRgbHex = rowFill ?: if (isHeader) "EFF6FF" else if (rowIdx % 2 == 0) "F8FAFC" else null
                )
            }
            DocxTableRowSpec(cells = cells, isHeader = isHeader)
        }

        return TableReadResult(
            table = DocxBodyElement.Table(
                rows = docRows,
                colWidthsTwips = colWidthsTwips,
                borderColorRgbHex = "CBD5E1",
                borderless = false,
                cellPadVertTwips = 55,
                cellPadHorizTwips = 80
            ),
            nextIndex = startIndex + effectiveRows.size
        )
    }

    /**
     * Decides whether consecutive visual PDF lines belong to the SAME flowing Word paragraph.
     */
    private fun shouldMergeIntoSameParagraph(
        firstLineOfPara: PdfLayoutLine,
        prevLine: PdfLayoutLine,
        currLine: PdfLayoutLine,
        medianSize: Float,
        leftMargin: Float,
        rightEdge: Float,
        pageWidthPt: Float
    ): Boolean {
        val prevText = prevLine.fullText
        val currText = currLine.fullText
        if (prevText.isEmpty() || currText.isEmpty()) return false

        // Never merge list starts into previous paragraph
        if (BULLET_PREFIX_REGEX.matches(currText) || NUMBER_PREFIX_REGEX.matches(currText)) return false

        // Keep short list items separate from following non-wrapping lines
        val prevIsListStart = BULLET_PREFIX_REGEX.matches(firstLineOfPara.fullText) ||
            NUMBER_PREFIX_REGEX.matches(firstLineOfPara.fullText)
        val availWidthEarly = (rightEdge - leftMargin).coerceAtLeast(180f)
        val prevFillEarly = (prevLine.maxX - leftMargin) / availWidthEarly
        if (prevIsListStart && prevFillEarly < 0.72f) return false

        // Never merge across standalone hyperlink / color boundaries
        val prevHasLink = prevLine.chunks.any { !it.hyperlinkUrl.isNullOrBlank() }
        val currAllLink = currLine.chunks.isNotEmpty() && currLine.chunks.all { !it.hyperlinkUrl.isNullOrBlank() }
        if (!prevHasLink && currAllLink) return false
        val prevColor = prevLine.primaryColorHex
        val currColor = currLine.primaryColorHex
        if (prevColor != null && currColor != null && prevColor != currColor && prevFillEarly < 0.78f) return false

        // Never merge across font-size changes (e.g., heading -> body)
        val sizeRatio = max(prevLine.avgFontSizePt, currLine.avgFontSizePt) /
            min(prevLine.avgFontSizePt, currLine.avgFontSizePt).coerceAtLeast(1f)
        if (sizeRatio > 1.18f) return false

        // Vertical line spacing must look like normal leading, not a paragraph break
        val refH = max(prevLine.height, currLine.height).coerceAtLeast(8f)
        val verticalGap = currLine.y - prevLine.bottom
        if (verticalGap > refH * 1.45f || verticalGap < -refH * 0.4f) return false

        // Don't merge a single bold short heading line with body text
        val prevAllBold = prevLine.chunks.isNotEmpty() && prevLine.chunks.all { it.isBold }
        val currAllBold = currLine.chunks.isNotEmpty() && currLine.chunks.all { it.isBold }
        if (prevAllBold != currAllBold && prevText.length < 65) return false

        // Check alignment compatibility
        val prevAlign = estimateLineAlign(prevLine, leftMargin, rightEdge, pageWidthPt)
        val currAlign = estimateLineAlign(currLine, leftMargin, rightEdge, pageWidthPt)
        if (prevAlign == DocxAlign.CENTER && currAlign != DocxAlign.CENTER) return false
        if (prevAlign != DocxAlign.CENTER && currAlign == DocxAlign.CENTER) return false
        if (prevAlign == DocxAlign.RIGHT && currAlign != DocxAlign.RIGHT) return false

        // Allow first-line indent on first line of a paragraph (curr aligns slightly left of prev)
        val leftDiff = abs(currLine.minX - prevLine.minX)
        val isFirstLineIndentContinuation = currLine.minX < firstLineOfPara.minX &&
            (firstLineOfPara.minX - currLine.minX) in 8f..48f
        if (prevAlign == DocxAlign.LEFT && leftDiff > 22f && !isFirstLineIndentContinuation) return false

        // Keep short centered headings separate if previous ended sentence
        val availableWidth = (rightEdge - leftMargin).coerceAtLeast(180f)
        val prevFillRatio = (prevLine.maxX - leftMargin) / availableWidth
        val prevEndedSentence = prevText.last() in SENTENCE_END_CHARS
        if (prevEndedSentence && prevFillRatio < 0.72f) return false

        // Keep standalone big headings compact unless clearly wrapped
        if (prevLine.avgFontSizePt >= medianSize * 1.38f && prevFillRatio < 0.65f) return false

        return true
    }

    private fun buildParagraphFromLines(
        paraLines: List<PdfLayoutLine>,
        medianSize: Float,
        leftMargin: Float,
        rightEdge: Float,
        pageWidthPt: Float,
        gapBeforePt: Float,
        enclosingBoxBgHex: String?,
        bottomRuleColorHex: String?,
        bottomRuleSizeEighths: Int,
        convertKrutiDevToUnicode: Boolean
    ): DocxBodyElement.Paragraph {
        // Merge chunks across wrapped lines with spaces
        val allRuns = mutableListOf<DocxRunSpec>()
        paraLines.forEachIndexed { lineIdx, line ->
            val lineRuns = mergeAdjacentRuns(line.chunks, convertKrutiDevToUnicode)
            if (lineIdx > 0 && allRuns.isNotEmpty() && lineRuns.isNotEmpty()) {
                val last = allRuns.last()
                val first = lineRuns.first()
                // Handle hyphenated word breaks cleanly
                if (last.text.endsWith("-") && first.text.firstOrNull()?.isLowerCase() == true) {
                    allRuns[allRuns.lastIndex] = last.copy(text = last.text.dropLast(1))
                } else if (!last.text.endsWith(' ') && !first.text.startsWith(' ')) {
                    allRuns[allRuns.lastIndex] = last.copy(text = last.text + " ")
                }
            }
            allRuns.addAll(lineRuns)
        }

        val mergedRuns = coalesceRuns(allRuns)
        val joinedText = mergedRuns.joinToString("") { it.text }.trim()
        val avgSize = paraLines.map { it.avgFontSizePt }.average().toFloat()
        val allBold = mergedRuns.isNotEmpty() && mergedRuns.all { it.isBold }

        // Detect real bullet or numbered list items
        val bulletMatch = BULLET_PREFIX_REGEX.matchEntire(joinedText)
        val numberMatch = if (bulletMatch == null) NUMBER_PREFIX_REGEX.matchEntire(joinedText) else null
        val listType = when {
            bulletMatch != null -> DocxListType.BULLET
            numberMatch != null -> DocxListType.NUMBERED
            else -> null
        }

        val finalRuns = when {
            bulletMatch != null -> stripLeadingToken(mergedRuns, bulletMatch.groupValues[1].length)
            numberMatch != null -> stripLeadingToken(mergedRuns, numberMatch.groupValues[1].length)
            else -> mergedRuns
        }

        val headingStyle = when {
            listType != null -> null
            avgSize >= medianSize * 1.42f && joinedText.length <= 140 -> "Heading1"
            avgSize >= medianSize * 1.20f && joinedText.length <= 160 -> "Heading2"
            allBold && avgSize >= medianSize * 1.04f && joinedText.length in 2..100 && !joinedText.endsWith('.') -> "Heading3"
            else -> null
        }

        val firstLine = paraLines.first()
        val bodyLeft = paraLines.minOf { it.minX }
        val bodyRight = paraLines.maxOf { it.maxX }
        val leftSpace = (bodyLeft - leftMargin).coerceAtLeast(0f)
        val rightSpace = (rightEdge - bodyRight).coerceAtLeast(0f)
        val isRtlPara = containsRtlScript(joinedText)
        val listLevel = if (listType != null) {
            when {
                leftSpace >= 44f -> 2
                leftSpace >= 20f -> 1
                else -> 0
            }
        } else 0
        val align = when {
            isRtlPara -> {
                val est = estimateLineAlign(firstLine, leftMargin, rightEdge, pageWidthPt)
                if (est == DocxAlign.CENTER) DocxAlign.CENTER else DocxAlign.RIGHT
            }
            paraLines.size >= 2 && estimateLineAlign(firstLine, leftMargin, rightEdge, pageWidthPt) == DocxAlign.LEFT &&
                paraLines.dropLast(1).all { (it.maxX - leftMargin) / (rightEdge - leftMargin).coerceAtLeast(180f) >= 0.84f } &&
                headingStyle == null && listType == null -> DocxAlign.JUSTIFY
            else -> estimateLineAlign(firstLine, leftMargin, rightEdge, pageWidthPt)
        }

        val firstLineIndentTwips = if (
            listType == null &&
            align != DocxAlign.CENTER &&
            paraLines.size >= 2 &&
            firstLine.minX - bodyLeft > 8f
        ) {
            min(900, ((firstLine.minX - bodyLeft) * 18f).toInt())
        } else {
            0
        }

        val indentLeftTwips = when {
            listType != null -> 540 + (listLevel * 360)
            align == DocxAlign.LEFT && leftSpace > 16f -> min(1800, (leftSpace * 18f).toInt())
            else -> 0
        }

        val indentRightTwips = if (listType == null && align == DocxAlign.LEFT && paraLines.size >= 2 && rightSpace > 24f && rightSpace < pageWidthPt * 0.35f) {
            min(1800, (rightSpace * 16f).toInt())
        } else 0

        // Compute true proportional line spacing from PDF vertical leading
        val lineSpacingTwips = if (paraLines.size >= 2) {
            val leadings = (1 until paraLines.size).map { idx ->
                (paraLines[idx].y - paraLines[idx - 1].y).coerceAtLeast(avgSize)
            }
            val avgLeading = leadings.average().toFloat()
            val ratio = (avgLeading / avgSize.coerceAtLeast(7f)).coerceIn(1.0f, 2.0f)
            (ratio * 240f).roundToInt().coerceIn(240, 480)
        } else {
            264
        }

        val spaceBeforeTwips = when {
            headingStyle == "Heading1" -> 180
            headingStyle == "Heading2" -> 140
            gapBeforePt > firstLine.height * 0.85f -> ((gapBeforePt - firstLine.height * 0.35f) * 16f).toInt().coerceIn(60, 360)
            else -> 0
        }

        val spaceAfterTwips = when {
            headingStyle != null -> 70
            listType != null -> 45
            bottomRuleColorHex != null -> 90
            else -> 65
        }

        return DocxBodyElement.Paragraph(
            runs = finalRuns,
            align = align,
            styleId = headingStyle ?: if (listType != null) "ListParagraph" else null,
            spaceBeforeTwips = spaceBeforeTwips,
            spaceAfterTwips = spaceAfterTwips,
            lineSpacingTwips = lineSpacingTwips,
            indentLeftTwips = indentLeftTwips,
            indentRightTwips = indentRightTwips,
            firstLineIndentTwips = if (listType != null) -270 else firstLineIndentTwips,
            bgRgbHex = enclosingBoxBgHex,
            bottomBorderRgbHex = bottomRuleColorHex,
            bottomBorderSizeEighthsPt = bottomRuleSizeEighths,
            listType = listType,
            listLevel = listLevel,
            keepNext = headingStyle != null,
            isRtl = isRtlPara
        )
    }

    private fun estimateLineAlign(
        line: PdfLayoutLine,
        leftMargin: Float,
        rightEdge: Float,
        pageWidthPt: Float
    ): DocxAlign {
        val leftSpace = (line.minX - leftMargin).coerceAtLeast(0f)
        val rightSpace = (rightEdge - line.maxX).coerceAtLeast(0f)
        val lineSpan = (line.maxX - line.minX).coerceAtLeast(1f)
        return when {
            lineSpan < pageWidthPt * 0.72f && abs(leftSpace - rightSpace) < pageWidthPt * 0.08f && leftSpace > pageWidthPt * 0.08f -> DocxAlign.CENTER
            lineSpan < pageWidthPt * 0.50f && leftSpace > pageWidthPt * 0.38f && rightSpace < pageWidthPt * 0.14f -> DocxAlign.RIGHT
            else -> DocxAlign.LEFT
        }
    }

    private fun stripLeadingToken(runs: List<DocxRunSpec>, prefixLen: Int): List<DocxRunSpec> {
        var remaining = prefixLen
        val out = mutableListOf<DocxRunSpec>()
        var skippingLeadingSpaces = false
        for (run in runs) {
            if (remaining > 0) {
                if (run.text.length <= remaining) {
                    remaining -= run.text.length
                    if (remaining == 0) skippingLeadingSpaces = true
                    continue
                } else {
                    val tail = run.text.substring(remaining).trimStart()
                    remaining = 0
                    skippingLeadingSpaces = false
                    if (tail.isNotEmpty()) out.add(run.copy(text = tail))
                }
            } else if (skippingLeadingSpaces) {
                val tail = run.text.trimStart()
                if (tail.isNotEmpty()) {
                    skippingLeadingSpaces = false
                    out.add(run.copy(text = tail))
                }
            } else {
                out.add(run)
            }
        }
        return if (out.isEmpty()) runs else out
    }

    private fun mergeAdjacentRuns(
        chunks: List<PdfExtractedChunk>,
        convertKrutiDevToUnicode: Boolean,
        forceBold: Boolean = false
    ): List<DocxRunSpec> {
        if (chunks.isEmpty()) return emptyList()
        val rawRuns = chunks.mapIndexed { idx, chunk ->
            val converted = maybeConvertKrutiDev(chunk.text, chunk.fontName, convertKrutiDevToUnicode)
            val isDeva = converted.any { it in DEVA_RANGE }
            val isRtl = containsRtlScript(converted)
            val needsSpace = if (idx > 0) {
                val prev = chunks[idx - 1]
                val gap = chunk.x - prev.right
                gap > chunk.fontSizePt * 0.16f || (!prev.text.endsWith(' ') && !chunk.text.startsWith(' '))
            } else {
                false
            }
            val textWithGap = if (needsSpace) " $converted" else converted
            val effUrl = chunk.hyperlinkUrl ?: autoLinkifyToken(converted)
            DocxRunSpec(
                text = textWithGap,
                isBold = forceBold || chunk.isBold,
                isItalic = chunk.isItalic,
                isUnderline = chunk.isUnderline,
                isStrike = chunk.isStrike,
                fontSizePt = chunk.fontSizePt.coerceIn(7f, 64f),
                fontName = mapPdfFontToWordFont(chunk.fontName, isDeva, isRtl),
                colorRgbHex = chunk.colorRgbHex ?: "1E293B",
                bgRgbHex = chunk.bgRgbHex,
                hyperlinkUrl = effUrl,
                verticalAlign = chunk.verticalAlign,
                isRtl = isRtl
            )
        }
        return coalesceRuns(rawRuns)
    }

    private fun mapPdfFontToWordFont(rawFontName: String, isDeva: Boolean, isRtl: Boolean): String {
        if (isDeva) return "Mangal"
        if (isRtl) return "Noto Sans Arabic"
        val lower = rawFontName.lowercase()
        return when {
            lower.contains("georgia") -> "Georgia"
            lower.contains("cambria") -> "Cambria"
            lower.contains("times") || lower.contains("roman") || lower.contains("garamond") || lower.contains("serif") -> "Times New Roman"
            lower.contains("courier") || lower.contains("mono") || lower.contains("consolas") -> "Courier New"
            lower.contains("verdana") -> "Verdana"
            lower.contains("tahoma") -> "Tahoma"
            lower.contains("arial") -> "Arial"
            lower.contains("helvetica") -> "Helvetica"
            else -> "Calibri"
        }
    }

    private fun coalesceRuns(runs: List<DocxRunSpec>): List<DocxRunSpec> {
        val merged = mutableListOf<DocxRunSpec>()
        for (run in runs) {
            if (run.text.isEmpty()) continue
            val last = merged.lastOrNull()
            if (last != null &&
                last.isBold == run.isBold &&
                last.isItalic == run.isItalic &&
                last.isUnderline == run.isUnderline &&
                last.isStrike == run.isStrike &&
                last.fontName == run.fontName &&
                last.colorRgbHex == run.colorRgbHex &&
                last.bgRgbHex == run.bgRgbHex &&
                last.hyperlinkUrl == run.hyperlinkUrl &&
                last.verticalAlign == run.verticalAlign &&
                last.isRtl == run.isRtl &&
                abs((last.fontSizePt ?: 11f) - (run.fontSizePt ?: 11f)) < 0.7f
            ) {
                merged[merged.lastIndex] = last.copy(text = last.text + run.text)
            } else {
                merged.add(run)
            }
        }
        return merged
    }

    fun maybeConvertKrutiDev(
        rawText: String,
        fontName: String,
        enabled: Boolean
    ): String {
        if (!enabled || rawText.isBlank()) return rawText
        if (rawText.any { it in DEVA_RANGE } || containsRtlScript(rawText)) return rawText
        val fontLooksKruti = fontName.contains("kruti", ignoreCase = true) ||
            fontName.contains("devlys", ignoreCase = true) ||
            fontName.contains("chanakya", ignoreCase = true) ||
            fontName.contains("walkman", ignoreCase = true) ||
            fontName.contains("kundli", ignoreCase = true) ||
            fontName.contains("shree", ignoreCase = true) ||
            fontName.contains("shivaji", ignoreCase = true) ||
            fontName.contains("akruti", ignoreCase = true) ||
            fontName.contains("aps-dv", ignoreCase = true)
        return if (fontLooksKruti || KrutiDevConverter.isLikelyKrutiDev(rawText)) {
            KrutiDevConverter.krutiDevToUnicode(rawText)
        } else {
            rawText
        }
    }

    private fun clusterCoords(coords: List<Float>, tolerance: Float): List<Float> {
        if (coords.isEmpty()) return emptyList()
        val sorted = coords.sorted()
        val clusters = mutableListOf<MutableList<Float>>()
        for (v in sorted) {
            val last = clusters.lastOrNull()
            if (last == null || abs(v - last.average().toFloat()) > tolerance) {
                clusters.add(mutableListOf(v))
            } else {
                last.add(v)
            }
        }
        return clusters.map { it.average().toFloat() }
    }

    private fun normalizeColWidthsTwips(rawWidths: List<Float>, targetTotalTwips: Int): List<Int> {
        if (rawWidths.isEmpty()) return emptyList()
        val sum = rawWidths.sum().coerceAtLeast(1f)
        val result = rawWidths.map { ((it / sum) * targetTotalTwips).toInt().coerceAtLeast(360) }.toMutableList()
        val diff = targetTotalTwips - result.sum()
        if (diff != 0 && result.isNotEmpty()) {
            val maxIdx = result.indices.maxByOrNull { result[it] } ?: 0
            result[maxIdx] = (result[maxIdx] + diff).coerceAtLeast(360)
        }
        return result
    }

    private fun isNumericText(raw: String): Boolean {
        if (raw.isBlank() || raw.length > 24) return false
        return NUMERIC_VALUE_REGEX.matches(raw.trim())
    }

    private fun isNearWhite(hex: String): Boolean {
        val norm = DocxXmlBuilder.normalizeHexRgb(hex) ?: return true
        val r = norm.substring(0, 2).toInt(16)
        val g = norm.substring(2, 4).toInt(16)
        val b = norm.substring(4, 6).toInt(16)
        return r >= 246 && g >= 246 && b >= 246
    }

    private fun computeMedian(values: List<Float>): Float {
        if (values.isEmpty()) return 11f
        val sorted = values.sorted()
        val mid = sorted.size / 2
        return if (sorted.size % 2 == 0) (sorted[mid - 1] + sorted[mid]) / 2f else sorted[mid]
    }
}
