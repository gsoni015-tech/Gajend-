package com.example.reader

import org.w3c.dom.Document
import org.w3c.dom.Element
import org.w3c.dom.Node
import java.io.InputStream
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

enum class ExcelHAlign { LEFT, CENTER, RIGHT, JUSTIFY }
enum class ExcelVAlign { TOP, CENTER, BOTTOM }
enum class ExcelChartType { BAR, COLUMN, LINE, PIE, DOUGHNUT, AREA }

data class ExcelCellStyle(
    val bgArgb: Long? = null,
    val textArgb: Long? = null,
    val isBold: Boolean = false,
    val isItalic: Boolean = false,
    val fontSizePt: Float? = null,
    val hAlign: ExcelHAlign = ExcelHAlign.LEFT,
    val vAlign: ExcelVAlign = ExcelVAlign.CENTER,
    val wrapText: Boolean = false,
    val borderTop: Boolean = false,
    val borderBottom: Boolean = false,
    val borderLeft: Boolean = false,
    val borderRight: Boolean = false,
    val borderColorArgb: Long? = null
) {
    fun hasVisibleStyle(): Boolean =
        bgArgb != null || textArgb != null || isBold || isItalic ||
            hAlign != ExcelHAlign.LEFT || borderTop || borderBottom || borderLeft || borderRight
}

data class ExcelMergedCell(
    val startRow: Int, // 0-based worksheet row index
    val startCol: Int, // 0-based column index
    val endRow: Int,
    val endCol: Int
)

data class ExcelDrawingAnchor(
    val fromCol: Int = 0,
    val fromColOffEmu: Long = 0L,
    val fromRow: Int = 0,
    val fromRowOffEmu: Long = 0L,
    val toCol: Int? = null,
    val toColOffEmu: Long? = null,
    val toRow: Int? = null,
    val toRowOffEmu: Long? = null,
    val widthEmu: Long? = null,
    val heightEmu: Long? = null,
    val absXEmu: Long? = null,
    val absYEmu: Long? = null
)

data class DrawingBoundsDp(
    val leftDp: Float,
    val topDp: Float,
    val widthDp: Float,
    val heightDp: Float
)

data class ExcelChartSeries(
    val name: String = "",
    val categories: List<String> = emptyList(),
    val values: List<Double> = emptyList(),
    val colorArgb: Long? = null
)

sealed interface ExcelDrawingItem {
    val anchor: ExcelDrawingAnchor
    val name: String

    data class ImageDrawing(
        override val anchor: ExcelDrawingAnchor,
        val imageBytes: ByteArray,
        val mediaPath: String,
        val rotationDeg: Float = 0f,
        val flipH: Boolean = false,
        val flipV: Boolean = false,
        override val name: String = "Image"
    ) : ExcelDrawingItem

    data class ShapeDrawing(
        override val anchor: ExcelDrawingAnchor,
        val presetGeom: String,
        val text: String = "",
        val fillArgb: Long? = null,
        val strokeArgb: Long? = null,
        val strokeWidthPt: Float = 1f,
        val textColorArgb: Long? = null,
        val isBold: Boolean = false,
        val fontSizePt: Float = 11f,
        val rotationDeg: Float = 0f,
        val flipH: Boolean = false,
        val flipV: Boolean = false,
        val hAlign: ExcelHAlign = ExcelHAlign.CENTER,
        override val name: String = "Shape"
    ) : ExcelDrawingItem

    data class ChartDrawing(
        override val anchor: ExcelDrawingAnchor,
        val chartType: ExcelChartType,
        val title: String = "",
        val series: List<ExcelChartSeries> = emptyList(),
        override val name: String = "Chart"
    ) : ExcelDrawingItem
}

data class ExcelSheetVisuals(
    val drawings: List<ExcelDrawingItem> = emptyList(),
    val columnWidthsDp: Map<Int, Float> = emptyMap(),
    val rowHeightsDp: Map<Int, Float> = emptyMap(),
    val mergedCells: List<ExcelMergedCell> = emptyList(),
    val cellStyles: Map<Long, ExcelCellStyle> = emptyMap(),
    val preserveGridPositions: Boolean = false,
    val defaultColWidthDp: Float = 96f,
    val defaultRowHeightDp: Float = 26f
) {
    val hasDrawings: Boolean get() = drawings.isNotEmpty()
    val hasRichFormatting: Boolean
        get() = preserveGridPositions || mergedCells.isNotEmpty() || cellStyles.isNotEmpty() ||
            columnWidthsDp.isNotEmpty() || rowHeightsDp.isNotEmpty()

    fun styleFor(row: Int, col: Int): ExcelCellStyle? = cellStyles[cellKey(row, col)]

    companion object {
        fun cellKey(row: Int, col: Int): Long =
            (row.toLong() shl 32) or (col.toLong() and 0xFFFFFFFFL)
    }
}

data class ExtendedXlsxStyles(
    val fontNamesById: List<String?> = emptyList(),
    val xfToFontName: List<String?> = emptyList(),
    val xfToCellStyle: List<ExcelCellStyle?> = emptyList()
)

object ExcelVisualParser {

    const val EMU_PER_DP = 9525.0 // 96 dpi standard OOXML unit

    // Standard Excel BIFF/OOXML 64-color indexed palette (subset covering indices 0..63)
    private val INDEXED_COLORS: LongArray = longArrayOf(
        0xFF000000L, 0xFFFFFFFFL, 0xFFFF0000L, 0xFF00FF00L, 0xFF0000FFL, 0xFFFFFF00L, 0xFFFF00FFL, 0xFF00FFFFL,
        0xFF000000L, 0xFFFFFFFFL, 0xFFFF0000L, 0xFF00FF00L, 0xFF0000FFL, 0xFFFFFF00L, 0xFFFF00FFL, 0xFF00FFFFL,
        0xFF800000L, 0xFF008000L, 0xFF000080L, 0xFF808000L, 0xFF800080L, 0xFF008080L, 0xFFC0C0C0L, 0xFF808080L,
        0xFF9999FFL, 0xFF993366L, 0xFFFFFFCCL, 0xFFCCFFFFL, 0xFF660066L, 0xFFFF8080L, 0xFF0066CCL, 0xFFCCCCFFL,
        0xFF000080L, 0xFFFF00FFL, 0xFFFFFF00L, 0xFF00FFFFL, 0xFF800080L, 0xFF800000L, 0xFF008080L, 0xFF0000FFL,
        0xFF00CCFFL, 0xFFCCFFFFL, 0xFFCCFFCCL, 0xFFFFFF99L, 0xFF99CCFFL, 0xFFFF99CCL, 0xFFCC99FFL, 0xFFFFCC99L,
        0xFF3366FFL, 0xFF33CCCCL, 0xFF99CC00L, 0xFFFFCC00L, 0xFFFF9900L, 0xFFFF6600L, 0xFF666699L, 0xFF969696L,
        0xFF003366L, 0xFF339966L, 0xFF003300L, 0xFF333300L, 0xFF993300L, 0xFF993366L, 0xFF333399L, 0xFF333333L
    )

    // Default Office theme palette fallback (used when xl/theme/theme1.xml is missing)
    val DEFAULT_THEME_COLORS: List<Long> = listOf(
        0xFFFFFFFFL, // 0: lt1 (background 1)
        0xFF000000L, // 1: dk1 (text 1)
        0xFFE7E6E6L, // 2: lt2
        0xFF44546AL, // 3: dk2
        0xFF4472C4L, // 4: accent1
        0xFFED7D31L, // 5: accent2
        0xFFA5A5A5L, // 6: accent3
        0xFFFFC000L, // 7: accent4
        0xFF5B9BD5L, // 8: accent5
        0xFF70AD47L, // 9: accent6
        0xFF0563C1L, // 10: hlink
        0xFF954F72L  // 11: folHlink
    )

    val CHART_SERIES_PALETTE: List<Long> = listOf(
        0xFF4472C4L, 0xFFED7D31L, 0xFF70AD47L, 0xFFFFC000L, 0xFF5B9BD5L, 0xFFA5A5A5L, 0xFF9E480EL, 0xFF636363L
    )

    fun emuToDp(emu: Long): Float = (emu.toDouble() / EMU_PER_DP).toFloat()

    fun excelColWidthCharsToDp(widthChars: Double): Float {
        return (widthChars * 7.5 + 8.0).coerceIn(24.0, 420.0).toFloat()
    }

    fun excelRowHeightPtToDp(heightPt: Double): Float {
        return (heightPt * 1.3333).coerceIn(14.0, 480.0).toFloat()
    }

    /**
     * Applies ISO/IEC 29500 tint adjustment (-1.0 darkens toward black, +1.0 lightens toward white).
     */
    fun applyColorTint(argb: Long, tint: Double): Long {
        if (abs(tint) < 0.001) return argb
        val a = (argb ushr 24) and 0xFFL
        val r = ((argb ushr 16) and 0xFFL).toDouble()
        val g = ((argb ushr 8) and 0xFFL).toDouble()
        val b = (argb and 0xFFL).toDouble()
        val nr: Double
        val ng: Double
        val nb: Double
        if (tint < 0.0) {
            val factor = 1.0 + tint.coerceIn(-1.0, 0.0)
            nr = r * factor
            ng = g * factor
            nb = b * factor
        } else {
            val t = tint.coerceIn(0.0, 1.0)
            nr = r + (255.0 - r) * t
            ng = g + (255.0 - g) * t
            nb = b + (255.0 - b) * t
        }
        return (a shl 24) or
            (nr.roundToInt().coerceIn(0, 255).toLong() shl 16) or
            (ng.roundToInt().coerceIn(0, 255).toLong() shl 8) or
            nb.roundToInt().coerceIn(0, 255).toLong()
    }

    fun parseHexArgb(raw: String?): Long? {
        if (raw.isNullOrBlank()) return null
        val clean = raw.trim().removePrefix("#")
        return try {
            when (clean.length) {
                6 -> (0xFFL shl 24) or clean.toLong(16)
                8 -> clean.toLong(16)
                else -> null
            }
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Converts a merged cell reference string like "A1:D3" into 0-based [ExcelMergedCell].
     */
    fun parseCellRangeRef(ref: String): ExcelMergedCell? {
        val parts = ref.trim().split(":")
        if (parts.size != 2) return null
        val (r1, c1) = parseCellRef(parts[0]) ?: return null
        val (r2, c2) = parseCellRef(parts[1]) ?: return null
        return ExcelMergedCell(
            startRow = min(r1, r2),
            startCol = min(c1, c2),
            endRow = max(r1, r2),
            endCol = max(c1, c2)
        )
    }

    fun parseCellRef(cellRef: String): Pair<Int, Int>? {
        var col = 0
        var row = 0
        var hasCol = false
        var hasRow = false
        for (ch in cellRef.trim()) {
            when (ch) {
                in 'A'..'Z' -> {
                    col = col * 26 + (ch - 'A' + 1)
                    hasCol = true
                }
                in 'a'..'z' -> {
                    col = col * 26 + (ch - 'a' + 1)
                    hasCol = true
                }
                in '0'..'9' -> {
                    row = row * 10 + (ch - '0')
                    hasRow = true
                }
                '$' -> Unit
                else -> break
            }
        }
        return if (hasCol && hasRow && row > 0 && col > 0) (row - 1) to (col - 1) else null
    }

    /**
     * Resolves an anchor into exact logical dp bounds locked to column widths & row heights.
     */
    fun resolveAnchorBoundsDp(
        anchor: ExcelDrawingAnchor,
        visuals: ExcelSheetVisuals,
        defaultColWidthDp: Float = visuals.defaultColWidthDp,
        defaultRowHeightDp: Float = visuals.defaultRowHeightDp
    ): DrawingBoundsDp {
        if (anchor.absXEmu != null && anchor.absYEmu != null &&
            anchor.widthEmu != null && anchor.heightEmu != null
        ) {
            return DrawingBoundsDp(
                leftDp = emuToDp(anchor.absXEmu).coerceAtLeast(0f),
                topDp = emuToDp(anchor.absYEmu).coerceAtLeast(0f),
                widthDp = emuToDp(anchor.widthEmu).coerceAtLeast(8f),
                heightDp = emuToDp(anchor.heightEmu).coerceAtLeast(8f)
            )
        }

        fun colOffsetDp(col: Int): Float {
            var x = 0f
            for (c in 0 until col.coerceAtLeast(0)) {
                x += visuals.columnWidthsDp[c] ?: defaultColWidthDp
            }
            return x
        }

        fun rowOffsetDp(row: Int): Float {
            var y = 0f
            for (r in 0 until row.coerceAtLeast(0)) {
                y += visuals.rowHeightsDp[r] ?: defaultRowHeightDp
            }
            return y
        }

        val left = (colOffsetDp(anchor.fromCol) + emuToDp(anchor.fromColOffEmu)).coerceAtLeast(0f)
        val top = (rowOffsetDp(anchor.fromRow) + emuToDp(anchor.fromRowOffEmu)).coerceAtLeast(0f)

        val width: Float
        val height: Float
        if (anchor.toCol != null && anchor.toRow != null) {
            val right = colOffsetDp(anchor.toCol) + emuToDp(anchor.toColOffEmu ?: 0L)
            val bottom = rowOffsetDp(anchor.toRow) + emuToDp(anchor.toRowOffEmu ?: 0L)
            width = (right - left).coerceAtLeast(10f)
            height = (bottom - top).coerceAtLeast(10f)
        } else {
            width = emuToDp(anchor.widthEmu ?: 0L).coerceAtLeast(24f)
            height = emuToDp(anchor.heightEmu ?: 0L).coerceAtLeast(24f)
        }

        return DrawingBoundsDp(leftDp = left, topDp = top, widthDp = width, heightDp = height)
    }

    /**
     * Resolves an OOXML relative relationship target (e.g., "../media/image1.png") against the owner part path.
     */
    fun resolveZipTarget(ownerPartPath: String, target: String): String {
        val trimmed = target.trim().replace('\\', '/')
        if (trimmed.startsWith("/")) return trimmed.removePrefix("/")
        val baseDir = ownerPartPath.substringBeforeLast('/', "")
        val segments = ArrayDeque<String>()
        if (baseDir.isNotEmpty()) {
            baseDir.split('/').filter { it.isNotEmpty() }.forEach { segments.addLast(it) }
        }
        for (part in trimmed.split('/')) {
            when (part) {
                "", "." -> Unit
                ".." -> if (segments.isNotEmpty()) segments.removeLast()
                else -> segments.addLast(part)
            }
        }
        return segments.joinToString("/")
    }

    fun parseDocumentSafe(inputStream: InputStream): Document? {
        return try {
            val dbf = DocumentBuilderFactory.newInstance().apply {
                isNamespaceAware = false
                try { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) } catch (_: Exception) {}
                try { setFeature("http://xml.org/sax/features/external-general-entities", false) } catch (_: Exception) {}
                try { setFeature("http://xml.org/sax/features/external-parameter-entities", false) } catch (_: Exception) {}
            }
            dbf.newDocumentBuilder().parse(inputStream)
        } catch (_: Exception) {
            null
        }
    }

    fun parseRelsMap(inputStream: InputStream, ownerPartPath: String): Map<String, String> {
        val doc = parseDocumentSafe(inputStream) ?: return emptyMap()
        val result = LinkedHashMap<String, String>()
        val relNodes = doc.getElementsByTagName("Relationship")
        for (i in 0 until relNodes.length) {
            val el = relNodes.item(i) as? Element ?: continue
            val id = el.getAttribute("Id")
            val target = el.getAttribute("Target")
            val targetMode = el.getAttribute("TargetMode")
            if (id.isBlank() || target.isBlank() || targetMode.equals("External", ignoreCase = true)) continue
            result[id] = resolveZipTarget(ownerPartPath, target)
        }
        return result
    }

    fun parseThemeColors(inputStream: InputStream): List<Long> {
        val doc = parseDocumentSafe(inputStream) ?: return DEFAULT_THEME_COLORS
        val scheme = findFirstByLocalName(doc.documentElement, "clrScheme") ?: return DEFAULT_THEME_COLORS
        val slots = listOf("lt1", "dk1", "lt2", "dk2", "accent1", "accent2", "accent3", "accent4", "accent5", "accent6", "hlink", "folHlink")
        return slots.mapIndexed { idx, slot ->
            val slotEl = findFirstChild(scheme, slot)
            val srgb = slotEl?.let { findFirstChild(it, "srgbClr")?.getAttribute("val") }
            val sys = slotEl?.let { findFirstChild(it, "sysClr")?.getAttribute("lastClr") }
            parseHexArgb(srgb) ?: parseHexArgb(sys) ?: DEFAULT_THEME_COLORS[idx]
        }
    }

    private fun resolveColorElement(colorEl: Element?, themeColors: List<Long>): Long? {
        if (colorEl == null) return null
        val auto = colorEl.getAttribute("auto")
        if (auto == "1" || auto.equals("true", ignoreCase = true)) return null
        val tint = colorEl.getAttribute("tint").toDoubleOrNull() ?: 0.0
        val baseColor: Long? = when {
            colorEl.hasAttribute("rgb") -> parseHexArgb(colorEl.getAttribute("rgb"))
            colorEl.hasAttribute("theme") -> {
                val idx = colorEl.getAttribute("theme").toIntOrNull()
                if (idx != null && idx in themeColors.indices) themeColors[idx] else null
            }
            colorEl.hasAttribute("indexed") -> {
                val idx = colorEl.getAttribute("indexed").toIntOrNull()
                if (idx != null && idx in INDEXED_COLORS.indices) INDEXED_COLORS[idx] else null
            }
            else -> null
        }
        return baseColor?.let { applyColorTint(it, tint) }
    }

    private fun resolveDrawingColor(container: Element?, themeColors: List<Long>): Long? {
        if (container == null) return null
        findFirstChild(container, "srgbClr")?.let { srgb ->
            val base = parseHexArgb(srgb.getAttribute("val")) ?: return null
            val lumMod = findFirstChild(srgb, "lumMod")?.getAttribute("val")?.toDoubleOrNull()?.div(100000.0)
            val lumOff = findFirstChild(srgb, "lumOff")?.getAttribute("val")?.toDoubleOrNull()?.div(100000.0)
            val alphaVal = findFirstChild(srgb, "alpha")?.getAttribute("val")?.toDoubleOrNull()?.div(100000.0)
            var c = base
            if (lumMod != null || lumOff != null) {
                val m = lumMod ?: 1.0
                val o = lumOff ?: 0.0
                val tint = (m + o - 1.0).coerceIn(-0.95, 0.95)
                c = applyColorTint(c, tint)
            }
            if (alphaVal != null) {
                val a = (alphaVal * 255.0).roundToInt().coerceIn(0, 255).toLong()
                c = (a shl 24) or (c and 0x00FFFFFFL)
            }
            return c
        }
        findFirstChild(container, "schemeClr")?.let { scheme ->
            val name = scheme.getAttribute("val")
            val idx = when (name) {
                "bg1", "lt1" -> 0
                "tx1", "dk1" -> 1
                "bg2", "lt2" -> 2
                "tx2", "dk2" -> 3
                "accent1" -> 4
                "accent2" -> 5
                "accent3" -> 6
                "accent4" -> 7
                "accent5" -> 8
                "accent6" -> 9
                "hlink" -> 10
                "folHlink" -> 11
                else -> -1
            }
            val base = if (idx in themeColors.indices) themeColors[idx] else return null
            val tintEl = findFirstChild(scheme, "tint")?.getAttribute("val")?.toDoubleOrNull()?.div(100000.0)
            val shadeEl = findFirstChild(scheme, "shade")?.getAttribute("val")?.toDoubleOrNull()?.div(100000.0)
            var c = base
            if (tintEl != null) c = applyColorTint(c, (1.0 - tintEl).coerceIn(0.0, 1.0))
            if (shadeEl != null) c = applyColorTint(c, -(1.0 - shadeEl).coerceIn(0.0, 1.0))
            return c
        }
        return null
    }

    /**
     * Parses xl/styles.xml including fonts, fills, borders, alignments, and colors.
     */
    fun parseExtendedStyles(
        inputStream: InputStream,
        themeColors: List<Long> = DEFAULT_THEME_COLORS
    ): ExtendedXlsxStyles {
        val doc = parseDocumentSafe(inputStream) ?: return ExtendedXlsxStyles()
        val root = doc.documentElement ?: return ExtendedXlsxStyles()

        data class FontMeta(val name: String?, val bold: Boolean, val italic: Boolean, val sizePt: Float?, val colorArgb: Long?)
        data class BorderMeta(val top: Boolean, val bottom: Boolean, val left: Boolean, val right: Boolean, val colorArgb: Long?)

        val fonts = mutableListOf<FontMeta>()
        findFirstChild(root, "fonts")?.let { fontsEl ->
            for (fontEl in childElements(fontsEl, "font")) {
                val name = findFirstChild(fontEl, "name")?.getAttribute("val")?.takeIf { it.isNotBlank() }
                val bold = findFirstChild(fontEl, "b")?.let { it.getAttribute("val") != "0" } ?: false
                val italic = findFirstChild(fontEl, "i")?.let { it.getAttribute("val") != "0" } ?: false
                val sz = findFirstChild(fontEl, "sz")?.getAttribute("val")?.toFloatOrNull()
                val col = resolveColorElement(findFirstChild(fontEl, "color"), themeColors)
                fonts.add(FontMeta(name, bold, italic, sz, col))
            }
        }

        val fills = mutableListOf<Long?>()
        findFirstChild(root, "fills")?.let { fillsEl ->
            for (fillEl in childElements(fillsEl, "fill")) {
                val pattern = findFirstChild(fillEl, "patternFill")
                val patternType = pattern?.getAttribute("patternType").orEmpty()
                val bg = if (pattern != null && patternType.isNotBlank() && patternType != "none") {
                    val fg = resolveColorElement(findFirstChild(pattern, "fgColor"), themeColors)
                    val bgCol = resolveColorElement(findFirstChild(pattern, "bgColor"), themeColors)
                    fg ?: bgCol
                } else {
                    null
                }
                // Treat pure default white fill as transparent when comparing rich styles
                fills.add(if (bg == 0xFFFFFFFFL) null else bg)
            }
        }

        val borders = mutableListOf<BorderMeta>()
        findFirstChild(root, "borders")?.let { bordersEl ->
            for (bEl in childElements(bordersEl, "border")) {
                fun hasSide(tag: String): Boolean {
                    val s = findFirstChild(bEl, tag) ?: return false
                    val st = s.getAttribute("style")
                    return st.isNotBlank() && st != "none"
                }
                val col = listOf("left", "right", "top", "bottom").firstNotNullOfOrNull { tag ->
                    findFirstChild(bEl, tag)?.let { resolveColorElement(findFirstChild(it, "color"), themeColors) }
                }
                borders.add(BorderMeta(hasSide("top"), hasSide("bottom"), hasSide("left"), hasSide("right"), col))
            }
        }

        val xfToFont = mutableListOf<String?>()
        val xfToStyle = mutableListOf<ExcelCellStyle?>()
        findFirstChild(root, "cellXfs")?.let { cellXfsEl ->
            for (xf in childElements(cellXfsEl, "xf")) {
                val fontId = xf.getAttribute("fontId").toIntOrNull()
                val fillId = xf.getAttribute("fillId").toIntOrNull()
                val borderId = xf.getAttribute("borderId").toIntOrNull()
                val font = fontId?.let { fonts.getOrNull(it) }
                val fill = fillId?.let { fills.getOrNull(it) }
                val border = borderId?.let { borders.getOrNull(it) }
                val alignEl = findFirstChild(xf, "alignment")
                val hAlign = when (alignEl?.getAttribute("horizontal")?.lowercase()) {
                    "center", "centercontinuous" -> ExcelHAlign.CENTER
                    "right" -> ExcelHAlign.RIGHT
                    "justify" -> ExcelHAlign.JUSTIFY
                    else -> ExcelHAlign.LEFT
                }
                val vAlign = when (alignEl?.getAttribute("vertical")?.lowercase()) {
                    "top" -> ExcelVAlign.TOP
                    "bottom" -> ExcelVAlign.BOTTOM
                    else -> ExcelVAlign.CENTER
                }
                val wrap = alignEl?.getAttribute("wrapText") == "1" || alignEl?.getAttribute("wrapText").equals("true", true)

                val style = ExcelCellStyle(
                    bgArgb = fill,
                    textArgb = font?.colorArgb,
                    isBold = font?.bold ?: false,
                    isItalic = font?.italic ?: false,
                    fontSizePt = font?.sizePt,
                    hAlign = hAlign,
                    vAlign = vAlign,
                    wrapText = wrap,
                    borderTop = border?.top ?: false,
                    borderBottom = border?.bottom ?: false,
                    borderLeft = border?.left ?: false,
                    borderRight = border?.right ?: false,
                    borderColorArgb = border?.colorArgb
                )
                xfToFont.add(font?.name)
                xfToStyle.add(if (style.hasVisibleStyle() || wrap || font?.sizePt != null) style else null)
            }
        }

        return ExtendedXlsxStyles(
            fontNamesById = fonts.map { it.name },
            xfToFontName = xfToFont,
            xfToCellStyle = xfToStyle
        )
    }

    /**
     * Parses xl/drawings/drawing*.xml into images, vector AutoShapes/textboxes, and charts.
     */
    fun parseDrawingXml(
        inputStream: InputStream,
        drawingRels: Map<String, String>,
        themeColors: List<Long>,
        loadZipBytes: (String) -> ByteArray?
    ): List<ExcelDrawingItem> {
        val doc = parseDocumentSafe(inputStream) ?: return emptyList()
        val root = doc.documentElement ?: return emptyList()
        val items = mutableListOf<ExcelDrawingItem>()

        for (child in directElementChildren(root)) {
            val tag = localName(child)
            if (tag != "twoCellAnchor" && tag != "oneCellAnchor" && tag != "absoluteAnchor") continue
            val anchor = parseAnchorElement(child, tag) ?: continue
            collectDrawingNodes(child, anchor, drawingRels, themeColors, loadZipBytes, items)
        }
        return items
    }

    private fun parseAnchorElement(el: Element, tag: String): ExcelDrawingAnchor? {
        if (tag == "absoluteAnchor") {
            val pos = findFirstChild(el, "pos") ?: return null
            val ext = findFirstChild(el, "ext") ?: return null
            return ExcelDrawingAnchor(
                absXEmu = pos.getAttribute("x").toLongOrNull() ?: 0L,
                absYEmu = pos.getAttribute("y").toLongOrNull() ?: 0L,
                widthEmu = ext.getAttribute("cx").toLongOrNull() ?: 0L,
                heightEmu = ext.getAttribute("cy").toLongOrNull() ?: 0L
            )
        }
        val from = findFirstChild(el, "from") ?: return null
        val fromCol = textInt(findFirstChild(from, "col")) ?: 0
        val fromColOff = textLong(findFirstChild(from, "colOff")) ?: 0L
        val fromRow = textInt(findFirstChild(from, "row")) ?: 0
        val fromRowOff = textLong(findFirstChild(from, "rowOff")) ?: 0L

        return if (tag == "twoCellAnchor") {
            val to = findFirstChild(el, "to")
            ExcelDrawingAnchor(
                fromCol = fromCol,
                fromColOffEmu = fromColOff,
                fromRow = fromRow,
                fromRowOffEmu = fromRowOff,
                toCol = to?.let { textInt(findFirstChild(it, "col")) },
                toColOffEmu = to?.let { textLong(findFirstChild(it, "colOff")) },
                toRow = to?.let { textInt(findFirstChild(it, "row")) },
                toRowOffEmu = to?.let { textLong(findFirstChild(it, "rowOff")) }
            )
        } else {
            val ext = findFirstChild(el, "ext")
            ExcelDrawingAnchor(
                fromCol = fromCol,
                fromColOffEmu = fromColOff,
                fromRow = fromRow,
                fromRowOffEmu = fromRowOff,
                widthEmu = ext?.getAttribute("cx")?.toLongOrNull(),
                heightEmu = ext?.getAttribute("cy")?.toLongOrNull()
            )
        }
    }

    private fun collectDrawingNodes(
        container: Element,
        anchor: ExcelDrawingAnchor,
        drawingRels: Map<String, String>,
        themeColors: List<Long>,
        loadZipBytes: (String) -> ByteArray?,
        out: MutableList<ExcelDrawingItem>
    ) {
        for (child in directElementChildren(container)) {
            when (localName(child)) {
                "pic" -> {
                    val blipFill = findFirstChild(child, "blipFill")
                    val blip = blipFill?.let { findFirstChild(it, "blip") }
                    val rId = blip?.let { attrLocal(it, "embed").ifBlank { attrLocal(it, "link") } }.orEmpty()
                    val mediaPath = drawingRels[rId] ?: continue
                    val bytes = loadZipBytes(mediaPath) ?: continue
                    val spPr = findFirstChild(child, "spPr")
                    val xfrm = spPr?.let { findFirstChild(it, "xfrm") }
                    val rot = (xfrm?.getAttribute("rot")?.toFloatOrNull() ?: 0f) / 60000f
                    val flipH = xfrm?.getAttribute("flipH") == "1"
                    val flipV = xfrm?.getAttribute("flipV") == "1"
                    val name = findFirstByLocalName(child, "cNvPr")?.getAttribute("name").orEmpty().ifBlank { "Image" }
                    out.add(ExcelDrawingItem.ImageDrawing(anchor, bytes, mediaPath, rot, flipH, flipV, name))
                }
                "sp" -> {
                    val spPr = findFirstChild(child, "spPr")
                    val prstGeom = spPr?.let { findFirstChild(it, "prstGeom")?.getAttribute("prst") }.orEmpty().ifBlank { "rect" }
                    val xfrm = spPr?.let { findFirstChild(it, "xfrm") }
                    val rot = (xfrm?.getAttribute("rot")?.toFloatOrNull() ?: 0f) / 60000f
                    val flipH = xfrm?.getAttribute("flipH") == "1"
                    val flipV = xfrm?.getAttribute("flipV") == "1"
                    val noFill = spPr?.let { findFirstChild(it, "noFill") != null } ?: false
                    val fillArgb = if (noFill) null else spPr?.let { findFirstChild(it, "solidFill") }?.let { resolveDrawingColor(it, themeColors) }
                    val ln = spPr?.let { findFirstChild(it, "ln") }
                    val lnNoFill = ln?.let { findFirstChild(it, "noFill") != null } ?: false
                    val strokeArgb = if (lnNoFill) null else ln?.let { findFirstChild(it, "solidFill") }?.let { resolveDrawingColor(it, themeColors) }
                    val strokeWidthPt = ((ln?.getAttribute("w")?.toDoubleOrNull() ?: 12700.0) / 12700.0).coerceIn(0.5, 8.0).toFloat()

                    val txBody = findFirstChild(child, "txBody")
                    val textBuilder = StringBuilder()
                    var textCol: Long? = null
                    var bold = false
                    var fontSizePt = 11f
                    var hAlign = ExcelHAlign.CENTER
                    if (txBody != null) {
                        val paras = childElements(txBody, "p")
                        paras.forEachIndexed { pIdx, p ->
                            if (pIdx > 0) textBuilder.append('\n')
                            findFirstChild(p, "pPr")?.getAttribute("algn")?.let { a ->
                                hAlign = when (a) {
                                    "l" -> ExcelHAlign.LEFT
                                    "r" -> ExcelHAlign.RIGHT
                                    else -> ExcelHAlign.CENTER
                                }
                            }
                            for (r in childElements(p, "r")) {
                                val rPr = findFirstChild(r, "rPr")
                                if (rPr != null) {
                                    if (rPr.getAttribute("b") == "1") bold = true
                                    rPr.getAttribute("sz").toFloatOrNull()?.let { fontSizePt = (it / 100f).coerceIn(7f, 36f) }
                                    if (textCol == null) {
                                        findFirstChild(rPr, "solidFill")?.let { textCol = resolveDrawingColor(it, themeColors) }
                                    }
                                }
                                findFirstChild(r, "t")?.textContent?.let { textBuilder.append(it) }
                            }
                        }
                    }
                    val shapeText = textBuilder.toString().trim()
                    val name = findFirstByLocalName(child, "cNvPr")?.getAttribute("name").orEmpty().ifBlank { "Shape" }
                    // Keep shape if it has fill, stroke, or text
                    if (fillArgb != null || strokeArgb != null || shapeText.isNotEmpty() || prstGeom != "rect") {
                        out.add(
                            ExcelDrawingItem.ShapeDrawing(
                                anchor = anchor,
                                presetGeom = prstGeom,
                                text = shapeText,
                                fillArgb = fillArgb,
                                strokeArgb = strokeArgb ?: if (fillArgb == null && shapeText.isEmpty()) 0xFF475569L else null,
                                strokeWidthPt = strokeWidthPt,
                                textColorArgb = textCol,
                                isBold = bold,
                                fontSizePt = fontSizePt,
                                rotationDeg = rot,
                                flipH = flipH,
                                flipV = flipV,
                                hAlign = hAlign,
                                name = name
                            )
                        )
                    }
                }
                "cxnSp" -> {
                    val spPr = findFirstChild(child, "spPr")
                    val ln = spPr?.let { findFirstChild(it, "ln") }
                    val strokeArgb = ln?.let { findFirstChild(it, "solidFill") }?.let { resolveDrawingColor(it, themeColors) }
                        ?: 0xFF334155L
                    val strokeWidthPt = ((ln?.getAttribute("w")?.toDoubleOrNull() ?: 12700.0) / 12700.0).coerceIn(0.75, 6.0).toFloat()
                    val xfrm = spPr?.let { findFirstChild(it, "xfrm") }
                    val flipH = xfrm?.getAttribute("flipH") == "1"
                    val flipV = xfrm?.getAttribute("flipV") == "1"
                    out.add(
                        ExcelDrawingItem.ShapeDrawing(
                            anchor = anchor,
                            presetGeom = "line",
                            strokeArgb = strokeArgb,
                            strokeWidthPt = strokeWidthPt,
                            flipH = flipH,
                            flipV = flipV,
                            name = "Connector"
                        )
                    )
                }
                "grpSp" -> {
                    // Recursively flatten grouped shapes inside their group anchor
                    collectDrawingNodes(child, anchor, drawingRels, themeColors, loadZipBytes, out)
                }
                "graphicFrame" -> {
                    val chartRef = findFirstByLocalName(child, "chart") ?: continue
                    val rId = attrLocal(chartRef, "id")
                    val chartPath = drawingRels[rId] ?: continue
                    val chartBytes = loadZipBytes(chartPath) ?: continue
                    parseChartXml(chartBytes.inputStream(), anchor, themeColors)?.let { out.add(it) }
                }
            }
        }
    }

    fun parseChartXml(
        inputStream: InputStream,
        anchor: ExcelDrawingAnchor,
        themeColors: List<Long> = DEFAULT_THEME_COLORS
    ): ExcelDrawingItem.ChartDrawing? {
        val doc = parseDocumentSafe(inputStream) ?: return null
        val root = doc.documentElement ?: return null
        val plotArea = findFirstByLocalName(root, "plotArea") ?: return null

        val chartNode: Element
        val chartType: ExcelChartType
        when {
            findFirstChild(plotArea, "barChart") != null -> {
                chartNode = findFirstChild(plotArea, "barChart")!!
                val barDir = findFirstChild(chartNode, "barDir")?.getAttribute("val")
                chartType = if (barDir == "bar") ExcelChartType.BAR else ExcelChartType.COLUMN
            }
            findFirstChild(plotArea, "lineChart") != null -> {
                chartNode = findFirstChild(plotArea, "lineChart")!!
                chartType = ExcelChartType.LINE
            }
            findFirstChild(plotArea, "pieChart") != null -> {
                chartNode = findFirstChild(plotArea, "pieChart")!!
                chartType = ExcelChartType.PIE
            }
            findFirstChild(plotArea, "doughnutChart") != null -> {
                chartNode = findFirstChild(plotArea, "doughnutChart")!!
                chartType = ExcelChartType.DOUGHNUT
            }
            findFirstChild(plotArea, "areaChart") != null -> {
                chartNode = findFirstChild(plotArea, "areaChart")!!
                chartType = ExcelChartType.AREA
            }
            else -> return null
        }

        val titleEl = findFirstChild(findFirstChild(root, "chart") ?: root, "title")
        val title = titleEl?.let { extractAllTagTexts(it, "t").joinToString(" ").trim() }.orEmpty()

        val seriesList = mutableListOf<ExcelChartSeries>()
        childElements(chartNode, "ser").forEachIndexed { idx, ser ->
            val name = findFirstChild(ser, "tx")?.let { extractAllTagTexts(it, "v").firstOrNull() }.orEmpty()
                .ifBlank { "Series ${idx + 1}" }
            val cats = findFirstChild(ser, "cat")?.let { readChartPoints(it) }.orEmpty()
            val vals = findFirstChild(ser, "val")?.let { readChartPoints(it) }.orEmpty()
                .map { it.toDoubleOrNull() ?: 0.0 }
            val spPr = findFirstChild(ser, "spPr")
            val seriesColor = spPr?.let { findFirstChild(it, "solidFill") }?.let { resolveDrawingColor(it, themeColors) }
                ?: CHART_SERIES_PALETTE[idx % CHART_SERIES_PALETTE.size]
            if (vals.isNotEmpty()) {
                seriesList.add(ExcelChartSeries(name = name, categories = cats, values = vals, colorArgb = seriesColor))
            }
        }
        if (seriesList.isEmpty()) return null
        return ExcelDrawingItem.ChartDrawing(anchor = anchor, chartType = chartType, title = title, series = seriesList)
    }

    private fun readChartPoints(container: Element): List<String> {
        val pts = mutableListOf<String>()
        val ptNodes = container.getElementsByTagName("*")
        for (i in 0 until ptNodes.length) {
            val el = ptNodes.item(i) as? Element ?: continue
            if (localName(el) == "pt") {
                findFirstChild(el, "v")?.textContent?.let { pts.add(it) }
            }
        }
        return pts
    }

    private fun extractAllTagTexts(root: Element, targetLocalName: String): List<String> {
        val list = mutableListOf<String>()
        val nodes = root.getElementsByTagName("*")
        for (i in 0 until nodes.length) {
            val el = nodes.item(i) as? Element ?: continue
            if (localName(el) == targetLocalName) {
                el.textContent?.takeIf { it.isNotBlank() }?.let { list.add(it) }
            }
        }
        return list
    }

    private fun localName(node: Node): String = node.nodeName.substringAfter(':')

    private fun attrLocal(el: Element, targetLocalName: String): String {
        val attrs = el.attributes ?: return ""
        for (i in 0 until attrs.length) {
            val a = attrs.item(i)
            if (a.nodeName == targetLocalName || a.nodeName.substringAfter(':') == targetLocalName) {
                return a.nodeValue.orEmpty()
            }
        }
        return ""
    }

    private fun directElementChildren(el: Element): List<Element> {
        val list = mutableListOf<Element>()
        var n = el.firstChild
        while (n != null) {
            if (n is Element) list.add(n)
            n = n.nextSibling
        }
        return list
    }

    private fun childElements(el: Element, targetLocalName: String): List<Element> {
        val list = mutableListOf<Element>()
        var n = el.firstChild
        while (n != null) {
            if (n is Element && localName(n) == targetLocalName) list.add(n)
            n = n.nextSibling
        }
        return list
    }

    private fun findFirstChild(el: Element, targetLocalName: String): Element? {
        var n = el.firstChild
        while (n != null) {
            if (n is Element && localName(n) == targetLocalName) return n
            n = n.nextSibling
        }
        return null
    }

    private fun findFirstByLocalName(el: Element, targetLocalName: String): Element? {
        val all = el.getElementsByTagName("*")
        for (i in 0 until all.length) {
            val node = all.item(i)
            if (node is Element && localName(node) == targetLocalName) return node
        }
        return null
    }

    private fun textInt(el: Element?): Int? = el?.textContent?.trim()?.toIntOrNull()
    private fun textLong(el: Element?): Long? = el?.textContent?.trim()?.toLongOrNull()
}
