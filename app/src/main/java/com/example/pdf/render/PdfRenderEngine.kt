package com.example.pdf.render

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.yield
import java.util.concurrent.atomic.AtomicInteger

/**
 * 120Hz Ultra-Smooth Asynchronous Background PDF Rendering Engine.
 *
 * Features:
 * - Offloads all decoding & native rasterization strictly to Dispatchers.IO
 * - Thread-safe Mutex serialization with visible-page priority over background prefetch
 * - Dimension capping to avoid massive scanned-PDF allocations & GC pauses
 * - Two-stage progressive preview -> HD rendering for rapid flings
 */
class PdfRenderEngine(
    private val renderer: PdfRenderer,
    val cache: PdfPageCache = PdfPageCache(),
    private val config: PdfRenderConfig = PdfRenderConfig()
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val rendererMutex = Mutex()
    private val activeDemandCount = AtomicInteger(0)
    private var prefetchJob: Job? = null

    val pageCount: Int
        get() = renderer.pageCount

    init {
        scope.launch {
            try {
                rendererMutex.withLock {
                    val count = renderer.pageCount
                    val initialScanCount = count.coerceAtMost(6)
                    for (idx in 0 until initialScanCount) {
                        val page = renderer.openPage(idx)
                        val ratio = if (page.height > 0) page.width.toFloat() / page.height.toFloat() else 0.707f
                        cache.setAspectRatio(idx, ratio)
                        page.close()
                    }
                }
            } catch (_: Exception) {
            }
        }
    }

    private fun computeBoundedSize(
        originalW: Int,
        originalH: Int,
        desiredScale: Float,
        maxDimensionPx: Int
    ): Pair<Int, Int> {
        val rawW = (originalW * desiredScale).coerceAtLeast(60f)
        val rawH = (originalH * desiredScale).coerceAtLeast(60f)
        val peak = maxOf(rawW, rawH)
        return if (peak > maxDimensionPx) {
            val clampRatio = maxDimensionPx.toFloat() / peak
            (rawW * clampRatio).toInt().coerceAtLeast(60) to (rawH * clampRatio).toInt().coerceAtLeast(60)
        } else {
            rawW.toInt().coerceAtLeast(60) to rawH.toInt().coerceAtLeast(60)
        }
    }

    /**
     * Ultra-fast low-res preview render (~15ms) so rapidly flung pages appear immediately
     * instead of showing blank spinners while HD rendering completes.
     */
    suspend fun getOrRenderQuickPreview(pageIndex: Int): Bitmap? = withContext(Dispatchers.IO) {
        if (pageIndex !in 0 until pageCount) return@withContext null

        cache.getHighRes(pageIndex)?.let { return@withContext it }
        cache.getLowRes(pageIndex)?.let { return@withContext it }

        activeDemandCount.incrementAndGet()
        try {
            rendererMutex.withLock {
                cache.getHighRes(pageIndex)?.let { return@withContext it }
                cache.getLowRes(pageIndex)?.let { return@withContext it }

                val page = renderer.openPage(pageIndex)
                val originalW = page.width
                val originalH = page.height
                val aspectRatio = if (originalH > 0) originalW.toFloat() / originalH.toFloat() else 0.707f
                cache.setAspectRatio(pageIndex, aspectRatio)

                val (targetW, targetH) = computeBoundedSize(
                    originalW = originalW,
                    originalH = originalH,
                    desiredScale = config.lowResScaleFactor,
                    maxDimensionPx = config.lowResMaxDimensionPx
                )

                val bitmap = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
                bitmap.eraseColor(Color.WHITE)
                page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                page.close()

                cache.putLowRes(pageIndex, bitmap)
                bitmap
            }
        } catch (_: Exception) {
            null
        } finally {
            activeDemandCount.decrementAndGet()
        }
    }

    /**
     * Renders a specific page at bounded HD resolution.
     * Visible page requests increment [activeDemandCount] so background prefetch yields immediately.
     */
    suspend fun getOrRenderPage(pageIndex: Int): Bitmap? = withContext(Dispatchers.IO) {
        if (pageIndex !in 0 until pageCount) return@withContext null

        cache.getHighRes(pageIndex)?.let { return@withContext it }

        activeDemandCount.incrementAndGet()
        try {
            rendererMutex.withLock {
                cache.getHighRes(pageIndex)?.let { return@withContext it }

                val page = renderer.openPage(pageIndex)
                val originalW = page.width
                val originalH = page.height
                val aspectRatio = if (originalH > 0) originalW.toFloat() / originalH.toFloat() else 0.707f
                cache.setAspectRatio(pageIndex, aspectRatio)

                val (targetW, targetH) = computeBoundedSize(
                    originalW = originalW,
                    originalH = originalH,
                    desiredScale = config.scaleFactor,
                    maxDimensionPx = config.maxDimensionPx
                )

                val bitmap = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
                bitmap.eraseColor(Color.WHITE)

                page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                page.close()

                cache.putHighRes(pageIndex, bitmap)
                bitmap
            }
        } catch (_: Exception) {
            null
        } finally {
            activeDemandCount.decrementAndGet()
        }
    }

    /**
     * Fast lightweight thumbnail rendering for the side drawer or bottom thumbnail strip.
     */
    suspend fun getOrRenderThumbnail(pageIndex: Int): Bitmap? = withContext(Dispatchers.IO) {
        if (pageIndex !in 0 until pageCount) return@withContext null

        cache.getLowRes(pageIndex)?.let { return@withContext it }
        cache.getHighRes(pageIndex)?.let { return@withContext it }

        try {
            rendererMutex.withLock {
                cache.getLowRes(pageIndex)?.let { return@withContext it }
                cache.getHighRes(pageIndex)?.let { return@withContext it }

                val page = renderer.openPage(pageIndex)
                val originalW = page.width
                val originalH = page.height
                val aspectRatio = if (originalH > 0) originalW.toFloat() / originalH.toFloat() else 0.707f
                cache.setAspectRatio(pageIndex, aspectRatio)

                val (targetW, targetH) = computeBoundedSize(
                    originalW = originalW,
                    originalH = originalH,
                    desiredScale = config.lowResScaleFactor,
                    maxDimensionPx = config.lowResMaxDimensionPx
                )

                val bitmap = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
                bitmap.eraseColor(Color.WHITE)

                page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                page.close()

                cache.putLowRes(pageIndex, bitmap)
                bitmap
            }
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Proactively prefetches pages around the visible range with a small settle debounce
     * and yields automatically whenever visible pages are waiting for the renderer.
     */
    fun prefetchSurroundingPages(visibleCenterIndex: Int) {
        prefetchJob?.cancel()
        prefetchJob = scope.launch {
            delay(75)
            val total = pageCount
            val window = config.prefetchWindow

            val prefetchList = ArrayList<Int>(window * 2)
            for (step in 1..window) {
                val next = visibleCenterIndex + step
                if (next in 0 until total) prefetchList.add(next)
            }
            for (step in 1..2.coerceAtMost(window)) {
                val prev = visibleCenterIndex - step
                if (prev in 0 until total) prefetchList.add(prev)
            }

            for (pageIndex in prefetchList) {
                while (activeDemandCount.get() > 0) {
                    delay(45)
                }
                yield()
                if (cache.getHighRes(pageIndex) == null) {
                    try {
                        rendererMutex.withLock {
                            if (cache.getHighRes(pageIndex) == null) {
                                val page = renderer.openPage(pageIndex)
                                val originalW = page.width
                                val originalH = page.height
                                val aspectRatio = if (originalH > 0) originalW.toFloat() / originalH.toFloat() else 0.707f
                                cache.setAspectRatio(pageIndex, aspectRatio)

                                val (targetW, targetH) = computeBoundedSize(
                                    originalW = originalW,
                                    originalH = originalH,
                                    desiredScale = config.scaleFactor,
                                    maxDimensionPx = config.maxDimensionPx
                                )

                                val bitmap = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
                                bitmap.eraseColor(Color.WHITE)

                                page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                                page.close()

                                cache.putHighRes(pageIndex, bitmap)
                            }
                        }
                    } catch (_: Exception) {
                    }
                }
            }
        }
    }

    fun close() {
        scope.cancel()
        cache.clear()
    }
}
