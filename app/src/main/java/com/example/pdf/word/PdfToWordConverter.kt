package com.example.pdf.word

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Path
import android.graphics.PointF
import android.graphics.Rect
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import android.util.Log
import com.example.pdf.ocr.OcrLanguageMode
import com.example.pdf.ocr.PdfOcrEngine
import com.example.pdf.text.PdfTextExtractor
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.contentstream.PDFGraphicsStreamEngine
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImage
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject
import com.tom_roush.pdfbox.pdmodel.interactive.action.PDActionURI
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotationLink
import com.tom_roush.pdfbox.text.PDFTextStripper
import com.tom_roush.pdfbox.text.TextPosition
import com.google.mlkit.vision.text.Text
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.IdentityHashMap
import kotlin.coroutines.coroutineContext
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

enum class PdfToWordMode(val title: String, val subtitle: String) {
    EDITABLE_HYBRID(
        title = "Editable + Visuals (Recommended)",
        subtitle = "True editable paragraphs, headings, lists, colors, merged tables & full-res images"
    ),
    EXACT_LAYOUT(
        title = "Exact Visual Layout",
        subtitle = "100% as-is PDF appearance including complex charts, stamps & custom fonts"
    ),
    OCR_EDITABLE(
        title = "OCR Editable (Scanned PDF)",
        subtitle = "Recognizes Hindi + English text from scanned/image PDF pages"
    )
}

enum class PdfToWordQuality(val label: String, val scaleFactor: Float, val jpegQuality: Int, val maxDimPx: Int) {
    COMPACT("Compact (150 DPI)", 1.5f, 80, 1400),
    HIGH("High (220 DPI)", 2.1f, 88, 1850),
    ULTRA("Ultra (300 DPI)", 2.8f, 94, 2300)
}

data class PdfToWordOptions(
    val mode: PdfToWordMode = PdfToWordMode.EDITABLE_HYBRID,
    val selectedPages: List<Int>? = null, // 1-based page numbers; null = all pages
    val outputFileName: String = "",
    val password: String? = null,
    val convertKrutiDevToUnicode: Boolean = true,
    val includeImagesAndDiagrams: Boolean = true,
    val detectTables: Boolean = true,
    val ocrFallbackForScannedPages: Boolean = true,
    val includePageFooter: Boolean = true,
    val quality: PdfToWordQuality = PdfToWordQuality.HIGH
)

data class PdfToWordResult(
    val outputFile: File,
    val mediaStoreUri: Uri?,
    val displayLocation: String,
    val pagesConverted: Int,
    val imagesAndDiagramsCount: Int,
    val tablesDetected: Int,
    val ocrPagesUsed: Int,
    val usedMode: PdfToWordMode,
    val failedPages: List<Int> = emptyList(),
    val ocrNote: String? = null
)

sealed interface PdfToWordOutcome {
    data class Success(val result: PdfToWordResult) : PdfToWordOutcome
    data class PasswordRequired(val wrongPassword: Boolean) : PdfToWordOutcome
    data object Cancelled : PdfToWordOutcome
    data class Error(val message: String) : PdfToWordOutcome
}

/**
 * Advanced iLovePDF-style PDF -> Microsoft Word (.docx) conversion engine.
 * Extracts real text with fonts/colors/bold/italic/underline/hyperlinks, multi-column reading order,
 * real PDF vector gridlines (including merged cells: gridSpan & vMerge), shading, full-resolution
 * CTM-positioned inline images, cropped vector-diagram regions (no page screenshots in editable mode),
 * flowing merged paragraphs, OOXML bullet/numbered lists, RTL/BiDi support, per-page size/orientation/margins,
 * repeated header/footer detection, Kruti Dev -> Unicode Hindi conversion, password-protected PDF support,
 * per-page error isolation, and structured ML Kit OCR fallback for scanned pages.
 */
object PdfToWordConverter {

    private const val TAG = "PdfToWordConverter"
    private const val MAX_PDFBOX_SCRATCH_BYTES = 8L * 1024L * 1024L
    private const val LARGE_PDF_TEMP_THRESHOLD_BYTES = 12L * 1024L * 1024L
    private const val MAX_EMBEDDED_IMAGE_PX = 4096
    private const val MIN_EMBEDDED_IMAGE_PT = 16f
    private const val MAX_IMAGES_PER_PAGE = 24
    private const val MAX_VECTOR_REGIONS_PER_PAGE = 6

    private val COMBINING_MARKS_AND_JOINERS = setOf(
        // Devanagari
        '\u0900', '\u0901', '\u0902', '\u0903',
        '\u093A', '\u093B', '\u093C', '\u093E', '\u093F', '\u0940', '\u0941',
        '\u0942', '\u0943', '\u0944', '\u0945', '\u0946', '\u0947', '\u0948',
        '\u0949', '\u094A', '\u094B', '\u094C', '\u094D', '\u094E', '\u094F',
        '\u0951', '\u0952', '\u0953', '\u0954', '\u0955', '\u0956', '\u0957',
        '\u0962', '\u0963',
        // Zero-width joiner / non-joiner (crucial for Hindi/Arabic/Malayalam shaping)
        '\u200C', '\u200D',
        // Arabic/Urdu harakat
        '\u064B', '\u064C', '\u064D', '\u064E', '\u064F', '\u0650', '\u0651', '\u0652',
        '\u0653', '\u0654', '\u0655', '\u0656', '\u0657', '\u0658', '\u0670',
        // Hebrew niqqud
        '\u05B0', '\u05B1', '\u05B2', '\u05B3', '\u05B4', '\u05B5', '\u05B6', '\u05B7',
        '\u05B8', '\u05B9', '\u05BA', '\u05BB', '\u05BC', '\u05BD', '\u05BF', '\u05C1', '\u05C2'
    )

    fun getPdfPageCount(sourceFile: File, password: String? = null): Int {
        return try {
            ParcelFileDescriptor.open(sourceFile, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                PdfRenderer(pfd).use { it.pageCount.coerceAtLeast(1) }
            }
        } catch (_: Throwable) {
            try {
                val mem = if (sourceFile.length() > LARGE_PDF_TEMP_THRESHOLD_BYTES) {
                    MemoryUsageSetting.setupTempFileOnly()
                } else {
                    MemoryUsageSetting.setupMixed(MAX_PDFBOX_SCRATCH_BYTES)
                }
                val doc = if (password.isNullOrEmpty()) {
                    PDDocument.load(sourceFile, mem)
                } else {
                    PDDocument.load(sourceFile, password, mem)
                }
                doc.use { it.numberOfPages.coerceAtLeast(1) }
            } catch (_: Throwable) {
                1
            }
        }
    }

    suspend fun convert(
        context: Context,
        sourceFile: File,
        options: PdfToWordOptions,
        onProgress: (currentPage: Int, totalPages: Int, message: String) -> Unit = { _, _, _ -> }
    ): PdfToWordResult? {
        return when (val outcome = convertWithOutcome(context, sourceFile, options, onProgress)) {
            is PdfToWordOutcome.Success -> outcome.result
            is PdfToWordOutcome.Cancelled -> throw CancellationException("Cancelled")
            else -> null
        }
    }

    private sealed interface LoadDocResult {
        data class Loaded(val document: PDDocument) : LoadDocResult
        data class PasswordError(val wrongPassword: Boolean) : LoadDocResult
        data class Failed(val error: Throwable?) : LoadDocResult
    }

    suspend fun convertWithOutcome(
        context: Context,
        sourceFile: File,
        options: PdfToWordOptions,
        onProgress: (currentPage: Int, totalPages: Int, message: String) -> Unit = { _, _, _ -> }
    ): PdfToWordOutcome = withContext(Dispatchers.IO) {
        if (!sourceFile.exists() || sourceFile.length() == 0L) {
            return@withContext PdfToWordOutcome.Error("PDF file is missing or empty.")
        }

        try {
            PDFBoxResourceLoader.init(context.applicationContext)
        } catch (t: Throwable) {
            Log.w(TAG, "PDFBoxResourceLoader.init warning", t)
        }

        var pfd: ParcelFileDescriptor? = null
        var renderer: PdfRenderer? = null
        var pdDoc: PDDocument? = null
        var tempDecryptedFile: File? = null

        try {
            // 1. Load via PDFBox first so password-protected PDFs are detected cleanly without crashing PdfRenderer
            when (val loadRes = loadPdDocumentWithPassword(sourceFile, options.password)) {
                is LoadDocResult.PasswordError -> {
                    return@withContext PdfToWordOutcome.PasswordRequired(wrongPassword = loadRes.wrongPassword)
                }
                is LoadDocResult.Loaded -> {
                    pdDoc = loadRes.document
                }
                is LoadDocResult.Failed -> {
                    Log.w(TAG, "PDFBox load failed, continuing with PdfRenderer/OCR if possible", loadRes.error)
                }
            }

            // 2. Open PdfRenderer (creating a temporary decrypted copy ONLY if PDF is encrypted)
            try {
                pfd = ParcelFileDescriptor.open(sourceFile, ParcelFileDescriptor.MODE_READ_ONLY)
                renderer = PdfRenderer(pfd)
            } catch (sec: SecurityException) {
                if (pdDoc != null) {
                    try { pfd?.close() } catch (_: Exception) {}
                    pfd = null
                    tempDecryptedFile = File.createTempFile("word_dec_", ".pdf", context.cacheDir)
                    pdDoc.isAllSecurityToBeRemoved = true
                    pdDoc.save(tempDecryptedFile)
                    // Reload clean unlocked handle so page streams stay readable
                    try {
                        pfd = ParcelFileDescriptor.open(tempDecryptedFile, ParcelFileDescriptor.MODE_READ_ONLY)
                        renderer = PdfRenderer(pfd)
                    } catch (t: Throwable) {
                        Log.w(TAG, "Decrypted temp PdfRenderer failed", t)
                        try { pfd?.close() } catch (_: Exception) {}
                        pfd = null
                        renderer = null
                    }
                } else {
                    Log.w(TAG, "Encrypted PDF could not be opened by PdfRenderer", sec)
                    return@withContext PdfToWordOutcome.PasswordRequired(
                        wrongPassword = !options.password.isNullOrEmpty()
                    )
                }
            } catch (t: Throwable) {
                Log.w(TAG, "PdfRenderer unavailable, falling back to PDFBox-only mode", t)
                try { pfd?.close() } catch (_: Exception) {}
                pfd = null
                renderer = null
            }

            val totalDocPages = (pdDoc?.numberOfPages ?: renderer?.pageCount ?: 0).coerceAtLeast(1)
            val pagesToConvert = (options.selectedPages
                ?.filter { it in 1..totalDocPages }
                ?.distinct()
                ?.sorted()
                ?.takeIf { it.isNotEmpty() }
                ?: (1..totalDocPages).toList())

            // 3. Lightweight first pass for repeated header/footer detection across multi-page documents
            var headerFooter = PdfWordLayoutAnalyzer.RepeatedHeaderFooterResult()
            if (options.mode == PdfToWordMode.EDITABLE_HYBRID && pdDoc != null && pagesToConvert.size >= 2 && pagesToConvert.size <= 150) {
                val candidates = mutableListOf<PdfWordLayoutAnalyzer.PageBandCandidate>()
                for (pageNumber in pagesToConvert) {
                    coroutineContext.ensureActive()
                    try {
                        val pageIdx = pageNumber - 1
                        val (_, pageH) = getPageSizePt(renderer, pdDoc, pageIdx)
                        candidates.add(extractHeaderFooterCandidate(pdDoc, pageNumber, pageH))
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Throwable) {
                        candidates.add(PdfWordLayoutAnalyzer.PageBandCandidate())
                    }
                }
                headerFooter = PdfWordLayoutAnalyzer.detectRepeatedHeadersAndFooters(candidates)
            }

            fun sectionForPage(
                wPt: Float,
                hPt: Float,
                margins: FloatArray? = null
            ): DocxPageSectionSpec {
                return if (options.mode == PdfToWordMode.EXACT_LAYOUT) {
                    DocxPageSectionSpec(
                        widthPt = wPt,
                        heightPt = hPt,
                        marginTopPt = 0f,
                        marginBottomPt = 0f,
                        marginLeftPt = 0f,
                        marginRightPt = 0f
                    )
                } else {
                    DocxPageSectionSpec(
                        widthPt = wPt,
                        heightPt = hPt,
                        marginTopPt = margins?.getOrNull(0) ?: 32f,
                        marginBottomPt = margins?.getOrNull(1) ?: 32f,
                        marginLeftPt = margins?.getOrNull(2) ?: 34f,
                        marginRightPt = margins?.getOrNull(3) ?: 34f
                    )
                }
            }

            val firstSize = getPageSizePt(renderer, pdDoc, pagesToConvert.first() - 1)
            var initialSection = sectionForPage(firstSize.first, firstSize.second)
            var currentSection = initialSection
            var hasSetInitialMargins = false

            val bodyElements = mutableListOf<DocxBodyElement>()
            val failedPages = mutableListOf<Int>()
            var imagesAndDiagramsCount = 0
            var totalTablesDetected = 0
            var ocrPagesUsed = 0

            pagesToConvert.forEachIndexed { stepIdx, pageNumber ->
                coroutineContext.ensureActive()
                val pageIndex = pageNumber - 1
                val displayStep = stepIdx + 1
                val stepTotal = pagesToConvert.size

                try {
                    val (pageWpt, pageHpt) = getPageSizePt(renderer, pdDoc, pageIndex)
                    var targetSection = sectionForPage(pageWpt, pageHpt)

                    val pageElementsStartIdx = bodyElements.size
                    var breakElementPlaceholderIdx = -1
                    var insertedSectionBreak = false
                    if (stepIdx > 0) {
                        val sizeChanged = abs(targetSection.widthPt - currentSection.widthPt) > 24f ||
                            abs(targetSection.heightPt - currentSection.heightPt) > 24f
                        breakElementPlaceholderIdx = bodyElements.size
                        if (sizeChanged) {
                            insertedSectionBreak = true
                            bodyElements.add(DocxBodyElement.SectionBreak(targetSection))
                            currentSection = targetSection
                        } else {
                            bodyElements.add(DocxBodyElement.PageBreak)
                        }
                    }

                    val printableW = if (options.mode == PdfToWordMode.EXACT_LAYOUT) {
                        pageWpt
                    } else {
                        targetSection.printableWidthPt
                    }
                    val printableH = if (options.mode == PdfToWordMode.EXACT_LAYOUT) {
                        pageHpt
                    } else {
                        (targetSection.heightPt - targetSection.marginTopPt - targetSection.marginBottomPt - 18f)
                            .coerceAtLeast(180f)
                    }

                    when (options.mode) {
                        PdfToWordMode.EXACT_LAYOUT -> {
                            onProgress(displayStep, stepTotal, "Rendering page $pageNumber ($displayStep/$stepTotal)...")
                            val activeRenderer = renderer
                            val jpeg = if (activeRenderer != null) {
                                renderPageToJpegBytes(
                                    renderer = activeRenderer,
                                    pageIndex = pageIndex,
                                    quality = options.quality
                                )
                            } else null
                            if (jpeg != null) {
                                val (imgBytes, aspect) = jpeg
                                val targetW = printableW
                                val targetH = (targetW / aspect).coerceAtMost(printableH)
                                val finalW = if ((targetW / aspect) > printableH) printableH * aspect else targetW
                                bodyElements.add(
                                    DocxBodyElement.Image(
                                        mediaBytes = imgBytes,
                                        extension = "jpg",
                                        widthPt = finalW,
                                        heightPt = targetH,
                                        align = DocxAlign.CENTER,
                                        name = "PDF_Page_$pageNumber",
                                        spaceBeforeTwips = 0,
                                        spaceAfterTwips = 0
                                    )
                                )
                                imagesAndDiagramsCount++
                            } else {
                                failedPages.add(pageNumber)
                            }
                        }

                        PdfToWordMode.OCR_EDITABLE -> {
                            onProgress(displayStep, stepTotal, "Running OCR on page $pageNumber ($displayStep/$stepTotal)...")
                            val activeRenderer = renderer
                            val ocrBmp = if (activeRenderer != null) {
                                renderPageToBitmap(
                                    renderer = activeRenderer,
                                    pageIndex = pageIndex,
                                    quality = PdfToWordQuality.HIGH
                                )
                            } else null
                            if (ocrBmp != null) {
                                try {
                                    val (ocrText, mlText) = try {
                                        PdfOcrEngine.recognizeBitmapStructured(ocrBmp, OcrLanguageMode.HINDI_AND_ENGLISH)
                                    } catch (_: Throwable) {
                                        "" to null
                                    }
                                    if (mlText != null && ocrText.isNotBlank()) {
                                        ocrPagesUsed++
                                        val ocrChunks = buildChunksFromMlKitResult(
                                            mlText = mlText,
                                            bitmapW = ocrBmp.width,
                                            bitmapH = ocrBmp.height,
                                            pageWpt = pageWpt,
                                            pageHpt = pageHpt
                                        )
                                        val ocrAnalysis = PdfWordLayoutAnalyzer.analyzePageChunks(
                                            chunks = ocrChunks,
                                            pageWidthPt = pageWpt,
                                            pageHeightPt = pageHpt,
                                            printableWidthPt = printableW,
                                            convertKrutiDevToUnicode = options.convertKrutiDevToUnicode,
                                            detectTables = options.detectTables
                                        )
                                        bodyElements.add(buildOcrBadgeParagraph(pageNumber))
                                        if (ocrAnalysis.elements.isNotEmpty()) {
                                            bodyElements.addAll(ocrAnalysis.elements)
                                            totalTablesDetected += ocrAnalysis.tablesDetected
                                        } else {
                                            bodyElements.addAll(
                                                PdfWordLayoutAnalyzer.paragraphsFromPlainText(
                                                    rawText = ocrText,
                                                    convertKrutiDevToUnicode = options.convertKrutiDevToUnicode
                                                )
                                            )
                                        }
                                    } else if (ocrText.isNotBlank()) {
                                        ocrPagesUsed++
                                        bodyElements.add(buildOcrBadgeParagraph(pageNumber))
                                        bodyElements.addAll(
                                            PdfWordLayoutAnalyzer.paragraphsFromPlainText(
                                                rawText = ocrText,
                                                convertKrutiDevToUnicode = options.convertKrutiDevToUnicode
                                            )
                                        )
                                    } else {
                                        bodyElements.add(
                                            DocxBodyElement.Paragraph(
                                                runs = listOf(
                                                    DocxRunSpec(
                                                        text = "[OCR used — no readable text detected on page $pageNumber]",
                                                        isItalic = true,
                                                        fontSizePt = 9.5f,
                                                        colorRgbHex = "64748B"
                                                    )
                                                )
                                            )
                                        )
                                    }
                                } finally {
                                    if (!ocrBmp.isRecycled) ocrBmp.recycle()
                                }
                            } else {
                                failedPages.add(pageNumber)
                            }
                        }

                        PdfToWordMode.EDITABLE_HYBRID -> {
                            onProgress(displayStep, stepTotal, "Converting page $pageNumber ($displayStep/$stepTotal)...")
                            val pdPage = pdDoc?.takeIf { pageIndex in 0 until it.numberOfPages }?.getPage(pageIndex)

                            // 1. Extract positioned styled text chunks (with real RGB colors, bold/italic, fonts, combining marks)
                            val chunks = if (pdDoc != null && pageIndex in 0 until pdDoc.numberOfPages) {
                                extractStyledChunksFromPage(pdDoc, pageNumber)
                            } else {
                                emptyList()
                            }

                            // 2. Extract real vector graphics (rects, lines, full-res CTM-positioned images, complex drawing regions)
                            val graphics = if (pdPage != null) {
                                extractPageGraphics(
                                    page = pdPage,
                                    pageWpt = pageWpt,
                                    pageHpt = pageHpt,
                                    extractImages = options.includeImagesAndDiagrams,
                                    pageNumber = pageNumber
                                )
                            } else {
                                PageGraphicsData()
                            }

                            // 3. Extract clickable URI hyperlinks
                            val linkRects = if (pdPage != null) {
                                extractLinkRects(pdPage, pageWpt, pageHpt)
                            } else {
                                emptyList()
                            }

                            // 4. Estimate real page margins from content bounds
                            val estimatedMargins = PdfWordLayoutAnalyzer.estimatePageMargins(
                                chunks = chunks,
                                images = graphics.images,
                                pageWidthPt = pageWpt,
                                pageHeightPt = pageHpt
                            )
                            targetSection = sectionForPage(pageWpt, pageHpt, estimatedMargins)
                            if (stepIdx == 0 && !hasSetInitialMargins) {
                                initialSection = targetSection
                                currentSection = targetSection
                                hasSetInitialMargins = true
                            } else if (breakElementPlaceholderIdx >= 0) {
                                val sizeChanged = abs(targetSection.widthPt - currentSection.widthPt) > 24f ||
                                    abs(targetSection.heightPt - currentSection.heightPt) > 24f
                                val marginsChanged = abs(targetSection.marginTopPt - currentSection.marginTopPt) > 14f ||
                                    abs(targetSection.marginBottomPt - currentSection.marginBottomPt) > 14f ||
                                    abs(targetSection.marginLeftPt - currentSection.marginLeftPt) > 14f ||
                                    abs(targetSection.marginRightPt - currentSection.marginRightPt) > 14f
                                if (insertedSectionBreak || sizeChanged || marginsChanged) {
                                    bodyElements[breakElementPlaceholderIdx] = DocxBodyElement.SectionBreak(targetSection)
                                    currentSection = targetSection
                                }
                            }
                            val effPrintableW = targetSection.printableWidthPt

                            // 5. Crop ONLY genuine non-text vector diagrams/charts inline (never full pages!)
                            val allPositionedImages = graphics.images.toMutableList()
                            val activeRenderer = renderer
                            if (options.includeImagesAndDiagrams && activeRenderer != null && graphics.complexVectorRegions.isNotEmpty()) {
                                val croppedRegions = cropVectorDiagramRegions(
                                    renderer = activeRenderer,
                                    pageIndex = pageIndex,
                                    pageWpt = pageWpt,
                                    pageHpt = pageHpt,
                                    regions = graphics.complexVectorRegions,
                                    quality = options.quality,
                                    pageNumber = pageNumber
                                )
                                allPositionedImages.addAll(croppedRegions)
                            }

                            // Check if this looks like a scanned image-only page (no real text, only 1 large background scan image)
                            val looksScannedImageOnly = chunks.sumOf { it.text.trim().length } < 12 &&
                                graphics.images.any { it.widthPt >= pageWpt * 0.6f && it.heightPt >= pageHpt * 0.5f }

                            // 6. Analyze layout: multi-column order, merged gridline/borderless tables, flowing paragraphs, lists, RTL, hyperlinks & inline images
                            val analysis = PdfWordLayoutAnalyzer.analyzePageChunks(
                                chunks = chunks,
                                pageWidthPt = pageWpt,
                                pageHeightPt = pageHpt,
                                printableWidthPt = effPrintableW,
                                convertKrutiDevToUnicode = options.convertKrutiDevToUnicode,
                                detectTables = options.detectTables,
                                graphicRects = graphics.rects,
                                graphicLines = graphics.lines,
                                positionedImages = if (options.includeImagesAndDiagrams && !looksScannedImageOnly) allPositionedImages else emptyList(),
                                linkRects = linkRects,
                                stripHeaderNormalized = headerFooter.headerNormalized,
                                stripFooterNormalized = headerFooter.footerNormalized
                            )

                            var pageHasText = analysis.hasSubstantialText
                            if (analysis.elements.isNotEmpty()) {
                                bodyElements.addAll(analysis.elements)
                                totalTablesDetected += analysis.tablesDetected
                                imagesAndDiagramsCount += analysis.imagesPlaced
                            } else if (!looksScannedImageOnly && options.password.isNullOrBlank()) {
                                // 7. Fallback to Unicode/CMap extractor when PDFBox gets empty text
                                val fallbackText = try {
                                    PdfTextExtractor.extractPageText(
                                        file = sourceFile,
                                        pageIndex = pageIndex,
                                        totalPages = totalDocPages
                                    ).text
                                } catch (_: Throwable) {
                                    ""
                                }
                                if (fallbackText.isNotBlank()) {
                                    pageHasText = fallbackText.trim().length >= 12
                                    bodyElements.addAll(
                                        PdfWordLayoutAnalyzer.paragraphsFromPlainText(
                                            rawText = fallbackText,
                                            convertKrutiDevToUnicode = options.convertKrutiDevToUnicode
                                        )
                                    )
                                }
                            }

                            // 8. Structured on-device ML Kit OCR fallback for scanned / image-only pages (NO full-page screenshots!)
                            if (!pageHasText && options.ocrFallbackForScannedPages && activeRenderer != null) {
                                onProgress(displayStep, stepTotal, "OCR reading scanned page $pageNumber ($displayStep/$stepTotal)...")
                                val bmp = renderPageToBitmap(activeRenderer, pageIndex, PdfToWordQuality.HIGH)
                                if (bmp != null) {
                                    try {
                                        val (ocrText, mlText) = try {
                                            PdfOcrEngine.recognizeBitmapStructured(bmp, OcrLanguageMode.HINDI_AND_ENGLISH)
                                        } catch (_: Throwable) {
                                            "" to null
                                        }
                                        if (ocrText.isNotBlank()) {
                                            ocrPagesUsed++
                                            pageHasText = true
                                            bodyElements.add(buildOcrBadgeParagraph(pageNumber))
                                            if (mlText != null) {
                                                val ocrChunks = buildChunksFromMlKitResult(
                                                    mlText = mlText,
                                                    bitmapW = bmp.width,
                                                    bitmapH = bmp.height,
                                                    pageWpt = pageWpt,
                                                    pageHpt = pageHpt
                                                )
                                                val ocrAnalysis = PdfWordLayoutAnalyzer.analyzePageChunks(
                                                    chunks = ocrChunks,
                                                    pageWidthPt = pageWpt,
                                                    pageHeightPt = pageHpt,
                                                    printableWidthPt = effPrintableW,
                                                    convertKrutiDevToUnicode = options.convertKrutiDevToUnicode,
                                                    detectTables = options.detectTables,
                                                    graphicRects = graphics.rects,
                                                    graphicLines = graphics.lines,
                                                    linkRects = linkRects
                                                )
                                                if (ocrAnalysis.elements.isNotEmpty()) {
                                                    bodyElements.addAll(ocrAnalysis.elements)
                                                    totalTablesDetected += ocrAnalysis.tablesDetected
                                                } else {
                                                    bodyElements.addAll(
                                                        PdfWordLayoutAnalyzer.paragraphsFromPlainText(
                                                            rawText = ocrText,
                                                            convertKrutiDevToUnicode = options.convertKrutiDevToUnicode
                                                        )
                                                    )
                                                }
                                            } else {
                                                bodyElements.addAll(
                                                    PdfWordLayoutAnalyzer.paragraphsFromPlainText(
                                                        rawText = ocrText,
                                                        convertKrutiDevToUnicode = options.convertKrutiDevToUnicode
                                                    )
                                                )
                                            }
                                        }
                                    } finally {
                                        if (!bmp.isRecycled) bmp.recycle()
                                    }
                                }
                            }

                            // 9. If page still has zero editable text, preserve genuine embedded images (NOT page screenshots!)
                            if (!pageHasText && options.includeImagesAndDiagrams && looksScannedImageOnly) {
                                for (img in graphics.images) {
                                    if (img.mediaBytes.isEmpty()) continue
                                    val aspect = if (img.heightPt > 1f) img.widthPt / img.heightPt else img.widthPx.toFloat() / img.heightPx.coerceAtLeast(1)
                                    val maxH = printableH * 0.90f
                                    var drawW = min(effPrintableW, img.widthPt.coerceAtLeast(48f))
                                    var drawH = drawW / aspect.coerceIn(0.15f, 8f)
                                    if (drawH > maxH) {
                                        drawH = maxH
                                        drawW = drawH * aspect.coerceIn(0.15f, 8f)
                                    }
                                    bodyElements.add(
                                        DocxBodyElement.Image(
                                            mediaBytes = img.mediaBytes,
                                            extension = img.extension,
                                            widthPt = drawW,
                                            heightPt = drawH,
                                            align = DocxAlign.CENTER,
                                            name = img.name
                                        )
                                    )
                                    imagesAndDiagramsCount++
                                }
                                if (graphics.images.isEmpty()) {
                                    bodyElements.add(
                                        DocxBodyElement.Paragraph(
                                            runs = listOf(
                                                DocxRunSpec(
                                                    text = "[OCR used — no readable text detected on page $pageNumber]",
                                                    isItalic = true,
                                                    fontSizePt = 9.5f,
                                                    colorRgbHex = "64748B"
                                                )
                                            )
                                        )
                                    )
                                }
                            } else if (!pageHasText && bodyElements.size == pageElementsStartIdx) {
                                bodyElements.add(
                                    DocxBodyElement.Paragraph(
                                        runs = listOf(
                                            DocxRunSpec(
                                                text = "[No extractable text found on page $pageNumber]",
                                                isItalic = true,
                                                fontSizePt = 9.5f,
                                                colorRgbHex = "64748B"
                                            )
                                        )
                                    )
                                )
                            }
                        }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (t: Throwable) {
                    // A bad page must never fail the whole file
                    Log.w(TAG, "Skipping failed page $pageNumber", t)
                    failedPages.add(pageNumber)
                    bodyElements.add(
                        DocxBodyElement.Paragraph(
                            runs = listOf(
                                DocxRunSpec(
                                    text = "[Page $pageNumber could not be converted]",
                                    isItalic = true,
                                    fontSizePt = 9.5f,
                                    colorRgbHex = "DC2626"
                                )
                            )
                        )
                    )
                }
            }

            onProgress(pagesToConvert.size, pagesToConvert.size, "Building Microsoft Word (.docx) file...")

            val rawBase = options.outputFileName.ifBlank { "${sourceFile.nameWithoutExtension}_converted" }
            val baseName = sanitizeFileName(rawBase).replace(Regex("\\.docx$", RegexOption.IGNORE_CASE), "")

            val internalDir = File(context.filesDir, "NarayaniDocuments").apply { mkdirs() }
            val internalFile = uniqueFile(internalDir, baseName, "docx")

            val docSpec = DocxDocumentSpec(
                title = baseName,
                elements = bodyElements,
                section = initialSection,
                includePageFooter = (options.includePageFooter || headerFooter.footerHasPageNumber) && options.mode != PdfToWordMode.EXACT_LAYOUT,
                headerText = headerFooter.headerText,
                footerText = headerFooter.footerText,
                defaultFontName = "Calibri"
            )

            FileOutputStream(internalFile).use { fos ->
                DocxXmlBuilder.writeDocxZip(docSpec, fos)
            }

            val (mediaUri, displayLocation) = exportToPublicDocuments(context, internalFile, internalFile.name)
            val ocrNote = if (ocrPagesUsed > 0) "OCR used on $ocrPagesUsed page${if (ocrPagesUsed == 1) "" else "s"}" else null

            PdfToWordOutcome.Success(
                PdfToWordResult(
                    outputFile = internalFile,
                    mediaStoreUri = mediaUri,
                    displayLocation = displayLocation,
                    pagesConverted = (pagesToConvert.size - failedPages.size).coerceAtLeast(0),
                    imagesAndDiagramsCount = imagesAndDiagramsCount,
                    tablesDetected = totalTablesDetected,
                    ocrPagesUsed = ocrPagesUsed,
                    usedMode = options.mode,
                    failedPages = failedPages,
                    ocrNote = ocrNote
                )
            )
        } catch (e: CancellationException) {
            PdfToWordOutcome.Cancelled
        } catch (e: Throwable) {
            Log.e(TAG, "Conversion failed", e)
            PdfToWordOutcome.Error(e.localizedMessage?.takeIf { it.isNotBlank() } ?: "PDF to Word conversion failed.")
        } finally {
            try { pdDoc?.close() } catch (_: Exception) {}
            try { renderer?.close() } catch (_: Exception) {}
            try { pfd?.close() } catch (_: Exception) {}
            try { tempDecryptedFile?.delete() } catch (_: Exception) {}
        }
    }

    private fun buildOcrBadgeParagraph(pageNumber: Int): DocxBodyElement.Paragraph {
        return DocxBodyElement.Paragraph(
            runs = listOf(
                DocxRunSpec(
                    text = "OCR used (page $pageNumber)",
                    isItalic = true,
                    fontSizePt = 8.5f,
                    colorRgbHex = "64748B"
                )
            ),
            spaceBeforeTwips = 0,
            spaceAfterTwips = 40,
            lineSpacingTwips = 240
        )
    }

    /**
     * Converts ML Kit OCR blocks/lines/elements into PDF-point positioned chunks so scanned pages
     * flow through the exact same layout analyzer (headings, paragraphs, lists, borderless tables).
     */
    private fun buildChunksFromMlKitResult(
        mlText: Text,
        bitmapW: Int,
        bitmapH: Int,
        pageWpt: Float,
        pageHpt: Float
    ): List<PdfExtractedChunk> {
        val sx = pageWpt / bitmapW.coerceAtLeast(1).toFloat()
        val sy = pageHpt / bitmapH.coerceAtLeast(1).toFloat()
        val chunks = mutableListOf<PdfExtractedChunk>()
        for (block in mlText.textBlocks) {
            for (line in block.lines) {
                val elems = line.elements
                if (elems.isNotEmpty()) {
                    for (el in elems) {
                        val txt = el.text.trim()
                        val box = el.boundingBox ?: continue
                        if (txt.isEmpty()) continue
                        val hPt = (box.height() * sy).coerceAtLeast(6f)
                        chunks.add(
                            PdfExtractedChunk(
                                text = txt,
                                x = box.left * sx,
                                y = box.top * sy,
                                width = (box.width() * sx).coerceAtLeast(1f),
                                height = hPt,
                                fontName = "",
                                fontSizePt = (hPt * 0.85f).coerceIn(7f, 48f),
                                colorRgbHex = "1E293B"
                            )
                        )
                    }
                } else {
                    val txt = line.text.trim()
                    val box = line.boundingBox ?: continue
                    if (txt.isEmpty()) continue
                    val hPt = (box.height() * sy).coerceAtLeast(6f)
                    chunks.add(
                        PdfExtractedChunk(
                            text = txt,
                            x = box.left * sx,
                            y = box.top * sy,
                            width = (box.width() * sx).coerceAtLeast(1f),
                            height = hPt,
                            fontName = "",
                            fontSizePt = (hPt * 0.85f).coerceIn(7f, 48f),
                            colorRgbHex = "1E293B"
                        )
                    )
                }
            }
        }
        return chunks
    }

    private fun extractHeaderFooterCandidate(
        doc: PDDocument,
        pageNumber: Int,
        pageHeightPt: Float
    ): PdfWordLayoutAnalyzer.PageBandCandidate {
        val chunks = extractStyledChunksFromPage(doc, pageNumber)
        if (chunks.isEmpty()) return PdfWordLayoutAnalyzer.PageBandCandidate()
        val lines = PdfWordLayoutAnalyzer.groupIntoLines(chunks)
        val topBand = lines.firstOrNull { it.y <= pageHeightPt * 0.12f }?.fullText
        val botBand = lines.lastOrNull { it.bottom >= pageHeightPt * 0.88f }?.fullText
        return PdfWordLayoutAnalyzer.PageBandCandidate(topLineText = topBand, bottomLineText = botBand)
    }

    private fun loadPdDocumentWithPassword(sourceFile: File, password: String?): LoadDocResult {
        val useTempOnly = sourceFile.length() > LARGE_PDF_TEMP_THRESHOLD_BYTES
        val mem = if (useTempOnly) {
            MemoryUsageSetting.setupTempFileOnly()
        } else {
            MemoryUsageSetting.setupMixed(MAX_PDFBOX_SCRATCH_BYTES)
        }
        return try {
            val doc = if (password.isNullOrEmpty()) {
                PDDocument.load(sourceFile, mem)
            } else {
                PDDocument.load(sourceFile, password, mem)
            }
            LoadDocResult.Loaded(doc)
        } catch (_: InvalidPasswordException) {
            LoadDocResult.PasswordError(wrongPassword = !password.isNullOrEmpty())
        } catch (t: OutOfMemoryError) {
            Log.w(TAG, "Mixed memory load OOM, retrying tempFileOnly", t)
            try {
                val doc = if (password.isNullOrEmpty()) {
                    PDDocument.load(sourceFile, MemoryUsageSetting.setupTempFileOnly())
                } else {
                    PDDocument.load(sourceFile, password, MemoryUsageSetting.setupTempFileOnly())
                }
                LoadDocResult.Loaded(doc)
            } catch (_: InvalidPasswordException) {
                LoadDocResult.PasswordError(wrongPassword = !password.isNullOrEmpty())
            } catch (t2: Throwable) {
                LoadDocResult.Failed(t2)
            }
        } catch (t: Throwable) {
            Log.w(TAG, "PDDocument.load failed, retrying tempFileOnly", t)
            try {
                val doc = if (password.isNullOrEmpty()) {
                    PDDocument.load(sourceFile, MemoryUsageSetting.setupTempFileOnly())
                } else {
                    PDDocument.load(sourceFile, password, MemoryUsageSetting.setupTempFileOnly())
                }
                LoadDocResult.Loaded(doc)
            } catch (_: InvalidPasswordException) {
                LoadDocResult.PasswordError(wrongPassword = !password.isNullOrEmpty())
            } catch (t2: Throwable) {
                LoadDocResult.Failed(t2)
            }
        }
    }

    /**
     * Rich PDF text stripper preserving exact RGB text color, accurate bold/italic flags
     * from both font name and PDFontDescriptor, superscript/subscript, and safe Devanagari grouping.
     */
    private fun extractStyledChunksFromPage(doc: PDDocument, pageNumber: Int): List<PdfExtractedChunk> {
        val collected = mutableListOf<PdfExtractedChunk>()
        val colorByPos = IdentityHashMap<TextPosition, String>()

        val stripper = object : PDFTextStripper() {
            override fun processTextPosition(text: TextPosition) {
                val colorHex = try {
                    val rgb = graphicsState?.nonStrokingColor?.toRGB() ?: 0
                    String.format("%06X", rgb and 0xFFFFFF)
                } catch (_: Throwable) {
                    null
                }
                if (colorHex != null) {
                    colorByPos[text] = colorHex
                }
                super.processTextPosition(text)
            }

            override fun writeString(text: String?, textPositions: MutableList<TextPosition>?) {
                if (textPositions.isNullOrEmpty()) return
                val sb = StringBuilder()
                var startX = Float.MAX_VALUE
                var minY = Float.MAX_VALUE
                var maxRight = 0f
                var maxH = 0f
                var fontName = ""
                var curColorHex: String? = null
                var curBold = false
                var curItalic = false
                var sizeSum = 0f
                var sizeCount = 0

                fun flushChunk() {
                    val word = sb.toString().trim()
                    if (word.isNotEmpty() && startX != Float.MAX_VALUE) {
                        val avgSize = if (sizeCount > 0) sizeSum / sizeCount else 11f
                        collected.add(
                            PdfExtractedChunk(
                                text = word,
                                x = startX,
                                y = minY,
                                width = (maxRight - startX).coerceAtLeast(1f),
                                height = maxH.coerceAtLeast(avgSize * 0.9f),
                                fontName = fontName,
                                fontSizePt = avgSize.coerceIn(6f, 64f),
                                isBold = curBold,
                                isItalic = curItalic,
                                colorRgbHex = curColorHex?.takeUnless { it == "FFFFFF" }
                            )
                        )
                    }
                    sb.clear()
                    startX = Float.MAX_VALUE
                    minY = Float.MAX_VALUE
                    maxRight = 0f
                    maxH = 0f
                    fontName = ""
                    curColorHex = null
                    curBold = false
                    curItalic = false
                    sizeSum = 0f
                    sizeCount = 0
                }

                for (pos in textPositions) {
                    val unicode = pos.unicode ?: continue
                    if (unicode.isBlank()) {
                        flushChunk()
                        continue
                    }

                    val fn = pos.font?.name.orEmpty()
                    val desc = runCatching { pos.font?.fontDescriptor }.getOrNull()
                    val isBold = fn.contains("Bold", true) ||
                        fn.contains("Black", true) ||
                        fn.contains("Heavy", true) ||
                        fn.contains("Semibold", true) ||
                        fn.contains("Demi", true) ||
                        fn.contains("-B", false) ||
                        (desc?.isForceBold == true) ||
                        ((desc?.fontWeight ?: 0f) >= 600f)
                    val isItalic = fn.contains("Italic", true) ||
                        fn.contains("Oblique", true) ||
                        (desc?.isItalic == true) ||
                        (abs(desc?.italicAngle ?: 0f) > 2f)
                    val posColor = colorByPos[pos] ?: "1E293B"

                    val px = pos.xDirAdj
                    val ph = pos.heightDir.coerceAtLeast(pos.fontSizeInPt * 0.8f)
                    val py = pos.yDirAdj - ph
                    val pr = pos.xDirAdj + pos.widthDirAdj

                    val isCombining = unicode.all { it in COMBINING_MARKS_AND_JOINERS }
                    val gap = px - maxRight
                    val styleChanged = sb.isNotEmpty() && !isCombining &&
                        (isBold != curBold || isItalic != curItalic || posColor != curColorHex)
                    val wordBreak = sb.isNotEmpty() && !isCombining && gap > pos.fontSizeInPt * 0.42f

                    if (styleChanged || wordBreak) {
                        flushChunk()
                    }
                    if (startX == Float.MAX_VALUE) {
                        startX = px
                        fontName = fn
                        curBold = isBold
                        curItalic = isItalic
                        curColorHex = posColor
                    }
                    minY = min(minY, py)
                    maxRight = max(maxRight, pr)
                    maxH = max(maxH, ph)
                    val pt = pos.fontSizeInPt
                    if (pt in 5f..72f) {
                        sizeSum += pt
                        sizeCount++
                    }
                    sb.append(unicode)
                }
                flushChunk()
            }
        }
        return try {
            stripper.sortByPosition = true
            stripper.startPage = pageNumber
            stripper.endPage = pageNumber
            stripper.getText(doc)
            collected
        } catch (t: Throwable) {
            Log.w(TAG, "Styled text extraction failed on page $pageNumber", t)
            emptyList()
        }
    }

    private data class VectorRegion(
        var left: Float,
        var top: Float,
        var right: Float,
        var bottom: Float,
        var primitiveCount: Int = 1
    ) {
        val width: Float get() = (right - left).coerceAtLeast(0f)
        val height: Float get() = (bottom - top).coerceAtLeast(0f)
    }

    private data class PageGraphicsData(
        val rects: List<PdfGraphicRect> = emptyList(),
        val lines: List<PdfGraphicLine> = emptyList(),
        val images: List<PdfPositionedImage> = emptyList(),
        val complexVectorRegions: List<VectorRegion> = emptyList()
    )

    /**
     * Walks PDF page & nested Form XObjects in true CTM coordinates to extract:
     * - positioned embedded images (x, y, widthPt, heightPt)
     * - filled shading/highlight/header rectangles
     * - stroked horizontal & vertical lines (for gridline tables, borders, underlines)
     * - complex curved/diagonal vector drawing regions (for smart inline cropping)
     */
    private fun extractPageGraphics(
        page: PDPage,
        pageWpt: Float,
        pageHpt: Float,
        extractImages: Boolean,
        pageNumber: Int
    ): PageGraphicsData {
        val cropBox = page.cropBox ?: page.mediaBox ?: PDRectangle(pageWpt, pageHpt)
        val rotation = ((page.rotation % 360) + 360) % 360

        fun toTopLeft(pdfX: Float, pdfY: Float): PointF {
            val rx = pdfX - cropBox.lowerLeftX
            val ry = pdfY - cropBox.lowerLeftY
            return when (rotation) {
                90 -> PointF(ry, cropBox.width - rx)
                180 -> PointF(cropBox.width - rx, cropBox.height - ry)
                270 -> PointF(cropBox.height - ry, rx)
                else -> PointF(rx, cropBox.height - ry)
            }
        }

        val rects = mutableListOf<PdfGraphicRect>()
        val lines = mutableListOf<PdfGraphicLine>()
        val images = mutableListOf<PdfPositionedImage>()
        val rawComplexBoxes = mutableListOf<VectorRegion>()

        val engine = object : PDFGraphicsStreamEngine(page) {
            private var currentPt = PointF(0f, 0f)
            private var subpathStart = PointF(0f, 0f)
            private val pendingRects = mutableListOf<PdfGraphicRect>()
            private val pendingSegments = mutableListOf<Pair<PointF, PointF>>()
            private var pendingCurvedOrDiag = false
            private var pendingMinX = Float.MAX_VALUE
            private var pendingMinY = Float.MAX_VALUE
            private var pendingMaxX = -Float.MAX_VALUE
            private var pendingMaxY = -Float.MAX_VALUE
            private var imageCounter = 0

            private fun resetPath() {
                pendingRects.clear()
                pendingSegments.clear()
                pendingCurvedOrDiag = false
                pendingMinX = Float.MAX_VALUE
                pendingMinY = Float.MAX_VALUE
                pendingMaxX = -Float.MAX_VALUE
                pendingMaxY = -Float.MAX_VALUE
            }

            private fun expandPendingBounds(p: PointF) {
                pendingMinX = min(pendingMinX, p.x)
                pendingMinY = min(pendingMinY, p.y)
                pendingMaxX = max(pendingMaxX, p.x)
                pendingMaxY = max(pendingMaxY, p.y)
            }

            private fun colorToHex(color: com.tom_roush.pdfbox.pdmodel.graphics.color.PDColor?): String {
                return try {
                    val rgb = color?.toRGB() ?: return "000000"
                    String.format("%06X", rgb and 0xFFFFFF)
                } catch (_: Throwable) {
                    "64748B"
                }
            }

            private fun recordComplexIfNeeded() {
                if (pendingCurvedOrDiag && pendingMinX != Float.MAX_VALUE) {
                    val w = pendingMaxX - pendingMinX
                    val h = pendingMaxY - pendingMinY
                    if (w >= 4f && h >= 4f && !(w >= pageWpt * 0.94f && h >= pageHpt * 0.92f)) {
                        rawComplexBoxes.add(VectorRegion(pendingMinX, pendingMinY, pendingMaxX, pendingMaxY))
                    }
                }
            }

            override fun appendRectangle(p0: PointF, p1: PointF, p2: PointF, p3: PointF) {
                val tp0 = toTopLeft(p0.x, p0.y)
                val tp1 = toTopLeft(p1.x, p1.y)
                val tp2 = toTopLeft(p2.x, p2.y)
                val tp3 = toTopLeft(p3.x, p3.y)
                val minX = min(min(tp0.x, tp1.x), min(tp2.x, tp3.x))
                val maxX = max(max(tp0.x, tp1.x), max(tp2.x, tp3.x))
                val minY = min(min(tp0.y, tp1.y), min(tp2.y, tp3.y))
                val maxY = max(max(tp0.y, tp1.y), max(tp2.y, tp3.y))
                if (rects.size < 600) {
                    pendingRects.add(PdfGraphicRect(minX, minY, maxX - minX, maxY - minY, ""))
                }
                expandPendingBounds(PointF(minX, minY))
                expandPendingBounds(PointF(maxX, maxY))
                currentPt = tp0
                subpathStart = tp0
            }

            override fun moveTo(x: Float, y: Float) {
                val tp = toTopLeft(x, y)
                currentPt = tp
                subpathStart = tp
                expandPendingBounds(tp)
            }

            override fun lineTo(x: Float, y: Float) {
                val tp = toTopLeft(x, y)
                if (pendingSegments.size < 500) {
                    pendingSegments.add(currentPt to tp)
                }
                if (abs(tp.x - currentPt.x) > 2.0f && abs(tp.y - currentPt.y) > 2.0f) {
                    pendingCurvedOrDiag = true
                }
                expandPendingBounds(tp)
                currentPt = tp
            }

            override fun curveTo(x1: Float, y1: Float, x2: Float, y2: Float, x3: Float, y3: Float) {
                pendingCurvedOrDiag = true
                val t1 = toTopLeft(x1, y1)
                val t2 = toTopLeft(x2, y2)
                val t3 = toTopLeft(x3, y3)
                expandPendingBounds(t1)
                expandPendingBounds(t2)
                expandPendingBounds(t3)
                currentPt = t3
            }

            override fun getCurrentPoint(): PointF = currentPt

            override fun closePath() {
                if (abs(currentPt.x - subpathStart.x) > 0.5f || abs(currentPt.y - subpathStart.y) > 0.5f) {
                    if (pendingSegments.size < 500) {
                        pendingSegments.add(currentPt to subpathStart)
                    }
                    if (abs(currentPt.x - subpathStart.x) > 2.0f && abs(currentPt.y - subpathStart.y) > 2.0f) {
                        pendingCurvedOrDiag = true
                    }
                }
                currentPt = subpathStart
            }

            override fun clip(windingRule: Path.FillType?) {
                // Clipping path doesn't draw visibly by itself
            }

            override fun endPath() {
                resetPath()
            }

            override fun strokePath() {
                val strokeHex = colorToHex(graphicsState?.strokingColor)
                val lw = (graphicsState?.lineWidth ?: 0.75f).coerceIn(0.4f, 4f)
                if (lines.size < 800) {
                    for (r in pendingRects) {
                        if (r.width >= 6f && r.height >= 6f && !(r.width >= pageWpt * 0.94f && r.height >= pageHpt * 0.92f)) {
                            lines.add(PdfGraphicLine(r.x, r.y, r.right, r.y, strokeHex, lw))
                            lines.add(PdfGraphicLine(r.x, r.bottom, r.right, r.bottom, strokeHex, lw))
                            lines.add(PdfGraphicLine(r.x, r.y, r.x, r.bottom, strokeHex, lw))
                            lines.add(PdfGraphicLine(r.right, r.y, r.right, r.bottom, strokeHex, lw))
                        } else if (r.width >= 8f && r.height < 6f) {
                            lines.add(PdfGraphicLine(r.x, r.y + r.height / 2f, r.right, r.y + r.height / 2f, strokeHex, lw))
                        } else if (r.height >= 8f && r.width < 6f) {
                            lines.add(PdfGraphicLine(r.x + r.width / 2f, r.y, r.x + r.width / 2f, r.bottom, strokeHex, lw))
                        }
                    }
                    for ((a, b) in pendingSegments) {
                        if (abs(a.y - b.y) <= 1.6f && abs(a.x - b.x) >= 6f) {
                            lines.add(PdfGraphicLine(a.x, a.y, b.x, b.y, strokeHex, lw))
                        } else if (abs(a.x - b.x) <= 1.6f && abs(a.y - b.y) >= 6f) {
                            lines.add(PdfGraphicLine(a.x, a.y, b.x, b.y, strokeHex, lw))
                        }
                    }
                }
                recordComplexIfNeeded()
                resetPath()
            }

            override fun fillPath(windingRule: Path.FillType?) {
                val fillHex = colorToHex(graphicsState?.nonStrokingColor)
                if (rects.size < 600) {
                    for (r in pendingRects) {
                        if (r.width >= 4f || r.height >= 4f) {
                            rects.add(r.copy(fillRgbHex = fillHex))
                        }
                    }
                }
                recordComplexIfNeeded()
                resetPath()
            }

            override fun fillAndStrokePath(windingRule: Path.FillType?) {
                val fillHex = colorToHex(graphicsState?.nonStrokingColor)
                val strokeHex = colorToHex(graphicsState?.strokingColor)
                val lw = (graphicsState?.lineWidth ?: 0.75f).coerceIn(0.4f, 4f)
                if (rects.size < 600) {
                    for (r in pendingRects) {
                        rects.add(r.copy(fillRgbHex = fillHex))
                        if (r.width >= 6f && r.height >= 6f && !(r.width >= pageWpt * 0.94f && r.height >= pageHpt * 0.92f)) {
                            lines.add(PdfGraphicLine(r.x, r.y, r.right, r.y, strokeHex, lw))
                            lines.add(PdfGraphicLine(r.x, r.bottom, r.right, r.bottom, strokeHex, lw))
                            lines.add(PdfGraphicLine(r.x, r.y, r.x, r.bottom, strokeHex, lw))
                            lines.add(PdfGraphicLine(r.right, r.y, r.right, r.bottom, strokeHex, lw))
                        }
                    }
                }
                recordComplexIfNeeded()
                resetPath()
            }

            override fun shadingFill(shadingName: COSName?) {
                // Ignored (handled via vector regions if needed)
            }

            override fun drawImage(pdImage: PDImage?) {
                if (!extractImages || pdImage == null || images.size >= MAX_IMAGES_PER_PAGE) return
                try {
                    val p0 = toTopLeft(transformedPoint(0f, 0f).x, transformedPoint(0f, 0f).y)
                    val p1 = toTopLeft(transformedPoint(1f, 0f).x, transformedPoint(1f, 0f).y)
                    val p2 = toTopLeft(transformedPoint(0f, 1f).x, transformedPoint(0f, 1f).y)
                    val p3 = toTopLeft(transformedPoint(1f, 1f).x, transformedPoint(1f, 1f).y)

                    val minX = min(min(p0.x, p1.x), min(p2.x, p3.x))
                    val maxX = max(max(p0.x, p1.x), max(p2.x, p3.x))
                    val minY = min(min(p0.y, p1.y), min(p2.y, p3.y))
                    val maxY = max(max(p0.y, p1.y), max(p2.y, p3.y))
                    val wPt = (maxX - minX).coerceAtLeast(0f)
                    val hPt = (maxY - minY).coerceAtLeast(0f)

                    if (wPt < MIN_EMBEDDED_IMAGE_PT || hPt < MIN_EMBEDDED_IMAGE_PT) return
                    // Skip giant invisible/solid background masks or tiny decorative specks
                    if (pdImage.isStencil && wPt * hPt < 900f) return

                    // Deduplicate duplicate image draws at the exact same spot
                    val alreadyExists = images.any { existing ->
                        abs(existing.x - minX) < 3f && abs(existing.y - minY) < 3f &&
                            abs(existing.widthPt - wPt) < 4f && abs(existing.heightPt - hPt) < 4f
                    }
                    if (alreadyExists) return

                    // Extract raw full-resolution JPEG bytes directly when available (zero re-compression loss)
                    val isPlainJpeg = pdImage.suffix.equals("jpg", ignoreCase = true) &&
                        pdImage.bitsPerComponent == 8 &&
                        pdImage.decode == null &&
                        (pdImage as? PDImageXObject)?.softMask == null &&
                        runCatching {
                            val cs = pdImage.colorSpace?.name
                            cs == "DeviceRGB" || cs == "DeviceGray"
                        }.getOrDefault(false)

                    if (isPlainJpeg) {
                        val rawBytes = runCatching {
                            pdImage.createInputStream(listOf(COSName.DCT_DECODE.name)).use { it.readBytes() }
                        }.getOrNull()
                        if (rawBytes != null && rawBytes.size > 64 && pdImage.width >= 20 && pdImage.height >= 20) {
                            imageCounter++
                            images.add(
                                PdfPositionedImage(
                                    mediaBytes = rawBytes,
                                    extension = "jpg",
                                    widthPx = pdImage.width,
                                    heightPx = pdImage.height,
                                    x = minX.coerceIn(0f, pageWpt),
                                    y = minY.coerceIn(0f, pageHpt),
                                    widthPt = wPt.coerceAtMost(pageWpt),
                                    heightPt = hPt.coerceAtMost(pageHpt),
                                    name = "Page_${pageNumber}_Img_$imageCounter"
                                )
                            )
                            return
                        }
                    }

                    val bmp = pdImage.image ?: return
                    try {
                        if (bmp.width < 20 || bmp.height < 20) return
                        val usePng = bmp.hasAlpha() && bmp.width * bmp.height <= 4_000_000
                        val capped = capBitmap(bmp, MAX_EMBEDDED_IMAGE_PX, flattenWhite = !usePng)
                        val bytes = if (usePng) {
                            compressBitmapToPng(capped)
                        } else {
                            compressBitmapToJpeg(capped, 92)
                        }
                        if (bytes != null && bytes.isNotEmpty()) {
                            imageCounter++
                            images.add(
                                PdfPositionedImage(
                                    mediaBytes = bytes,
                                    extension = if (usePng) "png" else "jpg",
                                    widthPx = capped.width,
                                    heightPx = capped.height,
                                    x = minX.coerceIn(0f, pageWpt),
                                    y = minY.coerceIn(0f, pageHpt),
                                    widthPt = wPt.coerceAtMost(pageWpt),
                                    heightPt = hPt.coerceAtMost(pageHpt),
                                    name = "Page_${pageNumber}_Img_$imageCounter"
                                )
                            )
                        }
                        if (capped !== bmp && !capped.isRecycled) capped.recycle()
                    } finally {
                        if (!bmp.isRecycled) bmp.recycle()
                    }
                } catch (t: Throwable) {
                    Log.w(TAG, "Skipping unreadable image on page $pageNumber", t)
                }
            }
        }

        try {
            engine.processPage(page)
        } catch (t: Throwable) {
            Log.w(TAG, "Graphics stream pass stopped early on page $pageNumber", t)
        }

        // Cluster curved/diagonal vector primitives into meaningful diagram regions (charts/logos/signatures)
        val clustered = clusterVectorRegions(rawComplexBoxes, images, pageWpt, pageHpt)
        return PageGraphicsData(
            rects = rects,
            lines = lines,
            images = images,
            complexVectorRegions = clustered
        )
    }

    private fun clusterVectorRegions(
        rawBoxes: List<VectorRegion>,
        extractedImages: List<PdfPositionedImage>,
        pageWpt: Float,
        pageHpt: Float
    ): List<VectorRegion> {
        if (rawBoxes.size < 4) return emptyList()
        val regions = rawBoxes.map { it.copy() }.toMutableList()
        val mergePad = 14f
        var merged = true
        while (merged) {
            merged = false
            outer@ for (i in regions.indices) {
                for (j in i + 1 until regions.size) {
                    val a = regions[i]
                    val b = regions[j]
                    val overlaps = !(a.right + mergePad < b.left || b.right + mergePad < a.left ||
                        a.bottom + mergePad < b.top || b.bottom + mergePad < a.top)
                    if (overlaps) {
                        a.left = min(a.left, b.left)
                        a.top = min(a.top, b.top)
                        a.right = max(a.right, b.right)
                        a.bottom = max(a.bottom, b.bottom)
                        a.primitiveCount += b.primitiveCount
                        regions.removeAt(j)
                        merged = true
                        break@outer
                    }
                }
            }
        }

        return regions
            .filter { r ->
                r.primitiveCount >= 4 &&
                    r.width >= 48f && r.height >= 36f &&
                    !(r.width >= pageWpt * 0.90f && r.height >= pageHpt * 0.85f) &&
                    extractedImages.none { img ->
                        r.left >= img.x - 8f && r.right <= img.right + 8f &&
                            r.top >= img.y - 8f && r.bottom <= img.bottom + 8f
                    }
            }
            .sortedBy { it.top }
            .take(MAX_VECTOR_REGIONS_PER_PAGE)
    }

    private fun cropVectorDiagramRegions(
        renderer: PdfRenderer,
        pageIndex: Int,
        pageWpt: Float,
        pageHpt: Float,
        regions: List<VectorRegion>,
        quality: PdfToWordQuality,
        pageNumber: Int
    ): List<PdfPositionedImage> {
        if (regions.isEmpty()) return emptyList()
        val fullBmp = renderPageToBitmap(renderer, pageIndex, quality) ?: return emptyList()
        val out = mutableListOf<PdfPositionedImage>()
        try {
            val scaleX = fullBmp.width.toFloat() / pageWpt.coerceAtLeast(1f)
            val scaleY = fullBmp.height.toFloat() / pageHpt.coerceAtLeast(1f)
            val padPt = 6f
            regions.forEachIndexed { idx, r ->
                val x0 = ((r.left - padPt) * scaleX).toInt().coerceIn(0, fullBmp.width - 2)
                val y0 = ((r.top - padPt) * scaleY).toInt().coerceIn(0, fullBmp.height - 2)
                val x1 = ((r.right + padPt) * scaleX).toInt().coerceIn(x0 + 2, fullBmp.width)
                val y1 = ((r.bottom + padPt) * scaleY).toInt().coerceIn(y0 + 2, fullBmp.height)
                val cw = x1 - x0
                val ch = y1 - y0
                if (cw >= 32 && ch >= 24) {
                    val crop = Bitmap.createBitmap(fullBmp, x0, y0, cw, ch)
                    try {
                        val bytes = compressBitmapToJpeg(crop, quality.jpegQuality)
                        if (bytes != null) {
                            out.add(
                                PdfPositionedImage(
                                    mediaBytes = bytes,
                                    extension = "jpg",
                                    widthPx = cw,
                                    heightPx = ch,
                                    x = (r.left - padPt).coerceAtLeast(0f),
                                    y = (r.top - padPt).coerceAtLeast(0f),
                                    widthPt = (r.width + padPt * 2f).coerceAtMost(pageWpt),
                                    heightPt = (r.height + padPt * 2f).coerceAtMost(pageHpt),
                                    name = "Page_${pageNumber}_Diagram_${idx + 1}"
                                )
                            )
                        }
                    } finally {
                        if (!crop.isRecycled) crop.recycle()
                    }
                }
            }
        } finally {
            if (!fullBmp.isRecycled) fullBmp.recycle()
        }
        return out
    }

    private fun extractLinkRects(page: PDPage, pageWpt: Float, pageHpt: Float): List<PdfLinkRect> {
        return try {
            val cropBox = page.cropBox ?: page.mediaBox ?: PDRectangle(pageWpt, pageHpt)
            val rot = ((page.rotation % 360) + 360) % 360
            val out = mutableListOf<PdfLinkRect>()
            for (annot in page.annotations.orEmpty()) {
                if (annot !is PDAnnotationLink) continue
                val uri = (annot.action as? PDActionURI)?.uri?.trim().orEmpty()
                if (uri.isEmpty()) continue
                val rect = annot.rectangle ?: continue
                val x = rect.lowerLeftX - cropBox.lowerLeftX
                val y = rect.lowerLeftY - cropBox.lowerLeftY
                val topLeft = when (rot) {
                    90 -> PdfLinkRect(y, cropBox.width - x - rect.width, rect.height, rect.width, uri)
                    180 -> PdfLinkRect(cropBox.width - x - rect.width, y, rect.width, rect.height, uri)
                    270 -> PdfLinkRect(cropBox.height - y - rect.height, x, rect.height, rect.width, uri)
                    else -> PdfLinkRect(x, cropBox.height - y - rect.height, rect.width, rect.height, uri)
                }
                out.add(topLeft)
            }
            out
        } catch (_: Throwable) {
            emptyList()
        }
    }

    private fun getPageSizePt(renderer: PdfRenderer?, pdDoc: PDDocument?, pageIndex: Int): Pair<Float, Float> {
        if (pdDoc != null && pageIndex in 0 until pdDoc.numberOfPages) {
            try {
                val p = pdDoc.getPage(pageIndex)
                val box = p.cropBox ?: p.mediaBox
                if (box != null && box.width > 50f && box.height > 50f) {
                    val rot = ((p.rotation % 360) + 360) % 360
                    return if (rot == 90 || rot == 270) {
                        box.height to box.width
                    } else {
                        box.width to box.height
                    }
                }
            } catch (_: Throwable) {}
        }
        return try {
            val rp = renderer?.openPage(pageIndex) ?: return 595.28f to 841.89f
            val w = rp.width.toFloat().coerceAtLeast(200f)
            val h = rp.height.toFloat().coerceAtLeast(200f)
            rp.close()
            w to h
        } catch (_: Throwable) {
            595.28f to 841.89f
        }
    }

    private fun renderPageToBitmap(
        renderer: PdfRenderer,
        pageIndex: Int,
        quality: PdfToWordQuality
    ): Bitmap? {
        return try {
            val page = renderer.openPage(pageIndex)
            try {
                val rawW = (page.width * quality.scaleFactor).toInt().coerceAtLeast(100)
                val rawH = (page.height * quality.scaleFactor).toInt().coerceAtLeast(100)
                val downScale = min(1f, quality.maxDimPx.toFloat() / max(rawW, rawH).coerceAtLeast(1))
                val targetW = (rawW * downScale).toInt().coerceAtLeast(64)
                val targetH = (rawH * downScale).toInt().coerceAtLeast(64)
                val bmp = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
                bmp.eraseColor(Color.WHITE)
                if (Build.VERSION.SDK_INT >= 35) {
                    val params = android.graphics.pdf.RenderParams.Builder(
                        android.graphics.pdf.RenderParams.RENDER_MODE_FOR_DISPLAY
                    )
                        .setRenderFlags(
                            android.graphics.pdf.RenderParams.FLAG_RENDER_HIGHLIGHT_ANNOTATIONS or
                                android.graphics.pdf.RenderParams.FLAG_RENDER_TEXT_ANNOTATIONS
                        )
                        .build()
                    page.render(bmp, null, null, params)
                } else {
                    page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                }
                bmp
            } finally {
                page.close()
            }
        } catch (_: Throwable) {
            null
        }
    }

    private fun renderPageToJpegBytes(
        renderer: PdfRenderer,
        pageIndex: Int,
        quality: PdfToWordQuality
    ): Pair<ByteArray, Float>? {
        val bmp = renderPageToBitmap(renderer, pageIndex, quality) ?: return null
        return try {
            val aspect = bmp.width.toFloat() / bmp.height.coerceAtLeast(1)
            val bytes = compressBitmapToJpeg(bmp, quality.jpegQuality) ?: return null
            bytes to aspect
        } finally {
            if (!bmp.isRecycled) bmp.recycle()
        }
    }

    private fun capBitmap(src: Bitmap, maxDim: Int, flattenWhite: Boolean): Bitmap {
        val maxSide = max(src.width, src.height).coerceAtLeast(1)
        val scale = min(1f, maxDim.toFloat() / maxSide)
        val w = (src.width * scale).toInt().coerceAtLeast(1)
        val h = (src.height * scale).toInt().coerceAtLeast(1)
        if (scale >= 0.999f && !flattenWhite) return src
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        if (flattenWhite) canvas.drawColor(Color.WHITE)
        val srcRect = Rect(0, 0, src.width, src.height)
        val dstRect = Rect(0, 0, w, h)
        canvas.drawBitmap(src, srcRect, dstRect, null)
        return out
    }

    private fun compressBitmapToJpeg(bmp: Bitmap, quality: Int): ByteArray? {
        return try {
            ByteArrayOutputStream().use { baos ->
                if (bmp.compress(Bitmap.CompressFormat.JPEG, quality.coerceIn(50, 98), baos)) {
                    baos.toByteArray()
                } else null
            }
        } catch (_: Throwable) {
            null
        }
    }

    private fun compressBitmapToPng(bmp: Bitmap): ByteArray? {
        return try {
            ByteArrayOutputStream().use { baos ->
                if (bmp.compress(Bitmap.CompressFormat.PNG, 100, baos)) {
                    baos.toByteArray()
                } else null
            }
        } catch (_: Throwable) {
            null
        }
    }

    private fun exportToPublicDocuments(
        context: Context,
        internalFile: File,
        fileName: String
    ): Pair<Uri?, String> {
        val relativePath = "${Environment.DIRECTORY_DOCUMENTS}/NarayaniPDF"
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            try {
                val resolver = context.contentResolver
                val values = ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
                    put(
                        MediaStore.MediaColumns.MIME_TYPE,
                        "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
                    )
                    put(MediaStore.MediaColumns.RELATIVE_PATH, relativePath)
                    put(MediaStore.MediaColumns.IS_PENDING, 1)
                }
                val uri = resolver.insert(MediaStore.Files.getContentUri("external"), values)
                if (uri != null) {
                    resolver.openOutputStream(uri)?.use { out ->
                        internalFile.inputStream().use { inp -> inp.copyTo(out) }
                    }
                    values.clear()
                    values.put(MediaStore.MediaColumns.IS_PENDING, 0)
                    resolver.update(uri, values, null, null)
                    uri to relativePath
                } else {
                    null to "Documents/NarayaniPDF"
                }
            } catch (t: Throwable) {
                Log.w(TAG, "Public MediaStore export warning", t)
                null to "App Documents"
            }
        } else {
            null to "App Documents"
        }
    }

    private fun sanitizeFileName(raw: String): String {
        val cleaned = raw.trim()
            .replace(Regex("[\\\\/:*?\"<>|]+"), "_")
            .replace(Regex("\\s+"), " ")
            .trim('.', ' ')
        return cleaned.ifBlank { "Converted_Document" }.take(80)
    }

    private fun uniqueFile(dir: File, baseName: String, ext: String): File {
        var candidate = File(dir, "$baseName.$ext")
        var idx = 1
        while (candidate.exists()) {
            candidate = File(dir, "${baseName}_$idx.$ext")
            idx++
        }
        return candidate
    }
}
