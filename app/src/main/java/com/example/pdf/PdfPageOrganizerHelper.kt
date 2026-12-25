package com.example.pdf

import android.content.Context
import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.multipdf.PDFMergerUtility
import com.tom_roush.pdfbox.pdmodel.PDDocument
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

data class OrganizerPageItem(
    val id: Long,
    val originalPageIndex: Int,
    val addedRotationDegrees: Int = 0
)

/**
 * Memory-safe PdfBox-Android helper for lossless PDF page reordering, rotation, deletion,
 * and multi-PDF merging without rasterizing vector text.
 */
object PdfPageOrganizerHelper {
    @Volatile
    private var pdfBoxInitialized = false
    private val initLock = Any()

    private fun ensurePdfBoxInitialized(context: Context) {
        if (pdfBoxInitialized) return
        synchronized(initLock) {
            if (!pdfBoxInitialized) {
                PDFBoxResourceLoader.init(context.applicationContext)
                pdfBoxInitialized = true
            }
        }
    }

    suspend fun getPageCount(sourceFile: File): Int = withContext(Dispatchers.IO) {
        var pfd: ParcelFileDescriptor? = null
        var renderer: PdfRenderer? = null
        try {
            pfd = ParcelFileDescriptor.open(sourceFile, ParcelFileDescriptor.MODE_READ_ONLY)
            renderer = PdfRenderer(pfd)
            renderer.pageCount
        } catch (_: Exception) {
            0
        } finally {
            try { renderer?.close() } catch (_: Exception) {}
            try { pfd?.close() } catch (_: Exception) {}
        }
    }

    suspend fun renderPageThumbnail(
        sourceFile: File,
        pageIndex: Int,
        maxWidthPx: Int = 280
    ): Bitmap? = withContext(Dispatchers.IO) {
        var pfd: ParcelFileDescriptor? = null
        var renderer: PdfRenderer? = null
        var page: PdfRenderer.Page? = null
        try {
            pfd = ParcelFileDescriptor.open(sourceFile, ParcelFileDescriptor.MODE_READ_ONLY)
            renderer = PdfRenderer(pfd)
            if (pageIndex !in 0 until renderer.pageCount) return@withContext null
            page = renderer.openPage(pageIndex)
            val scale = maxWidthPx.toFloat() / page.width.coerceAtLeast(1)
            val width = (page.width * scale).toInt().coerceAtLeast(1)
            val height = (page.height * scale).toInt().coerceAtLeast(1)
            val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            bitmap.eraseColor(android.graphics.Color.WHITE)
            page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
            bitmap
        } catch (_: Exception) {
            null
        } finally {
            try { page?.close() } catch (_: Exception) {}
            try { renderer?.close() } catch (_: Exception) {}
            try { pfd?.close() } catch (_: Exception) {}
        }
    }

    suspend fun saveOrganizedPdf(
        context: Context,
        sourceFile: File,
        pages: List<OrganizerPageItem>,
        outputFile: File
    ): Boolean = withContext(Dispatchers.IO) {
        if (pages.isEmpty() || !sourceFile.exists()) return@withContext false
        ensurePdfBoxInitialized(context)
        var sourceDoc: PDDocument? = null
        var outputDoc: PDDocument? = null
        try {
            outputFile.parentFile?.mkdirs()
            sourceDoc = PDDocument.load(sourceFile, MemoryUsageSetting.setupTempFileOnly())
            outputDoc = PDDocument(MemoryUsageSetting.setupTempFileOnly())
            val sourceCount = sourceDoc.numberOfPages

            for (item in pages) {
                if (item.originalPageIndex !in 0 until sourceCount) continue
                val imported = outputDoc.importPage(sourceDoc.getPage(item.originalPageIndex))
                val baseRotation = imported.rotation
                val normalized = ((baseRotation + item.addedRotationDegrees) % 360 + 360) % 360
                imported.rotation = normalized
            }

            if (outputDoc.numberOfPages == 0) return@withContext false
            FileOutputStream(outputFile).use { out ->
                outputDoc.save(out)
            }
            outputFile.exists() && outputFile.length() > 0L
        } catch (e: Exception) {
            e.printStackTrace()
            try { if (outputFile.exists()) outputFile.delete() } catch (_: Exception) {}
            false
        } finally {
            try { outputDoc?.close() } catch (_: Exception) {}
            try { sourceDoc?.close() } catch (_: Exception) {}
        }
    }

    suspend fun mergePdfsLossless(
        context: Context,
        pdfFiles: List<File>,
        outputFile: File
    ): Boolean = withContext(Dispatchers.IO) {
        val validFiles = pdfFiles.filter { it.exists() && it.length() > 0L }
        if (validFiles.size < 2) return@withContext false
        ensurePdfBoxInitialized(context)
        try {
            outputFile.parentFile?.mkdirs()
            val merger = PDFMergerUtility().apply {
                destinationFileName = outputFile.absolutePath
            }
            validFiles.forEach { file -> merger.addSource(file) }
            merger.mergeDocuments(MemoryUsageSetting.setupTempFileOnly())
            outputFile.exists() && outputFile.length() > 0L
        } catch (e: Exception) {
            e.printStackTrace()
            // Fallback to PdfRenderer bitmap merger for non-standard PDFs
            PdfToolsHelper.mergePdfs(validFiles, outputFile)
        }
    }

    suspend fun splitPdfByPagesLossless(
        context: Context,
        sourceFile: File,
        oneBasedPages: List<Int>,
        outputFile: File
    ): Pair<Boolean, Boolean> = withContext(Dispatchers.IO) {
        // Returns Pair(success, usedFallback)
        if (oneBasedPages.isEmpty() || !sourceFile.exists()) return@withContext false to false
        ensurePdfBoxInitialized(context)
        var sourceDoc: PDDocument? = null
        var outputDoc: PDDocument? = null
        try {
            outputFile.parentFile?.mkdirs()
            sourceDoc = PDDocument.load(sourceFile, MemoryUsageSetting.setupTempFileOnly())
            outputDoc = PDDocument(MemoryUsageSetting.setupTempFileOnly())
            val sourceCount = sourceDoc.numberOfPages

            for (oneBased in oneBasedPages) {
                val index = oneBased - 1
                if (index !in 0 until sourceCount) continue
                outputDoc.importPage(sourceDoc.getPage(index))
            }

            if (outputDoc.numberOfPages == 0) return@withContext false to false
            FileOutputStream(outputFile).use { out ->
                outputDoc.save(out)
            }
            val ok = outputFile.exists() && outputFile.length() > 0L
            ok to false
        } catch (e: Exception) {
            e.printStackTrace()
            try { if (outputFile.exists()) outputFile.delete() } catch (_: Exception) {}
            // Safe fallback for contiguous range on malformed PDFs
            val minP = oneBasedPages.minOrNull() ?: return@withContext false to false
            val maxP = oneBasedPages.maxOrNull() ?: return@withContext false to false
            val isContiguous = oneBasedPages == (minP..maxP).toList()
            if (isContiguous) {
                val fallbackOk = PdfToolsHelper.splitPdf(sourceFile, minP, maxP, outputFile)
                fallbackOk to fallbackOk
            } else {
                false to false
            }
        } finally {
            try { outputDoc?.close() } catch (_: Exception) {}
            try { sourceDoc?.close() } catch (_: Exception) {}
        }
    }

    suspend fun splitPdfIntoSeparateFiles(
        context: Context,
        sourceFile: File,
        groups: List<SplitRangeGroup>,
        outputDir: File,
        baseName: String
    ): Pair<List<File>, Boolean> = withContext(Dispatchers.IO) {
        if (groups.isEmpty() || !sourceFile.exists()) return@withContext emptyList<File>() to false
        ensurePdfBoxInitialized(context)
        val created = mutableListOf<File>()
        var usedFallback = false
        var sourceDoc: PDDocument? = null
        try {
            outputDir.mkdirs()
            val cleanBase = baseName.replace(Regex("[^a-zA-Z0-9_\\- ]"), "_").trim().ifEmpty { "Split" }
            sourceDoc = PDDocument.load(sourceFile, MemoryUsageSetting.setupTempFileOnly())
            val sourceCount = sourceDoc.numberOfPages

            for (group in groups) {
                val outFile = buildUniqueOutputFile(outputDir, "${cleanBase}_${group.label}.pdf")
                var outputDoc: PDDocument? = null
                try {
                    outputDoc = PDDocument(MemoryUsageSetting.setupTempFileOnly())
                    val safeStart = (group.startPage - 1).coerceIn(0, (sourceCount - 1).coerceAtLeast(0))
                    val safeEnd = (group.endPage - 1).coerceIn(safeStart, (sourceCount - 1).coerceAtLeast(0))
                    for (idx in safeStart..safeEnd) {
                        outputDoc.importPage(sourceDoc.getPage(idx))
                    }
                    if (outputDoc.numberOfPages > 0) {
                        FileOutputStream(outFile).use { out -> outputDoc.save(out) }
                        if (outFile.exists() && outFile.length() > 0L) {
                            created.add(outFile)
                        }
                    }
                } finally {
                    try { outputDoc?.close() } catch (_: Exception) {}
                }
            }
            created to usedFallback
        } catch (e: Exception) {
            e.printStackTrace()
            // Clean partial failure and try legacy fallback per range
            created.forEach { try { it.delete() } catch (_: Exception) {} }
            val fallbackFiles = mutableListOf<File>()
            val cleanBase = baseName.replace(Regex("[^a-zA-Z0-9_\\- ]"), "_").trim().ifEmpty { "Split" }
            for (group in groups) {
                val outFile = buildUniqueOutputFile(outputDir, "${cleanBase}_${group.label}.pdf")
                if (PdfToolsHelper.splitPdf(sourceFile, group.startPage, group.endPage, outFile)) {
                    fallbackFiles.add(outFile)
                    usedFallback = true
                }
            }
            fallbackFiles to usedFallback
        } finally {
            try { sourceDoc?.close() } catch (_: Exception) {}
        }
    }

    private fun buildUniqueOutputFile(dir: File, desiredName: String): File {
        var candidate = File(dir, desiredName)
        if (!candidate.exists()) return candidate
        val stem = desiredName.substringBeforeLast(".")
        val ext = desiredName.substringAfterLast(".", "pdf")
        var counter = 2
        while (candidate.exists()) {
            candidate = File(dir, "${stem}_$counter.$ext")
            counter++
        }
        return candidate
    }
}

