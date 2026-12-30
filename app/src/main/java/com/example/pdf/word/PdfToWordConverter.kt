package com.example.pdf.word

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import com.example.pdf.ocr.OcrLanguageMode
import com.example.pdf.ocr.PdfOcrEngine
import com.example.pdf.text.PdfTextExtractor
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDResources
import com.tom_roush.pdfbox.pdmodel.graphics.form.PDFormXObject
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject
import com.tom_roush.pdfbox.text.PDFTextStripper
import com.tom_roush.pdfbox.text.TextPosition
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import kotlin.coroutines.coroutineContext
import kotlin.math.max
import kotlin.math.min

enum class PdfToWordMode(val title: String, val subtitle: String) {
    EDITABLE_HYBRID(
        title = "Editable + Visuals (Recommended)",
        subtitle = "Real editable text, headings, tables, images, diagrams & OCR fallback"
    ),
    EXACT_LAYOUT(
        title = "Exact Visual Layout",
        subtitle = "100% as-is PDF appearance including complex charts, stamps & fonts"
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
    val usedMode: PdfToWordMode
)

/**
 * Complete A-to-Z PDF -> Microsoft Word (.docx) conversion engine.
 * Preserves text styling, Devanagari/Mangal & Kruti Dev Hindi, tables, embedded images,
 * vector annotations/diagrams, page dimensions, page breaks, and scanned OCR text.
 */
object PdfToWordConverter {

    private const val MAX_PDFBOX_SCRATCH_BYTES = 8L * 1024L * 1024L
    private const val MAX_EMBEDDED_IMAGE_PX = 1280
    private const val MIN_EMBEDDED_IMAGE_PX = 28

    fun getPdfPageCount(sourceFile: File): Int {
        return try {
            ParcelFileDescriptor.open(sourceFile, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                PdfRenderer(pfd).use { it.pageCount.coerceAtLeast(1) }
            }
        } catch (_: Exception) {
            1
        }
    }

    suspend fun convert(
        context: Context,
        sourceFile: File,
        options: PdfToWordOptions,
        onProgress: (currentPage: Int, totalPages: Int, message: String) -> Unit = { _, _, _ -> }
    ): PdfToWordResult? = withContext(Dispatchers.IO) {
        if (!sourceFile.exists() || sourceFile.length() == 0L) return@withContext null

        try {
            PDFBoxResourceLoader.init(context.applicationContext)
        } catch (_: Throwable) {}

        var pfd: ParcelFileDescriptor? = null
        var renderer: PdfRenderer? = null
        var pdDoc: PDDocument? = null

        try {
            pfd = ParcelFileDescriptor.open(sourceFile, ParcelFileDescriptor.MODE_READ_ONLY)
            renderer = PdfRenderer(pfd)
            val totalDocPages = renderer.pageCount.coerceAtLeast(1)

            val pagesToConvert = (options.selectedPages
                ?.filter { it in 1..totalDocPages }
                ?.distinct()
                ?.sorted()
                ?.takeIf { it.isNotEmpty() }
                ?: (1..totalDocPages).toList())

            pdDoc = try {
                PDDocument.load(sourceFile, MemoryUsageSetting.setupMixed(MAX_PDFBOX_SCRATCH_BYTES))
            } catch (_: Throwable) {
                null
            }

            // Use first page size for Word section setup
            val firstPageSize = getPageSizePt(renderer, pdDoc, pagesToConvert.first() - 1)
            val section = if (options.mode == PdfToWordMode.EXACT_LAYOUT) {
                DocxPageSectionSpec(
                    widthPt = firstPageSize.first,
                    heightPt = firstPageSize.second,
                    marginTopPt = 0f,
                    marginBottomPt = 0f,
                    marginLeftPt = 0f,
                    marginRightPt = 0f
                )
            } else {
                DocxPageSectionSpec(
                    widthPt = firstPageSize.first,
                    heightPt = firstPageSize.second,
                    marginTopPt = 32f,
                    marginBottomPt = 32f,
                    marginLeftPt = 34f,
                    marginRightPt = 34f
                )
            }

            val bodyElements = mutableListOf<DocxBodyElement>()
            var imagesAndDiagramsCount = 0
            var totalTablesDetected = 0
            var ocrPagesUsed = 0

            pagesToConvert.forEachIndexed { stepIdx, pageNumber ->
                coroutineContext.ensureActive()
                val pageIndex = pageNumber - 1
                val displayStep = stepIdx + 1
                val stepTotal = pagesToConvert.size

                if (stepIdx > 0) {
                    bodyElements.add(DocxBodyElement.PageBreak)
                }

                val (pageWpt, pageHpt) = getPageSizePt(renderer, pdDoc, pageIndex)
                val printableW = if (options.mode == PdfToWordMode.EXACT_LAYOUT) {
                    pageWpt
                } else {
                    section.printableWidthPt
                }
                val printableH = if (options.mode == PdfToWordMode.EXACT_LAYOUT) {
                    pageHpt
                } else {
                    (section.heightPt - section.marginTopPt - section.marginBottomPt - 18f).coerceAtLeast(180f)
                }

                when (options.mode) {
                    PdfToWordMode.EXACT_LAYOUT -> {
                        onProgress(displayStep, stepTotal, "Rendering page $pageNumber ($displayStep/$stepTotal)...")
                        val jpeg = renderPageToJpegBytes(
                            renderer = renderer,
                            pageIndex = pageIndex,
                            quality = options.quality
                        )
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
                                    name = "PDF_Page_$pageNumber"
                                )
                            )
                            imagesAndDiagramsCount++
                        }
                    }

                    PdfToWordMode.OCR_EDITABLE -> {
                        onProgress(displayStep, stepTotal, "Running OCR on page $pageNumber ($displayStep/$stepTotal)...")
                        val ocrBmp = renderPageToBitmap(
                            renderer = renderer,
                            pageIndex = pageIndex,
                            quality = PdfToWordQuality.HIGH
                        )
                        if (ocrBmp != null) {
                            try {
                                val ocrText = try {
                                    PdfOcrEngine.recognizeBitmap(ocrBmp, OcrLanguageMode.HINDI_AND_ENGLISH)
                                } catch (_: Throwable) {
                                    ""
                                }
                                if (ocrText.isNotBlank()) {
                                    ocrPagesUsed++
                                    bodyElements.addAll(
                                        PdfWordLayoutAnalyzer.paragraphsFromPlainText(
                                            rawText = ocrText,
                                            convertKrutiDevToUnicode = options.convertKrutiDevToUnicode
                                        )
                                    )
                                }
                                if (options.includeImagesAndDiagrams) {
                                    val jpgBytes = compressBitmapToJpeg(ocrBmp, options.quality.jpegQuality)
                                    if (jpgBytes != null) {
                                        val aspect = ocrBmp.width.toFloat() / ocrBmp.height.coerceAtLeast(1)
                                        val maxH = if (ocrText.isNotBlank()) printableH * 0.42f else printableH * 0.92f
                                        var drawW = printableW * (if (ocrText.isNotBlank()) 0.85f else 1f)
                                        var drawH = drawW / aspect
                                        if (drawH > maxH) {
                                            drawH = maxH
                                            drawW = drawH * aspect
                                        }
                                        if (ocrText.isNotBlank()) {
                                            bodyElements.add(
                                                DocxBodyElement.Paragraph(
                                                    runs = listOf(
                                                        DocxRunSpec(
                                                            text = "Original Scanned Page $pageNumber Reference",
                                                            isItalic = true,
                                                            fontSizePt = 8.5f,
                                                            colorRgbHex = "64748B"
                                                        )
                                                    ),
                                                    align = DocxAlign.CENTER,
                                                    spaceBeforeTwips = 120,
                                                    spaceAfterTwips = 30
                                                )
                                            )
                                        }
                                        bodyElements.add(
                                            DocxBodyElement.Image(
                                                mediaBytes = jpgBytes,
                                                extension = "jpg",
                                                widthPt = drawW,
                                                heightPt = drawH,
                                                align = DocxAlign.CENTER,
                                                name = "Scanned_Page_$pageNumber"
                                            )
                                        )
                                        imagesAndDiagramsCount++
                                    }
                                }
                            } finally {
                                if (!ocrBmp.isRecycled) ocrBmp.recycle()
                            }
                        }
                    }

                    PdfToWordMode.EDITABLE_HYBRID -> {
                        onProgress(displayStep, stepTotal, "Converting page $pageNumber ($displayStep/$stepTotal)...")
                        val pdPage = pdDoc?.takeIf { pageIndex in 0 until it.numberOfPages }?.getPage(pageIndex)

                        // 1. Extract positioned styled text chunks from PDFBox
                        val chunks = if (pdDoc != null && pageIndex in 0 until pdDoc.numberOfPages) {
                            extractStyledChunksFromPage(pdDoc, pageNumber)
                        } else {
                            emptyList()
                        }

                        val analysis = PdfWordLayoutAnalyzer.analyzePageChunks(
                            chunks = chunks,
                            pageWidthPt = pageWpt,
                            convertKrutiDevToUnicode = options.convertKrutiDevToUnicode,
                            detectTables = options.detectTables
                        )

                        var pageHasText = analysis.hasSubstantialText
                        if (analysis.elements.isNotEmpty()) {
                            bodyElements.addAll(analysis.elements)
                            totalTablesDetected += analysis.tablesDetected
                        } else {
                            // 2. Fallback to narayani's Unicode/CMap extractor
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

                        // 3. OCR fallback for scanned / image-only pages
                        if (!pageHasText && options.ocrFallbackForScannedPages) {
                            onProgress(displayStep, stepTotal, "OCR reading scanned page $pageNumber ($displayStep/$stepTotal)...")
                            val bmp = renderPageToBitmap(renderer, pageIndex, PdfToWordQuality.HIGH)
                            if (bmp != null) {
                                try {
                                    val ocrText = try {
                                        PdfOcrEngine.recognizeBitmap(bmp, OcrLanguageMode.HINDI_AND_ENGLISH)
                                    } catch (_: Throwable) {
                                        ""
                                    }
                                    if (ocrText.isNotBlank()) {
                                        ocrPagesUsed++
                                        pageHasText = true
                                        bodyElements.addAll(
                                            PdfWordLayoutAnalyzer.paragraphsFromPlainText(
                                                rawText = ocrText,
                                                convertKrutiDevToUnicode = options.convertKrutiDevToUnicode
                                            )
                                        )
                                    }
                                } finally {
                                    if (!bmp.isRecycled) bmp.recycle()
                                }
                            }
                        }

                        // 4. Extract embedded images & preserve vector diagrams/annotations
                        if (options.includeImagesAndDiagrams) {
                            val extractedImages = if (pdPage != null) {
                                extractEmbeddedImages(pdPage.resources, depth = 0, limit = 10)
                            } else {
                                emptyList()
                            }

                            val hasComplexVisuals = pdPage != null && pageHasVectorDrawingsOrAnnotations(pdPage)
                            val shouldAttachVisualSnapshot = !pageHasText || (hasComplexVisuals && extractedImages.isEmpty())

                            if (shouldAttachVisualSnapshot) {
                                val snapshot = renderPageToJpegBytes(
                                    renderer = renderer,
                                    pageIndex = pageIndex,
                                    quality = options.quality
                                )
                                if (snapshot != null) {
                                    val (bytes, aspect) = snapshot
                                    val maxH = if (pageHasText) printableH * 0.45f else printableH * 0.94f
                                    var drawW = printableW * (if (pageHasText) 0.9f else 1f)
                                    var drawH = drawW / aspect
                                    if (drawH > maxH) {
                                        drawH = maxH
                                        drawW = drawH * aspect
                                    }
                                    if (pageHasText) {
                                        bodyElements.add(
                                            DocxBodyElement.Paragraph(
                                                runs = listOf(
                                                    DocxRunSpec(
                                                        text = "Diagram / Visual Layout (Page $pageNumber)",
                                                        isItalic = true,
                                                        fontSizePt = 8.5f,
                                                        colorRgbHex = "64748B"
                                                    )
                                                ),
                                                align = DocxAlign.CENTER,
                                                spaceBeforeTwips = 120,
                                                spaceAfterTwips = 30
                                            )
                                        )
                                    }
                                    bodyElements.add(
                                        DocxBodyElement.Image(
                                            mediaBytes = bytes,
                                            extension = "jpg",
                                            widthPt = drawW,
                                            heightPt = drawH,
                                            align = DocxAlign.CENTER,
                                            name = "Page_${pageNumber}_Visual"
                                        )
                                    )
                                    imagesAndDiagramsCount++
                                }
                            } else if (extractedImages.isNotEmpty()) {
                                for ((imgIdx, imgItem) in extractedImages.withIndex()) {
                                    val maxW = printableW * 0.85f
                                    val maxH = printableH * 0.42f
                                    val aspect = imgItem.widthPx.toFloat() / imgItem.heightPx.coerceAtLeast(1)
                                    var drawW = min(maxW, (imgItem.widthPx * 0.75f).coerceAtLeast(72f))
                                    var drawH = drawW / aspect
                                    if (drawH > maxH) {
                                        drawH = maxH
                                        drawW = drawH * aspect
                                    }
                                    bodyElements.add(
                                        DocxBodyElement.Image(
                                            mediaBytes = imgItem.jpegBytes,
                                            extension = "jpg",
                                            widthPt = drawW,
                                            heightPt = drawH,
                                            align = DocxAlign.CENTER,
                                            name = "Page_${pageNumber}_Img_${imgIdx + 1}"
                                        )
                                    )
                                    imagesAndDiagramsCount++
                                }
                            }
                        }
                    }
                }
            }

            onProgress(pagesToConvert.size, pagesToConvert.size, "Building Microsoft Word (.docx) file...")

            val baseName = sanitizeFileName(
                options.outputFileName.ifBlank { "${sourceFile.nameWithoutExtension}_converted" }
            ).removeSuffix(".docx")
            val finalFileName = "$baseName.docx"

            val internalDir = File(context.filesDir, "NarayaniDocuments").apply { mkdirs() }
            val internalFile = uniqueFile(internalDir, baseName, "docx")

            val docSpec = DocxDocumentSpec(
                title = baseName,
                elements = bodyElements,
                section = section,
                includePageFooter = options.includePageFooter && options.mode != PdfToWordMode.EXACT_LAYOUT,
                defaultFontName = "Calibri"
            )

            FileOutputStream(internalFile).use { fos ->
                DocxXmlBuilder.writeDocxZip(docSpec, fos)
            }

            // Export public copy so Microsoft Word / File Manager can see it too
            val (mediaUri, displayLocation) = exportToPublicDocuments(context, internalFile, finalFileName)

            PdfToWordResult(
                outputFile = internalFile,
                mediaStoreUri = mediaUri,
                displayLocation = displayLocation,
                pagesConverted = pagesToConvert.size,
                imagesAndDiagramsCount = imagesAndDiagramsCount,
                tablesDetected = totalTablesDetected,
                ocrPagesUsed = ocrPagesUsed,
                usedMode = options.mode
            )
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Throwable) {
            e.printStackTrace()
            null
        } finally {
            try { pdDoc?.close() } catch (_: Exception) {}
            try { renderer?.close() } catch (_: Exception) {}
            try { pfd?.close() } catch (_: Exception) {}
        }
    }

    private fun extractStyledChunksFromPage(doc: PDDocument, pageNumber: Int): List<PdfExtractedChunk> {
        val collected = mutableListOf<PdfExtractedChunk>()
        val stripper = object : PDFTextStripper() {
            override fun writeString(text: String?, textPositions: MutableList<TextPosition>?) {
                if (textPositions.isNullOrEmpty()) return
                val sb = StringBuilder()
                var startX = Float.MAX_VALUE
                var minY = Float.MAX_VALUE
                var maxRight = 0f
                var maxH = 0f
                var fontName = ""
                var sizeSum = 0f
                var sizeCount = 0

                fun flushWord() {
                    val word = sb.toString().trim()
                    if (word.isNotEmpty() && startX != Float.MAX_VALUE) {
                        val avgSize = if (sizeCount > 0) sizeSum / sizeCount else 11f
                        val isBold = fontName.contains("Bold", true) ||
                            fontName.contains("Black", true) ||
                            fontName.contains("Heavy", true) ||
                            fontName.contains("Semibold", true) ||
                            fontName.contains("-B", false)
                        val isItalic = fontName.contains("Italic", true) ||
                            fontName.contains("Oblique", true)
                        collected.add(
                            PdfExtractedChunk(
                                text = word,
                                x = startX,
                                y = minY,
                                width = (maxRight - startX).coerceAtLeast(1f),
                                height = maxH.coerceAtLeast(avgSize),
                                fontName = fontName,
                                fontSizePt = avgSize.coerceIn(6f, 64f),
                                isBold = isBold,
                                isItalic = isItalic
                            )
                        )
                    }
                    sb.clear()
                    startX = Float.MAX_VALUE
                    minY = Float.MAX_VALUE
                    maxRight = 0f
                    maxH = 0f
                    fontName = ""
                    sizeSum = 0f
                    sizeCount = 0
                }

                for (pos in textPositions) {
                    val unicode = pos.unicode ?: continue
                    if (unicode.isBlank()) {
                        flushWord()
                        continue
                    }
                    val px = pos.xDirAdj
                    val py = pos.yDirAdj - pos.heightDir
                    val pr = pos.xDirAdj + pos.widthDirAdj
                    val ph = pos.heightDir.coerceAtLeast(pos.fontSizeInPt * 0.8f)

                    if (sb.isNotEmpty() && (px - maxRight) > pos.fontSizeInPt * 0.45f) {
                        flushWord()
                    }
                    if (startX == Float.MAX_VALUE) {
                        startX = px
                        fontName = pos.font?.name.orEmpty()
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
                flushWord()
            }
        }
        return try {
            stripper.sortByPosition = true
            stripper.startPage = pageNumber
            stripper.endPage = pageNumber
            stripper.getText(doc)
            collected
        } catch (_: Throwable) {
            emptyList()
        }
    }

    private data class ExtractedRasterImage(val jpegBytes: ByteArray, val widthPx: Int, val heightPx: Int)

    private fun extractEmbeddedImages(
        resources: PDResources?,
        depth: Int,
        limit: Int
    ): List<ExtractedRasterImage> {
        if (resources == null || depth > 2 || limit <= 0) return emptyList()
        val results = mutableListOf<ExtractedRasterImage>()
        val names = try {
            resources.xObjectNames ?: return emptyList()
        } catch (_: Throwable) {
            return emptyList()
        }

        for (name: COSName in names) {
            if (results.size >= limit) break
            val xObj = try {
                resources.getXObject(name)
            } catch (_: Throwable) {
                null
            } ?: continue

            when (xObj) {
                is PDImageXObject -> {
                    val bmp = try {
                        xObj.image
                    } catch (_: Throwable) {
                        null
                    } ?: continue
                    try {
                        if (bmp.width >= MIN_EMBEDDED_IMAGE_PX && bmp.height >= MIN_EMBEDDED_IMAGE_PX) {
                            val flattened = flattenAndCapBitmap(bmp, MAX_EMBEDDED_IMAGE_PX)
                            val jpeg = compressBitmapToJpeg(flattened, 88)
                            if (jpeg != null) {
                                results.add(ExtractedRasterImage(jpeg, flattened.width, flattened.height))
                            }
                            if (flattened !== bmp && !flattened.isRecycled) flattened.recycle()
                        }
                    } finally {
                        if (!bmp.isRecycled) bmp.recycle()
                    }
                }
                is PDFormXObject -> {
                    val nested = extractEmbeddedImages(xObj.resources, depth + 1, limit - results.size)
                    results.addAll(nested)
                }
            }
        }
        return results
    }

    /**
     * Checks if a PDF page contains non-link annotations (ink, shapes, stamps) or substantial
     * vector graphics operators (charts, flowcharts, diagrams) that pure text extraction would miss.
     */
    private fun pageHasVectorDrawingsOrAnnotations(page: PDPage): Boolean {
        try {
            val annots = page.annotations
            if (annots != null && annots.any { it.subtype != null && !it.subtype.equals("Link", true) }) {
                return true
            }
        } catch (_: Throwable) {}

        return try {
            page.contents?.use { stream ->
                val sample = ByteArray(16 * 1024)
                val read = stream.read(sample)
                if (read <= 0) return false
                val text = String(sample, 0, read, Charsets.ISO_8859_1)
                val vectorOps = Regex("""(?:^|\s)(?:c|re|f\*?|S|s|B\*?|b\*?)(?:\s|$)""")
                vectorOps.findAll(text).take(12).count() >= 10
            } ?: false
        } catch (_: Throwable) {
            false
        }
    }

    private fun getPageSizePt(renderer: PdfRenderer, pdDoc: PDDocument?, pageIndex: Int): Pair<Float, Float> {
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
            val rp = renderer.openPage(pageIndex)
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
                        .setRenderFlags(android.graphics.pdf.RenderParams.FLAG_RENDER_HIGHLIGHT_ANNOTATIONS or
                            android.graphics.pdf.RenderParams.FLAG_RENDER_TEXT_ANNOTATIONS)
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

    private fun flattenAndCapBitmap(src: Bitmap, maxDim: Int): Bitmap {
        val maxSide = max(src.width, src.height).coerceAtLeast(1)
        val scale = min(1f, maxDim.toFloat() / maxSide)
        val w = (src.width * scale).toInt().coerceAtLeast(1)
        val h = (src.height * scale).toInt().coerceAtLeast(1)
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        canvas.drawColor(Color.WHITE)
        val srcRect = android.graphics.Rect(0, 0, src.width, src.height)
        val dstRect = android.graphics.Rect(0, 0, w, h)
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
                    put(MediaStore.MediaColumns.MIME_TYPE, "application/vnd.openxmlformats-officedocument.wordprocessingml.document")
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
            } catch (_: Throwable) {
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
