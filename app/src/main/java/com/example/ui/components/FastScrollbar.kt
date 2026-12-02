package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.BrandPrimary
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlin.math.roundToInt

/**
 * Draggable right-edge fast scrollbar for [LazyListState] (Word paragraphs, Excel rows,
 * continuous PDF pages, and long document lists). Zero-recomposition during scrolling:
 * thumb position is updated purely in layout/graphicsLayer phase.
 */
@Composable
fun LazyListFastScrollbar(
    listState: LazyListState,
    totalItemsCount: Int,
    modifier: Modifier = Modifier,
    thumbColor: Color = BrandPrimary,
    bubbleLabelProvider: ((itemIndex: Int, totalCount: Int) -> String)? = null,
    testTag: String = "vertical_fast_scrollbar"
) {
    if (totalItemsCount <= 1) return

    val isScrollable by remember(listState, totalItemsCount) {
        derivedStateOf {
            listState.canScrollForward || listState.canScrollBackward
        }
    }
    if (!isScrollable) return

    var isDragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(0f) }
    var recentlyActive by remember { mutableStateOf(false) }

    LaunchedEffect(listState.isScrollInProgress, isDragging) {
        if (listState.isScrollInProgress || isDragging) {
            recentlyActive = true
        } else {
            delay(1600)
            recentlyActive = false
        }
    }

    val scrollProgress by remember(listState, totalItemsCount) {
        derivedStateOf {
            val layoutInfo = listState.layoutInfo
            val visibleItems = layoutInfo.visibleItemsInfo
            if (visibleItems.isEmpty() || totalItemsCount <= 1) {
                0f
            } else if (!listState.canScrollForward) {
                1f
            } else if (!listState.canScrollBackward) {
                0f
            } else {
                val first = visibleItems.first()
                var sumSize = 0
                for (i in visibleItems.indices) {
                    sumSize += visibleItems[i].size
                }
                val avgSize = (sumSize.toFloat() / visibleItems.size).coerceAtLeast(1f)
                val firstFraction = (-first.offset / avgSize).coerceIn(0f, 1f)
                val viewportItems = (layoutInfo.viewportSize.height / avgSize).coerceAtLeast(1f)
                val maxFirstIndex = (totalItemsCount - viewportItems).coerceAtLeast(1f)
                ((first.index + firstFraction) / maxFirstIndex).coerceIn(0f, 1f)
            }
        }
    }

    val estimatedVisibleCount by remember(listState, totalItemsCount) {
        derivedStateOf {
            listState.layoutInfo.visibleItemsInfo.size.coerceAtLeast(1)
        }
    }

    LaunchedEffect(isDragging, totalItemsCount) {
        if (!isDragging || totalItemsCount <= 0) return@LaunchedEffect
        snapshotFlow { dragFraction }
            .collectLatest { fraction ->
                val clamped = fraction.coerceIn(0f, 1f)
                if (clamped >= 0.995f) {
                    listState.scrollToItem((totalItemsCount - 1).coerceAtLeast(0), 0)
                    listState.scrollBy(10_000f)
                } else if (clamped <= 0.005f) {
                    listState.scrollToItem(0, 0)
                } else {
                    val visible = listState.layoutInfo.visibleItemsInfo
                    val avgSize = if (visible.isNotEmpty()) {
                        var sum = 0
                        for (i in visible.indices) sum += visible[i].size
                        (sum.toFloat() / visible.size).coerceAtLeast(1f)
                    } else 0f
                    val viewportItems = if (avgSize > 0f) {
                        (listState.layoutInfo.viewportSize.height / avgSize).coerceAtLeast(1f)
                    } else 1f
                    val maxIndexSpan = (totalItemsCount - viewportItems).coerceAtLeast(1f)
                    val exactIndex = (clamped * maxIndexSpan).coerceIn(0f, (totalItemsCount - 1).toFloat())
                    val targetIndex = exactIndex.toInt().coerceIn(0, totalItemsCount - 1)
                    val subOffsetPx = if (avgSize > 0f && targetIndex < totalItemsCount - 1) {
                        ((exactIndex - targetIndex) * avgSize).roundToInt().coerceAtLeast(0)
                    } else 0
                    listState.scrollToItem(targetIndex, subOffsetPx)
                }
            }
    }

    val thumbAlpha by animateFloatAsState(
        targetValue = if (isDragging || recentlyActive) 1f else 0.42f,
        animationSpec = tween(durationMillis = 200),
        label = "scrollbarAlpha"
    )

    val density = LocalDensity.current

    BoxWithConstraints(
        modifier = modifier
            .fillMaxHeight()
            .padding(vertical = 8.dp)
            .testTag(testTag)
    ) {
        val trackHeightPx = constraints.maxHeight.toFloat().coerceAtLeast(1f)
        val thumbRatio = (estimatedVisibleCount.toFloat() / totalItemsCount.toFloat()).coerceIn(0.06f, 0.35f)
        val minThumbPx = with(density) { 42.dp.toPx() }
        val maxThumbPx = with(density) { 104.dp.toPx() }
        val thumbHeightPx = (trackHeightPx * thumbRatio).coerceIn(minThumbPx, maxThumbPx.coerceAtMost(trackHeightPx * 0.6f))
        val maxTravelPx = (trackHeightPx - thumbHeightPx).coerceAtLeast(1f)

        // Floating progress pill — only reads dragFraction when actively dragging
        AnimatedVisibility(
            visible = isDragging,
            enter = fadeIn(tween(100)),
            exit = fadeOut(tween(160)),
            modifier = Modifier
                .align(Alignment.TopEnd)
                .offset {
                    val thumbY = (dragFraction * maxTravelPx).coerceIn(0f, maxTravelPx)
                    val centerAlignedY = (thumbY + thumbHeightPx / 2f - 16.dp.toPx())
                        .roundToInt()
                        .coerceIn(0, (trackHeightPx - 32.dp.toPx()).roundToInt().coerceAtLeast(0))
                    IntOffset(x = -38.dp.toPx().roundToInt(), y = centerAlignedY)
                }
        ) {
            val currentDisplayIndex = ((dragFraction * (totalItemsCount - 1)).roundToInt())
                .coerceIn(0, (totalItemsCount - 1).coerceAtLeast(0))
            val bubbleText = bubbleLabelProvider?.invoke(currentDisplayIndex, totalItemsCount)
                ?: "${(dragFraction * 100).roundToInt()}%"
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = Color(0xFF111827).copy(alpha = 0.92f),
                shadowElevation = 6.dp
            ) {
                Text(
                    text = bubbleText,
                    color = Color.White,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                )
            }
        }

        // Touch track + draggable pill thumb on right edge
        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .width(30.dp)
                .fillMaxHeight()
                .pointerInput(totalItemsCount, trackHeightPx, thumbHeightPx) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                        isDragging = true
                        dragFraction = ((down.position.y - thumbHeightPx / 2f) / maxTravelPx).coerceIn(0f, 1f)
                        down.consume()

                        do {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            val change = event.changes.firstOrNull() ?: break
                            if (change.pressed) {
                                dragFraction = ((change.position.y - thumbHeightPx / 2f) / maxTravelPx).coerceIn(0f, 1f)
                                change.consume()
                            }
                        } while (event.changes.any { it.pressed })

                        isDragging = false
                    }
                }
        ) {
            if (isDragging) {
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .padding(end = 5.dp)
                        .width(4.dp)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(2.dp))
                        .background(Color.Black.copy(alpha = 0.10f))
                )
            }

            // Draggable Thumb Handle — updated strictly in draw/layer phase
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .graphicsLayer {
                        val fraction = if (isDragging) dragFraction else scrollProgress
                        translationY = (fraction * maxTravelPx).coerceIn(0f, maxTravelPx)
                        alpha = thumbAlpha
                    }
                    .padding(end = 3.dp)
                    .width(if (isDragging) 10.dp else 7.dp)
                    .height(with(density) { thumbHeightPx.toDp() })
                    .clip(RoundedCornerShape(6.dp))
                    .background(if (isDragging) thumbColor else thumbColor.copy(alpha = 0.85f))
            )
        }
    }
}

/**
 * Draggable right-edge fast scrollbar for [LazyGridState] (Document grid view).
 * Zero-recomposition during scrolling.
 */
@Composable
fun LazyGridFastScrollbar(
    gridState: LazyGridState,
    totalItemsCount: Int,
    modifier: Modifier = Modifier,
    thumbColor: Color = BrandPrimary,
    bubbleLabelProvider: ((itemIndex: Int, totalCount: Int) -> String)? = null,
    testTag: String = "grid_fast_scrollbar"
) {
    if (totalItemsCount <= 1) return

    val isScrollable by remember(gridState, totalItemsCount) {
        derivedStateOf {
            gridState.canScrollForward || gridState.canScrollBackward
        }
    }
    if (!isScrollable) return

    var isDragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(0f) }
    var recentlyActive by remember { mutableStateOf(false) }

    LaunchedEffect(gridState.isScrollInProgress, isDragging) {
        if (gridState.isScrollInProgress || isDragging) {
            recentlyActive = true
        } else {
            delay(1600)
            recentlyActive = false
        }
    }

    val scrollProgress by remember(gridState, totalItemsCount) {
        derivedStateOf {
            val layoutInfo = gridState.layoutInfo
            val visibleItems = layoutInfo.visibleItemsInfo
            if (visibleItems.isEmpty() || totalItemsCount <= 1) {
                0f
            } else if (!gridState.canScrollForward) {
                1f
            } else if (!gridState.canScrollBackward) {
                0f
            } else {
                val first = visibleItems.first()
                val maxFirstIndex = (totalItemsCount - visibleItems.size).coerceAtLeast(1)
                (first.index.toFloat() / maxFirstIndex.toFloat()).coerceIn(0f, 1f)
            }
        }
    }

    val estimatedVisibleCount by remember(gridState, totalItemsCount) {
        derivedStateOf {
            gridState.layoutInfo.visibleItemsInfo.size.coerceAtLeast(1)
        }
    }

    LaunchedEffect(isDragging, totalItemsCount) {
        if (!isDragging || totalItemsCount <= 0) return@LaunchedEffect
        snapshotFlow { dragFraction }
            .collectLatest { fraction ->
                val clamped = fraction.coerceIn(0f, 1f)
                if (clamped >= 0.995f) {
                    gridState.scrollToItem((totalItemsCount - 1).coerceAtLeast(0), 0)
                    gridState.scrollBy(10_000f)
                } else if (clamped <= 0.005f) {
                    gridState.scrollToItem(0, 0)
                } else {
                    val targetIndex = (clamped * (totalItemsCount - 1)).roundToInt()
                        .coerceIn(0, totalItemsCount - 1)
                    gridState.scrollToItem(targetIndex, 0)
                }
            }
    }

    val thumbAlpha by animateFloatAsState(
        targetValue = if (isDragging || recentlyActive) 1f else 0.42f,
        animationSpec = tween(durationMillis = 200),
        label = "gridScrollbarAlpha"
    )

    val density = LocalDensity.current

    BoxWithConstraints(
        modifier = modifier
            .fillMaxHeight()
            .padding(vertical = 8.dp)
            .testTag(testTag)
    ) {
        val trackHeightPx = constraints.maxHeight.toFloat().coerceAtLeast(1f)
        val thumbRatio = (estimatedVisibleCount.toFloat() / totalItemsCount.toFloat()).coerceIn(0.06f, 0.35f)
        val minThumbPx = with(density) { 42.dp.toPx() }
        val maxThumbPx = with(density) { 104.dp.toPx() }
        val thumbHeightPx = (trackHeightPx * thumbRatio).coerceIn(minThumbPx, maxThumbPx.coerceAtMost(trackHeightPx * 0.6f))
        val maxTravelPx = (trackHeightPx - thumbHeightPx).coerceAtLeast(1f)

        AnimatedVisibility(
            visible = isDragging,
            enter = fadeIn(tween(100)),
            exit = fadeOut(tween(160)),
            modifier = Modifier
                .align(Alignment.TopEnd)
                .offset {
                    val thumbY = (dragFraction * maxTravelPx).coerceIn(0f, maxTravelPx)
                    val centerAlignedY = (thumbY + thumbHeightPx / 2f - 16.dp.toPx())
                        .roundToInt()
                        .coerceIn(0, (trackHeightPx - 32.dp.toPx()).roundToInt().coerceAtLeast(0))
                    IntOffset(x = -38.dp.toPx().roundToInt(), y = centerAlignedY)
                }
        ) {
            val currentDisplayIndex = ((dragFraction * (totalItemsCount - 1)).roundToInt())
                .coerceIn(0, (totalItemsCount - 1).coerceAtLeast(0))
            val bubbleText = bubbleLabelProvider?.invoke(currentDisplayIndex, totalItemsCount)
                ?: "${currentDisplayIndex + 1} / $totalItemsCount"
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = Color(0xFF111827).copy(alpha = 0.92f),
                shadowElevation = 6.dp
            ) {
                Text(
                    text = bubbleText,
                    color = Color.White,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                )
            }
        }

        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .width(30.dp)
                .fillMaxHeight()
                .pointerInput(totalItemsCount, trackHeightPx, thumbHeightPx) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                        isDragging = true
                        dragFraction = ((down.position.y - thumbHeightPx / 2f) / maxTravelPx).coerceIn(0f, 1f)
                        down.consume()

                        do {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            val change = event.changes.firstOrNull() ?: break
                            if (change.pressed) {
                                dragFraction = ((change.position.y - thumbHeightPx / 2f) / maxTravelPx).coerceIn(0f, 1f)
                                change.consume()
                            }
                        } while (event.changes.any { it.pressed })

                        isDragging = false
                    }
                }
        ) {
            if (isDragging) {
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .padding(end = 5.dp)
                        .width(4.dp)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(2.dp))
                        .background(Color.Black.copy(alpha = 0.10f))
                )
            }

            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .graphicsLayer {
                        val fraction = if (isDragging) dragFraction else scrollProgress
                        translationY = (fraction * maxTravelPx).coerceIn(0f, maxTravelPx)
                        alpha = thumbAlpha
                    }
                    .padding(end = 3.dp)
                    .width(if (isDragging) 10.dp else 7.dp)
                    .height(with(density) { thumbHeightPx.toDp() })
                    .clip(RoundedCornerShape(6.dp))
                    .background(if (isDragging) thumbColor else thumbColor.copy(alpha = 0.85f))
            )
        }
    }
}

/**
 * Draggable bottom-edge horizontal fast scrollbar for [ScrollState] (wide Excel tables).
 * Zero-recomposition during scrolling.
 */
@Composable
fun HorizontalFastScrollbar(
    scrollState: ScrollState,
    modifier: Modifier = Modifier,
    thumbColor: Color = BrandPrimary,
    labelProvider: ((fraction: Float) -> String)? = null,
    testTag: String = "horizontal_fast_scrollbar"
) {
    val maxVal by remember(scrollState) { derivedStateOf { scrollState.maxValue } }
    if (maxVal <= 0) return

    var isDragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(0f) }
    var recentlyActive by remember { mutableStateOf(false) }

    LaunchedEffect(scrollState.isScrollInProgress, isDragging) {
        if (scrollState.isScrollInProgress || isDragging) {
            recentlyActive = true
        } else {
            delay(1600)
            recentlyActive = false
        }
    }

    LaunchedEffect(isDragging, maxVal) {
        if (!isDragging || maxVal <= 0) return@LaunchedEffect
        snapshotFlow { dragFraction }
            .collectLatest { fraction ->
                val target = (fraction.coerceIn(0f, 1f) * maxVal).roundToInt().coerceIn(0, maxVal)
                scrollState.scrollTo(target)
            }
    }

    val thumbAlpha by animateFloatAsState(
        targetValue = if (isDragging || recentlyActive) 1f else 0.42f,
        animationSpec = tween(durationMillis = 200),
        label = "horizontalScrollbarAlpha"
    )

    val density = LocalDensity.current

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = 12.dp, end = 34.dp)
            .testTag(testTag)
    ) {
        val trackWidthPx = constraints.maxWidth.toFloat().coerceAtLeast(1f)
        val minThumbPx = with(density) { 48.dp.toPx() }
        val maxThumbPx = with(density) { 120.dp.toPx() }
        val viewportPx = scrollState.viewportSize.toFloat().coerceAtLeast(1f)
        val thumbRatio = (viewportPx / (viewportPx + maxVal)).coerceIn(0.10f, 0.45f)
        val thumbWidthPx = (trackWidthPx * thumbRatio).coerceIn(minThumbPx, maxThumbPx.coerceAtMost(trackWidthPx * 0.6f))
        val maxTravelPx = (trackWidthPx - thumbWidthPx).coerceAtLeast(1f)

        AnimatedVisibility(
            visible = isDragging,
            enter = fadeIn(tween(100)),
            exit = fadeOut(tween(160)),
            modifier = Modifier
                .align(Alignment.BottomStart)
                .offset {
                    val thumbX = (dragFraction * maxTravelPx).coerceIn(0f, maxTravelPx)
                    val bubbleX = (thumbX + thumbWidthPx / 2f - 36.dp.toPx())
                        .roundToInt()
                        .coerceIn(0, (trackWidthPx - 72.dp.toPx()).roundToInt().coerceAtLeast(0))
                    IntOffset(x = bubbleX, y = -34.dp.toPx().roundToInt())
                }
        ) {
            val bubbleText = labelProvider?.invoke(dragFraction) ?: "${(dragFraction * 100).roundToInt()}%"
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = Color(0xFF111827).copy(alpha = 0.92f),
                shadowElevation = 6.dp
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = bubbleText,
                        color = Color.White,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )
                }
            }
        }

        Box(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .height(26.dp)
                .pointerInput(maxVal, trackWidthPx, thumbWidthPx) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                        isDragging = true
                        dragFraction = ((down.position.x - thumbWidthPx / 2f) / maxTravelPx).coerceIn(0f, 1f)
                        down.consume()

                        do {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            val change = event.changes.firstOrNull() ?: break
                            if (change.pressed) {
                                dragFraction = ((change.position.x - thumbWidthPx / 2f) / maxTravelPx).coerceIn(0f, 1f)
                                change.consume()
                            }
                        } while (event.changes.any { it.pressed })

                        isDragging = false
                    }
                }
        ) {
            if (isDragging) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(bottom = 5.dp)
                        .fillMaxWidth()
                        .height(4.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(Color.Black.copy(alpha = 0.10f))
                )
            }

            Box(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .graphicsLayer {
                        val scrollProgress = if (maxVal > 0) {
                            (scrollState.value.toFloat() / maxVal.toFloat()).coerceIn(0f, 1f)
                        } else 0f
                        val fraction = if (isDragging) dragFraction else scrollProgress
                        translationX = (fraction * maxTravelPx).coerceIn(0f, maxTravelPx)
                        alpha = thumbAlpha
                    }
                    .padding(bottom = 3.dp)
                    .width(with(density) { thumbWidthPx.toDp() })
                    .height(if (isDragging) 9.dp else 6.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(if (isDragging) thumbColor else thumbColor.copy(alpha = 0.85f))
            )
        }
    }
}
