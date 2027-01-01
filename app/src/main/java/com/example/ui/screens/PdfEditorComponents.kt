package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.OpenInFull
import androidx.compose.material.icons.filled.OpenWith
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.pdf.DrawingPoint
import com.example.pdf.DrawingStroke
import com.example.pdf.PageEditState
import com.example.pdf.SignatureAnnotation
import com.example.pdf.StampAnnotation
import com.example.pdf.TextAnnotation
import com.example.pdf.WatermarkConfig
import com.example.pdf.render.PdfRenderEngine
import com.example.ui.components.readFromClipboard
import com.example.ui.theme.AppFonts
import com.example.ui.theme.BrandCrimson
import com.example.ui.theme.BrandPrimary
import com.example.ui.theme.TextSecondary
import kotlin.math.roundToInt

private fun toPageCoordinates(
    pageCoords: LayoutCoordinates?,
    nodeCoords: LayoutCoordinates?,
    localPosition: Offset,
    fallbackOffsetX: Float = 0f,
    fallbackOffsetY: Float = 0f
): Offset {
    return if (pageCoords != null && nodeCoords != null && pageCoords.isAttached && nodeCoords.isAttached) {
        pageCoords.localPositionOf(nodeCoords, localPosition)
    } else {
        Offset(localPosition.x + fallbackOffsetX, localPosition.y + fallbackOffsetY)
    }
}

internal data class ActiveDirectInlineEdit(
    val pageIndex: Int,
    val line: com.example.pdf.edit.EditablePdfLine,
    val bitmap: android.graphics.Bitmap?,
    val draftText: String,
    val backgroundColorArgb: Int,
    val textColorArgb: Int,
    val isBold: Boolean,
    val renderAsKrutiDev: Boolean
)

@Composable
internal fun EditablePdfPageCard(
    renderEngine: PdfRenderEngine,
    pageIndex: Int,
    pageState: PageEditState?,
    activeTool: EditorToolMode,
    selectedColor: Long,
    selectedHighlightColor: Long,
    strokeWidth: Float,
    selectedAnnotationId: String?,
    onSelectAnnotation: (String?) -> Unit,
    onActivatePage: (Int) -> Unit,
    onTapPageForText: (pageIndex: Int, xPercent: Float, yPercent: Float) -> Unit,
    onCommitStroke: (pageIndex: Int, stroke: DrawingStroke) -> Unit,
    onRecordHistory: (pageIndex: Int) -> Unit,
    onMoveTextAnnotation: (pageIndex: Int, id: String, newX: Float, newY: Float) -> Unit,
    onResizeTextAnnotation: (pageIndex: Int, id: String, newFontSizePt: Float) -> Unit,
    onEditTextAnnotation: (pageIndex: Int, ann: TextAnnotation) -> Unit,
    onDeleteTextAnnotation: (pageIndex: Int, id: String) -> Unit,
    onMoveStampAnnotation: (pageIndex: Int, id: String, newX: Float, newY: Float) -> Unit,
    onResizeStampAnnotation: (pageIndex: Int, id: String, newScale: Float) -> Unit,
    onDeleteStampAnnotation: (pageIndex: Int, id: String) -> Unit,
    onMoveSignatureAnnotation: (pageIndex: Int, id: String, newX: Float, newY: Float) -> Unit,
    onResizeSignatureAnnotation: (pageIndex: Int, id: String, newScale: Float) -> Unit,
    onDeleteSignatureAnnotation: (pageIndex: Int, id: String) -> Unit,
    editableLines: List<com.example.pdf.edit.EditablePdfLine> = emptyList(),
    onTapEditableLine: (pageIndex: Int, line: com.example.pdf.edit.EditablePdfLine, bitmap: android.graphics.Bitmap?) -> Unit = { _, _, _ -> },
    activeDirectEdit: ActiveDirectInlineEdit? = null,
    onDirectEditTextChange: (String) -> Unit = {},
    onCommitDirectEdit: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    var bitmap by remember(renderEngine, pageIndex) {
        mutableStateOf(
            renderEngine.cache.getHighRes(pageIndex) ?: renderEngine.cache.getLowRes(pageIndex)
        )
    }
    var isHighRes by remember(renderEngine, pageIndex) {
        mutableStateOf(renderEngine.cache.getHighRes(pageIndex) != null)
    }
    var basePageRatio by remember(renderEngine, pageIndex) {
        mutableFloatStateOf(renderEngine.cache.getAspectRatio(pageIndex))
    }

    LaunchedEffect(renderEngine, pageIndex) {
        if (!isHighRes) {
            if (bitmap == null) {
                val quick = renderEngine.getOrRenderQuickPreview(pageIndex)
                if (quick != null) {
                    bitmap = quick
                    basePageRatio = renderEngine.cache.getAspectRatio(pageIndex)
                }
            }
            val hd = renderEngine.getOrRenderPage(pageIndex)
            if (hd != null) {
                bitmap = hd
                isHighRes = true
                basePageRatio = renderEngine.cache.getAspectRatio(pageIndex)
            }
        }
    }

    val rotationDegrees = pageState?.rotationDegrees ?: 0
    val isSwapped = (rotationDegrees % 180) != 0
    val effectiveRatio = if (isSwapped && basePageRatio > 0f) 1f / basePageRatio else basePageRatio

    var livePoints by remember(pageIndex) { mutableStateOf<List<DrawingPoint>>(emptyList()) }
    var pageCoords by remember(pageIndex) { mutableStateOf<LayoutCoordinates?>(null) }
    val currentActiveTool by rememberUpdatedState(activeTool)
    val currentSelectedColor by rememberUpdatedState(selectedColor)
    val currentHighlightColor by rememberUpdatedState(selectedHighlightColor)
    val currentStrokeWidth by rememberUpdatedState(strokeWidth)
    val currentActiveDirectEdit by rememberUpdatedState(activeDirectEdit)
    val currentOnCommitDirectEdit by rememberUpdatedState(onCommitDirectEdit)
    val pageContext = LocalContext.current
    val devanagariTypeface = remember(pageContext) {
        runCatching {
            androidx.core.content.res.ResourcesCompat.getFont(
                pageContext,
                com.example.R.font.noto_sans_devanagari
            )
        }.getOrNull()
    }
    val krutiDevTypeface = remember(pageContext) {
        runCatching {
            androidx.core.content.res.ResourcesCompat.getFont(
                pageContext,
                com.example.R.font.kruti_dev_010
            )
        }.getOrNull()
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .widthIn(max = 760.dp)
            .padding(horizontal = 10.dp)
            .aspectRatio(effectiveRatio.coerceIn(0.35f, 2.5f))
            .clip(RoundedCornerShape(4.dp))
            .background(Color.White)
            .border(0.8.dp, Color(0xFFCBD5E1), RoundedCornerShape(4.dp))
            .testTag("editor_page_card_$pageIndex")
    ) {
        val pageWidthPx = constraints.maxWidth.toFloat().coerceAtLeast(1f)
        val pageHeightPx = constraints.maxHeight.toFloat().coerceAtLeast(1f)
        val density = LocalDensity.current
        val pageWidthDp = with(density) { pageWidthPx.toDp() }
        val pageScaleToA4 = (pageWidthDp.value / 595f).coerceAtLeast(0.65f)

        val currentBitmap = bitmap
        if (currentBitmap == null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0xFFF9FAFB)),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator(
                    modifier = Modifier.size(26.dp),
                    strokeWidth = 2.dp,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            return@BoxWithConstraints
        }

        val imageBitmap = remember(currentBitmap) { currentBitmap.asImageBitmap() }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .onGloballyPositioned { pageCoords = it }
                .pointerInput(pageIndex, currentActiveTool, pageWidthPx, pageHeightPx, editableLines, currentBitmap) {
                    if (currentActiveTool == EditorToolMode.TEXT) {
                        detectTapGestures { tapOffset ->
                            onActivatePage(pageIndex)
                            onSelectAnnotation(null)
                            val xPct = (tapOffset.x / pageWidthPx).coerceIn(0.05f, 0.78f)
                            val yPct = (tapOffset.y / pageHeightPx).coerceIn(0.05f, 0.85f)
                            onTapPageForText(pageIndex, xPct, yPct)
                        }
                    } else if (currentActiveTool == EditorToolMode.EDIT_WORD) {
                        detectTapGestures { tapOffset ->
                            onActivatePage(pageIndex)
                            onSelectAnnotation(null)
                            val nx = (tapOffset.x / pageWidthPx).coerceIn(0f, 1f)
                            val ny = (tapOffset.y / pageHeightPx).coerceIn(0f, 1f)
                            val hit = com.example.pdf.edit.PdfInlineReflowEngine.hitTestLine(editableLines, nx, ny)
                            if (hit != null) {
                                onTapEditableLine(pageIndex, hit, currentBitmap)
                            } else if (currentActiveDirectEdit != null) {
                                currentOnCommitDirectEdit()
                            }
                        }
                    } else if (currentActiveTool != EditorToolMode.DRAW && currentActiveTool != EditorToolMode.HIGHLIGHT) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            val downPos = down.position
                            var moved = false
                            var upConsumed = false
                            while (true) {
                                val event = awaitPointerEvent()
                                val pressed = event.changes.filter { it.pressed }
                                if (pressed.isEmpty()) {
                                    upConsumed = event.changes.any { it.isConsumed }
                                    break
                                }
                                if (pressed.size >= 2 || (pressed.first().position - downPos).getDistance() > viewConfiguration.touchSlop) {
                                    moved = true
                                }
                            }
                            if (!moved && !upConsumed) {
                                onActivatePage(pageIndex)
                                onSelectAnnotation(null)
                            }
                        }
                    }
                }
                .pointerInput(
                    pageIndex,
                    currentActiveTool == EditorToolMode.DRAW || currentActiveTool == EditorToolMode.HIGHLIGHT
                ) {
                    if (currentActiveTool == EditorToolMode.DRAW || currentActiveTool == EditorToolMode.HIGHLIGHT) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            down.consume()
                            val w = size.width.toFloat().coerceAtLeast(1f)
                            val h = size.height.toFloat().coerceAtLeast(1f)
                            onActivatePage(pageIndex)
                            onSelectAnnotation(null)
                            val startPt = DrawingPoint(
                                x = (down.position.x / w).coerceIn(0f, 1f),
                                y = (down.position.y / h).coerceIn(0f, 1f)
                            )
                            var points = mutableListOf(startPt)
                            livePoints = points.toList()
                            var canceledForMultiTouch = false

                            while (true) {
                                val event = awaitPointerEvent()
                                val pressed = event.changes.filter { it.pressed }
                                if (pressed.isEmpty()) {
                                    break
                                }
                                if (pressed.size >= 2) {
                                    canceledForMultiTouch = true
                                    break
                                }
                                val change = pressed.first()
                                change.consume()
                                val nextPt = DrawingPoint(
                                    x = (change.position.x / w).coerceIn(0f, 1f),
                                    y = (change.position.y / h).coerceIn(0f, 1f)
                                )
                                val prev = points.last()
                                val dx = nextPt.x - prev.x
                                val dy = nextPt.y - prev.y
                                if (dx * dx + dy * dy >= 0.000004f) {
                                    points.add(nextPt)
                                    livePoints = points.toList()
                                }
                            }

                            if (!canceledForMultiTouch && points.isNotEmpty()) {
                                // Ensure single-tap dot strokes still persist as a valid 2-point stroke
                                if (points.size == 1) {
                                    val p = points.first()
                                    points.add(
                                        DrawingPoint(
                                            x = (p.x + 0.002f).coerceIn(0f, 1f),
                                            y = p.y
                                        )
                                    )
                                }
                                val isHighlight = currentActiveTool == EditorToolMode.HIGHLIGHT
                                val stroke = DrawingStroke(
                                    points = points.toList(),
                                    color = if (isHighlight) currentHighlightColor else currentSelectedColor,
                                    strokeWidth = if (isHighlight) currentStrokeWidth * 3f else currentStrokeWidth,
                                    isHighlighter = isHighlight
                                )
                                onCommitStroke(pageIndex, stroke)
                            }
                            livePoints = emptyList()
                        }
                    }
                }
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                // 1. Watermark in the BACK
                pageState?.watermark?.let { wm: WatermarkConfig ->
                    val wmPaint = android.graphics.Paint().apply {
                        isAntiAlias = true
                        color = wm.color.toInt()
                        alpha = (wm.opacity * 255).toInt().coerceIn(0, 255)
                        textSize = size.width * 0.08f
                        isFakeBoldText = true
                        textAlign = android.graphics.Paint.Align.CENTER
                    }
                    drawContext.canvas.nativeCanvas.save()
                    drawContext.canvas.nativeCanvas.rotate(wm.angle, size.width / 2f, size.height / 2f)
                    drawContext.canvas.nativeCanvas.drawText(wm.text, size.width / 2f, size.height / 2f, wmPaint)
                    drawContext.canvas.nativeCanvas.restore()
                }

                // 2. Draw Page Bitmap (respecting page rotation) with Multiply BlendMode
                if (rotationDegrees == 0) {
                    drawImage(
                        image = imageBitmap,
                        dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()),
                        blendMode = BlendMode.Multiply
                    )
                } else {
                    val drawW = if (isSwapped) size.height else size.width
                    val drawH = if (isSwapped) size.width else size.height
                    drawContext.canvas.nativeCanvas.save()
                    drawContext.canvas.nativeCanvas.translate(size.width / 2f, size.height / 2f)
                    drawContext.canvas.nativeCanvas.rotate(rotationDegrees.toFloat())
                    val pagePaint = android.graphics.Paint().apply {
                        isAntiAlias = true
                        isFilterBitmap = true
                        xfermode = android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.MULTIPLY)
                    }
                    drawContext.canvas.nativeCanvas.drawBitmap(
                        currentBitmap,
                        null,
                        android.graphics.RectF(-drawW / 2f, -drawH / 2f, drawW / 2f, drawH / 2f),
                        pagePaint
                    )
                    drawContext.canvas.nativeCanvas.restore()
                }

                // 2.5 Inline Word Edits (live auto-reflow preview — zero overlap!)
                val inlineEdits = pageState?.inlineTextEdits.orEmpty()
                if (inlineEdits.isNotEmpty()) {
                    val patchPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                        style = android.graphics.Paint.Style.FILL
                    }
                    val textPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG or android.graphics.Paint.SUBPIXEL_TEXT_FLAG)
                    for (edit in inlineEdits) {
                        // Hide committed preview for the line currently being typed live on screen
                        if (activeDirectEdit != null && activeDirectEdit.pageIndex == pageIndex && activeDirectEdit.line.id == edit.id) {
                            continue
                        }
                        val origLeftPx = edit.origLeft * size.width
                        val origTopPx = edit.origTop * size.height
                        val origRightPx = edit.origRight * size.width
                        val origBottomPx = edit.origBottom * size.height
                        val origH = (origBottomPx - origTopPx).coerceAtLeast(8f)
                        val baseSize = (origH * 0.84f).coerceIn(6f, 48f)
                        val maxW = ((edit.maxLineRight - edit.origLeft) * size.width).coerceAtLeast(origH * 2f)

                        val drawStr = if (edit.renderAsKrutiDev && edit.editedLineText.isNotBlank()) {
                            com.example.util.ScriptFontMapper.unicodeToKrutiDev(edit.editedLineText)
                        } else {
                            edit.editedLineText
                        }
                        textPaint.color = edit.textColorArgb
                        textPaint.isFakeBoldText = edit.isBold
                        textPaint.typeface = when {
                            edit.renderAsKrutiDev && krutiDevTypeface != null -> krutiDevTypeface
                            drawStr.any { it.code in 0x0900..0x097F } && devanagariTypeface != null -> devanagariTypeface
                            else -> android.graphics.Typeface.DEFAULT
                        }

                        val reflow = com.example.pdf.edit.PdfInlineReflowEngine.computeReflowLines(
                            text = drawStr,
                            baseFontSizePx = baseSize,
                            maxWidthPx = maxW
                        ) { seg, sz ->
                            textPaint.textSize = sz
                            textPaint.measureText(seg)
                        }
                        val padX = 2.5f
                        val padY = 2f
                        val patchW = maxOf(origRightPx - origLeftPx, reflow.requiredWidthPx) + padX * 2f
                        val patchH = maxOf(origH, reflow.requiredHeightPx) + padY * 2f
                        patchPaint.color = edit.backgroundColorArgb
                        drawContext.canvas.nativeCanvas.drawRect(
                            origLeftPx - padX,
                            origTopPx - padY,
                            origLeftPx + patchW - padX,
                            origTopPx + patchH - padY,
                            patchPaint
                        )
                        if (drawStr.isNotBlank()) {
                            textPaint.textSize = reflow.fontSizePx
                            val fm = textPaint.fontMetrics
                            var yBaseline = origTopPx + padY * 0.2f - fm.ascent
                            for (ln in reflow.lines) {
                                drawContext.canvas.nativeCanvas.drawText(ln, origLeftPx, yBaseline, textPaint)
                                yBaseline += reflow.lineHeightPx
                            }
                        }
                    }
                }

                // 2.6 Editable line dashed highlights in EDIT_WORD mode (skip active typing line)
                if (currentActiveTool == EditorToolMode.EDIT_WORD && editableLines.isNotEmpty()) {
                    val dashEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(8f, 6f), 0f)
                    for (line in editableLines) {
                        if (activeDirectEdit != null && activeDirectEdit.pageIndex == pageIndex && activeDirectEdit.line.id == line.id) {
                            continue
                        }
                        val r = line.lineRect
                        drawRect(
                            color = Color(0xFF2563EB).copy(alpha = 0.06f),
                            topLeft = Offset(r.left * size.width - 2f, r.top * size.height - 2f),
                            size = androidx.compose.ui.geometry.Size(
                                (r.width * size.width + 4f).coerceAtLeast(4f),
                                (r.height * size.height + 4f).coerceAtLeast(4f)
                            )
                        )
                        drawRect(
                            color = Color(0xFF2563EB).copy(alpha = 0.42f),
                            topLeft = Offset(r.left * size.width - 2f, r.top * size.height - 2f),
                            size = androidx.compose.ui.geometry.Size(
                                (r.width * size.width + 4f).coerceAtLeast(4f),
                                (r.height * size.height + 4f).coerceAtLeast(4f)
                            ),
                            style = Stroke(width = 1.1f, pathEffect = dashEffect)
                        )
                    }
                }

                // 3. Completed Strokes
                pageState?.strokes?.forEach { stroke ->
                    if (stroke.points.size >= 2) {
                        val path = Path()
                        val first = stroke.points.first()
                        path.moveTo(first.x * size.width, first.y * size.height)
                        for (i in 1 until stroke.points.size) {
                            val p = stroke.points[i]
                            path.lineTo(p.x * size.width, p.y * size.height)
                        }
                        drawPath(
                            path = path,
                            color = Color(stroke.color).copy(alpha = if (stroke.isHighlighter) 0.45f else 1f),
                            style = Stroke(width = stroke.strokeWidth)
                        )
                    }
                }

                // 4. Live Stroke while dragging
                if (livePoints.size >= 2) {
                    val path = Path()
                    val first = livePoints.first()
                    path.moveTo(first.x * size.width, first.y * size.height)
                    for (i in 1 until livePoints.size) {
                        val p = livePoints[i]
                        path.lineTo(p.x * size.width, p.y * size.height)
                    }
                    val isHighlight = currentActiveTool == EditorToolMode.HIGHLIGHT
                    drawPath(
                        path = path,
                        color = if (isHighlight) Color(currentHighlightColor).copy(alpha = 0.5f) else Color(currentSelectedColor),
                        style = Stroke(width = if (isHighlight) currentStrokeWidth * 3f else currentStrokeWidth)
                    )
                }
            }

            // 4.5 Direct On-Screen Live Typing Overlay (MS Word–style, NO popup box!)
            if (activeDirectEdit != null && activeDirectEdit.pageIndex == pageIndex) {
                val rect = activeDirectEdit.line.lineRect
                val leftPx = (rect.left * pageWidthPx - 2f).coerceAtLeast(0f)
                val topPx = (rect.top * pageHeightPx - 2f).coerceAtLeast(0f)
                val availWPx = ((activeDirectEdit.line.safeMaxRight - rect.left) * pageWidthPx + 4f)
                    .coerceAtLeast(rect.width * pageWidthPx + 48f)
                    .coerceAtMost((pageWidthPx - leftPx).coerceAtLeast(48f))
                val minHPx = (rect.height * pageHeightPx + 6f).coerceAtLeast(22f)
                val baseFontPx = (rect.height * pageHeightPx * 0.78f).coerceIn(10f, 44f)
                val baseFontSp = with(density) { baseFontPx.toSp() }
                val fieldWidthDp = with(density) { availWPx.toDp() }
                val fieldMinHeightDp = with(density) { minHPx.toDp() }

                val focusRequester = remember(activeDirectEdit.line.id) {
                    FocusRequester()
                }
                val keyboardController = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
                LaunchedEffect(activeDirectEdit.line.id) {
                    kotlinx.coroutines.delay(40L)
                    runCatching { focusRequester.requestFocus() }
                    keyboardController?.show()
                }

                var fieldValue by remember(activeDirectEdit.line.id) {
                    mutableStateOf(
                        androidx.compose.ui.text.input.TextFieldValue(
                            text = activeDirectEdit.draftText,
                            selection = androidx.compose.ui.text.TextRange(activeDirectEdit.draftText.length)
                        )
                    )
                }
                // Keep synced when mini toolbar clears the line
                LaunchedEffect(activeDirectEdit.draftText) {
                    if (activeDirectEdit.draftText != fieldValue.text) {
                        fieldValue = androidx.compose.ui.text.input.TextFieldValue(
                            text = activeDirectEdit.draftText,
                            selection = androidx.compose.ui.text.TextRange(activeDirectEdit.draftText.length)
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .offset { IntOffset(leftPx.roundToInt(), topPx.roundToInt()) }
                        .width(fieldWidthDp)
                        .background(Color(activeDirectEdit.backgroundColorArgb), RoundedCornerShape(3.dp))
                        .border(1.2.dp, Color(0xFF2563EB), RoundedCornerShape(3.dp))
                        .padding(horizontal = 3.dp, vertical = 1.dp)
                ) {
                    androidx.compose.foundation.text.BasicTextField(
                        value = fieldValue,
                        onValueChange = { next ->
                            val clean = next.text.replace('\r', ' ').replace('\n', ' ')
                            fieldValue = if (clean == next.text) next else next.copy(text = clean)
                            onDirectEditTextChange(clean)
                        },
                        textStyle = androidx.compose.ui.text.TextStyle(
                            color = Color(activeDirectEdit.textColorArgb),
                            fontSize = baseFontSp,
                            lineHeight = baseFontSp * 1.18f,
                            fontWeight = if (activeDirectEdit.isBold) FontWeight.Bold else FontWeight.Normal,
                            fontFamily = if (activeDirectEdit.draftText.any { it.code in 0x0900..0x097F }) {
                                AppFonts.NotoSansDevanagariFontFamily
                            } else {
                                androidx.compose.ui.text.font.FontFamily.Default
                            }
                        ),
                        cursorBrush = androidx.compose.ui.graphics.SolidColor(Color(0xFF2563EB)),
                        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                            imeAction = androidx.compose.ui.text.input.ImeAction.Done
                        ),
                        keyboardActions = androidx.compose.foundation.text.KeyboardActions(
                            onDone = {
                                keyboardController?.hide()
                                onCommitDirectEdit()
                            }
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = fieldMinHeightDp)
                            .focusRequester(focusRequester)
                            .testTag("direct_inline_text_field")
                    )
                }
            }

            // 5. Movable & Resizable Text Boxes
            pageState?.textAnnotations?.forEach { textAnn ->
                DraggableTextAnnotationOverlay(
                    textAnn = textAnn,
                    pageWidthPx = pageWidthPx,
                    pageHeightPx = pageHeightPx,
                    pageCoords = pageCoords,
                    fontScaleFactor = pageScaleToA4,
                    isSelected = selectedAnnotationId == textAnn.id,
                    isDrawingMode = (activeTool == EditorToolMode.DRAW || activeTool == EditorToolMode.HIGHLIGHT),
                    onSelect = {
                        onActivatePage(pageIndex)
                        onSelectAnnotation(textAnn.id)
                    },
                    onTapWhenSelected = {
                        onActivatePage(pageIndex)
                        onEditTextAnnotation(pageIndex, textAnn)
                    },
                    onDragStart = {
                        onActivatePage(pageIndex)
                        onSelectAnnotation(textAnn.id)
                        onRecordHistory(pageIndex)
                    },
                    onDragCommit = { newX, newY ->
                        onMoveTextAnnotation(pageIndex, textAnn.id, newX, newY)
                    },
                    onResizeStart = {
                        onActivatePage(pageIndex)
                        onSelectAnnotation(textAnn.id)
                        onRecordHistory(pageIndex)
                    },
                    onResizeCommit = { newFontSizePt ->
                        onResizeTextAnnotation(pageIndex, textAnn.id, newFontSizePt)
                    },
                    onEditClick = { onEditTextAnnotation(pageIndex, textAnn) },
                    onDeleteClick = { onDeleteTextAnnotation(pageIndex, textAnn.id) }
                )
            }

            // 6. Movable & Resizable Stamp Annotations
            pageState?.stampAnnotations?.forEach { stamp ->
                DraggableStampOverlay(
                    stamp = stamp,
                    pageWidthPx = pageWidthPx,
                    pageHeightPx = pageHeightPx,
                    pageCoords = pageCoords,
                    isSelected = selectedAnnotationId == stamp.id,
                    isDrawingMode = (activeTool == EditorToolMode.DRAW || activeTool == EditorToolMode.HIGHLIGHT),
                    onSelect = {
                        onActivatePage(pageIndex)
                        onSelectAnnotation(stamp.id)
                    },
                    onDragStart = {
                        onActivatePage(pageIndex)
                        onSelectAnnotation(stamp.id)
                        onRecordHistory(pageIndex)
                    },
                    onDragCommit = { newX, newY ->
                        onMoveStampAnnotation(pageIndex, stamp.id, newX, newY)
                    },
                    onResizeStart = {
                        onActivatePage(pageIndex)
                        onSelectAnnotation(stamp.id)
                        onRecordHistory(pageIndex)
                    },
                    onResizeCommit = { newScale ->
                        onResizeStampAnnotation(pageIndex, stamp.id, newScale)
                    },
                    onDeleteClick = { onDeleteStampAnnotation(pageIndex, stamp.id) }
                )
            }

            // 7. Movable & Resizable Signature Annotations
            pageState?.signatureAnnotations?.forEach { sig ->
                DraggableSignatureOverlay(
                    sig = sig,
                    pageWidthPx = pageWidthPx,
                    pageHeightPx = pageHeightPx,
                    pageCoords = pageCoords,
                    isSelected = selectedAnnotationId == sig.id,
                    isDrawingMode = (activeTool == EditorToolMode.DRAW || activeTool == EditorToolMode.HIGHLIGHT),
                    onSelect = {
                        onActivatePage(pageIndex)
                        onSelectAnnotation(sig.id)
                    },
                    onDragStart = {
                        onActivatePage(pageIndex)
                        onSelectAnnotation(sig.id)
                        onRecordHistory(pageIndex)
                    },
                    onDragCommit = { newX, newY ->
                        onMoveSignatureAnnotation(pageIndex, sig.id, newX, newY)
                    },
                    onResizeStart = {
                        onActivatePage(pageIndex)
                        onSelectAnnotation(sig.id)
                        onRecordHistory(pageIndex)
                    },
                    onResizeCommit = { newScale ->
                        onResizeSignatureAnnotation(pageIndex, sig.id, newScale)
                    },
                    onDeleteClick = { onDeleteSignatureAnnotation(pageIndex, sig.id) }
                )
            }
        }
    }
}

@Composable
private fun ResizeCornerHandle(
    pageCoords: LayoutCoordinates?,
    currentSizeValue: Float,
    minSizeValue: Float,
    maxSizeValue: Float,
    sensitivityPerDp: Float,
    liveBadgeText: String,
    testTag: String,
    onResizeStart: () -> Unit,
    onResizeLive: (Float) -> Unit,
    onResizeCommit: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current
    var handleCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }
    var isResizing by remember { mutableStateOf(false) }

    val currentPageCoords by rememberUpdatedState(pageCoords)
    val currentValue by rememberUpdatedState(currentSizeValue)
    val currentOnResizeStart by rememberUpdatedState(onResizeStart)
    val currentOnResizeLive by rememberUpdatedState(onResizeLive)
    val currentOnResizeCommit by rememberUpdatedState(onResizeCommit)

    Box(
        modifier = modifier
            .onGloballyPositioned { handleCoords = it }
            .pointerInput(testTag) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    down.consume()
                    val startPagePos = toPageCoordinates(currentPageCoords, handleCoords, down.position)
                    val startValue = currentValue
                    var active = false

                    while (true) {
                        val event = awaitPointerEvent()
                        val pressed = event.changes.filter { it.pressed }
                        if (pressed.isEmpty()) break
                        if (pressed.size >= 2) break

                        val change = pressed.first()
                        change.consume()
                        val currPagePos = toPageCoordinates(currentPageCoords, handleCoords, change.position)
                        val delta = currPagePos - startPagePos

                        if (!active && delta.getDistance() > 3f) {
                            active = true
                            isResizing = true
                            currentOnResizeStart()
                        }
                        if (active) {
                            val dpDelta = (delta.x + delta.y) / (2f * density.density.coerceAtLeast(1f))
                            val nextValue = (startValue + dpDelta * sensitivityPerDp).coerceIn(minSizeValue, maxSizeValue)
                            currentOnResizeLive(nextValue)
                        }
                    }

                    isResizing = false
                    if (active) {
                        currentOnResizeCommit(currentValue)
                    }
                }
            }
            .size(34.dp)
            .testTag(testTag),
        contentAlignment = Alignment.BottomEnd
    ) {
        if (isResizing) {
            Surface(
                color = Color(0xFF111827).copy(alpha = 0.90f),
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .offset(x = (-32).dp, y = (-18).dp)
            ) {
                Text(
                    text = liveBadgeText,
                    color = Color.White,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                )
            }
        }

        Surface(
            color = BrandPrimary,
            shape = CircleShape,
            border = BorderStroke(1.5.dp, Color.White),
            shadowElevation = 3.dp,
            modifier = Modifier.size(24.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Default.OpenInFull,
                    contentDescription = "Drag in or out to resize",
                    tint = Color.White,
                    modifier = Modifier.size(14.dp)
                )
            }
        }
    }
}

@Composable
internal fun DraggableTextAnnotationOverlay(
    textAnn: TextAnnotation,
    pageWidthPx: Float,
    pageHeightPx: Float,
    pageCoords: LayoutCoordinates? = null,
    fontScaleFactor: Float,
    isSelected: Boolean,
    isDrawingMode: Boolean,
    onSelect: () -> Unit,
    onTapWhenSelected: () -> Unit,
    onDragStart: () -> Unit,
    onDragCommit: (newX: Float, newY: Float) -> Unit,
    onResizeStart: () -> Unit = {},
    onResizeCommit: (newFontSizePt: Float) -> Unit = {},
    onEditClick: () -> Unit,
    onDeleteClick: () -> Unit
) {
    val density = LocalDensity.current
    val font = AppFonts.SupportedFont.fromId(textAnn.fontFamilyId)
    var liveXPercent by remember(textAnn.id, textAnn.xPercent) { mutableFloatStateOf(textAnn.xPercent) }
    var liveYPercent by remember(textAnn.id, textAnn.yPercent) { mutableFloatStateOf(textAnn.yPercent) }
    var liveFontSizePt by remember(textAnn.id, textAnn.fontSizePt) { mutableFloatStateOf(textAnn.fontSizePt) }
    var boxSize by remember { mutableStateOf(IntSize.Zero) }
    var boxCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }

    val currentIsSelected by rememberUpdatedState(isSelected)
    val currentPageCoords by rememberUpdatedState(pageCoords)
    val currentPageWidthPx by rememberUpdatedState(pageWidthPx)
    val currentPageHeightPx by rememberUpdatedState(pageHeightPx)
    val currentOnSelect by rememberUpdatedState(onSelect)
    val currentOnTapWhenSelected by rememberUpdatedState(onTapWhenSelected)
    val currentOnDragStart by rememberUpdatedState(onDragStart)
    val currentOnDragCommit by rememberUpdatedState(onDragCommit)

    val topPillReservePx = with(density) { 26.dp.roundToPx() }
    val showPillBelow = (liveYPercent * pageHeightPx) < (topPillReservePx + with(density) { 8.dp.toPx() })
    val yLayoutShiftPx = if (isSelected && !showPillBelow) topPillReservePx else 0
    val availableWidthDp = with(density) {
        ((1f - liveXPercent).coerceIn(0.25f, 0.96f) * pageWidthPx).toDp()
    }.coerceAtLeast(88.dp)

    Box(
        modifier = Modifier
            .offset {
                IntOffset(
                    x = (liveXPercent * pageWidthPx).roundToInt(),
                    y = ((liveYPercent * pageHeightPx).roundToInt() - yLayoutShiftPx).coerceAtLeast(0)
                )
            }
            .onGloballyPositioned { boxCoords = it }
            .onSizeChanged { boxSize = it }
            .then(
                if (isDrawingMode) {
                    Modifier
                } else {
                    Modifier.pointerInput(textAnn.id) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = true)
                            down.consume()
                            val downTime = down.uptimeMillis
                            val startX = liveXPercent
                            val startY = liveYPercent
                            val downPagePos = toPageCoordinates(
                                currentPageCoords,
                                boxCoords,
                                down.position,
                                startX * currentPageWidthPx,
                                startY * currentPageHeightPx
                            )
                            var dragging = false
                            var releaseTime = downTime
                            var upConsumedByChild = false
                            val dragSlop = minOf(viewConfiguration.touchSlop, with(density) { 5.dp.toPx() })

                            while (true) {
                                val event = awaitPointerEvent()
                                val pressed = event.changes.filter { it.pressed }
                                if (pressed.isEmpty()) {
                                    upConsumedByChild = event.changes.any { it.isConsumed }
                                    event.changes.firstOrNull()?.let { releaseTime = it.uptimeMillis }
                                    break
                                }
                                if (pressed.size >= 2) {
                                    break
                                }
                                val change = pressed.first()
                                releaseTime = change.uptimeMillis
                                change.consume()

                                val wPx = currentPageWidthPx.coerceAtLeast(1f)
                                val hPx = currentPageHeightPx.coerceAtLeast(1f)
                                val currPagePos = toPageCoordinates(
                                    currentPageCoords,
                                    boxCoords,
                                    change.position,
                                    liveXPercent * wPx,
                                    liveYPercent * hPx
                                )
                                val totalDelta = currPagePos - downPagePos

                                if (!dragging && totalDelta.getDistance() > dragSlop) {
                                    dragging = true
                                    currentOnDragStart()
                                }
                                if (dragging) {
                                    val clampedW = minOf(boxSize.width.toFloat(), wPx * 0.7f).coerceAtLeast(32f)
                                    val clampedH = minOf(boxSize.height.toFloat(), hPx * 0.7f).coerceAtLeast(24f)
                                    val maxX = ((wPx - clampedW) / wPx).coerceIn(0.05f, 0.94f)
                                    val maxY = ((hPx - clampedH) / hPx).coerceIn(0.05f, 0.95f)
                                    liveXPercent = (startX + totalDelta.x / wPx).coerceIn(0f, maxX)
                                    liveYPercent = (startY + totalDelta.y / hPx).coerceIn(0f, maxY)
                                }
                            }

                            if (dragging) {
                                currentOnDragCommit(liveXPercent, liveYPercent)
                            } else if (!upConsumedByChild && releaseTime - downTime < 350L) {
                                if (currentIsSelected) {
                                    currentOnTapWhenSelected()
                                } else {
                                    currentOnSelect()
                                }
                            }
                        }
                    }
                }
            )
            .testTag("editor_text_box_${textAnn.id}")
    ) {
        val actionPill: @Composable () -> Unit = {
            Surface(
                color = BrandPrimary,
                shape = RoundedCornerShape(12.dp),
                shadowElevation = 3.dp,
                modifier = Modifier.height(32.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                    modifier = Modifier.padding(horizontal = 6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.OpenWith,
                        contentDescription = "Drag to move",
                        tint = Color.White,
                        modifier = Modifier.size(13.dp)
                    )
                    Text(
                        text = "Move",
                        color = Color.White,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Medium
                    )
                    Spacer(modifier = Modifier.width(2.dp))
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(width = 30.dp, height = 30.dp)
                            .clip(CircleShape)
                            .clickable(onClick = onEditClick)
                            .testTag("editor_text_box_edit_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Edit,
                            contentDescription = "Edit text",
                            tint = Color.White,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(width = 30.dp, height = 30.dp)
                            .clip(CircleShape)
                            .clickable(onClick = onDeleteClick)
                            .testTag("editor_text_box_delete_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Delete,
                            contentDescription = "Delete text",
                            tint = Color(0xFFFEE2E2),
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
        }

        Column {
            if (isSelected && !showPillBelow) {
                actionPill()
                Spacer(modifier = Modifier.height(3.dp))
            }

            Box {
                Box(
                    modifier = Modifier
                        .padding(
                            end = if (isSelected) 12.dp else 0.dp,
                            bottom = if (isSelected) 12.dp else 0.dp
                        )
                        .widthIn(max = availableWidthDp)
                        .background(
                            color = textAnn.backgroundColor?.let { Color(it) } ?: Color.Transparent,
                            shape = RoundedCornerShape(4.dp)
                        )
                        .then(
                            when {
                                isSelected -> Modifier.border(1.5.dp, BrandPrimary, RoundedCornerShape(4.dp))
                                textAnn.backgroundColor != null -> Modifier.border(0.8.dp, Color(0xFFCBD5E1), RoundedCornerShape(4.dp))
                                else -> Modifier
                            }
                        )
                        .padding(horizontal = 6.dp, vertical = 3.dp)
                ) {
                    Text(
                        text = textAnn.text,
                        color = Color(textAnn.color),
                        fontSize = (liveFontSizePt * fontScaleFactor).sp,
                        fontFamily = font.fontFamily,
                        fontWeight = if (textAnn.isBold) FontWeight.Bold else FontWeight.Normal
                    )
                }

                if (isSelected && !isDrawingMode) {
                    ResizeCornerHandle(
                        pageCoords = pageCoords,
                        currentSizeValue = liveFontSizePt,
                        minSizeValue = 10f,
                        maxSizeValue = 48f,
                        sensitivityPerDp = 0.22f,
                        liveBadgeText = "${liveFontSizePt.roundToInt()}pt",
                        testTag = "editor_text_box_resize_handle",
                        onResizeStart = onResizeStart,
                        onResizeLive = { liveFontSizePt = it },
                        onResizeCommit = onResizeCommit,
                        modifier = Modifier.align(Alignment.BottomEnd)
                    )
                }
            }

            if (isSelected && showPillBelow) {
                Spacer(modifier = Modifier.height(2.dp))
                actionPill()
            }
        }
    }
}

@Composable
private fun DraggableStampOverlay(
    stamp: StampAnnotation,
    pageWidthPx: Float,
    pageHeightPx: Float,
    pageCoords: LayoutCoordinates?,
    isSelected: Boolean,
    isDrawingMode: Boolean,
    onSelect: () -> Unit,
    onDragStart: () -> Unit,
    onDragCommit: (newX: Float, newY: Float) -> Unit,
    onResizeStart: () -> Unit,
    onResizeCommit: (newScale: Float) -> Unit,
    onDeleteClick: () -> Unit
) {
    val density = LocalDensity.current
    var liveXPercent by remember(stamp.id, stamp.xPercent) { mutableFloatStateOf(stamp.xPercent) }
    var liveYPercent by remember(stamp.id, stamp.yPercent) { mutableFloatStateOf(stamp.yPercent) }
    var liveScale by remember(stamp.id, stamp.scale) { mutableFloatStateOf(stamp.scale) }
    var boxSize by remember { mutableStateOf(IntSize.Zero) }
    var boxCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }

    val currentPageCoords by rememberUpdatedState(pageCoords)
    val currentPageWidthPx by rememberUpdatedState(pageWidthPx)
    val currentPageHeightPx by rememberUpdatedState(pageHeightPx)
    val currentOnSelect by rememberUpdatedState(onSelect)
    val currentOnDragStart by rememberUpdatedState(onDragStart)
    val currentOnDragCommit by rememberUpdatedState(onDragCommit)

    val topBarReservePx = with(density) { 24.dp.roundToPx() }
    val showPillBelow = (liveYPercent * pageHeightPx) < (topBarReservePx + with(density) { 8.dp.toPx() })
    val yShiftPx = if (isSelected && !showPillBelow) topBarReservePx else 0

    Box(
        modifier = Modifier
            .offset {
                IntOffset(
                    x = (liveXPercent * pageWidthPx).roundToInt(),
                    y = ((liveYPercent * pageHeightPx).roundToInt() - yShiftPx).coerceAtLeast(0)
                )
            }
            .onGloballyPositioned { boxCoords = it }
            .onSizeChanged { boxSize = it }
            .then(
                if (isDrawingMode) {
                    Modifier
                } else {
                    Modifier.pointerInput(stamp.id) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = true)
                            down.consume()
                            val downTime = down.uptimeMillis
                            val startX = liveXPercent
                            val startY = liveYPercent
                            val downPagePos = toPageCoordinates(
                                currentPageCoords,
                                boxCoords,
                                down.position,
                                startX * currentPageWidthPx,
                                startY * currentPageHeightPx
                            )
                            var dragging = false
                            var releaseTime = downTime
                            var upConsumedByChild = false
                            val dragSlop = minOf(viewConfiguration.touchSlop, with(density) { 5.dp.toPx() })

                            while (true) {
                                val event = awaitPointerEvent()
                                val pressed = event.changes.filter { it.pressed }
                                if (pressed.isEmpty()) {
                                    upConsumedByChild = event.changes.any { it.isConsumed }
                                    event.changes.firstOrNull()?.let { releaseTime = it.uptimeMillis }
                                    break
                                }
                                if (pressed.size >= 2) break
                                val change = pressed.first()
                                releaseTime = change.uptimeMillis
                                change.consume()

                                val wPx = currentPageWidthPx.coerceAtLeast(1f)
                                val hPx = currentPageHeightPx.coerceAtLeast(1f)
                                val currPagePos = toPageCoordinates(
                                    currentPageCoords,
                                    boxCoords,
                                    change.position,
                                    liveXPercent * wPx,
                                    liveYPercent * hPx
                                )
                                val totalDelta = currPagePos - downPagePos

                                if (!dragging && totalDelta.getDistance() > dragSlop) {
                                    dragging = true
                                    currentOnDragStart()
                                }
                                if (dragging) {
                                    val maxX = ((wPx - boxSize.width.toFloat().coerceAtLeast(32f)) / wPx).coerceIn(0.05f, 0.92f)
                                    val maxY = ((hPx - boxSize.height.toFloat().coerceAtLeast(24f)) / hPx).coerceIn(0.05f, 0.94f)
                                    liveXPercent = (startX + totalDelta.x / wPx).coerceIn(0f, maxX)
                                    liveYPercent = (startY + totalDelta.y / hPx).coerceIn(0f, maxY)
                                }
                            }

                            if (dragging) {
                                currentOnDragCommit(liveXPercent, liveYPercent)
                            } else if (!upConsumedByChild && releaseTime - downTime < 350L) {
                                currentOnSelect()
                            }
                        }
                    }
                }
            )
            .testTag("editor_stamp_${stamp.id}")
    ) {
        val deletePill: @Composable () -> Unit = {
            Surface(
                color = BrandCrimson,
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier.height(21.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Default.Delete,
                        contentDescription = "Delete stamp",
                        tint = Color.White,
                        modifier = Modifier
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                            .size(14.dp)
                            .clickable(onClick = onDeleteClick)
                    )
                }
            }
        }

        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            if (isSelected && !showPillBelow) {
                deletePill()
                Spacer(modifier = Modifier.height(3.dp))
            }

            Box {
                Box(
                    modifier = Modifier
                        .padding(
                            end = if (isSelected) 12.dp else 0.dp,
                            bottom = if (isSelected) 12.dp else 0.dp
                        )
                        .rotate(stamp.rotationAngle)
                        .border(2.dp, Color(stamp.stampType.color), RoundedCornerShape(6.dp))
                        .padding(
                            horizontal = (10f * liveScale).dp,
                            vertical = (6f * liveScale).dp
                        )
                ) {
                    Text(
                        text = if (stamp.customText.isNotBlank()) stamp.customText else stamp.stampType.title,
                        color = Color(stamp.stampType.color),
                        fontSize = (12f * liveScale).sp,
                        fontWeight = FontWeight.Bold
                    )
                }

                if (isSelected && !isDrawingMode) {
                    ResizeCornerHandle(
                        pageCoords = pageCoords,
                        currentSizeValue = liveScale,
                        minSizeValue = 0.55f,
                        maxSizeValue = 2.2f,
                        sensitivityPerDp = 0.01f,
                        liveBadgeText = "${(liveScale * 100).roundToInt()}%",
                        testTag = "editor_stamp_resize_handle_${stamp.id}",
                        onResizeStart = onResizeStart,
                        onResizeLive = { liveScale = it },
                        onResizeCommit = onResizeCommit,
                        modifier = Modifier.align(Alignment.BottomEnd)
                    )
                }
            }

            if (isSelected && showPillBelow) {
                Spacer(modifier = Modifier.height(2.dp))
                deletePill()
            }
        }
    }
}

@Composable
private fun DraggableSignatureOverlay(
    sig: SignatureAnnotation,
    pageWidthPx: Float,
    pageHeightPx: Float,
    pageCoords: LayoutCoordinates?,
    isSelected: Boolean,
    isDrawingMode: Boolean,
    onSelect: () -> Unit,
    onDragStart: () -> Unit,
    onDragCommit: (newX: Float, newY: Float) -> Unit,
    onResizeStart: () -> Unit,
    onResizeCommit: (newScale: Float) -> Unit,
    onDeleteClick: () -> Unit
) {
    val density = LocalDensity.current
    var liveXPercent by remember(sig.id, sig.xPercent) { mutableFloatStateOf(sig.xPercent) }
    var liveYPercent by remember(sig.id, sig.yPercent) { mutableFloatStateOf(sig.yPercent) }
    var liveScale by remember(sig.id, sig.scale) { mutableFloatStateOf(sig.scale) }
    var boxCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }

    val boxW = (pageWidthPx * 0.35f * liveScale).coerceAtLeast(60f)
    val boxH = (pageHeightPx * 0.16f * liveScale).coerceAtLeast(36f)
    val boxWDp = with(density) { boxW.toDp() }
    val boxHDp = with(density) { boxH.toDp() }

    val currentPageCoords by rememberUpdatedState(pageCoords)
    val currentPageWidthPx by rememberUpdatedState(pageWidthPx)
    val currentPageHeightPx by rememberUpdatedState(pageHeightPx)
    val currentOnSelect by rememberUpdatedState(onSelect)
    val currentOnDragStart by rememberUpdatedState(onDragStart)
    val currentOnDragCommit by rememberUpdatedState(onDragCommit)

    val topBarReservePx = with(density) { 24.dp.roundToPx() }
    val showPillBelow = (liveYPercent * pageHeightPx) < (topBarReservePx + with(density) { 8.dp.toPx() })
    val yShiftPx = if (isSelected && !showPillBelow) topBarReservePx else 0

    Box(
        modifier = Modifier
            .offset {
                IntOffset(
                    x = (liveXPercent * pageWidthPx).roundToInt(),
                    y = ((liveYPercent * pageHeightPx).roundToInt() - yShiftPx).coerceAtLeast(0)
                )
            }
            .onGloballyPositioned { boxCoords = it }
            .then(
                if (isDrawingMode) {
                    Modifier
                } else {
                    Modifier.pointerInput(sig.id) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = true)
                            down.consume()
                            val downTime = down.uptimeMillis
                            val startX = liveXPercent
                            val startY = liveYPercent
                            val downPagePos = toPageCoordinates(
                                currentPageCoords,
                                boxCoords,
                                down.position,
                                startX * currentPageWidthPx,
                                startY * currentPageHeightPx
                            )
                            var dragging = false
                            var releaseTime = downTime
                            var upConsumedByChild = false
                            val dragSlop = minOf(viewConfiguration.touchSlop, with(density) { 5.dp.toPx() })

                            while (true) {
                                val event = awaitPointerEvent()
                                val pressed = event.changes.filter { it.pressed }
                                if (pressed.isEmpty()) {
                                    upConsumedByChild = event.changes.any { it.isConsumed }
                                    event.changes.firstOrNull()?.let { releaseTime = it.uptimeMillis }
                                    break
                                }
                                if (pressed.size >= 2) break
                                val change = pressed.first()
                                releaseTime = change.uptimeMillis
                                change.consume()

                                val wPx = currentPageWidthPx.coerceAtLeast(1f)
                                val hPx = currentPageHeightPx.coerceAtLeast(1f)
                                val currPagePos = toPageCoordinates(
                                    currentPageCoords,
                                    boxCoords,
                                    change.position,
                                    liveXPercent * wPx,
                                    liveYPercent * hPx
                                )
                                val totalDelta = currPagePos - downPagePos

                                if (!dragging && totalDelta.getDistance() > dragSlop) {
                                    dragging = true
                                    currentOnDragStart()
                                }
                                if (dragging) {
                                    val maxX = ((wPx - boxW) / wPx).coerceIn(0.05f, 0.90f)
                                    val maxY = ((hPx - boxH) / hPx).coerceIn(0.05f, 0.92f)
                                    liveXPercent = (startX + totalDelta.x / wPx).coerceIn(0f, maxX)
                                    liveYPercent = (startY + totalDelta.y / hPx).coerceIn(0f, maxY)
                                }
                            }

                            if (dragging) {
                                currentOnDragCommit(liveXPercent, liveYPercent)
                            } else if (!upConsumedByChild && releaseTime - downTime < 350L) {
                                currentOnSelect()
                            }
                        }
                    }
                }
            )
            .testTag("editor_signature_${sig.id}")
    ) {
        val deletePill: @Composable () -> Unit = {
            Surface(
                color = BrandCrimson,
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier.height(21.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Default.Delete,
                        contentDescription = "Delete signature",
                        tint = Color.White,
                        modifier = Modifier
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                            .size(14.dp)
                            .clickable(onClick = onDeleteClick)
                    )
                }
            }
        }

        Column {
            if (isSelected && !showPillBelow) {
                deletePill()
                Spacer(modifier = Modifier.height(3.dp))
            }

            Box {
                Canvas(
                    modifier = Modifier
                        .padding(
                            end = if (isSelected) 12.dp else 0.dp,
                            bottom = if (isSelected) 12.dp else 0.dp
                        )
                        .width(boxWDp)
                        .height(boxHDp)
                        .then(
                            if (isSelected) {
                                Modifier.border(1.5.dp, BrandPrimary, RoundedCornerShape(6.dp))
                            } else {
                                Modifier
                            }
                        )
                ) {
                    sig.strokes.forEach { stroke ->
                        if (stroke.points.size >= 2) {
                            val path = Path()
                            val first = stroke.points.first()
                            path.moveTo(first.x * size.width, first.y * size.height)
                            for (i in 1 until stroke.points.size) {
                                val p = stroke.points[i]
                                path.lineTo(p.x * size.width, p.y * size.height)
                            }
                            drawPath(
                                path = path,
                                color = Color(stroke.color),
                                style = Stroke(width = stroke.strokeWidth)
                            )
                        }
                    }
                }

                if (isSelected && !isDrawingMode) {
                    ResizeCornerHandle(
                        pageCoords = pageCoords,
                        currentSizeValue = liveScale,
                        minSizeValue = 0.55f,
                        maxSizeValue = 2.2f,
                        sensitivityPerDp = 0.01f,
                        liveBadgeText = "${(liveScale * 100).roundToInt()}%",
                        testTag = "editor_signature_resize_handle_${sig.id}",
                        onResizeStart = onResizeStart,
                        onResizeLive = { liveScale = it },
                        onResizeCommit = onResizeCommit,
                        modifier = Modifier.align(Alignment.BottomEnd)
                    )
                }
            }

            if (isSelected && showPillBelow) {
                Spacer(modifier = Modifier.height(2.dp))
                deletePill()
            }
        }
    }
}

@Composable
internal fun TextAnnotationDialog(
    initialAnnotation: TextAnnotation?,
    defaultColor: Long,
    onDismiss: () -> Unit,
    onSave: (
        text: String,
        color: Long,
        fontSizePt: Float,
        backgroundColor: Long?,
        isBold: Boolean,
        fontFamilyId: String
    ) -> Unit,
    onDelete: (() -> Unit)? = null
) {
    val context = LocalContext.current
    var annotationText by remember(initialAnnotation) { mutableStateOf(initialAnnotation?.text.orEmpty()) }
    var selectedFontId by remember(initialAnnotation) { mutableStateOf(initialAnnotation?.fontFamilyId ?: "DEFAULT") }
    var isBold by remember(initialAnnotation) { mutableStateOf(initialAnnotation?.isBold ?: false) }
    var fontSizePt by remember(initialAnnotation) { mutableFloatStateOf((initialAnnotation?.fontSizePt ?: 16f).coerceIn(10f, 48f)) }
    var textColor by remember(initialAnnotation) { mutableStateOf(initialAnnotation?.color ?: defaultColor) }
    var boxBackground by remember(initialAnnotation) {
        mutableStateOf(
            if (initialAnnotation != null) initialAnnotation.backgroundColor else 0xFFFFFFFFL
        )
    }

    val textColors = listOf(0xFF1E3A8A, 0xFF000000, 0xFFDC2626, 0xFF16A34A, 0xFFD97706, 0xFF7C3AED)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = if (initialAnnotation != null) "Edit Text Box" else "Add Text Box",
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column {
                OutlinedTextField(
                    value = annotationText,
                    onValueChange = { annotationText = it },
                    label = { Text("Enter text (Hindi / English)") },
                    minLines = 2,
                    maxLines = 4,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("editor_annotation_text_field"),
                    trailingIcon = {
                        Row {
                            if (annotationText.isNotEmpty()) {
                                IconButton(onClick = { annotationText = "" }) {
                                    Icon(Icons.Default.Close, contentDescription = "Clear", tint = TextSecondary)
                                }
                            }
                            IconButton(
                                onClick = {
                                    val clip = readFromClipboard(context)
                                    if (clip.isNullOrBlank()) {
                                        android.widget.Toast.makeText(context, "Clipboard is empty", android.widget.Toast.LENGTH_SHORT).show()
                                    } else {
                                        annotationText = if (annotationText.isBlank()) clip else "$annotationText $clip"
                                    }
                                },
                                modifier = Modifier.testTag("editor_annotation_paste_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.ContentPaste,
                                    contentDescription = "Paste from Clipboard",
                                    tint = BrandPrimary
                                )
                            }
                        }
                    }
                )

                Spacer(modifier = Modifier.height(10.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Size: ${fontSizePt.roundToInt()}pt", fontSize = 12.sp, color = TextSecondary)
                    FilterChip(
                        selected = isBold,
                        onClick = { isBold = !isBold },
                        label = { Text("Bold", fontSize = 11.sp, fontWeight = FontWeight.Bold) }
                    )
                }

                Slider(
                    value = fontSizePt,
                    onValueChange = { fontSizePt = it },
                    valueRange = 10f..48f
                )

                Text("Box Background:", fontSize = 12.sp, color = TextSecondary)
                Spacer(modifier = Modifier.height(4.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(
                        selected = boxBackground == 0xFFFFFFFFL,
                        onClick = { boxBackground = 0xFFFFFFFFL },
                        label = { Text("White Box", fontSize = 11.sp) }
                    )
                    FilterChip(
                        selected = boxBackground == 0xFFFEF9C3L,
                        onClick = { boxBackground = 0xFFFEF9C3L },
                        label = { Text("Note Box", fontSize = 11.sp) }
                    )
                    FilterChip(
                        selected = boxBackground == null,
                        onClick = { boxBackground = null },
                        label = { Text("Plain", fontSize = 11.sp) }
                    )
                }

                Spacer(modifier = Modifier.height(8.dp))
                Text("Text Color:", fontSize = 12.sp, color = TextSecondary)
                Spacer(modifier = Modifier.height(4.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    textColors.forEach { c ->
                        val isSel = textColor == c
                        Box(
                            modifier = Modifier
                                .size(24.dp)
                                .clip(CircleShape)
                                .background(Color(c))
                                .border(
                                    width = if (isSel) 2.5.dp else 1.dp,
                                    color = if (isSel) BrandCrimson else Color.LightGray,
                                    shape = CircleShape
                                )
                                .clickable { textColor = c }
                        )
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))
                Text("Select Font:", fontSize = 12.sp, color = TextSecondary)
                Spacer(modifier = Modifier.height(4.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(AppFonts.SupportedFont.entries.toTypedArray()) { font ->
                        val isSel = font.id == selectedFontId
                        FilterChip(
                            selected = isSel,
                            onClick = { selectedFontId = font.id },
                            label = { Text(font.displayName, fontSize = 11.sp, fontFamily = font.fontFamily) }
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val trimmed = annotationText.trim()
                    if (trimmed.isNotEmpty()) {
                        onSave(trimmed, textColor, fontSizePt, boxBackground, isBold, selectedFontId)
                    } else {
                        android.widget.Toast.makeText(
                            context,
                            "Please enter some text first",
                            android.widget.Toast.LENGTH_SHORT
                        ).show()
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = BrandPrimary),
                modifier = Modifier.testTag("editor_text_dialog_confirm_button")
            ) {
                Text(if (initialAnnotation != null) "Save" else "Insert Text")
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (onDelete != null) {
                    TextButton(onClick = onDelete) {
                        Text("Delete", color = BrandCrimson)
                    }
                }
                TextButton(onClick = onDismiss) {
                    Text("Cancel")
                }
            }
        }
    )
}
