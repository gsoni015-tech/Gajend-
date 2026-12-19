package com.example.pdf.render

import android.graphics.Bitmap
import androidx.compose.runtime.Immutable

/**
 * Immutable representation of a single rendered PDF page to allow
 * Compose compiler to skip redundant recompositions during high refresh rate (120Hz) scrolling.
 */
@Immutable
data class PdfPageRenderState(
    val pageIndex: Int,
    val bitmap: Bitmap? = null,
    val previewBitmap: Bitmap? = null,
    val aspectRatio: Float = 0.707f, // Standard A4 (595 / 842) default to avoid layout jump
    val isLoading: Boolean = false,
    val isError: Boolean = false
)

/**
 * Immutable configuration for rendering quality, scaling, and prefetching.
 */
@Immutable
data class PdfRenderConfig(
    val scaleFactor: Float = 1.6f,         // Crisp HD rendering without oversized heap spikes
    val maxDimensionPx: Int = 1600,        // Caps huge scanned PDF pages to prevent GC pauses/OOM
    val prefetchWindow: Int = 2,           // ±2 pages ahead/behind active viewport
    val maxMemoryHeapRatio: Float = 0.14f, // Up to 14% of app heap (capped) for multi-page LRU cache
    val lowResScaleFactor: Float = 0.4f,   // Fast preview for zero-stutter rapid flings
    val lowResMaxDimensionPx: Int = 420    // Caps preview size for instant low-memory render
)
