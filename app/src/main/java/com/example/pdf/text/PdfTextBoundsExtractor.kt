package com.example.pdf.text

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Normalized bounding rectangle inside a rendered PDF page.
 * All values are in [0f, 1f], where (0, 0) is the top-left corner and (1, 1) is the bottom-right corner
 * matching the rotated display orientation produced by Android's PdfRenderer.
 */
data class NormalizedTextRect(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float
) {
    val width: Float get() = (right - left).coerceAtLeast(0f)
    val height: Float get() = (bottom - top).coerceAtLeast(0f)
    val centerY: Float get() = (top + bottom) * 0.5f

    fun isValid(): Boolean =
        left.isFinite() && top.isFinite() && right.isFinite() && bottom.isFinite() &&
            right > left && bottom > top
}

/**
 * One decoded text run on a PDF page along with its normalized bounding box and optional
 * cumulative per-character horizontal progress ratios inside [rect] (length == text.length + 1).
 */
data class PdfTextSpan(
    val text: String,
    val rect: NormalizedTextRect,
    val charProgress: FloatArray = FloatArray(0)
) {
    fun subRect(localStart: Int, localEnd: Int): NormalizedTextRect {
        val len = text.length
        if (len <= 0) return rect
        val s = localStart.coerceIn(0, len)
        val e = localEnd.coerceIn(s, len)
        if (s == 0 && e == len) return rect
        if (e <= s) return rect

        val startFrac: Float
        val endFrac: Float
        if (charProgress.size == len + 1) {
            startFrac = charProgress[s].coerceIn(0f, 1f)
            endFrac = charProgress[e].coerceIn(startFrac, 1f)
        } else {
            startFrac = s.toFloat() / len.toFloat()
            endFrac = e.toFloat() / len.toFloat()
        }

        val w = rect.width
        val left = (rect.left + w * startFrac).coerceIn(0f, 1f)
        val right = (rect.left + w * endFrac).coerceIn(left, 1f)
        return NormalizedTextRect(
            left = left,
            top = rect.top,
            right = if (right - left < 0.004f) (left + 0.004f).coerceAtMost(1f) else right,
            bottom = rect.bottom
        )
    }
}

/**
 * Maps a character range [startChar, endChar) in [indexedText] to a [PdfTextSpan].
 */
data class IndexedTextSpan(
    val startChar: Int,
    val endChar: Int,
    val span: PdfTextSpan
)

/**
 * Complete layout index for a single PDF page used to translate search matches into
 * exact word-level highlight bounding boxes.
 */
data class PageTextLayout(
    val pageIndex: Int,
    val indexedText: String,
    val spans: List<IndexedTextSpan>
) {
    /**
     * Returns merged per-line bounding boxes covering [matchStart, matchStart + matchLength)
     * inside [indexedText].
     */
    fun findRectsForRange(matchStart: Int, matchLength: Int): List<NormalizedTextRect> {
        if (spans.isEmpty() || indexedText.isEmpty() || matchLength <= 0) return emptyList()
        val reqStart = matchStart.coerceIn(0, indexedText.length)
        val reqEnd = (matchStart + matchLength).coerceIn(reqStart, indexedText.length)
        if (reqEnd <= reqStart) return emptyList()

        val rawRects = mutableListOf<NormalizedTextRect>()
        for (entry in spans) {
            if (entry.endChar <= reqStart) continue
            if (entry.startChar >= reqEnd) break
            val localStart = (max(reqStart, entry.startChar) - entry.startChar)
                .coerceIn(0, entry.span.text.length)
            val localEnd = (min(reqEnd, entry.endChar) - entry.startChar)
                .coerceIn(localStart, entry.span.text.length)
            if (localEnd <= localStart) continue
            val sub = entry.span.subRect(localStart, localEnd)
            if (sub.isValid()) {
                rawRects.add(sub)
            }
        }
        return mergeAdjacentSameLineRects(rawRects)
    }

    private fun mergeAdjacentSameLineRects(rects: List<NormalizedTextRect>): List<NormalizedTextRect> {
        if (rects.size <= 1) return rects
        val merged = mutableListOf<NormalizedTextRect>()
        for (r in rects) {
            val prev = merged.lastOrNull()
            if (prev != null && areSameLineAndAdjacent(prev, r)) {
                merged[merged.lastIndex] = NormalizedTextRect(
                    left = min(prev.left, r.left),
                    top = min(prev.top, r.top),
                    right = max(prev.right, r.right),
                    bottom = max(prev.bottom, r.bottom)
                )
            } else {
                merged.add(r)
            }
        }
        return merged
    }

    private fun areSameLineAndAdjacent(a: NormalizedTextRect, b: NormalizedTextRect): Boolean {
        val avgHeight = ((a.height + b.height) * 0.5f).coerceAtLeast(0.004f)
        val sameBaseline = abs(a.centerY - b.centerY) <= avgHeight * 0.65f
        if (!sameBaseline) return false
        val gap = max(b.left - a.right, a.left - b.right)
        return gap <= avgHeight * 1.4f
    }
}

internal data class PdfBox(
    val x0: Float,
    val y0: Float,
    val x1: Float,
    val y1: Float
) {
    val width: Float get() = (x1 - x0).coerceAtLeast(1f)
    val height: Float get() = (y1 - y0).coerceAtLeast(1f)
}

internal data class PdfPageGeometry(
    val box: PdfBox,
    val rotateDegrees: Int
)

internal class PdfGraphicsState(
    var ctm: FloatArray = floatArrayOf(1f, 0f, 0f, 1f, 0f, 0f),
    var charSpace: Float = 0f,
    var wordSpace: Float = 0f,
    var horizScalePct: Float = 100f,
    var leading: Float = 0f,
    var fontAlias: String? = null,
    var fontSize: Float = 12f,
    var textRise: Float = 0f
) {
    fun copy(): PdfGraphicsState = PdfGraphicsState(
        ctm = ctm.copyOf(),
        charSpace = charSpace,
        wordSpace = wordSpace,
        horizScalePct = horizScalePct,
        leading = leading,
        fontAlias = fontAlias,
        fontSize = fontSize,
        textRise = textRise
    )
}

/**
 * Pure-Kotlin PDF content-stream layout parser that computes word-level bounding boxes
 * for every decoded text run (English, Hindi Unicode, Kruti Dev/DevLys, CMaps, /Form XObjects).
 */
internal object PdfTextBoundsExtractor {

    private val NUMBER_TOKEN_REGEX = Regex("^[+-]?(?:\\d+\\.?\\d*|\\.\\d+)$")

    fun extractPageLayout(
        pageIndex: Int,
        geometry: PdfPageGeometry,
        contentStreams: List<ByteArray>,
        formStreams: List<Pair<ByteArray, PdfFormTransform>>,
        fonts: Map<String, PdfFontInfo>,
        fallbackCMap: PdfToUnicodeCMap
    ): PageTextLayout {
        val rawSpans = mutableListOf<SpanWithMeta>()
        val rootState = PdfGraphicsState()

        for (streamBytes in contentStreams) {
            parseContentStreamSpans(
                contentBytes = streamBytes,
                geometry = geometry,
                fonts = fonts,
                fallbackCMap = fallbackCMap,
                initialState = rootState.copy(),
                outSpans = rawSpans
            )
        }

        for ((formBytes, formTransform) in formStreams) {
            val formState = rootState.copy()
            formState.ctm = multiplyMatrix(formTransform.matrix, formState.ctm)
            val effectiveFonts = formTransform.fonts.ifEmpty { fonts }
            parseContentStreamSpans(
                contentBytes = formBytes,
                geometry = geometry,
                fonts = effectiveFonts,
                fallbackCMap = fallbackCMap,
                initialState = formState,
                outSpans = rawSpans
            )
        }

        return assemblePageLayout(pageIndex, rawSpans)
    }

    internal data class PdfFormTransform(
        val matrix: FloatArray = floatArrayOf(1f, 0f, 0f, 1f, 0f, 0f),
        val fonts: Map<String, PdfFontInfo> = emptyMap()
    )

    private data class SpanWithMeta(
        val span: PdfTextSpan,
        val needsNewlineBefore: Boolean,
        val needsSpaceBefore: Boolean
    )

    private fun assemblePageLayout(
        pageIndex: Int,
        rawSpans: List<SpanWithMeta>
    ): PageTextLayout {
        if (rawSpans.isEmpty()) {
            return PageTextLayout(pageIndex = pageIndex, indexedText = "", spans = emptyList())
        }
        val sb = StringBuilder()
        val indexed = mutableListOf<IndexedTextSpan>()

        for (item in rawSpans) {
            val rawText = DocumentSearchUtils.normalizeUnicode(item.span.text)
            if (rawText.isEmpty()) continue

            if (sb.isNotEmpty()) {
                if (item.needsNewlineBefore && sb.last() != '\n') {
                    sb.append('\n')
                } else if (item.needsSpaceBefore && !sb.last().isWhitespace() && !rawText.first().isWhitespace()) {
                    sb.append(' ')
                }
            }

            val start = sb.length
            sb.append(rawText)
            val end = sb.length
            val adjustedSpan = if (rawText.length == item.span.text.length) {
                item.span
            } else {
                item.span.copy(text = rawText, charProgress = FloatArray(0))
            }
            indexed.add(IndexedTextSpan(startChar = start, endChar = end, span = adjustedSpan))
        }

        return PageTextLayout(
            pageIndex = pageIndex,
            indexedText = sb.toString(),
            spans = indexed
        )
    }

    private fun parseContentStreamSpans(
        contentBytes: ByteArray,
        geometry: PdfPageGeometry,
        fonts: Map<String, PdfFontInfo>,
        fallbackCMap: PdfToUnicodeCMap,
        initialState: PdfGraphicsState,
        outSpans: MutableList<SpanWithMeta>
    ) {
        val content = String(contentBytes, Charsets.ISO_8859_1)
        val stateStack = ArrayDeque<PdfGraphicsState>()
        var state = initialState
        var tm = floatArrayOf(1f, 0f, 0f, 1f, 0f, 0f)
        var tlm = floatArrayOf(1f, 0f, 0f, 1f, 0f, 0f)
        var inTextBlock = false
        var pendingNewline = false
        var pendingSpace = false

        val operandStack = ArrayList<String>(16)

        fun activeFont(): PdfFontInfo? = state.fontAlias?.let { fonts[it] }
        fun activeCMap(): PdfToUnicodeCMap? = activeFont()?.cmap ?: fallbackCMap.takeIf { !it.isEmpty() }

        fun clearOperands() {
            operandStack.clear()
        }

        fun popFloat(indexFromEnd: Int = 0): Float? {
            val idx = operandStack.size - 1 - indexFromEnd
            if (idx !in operandStack.indices) return null
            return operandStack[idx].toFloatOrNull()
        }

        fun emitStringRun(
            decoded: String,
            advanceTextUnits: Float,
            glyphWidthsNorm: FloatArray?
        ) {
            if (decoded.isEmpty()) return
            val fontSize = abs(state.fontSize).coerceAtLeast(1f)
            val horizScale = (state.horizScalePct / 100f).coerceIn(0.1f, 5f)
            val rawWidth = if (advanceTextUnits > 0f) {
                advanceTextUnits
            } else {
                estimateTextAdvance(decoded, fontSize, horizScale, state.charSpace, state.wordSpace, activeFont())
            }
            val yMin = state.textRise - fontSize * 0.22f
            val yMax = state.textRise + fontSize * 0.88f

            // Transform 4 corners of run box through tm then ctm
            val combined = multiplyMatrix(tm, state.ctm)
            val p1 = transformPoint(0f, yMin, combined)
            val p2 = transformPoint(rawWidth, yMin, combined)
            val p3 = transformPoint(rawWidth, yMax, combined)
            val p4 = transformPoint(0f, yMax, combined)

            val normCorners = listOf(
                mapToNormalized(p1.first, p1.second, geometry),
                mapToNormalized(p2.first, p2.second, geometry),
                mapToNormalized(p3.first, p3.second, geometry),
                mapToNormalized(p4.first, p4.second, geometry)
            )
            if (normCorners.any { !it.first.isFinite() || !it.second.isFinite() }) {
                tm = multiplyMatrix(floatArrayOf(1f, 0f, 0f, 1f, if (rawWidth.isFinite()) rawWidth else 0f, 0f), tm)
                return
            }
            val left = normCorners.minOf { it.first }.coerceIn(0f, 1f)
            val right = normCorners.maxOf { it.first }.coerceIn(left, 1f)
            val top = normCorners.minOf { it.second }.coerceIn(0f, 1f)
            val bottom = normCorners.maxOf { it.second }.coerceIn(top, 1f)

            val rect = NormalizedTextRect(
                left = left,
                top = top,
                right = if (right - left < 0.002f) (left + 0.002f).coerceAtMost(1f) else right,
                bottom = if (bottom - top < 0.004f) (top + 0.004f).coerceAtMost(1f) else bottom
            )

            // Detect visual line jump vs horizontal gap from previous emitted span on same page
            val lastSpan = outSpans.lastOrNull()?.span
            var autoNewline = pendingNewline
            var autoSpace = pendingSpace
            if (!autoNewline && lastSpan != null) {
                val avgH = ((lastSpan.rect.height + rect.height) * 0.5f).coerceAtLeast(0.004f)
                if (abs(rect.centerY - lastSpan.rect.centerY) > avgH * 0.6f) {
                    autoNewline = true
                    autoSpace = false
                } else if (!autoSpace && rect.left - lastSpan.rect.right > avgH * 0.18f) {
                    autoSpace = true
                }
            }

            val progress = buildCharProgress(decoded, glyphWidthsNorm, activeFont())
            outSpans.add(
                SpanWithMeta(
                    span = PdfTextSpan(text = decoded, rect = rect, charProgress = progress),
                    needsNewlineBefore = autoNewline,
                    needsSpaceBefore = autoSpace
                )
            )
            pendingNewline = false
            pendingSpace = false

            // Advance text matrix horizontally
            tm = multiplyMatrix(floatArrayOf(1f, 0f, 0f, 1f, rawWidth, 0f), tm)
        }

        fun decodeAndEmitLiteral(rawBytes: ByteArray) {
            val font = activeFont()
            val cmap = activeCMap()
            val decoded = PdfTextExtractor.decodeLiteralBytesInternal(rawBytes, font, cmap)
            if (decoded.isEmpty()) return
            val (adv, progress) = computeAdvanceForRawBytes(
                rawBytes = rawBytes,
                decoded = decoded,
                font = font,
                fontSize = abs(state.fontSize).coerceAtLeast(1f),
                horizScale = (state.horizScalePct / 100f).coerceIn(0.1f, 5f),
                charSpace = state.charSpace,
                wordSpace = state.wordSpace
            )
            emitStringRun(decoded, adv, progress)
        }

        fun decodeAndEmitHex(hex: String) {
            val font = activeFont()
            val cmap = activeCMap()
            val decoded = PdfTextExtractor.decodeHexStringInternal(hex, font, cmap)
            if (decoded.isEmpty()) return
            val cleanHex = hex.filter { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }
            val padded = if (cleanHex.length % 2 == 1) "${cleanHex}0" else cleanHex
            val rawBytes = if (padded.length >= 2) {
                ByteArray(padded.length / 2) { idx ->
                    padded.substring(idx * 2, idx * 2 + 2).toInt(16).toByte()
                }
            } else {
                ByteArray(0)
            }
            val (adv, progress) = computeAdvanceForRawBytes(
                rawBytes = rawBytes,
                decoded = decoded,
                font = font,
                fontSize = abs(state.fontSize).coerceAtLeast(1f),
                horizScale = (state.horizScalePct / 100f).coerceIn(0.1f, 5f),
                charSpace = state.charSpace,
                wordSpace = state.wordSpace
            )
            emitStringRun(decoded, adv, progress)
        }

        fun processTjArray(arrayStartIdx: Int): Int {
            var i = arrayStartIdx + 1
            val fontSize = abs(state.fontSize).coerceAtLeast(1f)
            val horizScale = (state.horizScalePct / 100f).coerceIn(0.1f, 5f)
            while (i < content.length) {
                val c = content[i]
                when {
                    c == ']' -> return i + 1
                    c == '(' -> {
                        val (rawBytes, nextIdx) = PdfTextExtractor.readPdfLiteralStringBytesInternal(content, i)
                        decodeAndEmitLiteral(rawBytes)
                        i = if (nextIdx > i) nextIdx else i + 1
                    }
                    c == '<' && (i + 1 >= content.length || content[i + 1] != '<') -> {
                        val endHex = content.indexOf('>', i + 1)
                        if (endHex > i) {
                            decodeAndEmitHex(content.substring(i + 1, endHex))
                            i = endHex + 1
                        } else {
                            i++
                        }
                    }
                    c == '-' || c == '+' || c == '.' || c.isDigit() -> {
                        var endNum = i + 1
                        while (endNum < content.length &&
                            (content[endNum].isDigit() || content[endNum] == '.')
                        ) {
                            endNum++
                        }
                        val num = content.substring(i, endNum).toFloatOrNull()
                        if (num != null) {
                            val tx = (-num / 1000f) * fontSize * horizScale
                            tm = multiplyMatrix(floatArrayOf(1f, 0f, 0f, 1f, tx, 0f), tm)
                            if (num <= -140f) {
                                pendingSpace = true
                            }
                        }
                        i = endNum
                    }
                    else -> i++
                }
            }
            return i
        }

        var lastLiteralBytes: ByteArray? = null
        var lastHexString: String? = null
        var i = 0

        while (i < content.length) {
            val ch = content[i]
            when {
                ch.isWhitespace() -> i++
                ch == '%' -> {
                    while (i < content.length && content[i] != '\n' && content[i] != '\r') i++
                }
                ch == '(' -> {
                    val (rawBytes, nextIdx) = PdfTextExtractor.readPdfLiteralStringBytesInternal(content, i)
                    lastLiteralBytes = rawBytes
                    lastHexString = null
                    i = if (nextIdx > i) nextIdx else i + 1
                }
                ch == '<' && i + 1 < content.length && content[i + 1] == '<' -> {
                    // Skip inline dictionary << ... >>
                    var depth = 0
                    while (i < content.length - 1) {
                        if (content[i] == '<' && content[i + 1] == '<') {
                            depth++; i += 2
                        } else if (content[i] == '>' && content[i + 1] == '>') {
                            depth--; i += 2
                            if (depth <= 0) break
                        } else {
                            i++
                        }
                    }
                }
                ch == '<' -> {
                    val endHex = content.indexOf('>', i + 1)
                    if (endHex > i) {
                        lastHexString = content.substring(i + 1, endHex)
                        lastLiteralBytes = null
                        i = endHex + 1
                    } else {
                        i++
                    }
                }
                ch == '[' -> {
                    val afterWsCheckIdx = findNextNonWhitespaceAfterBracket(content, i)
                    if (inTextBlock && afterWsCheckIdx != null && content.startsWith("TJ", afterWsCheckIdx)) {
                        val afterArray = processTjArray(i)
                        val nextPos = max(afterArray, afterWsCheckIdx + 2)
                        i = if (nextPos > i) nextPos else i + 1
                        clearOperands()
                    } else {
                        // Skip non-TJ array
                        var depth = 1
                        i++
                        while (i < content.length && depth > 0) {
                            when (content[i]) {
                                '(' -> {
                                    val nextIdx = PdfTextExtractor.readPdfLiteralStringBytesInternal(content, i).second
                                    i = if (nextIdx > i) nextIdx else i + 1
                                }
                                '[' -> { depth++; i++ }
                                ']' -> { depth--; i++ }
                                else -> i++
                            }
                        }
                        clearOperands()
                    }
                }
                ch == '/' -> {
                    var end = i + 1
                    while (end < content.length && !content[end].isWhitespace() &&
                        content[end] !in charArrayOf('/', '(', ')', '<', '>', '[', ']', '{', '}', '%')
                    ) {
                        end++
                    }
                    operandStack.add(content.substring(i + 1, end))
                    i = end
                }
                ch == '\'' -> {
                    if (inTextBlock) {
                        val move = floatArrayOf(1f, 0f, 0f, 1f, 0f, -state.leading)
                        tlm = multiplyMatrix(move, tlm)
                        tm = tlm.copyOf()
                        pendingNewline = true
                        lastLiteralBytes?.let { decodeAndEmitLiteral(it) }
                            ?: lastHexString?.let { decodeAndEmitHex(it) }
                    }
                    lastLiteralBytes = null
                    lastHexString = null
                    clearOperands()
                    i++
                }
                ch == '"' -> {
                    if (inTextBlock) {
                        val aw = popFloat(1)
                        val ac = popFloat(0)
                        if (aw != null) state.wordSpace = aw
                        if (ac != null) state.charSpace = ac
                        val move = floatArrayOf(1f, 0f, 0f, 1f, 0f, -state.leading)
                        tlm = multiplyMatrix(move, tlm)
                        tm = tlm.copyOf()
                        pendingNewline = true
                        lastLiteralBytes?.let { decodeAndEmitLiteral(it) }
                            ?: lastHexString?.let { decodeAndEmitHex(it) }
                    }
                    lastLiteralBytes = null
                    lastHexString = null
                    clearOperands()
                    i++
                }
                else -> {
                    var end = i
                    while (end < content.length && !content[end].isWhitespace() &&
                        content[end] !in charArrayOf('/', '(', ')', '<', '>', '[', ']', '{', '}', '%', '\'', '"')
                    ) {
                        end++
                    }
                    if (end == i) {
                        i++
                        continue
                    }
                    val token = content.substring(i, end)
                    i = end

                    if (NUMBER_TOKEN_REGEX.matches(token)) {
                        operandStack.add(token)
                        if (operandStack.size > 32) operandStack.removeAt(0)
                        continue
                    }

                    when (token) {
                        "q" -> {
                            if (stateStack.size < 128) {
                                stateStack.addLast(state.copy())
                            }
                        }
                        "Q" -> {
                            if (stateStack.isNotEmpty()) {
                                state = stateStack.removeLast()
                            }
                        }
                        "cm" -> {
                            val f = popFloat(0)
                            val e = popFloat(1)
                            val d = popFloat(2)
                            val c = popFloat(3)
                            val b = popFloat(4)
                            val a = popFloat(5)
                            if (a != null && b != null && c != null && d != null && e != null && f != null) {
                                state.ctm = multiplyMatrix(floatArrayOf(a, b, c, d, e, f), state.ctm)
                            }
                        }
                        "BT" -> {
                            inTextBlock = true
                            tm = floatArrayOf(1f, 0f, 0f, 1f, 0f, 0f)
                            tlm = floatArrayOf(1f, 0f, 0f, 1f, 0f, 0f)
                        }
                        "ET" -> {
                            inTextBlock = false
                            pendingNewline = true
                        }
                        "Tf" -> {
                            val size = popFloat(0)
                            val alias = operandStack.getOrNull(operandStack.size - 2)
                            if (alias != null) state.fontAlias = alias
                            if (size != null && size != 0f) state.fontSize = size
                        }
                        "Tc" -> popFloat(0)?.let { state.charSpace = it }
                        "Tw" -> popFloat(0)?.let { state.wordSpace = it }
                        "Tz" -> popFloat(0)?.let { state.horizScalePct = it }
                        "TL" -> popFloat(0)?.let { state.leading = it }
                        "Ts" -> popFloat(0)?.let { state.textRise = it }
                        "Tm" -> {
                            val f = popFloat(0)
                            val e = popFloat(1)
                            val d = popFloat(2)
                            val c = popFloat(3)
                            val b = popFloat(4)
                            val a = popFloat(5)
                            if (a != null && b != null && c != null && d != null && e != null && f != null) {
                                val next = floatArrayOf(a, b, c, d, e, f)
                                val dy = abs(f - tlm[5])
                                if (dy > abs(state.fontSize) * 0.45f) {
                                    pendingNewline = true
                                } else if (e - tlm[4] > abs(state.fontSize) * 0.18f) {
                                    pendingSpace = true
                                }
                                tm = next
                                tlm = next.copyOf()
                            }
                        }
                        "Td" -> {
                            val ty = popFloat(0) ?: 0f
                            val tx = popFloat(1) ?: 0f
                            tlm = multiplyMatrix(floatArrayOf(1f, 0f, 0f, 1f, tx, ty), tlm)
                            tm = tlm.copyOf()
                            if (abs(ty) > 0.5f) pendingNewline = true
                            else if (tx > abs(state.fontSize) * 0.18f) pendingSpace = true
                        }
                        "TD" -> {
                            val ty = popFloat(0) ?: 0f
                            val tx = popFloat(1) ?: 0f
                            state.leading = -ty
                            tlm = multiplyMatrix(floatArrayOf(1f, 0f, 0f, 1f, tx, ty), tlm)
                            tm = tlm.copyOf()
                            if (abs(ty) > 0.5f) pendingNewline = true
                            else if (tx > abs(state.fontSize) * 0.18f) pendingSpace = true
                        }
                        "T*" -> {
                            tlm = multiplyMatrix(floatArrayOf(1f, 0f, 0f, 1f, 0f, -state.leading), tlm)
                            tm = tlm.copyOf()
                            pendingNewline = true
                        }
                        "Tj" -> {
                            if (inTextBlock) {
                                lastLiteralBytes?.let { decodeAndEmitLiteral(it) }
                                    ?: lastHexString?.let { decodeAndEmitHex(it) }
                            }
                            lastLiteralBytes = null
                            lastHexString = null
                        }
                    }
                    clearOperands()
                }
            }
        }
    }

    private fun findNextNonWhitespaceAfterBracket(content: String, openBracketIdx: Int): Int? {
        var depth = 1
        var i = openBracketIdx + 1
        while (i < content.length && depth > 0) {
            when (content[i]) {
                '(' -> {
                    val nextIdx = PdfTextExtractor.readPdfLiteralStringBytesInternal(content, i).second
                    i = if (nextIdx > i) nextIdx else i + 1
                }
                '[' -> { depth++; i++ }
                ']' -> { depth--; i++ }
                else -> i++
            }
        }
        while (i < content.length && content[i].isWhitespace()) i++
        return if (i < content.length) i else null
    }

    private fun computeAdvanceForRawBytes(
        rawBytes: ByteArray,
        decoded: String,
        font: PdfFontInfo?,
        fontSize: Float,
        horizScale: Float,
        charSpace: Float,
        wordSpace: Float
    ): Pair<Float, FloatArray?> {
        if (decoded.isEmpty()) return 0f to null
        val isTwoByte = font?.cmap != null && font.cmap.twoByteMap.isNotEmpty() && rawBytes.size % 2 == 0
        val widths = font?.widths.orEmpty()
        val defaultWidth = font?.defaultWidth ?: 520f

        if (widths.isNotEmpty() && rawBytes.isNotEmpty()) {
            var total = 0f
            val rawAdvances = ArrayList<Float>()
            if (isTwoByte) {
                var idx = 0
                while (idx + 1 < rawBytes.size) {
                    val code = ((rawBytes[idx].toInt() and 0xFF) shl 8) or (rawBytes[idx + 1].toInt() and 0xFF)
                    val w = widths[code] ?: defaultWidth
                    val step = (w / 1000f * fontSize + charSpace + if (code == 32) wordSpace else 0f) * horizScale
                    rawAdvances.add(step.coerceAtLeast(0f))
                    total += step.coerceAtLeast(0f)
                    idx += 2
                }
            } else {
                for (b in rawBytes) {
                    val code = b.toInt() and 0xFF
                    val w = widths[code] ?: estimateCharWidthThousandths(code.toChar())
                    val step = (w / 1000f * fontSize + charSpace + if (code == 32) wordSpace else 0f) * horizScale
                    rawAdvances.add(step.coerceAtLeast(0f))
                    total += step.coerceAtLeast(0f)
                }
            }
            if (total > 0f && rawAdvances.size == decoded.length) {
                val progress = FloatArray(decoded.length + 1)
                var acc = 0f
                for (k in decoded.indices) {
                    progress[k] = (acc / total).coerceIn(0f, 1f)
                    acc += rawAdvances[k]
                }
                progress[decoded.length] = 1f
                return total to progress
            }
            if (total > 0f) {
                return total to null
            }
        }

        val estimated = estimateTextAdvance(decoded, fontSize, horizScale, charSpace, wordSpace, font)
        return estimated to null
    }

    private fun estimateTextAdvance(
        text: String,
        fontSize: Float,
        horizScale: Float,
        charSpace: Float,
        wordSpace: Float,
        font: PdfFontInfo?
    ): Float {
        var total = 0f
        val isKruti = font?.isKrutiFont == true
        for (ch in text) {
            val w = if (isKruti) {
                estimateKrutiCharWidthThousandths(ch)
            } else {
                estimateCharWidthThousandths(ch)
            }
            val extra = charSpace + if (ch == ' ') wordSpace else 0f
            total += ((w / 1000f) * fontSize + extra).coerceAtLeast(0f) * horizScale
        }
        return total
    }

    private fun buildCharProgress(
        text: String,
        overrideProgress: FloatArray?,
        font: PdfFontInfo?
    ): FloatArray {
        if (overrideProgress != null && overrideProgress.size == text.length + 1) {
            return overrideProgress
        }
        val len = text.length
        if (len <= 0) return FloatArray(0)
        val isKruti = font?.isKrutiFont == true
        val weights = FloatArray(len)
        var sum = 0f
        for (idx in text.indices) {
            val w = if (isKruti) {
                estimateKrutiCharWidthThousandths(text[idx])
            } else {
                estimateCharWidthThousandths(text[idx])
            }
            weights[idx] = w
            sum += w
        }
        if (sum <= 0f) return FloatArray(0)
        val progress = FloatArray(len + 1)
        var acc = 0f
        for (idx in text.indices) {
            progress[idx] = (acc / sum).coerceIn(0f, 1f)
            acc += weights[idx]
        }
        progress[len] = 1f
        return progress
    }

    private fun estimateCharWidthThousandths(ch: Char): Float {
        return when {
            // Combining Devanagari/Indic marks take ~0 horizontal advance (virama/matra/anusvara)
            ch in '\u0900'..'\u0903' -> 80f
            ch in '\u093A'..'\u094D' -> if (ch == '\u093E' || ch == '\u093F' || ch == '\u0940' || ch == '\u0949' || ch == '\u094B' || ch == '\u094C') 260f else 40f
            ch in '\u0951'..'\u0957' -> 0f
            ch in '\u0962'..'\u0963' -> 40f
            ch in '\u0904'..'\u0939' -> 620f
            ch in '\u0958'..'\u0961' -> 620f
            ch in '\u0966'..'\u096F' -> 540f
            ch == ' ' || ch == '\t' -> 278f
            ch in "iIlj1.,:;'|!`" -> 260f
            ch in "frt()[]{}-/" -> 333f
            ch in "mwMW@%" -> 840f
            ch in 'A'..'Z' -> 667f
            ch in '0'..'9' -> 556f
            ch.code in 0x4E00..0x9FFF -> 1000f
            else -> 510f
        }
    }

    private fun estimateKrutiCharWidthThousandths(ch: Char): Float {
        return when (ch) {
            ' ' -> 260f
            'f', 'k', 'h', 'w', 'q', 's', 'S', 'a', '`' -> 220f
            'l', 'i', 'r', 't' -> 420f
            else -> 540f
        }
    }

    private fun multiplyMatrix(m1: FloatArray, m2: FloatArray): FloatArray {
        val a1 = m1[0]; val b1 = m1[1]
        val c1 = m1[2]; val d1 = m1[3]
        val e1 = m1[4]; val f1 = m1[5]
        val a2 = m2[0]; val b2 = m2[1]
        val c2 = m2[2]; val d2 = m2[3]
        val e2 = m2[4]; val f2 = m2[5]
        return floatArrayOf(
            a1 * a2 + b1 * c2,
            a1 * b2 + b1 * d2,
            c1 * a2 + d1 * c2,
            c1 * b2 + d1 * d2,
            e1 * a2 + f1 * c2 + e2,
            e1 * b2 + f1 * d2 + f2
        )
    }

    private fun transformPoint(x: Float, y: Float, m: FloatArray): Pair<Float, Float> {
        return (m[0] * x + m[2] * y + m[4]) to (m[1] * x + m[3] * y + m[5])
    }

    private fun mapToNormalized(x: Float, y: Float, geometry: PdfPageGeometry): Pair<Float, Float> {
        val box = geometry.box
        val u = (x - box.x0) / box.width
        val v = (box.y1 - y) / box.height
        return when (((geometry.rotateDegrees % 360) + 360) % 360) {
            90 -> (1f - v) to u
            180 -> (1f - u) to (1f - v)
            270 -> v to (1f - u)
            else -> u to v
        }
    }
}
