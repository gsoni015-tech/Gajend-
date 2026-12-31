package com.example.ui.components

import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.BaselineShift
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.size.Precision
import coil.size.Size
import coil.transform.Transformation
import com.example.pdf.text.DocumentSearchUtils
import com.example.reader.ExcelVAlign
import com.example.reader.WordAlign
import com.example.reader.WordMediaElement
import com.example.reader.WordParagraph
import com.example.reader.WordRun
import com.example.reader.WordVertAlign
import com.example.ui.theme.AppFonts
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.TextTertiary
import com.example.util.ScriptFontMapper
import kotlin.math.roundToInt

enum class WordViewMode(val label: String) {
    READING("Reading"),
    PAGE_LAYOUT("Page Layout")
}

enum class WordReaderTheme(
    val label: String,
    val background: Color,
    val paperSurface: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val tableHeaderBg: Color,
    val border: Color,
    val linkColor: Color,
    val headingColor: Color,
    val searchHighlight: Color,
    val searchActiveHighlight: Color
) {
    LIGHT(
        label = "Light",
        background = Color(0xFFF1F5F9),
        paperSurface = Color(0xFFFFFFFF),
        textPrimary = Color(0xFF0F172A),
        textSecondary = Color(0xFF475569),
        tableHeaderBg = Color(0xFFF1F5F9),
        border = Color(0xFFCBD5E1),
        linkColor = Color(0xFF1D4ED8),
        headingColor = Color(0xFF1E3A8A),
        searchHighlight = Color(0xFFFEF9C3),
        searchActiveHighlight = Color(0xFFFDE047)
    ),
    SEPIA(
        label = "Sepia",
        background = Color(0xFFEDE2CE),
        paperSurface = Color(0xFFFBF3E4),
        textPrimary = Color(0xFF3E2F1C),
        textSecondary = Color(0xFF6B573F),
        tableHeaderBg = Color(0xFFF0E4CE),
        border = Color(0xFFD5C3A5),
        linkColor = Color(0xFF8C4A1C),
        headingColor = Color(0xFF5C3415),
        searchHighlight = Color(0xFFF6D98B),
        searchActiveHighlight = Color(0xFFF2BE42)
    ),
    DARK(
        label = "Dark",
        background = Color(0xFF0B1120),
        paperSurface = Color(0xFF131C31),
        textPrimary = Color(0xFFE2E8F0),
        textSecondary = Color(0xFF94A3B8),
        tableHeaderBg = Color(0xFF1E293B),
        border = Color(0xFF334155),
        linkColor = Color(0xFF60A5FA),
        headingColor = Color(0xFF93C5FD),
        searchHighlight = Color(0xFF4D4216),
        searchActiveHighlight = Color(0xFF856D0E)
    )
}

/**
 * Coil Transformation that crops normalized OOXML `<a:srcRect>` edge fractions.
 */
private class CropFractionTransformation(
    private val left: Float,
    private val top: Float,
    private val right: Float,
    private val bottom: Float
) : Transformation {
    override val cacheKey: String =
        "crop_${(left * 1000).roundToInt()}_${(top * 1000).roundToInt()}_${(right * 1000).roundToInt()}_${(bottom * 1000).roundToInt()}"

    override suspend fun transform(input: Bitmap, size: Size): Bitmap {
        val w = input.width
        val h = input.height
        if (w <= 1 || h <= 1) return input
        val x = (w * left.coerceIn(0f, 0.49f)).roundToInt().coerceIn(0, w - 1)
        val y = (h * top.coerceIn(0f, 0.49f)).roundToInt().coerceIn(0, h - 1)
        val cropW = (w * (1f - left - right).coerceIn(0.02f, 1f)).roundToInt().coerceIn(1, w - x)
        val cropH = (h * (1f - top - bottom).coerceIn(0.02f, 1f)).roundToInt().coerceIn(1, h - y)
        return if (x == 0 && y == 0 && cropW == w && cropH == h) {
            input
        } else {
            Bitmap.createBitmap(input, x, y, cropW, cropH)
        }
    }
}

fun WordAlign.toTextAlign(): TextAlign = when (this) {
    WordAlign.CENTER -> TextAlign.Center
    WordAlign.RIGHT -> TextAlign.End
    WordAlign.JUSTIFY -> TextAlign.Justify
    WordAlign.LEFT -> TextAlign.Start
}

private fun WordAlign.toBoxHorizontalAlignment(): Alignment.Horizontal = when (this) {
    WordAlign.CENTER -> Alignment.CenterHorizontally
    WordAlign.RIGHT -> Alignment.End
    else -> Alignment.Start
}

fun buildWordRunSpanStyle(
    run: WordRun,
    selectedFontOverride: AppFonts.SupportedFont?,
    scale: Float,
    isHeadingOrBold: Boolean,
    defaultColor: Color,
    linkColor: Color,
    isDarkTheme: Boolean = false
): SpanStyle {
    val font = selectedFontOverride ?: run.detectedFont
    val hasUnderline = run.isUnderline || run.isDoubleUnderline || !run.hyperlinkUrl.isNullOrBlank()
    val dec = when {
        hasUnderline && run.isStrike -> TextDecoration.combine(
            listOf(TextDecoration.Underline, TextDecoration.LineThrough)
        )
        hasUnderline -> TextDecoration.Underline
        run.isStrike -> TextDecoration.LineThrough
        else -> TextDecoration.None
    }
    val rawColor = run.textColorArgb?.let { Color(it.toInt()) }
    val resolvedColor = when {
        !run.hyperlinkUrl.isNullOrBlank() && rawColor == null -> linkColor
        rawColor != null && isDarkTheme && isVeryDarkColor(rawColor) -> defaultColor
        rawColor != null -> rawColor
        else -> defaultColor
    }
    val baseSizePt = run.fontSizePt ?: androidx.compose.ui.unit.TextUnit.Unspecified.value
    val adjustedSize = when {
        run.fontSizePt != null -> {
            val factor = when (run.vertAlign) {
                WordVertAlign.SUPERSCRIPT, WordVertAlign.SUBSCRIPT -> 0.72f
                WordVertAlign.BASELINE -> if (run.isSmallCaps) 0.85f else 1f
            }
            (baseSizePt * factor * scale).coerceIn(5f, 44f).sp
        }
        run.vertAlign != WordVertAlign.BASELINE -> (10f * scale).coerceIn(6f, 22f).sp
        run.isSmallCaps -> (11f * scale).coerceIn(6f, 28f).sp
        else -> androidx.compose.ui.unit.TextUnit.Unspecified
    }
    val baseline = when (run.vertAlign) {
        WordVertAlign.SUPERSCRIPT -> BaselineShift.Superscript
        WordVertAlign.SUBSCRIPT -> BaselineShift.Subscript
        WordVertAlign.BASELINE -> BaselineShift.None
    }
    return SpanStyle(
        fontFamily = font.fontFamily,
        fontWeight = if (isHeadingOrBold || run.isBold) FontWeight.Bold else FontWeight.Normal,
        fontStyle = if (run.isItalic) FontStyle.Italic else FontStyle.Normal,
        color = resolvedColor,
        background = run.highlightArgb?.let { Color(it.toInt()) } ?: Color.Unspecified,
        textDecoration = dec,
        fontSize = adjustedSize,
        baselineShift = baseline
    )
}

fun isVeryDarkColor(color: Color): Boolean {
    val lum = 0.299f * color.red + 0.587f * color.green + 0.114f * color.blue
    return lum < 0.22f
}

fun formatRunDisplayText(run: WordRun): String {
    return if (run.isAllCaps || run.isSmallCaps) run.text.uppercase() else run.text
}

/**
 * Appends a Word run using script-aware Hindi vs English segmentation.
 * When the user selects Kruti Dev, ONLY Hindi portions receive the Kruti Dev font
 * (with Unicode-to-Kruti-Dev auto-mapping when Unicode Devanagari is present);
 * English/Latin words stay untouched in a crisp Latin font.
 */
fun androidx.compose.ui.text.AnnotatedString.Builder.appendScriptAwareWordRun(
    displayText: String,
    baseStyle: SpanStyle,
    selectedFontOverride: AppFonts.SupportedFont?,
    fallbackLatinFont: AppFonts.SupportedFont = AppFonts.SupportedFont.ENGLISH_OPEN_SANS
) {
    if (displayText.isEmpty()) return
    if (selectedFontOverride != AppFonts.SupportedFont.KRUTI_DEV &&
        selectedFontOverride != AppFonts.SupportedFont.HINDI_NOTO
    ) {
        withStyle(baseStyle) {
            append(displayText)
        }
        return
    }
    val segments = ScriptFontMapper.segmentByScript(displayText, treatAsKrutiWhenLikely = true)
    for (seg in segments) {
        when (seg.script) {
            ScriptFontMapper.ScriptType.HINDI_DEVANAGARI -> {
                if (selectedFontOverride == AppFonts.SupportedFont.KRUTI_DEV) {
                    val mapped = ScriptFontMapper.unicodeToKrutiDev(seg.text)
                    withStyle(baseStyle.copy(fontFamily = AppFonts.SupportedFont.KRUTI_DEV.fontFamily)) {
                        append(mapped)
                    }
                } else {
                    withStyle(baseStyle.copy(fontFamily = AppFonts.SupportedFont.HINDI_NOTO.fontFamily)) {
                        append(seg.text)
                    }
                }
            }
            ScriptFontMapper.ScriptType.HINDI_KRUTI_DEV -> {
                withStyle(baseStyle.copy(fontFamily = AppFonts.SupportedFont.KRUTI_DEV.fontFamily)) {
                    append(seg.text)
                }
            }
            ScriptFontMapper.ScriptType.LATIN_ENGLISH,
            ScriptFontMapper.ScriptType.NEUTRAL -> {
                withStyle(baseStyle.copy(fontFamily = fallbackLatinFont.fontFamily)) {
                    append(seg.text)
                }
            }
        }
    }
}

@Composable
fun WordMediaElementView(
    element: WordMediaElement,
    scale: Float,
    selectedFontOverride: AppFonts.SupportedFont?,
    modifier: Modifier = Modifier,
    textColor: Color = TextPrimary,
    secondaryTextColor: Color = TextSecondary,
    surfaceBg: Color = Color.White,
    headerBg: Color = Color(0xFFF1F5F9),
    linkColor: Color = Color(0xFF1D4ED8),
    isDarkTheme: Boolean = false,
    searchQuery: String = "",
    isKrutiActive: Boolean = false,
    searchHighlightColor: Color = Color(0xFFFDE047),
    onHyperlinkClick: ((String) -> Unit)? = null
) {
    val context = LocalContext.current
    when (element) {
        is WordMediaElement.ImageBlock -> {
            if (element.imageBytes.isEmpty()) return
            val hasCrop = element.cropLeftFraction > 0.005f ||
                element.cropTopFraction > 0.005f ||
                element.cropRightFraction > 0.005f ||
                element.cropBottomFraction > 0.005f
            val request = remember(
                element.mediaPath,
                element.imageBytes.size,
                element.cropLeftFraction,
                element.cropTopFraction,
                element.cropRightFraction,
                element.cropBottomFraction
            ) {
                val cropKey = if (hasCrop) {
                    "_c${(element.cropLeftFraction * 100).roundToInt()}_${(element.cropTopFraction * 100).roundToInt()}_${(element.cropRightFraction * 100).roundToInt()}_${(element.cropBottomFraction * 100).roundToInt()}"
                } else ""
                ImageRequest.Builder(context)
                    .data(element.imageBytes)
                    .memoryCacheKey("${element.mediaPath}_${element.imageBytes.size}$cropKey")
                    .size(1280)
                    .precision(Precision.INEXACT)
                    .crossfade(false)
                    .apply {
                        if (hasCrop) {
                            transformations(
                                CropFractionTransformation(
                                    left = element.cropLeftFraction,
                                    top = element.cropTopFraction,
                                    right = element.cropRightFraction,
                                    bottom = element.cropBottomFraction
                                )
                            )
                        }
                    }
                    .build()
            }
            Column(
                modifier = modifier
                    .fillMaxWidth()
                    .padding(vertical = (4.dp * scale).coerceIn(2.dp, 12.dp)),
                horizontalAlignment = element.align.toBoxHorizontalAlignment()
            ) {
                val imgMod = when {
                    element.widthDp != null && element.heightDp != null -> Modifier
                        .widthIn(max = (element.widthDp * scale).coerceIn(24f, 700f).dp)
                        .fillMaxWidth()
                        .height((element.heightDp * scale).coerceIn(20f, 900f).dp)
                    element.widthDp != null -> {
                        val w = (element.widthDp * scale).coerceIn(24f, 700f)
                        Modifier
                            .widthIn(max = w.dp)
                            .fillMaxWidth()
                            .heightIn(min = 24.dp, max = 720.dp)
                    }
                    else -> Modifier
                        .fillMaxWidth()
                        .heightIn(max = 720.dp)
                }
                AsyncImage(
                    model = request,
                    contentDescription = element.name,
                    contentScale = if (element.widthDp != null && element.heightDp != null) {
                        ContentScale.Fit
                    } else {
                        ContentScale.FillWidth
                    },
                    modifier = imgMod.graphicsLayer {
                        rotationZ = element.rotationDeg
                    }
                )
            }
        }
        is WordMediaElement.ShapeBlock -> {
            Column(
                modifier = modifier
                    .fillMaxWidth()
                    .padding(vertical = (4.dp * scale).coerceIn(2.dp, 10.dp)),
                horizontalAlignment = element.align.toBoxHorizontalAlignment()
            ) {
                ExcelShapeDrawingView(
                    item = element.shape,
                    scale = scale,
                    modifier = Modifier.size(
                        width = (element.widthDp * scale).coerceIn(24f, 700f).dp,
                        height = (element.heightDp * scale).coerceIn(10f, 600f).dp
                    )
                )
            }
        }
        is WordMediaElement.ChartBlock -> {
            Column(
                modifier = modifier
                    .fillMaxWidth()
                    .padding(vertical = (6.dp * scale).coerceIn(3.dp, 14.dp)),
                horizontalAlignment = element.align.toBoxHorizontalAlignment()
            ) {
                ExcelChartDrawingView(
                    item = element.chart,
                    scale = scale,
                    modifier = Modifier.size(
                        width = (element.widthDp * scale).coerceIn(140f, 680f).dp,
                        height = (element.heightDp * scale).coerceIn(110f, 480f).dp
                    )
                )
            }
        }
        is WordMediaElement.TableBlock -> {
            WordTableBlockView(
                table = element,
                scale = scale,
                selectedFontOverride = selectedFontOverride,
                textColor = textColor,
                secondaryTextColor = secondaryTextColor,
                surfaceBg = surfaceBg,
                headerBg = headerBg,
                linkColor = linkColor,
                isDarkTheme = isDarkTheme,
                searchQuery = searchQuery,
                isKrutiActive = isKrutiActive,
                searchHighlightColor = searchHighlightColor,
                onHyperlinkClick = onHyperlinkClick,
                modifier = modifier
            )
        }
        WordMediaElement.PageBreakBlock -> {
            Row(
                modifier = modifier
                    .fillMaxWidth()
                    .padding(vertical = (10.dp * scale).coerceIn(6.dp, 20.dp)),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                HorizontalDivider(modifier = Modifier.weight(1f), color = secondaryTextColor.copy(alpha = 0.35f))
                Text(
                    text = "Page Break",
                    fontSize = 10.sp,
                    color = secondaryTextColor
                )
                HorizontalDivider(modifier = Modifier.weight(1f), color = secondaryTextColor.copy(alpha = 0.35f))
            }
        }
    }
}

@Composable
private fun WordTableBlockView(
    table: WordMediaElement.TableBlock,
    scale: Float,
    selectedFontOverride: AppFonts.SupportedFont?,
    textColor: Color,
    secondaryTextColor: Color,
    surfaceBg: Color,
    headerBg: Color,
    linkColor: Color,
    isDarkTheme: Boolean,
    searchQuery: String,
    isKrutiActive: Boolean,
    searchHighlightColor: Color,
    onHyperlinkClick: ((String) -> Unit)?,
    modifier: Modifier = Modifier
) {
    val hScroll = rememberScrollState()
    val scaledColWidths = remember(table.colWidthsDp, scale) {
        table.colWidthsDp.map { (it * scale).coerceIn(30f, 420f) }
    }
    val tableDirection = if (table.isRtl) LayoutDirection.Rtl else LayoutDirection.Ltr
    CompositionLocalProvider(LocalLayoutDirection provides tableDirection) {
        Column(
            modifier = modifier
                .fillMaxWidth()
                .padding(vertical = (6.dp * scale).coerceIn(3.dp, 14.dp))
                .horizontalScroll(hScroll)
        ) {
            table.rows.forEach { row ->
                val rowMinH = row.minHeightDp?.let { (it * scale).coerceIn(14f, 240f).dp } ?: 0.dp
                Row(
                    modifier = Modifier
                        .background(surfaceBg)
                        .heightIn(min = rowMinH)
                ) {
                    var colCursor = 0
                    for (cell in row.cells) {
                        val span = cell.gridSpan.coerceAtLeast(1)
                        val cellW = cell.widthDp?.let { (it * scale).coerceIn(30f, 520f) }
                            ?: (0 until span).fold(0f) { acc, off ->
                                acc + (scaledColWidths.getOrNull(colCursor + off) ?: (90f * scale))
                            }.coerceAtLeast(30f)
                        val rawBg = cell.bgArgb?.let { Color(it.toInt()) }
                        val bg = when {
                            rawBg != null && isDarkTheme && rawBg.red > 0.85f && rawBg.green > 0.85f && rawBg.blue > 0.85f ->
                                if (row.isHeader) headerBg else surfaceBg
                            rawBg != null -> rawBg
                            row.isHeader -> headerBg
                            else -> surfaceBg
                        }
                        val borderCol = Color((cell.borderColorArgb ?: table.borderColorArgb).toInt()).let {
                            if (isDarkTheme && isVeryDarkColor(it)) secondaryTextColor.copy(alpha = 0.55f) else it
                        }
                        val vAlign = when (cell.vAlign) {
                            ExcelVAlign.CENTER -> Alignment.CenterStart
                            ExcelVAlign.BOTTOM -> Alignment.BottomStart
                            ExcelVAlign.TOP -> Alignment.TopStart
                        }
                        Box(
                            modifier = Modifier
                                .width(cellW.dp)
                                .heightIn(min = rowMinH)
                                .background(bg)
                                .drawBehind {
                                    if (cell.borderTop) {
                                        val sw = cell.borderTopWidthDp.coerceIn(0.4f, 4f).dp.toPx()
                                        drawLine(borderCol, Offset(0f, 0f), Offset(size.width, 0f), sw)
                                    }
                                    if (cell.borderBottom) {
                                        val sw = cell.borderBottomWidthDp.coerceIn(0.4f, 4f).dp.toPx()
                                        drawLine(borderCol, Offset(0f, size.height), Offset(size.width, size.height), sw)
                                    }
                                    if (cell.borderLeft) {
                                        val sw = cell.borderLeftWidthDp.coerceIn(0.4f, 4f).dp.toPx()
                                        drawLine(borderCol, Offset(0f, 0f), Offset(0f, size.height), sw)
                                    }
                                    if (cell.borderRight) {
                                        val sw = cell.borderRightWidthDp.coerceIn(0.4f, 4f).dp.toPx()
                                        drawLine(borderCol, Offset(size.width, 0f), Offset(size.width, size.height), sw)
                                    }
                                }
                                .padding(
                                    horizontal = (6.dp * scale).coerceIn(2.dp, 12.dp),
                                    vertical = (4.dp * scale).coerceIn(2.dp, 10.dp)
                                ),
                            contentAlignment = vAlign
                        ) {
                            if (!cell.vMergeContinue) {
                                Column(modifier = Modifier.fillMaxWidth()) {
                                    cell.paragraphs.forEach { p ->
                                        WordCellParagraphView(
                                            para = p,
                                            isHeaderRow = row.isHeader,
                                            scale = scale,
                                            selectedFontOverride = selectedFontOverride,
                                            textColor = textColor,
                                            secondaryTextColor = secondaryTextColor,
                                            surfaceBg = surfaceBg,
                                            headerBg = headerBg,
                                            linkColor = linkColor,
                                            isDarkTheme = isDarkTheme,
                                            searchQuery = searchQuery,
                                            isKrutiActive = isKrutiActive,
                                            searchHighlightColor = searchHighlightColor,
                                            onHyperlinkClick = onHyperlinkClick
                                        )
                                    }
                                }
                            }
                        }
                        colCursor += span
                    }
                }
            }
        }
    }
}

@Composable
private fun WordCellParagraphView(
    para: WordParagraph,
    isHeaderRow: Boolean,
    scale: Float,
    selectedFontOverride: AppFonts.SupportedFont?,
    textColor: Color,
    secondaryTextColor: Color,
    surfaceBg: Color,
    headerBg: Color,
    linkColor: Color,
    isDarkTheme: Boolean,
    searchQuery: String,
    isKrutiActive: Boolean,
    searchHighlightColor: Color,
    onHyperlinkClick: ((String) -> Unit)?
) {
    para.mediaElements.forEach { media ->
        WordMediaElementView(
            element = media,
            scale = scale,
            selectedFontOverride = selectedFontOverride,
            textColor = textColor,
            secondaryTextColor = secondaryTextColor,
            surfaceBg = surfaceBg,
            headerBg = headerBg,
            linkColor = linkColor,
            isDarkTheme = isDarkTheme,
            searchQuery = searchQuery,
            isKrutiActive = isKrutiActive,
            searchHighlightColor = searchHighlightColor,
            onHyperlinkClick = onHyperlinkClick
        )
    }
    if (para.text.isEmpty()) return
    val text = buildAnnotatedString {
        if (para.runs.isNotEmpty()) {
            for (run in para.runs) {
                val style = buildWordRunSpanStyle(
                    run = run,
                    selectedFontOverride = selectedFontOverride,
                    scale = scale,
                    isHeadingOrBold = isHeaderRow || run.isBold,
                    defaultColor = textColor,
                    linkColor = linkColor,
                    isDarkTheme = isDarkTheme
                )
                val display = formatRunDisplayText(run)
                val url = run.hyperlinkUrl
                if (!url.isNullOrBlank() && onHyperlinkClick != null) {
                    withLink(
                        LinkAnnotation.Clickable(
                            tag = url,
                            styles = TextLinkStyles(style = style)
                        ) {
                            onHyperlinkClick(url)
                        }
                    ) {
                        appendScriptAwareWordRun(display, style, selectedFontOverride)
                    }
                } else {
                    appendScriptAwareWordRun(display, style, selectedFontOverride)
                }
            }
        } else {
            val font = selectedFontOverride ?: para.detectedFont
            withStyle(
                SpanStyle(
                    fontFamily = font.fontFamily,
                    fontWeight = if (isHeaderRow || para.isBold) FontWeight.Bold else FontWeight.Normal,
                    color = textColor,
                    fontSize = (11f * scale).coerceIn(5f, 28f).sp
                )
            ) {
                append(para.text)
            }
        }
        if (DocumentSearchUtils.isSearchableQuery(searchQuery)) {
            val fullText = toAnnotatedString().text
            var pos = 0
            while (pos < fullText.length) {
                val (mStart, mLen) = DocumentSearchUtils.indexOfMultilingual(
                    haystack = fullText,
                    needle = searchQuery,
                    startIndex = pos,
                    assumeKrutiDev = isKrutiActive
                )
                if (mStart < 0 || mLen <= 0) break
                val mEnd = (mStart + mLen).coerceAtMost(fullText.length)
                addStyle(
                    SpanStyle(background = searchHighlightColor),
                    start = mStart,
                    end = mEnd
                )
                pos = mEnd.coerceAtLeast(pos + 1)
            }
        }
    }
    val paraDir = if (para.isRtl) TextDirection.Rtl else TextDirection.Content
    val layoutDir = if (para.isRtl) LayoutDirection.Rtl else LayoutDirection.Ltr
    CompositionLocalProvider(LocalLayoutDirection provides layoutDir) {
        Text(
            text = text,
            textAlign = para.align.toTextAlign(),
            style = TextStyle(textDirection = paraDir),
            fontSize = (11f * scale).coerceIn(5f, 28f).sp,
            lineHeight = (15f * scale * para.lineSpacingMultiplier.coerceIn(0.9f, 2.5f)).coerceIn(7f, 40f).sp,
            modifier = Modifier.fillMaxWidth()
        )
    }
}
