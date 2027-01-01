package com.example.pdf

import androidx.compose.ui.graphics.Color
import java.io.File

data class DrawingPoint(
    val x: Float,
    val y: Float
)

data class DrawingStroke(
    val points: List<DrawingPoint>,
    val color: Long,
    val strokeWidth: Float,
    val isHighlighter: Boolean = false
)

data class TextAnnotation(
    val id: String,
    val text: String,
    val xPercent: Float,
    val yPercent: Float,
    val color: Long,
    val fontSizePt: Float = 16f,
    val backgroundColor: Long? = null,
    val isBold: Boolean = false,
    val isItalic: Boolean = false,
    val fontFamilyId: String = "DEFAULT"
)

data class SignatureAnnotation(
    val id: String,
    val strokes: List<DrawingStroke>,
    val xPercent: Float,
    val yPercent: Float,
    val scale: Float = 1.0f
)

enum class StampType(val title: String, val color: Long) {
    APPROVED("APPROVED", 0xFF16A34A),
    REJECTED("REJECTED", 0xFFDC2626),
    CONFIDENTIAL("CONFIDENTIAL", 0xFF9333EA),
    DRAFT("DRAFT", 0xFF4B5563),
    URGENT("URGENT", 0xFFEA580C),
    OFFICIAL("OFFICIAL SEAL", 0xFF1E3A8A),
    VERIFIED("VERIFIED", 0xFF0D9488),
    CUSTOM("CUSTOM", 0xFF1F2937)
}

data class StampAnnotation(
    val id: String,
    val stampType: StampType,
    val customText: String = "",
    val xPercent: Float,
    val yPercent: Float,
    val rotationAngle: Float = -15f,
    val scale: Float = 1.0f
)

data class WatermarkConfig(
    val text: String,
    val color: Long = 0xFF9CA3AF,
    val opacity: Float = 0.25f,
    val angle: Float = -45f,
    val applyToAllPages: Boolean = true
)

data class InlineTextEdit(
    val id: String,
    val pageIndex: Int,
    val origLeft: Float,
    val origTop: Float,
    val origRight: Float,
    val origBottom: Float,
    val maxLineRight: Float = 0.96f,
    val originalLineText: String,
    val editedLineText: String,
    val backgroundColorArgb: Int = 0xFFFFFFFF.toInt(),
    val textColorArgb: Int = 0xFF111827.toInt(),
    val isBold: Boolean = false,
    val renderAsKrutiDev: Boolean = false,
    val coverRightBound: Float = origRight,
    val coverBottomBound: Float = origBottom
)

data class PageEditState(
    val pageId: String,
    val originalPageIndex: Int,
    val rotationDegrees: Int = 0,
    val strokes: List<DrawingStroke> = emptyList(),
    val textAnnotations: List<TextAnnotation> = emptyList(),
    val inlineTextEdits: List<InlineTextEdit> = emptyList(),
    val signatureAnnotations: List<SignatureAnnotation> = emptyList(),
    val stampAnnotations: List<StampAnnotation> = emptyList(),
    val watermark: WatermarkConfig? = null
)
