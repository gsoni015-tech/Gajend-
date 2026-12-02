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
    val scaleFactor: Float = 1.85f,        // Crisp HD rendering with fast native rasterization
    val maxDimensionPx: Int = 2048,        // Caps huge scanned PDF pages to prevent GC pauses/OOM
    val prefetchWindow: Int = 4,           // ±4 pages ahead/behind active viewport
    val maxMemoryHeapRatio: Float = 0.28f, // Up to 28% of app heap for multi-page LRU cache
    val lowResScaleFactor: Float = 0.45f,  // Fast preview for zero-stutter rapid flings
    val lowResMaxDimensionPx: Int = 560    // Caps preview size for instant ~15ms render
)
