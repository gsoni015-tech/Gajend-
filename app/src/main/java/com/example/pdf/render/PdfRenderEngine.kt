package com.example.pdf.render

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.pdf.PdfRenderer
import android.graphics.pdf.RenderParams
import android.os.Build
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.yield
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/**
 * 120Hz Asynchronous PDF Rendering Engine with Viewport Tile Rendering & Bitmap Pooling.
 *
 * Priority hierarchy:
 * 1. Visible zoom tiles & active visible page HD renders
 * 2. Quick fling low-res previews
 * 3. Nearby page prefetch
 * 4. Background aspect-ratio pre-scan (up to 120 pages) to prevent mixed-orientation jumps
 */
class PdfRenderEngine(
    private val renderer: PdfRenderer,
    val cache: PdfPageCache = PdfPageCache(),
    private val config: PdfRenderConfig = PdfRenderConfig(),
    private val ownsRenderer: Boolean = false
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val rendererMutex = Mutex()
    private val activeDemandCount = AtomicInteger(0)
    private val isClosed = AtomicBoolean(false)
    private var prefetchJob: Job? = null

    val pageCount: Int
        get() = if (isClosed.get()) 0 else try { renderer.pageCount } catch (_: Exception) { 0 }

    init {
        // Measure page aspect ratios progressively without blocking visible renders.
        scope.launch {
            try {
                val total = pageCount
                val immediateCount = total.coerceAtMost(8)
                rendererMutex.withLock {
                    if (isClosed.get()) return@withLock
                    for (idx in 0 until immediateCount) {
                        if (isClosed.get()) break
                        measurePageAspectRatioLocked(idx)
                    }
                }
                // Background scan remaining pages (capped at 120 for instant open on huge books)
                val maxScan = total.coerceAtMost(MAX_ASPECT_SCAN_PAGES)
                for (idx in immediateCount until maxScan) {
                    if (isClosed.get()) break
                    while (activeDemandCount.get() > 0 && !isClosed.get()) {
                        delay(40)
                    }
                    yield()
                    if (cache.hasAspectRatio(idx)) continue
                    rendererMutex.withLock {
                        if (!isClosed.get() && !cache.hasAspectRatio(idx)) {
                            measurePageAspectRatioLocked(idx)
                        }
                    }
                }
            } catch (_: Exception) {
            }
        }
    }

    private fun measurePageAspectRatioLocked(pageIndex: Int) {
        var page: PdfRenderer.Page? = null
        try {
            page = renderer.openPage(pageIndex)
            val ratio = if (page.height > 0) page.width.toFloat() / page.height.toFloat() else 0.707f
            cache.setAspectRatio(pageIndex, ratio)
        } catch (_: Exception) {
        } finally {
            try { page?.close() } catch (_: Exception) {}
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

    private fun renderPageBitmapLocked(
        pageIndex: Int,
        desiredScale: Float,
        maxDimensionPx: Int
    ): Bitmap? {
        if (isClosed.get()) return null
        val page = renderer.openPage(pageIndex)
        return try {
            val originalW = page.width
            val originalH = page.height
            val aspectRatio = if (originalH > 0) originalW.toFloat() / originalH.toFloat() else 0.707f
            cache.setAspectRatio(pageIndex, aspectRatio)

            val (targetW, targetH) = computeBoundedSize(
                originalW = originalW,
                originalH = originalH,
                desiredScale = desiredScale,
                maxDimensionPx = maxDimensionPx
            )

            val bitmap = cache.bitmapPool.acquire(
                width = targetW,
                height = targetH,
                config = Bitmap.Config.ARGB_8888,
                clearColor = Color.WHITE
            )
            renderPageWithParams(page, bitmap, null)
            bitmap
        } catch (_: OutOfMemoryError) {
            cache.trimHalf()
            null
        } finally {
            try { page.close() } catch (_: Exception) {}
        }
    }

    private fun renderPageWithParams(
        page: PdfRenderer.Page,
        bitmap: Bitmap,
        matrix: Matrix?
    ) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM) {
            val renderParams = RenderParams.Builder(RenderParams.RENDER_MODE_FOR_DISPLAY)
                .setRenderFlags(
                    RenderParams.FLAG_RENDER_TEXT_ANNOTATIONS or
                        RenderParams.FLAG_RENDER_HIGHLIGHT_ANNOTATIONS
                )
                .build()
            page.render(bitmap, null, matrix, renderParams)
        } else {
            page.render(bitmap, null, matrix, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
        }
    }

    /**
     * Renders a razor-sharp viewport-clipped tile using a PdfRenderer transform matrix.
     * Each 512x512 tile occupies ~1 MB regardless of zoom depth (2x - 6x).
     */
    suspend fun getOrRenderTile(
        descriptor: PdfTileDescriptor,
        maxTileSizePx: Int = PdfTileMath.DEFAULT_TILE_SIZE_PX
    ): Bitmap? = withContext(Dispatchers.IO) {
        val key = descriptor.key
        if (isClosed.get() || key.pageIndex !in 0 until pageCount) return@withContext null

        cache.getTile(key)?.let { return@withContext it }

        activeDemandCount.incrementAndGet()
        try {
            currentCoroutineContext().ensureActive()
            rendererMutex.withLock {
                if (isClosed.get()) return@withContext null
                cache.getTile(key)?.let { return@withContext it }
                currentCoroutineContext().ensureActive()

                val page = renderer.openPage(key.pageIndex)
                try {
                    val pageW = page.width.coerceAtLeast(1)
                    val pageH = page.height.coerceAtLeast(1)
                    val ratio = pageW.toFloat() / pageH.toFloat()
                    cache.setAspectRatio(key.pageIndex, ratio)

                    val (tileW, tileH) = PdfTileMath.computeTileBitmapSize(
                        pageWidth = pageW,
                        pageHeight = pageH,
                        descriptor = descriptor,
                        maxTileSizePx = maxTileSizePx
                    )
                    val bitmap = cache.bitmapPool.acquire(
                        width = tileW,
                        height = tileH,
                        config = Bitmap.Config.ARGB_8888,
                        clearColor = Color.WHITE
                    )

                    val regionX = descriptor.normLeft * pageW
                    val regionY = descriptor.normTop * pageH
                    val regionW = ((descriptor.normRight - descriptor.normLeft) * pageW).coerceAtLeast(1f)
                    val regionH = ((descriptor.normBottom - descriptor.normTop) * pageH).coerceAtLeast(1f)
                    val matrix = Matrix().apply {
                        postTranslate(-regionX, -regionY)
                        postScale(tileW.toFloat() / regionW, tileH.toFloat() / regionH)
                    }
                    renderPageWithParams(page, bitmap, matrix)

                    if (!isClosed.get()) {
                        cache.putTile(key, bitmap)
                    }
                    bitmap
                } catch (_: OutOfMemoryError) {
                    cache.trimHalf()
                    null
                } finally {
                    try { page.close() } catch (_: Exception) {}
                }
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        } finally {
            activeDemandCount.decrementAndGet()
        }
    }

    suspend fun getOrRenderQuickPreview(pageIndex: Int): Bitmap? = withContext(Dispatchers.IO) {
        if (isClosed.get() || pageIndex !in 0 until pageCount) return@withContext null

        cache.getHighRes(pageIndex)?.let { return@withContext it }
        cache.getLowRes(pageIndex)?.let { return@withContext it }

        activeDemandCount.incrementAndGet()
        try {
            rendererMutex.withLock {
                if (isClosed.get()) return@withContext null
                cache.getHighRes(pageIndex)?.let { return@withContext it }
                cache.getLowRes(pageIndex)?.let { return@withContext it }

                val bitmap = renderPageBitmapLocked(
                    pageIndex = pageIndex,
                    desiredScale = config.lowResScaleFactor,
                    maxDimensionPx = config.lowResMaxDimensionPx
                ) ?: return@withContext null

                if (!isClosed.get()) {
                    cache.putLowRes(pageIndex, bitmap)
                }
                bitmap
            }
        } catch (_: Exception) {
            null
        } finally {
            activeDemandCount.decrementAndGet()
        }
    }

    suspend fun getOrRenderPage(pageIndex: Int): Bitmap? = withContext(Dispatchers.IO) {
        if (isClosed.get() || pageIndex !in 0 until pageCount) return@withContext null

        cache.getHighRes(pageIndex)?.let { return@withContext it }

        activeDemandCount.incrementAndGet()
        try {
            rendererMutex.withLock {
                if (isClosed.get()) return@withContext null
                cache.getHighRes(pageIndex)?.let { return@withContext it }

                val bitmap = renderPageBitmapLocked(
                    pageIndex = pageIndex,
                    desiredScale = config.scaleFactor,
                    maxDimensionPx = config.maxDimensionPx
                ) ?: return@withContext null

                if (!isClosed.get()) {
                    cache.putHighRes(pageIndex, bitmap)
                }
                bitmap
            }
        } catch (_: Exception) {
            null
        } finally {
            activeDemandCount.decrementAndGet()
        }
    }

    suspend fun getOrRenderThumbnail(pageIndex: Int): Bitmap? = withContext(Dispatchers.IO) {
        if (isClosed.get() || pageIndex !in 0 until pageCount) return@withContext null

        cache.getLowRes(pageIndex)?.let { return@withContext it }
        cache.getHighRes(pageIndex)?.let { return@withContext it }

        try {
            rendererMutex.withLock {
                if (isClosed.get()) return@withContext null
                cache.getLowRes(pageIndex)?.let { return@withContext it }
                cache.getHighRes(pageIndex)?.let { return@withContext it }

                val bitmap = renderPageBitmapLocked(
                    pageIndex = pageIndex,
                    desiredScale = config.lowResScaleFactor,
                    maxDimensionPx = config.lowResMaxDimensionPx
                ) ?: return@withContext null

                if (!isClosed.get()) {
                    cache.putLowRes(pageIndex, bitmap)
                }
                bitmap
            }
        } catch (_: Exception) {
            null
        }
    }

    fun prefetchSurroundingPages(visibleCenterIndex: Int) {
        if (isClosed.get()) return
        prefetchJob?.cancel()
        prefetchJob = scope.launch {
            delay(90)
            val total = pageCount
            val window = config.prefetchWindow

            val prefetchList = ArrayList<Int>(window * 2)
            for (step in 1..window) {
                val next = visibleCenterIndex + step
                if (next in 0 until total) prefetchList.add(next)
            }
            for (step in 1..1.coerceAtMost(window)) {
                val prev = visibleCenterIndex - step
                if (prev in 0 until total) prefetchList.add(prev)
            }

            for (pageIndex in prefetchList) {
                if (isClosed.get()) break
                while (activeDemandCount.get() > 0 && !isClosed.get()) {
                    delay(45)
                }
                yield()
                if (isClosed.get()) break
                if (cache.getHighRes(pageIndex) == null) {
                    try {
                        rendererMutex.withLock {
                            if (!isClosed.get() && cache.getHighRes(pageIndex) == null) {
                                val bitmap = renderPageBitmapLocked(
                                    pageIndex = pageIndex,
                                    desiredScale = config.scaleFactor,
                                    maxDimensionPx = config.maxDimensionPx
                                )
                                if (bitmap != null && !isClosed.get()) {
                                    cache.putHighRes(pageIndex, bitmap)
                                }
                            }
                        }
                    } catch (_: Exception) {
                    }
                }
            }
        }
    }

    fun close() {
        if (!isClosed.compareAndSet(false, true)) return
        prefetchJob?.cancel()
        scope.cancel()
        cache.clear()
        if (ownsRenderer) {
            try {
                renderer.close()
            } catch (_: Exception) {
            }
        }
    }

    companion object {
        private const val MAX_ASPECT_SCAN_PAGES = 120
    }
}
