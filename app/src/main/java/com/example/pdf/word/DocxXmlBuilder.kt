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

data class DocxRunSpec(
    val text: String,
    val isBold: Boolean = false,
    val isItalic: Boolean = false,
    val isUnderline: Boolean = false,
    val isStrike: Boolean = false,
    val fontSizePt: Float? = null,
    val fontName: String? = null,
    val colorRgbHex: String? = null,
    val highlightName: String? = null
)

sealed interface DocxBodyElement {
    data class Paragraph(
        val runs: List<DocxRunSpec>,
        val align: DocxAlign = DocxAlign.LEFT,
        val styleId: String? = null,
        val spaceBeforeTwips: Int = 0,
        val spaceAfterTwips: Int = 80,
        val indentLeftTwips: Int = 0,
        val bgRgbHex: String? = null,
        val bottomBorderRgbHex: String? = null,
        val keepNext: Boolean = false
    ) : DocxBodyElement

    data class Table(
        val rows: List<DocxTableRowSpec>,
        val colWidthsTwips: List<Int>,
        val borderColorRgbHex: String = "94A3B8"
    ) : DocxBodyElement

    data class Image(
        val mediaBytes: ByteArray,
        val extension: String, // "jpg" or "png"
        val widthPt: Float,
        val heightPt: Float,
        val align: DocxAlign = DocxAlign.CENTER,
        val name: String = "Diagram"
    ) : DocxBodyElement {
        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (other !is Image) return false
            return mediaBytes.contentEquals(other.mediaBytes) &&
                extension == other.extension &&
                widthPt == other.widthPt &&
                heightPt == other.heightPt &&
                align == other.align &&
                name == other.name
        }

        override fun hashCode(): Int {
            var result = mediaBytes.contentHashCode()
            result = 31 * result + extension.hashCode()
            result = 31 * result + widthPt.hashCode()
            result = 31 * result + heightPt.hashCode()
            result = 31 * result + align.hashCode()
            result = 31 * result + name.hashCode()
            return result
        }
    }

    data object PageBreak : DocxBodyElement
}

data class DocxTableRowSpec(
    val cells: List<DocxTableCellSpec>,
    val isHeader: Boolean = false
)

data class DocxTableCellSpec(
    val paragraphs: List<DocxBodyElement.Paragraph>,
    val bgRgbHex: String? = null,
    val gridSpan: Int = 1
)

data class DocxPageSectionSpec(
    val widthPt: Float = 595.28f,   // A4 default
    val heightPt: Float = 841.89f,
    val marginTopPt: Float = 36f,
    val marginBottomPt: Float = 36f,
    val marginLeftPt: Float = 36f,
    val marginRightPt: Float = 36f
) {
    val isLandscape: Boolean get() = widthPt > heightPt
    val printableWidthPt: Float get() = (widthPt - marginLeftPt - marginRightPt).coerceAtLeast(72f)
}

data class DocxDocumentSpec(
    val title: String,
    val elements: List<DocxBodyElement>,
    val section: DocxPageSectionSpec = DocxPageSectionSpec(),
    val includePageFooter: Boolean = true,
    val defaultFontName: String = "Calibri"
)

/**
 * Pure-Kotlin OOXML (.docx) archive writer.
 * Generates standards-compliant Microsoft Word 2007+ files compatible with Microsoft Word,
 * Google Docs, LibreOffice, and Narayani's built-in Word viewer with zero external dependencies.
 */
object DocxXmlBuilder {

    private const val TWIPS_PER_PT = 20.0
    private const val EMU_PER_PT = 12700.0

    /**
     * Strips illegal XML 1.0 control characters frequently found in extracted PDF streams
     * and escapes XML special characters so Microsoft Word never rejects the document.
     */
    fun sanitizeXmlText(raw: String): String {
        if (raw.isEmpty()) return ""
        val sb = StringBuilder(raw.length + 16)
        for (ch in raw) {
            val code = ch.code
            val allowed = code == 0x09 || code == 0x0A || code == 0x0D ||
                (code in 0x20..0xD7FF) || (code in 0xE000..0xFFFD)
            if (!allowed) continue
            when (ch) {
                '&' -> sb.append("&amp;")
                '<' -> sb.append("&lt;")
                '>' -> sb.append("&gt;")
                '"' -> sb.append("&quot;")
                '\'' -> sb.append("&apos;")
                else -> sb.append(ch)
            }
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

        val mediaList = mutableListOf<MediaEntry>()
        val usedExtensions = linkedSetOf<String>()
        var nextRid = 1
        val stylesRid = "rId${nextRid++}"
        val settingsRid = "rId${nextRid++}"
        val footerRid = if (spec.includePageFooter) "rId${nextRid++}" else null

        val bodyXml = StringBuilder(64 * 1024)
        var docPrId = 1

        for (element in spec.elements) {
            when (element) {
                is DocxBodyElement.Paragraph -> {
                    bodyXml.append(renderParagraphXml(element))
                }
                is DocxBodyElement.Table -> {
                    bodyXml.append(renderTableXml(element))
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
                    bodyXml.append("<w:p><w:r><w:br w:type=\"page\"/></w:r></w:p>\n")
                }
            }
        }

        // Ensure valid non-empty body
        if (spec.elements.isEmpty()) {
            bodyXml.append("<w:p><w:r><w:t></w:t></w:r></w:p>\n")
        }

        val sect = spec.section
        val pgWT = (sect.widthPt * TWIPS_PER_PT).toInt().coerceIn(2880, 31680)
        val pgHT = (sect.heightPt * TWIPS_PER_PT).toInt().coerceIn(2880, 31680)
        val marT = (sect.marginTopPt * TWIPS_PER_PT).toInt().coerceIn(0, 4320)
        val marB = (sect.marginBottomPt * TWIPS_PER_PT).toInt().coerceIn(0, 4320)
        val marL = (sect.marginLeftPt * TWIPS_PER_PT).toInt().coerceIn(0, 4320)
        val marR = (sect.marginRightPt * TWIPS_PER_PT).toInt().coerceIn(0, 4320)
        val footerDist = (marB / 2).coerceIn(0, 720)
        val orientAttr = if (sect.isLandscape) " w:orient=\"landscape\"" else ""

        bodyXml.append("<w:sectPr>")
        if (footerRid != null) {
            bodyXml.append("<w:footerReference w:type=\"default\" r:id=\"$footerRid\"/>")
        }
        bodyXml.append("<w:pgSz w:w=\"$pgWT\" w:h=\"$pgHT\"$orientAttr/>")
        bodyXml.append("<w:pgMar w:top=\"$marT\" w:right=\"$marR\" w:bottom=\"$marB\" w:left=\"$marL\" w:header=\"360\" w:footer=\"$footerDist\" w:gutter=\"0\"/>")
        bodyXml.append("</w:sectPr>")

        ZipOutputStream(outputStream).use { zip ->
            writeUtf8Entry(zip, "[Content_Types].xml", buildContentTypesXml(usedExtensions, footerRid != null))
            writeUtf8Entry(zip, "_rels/.rels", buildRootRelsXml())
            writeUtf8Entry(zip, "docProps/core.xml", buildCorePropsXml(spec.title))
            writeUtf8Entry(zip, "word/_rels/document.xml.rels", buildDocumentRelsXml(stylesRid, settingsRid, footerRid, mediaList.map { it.rId to it.pathInWord }))
            writeUtf8Entry(zip, "word/styles.xml", buildStylesXml(spec.defaultFontName))
            writeUtf8Entry(zip, "word/settings.xml", buildSettingsXml())
            if (footerRid != null) {
                writeUtf8Entry(zip, "word/footer1.xml", buildFooterXml())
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

    private fun writeUtf8Entry(zip: ZipOutputStream, name: String, content: String) {
        zip.putNextEntry(ZipEntry(name))
        zip.write(content.toByteArray(StandardCharsets.UTF_8))
        zip.closeEntry()
    }

    private fun renderParagraphXml(p: DocxBodyElement.Paragraph): String {
        val sb = StringBuilder(256)
        sb.append("<w:p><w:pPr>")
        p.styleId?.takeIf { it.isNotBlank() }?.let {
            sb.append("<w:pStyle w:val=\"${sanitizeXmlText(it)}\"/>")
        }
        if (p.keepNext) {
            sb.append("<w:keepNext/>")
        }
        if (p.bottomBorderRgbHex != null) {
            val hex = normalizeHexRgb(p.bottomBorderRgbHex) ?: "CBD5E1"
            sb.append("<w:pBdr><w:bottom w:val=\"single\" w:sz=\"6\" w:space=\"2\" w:color=\"$hex\"/></w:pBdr>")
        }
        normalizeHexRgb(p.bgRgbHex)?.let { hex ->
            sb.append("<w:shd w:val=\"clear\" w:color=\"auto\" w:fill=\"$hex\"/>")
        }
        sb.append("<w:spacing w:before=\"${p.spaceBeforeTwips.coerceAtLeast(0)}\" w:after=\"${p.spaceAfterTwips.coerceAtLeast(0)}\" w:line=\"264\" w:lineRule=\"auto\"/>")
        if (p.indentLeftTwips > 0) {
            sb.append("<w:ind w:left=\"${p.indentLeftTwips}\"/>")
        }
        if (p.align != DocxAlign.LEFT) {
            sb.append("<w:jc w:val=\"${p.align.xmlValue}\"/>")
        }
        sb.append("</w:pPr>")

        for (run in p.runs) {
            if (run.text.isEmpty()) continue
            sb.append(renderRunXml(run))
        }
        sb.append("</w:p>\n")
        return sb.toString()
    }

    private fun renderRunXml(run: DocxRunSpec): String {
        val sb = StringBuilder(128)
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
        run.fontSizePt?.let { pt ->
            val halfPts = (pt * 2f).toInt().coerceIn(12, 144)
            sb.append("<w:sz w:val=\"$halfPts\"/><w:szCs w:val=\"$halfPts\"/>")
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

    private fun renderTableXml(table: DocxBodyElement.Table): String {
        if (table.rows.isEmpty()) return ""
        val borderHex = normalizeHexRgb(table.borderColorRgbHex) ?: "94A3B8"
        val sb = StringBuilder(1024)
        val totalWidth = table.colWidthsTwips.sum().coerceAtLeast(1440)
        sb.append("<w:tbl>")
        sb.append("<w:tblPr>")
        sb.append("<w:tblW w:w=\"$totalWidth\" w:type=\"dxa\"/>")
        sb.append("<w:tblBorders>")
        listOf("top", "left", "bottom", "right", "insideH", "insideV").forEach { side ->
            sb.append("<w:$side w:val=\"single\" w:sz=\"4\" w:space=\"0\" w:color=\"$borderHex\"/>")
        }
        sb.append("</w:tblBorders>")
        sb.append("<w:tblCellMar><w:top w:w=\"60\" w:type=\"dxa\"/><w:left w:w=\"90\" w:type=\"dxa\"/><w:bottom w:w=\"60\" w:type=\"dxa\"/><w:right w:w=\"90\" w:type=\"dxa\"/></w:tblCellMar>")
        sb.append("<w:tblLayout w:type=\"fixed\"/>")
        sb.append("</w:tblPr>")

        sb.append("<w:tblGrid>")
        for (colW in table.colWidthsTwips) {
            sb.append("<w:gridCol w:w=\"${colW.coerceAtLeast(360)}\"/>")
        }
        sb.append("</w:tblGrid>")

        for (row in table.rows) {
            sb.append("<w:tr>")
            if (row.isHeader) {
                sb.append("<w:trPr><w:tblHeader/></w:trPr>")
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
                normalizeHexRgb(cell.bgRgbHex)?.let { hex ->
                    sb.append("<w:shd w:val=\"clear\" w:color=\"auto\" w:fill=\"$hex\"/>")
                }
                sb.append("<w:vAlign w:val=\"top\"/>")
                sb.append("</w:tcPr>")
                if (cell.paragraphs.isEmpty()) {
                    sb.append("<w:p/>")
                } else {
                    for (p in cell.paragraphs) {
                        sb.append(renderParagraphXml(p))
                    }
                }
                sb.append("</w:tc>")
            }
            sb.append("</w:tr>")
        }
        sb.append("</w:tbl>\n")
        return sb.toString()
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
<w:p><w:pPr><w:spacing w:before="0" w:after="40"/>$jc</w:pPr><w:r><w:drawing>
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

    private fun buildContentTypesXml(imageExtensions: Set<String>, hasFooter: Boolean): String {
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
        sb.append("<Override PartName=\"/docProps/core.xml\" ContentType=\"application/vnd.openxmlformats-package.core-properties+xml\"/>")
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

    private fun buildDocumentRelsXml(
        stylesRid: String,
        settingsRid: String,
        footerRid: String?,
        mediaRels: List<Pair<String, String>>
    ): String {
        val sb = StringBuilder()
        sb.append("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>")
        sb.append("<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">")
        sb.append("<Relationship Id=\"$stylesRid\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles\" Target=\"styles.xml\"/>")
        sb.append("<Relationship Id=\"$settingsRid\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/settings\" Target=\"settings.xml\"/>")
        if (footerRid != null) {
            sb.append("<Relationship Id=\"$footerRid\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/footer\" Target=\"footer1.xml\"/>")
        }
        for ((rId, target) in mediaRels) {
            sb.append("<Relationship Id=\"$rId\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/image\" Target=\"$target\"/>")
        }
        sb.append("</Relationships>")
        return sb.toString()
    }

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

    private fun buildFooterXml(): String = """
<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<w:ftr xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
  <w:p>
    <w:pPr><w:jc w:val="center"/></w:pPr>
    <w:r><w:rPr><w:color w:val="64748B"/><w:sz w:val="18"/></w:rPr><w:t xml:space="preserve">Page </w:t></w:r>
    <w:fldSimple w:instr=" PAGE "><w:r><w:rPr><w:color w:val="64748B"/><w:sz w:val="18"/></w:rPr><w:t>1</w:t></w:r></w:fldSimple>
    <w:r><w:rPr><w:color w:val="64748B"/><w:sz w:val="18"/></w:rPr><w:t xml:space="preserve"> of </w:t></w:r>
    <w:fldSimple w:instr=" NUMPAGES "><w:r><w:rPr><w:color w:val="64748B"/><w:sz w:val="18"/></w:rPr><w:t>1</w:t></w:r></w:fldSimple>
  </w:p>
</w:ftr>
""".trimIndent()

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
