package com.example.pdf.render

import android.content.Context
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.net.Uri
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import com.example.pdf.PdfCoordinateMapper
import com.tom_roush.pdfbox.cos.COSArray
import com.tom_roush.pdfbox.cos.COSDictionary
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.cos.COSNumber
import com.tom_roush.pdfbox.cos.COSString
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.InputStream
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Pure normalized [0..1] geometry models for ISO 32000 PDF vector annotations.
 * Allows infinite-resolution vector overlay on top of native PdfRenderer bitmaps/tiles
 * across all Android API levels (24-36) and page rotations (0/90/180/270).
 */
data class NormPt(val x: Float, val y: Float)

data class NormBox(val left: Float, val top: Float, val right: Float, val bottom: Float) {
    val width: Float get() = (right - left).coerceAtLeast(0f)
    val height: Float get() = (bottom - top).coerceAtLeast(0f)
}

enum class MarkupLineStyle {
    UNDERLINE,
    STRIKE_OUT,
    SQUIGGLY
}

sealed interface PdfAnnotShape {
    val colorArgb: Long
    val alpha: Float
    val strokeNorm: Float // Stroke width expressed as fraction of visual page width

    data class Ink(
        val strokes: List<List<NormPt>>,
        override val colorArgb: Long,
        override val alpha: Float,
        override val strokeNorm: Float
    ) : PdfAnnotShape

    data class Highlight(
        val quads: List<NormBox>,
        override val colorArgb: Long,
        override val alpha: Float,
        override val strokeNorm: Float = 0f
    ) : PdfAnnotShape

    data class MarkupLine(
        val quads: List<NormBox>,
        val style: MarkupLineStyle,
        override val colorArgb: Long,
        override val alpha: Float,
        override val strokeNorm: Float
    ) : PdfAnnotShape

    data class RectShape(
        val box: NormBox,
        override val colorArgb: Long,
        val fillArgb: Long?,
        override val alpha: Float,
        override val strokeNorm: Float,
        val dashed: Boolean = false
    ) : PdfAnnotShape

    data class OvalShape(
        val box: NormBox,
        override val colorArgb: Long,
        val fillArgb: Long?,
        override val alpha: Float,
        override val strokeNorm: Float,
        val dashed: Boolean = false
    ) : PdfAnnotShape

    data class LineShape(
        val start: NormPt,
        val end: NormPt,
        override val colorArgb: Long,
        override val alpha: Float,
        override val strokeNorm: Float,
        val startArrow: Boolean = false,
        val endArrow: Boolean = false,
        val dashed: Boolean = false
    ) : PdfAnnotShape

    data class PolyShape(
        val points: List<NormPt>,
        val closed: Boolean,
        override val colorArgb: Long,
        val fillArgb: Long?,
        override val alpha: Float,
        override val strokeNorm: Float,
        val dashed: Boolean = false
    ) : PdfAnnotShape

    data class FreeTextShape(
        val box: NormBox,
        val text: String,
        override val colorArgb: Long,
        val fillArgb: Long?,
        val textArgb: Long,
        override val alpha: Float,
        override val strokeNorm: Float,
        val fontSizeNorm: Float
    ) : PdfAnnotShape

    data class StampShape(
        val box: NormBox,
        val label: String,
        override val colorArgb: Long,
        override val alpha: Float,
        override val strokeNorm: Float
    ) : PdfAnnotShape
}

object PdfAnnotationOverlay {

    private const val ANNOT_FLAG_HIDDEN = 0x2
    private const val ANNOT_FLAG_NO_VIEW = 0x20
    private const val MAX_ANNOT_FILE_BYTES = 120L * 1024L * 1024L
    private const val MAX_PAGES_TO_SCAN = 250

    /**
     * Inverse of [PdfCoordinateMapper.normalizedToPdfPoint]:
     * Transforms an ISO 32000 PDF user-space point into normalized [0..1] top-left visual coordinates.
     */
    fun pdfPointToNormalized(
        pdfX: Float,
        pdfY: Float,
        box: PdfCoordinateMapper.PdfBoxBounds,
        rotationDegrees: Int
    ): NormPt {
        val w = box.width.coerceAtLeast(1f)
        val h = box.height.coerceAtLeast(1f)
        val rawX = pdfX - box.lowerLeftX
        val rawY = pdfY - box.lowerLeftY
        val rot = PdfCoordinateMapper.normalizeRotation(rotationDegrees)

        val (nx, ny) = when (rot) {
            90 -> (1f - rawY / h) to (1f - rawX / w)
            180 -> (1f - rawX / w) to (rawY / h)
            270 -> (rawY / h) to (rawX / w)
            else -> (rawX / w) to (1f - rawY / h)
        }
        return NormPt(nx.coerceIn(-0.05f, 1.05f), ny.coerceIn(-0.05f, 1.05f))
    }

    /**
     * Parses a PDF color COSArray (DeviceGray [1], DeviceRGB [3], or DeviceCMYK [4]) into ARGB Long.
     */
    fun pdfColorArrayToArgb(values: FloatArray?): Long? {
        if (values == null || values.isEmpty()) return null
        val (r, g, b) = when (values.size) {
            1 -> {
                val gray = values[0].coerceIn(0f, 1f)
                Triple(gray, gray, gray)
            }
            3 -> Triple(values[0].coerceIn(0f, 1f), values[1].coerceIn(0f, 1f), values[2].coerceIn(0f, 1f))
            4 -> {
                val c = values[0].coerceIn(0f, 1f)
                val m = values[1].coerceIn(0f, 1f)
                val y = values[2].coerceIn(0f, 1f)
                val k = values[3].coerceIn(0f, 1f)
                Triple((1f - c) * (1f - k), (1f - m) * (1f - k), (1f - y) * (1f - k))
            }
            else -> return null
        }
        val ri = (r * 255f + 0.5f).toInt().coerceIn(0, 255)
        val gi = (g * 255f + 0.5f).toInt().coerceIn(0, 255)
        val bi = (b * 255f + 0.5f).toInt().coerceIn(0, 255)
        return (0xFFL shl 24) or (ri.toLong() shl 16) or (gi.toLong() shl 8) or bi.toLong()
    }

    /**
     * Lazily loads drawable ISO 32000 annotations per page via PDFBox-Android.
     * Never throws; returns emptyMap() for encrypted/huge/unparseable files.
     */
    suspend fun loadDocumentAnnotations(
        file: File,
        context: Context?,
        uriString: String?,
        password: String? = null
    ): Map<Int, List<PdfAnnotShape>> = withContext(Dispatchers.IO) {
        try {
            if (file.exists() && file.length() > MAX_ANNOT_FILE_BYTES) {
                return@withContext emptyMap()
            }
            val inputStream: InputStream = when {
                file.exists() && file.canRead() && file.length() > 0 -> FileInputStream(file)
                !uriString.isNullOrBlank() && context != null -> {
                    context.contentResolver.openInputStream(Uri.parse(uriString))
                        ?: return@withContext emptyMap()
                }
                else -> return@withContext emptyMap()
            }

            val result = LinkedHashMap<Int, List<PdfAnnotShape>>()
            val memSetting = MemoryUsageSetting.setupMixed(8L * 1024L * 1024L)
            inputStream.use { stream ->
                val doc = try {
                    if (!password.isNullOrEmpty()) {
                        PDDocument.load(stream, password, memSetting)
                    } else {
                        PDDocument.load(stream, memSetting)
                    }
                } catch (_: Exception) {
                    return@withContext emptyMap()
                }
                doc.use { pdDoc ->
                    val count = pdDoc.numberOfPages.coerceAtMost(MAX_PAGES_TO_SCAN)
                    for (pageIndex in 0 until count) {
                        val page = try {
                            pdDoc.getPage(pageIndex)
                        } catch (_: Exception) {
                            continue
                        }
                        val annots = try {
                            page.annotations
                        } catch (_: Exception) {
                            continue
                        }
                        if (annots.isNullOrEmpty()) continue

                        val pdBox: PDRectangle = page.cropBox ?: page.mediaBox ?: continue
                        val bounds = PdfCoordinateMapper.PdfBoxBounds(
                            lowerLeftX = pdBox.lowerLeftX,
                            lowerLeftY = pdBox.lowerLeftY,
                            width = pdBox.width,
                            height = pdBox.height
                        )
                        val rotation = page.rotation
                        val (displayW, _) = PdfCoordinateMapper.displaySize(bounds, rotation)
                        val safeDisplayW = displayW.coerceAtLeast(1f)

                        val pageShapes = ArrayList<PdfAnnotShape>(annots.size)
                        for (annot in annots) {
                            val dict = annot.cosObject ?: continue
                            val flags = dict.getInt(COSName.F, 0)
                            if ((flags and ANNOT_FLAG_HIDDEN) != 0 || (flags and ANNOT_FLAG_NO_VIEW) != 0) {
                                continue
                            }
                            parseAnnotationDict(dict, bounds, rotation, safeDisplayW)?.let {
                                pageShapes.add(it)
                            }
                        }
                        if (pageShapes.isNotEmpty()) {
                            result[pageIndex] = pageShapes
                        }
                    }
                }
            }
            result
        } catch (_: OutOfMemoryError) {
            emptyMap()
        } catch (_: Throwable) {
            emptyMap()
        }
    }

    private fun parseAnnotationDict(
        dict: COSDictionary,
        bounds: PdfCoordinateMapper.PdfBoxBounds,
        rotation: Int,
        displayWidthPt: Float
    ): PdfAnnotShape? {
        val subtype = dict.getNameAsString(COSName.SUBTYPE) ?: return null
        val colorArgb = readColor(dict, COSName.C)
        val fillArgb = readColor(dict, COSName.getPDFName("IC"))
        val alpha = readOpacity(dict)
        val (borderWidthPt, isDashed) = readBorderStyle(dict)
        val strokeNorm = (borderWidthPt / displayWidthPt).coerceIn(0.0008f, 0.045f)

        return when (subtype) {
            "Ink" -> {
                val inkList = dict.getDictionaryObject(COSName.getPDFName("InkList")) as? COSArray
                    ?: return null
                val strokes = ArrayList<List<NormPt>>(inkList.size())
                for (i in 0 until inkList.size()) {
                    val strokeArr = inkList.getObject(i) as? COSArray ?: continue
                    val pts = ArrayList<NormPt>(strokeArr.size() / 2)
                    var j = 0
                    while (j + 1 < strokeArr.size()) {
                        val x = (strokeArr.getObject(j) as? COSNumber)?.floatValue()
                        val y = (strokeArr.getObject(j + 1) as? COSNumber)?.floatValue()
                        if (x != null && y != null) {
                            pts.add(pdfPointToNormalized(x, y, bounds, rotation))
                        }
                        j += 2
                    }
                    if (pts.isNotEmpty()) strokes.add(pts)
                }
                if (strokes.isEmpty()) null else PdfAnnotShape.Ink(
                    strokes = strokes,
                    colorArgb = colorArgb ?: 0xFFDC2626L,
                    alpha = alpha,
                    strokeNorm = strokeNorm.coerceAtLeast(0.0022f)
                )
            }
            "Highlight" -> {
                val quads = readQuadBoxes(dict, bounds, rotation)
                if (quads.isEmpty()) null else PdfAnnotShape.Highlight(
                    quads = quads,
                    colorArgb = colorArgb ?: 0xFFFDE047L,
                    alpha = alpha.coerceIn(0.18f, 0.55f)
                )
            }
            "Underline", "StrikeOut", "Squiggly" -> {
                val quads = readQuadBoxes(dict, bounds, rotation)
                val style = when (subtype) {
                    "StrikeOut" -> MarkupLineStyle.STRIKE_OUT
                    "Squiggly" -> MarkupLineStyle.SQUIGGLY
                    else -> MarkupLineStyle.UNDERLINE
                }
                val defaultCol = when (style) {
                    MarkupLineStyle.STRIKE_OUT -> 0xFFDC2626L
                    MarkupLineStyle.SQUIGGLY -> 0xFFEA580CL
                    MarkupLineStyle.UNDERLINE -> 0xFF2563EBL
                }
                if (quads.isEmpty()) null else PdfAnnotShape.MarkupLine(
                    quads = quads,
                    style = style,
                    colorArgb = colorArgb ?: defaultCol,
                    alpha = alpha,
                    strokeNorm = strokeNorm.coerceAtLeast(0.002f)
                )
            }
            "Square" -> {
                val box = readRectBox(dict, bounds, rotation) ?: return null
                PdfAnnotShape.RectShape(
                    box = box,
                    colorArgb = colorArgb ?: 0xFFDC2626L,
                    fillArgb = fillArgb,
                    alpha = alpha,
                    strokeNorm = strokeNorm,
                    dashed = isDashed
                )
            }
            "Circle" -> {
                val box = readRectBox(dict, bounds, rotation) ?: return null
                PdfAnnotShape.OvalShape(
                    box = box,
                    colorArgb = colorArgb ?: 0xFFDC2626L,
                    fillArgb = fillArgb,
                    alpha = alpha,
                    strokeNorm = strokeNorm,
                    dashed = isDashed
                )
            }
            "Line" -> {
                val lineArr = dict.getDictionaryObject(COSName.L) as? COSArray ?: return null
                if (lineArr.size() < 4) return null
                val x1 = (lineArr.getObject(0) as? COSNumber)?.floatValue() ?: return null
                val y1 = (lineArr.getObject(1) as? COSNumber)?.floatValue() ?: return null
                val x2 = (lineArr.getObject(2) as? COSNumber)?.floatValue() ?: return null
                val y2 = (lineArr.getObject(3) as? COSNumber)?.floatValue() ?: return null
                val leArr = dict.getDictionaryObject(COSName.LE) as? COSArray
                val startStyle = leArr?.getName(0)
                val endStyle = leArr?.getName(1)
                PdfAnnotShape.LineShape(
                    start = pdfPointToNormalized(x1, y1, bounds, rotation),
                    end = pdfPointToNormalized(x2, y2, bounds, rotation),
                    colorArgb = colorArgb ?: 0xFFDC2626L,
                    alpha = alpha,
                    strokeNorm = strokeNorm.coerceAtLeast(0.002f),
                    startArrow = startStyle == "OpenArrow" || startStyle == "ClosedArrow",
                    endArrow = endStyle == "OpenArrow" || endStyle == "ClosedArrow",
                    dashed = isDashed
                )
            }
            "Polygon", "PolyLine" -> {
                val verts = dict.getDictionaryObject(COSName.getPDFName("Vertices")) as? COSArray
                    ?: return null
                val pts = ArrayList<NormPt>(verts.size() / 2)
                var j = 0
                while (j + 1 < verts.size()) {
                    val x = (verts.getObject(j) as? COSNumber)?.floatValue()
                    val y = (verts.getObject(j + 1) as? COSNumber)?.floatValue()
                    if (x != null && y != null) {
                        pts.add(pdfPointToNormalized(x, y, bounds, rotation))
                    }
                    j += 2
                }
                if (pts.size < 2) null else PdfAnnotShape.PolyShape(
                    points = pts,
                    closed = subtype == "Polygon",
                    colorArgb = colorArgb ?: 0xFF2563EBL,
                    fillArgb = if (subtype == "Polygon") fillArgb else null,
                    alpha = alpha,
                    strokeNorm = strokeNorm,
                    dashed = isDashed
                )
            }
            "FreeText" -> {
                val box = readRectBox(dict, bounds, rotation) ?: return null
                val text = readString(dict, COSName.CONTENTS)?.trim().orEmpty()
                if (text.isEmpty()) return null
                val fontSizeNorm = (11f / displayWidthPt).coerceIn(0.012f, 0.045f)
                PdfAnnotShape.FreeTextShape(
                    box = box,
                    text = text,
                    colorArgb = colorArgb ?: 0x00000000L,
                    fillArgb = fillArgb,
                    textArgb = if (fillArgb != null) 0xFF111827L else (colorArgb ?: 0xFF111827L),
                    alpha = alpha,
                    strokeNorm = strokeNorm,
                    fontSizeNorm = fontSizeNorm
                )
            }
            "Stamp" -> {
                val box = readRectBox(dict, bounds, rotation) ?: return null
                // Skip pure image-stamped signatures that already have an AP stream rendered natively unless simple
                val hasApStream = dict.containsKey(COSName.AP)
                val name = dict.getNameAsString(COSName.NAME)?.takeIf { it.isNotBlank() }
                val contents = readString(dict, COSName.CONTENTS)?.takeIf { it.isNotBlank() }
                val label = contents ?: name ?: "STAMP"
                if (hasApStream && contents == null && name == null) return null
                if (hasApStream && name == "Draft" && box.width > 0.35f) return null
                PdfAnnotShape.StampShape(
                    box = box,
                    label = label.uppercase(),
                    colorArgb = colorArgb ?: 0xFFDC2626L,
                    alpha = alpha,
                    strokeNorm = strokeNorm.coerceAtLeast(0.0025f)
                )
            }
            else -> null
        }
    }

    private fun readString(dict: COSDictionary, key: COSName): String? {
        return try {
            (dict.getDictionaryObject(key) as? COSString)?.string
        } catch (_: Exception) {
            null
        }
    }

    private fun readColor(dict: COSDictionary, key: COSName): Long? {
        val arr = dict.getDictionaryObject(key) as? COSArray ?: return null
        val floats = FloatArray(arr.size())
        for (i in 0 until arr.size()) {
            val n = arr.getObject(i) as? COSNumber ?: return null
            floats[i] = n.floatValue()
        }
        return pdfColorArrayToArgb(floats)
    }

    private fun readOpacity(dict: COSDictionary): Float {
        val ca = dict.getDictionaryObject(COSName.CA) as? COSNumber
        return (ca?.floatValue() ?: 1f).coerceIn(0.05f, 1f)
    }

    private fun readBorderStyle(dict: COSDictionary): Pair<Float, Boolean> {
        val bs = dict.getDictionaryObject(COSName.BS) as? COSDictionary
        if (bs != null) {
            val w = (bs.getDictionaryObject(COSName.W) as? COSNumber)?.floatValue() ?: 1.5f
            val style = bs.getNameAsString(COSName.S)
            return w.coerceIn(0.5f, 24f) to (style == "D")
        }
        val border = dict.getDictionaryObject(COSName.BORDER) as? COSArray
        if (border != null && border.size() >= 3) {
            val w = (border.getObject(2) as? COSNumber)?.floatValue() ?: 1.5f
            val dashed = border.size() >= 4 && border.getObject(3) is COSArray
            return w.coerceIn(0.5f, 24f) to dashed
        }
        return 1.5f to false
    }

    private fun readRectBox(
        dict: COSDictionary,
        bounds: PdfCoordinateMapper.PdfBoxBounds,
        rotation: Int
    ): NormBox? {
        val rect = dict.getDictionaryObject(COSName.RECT) as? COSArray ?: return null
        if (rect.size() < 4) return null
        val x1 = (rect.getObject(0) as? COSNumber)?.floatValue() ?: return null
        val y1 = (rect.getObject(1) as? COSNumber)?.floatValue() ?: return null
        val x2 = (rect.getObject(2) as? COSNumber)?.floatValue() ?: return null
        val y2 = (rect.getObject(3) as? COSNumber)?.floatValue() ?: return null
        val p1 = pdfPointToNormalized(x1, y1, bounds, rotation)
        val p2 = pdfPointToNormalized(x2, y2, bounds, rotation)
        val left = min(p1.x, p2.x)
        val right = max(p1.x, p2.x)
        val top = min(p1.y, p2.y)
        val bottom = max(p1.y, p2.y)
        if (right - left <= 0.0005f || bottom - top <= 0.0005f) return null
        return NormBox(left, top, right, bottom)
    }

    private fun readQuadBoxes(
        dict: COSDictionary,
        bounds: PdfCoordinateMapper.PdfBoxBounds,
        rotation: Int
    ): List<NormBox> {
        val qArr = dict.getDictionaryObject(COSName.getPDFName("QuadPoints")) as? COSArray
        if (qArr != null && qArr.size() >= 8) {
            val out = ArrayList<NormBox>(qArr.size() / 8)
            var i = 0
            while (i + 7 < qArr.size()) {
                var minX = Float.POSITIVE_INFINITY
                var maxX = Float.NEGATIVE_INFINITY
                var minY = Float.POSITIVE_INFINITY
                var maxY = Float.NEGATIVE_INFINITY
                for (k in 0 until 4) {
                    val px = (qArr.getObject(i + k * 2) as? COSNumber)?.floatValue() ?: continue
                    val py = (qArr.getObject(i + k * 2 + 1) as? COSNumber)?.floatValue() ?: continue
                    val np = pdfPointToNormalized(px, py, bounds, rotation)
                    if (np.x < minX) minX = np.x
                    if (np.x > maxX) maxX = np.x
                    if (np.y < minY) minY = np.y
                    if (np.y > maxY) maxY = np.y
                }
                if (minX.isFinite() && maxX > minX && maxY > minY) {
                    out.add(NormBox(minX, minY, maxX, maxY))
                }
                i += 8
            }
            if (out.isNotEmpty()) return out
        }
        return readRectBox(dict, bounds, rotation)?.let { listOf(it) } ?: emptyList()
    }
}

/**
 * Draws extracted ISO 32000 PDF annotation shapes cleanly in Compose Canvas space.
 * When [skipNativeRenderedTypes] is true (Android 15+ with RenderParams enabled),
 * Highlights/Underlines/StrikeOuts/Squigglies are skipped to prevent double-drawing.
 */
fun DrawScope.drawPdfAnnotationShapes(
    shapes: List<PdfAnnotShape>,
    skipNativeRenderedTypes: Boolean,
    isDarkTheme: Boolean = false
) {
    if (shapes.isEmpty()) return
    val w = size.width
    val h = size.height
    if (w <= 1f || h <= 1f) return

    for (shape in shapes) {
        val baseColor = Color(shape.colorArgb.toInt()).copy(alpha = shape.alpha)
        val strokePx = (shape.strokeNorm * w).coerceAtLeast(1.2f)

        when (shape) {
            is PdfAnnotShape.Highlight -> {
                if (skipNativeRenderedTypes) continue
                val blend = if (isDarkTheme) BlendMode.SrcOver else BlendMode.Multiply
                val hlColor = Color(shape.colorArgb.toInt()).copy(
                    alpha = if (isDarkTheme) shape.alpha.coerceAtMost(0.32f) else shape.alpha.coerceIn(0.28f, 0.48f)
                )
                for (q in shape.quads) {
                    drawRect(
                        color = hlColor,
                        topLeft = Offset(q.left * w, q.top * h),
                        size = Size(q.width * w, q.height * h),
                        blendMode = blend
                    )
                }
            }
            is PdfAnnotShape.MarkupLine -> {
                if (skipNativeRenderedTypes) continue
                for (q in shape.quads) {
                    val x1 = q.left * w
                    val x2 = q.right * w
                    when (shape.style) {
                        MarkupLineStyle.UNDERLINE -> {
                            val y = q.bottom * h - strokePx * 0.5f
                            drawLine(baseColor, Offset(x1, y), Offset(x2, y), strokePx, cap = StrokeCap.Round)
                        }
                        MarkupLineStyle.STRIKE_OUT -> {
                            val y = (q.top + q.bottom) * 0.5f * h
                            drawLine(baseColor, Offset(x1, y), Offset(x2, y), strokePx, cap = StrokeCap.Round)
                        }
                        MarkupLineStyle.SQUIGGLY -> {
                            val yBase = q.bottom * h - strokePx
                            val step = (strokePx * 2.4f).coerceAtLeast(4f)
                            val amp = (strokePx * 1.1f).coerceAtLeast(2f)
                            val path = Path().apply {
                                moveTo(x1, yBase)
                                var x = x1
                                var up = true
                                while (x < x2) {
                                    val nextX = (x + step).coerceAtMost(x2)
                                    lineTo(nextX, yBase + if (up) -amp else amp)
                                    x = nextX
                                    up = !up
                                }
                            }
                            drawPath(path, baseColor, style = Stroke(width = strokePx, cap = StrokeCap.Round, join = StrokeJoin.Round))
                        }
                    }
                }
            }
            is PdfAnnotShape.Ink -> {
                for (strokePts in shape.strokes) {
                    if (strokePts.isEmpty()) continue
                    if (strokePts.size == 1) {
                        drawCircle(
                            color = baseColor,
                            radius = strokePx * 0.5f,
                            center = Offset(strokePts[0].x * w, strokePts[0].y * h)
                        )
                    } else {
                        val path = Path().apply {
                            moveTo(strokePts[0].x * w, strokePts[0].y * h)
                            for (i in 1 until strokePts.size) {
                                val prev = strokePts[i - 1]
                                val curr = strokePts[i]
                                val midX = (prev.x + curr.x) * 0.5f * w
                                val midY = (prev.y + curr.y) * 0.5f * h
                                quadraticTo(prev.x * w, prev.y * h, midX, midY)
                            }
                            val last = strokePts.last()
                            lineTo(last.x * w, last.y * h)
                        }
                        drawPath(
                            path = path,
                            color = baseColor,
                            style = Stroke(width = strokePx, cap = StrokeCap.Round, join = StrokeJoin.Round)
                        )
                    }
                }
            }
            is PdfAnnotShape.RectShape -> {
                val tl = Offset(shape.box.left * w, shape.box.top * h)
                val sz = Size(shape.box.width * w, shape.box.height * h)
                shape.fillArgb?.let {
                    drawRect(Color(it.toInt()).copy(alpha = shape.alpha * 0.85f), tl, sz)
                }
                val eff = if (shape.dashed) PathEffect.dashPathEffect(floatArrayOf(strokePx * 3f, strokePx * 2f)) else null
                drawRect(baseColor, tl, sz, style = Stroke(width = strokePx, pathEffect = eff))
            }
            is PdfAnnotShape.OvalShape -> {
                val tl = Offset(shape.box.left * w, shape.box.top * h)
                val sz = Size(shape.box.width * w, shape.box.height * h)
                shape.fillArgb?.let {
                    drawOval(Color(it.toInt()).copy(alpha = shape.alpha * 0.85f), tl, sz)
                }
                val eff = if (shape.dashed) PathEffect.dashPathEffect(floatArrayOf(strokePx * 3f, strokePx * 2f)) else null
                drawOval(baseColor, tl, sz, style = Stroke(width = strokePx, pathEffect = eff))
            }
            is PdfAnnotShape.LineShape -> {
                val p1 = Offset(shape.start.x * w, shape.start.y * h)
                val p2 = Offset(shape.end.x * w, shape.end.y * h)
                val eff = if (shape.dashed) PathEffect.dashPathEffect(floatArrayOf(strokePx * 3f, strokePx * 2f)) else null
                drawLine(baseColor, p1, p2, strokeWidth = strokePx, cap = StrokeCap.Round, pathEffect = eff)
                if (shape.endArrow) drawArrowHead(p1, p2, baseColor, strokePx)
                if (shape.startArrow) drawArrowHead(p2, p1, baseColor, strokePx)
            }
            is PdfAnnotShape.PolyShape -> {
                if (shape.points.size < 2) continue
                val path = Path().apply {
                    moveTo(shape.points[0].x * w, shape.points[0].y * h)
                    for (i in 1 until shape.points.size) {
                        lineTo(shape.points[i].x * w, shape.points[i].y * h)
                    }
                    if (shape.closed) close()
                }
                if (shape.closed) {
                    shape.fillArgb?.let {
                        drawPath(path, Color(it.toInt()).copy(alpha = shape.alpha * 0.85f))
                    }
                }
                val eff = if (shape.dashed) PathEffect.dashPathEffect(floatArrayOf(strokePx * 3f, strokePx * 2f)) else null
                drawPath(path, baseColor, style = Stroke(width = strokePx, cap = StrokeCap.Round, join = StrokeJoin.Round, pathEffect = eff))
            }
            is PdfAnnotShape.FreeTextShape -> {
                val l = shape.box.left * w
                val t = shape.box.top * h
                val bw = (shape.box.width * w).coerceAtLeast(16f)
                val bh = (shape.box.height * h).coerceAtLeast(12f)
                shape.fillArgb?.let {
                    drawRoundRect(
                        Color(it.toInt()).copy(alpha = shape.alpha),
                        topLeft = Offset(l, t),
                        size = Size(bw, bh),
                        cornerRadius = CornerRadius(4f, 4f)
                    )
                }
                if ((shape.colorArgb ushr 24) > 0L && shape.strokeNorm > 0f) {
                    drawRoundRect(
                        baseColor,
                        topLeft = Offset(l, t),
                        size = Size(bw, bh),
                        cornerRadius = CornerRadius(4f, 4f),
                        style = Stroke(width = strokePx)
                    )
                }
                val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color(shape.textArgb.toInt()).copy(alpha = shape.alpha).toArgb()
                    textSize = (shape.fontSizeNorm * w).coerceIn(8f, 48f)
                    typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
                }
                val nativeCanvas = drawContext.canvas.nativeCanvas
                nativeCanvas.save()
                nativeCanvas.clipRect(RectF(l, t, l + bw, t + bh))
                val lineHeight = paint.textSize * 1.25f
                var curY = t + paint.textSize + 2f
                for (rawLine in shape.text.split('\n')) {
                    nativeCanvas.drawText(rawLine, l + 4f, curY, paint)
                    curY += lineHeight
                    if (curY > t + bh + lineHeight) break
                }
                nativeCanvas.restore()
            }
            is PdfAnnotShape.StampShape -> {
                val l = shape.box.left * w
                val t = shape.box.top * h
                val bw = (shape.box.width * w).coerceAtLeast(24f)
                val bh = (shape.box.height * h).coerceAtLeast(14f)
                drawRoundRect(
                    color = baseColor.copy(alpha = shape.alpha * 0.12f),
                    topLeft = Offset(l, t),
                    size = Size(bw, bh),
                    cornerRadius = CornerRadius(6f, 6f)
                )
                drawRoundRect(
                    color = baseColor,
                    topLeft = Offset(l, t),
                    size = Size(bw, bh),
                    cornerRadius = CornerRadius(6f, 6f),
                    style = Stroke(width = strokePx)
                )
                val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = baseColor.toArgb()
                    textSize = (bh * 0.42f).coerceIn(8f, 36f)
                    textAlign = Paint.Align.CENTER
                    typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                }
                val textY = t + (bh - (paint.descent() + paint.ascent())) * 0.5f
                drawContext.canvas.nativeCanvas.drawText(shape.label, l + bw * 0.5f, textY, paint)
            }
        }
    }
}

private fun DrawScope.drawArrowHead(from: Offset, to: Offset, color: Color, strokePx: Float) {
    val angle = atan2((to.y - from.y).toDouble(), (to.x - from.x).toDouble())
    val headLen = (strokePx * 4.5f).coerceIn(8f, 26f)
    val spread = Math.toRadians(28.0)
    val pA = Offset(
        (to.x - headLen * cos(angle - spread)).toFloat(),
        (to.y - headLen * sin(angle - spread)).toFloat()
    )
    val pB = Offset(
        (to.x - headLen * cos(angle + spread)).toFloat(),
        (to.y - headLen * sin(angle + spread)).toFloat()
    )
    val path = Path().apply {
        moveTo(to.x, to.y)
        lineTo(pA.x, pA.y)
        moveTo(to.x, to.y)
        lineTo(pB.x, pB.y)
    }
    drawPath(path, color, style = Stroke(width = strokePx, cap = StrokeCap.Round, join = StrokeJoin.Round))
}
