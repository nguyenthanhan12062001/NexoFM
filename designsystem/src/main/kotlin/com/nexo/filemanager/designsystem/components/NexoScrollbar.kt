package com.nexo.filemanager.designsystem.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

@Composable
fun BoxScope.NexoVerticalScrollbar(
    state: LazyListState,
    modifier: Modifier = Modifier,
    enableFastScroll: Boolean = true,
    thumbColor: Color = MaterialTheme.colorScheme.primary.copy(alpha = 0.85f),
    width: Dp = 6.dp,
) {
    var isDragging by remember { mutableStateOf(false) }
    var dragRatio by remember { mutableFloatStateOf(0f) }
    val scope = rememberCoroutineScope()

    val isScrolling = state.isScrollInProgress || isDragging
    val alpha by animateFloatAsState(
        targetValue = if (isScrolling) 1f else 0f,
        animationSpec = tween(durationMillis = if (isScrolling) 100 else 400),
        label = "ScrollbarAlpha"
    )

    if (alpha <= 0f && !isDragging) return

    val layoutInfo = state.layoutInfo
    val totalItemsCount = layoutInfo.totalItemsCount
    if (totalItemsCount <= 1) return

    val visibleItems = layoutInfo.visibleItemsInfo
    if (visibleItems.isEmpty()) return

    val viewportHeight = layoutInfo.viewportEndOffset - layoutInfo.viewportStartOffset
    if (viewportHeight <= 0) return

    val firstVisibleItem = visibleItems.first()
    val averageItemSize = visibleItems.sumOf { it.size } / visibleItems.size.toFloat()
    val totalContentHeight = totalItemsCount * averageItemSize
    if (totalContentHeight <= viewportHeight) return

    val thumbHeight = (viewportHeight * (viewportHeight / totalContentHeight)).coerceIn(40f, viewportHeight.toFloat() * 0.75f)
    val maxScrollOffset = totalContentHeight - viewportHeight
    val currentScrollOffset = (firstVisibleItem.index * averageItemSize) + firstVisibleItem.offset
    val naturalProgress = if (maxScrollOffset > 0f) (currentScrollOffset / maxScrollOffset).coerceIn(0f, 1f) else 0f
    val effectiveProgress = if (isDragging) dragRatio else naturalProgress
    val thumbOffset = effectiveProgress * (viewportHeight - thumbHeight)

    if (isDragging && enableFastScroll) {
        val approxIndex = (effectiveProgress * (totalItemsCount - 1)).toInt().coerceIn(0, totalItemsCount - 1)
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.primary,
            shadowElevation = 6.dp,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(end = 36.dp)
                .graphicsLayer { translationY = (thumbOffset - 12.dp.toPx()).coerceAtLeast(0f) }
                .size(44.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Text(
                    text = "${approxIndex + 1}",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onPrimary,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
    }

    Box(
        modifier = modifier
            .align(Alignment.TopEnd)
            .width(if (enableFastScroll) 28.dp else width)
            .fillMaxHeight()
            .alpha(alpha)
            .padding(end = 2.dp)
            .then(
                if (enableFastScroll) {
                    Modifier.pointerInput(totalItemsCount, viewportHeight) {
                        detectVerticalDragGestures(
                            onDragStart = { offset ->
                                isDragging = true
                                val ratio = (offset.y / viewportHeight.toFloat()).coerceIn(0f, 1f)
                                dragRatio = ratio
                                val targetIndex = ((ratio * (totalItemsCount - 1)).toInt()).coerceIn(0, totalItemsCount - 1)
                                scope.launch { state.scrollToItem(targetIndex) }
                            },
                            onDragEnd = { isDragging = false },
                            onDragCancel = { isDragging = false },
                            onVerticalDrag = { change, _ ->
                                change.consume()
                                val ratio = (change.position.y / viewportHeight.toFloat()).coerceIn(0f, 1f)
                                dragRatio = ratio
                                val targetIndex = ((ratio * (totalItemsCount - 1)).toInt()).coerceIn(0, totalItemsCount - 1)
                                scope.launch { state.scrollToItem(targetIndex) }
                            }
                        )
                    }
                } else Modifier
            )
    ) {
        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .width(width)
                .height(with(androidx.compose.ui.platform.LocalDensity.current) { thumbHeight.toDp() })
                .graphicsLayer {
                    translationY = thumbOffset
                }
                .background(thumbColor, RoundedCornerShape(width))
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
) {
    var isDragging by remember { mutableStateOf(false) }
    var dragRatio by remember { mutableFloatStateOf(0f) }
    val scope = rememberCoroutineScope()

    val isScrolling = state.isScrollInProgress || isDragging
    val alpha by animateFloatAsState(
        targetValue = if (isScrolling) 1f else 0f,
        animationSpec = tween(durationMillis = if (isScrolling) 100 else 400),
        label = "GridScrollbarAlpha"
    )

    if (alpha <= 0f && !isDragging) return

    val layoutInfo = state.layoutInfo
    val totalItemsCount = layoutInfo.totalItemsCount
    if (totalItemsCount <= 1) return

    val visibleItems = layoutInfo.visibleItemsInfo
    if (visibleItems.isEmpty()) return

    val viewportHeight = layoutInfo.viewportEndOffset - layoutInfo.viewportStartOffset
    if (viewportHeight <= 0) return

    val firstVisibleItem = visibleItems.first()
    val averageItemSize = visibleItems.sumOf { it.size.height } / visibleItems.size.toFloat()
    
    val viewportWidth = layoutInfo.viewportSize.width.toFloat()
    val itemWidth = if (firstVisibleItem.size.width > 0) firstVisibleItem.size.width.toFloat() else 1f
    val cellsCount = (viewportWidth / itemWidth).toInt().coerceIn(1, 6)

    val totalRows = (totalItemsCount + cellsCount - 1) / cellsCount
    val firstVisibleRow = firstVisibleItem.index / cellsCount

    val totalContentHeight = totalRows * averageItemSize
    if (totalContentHeight <= viewportHeight) return

    val thumbHeight = (viewportHeight * (viewportHeight / totalContentHeight)).coerceIn(40f, viewportHeight.toFloat() * 0.75f)
    val maxScrollOffset = totalContentHeight - viewportHeight
    val currentScrollOffset = (firstVisibleRow * averageItemSize) + firstVisibleItem.offset.y
    val naturalProgress = if (maxScrollOffset > 0f) (currentScrollOffset / maxScrollOffset).coerceIn(0f, 1f) else 0f
    val effectiveProgress = if (isDragging) dragRatio else naturalProgress
    val thumbOffset = effectiveProgress * (viewportHeight - thumbHeight)

    if (isDragging && enableFastScroll) {
        val approxIndex = (effectiveProgress * (totalItemsCount - 1)).toInt().coerceIn(0, totalItemsCount - 1)
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.primary,
            shadowElevation = 6.dp,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(end = 36.dp)
                .graphicsLayer { translationY = (thumbOffset - 12.dp.toPx()).coerceAtLeast(0f) }
                .size(44.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Text(
                    text = "${approxIndex + 1}",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onPrimary,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
    }

    Box(
        modifier = modifier
            .align(Alignment.TopEnd)
            .width(if (enableFastScroll) 28.dp else width)
            .fillMaxHeight()
            .alpha(alpha)
            .padding(end = 2.dp)
            .then(
                if (enableFastScroll) {
                    Modifier.pointerInput(totalItemsCount, viewportHeight) {
                        detectVerticalDragGestures(
                            onDragStart = { offset ->
                                isDragging = true
                                val ratio = (offset.y / viewportHeight.toFloat()).coerceIn(0f, 1f)
                                dragRatio = ratio
                                val targetIndex = ((ratio * (totalItemsCount - 1)).toInt()).coerceIn(0, totalItemsCount - 1)
                                scope.launch { state.scrollToItem(targetIndex) }
                            },
                            onDragEnd = { isDragging = false },
                            onDragCancel = { isDragging = false },
                            onVerticalDrag = { change, _ ->
                                change.consume()
                                val ratio = (change.position.y / viewportHeight.toFloat()).coerceIn(0f, 1f)
                                dragRatio = ratio
                                val targetIndex = ((ratio * (totalItemsCount - 1)).toInt()).coerceIn(0, totalItemsCount - 1)
                                scope.launch { state.scrollToItem(targetIndex) }
                            }
                        )
                    }
                } else Modifier
            )
    ) {
        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .width(width)
                .height(with(androidx.compose.ui.platform.LocalDensity.current) { thumbHeight.toDp() })
                .graphicsLayer {
                    translationY = thumbOffset
                }
                .background(thumbColor, RoundedCornerShape(width))
        )
    }
}
