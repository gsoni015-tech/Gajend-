package com.example

import com.example.reader.OfficeDocumentHelper
import com.example.reader.WordAlign
import com.example.reader.WordMediaElement
import com.example.reader.WordVertAlign
import com.example.ui.theme.AppFonts
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.charset.StandardCharsets
import java.util.Base64
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class WordViewerUpgradeTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    // Valid 1x1 PNG image bytes
    private val samplePngBytes: ByteArray = Base64.getDecoder().decode(
        "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mP8z8BQDwAEhQGAhKmMIQAAAABJRU5ErkJggg=="
    )

    private fun writeDocx(name: String, parts: Map<String, ByteArray>): File {
        val file = tempFolder.newFile(name)
        ZipOutputStream(file.outputStream()).use { zos ->
            val allParts = linkedMapOf<String, ByteArray>()
            allParts["[Content_Types].xml"] = """
                <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
                <Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
                  <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
                  <Default Extension="xml" ContentType="application/xml"/>
                  <Default Extension="png" ContentType="image/png"/>
                  <Override PartName="/word/document.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml"/>
                </Types>
            """.trimIndent().toByteArray(StandardCharsets.UTF_8)
            allParts["_rels/.rels"] = """
                <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
                <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
                  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="word/document.xml"/>
                </Relationships>
            """.trimIndent().toByteArray(StandardCharsets.UTF_8)
            allParts.putAll(parts)
            for ((path, bytes) in allParts) {
                zos.putNextEntry(ZipEntry(path))
                zos.write(bytes)
                zos.closeEntry()
            }
        }
        return file
    }

    private fun xmlPart(body: String): ByteArray = body.trimIndent().toByteArray(StandardCharsets.UTF_8)

    @Test
    fun test01_plainDocx_runAndParagraphFormatting() = runBlocking {
        val docx = writeDocx(
            "plain_formatted.docx",
            mapOf(
                "word/document.xml" to xmlPart("""
                    <?xml version="1.0" encoding="UTF-8"?>
                    <w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
                      <w:body>
                        <w:p>
                          <w:pPr>
                            <w:jc w:val="center"/>
                            <w:ind w:left="720" w:right="360" w:firstLine="240"/>
                            <w:spacing w:before="180" w:after="120" w:line="360" w:lineRule="auto"/>
                            <w:shd w:fill="EEF2FF"/>
                            <w:pBdr>
                              <w:top w:val="single" w:sz="6" w:color="1D4ED8"/>
                              <w:bottom w:val="single" w:sz="12" w:color="DC2626"/>
                              <w:left w:val="single" w:sz="4" w:color="0F766E"/>
                              <w:right w:val="single" w:sz="4" w:color="0F766E"/>
                            </w:pBdr>
                          </w:pPr>
                          <w:r>
                            <w:rPr>
                              <w:b/><w:i/><w:u w:val="double"/><w:strike/>
                              <w:sz w:val="32"/>
                              <w:color w:val="B91C1C"/>
                              <w:highlight w:val="yellow"/>
                            </w:rPr>
                            <w:t>Hello</w:t>
                          </w:r>
                          <w:r>
                            <w:rPr><w:vertAlign w:val="superscript"/></w:rPr>
                            <w:t>2</w:t>
                          </w:r>
                          <w:r>
                            <w:rPr><w:vertAlign w:val="subscript"/></w:rPr>
                            <w:t>0</w:t>
                          </w:r>
                        </w:p>
                        <w:p>
                          <w:pPr><w:pageBreakBefore/></w:pPr>
                          <w:r><w:t>Second page text</w:t></w:r>
                        </w:p>
                      </w:body>
                    </w:document>
                """)
            )
        )

        val doc = OfficeDocumentHelper.parseWordDocument(docx)
        assertFalse(doc.isCorrupted)
        assertFalse(doc.isEncrypted)
        assertTrue(doc.paragraphs.size >= 2)

        val p0 = doc.paragraphs.first { it.text.contains("Hello") }
        assertEquals(WordAlign.CENTER, p0.align)
        assertEquals(48f, p0.indentLeftDp, 1f)
        assertEquals(24f, p0.indentRightDp, 1f)
        assertEquals(16f, p0.firstLineIndentDp, 1f)
        assertEquals(12f, p0.spaceBeforeDp, 1f)
        assertEquals(8f, p0.spaceAfterDp, 1f)
        assertEquals(1.5f, p0.lineSpacingMultiplier, 0.05f)
        assertEquals(0xFFEEF2FFL, p0.bgArgb)
        assertNotNull(p0.borders?.top)
        assertNotNull(p0.borders?.bottom)
        assertNotNull(p0.borders?.left)
        assertNotNull(p0.borders?.right)

        val rHello = p0.runs.first { it.text == "Hello" }
        assertTrue(rHello.isBold)
        assertTrue(rHello.isItalic)
        assertTrue(rHello.isDoubleUnderline)
        assertTrue(rHello.isStrike)
        assertEquals(16f, rHello.fontSizePt ?: 0f, 0.1f)
        assertEquals(0xFFB91C1CL, rHello.textColorArgb)
        assertNotNull(rHello.highlightArgb)

        val rSup = p0.runs.first { it.text == "2" }
        assertEquals(WordVertAlign.SUPERSCRIPT, rSup.vertAlign)
        val rSub = p0.runs.first { it.text == "0" }
        assertEquals(WordVertAlign.SUBSCRIPT, rSub.vertAlign)

        assertTrue(doc.paragraphs.any { it.isPageBreak || it.mediaElements.any { m -> m is WordMediaElement.PageBreakBlock } })
    }

    @Test
    fun test02_headingsStyleInheritanceAndNumbering() = runBlocking {
        val docx = writeDocx(
            "headings_lists.docx",
            mapOf(
                "word/styles.xml" to xmlPart("""
                    <?xml version="1.0" encoding="UTF-8"?>
                    <w:styles xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
                      <w:docDefaults>
                        <w:rPrDefault>
                          <w:rPr>
                            <w:rFonts w:ascii="Georgia" w:hAnsi="Georgia"/>
                            <w:sz w:val="22"/>
                            <w:color w:val="1F2937"/>
                          </w:rPr>
                        </w:rPrDefault>
                        <w:pPrDefault>
                          <w:pPr><w:spacing w:after="120"/></w:pPr>
                        </w:pPrDefault>
                      </w:docDefaults>
                      <w:style w:type="paragraph" w:styleId="BaseCustom">
                        <w:name w:val="BaseCustom"/>
                        <w:rPr><w:b/><w:color w:val="0369A1"/></w:rPr>
                      </w:style>
                      <w:style w:type="paragraph" w:styleId="ChildCustom">
                        <w:name w:val="ChildCustom"/>
                        <w:basedOn w:val="BaseCustom"/>
                        <w:rPr><w:sz w:val="30"/></w:rPr>
                      </w:style>
                      <w:style w:type="paragraph" w:styleId="Heading1">
                        <w:name w:val="heading 1"/>
                        <w:pPr><w:outlineLvl w:val="0"/></w:pPr>
                        <w:rPr><w:b/><w:sz w:val="40"/></w:rPr>
                      </w:style>
                      <w:style w:type="paragraph" w:styleId="Heading3">
                        <w:name w:val="heading 3"/>
                        <w:pPr><w:outlineLvl w:val="2"/></w:pPr>
                        <w:rPr><w:b/><w:sz w:val="28"/></w:rPr>
                      </w:style>
                    </w:styles>
                """),
                "word/numbering.xml" to xmlPart("""
                    <?xml version="1.0" encoding="UTF-8"?>
                    <w:numbering xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
                      <w:abstractNum w:abstractNumId="1">
                        <w:lvl w:ilvl="0">
                          <w:start w:val="1"/>
                          <w:numFmt w:val="decimal"/>
                          <w:lvlText w:val="%1."/>
                          <w:pPr><w:ind w:left="720" w:hanging="360"/></w:pPr>
                        </w:lvl>
                        <w:lvl w:ilvl="1">
                          <w:start w:val="1"/>
                          <w:numFmt w:val="lowerLetter"/>
                          <w:lvlText w:val="%2)"/>
                          <w:pPr><w:ind w:left="1440" w:hanging="360"/></w:pPr>
                        </w:lvl>
                      </w:abstractNum>
                      <w:abstractNum w:abstractNumId="2">
                        <w:lvl w:ilvl="0">
                          <w:numFmt w:val="bullet"/>
                          <w:lvlText w:val="•"/>
                          <w:pPr><w:ind w:left="720" w:hanging="360"/></w:pPr>
                        </w:lvl>
                      </w:abstractNum>
                      <w:num w:numId="10"><w:abstractNumId w:val="1"/></w:num>
                      <w:num w:numId="20"><w:abstractNumId w:val="2"/></w:num>
                    </w:numbering>
                """),
                "word/document.xml" to xmlPart("""
                    <?xml version="1.0" encoding="UTF-8"?>
                    <w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
                      <w:body>
                        <w:p><w:pPr><w:pStyle w:val="Heading1"/></w:pPr><w:r><w:t>Main Chapter</w:t></w:r></w:p>
                        <w:p><w:pPr><w:pStyle w:val="Heading3"/></w:pPr><w:r><w:t>Sub Topic</w:t></w:r></w:p>
                        <w:p><w:pPr><w:pStyle w:val="ChildCustom"/></w:pPr><w:r><w:t>Inherited Style Text</w:t></w:r></w:p>
                        <w:p><w:pPr><w:numPr><w:ilvl w:val="0"/><w:numId w:val="10"/></w:numPr></w:pPr><w:r><w:t>First item</w:t></w:r></w:p>
                        <w:p><w:pPr><w:numPr><w:ilvl w:val="1"/><w:numId w:val="10"/></w:numPr></w:pPr><w:r><w:t>Nested alpha</w:t></w:r></w:p>
                        <w:p><w:pPr><w:numPr><w:ilvl w:val="0"/><w:numId w:val="10"/></w:numPr></w:pPr><w:r><w:t>Second item</w:t></w:r></w:p>
                        <w:p><w:pPr><w:numPr><w:ilvl w:val="0"/><w:numId w:val="20"/></w:numPr></w:pPr><w:r><w:t>Bullet item</w:t></w:r></w:p>
                      </w:body>
                    </w:document>
                """)
            )
        )

        val doc = OfficeDocumentHelper.parseWordDocument(docx)
        val h1 = doc.paragraphs.first { it.text.contains("Main Chapter") }
        assertTrue(h1.isHeading)
        assertEquals(1, h1.headingLevel)

        val h3 = doc.paragraphs.first { it.text.contains("Sub Topic") }
        assertEquals(3, h3.headingLevel)

        val child = doc.paragraphs.first { it.text.contains("Inherited Style Text") }
        assertTrue("Expected inherited bold from BaseCustom", child.isBold)
        assertEquals(0xFF0369A1L, child.runs.first().textColorArgb)
        assertEquals(15f, child.runs.first().fontSizePt ?: 0f, 0.2f)
        assertEquals("Georgia", child.runs.first().fontName)

        val item1 = doc.paragraphs.first { it.text.contains("First item") }
        assertEquals("1.", item1.listPrefix?.trim())
        val itemSub = doc.paragraphs.first { it.text.contains("Nested alpha") }
        assertEquals("a)", itemSub.listPrefix?.trim())
        val item2 = doc.paragraphs.first { it.text.contains("Second item") }
        assertEquals("2.", item2.listPrefix?.trim())
        val bullet = doc.paragraphs.first { it.text.contains("Bullet item") }
        assertEquals("•", bullet.listPrefix?.trim())
    }

    @Test
    fun test03_mergedCellAndNestedTable() = runBlocking {
        val docx = writeDocx(
            "tables_merged.docx",
            mapOf(
                "word/document.xml" to xmlPart("""
                    <?xml version="1.0" encoding="UTF-8"?>
                    <w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
                      <w:body>
                        <w:tbl>
                          <w:tblPr>
                            <w:tblBorders>
                              <w:top w:val="single" w:sz="8" w:color="334155"/>
                              <w:bottom w:val="single" w:sz="8" w:color="334155"/>
                              <w:left w:val="single" w:sz="8" w:color="334155"/>
                              <w:right w:val="single" w:sz="8" w:color="334155"/>
                            </w:tblBorders>
                          </w:tblPr>
                          <w:tblGrid>
                            <w:gridCol w:w="2400"/>
                            <w:gridCol w:w="2400"/>
                            <w:gridCol w:w="2400"/>
                          </w:tblGrid>
                          <w:tr>
                            <w:trPr><w:tblHeader/><w:trHeight w:val="480"/></w:trPr>
                            <w:tc>
                              <w:tcPr><w:gridSpan w:val="2"/><w:shd w:fill="DBEAFE"/><w:tcW w:w="4800" w:type="dxa"/></w:tcPr>
                              <w:p><w:r><w:t>Merged Header</w:t></w:r></w:p>
                            </w:tc>
                            <w:tc>
                              <w:tcPr><w:vMerge w:val="restart"/><w:shd w:fill="E2E8F0"/></w:tcPr>
                              <w:p><w:r><w:t>Tall Cell</w:t></w:r></w:p>
                            </w:tc>
                          </w:tr>
                          <w:tr>
                            <w:tc>
                              <w:tcPr><w:shd w:fill="FFFFFF"/></w:tcPr>
                              <w:p><w:r><w:t>Row 2 A</w:t></w:r></w:p>
                              <w:tbl>
                                <w:tr><w:tc><w:p><w:r><w:t>Inner Cell</w:t></w:r></w:p></w:tc></w:tr>
                              </w:tbl>
                            </w:tc>
                            <w:tc><w:p><w:r><w:t>Row 2 B</w:t></w:r></w:p></w:tc>
                            <w:tc><w:tcPr><w:vMerge/></w:tcPr><w:p/></w:tc>
                          </w:tr>
                        </w:tbl>
                      </w:body>
                    </w:document>
                """)
            )
        )

        val doc = OfficeDocumentHelper.parseWordDocument(docx)
        val table = doc.paragraphs.flatMap { it.mediaElements }
            .filterIsInstance<WordMediaElement.TableBlock>()
            .firstOrNull()
        assertNotNull("Expected parsed TableBlock", table)
        table!!
        assertEquals(2, table.rows.size)
        assertTrue(table.rows[0].isHeader)
        assertEquals(32f, table.rows[0].minHeightDp ?: 0f, 1f)
        assertEquals(2, table.rows[0].cells[0].gridSpan)
        assertEquals(0xFFDBEAFEL, table.rows[0].cells[0].bgArgb)
        assertFalse(table.rows[0].cells[1].vMergeContinue)
        assertTrue(table.rows[1].cells[2].vMergeContinue)

        val nested = table.rows[1].cells[0].paragraphs
            .flatMap { it.mediaElements }
            .filterIsInstance<WordMediaElement.TableBlock>()
            .firstOrNull()
        assertNotNull("Expected nested TableBlock", nested)
        assertEquals("Inner Cell", nested!!.rows[0].cells[0].paragraphs[0].text)
    }

    @Test
    fun test04_imagesInlineAnchoredCropVmlAndTextbox() = runBlocking {
        val docx = writeDocx(
            "images_and_textbox.docx",
            mapOf(
                "word/media/image1.png" to samplePngBytes,
                "word/_rels/document.xml.rels" to xmlPart("""
                    <?xml version="1.0" encoding="UTF-8"?>
                    <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
                      <Relationship Id="rImg1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/image" Target="media/image1.png"/>
                    </Relationships>
                """),
                "word/document.xml" to xmlPart("""
                    <?xml version="1.0" encoding="UTF-8"?>
                    <w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main"
                                xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships"
                                xmlns:wp="http://schemas.openxmlformats.org/drawingml/2006/wordprocessingDrawing"
                                xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main"
                                xmlns:pic="http://schemas.openxmlformats.org/drawingml/2006/picture"
                                xmlns:v="urn:schemas-microsoft-com:vml">
                      <w:body>
                        <w:p>
                          <w:r>
                            <w:drawing>
                              <wp:inline>
                                <wp:extent cx="1905000" cy="952500"/>
                                <a:graphic>
                                  <a:graphicData>
                                    <pic:pic>
                                      <pic:blipFill>
                                        <a:blip r:embed="rImg1"/>
                                        <a:srcRect l="10000" t="5000" r="10000" b="5000"/>
                                      </pic:blipFill>
                                    </pic:pic>
                                  </a:graphicData>
                                </a:graphic>
                              </wp:inline>
                            </w:drawing>
                          </w:r>
                        </w:p>
                        <w:p>
                          <w:r>
                            <w:drawing>
                              <wp:anchor>
                                <wp:positionH><wp:align>center</wp:align></wp:positionH>
                                <wp:extent cx="1270000" cy="1270000"/>
                                <a:graphic>
                                  <a:graphicData>
                                    <pic:pic>
                                      <pic:blipFill><a:blip r:embed="rImg1"/></pic:blipFill>
                                    </pic:pic>
                                  </a:graphicData>
                                </a:graphic>
                              </wp:anchor>
                            </w:drawing>
                          </w:r>
                        </w:p>
                        <w:p>
                          <w:r>
                            <w:pict>
                              <v:shape>
                                <v:imagedata r:id="rImg1"/>
                              </v:shape>
                              <v:textbox>
                                <w:txbxContent>
                                  <w:p><w:r><w:t>Text inside box</w:t></w:r></w:p>
                                </w:txbxContent>
                              </v:textbox>
                            </w:pict>
                          </w:r>
                        </w:p>
                      </w:body>
                    </w:document>
                """)
            )
        )

        val doc = OfficeDocumentHelper.parseWordDocument(docx)
        val images = doc.paragraphs.flatMap { it.mediaElements }
            .filterIsInstance<WordMediaElement.ImageBlock>()
        assertTrue("Expected at least 3 images (inline, anchor, VML), got ${images.size}", images.size >= 3)

        val cropped = images.firstOrNull { it.cropLeftFraction > 0.05f }
        assertNotNull("Expected srcRect crop metadata", cropped)
        assertEquals(0.1f, cropped!!.cropLeftFraction, 0.01f)
        assertEquals(0.05f, cropped.cropTopFraction, 0.01f)

        val floating = images.firstOrNull { it.isFloating }
        assertNotNull("Expected floating anchored image", floating)
        assertEquals(WordAlign.CENTER, floating!!.align)

        assertTrue(
            "Expected textbox text extracted",
            doc.paragraphs.any { it.text.contains("Text inside box") }
        )
    }

    @Test
    fun test05_hindiDevanagariKrutiDevAndRtl() = runBlocking {
        val docx = writeDocx(
            "hindi_kruti_rtl.docx",
            mapOf(
                "word/document.xml" to xmlPart("""
                    <?xml version="1.0" encoding="UTF-8"?>
                    <w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
                      <w:body>
                        <w:p>
                          <w:r>
                            <w:rPr>
                              <w:rFonts w:cs="Noto Sans Devanagari"/>
                              <w:szCs w:val="32"/>
                              <w:bCs/>
                            </w:rPr>
                            <w:t>नमस्ते भारत</w:t>
                          </w:r>
                        </w:p>
                        <w:p>
                          <w:r>
                            <w:rPr>
                              <w:rFonts w:ascii="Kruti Dev 010" w:hAnsi="Kruti Dev 010"/>
                            </w:rPr>
                            <w:t>ueLrs Hkkjr</w:t>
                          </w:r>
                        </w:p>
                        <w:p>
                          <w:pPr><w:bidi/></w:pPr>
                          <w:r>
                            <w:rPr><w:rtl/></w:rPr>
                            <w:t>مرحبا بالعالم</w:t>
                          </w:r>
                        </w:p>
                      </w:body>
                    </w:document>
                """)
            )
        )

        val doc = OfficeDocumentHelper.parseWordDocument(docx)
        val hindi = doc.paragraphs.first { it.text.contains("नमस्ते") }
        assertEquals(16f, hindi.runs.first().fontSizePt ?: 0f, 0.2f)
        assertTrue(hindi.runs.first().isBold)

        val kruti = doc.paragraphs.first { it.text.contains("ueLrs") }
        assertEquals(AppFonts.SupportedFont.KRUTI_DEV, kruti.detectedFont)

        val rtl = doc.paragraphs.first { it.text.contains("مرحبا") }
        assertTrue("Expected RTL paragraph flag", rtl.isRtl)
        assertTrue("Expected RTL run flag", rtl.runs.first().isRtl)
    }

    @Test
    fun test06_twoColumnLinksNotesHeaderFooterTrackedChangesAndComments() = runBlocking {
        val docx = writeDocx(
            "full_features.docx",
            mapOf(
                "word/_rels/document.xml.rels" to xmlPart("""
                    <?xml version="1.0" encoding="UTF-8"?>
                    <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
                      <Relationship Id="rLink1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/hyperlink" Target="https://example.org/docs" TargetMode="External"/>
                      <Relationship Id="rHdr1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/header" Target="header1.xml"/>
                      <Relationship Id="rFtr1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/footer" Target="footer1.xml"/>
                    </Relationships>
                """),
                "word/header1.xml" to xmlPart("""
                    <?xml version="1.0" encoding="UTF-8"?>
                    <w:hdr xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
                      <w:p><w:r><w:t>Annual Report Header</w:t></w:r></w:p>
                    </w:hdr>
                """),
                "word/footer1.xml" to xmlPart("""
                    <?xml version="1.0" encoding="UTF-8"?>
                    <w:ftr xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
                      <w:p>
                        <w:r><w:t>Page </w:t></w:r>
                        <w:fldSimple w:instr=" PAGE "><w:r><w:t>1</w:t></w:r></w:fldSimple>
                      </w:p>
                    </w:ftr>
                """),
                "word/comments.xml" to xmlPart("""
                    <?xml version="1.0" encoding="UTF-8"?>
                    <w:comments xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
                      <w:comment w:id="7" w:author="Priya" w:date="2026-12-30T10:00:00Z">
                        <w:p><w:r><w:t>Please double check figure</w:t></w:r></w:p>
                      </w:comment>
                    </w:comments>
                """),
                "word/footnotes.xml" to xmlPart("""
                    <?xml version="1.0" encoding="UTF-8"?>
                    <w:footnotes xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
                      <w:footnote w:id="-1" w:type="separator"><w:p/></w:footnote>
                      <w:footnote w:id="1">
                        <w:p><w:r><w:t>Source: Census 2026</w:t></w:r></w:p>
                      </w:footnote>
                    </w:footnotes>
                """),
                "word/endnotes.xml" to xmlPart("""
                    <?xml version="1.0" encoding="UTF-8"?>
                    <w:endnotes xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
                      <w:endnote w:id="2">
                        <w:p><w:r><w:t>Appendix reference B</w:t></w:r></w:p>
                      </w:endnote>
                    </w:endnotes>
                """),
                "word/document.xml" to xmlPart("""
                    <?xml version="1.0" encoding="UTF-8"?>
                    <w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main"
                                xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">
                      <w:body>
                        <w:p>
                          <w:commentRangeStart w:id="7"/>
                          <w:r><w:t>Final </w:t></w:r>
                          <w:del><w:r><w:delText>OLD_REMOVED</w:delText></w:r></w:del>
                          <w:ins><w:r><w:t>NEW_ADDED</w:t></w:r></w:ins>
                          <w:hyperlink r:id="rLink1"><w:r><w:t> DocsLink</w:t></w:r></w:hyperlink>
                          <w:r><w:footnoteReference w:id="1"/></w:r>
                          <w:commentRangeEnd w:id="7"/>
                        </w:p>
                        <w:sectPr>
                          <w:pgSz w:w="12240" w:h="15840" w:orient="portrait"/>
                          <w:pgMar w:top="1080" w:bottom="1080" w:left="1440" w:right="1440"/>
                          <w:cols w:num="2"/>
                        </w:sectPr>
                      </w:body>
                    </w:document>
                """)
            )
        )

        val doc = OfficeDocumentHelper.parseWordDocument(docx)
        assertEquals(2, doc.pageLayout.columnCount)
        assertEquals(72f, doc.pageLayout.marginLeftPt, 1f)
        assertEquals(1, doc.comments.size)
        assertEquals("Priya", doc.comments[0].author)
        assertTrue(doc.footnotes.any { it.text.contains("Census 2026") })
        assertTrue(doc.endnotes.any { it.text.contains("Appendix reference B") })

        val mainPara = doc.paragraphs.first { it.text.contains("Final") }
        assertTrue("Expected inserted text kept", mainPara.text.contains("NEW_ADDED"))
        assertFalse("Expected deleted text hidden", mainPara.text.contains("OLD_REMOVED"))
        assertTrue("Expected commentId linked", mainPara.commentIds.contains("7"))
        assertTrue(
            "Expected hyperlink target resolved",
            mainPara.runs.any { it.hyperlinkUrl == "https://example.org/docs" }
        )
        assertTrue("Expected header parsed", doc.paragraphs.any { it.isHeaderOrFooter && it.text.contains("Annual Report Header") })
        assertTrue("Expected footnote appended", doc.paragraphs.any { it.isFootnoteOrEndnote && it.text.contains("Census 2026") })
        assertTrue("Expected endnote appended", doc.paragraphs.any { it.isFootnoteOrEndnote && it.text.contains("Appendix reference B") })
    }

    @Test
    fun test07_300PagesChunkedStreaming() = runBlocking {
        val sb = StringBuilder()
        sb.append("""<?xml version="1.0" encoding="UTF-8"?>""")
        sb.append("""<w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main"><w:body>""")
        for (page in 1..300) {
            sb.append("""<w:p><w:r><w:t>Page $page paragraph alpha content for stress testing.</w:t></w:r></w:p>""")
            if (page < 300) {
                sb.append("""<w:p><w:r><w:br w:type="page"/></w:r></w:p>""")
            }
        }
        sb.append("""</w:body></w:document>""")

        val docx = writeDocx(
            "stress_300_pages.docx",
            mapOf("word/document.xml" to sb.toString().toByteArray(StandardCharsets.UTF_8))
        )

        var firstChunkSize = -1
        val progressEvents = mutableListOf<Float>()
        val doc = OfficeDocumentHelper.parseWordDocumentChunked(
            file = docx,
            onProgress = { progressEvents.add(it) },
            onFirstChunkReady = { first -> firstChunkSize = first.paragraphs.size }
        )

        assertTrue("Expected early first-chunk callback for 300-page doc", firstChunkSize in 1..40)
        assertTrue("Expected progress events", progressEvents.isNotEmpty())
        assertTrue("Expected >= 300 paragraphs, got ${doc.paragraphs.size}", doc.paragraphs.size >= 300)
        assertTrue(doc.paragraphs.any { it.text.contains("Page 300") })
    }

    @Test
    fun test08_edgeCases_emptyCorruptedEncryptedAndLegacyDocTable() = runBlocking {
        // 1. Empty 0-byte file
        val emptyFile = tempFolder.newFile("empty.docx")
        val emptyDoc = OfficeDocumentHelper.parseWordDocument(emptyFile)
        assertTrue(emptyDoc.paragraphs.isEmpty() || emptyDoc.isCorrupted)

        // 2. Corrupted zip bytes
        val corruptFile = tempFolder.newFile("corrupt.docx")
        corruptFile.writeBytes("not a valid zip archive at all".toByteArray())
        val corruptDoc = OfficeDocumentHelper.parseWordDocument(corruptFile)
        assertTrue("Expected corrupted flag or clear message", corruptDoc.isCorrupted || corruptDoc.paragraphs.isEmpty())

        // 3. Simulated OLE2 encrypted file
        val encBytes = ByteArray(1024)
        encBytes[0] = 0xD0.toByte()
        encBytes[1] = 0xCF.toByte()
        encBytes[2] = 0x11.toByte()
        encBytes[3] = 0xE0.toByte()
        val marker = "EncryptedPackage".toByteArray(StandardCharsets.UTF_16LE)
        System.arraycopy(marker, 0, encBytes, 128, marker.size)
        val encFile = tempFolder.newFile("protected.docx")
        encFile.writeBytes(encBytes)
        val encDoc = OfficeDocumentHelper.parseWordDocument(encFile)
        assertTrue("Expected encrypted flag", encDoc.isEncrypted)

        // 4. Legacy .doc with 0x07 cell/row table delimiters
        val baos = ByteArrayOutputStream()
        baos.write("Quarterly Sales Summary\r".toByteArray(StandardCharsets.US_ASCII))
        baos.write("Region\u0007Revenue\u0007\u0007North\u00071200\u0007\u0007South\u00071500\u0007\u0007".toByteArray(StandardCharsets.US_ASCII))
        val legacyFile = tempFolder.newFile("legacy_table.doc")
        legacyFile.writeBytes(baos.toByteArray())
        val legacyDoc = OfficeDocumentHelper.parseWordDocument(legacyFile)
        assertTrue("Expected isLimitedPreview for legacy .doc", legacyDoc.isLimitedPreview)
        val legacyTable = legacyDoc.paragraphs.flatMap { it.mediaElements }
            .filterIsInstance<WordMediaElement.TableBlock>()
            .firstOrNull()
        assertNotNull("Expected extracted TableBlock from legacy .doc 0x07 delimiters", legacyTable)
        assertTrue(legacyTable!!.rows.size >= 2)
    }
}
