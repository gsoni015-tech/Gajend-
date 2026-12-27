package com.example.pdf

/**
 * Pure JVM coordinate transform math mapping normalized UI viewport coordinates
 * (top-left origin, [0..1] x [0..1], oriented after page /Rotate) into ISO 32000
 * PDF user-space coordinates (bottom-left origin relative to CropBox/MediaBox).
 */
object PdfCoordinateMapper {

    data class PdfPoint(val x: Float, val y: Float)

    data class PdfBoxBounds(
        val lowerLeftX: Float,
        val lowerLeftY: Float,
        val width: Float,
        val height: Float
    )

    fun normalizeRotation(degrees: Int): Int {
        val mod = degrees % 360
        return if (mod < 0) mod + 360 else mod
    }

    /**
     * Effective visual page dimensions (width, height) after applying /Rotate.
     */
    fun displaySize(box: PdfBoxBounds, rotationDegrees: Int): Pair<Float, Float> {
        val rot = normalizeRotation(rotationDegrees)
        return if (rot == 90 || rot == 270) {
            box.height to box.width
        } else {
            box.width to box.height
        }
    }

    /**
     * Transforms a normalized UI point (0..1 top-left) on the visually oriented page
     * into PDF user-space coordinates (bottom-left origin).
     */
    fun normalizedToPdfPoint(
        normX: Float,
        normY: Float,
        box: PdfBoxBounds,
        rotationDegrees: Int
    ): PdfPoint {
        val nx = normX.coerceIn(0f, 1f)
        val ny = normY.coerceIn(0f, 1f)
        val rot = normalizeRotation(rotationDegrees)

        val (rawX, rawY) = when (rot) {
            90 -> {
                // Visual top-left corresponds to PDF bottom-left rotated 90° CW
                val x = (1f - ny) * box.width
                val y = (1f - nx) * box.height
                x to y
            }
            180 -> {
                val x = (1f - nx) * box.width
                val y = ny * box.height
                x to y
            }
            270 -> {
                val x = ny * box.width
                val y = nx * box.height
                x to y
            }
            else -> {
                val x = nx * box.width
                val y = (1f - ny) * box.height
                x to y
            }
        }

        return PdfPoint(
            x = box.lowerLeftX + rawX,
            y = box.lowerLeftY + rawY
        )
    }

    /**
     * Splits ARGB color Long (0xAARRGGBB) into PDF RGB floats [0f..1f].
     */
    fun argbToPdfRgb(argb: Long): FloatArray {
        val c = argb.toInt()
        val r = ((c shr 16) and 0xFF) / 255f
        val g = ((c shr 8) and 0xFF) / 255f
        val b = (c and 0xFF) / 255f
        return floatArrayOf(r, g, b)
    }

    /**
     * Returns true if text contains characters outside WinAnsiEncoding (e.g., Devanagari Hindi).
     */
    fun requiresUnicodeFont(text: String): Boolean {
        for (ch in text) {
            if (ch.code > 0xFF && ch !in '\u2013'..'\u2026') {
                return true
            }
        }
        return false
    }
}
