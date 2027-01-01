package com.example.pdf.edit

import android.graphics.Bitmap
import android.graphics.Color
import com.example.pdf.InlineTextEdit
import com.example.pdf.text.NormalizedTextRect
import com.example.pdf.text.PageTextLayout
import com.example.pdf.text.PdfTextSpan
import com.example.pdf.translate.PdfLensTranslator
import com.example.util.KrutiDevConverter
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Editable word token inside a single detected PDF line.
 */
data class EditableWordToken(
    val index: Int,
    val text: String,
    val rect: NormalizedTextRect
)

/**
 * One detected editable text line with individual word tokens and safe auto-reflow right bound
 * so inserted/longer words automatically push following text without colliding with other columns.
 */
data class EditablePdfLine(
    val id: String,
    val pageIndex: Int,
    val lineRect: NormalizedTextRect,
    val safeMaxRight: Float,
    val text: String,
    val isKrutiDev: Boolean,
    val words: List<EditableWordToken>
)

/**
 * Computed non-overlapping line layout produced by [PdfInlineReflowEngine.computeReflowLines].
 */
data class ReflowedTextLayout(
    val lines: List<String>,
    val fontSizePx: Float,
    val lineHeightPx: Float,
    val requiredWidthPx: Float,
    val requiredHeightPx: Float,
    val wasScaledDown: Boolean,
    val wasWrapped: Boolean
)

/**
 * Pure Kotlin auto-reflow & line-hit-testing engine for non-overlapping inline PDF editing.
 */
object PdfInlineReflowEngine {

    const val DEFAULT_PAGE_RIGHT_MARGIN = 0.96f
    private const val COLUMN_COLLISION_GAP = 0.012f
    private const val MIN_FONT_SCALE = 0.72f

    /**
     * Converts a [PageTextLayout] into tappable editable lines with safe right-column bounds.
     * Automatically decodes Kruti Dev lines to readable Unicode Hindi for effortless editing.
     */
    fun buildEditableLines(layout: PageTextLayout): List<EditablePdfLine> {
        val validSpans = layout.spans
            .map { it.span }
            .filter { it.text.isNotBlank() && it.rect.isValid() }
        if (validSpans.isEmpty()) return emptyList()

        val pageLooksKruti = PdfLensTranslator.isLikelyKrutiDevPage(validSpans.map { it.text })
        val sortedByY = validSpans.sortedBy { it.rect.centerY }
        val rows = mutableListOf<MutableList<PdfTextSpan>>()

        for (span in sortedByY) {
            val match = rows.lastOrNull()?.let { lastRow ->
                val avgY = lastRow.map { it.rect.centerY }.average().toFloat()
                val avgH = lastRow.map { it.rect.height }.average().toFloat().coerceAtLeast(0.005f)
                val tol = max(min(avgH, span.rect.height) * 0.65f, 0.004f)
                if (abs(span.rect.centerY - avgY) <= tol) lastRow else null
            }
            if (match != null) match.add(span) else rows.add(mutableListOf(span))
        }

        val rawLines = mutableListOf<EditablePdfLine>()
        var lineSeq = 0

        for (row in rows) {
            row.sortBy { it.rect.left }
            val rowGroups = mutableListOf<MutableList<PdfTextSpan>>()
            for (span in row) {
                val lastGroup = rowGroups.lastOrNull()
                if (lastGroup == null) {
                    rowGroups.add(mutableListOf(span))
                } else {
                    val prevRight = lastGroup.maxOf { it.rect.right }
                    val avgH = ((lastGroup.last().rect.height + span.rect.height) * 0.5f).coerceAtLeast(0.005f)
                    val gap = span.rect.left - prevRight
                    // Split wide horizontal gaps into independent column lines so reflow never crosses columns
                    if (gap > max(avgH * 2.4f, 0.036f)) {
                        rowGroups.add(mutableListOf(span))
                    } else {
                        lastGroup.add(span)
                    }
                }
            }

            for (gIdx in rowGroups.indices) {
                val group = rowGroups[gIdx]
                val left = group.minOf { it.rect.left }.coerceIn(0f, 1f)
                val top = group.minOf { it.rect.top }.coerceIn(0f, 1f)
                val right = group.maxOf { it.rect.right }.coerceIn(left + 0.005f, 1f)
                val bottom = group.maxOf { it.rect.bottom }.coerceIn(top + 0.005f, 1f)

                val joinedRaw = buildString {
                    var prevEnd = -1f
                    var prevH = 0.01f
                    for (sp in group) {
                        val t = sp.text.trim()
                        if (t.isEmpty()) continue
                        if (isNotEmpty()) {
                            val gap = sp.rect.left - prevEnd
                            val avgH = ((prevH + sp.rect.height) * 0.5f).coerceAtLeast(0.005f)
                            if (gap > avgH * 0.14f && !endsWith(" ")) append(' ')
                            else if (!endsWith("-") && gap >= -avgH * 0.08f && !endsWith(" ")) append(' ')
                        }
                        append(t)
                        prevEnd = sp.rect.right
                        prevH = sp.rect.height
                    }
                }.replace(Regex("\\s+"), " ").trim()

                if (joinedRaw.isEmpty()) continue
                val lineIsKruti = pageLooksKruti || KrutiDevConverter.isLikelyKrutiDev(joinedRaw)
                val displayText = if (lineIsKruti) KrutiDevConverter.krutiDevToUnicode(joinedRaw) else joinedRaw
                val wordList = displayText.split(Regex("\\s+")).filter { it.isNotEmpty() }
                val tokens = buildApproxWordTokens(wordList, NormalizedTextRect(left, top, right, bottom))

                // Clamp auto-reflow right edge before next column on the same row
                val nextGroupLeft = rowGroups.getOrNull(gIdx + 1)?.minOf { it.rect.left }
                val safeMaxRight = if (nextGroupLeft != null) {
                    (nextGroupLeft - COLUMN_COLLISION_GAP).coerceAtLeast(right)
                } else {
                    max(right, DEFAULT_PAGE_RIGHT_MARGIN)
                }.coerceIn(right, 0.985f)

                rawLines.add(
                    EditablePdfLine(
                        id = "p${layout.pageIndex}_l${lineSeq++}",
                        pageIndex = layout.pageIndex,
                        lineRect = NormalizedTextRect(left, top, right, bottom),
                        safeMaxRight = safeMaxRight,
                        text = displayText,
                        isKrutiDev = lineIsKruti,
                        words = tokens
                    )
                )
            }
        }
        return rawLines
    }

    private fun buildApproxWordTokens(words: List<String>, lineRect: NormalizedTextRect): List<EditableWordToken> {
        if (words.isEmpty()) return emptyList()
        val totalChars = words.sumOf { it.length }.coerceAtLeast(1)
        val totalWeight = (totalChars + (words.size - 1) * 0.6f).coerceAtLeast(1f)
        val w = lineRect.width
        var cursor = 0f
        return words.mapIndexed { idx, word ->
            val startFrac = (cursor / totalWeight).coerceIn(0f, 1f)
            val endFrac = ((cursor + word.length) / totalWeight).coerceIn(startFrac, 1f)
            cursor += word.length + 0.6f
            EditableWordToken(
                index = idx,
                text = word,
                rect = NormalizedTextRect(
                    left = (lineRect.left + w * startFrac).coerceIn(0f, 1f),
                    top = lineRect.top,
                    right = (lineRect.left + w * endFrac).coerceIn(lineRect.left + w * startFrac + 0.002f, 1f),
                    bottom = lineRect.bottom
                )
            )
        }
    }

    /**
     * Replaces a single word inside [originalLine] and cleanly normalizes spaces so
     * added characters shift following words without ever overlapping.
     */
    fun replaceWordWithReflow(originalLine: String, wordIndex: Int, replacement: String): String {
        val parts = originalLine.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }.toMutableList()
        if (parts.isEmpty()) return replacement.trim()
        val cleanRepl = replacement.trim().replace(Regex("\\s+"), " ")
        if (wordIndex in parts.indices) {
            if (cleanRepl.isEmpty()) {
                parts.removeAt(wordIndex)
            } else {
                parts[wordIndex] = cleanRepl
            }
        } else if (cleanRepl.isNotEmpty()) {
            parts.add(cleanRepl)
        }
        return parts.joinToString(" ")
    }

    /**
     * Finds the closest editable line for a normalized tap coordinate (x, y) in [0..1].
     */
    fun hitTestLine(
        lines: List<EditablePdfLine>,
        normX: Float,
        normY: Float,
        padX: Float = 0.015f,
        padY: Float = 0.014f
    ): EditablePdfLine? {
        val direct = lines.firstOrNull { line ->
            val r = line.lineRect
            normX in (r.left - padX)..(r.right + padX) &&
                normY in (r.top - padY)..(r.bottom + padY)
        }
        if (direct != null) return direct
        // Nearest forgiving hit within close vertical range
        return lines
            .filter { normY in (it.lineRect.top - 0.024f)..(it.lineRect.bottom + 0.024f) }
            .minByOrNull { line ->
                val dx = when {
                    normX < line.lineRect.left -> line.lineRect.left - normX
                    normX > line.lineRect.right -> normX - line.lineRect.right
                    else -> 0f
                }
                dx + abs(normY - line.lineRect.centerY) * 1.5f
            }?.takeIf { line ->
                normX in (line.lineRect.left - 0.05f)..(line.lineRect.right + 0.05f)
            }
    }

    /**
     * Pure width-driven auto-reflow layout calculator.
     *
     * Guaranteed non-overlapping rules:
     * 1. Measures exact text width via [measureWidth] lambda (works identically with Android Paint & PDFBox PDFont!).
     * 2. If edited text fits inside [maxWidthPx] at [baseFontSizePx], renders crisp single line (trailing words shift naturally).
     * 3. If wider than [maxWidthPx], gently scales font down up to [MIN_FONT_SCALE] to keep single-line alignment if readable.
     * 4. If still wider, cleanly wraps onto multiple lines at word boundaries (or character break for huge single words)
     *    so NO character ever overlaps another or spills beyond [maxWidthPx]!
     */
    fun computeReflowLines(
        text: String,
        baseFontSizePx: Float,
        maxWidthPx: Float,
        measureWidth: (segment: String, fontSizePx: Float) -> Float
    ): ReflowedTextLayout {
        val clean = text.replace('\r', ' ').replace('\n', ' ').replace(Regex("\\s+"), " ").trim()
        val safeBase = baseFontSizePx.coerceAtLeast(5f)
        val safeMaxW = maxWidthPx.coerceAtLeast(safeBase * 2f)
        if (clean.isEmpty()) {
            return ReflowedTextLayout(
                lines = listOf(""),
                fontSizePx = safeBase,
                lineHeightPx = safeBase * 1.18f,
                requiredWidthPx = 0f,
                requiredHeightPx = safeBase * 1.18f,
                wasScaledDown = false,
                wasWrapped = false
            )
        }

        // 1. Exact original size single line
        val origW = measureWidth(clean, safeBase)
        if (origW <= safeMaxW) {
            return ReflowedTextLayout(
                lines = listOf(clean),
                fontSizePx = safeBase,
                lineHeightPx = safeBase * 1.16f,
                requiredWidthPx = origW,
                requiredHeightPx = safeBase * 1.16f,
                wasScaledDown = false,
                wasWrapped = false
            )
        }

        // 2. Smooth proportional scale down (stays clean & crisp without ugly tiny text)
        val neededScale = (safeMaxW / origW).coerceAtLeast(0.1f)
        if (neededScale >= MIN_FONT_SCALE) {
            val scaledSize = safeBase * neededScale * 0.985f
            val scaledW = measureWidth(clean, scaledSize)
            return ReflowedTextLayout(
                lines = listOf(clean),
                fontSizePx = scaledSize,
                lineHeightPx = scaledSize * 1.16f,
                requiredWidthPx = scaledW,
                requiredHeightPx = scaledSize * 1.16f,
                wasScaledDown = true,
                wasWrapped = false
            )
        }

        // 3. Word-wrap cleanly inside safeMaxW using legible scaled size (0.82x)
        val wrapSize = (safeBase * 0.82f).coerceAtLeast(5f)
        val wrapped = wrapTextToWidth(clean, wrapSize, safeMaxW, measureWidth)
        val maxLineW = wrapped.maxOfOrNull { measureWidth(it, wrapSize) } ?: 0f
        val lineH = wrapSize * 1.14f
        return ReflowedTextLayout(
            lines = wrapped,
            fontSizePx = wrapSize,
            lineHeightPx = lineH,
            requiredWidthPx = maxLineW,
            requiredHeightPx = lineH * wrapped.size,
            wasScaledDown = true,
            wasWrapped = wrapped.size > 1
        )
    }

    private fun wrapTextToWidth(
        text: String,
        fontSizePx: Float,
        maxWidthPx: Float,
        measureWidth: (String, Float) -> Float
    ): List<String> {
        val words = text.split(' ').filter { it.isNotEmpty() }
        if (words.isEmpty()) return listOf(text)
        val lines = mutableListOf<String>()
        var current = StringBuilder()

        fun flushCurrent() {
            if (current.isNotEmpty()) {
                lines.add(current.toString())
                current = StringBuilder()
            }
        }

        for (word in words) {
            val candidate = if (current.isEmpty()) word else "$current $word"
            if (measureWidth(candidate, fontSizePx) <= maxWidthPx) {
                if (current.isNotEmpty()) current.append(' ')
                current.append(word)
            } else {
                if (current.isNotEmpty()) {
                    flushCurrent()
                }
                if (measureWidth(word, fontSizePx) <= maxWidthPx) {
                    current.append(word)
                } else {
                    // Long unbroken token: split cleanly by character so nothing overflows or overlaps
                    var chunk = StringBuilder()
                    for (ch in word) {
                        val tryChunk = "$chunk$ch"
                        if (chunk.isNotEmpty() && measureWidth(tryChunk, fontSizePx) > maxWidthPx) {
                            lines.add(chunk.toString())
                            chunk = StringBuilder().append(ch)
                        } else {
                            chunk.append(ch)
                        }
                    }
                    if (chunk.isNotEmpty()) current.append(chunk)
                }
            }
        }
        flushCurrent()
        return lines.ifEmpty { listOf(text) }
    }

    /**
     * Builds an [InlineTextEdit] with exact sampled background & ink colors from the page bitmap.
     */
    fun createInlineEdit(
        id: String,
        line: EditablePdfLine,
        editedText: String,
        bitmap: Bitmap?,
        isBold: Boolean,
        overrideTextColorArgb: Int? = null,
        renderAsKrutiDev: Boolean = false
    ): InlineTextEdit {
        val (bg, fg) = PdfLensTranslator.sampleSegmentColors(bitmap, line.lineRect)
        return InlineTextEdit(
            id = id,
            pageIndex = line.pageIndex,
            origLeft = line.lineRect.left,
            origTop = line.lineRect.top,
            origRight = line.lineRect.right,
            origBottom = line.lineRect.bottom,
            maxLineRight = line.safeMaxRight,
            originalLineText = line.text,
            editedLineText = editedText.trim(),
            backgroundColorArgb = bg,
            textColorArgb = overrideTextColorArgb ?: fg,
            isBold = isBold,
            renderAsKrutiDev = renderAsKrutiDev,
            coverRightBound = line.lineRect.right,
            coverBottomBound = line.lineRect.bottom
        )
    }
}
