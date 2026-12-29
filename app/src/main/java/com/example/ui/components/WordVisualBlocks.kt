package com.example.ui.components

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.reader.ExcelVAlign
import com.example.reader.WordAlign
import com.example.reader.WordMediaElement
import com.example.reader.WordParagraph
import com.example.ui.theme.AppFonts
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextTertiary
import kotlin.math.max

private fun decodeWordImageBounded(bytes: ByteArray, maxDimPx: Int = 1280): Bitmap? {
    if (bytes.isEmpty()) return null
    return try {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        val rawW = bounds.outWidth
        val rawH = bounds.outHeight
        if (rawW <= 0 || rawH <= 0) return null
        var sample = 1
        while (max(rawW / sample, rawH / sample) > maxDimPx) {
            sample *= 2
        }
        BitmapFactory.decodeByteArray(
            bytes,
            0,
            bytes.size,
            BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
        )
    } catch (_: OutOfMemoryError) {
        null
    } catch (_: Exception) {
        null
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

@Composable
fun WordMediaElementView(
    element: WordMediaElement,
    scale: Float,
    selectedFontOverride: AppFonts.SupportedFont?,
    modifier: Modifier = Modifier
) {
    when (element) {
        is WordMediaElement.ImageBlock -> {
            val bmp = remember(element.mediaPath, element.imageBytes.size) {
                decodeWordImageBounded(element.imageBytes)
            }
            if (bmp != null) {
                val imgBmp = remember(bmp) { bmp.asImageBitmap() }
                val aspect = if (bmp.height > 0) bmp.width.toFloat() / bmp.height.toFloat() else 1.5f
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
                            Modifier.size(width = w.dp, height = (w / aspect).coerceIn(20f, 900f).dp)
                        }
                        else -> Modifier.fillMaxWidth()
                    }
                    Image(
                        bitmap = imgBmp,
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
                HorizontalDivider(modifier = Modifier.weight(1f), color = Color(0xFFCBD5E1))
                Text(
                    text = "Page Break",
                    fontSize = 10.sp,
                    color = TextTertiary
                )
                HorizontalDivider(modifier = Modifier.weight(1f), color = Color(0xFFCBD5E1))
            }
        }
    }
}

@Composable
private fun WordTableBlockView(
    table: WordMediaElement.TableBlock,
    scale: Float,
    selectedFontOverride: AppFonts.SupportedFont?,
    modifier: Modifier = Modifier
) {
    val hScroll = rememberScrollState()
    val scaledColWidths = remember(table.colWidthsDp, scale) {
        table.colWidthsDp.map { (it * scale).coerceIn(30f, 420f) }
    }
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = (6.dp * scale).coerceIn(3.dp, 14.dp))
            .horizontalScroll(hScroll)
    ) {
        table.rows.forEach { row ->
            Row(modifier = Modifier.background(Color.White)) {
                var colCursor = 0
                for (cell in row.cells) {
                    val span = cell.gridSpan.coerceAtLeast(1)
                    val cellW = (0 until span).fold(0f) { acc, off ->
                        acc + (scaledColWidths.getOrNull(colCursor + off) ?: (90f * scale))
                    }.coerceAtLeast(30f)
                    val bg = cell.bgArgb?.let { Color(it.toInt()) }
                        ?: if (row.isHeader) Color(0xFFF1F5F9) else Color.White
                    val borderCol = Color((cell.borderColorArgb ?: table.borderColorArgb).toInt())
                    val vAlign = when (cell.vAlign) {
                        ExcelVAlign.CENTER -> Alignment.CenterStart
                        ExcelVAlign.BOTTOM -> Alignment.BottomStart
                        ExcelVAlign.TOP -> Alignment.TopStart
                    }
                    Box(
                        modifier = Modifier
                            .width(cellW.dp)
                            .background(bg)
                            .drawBehind {
                                val sw = 0.8.dp.toPx()
                                if (cell.borderTop) drawLine(borderCol, Offset(0f, 0f), Offset(size.width, 0f), sw)
                                if (cell.borderBottom) drawLine(borderCol, Offset(0f, size.height), Offset(size.width, size.height), sw)
                                if (cell.borderLeft) drawLine(borderCol, Offset(0f, 0f), Offset(0f, size.height), sw)
                                if (cell.borderRight) drawLine(borderCol, Offset(size.width, 0f), Offset(size.width, size.height), sw)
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
                                    WordCellParagraphView(p, row.isHeader, scale, selectedFontOverride)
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

@Composable
private fun WordCellParagraphView(
    para: WordParagraph,
    isHeaderRow: Boolean,
    scale: Float,
    selectedFontOverride: AppFonts.SupportedFont?
) {
    para.mediaElements.forEach { media ->
        WordMediaElementView(
            element = media,
            scale = scale,
            selectedFontOverride = selectedFontOverride
        )
    }
    if (para.text.isEmpty()) return
    val text = buildAnnotatedString {
        if (para.runs.isNotEmpty()) {
            for (run in para.runs) {
                val font = selectedFontOverride ?: run.detectedFont
                val dec = when {
                    run.isUnderline && run.isStrike -> TextDecoration.combine(listOf(TextDecoration.Underline, TextDecoration.LineThrough))
                    run.isUnderline -> TextDecoration.Underline
                    run.isStrike -> TextDecoration.LineThrough
                    else -> TextDecoration.None
                }
                withStyle(
                    SpanStyle(
                        fontFamily = font.fontFamily,
                        fontWeight = if (isHeaderRow || run.isBold) FontWeight.Bold else FontWeight.Normal,
                        fontStyle = if (run.isItalic) FontStyle.Italic else FontStyle.Normal,
                        color = run.textColorArgb?.let { Color(it.toInt()) } ?: TextPrimary,
                        background = run.highlightArgb?.let { Color(it.toInt()) } ?: Color.Unspecified,
                        textDecoration = dec,
                        fontSize = ((run.fontSizePt ?: 11f) * scale).coerceIn(5f, 28f).sp
                    )
                ) {
                    append(run.text)
                }
            }
        } else {
            val font = selectedFontOverride ?: para.detectedFont
            withStyle(
                SpanStyle(
                    fontFamily = font.fontFamily,
                    fontWeight = if (isHeaderRow || para.isBold) FontWeight.Bold else FontWeight.Normal,
                    color = TextPrimary,
                    fontSize = (11f * scale).coerceIn(5f, 28f).sp
                )
            ) {
                append(para.text)
            }
        }
    }
    Text(
        text = text,
        textAlign = para.align.toTextAlign(),
        lineHeight = (15f * scale).coerceIn(7f, 34f).sp,
        modifier = Modifier.fillMaxWidth()
    )
}
