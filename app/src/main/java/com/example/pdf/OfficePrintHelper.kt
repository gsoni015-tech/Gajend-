package com.example.pdf

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintManager
import android.print.pdf.PrintedPdfDocument
import android.text.Layout
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.StaticLayout
import android.text.TextPaint
import android.text.style.ForegroundColorSpan
import android.text.style.MetricAffectingSpan
import android.widget.Toast
import com.example.data.local.DocumentType
import com.example.reader.ExcelDocument
import com.example.reader.ExcelTableData
import com.example.reader.OfficeDocumentHelper
import com.example.reader.WordDocument
import com.example.ui.theme.AppFonts
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import kotlin.math.roundToInt

/**
 * Renders Word (.doc/.docx) and Excel (.xls/.xlsx/.csv) documents into paginated vector PDFs
 * via Android's native [PrintManager] and [PrintedPdfDocument], preserving bundled Hindi,
 * Kruti Dev 010, and English typography as well as user-selected font overrides.
 */
object OfficePrintHelper {

    fun printWordDocument(
        context: Context,
        document: WordDocument,
        fontOverride: AppFonts.SupportedFont? = null,
        jobTitle: String? = null
    ) {
        val printManager = context.getSystemService(Context.PRINT_SERVICE) as? PrintManager
        if (printManager == null) {
            Toast.makeText(context, "Print service is not available on this device", Toast.LENGTH_SHORT).show()
            return
        }

        val printJobName = (jobTitle ?: document.title).ifBlank { "Word_Document" }
        val adapter = WordPrintDocumentAdapter(
            context = context,
            preloadedDoc = document,
            file = null,
            uriString = null,
            documentName = printJobName,
            fontOverride = fontOverride
        )

        val printAttributes = PrintAttributes.Builder()
            .setMediaSize(PrintAttributes.MediaSize.ISO_A4)
            .setColorMode(PrintAttributes.COLOR_MODE_COLOR)
            .build()

        try {
            printManager.print(printJobName, adapter, printAttributes)
        } catch (e: Exception) {
            Toast.makeText(context, "Failed to start print job: ${e.message}", Toast.LENGTH_SHORT).show()
        }
    }

    fun printWordFile(
        context: Context,
        file: File,
        uriString: String? = null,
        documentTitle: String? = null,
        fontOverride: AppFonts.SupportedFont? = null,
        documentType: DocumentType = DocumentType.WORD
    ) {
        val printManager = context.getSystemService(Context.PRINT_SERVICE) as? PrintManager
        if (printManager == null) {
            Toast.makeText(context, "Print service is not available on this device", Toast.LENGTH_SHORT).show()
            return
        }

        val printJobName = (documentTitle ?: file.nameWithoutExtension).ifBlank { "Document" }
        val adapter = WordPrintDocumentAdapter(
            context = context,
            preloadedDoc = null,
            file = file,
            uriString = uriString,
            documentName = printJobName,
            fontOverride = fontOverride,
            documentType = documentType
        )

        val printAttributes = PrintAttributes.Builder()
            .setMediaSize(PrintAttributes.MediaSize.ISO_A4)
            .setColorMode(PrintAttributes.COLOR_MODE_COLOR)
            .build()

        try {
            printManager.print(printJobName, adapter, printAttributes)
        } catch (e: Exception) {
            Toast.makeText(context, "Failed to start print job: ${e.message}", Toast.LENGTH_SHORT).show()
        }
    }

    fun printExcelDocument(
        context: Context,
        document: ExcelDocument,
        sheetName: String? = null,
        fontOverride: AppFonts.SupportedFont? = null,
        jobTitle: String? = null
    ) {
        val printManager = context.getSystemService(Context.PRINT_SERVICE) as? PrintManager
        if (printManager == null) {
            Toast.makeText(context, "Print service is not available on this device", Toast.LENGTH_SHORT).show()
            return
        }

        val baseTitle = (jobTitle ?: document.title).ifBlank { "Spreadsheet" }
        val printJobName = if (!sheetName.isNullOrBlank()) "$baseTitle - $sheetName" else baseTitle
        val adapter = ExcelPrintDocumentAdapter(
            context = context,
            preloadedDoc = document,
            file = null,
            uriString = null,
            documentName = printJobName,
            selectedSheetName = sheetName,
            fontOverride = fontOverride
        )

        val firstSheetCols = if (!sheetName.isNullOrBlank()) {
            document.sheets[sheetName]?.headers?.size ?: 0
        } else {
            document.sheets.values.firstOrNull()?.headers?.size ?: 0
        }
        val preferredMedia = if (firstSheetCols >= 6) {
            PrintAttributes.MediaSize.ISO_A4.asLandscape()
        } else {
            PrintAttributes.MediaSize.ISO_A4
        }

        val printAttributes = PrintAttributes.Builder()
            .setMediaSize(preferredMedia)
            .setColorMode(PrintAttributes.COLOR_MODE_COLOR)
            .build()

        try {
            printManager.print(printJobName, adapter, printAttributes)
        } catch (e: Exception) {
            Toast.makeText(context, "Failed to start print job: ${e.message}", Toast.LENGTH_SHORT).show()
        }
    }

    fun printExcelFile(
        context: Context,
        file: File,
        uriString: String? = null,
        documentTitle: String? = null,
        fontOverride: AppFonts.SupportedFont? = null
    ) {
        val printManager = context.getSystemService(Context.PRINT_SERVICE) as? PrintManager
        if (printManager == null) {
            Toast.makeText(context, "Print service is not available on this device", Toast.LENGTH_SHORT).show()
            return
        }

        val printJobName = (documentTitle ?: file.nameWithoutExtension).ifBlank { "Spreadsheet" }
        val adapter = ExcelPrintDocumentAdapter(
            context = context,
            preloadedDoc = null,
            file = file,
            uriString = uriString,
            documentName = printJobName,
            selectedSheetName = null,
            fontOverride = fontOverride
        )

        val printAttributes = PrintAttributes.Builder()
            .setMediaSize(PrintAttributes.MediaSize.ISO_A4)
            .setColorMode(PrintAttributes.COLOR_MODE_COLOR)
            .build()

        try {
            printManager.print(printJobName, adapter, printAttributes)
        } catch (e: Exception) {
            Toast.makeText(context, "Failed to start print job: ${e.message}", Toast.LENGTH_SHORT).show()
        }
    }
}

private data class PrintPageGeometry(
    val attributes: PrintAttributes,
    val pageWidthPt: Int,
    val pageHeightPt: Int,
    val leftPt: Float,
    val topPt: Float,
    val rightPt: Float,
    val bottomPt: Float
) {
    val contentWidthPt: Float get() = (pageWidthPt - leftPt - rightPt).coerceAtLeast(120f)
    val contentHeightPt: Float get() = (pageHeightPt - topPt - bottomPt).coerceAtLeast(160f)

    companion object {
        fun from(attributes: PrintAttributes?): PrintPageGeometry {
            val safeAttrs = ensureAttributes(attributes)
            val mediaSize = safeAttrs.mediaSize ?: PrintAttributes.MediaSize.ISO_A4
            val pageW = (mediaSize.widthMils * 72f / 1000f).roundToInt().coerceAtLeast(200)
            val pageH = (mediaSize.heightMils * 72f / 1000f).roundToInt().coerceAtLeast(200)
            val margins = safeAttrs.minMargins
            val left = maxOf(((margins?.leftMils ?: 0) * 72f / 1000f), 36f)
            val top = maxOf(((margins?.topMils ?: 0) * 72f / 1000f), 40f)
            val right = maxOf(((margins?.rightMils ?: 0) * 72f / 1000f), 36f)
            val bottom = maxOf(((margins?.bottomMils ?: 0) * 72f / 1000f), 40f)
            return PrintPageGeometry(safeAttrs, pageW, pageH, left, top, right, bottom)
        }

        private fun ensureAttributes(attributes: PrintAttributes?): PrintAttributes {
            if (attributes?.mediaSize != null) return attributes
            return PrintAttributes.Builder()
                .setMediaSize(PrintAttributes.MediaSize.ISO_A4)
                .setColorMode(attributes?.colorMode ?: PrintAttributes.COLOR_MODE_COLOR)
                .setMinMargins(attributes?.minMargins ?: PrintAttributes.Margins.NO_MARGINS)
                .build()
        }
    }
}

private class CustomTypefaceSpan(
    private val customTypeface: Typeface,
    private val isBold: Boolean,
    private val isItalic: Boolean
) : MetricAffectingSpan() {

    override fun updateDrawState(tp: TextPaint) {
        applyTypeface(tp)
    }

    override fun updateMeasureState(tp: TextPaint) {
        applyTypeface(tp)
    }

    private fun applyTypeface(paint: TextPaint) {
        val style = when {
            isBold && isItalic -> Typeface.BOLD_ITALIC
            isBold -> Typeface.BOLD
            isItalic -> Typeface.ITALIC
            else -> Typeface.NORMAL
        }
        val styled = Typeface.create(customTypeface, style)
        paint.typeface = styled
        paint.isFakeBoldText = isBold && !styled.isBold
        paint.textSkewX = if (isItalic && !styled.isItalic) -0.22f else 0f
    }
}

private fun containsPage(pageRanges: Array<out PageRange>?, pageIndex: Int): Boolean {
    if (pageRanges.isNullOrEmpty()) return true
    for (range in pageRanges) {
        if (range == PageRange.ALL_PAGES) return true
        if (pageIndex >= range.start && pageIndex <= range.end) return true
    }
    return false
}

private fun buildWrittenRanges(requested: Array<out PageRange>?, totalPages: Int): Array<PageRange> {
    if (totalPages <= 0) return emptyArray()
    if (requested.isNullOrEmpty() || requested.any { it == PageRange.ALL_PAGES }) {
        return arrayOf(PageRange(0, totalPages - 1))
    }
    val valid = requested.mapNotNull { range ->
        val start = range.start.coerceIn(0, totalPages - 1)
        val end = range.end.coerceIn(0, totalPages - 1)
        if (start <= end) PageRange(start, end) else null
    }
    return if (valid.isEmpty()) arrayOf(PageRange(0, totalPages - 1)) else valid.toTypedArray()
}

private class WordPrintDocumentAdapter(
    private val context: Context,
    private var preloadedDoc: WordDocument?,
    private val file: File?,
    private val uriString: String?,
    private val documentName: String,
    private val fontOverride: AppFonts.SupportedFont?,
    private val documentType: DocumentType = DocumentType.WORD
) : PrintDocumentAdapter() {

    private data class WordChunk(
        val layout: StaticLayout,
        val startLine: Int,
        val endLine: Int,
        val yOffsetPt: Float
    )

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var activeJob: Job? = null
    private var currentGeometry: PrintPageGeometry = PrintPageGeometry.from(null)
    private var pagesChunks: List<List<WordChunk>> = emptyList()

    private val typefaceCache = mutableMapOf<AppFonts.SupportedFont, Typeface>()

    private fun resolveTypeface(font: AppFonts.SupportedFont): Typeface {
        return typefaceCache.getOrPut(font) { font.getAndroidTypeface(context) }
    }

    override fun onLayout(
        oldAttributes: PrintAttributes?,
        newAttributes: PrintAttributes?,
        cancellationSignal: CancellationSignal?,
        callback: LayoutResultCallback?,
        extras: Bundle?
    ) {
        activeJob?.cancel()
        if (cancellationSignal?.isCanceled == true) {
            callback?.onLayoutCancelled()
            return
        }

        val geometry = PrintPageGeometry.from(newAttributes)
        currentGeometry = geometry

        val job = scope.launch {
            try {
                if (cancellationSignal?.isCanceled == true) {
                    withContext(Dispatchers.Main) { callback?.onLayoutCancelled() }
                    return@launch
                }

                val doc = preloadedDoc ?: run {
                    val sourceFile = file ?: File("")
                    when (documentType) {
                        DocumentType.PPT -> OfficeDocumentHelper.parsePowerPointDocument(sourceFile, context, uriString)
                        DocumentType.TEXT -> OfficeDocumentHelper.parseTextDocument(sourceFile, context, uriString)
                        else -> OfficeDocumentHelper.parseWordDocument(sourceFile, context, uriString)
                    }.also {
                        preloadedDoc = it
                    }
                }

                if (cancellationSignal?.isCanceled == true) {
                    withContext(Dispatchers.Main) { callback?.onLayoutCancelled() }
                    return@launch
                }

                val computedPages = paginateWordDocument(doc, geometry, cancellationSignal)
                if (cancellationSignal?.isCanceled == true) {
                    withContext(Dispatchers.Main) { callback?.onLayoutCancelled() }
                    return@launch
                }

                pagesChunks = computedPages
                val sanitizedName = if (documentName.endsWith(".pdf", ignoreCase = true)) {
                    documentName
                } else {
                    "$documentName.pdf"
                }

                val info = PrintDocumentInfo.Builder(sanitizedName)
                    .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
                    .setPageCount(computedPages.size.coerceAtLeast(1))
                    .build()

                val layoutChanged = oldAttributes == null || newAttributes != oldAttributes
                withContext(Dispatchers.Main) {
                    callback?.onLayoutFinished(info, layoutChanged)
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    callback?.onLayoutFailed(e.message ?: "Failed to prepare Word document for printing")
                }
            }
        }

        activeJob = job
        cancellationSignal?.setOnCancelListener { job.cancel() }
    }

    private fun paginateWordDocument(
        doc: WordDocument,
        geometry: PrintPageGeometry,
        cancellationSignal: CancellationSignal?
    ): List<List<WordChunk>> {
        val pages = mutableListOf<MutableList<WordChunk>>()
        var currentPage = mutableListOf<WordChunk>()

        val headerHeightPt = 24f
        val footerReservePt = 22f
        val usableTop = geometry.topPt + headerHeightPt
        val maxContentBottom = geometry.pageHeightPt - geometry.bottomPt - footerReservePt
        val contentWidthInt = geometry.contentWidthPt.roundToInt().coerceAtLeast(100)

        var cursorY = usableTop

        val headingPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 14f
            color = Color.parseColor("#1E3A8A")
        }
        val bodyPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 11f
            color = Color.parseColor("#111827")
        }

        for (para in doc.paragraphs) {
            if (cancellationSignal?.isCanceled == true) break

            val basePaint = if (para.isHeading) headingPaint else bodyPaint
            val spannable = SpannableStringBuilder()

            if (para.runs.isNotEmpty()) {
                for (run in para.runs) {
                    val start = spannable.length
                    spannable.append(run.text)
                    val end = spannable.length
                    val runFont = fontOverride ?: run.detectedFont
                    val typeface = resolveTypeface(runFont)
                    val isBold = para.isHeading || run.isBold
                    spannable.setSpan(
                        CustomTypefaceSpan(typeface, isBold = isBold, isItalic = run.isItalic),
                        start,
                        end,
                        Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                    )
                    spannable.setSpan(
                        ForegroundColorSpan(if (para.isHeading) Color.parseColor("#1E3A8A") else Color.parseColor("#111827")),
                        start,
                        end,
                        Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                    )
                }
            } else {
                spannable.append(para.text)
                val paraFont = fontOverride ?: para.detectedFont
                val typeface = resolveTypeface(paraFont)
                val isBold = para.isHeading || para.isBold
                spannable.setSpan(
                    CustomTypefaceSpan(typeface, isBold = isBold, isItalic = false),
                    0,
                    spannable.length,
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                )
            }

            if (spannable.isEmpty()) continue

            val layout = StaticLayout.Builder.obtain(spannable, 0, spannable.length, basePaint, contentWidthInt)
                .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                .setLineSpacing(0f, 1.25f)
                .setIncludePad(false)
                .build()

            if (para.isHeading && cursorY > usableTop) {
                cursorY += 6f
            }

            var lineIdx = 0
            val totalLines = layout.lineCount
            while (lineIdx < totalLines) {
                val lineHeightFirst = (layout.getLineBottom(lineIdx) - layout.getLineTop(lineIdx)).toFloat()
                if (cursorY + lineHeightFirst > maxContentBottom && currentPage.isNotEmpty()) {
                    pages.add(currentPage)
                    currentPage = mutableListOf()
                    cursorY = usableTop
                }

                var endLine = lineIdx
                val baseTop = layout.getLineTop(lineIdx)
                while (endLine < totalLines) {
                    val sliceHeight = (layout.getLineBottom(endLine) - baseTop).toFloat()
                    if (cursorY + sliceHeight <= maxContentBottom || endLine == lineIdx) {
                        endLine++
                    } else {
                        break
                    }
                }

                currentPage.add(
                    WordChunk(
                        layout = layout,
                        startLine = lineIdx,
                        endLine = endLine,
                        yOffsetPt = cursorY
                    )
                )
                val chunkHeight = (layout.getLineBottom(endLine - 1) - baseTop).toFloat()
                cursorY += chunkHeight
                lineIdx = endLine

                if (lineIdx < totalLines) {
                    pages.add(currentPage)
                    currentPage = mutableListOf()
                    cursorY = usableTop
                }
            }

            cursorY += if (para.isHeading) 6f else 5.5f
        }

        if (currentPage.isNotEmpty() || pages.isEmpty()) {
            pages.add(currentPage)
        }
        return pages
    }

    override fun onWrite(
        pages: Array<out PageRange>?,
        destination: ParcelFileDescriptor?,
        cancellationSignal: CancellationSignal?,
        callback: WriteResultCallback?
    ) {
        activeJob?.cancel()
        if (cancellationSignal?.isCanceled == true) {
            callback?.onWriteCancelled()
            return
        }
        if (destination == null) {
            callback?.onWriteFailed("Invalid print destination")
            return
        }

        val chunksByPage = pagesChunks
        val geometry = currentGeometry
        val job = scope.launch {
            var pdfDocument: PrintedPdfDocument? = null
            var output: FileOutputStream? = null
            try {
                pdfDocument = PrintedPdfDocument(context, geometry.attributes)
                val totalPages = chunksByPage.size.coerceAtLeast(1)

                val headerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    textSize = 8.5f
                    color = Color.parseColor("#6B7280")
                    typeface = resolveTypeface(AppFonts.SupportedFont.ENGLISH_OPEN_SANS)
                }
                val dividerPaint = Paint().apply {
                    color = Color.parseColor("#E5E7EB")
                    strokeWidth = 0.6f
                }
                val footerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    textSize = 8.5f
                    color = Color.parseColor("#6B7280")
                    textAlign = Paint.Align.RIGHT
                    typeface = resolveTypeface(AppFonts.SupportedFont.ENGLISH_OPEN_SANS)
                }

                val cleanTitle = documentName.removeSuffix(".pdf")

                for (pageIndex in 0 until totalPages) {
                    if (cancellationSignal?.isCanceled == true) {
                        withContext(Dispatchers.Main) { callback?.onWriteCancelled() }
                        return@launch
                    }
                    if (!containsPage(pages, pageIndex)) continue

                    val page = pdfDocument.startPage(pageIndex)
                    val canvas = page.canvas

                    // Subtle top document header
                    val headerY = geometry.topPt + 10f
                    canvas.drawText(cleanTitle, geometry.leftPt, headerY, headerPaint)
                    canvas.drawLine(
                        geometry.leftPt,
                        geometry.topPt + 16f,
                        geometry.pageWidthPt - geometry.rightPt,
                        geometry.topPt + 16f,
                        dividerPaint
                    )

                    // Draw paragraph chunks for this page
                    val chunks = chunksByPage.getOrNull(pageIndex).orEmpty()
                    for (chunk in chunks) {
                        val lineTop = chunk.layout.getLineTop(chunk.startLine)
                        val lineBottom = chunk.layout.getLineBottom(chunk.endLine - 1)
                        canvas.save()
                        canvas.translate(geometry.leftPt, chunk.yOffsetPt - lineTop)
                        canvas.clipRect(
                            0f,
                            lineTop.toFloat(),
                            geometry.contentWidthPt,
                            lineBottom.toFloat()
                        )
                        chunk.layout.draw(canvas)
                        canvas.restore()
                    }

                    // Page footer
                    val footerY = geometry.pageHeightPt - geometry.bottomPt + 12f
                    canvas.drawText(
                        "Page ${pageIndex + 1} of $totalPages",
                        geometry.pageWidthPt - geometry.rightPt,
                        footerY,
                        footerPaint
                    )

                    pdfDocument.finishPage(page)
                }

                output = FileOutputStream(destination.fileDescriptor)
                pdfDocument.writeTo(output)
                val writtenRanges = buildWrittenRanges(pages, totalPages)
                withContext(Dispatchers.Main) {
                    callback?.onWriteFinished(writtenRanges)
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    callback?.onWriteFailed(e.message ?: "Failed to render Word document")
                }
            } finally {
                try { output?.close() } catch (_: Exception) {}
                try { pdfDocument?.close() } catch (_: Exception) {}
            }
        }

        activeJob = job
        cancellationSignal?.setOnCancelListener { job.cancel() }
    }
}

private class ExcelPrintDocumentAdapter(
    private val context: Context,
    private var preloadedDoc: ExcelDocument?,
    private val file: File?,
    private val uriString: String?,
    private val documentName: String,
    private val selectedSheetName: String?,
    private val fontOverride: AppFonts.SupportedFont?
) : PrintDocumentAdapter() {

    private data class MeasuredRow(
        val cellLayouts: List<StaticLayout>,
        val heightPt: Float,
        val isHeader: Boolean,
        val zebraIndex: Int
    )

    private data class ExcelPrintPage(
        val sheetName: String,
        val isContinuation: Boolean,
        val colWidths: List<Float>,
        val headerRow: MeasuredRow,
        val dataRows: List<MeasuredRow>
    )

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var activeJob: Job? = null
    private var currentGeometry: PrintPageGeometry = PrintPageGeometry.from(null)
    private var printPages: List<ExcelPrintPage> = emptyList()

    private val typefaceCache = mutableMapOf<AppFonts.SupportedFont, Typeface>()

    private fun resolveTypeface(font: AppFonts.SupportedFont): Typeface {
        return typefaceCache.getOrPut(font) { font.getAndroidTypeface(context) }
    }

    override fun onLayout(
        oldAttributes: PrintAttributes?,
        newAttributes: PrintAttributes?,
        cancellationSignal: CancellationSignal?,
        callback: LayoutResultCallback?,
        extras: Bundle?
    ) {
        activeJob?.cancel()
        if (cancellationSignal?.isCanceled == true) {
            callback?.onLayoutCancelled()
            return
        }

        val geometry = PrintPageGeometry.from(newAttributes)
        currentGeometry = geometry

        val job = scope.launch {
            try {
                if (cancellationSignal?.isCanceled == true) {
                    withContext(Dispatchers.Main) { callback?.onLayoutCancelled() }
                    return@launch
                }

                val doc = preloadedDoc ?: run {
                    val sourceFile = file ?: File("")
                    OfficeDocumentHelper.parseExcelDocument(sourceFile, context, uriString).also {
                        preloadedDoc = it
                    }
                }

                if (cancellationSignal?.isCanceled == true) {
                    withContext(Dispatchers.Main) { callback?.onLayoutCancelled() }
                    return@launch
                }

                val computedPages = paginateExcelDocument(doc, geometry, cancellationSignal)
                if (cancellationSignal?.isCanceled == true) {
                    withContext(Dispatchers.Main) { callback?.onLayoutCancelled() }
                    return@launch
                }

                printPages = computedPages
                val sanitizedName = if (documentName.endsWith(".pdf", ignoreCase = true)) {
                    documentName
                } else {
                    "$documentName.pdf"
                }

                val info = PrintDocumentInfo.Builder(sanitizedName)
                    .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
                    .setPageCount(computedPages.size.coerceAtLeast(1))
                    .build()

                val layoutChanged = oldAttributes == null || newAttributes != oldAttributes
                withContext(Dispatchers.Main) {
                    callback?.onLayoutFinished(info, layoutChanged)
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    callback?.onLayoutFailed(e.message ?: "Failed to prepare spreadsheet for printing")
                }
            }
        }

        activeJob = job
        cancellationSignal?.setOnCancelListener { job.cancel() }
    }

    private fun paginateExcelDocument(
        doc: ExcelDocument,
        geometry: PrintPageGeometry,
        cancellationSignal: CancellationSignal?
    ): List<ExcelPrintPage> {
        val sheetsToPrint = if (!selectedSheetName.isNullOrBlank() && doc.sheets.containsKey(selectedSheetName)) {
            listOf(selectedSheetName to doc.sheets.getValue(selectedSheetName))
        } else {
            doc.sheets.entries.map { it.key to it.value }
        }

        val allPages = mutableListOf<ExcelPrintPage>()
        val titleReservePt = 26f
        val footerReservePt = 20f
        val availableTableHeightPt = (geometry.contentHeightPt - titleReservePt - footerReservePt).coerceAtLeast(80f)

        for ((sheetTitle, sheet) in sheetsToPrint) {
            if (cancellationSignal?.isCanceled == true) break

            val colCount = maxOf(
                sheet.headers.size,
                sheet.rows.maxOfOrNull { it.size } ?: 0
            ).coerceAtLeast(1)

            val fontSizePt = when {
                colCount <= 5 -> 9.5f
                colCount <= 8 -> 8.5f
                colCount <= 12 -> 7.5f
                else -> 6.5f
            }
            val cellPadH = if (colCount > 8) 3f else 4.5f
            val cellPadV = if (colCount > 8) 3f else 4f

            val colWidths = computeColumnWidths(sheet, colCount, geometry.contentWidthPt, fontSizePt, cellPadH)

            val headerFonts = (0 until colCount).map { idx ->
                fontOverride ?: sheet.headerFonts.getOrNull(idx) ?: doc.primaryDetectedFont
            }
            val headerTexts = (0 until colCount).map { idx -> sheet.headers.getOrNull(idx) ?: "" }
            val measuredHeader = measureRow(
                cells = headerTexts,
                fonts = headerFonts,
                colWidths = colWidths,
                fontSizePt = fontSizePt,
                cellPadH = cellPadH,
                cellPadV = cellPadV,
                isBold = true,
                textColor = Color.parseColor("#111827"),
                isHeader = true,
                zebraIndex = 0
            )

            if (sheet.rows.isEmpty()) {
                allPages.add(
                    ExcelPrintPage(
                        sheetName = sheetTitle,
                        isContinuation = false,
                        colWidths = colWidths,
                        headerRow = measuredHeader,
                        dataRows = emptyList()
                    )
                )
                continue
            }

            var currentRows = mutableListOf<MeasuredRow>()
            var usedHeight = measuredHeader.heightPt
            var isFirstSheetPage = true

            sheet.rows.forEachIndexed { rowIndex, row ->
                if (cancellationSignal?.isCanceled == true) return allPages

                val rowFontList = sheet.rowFonts.getOrNull(rowIndex)
                val rowTexts = (0 until colCount).map { colIdx -> row.getOrNull(colIdx) ?: "" }
                val rowFonts = (0 until colCount).map { colIdx ->
                    fontOverride ?: rowFontList?.getOrNull(colIdx) ?: doc.primaryDetectedFont
                }
                val measured = measureRow(
                    cells = rowTexts,
                    fonts = rowFonts,
                    colWidths = colWidths,
                    fontSizePt = fontSizePt,
                    cellPadH = cellPadH,
                    cellPadV = cellPadV,
                    isBold = false,
                    textColor = Color.parseColor("#1F2937"),
                    isHeader = false,
                    zebraIndex = rowIndex
                )

                if (usedHeight + measured.heightPt > availableTableHeightPt && currentRows.isNotEmpty()) {
                    allPages.add(
                        ExcelPrintPage(
                            sheetName = sheetTitle,
                            isContinuation = !isFirstSheetPage,
                            colWidths = colWidths,
                            headerRow = measuredHeader,
                            dataRows = currentRows
                        )
                    )
                    isFirstSheetPage = false
                    currentRows = mutableListOf()
                    usedHeight = measuredHeader.heightPt
                }

                currentRows.add(measured)
                usedHeight += measured.heightPt
            }

            if (currentRows.isNotEmpty()) {
                allPages.add(
                    ExcelPrintPage(
                        sheetName = sheetTitle,
                        isContinuation = !isFirstSheetPage,
                        colWidths = colWidths,
                        headerRow = measuredHeader,
                        dataRows = currentRows
                    )
                )
            }
        }

        if (allPages.isEmpty()) {
            val emptyHeader = measureRow(
                cells = listOf("Document"),
                fonts = listOf(fontOverride ?: doc.primaryDetectedFont),
                colWidths = listOf(geometry.contentWidthPt),
                fontSizePt = 9.5f,
                cellPadH = 4.5f,
                cellPadV = 4f,
                isBold = true,
                textColor = Color.parseColor("#111827"),
                isHeader = true,
                zebraIndex = 0
            )
            allPages.add(
                ExcelPrintPage(
                    sheetName = "Sheet 1",
                    isContinuation = false,
                    colWidths = listOf(geometry.contentWidthPt),
                    headerRow = emptyHeader,
                    dataRows = emptyList()
                )
            )
        }

        return allPages
    }

    private fun computeColumnWidths(
        sheet: ExcelTableData,
        colCount: Int,
        totalWidthPt: Float,
        fontSizePt: Float,
        cellPadH: Float
    ): List<Float> {
        val measurePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = fontSizePt
        }
        val desired = FloatArray(colCount) { 36f }
        for (c in 0 until colCount) {
            val hText = sheet.headers.getOrNull(c) ?: ""
            var maxW = measurePaint.measureText(hText) + cellPadH * 2f + 4f
            val sampleLimit = minOf(sheet.rows.size, 80)
            for (r in 0 until sampleLimit) {
                val cellText = sheet.rows[r].getOrNull(c) ?: ""
                if (cellText.isNotEmpty()) {
                    val w = measurePaint.measureText(cellText.take(48)) + cellPadH * 2f + 2f
                    if (w > maxW) maxW = w
                }
            }
            desired[c] = maxW.coerceIn(28f, totalWidthPt * 0.45f)
        }

        val desiredSum = desired.sum().coerceAtLeast(1f)
        val minWidth = minOf(24f, totalWidthPt / colCount)
        val scaled = FloatArray(colCount) { c ->
            (desired[c] / desiredSum * totalWidthPt).coerceAtLeast(minWidth)
        }
        val scaledSum = scaled.sum().coerceAtLeast(1f)
        return scaled.map { it / scaledSum * totalWidthPt }
    }

    private fun measureRow(
        cells: List<String>,
        fonts: List<AppFonts.SupportedFont>,
        colWidths: List<Float>,
        fontSizePt: Float,
        cellPadH: Float,
        cellPadV: Float,
        isBold: Boolean,
        textColor: Int,
        isHeader: Boolean,
        zebraIndex: Int
    ): MeasuredRow {
        var maxTextHeight = 0f
        val layouts = ArrayList<StaticLayout>(colWidths.size)

        for (c in colWidths.indices) {
            val text = cells.getOrNull(c) ?: ""
            val font = fonts.getOrNull(c) ?: AppFonts.SupportedFont.ENGLISH_OPEN_SANS
            val typeface = resolveTypeface(font)
            val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                textSize = fontSizePt
                color = textColor
                val style = if (isBold) Typeface.BOLD else Typeface.NORMAL
                val styled = Typeface.create(typeface, style)
                this.typeface = styled
                this.isFakeBoldText = isBold && !styled.isBold
            }

            val innerWidth = (colWidths[c] - cellPadH * 2f).roundToInt().coerceAtLeast(12)
            val layout = StaticLayout.Builder.obtain(text, 0, text.length, paint, innerWidth)
                .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                .setLineSpacing(0f, 1.15f)
                .setIncludePad(false)
                .setMaxLines(10)
                .build()
            layouts.add(layout)
            val h = layout.height.toFloat()
            if (h > maxTextHeight) maxTextHeight = h
        }

        val minRowHeight = fontSizePt + cellPadV * 2f + 2f
        val rowHeight = maxOf(maxTextHeight + cellPadV * 2f, minRowHeight)
        return MeasuredRow(
            cellLayouts = layouts,
            heightPt = rowHeight,
            isHeader = isHeader,
            zebraIndex = zebraIndex
        )
    }

    override fun onWrite(
        pages: Array<out PageRange>?,
        destination: ParcelFileDescriptor?,
        cancellationSignal: CancellationSignal?,
        callback: WriteResultCallback?
    ) {
        activeJob?.cancel()
        if (cancellationSignal?.isCanceled == true) {
            callback?.onWriteCancelled()
            return
        }
        if (destination == null) {
            callback?.onWriteFailed("Invalid print destination")
            return
        }

        val computedPages = printPages
        val geometry = currentGeometry
        val job = scope.launch {
            var pdfDocument: PrintedPdfDocument? = null
            var output: FileOutputStream? = null
            try {
                pdfDocument = PrintedPdfDocument(context, geometry.attributes)
                val totalPages = computedPages.size.coerceAtLeast(1)

                val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    textSize = 10f
                    color = Color.parseColor("#111827")
                    typeface = Typeface.create(resolveTypeface(AppFonts.SupportedFont.ENGLISH_OPEN_SANS), Typeface.BOLD)
                }
                val subtitlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    textSize = 8.5f
                    color = Color.parseColor("#4B5563")
                    textAlign = Paint.Align.RIGHT
                    typeface = resolveTypeface(AppFonts.SupportedFont.ENGLISH_OPEN_SANS)
                }
                val footerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    textSize = 8.5f
                    color = Color.parseColor("#6B7280")
                    textAlign = Paint.Align.RIGHT
                    typeface = resolveTypeface(AppFonts.SupportedFont.ENGLISH_OPEN_SANS)
                }
                val headerBgPaint = Paint().apply {
                    color = Color.parseColor("#E5E7EB")
                    style = Paint.Style.FILL
                }
                val zebraBgPaint = Paint().apply {
                    color = Color.parseColor("#F8FAFC")
                    style = Paint.Style.FILL
                }
                val whiteBgPaint = Paint().apply {
                    color = Color.WHITE
                    style = Paint.Style.FILL
                }
                val borderPaint = Paint().apply {
                    color = Color.parseColor("#CBD5E1")
                    style = Paint.Style.STROKE
                    strokeWidth = 0.6f
                }

                val cleanDocTitle = documentName.removeSuffix(".pdf")

                for (pageIndex in 0 until totalPages) {
                    if (cancellationSignal?.isCanceled == true) {
                        withContext(Dispatchers.Main) { callback?.onWriteCancelled() }
                        return@launch
                    }
                    if (!containsPage(pages, pageIndex)) continue

                    val excelPage = computedPages.getOrNull(pageIndex) ?: continue
                    val page = pdfDocument.startPage(pageIndex)
                    val canvas = page.canvas

                    // Top sheet & workbook title
                    val sheetLabel = if (excelPage.isContinuation) {
                        "${excelPage.sheetName} (cont.)"
                    } else {
                        excelPage.sheetName
                    }
                    canvas.drawText(cleanDocTitle, geometry.leftPt, geometry.topPt + 11f, titlePaint)
                    canvas.drawText(
                        sheetLabel,
                        geometry.pageWidthPt - geometry.rightPt,
                        geometry.topPt + 11f,
                        subtitlePaint
                    )

                    val colCount = excelPage.colWidths.size
                    val cellPadH = if (colCount > 8) 3f else 4.5f
                    val cellPadV = if (colCount > 8) 3f else 4f
                    var cursorY = geometry.topPt + 22f

                    // Draw header row
                    cursorY = drawTableRow(
                        canvas = canvas,
                        row = excelPage.headerRow,
                        colWidths = excelPage.colWidths,
                        startX = geometry.leftPt,
                        startY = cursorY,
                        cellPadH = cellPadH,
                        cellPadV = cellPadV,
                        bgPaint = headerBgPaint,
                        borderPaint = borderPaint
                    )

                    // Draw data rows
                    for (dataRow in excelPage.dataRows) {
                        val bgPaint = if (dataRow.zebraIndex % 2 == 1) zebraBgPaint else whiteBgPaint
                        cursorY = drawTableRow(
                            canvas = canvas,
                            row = dataRow,
                            colWidths = excelPage.colWidths,
                            startX = geometry.leftPt,
                            startY = cursorY,
                            cellPadH = cellPadH,
                            cellPadV = cellPadV,
                            bgPaint = bgPaint,
                            borderPaint = borderPaint
                        )
                    }

                    // Page footer
                    val footerY = geometry.pageHeightPt - geometry.bottomPt + 12f
                    canvas.drawText(
                        "Page ${pageIndex + 1} of $totalPages",
                        geometry.pageWidthPt - geometry.rightPt,
                        footerY,
                        footerPaint
                    )

                    pdfDocument.finishPage(page)
                }

                output = FileOutputStream(destination.fileDescriptor)
                pdfDocument.writeTo(output)
                val writtenRanges = buildWrittenRanges(pages, totalPages)
                withContext(Dispatchers.Main) {
                    callback?.onWriteFinished(writtenRanges)
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    callback?.onWriteFailed(e.message ?: "Failed to render spreadsheet")
                }
            } finally {
                try { output?.close() } catch (_: Exception) {}
                try { pdfDocument?.close() } catch (_: Exception) {}
            }
        }

        activeJob = job
        cancellationSignal?.setOnCancelListener { job.cancel() }
    }

    private fun drawTableRow(
        canvas: Canvas,
        row: MeasuredRow,
        colWidths: List<Float>,
        startX: Float,
        startY: Float,
        cellPadH: Float,
        cellPadV: Float,
        bgPaint: Paint,
        borderPaint: Paint
    ): Float {
        val totalWidth = colWidths.sum()
        val rowRect = RectF(startX, startY, startX + totalWidth, startY + row.heightPt)
        canvas.drawRect(rowRect, bgPaint)

        var x = startX
        for (c in colWidths.indices) {
            val w = colWidths[c]
            val cellRect = RectF(x, startY, x + w, startY + row.heightPt)
            canvas.drawRect(cellRect, borderPaint)

            val layout = row.cellLayouts.getOrNull(c)
            if (layout != null) {
                canvas.save()
                canvas.clipRect(
                    Rect(
                        (x + 0.5f).roundToInt(),
                        (startY + 0.5f).roundToInt(),
                        (x + w - 0.5f).roundToInt(),
                        (startY + row.heightPt - 0.5f).roundToInt()
                    )
                )
                canvas.translate(x + cellPadH, startY + cellPadV)
                layout.draw(canvas)
                canvas.restore()
            }
            x += w
        }
        return startY + row.heightPt
    }
}
