package com.example

import com.example.pdf.text.IndexedTextSpan
import com.example.pdf.text.NormalizedTextRect
import com.example.pdf.text.PageTextLayout
import com.example.pdf.text.PdfTextSpan
import com.example.pdf.translate.PdfLensTranslator
import com.example.pdf.translate.TranslateLanguageInfo
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], manifest = Config.NONE)
class PdfLensTranslatorTest {

    @Test
    fun supportedLanguages_containsMainLanguagesWithKrutiDev() {
        assertEquals(4, PdfLensTranslator.SUPPORTED_LANGUAGES.size)
        assertEquals(TranslateLanguageInfo.AUTO_TAG, PdfLensTranslator.resolveLanguage("auto")?.tag)
        assertEquals("Hindi", PdfLensTranslator.displayNameFor("hi"))
        assertEquals("English", PdfLensTranslator.displayNameFor("en"))
        assertEquals("Gujarati", PdfLensTranslator.displayNameFor("gu"))
        assertEquals("Kruti Dev", PdfLensTranslator.displayNameFor("kruti"))
        assertNull(PdfLensTranslator.resolveLanguage("mr"))
        assertNull(PdfLensTranslator.resolveLanguage("bn"))
        assertNull(PdfLensTranslator.resolveLanguage("ja"))
        assertFalse(PdfLensTranslator.isRtlLanguage("hi"))
        assertFalse(PdfLensTranslator.isRtlLanguage("en"))
        assertFalse(PdfLensTranslator.isRtlLanguage("kruti"))
    }

    @Test
    fun isLikelyKrutiDevPage_detectsGarbledLegacyKrutiText() {
        val krutiLines = listOf("Hkkjr ,d egku ns'k gS", "dk;kZy; vkns'k", "fnukad 12-05-2026")
        assertTrue(PdfLensTranslator.isLikelyKrutiDevPage(krutiLines))
        val englishLines = listOf("Official Invoice Statement", "Customer Name: Rajesh Kumar")
        assertFalse(PdfLensTranslator.isLikelyKrutiDevPage(englishLines))
        val unicodeHindiLines = listOf("भारत एक महान देश है", "कार्यालय आदेश")
        assertFalse(PdfLensTranslator.isLikelyKrutiDevPage(unicodeHindiLines))
    }

    @Test
    fun shouldTranslateText_skipsNumbersDatesAndSymbols() {
        assertFalse(PdfLensTranslator.shouldTranslateText(""))
        assertFalse(PdfLensTranslator.shouldTranslateText("   "))
        assertFalse(PdfLensTranslator.shouldTranslateText("12345"))
        assertFalse(PdfLensTranslator.shouldTranslateText("2026-12-31"))
        assertFalse(PdfLensTranslator.shouldTranslateText("₹450.00"))
        assertFalse(PdfLensTranslator.shouldTranslateText("a"))
        assertTrue(PdfLensTranslator.shouldTranslateText("Invoice Total"))
        assertTrue(PdfLensTranslator.shouldTranslateText("नमस्ते दुनिया"))
        assertTrue(PdfLensTranslator.shouldTranslateText("مرحبا"))
        assertTrue(PdfLensTranslator.shouldTranslateText("Page 12"))
    }

    @Test
    fun groupSpansIntoLineSegments_mergesSameLineAndSplitsColumns() {
        val spans = listOf(
            // Column 1 row 1
            IndexedTextSpan(0, 5, PdfTextSpan("Hello", NormalizedTextRect(0.05f, 0.10f, 0.13f, 0.13f))),
            IndexedTextSpan(6, 11, PdfTextSpan("World", NormalizedTextRect(0.14f, 0.10f, 0.22f, 0.13f))),
            // Column 2 row 1 (large horizontal gap -> separate segment!)
            IndexedTextSpan(12, 17, PdfTextSpan("Right", NormalizedTextRect(0.55f, 0.10f, 0.63f, 0.13f))),
            IndexedTextSpan(18, 24, PdfTextSpan("Column", NormalizedTextRect(0.64f, 0.10f, 0.74f, 0.13f))),
            // Numeric cell (should be skipped)
            IndexedTextSpan(25, 30, PdfTextSpan("12345", NormalizedTextRect(0.82f, 0.10f, 0.90f, 0.13f))),
            // Row 2
            IndexedTextSpan(31, 37, PdfTextSpan("Second", NormalizedTextRect(0.05f, 0.20f, 0.15f, 0.23f))),
            IndexedTextSpan(38, 42, PdfTextSpan("line", NormalizedTextRect(0.16f, 0.20f, 0.22f, 0.23f)))
        )
        val layout = PageTextLayout(
            pageIndex = 0,
            indexedText = "Hello World Right Column 12345 Second line",
            spans = spans
        )
        val segments = PdfLensTranslator.groupSpansIntoLineSegments(layout)
        assertEquals(3, segments.size)

        assertEquals("Hello World", segments[0].text)
        assertEquals(0.05f, segments[0].rect.left, 0.001f)
        assertEquals(0.22f, segments[0].rect.right, 0.001f)

        assertEquals("Right Column", segments[1].text)
        assertEquals(0.55f, segments[1].rect.left, 0.001f)
        assertEquals(0.74f, segments[1].rect.right, 0.001f)

        assertEquals("Second line", segments[2].text)
        assertEquals(0.20f, segments[2].rect.top, 0.001f)
    }

    @Test
    fun detectScriptLanguageFallback_identifiesMajorScripts() {
        assertEquals("hi", PdfLensTranslator.detectScriptLanguageFallback("भारत एक महान देश है"))
        assertEquals("bn", PdfLensTranslator.detectScriptLanguageFallback("বাংলাদেশ সুন্দর"))
        assertEquals("gu", PdfLensTranslator.detectScriptLanguageFallback("ગુજરાત ભારત"))
        assertEquals("ta", PdfLensTranslator.detectScriptLanguageFallback("தமிழ் மொழி"))
        assertEquals("te", PdfLensTranslator.detectScriptLanguageFallback("తెలుగు భాష"))
        assertEquals("kn", PdfLensTranslator.detectScriptLanguageFallback("ಕನ್ನಡ ಭಾಷೆ"))
        assertEquals("ar", PdfLensTranslator.detectScriptLanguageFallback("مرحبا بالعالم"))
        assertEquals("ru", PdfLensTranslator.detectScriptLanguageFallback("Привет мир"))
        assertEquals("ja", PdfLensTranslator.detectScriptLanguageFallback("こんにちは世界"))
        assertEquals("ko", PdfLensTranslator.detectScriptLanguageFallback("안녕하세요 세계"))
        assertEquals("zh", PdfLensTranslator.detectScriptLanguageFallback("你好世界"))
        assertEquals("en", PdfLensTranslator.detectScriptLanguageFallback("Hello world document"))
    }

    @Test
    fun parseGoogleTranslateResponse_joinsSentencesCleanly() {
        val sample = """[[["नमस्ते दुनिया\n","Hello World\n",null,null,10],["दूसरी पंक्ति","Second line",null,null,10]],null,"en"]"""
        val parsed = PdfLensTranslator.parseGoogleTranslateResponse(sample)
        assertEquals("नमस्ते दुनिया\nदूसरी पंक्ति", parsed)
        assertNull(PdfLensTranslator.parseGoogleTranslateResponse("{}"))
    }

    @Test
    fun parseMyMemoryResponse_extractsTranslatedTextAndIgnoresWarnings() {
        val ok = """{"responseData":{"translatedText":"नमस्ते भारत"}}"""
        assertEquals("नमस्ते भारत", PdfLensTranslator.parseMyMemoryResponse(ok))
        val warn = """{"responseData":{"translatedText":"MYMEMORY WARNING: QUOTA EXCEEDED"}}"""
        assertNull(PdfLensTranslator.parseMyMemoryResponse(warn))
    }

    @Test
    fun buildTranslationBatches_respectsMaxChars() {
        val lines = List(10) { "Line number $it with sample text" }
        val batches = PdfLensTranslator.buildTranslationBatches(lines, maxChars = 75)
        assertTrue(batches.size >= 4)
        assertEquals(lines, batches.flatten())
    }
}
