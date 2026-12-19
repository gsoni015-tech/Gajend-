package com.example.pdf.render

import android.content.ComponentCallbacks2
import android.graphics.Bitmap
import android.util.LruCache
import java.lang.ref.WeakReference
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList

/**
 * High-performance double-buffered memory cache for PDF page bitmaps and aspect ratios.
 * Uses bounded runtime memory limits and system memory trim callbacks to prevent OutOfMemoryError
 * while preserving smooth scrolling cache hits.
 */
class PdfPageCache(
    config: PdfRenderConfig = PdfRenderConfig()
) {
    // Determine dynamic cache capacity based on actual runtime heap size with strict upper caps
    private val maxMemoryKb = (Runtime.getRuntime().maxMemory() / 1024).toInt()
    private val highResCacheSizeKb = (maxMemoryKb * config.maxMemoryHeapRatio).toInt()
        .coerceIn(8 * 1024, 24 * 1024)
    private val lowResCacheSizeKb = (highResCacheSizeKb / 6)
        .coerceIn(2 * 1024, 4 * 1024)

    // Full HD resolution bitmap cache for active and nearby pages
    private val highResCache = object : LruCache<Int, Bitmap>(highResCacheSizeKb) {
        override fun sizeOf(key: Int, bitmap: Bitmap): Int {
            return (bitmap.byteCount / 1024).coerceAtLeast(1)
        }

        override fun entryRemoved(evicted: Boolean, key: Int?, oldValue: Bitmap?, newValue: Bitmap?) {
            // Let GC reclaim memory smoothly without manual recycle to avoid Race Conditions with Compose Image drawing
        }
    }

    // Low resolution fast-rendering thumbnails for instant display during fast flings
    private val lowResCache = object : LruCache<Int, Bitmap>(lowResCacheSizeKb) {
        override fun sizeOf(key: Int, bitmap: Bitmap): Int {
            return (bitmap.byteCount / 1024).coerceAtLeast(1)
        }
    }

    // Cached page aspect ratios (width / height) to completely prevent LazyColumn layout shifts
    private val aspectRatios = ConcurrentHashMap<Int, Float>()

    init {
        activeCaches.add(WeakReference(this))
    }

    fun getHighRes(pageIndex: Int): Bitmap? {
        return highResCache.get(pageIndex)
    }

    fun putHighRes(pageIndex: Int, bitmap: Bitmap) {
        highResCache.put(pageIndex, bitmap)
    }

    fun getLowRes(pageIndex: Int): Bitmap? {
        return lowResCache.get(pageIndex)
    }

    fun putLowRes(pageIndex: Int, bitmap: Bitmap) {
        lowResCache.put(pageIndex, bitmap)
    }

    fun getAspectRatio(pageIndex: Int): Float {
        return aspectRatios[pageIndex] ?: 0.707f // Fallback to standard A4 ratio until measured
    }

    fun setAspectRatio(pageIndex: Int, ratio: Float) {
        aspectRatios[pageIndex] = ratio
    }

    @Suppress("DEPRECATION")
    fun trimMemory(level: Int) {
        when {
            level >= ComponentCallbacks2.TRIM_MEMORY_BACKGROUND ||
                level == ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL ||
                level == ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW -> {
                highResCache.evictAll()
                lowResCache.evictAll()
            }
            level >= ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN ||
                level == ComponentCallbacks2.TRIM_MEMORY_RUNNING_MODERATE -> {
                highResCache.trimToSize(highResCacheSizeKb / 2)
                lowResCache.trimToSize(lowResCacheSizeKb / 2)
            }
        }
    }

    fun trimHalf() {
        highResCache.trimToSize((highResCache.size() / 2).coerceAtLeast(0))
        lowResCache.trimToSize((lowResCache.size() / 2).coerceAtLeast(0))
    }

    fun clear() {
        highResCache.evictAll()
        lowResCache.evictAll()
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
