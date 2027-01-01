package com.example

import com.example.pdf.edit.PdfInlineReflowEngine
import com.example.pdf.text.IndexedTextSpan
import com.example.pdf.text.NormalizedTextRect
import com.example.pdf.text.PageTextLayout
import com.example.pdf.text.PdfTextSpan
import com.example.pdf.verify.PdfVerificationHelper
import org.junit.Assert.*
import org.junit.Test

class PdfReflowAndVerifyTest {

    @Test
    fun replaceWordWithReflow_shiftsSubsequentWordsCleanly() {
        val updated = PdfInlineReflowEngine.replaceWordWithReflow(
            originalLine = "Name: Ram Kumar",
            wordIndex = 1,
            replacement = "Rameshwar Prasad"
        )
        assertEquals("Name: Rameshwar Prasad Kumar", updated)

        val deleted = PdfInlineReflowEngine.replaceWordWithReflow(
            originalLine = "Order 102 Pending",
            wordIndex = 1,
            replacement = "   "
        )
        assertEquals("Order Pending", deleted)
    }

    @Test
    fun computeReflowLines_keepsShortLineAndWrapsLongEditedLineWithoutOverflow() {
        val measure: (String, Float) -> Float = { seg, size -> seg.length * size * 0.55f }

        val shortRes = PdfInlineReflowEngine.computeReflowLines(
            text = "Hello World",
            baseFontSizePx = 12f,
            maxWidthPx = 200f,
            measureWidth = measure
        )
        assertEquals(1, shortRes.lines.size)
        assertFalse(shortRes.wasScaledDown)
        assertFalse(shortRes.wasWrapped)

        val longRes = PdfInlineReflowEngine.computeReflowLines(
            text = "This edited sentence is significantly longer than the original PDF line slot and must wrap cleanly",
            baseFontSizePx = 12f,
            maxWidthPx = 140f,
            measureWidth = measure
        )
        assertTrue(longRes.lines.size >= 2)
        assertTrue(longRes.wasWrapped)
        for (ln in longRes.lines) {
            assertTrue(
                "Line exceeded safe maxWidthPx: '$ln'",
                measure(ln, longRes.fontSizePx) <= 140.5f
            )
        }
    }

    @Test
    fun buildEditableLines_clampsRightBoundBeforeNextColumn() {
        val layout = PageTextLayout(
            pageIndex = 0,
            indexedText = "LeftText RightCol",
            spans = listOf(
                IndexedTextSpan(0, 8, PdfTextSpan("LeftText", NormalizedTextRect(0.05f, 0.20f, 0.22f, 0.23f))),
                IndexedTextSpan(9, 17, PdfTextSpan("RightCol", NormalizedTextRect(0.50f, 0.20f, 0.68f, 0.23f)))
            )
        )
        val lines = PdfInlineReflowEngine.buildEditableLines(layout)
        assertEquals(2, lines.size)
        assertTrue("Left column safeMaxRight must stop before RightCol", lines[0].safeMaxRight < 0.50f)
        assertTrue("Right column can expand toward page margin", lines[1].safeMaxRight >= 0.90f)
    }

    @Test
    fun extractCn_parsesStandardX509DistinguishedName() {
        val dn = "CN=Narayani Digital Authority,O=Example Org,C=IN"
        assertEquals("Narayani Digital Authority", PdfVerificationHelper.extractCn(dn))
        assertEquals("", PdfVerificationHelper.extractCn(""))
    }
}
