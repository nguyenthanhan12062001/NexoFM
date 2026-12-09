package com.nexo.filemanager.designsystem.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

@Composable
fun BoxScope.NexoVerticalScrollbar(
    state: LazyListState,
    modifier: Modifier = Modifier,
    thumbColor: Color = MaterialTheme.colorScheme.primary.copy(alpha = 0.8f),
    width: Dp = 4.dp,
) {
    val isScrolling = state.isScrollInProgress
    val alpha by animateFloatAsState(
        targetValue = if (isScrolling) 1f else 0f,
        animationSpec = tween(durationMillis = if (isScrolling) 100 else 400),
        label = "ScrollbarAlpha"
    )

    if (alpha <= 0f) return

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

    val thumbHeight = (viewportHeight * (viewportHeight / totalContentHeight)).coerceIn(36f, viewportHeight.toFloat() * 0.8f)
    val maxScrollOffset = totalContentHeight - viewportHeight
    val currentScrollOffset = (firstVisibleItem.index * averageItemSize) + firstVisibleItem.offset
    val scrollProgress = if (maxScrollOffset > 0f) (currentScrollOffset / maxScrollOffset).coerceIn(0f, 1f) else 0f
    val thumbOffset = scrollProgress * (viewportHeight - thumbHeight)

    Box(
        modifier = modifier
            .align(Alignment.TopEnd)
            .width(width)
            .fillMaxHeight()
            .alpha(alpha)
            .padding(end = 2.dp)
    ) {
        Box(
            modifier = Modifier
                .align(Alignment.TopCenter)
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
    thumbColor: Color = MaterialTheme.colorScheme.primary.copy(alpha = 0.8f),
    width: Dp = 4.dp,
) {
    val isScrolling = state.isScrollInProgress
    val alpha by animateFloatAsState(
        targetValue = if (isScrolling) 1f else 0f,
        animationSpec = tween(durationMillis = if (isScrolling) 100 else 400),
        label = "GridScrollbarAlpha"
    )

    if (alpha <= 0f) return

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

    val thumbHeight = (viewportHeight * (viewportHeight / totalContentHeight)).coerceIn(36f, viewportHeight.toFloat() * 0.8f)
    val maxScrollOffset = totalContentHeight - viewportHeight
    val currentScrollOffset = (firstVisibleRow * averageItemSize) + firstVisibleItem.offset.y
    val scrollProgress = if (maxScrollOffset > 0f) (currentScrollOffset / maxScrollOffset).coerceIn(0f, 1f) else 0f
    val thumbOffset = scrollProgress * (viewportHeight - thumbHeight)

    Box(
        modifier = modifier
            .align(Alignment.TopEnd)
            .width(width)
            .fillMaxHeight()
            .alpha(alpha)
            .padding(end = 2.dp)
    ) {
        Box(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .width(width)
                .height(with(androidx.compose.ui.platform.LocalDensity.current) { thumbHeight.toDp() })
                .graphicsLayer {
                    translationY = thumbOffset
                }
                .background(thumbColor, RoundedCornerShape(width))
        )
    }
}
