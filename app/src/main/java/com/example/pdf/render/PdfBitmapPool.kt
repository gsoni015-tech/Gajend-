package com.example.pdf.render

import android.graphics.Bitmap
import android.graphics.Color
import java.util.ArrayDeque

/**
 * Bounded exact-size LIFO pool for reusable ARGB_8888 Bitmaps.
 *
 * Cuts GC pauses during rapid 120Hz scrolling and deep-zoom panning by reusing
 * backing allocations (especially 512x512 zoom tiles and page buffers) instead of
 * allocating and dropping multi-megabyte bitmaps on every frame.
 *
 * Callers must only return bitmaps that are no longer referenced by any active
 * Compose Image draw pass.
 */
class PdfBitmapPool(
    private val maxPoolBytes: Long = DEFAULT_MAX_POOL_BYTES
) {
    private data class BucketKey(
        val width: Int,
        val height: Int,
        val config: Bitmap.Config
    )

    private val lock = Any()
    private val buckets = HashMap<BucketKey, ArrayDeque<Bitmap>>()
    private var currentBytes: Long = 0L

    fun acquire(
        width: Int,
        height: Int,
        config: Bitmap.Config = Bitmap.Config.ARGB_8888,
        clearColor: Int? = Color.WHITE
    ): Bitmap {
        val safeW = width.coerceAtLeast(1)
        val safeH = height.coerceAtLeast(1)
        val key = BucketKey(safeW, safeH, config)
        var reused: Bitmap? = null

        synchronized(lock) {
            val deque = buckets[key]
            while (deque != null && deque.isNotEmpty()) {
                val candidate = deque.removeLast()
                val byteSize = candidate.allocationByteCount.toLong()
                currentBytes = (currentBytes - byteSize).coerceAtLeast(0L)
                if (!candidate.isRecycled && candidate.isMutable) {
                    reused = candidate
                    break
                }
            }
            if (deque != null && deque.isEmpty()) {
                buckets.remove(key)
            }
        }

        val bitmap = reused ?: Bitmap.createBitmap(safeW, safeH, config)
        if (clearColor != null) {
            bitmap.eraseColor(clearColor)
        }
        return bitmap
    }

    fun release(bitmap: Bitmap?) {
        if (bitmap == null || bitmap.isRecycled || !bitmap.isMutable) return
        val byteSize = bitmap.allocationByteCount.toLong()
        if (byteSize <= 0L || byteSize > maxPoolBytes / 2L) return

        val config = bitmap.config ?: return
        val key = BucketKey(bitmap.width, bitmap.height, config)
        synchronized(lock) {
            if (currentBytes + byteSize > maxPoolBytes) {
                evictOldestLocked(targetBytes = (maxPoolBytes - byteSize).coerceAtLeast(0L))
            }
            if (currentBytes + byteSize <= maxPoolBytes) {
                val deque = buckets.getOrPut(key) { ArrayDeque(4) }
                if (deque.size < MAX_BITMAPS_PER_BUCKET) {
                    deque.addLast(bitmap)
                    currentBytes += byteSize
                }
            }
        }
    }

    fun trimToRatio(ratio: Float) {
        val clamped = ratio.coerceIn(0f, 1f)
        synchronized(lock) {
            evictOldestLocked(targetBytes = (currentBytes * clamped).toLong())
        }
    }

    fun clear() {
        synchronized(lock) {
            buckets.clear()
            currentBytes = 0L
        }
    }

    fun stats(): PoolStats = synchronized(lock) {
        val count = buckets.values.sumOf { it.size }
        PoolStats(pooledCount = count, pooledBytes = currentBytes, maxBytes = maxPoolBytes)
    }

    private fun evictOldestLocked(targetBytes: Long) {
        val iterator = buckets.entries.iterator()
        while (currentBytes > targetBytes && iterator.hasNext()) {
            val deque = iterator.next().value
            while (currentBytes > targetBytes && deque.isNotEmpty()) {
                val dropped = deque.removeFirst()
                currentBytes = (currentBytes - dropped.allocationByteCount.toLong()).coerceAtLeast(0L)
            }
            if (deque.isEmpty()) {
                iterator.remove()
            }
        }
    }

    data class PoolStats(
        val pooledCount: Int,
        val pooledBytes: Long,
        val maxBytes: Long
    )

    companion object {
        const val DEFAULT_MAX_POOL_BYTES: Long = 16L * 1024L * 1024L // 16 MB
        private const val MAX_BITMAPS_PER_BUCKET = 6
    }
}
