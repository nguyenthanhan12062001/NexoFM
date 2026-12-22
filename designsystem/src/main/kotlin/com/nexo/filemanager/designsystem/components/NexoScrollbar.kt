package com.nexo.filemanager.designsystem.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

@Immutable
private data class ScrollbarGeometry(
    val totalItemsCount: Int,
    val viewportHeightPx: Int,
    val thumbHeightPx: Float,
    val thumbOffsetPx: Float,
    val progress: Float,
)

private fun computeListScrollbarGeometry(
    state: LazyListState,
    isDragging: Boolean,
    dragRatio: Float,
): ScrollbarGeometry? {
    val layoutInfo = state.layoutInfo
    val totalItemsCount = layoutInfo.totalItemsCount
    if (totalItemsCount <= 1) return null
    val visibleItems = layoutInfo.visibleItemsInfo
    if (visibleItems.isEmpty()) return null
    val viewportHeight = layoutInfo.viewportEndOffset - layoutInfo.viewportStartOffset
    if (viewportHeight <= 0) return null

    val firstVisibleItem = visibleItems.first()
    val averageItemSize = visibleItems.sumOf { it.size } / visibleItems.size.toFloat()
    val totalContentHeight = totalItemsCount * averageItemSize
    if (totalContentHeight <= viewportHeight) return null

    val thumbHeight = (viewportHeight * (viewportHeight / totalContentHeight))
        .coerceIn(40f, viewportHeight.toFloat() * 0.75f)
    val maxScrollOffset = totalContentHeight - viewportHeight
    // firstVisibleItem.offset is <= 0 as item scrolls above the viewport top edge
    val currentScrollOffset = (firstVisibleItem.index * averageItemSize) - firstVisibleItem.offset
    val naturalProgress = if (maxScrollOffset > 0f) {
        (currentScrollOffset / maxScrollOffset).coerceIn(0f, 1f)
    } else 0f
    val effectiveProgress = if (isDragging) dragRatio else naturalProgress
    val thumbOffset = effectiveProgress * (viewportHeight - thumbHeight)
    return ScrollbarGeometry(
        totalItemsCount = totalItemsCount,
        viewportHeightPx = viewportHeight,
        thumbHeightPx = thumbHeight,
        thumbOffsetPx = thumbOffset,
        progress = effectiveProgress,
    )
}

private fun computeGridScrollbarGeometry(
    state: LazyGridState,
    isDragging: Boolean,
    dragRatio: Float,
): ScrollbarGeometry? {
    val layoutInfo = state.layoutInfo
    val totalItemsCount = layoutInfo.totalItemsCount
    if (totalItemsCount <= 1) return null
    val visibleItems = layoutInfo.visibleItemsInfo
    if (visibleItems.isEmpty()) return null
    val viewportHeight = layoutInfo.viewportEndOffset - layoutInfo.viewportStartOffset
    if (viewportHeight <= 0) return null

    val firstVisibleItem = visibleItems.first()
    val averageItemSize = visibleItems.sumOf { it.size.height } / visibleItems.size.toFloat()
    val viewportWidth = layoutInfo.viewportSize.width.toFloat()
    val itemWidth = if (firstVisibleItem.size.width > 0) firstVisibleItem.size.width.toFloat() else 1f
    val cellsCount = (viewportWidth / itemWidth).toInt().coerceIn(1, 6)

    val totalRows = (totalItemsCount + cellsCount - 1) / cellsCount
    val firstVisibleRow = firstVisibleItem.index / cellsCount
    val totalContentHeight = totalRows * averageItemSize
    if (totalContentHeight <= viewportHeight) return null

    val thumbHeight = (viewportHeight * (viewportHeight / totalContentHeight))
        .coerceIn(40f, viewportHeight.toFloat() * 0.75f)
    val maxScrollOffset = totalContentHeight - viewportHeight
    // firstVisibleItem.offset.y is <= 0 as row scrolls above the viewport top edge
    val currentScrollOffset = (firstVisibleRow * averageItemSize) - firstVisibleItem.offset.y
    val naturalProgress = if (maxScrollOffset > 0f) {
        (currentScrollOffset / maxScrollOffset).coerceIn(0f, 1f)
    } else 0f
    val effectiveProgress = if (isDragging) dragRatio else naturalProgress
    val thumbOffset = effectiveProgress * (viewportHeight - thumbHeight)
    return ScrollbarGeometry(
        totalItemsCount = totalItemsCount,
        viewportHeightPx = viewportHeight,
        thumbHeightPx = thumbHeight,
        thumbOffsetPx = thumbOffset,
        progress = effectiveProgress,
    )
}

@Composable
fun BoxScope.NexoVerticalScrollbar(
    state: LazyListState,
    modifier: Modifier = Modifier,
    enableFastScroll: Boolean = true,
    thumbColor: Color = MaterialTheme.colorScheme.primary.copy(alpha = 0.85f),
    width: Dp = 6.dp,
    sectionLabelProvider: ((Int) -> String)? = null,
) {
    var isDragging by remember { mutableStateOf(false) }
    var dragRatio by remember { mutableFloatStateOf(0f) }
    var lastHapticLabel by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val currentSectionProvider by rememberUpdatedState(sectionLabelProvider)

    val isScrolling by remember(state) {
        derivedStateOf { state.isScrollInProgress || isDragging }
    }
    val canScroll by remember(state) {
        derivedStateOf { computeListScrollbarGeometry(state, false, 0f) != null }
    }
    val alpha by animateFloatAsState(
        targetValue = if (isScrolling && canScroll) 1f else 0f,
        animationSpec = tween(durationMillis = if (isScrolling) 100 else 400),
        label = "ScrollbarAlpha",
    )

    if (!canScroll && !isDragging) return

    if (isDragging && enableFastScroll) {
        val bubbleLabel by remember(state) {
            derivedStateOf {
                val geom = computeListScrollbarGeometry(state, true, dragRatio) ?: return@derivedStateOf ""
                val approxIndex = (dragRatio * (geom.totalItemsCount - 1)).toInt()
                    .coerceIn(0, geom.totalItemsCount - 1)
                val provided = currentSectionProvider?.invoke(approxIndex).orEmpty()
                provided.ifBlank { "${approxIndex + 1}" }
            }
        }
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = MaterialTheme.colorScheme.primary,
            shadowElevation = 6.dp,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(end = 36.dp)
                .graphicsLayer {
                    val geom = computeListScrollbarGeometry(state, true, dragRatio)
                    translationY = ((geom?.thumbOffsetPx ?: 0f) - 10.dp.toPx()).coerceAtLeast(0f)
                }
                .heightIn(min = 40.dp)
                .widthIn(min = 40.dp),
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            ) {
                Text(
                    text = bubbleLabel,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onPrimary,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                )
            }
        }
    }

    Box(
        modifier = modifier
            .align(Alignment.TopEnd)
            .width(if (enableFastScroll) 28.dp else width)
            .fillMaxHeight()
            .padding(end = 2.dp)
            .then(
                if (enableFastScroll) {
                    Modifier.pointerInput(Unit) {
                        detectVerticalDragGestures(
                            onDragStart = { offset ->
                                val geom = computeListScrollbarGeometry(state, false, 0f) ?: return@detectVerticalDragGestures
                                isDragging = true
                                val ratio = (offset.y / geom.viewportHeightPx.toFloat()).coerceIn(0f, 1f)
                                dragRatio = ratio
                                val targetIndex = (ratio * (geom.totalItemsCount - 1)).toInt()
                                    .coerceIn(0, geom.totalItemsCount - 1)
                                lastHapticLabel = currentSectionProvider?.invoke(targetIndex).orEmpty()
                                scope.launch { state.scrollToItem(targetIndex) }
                            },
                            onDragEnd = { isDragging = false },
                            onDragCancel = { isDragging = false },
                            onVerticalDrag = { change, _ ->
                                val geom = computeListScrollbarGeometry(state, true, dragRatio) ?: return@detectVerticalDragGestures
                                change.consume()
                                val ratio = (change.position.y / geom.viewportHeightPx.toFloat()).coerceIn(0f, 1f)
                                dragRatio = ratio
                                val targetIndex = (ratio * (geom.totalItemsCount - 1)).toInt()
                                    .coerceIn(0, geom.totalItemsCount - 1)
                                val label = currentSectionProvider?.invoke(targetIndex).orEmpty()
                                if (label.isNotEmpty() && label != lastHapticLabel) {
                                    lastHapticLabel = label
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                }
                                scope.launch { state.scrollToItem(targetIndex) }
                            },
                        )
                    }
                } else Modifier,
            ),
    ) {
        Spacer(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { this.alpha = alpha }
                .drawBehind {
                    val geom = computeListScrollbarGeometry(state, isDragging, dragRatio) ?: return@drawBehind
                    val thumbWidthPx = width.toPx()
                    val left = size.width - thumbWidthPx
                    val radius = thumbWidthPx / 2f
                    drawRoundRect(
                        color = thumbColor,
                        topLeft = Offset(left, geom.thumbOffsetPx),
                        size = Size(thumbWidthPx, geom.thumbHeightPx),
                        cornerRadius = CornerRadius(radius, radius),
                    )
                },
        )
    }
}

@Composable
fun BoxScope.NexoVerticalScrollbar(
    state: LazyGridState,
    modifier: Modifier = Modifier,
    enableFastScroll: Boolean = true,
    thumbColor: Color = MaterialTheme.colorScheme.primary.copy(alpha = 0.85f),
    width: Dp = 6.dp,
    sectionLabelProvider: ((Int) -> String)? = null,
) {
    var isDragging by remember { mutableStateOf(false) }
    var dragRatio by remember { mutableFloatStateOf(0f) }
    var lastHapticLabel by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val currentSectionProvider by rememberUpdatedState(sectionLabelProvider)

    val isScrolling by remember(state) {
        derivedStateOf { state.isScrollInProgress || isDragging }
    }
    val canScroll by remember(state) {
        derivedStateOf { computeGridScrollbarGeometry(state, false, 0f) != null }
    }
    val alpha by animateFloatAsState(
        targetValue = if (isScrolling && canScroll) 1f else 0f,
        animationSpec = tween(durationMillis = if (isScrolling) 100 else 400),
        label = "GridScrollbarAlpha",
    )

    if (!canScroll && !isDragging) return

    if (isDragging && enableFastScroll) {
        val bubbleLabel by remember(state) {
            derivedStateOf {
                val geom = computeGridScrollbarGeometry(state, true, dragRatio) ?: return@derivedStateOf ""
                val approxIndex = (dragRatio * (geom.totalItemsCount - 1)).toInt()
                    .coerceIn(0, geom.totalItemsCount - 1)
                val provided = currentSectionProvider?.invoke(approxIndex).orEmpty()
                provided.ifBlank { "${approxIndex + 1}" }
            }
        }
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = MaterialTheme.colorScheme.primary,
            shadowElevation = 6.dp,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(end = 36.dp)
                .graphicsLayer {
                    val geom = computeGridScrollbarGeometry(state, true, dragRatio)
                    translationY = ((geom?.thumbOffsetPx ?: 0f) - 10.dp.toPx()).coerceAtLeast(0f)
                }
                .heightIn(min = 40.dp)
                .widthIn(min = 40.dp),
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            ) {
                Text(
                    text = bubbleLabel,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onPrimary,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                )
            }
        }
    }

    Box(
        modifier = modifier
            .align(Alignment.TopEnd)
            .width(if (enableFastScroll) 28.dp else width)
            .fillMaxHeight()
            .padding(end = 2.dp)
            .then(
                if (enableFastScroll) {
                    Modifier.pointerInput(Unit) {
                        detectVerticalDragGestures(
                            onDragStart = { offset ->
                                val geom = computeGridScrollbarGeometry(state, false, 0f) ?: return@detectVerticalDragGestures
                                isDragging = true
                                val ratio = (offset.y / geom.viewportHeightPx.toFloat()).coerceIn(0f, 1f)
                                dragRatio = ratio
                                val targetIndex = (ratio * (geom.totalItemsCount - 1)).toInt()
                                    .coerceIn(0, geom.totalItemsCount - 1)
                                lastHapticLabel = currentSectionProvider?.invoke(targetIndex).orEmpty()
                                scope.launch { state.scrollToItem(targetIndex) }
                            },
                            onDragEnd = { isDragging = false },
                            onDragCancel = { isDragging = false },
                            onVerticalDrag = { change, _ ->
                                val geom = computeGridScrollbarGeometry(state, true, dragRatio) ?: return@detectVerticalDragGestures
                                change.consume()
                                val ratio = (change.position.y / geom.viewportHeightPx.toFloat()).coerceIn(0f, 1f)
                                dragRatio = ratio
                                val targetIndex = (ratio * (geom.totalItemsCount - 1)).toInt()
                                    .coerceIn(0, geom.totalItemsCount - 1)
                                val label = currentSectionProvider?.invoke(targetIndex).orEmpty()
                                if (label.isNotEmpty() && label != lastHapticLabel) {
                                    lastHapticLabel = label
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                }
                                scope.launch { state.scrollToItem(targetIndex) }
                            },
                        )
                    }
                } else Modifier,
            ),
    ) {
        Spacer(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { this.alpha = alpha }
                .drawBehind {
                    val geom = computeGridScrollbarGeometry(state, isDragging, dragRatio) ?: return@drawBehind
                    val thumbWidthPx = width.toPx()
                    val left = size.width - thumbWidthPx
                    val radius = thumbWidthPx / 2f
                    drawRoundRect(
                        color = thumbColor,
                        topLeft = Offset(left, geom.thumbOffsetPx),
                        size = Size(thumbWidthPx, geom.thumbHeightPx),
                        cornerRadius = CornerRadius(radius, radius),
                    )
                },
        )
    }
}
