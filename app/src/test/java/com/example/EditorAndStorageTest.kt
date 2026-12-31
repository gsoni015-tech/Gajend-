package com.example

import com.example.data.local.DocumentType
import com.example.reader.OfficeEditorSerializer
import com.example.ui.screens.parseVoiceCommands
import com.example.util.ScriptFontMapper
import com.example.util.ScriptFontMapper.HindiFontMode
import com.example.util.ScriptFontMapper.ScriptType
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class EditorAndStorageTest {

    @Test
    fun documentTypeResolvesLibreOfficeAndMacroExtensions() {
        assertEquals(DocumentType.WORD, DocumentType.resolve("report.odt", "report.odt"))
        assertEquals(DocumentType.WORD, DocumentType.resolve("macro.docm", "macro.docm"))
        assertEquals(DocumentType.WORD, DocumentType.resolve("template.dotx", "template.dotx"))
        assertEquals(DocumentType.EXCEL, DocumentType.resolve("budget.ods", "budget.ods"))
        assertEquals(DocumentType.EXCEL, DocumentType.resolve("sheet.xlsm", "sheet.xlsm"))
        assertEquals(DocumentType.PPT, DocumentType.resolve("slides.odp", "slides.odp"))
    }

    @Test
    fun scriptSegmentationSeparatesHindiAndEnglish() {
        val segs = ScriptFontMapper.segmentByScript("मेरा नाम Rahul है और यह PDF फाइल है।")
        assertTrue(segs.any { it.script == ScriptType.HINDI_DEVANAGARI && it.text.contains("मेरा") })
        assertTrue(segs.any { it.script == ScriptType.LATIN_ENGLISH && it.text.contains("Rahul") })
        assertTrue(segs.any { it.script == ScriptType.LATIN_ENGLISH && it.text.contains("PDF") })
    }

    @Test
    fun unicodeToKrutiDevPreservesEnglishAndReordersShortI() {
        val pureEnglish = "Hello MS Word 2026"
        assertEquals(pureEnglish, ScriptFontMapper.unicodeToKrutiDev(pureEnglish))

        val mixed = ScriptFontMapper.unicodeToKrutiDev("किताब PDF")
        assertTrue("Short i matra must come before k in Kruti Dev: $mixed", mixed.startsWith("fd"))
        assertTrue("English acronym must remain untouched: $mixed", mixed.endsWith("PDF"))
    }

    @Test
    fun toScriptAwareHtmlStylesOnlyHindiWithKrutiDev() {
        val html = ScriptFontMapper.toScriptAwareHtml("नमस्ते World", HindiFontMode.KRUTI_DEV)
        assertTrue("Hindi segment should use script-kruti: $html", html.contains("""class="script-kruti""""))
        assertTrue("Hindi segment should retain original Unicode attribute: $html", html.contains("""data-unicode="नमस्ते""""))
        assertTrue("English segment should use script-latin: $html", html.contains("""class="script-latin">World</span>"""))
        assertFalse("English text must not be inside Kruti span", html.contains("""script-kruti">World"""))
    }

    @Test
    fun docxRoundTripPreservesHeadingsTablesScriptFontsAndVbaBlob() {
        val vbaBlob = byteArrayOf(0x01, 0x02, 0x03, 0x04, 0x55, 0x7F)
        val html = """
            <h1>Invoice</h1>
            <p><span data-script="hi" class="script-kruti">ueLrs</span> <span data-script="en" class="script-latin">English</span></p>
            <table><tr><th>Item</th><th>Qty</th></tr><tr><td>Pen</td><td>5</td></tr></table>
        """.trimIndent()

        val docx = OfficeEditorSerializer.buildDocxBytesFromHtml(html, vbaBlob)
        assertTrue(docx.isNotEmpty())

        val docXml = OfficeEditorSerializer.extractZipEntryBytes(docx, "word/document.xml")
        assertNotNull(docXml)
        val docText = String(docXml!!, StandardCharsets.UTF_8)
        assertTrue(docText.contains("Heading1"))
        assertTrue(docText.contains("Kruti Dev 010"))
        assertTrue(docText.contains("Open Sans"))
        assertTrue(docText.contains("<w:tbl>"))
        assertTrue(docText.contains("Item"))
        assertTrue(docText.contains("English"))

        val preservedVba = OfficeEditorSerializer.extractZipEntryBytes(docx, "word/vbaProject.bin")
        assertArrayEquals(vbaBlob, preservedVba)
    }

    @Test
    fun xlsxRoundTripPreservesFormulasAndVbaBlob() {
        val vbaBlob = byteArrayOf(0x10, 0x20, 0x30, 0x40)
        val sheetsJson = """
            [
              {
                "name": "Sales",
                "rows": [
                  [{"v":"10","f":""},{"v":"20","f":""},{"v":"30","f":"=SUM(A1:B1)"}],
                  [{"v":"OK","f":"=IF(C1>25,\"OK\",\"LOW\")"},{"v":"","f":""},{"v":"","f":""}]
                ]
              }
            ]
        """.trimIndent()

        val xlsx = OfficeEditorSerializer.buildXlsxBytesFromJson(sheetsJson, vbaBlob)
        val parsed = OfficeEditorSerializer.parseXlsxWithFormulas(xlsx)
        assertEquals(1, parsed.size)
        assertEquals("Sales", parsed[0].first)
        assertEquals("10", parsed[0].second[0][0].v)
        assertEquals("=SUM(A1:B1)", parsed[0].second[0][2].f)
        assertEquals("=IF(C1>25,\"OK\",\"LOW\")", parsed[0].second[1][0].f)

        val preservedVba = OfficeEditorSerializer.extractZipEntryBytes(xlsx, "xl/vbaProject.bin")
        assertArrayEquals(vbaBlob, preservedVba)
    }

    @Test
    fun parseOdtAndOdsContentXml() {
        val odtContent = """
            <office:document-content xmlns:office="urn:oasis" xmlns:text="urn:text" xmlns:table="urn:table">
              <office:body><office:text>
                <text:h text:outline-level="1">ODT Title</text:h>
                <text:p>Hello भारत</text:p>
                <table:table><table:table-row><table:table-cell><text:p>Cell1</text:p></table:table-cell></table:table-row></table:table>
              </office:text></office:body>
            </office:document-content>
        """.trimIndent()
        val odtBytes = createSingleEntryZip("content.xml", odtContent)
        val html = OfficeEditorSerializer.parseOdtToHtml(odtBytes)
        assertTrue("Expected <h1> heading containing ODT Title: $html", html.contains("<h1>") && html.contains("ODT Title") && html.contains("</h1>"))
        assertTrue("Expected script-mangal span for Hindi text: $html", html.contains("script-mangal"))
        assertTrue("Expected Cell1 content: $html", html.contains("Cell1"))

        val odsContent = """
            <office:document-content xmlns:office="urn:oasis" xmlns:table="urn:table" xmlns:text="urn:text" xmlns:of="urn:of">
              <office:body><office:spreadsheet>
                <table:table table:name="Calc1">
                  <table:table-row>
                    <table:table-cell><text:p>100</text:p></table:table-cell>
                    <table:table-cell table:formula="of:=SUM([.A1:.A2])"><text:p>150</text:p></table:table-cell>
                  </table:table-row>
                </table:table>
              </office:spreadsheet></office:body>
            </office:document-content>
        """.trimIndent()
        val odsBytes = createSingleEntryZip("content.xml", odsContent)
        val odsSheets = OfficeEditorSerializer.parseOdsWithFormulas(odsBytes)
        assertEquals(1, odsSheets.size)
        assertEquals("Calc1", odsSheets[0].first)
        assertEquals("=SUM(A1:A2)", odsSheets[0].second[0][1].f)
    }

    @Test
    fun parseVoiceCommandsHandlesHindiAndEnglishNewLines() {
        val en = parseVoiceCommands("Hello world enter next line goodbye")
        assertEquals(
            listOf("Hello world" to true, "" to true, "goodbye" to false),
            en
        )

        val hi = parseVoiceCommands("नमस्ते एंटर नया पैराग्राफ नई लाइन धन्यवाद")
        assertEquals(
            listOf("नमस्ते" to true, "नया पैराग्राफ" to true, "धन्यवाद" to false),
            hi
        )
    }

    private fun createSingleEntryZip(name: String, content: String): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zos ->
            zos.putNextEntry(ZipEntry(name))
            zos.write(content.toByteArray(StandardCharsets.UTF_8))
            zos.closeEntry()
        }
        return out.toByteArray()
    }
}
