package com.example.pdf.render

import android.graphics.Bitmap
import androidx.compose.runtime.Immutable
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

@Immutable
data class TileKey(
    val pageIndex: Int,
    val zoomBucket: Int, // 2 = 2x, 3 = 3x, 4 = 4x, 6 = 6x
    val col: Int,
    val row: Int
)

@Immutable
data class PdfTileDescriptor(
    val key: TileKey,
    val normLeft: Float,
    val normTop: Float,
    val normRight: Float,
    val normBottom: Float,
    val gridCols: Int,
    val gridRows: Int
)

@Immutable
data class RenderedPdfTile(
    val descriptor: PdfTileDescriptor,
    val bitmap: Bitmap
)

/**
 * Pure JVM geometry & prioritization helpers for viewport-clipped PDF tile rendering.
 * Enables razor-sharp deep zoom (2x - 6x) without raising full-page bitmap allocations.
 */
object PdfTileMath {
    const val DEFAULT_TILE_SIZE_PX = 512
    const val TILE_ACTIVATION_SCALE = 1.45f

    /**
     * Quantizes continuous pinch-zoom scales into discrete buckets so minor
     * pinch jitters never thrash tile re-rasterization.
     */
    fun resolveZoomBucket(scale: Float): Int = when {
        scale < TILE_ACTIVATION_SCALE -> 1
        scale < 2.4f -> 2
        scale < 3.4f -> 3
        scale < 4.8f -> 4
        else -> 6
    }

    /**
     * Computes tile grid dimensions for a given zoom bucket.
     * Higher buckets split the page into more tiles so each 512x512 tile covers
     * a smaller normalized region of the PDF page, multiplying effective DPI.
     */
    fun gridDimensionsForBucket(zoomBucket: Int, aspectRatio: Float): Pair<Int, Int> {
        if (zoomBucket <= 1) return 1 to 1
        val safeRatio = aspectRatio.coerceIn(0.35f, 3.0f)
        val base = when {
            zoomBucket >= 6 -> 6
            zoomBucket >= 4 -> 4
            zoomBucket >= 3 -> 3
            else -> 2
        }
        return if (safeRatio >= 1f) {
            val cols = base
            val rows = max(1, ceil(base / safeRatio).toInt())
            cols to rows
        } else {
            val rows = base
            val cols = max(1, ceil(base * safeRatio).toInt())
            cols to rows
        }
    }

    /**
     * Returns only tiles intersecting the normalized visible rectangle [0..1]
     * ordered center-outward so the user's focal reading region sharpens first.
     */
    fun computeVisibleTiles(
        pageIndex: Int,
        zoomBucket: Int,
        aspectRatio: Float,
        visibleLeft: Float = 0f,
        visibleTop: Float = 0f,
        visibleRight: Float = 1f,
        visibleBottom: Float = 1f,
        maxTiles: Int = 16
    ): List<PdfTileDescriptor> {
        if (zoomBucket <= 1) return emptyList()
        val (cols, rows) = gridDimensionsForBucket(zoomBucket, aspectRatio)
        val clampedL = visibleLeft.coerceIn(0f, 1f)
        val clampedT = visibleTop.coerceIn(0f, 1f)
        val clampedR = visibleRight.coerceIn(clampedL, 1f)
        val clampedB = visibleBottom.coerceIn(clampedT, 1f)

        val startCol = floor(clampedL * cols).toInt().coerceIn(0, cols - 1)
        val endCol = min(cols - 1, max(startCol, ceil(clampedR * cols).toInt() - 1))
        val startRow = floor(clampedT * rows).toInt().coerceIn(0, rows - 1)
        val endRow = min(rows - 1, max(startRow, ceil(clampedB * rows).toInt() - 1))

        val centerX = (clampedL + clampedR) * 0.5f
        val centerY = (clampedT + clampedB) * 0.5f

        val result = ArrayList<PdfTileDescriptor>((endCol - startCol + 1) * (endRow - startRow + 1))
        for (row in startRow..endRow) {
            val nTop = row.toFloat() / rows
            val nBottom = (row + 1).toFloat() / rows
            for (col in startCol..endCol) {
                val nLeft = col.toFloat() / cols
                val nRight = (col + 1).toFloat() / cols
                result.add(
                    PdfTileDescriptor(
                        key = TileKey(pageIndex, zoomBucket, col, row),
                        normLeft = nLeft,
                        normTop = nTop,
                        normRight = nRight,
                        normBottom = nBottom,
                        gridCols = cols,
                        gridRows = rows
                    )
                )
            }
        }

        return result
            .sortedBy { tile ->
                val tx = (tile.normLeft + tile.normRight) * 0.5f
                val ty = (tile.normTop + tile.normBottom) * 0.5f
                hypot((tx - centerX).toDouble(), (ty - centerY).toDouble())
            }
            .take(maxTiles.coerceAtLeast(1))
    }

    /**
     * Computes actual pixel dimensions for a tile preserving page aspect ratio
     * while capping the peak side at [maxTileSizePx].
     */
    fun computeTileBitmapSize(
        pageWidth: Int,
        pageHeight: Int,
        descriptor: PdfTileDescriptor,
        maxTileSizePx: Int = DEFAULT_TILE_SIZE_PX
    ): Pair<Int, Int> {
        val regionW = ((descriptor.normRight - descriptor.normLeft) * pageWidth.coerceAtLeast(1)).coerceAtLeast(1f)
        val regionH = ((descriptor.normBottom - descriptor.normTop) * pageHeight.coerceAtLeast(1)).coerceAtLeast(1f)
        val scale = maxTileSizePx.toFloat() / max(regionW, regionH)
        val outW = (regionW * scale).toInt().coerceIn(64, maxTileSizePx)
        val outH = (regionH * scale).toInt().coerceIn(64, maxTileSizePx)
        return outW to outH
    }
}
