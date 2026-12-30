package com.example.reader

import com.example.ui.theme.AppFonts
import com.example.util.KrutiDevConverter
import org.w3c.dom.Element
import org.w3c.dom.Node
import java.io.ByteArrayInputStream
import java.io.InputStream
import kotlin.math.roundToInt

enum class WordAlign { LEFT, CENTER, RIGHT, JUSTIFY }

enum class WordVertAlign { BASELINE, SUPERSCRIPT, SUBSCRIPT }

data class WordBorderSpec(
    val colorArgb: Long = 0xFF64748BL,
    val widthDp: Float = 0.8f,
    val isDouble: Boolean = false
)

data class WordParagraphBorders(
    val top: WordBorderSpec? = null,
    val bottom: WordBorderSpec? = null,
    val left: WordBorderSpec? = null,
    val right: WordBorderSpec? = null
) {
    val hasAny: Boolean get() = top != null || bottom != null || left != null || right != null
}

data class WordPageLayout(
    val widthPt: Float = 595.28f,
    val heightPt: Float = 841.89f,
    val marginTopPt: Float = 54f,
    val marginBottomPt: Float = 54f,
    val marginLeftPt: Float = 56f,
    val marginRightPt: Float = 56f,
    val isLandscape: Boolean = false,
    val columnCount: Int = 1
)

data class WordComment(
    val id: String,
    val author: String = "Reviewer",
    val date: String = "",
    val text: String = ""
)

data class WordNote(
    val id: String,
    val displayNumber: Int,
    val text: String,
    val isEndnote: Boolean = false
)

data class WordTableCell(
    val paragraphs: List<WordParagraph> = emptyList(),
    val gridSpan: Int = 1,
    val vMergeContinue: Boolean = false,
    val bgArgb: Long? = null,
    val borderTop: Boolean = true,
    val borderBottom: Boolean = true,
    val borderLeft: Boolean = true,
    val borderRight: Boolean = true,
    val borderColorArgb: Long? = null,
    val vAlign: ExcelVAlign = ExcelVAlign.TOP,
    val borderTopWidthDp: Float = 0.8f,
    val borderBottomWidthDp: Float = 0.8f,
    val borderLeftWidthDp: Float = 0.8f,
    val borderRightWidthDp: Float = 0.8f,
    val widthDp: Float? = null
)

data class WordTableRow(
    val cells: List<WordTableCell> = emptyList(),
    val isHeader: Boolean = false,
    val minHeightDp: Float? = null
)

sealed interface WordMediaElement {
    data class ImageBlock(
        val imageBytes: ByteArray,
        val mediaPath: String,
        val widthDp: Float?,
        val heightDp: Float?,
        val align: WordAlign = WordAlign.LEFT,
        val rotationDeg: Float = 0f,
        val name: String = "Image",
        val cropLeftFraction: Float = 0f,
        val cropTopFraction: Float = 0f,
        val cropRightFraction: Float = 0f,
        val cropBottomFraction: Float = 0f,
        val isFloating: Boolean = false
    ) : WordMediaElement

    data class ShapeBlock(
        val shape: ExcelDrawingItem.ShapeDrawing,
        val widthDp: Float,
        val heightDp: Float,
        val align: WordAlign = WordAlign.LEFT
    ) : WordMediaElement

    data class ChartBlock(
        val chart: ExcelDrawingItem.ChartDrawing,
        val widthDp: Float,
        val heightDp: Float,
        val align: WordAlign = WordAlign.CENTER
    ) : WordMediaElement

    data class TableBlock(
        val rows: List<WordTableRow>,
        val colWidthsDp: List<Float>,
        val borderColorArgb: Long = 0xFF94A3B8L,
        val isRtl: Boolean = false
    ) : WordMediaElement

    data object PageBreakBlock : WordMediaElement
}

data class DocxParagraphStyleSpec(
    val styleId: String,
    val basedOn: String? = null,
    val name: String = "",
    val fontName: String? = null,
    val fontSizePt: Float? = null,
    val isBold: Boolean? = null,
    val isItalic: Boolean? = null,
    val isUnderline: Boolean? = null,
    val isStrike: Boolean? = null,
    val isAllCaps: Boolean? = null,
    val isSmallCaps: Boolean? = null,
    val textColorArgb: Long? = null,
    val highlightArgb: Long? = null,
    val vertAlign: WordVertAlign? = null,
    val isRtlRun: Boolean? = null,
    val align: WordAlign? = null,
    val isBidi: Boolean? = null,
    val spaceBeforeDp: Float? = null,
    val spaceAfterDp: Float? = null,
    val lineSpacingMultiplier: Float? = null,
    val indentLeftDp: Float? = null,
    val indentRightDp: Float? = null,
    val firstLineIndentDp: Float? = null,
    val bgArgb: Long? = null,
    val borders: WordParagraphBorders? = null,
    val headingLevel: Int = 0,
    val numId: Int? = null,
    val listLevel: Int? = null
)

data class DocxRichStyleInfo(
    val defaultFont: String? = null,
    val styleFonts: Map<String, String> = emptyMap(),
    val styleSizesPt: Map<String, Float> = emptyMap(),
    val styleBold: Set<String> = emptySet(),
    val styleColorsArgb: Map<String, Long> = emptyMap(),
    val styleHeadings: Set<String> = emptySet(),
    val defaultSizePt: Float? = null,
    val resolvedStyles: Map<String, DocxParagraphStyleSpec> = emptyMap(),
    val defaultStyle: DocxParagraphStyleSpec = DocxParagraphStyleSpec(styleId = "__default__"),
    val tableDefaultBorderColorArgb: Map<String, Long> = emptyMap(),
    val tableDefaultHeaderBgArgb: Map<String, Long> = emptyMap()
)

data class DocxNumberingLevel(
    val level: Int,
    val numFmt: String = "bullet",
    val lvlText: String = "•",
    val start: Int = 1,
    val indentLeftDp: Float = 0f,
    val hangingIndentDp: Float = 0f
)

data class DocxNumberingInfo(
    val abstractLevels: Map<Int, Map<Int, DocxNumberingLevel>> = emptyMap(),
    val numToAbstractId: Map<Int, Int> = emptyMap(),
    val numStartOverrides: Map<Pair<Int, Int>, Int> = emptyMap()
) {
    fun resolveLevel(numId: Int, ilvl: Int): DocxNumberingLevel? {
        val absId = numToAbstractId[numId] ?: return null
        val lvls = abstractLevels[absId] ?: return null
        val base = lvls[ilvl] ?: lvls[0] ?: return null
        val overrideStart = numStartOverrides[numId to ilvl]
        return if (overrideStart != null) base.copy(start = overrideStart) else base
    }
}

object WordVisualParser {

    private fun twipsToDp(twips: Long): Float = (twips / 15.0).toFloat()
    private fun twipsToPt(twips: Long): Float = (twips / 20.0).toFloat()

    /**
     * Parses word/styles.xml with FULL docDefaults + basedOn inheritance chain resolution
     * (cycle-safe), Heading 1–9, Title, Subtitle, custom paragraph/character/table styles.
     */
    fun parseDocxRichStyles(
        inputStream: InputStream,
        themeColors: List<Long> = ExcelVisualParser.DEFAULT_THEME_COLORS
    ): DocxRichStyleInfo {
        val doc = ExcelVisualParser.parseDocumentSafe(inputStream) ?: return DocxRichStyleInfo()
        val root = doc.documentElement ?: return DocxRichStyleInfo()

        var defaultSpec = DocxParagraphStyleSpec(styleId = "__default__", fontSizePt = 11f)
        findFirstChild(root, "docDefaults")?.let { dd ->
            val rPrDefault = findFirstChild(dd, "rPrDefault")?.let { findFirstChild(it, "rPr") }
            val pPrDefault = findFirstChild(dd, "pPrDefault")?.let { findFirstChild(it, "pPr") }
            defaultSpec = mergeStyleSpecs(
                base = defaultSpec,
                overlay = extractStyleSpecProps(
                    styleId = "__default__",
                    name = "",
                    basedOn = null,
                    pPr = pPrDefault,
                    rPr = rPrDefault,
                    themeColors = themeColors
                )
            )
        }

        val rawStyles = LinkedHashMap<String, DocxParagraphStyleSpec>()
        val tableBorderCols = mutableMapOf<String, Long>()
        val tableHeaderBgs = mutableMapOf<String, Long>()

        for (styleEl in childElements(root, "style")) {
            val id = attrLocal(styleEl, "styleId").ifBlank { continue }
            val type = attrLocal(styleEl, "type").lowercase()
            val nameVal = findFirstChild(styleEl, "name")?.let { attrLocal(it, "val") }.orEmpty()
            val basedOn = findFirstChild(styleEl, "basedOn")?.let { attrLocal(it, "val") }?.takeIf { it.isNotBlank() }

            if (type == "table") {
                val tblPr = findFirstChild(styleEl, "tblPr")
                val tblBorders = tblPr?.let { findFirstChild(it, "tblBorders") }
                tblBorders?.let { tb ->
                    listOf("top", "bottom", "left", "right", "insideH", "insideV").firstNotNullOfOrNull { side ->
                        findFirstChild(tb, side)?.let { s ->
                            val v = attrLocal(s, "val")
                            if (v != "none" && v != "nil") ExcelVisualParser.parseHexArgb(attrLocal(s, "color")) else null
                        }
                    }?.let { tableBorderCols[id] = it }
                }
                for (tblStylePr in childElements(styleEl, "tblStylePr")) {
                    if (attrLocal(tblStylePr, "type").equals("firstRow", true)) {
                        findFirstChild(tblStylePr, "tcPr")?.let { tcPr ->
                            findFirstChild(tcPr, "shd")?.let { shd ->
                                val fill = attrLocal(shd, "fill")
                                if (fill.isNotBlank() && !fill.equals("auto", true) && !fill.equals("FFFFFF", true)) {
                                    ExcelVisualParser.parseHexArgb(fill)?.let { tableHeaderBgs[id] = it }
                                }
                            }
                        }
                    }
                }
            }

            val pPr = findFirstChild(styleEl, "pPr")
            val rPr = findFirstChild(styleEl, "rPr")
            rawStyles[id] = extractStyleSpecProps(
                styleId = id,
                name = nameVal,
                basedOn = basedOn,
                pPr = pPr,
                rPr = rPr,
                themeColors = themeColors
            )
        }

        // Resolve basedOn inheritance recursively with cycle guard
        val resolvedCache = LinkedHashMap<String, DocxParagraphStyleSpec>()
        fun resolveStyle(id: String, visiting: MutableSet<String>): DocxParagraphStyleSpec {
            resolvedCache[id]?.let { return it }
            val raw = rawStyles[id] ?: return defaultSpec
            if (!visiting.add(id)) return mergeStyleSpecs(defaultSpec, raw)
            val parent = raw.basedOn?.let { resolveStyle(it, visiting) } ?: defaultSpec
            visiting.remove(id)
            val merged = mergeStyleSpecs(parent, raw).copy(styleId = id, name = raw.name, basedOn = raw.basedOn)
            resolvedCache[id] = merged
            return merged
        }
        for (id in rawStyles.keys) {
            resolveStyle(id, mutableSetOf())
        }

        // Legacy flat maps kept for backwards compatibility
        val styleFonts = mutableMapOf<String, String>()
        val styleSizes = mutableMapOf<String, Float>()
        val styleBold = mutableSetOf<String>()
        val styleColors = mutableMapOf<String, Long>()
        val styleHeadings = mutableSetOf<String>()

        for ((id, spec) in resolvedCache) {
            spec.fontName?.let { styleFonts[id] = it }
            spec.fontSizePt?.let { styleSizes[id] = it }
            if (spec.isBold == true) styleBold.add(id)
            spec.textColorArgb?.let { styleColors[id] = it }
            if (spec.headingLevel in 1..9) styleHeadings.add(id)
        }

        return DocxRichStyleInfo(
            defaultFont = defaultSpec.fontName,
            styleFonts = styleFonts,
            styleSizesPt = styleSizes,
            styleBold = styleBold,
            styleColorsArgb = styleColors,
            styleHeadings = styleHeadings,
            defaultSizePt = defaultSpec.fontSizePt,
            resolvedStyles = resolvedCache,
            defaultStyle = defaultSpec,
            tableDefaultBorderColorArgb = tableBorderCols,
            tableDefaultHeaderBgArgb = tableHeaderBgs
        )
    }

    private fun extractStyleSpecProps(
        styleId: String,
        name: String,
        basedOn: String?,
        pPr: Element?,
        rPr: Element?,
        themeColors: List<Long>
    ): DocxParagraphStyleSpec {
        val headingLevel = detectHeadingLevel(styleId, name, pPr)
        val numPr = pPr?.let { findFirstChild(it, "numPr") }
        val ind = pPr?.let { findFirstChild(it, "ind") }
        val spacing = pPr?.let { findFirstChild(it, "spacing") }
        val align = pPr?.let { findFirstChild(it, "jc") }?.let { parseAlign(attrLocal(it, "val")) }
        val isBidi = pPr?.let { el -> findFirstChild(el, "bidi")?.let { isToggleElementOn(it) } }
        val bg = pPr?.let { findFirstChild(it, "shd") }?.let { parseShadingColor(it) }
        val borders = pPr?.let { findFirstChild(it, "pBdr") }?.let { parseParagraphBorders(it, themeColors) }

        val firstLineDp = ind?.let { el ->
            when {
                attrLocal(el, "hanging").toLongOrNull() != null -> -twipsToDp(attrLocal(el, "hanging").toLong()).coerceIn(0f, 64f)
                attrLocal(el, "firstLine").toLongOrNull() != null -> twipsToDp(attrLocal(el, "firstLine").toLong()).coerceIn(0f, 64f)
                else -> null
            }
        }

        val fontName = rPr?.let { findFirstChild(it, "rFonts") }?.let { extractRFonts(it) }
        val sizePt = rPr?.let { parseRunSizePt(it) }
        val isBold = rPr?.let {
            if (findFirstChild(it, "b") != null) hasToggleOn(it, "b")
            else if (findFirstChild(it, "bCs") != null) hasToggleOn(it, "bCs")
            else null
        }
        val isItalic = rPr?.let {
            if (findFirstChild(it, "i") != null) hasToggleOn(it, "i")
            else if (findFirstChild(it, "iCs") != null) hasToggleOn(it, "iCs")
            else null
        }
        val isUnderline = rPr?.let { el ->
            findFirstChild(el, "u")?.let { u ->
                val v = attrLocal(u, "val")
                v.isBlank() || (!v.equals("none", true) && !v.equals("false", true))
            }
        }
        val isStrike = rPr?.let {
            if (findFirstChild(it, "strike") != null) hasToggleOn(it, "strike")
            else if (findFirstChild(it, "dstrike") != null) hasToggleOn(it, "dstrike")
            else null
        }
        val isAllCaps = rPr?.let { if (findFirstChild(it, "caps") != null) hasToggleOn(it, "caps") else null }
        val isSmallCaps = rPr?.let { if (findFirstChild(it, "smallCaps") != null) hasToggleOn(it, "smallCaps") else null }
        val isRtlRun = rPr?.let { if (findFirstChild(it, "rtl") != null) hasToggleOn(it, "rtl") else null }
        val color = rPr?.let { findFirstChild(it, "color") }?.let { resolveWordColor(it, themeColors) }
        val highlight = rPr?.let { findFirstChild(it, "highlight") }?.let { mapWordHighlightColor(attrLocal(it, "val")) }
            ?: rPr?.let { findFirstChild(it, "shd") }?.let { parseShadingColor(it) }
        val vertAlign = rPr?.let { findFirstChild(it, "vertAlign") }?.let {
            when (attrLocal(it, "val").lowercase()) {
                "superscript" -> WordVertAlign.SUPERSCRIPT
                "subscript" -> WordVertAlign.SUBSCRIPT
                else -> WordVertAlign.BASELINE
            }
        }

        return DocxParagraphStyleSpec(
            styleId = styleId,
            basedOn = basedOn,
            name = name,
            fontName = fontName,
            fontSizePt = sizePt,
            isBold = isBold,
            isItalic = isItalic,
            isUnderline = isUnderline,
            isStrike = isStrike,
            isAllCaps = isAllCaps,
            isSmallCaps = isSmallCaps,
            textColorArgb = color,
            highlightArgb = highlight,
            vertAlign = vertAlign,
            isRtlRun = isRtlRun,
            align = align,
            isBidi = isBidi,
            spaceBeforeDp = spacing?.let { attrLocal(it, "before").toLongOrNull()?.let { t -> twipsToDp(t).coerceIn(0f, 48f) } },
            spaceAfterDp = spacing?.let { attrLocal(it, "after").toLongOrNull()?.let { t -> twipsToDp(t).coerceIn(0f, 40f) } },
            lineSpacingMultiplier = spacing?.let { parseLineSpacingMultiplier(it, sizePt ?: 11f) },
            indentLeftDp = ind?.let { (attrLocal(it, "left").toLongOrNull() ?: attrLocal(it, "start").toLongOrNull())?.let { t -> twipsToDp(t).coerceIn(0f, 96f) } },
            indentRightDp = ind?.let { (attrLocal(it, "right").toLongOrNull() ?: attrLocal(it, "end").toLongOrNull())?.let { t -> twipsToDp(t).coerceIn(0f, 96f) } },
            firstLineIndentDp = firstLineDp,
            bgArgb = bg,
            borders = borders,
            headingLevel = headingLevel,
            numId = numPr?.let { findFirstChild(it, "numId") }?.let { attrLocal(it, "val").toIntOrNull() },
            listLevel = numPr?.let { findFirstChild(it, "ilvl") }?.let { attrLocal(it, "val").toIntOrNull() }
        )
    }

    private fun mergeStyleSpecs(base: DocxParagraphStyleSpec, overlay: DocxParagraphStyleSpec): DocxParagraphStyleSpec {
        return DocxParagraphStyleSpec(
            styleId = overlay.styleId,
            basedOn = overlay.basedOn,
            name = overlay.name.ifBlank { base.name },
            fontName = overlay.fontName ?: base.fontName,
            fontSizePt = overlay.fontSizePt ?: base.fontSizePt,
            isBold = overlay.isBold ?: base.isBold,
            isItalic = overlay.isItalic ?: base.isItalic,
            isUnderline = overlay.isUnderline ?: base.isUnderline,
            isStrike = overlay.isStrike ?: base.isStrike,
            isAllCaps = overlay.isAllCaps ?: base.isAllCaps,
            isSmallCaps = overlay.isSmallCaps ?: base.isSmallCaps,
            textColorArgb = overlay.textColorArgb ?: base.textColorArgb,
            highlightArgb = overlay.highlightArgb ?: base.highlightArgb,
            vertAlign = overlay.vertAlign ?: base.vertAlign,
            isRtlRun = overlay.isRtlRun ?: base.isRtlRun,
            align = overlay.align ?: base.align,
            isBidi = overlay.isBidi ?: base.isBidi,
            spaceBeforeDp = overlay.spaceBeforeDp ?: base.spaceBeforeDp,
            spaceAfterDp = overlay.spaceAfterDp ?: base.spaceAfterDp,
            lineSpacingMultiplier = overlay.lineSpacingMultiplier ?: base.lineSpacingMultiplier,
            indentLeftDp = overlay.indentLeftDp ?: base.indentLeftDp,
            indentRightDp = overlay.indentRightDp ?: base.indentRightDp,
            firstLineIndentDp = overlay.firstLineIndentDp ?: base.firstLineIndentDp,
            bgArgb = overlay.bgArgb ?: base.bgArgb,
            borders = overlay.borders ?: base.borders,
            headingLevel = if (overlay.headingLevel in 1..9) overlay.headingLevel else base.headingLevel,
            numId = overlay.numId ?: base.numId,
            listLevel = overlay.listLevel ?: base.listLevel
        )
    }

    private fun detectHeadingLevel(styleId: String, name: String, pPr: Element?): Int {
        val outlineLvl = pPr?.let { findFirstChild(it, "outlineLvl") }?.let { attrLocal(it, "val").toIntOrNull() }
        if (outlineLvl != null && outlineLvl in 0..8) return outlineLvl + 1
        val titleCandidate = "$styleId $name"
        if (styleId.equals("Title", true) || name.equals("Title", true)) return 1
        if (styleId.equals("Subtitle", true) || name.equals("Subtitle", true)) return 2
        val match = Regex("heading\\s*([1-9])", RegexOption.IGNORE_CASE).find(titleCandidate)
        if (match != null) return match.groupValues[1].toIntOrNull() ?: 1
        if (styleId.contains("Heading", true) || name.contains("Heading", true)) return 1
        return 0
    }

    /**
     * Parses word/numbering.xml for multi-level bullets & numbered list formats (decimal, roman, alpha, bullet).
     */
    fun parseDocxNumbering(inputStream: InputStream): DocxNumberingInfo {
        val doc = ExcelVisualParser.parseDocumentSafe(inputStream) ?: return DocxNumberingInfo()
        val root = doc.documentElement ?: return DocxNumberingInfo()

        val abstractLevels = mutableMapOf<Int, Map<Int, DocxNumberingLevel>>()
        for (absEl in childElements(root, "abstractNum")) {
            val absId = attrLocal(absEl, "abstractNumId").toIntOrNull() ?: continue
            val lvls = mutableMapOf<Int, DocxNumberingLevel>()
            for (lvlEl in childElements(absEl, "lvl")) {
                val ilvl = attrLocal(lvlEl, "ilvl").toIntOrNull() ?: continue
                val start = findFirstChild(lvlEl, "start")?.let { attrLocal(it, "val").toIntOrNull() } ?: 1
                val numFmt = findFirstChild(lvlEl, "numFmt")?.let { attrLocal(it, "val") }.orEmpty().ifBlank { "bullet" }
                val lvlText = findFirstChild(lvlEl, "lvlText")?.let { attrLocal(it, "val") }.orEmpty()
                    .ifBlank { if (numFmt.equals("bullet", true)) "•" else "%${ilvl + 1}." }
                val ind = findFirstChild(lvlEl, "pPr")?.let { findFirstChild(it, "ind") }
                val indLeft = ind?.let { (attrLocal(it, "left").toLongOrNull() ?: attrLocal(it, "start").toLongOrNull())?.let { t -> twipsToDp(t).coerceIn(0f, 96f) } }
                    ?: (18f + ilvl * 16f)
                val hanging = ind?.let { attrLocal(it, "hanging").toLongOrNull()?.let { t -> twipsToDp(t).coerceIn(0f, 40f) } } ?: 12f
                lvls[ilvl] = DocxNumberingLevel(
                    level = ilvl,
                    numFmt = numFmt,
                    lvlText = lvlText,
                    start = start,
                    indentLeftDp = indLeft,
                    hangingIndentDp = hanging
                )
            }
            if (lvls.isNotEmpty()) abstractLevels[absId] = lvls
        }

        val numToAbstract = mutableMapOf<Int, Int>()
        val startOverrides = mutableMapOf<Pair<Int, Int>, Int>()
        for (numEl in childElements(root, "num")) {
            val numId = attrLocal(numEl, "numId").toIntOrNull() ?: continue
            val absId = findFirstChild(numEl, "abstractNumId")?.let { attrLocal(it, "val").toIntOrNull() } ?: continue
            numToAbstract[numId] = absId
            for (ovr in childElements(numEl, "lvlOverride")) {
                val ilvl = attrLocal(ovr, "ilvl").toIntOrNull() ?: continue
                findFirstChild(ovr, "startOverride")?.let { so ->
                    attrLocal(so, "val").toIntOrNull()?.let { startOverrides[numId to ilvl] = it }
                }
            }
        }
        return DocxNumberingInfo(abstractLevels, numToAbstract, startOverrides)
    }

    /**
     * Parses word/comments.xml into structured WordComment entries.
     */
    fun parseCommentsXml(inputStream: InputStream): List<WordComment> {
        val doc = ExcelVisualParser.parseDocumentSafe(inputStream) ?: return emptyList()
        val root = doc.documentElement ?: return emptyList()
        val out = mutableListOf<WordComment>()
        for (cEl in childElements(root, "comment")) {
            val id = attrLocal(cEl, "id").ifBlank { continue }
            val author = attrLocal(cEl, "author").ifBlank { "Reviewer" }
            val date = attrLocal(cEl, "date")
            val text = childElements(cEl, "p").joinToString("\n") { p ->
                extractAllTagTexts(p, "t").joinToString("")
            }.trim()
            if (text.isNotEmpty()) {
                out.add(WordComment(id = id, author = author, date = date, text = text))
            }
        }
        return out
    }

    /**
     * Parses word/footnotes.xml or word/endnotes.xml (skipping XML separators id <= 0).
     */
    fun parseNotesXml(inputStream: InputStream, isEndnote: Boolean): List<WordNote> {
        val doc = ExcelVisualParser.parseDocumentSafe(inputStream) ?: return emptyList()
        val root = doc.documentElement ?: return emptyList()
        val tag = if (isEndnote) "endnote" else "footnote"
        val out = mutableListOf<WordNote>()
        var counter = 1
        for (el in childElements(root, tag)) {
            val id = attrLocal(el, "id").ifBlank { continue }
            val idNum = id.toIntOrNull()
            val noteType = attrLocal(el, "type").lowercase()
            if (noteType == "separator" || noteType == "continuationseparator" || (idNum != null && idNum <= 0)) {
                continue
            }
            val text = childElements(el, "p").joinToString(" ") { p ->
                extractAllTagTexts(p, "t").joinToString("")
            }.trim()
            if (text.isNotEmpty()) {
                out.add(WordNote(id = id, displayNumber = counter++, text = text, isEndnote = isEndnote))
            }
        }
        return out
    }

    /**
     * Extracts document section layout (page size, margins, orientation, columns) from <w:sectPr>.
     */
    fun parseSectPr(sectPr: Element): WordPageLayout {
        val pgSz = findFirstChild(sectPr, "pgSz")
        val pgMar = findFirstChild(sectPr, "pgMar")
        val cols = findFirstChild(sectPr, "cols")
        val wPt = pgSz?.let { attrLocal(it, "w").toLongOrNull()?.let { t -> twipsToPt(t) } }?.coerceIn(200f, 1600f) ?: 595.28f
        val hPt = pgSz?.let { attrLocal(it, "h").toLongOrNull()?.let { t -> twipsToPt(t) } }?.coerceIn(200f, 2000f) ?: 841.89f
        val isLand = pgSz?.let { attrLocal(it, "orient").equals("landscape", true) } == true || wPt > hPt + 10f
        return WordPageLayout(
            widthPt = wPt,
            heightPt = hPt,
            marginTopPt = pgMar?.let { attrLocal(it, "top").toLongOrNull()?.let { t -> twipsToPt(t).coerceIn(12f, 180f) } } ?: 54f,
            marginBottomPt = pgMar?.let { attrLocal(it, "bottom").toLongOrNull()?.let { t -> twipsToPt(t).coerceIn(12f, 180f) } } ?: 54f,
            marginLeftPt = pgMar?.let { attrLocal(it, "left").toLongOrNull()?.let { t -> twipsToPt(t).coerceIn(12f, 180f) } } ?: 56f,
            marginRightPt = pgMar?.let { attrLocal(it, "right").toLongOrNull()?.let { t -> twipsToPt(t).coerceIn(12f, 180f) } } ?: 56f,
            isLandscape = isLand,
            columnCount = cols?.let { attrLocal(it, "num").toIntOrNull()?.coerceIn(1, 4) } ?: 1
        )
    }

    /**
     * Parses a WordprocessingML root element (word/document.xml body, header*.xml, or footer*.xml)
     * preserving full style inheritance, numbering.xml lists, run/paragraph formatting, inline/anchored/VML
     * images with crops, textboxes, charts, tables (widths, merged cells, nested tables), hyperlinks,
     * footnote/endnote refs, tracked changes (final text), comment refs, fields/page numbers, and RTL.
     */
    fun parseWordPart(
        inputStream: InputStream,
        partRels: Map<String, String>,
        styleInfo: DocxRichStyleInfo,
        themeColors: List<Long>,
        loadZipBytes: (String) -> ByteArray?,
        isHeaderOrFooter: Boolean = false,
        numberingInfo: DocxNumberingInfo = DocxNumberingInfo(),
        hyperlinkTargets: Map<String, String> = emptyMap(),
        footnoteNumbers: Map<String, Int> = emptyMap(),
        endnoteNumbers: Map<String, Int> = emptyMap(),
        onPageLayoutFound: ((WordPageLayout) -> Unit)? = null
    ): List<WordParagraph> {
        val doc = ExcelVisualParser.parseDocumentSafe(inputStream) ?: return emptyList()
        val root = doc.documentElement ?: return emptyList()
        val body = findFirstChild(root, "body") ?: root
        findFirstChild(body, "sectPr")?.let { onPageLayoutFound?.invoke(parseSectPr(it)) }
        val out = mutableListOf<WordParagraph>()
        val listCounters = HashMap<Pair<Int, Int>, Int>()
        collectBodyChildren(
            container = body,
            partRels = partRels,
            styleInfo = styleInfo,
            themeColors = themeColors,
            loadZipBytes = loadZipBytes,
            isHeaderOrFooter = isHeaderOrFooter,
            numberingInfo = numberingInfo,
            hyperlinkTargets = hyperlinkTargets,
            footnoteNumbers = footnoteNumbers,
            endnoteNumbers = endnoteNumbers,
            listCounters = listCounters,
            onPageLayoutFound = onPageLayoutFound,
            out = out
        )
        return out
    }

    private fun collectBodyChildren(
        container: Element,
        partRels: Map<String, String>,
        styleInfo: DocxRichStyleInfo,
        themeColors: List<Long>,
        loadZipBytes: (String) -> ByteArray?,
        isHeaderOrFooter: Boolean,
        numberingInfo: DocxNumberingInfo,
        hyperlinkTargets: Map<String, String>,
        footnoteNumbers: Map<String, Int>,
        endnoteNumbers: Map<String, Int>,
        listCounters: MutableMap<Pair<Int, Int>, Int>,
        onPageLayoutFound: ((WordPageLayout) -> Unit)?,
        out: MutableList<WordParagraph>
    ) {
        for (child in directElementChildren(container)) {
            when (localName(child)) {
                "p" -> {
                    out.addAll(
                        parseParagraphElement(
                            pEl = child,
                            partRels = partRels,
                            styleInfo = styleInfo,
                            themeColors = themeColors,
                            loadZipBytes = loadZipBytes,
                            isHeaderOrFooter = isHeaderOrFooter,
                            numberingInfo = numberingInfo,
                            hyperlinkTargets = hyperlinkTargets,
                            footnoteNumbers = footnoteNumbers,
                            endnoteNumbers = endnoteNumbers,
                            listCounters = listCounters,
                            onPageLayoutFound = onPageLayoutFound
                        )
                    )
                }
                "tbl" -> {
                    parseTableElement(
                        tblEl = child,
                        partRels = partRels,
                        styleInfo = styleInfo,
                        themeColors = themeColors,
                        loadZipBytes = loadZipBytes,
                        numberingInfo = numberingInfo,
                        hyperlinkTargets = hyperlinkTargets,
                        footnoteNumbers = footnoteNumbers,
                        endnoteNumbers = endnoteNumbers
                    )?.let { tableBlock ->
                        val searchable = tableBlock.rows.joinToString("\n") { row ->
                            row.cells.filter { !it.vMergeContinue }
                                .joinToString(" | ") { cell ->
                                    cell.paragraphs.joinToString(" ") { it.text }.trim()
                                }
                        }.trim()
                        out.add(
                            WordParagraph(
                                text = searchable,
                                detectedFont = AppFonts.detectFontForText(
                                    text = searchable,
                                    isKrutiLikely = KrutiDevConverter.isLikelyKrutiDev(searchable)
                                ),
                                mediaElements = listOf(tableBlock),
                                isHeaderOrFooter = isHeaderOrFooter,
                                isRtl = tableBlock.isRtl
                            )
                        )
                    }
                }
                "sdt" -> {
                    findFirstChild(child, "sdtContent")?.let { sdtContent ->
                        collectBodyChildren(
                            container = sdtContent,
                            partRels = partRels,
                            styleInfo = styleInfo,
                            themeColors = themeColors,
                            loadZipBytes = loadZipBytes,
                            isHeaderOrFooter = isHeaderOrFooter,
                            numberingInfo = numberingInfo,
                            hyperlinkTargets = hyperlinkTargets,
                            footnoteNumbers = footnoteNumbers,
                            endnoteNumbers = endnoteNumbers,
                            listCounters = listCounters,
                            onPageLayoutFound = onPageLayoutFound,
                            out = out
                        )
                    }
                }
            }
        }
    }

    private fun formatListPrefix(
        numId: Int,
        ilvl: Int,
        numberingInfo: DocxNumberingInfo,
        listCounters: MutableMap<Pair<Int, Int>, Int>
    ): Pair<String, Float>? {
        if (numId <= 0) return null
        val lvl = numberingInfo.resolveLevel(numId, ilvl)
        if (lvl != null) {
            // Reset deeper levels when a higher level advances
            listCounters.keys.removeAll { (n, l) -> n == numId && l > ilvl }
            if (lvl.numFmt.equals("none", true)) return null
            if (lvl.numFmt.equals("bullet", true)) {
                val glyph = lvl.lvlText.trim().take(2).ifBlank {
                    when (ilvl % 3) {
                        1 -> "○"
                        2 -> "▪"
                        else -> "•"
                    }
                }
                val safeGlyph = if (glyph.any { it.code in 0xF000..0xF8FF }) {
                    when (ilvl % 3) {
                        1 -> "○"
                        2 -> "▪"
                        else -> "•"
                    }
                } else glyph
                return "$safeGlyph " to lvl.indentLeftDp
            }
            val key = numId to ilvl
            val next = (listCounters[key] ?: (lvl.start - 1)) + 1
            listCounters[key] = next
            var formatted = lvl.lvlText
            for (k in 0..ilvl) {
                val kLvl = numberingInfo.resolveLevel(numId, k)
                val kVal = listCounters[numId to k] ?: (kLvl?.start ?: 1)
                val kFmt = kLvl?.numFmt ?: lvl.numFmt
                formatted = formatted.replace("%${k + 1}", formatNumberValue(kVal, kFmt))
            }
            if (!formatted.endsWith(" ")) formatted = "$formatted "
            return formatted to lvl.indentLeftDp
        }
        // Fallback when numbering.xml is missing
        return when (numId) {
            1 -> (when (ilvl % 3) { 1 -> "○ "; 2 -> "▪ "; else -> "• " }) to (18f + ilvl * 14f)
            2 -> {
                val key = numId to ilvl
                val next = (listCounters[key] ?: 0) + 1
                listCounters[key] = next
                "$next. " to (18f + ilvl * 14f)
            }
            else -> {
                val key = numId to ilvl
                val next = (listCounters[key] ?: 0) + 1
                listCounters[key] = next
                "$next. " to (18f + ilvl * 14f)
            }
        }
    }

    private fun formatNumberValue(value: Int, numFmt: String): String {
        return when (numFmt.lowercase()) {
            "lowerletter" -> toAlpha(value, false)
            "upperletter" -> toAlpha(value, true)
            "lowerroman" -> toRoman(value).lowercase()
            "upperroman" -> toRoman(value)
            "decimalzero" -> if (value in 0..9) "0$value" else value.toString()
            else -> value.toString()
        }
    }

    private fun toAlpha(n: Int, upper: Boolean): String {
        if (n <= 0) return n.toString()
        var x = n
        val sb = StringBuilder()
        while (x > 0) {
            x--
            val c = ((if (upper) 'A' else 'a').code + (x % 26)).toChar()
            sb.insert(0, c)
            x /= 26
        }
        return sb.toString()
    }

    private fun toRoman(num: Int): String {
        if (num <= 0 || num > 3999) return num.toString()
        val vals = intArrayOf(1000, 900, 500, 400, 100, 90, 50, 40, 10, 9, 5, 4, 1)
        val syms = arrayOf("M", "CM", "D", "CD", "C", "XC", "L", "XL", "X", "IX", "V", "IV", "I")
        var n = num
        val sb = StringBuilder()
        for (i in vals.indices) {
            while (n >= vals[i]) {
                n -= vals[i]
                sb.append(syms[i])
            }
        }
        return sb.toString()
    }

    private fun parseParagraphElement(
        pEl: Element,
        partRels: Map<String, String>,
        styleInfo: DocxRichStyleInfo,
        themeColors: List<Long>,
        loadZipBytes: (String) -> ByteArray?,
        isHeaderOrFooter: Boolean,
        numberingInfo: DocxNumberingInfo = DocxNumberingInfo(),
        hyperlinkTargets: Map<String, String> = emptyMap(),
        footnoteNumbers: Map<String, Int> = emptyMap(),
        endnoteNumbers: Map<String, Int> = emptyMap(),
        listCounters: MutableMap<Pair<Int, Int>, Int> = HashMap(),
        onPageLayoutFound: ((WordPageLayout) -> Unit)? = null
    ): List<WordParagraph> {
        val emitted = mutableListOf<WordParagraph>()
        val pPr = findFirstChild(pEl, "pPr")
        pPr?.let { findFirstChild(it, "sectPr") }?.let { sectEl ->
            onPageLayoutFound?.invoke(parseSectPr(sectEl))
        }

        val styleId = pPr?.let { findFirstChild(it, "pStyle") }?.let { attrLocal(it, "val") }?.takeIf { it.isNotBlank() }
        val resolvedStyle = styleId?.let { styleInfo.resolvedStyles[it] } ?: styleInfo.defaultStyle

        val numPr = pPr?.let { findFirstChild(it, "numPr") }
        val numId = numPr?.let { findFirstChild(it, "numId") }?.let { attrLocal(it, "val").toIntOrNull() }
            ?: resolvedStyle.numId
        val listLevel = numPr?.let { findFirstChild(it, "ilvl") }?.let { attrLocal(it, "val").toIntOrNull() }
            ?: resolvedStyle.listLevel ?: 0
        val listResolved = if (numId != null && numId > 0) {
            formatListPrefix(numId, listLevel, numberingInfo, listCounters)
        } else null
        val listPrefix = listResolved?.first

        val indEl = pPr?.let { findFirstChild(it, "ind") }
        val indentLeftDp = indEl?.let { (attrLocal(it, "left").toLongOrNull() ?: attrLocal(it, "start").toLongOrNull())?.let { t -> twipsToDp(t).coerceIn(0f, 96f) } }
            ?: listResolved?.second
            ?: resolvedStyle.indentLeftDp
            ?: 0f
        val indentRightDp = indEl?.let { (attrLocal(it, "right").toLongOrNull() ?: attrLocal(it, "end").toLongOrNull())?.let { t -> twipsToDp(t).coerceIn(0f, 96f) } }
            ?: resolvedStyle.indentRightDp
            ?: 0f
        val firstLineIndentDp = indEl?.let { el ->
            when {
                attrLocal(el, "hanging").toLongOrNull() != null -> -twipsToDp(attrLocal(el, "hanging").toLong()).coerceIn(0f, 64f)
                attrLocal(el, "firstLine").toLongOrNull() != null -> twipsToDp(attrLocal(el, "firstLine").toLong()).coerceIn(0f, 64f)
                else -> null
            }
        } ?: resolvedStyle.firstLineIndentDp ?: 0f

        val spacingEl = pPr?.let { findFirstChild(it, "spacing") }
        val pRPr = pPr?.let { findFirstChild(it, "rPr") }
        val paraDefaultSizePt = pRPr?.let { parseRunSizePt(it) } ?: resolvedStyle.fontSizePt ?: styleInfo.defaultSizePt ?: 11f
        val spaceBeforeDp = spacingEl?.let { attrLocal(it, "before").toLongOrNull()?.let { t -> twipsToDp(t).coerceIn(0f, 48f) } }
            ?: resolvedStyle.spaceBeforeDp ?: 0f
        val spaceAfterDp = spacingEl?.let { attrLocal(it, "after").toLongOrNull()?.let { t -> twipsToDp(t).coerceIn(0f, 40f) } }
            ?: resolvedStyle.spaceAfterDp ?: 0f
        val lineSpacingMultiplier = spacingEl?.let { parseLineSpacingMultiplier(it, paraDefaultSizePt) }
            ?: resolvedStyle.lineSpacingMultiplier ?: 1.18f

        val outlineLvl = pPr?.let { findFirstChild(it, "outlineLvl") }?.let { attrLocal(it, "val").toIntOrNull() }
        val headingLevel = when {
            outlineLvl != null && outlineLvl in 0..8 -> outlineLvl + 1
            resolvedStyle.headingLevel in 1..9 -> resolvedStyle.headingLevel
            styleId != null && (styleId.contains("Heading", true) || styleId.contains("Title", true)) ->
                detectHeadingLevel(styleId, "", pPr)
            else -> 0
        }
        val isHeading = headingLevel in 1..9
        val pageBreakBefore = pPr?.let { hasToggleOn(it, "pageBreakBefore") } == true

        val isBidi = pPr?.let { el ->
            findFirstChild(el, "bidi")?.let { isToggleElementOn(it) }
        } ?: (resolvedStyle.isBidi == true)
        val align = pPr?.let { findFirstChild(it, "jc") }?.let { parseAlign(attrLocal(it, "val")) }
            ?: resolvedStyle.align
            ?: if (isBidi) WordAlign.RIGHT else WordAlign.LEFT
        val paraBg = pPr?.let { findFirstChild(it, "shd") }?.let { parseShadingColor(it) } ?: resolvedStyle.bgArgb
        val paraBorders = pPr?.let { findFirstChild(it, "pBdr") }?.let { parseParagraphBorders(it, themeColors) }
            ?: resolvedStyle.borders

        val paraFontName = pRPr?.let { findFirstChild(it, "rFonts") }?.let { extractRFonts(it) }
            ?: resolvedStyle.fontName
            ?: styleInfo.defaultFont
        val paraDefaultBold = when {
            pRPr != null && findFirstChild(pRPr, "b") != null -> hasToggleOn(pRPr, "b")
            pRPr != null && findFirstChild(pRPr, "bCs") != null -> hasToggleOn(pRPr, "bCs")
            else -> resolvedStyle.isBold == true
        }
        val paraDefaultItalic = when {
            pRPr != null && findFirstChild(pRPr, "i") != null -> hasToggleOn(pRPr, "i")
            pRPr != null && findFirstChild(pRPr, "iCs") != null -> hasToggleOn(pRPr, "iCs")
            else -> resolvedStyle.isItalic == true
        }
        val paraDefaultColor = pRPr?.let { findFirstChild(it, "color") }?.let { resolveWordColor(it, themeColors) }
            ?: resolvedStyle.textColorArgb
        val paraDefaultHighlight = pRPr?.let { findFirstChild(it, "highlight") }?.let { mapWordHighlightColor(attrLocal(it, "val")) }
            ?: resolvedStyle.highlightArgb

        val runs = mutableListOf<WordRun>()
        val mediaItems = mutableListOf<WordMediaElement>()
        val commentIds = linkedSetOf<String>()
        var hasPageBreak = false
        var activeFieldInstr = StringBuilder()
        var inFieldInstr = false
        var inFieldResult = false

        fun processRunChildren(
            runContainer: Element,
            inheritedBold: Boolean,
            inheritedItalic: Boolean,
            hyperlinkUrl: String? = null
        ) {
            val insideHyperlink = hyperlinkUrl != null
            for (child in directElementChildren(runContainer)) {
                when (localName(child)) {
                    "commentRangeStart", "commentReference" -> {
                        attrLocal(child, "id").takeIf { it.isNotBlank() }?.let { commentIds.add(it) }
                    }
                    "del", "moveFrom" -> {
                        // Tracked changes: skip deleted/moved-from content so user sees final text
                    }
                    "fldSimple" -> {
                        val instr = attrLocal(child, "instr")
                        val resolvedField = resolveFieldInstruction(instr)
                        if (resolvedField != null) {
                            runs.add(
                                WordRun(
                                    text = resolvedField,
                                    isBold = inheritedBold,
                                    isItalic = inheritedItalic,
                                    fontName = paraFontName,
                                    detectedFont = AppFonts.detectFontForText(resolvedField, paraFontName),
                                    textColorArgb = paraDefaultColor,
                                    fontSizePt = paraDefaultSizePt
                                )
                            )
                        } else {
                            processRunChildren(child, inheritedBold, inheritedItalic, hyperlinkUrl)
                        }
                    }
                    "r" -> {
                        val rPr = findFirstChild(child, "rPr")
                        val rStyleId = rPr?.let { findFirstChild(it, "rStyle") }?.let { attrLocal(it, "val") }?.takeIf { it.isNotBlank() }
                        val charStyle = rStyleId?.let { styleInfo.resolvedStyles[it] }
                        val rFont = rPr?.let { findFirstChild(it, "rFonts") }?.let { extractRFonts(it) }
                            ?: charStyle?.fontName
                            ?: paraFontName
                        val rBold = when {
                            rPr != null && findFirstChild(rPr, "b") != null -> hasToggleOn(rPr, "b")
                            rPr != null && findFirstChild(rPr, "bCs") != null -> hasToggleOn(rPr, "bCs")
                            charStyle?.isBold != null -> charStyle.isBold
                            else -> inheritedBold
                        }
                        val rItalic = when {
                            rPr != null && findFirstChild(rPr, "i") != null -> hasToggleOn(rPr, "i")
                            rPr != null && findFirstChild(rPr, "iCs") != null -> hasToggleOn(rPr, "iCs")
                            charStyle?.isItalic != null -> charStyle.isItalic
                            else -> inheritedItalic
                        }
                        val uEl = rPr?.let { findFirstChild(it, "u") }
                        val uVal = uEl?.let { attrLocal(it, "val") }.orEmpty().lowercase()
                        val rUnderline = insideHyperlink || when {
                            uEl != null -> uVal.isBlank() || (uVal != "none" && uVal != "false")
                            else -> charStyle?.isUnderline == true || resolvedStyle.isUnderline == true
                        }
                        val rDoubleUnderline = uVal == "double"
                        val rStrike = when {
                            rPr != null && findFirstChild(rPr, "strike") != null -> hasToggleOn(rPr, "strike")
                            rPr != null && findFirstChild(rPr, "dstrike") != null -> hasToggleOn(rPr, "dstrike")
                            else -> charStyle?.isStrike == true || resolvedStyle.isStrike == true
                        }
                        val rAllCaps = when {
                            rPr != null && findFirstChild(rPr, "caps") != null -> hasToggleOn(rPr, "caps")
                            else -> charStyle?.isAllCaps == true || resolvedStyle.isAllCaps == true
                        }
                        val rSmallCaps = when {
                            rPr != null && findFirstChild(rPr, "smallCaps") != null -> hasToggleOn(rPr, "smallCaps")
                            else -> charStyle?.isSmallCaps == true || resolvedStyle.isSmallCaps == true
                        }
                        val rRtl = when {
                            rPr != null && findFirstChild(rPr, "rtl") != null -> hasToggleOn(rPr, "rtl")
                            else -> charStyle?.isRtlRun == true || isBidi
                        }
                        val rVertAlign = rPr?.let { findFirstChild(it, "vertAlign") }?.let {
                            when (attrLocal(it, "val").lowercase()) {
                                "superscript" -> WordVertAlign.SUPERSCRIPT
                                "subscript" -> WordVertAlign.SUBSCRIPT
                                else -> WordVertAlign.BASELINE
                            }
                        } ?: charStyle?.vertAlign ?: WordVertAlign.BASELINE
                        val rColor = rPr?.let { findFirstChild(it, "color") }?.let { resolveWordColor(it, themeColors) }
                            ?: charStyle?.textColorArgb
                            ?: if (insideHyperlink) 0xFF1D4ED8L else paraDefaultColor
                        val rHighlight = rPr?.let { findFirstChild(it, "highlight") }?.let { mapWordHighlightColor(attrLocal(it, "val")) }
                            ?: rPr?.let { findFirstChild(it, "shd") }?.let { parseShadingColor(it) }
                            ?: charStyle?.highlightArgb
                            ?: paraDefaultHighlight
                        val rSizePt = rPr?.let { parseRunSizePt(it) }
                            ?: charStyle?.fontSizePt
                            ?: paraDefaultSizePt

                        val runText = StringBuilder()
                        fun flushRunText(overrideVert: WordVertAlign = rVertAlign, overrideUrl: String? = hyperlinkUrl) {
                            if (runText.isNotEmpty()) {
                                val rawText = runText.toString()
                                runText.clear()
                                val t = if (rAllCaps) rawText.uppercase() else rawText
                                val detected = AppFonts.detectFontForText(
                                    text = t,
                                    declaredFontName = rFont,
                                    isKrutiLikely = KrutiDevConverter.isLikelyKrutiDev(t)
                                )
                                runs.add(
                                    WordRun(
                                        text = t,
                                        isBold = rBold,
                                        isItalic = rItalic,
                                        fontName = rFont,
                                        detectedFont = detected,
                                        isUnderline = rUnderline,
                                        isStrike = rStrike,
                                        textColorArgb = rColor,
                                        highlightArgb = rHighlight,
                                        fontSizePt = rSizePt,
                                        vertAlign = overrideVert,
                                        isDoubleUnderline = rDoubleUnderline,
                                        hyperlinkUrl = overrideUrl,
                                        isRtl = rRtl || containsRtlText(t),
                                        isAllCaps = rAllCaps,
                                        isSmallCaps = rSmallCaps
                                    )
                                )
                            }
                        }

                        for (rc in directElementChildren(child)) {
                            when (localName(rc)) {
                                "fldChar" -> {
                                    when (attrLocal(rc, "fldCharType").lowercase()) {
                                        "begin" -> {
                                            inFieldInstr = true
                                            inFieldResult = false
                                            activeFieldInstr.clear()
                                        }
                                        "separate" -> {
                                            inFieldInstr = false
                                            inFieldResult = true
                                        }
                                        "end" -> {
                                            if (inFieldInstr || (!inFieldResult && activeFieldInstr.isNotEmpty())) {
                                                resolveFieldInstruction(activeFieldInstr.toString())?.let { runText.append(it) }
                                            }
                                            inFieldInstr = false
                                            inFieldResult = false
                                            activeFieldInstr.clear()
                                        }
                                    }
                                }
                                "instrText" -> {
                                    if (inFieldInstr) {
                                        activeFieldInstr.append(rc.textContent.orEmpty())
                                    }
                                }
                                "t" -> {
                                    if (!inFieldInstr) {
                                        runText.append(rc.textContent.orEmpty())
                                    }
                                }
                                "tab" -> if (!inFieldInstr) runText.append("    ")
                                "br" -> {
                                    if (!inFieldInstr) {
                                        if (attrLocal(rc, "type").equals("page", true)) {
                                            hasPageBreak = true
                                        } else {
                                            runText.append('\n')
                                        }
                                    }
                                }
                                "footnoteReference" -> {
                                    flushRunText()
                                    val fnId = attrLocal(rc, "id")
                                    val num = footnoteNumbers[fnId] ?: fnId.toIntOrNull()
                                    if (num != null && num > 0) {
                                        runText.append(num.toString())
                                        flushRunText(overrideVert = WordVertAlign.SUPERSCRIPT)
                                    }
                                }
                                "endnoteReference" -> {
                                    flushRunText()
                                    val enId = attrLocal(rc, "id")
                                    val num = endnoteNumbers[enId] ?: enId.toIntOrNull()
                                    if (num != null && num > 0) {
                                        runText.append("[${num}]")
                                        flushRunText(overrideVert = WordVertAlign.SUPERSCRIPT)
                                    }
                                }
                                "commentReference" -> {
                                    attrLocal(rc, "id").takeIf { it.isNotBlank() }?.let { commentIds.add(it) }
                                }
                                "drawing" -> {
                                    flushRunText()
                                    parseDrawingElements(
                                        drawingEl = rc,
                                        align = align,
                                        partRels = partRels,
                                        styleInfo = styleInfo,
                                        themeColors = themeColors,
                                        loadZipBytes = loadZipBytes,
                                        outMedia = mediaItems
                                    )
                                }
                                "pict" -> {
                                    flushRunText()
                                    parseVmlPictElements(
                                        pictEl = rc,
                                        align = align,
                                        partRels = partRels,
                                        themeColors = themeColors,
                                        loadZipBytes = loadZipBytes,
                                        outMedia = mediaItems
                                    )
                                    val txbxNodes = rc.getElementsByTagName("*")
                                    for (ti in 0 until txbxNodes.length) {
                                        val tn = txbxNodes.item(ti) as? Element ?: continue
                                        if (localName(tn) == "txbxContent") {
                                            for (tp in childElements(tn, "p")) {
                                                val pText = extractAllTagTexts(tp, "t").joinToString("").trim()
                                                if (pText.isNotEmpty()) {
                                                    flushRunText()
                                                    runs.add(
                                                        WordRun(
                                                            text = if (runs.isEmpty()) pText else "\n$pText",
                                                            detectedFont = AppFonts.detectFontForText(pText, null, false)
                                                        )
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                                "AlternateContent" -> {
                                    flushRunText()
                                    val choice = findFirstChild(rc, "Choice")
                                    val fallback = findFirstChild(rc, "Fallback")
                                    val picked = choice ?: fallback
                                    if (picked != null) {
                                        processRunChildren(picked, rBold, rItalic, hyperlinkUrl)
                                        for (ac in directElementChildren(picked)) {
                                            if (localName(ac) == "drawing") {
                                                parseDrawingElements(ac, align, partRels, styleInfo, themeColors, loadZipBytes, mediaItems)
                                            } else if (localName(ac) == "pict") {
                                                parseVmlPictElements(ac, align, partRels, themeColors, loadZipBytes, mediaItems)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        flushRunText()
                    }
                    "hyperlink" -> {
                        val rId = attrLocal(child, "id")
                        val anchor = attrLocal(child, "anchor")
                        val targetUrl = hyperlinkTargets[rId]
                            ?: if (anchor.isNotBlank()) "#$anchor" else ""
                        processRunChildren(child, inheritedBold, inheritedItalic, hyperlinkUrl = targetUrl)
                    }
                    "ins", "moveTo", "smartTag" -> processRunChildren(child, inheritedBold, inheritedItalic, hyperlinkUrl)
                    "sdt" -> {
                        findFirstChild(child, "sdtContent")?.let {
                            processRunChildren(it, inheritedBold, inheritedItalic, hyperlinkUrl)
                        }
                    }
                }
            }
        }

        if (pageBreakBefore && !isHeaderOrFooter) {
            emitted.add(
                WordParagraph(
                    text = "",
                    mediaElements = listOf(WordMediaElement.PageBreakBlock),
                    isPageBreak = true
                )
            )
        }

        processRunChildren(pEl, paraDefaultBold, paraDefaultItalic)

        val fullText = runs.joinToString("") { it.text }.trim()
        val hasBorders = paraBorders?.hasAny == true
        if (fullText.isNotEmpty() || mediaItems.isNotEmpty() || hasBorders) {
            val isParaKruti = fullText.isNotEmpty() && KrutiDevConverter.isLikelyKrutiDev(fullText)
            val paraRawFont = paraFontName ?: runs.firstOrNull { !it.fontName.isNullOrBlank() }?.fontName
            val paraDetectedFont = AppFonts.detectFontForText(
                text = fullText,
                declaredFontName = paraRawFont,
                isKrutiLikely = isParaKruti
            )
            val normalizedRuns = if (paraDetectedFont == AppFonts.SupportedFont.KRUTI_DEV &&
                !AppFonts.containsDevanagariUnicode(fullText)
            ) {
                runs.map { run ->
                    if (run.detectedFont == AppFonts.SupportedFont.ENGLISH_OPEN_SANS && run.fontName == null) {
                        run.copy(detectedFont = AppFonts.SupportedFont.KRUTI_DEV)
                    } else run
                }
            } else {
                runs.toList()
            }
            val allBold = normalizedRuns.isNotEmpty() && normalizedRuns.all { it.isBold }
            val displayText = if (listPrefix != null && fullText.isNotEmpty() && !fullText.startsWith(listPrefix.trim())) {
                "$listPrefix$fullText"
            } else {
                fullText
            }
            val displayRuns = if (listPrefix != null && normalizedRuns.isNotEmpty() && !fullText.startsWith(listPrefix.trim())) {
                val first = normalizedRuns.first()
                listOf(
                    first.copy(
                        text = listPrefix,
                        isUnderline = false,
                        isDoubleUnderline = false,
                        hyperlinkUrl = null,
                        vertAlign = WordVertAlign.BASELINE
                    )
                ) + normalizedRuns
            } else {
                normalizedRuns
            }
            val isParaRtl = isBidi || containsRtlText(fullText)
            emitted.add(
                WordParagraph(
                    text = displayText,
                    isHeading = isHeading,
                    isBold = allBold || paraDefaultBold,
                    fontName = paraRawFont,
                    detectedFont = paraDetectedFont,
                    runs = displayRuns,
                    align = if (isParaRtl && align == WordAlign.LEFT) WordAlign.RIGHT else align,
                    bgArgb = paraBg,
                    borderBottomArgb = paraBorders?.bottom?.colorArgb,
                    mediaElements = mediaItems,
                    isHeaderOrFooter = isHeaderOrFooter,
                    indentLeftDp = indentLeftDp,
                    spaceBeforeDp = spaceBeforeDp,
                    spaceAfterDp = spaceAfterDp,
                    listPrefix = listPrefix,
                    headingLevel = headingLevel,
                    lineSpacingMultiplier = lineSpacingMultiplier,
                    indentRightDp = indentRightDp,
                    firstLineIndentDp = firstLineIndentDp,
                    borders = paraBorders,
                    isRtl = isParaRtl,
                    commentIds = commentIds.toList()
                )
            )
        }
        if (hasPageBreak && !isHeaderOrFooter) {
            emitted.add(
                WordParagraph(
                    text = "",
                    mediaElements = listOf(WordMediaElement.PageBreakBlock),
                    isPageBreak = true
                )
            )
        }
        return emitted
    }

    private fun resolveFieldInstruction(rawInstr: String): String? {
        val clean = rawInstr.trim().uppercase()
        return when {
            clean == "PAGE" || clean.startsWith("PAGE ") -> "1"
            clean == "NUMPAGES" || clean.startsWith("NUMPAGES ") -> "1"
            else -> null
        }
    }

    private fun parseDrawingElements(
        drawingEl: Element,
        align: WordAlign,
        partRels: Map<String, String>,
        styleInfo: DocxRichStyleInfo,
        themeColors: List<Long>,
        loadZipBytes: (String) -> ByteArray?,
        outMedia: MutableList<WordMediaElement>
    ) {
        for (wrapper in directElementChildren(drawingEl)) {
            val tag = localName(wrapper)
            if (tag != "inline" && tag != "anchor") continue
            val isFloating = tag == "anchor"
            val ext = findFirstChild(wrapper, "extent")
            val widthDp = ext?.let { attrLocal(it, "cx").toLongOrNull() }?.let { ExcelVisualParser.emuToDp(it) }?.coerceIn(16f, 900f)
            val heightDp = ext?.let { attrLocal(it, "cy").toLongOrNull() }?.let { ExcelVisualParser.emuToDp(it) }?.coerceIn(12f, 1200f)
            val anchorAlign = if (isFloating) {
                val posAlign = findFirstChild(wrapper, "positionH")?.let { findFirstChild(it, "align")?.textContent?.trim()?.lowercase() }
                when (posAlign) {
                    "center" -> WordAlign.CENTER
                    "right" -> WordAlign.RIGHT
                    "left" -> WordAlign.LEFT
                    else -> align
                }
            } else align
            collectGraphicNodes(wrapper, widthDp, heightDp, anchorAlign, isFloating, partRels, styleInfo, themeColors, loadZipBytes, outMedia)
        }
    }

    private fun collectGraphicNodes(
        node: Element,
        widthDp: Float?,
        heightDp: Float?,
        align: WordAlign,
        isFloating: Boolean,
        partRels: Map<String, String>,
        styleInfo: DocxRichStyleInfo,
        themeColors: List<Long>,
        loadZipBytes: (String) -> ByteArray?,
        outMedia: MutableList<WordMediaElement>
    ) {
        val all = node.getElementsByTagName("*")
        for (i in 0 until all.length) {
            val el = all.item(i) as? Element ?: continue
            when (localName(el)) {
                "pic" -> {
                    val blip = findFirstByLocalName(el, "blip") ?: continue
                    val rId = attrLocal(blip, "embed").ifBlank { attrLocal(blip, "link") }
                    val mediaPath = partRels[rId] ?: continue
                    val bytes = loadZipBytes(mediaPath) ?: continue
                    val xfrm = findFirstByLocalName(el, "xfrm")
                    val rot = (xfrm?.let { attrLocal(it, "rot").toFloatOrNull() } ?: 0f) / 60000f
                    val name = findFirstByLocalName(el, "cNvPr")?.let { attrLocal(it, "name") }.orEmpty().ifBlank { "Image" }
                    val srcRect = findFirstByLocalName(el, "srcRect")
                    val cropL = ((srcRect?.let { attrLocal(it, "l").toFloatOrNull() } ?: 0f) / 100000f).coerceIn(0f, 0.45f)
                    val cropT = ((srcRect?.let { attrLocal(it, "t").toFloatOrNull() } ?: 0f) / 100000f).coerceIn(0f, 0.45f)
                    val cropR = ((srcRect?.let { attrLocal(it, "r").toFloatOrNull() } ?: 0f) / 100000f).coerceIn(0f, 0.45f)
                    val cropB = ((srcRect?.let { attrLocal(it, "b").toFloatOrNull() } ?: 0f) / 100000f).coerceIn(0f, 0.45f)
                    outMedia.add(
                        WordMediaElement.ImageBlock(
                            imageBytes = bytes,
                            mediaPath = mediaPath,
                            widthDp = widthDp,
                            heightDp = heightDp,
                            align = align,
                            rotationDeg = rot,
                            name = name,
                            cropLeftFraction = cropL,
                            cropTopFraction = cropT,
                            cropRightFraction = cropR,
                            cropBottomFraction = cropB,
                            isFloating = isFloating
                        )
                    )
                }
                "wsp" -> {
                    val spPr = findFirstChild(el, "spPr")
                    val prst = spPr?.let { findFirstChild(it, "prstGeom") }?.let { attrLocal(it, "prst") }.orEmpty().ifBlank { "rect" }
                    val noFill = spPr?.let { findFirstChild(it, "noFill") != null } ?: false
                    val fillArgb = if (noFill) null else spPr?.let { findFirstChild(it, "solidFill") }?.let { resolveDrawingFillColor(it, themeColors) }
                    val ln = spPr?.let { findFirstChild(it, "ln") }
                    val lnNoFill = ln?.let { findFirstChild(it, "noFill") != null } ?: false
                    val strokeArgb = if (lnNoFill) null else ln?.let { findFirstChild(it, "solidFill") }?.let { resolveDrawingFillColor(it, themeColors) }
                    val strokeWidthPt = ((ln?.let { attrLocal(it, "w").toDoubleOrNull() } ?: 12700.0) / 12700.0).coerceIn(0.5, 8.0).toFloat()
                    val rot = (spPr?.let { findFirstChild(it, "xfrm") }?.let { attrLocal(it, "rot").toFloatOrNull() } ?: 0f) / 60000f

                    val textBuf = StringBuilder()
                    val txbx = findFirstByLocalName(el, "txbxContent")
                    if (txbx != null) {
                        for (t in directElementChildren(txbx)) {
                            if (localName(t) == "p") {
                                val pText = extractAllTagTexts(t, "t").joinToString("")
                                if (pText.isNotBlank()) {
                                    if (textBuf.isNotEmpty()) textBuf.append('\n')
                                    textBuf.append(pText)
                                }
                            }
                        }
                    } else {
                        findFirstChild(el, "txBody")?.let { tb ->
                            val t = extractAllTagTexts(tb, "t").joinToString(" ")
                            textBuf.append(t)
                        }
                    }
                    val shapeText = textBuf.toString().trim()
                    if (fillArgb != null || strokeArgb != null || shapeText.isNotEmpty() || prst != "rect") {
                        outMedia.add(
                            WordMediaElement.ShapeBlock(
                                shape = ExcelDrawingItem.ShapeDrawing(
                                    anchor = ExcelDrawingAnchor(),
                                    presetGeom = prst,
                                    text = shapeText,
                                    fillArgb = fillArgb,
                                    strokeArgb = strokeArgb ?: if (fillArgb == null) 0xFF475569L else null,
                                    strokeWidthPt = strokeWidthPt,
                                    rotationDeg = rot,
                                    name = "Shape"
                                ),
                                widthDp = widthDp ?: 180f,
                                heightDp = heightDp ?: if (shapeText.isNotEmpty()) 56f else 48f,
                                align = align
                            )
                        )
                    }
                }
                "chart" -> {
                    val rId = attrLocal(el, "id")
                    val chartPath = partRels[rId] ?: continue
                    val chartBytes = loadZipBytes(chartPath) ?: continue
                    ExcelVisualParser.parseChartXml(
                        ByteArrayInputStream(chartBytes),
                        ExcelDrawingAnchor(),
                        themeColors
                    )?.let { chart ->
                        outMedia.add(
                            WordMediaElement.ChartBlock(
                                chart = chart,
                                widthDp = widthDp ?: 320f,
                                heightDp = heightDp ?: 210f,
                                align = align
                            )
                        )
                    }
                }
            }
        }
    }

    private fun parseVmlPictElements(
        pictEl: Element,
        align: WordAlign,
        partRels: Map<String, String>,
        themeColors: List<Long>,
        loadZipBytes: (String) -> ByteArray?,
        outMedia: MutableList<WordMediaElement>
    ) {
        val all = pictEl.getElementsByTagName("*")
        for (i in 0 until all.length) {
            val el = all.item(i) as? Element ?: continue
            val tag = localName(el)
            if (tag == "imagedata") {
                val rId = attrLocal(el, "id").ifBlank { attrLocal(el, "href") }
                val mediaPath = partRels[rId] ?: continue
                val bytes = loadZipBytes(mediaPath) ?: continue
                val parentStyle = (el.parentNode as? Element)?.let { attrLocal(it, "style") }.orEmpty()
                val (wDp, hDp) = parseCssSizeDp(parentStyle)
                outMedia.add(
                    WordMediaElement.ImageBlock(
                        imageBytes = bytes,
                        mediaPath = mediaPath,
                        widthDp = wDp,
                        heightDp = hDp,
                        align = align,
                        name = "Image"
                    )
                )
            } else if (tag == "rect" || tag == "roundrect" || tag == "oval" || tag == "line" || tag == "shape") {
                if (findFirstByLocalName(el, "imagedata") != null) continue
                val style = attrLocal(el, "style")
                val (wDp, hDp) = parseCssSizeDp(style)
                val fillCol = parseVmlColor(attrLocal(el, "fillcolor"))
                val strokeCol = parseVmlColor(attrLocal(el, "strokecolor"))
                val preset = when (tag) {
                    "oval" -> "ellipse"
                    "roundrect" -> "roundRect"
                    "line" -> "line"
                    else -> "rect"
                }
                val txt = findFirstByLocalName(el, "txbxContent")?.let { txbx ->
                    childElements(txbx, "p").joinToString("\n") { p ->
                        extractAllTagTexts(p, "t").joinToString("")
                    }.trim()
                }.orEmpty()
                if (fillCol != null || strokeCol != null || txt.isNotEmpty() || preset == "line") {
                    outMedia.add(
                        WordMediaElement.ShapeBlock(
                            shape = ExcelDrawingItem.ShapeDrawing(
                                anchor = ExcelDrawingAnchor(),
                                presetGeom = preset,
                                text = txt,
                                fillArgb = fillCol,
                                strokeArgb = strokeCol ?: if (fillCol == null) 0xFF334155L else null,
                                name = "Shape"
                            ),
                            widthDp = wDp ?: 200f,
                            heightDp = hDp ?: if (preset == "line") 4f else 48f,
                            align = align
                        )
                    )
                }
            }
        }
    }

    private fun parseCssSizeDp(style: String): Pair<Float?, Float?> {
        fun extractDim(prop: String): Float? {
            val regex = Regex("$prop\\s*:\\s*([0-9.]+)(pt|px|in|cm)?", RegexOption.IGNORE_CASE)
            val m = regex.find(style) ?: return null
            val num = m.groupValues[1].toFloatOrNull() ?: return null
            return when (m.groupValues[2].lowercase()) {
                "in" -> (num * 96f).coerceIn(12f, 900f)
                "cm" -> (num * 37.8f).coerceIn(12f, 900f)
                "px" -> num.coerceIn(12f, 900f)
                else -> (num * 1.333f).coerceIn(12f, 900f)
            }
        }
        return extractDim("width") to extractDim("height")
    }

    private fun parseVmlColor(raw: String): Long? {
        val clean = raw.trim().lowercase()
        if (clean.isEmpty() || clean == "none" || clean == "white") return if (clean == "white") 0xFFFFFFFFL else null
        return ExcelVisualParser.parseHexArgb(clean) ?: when (clean) {
            "black" -> 0xFF000000L
            "red" -> 0xFFDC2626L
            "blue" -> 0xFF2563EBL
            "green" -> 0xFF16A34AL
            "yellow" -> 0xFFFACC15L
            "gray", "grey" -> 0xFF64748BL
            else -> null
        }
    }

    private fun parseTableElement(
        tblEl: Element,
        partRels: Map<String, String>,
        styleInfo: DocxRichStyleInfo,
        themeColors: List<Long>,
        loadZipBytes: (String) -> ByteArray?,
        numberingInfo: DocxNumberingInfo,
        hyperlinkTargets: Map<String, String>,
        footnoteNumbers: Map<String, Int>,
        endnoteNumbers: Map<String, Int>
    ): WordMediaElement.TableBlock? {
        val tblPr = findFirstChild(tblEl, "tblPr")
        val tblStyleId = tblPr?.let { findFirstChild(it, "tblStyle") }?.let { attrLocal(it, "val") }?.takeIf { it.isNotBlank() }
        val tblBorders = tblPr?.let { findFirstChild(it, "tblBorders") }
        val isRtlTable = tblPr?.let { findFirstChild(it, "bidiVisual")?.let { bv -> isToggleElementOn(bv) } } == true

        val defaultBorderColor = tblBorders?.let {
            listOf("top", "bottom", "left", "right", "insideH", "insideV").firstNotNullOfOrNull { side ->
                findFirstChild(it, side)?.let { s ->
                    val v = attrLocal(s, "val")
                    if (v != "none" && v != "nil") ExcelVisualParser.parseHexArgb(attrLocal(s, "color")) else null
                }
            }
        } ?: tblStyleId?.let { styleInfo.tableDefaultBorderColorArgb[it] } ?: 0xFFCBD5E1L
        val hasTblGridBorder = tblBorders?.let { tb ->
            listOf("top", "bottom", "left", "right", "insideH", "insideV").any { side ->
                val v = findFirstChild(tb, side)?.let { attrLocal(it, "val") }.orEmpty()
                v.isNotBlank() && v != "none" && v != "nil"
            }
        } ?: (tblStyleId != null && styleInfo.tableDefaultBorderColorArgb.containsKey(tblStyleId) || tblBorders == null)
        val styleHeaderBg = tblStyleId?.let { styleInfo.tableDefaultHeaderBgArgb[it] }

        val colWidths = mutableListOf<Float>()
        findFirstChild(tblEl, "tblGrid")?.let { grid ->
            for (gc in childElements(grid, "gridCol")) {
                val twips = attrLocal(gc, "w").toLongOrNull() ?: 1800L
                colWidths.add(twipsToDp(twips).coerceIn(32f, 440f))
            }
        }

        val rows = mutableListOf<WordTableRow>()
        val trElements = childElements(tblEl, "tr")
        for ((rowIdx, tr) in trElements.withIndex()) {
            val trPr = findFirstChild(tr, "trPr")
            val isHeader = trPr?.let { findFirstChild(it, "tblHeader") != null } == true
            val rowMinHeight = trPr?.let { findFirstChild(it, "trHeight") }?.let {
                attrLocal(it, "val").toLongOrNull()?.let { t -> twipsToDp(t).coerceIn(18f, 300f) }
            }
            val cells = mutableListOf<WordTableCell>()
            for (tc in childElements(tr, "tc")) {
                val tcPr = findFirstChild(tc, "tcPr")
                val gridSpan = tcPr?.let { findFirstChild(it, "gridSpan") }?.let { attrLocal(it, "val").toIntOrNull() }?.coerceAtLeast(1) ?: 1
                val vMergeEl = tcPr?.let { findFirstChild(it, "vMerge") }
                val vMergeContinue = vMergeEl != null && !attrLocal(vMergeEl, "val").equals("restart", true)
                val bgArgb = tcPr?.let { findFirstChild(it, "shd") }?.let { parseShadingColor(it) }
                    ?: if (rowIdx == 0 && styleHeaderBg != null) styleHeaderBg else null
                val tcW = tcPr?.let { findFirstChild(it, "tcW") }?.let { el ->
                    val type = attrLocal(el, "type").lowercase()
                    val raw = attrLocal(el, "w").toLongOrNull()
                    if (raw != null && (type.isBlank() || type == "dxa")) twipsToDp(raw).coerceIn(28f, 480f) else null
                }
                val vAlign = when (tcPr?.let { findFirstChild(it, "vAlign") }?.let { attrLocal(it, "val") }?.lowercase()) {
                    "center" -> ExcelVAlign.CENTER
                    "bottom" -> ExcelVAlign.BOTTOM
                    else -> ExcelVAlign.TOP
                }
                val tcBorders = tcPr?.let { findFirstChild(it, "tcBorders") }
                fun sideSpec(side: String): Pair<Boolean, Float> {
                    val s = tcBorders?.let { findFirstChild(it, side) }
                        ?: tblBorders?.let {
                            when (side) {
                                "top" -> if (rowIdx == 0) findFirstChild(it, "top") else findFirstChild(it, "insideH") ?: findFirstChild(it, "top")
                                "bottom" -> if (rowIdx == trElements.lastIndex) findFirstChild(it, "bottom") else findFirstChild(it, "insideH") ?: findFirstChild(it, "bottom")
                                else -> findFirstChild(it, side) ?: findFirstChild(it, "insideV")
                            }
                        }
                        ?: return hasTblGridBorder to 0.8f
                    val v = attrLocal(s, "val")
                    val visible = v.isNotBlank() && v != "none" && v != "nil"
                    val sz = ((attrLocal(s, "sz").toFloatOrNull() ?: 4f) / 6f).coerceIn(0.6f, 3.0f)
                    return visible to sz
                }
                val topB = sideSpec("top")
                val botB = sideSpec("bottom")
                val leftB = sideSpec("left")
                val rightB = sideSpec("right")
                val cellBorderCol = tcBorders?.let { b ->
                    listOf("top", "bottom", "left", "right").firstNotNullOfOrNull { side ->
                        findFirstChild(b, side)?.let { ExcelVisualParser.parseHexArgb(attrLocal(it, "color")) }
                    }
                } ?: defaultBorderColor

                val cellParas = mutableListOf<WordParagraph>()
                collectBodyChildren(
                    container = tc,
                    partRels = partRels,
                    styleInfo = styleInfo,
                    themeColors = themeColors,
                    loadZipBytes = loadZipBytes,
                    isHeaderOrFooter = false,
                    numberingInfo = numberingInfo,
                    hyperlinkTargets = hyperlinkTargets,
                    footnoteNumbers = footnoteNumbers,
                    endnoteNumbers = endnoteNumbers,
                    listCounters = HashMap(),
                    onPageLayoutFound = null,
                    out = cellParas
                )
                cells.add(
                    WordTableCell(
                        paragraphs = cellParas,
                        gridSpan = gridSpan,
                        vMergeContinue = vMergeContinue,
                        bgArgb = if (bgArgb == 0xFFFFFFFFL) null else bgArgb,
                        borderTop = topB.first,
                        borderBottom = botB.first,
                        borderLeft = leftB.first,
                        borderRight = rightB.first,
                        borderColorArgb = cellBorderCol,
                        vAlign = vAlign,
                        borderTopWidthDp = topB.second,
                        borderBottomWidthDp = botB.second,
                        borderLeftWidthDp = leftB.second,
                        borderRightWidthDp = rightB.second,
                        widthDp = tcW
                    )
                )
            }
            if (cells.isNotEmpty()) {
                rows.add(WordTableRow(cells = cells, isHeader = isHeader, minHeightDp = rowMinHeight))
            }
        }
        if (rows.isEmpty()) return null
        val maxCols = rows.maxOfOrNull { r -> r.cells.sumOf { it.gridSpan } } ?: 1
        while (colWidths.size < maxCols) {
            val fallback = rows.firstOrNull()?.cells?.getOrNull(colWidths.size)?.widthDp ?: 110f
            colWidths.add(fallback)
        }
        return WordMediaElement.TableBlock(rows = rows, colWidthsDp = colWidths, borderColorArgb = defaultBorderColor, isRtl = isRtlTable)
    }

    private fun parseAlign(raw: String): WordAlign? = when (raw.lowercase()) {
        "center" -> WordAlign.CENTER
        "right", "end" -> WordAlign.RIGHT
        "both", "distribute" -> WordAlign.JUSTIFY
        "left", "start" -> WordAlign.LEFT
        else -> null
    }

    private fun parseShadingColor(shd: Element): Long? {
        val fill = attrLocal(shd, "fill")
        if (fill.isNotBlank() && !fill.equals("auto", true) && !fill.equals("FFFFFF", true)) {
            return ExcelVisualParser.parseHexArgb(fill)
        }
        return null
    }

    private fun parseParagraphBorders(pBdr: Element, themeColors: List<Long>): WordParagraphBorders? {
        fun side(name: String): WordBorderSpec? {
            val el = findFirstChild(pBdr, name) ?: return null
            val v = attrLocal(el, "val").lowercase()
            if (v.isBlank() || v == "none" || v == "nil") return null
            val color = resolveWordColor(el, themeColors)
                ?: ExcelVisualParser.parseHexArgb(attrLocal(el, "color"))
                ?: 0xFF64748BL
            val widthDp = ((attrLocal(el, "sz").toFloatOrNull() ?: 6f) / 6f).coerceIn(0.6f, 4.0f)
            return WordBorderSpec(colorArgb = color, widthDp = widthDp, isDouble = v == "double")
        }
        val b = WordParagraphBorders(
            top = side("top"),
            bottom = side("bottom"),
            left = side("left"),
            right = side("right")
        )
        return if (b.hasAny) b else null
    }

    private fun parseLineSpacingMultiplier(spacingEl: Element, fontSizePt: Float): Float? {
        val lineVal = attrLocal(spacingEl, "line").toFloatOrNull() ?: return null
        val rule = attrLocal(spacingEl, "lineRule").lowercase()
        return when (rule) {
            "exact", "atleast" -> {
                val pt = lineVal / 20f
                (pt / fontSizePt.coerceAtLeast(6f)).coerceIn(0.9f, 2.8f)
            }
            else -> (lineVal / 240f).coerceIn(0.9f, 2.8f)
        }
    }

    private fun parseRunSizePt(rPr: Element): Float? {
        val sz = findFirstChild(rPr, "sz")?.let { attrLocal(it, "val").toFloatOrNull() }
            ?: findFirstChild(rPr, "szCs")?.let { attrLocal(it, "val").toFloatOrNull() }
            ?: return null
        return (sz / 2f).coerceIn(6f, 72f)
    }

    private fun resolveWordColor(el: Element, themeColors: List<Long>): Long? {
        val raw = attrLocal(el, "val")
        if (raw.isNotBlank() && !raw.equals("auto", true)) {
            ExcelVisualParser.parseHexArgb(raw)?.let { return it }
        }
        val themeName = attrLocal(el, "themeColor")
        if (themeName.isNotBlank()) {
            val idx = when (themeName) {
                "background1", "light1" -> 0
                "text1", "dark1" -> 1
                "background2", "light2" -> 2
                "text2", "dark2" -> 3
                "accent1" -> 4
                "accent2" -> 5
                "accent3" -> 6
                "accent4" -> 7
                "accent5" -> 8
                "accent6" -> 9
                "hyperlink" -> 10
                "followedHyperlink" -> 11
                else -> -1
            }
            if (idx in themeColors.indices) {
                val base = themeColors[idx]
                val tint = attrLocal(el, "themeTint").toIntOrNull(16)
                val shade = attrLocal(el, "themeShade").toIntOrNull(16)
                return when {
                    tint != null -> applyTint(base, tint / 255f)
                    shade != null -> applyShade(base, shade / 255f)
                    else -> base
                }
            }
        }
        return null
    }

    private fun applyTint(argb: Long, factor: Float): Long {
        val r = ((argb shr 16) and 0xFF).toInt()
        val g = ((argb shr 8) and 0xFF).toInt()
        val b = (argb and 0xFF).toInt()
        val nr = (r + (255 - r) * (1f - factor)).roundToInt().coerceIn(0, 255)
        val ng = (g + (255 - g) * (1f - factor)).roundToInt().coerceIn(0, 255)
        val nb = (b + (255 - b) * (1f - factor)).roundToInt().coerceIn(0, 255)
        return (0xFFL shl 24) or (nr.toLong() shl 16) or (ng.toLong() shl 8) or nb.toLong()
    }

    private fun applyShade(argb: Long, factor: Float): Long {
        val r = (((argb shr 16) and 0xFF).toInt() * factor).roundToInt().coerceIn(0, 255)
        val g = (((argb shr 8) and 0xFF).toInt() * factor).roundToInt().coerceIn(0, 255)
        val b = ((argb and 0xFF).toInt() * factor).roundToInt().coerceIn(0, 255)
        return (0xFFL shl 24) or (r.toLong() shl 16) or (g.toLong() shl 8) or b.toLong()
    }

    private fun resolveDrawingFillColor(solidFill: Element, themeColors: List<Long>): Long? {
        findFirstChild(solidFill, "srgbClr")?.let { srgb ->
            return ExcelVisualParser.parseHexArgb(attrLocal(srgb, "val"))
        }
        findFirstChild(solidFill, "schemeClr")?.let { scheme ->
            val idx = when (attrLocal(scheme, "val")) {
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
                else -> -1
            }
            if (idx in themeColors.indices) return themeColors[idx]
        }
        return null
    }

    internal fun mapWordHighlightColor(name: String): Long? = when (name.lowercase()) {
        "yellow" -> 0xFFFEF08AL
        "green" -> 0xFFBBF7D0L
        "cyan" -> 0xFFA5F3FCL
        "magenta" -> 0xFFF5D0FEL
        "blue" -> 0xFFBFDBFEL
        "red" -> 0xFFFECACAL
        "darkblue" -> 0xFF1E3A8AL
        "darkcyan" -> 0xFF155E75L
        "darkgreen" -> 0xFF166534L
        "darkmagenta" -> 0xFF701A75L
        "darkred" -> 0xFF991B1BL
        "darkyellow" -> 0xFF854D0EL
        "darkgray", "darkgrey" -> 0xFF94A3B8L
        "lightgray", "lightgrey" -> 0xFFE2E8F0L
        "black" -> 0xFF0F172AL
        else -> null
    }

    internal fun containsRtlText(text: String): Boolean {
        for (ch in text) {
            val c = ch.code
            if (c in 0x0590..0x05FF || // Hebrew
                c in 0x0600..0x06FF || // Arabic / Urdu / Persian
                c in 0x0750..0x077F ||
                c in 0x08A0..0x08FF ||
                c in 0xFB50..0xFDFF ||
                c in 0xFE70..0xFEFF
            ) return true
        }
        return false
    }

    private fun isToggleElementOn(el: Element): Boolean {
        val v = attrLocal(el, "val")
        return v.isBlank() || v == "1" || v.equals("true", ignoreCase = true)
    }

    private fun hasToggleOn(rPr: Element, tagName: String): Boolean {
        val el = findFirstChild(rPr, tagName) ?: return false
        return isToggleElementOn(el)
    }

    private fun extractRFonts(rFonts: Element): String? {
        return listOf("ascii", "hAnsi", "cs", "eastAsia")
            .map { attrLocal(rFonts, it) }
            .firstOrNull { it.isNotBlank() }
            ?.trim()
    }

    private fun extractAllTagTexts(root: Element, targetLocalName: String): List<String> {
        val out = mutableListOf<String>()
        val nodes = root.getElementsByTagName("*")
        for (i in 0 until nodes.length) {
            val el = nodes.item(i) as? Element ?: continue
            if (localName(el) == targetLocalName) {
                el.textContent?.let { out.add(it) }
            }
        }
        return out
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
            val n = all.item(i)
            if (n is Element && localName(n) == targetLocalName) return n
        }
        return null
    }
}
