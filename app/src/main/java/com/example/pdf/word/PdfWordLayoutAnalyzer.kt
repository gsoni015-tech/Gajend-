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
    private val SENTENCE_END_CHARS = setOf('.', '?', '!', ':', '।', '॥')
    private val DEVA_RANGE = '\u0900'..'\u097F'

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
        linkRects: List<PdfLinkRect> = emptyList()
    ): PdfPageAnalysisResult {
        val cleanChunks = chunks.filter { it.text.isNotBlank() }.toMutableList()
        if (cleanChunks.isEmpty() && positionedImages.isEmpty()) {
            return PdfPageAnalysisResult(emptyList(), 0, 0, hasSubstantialText = false)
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

        // 5. Remaining non-table chunks grouped into visual lines
        val remainingChunks = cleanChunks.filterIndexed { idx, _ -> idx !in consumedChunkIndices }
        val lines = if (remainingChunks.isNotEmpty()) groupIntoLines(remainingChunks) else emptyList()

        if (lines.isNotEmpty()) {
            val medianSize = computeMedian(lines.map { it.avgFontSizePt }).coerceIn(7.5f, 18f)
            val leftMargin = lines.minOf { it.minX }.coerceAtLeast(0f)
            val maxLineRight = lines.maxOf { it.maxX }
            val rightEdge = max(maxLineRight, (pageWidthPt - leftMargin).coerceAtLeast(leftMargin + 220f))
            val contentSpan = (rightEdge - leftMargin).coerceAtLeast(180f)

            var i = 0
            while (i < lines.size) {
                // Stage B Table Detection: Whitespace-aligned borderless tables
                if (detectTables) {
                    val borderless = tryReadBorderlessTable(
                        lines = lines,
                        startIndex = i,
                        tableContentWidthPt = printableWidthPt,
                        sourceSpanPt = contentSpan,
                        fillRects = realFillRects,
                        convertKrutiDevToUnicode = convertKrutiDevToUnicode
                    )
                    if (borderless != null) {
                        val endLine = lines[borderless.nextIndex - 1]
                        placedItems.add(PositionedElement(lines[i].y, endLine.bottom, borderless.table))
                        tablesDetected++
                        i = borderless.nextIndex
                        continue
                    }
                }

                // Collect one logical flowing paragraph (merging wrapped prose lines!)
                val paraLines = mutableListOf(lines[i])
                var j = i + 1
                while (j < lines.size) {
                    val prev = paraLines.last()
                    val curr = lines[j]
                    val hasBlockingRule = dividerRules.any { r -> r.midY in (prev.bottom - 1f)..(curr.y + 1f) }
                    val hasBlockingImage = positionedImages.any { img ->
                        img.y >= prev.bottom - 4f && img.y <= curr.y + 4f && img.widthPt >= 36f
                    }
                    val hasBlockingTable = tableRegions.any { tbl ->
                        tbl.top >= prev.bottom - 4f && tbl.top <= curr.y + 4f
                    }
                    if (hasBlockingRule || hasBlockingImage || hasBlockingTable) break
                    if (!shouldMergeIntoSameParagraph(
                            firstLineOfPara = paraLines.first(),
                            prevLine = prev,
                            currLine = curr,
                            medianSize = medianSize,
                            leftMargin = leftMargin,
                            rightEdge = rightEdge,
                            pageWidthPt = pageWidthPt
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

                // Find enclosing shaded banner / callout rect if present
                val enclosingBox = realFillRects.firstOrNull { r ->
                    r.height >= (paraBottom - paraTop) * 0.85f &&
                        r.height <= max((paraBottom - paraTop) * 2.8f, 96f) &&
                        r.width >= (paraMaxRight - paraMinX) * 0.9f &&
                        paraMinX >= r.x - 10f && paraMaxRight <= r.right + 10f &&
                        paraTop >= r.y - 8f && paraBottom <= r.bottom + 8f &&
                        tableRegions.none { t -> r.x >= t.left - 6f && r.right <= t.right + 6f && r.y >= t.top - 6f && r.bottom <= t.bottom + 6f }
                }

                // Check if there is a horizontal rule directly below this paragraph
                val ruleBelow = dividerRules.firstOrNull { r ->
                    r.midY in (paraBottom - 1.5f)..(paraBottom + 14f) &&
                        r.midY < (lines.getOrNull(j)?.y ?: Float.MAX_VALUE)
                }

                val prevBottom = lines.getOrNull(i - 1)?.bottom
                val gapBeforePt = if (prevBottom != null) (paraTop - prevBottom).coerceAtLeast(0f) else 0f

                val paragraph = buildParagraphFromLines(
                    paraLines = paraLines,
                    medianSize = medianSize,
                    leftMargin = leftMargin,
                    rightEdge = rightEdge,
                    pageWidthPt = pageWidthPt,
                    gapBeforePt = gapBeforePt,
                    enclosingBoxBgHex = enclosingBox?.fillRgbHex,
                    bottomRuleColorHex = ruleBelow?.strokeRgbHex,
                    bottomRuleSizeEighths = ruleBelow?.let { (it.lineWidthPt * 8f).roundToInt().coerceIn(2, 18) } ?: 6,
                    convertKrutiDevToUnicode = convertKrutiDevToUnicode
                )
                placedItems.add(PositionedElement(paraTop, paraBottom, paragraph))
                i = j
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
            val tableSpanPt = (tRight - tLeft).coerceAtLeast(100f)

            val usedHere = HashSet<Int>()
            val cellBuckets = Array(rowCount) { Array(colCount) { mutableListOf<PdfExtractedChunk>() } }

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
                cellBuckets[rIdx][colIdx].add(c)
                usedHere.add(cIdx)
            }

            // Skip empty decorative grids with fewer than 2 populated cells
            val populatedCells = cellBuckets.sumOf { row -> row.count { it.isNotEmpty() } }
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
                val cells = (0 until colCount).map { colIdx ->
                    val xLeft = grid.colXs[colIdx]
                    val xRight = grid.colXs[colIdx + 1]
                    val cellFill = fillRects.firstOrNull { rect ->
                        val cx = (xLeft + xRight) / 2f
                        val cy = (yTop + yBot) / 2f
                        cx in rect.x..rect.right && cy in rect.y..rect.bottom &&
                            rect.width >= (xRight - xLeft) * 0.65f &&
                            rect.height >= (yBot - yTop) * 0.65f
                    }?.fillRgbHex

                    val cellChunks = cellBuckets[rIdx][colIdx]
                    val cellLines = if (cellChunks.isNotEmpty()) groupIntoLines(cellChunks) else emptyList()
                    val cellParas = if (cellLines.isEmpty()) {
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
                        val cellAlign = when {
                            isNumericText(plain) -> DocxAlign.RIGHT
                            isHeader && plain.length <= 24 -> DocxAlign.CENTER
                            else -> DocxAlign.LEFT
                        }
                        listOf(
                            DocxBodyElement.Paragraph(
                                runs = mergedRuns,
                                align = cellAlign,
                                spaceBeforeTwips = 0,
                                spaceAfterTwips = 0,
                                lineSpacingTwips = 240
                            )
                        )
                    }

                    val rowBg = cellFill
                        ?: if (isHeader) "EFF6FF" else if (rIdx % 2 == 0) "F8FAFC" else null
                    DocxTableCellSpec(
                        paragraphs = cellParas,
                        bgRgbHex = rowBg,
                        vAlign = if (isHeader) "center" else "top",
                        borders = DocxCellBorders(
                            top = borderSpec,
                            bottom = borderSpec,
                            left = borderSpec,
                            right = borderSpec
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
        val leftSpace = (bodyLeft - leftMargin).coerceAtLeast(0f)
        val align = when {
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
            listType != null -> 540
            align == DocxAlign.LEFT && leftSpace > 16f -> min(1800, (leftSpace * 18f).toInt())
            else -> 0
        }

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
            firstLineIndentTwips = if (listType != null) -270 else firstLineIndentTwips,
            bgRgbHex = enclosingBoxBgHex,
            bottomBorderRgbHex = bottomRuleColorHex,
            bottomBorderSizeEighthsPt = bottomRuleSizeEighths,
            listType = listType,
            listLevel = 0,
            keepNext = headingStyle != null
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
            val needsSpace = if (idx > 0) {
                val prev = chunks[idx - 1]
                val gap = chunk.x - prev.right
                gap > chunk.fontSizePt * 0.16f || (!prev.text.endsWith(' ') && !chunk.text.startsWith(' '))
            } else {
                false
            }
            val textWithGap = if (needsSpace) " $converted" else converted
            DocxRunSpec(
                text = textWithGap,
                isBold = forceBold || chunk.isBold,
                isItalic = chunk.isItalic,
                isUnderline = chunk.isUnderline,
                isStrike = chunk.isStrike,
                fontSizePt = chunk.fontSizePt.coerceIn(7f, 64f),
                fontName = when {
                    isDeva -> "Mangal"
                    chunk.fontName.contains("serif", ignoreCase = true) || chunk.fontName.contains("times", ignoreCase = true) -> "Times New Roman"
                    chunk.fontName.contains("courier", ignoreCase = true) || chunk.fontName.contains("mono", ignoreCase = true) -> "Courier New"
                    else -> "Calibri"
                },
                colorRgbHex = chunk.colorRgbHex ?: "1E293B",
                bgRgbHex = chunk.bgRgbHex,
                hyperlinkUrl = chunk.hyperlinkUrl,
                verticalAlign = chunk.verticalAlign
            )
        }
        return coalesceRuns(rawRuns)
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
        if (rawText.any { it in DEVA_RANGE }) return rawText
        val fontLooksKruti = fontName.contains("kruti", ignoreCase = true) ||
            fontName.contains("devlys", ignoreCase = true) ||
            fontName.contains("chanakya", ignoreCase = true) ||
            fontName.contains("walkman", ignoreCase = true) ||
            fontName.contains("kundli", ignoreCase = true)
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
