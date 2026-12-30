package com.example.reader

import com.example.ui.theme.AppFonts
import com.example.util.KrutiDevConverter
import org.w3c.dom.Element
import org.w3c.dom.Node
import java.io.ByteArrayInputStream
import java.io.InputStream

enum class WordAlign { LEFT, CENTER, RIGHT, JUSTIFY }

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
    val vAlign: ExcelVAlign = ExcelVAlign.TOP
)

data class WordTableRow(
    val cells: List<WordTableCell> = emptyList(),
    val isHeader: Boolean = false
)

sealed interface WordMediaElement {
    data class ImageBlock(
        val imageBytes: ByteArray,
        val mediaPath: String,
        val widthDp: Float?,
        val heightDp: Float?,
        val align: WordAlign = WordAlign.LEFT,
        val rotationDeg: Float = 0f,
        val name: String = "Image"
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
        val borderColorArgb: Long = 0xFF94A3B8L
    ) : WordMediaElement

    data object PageBreakBlock : WordMediaElement
}

data class DocxRichStyleInfo(
    val defaultFont: String? = null,
    val styleFonts: Map<String, String> = emptyMap(),
    val styleSizesPt: Map<String, Float> = emptyMap(),
    val styleBold: Set<String> = emptySet(),
    val styleColorsArgb: Map<String, Long> = emptyMap(),
    val styleHeadings: Set<String> = emptySet(),
    val defaultSizePt: Float? = null
)

object WordVisualParser {

    private fun twipsToDp(twips: Long): Float = (twips / 15.0).toFloat()

    /**
     * Parses word/styles.xml for fonts, sizes, colors, bold flags, and heading styles.
     */
    fun parseDocxRichStyles(
        inputStream: InputStream,
        themeColors: List<Long> = ExcelVisualParser.DEFAULT_THEME_COLORS
    ): DocxRichStyleInfo {
        val doc = ExcelVisualParser.parseDocumentSafe(inputStream) ?: return DocxRichStyleInfo()
        val root = doc.documentElement ?: return DocxRichStyleInfo()

        var defaultFont: String? = null
        var defaultSizePt: Float? = null
        val styleFonts = mutableMapOf<String, String>()
        val styleSizes = mutableMapOf<String, Float>()
        val styleBold = mutableSetOf<String>()
        val styleColors = mutableMapOf<String, Long>()
        val styleHeadings = mutableSetOf<String>()

        findFirstChild(root, "docDefaults")?.let { dd ->
            val rPr = findFirstByLocalName(dd, "rPr")
            if (rPr != null) {
                findFirstChild(rPr, "rFonts")?.let { defaultFont = extractRFonts(it) }
                findFirstChild(rPr, "sz")?.let { sz ->
                    attrLocal(sz, "val").toFloatOrNull()?.let { defaultSizePt = (it / 2f).coerceIn(6f, 72f) }
                }
            }
        }

        for (styleEl in childElements(root, "style")) {
            val id = attrLocal(styleEl, "styleId").ifBlank { continue }
            val nameVal = findFirstChild(styleEl, "name")?.let { attrLocal(it, "val") }.orEmpty()
            val outlineLvl = findFirstByLocalName(styleEl, "outlineLvl")?.let { attrLocal(it, "val") }?.toIntOrNull()
            if (nameVal.contains("heading", ignoreCase = true) ||
                nameVal.contains("title", ignoreCase = true) ||
                id.contains("Heading", ignoreCase = true) ||
                id.equals("Title", ignoreCase = true) ||
                (outlineLvl != null && outlineLvl in 0..5)
            ) {
                styleHeadings.add(id)
            }
            val rPr = findFirstChild(styleEl, "rPr")
            if (rPr != null) {
                findFirstChild(rPr, "rFonts")?.let { f ->
                    extractRFonts(f)?.let { styleFonts[id] = it }
                }
                findFirstChild(rPr, "sz")?.let { sz ->
                    attrLocal(sz, "val").toFloatOrNull()?.let { styleSizes[id] = (it / 2f).coerceIn(6f, 72f) }
                }
                findFirstChild(rPr, "b")?.let { b ->
                    val v = attrLocal(b, "val")
                    if (v != "0" && !v.equals("false", ignoreCase = true)) styleBold.add(id)
                }
                findFirstChild(rPr, "color")?.let { col ->
                    resolveWordColor(col, themeColors)?.let { styleColors[id] = it }
                }
            }
        }

        return DocxRichStyleInfo(
            defaultFont = defaultFont,
            styleFonts = styleFonts,
            styleSizesPt = styleSizes,
            styleBold = styleBold,
            styleColorsArgb = styleColors,
            styleHeadings = styleHeadings,
            defaultSizePt = defaultSizePt
        )
    }

    /**
     * Parses a WordprocessingML root element (word/document.xml body, header*.xml, or footer*.xml)
     * preserving text formatting, inline/anchored images, AutoShapes/textboxes, legacy VML drawings,
     * charts, tables (borders, fills, merged cells, column widths), and page breaks.
     */
    fun parseWordPart(
        inputStream: InputStream,
        partRels: Map<String, String>,
        styleInfo: DocxRichStyleInfo,
        themeColors: List<Long>,
        loadZipBytes: (String) -> ByteArray?,
        isHeaderOrFooter: Boolean = false
    ): List<WordParagraph> {
        val doc = ExcelVisualParser.parseDocumentSafe(inputStream) ?: return emptyList()
        val root = doc.documentElement ?: return emptyList()
        val body = findFirstChild(root, "body") ?: root
        val out = mutableListOf<WordParagraph>()
        val listCounters = HashMap<Int, Int>()
        collectBodyChildren(
            container = body,
            partRels = partRels,
            styleInfo = styleInfo,
            themeColors = themeColors,
            loadZipBytes = loadZipBytes,
            isHeaderOrFooter = isHeaderOrFooter,
            listCounters = listCounters,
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
        listCounters: MutableMap<Int, Int>,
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
                            listCounters = listCounters
                        )
                    )
                }
                "tbl" -> {
                    parseTableElement(
                        tblEl = child,
                        partRels = partRels,
                        styleInfo = styleInfo,
                        themeColors = themeColors,
                        loadZipBytes = loadZipBytes
                    )?.let { tableBlock ->
                        // Flatten searchable cell text onto the paragraph while keeping full TableBlock visual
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
                                isHeaderOrFooter = isHeaderOrFooter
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
                            listCounters = listCounters,
                            out = out
                        )
                    }
                }
            }
        }
    }

    private fun parseParagraphElement(
        pEl: Element,
        partRels: Map<String, String>,
        styleInfo: DocxRichStyleInfo,
        themeColors: List<Long>,
        loadZipBytes: (String) -> ByteArray?,
        isHeaderOrFooter: Boolean,
        listCounters: MutableMap<Int, Int> = HashMap()
    ): List<WordParagraph> {
        val emitted = mutableListOf<WordParagraph>()
        val pPr = findFirstChild(pEl, "pPr")
        val styleId = pPr?.let { findFirstChild(it, "pStyle") }?.let { attrLocal(it, "val") }?.takeIf { it.isNotBlank() }
        val numPr = pPr?.let { findFirstChild(it, "numPr") }
        val numId = numPr?.let { findFirstChild(it, "numId") }?.let { attrLocal(it, "val").toIntOrNull() }
        val listLevel = numPr?.let { findFirstChild(it, "ilvl") }?.let { attrLocal(it, "val").toIntOrNull() } ?: 0
        val listPrefix: String? = when (numId) {
            1 -> when (listLevel) {
                1 -> "○ "
                2 -> "▪ "
                else -> "• "
            }
            2 -> {
                val next = (listCounters[numId] ?: 0) + 1
                listCounters[numId] = next
                "$next. "
            }
            else -> null
        }
        val indentLeftDp = pPr?.let { findFirstChild(it, "ind") }?.let { ind ->
            attrLocal(ind, "left").toLongOrNull()?.let { twipsToDp(it).coerceIn(0f, 72f) }
        } ?: if (listPrefix != null) (18f + listLevel * 12f) else 0f
        val spacingEl = pPr?.let { findFirstChild(it, "spacing") }
        val spaceBeforeDp = spacingEl?.let { attrLocal(it, "before").toLongOrNull()?.let { t -> twipsToDp(t).coerceIn(0f, 36f) } } ?: 0f
        val spaceAfterDp = spacingEl?.let { attrLocal(it, "after").toLongOrNull()?.let { t -> twipsToDp(t).coerceIn(0f, 32f) } } ?: 0f
        val isHeading = styleId != null && (
            styleId in styleInfo.styleHeadings ||
                styleId.contains("Heading", ignoreCase = true) ||
                styleId.contains("Title", ignoreCase = true)
            )
        val align = when (pPr?.let { findFirstChild(it, "jc") }?.let { attrLocal(it, "val") }?.lowercase()) {
            "center" -> WordAlign.CENTER
            "right", "end" -> WordAlign.RIGHT
            "both", "distribute" -> WordAlign.JUSTIFY
            else -> WordAlign.LEFT
        }
        val paraBg = pPr?.let { findFirstChild(it, "shd") }?.let { shd ->
            val fill = attrLocal(shd, "fill")
            if (fill.isNotBlank() && !fill.equals("auto", true) && !fill.equals("FFFFFF", true)) {
                ExcelVisualParser.parseHexArgb(fill)
            } else null
        }
        val bottomBorderCol = pPr?.let { findFirstChild(it, "pBdr") }?.let { pBdr ->
            findFirstChild(pBdr, "bottom")?.let { b ->
                val v = attrLocal(b, "val")
                if (v.isNotBlank() && v != "none" && v != "nil") {
                    ExcelVisualParser.parseHexArgb(attrLocal(b, "color")) ?: 0xFF64748BL
                } else null
            }
        }
        val pRPr = pPr?.let { findFirstChild(it, "rPr") }
        val paraFontName = pRPr?.let { findFirstChild(it, "rFonts") }?.let { extractRFonts(it) }
            ?: styleId?.let { styleInfo.styleFonts[it] }
            ?: styleInfo.defaultFont
        val paraDefaultBold = (styleId != null && styleId in styleInfo.styleBold) ||
            (pRPr?.let { hasToggleOn(it, "b") } == true)
        val paraDefaultSizePt = pRPr?.let { findFirstChild(it, "sz") }?.let { attrLocal(it, "val").toFloatOrNull()?.div(2f) }
            ?: styleId?.let { styleInfo.styleSizesPt[it] }
            ?: styleInfo.defaultSizePt
        val paraDefaultColor = pRPr?.let { findFirstChild(it, "color") }?.let { resolveWordColor(it, themeColors) }
            ?: styleId?.let { styleInfo.styleColorsArgb[it] }

        val runs = mutableListOf<WordRun>()
        val mediaItems = mutableListOf<WordMediaElement>()
        var hasPageBreak = false

        fun processRunChildren(
            runContainer: Element,
            inheritedBold: Boolean,
            inheritedItalic: Boolean,
            insideHyperlink: Boolean = false
        ) {
            for (child in directElementChildren(runContainer)) {
                when (localName(child)) {
                    "r" -> {
                        val rPr = findFirstChild(child, "rPr")
                        val rFont = rPr?.let { findFirstChild(it, "rFonts") }?.let { extractRFonts(it) }
                            ?: paraFontName
                        val rBold = when {
                            rPr != null && findFirstChild(rPr, "b") != null -> hasToggleOn(rPr, "b")
                            else -> inheritedBold
                        }
                        val rItalic = when {
                            rPr != null && findFirstChild(rPr, "i") != null -> hasToggleOn(rPr, "i")
                            else -> inheritedItalic
                        }
                        val rUnderline = insideHyperlink || (rPr?.let { findFirstChild(it, "u") }?.let { u ->
                            val v = attrLocal(u, "val")
                            v != "none"
                        } ?: false)
                        val rStrike = rPr?.let { hasToggleOn(it, "strike") } == true
                        val rColor = rPr?.let { findFirstChild(it, "color") }?.let { resolveWordColor(it, themeColors) }
                            ?: if (insideHyperlink) 0xFF1D4ED8L else paraDefaultColor
                        val rHighlight = rPr?.let { findFirstChild(it, "highlight") }?.let {
                            mapWordHighlightColor(attrLocal(it, "val"))
                        } ?: rPr?.let { findFirstChild(it, "shd") }?.let { shd ->
                            val fill = attrLocal(shd, "fill")
                            if (fill.isNotBlank() && !fill.equals("auto", true) && !fill.equals("FFFFFF", true)) {
                                ExcelVisualParser.parseHexArgb(fill)
                            } else null
                        }
                        val rSizePt = rPr?.let { findFirstChild(it, "sz") }?.let {
                            attrLocal(it, "val").toFloatOrNull()?.div(2f)?.coerceIn(6f, 72f)
                        } ?: paraDefaultSizePt

                        val runText = StringBuilder()
                        fun flushRunText() {
                            if (runText.isNotEmpty()) {
                                val t = runText.toString()
                                runText.clear()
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
                                        fontSizePt = rSizePt
                                    )
                                )
                            }
                        }

                        for (rc in directElementChildren(child)) {
                            when (localName(rc)) {
                                "t" -> runText.append(rc.textContent.orEmpty())
                                "tab" -> runText.append("    ")
                                "br" -> {
                                    if (attrLocal(rc, "type").equals("page", true)) {
                                        hasPageBreak = true
                                    } else {
                                        runText.append('\n')
                                    }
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
                                }
                                "AlternateContent" -> {
                                    flushRunText()
                                    // Prefer mc:Choice (DrawingML) over mc:Fallback (VML) to prevent duplicate images/shapes
                                    val choice = findFirstChild(rc, "Choice")
                                    val fallback = findFirstChild(rc, "Fallback")
                                    val picked = choice ?: fallback
                                    if (picked != null) {
                                        processRunChildren(picked, rBold, rItalic)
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
                    "hyperlink" -> processRunChildren(child, inheritedBold, inheritedItalic, insideHyperlink = true)
                    "ins", "smartTag" -> processRunChildren(child, inheritedBold, inheritedItalic, insideHyperlink)
                    "sdt" -> {
                        findFirstChild(child, "sdtContent")?.let {
                            processRunChildren(it, inheritedBold, inheritedItalic, insideHyperlink)
                        }
                    }
                }
            }
        }

        processRunChildren(pEl, paraDefaultBold, false)

        val fullText = runs.joinToString("") { it.text }.trim()
        if (fullText.isNotEmpty() || mediaItems.isNotEmpty() || bottomBorderCol != null) {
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
                listOf(first.copy(text = listPrefix, isUnderline = false)) + normalizedRuns
            } else {
                normalizedRuns
            }
            emitted.add(
                WordParagraph(
                    text = displayText,
                    isHeading = isHeading,
                    isBold = allBold || paraDefaultBold,
                    fontName = paraRawFont,
                    detectedFont = paraDetectedFont,
                    runs = displayRuns,
                    align = align,
                    bgArgb = paraBg,
                    borderBottomArgb = bottomBorderCol,
                    mediaElements = mediaItems,
                    isHeaderOrFooter = isHeaderOrFooter,
                    indentLeftDp = indentLeftDp,
                    spaceBeforeDp = spaceBeforeDp,
                    spaceAfterDp = spaceAfterDp,
                    listPrefix = listPrefix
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
            val ext = findFirstChild(wrapper, "extent")
            val widthDp = ext?.let { attrLocal(it, "cx").toLongOrNull() }?.let { ExcelVisualParser.emuToDp(it) }?.coerceIn(16f, 900f)
            val heightDp = ext?.let { attrLocal(it, "cy").toLongOrNull() }?.let { ExcelVisualParser.emuToDp(it) }?.coerceIn(12f, 1200f)
            collectGraphicNodes(wrapper, widthDp, heightDp, align, partRels, styleInfo, themeColors, loadZipBytes, outMedia)
        }
    }

    private fun collectGraphicNodes(
        node: Element,
        widthDp: Float?,
        heightDp: Float?,
        align: WordAlign,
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
                    outMedia.add(
                        WordMediaElement.ImageBlock(
                            imageBytes = bytes,
                            mediaPath = mediaPath,
                            widthDp = widthDp,
                            heightDp = heightDp,
                            align = align,
                            rotationDeg = rot,
                            name = name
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

                    // Extract text from <w:txbxContent> (Word textboxes/callouts) or <a:txBody>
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

    /**
     * Parses legacy VML shapes and embedded images (<w:pict><v:shape><v:imagedata r:id="..."/>).
     */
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
                // Skip container if it has an imagedata child (already handled above)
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
                val txt = findFirstByLocalName(el, "txbxContent")?.let {
                    extractAllTagTexts(it, "t").joinToString(" ").trim()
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
        loadZipBytes: (String) -> ByteArray?
    ): WordMediaElement.TableBlock? {
        val tblPr = findFirstChild(tblEl, "tblPr")
        val tblBorders = tblPr?.let { findFirstChild(it, "tblBorders") }
        val defaultBorderColor = tblBorders?.let {
            listOf("top", "bottom", "left", "right", "insideH", "insideV").firstNotNullOfOrNull { side ->
                findFirstChild(it, side)?.let { s ->
                    val v = attrLocal(s, "val")
                    if (v != "none" && v != "nil") ExcelVisualParser.parseHexArgb(attrLocal(s, "color")) else null
                }
            }
        } ?: 0xFFCBD5E1L
        val hasTblGridBorder = tblBorders?.let { tb ->
            listOf("top", "bottom", "left", "right", "insideH", "insideV").any { side ->
                val v = findFirstChild(tb, side)?.let { attrLocal(it, "val") }.orEmpty()
                v.isNotBlank() && v != "none" && v != "nil"
            }
        } ?: true

        val colWidths = mutableListOf<Float>()
        findFirstChild(tblEl, "tblGrid")?.let { grid ->
            for (gc in childElements(grid, "gridCol")) {
                val twips = attrLocal(gc, "w").toLongOrNull() ?: 1800L
                colWidths.add(twipsToDp(twips).coerceIn(32f, 420f))
            }
        }

        val rows = mutableListOf<WordTableRow>()
        for (tr in childElements(tblEl, "tr")) {
            val isHeader = findFirstChild(tr, "trPr")?.let { findFirstChild(it, "tblHeader") != null } == true
            val cells = mutableListOf<WordTableCell>()
            for (tc in childElements(tr, "tc")) {
                val tcPr = findFirstChild(tc, "tcPr")
                val gridSpan = tcPr?.let { findFirstChild(it, "gridSpan") }?.let { attrLocal(it, "val").toIntOrNull() }?.coerceAtLeast(1) ?: 1
                val vMergeEl = tcPr?.let { findFirstChild(it, "vMerge") }
                val vMergeContinue = vMergeEl != null && !attrLocal(vMergeEl, "val").equals("restart", true)
                val bgArgb = tcPr?.let { findFirstChild(it, "shd") }?.let { shd ->
                    val f = attrLocal(shd, "fill")
                    if (f.isNotBlank() && !f.equals("auto", true)) ExcelVisualParser.parseHexArgb(f) else null
                }
                val vAlign = when (tcPr?.let { findFirstChild(it, "vAlign") }?.let { attrLocal(it, "val") }?.lowercase()) {
                    "center" -> ExcelVAlign.CENTER
                    "bottom" -> ExcelVAlign.BOTTOM
                    else -> ExcelVAlign.TOP
                }
                val tcBorders = tcPr?.let { findFirstChild(it, "tcBorders") }
                fun hasSide(side: String): Boolean {
                    val s = tcBorders?.let { findFirstChild(it, side) } ?: return hasTblGridBorder
                    val v = attrLocal(s, "val")
                    return v != "none" && v != "nil"
                }
                val cellBorderCol = tcBorders?.let { b ->
                    listOf("top", "bottom", "left", "right").firstNotNullOfOrNull { side ->
                        findFirstChild(b, side)?.let { ExcelVisualParser.parseHexArgb(attrLocal(it, "color")) }
                    }
                } ?: defaultBorderColor

                val cellParas = mutableListOf<WordParagraph>()
                collectBodyChildren(tc, partRels, styleInfo, themeColors, loadZipBytes, false, HashMap(), cellParas)
                cells.add(
                    WordTableCell(
                        paragraphs = cellParas,
                        gridSpan = gridSpan,
                        vMergeContinue = vMergeContinue,
                        bgArgb = if (bgArgb == 0xFFFFFFFFL) null else bgArgb,
                        borderTop = hasSide("top"),
                        borderBottom = hasSide("bottom"),
                        borderLeft = hasSide("left"),
                        borderRight = hasSide("right"),
                        borderColorArgb = cellBorderCol,
                        vAlign = vAlign
                    )
                )
            }
            if (cells.isNotEmpty()) {
                rows.add(WordTableRow(cells = cells, isHeader = isHeader))
            }
        }
        if (rows.isEmpty()) return null
        val maxCols = rows.maxOfOrNull { r -> r.cells.sumOf { it.gridSpan } } ?: 1
        while (colWidths.size < maxCols) colWidths.add(110f)
        return WordMediaElement.TableBlock(rows = rows, colWidthsDp = colWidths, borderColorArgb = defaultBorderColor)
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
            if (idx in themeColors.indices) return themeColors[idx]
        }
        return null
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

    private fun mapWordHighlightColor(name: String): Long? = when (name.lowercase()) {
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

    private fun hasToggleOn(rPr: Element, tagName: String): Boolean {
        val el = findFirstChild(rPr, tagName) ?: return false
        val v = attrLocal(el, "val")
        return v.isBlank() || v == "1" || v.equals("true", ignoreCase = true)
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
