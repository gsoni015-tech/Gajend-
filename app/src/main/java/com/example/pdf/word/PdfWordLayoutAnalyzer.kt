package com.example.pdf.word

import com.example.util.KrutiDevConverter
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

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
    val colorRgbHex: String? = null
) {
    val right: Float get() = x + width.coerceAtLeast(0f)
    val centerX: Float get() = x + width.coerceAtLeast(0f) / 2f
}

data class PdfLayoutLine(
    val y: Float,
    val height: Float,
    val chunks: List<PdfExtractedChunk>
) {
    val minX: Float get() = chunks.minOfOrNull { it.x } ?: 0f
    val maxX: Float get() = chunks.maxOfOrNull { it.right } ?: 0f
    val fullText: String get() = chunks.joinToString(" ") { it.text }.trim()
    val avgFontSizePt: Float
        get() = if (chunks.isEmpty()) 11f else chunks.map { it.fontSizePt }.average().toFloat()
}

data class PdfPageAnalysisResult(
    val elements: List<DocxBodyElement>,
    val tablesDetected: Int,
    val hasSubstantialText: Boolean
)

/**
 * Pure-JVM layout analyzer converting positioned PDF text chunks into structured Word blocks:
 * headings, alignment, bullet lists, Kruti Dev -> Unicode Hindi conversion, and multi-column tables.
 */
object PdfWordLayoutAnalyzer {

    private val BULLET_REGEX = Regex("^([•·▪▸►◆○●\\-*]|\\d+[.)])\\s+.+")
    private val DEVA_RANGE = '\u0900'..'\u097F'

    fun analyzePageChunks(
        chunks: List<PdfExtractedChunk>,
        pageWidthPt: Float,
        convertKrutiDevToUnicode: Boolean = true,
        detectTables: Boolean = true
    ): PdfPageAnalysisResult {
        val cleanChunks = chunks.filter { it.text.isNotBlank() }
        if (cleanChunks.isEmpty()) {
            return PdfPageAnalysisResult(emptyList(), 0, hasSubstantialText = false)
        }

        val lines = groupIntoLines(cleanChunks)
        if (lines.isEmpty()) {
            return PdfPageAnalysisResult(emptyList(), 0, hasSubstantialText = false)
        }

        val medianSize = computeMedian(lines.map { it.avgFontSizePt }).coerceIn(7f, 18f)
        val leftMargin = lines.minOf { it.minX }.coerceAtLeast(0f)
        val rightEdge = max(pageWidthPt - leftMargin, lines.maxOf { it.maxX })
        val contentWidth = (rightEdge - leftMargin).coerceAtLeast(180f)

        val elements = mutableListOf<DocxBodyElement>()
        var tablesDetected = 0
        var i = 0
        while (i < lines.size) {
            if (detectTables) {
                val tableSegments = tryReadTableBlock(lines, i, contentWidth, convertKrutiDevToUnicode)
                if (tableSegments != null) {
                    elements.add(tableSegments.table)
                    tablesDetected++
                    i = tableSegments.nextIndex
                    continue
                }
            }

            val line = lines[i]
            val prevY = lines.getOrNull(i - 1)?.let { it.y + it.height }
            val gapBeforePt = if (prevY != null) (line.y - prevY).coerceAtLeast(0f) else 0f
            val para = buildParagraphFromLine(
                line = line,
                medianSize = medianSize,
                leftMargin = leftMargin,
                rightEdge = rightEdge,
                pageWidthPt = pageWidthPt,
                gapBeforePt = gapBeforePt,
                convertKrutiDevToUnicode = convertKrutiDevToUnicode
            )
            elements.add(para)
            i++
        }

        val totalChars = cleanChunks.sumOf { it.text.trim().length }
        return PdfPageAnalysisResult(
            elements = elements,
            tablesDetected = tablesDetected,
            hasSubstantialText = totalChars >= 12
        )
    }

    /**
     * Converts plain lines (e.g. from ML Kit OCR or fallback text extractor) into styled Word paragraphs.
     */
    fun paragraphsFromPlainText(
        rawText: String,
        convertKrutiDevToUnicode: Boolean = true
    ): List<DocxBodyElement.Paragraph> {
        val out = mutableListOf<DocxBodyElement.Paragraph>()
        val lines = rawText.replace("\r\n", "\n").split('\n')
        for (rawLine in lines) {
            val trimmed = rawLine.trim()
            if (trimmed.isEmpty()) continue
            val converted = maybeConvertKrutiDev(trimmed, "", convertKrutiDevToUnicode)
            val isDeva = converted.any { it in DEVA_RANGE }
            val isBullet = BULLET_REGEX.matches(converted)
            val looksHeading = converted.length in 3..72 &&
                !converted.endsWith('.') &&
                converted == converted.uppercase() &&
                converted.any { it.isLetter() }
            val font = if (isDeva) "Mangal" else "Calibri"
            out.add(
                DocxBodyElement.Paragraph(
                    runs = listOf(
                        DocxRunSpec(
                            text = converted,
                            isBold = looksHeading,
                            fontSizePt = if (looksHeading) 13.5f else 11f,
                            fontName = font,
                            colorRgbHex = if (looksHeading) "0F172A" else "1E293B"
                        )
                    ),
                    styleId = if (looksHeading) "Heading2" else null,
                    spaceBeforeTwips = if (looksHeading) 120 else 0,
                    spaceAfterTwips = if (looksHeading) 60 else 70,
                    indentLeftTwips = if (isBullet) 360 else 0,
                    keepNext = looksHeading
                )
            )
        }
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
                val tolerance = refH * 0.55f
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

    private data class TableReadResult(val table: DocxBodyElement.Table, val nextIndex: Int)

    private fun splitLineIntoCells(line: PdfLayoutLine): List<List<PdfExtractedChunk>> {
        if (line.chunks.size < 2) return listOf(line.chunks)
        val cells = mutableListOf<MutableList<PdfExtractedChunk>>()
        val current = mutableListOf(line.chunks.first())
        val gapThreshold = max(16f, line.avgFontSizePt * 1.45f)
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

    private fun tryReadTableBlock(
        lines: List<PdfLayoutLine>,
        startIndex: Int,
        contentWidthPt: Float,
        convertKrutiDevToUnicode: Boolean
    ): TableReadResult? {
        val candidateRows = mutableListOf<List<List<PdfExtractedChunk>>>()
        var j = startIndex
        while (j < lines.size) {
            val segs = splitLineIntoCells(lines[j])
            if (segs.size < 2) break
            // Avoid merging far-apart lines across paragraphs into the same table
            if (j > startIndex) {
                val prev = lines[j - 1]
                val gapY = lines[j].y - (prev.y + prev.height)
                if (gapY > max(26f, prev.height * 2.2f)) break
            }
            candidateRows.add(segs)
            j++
        }

        // Need at least 2 multi-column rows sharing consistent column count
        if (candidateRows.size < 2) return null
        val colCount = candidateRows.map { it.size }.groupingBy { it }.eachCount().maxByOrNull { it.value }?.key ?: return null
        if (colCount < 2 || colCount > 10) return null

        val matchingRows = candidateRows.filter { it.size == colCount }
        if (matchingRows.size < 2) return null

        // Check X-alignment consistency across rows for column starts
        val colMinXs = (0 until colCount).map { colIdx -> matchingRows.map { it[colIdx].first().x } }
        val maxDrift = colMinXs.maxOf { xs -> (xs.maxOrNull() ?: 0f) - (xs.minOrNull() ?: 0f) }
        if (maxDrift > contentWidthPt * 0.14f && matchingRows.size < 3) return null

        val effectiveRows = candidateRows.takeWhile { it.size in (colCount - 1)..(colCount + 1) }
        if (effectiveRows.size < 2) return null

        // Compute proportional column widths in twips from actual X spans
        val avgStarts = (0 until colCount).map { colIdx ->
            val xs = effectiveRows.mapNotNull { it.getOrNull(colIdx)?.firstOrNull()?.x }
            if (xs.isEmpty()) 0f else xs.average().toFloat()
        }
        val minStart = avgStarts.minOrNull() ?: 0f
        val maxEnd = effectiveRows.maxOf { row -> row.last().last().right }.coerceAtLeast(minStart + contentWidthPt * 0.5f)
        val totalSpanPt = (maxEnd - minStart).coerceAtLeast(180f)
        val totalTwips = (contentWidthPt * 20f).toInt().coerceIn(2880, 14400)
        val colWidthsTwips = (0 until colCount).map { c ->
            val start = avgStarts[c]
            val end = if (c < colCount - 1) avgStarts[c + 1] else maxEnd
            val frac = ((end - start).coerceAtLeast(12f) / totalSpanPt)
            (frac * totalTwips).toInt().coerceAtLeast(480)
        }

        val docRows = effectiveRows.mapIndexed { rowIdx, rawRow ->
            val isHeader = rowIdx == 0
            val paddedCells = (0 until colCount).map { colIdx ->
                val cellChunks = rawRow.getOrNull(colIdx).orEmpty()
                val cellRuns = mergeAdjacentRuns(cellChunks, convertKrutiDevToUnicode, forceBold = isHeader)
                DocxTableCellSpec(
                    paragraphs = listOf(
                        DocxBodyElement.Paragraph(
                            runs = cellRuns,
                            spaceBeforeTwips = 0,
                            spaceAfterTwips = 0
                        )
                    ),
                    bgRgbHex = if (isHeader) "EFF6FF" else if (rowIdx % 2 == 0) "F8FAFC" else null
                )
            }
            DocxTableRowSpec(cells = paddedCells, isHeader = isHeader)
        }

        return TableReadResult(
            table = DocxBodyElement.Table(
                rows = docRows,
                colWidthsTwips = colWidthsTwips,
                borderColorRgbHex = "94A3B8"
            ),
            nextIndex = startIndex + effectiveRows.size
        )
    }

    private fun buildParagraphFromLine(
        line: PdfLayoutLine,
        medianSize: Float,
        leftMargin: Float,
        rightEdge: Float,
        pageWidthPt: Float,
        gapBeforePt: Float,
        convertKrutiDevToUnicode: Boolean
    ): DocxBodyElement.Paragraph {
        val runs = mergeAdjacentRuns(line.chunks, convertKrutiDevToUnicode)
        val joinedText = runs.joinToString("") { it.text }.trim()
        val avgSize = line.avgFontSizePt
        val allBold = runs.isNotEmpty() && runs.all { it.isBold }

        val headingStyle = when {
            avgSize >= medianSize * 1.42f && joinedText.length <= 120 -> "Heading1"
            avgSize >= medianSize * 1.20f && joinedText.length <= 140 -> "Heading2"
            allBold && avgSize >= medianSize * 1.05f && joinedText.length in 2..90 && !joinedText.endsWith('.') -> "Heading3"
            else -> null
        }

        val leftSpace = (line.minX - leftMargin).coerceAtLeast(0f)
        val rightSpace = (rightEdge - line.maxX).coerceAtLeast(0f)
        val lineSpan = (line.maxX - line.minX).coerceAtLeast(1f)
        val align = when {
            lineSpan < pageWidthPt * 0.72f && abs(leftSpace - rightSpace) < pageWidthPt * 0.08f && leftSpace > pageWidthPt * 0.08f -> DocxAlign.CENTER
            lineSpan < pageWidthPt * 0.55f && leftSpace > pageWidthPt * 0.35f && rightSpace < pageWidthPt * 0.12f -> DocxAlign.RIGHT
            lineSpan > pageWidthPt * 0.78f && joinedText.length > 65 && headingStyle == null -> DocxAlign.JUSTIFY
            else -> DocxAlign.LEFT
        }

        val isBullet = BULLET_REGEX.matches(joinedText)
        val indentTwips = if (align == DocxAlign.LEFT && leftSpace > 18f) {
            min(1800, (leftSpace * 18f).toInt())
        } else if (isBullet) {
            360
        } else {
            0
        }

        val spaceBeforeTwips = when {
            headingStyle == "Heading1" -> 180
            headingStyle == "Heading2" -> 140
            gapBeforePt > line.height * 0.9f -> ((gapBeforePt - line.height * 0.4f) * 16f).toInt().coerceIn(80, 360)
            else -> 0
        }

        return DocxBodyElement.Paragraph(
            runs = runs,
            align = align,
            styleId = headingStyle,
            spaceBeforeTwips = spaceBeforeTwips,
            spaceAfterTwips = if (headingStyle != null) 70 else 50,
            indentLeftTwips = indentTwips,
            keepNext = headingStyle != null
        )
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
                gap > chunk.fontSizePt * 0.18f || (!prev.text.endsWith(' ') && !chunk.text.startsWith(' '))
            } else {
                false
            }
            val textWithGap = if (needsSpace) " $converted" else converted
            DocxRunSpec(
                text = textWithGap,
                isBold = forceBold || chunk.isBold,
                isItalic = chunk.isItalic,
                fontSizePt = chunk.fontSizePt.coerceIn(7f, 64f),
                fontName = when {
                    isDeva -> "Mangal"
                    chunk.fontName.contains("serif", ignoreCase = true) || chunk.fontName.contains("times", ignoreCase = true) -> "Times New Roman"
                    chunk.fontName.contains("courier", ignoreCase = true) || chunk.fontName.contains("mono", ignoreCase = true) -> "Courier New"
                    else -> "Calibri"
                },
                colorRgbHex = chunk.colorRgbHex ?: "1E293B"
            )
        }

        val merged = mutableListOf<DocxRunSpec>()
        for (run in rawRuns) {
            val last = merged.lastOrNull()
            if (last != null &&
                last.isBold == run.isBold &&
                last.isItalic == run.isItalic &&
                last.fontName == run.fontName &&
                last.colorRgbHex == run.colorRgbHex &&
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
            fontName.contains("chanakya", ignoreCase = true)
        return if (fontLooksKruti || KrutiDevConverter.isLikelyKrutiDev(rawText)) {
            KrutiDevConverter.krutiDevToUnicode(rawText)
        } else {
            rawText
        }
    }

    private fun computeMedian(values: List<Float>): Float {
        if (values.isEmpty()) return 11f
        val sorted = values.sorted()
        val mid = sorted.size / 2
        return if (sorted.size % 2 == 0) (sorted[mid - 1] + sorted[mid]) / 2f else sorted[mid]
    }
}
