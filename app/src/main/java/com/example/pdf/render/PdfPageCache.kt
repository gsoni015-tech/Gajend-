package com.example.pdf.render

import android.content.ComponentCallbacks2
import android.graphics.Bitmap
import android.util.LruCache
import java.lang.ref.WeakReference
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList

/**
 * High-performance multi-tier memory cache for PDF page bitmaps, zoom tiles, and aspect ratios.
 *
 * Tiers:
 * - High-res page cache (base 120Hz scrolling layer)
 * - Low-res quick preview cache (instant fling placeholders)
 * - Zoom tile cache (razor-sharp 2x-6x viewport regions)
 * - Bounded LIFO BitmapPool for zero-GC tile/buffer reuse
 */
class PdfPageCache(
    config: PdfRenderConfig = PdfRenderConfig()
) {
    private val maxMemoryKb = (Runtime.getRuntime().maxMemory() / 1024).toInt()
    private val highResCacheSizeKb = (maxMemoryKb * config.maxMemoryHeapRatio).toInt()
        .coerceIn(8 * 1024, 24 * 1024)
    private val lowResCacheSizeKb = (highResCacheSizeKb / 6)
        .coerceIn(2 * 1024, 4 * 1024)
    private val tileCacheSizeKb = (maxMemoryKb * 0.10f).toInt()
        .coerceIn(8 * 1024, 20 * 1024)

    val bitmapPool: PdfBitmapPool = PdfBitmapPool(
        maxPoolBytes = (maxMemoryKb.toLong() * 1024L * 0.08).toLong()
            .coerceIn(6L * 1024L * 1024L, 18L * 1024L * 1024L)
    )

    private val highResCache = object : LruCache<Int, Bitmap>(highResCacheSizeKb) {
        override fun sizeOf(key: Int, bitmap: Bitmap): Int {
            return (bitmap.byteCount / 1024).coerceAtLeast(1)
        }

        override fun entryRemoved(evicted: Boolean, key: Int?, oldValue: Bitmap?, newValue: Bitmap?) {
            // Do NOT recycle immediately: Compose may still hold the bitmap reference in a draw frame.
        }
    }

    private val lowResCache = object : LruCache<Int, Bitmap>(lowResCacheSizeKb) {
        override fun sizeOf(key: Int, bitmap: Bitmap): Int {
            return (bitmap.byteCount / 1024).coerceAtLeast(1)
        }
    }

    private val tileCache = object : LruCache<TileKey, Bitmap>(tileCacheSizeKb) {
        override fun sizeOf(key: TileKey, bitmap: Bitmap): Int {
            return (bitmap.byteCount / 1024).coerceAtLeast(1)
        }
    }

    // Cached page aspect ratios (width / height) to completely prevent LazyColumn layout shifts
    private val aspectRatios = ConcurrentHashMap<Int, Float>()

    init {
        activeCaches.add(WeakReference(this))
    }

    fun getHighRes(pageIndex: Int): Bitmap? = highResCache.get(pageIndex)

    fun putHighRes(pageIndex: Int, bitmap: Bitmap) {
        highResCache.put(pageIndex, bitmap)
    }

    fun getLowRes(pageIndex: Int): Bitmap? = lowResCache.get(pageIndex)

    fun putLowRes(pageIndex: Int, bitmap: Bitmap) {
        lowResCache.put(pageIndex, bitmap)
    }

    fun getTile(key: TileKey): Bitmap? = tileCache.get(key)

    fun putTile(key: TileKey, bitmap: Bitmap) {
        tileCache.put(key, bitmap)
    }

    fun evictTilesForOtherPages(activePageIndex: Int) {
        val snapshot = tileCache.snapshot()
        for (entry in snapshot.entries) {
            if (entry.key.pageIndex != activePageIndex) {
                tileCache.remove(entry.key)
            }
        }
    }

    fun getAspectRatio(pageIndex: Int): Float {
        return aspectRatios[pageIndex] ?: 0.707f
    }

    fun setAspectRatio(pageIndex: Int, ratio: Float) {
        aspectRatios[pageIndex] = ratio
    }

    fun hasAspectRatio(pageIndex: Int): Boolean = aspectRatios.containsKey(pageIndex)

    @Suppress("DEPRECATION")
    fun trimMemory(level: Int) {
        when {
            level >= ComponentCallbacks2.TRIM_MEMORY_BACKGROUND ||
                level == ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL ||
                level == ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW -> {
                highResCache.evictAll()
                lowResCache.evictAll()
                tileCache.evictAll()
                bitmapPool.clear()
            }
            level >= ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN ||
                level == ComponentCallbacks2.TRIM_MEMORY_RUNNING_MODERATE -> {
                highResCache.trimToSize(highResCacheSizeKb / 2)
                lowResCache.trimToSize(lowResCacheSizeKb / 2)
                tileCache.trimToSize(tileCacheSizeKb / 2)
                bitmapPool.trimToRatio(0.4f)
            }
        }
    }

    fun trimHalf() {
        highResCache.trimToSize((highResCache.size() / 2).coerceAtLeast(0))
        lowResCache.trimToSize((lowResCache.size() / 2).coerceAtLeast(0))
        tileCache.trimToSize((tileCache.size() / 2).coerceAtLeast(0))
        bitmapPool.trimToRatio(0.25f)
    }

    fun clear() {
        highResCache.evictAll()
        lowResCache.evictAll()
        tileCache.evictAll()
        bitmapPool.clear()
        aspectRatios.clear()
        activeCaches.removeAll { ref ->
            val target = ref.get()
            target == null || target === this
        }
    }

    companion object {
        private val activeCaches = CopyOnWriteArrayList<WeakReference<PdfPageCache>>()

        fun trimAll(level: Int) {
            val stale = mutableListOf<WeakReference<PdfPageCache>>()
            for (ref in activeCaches) {
                val cache = ref.get()
                if (cache == null) {
                    stale.add(ref)
                } else {
                    cache.trimMemory(level)
                }
            }
            if (stale.isNotEmpty()) {
                activeCaches.removeAll(stale.toSet())
            }
        }
    }
}
