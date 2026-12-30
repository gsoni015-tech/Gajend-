package com.example.pdf.word

import java.io.ByteArrayOutputStream
import java.io.OutputStream
import java.nio.charset.StandardCharsets
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

enum class DocxAlign(val xmlValue: String) {
    LEFT("left"),
    CENTER("center"),
    RIGHT("right"),
    JUSTIFY("both")
}

enum class DocxListType(val numId: Int) {
    BULLET(1),
    NUMBERED(2)
}

enum class DocxVerticalAlign {
    BASELINE,
    SUPERSCRIPT,
    SUBSCRIPT
}

data class DocxRunSpec(
    val text: String,
    val isBold: Boolean = false,
    val isItalic: Boolean = false,
    val isUnderline: Boolean = false,
    val isStrike: Boolean = false,
    val fontSizePt: Float? = null,
    val fontName: String? = null,
    val colorRgbHex: String? = null,
    val highlightName: String? = null,
    val bgRgbHex: String? = null,
    val hyperlinkUrl: String? = null,
    val verticalAlign: DocxVerticalAlign = DocxVerticalAlign.BASELINE,
    val isRtl: Boolean = false
)

data class DocxBorderSpec(
    val colorRgbHex: String = "94A3B8",
    val sizeEighthsPt: Int = 4, // 4 = 0.5pt, 8 = 1pt, 12 = 1.5pt
    val spacePt: Int = 0
)

data class DocxCellBorders(
    val top: DocxBorderSpec? = null,
    val bottom: DocxBorderSpec? = null,
    val left: DocxBorderSpec? = null,
    val right: DocxBorderSpec? = null
)

sealed interface DocxBodyElement {
    data class Paragraph(
        val runs: List<DocxRunSpec>,
        val align: DocxAlign = DocxAlign.LEFT,
        val styleId: String? = null,
        val spaceBeforeTwips: Int = 0,
        val spaceAfterTwips: Int = 80,
        val lineSpacingTwips: Int = 264, // auto 240 = 1.0x, 264 = 1.1x, 276 = 1.15x
        val lineRule: String = "auto",   // "auto" or "atLeast"
        val indentLeftTwips: Int = 0,
        val indentRightTwips: Int = 0,
        val firstLineIndentTwips: Int = 0, // negative = hanging indent
        val bgRgbHex: String? = null,
        val bottomBorderRgbHex: String? = null,
        val bottomBorderSizeEighthsPt: Int = 6,
        val topBorderRgbHex: String? = null,
        val leftBorderRgbHex: String? = null,
        val rightBorderRgbHex: String? = null,
        val listType: DocxListType? = null,
        val listLevel: Int = 0,
        val keepNext: Boolean = false,
        val isRtl: Boolean = false
    ) : DocxBodyElement

    data class Table(
        val rows: List<DocxTableRowSpec>,
        val colWidthsTwips: List<Int>,
        val borderColorRgbHex: String = "94A3B8",
        val borderless: Boolean = false,
        val cellPadVertTwips: Int = 60,
        val cellPadHorizTwips: Int = 90
    ) : DocxBodyElement

    data class Image(
        val mediaBytes: ByteArray,
        val extension: String, // "jpg" or "png"
        val widthPt: Float,
        val heightPt: Float,
        val align: DocxAlign = DocxAlign.CENTER,
        val name: String = "Image",
        val spaceBeforeTwips: Int = 40,
        val spaceAfterTwips: Int = 60
    ) : DocxBodyElement {
        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (other !is Image) return false
            return mediaBytes.contentEquals(other.mediaBytes) &&
                extension == other.extension &&
                widthPt == other.widthPt &&
                heightPt == other.heightPt &&
                align == other.align &&
                name == other.name &&
                spaceBeforeTwips == other.spaceBeforeTwips &&
                spaceAfterTwips == other.spaceAfterTwips
        }

        override fun hashCode(): Int {
            var result = mediaBytes.contentHashCode()
            result = 31 * result + extension.hashCode()
            result = 31 * result + widthPt.hashCode()
            result = 31 * result + heightPt.hashCode()
            result = 31 * result + align.hashCode()
            result = 31 * result + name.hashCode()
            result = 31 * result + spaceBeforeTwips
            result = 31 * result + spaceAfterTwips
            return result
        }
    }

    data object PageBreak : DocxBodyElement

    data class SectionBreak(
        val nextSection: DocxPageSectionSpec
    ) : DocxBodyElement
}

data class DocxTableRowSpec(
    val cells: List<DocxTableCellSpec>,
    val isHeader: Boolean = false,
    val minHeightTwips: Int = 0
)

data class DocxTableCellSpec(
    val paragraphs: List<DocxBodyElement.Paragraph>,
    val bgRgbHex: String? = null,
    val gridSpan: Int = 1,
    val vMerge: String? = null, // "restart", "continue", or null
    val vAlign: String = "top", // "top", "center", "bottom"
    val borders: DocxCellBorders? = null
)

data class DocxPageSectionSpec(
    val widthPt: Float = 595.28f,   // A4 default
    val heightPt: Float = 841.89f,
    val marginTopPt: Float = 32f,
    val marginBottomPt: Float = 32f,
    val marginLeftPt: Float = 34f,
    val marginRightPt: Float = 34f
) {
    val isLandscape: Boolean get() = widthPt > heightPt
    val printableWidthPt: Float get() = (widthPt - marginLeftPt - marginRightPt).coerceAtLeast(72f)
}

data class DocxDocumentSpec(
    val title: String,
    val elements: List<DocxBodyElement>,
    val section: DocxPageSectionSpec = DocxPageSectionSpec(),
    val includePageFooter: Boolean = true,
    val headerText: String? = null,
    val footerText: String? = null,
    val defaultFontName: String = "Calibri"
)

/**
 * Pure-Kotlin, full-spec OOXML (.docx) archive writer.
 * Generates Microsoft Word 2007-365 compliant files with numbering.xml (real bullet/numbered lists),
 * fontTable.xml, theme1.xml, styles.xml, webSettings.xml, settings.xml, docProps/app.xml,
 * hyperlinks, per-cell borders, shading, line spacing, indents, mixed-orientation section breaks,
 * and inline positioned images — compatible with MS Word, Google Docs, WPS, and LibreOffice.
 */
object DocxXmlBuilder {

    private const val TWIPS_PER_PT = 20.0
    private const val EMU_PER_PT = 12700.0

    fun sanitizeXmlText(raw: String): String {
        if (raw.isEmpty()) return ""
        val sb = StringBuilder(raw.length + 16)
        var i = 0
        while (i < raw.length) {
            val ch = raw[i]
            val code = ch.code
            if (Character.isHighSurrogate(ch) && i + 1 < raw.length && Character.isLowSurrogate(raw[i + 1])) {
                sb.append(ch)
                sb.append(raw[i + 1])
                i += 2
                continue
            }
            val allowed = code == 0x09 || code == 0x0A || code == 0x0D ||
                (code in 0x20..0xD7FF) || (code in 0xE000..0xFFFD)
            if (allowed) {
                when (ch) {
                    '&' -> sb.append("&amp;")
                    '<' -> sb.append("&lt;")
                    '>' -> sb.append("&gt;")
                    '"' -> sb.append("&quot;")
                    '\'' -> sb.append("&apos;")
                    else -> sb.append(ch)
                }
            }
            i++
        }
        return sb.toString()
    }

    fun normalizeHexRgb(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        val cleaned = raw.trim().removePrefix("#").uppercase()
        return when {
            cleaned.length == 6 && cleaned.all { it in '0'..'9' || it in 'A'..'F' } -> cleaned
            cleaned.length == 8 && cleaned.all { it in '0'..'9' || it in 'A'..'F' } -> cleaned.substring(2)
            else -> null
        }
    }

    fun buildDocxBytes(spec: DocxDocumentSpec): ByteArray {
        val out = ByteArrayOutputStream()
        writeDocxZip(spec, out)
        return out.toByteArray()
    }

    fun writeDocxZip(spec: DocxDocumentSpec, outputStream: OutputStream) {
        data class MediaEntry(val rId: String, val pathInWord: String, val extension: String, val bytes: ByteArray)
        data class LinkRel(val rId: String, val url: String)

        val mediaList = mutableListOf<MediaEntry>()
        val linkRels = mutableListOf<LinkRel>()
        val linkUrlToRid = LinkedHashMap<String, String>()
        val usedExtensions = linkedSetOf<String>()
        var nextRid = 1

        val stylesRid = "rId${nextRid++}"
        val settingsRid = "rId${nextRid++}"
        val webSettingsRid = "rId${nextRid++}"
        val fontTableRid = "rId${nextRid++}"
        val themeRid = "rId${nextRid++}"
        val numberingRid = "rId${nextRid++}"
        val cleanHeader = spec.headerText?.trim()?.takeIf { it.isNotEmpty() }
        val cleanFooter = spec.footerText?.trim()?.takeIf { it.isNotEmpty() }
        val headerRid = if (cleanHeader != null) "rId${nextRid++}" else null
        val footerRid = if (spec.includePageFooter || cleanFooter != null) "rId${nextRid++}" else null

        val registerHyperlink: (String) -> String? = { rawUrl ->
            val trimmed = rawUrl.trim()
            if (trimmed.isEmpty()) {
                null
            } else {
                val safeUrl = if (
                    trimmed.startsWith("http://", true) ||
                    trimmed.startsWith("https://", true) ||
                    trimmed.startsWith("mailto:", true)
                ) trimmed else null
                safeUrl?.let { url ->
                    linkUrlToRid[url] ?: run {
                        val rId = "rId${nextRid++}"
                        linkUrlToRid[url] = rId
                        linkRels.add(LinkRel(rId, url))
                        rId
                    }
                }
            }
        }

        val bodyXml = StringBuilder(96 * 1024)
        var docPrId = 1
        var currentSection = spec.section

        for (element in spec.elements) {
            when (element) {
                is DocxBodyElement.Paragraph -> {
                    bodyXml.append(renderParagraphXml(element, registerHyperlink))
                }
                is DocxBodyElement.Table -> {
                    bodyXml.append(renderTableXml(element, registerHyperlink))
                }
                is DocxBodyElement.Image -> {
                    if (element.mediaBytes.isEmpty()) continue
                    val ext = when (element.extension.lowercase()) {
                        "jpeg", "jpg" -> "jpeg"
                        else -> "png"
                    }
                    val fileExt = if (ext == "jpeg") "jpg" else "png"
                    usedExtensions.add(fileExt)
                    val imgNum = mediaList.size + 1
                    val rId = "rId${nextRid++}"
                    val pathInWord = "media/image$imgNum.$fileExt"
                    mediaList.add(MediaEntry(rId, pathInWord, ext, element.mediaBytes))
                    bodyXml.append(renderImageParagraphXml(element, rId, docPrId++))
                }
                is DocxBodyElement.PageBreak -> {
                    bodyXml.append("<w:p><w:pPr><w:spacing w:before=\"0\" w:after=\"0\"/></w:pPr><w:r><w:br w:type=\"page\"/></w:r></w:p>\n")
                }
                is DocxBodyElement.SectionBreak -> {
                    bodyXml.append("<w:p><w:pPr><w:spacing w:before=\"0\" w:after=\"0\"/>")
                    bodyXml.append(buildSectPrXml(currentSection, headerRid, footerRid))
                    bodyXml.append("</w:pPr></w:p>\n")
                    currentSection = element.nextSection
                }
            }
        }

        if (spec.elements.isEmpty()) {
            bodyXml.append("<w:p><w:r><w:t></w:t></w:r></w:p>\n")
        }

        bodyXml.append(buildSectPrXml(currentSection, headerRid, footerRid))

        ZipOutputStream(outputStream).use { zip ->
            writeUtf8Entry(
                zip,
                "[Content_Types].xml",
                buildContentTypesXml(
                    imageExtensions = usedExtensions,
                    hasHeader = headerRid != null,
                    hasFooter = footerRid != null
                )
            )
            writeUtf8Entry(zip, "_rels/.rels", buildRootRelsXml())
            writeUtf8Entry(zip, "docProps/core.xml", buildCorePropsXml(spec.title))
            writeUtf8Entry(zip, "docProps/app.xml", buildAppPropsXml())
            writeUtf8Entry(
                zip,
                "word/_rels/document.xml.rels",
                buildDocumentRelsXml(
                    stylesRid = stylesRid,
                    settingsRid = settingsRid,
                    webSettingsRid = webSettingsRid,
                    fontTableRid = fontTableRid,
                    themeRid = themeRid,
                    numberingRid = numberingRid,
                    headerRid = headerRid,
                    footerRid = footerRid,
                    mediaRels = mediaList.map { it.rId to it.pathInWord },
                    hyperlinkRels = linkRels.map { it.rId to it.url }
                )
            )
            writeUtf8Entry(zip, "word/styles.xml", buildStylesXml(spec.defaultFontName))
            writeUtf8Entry(zip, "word/settings.xml", buildSettingsXml())
            writeUtf8Entry(zip, "word/webSettings.xml", buildWebSettingsXml())
            writeUtf8Entry(zip, "word/fontTable.xml", buildFontTableXml())
            writeUtf8Entry(zip, "word/theme/theme1.xml", buildThemeXml())
            writeUtf8Entry(zip, "word/numbering.xml", buildNumberingXml())
            if (cleanHeader != null) {
                writeUtf8Entry(zip, "word/header1.xml", buildHeaderXml(cleanHeader))
            }
            if (footerRid != null) {
                writeUtf8Entry(zip, "word/footer1.xml", buildFooterXml(cleanFooter, spec.includePageFooter))
            }
            writeUtf8Entry(zip, "word/document.xml", buildDocumentXml(bodyXml.toString()))
            for (media in mediaList) {
                val entry = ZipEntry("word/${media.pathInWord}")
                zip.putNextEntry(entry)
                zip.write(media.bytes)
                zip.closeEntry()
            }
        }
    }

    private fun buildSectPrXml(
        sect: DocxPageSectionSpec,
        headerRid: String?,
        footerRid: String?
    ): String {
        val pgWT = (sect.widthPt * TWIPS_PER_PT).toInt().coerceIn(2880, 31680)
        val pgHT = (sect.heightPt * TWIPS_PER_PT).toInt().coerceIn(2880, 31680)
        val marT = (sect.marginTopPt * TWIPS_PER_PT).toInt().coerceIn(0, 4320)
        val marB = (sect.marginBottomPt * TWIPS_PER_PT).toInt().coerceIn(0, 4320)
        val marL = (sect.marginLeftPt * TWIPS_PER_PT).toInt().coerceIn(0, 4320)
        val marR = (sect.marginRightPt * TWIPS_PER_PT).toInt().coerceIn(0, 4320)
        val headerDist = (marT / 2).coerceIn(0, 720)
        val footerDist = (marB / 2).coerceIn(0, 720)
        val orientAttr = if (sect.isLandscape) " w:orient=\"landscape\"" else ""

        return buildString {
            append("<w:sectPr>")
            if (headerRid != null) {
                append("<w:headerReference w:type=\"default\" r:id=\"$headerRid\"/>")
            }
            if (footerRid != null) {
                append("<w:footerReference w:type=\"default\" r:id=\"$footerRid\"/>")
            }
            append("<w:pgSz w:w=\"$pgWT\" w:h=\"$pgHT\"$orientAttr/>")
            append("<w:pgMar w:top=\"$marT\" w:right=\"$marR\" w:bottom=\"$marB\" w:left=\"$marL\" w:header=\"$headerDist\" w:footer=\"$footerDist\" w:gutter=\"0\"/>")
            append("</w:sectPr>")
        }
    }

    private fun writeUtf8Entry(zip: ZipOutputStream, name: String, content: String) {
        zip.putNextEntry(ZipEntry(name))
        zip.write(content.toByteArray(StandardCharsets.UTF_8))
        zip.closeEntry()
    }

    private fun renderParagraphXml(
        p: DocxBodyElement.Paragraph,
        registerHyperlink: (String) -> String?
    ): String {
        val sb = StringBuilder(320)
        sb.append("<w:p><w:pPr>")
        p.styleId?.takeIf { it.isNotBlank() }?.let {
            sb.append("<w:pStyle w:val=\"${sanitizeXmlText(it)}\"/>")
        }
        if (p.keepNext) {
            sb.append("<w:keepNext/>")
        }
        p.listType?.let { list ->
            val lvl = p.listLevel.coerceIn(0, 3)
            sb.append("<w:numPr><w:ilvl w:val=\"$lvl\"/><w:numId w:val=\"${list.numId}\"/></w:numPr>")
        }
        val hasBorders = p.topBorderRgbHex != null || p.bottomBorderRgbHex != null ||
            p.leftBorderRgbHex != null || p.rightBorderRgbHex != null
        if (hasBorders) {
            sb.append("<w:pBdr>")
            normalizeHexRgb(p.topBorderRgbHex)?.let { hex ->
                sb.append("<w:top w:val=\"single\" w:sz=\"4\" w:space=\"2\" w:color=\"$hex\"/>")
            }
            normalizeHexRgb(p.leftBorderRgbHex)?.let { hex ->
                sb.append("<w:left w:val=\"single\" w:sz=\"8\" w:space=\"6\" w:color=\"$hex\"/>")
            }
            normalizeHexRgb(p.bottomBorderRgbHex)?.let { hex ->
                val sz = p.bottomBorderSizeEighthsPt.coerceIn(2, 24)
                sb.append("<w:bottom w:val=\"single\" w:sz=\"$sz\" w:space=\"2\" w:color=\"$hex\"/>")
            }
            normalizeHexRgb(p.rightBorderRgbHex)?.let { hex ->
                sb.append("<w:right w:val=\"single\" w:sz=\"4\" w:space=\"4\" w:color=\"$hex\"/>")
            }
            sb.append("</w:pBdr>")
        }
        normalizeHexRgb(p.bgRgbHex)?.let { hex ->
            sb.append("<w:shd w:val=\"clear\" w:color=\"auto\" w:fill=\"$hex\"/>")
        }
        val lineVal = p.lineSpacingTwips.coerceIn(180, 720)
        val safeRule = if (p.lineRule == "atLeast" || p.lineRule == "exact") p.lineRule else "auto"
        sb.append("<w:spacing w:before=\"${p.spaceBeforeTwips.coerceAtLeast(0)}\" w:after=\"${p.spaceAfterTwips.coerceAtLeast(0)}\" w:line=\"$lineVal\" w:lineRule=\"$safeRule\"/>")

        if (p.indentLeftTwips > 0 || p.indentRightTwips > 0 || p.firstLineIndentTwips != 0) {
            sb.append("<w:ind")
            if (p.indentLeftTwips > 0) sb.append(" w:left=\"${p.indentLeftTwips}\"")
            if (p.indentRightTwips > 0) sb.append(" w:right=\"${p.indentRightTwips}\"")
            when {
                p.firstLineIndentTwips > 0 -> sb.append(" w:firstLine=\"${p.firstLineIndentTwips}\"")
                p.firstLineIndentTwips < 0 -> sb.append(" w:hanging=\"${-p.firstLineIndentTwips}\"")
            }
            sb.append("/>")
        }
        if (p.isRtl) {
            sb.append("<w:bidi/>")
        }
        if (p.align != DocxAlign.LEFT || p.isRtl) {
            val effAlign = if (p.isRtl && p.align == DocxAlign.LEFT) DocxAlign.RIGHT else p.align
            sb.append("<w:jc w:val=\"${effAlign.xmlValue}\"/>")
        }
        sb.append("</w:pPr>")

        for (run in p.runs) {
            if (run.text.isEmpty()) continue
            val linkRid = run.hyperlinkUrl?.let(registerHyperlink)
            if (linkRid != null) {
                sb.append("<w:hyperlink r:id=\"$linkRid\">")
                sb.append(
                    renderRunXml(
                        run.copy(
                            isUnderline = true,
                            colorRgbHex = run.colorRgbHex ?: "1D4ED8"
                        )
                    )
                )
                sb.append("</w:hyperlink>")
            } else {
                sb.append(renderRunXml(run))
            }
        }
        sb.append("</w:p>\n")
        return sb.toString()
    }

    private fun renderRunXml(run: DocxRunSpec): String {
        val sb = StringBuilder(160)
        sb.append("<w:r><w:rPr>")
        run.fontName?.takeIf { it.isNotBlank() }?.let { rawFont ->
            val f = sanitizeXmlText(rawFont)
            sb.append("<w:rFonts w:ascii=\"$f\" w:hAnsi=\"$f\" w:cs=\"$f\" w:eastAsia=\"$f\"/>")
        }
        if (run.isBold) sb.append("<w:b/><w:bCs/>")
        if (run.isItalic) sb.append("<w:i/><w:iCs/>")
        if (run.isUnderline) sb.append("<w:u w:val=\"single\"/>")
        if (run.isStrike) sb.append("<w:strike/>")
        normalizeHexRgb(run.colorRgbHex)?.let { hex ->
            sb.append("<w:color w:val=\"$hex\"/>")
        }
        run.highlightName?.takeIf { it.isNotBlank() }?.let { hl ->
            sb.append("<w:highlight w:val=\"${sanitizeXmlText(hl)}\"/>")
        }
        normalizeHexRgb(run.bgRgbHex)?.let { hex ->
            if (run.highlightName.isNullOrBlank()) {
                sb.append("<w:shd w:val=\"clear\" w:color=\"auto\" w:fill=\"$hex\"/>")
            }
        }
        run.fontSizePt?.let { pt ->
            val halfPts = (pt * 2f).toInt().coerceIn(10, 144)
            sb.append("<w:sz w:val=\"$halfPts\"/><w:szCs w:val=\"$halfPts\"/>")
        }
        if (run.isRtl) sb.append("<w:rtl/>")
        when (run.verticalAlign) {
            DocxVerticalAlign.SUPERSCRIPT -> sb.append("<w:vertAlign w:val=\"superscript\"/>")
            DocxVerticalAlign.SUBSCRIPT -> sb.append("<w:vertAlign w:val=\"subscript\"/>")
            DocxVerticalAlign.BASELINE -> Unit
        }
        sb.append("</w:rPr>")

        val lines = run.text.split('\n')
        for ((idx, line) in lines.withIndex()) {
            if (idx > 0) sb.append("<w:br/>")
            val escaped = sanitizeXmlText(line)
            if (escaped.isNotEmpty()) {
                sb.append("<w:t xml:space=\"preserve\">$escaped</w:t>")
            }
        }
        sb.append("</w:r>")
        return sb.toString()
    }

    private fun renderTableXml(
        table: DocxBodyElement.Table,
        registerHyperlink: (String) -> String?
    ): String {
        if (table.rows.isEmpty()) return ""
        val borderHex = normalizeHexRgb(table.borderColorRgbHex) ?: "94A3B8"
        val sb = StringBuilder(1400)
        val totalWidth = table.colWidthsTwips.sum().coerceAtLeast(1440)
        sb.append("<w:tbl>")
        sb.append("<w:tblPr>")
        sb.append("<w:tblW w:w=\"$totalWidth\" w:type=\"dxa\"/>")
        sb.append("<w:tblBorders>")
        if (table.borderless) {
            listOf("top", "left", "bottom", "right", "insideH", "insideV").forEach { side ->
                sb.append("<w:$side w:val=\"none\"/>")
            }
        } else {
            listOf("top", "left", "bottom", "right", "insideH", "insideV").forEach { side ->
                sb.append("<w:$side w:val=\"single\" w:sz=\"4\" w:space=\"0\" w:color=\"$borderHex\"/>")
            }
        }
        sb.append("</w:tblBorders>")
        val pv = table.cellPadVertTwips.coerceIn(10, 240)
        val ph = table.cellPadHorizTwips.coerceIn(20, 240)
        sb.append("<w:tblCellMar><w:top w:w=\"$pv\" w:type=\"dxa\"/><w:left w:w=\"$ph\" w:type=\"dxa\"/><w:bottom w:w=\"$pv\" w:type=\"dxa\"/><w:right w:w=\"$ph\" w:type=\"dxa\"/></w:tblCellMar>")
        sb.append("<w:tblLayout w:type=\"fixed\"/>")
        sb.append("</w:tblPr>")

        sb.append("<w:tblGrid>")
        for (colW in table.colWidthsTwips) {
            sb.append("<w:gridCol w:w=\"${colW.coerceAtLeast(360)}\"/>")
        }
        sb.append("</w:tblGrid>")

        for (row in table.rows) {
            sb.append("<w:tr>")
            if (row.isHeader || row.minHeightTwips > 0) {
                sb.append("<w:trPr>")
                if (row.isHeader) sb.append("<w:tblHeader/>")
                if (row.minHeightTwips > 0) sb.append("<w:trHeight w:val=\"${row.minHeightTwips}\" w:hRule=\"atLeast\"/>")
                sb.append("<w:cantSplit/>")
                sb.append("</w:trPr>")
            }
            var colCursor = 0
            for (cell in row.cells) {
                val span = cell.gridSpan.coerceAtLeast(1)
                val cellWidth = (colCursor until (colCursor + span))
                    .mapNotNull { table.colWidthsTwips.getOrNull(it) }
                    .sum()
                    .coerceAtLeast(360)
                colCursor += span

                sb.append("<w:tc><w:tcPr>")
                sb.append("<w:tcW w:w=\"$cellWidth\" w:type=\"dxa\"/>")
                if (span > 1) sb.append("<w:gridSpan w:val=\"$span\"/>")
                when (cell.vMerge) {
                    "restart" -> sb.append("<w:vMerge w:val=\"restart\"/>")
                    "continue" -> sb.append("<w:vMerge/>")
                }
                cell.borders?.let { cb ->
                    sb.append("<w:tcBorders>")
                    appendTcBorder(sb, "top", cb.top)
                    appendTcBorder(sb, "left", cb.left)
                    appendTcBorder(sb, "bottom", cb.bottom)
                    appendTcBorder(sb, "right", cb.right)
                    sb.append("</w:tcBorders>")
                }
                normalizeHexRgb(cell.bgRgbHex)?.let { hex ->
                    sb.append("<w:shd w:val=\"clear\" w:color=\"auto\" w:fill=\"$hex\"/>")
                }
                val safeVAlign = if (cell.vAlign == "center" || cell.vAlign == "bottom") cell.vAlign else "top"
                sb.append("<w:vAlign w:val=\"$safeVAlign\"/>")
                sb.append("</w:tcPr>")
                if (cell.paragraphs.isEmpty()) {
                    sb.append("<w:p><w:pPr><w:spacing w:before=\"0\" w:after=\"0\"/></w:pPr></w:p>")
                } else {
                    for (p in cell.paragraphs) {
                        sb.append(renderParagraphXml(p, registerHyperlink))
                    }
                }
                sb.append("</w:tc>")
            }
            sb.append("</w:tr>")
        }
        sb.append("</w:tbl>\n")
        return sb.toString()
    }

    private fun appendTcBorder(sb: StringBuilder, side: String, spec: DocxBorderSpec?) {
        if (spec == null) {
            sb.append("<w:$side w:val=\"none\"/>")
        } else {
            val hex = normalizeHexRgb(spec.colorRgbHex) ?: "94A3B8"
            val sz = spec.sizeEighthsPt.coerceIn(2, 24)
            sb.append("<w:$side w:val=\"single\" w:sz=\"$sz\" w:space=\"${spec.spacePt}\" w:color=\"$hex\"/>")
        }
    }

    private fun renderImageParagraphXml(
        img: DocxBodyElement.Image,
        rId: String,
        docPrId: Int
    ): String {
        val cx = (img.widthPt * EMU_PER_PT).toLong().coerceAtLeast(12700L)
        val cy = (img.heightPt * EMU_PER_PT).toLong().coerceAtLeast(12700L)
        val safeName = sanitizeXmlText(img.name.ifBlank { "Image$docPrId" })
        val jc = if (img.align != DocxAlign.LEFT) "<w:jc w:val=\"${img.align.xmlValue}\"/>" else ""
        return """
<w:p><w:pPr><w:spacing w:before="${img.spaceBeforeTwips.coerceAtLeast(0)}" w:after="${img.spaceAfterTwips.coerceAtLeast(0)}"/>$jc</w:pPr><w:r><w:drawing>
<wp:inline distT="0" distB="0" distL="0" distR="0" xmlns:wp="http://schemas.openxmlformats.org/drawingml/2006/wordprocessingDrawing">
  <wp:extent cx="$cx" cy="$cy"/>
  <wp:effectExtent l="0" t="0" r="0" b="0"/>
  <wp:docPr id="$docPrId" name="$safeName"/>
  <wp:cNvGraphicFramePr>
    <a:graphicFrameLocks xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main" noChangeAspect="1"/>
  </wp:cNvGraphicFramePr>
  <a:graphic xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main">
    <a:graphicData uri="http://schemas.openxmlformats.org/drawingml/2006/picture">
      <pic:pic xmlns:pic="http://schemas.openxmlformats.org/drawingml/2006/picture">
        <pic:nvPicPr>
          <pic:cNvPr id="$docPrId" name="$safeName"/>
          <pic:cNvPicPr/>
        </pic:nvPicPr>
        <pic:blipFill>
          <a:blip r:embed="$rId" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships"/>
          <a:stretch><a:fillRect/></a:stretch>
        </pic:blipFill>
        <pic:spPr>
          <a:xfrm><a:off x="0" y="0"/><a:ext cx="$cx" cy="$cy"/></a:xfrm>
          <a:prstGeom prst="rect"><a:avLst/></a:prstGeom>
        </pic:spPr>
      </pic:pic>
    </a:graphicData>
  </a:graphic>
</wp:inline>
</w:drawing></w:r></w:p>
""".trimIndent() + "\n"
    }

    private fun buildContentTypesXml(
        imageExtensions: Set<String>,
        hasHeader: Boolean,
        hasFooter: Boolean
    ): String {
        val sb = StringBuilder()
        sb.append("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>")
        sb.append("<Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\">")
        sb.append("<Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/>")
        sb.append("<Default Extension=\"xml\" ContentType=\"application/xml\"/>")
        if ("png" in imageExtensions) sb.append("<Default Extension=\"png\" ContentType=\"image/png\"/>")
        if ("jpg" in imageExtensions) sb.append("<Default Extension=\"jpg\" ContentType=\"image/jpeg\"/>")
        sb.append("<Override PartName=\"/word/document.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml\"/>")
        sb.append("<Override PartName=\"/word/styles.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.wordprocessingml.styles+xml\"/>")
        sb.append("<Override PartName=\"/word/settings.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.wordprocessingml.settings+xml\"/>")
        sb.append("<Override PartName=\"/word/webSettings.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.wordprocessingml.webSettings+xml\"/>")
        sb.append("<Override PartName=\"/word/fontTable.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.wordprocessingml.fontTable+xml\"/>")
        sb.append("<Override PartName=\"/word/theme/theme1.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.theme+xml\"/>")
        sb.append("<Override PartName=\"/word/numbering.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.wordprocessingml.numbering+xml\"/>")
        sb.append("<Override PartName=\"/docProps/core.xml\" ContentType=\"application/vnd.openxmlformats-package.core-properties+xml\"/>")
        sb.append("<Override PartName=\"/docProps/app.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.extended-properties+xml\"/>")
        if (hasHeader) {
            sb.append("<Override PartName=\"/word/header1.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.wordprocessingml.header+xml\"/>")
        }
        if (hasFooter) {
            sb.append("<Override PartName=\"/word/footer1.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.wordprocessingml.footer+xml\"/>")
        }
        sb.append("</Types>")
        return sb.toString()
    }

    private fun buildRootRelsXml(): String = """
<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="word/document.xml"/>
  <Relationship Id="rId2" Type="http://schemas.openxmlformats.org/package/2006/relationships/metadata/core-properties" Target="docProps/core.xml"/>
  <Relationship Id="rId3" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/extended-properties" Target="docProps/app.xml"/>
</Relationships>
""".trimIndent()

    private fun buildCorePropsXml(title: String): String = """
<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<cp:coreProperties xmlns:cp="http://schemas.openxmlformats.org/package/2006/metadata/core-properties"
  xmlns:dc="http://purl.org/dc/elements/1.1/"
  xmlns:dcterms="http://purl.org/dc/terms/"
  xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance">
  <dc:title>${sanitizeXmlText(title)}</dc:title>
  <dc:creator>Narayani PDF Reader</dc:creator>
</cp:coreProperties>
""".trimIndent()

    private fun buildAppPropsXml(): String = """
<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Properties xmlns="http://schemas.openxmlformats.org/officeDocument/2006/extended-properties"
  xmlns:vt="http://schemas.openxmlformats.org/officeDocument/2006/docPropsVTypes">
  <Application>Narayani PDF Reader</Application>
  <DocSecurity>0</DocSecurity>
  <AppVersion>16.0000</AppVersion>
</Properties>
""".trimIndent()

    private fun buildDocumentRelsXml(
        stylesRid: String,
        settingsRid: String,
        webSettingsRid: String,
        fontTableRid: String,
        themeRid: String,
        numberingRid: String,
        headerRid: String?,
        footerRid: String?,
        mediaRels: List<Pair<String, String>>,
        hyperlinkRels: List<Pair<String, String>>
    ): String {
        val sb = StringBuilder()
        sb.append("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>")
        sb.append("<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">")
        sb.append("<Relationship Id=\"$stylesRid\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles\" Target=\"styles.xml\"/>")
        sb.append("<Relationship Id=\"$settingsRid\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/settings\" Target=\"settings.xml\"/>")
        sb.append("<Relationship Id=\"$webSettingsRid\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/webSettings\" Target=\"webSettings.xml\"/>")
        sb.append("<Relationship Id=\"$fontTableRid\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/fontTable\" Target=\"fontTable.xml\"/>")
        sb.append("<Relationship Id=\"$themeRid\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/theme\" Target=\"theme/theme1.xml\"/>")
        sb.append("<Relationship Id=\"$numberingRid\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/numbering\" Target=\"numbering.xml\"/>")
        if (headerRid != null) {
            sb.append("<Relationship Id=\"$headerRid\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/header\" Target=\"header1.xml\"/>")
        }
        if (footerRid != null) {
            sb.append("<Relationship Id=\"$footerRid\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/footer\" Target=\"footer1.xml\"/>")
        }
        for ((rId, target) in mediaRels) {
            sb.append("<Relationship Id=\"$rId\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/image\" Target=\"$target\"/>")
        }
        for ((rId, url) in hyperlinkRels) {
            sb.append("<Relationship Id=\"$rId\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/hyperlink\" Target=\"${sanitizeXmlText(url)}\" TargetMode=\"External\"/>")
        }
        sb.append("</Relationships>")
        return sb.toString()
    }

    private fun buildNumberingXml(): String = """
<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<w:numbering xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
  <w:abstractNum w:abstractNumId="0">
    <w:multiLevelType w:val="hybridMultilevel"/>
    <w:lvl w:ilvl="0">
      <w:start w:val="1"/>
      <w:numFmt w:val="bullet"/>
      <w:lvlText w:val="•"/>
      <w:lvlJc w:val="left"/>
      <w:pPr><w:ind w:left="540" w:hanging="270"/></w:pPr>
    </w:lvl>
    <w:lvl w:ilvl="1">
      <w:start w:val="1"/>
      <w:numFmt w:val="bullet"/>
      <w:lvlText w:val="○"/>
      <w:lvlJc w:val="left"/>
      <w:pPr><w:ind w:left="900" w:hanging="270"/></w:pPr>
    </w:lvl>
    <w:lvl w:ilvl="2">
      <w:start w:val="1"/>
      <w:numFmt w:val="bullet"/>
      <w:lvlText w:val="▪"/>
      <w:lvlJc w:val="left"/>
      <w:pPr><w:ind w:left="1260" w:hanging="270"/></w:pPr>
    </w:lvl>
  </w:abstractNum>
  <w:abstractNum w:abstractNumId="1">
    <w:multiLevelType w:val="hybridMultilevel"/>
    <w:lvl w:ilvl="0">
      <w:start w:val="1"/>
      <w:numFmt w:val="decimal"/>
      <w:lvlText w:val="%1."/>
      <w:lvlJc w:val="left"/>
      <w:pPr><w:ind w:left="540" w:hanging="270"/></w:pPr>
    </w:lvl>
    <w:lvl w:ilvl="1">
      <w:start w:val="1"/>
      <w:numFmt w:val="lowerLetter"/>
      <w:lvlText w:val="%2)"/>
      <w:lvlJc w:val="left"/>
      <w:pPr><w:ind w:left="900" w:hanging="270"/></w:pPr>
    </w:lvl>
    <w:lvl w:ilvl="2">
      <w:start w:val="1"/>
      <w:numFmt w:val="lowerRoman"/>
      <w:lvlText w:val="%3."/>
      <w:lvlJc w:val="left"/>
      <w:pPr><w:ind w:left="1260" w:hanging="270"/></w:pPr>
    </w:lvl>
  </w:abstractNum>
  <w:num w:numId="1"><w:abstractNumId w:val="0"/></w:num>
  <w:num w:numId="2"><w:abstractNumId w:val="1"/></w:num>
</w:numbering>
""".trimIndent()

    private fun buildStylesXml(defaultFont: String): String {
        val f = sanitizeXmlText(defaultFont.ifBlank { "Calibri" })
        return """
<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<w:styles xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
  <w:docDefaults>
    <w:rPrDefault>
      <w:rPr>
        <w:rFonts w:ascii="$f" w:hAnsi="$f" w:cs="Mangal" w:eastAsia="Noto Sans Devanagari"/>
        <w:sz w:val="22"/>
        <w:szCs w:val="22"/>
        <w:lang w:val="en-US" w:bidi="hi-IN"/>
      </w:rPr>
    </w:rPrDefault>
  </w:docDefaults>
  <w:style w:type="paragraph" w:default="1" w:styleId="Normal">
    <w:name w:val="Normal"/>
    <w:pPr><w:spacing w:after="80" w:line="264" w:lineRule="auto"/></w:pPr>
  </w:style>
  <w:style w:type="paragraph" w:styleId="Heading1">
    <w:name w:val="heading 1"/>
    <w:basedOn w:val="Normal"/>
    <w:pPr><w:keepNext/><w:spacing w:before="200" w:after="100"/><w:outlineLvl w:val="0"/></w:pPr>
    <w:rPr><w:b/><w:bCs/><w:color w:val="0F172A"/><w:sz w:val="34"/><w:szCs w:val="34"/></w:rPr>
  </w:style>
  <w:style w:type="paragraph" w:styleId="Heading2">
    <w:name w:val="heading 2"/>
    <w:basedOn w:val="Normal"/>
    <w:pPr><w:keepNext/><w:spacing w:before="160" w:after="80"/><w:outlineLvl w:val="1"/></w:pPr>
    <w:rPr><w:b/><w:bCs/><w:color w:val="1E293B"/><w:sz w:val="28"/><w:szCs w:val="28"/></w:rPr>
  </w:style>
  <w:style w:type="paragraph" w:styleId="Heading3">
    <w:name w:val="heading 3"/>
    <w:basedOn w:val="Normal"/>
    <w:pPr><w:keepNext/><w:spacing w:before="120" w:after="60"/><w:outlineLvl w:val="2"/></w:pPr>
    <w:rPr><w:b/><w:bCs/><w:color w:val="334155"/><w:sz w:val="24"/><w:szCs w:val="24"/></w:rPr>
  </w:style>
  <w:style w:type="paragraph" w:styleId="ListParagraph">
    <w:name w:val="List Paragraph"/>
    <w:basedOn w:val="Normal"/>
    <w:pPr><w:ind w:left="540" w:hanging="270"/><w:spacing w:after="50" w:line="264" w:lineRule="auto"/></w:pPr>
  </w:style>
  <w:style w:type="character" w:styleId="Hyperlink">
    <w:name w:val="Hyperlink"/>
    <w:rPr><w:color w:val="1D4ED8"/><w:u w:val="single"/></w:rPr>
  </w:style>
</w:styles>
""".trimIndent()
    }

    private fun buildSettingsXml(): String = """
<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<w:settings xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
  <w:zoom w:percent="100"/>
  <w:defaultTabStop w:val="720"/>
  <w:compat>
    <w:compatSetting w:name="compatibilityMode" w:uri="http://schemas.microsoft.com/office/word" w:val="15"/>
  </w:compat>
</w:settings>
""".trimIndent()

    private fun buildWebSettingsXml(): String = """
<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<w:webSettings xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
  <w:optimizeForBrowser/>
  <w:allowPNG/>
</w:webSettings>
""".trimIndent()

    private fun buildFontTableXml(): String = """
<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<w:fonts xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
  <w:font w:name="Calibri"><w:family w:val="swiss"/><w:pitch w:val="variable"/></w:font>
  <w:font w:name="Times New Roman"><w:family w:val="roman"/><w:pitch w:val="variable"/></w:font>
  <w:font w:name="Georgia"><w:family w:val="roman"/><w:pitch w:val="variable"/></w:font>
  <w:font w:name="Cambria"><w:family w:val="roman"/><w:pitch w:val="variable"/></w:font>
  <w:font w:name="Courier New"><w:family w:val="modern"/><w:pitch w:val="fixed"/></w:font>
  <w:font w:name="Arial"><w:family w:val="swiss"/><w:pitch w:val="variable"/></w:font>
  <w:font w:name="Helvetica"><w:family w:val="swiss"/><w:pitch w:val="variable"/></w:font>
  <w:font w:name="Verdana"><w:family w:val="swiss"/><w:pitch w:val="variable"/></w:font>
  <w:font w:name="Tahoma"><w:family w:val="swiss"/><w:pitch w:val="variable"/></w:font>
  <w:font w:name="Mangal"><w:family w:val="swiss"/><w:pitch w:val="variable"/></w:font>
  <w:font w:name="Noto Sans Devanagari"><w:family w:val="swiss"/><w:pitch w:val="variable"/></w:font>
  <w:font w:name="Noto Sans Arabic"><w:family w:val="swiss"/><w:pitch w:val="variable"/></w:font>
</w:fonts>
""".trimIndent()

    private fun buildThemeXml(): String = """
<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<a:theme xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main" name="Office Theme">
  <a:themeElements>
    <a:clrScheme name="Office">
      <a:dk1><a:sysClr val="windowText" lastClr="000000"/></a:dk1>
      <a:lt1><a:sysClr val="window" lastClr="FFFFFF"/></a:lt1>
      <a:dk2><a:srgbClr val="1E293B"/></a:dk2>
      <a:lt2><a:srgbClr val="F1F5F9"/></a:lt2>
      <a:accent1><a:srgbClr val="1D4ED8"/></a:accent1>
      <a:accent2><a:srgbClr val="0F766E"/></a:accent2>
      <a:accent3><a:srgbClr val="D97706"/></a:accent3>
      <a:accent4><a:srgbClr val="7C3AED"/></a:accent4>
      <a:accent5><a:srgbClr val="DC2626"/></a:accent5>
      <a:accent6><a:srgbClr val="16A34A"/></a:accent6>
      <a:hlink><a:srgbClr val="1D4ED8"/></a:hlink>
      <a:folHlink><a:srgbClr val="7C3AED"/></a:folHlink>
    </a:clrScheme>
    <a:fontScheme name="Office">
      <a:majorFont><a:latin typeface="Calibri"/><a:ea typeface=""/><a:cs typeface="Mangal"/></a:majorFont>
      <a:minorFont><a:latin typeface="Calibri"/><a:ea typeface=""/><a:cs typeface="Mangal"/></a:minorFont>
    </a:fontScheme>
    <a:fmtScheme name="Office">
      <a:fillStyleLst>
        <a:solidFill><a:schemeClr val="phClr"/></a:solidFill>
        <a:solidFill><a:schemeClr val="phClr"/></a:solidFill>
        <a:solidFill><a:schemeClr val="phClr"/></a:solidFill>
      </a:fillStyleLst>
      <a:lnStyleLst>
        <a:ln w="6350"><a:solidFill><a:schemeClr val="phClr"/></a:solidFill></a:ln>
        <a:ln w="12700"><a:solidFill><a:schemeClr val="phClr"/></a:solidFill></a:ln>
        <a:ln w="19050"><a:solidFill><a:schemeClr val="phClr"/></a:solidFill></a:ln>
      </a:lnStyleLst>
      <a:effectStyleLst>
        <a:effectStyle><a:effectLst/></a:effectStyle>
        <a:effectStyle><a:effectLst/></a:effectStyle>
        <a:effectStyle><a:effectLst/></a:effectStyle>
      </a:effectStyleLst>
      <a:bgFillStyleLst>
        <a:solidFill><a:schemeClr val="phClr"/></a:solidFill>
        <a:solidFill><a:schemeClr val="phClr"/></a:solidFill>
        <a:solidFill><a:schemeClr val="phClr"/></a:solidFill>
      </a:bgFillStyleLst>
    </a:fmtScheme>
  </a:themeElements>
</a:theme>
""".trimIndent()

    private fun buildHeaderXml(text: String): String = """
<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<w:hdr xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
  <w:p>
    <w:pPr><w:jc w:val="center"/><w:pBdr><w:bottom w:val="single" w:sz="4" w:space="2" w:color="CBD5E1"/></w:pBdr></w:pPr>
    <w:r><w:rPr><w:color w:val="64748B"/><w:sz w:val="18"/></w:rPr><w:t xml:space="preserve">${sanitizeXmlText(text)}</w:t></w:r>
  </w:p>
</w:hdr>
""".trimIndent()

    private fun buildFooterXml(customFooterText: String? = null, includePageNumbers: Boolean = true): String {
        val clean = customFooterText?.trim()?.takeIf { it.isNotEmpty() }
        val inner = buildString {
            if (clean != null) {
                append("<w:r><w:rPr><w:color w:val=\"64748B\"/><w:sz w:val=\"18\"/></w:rPr><w:t xml:space=\"preserve\">${sanitizeXmlText(clean)}</w:t></w:r>")
                if (includePageNumbers) {
                    append("<w:r><w:rPr><w:color w:val=\"64748B\"/><w:sz w:val=\"18\"/></w:rPr><w:t xml:space=\"preserve\">  |  </w:t></w:r>")
                }
            }
            if (includePageNumbers) {
                append("<w:r><w:rPr><w:color w:val=\"64748B\"/><w:sz w:val=\"18\"/></w:rPr><w:t xml:space=\"preserve\">Page </w:t></w:r>")
                append("<w:fldSimple w:instr=\" PAGE \"><w:r><w:rPr><w:color w:val=\"64748B\"/><w:sz w:val=\"18\"/></w:rPr><w:t>1</w:t></w:r></w:fldSimple>")
                append("<w:r><w:rPr><w:color w:val=\"64748B\"/><w:sz w:val=\"18\"/></w:rPr><w:t xml:space=\"preserve\"> of </w:t></w:r>")
                append("<w:fldSimple w:instr=\" NUMPAGES \"><w:r><w:rPr><w:color w:val=\"64748B\"/><w:sz w:val=\"18\"/></w:rPr><w:t>1</w:t></w:r></w:fldSimple>")
            }
        }
        return """
<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<w:ftr xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
  <w:p>
    <w:pPr><w:jc w:val="center"/><w:pBdr><w:top w:val="single" w:sz="4" w:space="2" w:color="CBD5E1"/></w:pBdr></w:pPr>
    $inner
  </w:p>
</w:ftr>
""".trimIndent()
    }

    private fun buildDocumentXml(bodyInnerXml: String): String = """
<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main"
  xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships"
  xmlns:wp="http://schemas.openxmlformats.org/drawingml/2006/wordprocessingDrawing"
  xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main"
  xmlns:pic="http://schemas.openxmlformats.org/drawingml/2006/picture">
  <w:body>
    $bodyInnerXml
  </w:body>
</w:document>
""".trimIndent()
}
