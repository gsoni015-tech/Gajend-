package com.example.ui.components

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.reader.ExcelChartType
import com.example.reader.ExcelDrawingItem
import com.example.reader.ExcelHAlign
import com.example.reader.ExcelSheetVisuals
import com.example.reader.ExcelVisualParser
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

private const val MAX_DECODED_IMAGE_DIM_PX = 1280

/**
 * Decodes an embedded OOXML image safely with downsampling so large photos never OOM.
 */
private fun decodeBoundedBitmap(bytes: ByteArray, maxDimPx: Int = MAX_DECODED_IMAGE_DIM_PX): Bitmap? {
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
        val opts = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
    } catch (_: OutOfMemoryError) {
        null
    } catch (_: Exception) {
        null
    }
}

/**
 * Renders Excel embedded drawings (images, AutoShapes, textboxes, connectors, charts)
 * anchored precisely to sheet coordinates and scrolled in sync with the table grid.
 */
@Composable
fun ExcelDrawingsOverlay(
    visuals: ExcelSheetVisuals,
    scale: Float,
    scrollOffsetXPx: Float,
    scrollOffsetYPx: Float,
    defaultColWidthDp: Float,
    defaultRowHeightDp: Float,
    gridPadPx: Float = 0f,
    modifier: Modifier = Modifier
) {
    val drawings = visuals.drawings
    if (drawings.isEmpty()) return
    val density = LocalDensity.current

    val resolvedBounds = remember(visuals, defaultColWidthDp, defaultRowHeightDp) {
        drawings.map { item ->
            item to ExcelVisualParser.resolveAnchorBoundsDp(
                anchor = item.anchor,
                visuals = visuals,
                defaultColWidthDp = defaultColWidthDp,
                defaultRowHeightDp = defaultRowHeightDp
            )
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        for ((idx, pair) in resolvedBounds.withIndex()) {
            val (item, bounds) = pair
            val leftPx = (with(density) { bounds.leftDp.dp.toPx() } * scale - scrollOffsetXPx + gridPadPx).roundToInt()
            val topPx = (with(density) { bounds.topDp.dp.toPx() } * scale - scrollOffsetYPx + gridPadPx).roundToInt()
            val widthDp = (bounds.widthDp * scale).coerceAtLeast(8f).dp
            val heightDp = (bounds.heightDp * scale).coerceAtLeast(8f).dp

            val itemModifier = Modifier
                .offset { IntOffset(leftPx, topPx) }
                .size(width = widthDp, height = heightDp)

            when (item) {
                is ExcelDrawingItem.ImageDrawing -> {
                    val bmp = remember(item.mediaPath, item.imageBytes.size, idx) {
                        decodeBoundedBitmap(item.imageBytes)
                    }
                    if (bmp != null) {
                        val imgBmp = remember(bmp) { bmp.asImageBitmap() }
                        Image(
                            bitmap = imgBmp,
                            contentDescription = item.name,
                            contentScale = ContentScale.FillBounds,
                            modifier = itemModifier.graphicsLayer {
                                rotationZ = item.rotationDeg
                                scaleX = if (item.flipH) -1f else 1f
                                scaleY = if (item.flipV) -1f else 1f
                            }
                        )
                    }
                }
                is ExcelDrawingItem.ShapeDrawing -> {
                    ExcelShapeDrawingView(item = item, scale = scale, modifier = itemModifier)
                }
                is ExcelDrawingItem.ChartDrawing -> {
                    ExcelChartDrawingView(item = item, scale = scale, modifier = itemModifier)
                }
            }
        }
    }
}

@Composable
fun ExcelShapeDrawingView(
    item: ExcelDrawingItem.ShapeDrawing,
    scale: Float,
    modifier: Modifier
) {
    Box(
        modifier = modifier.graphicsLayer {
            rotationZ = item.rotationDeg
            scaleX = if (item.flipH) -1f else 1f
            scaleY = if (item.flipV) -1f else 1f
        },
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawExcelShape(item, scale)
        }
        if (item.text.isNotBlank()) {
            val textColor = item.textColorArgb?.let { Color(it.toInt()) }
                ?: if (item.fillArgb != null && isDarkColor(item.fillArgb)) Color.White else Color(0xFF111827)
            val align = when (item.hAlign) {
                ExcelHAlign.LEFT -> TextAlign.Start
                ExcelHAlign.RIGHT -> TextAlign.End
                else -> TextAlign.Center
            }
            Text(
                text = item.text,
                color = textColor,
                fontSize = (item.fontSizePt * scale).coerceIn(6f, 28f).sp,
                fontWeight = if (item.isBold) FontWeight.Bold else FontWeight.Normal,
                textAlign = align,
                lineHeight = (item.fontSizePt * 1.25f * scale).coerceIn(7f, 34f).sp,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = (4.dp * scale).coerceAtLeast(1.dp), vertical = (2.dp * scale).coerceAtLeast(1.dp))
            )
        }
    }
}

private fun isDarkColor(argb: Long): Boolean {
    val r = ((argb ushr 16) and 0xFFL) / 255.0
    val g = ((argb ushr 8) and 0xFFL) / 255.0
    val b = (argb and 0xFFL) / 255.0
    return (0.299 * r + 0.587 * g + 0.114 * b) < 0.45
}

private fun DrawScope.drawExcelShape(item: ExcelDrawingItem.ShapeDrawing, scale: Float) {
    val w = size.width
    val h = size.height
    if (w <= 1f || h <= 1f) return
    val fill = item.fillArgb?.let { Color(it.toInt()) }
    val stroke = item.strokeArgb?.let { Color(it.toInt()) }
    val strokePx = (item.strokeWidthPt * density * scale).coerceIn(0.8f, 12f)
    val strokeStyle = Stroke(width = strokePx, cap = StrokeCap.Round, join = StrokeJoin.Round)

    fun drawClosedPath(path: Path) {
        fill?.let { drawPath(path, it) }
        stroke?.let { drawPath(path, it, style = strokeStyle) }
    }

    when (item.presetGeom) {
        "line", "straightConnector1", "bentConnector3", "curvedConnector3" -> {
            val col = stroke ?: fill ?: Color(0xFF334155)
            drawLine(col, Offset(0f, 0f), Offset(w, h), strokeWidth = strokePx, cap = StrokeCap.Round)
        }
        "ellipse" -> {
            fill?.let { drawOval(it, Offset.Zero, Size(w, h)) }
            stroke?.let { drawOval(it, Offset.Zero, Size(w, h), style = strokeStyle) }
        }
        "roundRect", "snip1Rect", "round1Rect", "round2SameRect" -> {
            val r = min(w, h) * 0.16f
            fill?.let { drawRoundRect(it, Offset.Zero, Size(w, h), CornerRadius(r, r)) }
            stroke?.let { drawRoundRect(it, Offset.Zero, Size(w, h), CornerRadius(r, r), style = strokeStyle) }
        }
        "triangle" -> drawClosedPath(Path().apply {
            moveTo(w * 0.5f, 0f); lineTo(w, h); lineTo(0f, h); close()
        })
        "rtTriangle" -> drawClosedPath(Path().apply {
            moveTo(0f, 0f); lineTo(w, h); lineTo(0f, h); close()
        })
        "diamond" -> drawClosedPath(Path().apply {
            moveTo(w * 0.5f, 0f); lineTo(w, h * 0.5f); lineTo(w * 0.5f, h); lineTo(0f, h * 0.5f); close()
        })
        "parallelogram" -> drawClosedPath(Path().apply {
            moveTo(w * 0.2f, 0f); lineTo(w, 0f); lineTo(w * 0.8f, h); lineTo(0f, h); close()
        })
        "trapezoid" -> drawClosedPath(Path().apply {
            moveTo(w * 0.18f, 0f); lineTo(w * 0.82f, 0f); lineTo(w, h); lineTo(0f, h); close()
        })
        "pentagon", "homePlate" -> drawClosedPath(Path().apply {
            moveTo(w * 0.5f, 0f); lineTo(w, h * 0.38f); lineTo(w * 0.82f, h); lineTo(w * 0.18f, h); lineTo(0f, h * 0.38f); close()
        })
        "hexagon" -> drawClosedPath(Path().apply {
            moveTo(w * 0.25f, 0f); lineTo(w * 0.75f, 0f); lineTo(w, h * 0.5f); lineTo(w * 0.75f, h); lineTo(w * 0.25f, h); lineTo(0f, h * 0.5f); close()
        })
        "rightArrow" -> drawClosedPath(Path().apply {
            moveTo(0f, h * 0.25f); lineTo(w * 0.62f, h * 0.25f); lineTo(w * 0.62f, 0f)
            lineTo(w, h * 0.5f); lineTo(w * 0.62f, h); lineTo(w * 0.62f, h * 0.75f); lineTo(0f, h * 0.75f); close()
        })
        "leftArrow" -> drawClosedPath(Path().apply {
            moveTo(w, h * 0.25f); lineTo(w * 0.38f, h * 0.25f); lineTo(w * 0.38f, 0f)
            lineTo(0f, h * 0.5f); lineTo(w * 0.38f, h); lineTo(w * 0.38f, h * 0.75f); lineTo(w, h * 0.75f); close()
        })
        "upArrow" -> drawClosedPath(Path().apply {
            moveTo(w * 0.25f, h); lineTo(w * 0.25f, h * 0.38f); lineTo(0f, h * 0.38f)
            lineTo(w * 0.5f, 0f); lineTo(w, h * 0.38f); lineTo(w * 0.75f, h * 0.38f); lineTo(w * 0.75f, h); close()
        })
        "downArrow" -> drawClosedPath(Path().apply {
            moveTo(w * 0.25f, 0f); lineTo(w * 0.25f, h * 0.62f); lineTo(0f, h * 0.62f)
            lineTo(w * 0.5f, h); lineTo(w, h * 0.62f); lineTo(w * 0.75f, h * 0.62f); lineTo(w * 0.75f, 0f); close()
        })
        "star5" -> drawClosedPath(buildStarPath(w, h, 5, 0.42f))
        "star4" -> drawClosedPath(buildStarPath(w, h, 4, 0.38f))
        else -> {
            fill?.let { drawRect(it, Offset.Zero, Size(w, h)) }
            stroke?.let { drawRect(it, Offset.Zero, Size(w, h), style = strokeStyle) }
        }
    }
}

private fun buildStarPath(w: Float, h: Float, points: Int, innerRatio: Float): Path {
    val cx = w * 0.5f
    val cy = h * 0.5f
    val rxOuter = w * 0.5f
    val ryOuter = h * 0.5f
    val path = Path()
    val total = points * 2
    for (i in 0 until total) {
        val angle = -Math.PI / 2.0 + i * Math.PI / points
        val rScale = if (i % 2 == 0) 1f else innerRatio
        val x = cx + (rxOuter * rScale * cos(angle)).toFloat()
        val y = cy + (ryOuter * rScale * sin(angle)).toFloat()
        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
    }
    path.close()
    return path
}

@Composable
fun ExcelChartDrawingView(
    item: ExcelDrawingItem.ChartDrawing,
    scale: Float,
    modifier: Modifier
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape((4.dp * scale).coerceAtLeast(2.dp)))
            .background(Color.White)
            .border((0.8.dp * scale).coerceAtLeast(0.5.dp), Color(0xFFD1D5DB), RoundedCornerShape((4.dp * scale).coerceAtLeast(2.dp)))
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawExcelChart(item, scale)
        }
    }
}

private fun DrawScope.drawExcelChart(item: ExcelDrawingItem.ChartDrawing, scale: Float) {
    val w = size.width
    val h = size.height
    if (w < 24f || h < 24f || item.series.isEmpty()) return

    val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color(0xFF334155).toArgb()
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
        textSize = (10f * density * scale).coerceIn(7f, 22f)
    }
    val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color(0xFF0F172A).toArgb()
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        textAlign = Paint.Align.CENTER
        textSize = (12f * density * scale).coerceIn(8f, 26f)
    }

    val pad = (10f * density * scale).coerceIn(6f, 24f)
    var topY = pad
    if (item.title.isNotBlank()) {
        drawContext.canvas.nativeCanvas.drawText(item.title, w * 0.5f, topY + titlePaint.textSize, titlePaint)
        topY += titlePaint.textSize + pad * 0.6f
    }

    val legendH = if (item.series.size > 1 || item.chartType == ExcelChartType.PIE || item.chartType == ExcelChartType.DOUGHNUT) {
        (textPaint.textSize + 6f * scale).coerceAtLeast(14f)
    } else 0f

    val plotLeft = pad + if (item.chartType == ExcelChartType.PIE || item.chartType == ExcelChartType.DOUGHNUT) 0f else (26f * density * scale).coerceIn(14f, 44f)
    val plotRight = w - pad
    val plotBottom = h - pad - legendH - if (item.chartType == ExcelChartType.PIE || item.chartType == ExcelChartType.DOUGHNUT) 0f else (14f * density * scale).coerceIn(8f, 24f)
    val plotW = (plotRight - plotLeft).coerceAtLeast(12f)
    val plotH = (plotBottom - topY).coerceAtLeast(12f)

    if (item.chartType == ExcelChartType.PIE || item.chartType == ExcelChartType.DOUGHNUT) {
        val ser = item.series.first()
        val total = ser.values.sumOf { it.coerceAtLeast(0.0) }.takeIf { it > 0.0 } ?: return
        val diameter = min(plotW, plotH)
        val left = plotLeft + (plotW - diameter) * 0.5f
        val top = topY + (plotH - diameter) * 0.5f
        var startAngle = -90f
        ser.values.forEachIndexed { idx, v ->
            val sweep = ((v.coerceAtLeast(0.0) / total) * 360.0).toFloat()
            val col = Color(ExcelVisualParser.CHART_SERIES_PALETTE[idx % ExcelVisualParser.CHART_SERIES_PALETTE.size].toInt())
            drawArc(col, startAngle, sweep, useCenter = true, topLeft = Offset(left, top), size = Size(diameter, diameter))
            drawArc(Color.White, startAngle, sweep, useCenter = true, topLeft = Offset(left, top), size = Size(diameter, diameter), style = Stroke(width = 1.5f))
            startAngle += sweep
        }
        if (item.chartType == ExcelChartType.DOUGHNUT) {
            val inner = diameter * 0.48f
            drawOval(Color.White, Offset(left + (diameter - inner) * 0.5f, top + (diameter - inner) * 0.5f), Size(inner, inner))
        }
        // Compact slice legend
        val labels = if (ser.categories.isNotEmpty()) ser.categories else ser.values.indices.map { "${it + 1}" }
        drawLegend(labels.take(5).mapIndexed { i, lbl ->
            lbl to Color(ExcelVisualParser.CHART_SERIES_PALETTE[i % ExcelVisualParser.CHART_SERIES_PALETTE.size].toInt())
        }, pad, h - pad, w - pad * 2f, textPaint)
        return
    }

    val allVals = item.series.flatMap { it.values }
    val maxVal = max(allVals.maxOrNull() ?: 1.0, 0.001)
    val minVal = min(allVals.minOrNull() ?: 0.0, 0.0)
    val span = (maxVal - minVal).coerceAtLeast(0.001)
    val catCount = item.series.maxOfOrNull { it.values.size } ?: 0
    if (catCount == 0) return
    val categories = item.series.firstOrNull { it.categories.isNotEmpty() }?.categories.orEmpty()

    // Horizontal gridlines & axis
    val axisColor = Color(0xFFCBD5E1)
    for (g in 0..4) {
        val gy = topY + plotH * (g / 4f)
        drawLine(axisColor.copy(alpha = 0.65f), Offset(plotLeft, gy), Offset(plotRight, gy), strokeWidth = 1f)
        val valAtLine = maxVal - span * (g / 4.0)
        val lbl = if (abs(valAtLine) >= 100) valAtLine.roundToInt().toString() else String.format("%.1f", valAtLine)
        textPaint.textAlign = Paint.Align.RIGHT
        drawContext.canvas.nativeCanvas.drawText(lbl, plotLeft - 4f, gy + textPaint.textSize * 0.35f, textPaint)
    }

    fun yForValue(v: Double): Float = topY + plotH * (1f - ((v - minVal) / span).toFloat())
    val zeroY = yForValue(0.0)

    when (item.chartType) {
        ExcelChartType.BAR -> {
            val groupH = plotH / catCount
            val barH = (groupH * 0.72f / item.series.size).coerceAtLeast(2f)
            val zeroX = plotLeft + plotW * ((0.0 - minVal) / span).toFloat()
            for (c in 0 until catCount) {
                item.series.forEachIndexed { sIdx, ser ->
                    val v = ser.values.getOrNull(c) ?: 0.0
                    val xVal = plotLeft + plotW * ((v - minVal) / span).toFloat()
                    val y = topY + c * groupH + groupH * 0.14f + sIdx * barH
                    val col = Color((ser.colorArgb ?: ExcelVisualParser.CHART_SERIES_PALETTE[sIdx % ExcelVisualParser.CHART_SERIES_PALETTE.size]).toInt())
                    drawRect(col, Offset(min(zeroX, xVal), y), Size(kotlin.math.abs(xVal - zeroX).coerceAtLeast(1f), barH * 0.9f))
                }
            }
        }
        ExcelChartType.COLUMN -> {
            val groupW = plotW / catCount
            val barW = (groupW * 0.72f / item.series.size).coerceAtLeast(2f)
            for (c in 0 until catCount) {
                item.series.forEachIndexed { sIdx, ser ->
                    val v = ser.values.getOrNull(c) ?: 0.0
                    val yVal = yForValue(v)
                    val x = plotLeft + c * groupW + groupW * 0.14f + sIdx * barW
                    val col = Color((ser.colorArgb ?: ExcelVisualParser.CHART_SERIES_PALETTE[sIdx % ExcelVisualParser.CHART_SERIES_PALETTE.size]).toInt())
                    drawRect(col, Offset(x, min(zeroY, yVal)), Size(barW * 0.9f, kotlin.math.abs(zeroY - yVal).coerceAtLeast(1f)))
                }
                categories.getOrNull(c)?.take(8)?.let { lbl ->
                    textPaint.textAlign = Paint.Align.CENTER
                    drawContext.canvas.nativeCanvas.drawText(lbl, plotLeft + (c + 0.5f) * groupW, plotBottom + textPaint.textSize + 2f, textPaint)
                }
            }
        }
        ExcelChartType.LINE, ExcelChartType.AREA -> {
            item.series.forEachIndexed { sIdx, ser ->
                val col = Color((ser.colorArgb ?: ExcelVisualParser.CHART_SERIES_PALETTE[sIdx % ExcelVisualParser.CHART_SERIES_PALETTE.size]).toInt())
                val path = Path()
                val pts = ser.values.mapIndexed { c, v ->
                    val x = if (catCount == 1) plotLeft + plotW * 0.5f else plotLeft + plotW * (c.toFloat() / (catCount - 1))
                    Offset(x, yForValue(v))
                }
                pts.forEachIndexed { i, p -> if (i == 0) path.moveTo(p.x, p.y) else path.lineTo(p.x, p.y) }
                if (item.chartType == ExcelChartType.AREA && pts.size >= 2) {
                    val fillPath = Path().apply {
                        addPath(path)
                        lineTo(pts.last().x, zeroY)
                        lineTo(pts.first().x, zeroY)
                        close()
                    }
                    drawPath(fillPath, col.copy(alpha = 0.25f))
                }
                drawPath(path, col, style = Stroke(width = (2f * density * scale).coerceIn(1.2f, 5f), cap = StrokeCap.Round, join = StrokeJoin.Round))
                for (p in pts) drawCircle(col, radius = (2.8f * density * scale).coerceIn(1.8f, 6f), center = p)
            }
            val step = max(1, catCount / 6)
            for (c in 0 until catCount step step) {
                categories.getOrNull(c)?.take(8)?.let { lbl ->
                    val x = if (catCount == 1) plotLeft + plotW * 0.5f else plotLeft + plotW * (c.toFloat() / (catCount - 1))
                    textPaint.textAlign = Paint.Align.CENTER
                    drawContext.canvas.nativeCanvas.drawText(lbl, x, plotBottom + textPaint.textSize + 2f, textPaint)
                }
            }
        }
        else -> Unit
    }

    if (item.series.size > 1) {
        drawLegend(item.series.take(5).mapIndexed { i, ser ->
            ser.name.take(12) to Color((ser.colorArgb ?: ExcelVisualParser.CHART_SERIES_PALETTE[i % ExcelVisualParser.CHART_SERIES_PALETTE.size]).toInt())
        }, pad, h - pad, w - pad * 2f, textPaint)
    }
}

private fun DrawScope.drawLegend(
    entries: List<Pair<String, Color>>,
    startX: Float,
    baselineY: Float,
    maxWidth: Float,
    textPaint: Paint
) {
    var x = startX
    val boxSz = textPaint.textSize * 0.72f
    textPaint.textAlign = Paint.Align.LEFT
    for ((label, col) in entries) {
        val textW = textPaint.measureText(label)
        if (x + boxSz + 4f + textW > startX + maxWidth) break
        drawRect(col, Offset(x, baselineY - boxSz), Size(boxSz, boxSz))
        drawContext.canvas.nativeCanvas.drawText(label, x + boxSz + 4f, baselineY, textPaint)
        x += boxSz + textW + 14f
    }
}
