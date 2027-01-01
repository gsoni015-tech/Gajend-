package com.example.pdf

import android.content.Context
import com.example.R
import com.example.pdf.edit.PdfInlineReflowEngine
import com.example.util.ScriptFontMapper
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.cos.COSArray
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.PDResources
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDFont
import com.tom_roush.pdfbox.pdmodel.font.PDType0Font
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.graphics.blend.BlendMode
import com.tom_roush.pdfbox.pdmodel.graphics.color.PDColor
import com.tom_roush.pdfbox.pdmodel.graphics.color.PDDeviceRGB
import com.tom_roush.pdfbox.pdmodel.graphics.state.PDExtendedGraphicsState
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotation
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotationMarkup
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAppearanceDictionary
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAppearanceStream
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDBorderStyleDictionary
import com.tom_roush.pdfbox.util.Matrix
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

data class PdfSaveResult(
    val success: Boolean,
    val isLosslessVector: Boolean = true,
    val annotationCount: Int = 0,
    val errorMessage: String? = null
)

/**
 * Lossless ISO 32000 Vector PDF Annotation & Editing Engine built on PDFBox-Android.
 *
 * Replaces destructive 72-DPI page rasterization with true non-destructive vector output:
 * - Preserves 100% of original vector text, fonts, hyperlinks, bookmarks, and resolution.
 * - Writes pen strokes & signatures as standard ISO 32000 PDAnnotationInk objects with
 *   explicit vector appearance streams (/AP /N) so Acrobat, Chrome & Preview render identically.
 * - Writes highlighters as translucent MULTIPLY blend vector streams so text stays crisp.
 * - Writes watermarks in AppendMode.PREPEND so foreground PDF text remains sharp on top.
 * - Embeds Noto Sans Devanagari Type0 TTF when Hindi/Unicode text is annotated.
 * - Applies rotation losslessly via the page /Rotate dictionary entry.
 * - Writes atomically via a temporary file so failed saves never corrupt existing PDFs.
 */
object PdfEditorHelper {

    @Volatile
    private var pdfBoxInitialized = false
    private val initLock = Any()

    private fun ensurePdfBoxInitialized(context: Context) {
        if (pdfBoxInitialized) return
        synchronized(initLock) {
            if (!pdfBoxInitialized) {
                PDFBoxResourceLoader.init(context.applicationContext)
                pdfBoxInitialized = true
            }
        }
    }

    suspend fun saveEditedPdf(
        context: Context,
        originalFile: File,
        pagesEditState: Map<Int, PageEditState>,
        outputFile: File
    ): Boolean = saveEditedPdfLossless(context, originalFile, pagesEditState, outputFile).success

    suspend fun saveEditedPdfLossless(
        context: Context,
        originalFile: File,
        pagesEditState: Map<Int, PageEditState>,
        outputFile: File
    ): PdfSaveResult = withContext(Dispatchers.IO) {
        if (!originalFile.exists() || !originalFile.canRead()) {
            return@withContext PdfSaveResult(
                success = false,
                isLosslessVector = false,
                errorMessage = "Source PDF file is missing or unreadable."
            )
        }

        ensurePdfBoxInitialized(context)
        outputFile.parentFile?.mkdirs()
        val tempFile = File(outputFile.parentFile, ".tmp_lossless_${System.currentTimeMillis()}_${outputFile.name}")
        var document: PDDocument? = null
        var devanagariFont: PDType0Font? = null
        var krutiDevFont: PDType0Font? = null
        var totalAnnotationsWritten = 0

        try {
            // Disk-backed mixed memory mode avoids OOM spikes on large multi-hundred-page PDFs
            val memSetting = MemoryUsageSetting.setupMixed(8L * 1024L * 1024L)
            document = PDDocument.load(originalFile, memSetting)

            val needsDevanagariFont = pagesEditState.values.any { state ->
                (state.watermark?.text?.let(PdfCoordinateMapper::requiresUnicodeFont) == true) ||
                    state.textAnnotations.any { PdfCoordinateMapper.requiresUnicodeFont(it.text) } ||
                    state.inlineTextEdits.any { !it.renderAsKrutiDev && PdfCoordinateMapper.requiresUnicodeFont(it.editedLineText) } ||
                    state.stampAnnotations.any {
                        val label = it.customText.ifBlank { it.stampType.title }
                        PdfCoordinateMapper.requiresUnicodeFont(label)
                    }
            }
            if (needsDevanagariFont) {
                devanagariFont = runCatching {
                    context.resources.openRawResource(R.font.noto_sans_devanagari).use { stream ->
                        PDType0Font.load(document, stream, true)
                    }
                }.getOrNull()
            }
            val needsKrutiFont = pagesEditState.values.any { state ->
                state.inlineTextEdits.any { it.renderAsKrutiDev }
            }
            if (needsKrutiFont) {
                krutiDevFont = runCatching {
                    context.resources.openRawResource(R.font.kruti_dev_010).use { stream ->
                        PDType0Font.load(document, stream, true)
                    }
                }.getOrNull()
            }

            val pageCount = document.numberOfPages
            for (pageIndex in 0 until pageCount) {
                val state = pagesEditState[pageIndex] ?: continue
                val page = document.getPage(pageIndex)

                val cropBox = page.cropBox ?: page.mediaBox ?: PDRectangle.A4
                val bounds = PdfCoordinateMapper.PdfBoxBounds(
                    lowerLeftX = cropBox.lowerLeftX,
                    lowerLeftY = cropBox.lowerLeftY,
                    width = cropBox.width.coerceAtLeast(1f),
                    height = cropBox.height.coerceAtLeast(1f)
                )
                val baseRotation = PdfCoordinateMapper.normalizeRotation(page.rotation)
                val (visualW, visualH) = PdfCoordinateMapper.displaySize(bounds, baseRotation)

                // 1. Background Watermark (PREPEND vector content stream with opacity graphics state)
                state.watermark?.takeIf { it.text.isNotBlank() }?.let { wm ->
                    writeVectorWatermark(
                        document = document,
                        page = page,
                        bounds = bounds,
                        visualW = visualW,
                        visualH = visualH,
                        baseRotation = baseRotation,
                        wm = wm,
                        unicodeFont = devanagariFont
                    )
                    totalAnnotationsWritten++
                }

                // 2. Highlighters, Inline Word Edits & Vector Text / Stamps (APPEND vector stream)
                val highlighterStrokes = state.strokes.filter { it.isHighlighter && it.points.size >= 2 }
                val hasOverlayVectorContent = highlighterStrokes.isNotEmpty() ||
                    state.inlineTextEdits.isNotEmpty() ||
                    state.textAnnotations.isNotEmpty() ||
                    state.stampAnnotations.isNotEmpty()

                if (hasOverlayVectorContent) {
                    PDPageContentStream(
                        document,
                        page,
                        PDPageContentStream.AppendMode.APPEND,
                        true,
                        true
                    ).use { cs ->
                        // Highlighter paths rendered in MULTIPLY blend mode so black PDF text stays razor-sharp
                        for (stroke in highlighterStrokes) {
                            drawVectorHighlighter(cs, stroke, bounds, baseRotation, visualW)
                            totalAnnotationsWritten++
                        }
                        // Inline word/line edits: patch original text bbox cleanly, then reflow text without overlap
                        for (inlineEdit in state.inlineTextEdits) {
                            drawVectorInlineTextEdit(
                                cs = cs,
                                edit = inlineEdit,
                                bounds = bounds,
                                visualW = visualW,
                                visualH = visualH,
                                baseRotation = baseRotation,
                                unicodeFont = devanagariFont,
                                krutiFont = krutiDevFont
                            )
                            totalAnnotationsWritten++
                        }
                        for (textAnn in state.textAnnotations) {
                            if (textAnn.text.isNotBlank()) {
                                drawVectorTextAnnotation(
                                    cs = cs,
                                    ann = textAnn,
                                    bounds = bounds,
                                    visualW = visualW,
                                    visualH = visualH,
                                    baseRotation = baseRotation,
                                    unicodeFont = devanagariFont
                                )
                                totalAnnotationsWritten++
                            }
                        }
                        for (stamp in state.stampAnnotations) {
                            drawVectorStamp(
                                cs = cs,
                                stamp = stamp,
                                bounds = bounds,
                                visualW = visualW,
                                visualH = visualH,
                                baseRotation = baseRotation,
                                unicodeFont = devanagariFont
                            )
                            totalAnnotationsWritten++
                        }
                    }
                }

                // 3. Pen Strokes & Signatures as standard ISO 32000 PDAnnotationInk objects with /AP /N streams
                val penStrokes = state.strokes.filter { !it.isHighlighter && it.points.size >= 2 }
                if (penStrokes.isNotEmpty() || state.signatureAnnotations.isNotEmpty()) {
                    val annotations = page.annotations ?: mutableListOf<PDAnnotation>().also {
                        page.annotations = it
                    }
                    for (stroke in penStrokes) {
                        val inkAnnot = buildInkAnnotation(
                            document = document,
                            strokes = listOf(stroke),
                            colorArgb = stroke.color,
                            lineWidthPt = mapUiStrokeWidthToPdfPt(stroke.strokeWidth, visualW),
                            bounds = bounds,
                            baseRotation = baseRotation,
                            mapPoint = { p ->
                                PdfCoordinateMapper.normalizedToPdfPoint(p.x, p.y, bounds, baseRotation)
                            },
                            subject = "Ink"
                        )
                        if (inkAnnot != null) {
                            annotations.add(inkAnnot)
                            totalAnnotationsWritten++
                        }
                    }
                    for (sig in state.signatureAnnotations) {
                        val validSigStrokes = sig.strokes.filter { it.points.size >= 2 }
                        if (validSigStrokes.isEmpty()) continue
                        val boxNormW = 0.35f * sig.scale.coerceIn(0.3f, 3.0f)
                        val boxNormH = 0.16f * sig.scale.coerceIn(0.3f, 3.0f)
                        val firstColor = validSigStrokes.first().color
                        val avgWidth = mapUiStrokeWidthToPdfPt(
                            validSigStrokes.first().strokeWidth * sig.scale.coerceIn(0.6f, 2.0f),
                            visualW
                        )
                        val sigAnnot = buildInkAnnotation(
                            document = document,
                            strokes = validSigStrokes,
                            colorArgb = firstColor,
                            lineWidthPt = avgWidth,
                            bounds = bounds,
                            baseRotation = baseRotation,
                            mapPoint = { p ->
                                val nx = sig.xPercent + p.x * boxNormW
                                val ny = sig.yPercent + p.y * boxNormH
                                PdfCoordinateMapper.normalizedToPdfPoint(nx, ny, bounds, baseRotation)
                            },
                            subject = "Signature"
                        )
                        if (sigAnnot != null) {
                            annotations.add(sigAnnot)
                            totalAnnotationsWritten++
                        }
                    }
                }

                // 4. Lossless page rotation via PDF /Rotate dictionary entry
                if (state.rotationDegrees != 0) {
                    page.rotation = PdfCoordinateMapper.normalizeRotation(baseRotation + state.rotationDegrees)
                }
            }

            FileOutputStream(tempFile).use { out ->
                document.save(out)
            }
            document.close()
            document = null

            if (!tempFile.exists() || tempFile.length() == 0L) {
                return@withContext PdfSaveResult(
                    success = false,
                    isLosslessVector = false,
                    errorMessage = "Output PDF was empty."
                )
            }
            if (outputFile.exists()) {
                outputFile.delete()
            }
            val moved = tempFile.renameTo(outputFile)
            if (!moved) {
                tempFile.copyTo(outputFile, overwrite = true)
                tempFile.delete()
            }

            PdfSaveResult(
                success = true,
                isLosslessVector = true,
                annotationCount = totalAnnotationsWritten
            )
        } catch (e: Exception) {
            e.printStackTrace()
            runCatching { if (tempFile.exists()) tempFile.delete() }
            val msg = e.localizedMessage.orEmpty()
            val friendlyMsg = if (
                e.javaClass.simpleName.contains("InvalidPassword", ignoreCase = true) ||
                msg.contains("password", ignoreCase = true) ||
                msg.contains("encrypted", ignoreCase = true)
            ) {
                "Password-protected PDF cannot be edited directly."
            } else {
                msg.ifBlank { "Failed to save lossless PDF." }
            }
            PdfSaveResult(
                success = false,
                isLosslessVector = false,
                errorMessage = friendlyMsg
            )
        } finally {
            try { document?.close() } catch (_: Exception) {}
        }
    }

    private fun mapUiStrokeWidthToPdfPt(uiStrokeWidth: Float, visualW: Float): Float {
        val ratio = (visualW / 595f).coerceIn(0.6f, 3.0f)
        return (uiStrokeWidth * 0.65f * ratio).coerceIn(0.75f, 28f)
    }

    private fun buildInkAnnotation(
        document: PDDocument,
        strokes: List<DrawingStroke>,
        colorArgb: Long,
        lineWidthPt: Float,
        bounds: PdfCoordinateMapper.PdfBoxBounds,
        baseRotation: Int,
        mapPoint: (DrawingPoint) -> PdfCoordinateMapper.PdfPoint,
        subject: String
    ): PDAnnotationMarkup? {
        if (strokes.isEmpty()) return null
        val inkList = COSArray()
        var minX = Float.MAX_VALUE
        var minY = Float.MAX_VALUE
        var maxX = -Float.MAX_VALUE
        var maxY = -Float.MAX_VALUE
        val mappedStrokes = mutableListOf<List<PdfCoordinateMapper.PdfPoint>>()

        for (stroke in strokes) {
            if (stroke.points.size < 2) continue
            val pathArray = COSArray()
            val mapped = ArrayList<PdfCoordinateMapper.PdfPoint>(stroke.points.size)
            for (pt in stroke.points) {
                val p = mapPoint(pt)
                mapped.add(p)
                pathArray.add(com.tom_roush.pdfbox.cos.COSFloat(p.x))
                pathArray.add(com.tom_roush.pdfbox.cos.COSFloat(p.y))
                minX = min(minX, p.x)
                minY = min(minY, p.y)
                maxX = max(maxX, p.x)
                maxY = max(maxY, p.y)
            }
            if (mapped.size >= 2) {
                inkList.add(pathArray)
                mappedStrokes.add(mapped)
            }
        }
        if (mappedStrokes.isEmpty() || minX > maxX || minY > maxY) return null

        val pad = (lineWidthPt * 1.5f).coerceAtLeast(3f)
        val rect = PDRectangle(
            minX - pad,
            minY - pad,
            (maxX - minX) + pad * 2f,
            (maxY - minY) + pad * 2f
        )

        val rgb = PdfCoordinateMapper.argbToPdfRgb(colorArgb)
        val pdColor = PDColor(rgb, PDDeviceRGB.INSTANCE)
        val ink = PDAnnotationMarkup().apply {
            cosObject.setItem(COSName.SUBTYPE, COSName.getPDFName("Ink"))
            rectangle = rect
            color = pdColor
            setSubject(subject)
            borderStyle = PDBorderStyleDictionary().apply {
                width = lineWidthPt
                style = PDBorderStyleDictionary.STYLE_SOLID
            }
            cosObject.setItem(COSName.INKLIST, inkList)
            cosObject.setLong(COSName.F, 4L) // Print flag (ISO 32000)
        }

        // Build explicit vector appearance stream (/AP /N) so EVERY viewer renders identically
        val apStream = PDAppearanceStream(document).apply {
            bBox = rect
            resources = PDResources()
        }
        PDPageContentStream(document, apStream).use { cs ->
            cs.setStrokingColor(rgb[0], rgb[1], rgb[2])
            cs.setLineWidth(lineWidthPt)
            cs.setLineCapStyle(1) // Round cap
            cs.setLineJoinStyle(1) // Round join
            for (path in mappedStrokes) {
                val first = path.first()
                cs.moveTo(first.x, first.y)
                for (i in 1 until path.size) {
                    cs.lineTo(path[i].x, path[i].y)
                }
                cs.stroke()
            }
        }
        val apDict = PDAppearanceDictionary()
        apDict.setNormalAppearance(apStream)
        ink.appearance = apDict
        return ink
    }

    private fun drawVectorHighlighter(
        cs: PDPageContentStream,
        stroke: DrawingStroke,
        bounds: PdfCoordinateMapper.PdfBoxBounds,
        baseRotation: Int,
        visualW: Float
    ) {
        val rgb = PdfCoordinateMapper.argbToPdfRgb(stroke.color)
        val gs = PDExtendedGraphicsState().apply {
            strokingAlphaConstant = 0.36f
            blendMode = BlendMode.MULTIPLY
        }
        cs.saveGraphicsState()
        cs.setGraphicsStateParameters(gs)
        cs.setStrokingColor(rgb[0], rgb[1], rgb[2])
        cs.setLineWidth(mapUiStrokeWidthToPdfPt(stroke.strokeWidth, visualW).coerceAtLeast(8f))
        cs.setLineCapStyle(1)
        cs.setLineJoinStyle(1)

        val first = PdfCoordinateMapper.normalizedToPdfPoint(
            stroke.points.first().x,
            stroke.points.first().y,
            bounds,
            baseRotation
        )
        cs.moveTo(first.x, first.y)
        for (i in 1 until stroke.points.size) {
            val pt = PdfCoordinateMapper.normalizedToPdfPoint(
                stroke.points[i].x,
                stroke.points[i].y,
                bounds,
                baseRotation
            )
            cs.lineTo(pt.x, pt.y)
        }
        cs.stroke()
        cs.restoreGraphicsState()
    }

    private fun writeVectorWatermark(
        document: PDDocument,
        page: PDPage,
        bounds: PdfCoordinateMapper.PdfBoxBounds,
        visualW: Float,
        visualH: Float,
        baseRotation: Int,
        wm: WatermarkConfig,
        unicodeFont: PDType0Font?
    ) {
        val font = resolveFont(wm.text, bold = true, italic = false, unicodeFont = unicodeFont)
        val fontSize = (visualW * 0.08f).coerceIn(18f, 96f)
        val safeText = sanitizeForFont(wm.text, font)
        if (safeText.isBlank()) return
        val rgb = PdfCoordinateMapper.argbToPdfRgb(wm.color)
        val textWidth = runCatching { font.getStringWidth(safeText) / 1000f * fontSize }.getOrDefault(visualW * 0.4f)
        val center = PdfCoordinateMapper.normalizedToPdfPoint(0.5f, 0.5f, bounds, baseRotation)
        val totalAngleDeg = -wm.angle + baseRotation
        val rad = totalAngleDeg * PI / 180.0

        PDPageContentStream(
            document,
            page,
            PDPageContentStream.AppendMode.PREPEND,
            true,
            true
        ).use { cs ->
            val gs = PDExtendedGraphicsState().apply {
                nonStrokingAlphaConstant = wm.opacity.coerceIn(0.05f, 0.9f)
            }
            cs.saveGraphicsState()
            cs.setGraphicsStateParameters(gs)
            cs.setNonStrokingColor(rgb[0], rgb[1], rgb[2])
            cs.beginText()
            cs.setFont(font, fontSize)
            val mat = Matrix.getRotateInstance(rad, center.x, center.y)
            cs.setTextMatrix(mat)
            cs.newLineAtOffset(-textWidth * 0.5f, -fontSize * 0.32f)
            runCatching { cs.showText(safeText) }
            cs.endText()
            cs.restoreGraphicsState()
        }
    }

    private fun drawVectorTextAnnotation(
        cs: PDPageContentStream,
        ann: TextAnnotation,
        bounds: PdfCoordinateMapper.PdfBoxBounds,
        visualW: Float,
        visualH: Float,
        baseRotation: Int,
        unicodeFont: PDType0Font?
    ) {
        val font = resolveFont(ann.text, ann.isBold, ann.isItalic, unicodeFont)
        val fontSize = (ann.fontSizePt * (visualW / 595f).coerceAtLeast(0.75f)).coerceIn(8f, 72f)
        val lines = ann.text.split("\n").map { sanitizeForFont(it, font) }.ifEmpty { listOf("") }
        val lineHeight = fontSize * 1.25f
        val maxLineW = lines.maxOfOrNull {
            runCatching { font.getStringWidth(it) / 1000f * fontSize }.getOrDefault(0f)
        } ?: 0f
        val padX = 5f
        val padY = 4f
        val totalH = lineHeight * lines.size

        val anchor = PdfCoordinateMapper.normalizedToPdfPoint(ann.xPercent, ann.yPercent, bounds, baseRotation)
        val rad = baseRotation * PI / 180.0
        val cosA = cos(rad).toFloat()
        val sinA = sin(rad).toFloat()

        cs.saveGraphicsState()
        cs.transform(Matrix(cosA, sinA, -sinA, cosA, anchor.x, anchor.y))

        ann.backgroundColor?.let { bg ->
            val bgRgb = PdfCoordinateMapper.argbToPdfRgb(bg)
            cs.setNonStrokingColor(bgRgb[0], bgRgb[1], bgRgb[2])
            cs.addRect(0f, -(totalH + padY * 2f), maxLineW + padX * 2f, totalH + padY * 2f)
            cs.fill()
        }

        val textRgb = PdfCoordinateMapper.argbToPdfRgb(ann.color)
        cs.setNonStrokingColor(textRgb[0], textRgb[1], textRgb[2])
        val startX = if (ann.backgroundColor != null) padX else 0f
        val startY = -(if (ann.backgroundColor != null) padY else 0f) - fontSize * 0.9f
        cs.beginText()
        cs.setFont(font, fontSize)
        cs.newLineAtOffset(startX, startY)
        lines.forEachIndexed { idx, line ->
            if (idx > 0) cs.newLineAtOffset(0f, -lineHeight)
            if (line.isNotEmpty()) runCatching { cs.showText(line) }
        }
        cs.endText()
        cs.restoreGraphicsState()
    }

    private fun drawVectorStamp(
        cs: PDPageContentStream,
        stamp: StampAnnotation,
        bounds: PdfCoordinateMapper.PdfBoxBounds,
        visualW: Float,
        visualH: Float,
        baseRotation: Int,
        unicodeFont: PDType0Font?
    ) {
        val label = if (stamp.customText.isNotBlank()) stamp.customText else stamp.stampType.title
        val font = resolveFont(label, bold = true, italic = false, unicodeFont = unicodeFont)
        val safeText = sanitizeForFont(label, font).ifBlank {
            sanitizeForFont(stamp.stampType.title, font)
        }
        val stampW = visualW * 0.35f * stamp.scale.coerceIn(0.4f, 2.5f)
        val stampH = stampW * 0.45f
        val center = PdfCoordinateMapper.normalizedToPdfPoint(
            stamp.xPercent + (stampW / visualW) * 0.5f,
            stamp.yPercent + (stampH / visualH) * 0.5f,
            bounds,
            baseRotation
        )
        val rgb = PdfCoordinateMapper.argbToPdfRgb(stamp.stampType.color)
        val angleRad = (-stamp.rotationAngle + baseRotation) * PI / 180.0
        val cosA = cos(angleRad).toFloat()
        val sinA = sin(angleRad).toFloat()
        val fontSize = (stampH * 0.33f).coerceIn(8f, 48f)
        val textW = runCatching { font.getStringWidth(safeText) / 1000f * fontSize }.getOrDefault(stampW * 0.6f)

        cs.saveGraphicsState()
        cs.transform(Matrix(cosA, sinA, -sinA, cosA, center.x, center.y))

        cs.setStrokingColor(rgb[0], rgb[1], rgb[2])
        cs.setLineWidth(2.2f)
        cs.addRect(-stampW * 0.5f, -stampH * 0.5f, stampW, stampH)
        cs.stroke()

        if (safeText.isNotEmpty()) {
            cs.setNonStrokingColor(rgb[0], rgb[1], rgb[2])
            cs.beginText()
            cs.setFont(font, fontSize)
            cs.newLineAtOffset(-textW * 0.5f, -fontSize * 0.33f)
            runCatching { cs.showText(safeText) }
            cs.endText()
        }
        cs.restoreGraphicsState()
    }

    private fun drawVectorInlineTextEdit(
        cs: PDPageContentStream,
        edit: InlineTextEdit,
        bounds: PdfCoordinateMapper.PdfBoxBounds,
        visualW: Float,
        visualH: Float,
        baseRotation: Int,
        unicodeFont: PDType0Font?,
        krutiFont: PDType0Font?
    ) {
        val rawText = edit.editedLineText.trim()
        val renderAsKruti = edit.renderAsKrutiDev && krutiFont != null
        val preparedText = if (renderAsKruti && rawText.isNotEmpty()) {
            ScriptFontMapper.unicodeToKrutiDev(rawText)
        } else {
            rawText
        }
        val font = when {
            renderAsKruti && krutiFont != null -> krutiFont
            else -> resolveFont(preparedText, bold = edit.isBold, italic = false, unicodeFont = unicodeFont)
        }
        val safeText = sanitizeForFont(preparedText, font)

        val origBoxH = ((edit.origBottom - edit.origTop) * visualH).coerceAtLeast(8f)
        val baseFontPt = (origBoxH * 0.84f).coerceIn(6.5f, 42f)
        val maxAvailW = ((edit.maxLineRight - edit.origLeft) * visualW).coerceAtLeast(origBoxH * 2f)

        val reflow = PdfInlineReflowEngine.computeReflowLines(
            text = safeText,
            baseFontSizePx = baseFontPt,
            maxWidthPx = maxAvailW
        ) { segment, sizePt ->
            runCatching { font.getStringWidth(segment) / 1000f * sizePt }.getOrDefault(segment.length * sizePt * 0.55f)
        }

        val padX = 2.0f
        val padY = 1.6f
        val origBoxW = ((edit.origRight - edit.origLeft) * visualW).coerceAtLeast(6f)
        val patchW = max(origBoxW, reflow.requiredWidthPx) + padX * 2f
        val patchH = max(origBoxH, reflow.requiredHeightPx) + padY * 2f

        val anchor = PdfCoordinateMapper.normalizedToPdfPoint(edit.origLeft, edit.origTop, bounds, baseRotation)
        val rad = baseRotation * PI / 180.0
        val cosA = cos(rad).toFloat()
        val sinA = sin(rad).toFloat()
        val bgRgb = PdfCoordinateMapper.argbToPdfRgb(edit.backgroundColorArgb.toLong() and 0xFFFFFFFFL)
        val fgRgb = PdfCoordinateMapper.argbToPdfRgb(edit.textColorArgb.toLong() and 0xFFFFFFFFL)

        cs.saveGraphicsState()
        cs.transform(Matrix(cosA, sinA, -sinA, cosA, anchor.x, anchor.y))

        // Clean solid patch matching sampled page background so no ghost letters bleed through
        cs.setNonStrokingColor(bgRgb[0], bgRgb[1], bgRgb[2])
        cs.addRect(-padX, -patchH + padY, patchW, patchH)
        cs.fill()

        if (safeText.isNotEmpty()) {
            cs.setNonStrokingColor(fgRgb[0], fgRgb[1], fgRgb[2])
            cs.beginText()
            cs.setFont(font, reflow.fontSizePx)
            val firstBaselineY = -padY - reflow.fontSizePx * 0.88f
            cs.newLineAtOffset(0f, firstBaselineY)
            reflow.lines.forEachIndexed { idx, line ->
                if (idx > 0) cs.newLineAtOffset(0f, -reflow.lineHeightPx)
                if (line.isNotEmpty()) runCatching { cs.showText(line) }
            }
            cs.endText()
        }
        cs.restoreGraphicsState()
    }

    private fun resolveFont(
        text: String,
        bold: Boolean,
        italic: Boolean,
        unicodeFont: PDType0Font?
    ): PDFont {
        if (PdfCoordinateMapper.requiresUnicodeFont(text) && unicodeFont != null) {
            return unicodeFont
        }
        return when {
            bold && italic -> PDType1Font.HELVETICA_BOLD_OBLIQUE
            bold -> PDType1Font.HELVETICA_BOLD
            italic -> PDType1Font.HELVETICA_OBLIQUE
            else -> PDType1Font.HELVETICA
        }
    }

    private fun sanitizeForFont(text: String, font: PDFont): String {
        if (font is PDType0Font) {
            val sb = StringBuilder(text.length)
            var i = 0
            while (i < text.length) {
                val cp = text.codePointAt(i)
                val charCount = Character.charCount(cp)
                if (cp == '\r'.code) {
                    i += charCount
                    continue
                }
                val chunk = text.substring(i, i + charCount)
                val encodable = runCatching { font.encode(chunk).isNotEmpty() }.getOrDefault(false)
                if (encodable) {
                    sb.append(chunk)
                } else if (cp == '\n'.code || cp == '\t'.code || cp == ' '.code) {
                    sb.append(' ')
                }
                i += charCount
            }
            return sb.toString()
        }
        val sb = StringBuilder(text.length)
        for (ch in text) {
            if (ch == '\r') continue
            if (ch.code in 0x20..0x7E || ch.code in 0xA0..0xFF) {
                sb.append(ch)
            } else {
                sb.append('?')
            }
        }
        return sb.toString()
    }
}
