package com.example.reader

import android.content.Context
import android.net.Uri
import android.os.Environment
import android.util.Base64
import android.util.Xml
import com.example.data.local.DocumentType
import com.example.data.local.PdfEntity
import com.example.util.ScriptFontMapper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.nio.charset.StandardCharsets
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

data class LoadedWordEditorData(
    val htmlBody: String,
    val hasMacros: Boolean = false,
    val vbaProjectBytes: ByteArray? = null,
    val sourceFormatLabel: String = "DOCX",
    val statusNote: String? = null
)

data class LoadedSheetEditorData(
    val sheetsJson: String,
    val hasMacros: Boolean = false,
    val vbaProjectBytes: ByteArray? = null,
    val sourceFormatLabel: String = "XLSX",
    val statusNote: String? = null
)

data class EditorSaveResult(
    val success: Boolean,
    val savedFile: File? = null,
    val savedUriString: String? = null,
    val savedDisplayName: String = "",
    val savedAsCopy: Boolean = false,
    val errorMessage: String? = null
)

/**
 * Serializer for the on-device WebView Office Editor.
 *
 * Reads DOCX/DOCM/DOC/ODT/TXT/MD/RTF and XLSX/XLSM/XLS/ODS/CSV into WebView-editable
 * HTML or sheet JSON, and saves edits back into clean OpenXML (.docx/.docm/.xlsx/.xlsm)
 * ZIP containers while preserving embedded VBA macro blobs untouched (without executing them).
 */
object OfficeEditorSerializer {

    private const val MAX_EMBEDDED_IMAGE_BYTES = 300 * 1024
    private const val MAX_EMBEDDED_IMAGES = 12
    private const val MIN_DEFAULT_ROWS = 18
    private const val MIN_DEFAULT_COLS = 8
    private const val MAX_EDITABLE_ROWS = 400
    private const val MAX_EDITABLE_COLS = 40

    fun isSpreadsheetEntity(entity: PdfEntity): Boolean {
        val ext = entity.title.substringAfterLast('.', "").lowercase()
        return entity.documentType == DocumentType.EXCEL ||
            ext in setOf("xlsx", "xls", "xlsm", "ods", "csv", "tsv")
    }

    suspend fun loadForWordEditor(
        context: Context?,
        entity: PdfEntity
    ): LoadedWordEditorData = withContext(Dispatchers.IO) {
        val file = File(entity.path)
        val name = entity.title.ifBlank { file.name }
        val ext = name.substringAfterLast('.', "").lowercase()
        val rawBytes = readEntityBytes(context, file, entity.uriString)

        if (rawBytes == null || rawBytes.isEmpty()) {
            return@withContext LoadedWordEditorData(
                htmlBody = "<p><br></p>",
                sourceFormatLabel = ext.uppercase().ifBlank { "DOC" },
                statusNote = "Unable to read existing content; starting with a blank page."
            )
        }

        // Preserve VBA macro binary if present (never execute macros)
        val vbaBytes = if (ext in setOf("docx", "docm", "dotx", "dotm") || isZipHeader(rawBytes)) {
            extractZipEntryBytes(rawBytes, "word/vbaProject.bin")
        } else null
        val hasMacros = vbaBytes != null

        when (ext) {
            "odt" -> {
                val odtHtml = parseOdtToHtml(rawBytes)
                LoadedWordEditorData(
                    htmlBody = odtHtml.ifBlank { "<p><br></p>" },
                    hasMacros = hasMacros,
                    vbaProjectBytes = vbaBytes,
                    sourceFormatLabel = "ODT",
                    statusNote = "OpenDocument Writer (.odt) loaded. Saving creates an editable .docx copy."
                )
            }
            "txt", "md", "log" -> {
                val text = String(rawBytes, StandardCharsets.UTF_8)
                val html = text.split("\n").joinToString("") { line ->
                    if (line.isBlank()) "<p><br></p>"
                    else "<p>${ScriptFontMapper.toScriptAwareHtml(line, ScriptFontMapper.HindiFontMode.AUTO)}</p>"
                }
                LoadedWordEditorData(
                    htmlBody = html.ifBlank { "<p><br></p>" },
                    sourceFormatLabel = ext.uppercase(),
                    statusNote = "Saving creates an editable .docx document to preserve formatting."
                )
            }
            "rtf" -> {
                val plain = stripSimpleRtf(String(rawBytes, StandardCharsets.UTF_8))
                val html = plain.split("\n").joinToString("") { line ->
                    if (line.isBlank()) "<p><br></p>"
                    else "<p>${ScriptFontMapper.toScriptAwareHtml(line, ScriptFontMapper.HindiFontMode.AUTO)}</p>"
                }
                LoadedWordEditorData(
                    htmlBody = html.ifBlank { "<p><br></p>" },
                    sourceFormatLabel = "RTF",
                    statusNote = "Saving creates an editable .docx document."
                )
            }
            else -> {
                val tempInput = if (file.exists() && file.canRead() && file.length() > 0L) file else {
                    val tmp = File(context?.cacheDir ?: File(System.getProperty("java.io.tmpdir") ?: "."), "webedit_${System.nanoTime()}.$ext")
                    tmp.writeBytes(rawBytes)
                    tmp
                }
                val isTemp = tempInput != file
                try {
                    val doc = OfficeDocumentHelper.parseWordDocument(
                        file = tempInput,
                        context = context,
                        uriString = if (isTemp) null else entity.uriString
                    )
                    if (doc.isEncrypted) {
                        return@withContext LoadedWordEditorData(
                            htmlBody = "<p><strong>Password-protected document.</strong> Unlock this file before editing.</p>",
                            sourceFormatLabel = ext.uppercase().ifBlank { "DOCX" },
                            statusNote = "Encrypted document cannot be modified."
                        )
                    }
                    val html = wordDocumentToEditorHtml(doc)
                    val note = when {
                        hasMacros -> "Macros preserved untouched (not executed)."
                        ext == "doc" -> "Legacy .doc loaded. Saving creates a modern .docx copy."
                        else -> null
                    }
                    LoadedWordEditorData(
                        htmlBody = html.ifBlank { "<p><br></p>" },
                        hasMacros = hasMacros,
                        vbaProjectBytes = vbaBytes,
                        sourceFormatLabel = ext.uppercase().ifBlank { "DOCX" },
                        statusNote = note
                    )
                } finally {
                    if (isTemp) tempInput.delete()
                }
            }
        }
    }

    suspend fun loadForSheetEditor(
        context: Context?,
        entity: PdfEntity
    ): LoadedSheetEditorData = withContext(Dispatchers.IO) {
        val file = File(entity.path)
        val name = entity.title.ifBlank { file.name }
        val ext = name.substringAfterLast('.', "").lowercase()
        val rawBytes = readEntityBytes(context, file, entity.uriString)

        if (rawBytes == null || rawBytes.isEmpty()) {
            val defaultJson = buildDefaultSheetsJson(listOf("Sheet1" to emptyList()))
            return@withContext LoadedSheetEditorData(
                sheetsJson = defaultJson,
                sourceFormatLabel = ext.uppercase().ifBlank { "XLSX" },
                statusNote = "Starting with a blank workbook."
            )
        }

        val vbaBytes = if (ext in setOf("xlsx", "xlsm") || isZipHeader(rawBytes)) {
            extractZipEntryBytes(rawBytes, "xl/vbaProject.bin")
        } else null
        val hasMacros = vbaBytes != null

        when (ext) {
            "xlsx", "xlsm" -> {
                val sheets = parseXlsxWithFormulas(rawBytes)
                val json = if (sheets.isNotEmpty()) buildDefaultSheetsJson(sheets) else {
                    buildDefaultSheetsJson(listOf("Sheet1" to emptyList()))
                }
                LoadedSheetEditorData(
                    sheetsJson = json,
                    hasMacros = hasMacros,
                    vbaProjectBytes = vbaBytes,
                    sourceFormatLabel = ext.uppercase(),
                    statusNote = if (hasMacros) "Macros preserved untouched (not executed)." else null
                )
            }
            "ods" -> {
                val sheets = parseOdsWithFormulas(rawBytes)
                val json = if (sheets.isNotEmpty()) buildDefaultSheetsJson(sheets) else {
                    buildDefaultSheetsJson(listOf("Sheet1" to emptyList()))
                }
                LoadedSheetEditorData(
                    sheetsJson = json,
                    hasMacros = hasMacros,
                    vbaProjectBytes = vbaBytes,
                    sourceFormatLabel = "ODS",
                    statusNote = "OpenDocument Calc (.ods) loaded. Saving creates an editable .xlsx copy."
                )
            }
            "csv", "tsv" -> {
                val delim = if (ext == "tsv") '\t' else ','
                val rows = parseDelimitedText(String(rawBytes, StandardCharsets.UTF_8), delim)
                LoadedSheetEditorData(
                    sheetsJson = buildDefaultSheetsJson(listOf("Sheet1" to rows)),
                    sourceFormatLabel = ext.uppercase(),
                    statusNote = "Saving creates an .xlsx workbook to preserve formulas."
                )
            }
            else -> {
                val tempInput = if (file.exists() && file.canRead() && file.length() > 0L) file else {
                    val tmp = File(context?.cacheDir ?: File(System.getProperty("java.io.tmpdir") ?: "."), "sheetedit_${System.nanoTime()}.$ext")
                    tmp.writeBytes(rawBytes)
                    tmp
                }
                val isTemp = tempInput != file
                try {
                    val parsed = OfficeDocumentHelper.parseExcelDocument(
                        file = tempInput,
                        context = context,
                        uriString = if (isTemp) null else entity.uriString
                    )
                    val sheets = parsed.sheets.map { (sheetName, table) ->
                        val allRows = mutableListOf<List<SheetCellPayload>>()
                        if (table.headers.any { it.isNotBlank() }) {
                            allRows.add(table.headers.map { SheetCellPayload(v = it, f = "") })
                        }
                        table.rows.take(MAX_EDITABLE_ROWS).forEach { r ->
                            allRows.add(r.take(MAX_EDITABLE_COLS).map { SheetCellPayload(v = it, f = "") })
                        }
                        sheetName to allRows.toList()
                    }
                    LoadedSheetEditorData(
                        sheetsJson = buildDefaultSheetsJson(sheets.ifEmpty { listOf("Sheet1" to emptyList<List<SheetCellPayload>>()) }),
                        sourceFormatLabel = ext.uppercase().ifBlank { "XLS" },
                        statusNote = if (ext == "xls") "Legacy .xls loaded. Saving creates an .xlsx copy." else null
                    )
                } finally {
                    if (isTemp) tempInput.delete()
                }
            }
        }
    }

    suspend fun saveWordFromHtml(
        context: Context?,
        entity: PdfEntity,
        htmlBody: String,
        vbaProjectBytes: ByteArray? = null
    ): EditorSaveResult = withContext(Dispatchers.IO) {
        try {
            val origName = entity.title.ifBlank { File(entity.path).name }.ifBlank { "Document.docx" }
            val ext = origName.substringAfterLast('.', "").lowercase()
            val keepAsDocm = vbaProjectBytes != null && ext == "docm"
            val targetExt = if (keepAsDocm) "docm" else "docx"
            val targetName = if (ext == targetExt) origName else "${origName.substringBeforeLast('.')}.$targetExt"

            val docxBytes = buildDocxBytesFromHtml(htmlBody, vbaProjectBytes)
            writeBytesToTarget(
                context = context,
                entity = entity,
                bytes = docxBytes,
                targetFileName = targetName,
                forceCopy = ext !in setOf("docx", "docm")
            )
        } catch (t: Throwable) {
            EditorSaveResult(success = false, errorMessage = t.message ?: "Failed to save Word document")
        }
    }

    suspend fun saveSheetFromJson(
        context: Context?,
        entity: PdfEntity,
        sheetsJson: String,
        vbaProjectBytes: ByteArray? = null
    ): EditorSaveResult = withContext(Dispatchers.IO) {
        try {
            val origName = entity.title.ifBlank { File(entity.path).name }.ifBlank { "Workbook.xlsx" }
            val ext = origName.substringAfterLast('.', "").lowercase()
            val keepAsXlsm = vbaProjectBytes != null && ext == "xlsm"
            val targetExt = if (keepAsXlsm) "xlsm" else "xlsx"
            val targetName = if (ext == targetExt) origName else "${origName.substringBeforeLast('.')}.$targetExt"

            val xlsxBytes = buildXlsxBytesFromJson(sheetsJson, vbaProjectBytes)
            writeBytesToTarget(
                context = context,
                entity = entity,
                bytes = xlsxBytes,
                targetFileName = targetName,
                forceCopy = ext !in setOf("xlsx", "xlsm")
            )
        } catch (t: Throwable) {
            EditorSaveResult(success = false, errorMessage = t.message ?: "Failed to save spreadsheet")
        }
    }

    internal data class SheetCellPayload(val v: String, val f: String = "")

    internal fun wordDocumentToEditorHtml(doc: WordDocument): String {
        val sb = StringBuilder()
        var imgCount = 0
        var inList = false

        fun closeListIfOpen() {
            if (inList) {
                sb.append("</ul>")
                inList = false
            }
        }

        for (para in doc.paragraphs) {
            if (para.isFootnoteOrEndnote) continue

            if (para.isPageBreak) {
                closeListIfOpen()
                sb.append("""<hr class="page-break" data-page-break="true"/>""")
            }

            // Emit rich media blocks (tables / images)
            if (para.mediaElements.isNotEmpty()) {
                for (el in para.mediaElements) {
                    when (el) {
                        is WordMediaElement.TableBlock -> {
                            closeListIfOpen()
                            sb.append("""<table class="doc-table">""")
                            for ((rIdx, row) in el.rows.withIndex()) {
                                sb.append("<tr>")
                                for (cell in row.cells) {
                                    if (cell.vMergeContinue) continue
                                    val tag = if (row.isHeader || rIdx == 0 && el.rows.size > 1 && cell.paragraphs.any { it.isBold }) "th" else "td"
                                    val colspan = if (cell.gridSpan > 1) """ colspan="${cell.gridSpan}"""" else ""
                                    val bgStyle = cell.bgArgb?.let {
                                        "background-color:${argbToCssHex(it)};"
                                    }.orEmpty()
                                    val styleAttr = if (bgStyle.isNotEmpty()) """ style="$bgStyle"""" else ""
                                    sb.append("<$tag$colspan$styleAttr>")
                                    if (cell.paragraphs.isEmpty()) {
                                        sb.append("<br>")
                                    } else {
                                        cell.paragraphs.forEachIndexed { pIdx, cp ->
                                            if (pIdx > 0) sb.append("<br>")
                                            sb.append(runsToHtml(cp))
                                        }
                                    }
                                    sb.append("</$tag>")
                                }
                                sb.append("</tr>")
                            }
                            sb.append("</table>")
                        }
                        is WordMediaElement.ImageBlock -> {
                            if (imgCount < MAX_EMBEDDED_IMAGES && el.imageBytes.size <= MAX_EMBEDDED_IMAGE_BYTES) {
                                closeListIfOpen()
                                val mime = detectImageMime(el.mediaPath, el.imageBytes)
                                val b64 = Base64.encodeToString(el.imageBytes, Base64.NO_WRAP)
                                val wStyle = el.widthDp?.let { "max-width:100%;width:${it.toInt().coerceIn(48, 560)}px;" } ?: "max-width:100%;"
                                sb.append("""<p><img src="data:$mime;base64,$b64" alt="${escapeAttr(el.name)}" style="$wStyle height:auto;"/></p>""")
                                imgCount++
                            }
                        }
                        is WordMediaElement.PageBreakBlock -> {
                            closeListIfOpen()
                            sb.append("""<hr class="page-break" data-page-break="true"/>""")
                        }
                        else -> Unit
                    }
                }
                continue
            }

            if (para.text.isBlank()) {
                closeListIfOpen()
                sb.append("<p><br></p>")
                continue
            }

            val alignCss = when (para.align) {
                WordAlign.CENTER -> "text-align:center;"
                WordAlign.RIGHT -> "text-align:right;"
                WordAlign.JUSTIFY -> "text-align:justify;"
                WordAlign.LEFT -> ""
            }
            val rtlAttr = if (para.isRtl) """ dir="rtl"""" else ""
            val bgCss = para.bgArgb?.let { "background-color:${argbToCssHex(it)};" }.orEmpty()
            val styleCss = "$alignCss$bgCss"
            val styleAttr = if (styleCss.isNotEmpty()) """ style="$styleCss"""" else ""

            if (!para.listPrefix.isNullOrBlank()) {
                if (!inList) {
                    sb.append("<ul>")
                    inList = true
                }
                sb.append("<li$rtlAttr$styleAttr>${runsToHtml(para)}</li>")
            } else {
                closeListIfOpen()
                val tag = when {
                    para.headingLevel == 1 -> "h1"
                    para.headingLevel == 2 -> "h2"
                    para.headingLevel >= 3 -> "h3"
                    para.isHeading -> "h2"
                    else -> "p"
                }
                sb.append("<$tag$rtlAttr$styleAttr>${runsToHtml(para)}</$tag>")
            }
        }
        closeListIfOpen()
        return sb.toString()
    }

    private fun runsToHtml(para: WordParagraph): String {
        val runs = if (para.runs.isNotEmpty()) para.runs else {
            listOf(WordRun(text = para.text, isBold = para.isBold, fontName = para.fontName, detectedFont = para.detectedFont))
        }
        val sb = StringBuilder()
        for (r in runs) {
            if (r.text.isEmpty()) continue
            val isExplicitKruti = r.fontName?.contains("kruti", ignoreCase = true) == true ||
                r.detectedFont == com.example.ui.theme.AppFonts.SupportedFont.KRUTI_DEV
            val innerHtml = if (isExplicitKruti) {
                // Keep explicit Kruti Dev run tagged as Hindi Kruti Dev
                """<span data-script="hi" class="script-kruti">${escapeHtml(r.text)}</span>"""
            } else {
                ScriptFontMapper.toScriptAwareHtml(r.text, ScriptFontMapper.HindiFontMode.AUTO)
            }
            val styles = mutableListOf<String>()
            r.textColorArgb?.let { styles.add("color:${argbToCssHex(it)}") }
            r.highlightArgb?.let { styles.add("background-color:${argbToCssHex(it)}") }
            r.fontSizePt?.let { styles.add("font-size:${it.coerceIn(8f, 44f)}pt") }
            var chunk = if (styles.isNotEmpty()) """<span style="${styles.joinToString(";")}">$innerHtml</span>""" else innerHtml
            if (r.isBold) chunk = "<strong>$chunk</strong>"
            if (r.isItalic) chunk = "<em>$chunk</em>"
            if (r.isUnderline || r.isDoubleUnderline) chunk = "<u>$chunk</u>"
            if (r.isStrike) chunk = "<s>$chunk</s>"
            if (r.vertAlign == WordVertAlign.SUPERSCRIPT) chunk = "<sup>$chunk</sup>"
            if (r.vertAlign == WordVertAlign.SUBSCRIPT) chunk = "<sub>$chunk</sub>"
            if (!r.hyperlinkUrl.isNullOrBlank()) {
                chunk = """<a href="${escapeAttr(r.hyperlinkUrl)}">$chunk</a>"""
            }
            sb.append(chunk)
        }
        return sb.toString()
    }

    // -------------------------------------------------------------------------
    // ODT (OpenDocument Writer) parser -> HTML
    // -------------------------------------------------------------------------

    internal fun parseOdtToHtml(odtBytes: ByteArray): String {
        val contentXml = extractZipEntryBytes(odtBytes, "content.xml") ?: return ""
        val sb = StringBuilder()
        try {
            val parser = createSafePullParser(contentXml)
            var event = parser.eventType
            var inBody = false
            var inPara = false
            var inTable = false
            var inRow = false
            var inCell = false
            var paraTag = "p"
            val paraBuf = StringBuilder()
            while (event != XmlPullParser.END_DOCUMENT) {
                when (event) {
                    XmlPullParser.START_TAG -> {
                        val local = parser.name.substringAfter(':')
                        when (local) {
                            "text" -> inBody = true
                            "table" -> if (inBody) {
                                inTable = true
                                sb.append("""<table class="doc-table">""")
                            }
                            "table-row" -> if (inTable) {
                                inRow = true
                                sb.append("<tr>")
                            }
                            "table-cell" -> if (inRow) {
                                inCell = true
                                sb.append("<td>")
                            }
                            "h" -> if (inBody) {
                                inPara = true
                                val level = parser.getAttributeValue(null, "text:outline-level")?.toIntOrNull()?.coerceIn(1, 3) ?: 1
                                paraTag = "h$level"
                                paraBuf.setLength(0)
                            }
                            "p" -> if (inBody) {
                                inPara = true
                                paraTag = "p"
                                paraBuf.setLength(0)
                            }
                            "line-break" -> if (inPara) paraBuf.append("\n")
                            "tab" -> if (inPara) paraBuf.append("    ")
                            "s" -> if (inPara) {
                                val count = parser.getAttributeValue(null, "text:c")?.toIntOrNull()?.coerceIn(1, 16) ?: 1
                                repeat(count) { paraBuf.append(' ') }
                            }
                        }
                    }
                    XmlPullParser.TEXT -> if (inPara) {
                        paraBuf.append(parser.text.orEmpty())
                    }
                    XmlPullParser.END_TAG -> {
                        val local = parser.name.substringAfter(':')
                        when (local) {
                            "h", "p" -> if (inPara) {
                                val txt = paraBuf.toString()
                                val htmlText = if (txt.isEmpty()) "<br>" else {
                                    txt.split("\n").joinToString("<br>") {
                                        ScriptFontMapper.toScriptAwareHtml(it, ScriptFontMapper.HindiFontMode.AUTO)
                                    }
                                }
                                if (inCell) sb.append(htmlText) else sb.append("<$paraTag>$htmlText</$paraTag>")
                                inPara = false
                            }
                            "table-cell" -> if (inCell) {
                                sb.append("</td>")
                                inCell = false
                            }
                            "table-row" -> if (inRow) {
                                sb.append("</tr>")
                                inRow = false
                            }
                            "table" -> if (inTable) {
                                sb.append("</table>")
                                inTable = false
                            }
                            "text" -> inBody = false
                        }
                    }
                }
                event = parser.next()
            }
        } catch (_: Throwable) {
            return ""
        }
        return sb.toString()
    }

    // -------------------------------------------------------------------------
    // XLSX / XLSM / ODS / CSV parsing with formula preservation
    // -------------------------------------------------------------------------

    internal fun parseXlsxWithFormulas(xlsxBytes: ByteArray): List<Pair<String, List<List<SheetCellPayload>>>> {
        val entries = readZipEntriesMap(xlsxBytes, maxEntries = 128, maxSingleBytes = 12 * 1024 * 1024)
        val sharedStrings = entries["xl/sharedStrings.xml"]?.let { parseSharedStrings(it) } ?: emptyList()
        val workbookXml = entries["xl/workbook.xml"] ?: return emptyList()
        val relsXml = entries["xl/_rels/workbook.xml.rels"]

        val ridToTarget = mutableMapOf<String, String>()
        if (relsXml != null) {
            val parser = createSafePullParser(relsXml)
            var ev = parser.eventType
            while (ev != XmlPullParser.END_DOCUMENT) {
                if (ev == XmlPullParser.START_TAG && parser.name.substringAfter(':') == "Relationship") {
                    val id = getAttrAnyNs(parser, "Id").orEmpty()
                    val target = getAttrAnyNs(parser, "Target").orEmpty()
                    if (id.isNotBlank() && target.isNotBlank()) {
                        val normalized = when {
                            target.startsWith("/") -> target.trimStart('/')
                            target.startsWith("xl/") -> target
                            else -> "xl/$target"
                        }
                        ridToTarget[id] = normalized
                    }
                }
                ev = parser.next()
            }
        }

        val sheetSpecs = mutableListOf<Pair<String, String>>()
        run {
            val parser = createSafePullParser(workbookXml)
            var ev = parser.eventType
            var idx = 1
            while (ev != XmlPullParser.END_DOCUMENT) {
                if (ev == XmlPullParser.START_TAG && parser.name.substringAfter(':') == "sheet") {
                    val name = getAttrAnyNs(parser, "name")?.ifBlank { "Sheet$idx" } ?: "Sheet$idx"
                    val rid = getAttrAnyNs(parser, "id").orEmpty()
                    val path = ridToTarget[rid] ?: "xl/worksheets/sheet$idx.xml"
                    sheetSpecs.add(name to path)
                    idx++
                }
                ev = parser.next()
            }
        }

        val results = mutableListOf<Pair<String, List<List<SheetCellPayload>>>>()
        for ((name, path) in sheetSpecs.take(16)) {
            val sheetBytes = entries[path] ?: continue
            val rows = parseXlsxSheetXml(sheetBytes, sharedStrings)
            results.add(name to rows)
        }
        return results
    }

    private fun parseSharedStrings(xmlBytes: ByteArray): List<String> {
        val list = mutableListOf<String>()
        val parser = createSafePullParser(xmlBytes)
        var ev = parser.eventType
        var inSi = false
        var inT = false
        val buf = StringBuilder()
        while (ev != XmlPullParser.END_DOCUMENT) {
            when (ev) {
                XmlPullParser.START_TAG -> when (parser.name.substringAfter(':')) {
                    "si" -> { inSi = true; buf.setLength(0) }
                    "t" -> if (inSi) inT = true
                }
                XmlPullParser.TEXT -> if (inSi && inT) buf.append(parser.text.orEmpty())
                XmlPullParser.END_TAG -> when (parser.name.substringAfter(':')) {
                    "t" -> inT = false
                    "si" -> {
                        list.add(buf.toString())
                        inSi = false
                    }
                }
            }
            ev = parser.next()
        }
        return list
    }

    private fun parseXlsxSheetXml(
        sheetBytes: ByteArray,
        sharedStrings: List<String>
    ): List<List<SheetCellPayload>> {
        val rowMap = mutableMapOf<Int, MutableMap<Int, SheetCellPayload>>()
        var maxRow = 0
        var maxCol = 0

        val parser = createSafePullParser(sheetBytes)
        var ev = parser.eventType
        var curRow = 0
        var curCol = 0
        var curType = ""
        var inF = false
        var inV = false
        var inT = false
        val fBuf = StringBuilder()
        val vBuf = StringBuilder()
        val tBuf = StringBuilder()
        var inCell = false

        while (ev != XmlPullParser.END_DOCUMENT) {
            when (ev) {
                XmlPullParser.START_TAG -> when (parser.name.substringAfter(':')) {
                    "row" -> {
                        curRow = (getAttrAnyNs(parser, "r")?.toIntOrNull()?.minus(1)) ?: curRow
                        curCol = 0
                    }
                    "c" -> {
                        inCell = true
                        val ref = getAttrAnyNs(parser, "r").orEmpty()
                        if (ref.isNotBlank()) {
                            val parsed = parseCellRef(ref)
                            if (parsed != null) {
                                curRow = parsed.first
                                curCol = parsed.second
                            }
                        }
                        curType = getAttrAnyNs(parser, "t").orEmpty()
                        fBuf.setLength(0)
                        vBuf.setLength(0)
                        tBuf.setLength(0)
                    }
                    "f" -> if (inCell) inF = true
                    "v" -> if (inCell) inV = true
                    "t" -> if (inCell) inT = true
                }
                XmlPullParser.TEXT -> if (inCell) {
                    val txt = parser.text.orEmpty()
                    if (inF) fBuf.append(txt)
                    else if (inV) vBuf.append(txt)
                    else if (inT) tBuf.append(txt)
                }
                XmlPullParser.END_TAG -> when (parser.name.substringAfter(':')) {
                    "f" -> inF = false
                    "v" -> inV = false
                    "t" -> inT = false
                    "c" -> if (inCell) {
                        if (curRow in 0 until MAX_EDITABLE_ROWS && curCol in 0 until MAX_EDITABLE_COLS) {
                            val rawVal = when (curType) {
                                "s" -> vBuf.toString().toIntOrNull()?.let { sharedStrings.getOrNull(it) }.orEmpty()
                                "inlineStr", "str" -> if (tBuf.isNotEmpty()) tBuf.toString() else vBuf.toString()
                                "b" -> if (vBuf.toString() == "1") "TRUE" else "FALSE"
                                else -> vBuf.toString()
                            }
                            val rawFormula = fBuf.toString().trim()
                            val formula = if (rawFormula.isNotEmpty()) {
                                if (rawFormula.startsWith("=")) rawFormula else "=$rawFormula"
                            } else ""
                            if (rawVal.isNotEmpty() || formula.isNotEmpty()) {
                                val cols = rowMap.getOrPut(curRow) { mutableMapOf() }
                                cols[curCol] = SheetCellPayload(v = rawVal, f = formula)
                                if (curRow > maxRow) maxRow = curRow
                                if (curCol > maxCol) maxCol = curCol
                            }
                        }
                        curCol++
                        inCell = false
                    }
                    "row" -> curRow++
                }
            }
            ev = parser.next()
        }

        if (rowMap.isEmpty()) return emptyList()
        val rowCount = (maxRow + 1).coerceIn(1, MAX_EDITABLE_ROWS)
        val colCount = (maxCol + 1).coerceIn(1, MAX_EDITABLE_COLS)
        return (0 until rowCount).map { r ->
            val cols = rowMap[r]
            (0 until colCount).map { c -> cols?.get(c) ?: SheetCellPayload("") }
        }
    }

    internal fun parseOdsWithFormulas(odsBytes: ByteArray): List<Pair<String, List<List<SheetCellPayload>>>> {
        val contentXml = extractZipEntryBytes(odsBytes, "content.xml") ?: return emptyList()
        val sheets = mutableListOf<Pair<String, List<List<SheetCellPayload>>>>()
        try {
            val parser = createSafePullParser(contentXml)
            var ev = parser.eventType
            var sheetName = ""
            var rows = mutableListOf<List<SheetCellPayload>>()
            var curRow = mutableListOf<SheetCellPayload>()
            var repeatCols = 1
            var curFormula = ""
            var curValAttr = ""
            val textBuf = StringBuilder()
            var inTable = false
            var inRow = false
            var inCell = false
            var inText = false

            while (ev != XmlPullParser.END_DOCUMENT) {
                when (ev) {
                    XmlPullParser.START_TAG -> when (parser.name.substringAfter(':')) {
                        "table" -> {
                            inTable = true
                            sheetName = getAttrAnyNs(parser, "name")?.ifBlank { "Sheet${sheets.size + 1}" } ?: "Sheet${sheets.size + 1}"
                            rows = mutableListOf()
                        }
                        "table-row" -> if (inTable) {
                            inRow = true
                            curRow = mutableListOf()
                        }
                        "table-cell" -> if (inRow) {
                            inCell = true
                            repeatCols = (getAttrAnyNs(parser, "number-columns-repeated")?.toIntOrNull() ?: 1).coerceIn(1, 20)
                            curFormula = normalizeOdsFormula(getAttrAnyNs(parser, "formula").orEmpty())
                            curValAttr = getAttrAnyNs(parser, "value").orEmpty()
                            textBuf.setLength(0)
                        }
                        "p" -> if (inCell) inText = true
                    }
                    XmlPullParser.TEXT -> if (inText) textBuf.append(parser.text.orEmpty())
                    XmlPullParser.END_TAG -> when (parser.name.substringAfter(':')) {
                        "p" -> inText = false
                        "table-cell" -> if (inCell) {
                            val cellText = textBuf.toString().ifBlank { curValAttr }
                            repeat(repeatCols) {
                                if (curRow.size < MAX_EDITABLE_COLS) {
                                    curRow.add(SheetCellPayload(v = cellText, f = curFormula))
                                }
                            }
                            inCell = false
                        }
                        "table-row" -> if (inRow) {
                            if (rows.size < MAX_EDITABLE_ROWS && curRow.any { it.v.isNotEmpty() || it.f.isNotEmpty() }) {
                                rows.add(curRow.toList())
                            }
                            inRow = false
                        }
                        "table" -> if (inTable) {
                            sheets.add(sheetName to rows)
                            inTable = false
                        }
                    }
                }
                ev = parser.next()
            }
        } catch (_: Throwable) {
            return emptyList()
        }
        return sheets
    }

    private fun normalizeOdsFormula(raw: String): String {
        if (raw.isBlank()) return ""
        var s = raw.trim()
        if (s.startsWith("of:=")) s = s.removePrefix("of:")
        if (!s.startsWith("=")) return ""
        // Convert OpenFormula [.A1:.B5] / [.A1] refs to Excel A1:B5 / A1
        s = s.replace(Regex("""\[\.?([A-Za-z]+\$?\d+):\.?([A-Za-z]+\$?\d+)]"""), "$1:$2")
        s = s.replace(Regex("""\[\.?([A-Za-z]+\$?\d+)]"""), "$1")
        s = s.replace(";", ",")
        return s
    }

    private fun parseDelimitedText(text: String, delim: Char): List<List<SheetCellPayload>> {
        val rows = mutableListOf<List<SheetCellPayload>>()
        var row = mutableListOf<SheetCellPayload>()
        val cell = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < text.length) {
            val ch = text[i]
            when {
                ch == '"' -> {
                    if (inQuotes && i + 1 < text.length && text[i + 1] == '"') {
                        cell.append('"')
                        i++
                    } else {
                        inQuotes = !inQuotes
                    }
                }
                ch == delim && !inQuotes -> {
                    row.add(SheetCellPayload(v = cell.toString()))
                    cell.setLength(0)
                }
                (ch == '\n' || ch == '\r') && !inQuotes -> {
                    if (ch == '\r' && i + 1 < text.length && text[i + 1] == '\n') i++
                    row.add(SheetCellPayload(v = cell.toString()))
                    cell.setLength(0)
                    if (rows.size < MAX_EDITABLE_ROWS) rows.add(row.take(MAX_EDITABLE_COLS))
                    row = mutableListOf()
                }
                else -> cell.append(ch)
            }
            i++
        }
        if (cell.isNotEmpty() || row.isNotEmpty()) {
            row.add(SheetCellPayload(v = cell.toString()))
            rows.add(row.take(MAX_EDITABLE_COLS))
        }
        return rows
    }

    internal fun buildDefaultSheetsJson(sheets: List<Pair<String, List<List<SheetCellPayload>>>>): String {
        val root = JSONArray()
        for ((name, rawRows) in sheets) {
            val obj = JSONObject()
            obj.put("name", name)
            val maxCols = maxOf(MIN_DEFAULT_COLS, rawRows.maxOfOrNull { it.size } ?: 0).coerceAtMost(MAX_EDITABLE_COLS)
            val totalRows = maxOf(MIN_DEFAULT_ROWS, rawRows.size).coerceAtMost(MAX_EDITABLE_ROWS)
            val rowsArr = JSONArray()
            for (r in 0 until totalRows) {
                val srcRow = rawRows.getOrNull(r)
                val rowArr = JSONArray()
                for (c in 0 until maxCols) {
                    val cell = srcRow?.getOrNull(c) ?: SheetCellPayload("")
                    val cellObj = JSONObject()
                    cellObj.put("v", cell.v)
                    cellObj.put("f", cell.f)
                    rowArr.put(cellObj)
                }
                rowsArr.put(rowArr)
            }
            obj.put("rows", rowsArr)
            root.put(obj)
        }
        return root.toString()
    }

    // -------------------------------------------------------------------------
    // DOCX / DOCM writer (from edited WebView HTML)
    // -------------------------------------------------------------------------

    internal fun buildDocxBytesFromHtml(
        htmlBody: String,
        vbaProjectBytes: ByteArray? = null
    ): ByteArray {
        val bodyXml = convertHtmlToWordBodyXml(htmlBody)
        val hasVba = vbaProjectBytes != null

        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zos ->
            val mainContentType = if (hasVba) {
                "application/vnd.ms-word.document.macroEnabled.main+xml"
            } else {
                "application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml"
            }
            val vbaOverride = if (hasVba) {
                """<Override PartName="/word/vbaProject.bin" ContentType="application/vnd.ms-office.vbaProject"/>"""
            } else ""
            putZipText(
                zos, "[Content_Types].xml",
                """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
  <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
  <Default Extension="xml" ContentType="application/xml"/>
  <Override PartName="/word/document.xml" ContentType="$mainContentType"/>
  <Override PartName="/word/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.styles+xml"/>
  $vbaOverride
</Types>"""
            )
            putZipText(
                zos, "_rels/.rels",
                """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="word/document.xml"/>
</Relationships>"""
            )
            val vbaRel = if (hasVba) {
                """<Relationship Id="rId2" Type="http://schemas.microsoft.com/office/2006/relationships/vbaProject" Target="vbaProject.bin"/>"""
            } else ""
            putZipText(
                zos, "word/_rels/document.xml.rels",
                """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/>
  $vbaRel
</Relationships>"""
            )
            putZipText(
                zos, "word/styles.xml",
                """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<w:styles xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
  <w:docDefaults><w:rPrDefault><w:rPr><w:rFonts w:ascii="Open Sans" w:hAnsi="Open Sans" w:cs="Mangal"/><w:sz w:val="22"/><w:szCs w:val="22"/></w:rPr></w:rPrDefault></w:docDefaults>
  <w:style w:type="paragraph" w:default="1" w:styleId="Normal"><w:name w:val="Normal"/></w:style>
  <w:style w:type="paragraph" w:styleId="Heading1"><w:name w:val="heading 1"/><w:pPr><w:spacing w:before="240" w:after="100"/></w:pPr><w:rPr><w:b/><w:sz w:val="40"/><w:szCs w:val="40"/></w:rPr></w:style>
  <w:style w:type="paragraph" w:styleId="Heading2"><w:name w:val="heading 2"/><w:pPr><w:spacing w:before="200" w:after="80"/></w:pPr><w:rPr><w:b/><w:sz w:val="32"/><w:szCs w:val="32"/></w:rPr></w:style>
  <w:style w:type="paragraph" w:styleId="Heading3"><w:name w:val="heading 3"/><w:pPr><w:spacing w:before="160" w:after="60"/></w:pPr><w:rPr><w:b/><w:sz w:val="26"/><w:szCs w:val="26"/></w:rPr></w:style>
</w:styles>"""
            )
            putZipText(
                zos, "word/document.xml",
                """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
  <w:body>
    $bodyXml
    <w:sectPr><w:pgSz w:w="11906" w:h="16838"/><w:pgMar w:top="1080" w:right="1080" w:bottom="1080" w:left="1080"/></w:sectPr>
  </w:body>
</w:document>"""
            )
            if (vbaProjectBytes != null) {
                zos.putNextEntry(ZipEntry("word/vbaProject.bin"))
                zos.write(vbaProjectBytes)
                zos.closeEntry()
            }
        }
        return out.toByteArray()
    }

    private data class RunStyle(
        val bold: Boolean = false,
        val italic: Boolean = false,
        val underline: Boolean = false,
        val strike: Boolean = false,
        val colorHex: String? = null,
        val fontName: String? = null,
        val sizePt: Float? = null
    )

    private fun convertHtmlToWordBodyXml(rawHtml: String): String {
        val sb = StringBuilder()
        // Extract tables first or split top-level block elements safely
        val blockRegex = Regex(
            """<table\b[^>]*>.*?</table>|<hr\b[^>]*>|<h([1-3])\b([^>]*)>(.*?)</h\1>|<li\b([^>]*)>(.*?)</li>|<p\b([^>]*)>(.*?)</p>|<div\b([^>]*)>(.*?)</div>""",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
        )
        var lastIndex = 0
        for (match in blockRegex.findAll(rawHtml)) {
            if (match.range.first > lastIndex) {
                val orphan = rawHtml.substring(lastIndex, match.range.first)
                val orphanText = stripTags(orphan).trim()
                if (orphanText.isNotEmpty()) {
                    sb.append(buildWordParagraphXml(orphan, null, ""))
                }
            }
            val token = match.value
            when {
                token.startsWith("<table", ignoreCase = true) -> {
                    sb.append(convertHtmlTableToWordXml(token))
                }
                token.startsWith("<hr", ignoreCase = true) -> {
                    sb.append("""<w:p><w:r><w:br w:type="page"/></w:r></w:p>""")
                }
                match.groupValues[1].isNotEmpty() -> {
                    val level = match.groupValues[1].toIntOrNull()?.coerceIn(1, 3) ?: 1
                    val attrs = match.groupValues[2]
                    val inner = match.groupValues[3]
                    sb.append(buildWordParagraphXml(inner, "Heading$level", attrs))
                }
                token.startsWith("<li", ignoreCase = true) -> {
                    val attrs = match.groupValues[4]
                    val inner = match.groupValues[5]
                    sb.append(buildWordParagraphXml("• $inner", null, attrs, isBullet = true))
                }
                token.startsWith("<p", ignoreCase = true) -> {
                    val attrs = match.groupValues[6]
                    val inner = match.groupValues[7]
                    sb.append(buildWordParagraphXml(inner, null, attrs))
                }
                else -> {
                    val attrs = match.groupValues[8]
                    val inner = match.groupValues[9]
                    sb.append(buildWordParagraphXml(inner, null, attrs))
                }
            }
            lastIndex = match.range.last + 1
        }
        if (lastIndex < rawHtml.length) {
            val tail = rawHtml.substring(lastIndex)
            if (stripTags(tail).isNotBlank()) {
                sb.append(buildWordParagraphXml(tail, null, ""))
            }
        }
        if (sb.isEmpty()) {
            sb.append("<w:p/>")
        }
        return sb.toString()
    }

    private fun convertHtmlTableToWordXml(tableHtml: String): String {
        val sb = StringBuilder()
        sb.append("""<w:tbl><w:tblPr><w:tblW w:w="9600" w:type="dxa"/><w:tblBorders>
            <w:top w:val="single" w:sz="6" w:color="94A3B8"/>
            <w:left w:val="single" w:sz="6" w:color="94A3B8"/>
            <w:bottom w:val="single" w:sz="6" w:color="94A3B8"/>
            <w:right w:val="single" w:sz="6" w:color="94A3B8"/>
            <w:insideH w:val="single" w:sz="4" w:color="CBD5E1"/>
            <w:insideV w:val="single" w:sz="4" w:color="CBD5E1"/>
        </w:tblBorders></w:tblPr>""")
        val rowRegex = Regex("""<tr\b[^>]*>(.*?)</tr>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
        val cellRegex = Regex("""<(t[hd])\b([^>]*)>(.*?)</\1>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
        for (rm in rowRegex.findAll(tableHtml)) {
            sb.append("<w:tr>")
            for (cm in cellRegex.findAll(rm.groupValues[1])) {
                val isHeader = cm.groupValues[1].equals("th", ignoreCase = true)
                val attrs = cm.groupValues[2]
                val inner = cm.groupValues[3]
                val colspan = Regex("""colspan=["']?(\d+)["']?""", RegexOption.IGNORE_CASE)
                    .find(attrs)?.groupValues?.getOrNull(1)?.toIntOrNull()?.coerceAtLeast(1) ?: 1
                sb.append("<w:tc><w:tcPr>")
                if (colspan > 1) sb.append("""<w:gridSpan w:val="$colspan"/>""")
                if (isHeader) sb.append("""<w:shd w:val="clear" w:color="auto" w:fill="E2E8F0"/>""")
                sb.append("</w:tcPr>")
                val styledInner = if (isHeader) "<strong>$inner</strong>" else inner
                sb.append(buildWordParagraphXml(styledInner, null, ""))
                sb.append("</w:tc>")
            }
            sb.append("</w:tr>")
        }
        sb.append("</w:tbl>")
        return sb.toString()
    }

    private fun buildWordParagraphXml(
        innerHtml: String,
        styleId: String?,
        attrs: String,
        isBullet: Boolean = false
    ): String {
        val sb = StringBuilder()
        sb.append("<w:p>")
        val pPr = StringBuilder()
        if (styleId != null) pPr.append("""<w:pStyle w:val="$styleId"/>""")
        if (isBullet) pPr.append("""<w:ind w:left="360" w:hanging="180"/>""")
        val alignMatch = Regex("""text-align\s*:\s*(left|center|right|justify)""", RegexOption.IGNORE_CASE).find(attrs)
        alignMatch?.groupValues?.getOrNull(1)?.lowercase()?.let { align ->
            val jc = if (align == "justify") "both" else align
            pPr.append("""<w:jc w:val="$jc"/>""")
        }
        if (pPr.isNotEmpty()) sb.append("<w:pPr>$pPr</w:pPr>")

        val runs = parseInlineHtmlRuns(innerHtml)
        for ((text, st) in runs) {
            if (text.isEmpty()) continue
            val lines = text.split("\n")
            lines.forEachIndexed { idx, line ->
                if (idx > 0) sb.append("<w:r><w:br/></w:r>")
                if (line.isNotEmpty()) {
                    sb.append("<w:r>")
                    val rPr = StringBuilder()
                    if (st.fontName != null) {
                        val fn = escapeXml(st.fontName)
                        rPr.append("""<w:rFonts w:ascii="$fn" w:hAnsi="$fn" w:cs="$fn"/>""")
                    }
                    if (st.bold) rPr.append("<w:b/><w:bCs/>")
                    if (st.italic) rPr.append("<w:i/><w:iCs/>")
                    if (st.underline) rPr.append("""<w:u w:val="single"/>""")
                    if (st.strike) rPr.append("<w:strike/>")
                    st.colorHex?.let { rPr.append("""<w:color w:val="$it"/>""") }
                    st.sizePt?.let {
                        val halfPt = (it * 2).toInt().coerceIn(12, 96)
                        rPr.append("""<w:sz w:val="$halfPt"/><w:szCs w:val="$halfPt"/>""")
                    }
                    if (rPr.isNotEmpty()) sb.append("<w:rPr>$rPr</w:rPr>")
                    sb.append("""<w:t xml:space="preserve">${escapeXml(line)}</w:t>""")
                    sb.append("</w:r>")
                }
            }
        }
        sb.append("</w:p>")
        return sb.toString()
    }

    private fun parseInlineHtmlRuns(html: String): List<Pair<String, RunStyle>> {
        val results = mutableListOf<Pair<String, RunStyle>>()
        val stack = ArrayDeque<Pair<String, RunStyle>>()
        stack.addLast("root" to RunStyle())
        val tagRegex = Regex("""<(/?)([a-zA-Z0-9]+)\b([^>]*)>""")
        var pos = 0
        for (m in tagRegex.findAll(html)) {
            if (m.range.first > pos) {
                val rawText = unescapeHtml(html.substring(pos, m.range.first))
                if (rawText.isNotEmpty()) {
                    results.add(rawText to stack.last().second)
                }
            }
            val isClose = m.groupValues[1] == "/"
            val tag = m.groupValues[2].lowercase()
            val attrs = m.groupValues[3]
            if (tag == "br") {
                results.add("\n" to stack.last().second)
            } else if (!isClose) {
                val cur = stack.last().second
                val next = when (tag) {
                    "b", "strong" -> cur.copy(bold = true)
                    "i", "em" -> cur.copy(italic = true)
                    "u" -> cur.copy(underline = true)
                    "s", "strike", "del" -> cur.copy(strike = true)
                    "span", "font" -> {
                        val isKruti = attrs.contains("script-kruti", ignoreCase = true)
                        val isMangal = attrs.contains("script-mangal", ignoreCase = true)
                        val isLatin = attrs.contains("script-latin", ignoreCase = true)
                        val font = when {
                            isKruti -> "Kruti Dev 010"
                            isMangal -> "Mangal"
                            isLatin -> "Open Sans"
                            else -> cur.fontName
                        }
                        val color = Regex("""color\s*:\s*#([0-9a-fA-F]{6})""", RegexOption.IGNORE_CASE)
                            .find(attrs)?.groupValues?.getOrNull(1)?.uppercase() ?: cur.colorHex
                        val sizePt = Regex("""font-size\s*:\s*(\d+(?:\.\d+)?)pt""", RegexOption.IGNORE_CASE)
                            .find(attrs)?.groupValues?.getOrNull(1)?.toFloatOrNull() ?: cur.sizePt
                        cur.copy(fontName = font, colorHex = color, sizePt = sizePt)
                    }
                    else -> cur
                }
                stack.addLast(tag to next)
            } else {
                if (stack.size > 1) stack.removeLast()
            }
            pos = m.range.last + 1
        }
        if (pos < html.length) {
            val tail = unescapeHtml(html.substring(pos))
            if (tail.isNotEmpty()) results.add(tail to stack.last().second)
        }
        return results
    }

    // -------------------------------------------------------------------------
    // XLSX / XLSM writer (from edited WebView JSON)
    // -------------------------------------------------------------------------

    internal fun buildXlsxBytesFromJson(
        sheetsJson: String,
        vbaProjectBytes: ByteArray? = null
    ): ByteArray {
        val sheetsArr = JSONArray(sheetsJson)
        val hasVba = vbaProjectBytes != null
        val sheetCount = sheetsArr.length().coerceAtLeast(1)

        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zos ->
            val mainContentType = if (hasVba) {
                "application/vnd.ms-excel.sheet.macroEnabled.main+xml"
            } else {
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"
            }
            val sheetOverrides = (1..sheetCount).joinToString("\n") { i ->
                """  <Override PartName="/xl/worksheets/sheet$i.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>"""
            }
            val vbaOverride = if (hasVba) {
                """  <Override PartName="/xl/vbaProject.bin" ContentType="application/vnd.ms-office.vbaProject"/>"""
            } else ""
            putZipText(
                zos, "[Content_Types].xml",
                """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
  <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
  <Default Extension="xml" ContentType="application/xml"/>
  <Override PartName="/xl/workbook.xml" ContentType="$mainContentType"/>
  <Override PartName="/xl/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml"/>
$sheetOverrides
$vbaOverride
</Types>"""
            )
            putZipText(
                zos, "_rels/.rels",
                """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/>
</Relationships>"""
            )
            val sheetTags = StringBuilder()
            val sheetRels = StringBuilder()
            for (i in 0 until sheetCount) {
                val obj = sheetsArr.optJSONObject(i)
                val sName = obj?.optString("name", "Sheet${i + 1}")?.ifBlank { "Sheet${i + 1}" } ?: "Sheet${i + 1}"
                val sheetIdx = i + 1
                sheetTags.append("""<sheet name="${escapeXml(sName.take(31))}" sheetId="$sheetIdx" r:id="rId$sheetIdx"/>""")
                sheetRels.append("""<Relationship Id="rId$sheetIdx" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet$sheetIdx.xml"/>""")

                val rowsArr = obj?.optJSONArray("rows") ?: JSONArray()
                val sheetXml = buildWorksheetXml(rowsArr)
                putZipText(zos, "xl/worksheets/sheet$sheetIdx.xml", sheetXml)
            }
            val stylesRelId = "rId${sheetCount + 1}"
            val vbaRel = if (hasVba) {
                """<Relationship Id="rId${sheetCount + 2}" Type="http://schemas.microsoft.com/office/2006/relationships/vbaProject" Target="vbaProject.bin"/>"""
            } else ""
            putZipText(
                zos, "xl/_rels/workbook.xml.rels",
                """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  $sheetRels
  <Relationship Id="$stylesRelId" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/>
  $vbaRel
</Relationships>"""
            )
            putZipText(
                zos, "xl/workbook.xml",
                """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">
  <sheets>$sheetTags</sheets>
</workbook>"""
            )
            putZipText(
                zos, "xl/styles.xml",
                """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<styleSheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
  <fonts count="1"><font><sz val="11"/><name val="Open Sans"/></font></fonts>
  <fills count="2"><fill><patternFill patternType="none"/></fill><fill><patternFill patternType="gray125"/></fill></fills>
  <borders count="1"><border><left/><right/><top/><bottom/><diagonal/></border></borders>
  <cellStyleXfs count="1"><xf numFmtId="0" fontId="0" fillId="0" borderId="0"/></cellStyleXfs>
  <cellXfs count="1"><xf numFmtId="0" fontId="0" fillId="0" borderId="0" xfId="0"/></cellXfs>
</styleSheet>"""
            )
            if (vbaProjectBytes != null) {
                zos.putNextEntry(ZipEntry("xl/vbaProject.bin"))
                zos.write(vbaProjectBytes)
                zos.closeEntry()
            }
        }
        return out.toByteArray()
    }

    private fun buildWorksheetXml(rowsArr: JSONArray): String {
        val sb = StringBuilder()
        sb.append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        sb.append("""<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"><sheetData>""")
        for (r in 0 until rowsArr.length()) {
            val rowArr = rowsArr.optJSONArray(r) ?: continue
            val rowXml = StringBuilder()
            for (c in 0 until rowArr.length()) {
                val cellObj = rowArr.optJSONObject(c)
                val v = cellObj?.optString("v", "") ?: rowArr.optString(c, "")
                val f = cellObj?.optString("f", "")?.trim().orEmpty()
                if (v.isEmpty() && f.isEmpty()) continue
                val ref = "${colIndexToLetter(c)}${r + 1}"
                val numVal = v.toDoubleOrNull()
                if (f.isNotEmpty()) {
                    val fNoEq = f.removePrefix("=")
                    rowXml.append("""<c r="$ref"><f>${escapeXml(fNoEq)}</f>""")
                    if (numVal != null && !v.startsWith("#")) {
                        rowXml.append("""<v>${escapeXml(v)}</v>""")
                    } else if (v.isNotEmpty()) {
                        rowXml.append("""<v>${escapeXml(v)}</v>""")
                    }
                    rowXml.append("</c>")
                } else if (numVal != null && !v.startsWith("0") || v == "0") {
                    rowXml.append("""<c r="$ref"><v>${escapeXml(v)}</v></c>""")
                } else {
                    rowXml.append("""<c r="$ref" t="inlineStr"><is><t xml:space="preserve">${escapeXml(v)}</t></is></c>""")
                }
            }
            if (rowXml.isNotEmpty()) {
                sb.append("""<row r="${r + 1}">$rowXml</row>""")
            }
        }
        sb.append("</sheetData></worksheet>")
        return sb.toString()
    }

    // -------------------------------------------------------------------------
    // Storage write helper (supports local Files and USB/SAF content:// URIs)
    // -------------------------------------------------------------------------

    private fun writeBytesToTarget(
        context: Context?,
        entity: PdfEntity,
        bytes: ByteArray,
        targetFileName: String,
        forceCopy: Boolean
    ): EditorSaveResult {
        val origFile = File(entity.path)
        if (!forceCopy && entity.path.isNotBlank() && origFile.exists() && origFile.canWrite()) {
            return try {
                val tmp = File(origFile.parentFile ?: origFile.absoluteFile.parentFile, ".${origFile.name}.tmp")
                FileOutputStream(tmp).use { it.write(bytes) }
                if (!tmp.renameTo(origFile)) {
                    origFile.writeBytes(bytes)
                    tmp.delete()
                }
                EditorSaveResult(
                    success = true,
                    savedFile = origFile,
                    savedUriString = Uri.fromFile(origFile).toString(),
                    savedDisplayName = origFile.name,
                    savedAsCopy = false
                )
            } catch (_: Throwable) {
                saveCopyInAppDocuments(context, bytes, targetFileName)
            }
        }

        if (!forceCopy && context != null && entity.uriString.startsWith("content://")) {
            try {
                val uri = Uri.parse(entity.uriString)
                val os = context.contentResolver.openOutputStream(uri, "wt")
                if (os != null) {
                    os.use { it.write(bytes) }
                    return EditorSaveResult(
                        success = true,
                        savedFile = null,
                        savedUriString = entity.uriString,
                        savedDisplayName = targetFileName,
                        savedAsCopy = false
                    )
                }
            } catch (_: Throwable) {
                // Fall back to saving an editable copy in NarayaniDocuments
            }
        }

        return saveCopyInAppDocuments(context, bytes, targetFileName)
    }

    private fun saveCopyInAppDocuments(
        context: Context?,
        bytes: ByteArray,
        targetFileName: String
    ): EditorSaveResult {
        val baseDir = context?.getExternalFilesDir(Environment.DIRECTORY_DOCUMENTS)
            ?: context?.filesDir
            ?: File(System.getProperty("java.io.tmpdir") ?: ".")
        val outDir = File(baseDir, "NarayaniDocuments").apply { mkdirs() }
        val baseName = targetFileName.substringBeforeLast('.')
        val ext = targetFileName.substringAfterLast('.', "docx")
        var candidate = File(outDir, "$baseName.$ext")
        var counter = 1
        while (candidate.exists()) {
            candidate = File(outDir, "${baseName}_edited_$counter.$ext")
            counter++
        }
        FileOutputStream(candidate).use { it.write(bytes) }
        return EditorSaveResult(
            success = true,
            savedFile = candidate,
            savedUriString = try { Uri.fromFile(candidate).toString() } catch (_: Throwable) { "" },
            savedDisplayName = candidate.name,
            savedAsCopy = true
        )
    }

    // -------------------------------------------------------------------------
    // Utility helpers
    // -------------------------------------------------------------------------

    private fun readEntityBytes(context: Context?, file: File, uriString: String?): ByteArray? {
        return try {
            if (file.exists() && file.canRead() && file.length() > 0L) {
                FileInputStream(file).use { it.readBytes() }
            } else if (!uriString.isNullOrBlank() && context != null) {
                context.contentResolver.openInputStream(Uri.parse(uriString))?.use { it.readBytes() }
            } else {
                null
            }
        } catch (_: Throwable) {
            null
        }
    }

    private fun isZipHeader(bytes: ByteArray): Boolean =
        bytes.size >= 4 && bytes[0] == 'P'.code.toByte() && bytes[1] == 'K'.code.toByte()

    internal fun extractZipEntryBytes(zipBytes: ByteArray, entryName: String): ByteArray? {
        return try {
            ZipInputStream(ByteArrayInputStream(zipBytes)).use { zis ->
                var entry = zis.nextEntry
                while (entry != null) {
                    if (entry.name.equals(entryName, ignoreCase = true)) {
                        return zis.readBytes()
                    }
                    entry = zis.nextEntry
                }
            }
            null
        } catch (_: Throwable) {
            null
        }
    }

    private fun readZipEntriesMap(
        zipBytes: ByteArray,
        maxEntries: Int,
        maxSingleBytes: Int
    ): Map<String, ByteArray> {
        val map = mutableMapOf<String, ByteArray>()
        var count = 0
        try {
            ZipInputStream(ByteArrayInputStream(zipBytes)).use { zis ->
                var entry = zis.nextEntry
                while (entry != null && count < maxEntries) {
                    if (!entry.isDirectory) {
                        val name = entry.name.replace('\\', '/')
                        val buf = ByteArrayOutputStream()
                        val chunk = ByteArray(8192)
                        var total = 0
                        while (true) {
                            val r = zis.read(chunk)
                            if (r <= 0) break
                            total += r
                            if (total > maxSingleBytes) break
                            buf.write(chunk, 0, r)
                        }
                        if (total <= maxSingleBytes) {
                            map[name] = buf.toByteArray()
                        }
                        count++
                    }
                    entry = zis.nextEntry
                }
            }
        } catch (_: Throwable) {
            // Return whatever entries were read safely
        }
        return map
    }

    private fun createSafePullParser(xmlBytes: ByteArray): XmlPullParser {
        val parser = try {
            Xml.newPullParser()
        } catch (_: Throwable) {
            XmlPullParserFactory.newInstance().newPullParser()
        }
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
        parser.setInput(ByteArrayInputStream(xmlBytes), "UTF-8")
        return parser
    }

    private fun getAttrAnyNs(parser: XmlPullParser, localName: String): String? {
        for (i in 0 until parser.attributeCount) {
            val n = parser.getAttributeName(i)
            if (n == localName || n.endsWith(":$localName")) return parser.getAttributeValue(i)
        }
        return null
    }

    private fun parseCellRef(ref: String): Pair<Int, Int>? {
        val m = Regex("""^([A-Za-z]+)(\d+)$""").matchEntire(ref.trim()) ?: return null
        val colStr = m.groupValues[1].uppercase()
        val row = m.groupValues[2].toIntOrNull()?.minus(1) ?: return null
        var col = 0
        for (ch in colStr) {
            col = col * 26 + (ch - 'A' + 1)
        }
        return row to (col - 1)
    }

    private fun colIndexToLetter(index: Int): String {
        var n = index + 1
        val sb = StringBuilder()
        while (n > 0) {
            val rem = (n - 1) % 26
            sb.append(('A'.code + rem).toChar())
            n = (n - 1) / 26
        }
        return sb.reverse().toString()
    }

    private fun stripSimpleRtf(rtf: String): String {
        var s = rtf.replace(Regex("""\\par\b\s*"""), "\n")
        s = s.replace(Regex("""\\line\b\s*"""), "\n")
        s = s.replace(Regex("""\\tab\b\s*"""), "    ")
        s = s.replace(Regex("""\\'[0-9a-fA-F]{2}"""), "")
        s = s.replace(Regex("""\\[a-zA-Z]+-?\d*\s?"""), "")
        s = s.replace("{", "").replace("}", "")
        return s.trim()
    }

    private fun detectImageMime(path: String, bytes: ByteArray): String = when {
        path.endsWith(".png", true) -> "image/png"
        path.endsWith(".gif", true) -> "image/gif"
        path.endsWith(".webp", true) -> "image/webp"
        bytes.size >= 4 && bytes[0] == 0x89.toByte() && bytes[1] == 0x50.toByte() -> "image/png"
        else -> "image/jpeg"
    }

    private fun argbToCssHex(argb: Long): String {
        val rgb = (argb and 0xFFFFFFL).toInt()
        return String.format("#%06X", rgb)
    }

    private fun putZipText(zos: ZipOutputStream, entryName: String, content: String) {
        zos.putNextEntry(ZipEntry(entryName))
        zos.write(content.toByteArray(StandardCharsets.UTF_8))
        zos.closeEntry()
    }

    private fun stripTags(html: String): String =
        unescapeHtml(html.replace(Regex("""<[^>]+>"""), ""))

    private fun escapeHtml(raw: String): String = buildString(raw.length) {
        for (c in raw) {
            when (c) {
                '&' -> append("&amp;")
                '<' -> append("&lt;")
                '>' -> append("&gt;")
                else -> append(c)
            }
        }
    }

    private fun escapeAttr(raw: String): String = escapeHtml(raw).replace("\"", "&quot;")

    private fun escapeXml(raw: String): String = buildString(raw.length) {
        for (c in raw) {
            when (c) {
                '&' -> append("&amp;")
                '<' -> append("&lt;")
                '>' -> append("&gt;")
                '"' -> append("&quot;")
                '\'' -> append("&apos;")
                else -> if (c.code >= 0x20 || c == '\n' || c == '\r' || c == '\t') append(c)
            }
        }
    }

    private fun unescapeHtml(raw: String): String = raw
        .replace("&nbsp;", " ")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&quot;", "\"")
        .replace("&#39;", "'")
        .replace("&apos;", "'")
        .replace("&amp;", "&")
}
