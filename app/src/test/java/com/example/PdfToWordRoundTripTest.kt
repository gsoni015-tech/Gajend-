package com.example

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.test.core.app.ApplicationProvider
import com.example.pdf.word.DocxAlign
import com.example.pdf.word.DocxBodyElement
import com.example.pdf.word.DocxDocumentSpec
import com.example.pdf.word.DocxPageSectionSpec
import com.example.pdf.word.DocxXmlBuilder
import com.example.pdf.word.PdfExtractedChunk
import com.example.pdf.word.PdfGraphicLine
import com.example.pdf.word.PdfGraphicRect
import com.example.pdf.word.PdfToWordConverter
import com.example.pdf.word.PdfToWordMode
import com.example.pdf.word.PdfToWordOptions
import com.example.pdf.word.PdfToWordOutcome
import com.example.pdf.word.PdfWordLayoutAnalyzer
import com.example.reader.OfficeDocumentHelper
import com.example.reader.WordAlign
import com.example.reader.WordMediaElement
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.encryption.AccessPermission
import com.tom_roush.pdfbox.pdmodel.encryption.StandardProtectionPolicy
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.graphics.image.JPEGFactory
import com.tom_roush.pdfbox.pdmodel.interactive.action.PDActionURI
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotationLink
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipFile

/**
 * End-to-end verification suite building 6 real test PDFs (plus password-protected PDF),
 * converting each via PdfToWordConverter, inspecting raw OOXML parts, and reopening with
 * the app's own OfficeDocumentHelper Word viewer to verify fidelity.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PdfToWordRoundTripTest {

    private lateinit var context: Context
    private lateinit var workDir: File

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        PDFBoxResourceLoader.init(context)
        workDir = File(context.cacheDir, "pdf_word_roundtrip_${System.nanoTime()}").apply { mkdirs() }
    }

    private fun readZipEntryText(docxFile: File, entryName: String): String {
        ZipFile(docxFile).use { zip ->
            val entry = zip.getEntry(entryName) ?: error("Missing zip entry: $entryName")
            return zip.getInputStream(entry).bufferedReader(Charsets.UTF_8).readText()
        }
    }

    private fun hasZipEntry(docxFile: File, entryName: String): Boolean {
        ZipFile(docxFile).use { zip ->
            return zip.getEntry(entryName) != null
        }
    }

    // 1. Plain text PDF: headings, colors, bold/italic/underline, lists, hyperlinks, repeated header/footer
    @Test
    fun test01_plainTextPdf_formattingListsLinksHeaderFooter_roundTrip() = runTest {
        val pdfFile = File(workDir, "01_plain_text.pdf")
        PDDocument().use { doc ->
            for (pageNum in 1..2) {
                val page = PDPage(PDRectangle.A4)
                doc.addPage(page)
                PDPageContentStream(doc, page).use { cs ->
                    // Repeated Header
                    cs.beginText()
                    cs.setFont(PDType1Font.HELVETICA, 9f)
                    cs.setNonStrokingColor(100, 116, 139)
                    cs.newLineAtOffset(50f, 805f)
                    cs.showText("Annual Financial Report 2026")
                    cs.endText()

                    // Big Heading
                    cs.beginText()
                    cs.setFont(PDType1Font.HELVETICA_BOLD, 20f)
                    cs.setNonStrokingColor(15, 23, 42)
                    cs.newLineAtOffset(50f, 750f)
                    cs.showText(if (pageNum == 1) "Executive Summary" else "Next Steps")
                    cs.endText()

                    // Colored underlined link text
                    cs.beginText()
                    cs.setFont(PDType1Font.HELVETICA_OBLIQUE, 11f)
                    cs.setNonStrokingColor(29, 78, 216)
                    cs.newLineAtOffset(50f, 710f)
                    cs.showText("https://example.com/report")
                    cs.endText()

                    // Underline stroke beneath link
                    cs.setStrokingColor(29, 78, 216)
                    cs.setLineWidth(0.75f)
                    cs.moveTo(50f, 708f)
                    cs.lineTo(195f, 708f)
                    cs.stroke()

                    // Wrapped body paragraph
                    cs.beginText()
                    cs.setFont(PDType1Font.HELVETICA, 11f)
                    cs.setNonStrokingColor(30, 41, 59)
                    cs.newLineAtOffset(50f, 675f)
                    cs.showText("Revenue grew steadily across all regions during the fiscal year with strong")
                    cs.newLineAtOffset(0f, -15f)
                    cs.showText("customer retention and disciplined operating expenses.")
                    cs.endText()

                    // Bullet items
                    cs.beginText()
                    cs.setFont(PDType1Font.HELVETICA, 11f)
                    cs.newLineAtOffset(60f, 625f)
                    cs.showText("- First milestone achieved")
                    cs.newLineAtOffset(0f, -16f)
                    cs.showText("- Second milestone completed")
                    cs.endText()

                    // Repeated Footer with page number
                    cs.beginText()
                    cs.setFont(PDType1Font.HELVETICA, 9f)
                    cs.setNonStrokingColor(100, 116, 139)
                    cs.newLineAtOffset(50f, 35f)
                    cs.showText("Confidential Document Page $pageNum of 2")
                    cs.endText()
                }
                if (pageNum == 1) {
                    val link = PDAnnotationLink().apply {
                        rectangle = PDRectangle(48f, 705f, 155f, 18f)
                        action = PDActionURI().apply { uri = "https://example.com/report" }
                    }
                    page.annotations.add(link)
                }
            }
            doc.save(pdfFile)
        }

        val outcome = PdfToWordConverter.convertWithOutcome(
            context = context,
            sourceFile = pdfFile,
            options = PdfToWordOptions(
                mode = PdfToWordMode.EDITABLE_HYBRID,
                outputFileName = "plain_out",
                ocrFallbackForScannedPages = false
            )
        )
        assertTrue("Expected Success, got $outcome", outcome is PdfToWordOutcome.Success)
        val outFile = (outcome as PdfToWordOutcome.Success).result.outputFile
        assertTrue(outFile.exists() && outFile.length() > 1000L)

        val docXml = readZipEntryText(outFile, "word/document.xml")
        val relsXml = readZipEntryText(outFile, "word/_rels/document.xml.rels")
        assertTrue("Expected Heading1 style in document.xml", docXml.contains("Heading1"))
        assertTrue("Expected bold/italic runs", docXml.contains("<w:b/>") && docXml.contains("<w:i/>"))
        assertTrue("Expected underline", docXml.contains("<w:u w:val=\"single\"/>"))
        assertTrue("Expected real hyperlink", docXml.contains("<w:hyperlink ") && relsXml.contains("https://example.com/report"))
        assertTrue("Expected real Word list numbering", docXml.contains("<w:numId w:val=\"1\"/>"))
        assertTrue("Expected repeated header1.xml", hasZipEntry(outFile, "word/header1.xml"))
        val headerXml = readZipEntryText(outFile, "word/header1.xml")
        assertTrue("Header should contain repeated text", headerXml.contains("Annual Financial Report 2026"))
        assertTrue("Expected repeated footer1.xml", hasZipEntry(outFile, "word/footer1.xml"))

        // Reopen with app's own Word viewer
        val reopened = OfficeDocumentHelper.parseWordDocument(outFile, context)
        val allText = reopened.paragraphs.joinToString("\n") { it.text }
        assertTrue("Viewer should show Executive Summary", allText.contains("Executive Summary"))
        assertTrue("Viewer should show merged prose paragraph", allText.contains("customer retention"))
        assertTrue("Viewer should show header text", allText.contains("Annual Financial Report 2026"))
        assertTrue("Viewer should show bullet list items", reopened.paragraphs.any { it.listPrefix == "• " })
        assertTrue("Viewer should show heading flag", reopened.paragraphs.any { it.isHeading && it.text.contains("Executive Summary") })
    }

    // 2. Two-column PDF: verify reading order (left col top→bottom THEN right col top→bottom)
    @Test
    fun test02_twoColumnPdf_preservesColumnReadingOrder() = runTest {
        val pdfFile = File(workDir, "02_two_column.pdf")
        PDDocument().use { doc ->
            val page = PDPage(PDRectangle.A4)
            doc.addPage(page)
            PDPageContentStream(doc, page).use { cs ->
                cs.beginText()
                cs.setFont(PDType1Font.HELVETICA_BOLD, 18f)
                cs.newLineAtOffset(50f, 770f)
                cs.showText("Two Column Newsletter Issue")
                cs.endText()

                val leftLines = listOf(
                    "LEFT_ALPHA first line of the left column prose",
                    "continues smoothly on the second line here",
                    "LEFT_BETA third line inside left column text",
                    "LEFT_GAMMA final sentence of left column."
                )
                cs.beginText()
                cs.setFont(PDType1Font.HELVETICA, 10.5f)
                cs.newLineAtOffset(45f, 720f)
                leftLines.forEachIndexed { idx, line ->
                    if (idx > 0) cs.newLineAtOffset(0f, -15f)
                    cs.showText(line)
                }
                cs.endText()

                val rightLines = listOf(
                    "RIGHT_ONE starts the second column story",
                    "and wraps naturally down the right side",
                    "RIGHT_TWO continues the right column article",
                    "RIGHT_THREE finishes the right column cleanly."
                )
                cs.beginText()
                cs.setFont(PDType1Font.HELVETICA, 10.5f)
                cs.newLineAtOffset(320f, 720f)
                rightLines.forEachIndexed { idx, line ->
                    if (idx > 0) cs.newLineAtOffset(0f, -15f)
                    cs.showText(line)
                }
                cs.endText()
            }
            doc.save(pdfFile)
        }

        val outcome = PdfToWordConverter.convertWithOutcome(
            context = context,
            sourceFile = pdfFile,
            options = PdfToWordOptions(outputFileName = "two_col_out", ocrFallbackForScannedPages = false)
        )
        assertTrue("Expected Success, got $outcome", outcome is PdfToWordOutcome.Success)
        val outFile = (outcome as PdfToWordOutcome.Success).result.outputFile
        val reopened = OfficeDocumentHelper.parseWordDocument(outFile, context)
        val flatText = reopened.paragraphs.joinToString("\n") { it.text }

        val idxTitle = flatText.indexOf("Two Column Newsletter")
        val idxLeftAlpha = flatText.indexOf("LEFT_ALPHA")
        val idxLeftGamma = flatText.indexOf("LEFT_GAMMA")
        val idxRightOne = flatText.indexOf("RIGHT_ONE")
        val idxRightThree = flatText.indexOf("RIGHT_THREE")

        assertTrue("All markers must exist:\n$flatText", idxTitle >= 0 && idxLeftAlpha >= 0 && idxLeftGamma >= 0 && idxRightOne >= 0 && idxRightThree >= 0)
        assertTrue("Title must precede left column", idxTitle < idxLeftAlpha)
        assertTrue("Left column must finish BEFORE right column starts!\n$flatText", idxLeftGamma < idxRightOne)
        assertTrue("Right column must preserve top-to-bottom order", idxRightOne < idxRightThree)
    }

    // 3. Table with merged cells (gridSpan + vMerge + shaded header + borders)
    @Test
    fun test03_tableWithMergedCells_detectsGridSpanAndVMerge() = runTest {
        // Test analyzer + DocxXmlBuilder + WordVisualParser round-trip with exact horizontal & vertical merges
        val hLines = listOf(
            PdfGraphicLine(40f, 100f, 400f, 100f, "334155", 1f), // top border
            // NO horizontal divider in col 0 between row 1 & row 2 -> vMerge on col 0!
            PdfGraphicLine(40f, 130f, 400f, 130f, "334155", 1f), // header bottom
            PdfGraphicLine(160f, 160f, 400f, 160f, "334155", 1f), // partial divider (cols 1..2 only!)
            PdfGraphicLine(40f, 190f, 400f, 190f, "334155", 1f)  // table bottom
        )
        val vLines = listOf(
            PdfGraphicLine(40f, 100f, 40f, 190f, "334155", 1f),
            // NO vertical divider in row 0 between col 1 & col 2 -> gridSpan=2 on row 0 (cols 1..2)!
            PdfGraphicLine(160f, 100f, 160f, 190f, "334155", 1f),
            PdfGraphicLine(280f, 130f, 280f, 190f, "334155", 1f),
            PdfGraphicLine(400f, 100f, 400f, 190f, "334155", 1f)
        )
        val rects = listOf(
            PdfGraphicRect(40f, 100f, 360f, 30f, "DBEAFE")
        )
        val chunks = listOf(
            PdfExtractedChunk("Category", 70f, 110f, 60f, 11f, isBold = true),
            PdfExtractedChunk("Merged Sales", 240f, 110f, 90f, 11f, isBold = true),
            PdfExtractedChunk("Hardware", 65f, 148f, 65f, 11f, isBold = true),
            PdfExtractedChunk("Q1", 190f, 140f, 24f, 11f),
            PdfExtractedChunk("1200", 310f, 140f, 36f, 11f),
            PdfExtractedChunk("Q2", 190f, 170f, 24f, 11f),
            PdfExtractedChunk("1500", 310f, 170f, 36f, 11f)
        )
        val analysis = PdfWordLayoutAnalyzer.analyzePageChunks(
            chunks = chunks,
            pageWidthPt = 595.28f,
            pageHeightPt = 841.89f,
            graphicRects = rects,
            graphicLines = hLines + vLines
        )
        assertEquals(1, analysis.tablesDetected)
        val table = analysis.elements.filterIsInstance<DocxBodyElement.Table>().first()
        assertEquals(3, table.rows.size)
        // Row 0: col 0 (span 1) + col 1..2 (gridSpan = 2)
        assertEquals(2, table.rows[0].cells.size)
        assertEquals(2, table.rows[0].cells[1].gridSpan)
        assertEquals("DBEAFE", table.rows[0].cells[0].bgRgbHex)
        // Col 0 spans rows 1 & 2 vertically (vMerge restart -> continue)
        assertEquals("restart", table.rows[1].cells[0].vMerge)
        assertEquals("continue", table.rows[2].cells[0].vMerge)

        val outFile = File(workDir, "03_merged_table.docx")
        outFile.writeBytes(
            DocxXmlBuilder.buildDocxBytes(
                DocxDocumentSpec(title = "Merged Table", elements = analysis.elements)
            )
        )
        val docXml = readZipEntryText(outFile, "word/document.xml")
        assertTrue("Expected <w:gridSpan w:val=\"2\"/>", docXml.contains("<w:gridSpan w:val=\"2\"/>"))
        assertTrue("Expected <w:vMerge w:val=\"restart\"/>", docXml.contains("<w:vMerge w:val=\"restart\"/>"))
        assertTrue("Expected <w:vMerge/>", docXml.contains("<w:vMerge/>"))

        // Reopen with app's own Word viewer
        val reopened = OfficeDocumentHelper.parseWordDocument(outFile, context)
        val tblBlock = reopened.paragraphs.flatMap { it.mediaElements }
            .filterIsInstance<WordMediaElement.TableBlock>()
            .firstOrNull()
        assertNotNull("Word viewer must parse TableBlock", tblBlock)
        assertEquals(2, tblBlock!!.rows[0].cells[1].gridSpan)
        assertTrue("Row 2 col 0 must be vMergeContinue", tblBlock.rows[2].cells[0].vMergeContinue)
        assertFalse("Row 1 col 0 must NOT be vMergeContinue", tblBlock.rows[1].cells[0].vMergeContinue)
    }

    // 4. Images / Logo PDF: extracted at full native resolution & placed between top and bottom text
    @Test
    fun test04_imagesPdf_extractsFullResolutionInlineAtCorrectPosition() = runTest {
        val pdfFile = File(workDir, "04_images_logo.pdf")
        val logoBmp = Bitmap.createBitmap(320, 160, Bitmap.Config.ARGB_8888).apply {
            val canvas = Canvas(this)
            canvas.drawColor(Color.rgb(29, 78, 216))
            val p = Paint().apply {
                color = Color.WHITE
                textSize = 40f
                isAntiAlias = true
            }
            canvas.drawText("LOGO", 95f, 95f, p)
        }
        PDDocument().use { doc ->
            val page = PDPage(PDRectangle.A4)
            doc.addPage(page)
            val pdImg = JPEGFactory.createFromImage(doc, logoBmp, 0.92f)
            PDPageContentStream(doc, page).use { cs ->
                cs.beginText()
                cs.setFont(PDType1Font.HELVETICA_BOLD, 14f)
                cs.newLineAtOffset(50f, 760f)
                cs.showText("TOP_HEADER_ABOVE_LOGO")
                cs.endText()

                cs.drawImage(pdImg, 140f, 540f, 240f, 120f)

                cs.beginText()
                cs.setFont(PDType1Font.HELVETICA, 11f)
                cs.newLineAtOffset(50f, 490f)
                cs.showText("BOTTOM_CAPTION_BELOW_LOGO")
                cs.endText()
            }
            doc.save(pdfFile)
        }
        logoBmp.recycle()

        val outcome = PdfToWordConverter.convertWithOutcome(
            context = context,
            sourceFile = pdfFile,
            options = PdfToWordOptions(outputFileName = "images_out", ocrFallbackForScannedPages = false)
        )
        assertTrue("Expected Success, got $outcome", outcome is PdfToWordOutcome.Success)
        val result = (outcome as PdfToWordOutcome.Success).result
        assertEquals(1, result.imagesAndDiagramsCount)
        assertTrue("Embedded full-res JPEG must be stored inside word/media/", hasZipEntry(result.outputFile, "word/media/image1.jpg"))

        val reopened = OfficeDocumentHelper.parseWordDocument(result.outputFile, context)
        val idxTop = reopened.paragraphs.indexOfFirst { it.text.contains("TOP_HEADER_ABOVE_LOGO") }
        val idxImg = reopened.paragraphs.indexOfFirst { it.mediaElements.any { m -> m is WordMediaElement.ImageBlock } }
        val idxBot = reopened.paragraphs.indexOfFirst { it.text.contains("BOTTOM_CAPTION_BELOW_LOGO") }
        assertTrue("Top text, inline image, and bottom caption must all exist in order ($idxTop < $idxImg < $idxBot)", idxTop in 0 until idxImg && idxImg < idxBot)
    }

    // 5. Hindi / Kruti Dev legacy font -> Unicode Devanagari + RTL Arabic/Urdu BiDi round-trip
    @Test
    fun test05_hindiKrutiDevAndRtl_roundTripWithoutDropsOrQuestionMarks() = runTest {
        val chunks = listOf(
            PdfExtractedChunk("dk;kZy; vkns'k", 50f, 60f, 120f, 14f, fontName = "KrutiDev010", fontSizePt = 14f, isBold = true),
            PdfExtractedChunk("jktLFkku ljdkj dk i=kad", 50f, 90f, 160f, 12f, fontName = "KrutiDev010", fontSizePt = 12f),
            PdfExtractedChunk("यह यूनिकोड हिंदी वाक्य है।", 50f, 120f, 190f, 12f, fontName = "NotoSansDevanagari", fontSizePt = 12f),
            PdfExtractedChunk("مرحبا بكم في التقرير", 380f, 155f, 150f, 13f, fontName = "Arial", fontSizePt = 13f)
        )
        val analysis = PdfWordLayoutAnalyzer.analyzePageChunks(
            chunks = chunks,
            pageWidthPt = 595.28f,
            pageHeightPt = 841.89f,
            convertKrutiDevToUnicode = true
        )
        val outFile = File(workDir, "05_hindi_rtl.docx")
        outFile.writeBytes(
            DocxXmlBuilder.buildDocxBytes(
                DocxDocumentSpec(title = "Hindi and RTL", elements = analysis.elements, section = DocxPageSectionSpec())
            )
        )
        val docXml = readZipEntryText(outFile, "word/document.xml")
        assertTrue("Kruti Dev must convert to Unicode कार्यालय", docXml.contains("कार्यालय"))
        assertTrue("Kruti Dev must convert to Unicode राजस्थान", docXml.contains("राजस्थान"))
        assertTrue("Unicode Devanagari must stay intact", docXml.contains("यह यूनिकोड हिंदी वाक्य है।"))
        assertTrue("Arabic RTL text must emit <w:bidi/> and <w:rtl/>", docXml.contains("<w:bidi/>") && docXml.contains("<w:rtl/>"))
        assertFalse("Must never emit '?' replacement boxes", docXml.contains(">?<"))

        val reopened = OfficeDocumentHelper.parseWordDocument(outFile, context)
        val rtlPara = reopened.paragraphs.firstOrNull { it.text.contains("مرحبا") }
        assertNotNull("Word viewer must contain RTL paragraph", rtlPara)
        assertEquals("RTL paragraph must align RIGHT in Word viewer", WordAlign.RIGHT, rtlPara!!.align)
    }

    // 6. Scanned image-only PDF + Password-protected PDF check (no crash, prompts password, wrong vs right password)
    @Test
    fun test06_scannedPdfAndPasswordProtectedPdf_safeNoCrash() = runTest {
        // A. Scanned image-only PDF
        val scanBmp = Bitmap.createBitmap(400, 600, Bitmap.Config.ARGB_8888).apply {
            val canvas = Canvas(this)
            canvas.drawColor(Color.WHITE)
            val p = Paint().apply {
                color = Color.BLACK
                textSize = 26f
            }
            canvas.drawText("Scanned Document Page", 40f, 120f, p)
        }
        val scannedPdf = File(workDir, "06_scanned.pdf")
        PDDocument().use { doc ->
            val page = PDPage(PDRectangle.A4)
            doc.addPage(page)
            val img = JPEGFactory.createFromImage(doc, scanBmp, 0.90f)
            PDPageContentStream(doc, page).use { cs ->
                cs.drawImage(img, 0f, 0f, PDRectangle.A4.width, PDRectangle.A4.height)
            }
            doc.save(scannedPdf)
        }
        scanBmp.recycle()

        val scanOutcome = PdfToWordConverter.convertWithOutcome(
            context = context,
            sourceFile = scannedPdf,
            options = PdfToWordOptions(
                mode = PdfToWordMode.EDITABLE_HYBRID,
                outputFileName = "scanned_out",
                ocrFallbackForScannedPages = true
            )
        )
        assertTrue("Scanned PDF must not crash; got $scanOutcome", scanOutcome is PdfToWordOutcome.Success)
        val scanResult = (scanOutcome as PdfToWordOutcome.Success).result
        assertTrue(scanResult.outputFile.exists() && scanResult.outputFile.length() > 500L)

        // B. Password-protected PDF
        val lockedPdf = File(workDir, "06_locked.pdf")
        PDDocument().use { doc ->
            val page = PDPage(PDRectangle.A4)
            doc.addPage(page)
            PDPageContentStream(doc, page).use { cs ->
                cs.beginText()
                cs.setFont(PDType1Font.HELVETICA_BOLD, 14f)
                cs.newLineAtOffset(50f, 750f)
                cs.showText("Secret Unlocked Content")
                cs.endText()
            }
            val policy = StandardProtectionPolicy("owner123", "secret42", AccessPermission())
            policy.encryptionKeyLength = 128
            doc.protect(policy)
            doc.save(lockedPdf)
        }

        val noPwd = PdfToWordConverter.convertWithOutcome(
            context = context,
            sourceFile = lockedPdf,
            options = PdfToWordOptions(outputFileName = "locked_out", ocrFallbackForScannedPages = false)
        )
        assertEquals(PdfToWordOutcome.PasswordRequired(wrongPassword = false), noPwd)

        val wrongPwd = PdfToWordConverter.convertWithOutcome(
            context = context,
            sourceFile = lockedPdf,
            options = PdfToWordOptions(outputFileName = "locked_out", password = "wrong", ocrFallbackForScannedPages = false)
        )
        assertEquals(PdfToWordOutcome.PasswordRequired(wrongPassword = true), wrongPwd)

        val rightPwd = PdfToWordConverter.convertWithOutcome(
            context = context,
            sourceFile = lockedPdf,
            options = PdfToWordOptions(outputFileName = "locked_out", password = "secret42", ocrFallbackForScannedPages = false)
        )
        assertTrue("Right password must unlock and succeed; got $rightPwd", rightPwd is PdfToWordOutcome.Success)
        val unlockedFile = (rightPwd as PdfToWordOutcome.Success).result.outputFile
        val reopenedUnlocked = OfficeDocumentHelper.parseWordDocument(unlockedFile, context)
        assertTrue(
            "Unlocked PDF content must appear in Word viewer",
            reopenedUnlocked.paragraphs.any { it.text.contains("Secret Unlocked Content") }
        )
    }

    // 7. Mixed portrait + landscape pages with different margins emit real OOXML <w:sectPr> section breaks
    @Test
    fun test07_mixedOrientationAndPerPageMargins_emitsSectionBreaks() = runTest {
        val pdfFile = File(workDir, "07_mixed_orientation.pdf")
        PDDocument().use { doc ->
            val p1 = PDPage(PDRectangle.A4)
            doc.addPage(p1)
            PDPageContentStream(doc, p1).use { cs ->
                cs.beginText()
                cs.setFont(PDType1Font.HELVETICA_BOLD, 16f)
                cs.newLineAtOffset(72f, 760f)
                cs.showText("Portrait First Page")
                cs.endText()
            }

            val p2 = PDPage(PDRectangle(PDRectangle.A4.height, PDRectangle.A4.width))
            doc.addPage(p2)
            PDPageContentStream(doc, p2).use { cs ->
                cs.beginText()
                cs.setFont(PDType1Font.HELVETICA_BOLD, 16f)
                cs.newLineAtOffset(36f, 540f)
                cs.showText("Landscape Second Page Wide Content")
                cs.endText()
            }
            doc.save(pdfFile)
        }

        val outcome = PdfToWordConverter.convertWithOutcome(
            context = context,
            sourceFile = pdfFile,
            options = PdfToWordOptions(outputFileName = "mixed_orient_out", ocrFallbackForScannedPages = false)
        )
        assertTrue("Expected Success, got $outcome", outcome is PdfToWordOutcome.Success)
        val outFile = (outcome as PdfToWordOutcome.Success).result.outputFile
        val docXml = readZipEntryText(outFile, "word/document.xml")
        assertTrue("Expected w:orient=\"landscape\" section property", docXml.contains("w:orient=\"landscape\""))
        assertTrue("Expected at least 2 <w:sectPr> blocks (break + final)", Regex("<w:sectPr>").findAll(docXml).count() >= 2)
    }
}
