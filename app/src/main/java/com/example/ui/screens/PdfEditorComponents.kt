package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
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
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import kotlin.math.roundToInt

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
    onEditTextAnnotation: (pageIndex: Int, ann: TextAnnotation) -> Unit,
    onDeleteTextAnnotation: (pageIndex: Int, id: String) -> Unit,
    onMoveStampAnnotation: (pageIndex: Int, id: String, newX: Float, newY: Float) -> Unit,
    onDeleteStampAnnotation: (pageIndex: Int, id: String) -> Unit,
    onMoveSignatureAnnotation: (pageIndex: Int, id: String, newX: Float, newY: Float) -> Unit,
    onDeleteSignatureAnnotation: (pageIndex: Int, id: String) -> Unit,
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
    val currentActiveTool by rememberUpdatedState(activeTool)
    val currentSelectedColor by rememberUpdatedState(selectedColor)
    val currentHighlightColor by rememberUpdatedState(selectedHighlightColor)
    val currentStrokeWidth by rememberUpdatedState(strokeWidth)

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
                .pointerInput(pageIndex, currentActiveTool == EditorToolMode.TEXT, pageWidthPx, pageHeightPx) {
                    if (currentActiveTool == EditorToolMode.TEXT) {
                        detectTapGestures { tapOffset ->
                            onActivatePage(pageIndex)
                            onSelectAnnotation(null)
                            val xPct = (tapOffset.x / pageWidthPx).coerceIn(0.05f, 0.78f)
                            val yPct = (tapOffset.y / pageHeightPx).coerceIn(0.05f, 0.85f)
                            onTapPageForText(pageIndex, xPct, yPct)
                        }
                    } else if (currentActiveTool != EditorToolMode.DRAW && currentActiveTool != EditorToolMode.HIGHLIGHT) {
                        // Observe taps passively without consuming pointer events so SmoothZoomableBox double-tap zoom works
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
                        detectDragGestures(
                            onDragStart = { offset ->
                                onActivatePage(pageIndex)
                                onSelectAnnotation(null)
                                val pt = DrawingPoint(
                                    x = (offset.x / size.width).coerceIn(0f, 1f),
                                    y = (offset.y / size.height).coerceIn(0f, 1f)
                                )
                                livePoints = listOf(pt)
                            },
                            onDrag = { change, _ ->
                                change.consume()
                                val pt = DrawingPoint(
                                    x = (change.position.x / size.width).coerceIn(0f, 1f),
                                    y = (change.position.y / size.height).coerceIn(0f, 1f)
                                )
                                livePoints = livePoints + pt
                            },
                            onDragEnd = {
                                if (livePoints.size >= 2) {
                                    val isHighlight = currentActiveTool == EditorToolMode.HIGHLIGHT
                                    val stroke = DrawingStroke(
                                        points = livePoints,
                                        color = if (isHighlight) currentHighlightColor else currentSelectedColor,
                                        strokeWidth = if (isHighlight) currentStrokeWidth * 3f else currentStrokeWidth,
                                        isHighlighter = isHighlight
                                    )
                                    onCommitStroke(pageIndex, stroke)
                                }
                                livePoints = emptyList()
                            },
                            onDragCancel = {
                                livePoints = emptyList()
                            }
                        )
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

            // 5. Movable Text Boxes / Text Annotations
            pageState?.textAnnotations?.forEach { textAnn ->
                DraggableTextAnnotationOverlay(
                    textAnn = textAnn,
                    pageWidthPx = pageWidthPx,
                    pageHeightPx = pageHeightPx,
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
                    onEditClick = { onEditTextAnnotation(pageIndex, textAnn) },
                    onDeleteClick = { onDeleteTextAnnotation(pageIndex, textAnn.id) }
                )
            }

            // 6. Movable Stamp Annotations
            pageState?.stampAnnotations?.forEach { stamp ->
                DraggableStampOverlay(
                    stamp = stamp,
                    pageWidthPx = pageWidthPx,
                    pageHeightPx = pageHeightPx,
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
                    onDeleteClick = { onDeleteStampAnnotation(pageIndex, stamp.id) }
                )
            }

            // 7. Movable Signature Annotations
            pageState?.signatureAnnotations?.forEach { sig ->
                DraggableSignatureOverlay(
                    sig = sig,
                    pageWidthPx = pageWidthPx,
                    pageHeightPx = pageHeightPx,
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
                    onDeleteClick = { onDeleteSignatureAnnotation(pageIndex, sig.id) }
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
    fontScaleFactor: Float,
    isSelected: Boolean,
    isDrawingMode: Boolean,
    onSelect: () -> Unit,
    onTapWhenSelected: () -> Unit,
    onDragStart: () -> Unit,
    onDragCommit: (newX: Float, newY: Float) -> Unit,
    onEditClick: () -> Unit,
    onDeleteClick: () -> Unit
) {
    val font = AppFonts.SupportedFont.fromId(textAnn.fontFamilyId)
    var liveXPercent by remember(textAnn.id, textAnn.xPercent) { mutableFloatStateOf(textAnn.xPercent) }
    var liveYPercent by remember(textAnn.id, textAnn.yPercent) { mutableFloatStateOf(textAnn.yPercent) }
    var boxSize by remember { mutableStateOf(IntSize.Zero) }

    val currentIsSelected by rememberUpdatedState(isSelected)
    val currentPageWidthPx by rememberUpdatedState(pageWidthPx)
    val currentPageHeightPx by rememberUpdatedState(pageHeightPx)
    val currentOnSelect by rememberUpdatedState(onSelect)
    val currentOnTapWhenSelected by rememberUpdatedState(onTapWhenSelected)
    val currentOnDragStart by rememberUpdatedState(onDragStart)
    val currentOnDragCommit by rememberUpdatedState(onDragCommit)

    Box(
        modifier = Modifier
            .offset {
                IntOffset(
                    x = (liveXPercent * pageWidthPx).roundToInt(),
                    y = (liveYPercent * pageHeightPx).roundToInt()
                )
            }
            .onSizeChanged { boxSize = it }
            .then(
                if (isDrawingMode) {
                    Modifier
                } else {
                    Modifier.pointerInput(textAnn.id) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            down.consume()
                            val downTime = down.uptimeMillis
                            var lastPos = down.position
                            var totalDist = 0f
                            var dragging = false
                            var releaseTime = downTime
                            var upConsumedByChild = false

                            while (true) {
                                val event = awaitPointerEvent()
                                val pressed = event.changes.filter { it.pressed }
                                if (pressed.isEmpty()) {
                                    upConsumedByChild = event.changes.any { it.isConsumed }
                                    event.changes.firstOrNull()?.let { releaseTime = it.uptimeMillis }
                                    break
                                }
                                if (pressed.size >= 2) {
                                    // Yield to two-finger pinch zoom if user places second finger
                                    break
                                }
                                val change = pressed.first()
                                releaseTime = change.uptimeMillis
                                change.consume()
                                val delta = change.position - lastPos
                                lastPos = change.position
                                totalDist += delta.getDistance()

                                if (!dragging && totalDist > viewConfiguration.touchSlop) {
                                    dragging = true
                                    currentOnDragStart()
                                }
                                if (dragging) {
                                    val wPx = currentPageWidthPx.coerceAtLeast(1f)
                                    val hPx = currentPageHeightPx.coerceAtLeast(1f)
                                    val maxX = ((wPx - boxSize.width.toFloat().coerceAtLeast(32f)) / wPx).coerceIn(0.05f, 0.94f)
                                    val maxY = ((hPx - boxSize.height.toFloat().coerceAtLeast(24f)) / hPx).coerceIn(0.05f, 0.95f)
                                    liveXPercent = (liveXPercent + delta.x / wPx).coerceIn(0f, maxX)
                                    liveYPercent = (liveYPercent + delta.y / hPx).coerceIn(0f, maxY)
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
        Column {
            if (isSelected) {
                Surface(
                    color = BrandPrimary,
                    shape = RoundedCornerShape(10.dp),
                    shadowElevation = 3.dp,
                    modifier = Modifier.padding(bottom = 3.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.OpenWith,
                            contentDescription = "Drag to move",
                            tint = Color.White,
                            modifier = Modifier.size(12.dp)
                        )
                        Text(
                            text = "Drag",
                            color = Color.White,
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Medium
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Icon(
                            imageVector = Icons.Default.Edit,
                            contentDescription = "Edit text",
                            tint = Color.White,
                            modifier = Modifier
                                .size(16.dp)
                                .clickable(onClick = onEditClick)
                                .testTag("editor_text_box_edit_button")
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Icon(
                            imageVector = Icons.Default.Delete,
                            contentDescription = "Delete text",
                            tint = Color(0xFFFEE2E2),
                            modifier = Modifier
                                .size(16.dp)
                                .clickable(onClick = onDeleteClick)
                                .testTag("editor_text_box_delete_button")
                        )
                    }
                }
            }

            Box(
                modifier = Modifier
                    .widthIn(max = 260.dp)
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
                    fontSize = (textAnn.fontSizePt * fontScaleFactor).sp,
                    fontFamily = font.fontFamily,
                    fontWeight = if (textAnn.isBold) FontWeight.Bold else FontWeight.Normal
                )
            }
        }
    }
}

@Composable
private fun DraggableStampOverlay(
    stamp: StampAnnotation,
    pageWidthPx: Float,
    pageHeightPx: Float,
    isSelected: Boolean,
    isDrawingMode: Boolean,
    onSelect: () -> Unit,
    onDragStart: () -> Unit,
    onDragCommit: (newX: Float, newY: Float) -> Unit,
    onDeleteClick: () -> Unit
) {
    var liveXPercent by remember(stamp.id, stamp.xPercent) { mutableFloatStateOf(stamp.xPercent) }
    var liveYPercent by remember(stamp.id, stamp.yPercent) { mutableFloatStateOf(stamp.yPercent) }
    var boxSize by remember { mutableStateOf(IntSize.Zero) }

    val currentPageWidthPx by rememberUpdatedState(pageWidthPx)
    val currentPageHeightPx by rememberUpdatedState(pageHeightPx)
    val currentOnSelect by rememberUpdatedState(onSelect)
    val currentOnDragStart by rememberUpdatedState(onDragStart)
    val currentOnDragCommit by rememberUpdatedState(onDragCommit)

    Box(
        modifier = Modifier
            .offset {
                IntOffset(
                    x = (liveXPercent * pageWidthPx).roundToInt(),
                    y = (liveYPercent * pageHeightPx).roundToInt()
                )
            }
            .onSizeChanged { boxSize = it }
            .then(
                if (isDrawingMode) {
                    Modifier
                } else {
                    Modifier.pointerInput(stamp.id) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            down.consume()
                            val downTime = down.uptimeMillis
                            var lastPos = down.position
                            var totalDist = 0f
                            var dragging = false
                            var releaseTime = downTime
                            var upConsumedByChild = false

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
                                val delta = change.position - lastPos
                                lastPos = change.position
                                totalDist += delta.getDistance()
                                if (!dragging && totalDist > viewConfiguration.touchSlop) {
                                    dragging = true
                                    currentOnDragStart()
                                }
                                if (dragging) {
                                    val wPx = currentPageWidthPx.coerceAtLeast(1f)
                                    val hPx = currentPageHeightPx.coerceAtLeast(1f)
                                    val maxX = ((wPx - boxSize.width.toFloat().coerceAtLeast(32f)) / wPx).coerceIn(0.05f, 0.92f)
                                    val maxY = ((hPx - boxSize.height.toFloat().coerceAtLeast(24f)) / hPx).coerceIn(0.05f, 0.94f)
                                    liveXPercent = (liveXPercent + delta.x / wPx).coerceIn(0f, maxX)
                                    liveYPercent = (liveYPercent + delta.y / hPx).coerceIn(0f, maxY)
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
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            if (isSelected) {
                Surface(
                    color = BrandCrimson,
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.padding(bottom = 2.dp)
                ) {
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
            Box(
                modifier = Modifier
                    .rotate(stamp.rotationAngle)
                    .border(2.dp, Color(stamp.stampType.color), RoundedCornerShape(6.dp))
                    .padding(horizontal = 10.dp, vertical = 6.dp)
            ) {
                Text(
                    text = if (stamp.customText.isNotBlank()) stamp.customText else stamp.stampType.title,
                    color = Color(stamp.stampType.color),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

@Composable
private fun DraggableSignatureOverlay(
    sig: SignatureAnnotation,
    pageWidthPx: Float,
    pageHeightPx: Float,
    isSelected: Boolean,
    isDrawingMode: Boolean,
    onSelect: () -> Unit,
    onDragStart: () -> Unit,
    onDragCommit: (newX: Float, newY: Float) -> Unit,
    onDeleteClick: () -> Unit
) {
    val density = LocalDensity.current
    var liveXPercent by remember(sig.id, sig.xPercent) { mutableFloatStateOf(sig.xPercent) }
    var liveYPercent by remember(sig.id, sig.yPercent) { mutableFloatStateOf(sig.yPercent) }

    val boxW = (pageWidthPx * 0.35f * sig.scale).coerceAtLeast(80f)
    val boxH = (pageHeightPx * 0.16f * sig.scale).coerceAtLeast(48f)
    val boxWDp = with(density) { boxW.toDp() }
    val boxHDp = with(density) { boxH.toDp() }

    val currentPageWidthPx by rememberUpdatedState(pageWidthPx)
    val currentPageHeightPx by rememberUpdatedState(pageHeightPx)
    val currentOnSelect by rememberUpdatedState(onSelect)
    val currentOnDragStart by rememberUpdatedState(onDragStart)
    val currentOnDragCommit by rememberUpdatedState(onDragCommit)

    Box(
        modifier = Modifier
            .offset {
                IntOffset(
                    x = (liveXPercent * pageWidthPx).roundToInt(),
                    y = (liveYPercent * pageHeightPx).roundToInt()
                )
            }
            .then(
                if (isDrawingMode) {
                    Modifier
                } else {
                    Modifier.pointerInput(sig.id) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            down.consume()
                            val downTime = down.uptimeMillis
                            var lastPos = down.position
                            var totalDist = 0f
                            var dragging = false
                            var releaseTime = downTime
                            var upConsumedByChild = false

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
                                val delta = change.position - lastPos
                                lastPos = change.position
                                totalDist += delta.getDistance()
                                if (!dragging && totalDist > viewConfiguration.touchSlop) {
                                    dragging = true
                                    currentOnDragStart()
                                }
                                if (dragging) {
                                    val wPx = currentPageWidthPx.coerceAtLeast(1f)
                                    val hPx = currentPageHeightPx.coerceAtLeast(1f)
                                    val maxX = ((wPx - boxW) / wPx).coerceIn(0.05f, 0.90f)
                                    val maxY = ((hPx - boxH) / hPx).coerceIn(0.05f, 0.92f)
                                    liveXPercent = (liveXPercent + delta.x / wPx).coerceIn(0f, maxX)
                                    liveYPercent = (liveYPercent + delta.y / hPx).coerceIn(0f, maxY)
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
        Column {
            if (isSelected) {
                Surface(
                    color = BrandCrimson,
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.padding(bottom = 2.dp)
                ) {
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
            Canvas(
                modifier = Modifier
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
    var fontSizePt by remember(initialAnnotation) { mutableFloatStateOf(initialAnnotation?.fontSizePt ?: 16f) }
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
                    valueRange = 12f..30f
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
