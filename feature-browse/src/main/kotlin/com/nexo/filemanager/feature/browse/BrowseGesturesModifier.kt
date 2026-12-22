package com.nexo.filemanager.feature.browse

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * 2-finger pinch gesture on grid view that scales column count between 2..5
 * without stealing single-finger scrolling.
 */
internal fun Modifier.pinchGridColumns(
    enabled: Boolean,
    currentColumns: Int,
    onColumnsChanged: (Int) -> Unit,
): Modifier = composed {
    if (!enabled) return@composed Modifier
    val colsState by rememberUpdatedState(currentColumns)
    val callbackState by rememberUpdatedState(onColumnsChanged)
    val haptics = LocalHapticFeedback.current

    Modifier.pointerInput(enabled) {
        awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false)
            var scaleAccum = 1f
            do {
                val event = awaitPointerEvent()
                val pressedCount = event.changes.count { it.pressed }
                if (pressedCount >= 2) {
                    val zoom = event.calculateZoom()
                    scaleAccum *= zoom
                    if (scaleAccum > 1.24f) {
                        val next = (colsState - 1).coerceIn(2, 5)
                        if (next != colsState) {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            callbackState(next)
                        }
                        scaleAccum = 1f
                    } else if (scaleAccum < 0.80f) {
                        val next = (colsState + 1).coerceIn(2, 5)
                        if (next != colsState) {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            callbackState(next)
                        }
                        scaleAccum = 1f
                    }
                    event.changes.forEach { if (it.positionChanged()) it.consume() }
                }
            } while (event.changes.any { it.pressed })
        }
    }
}

/**
 * Active sweep-to-select gesture for LazyColumn when drag-to-select mode is armed.
 */
internal fun Modifier.dragToSelectList(
    enabled: Boolean,
    listState: LazyListState,
    orderedKeys: List<String>,
    selectedKeys: Set<String>,
    scope: CoroutineScope,
    onUpdateSelection: (Set<String>) -> Unit,
): Modifier = composed {
    if (!enabled) return@composed Modifier
    val density = LocalDensity.current
    val edgeZonePx = with(density) { 48.dp.toPx() }
    val keysState by rememberUpdatedState(orderedKeys)
    val selectedState by rememberUpdatedState(selectedKeys)
    val callbackState by rememberUpdatedState(onUpdateSelection)
    val haptics = LocalHapticFeedback.current

    Modifier.pointerInput(enabled, listState) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            val keyIndexMap = keysState.withIndex().associate { it.value to it.index }
            fun keyAt(y: Float): Int? {
                val itemInfo = listState.layoutInfo.visibleItemsInfo.firstOrNull { info ->
                    y >= info.offset && y <= info.offset + info.size
                } ?: return null
                val itemKey = itemInfo.key as? String ?: return null
                return keyIndexMap[itemKey]
            }

            val anchorIdx = keyAt(down.position.y) ?: return@awaitEachGesture
            val baseSelected = selectedState
            val selectRange = anchorIdx !in baseSelected.mapNotNull { keyIndexMap[it] }.toSet()
            var lastIdx = anchorIdx

            fun applyTo(targetIdx: Int) {
                val lo = minOf(anchorIdx, targetIdx).coerceIn(0, (keysState.size - 1).coerceAtLeast(0))
                val hi = maxOf(anchorIdx, targetIdx).coerceIn(lo, (keysState.size - 1).coerceAtLeast(0))
                if (keysState.isEmpty()) return
                val rangeKeys = keysState.subList(lo, hi + 1).toSet()
                val next = if (selectRange) baseSelected + rangeKeys else baseSelected - rangeKeys
                callbackState(next)
            }

            applyTo(anchorIdx)
            down.consume()

            while (true) {
                val event = awaitPointerEvent()
                val change = event.changes.firstOrNull() ?: break
                if (!change.pressed) break
                change.consume()

                val posY = change.position.y
                val vpHeight = listState.layoutInfo.viewportSize.height.toFloat().coerceAtLeast(1f)
                if (posY < edgeZonePx) {
                    scope.launch { listState.scrollBy(-18f) }
                } else if (posY > vpHeight - edgeZonePx) {
                    scope.launch { listState.scrollBy(18f) }
                }

                val currentIdx = keyAt(posY)
                if (currentIdx != null && currentIdx != lastIdx) {
                    lastIdx = currentIdx
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    applyTo(currentIdx)
                }
            }
        }
    }
}

/**
 * Active sweep-to-select gesture for LazyVerticalGrid when drag-to-select mode is armed.
 */
internal fun Modifier.dragToSelectGrid(
    enabled: Boolean,
    gridState: LazyGridState,
    orderedKeys: List<String>,
    selectedKeys: Set<String>,
    scope: CoroutineScope,
    onUpdateSelection: (Set<String>) -> Unit,
): Modifier = composed {
    if (!enabled) return@composed Modifier
    val density = LocalDensity.current
    val edgeZonePx = with(density) { 48.dp.toPx() }
    val keysState by rememberUpdatedState(orderedKeys)
    val selectedState by rememberUpdatedState(selectedKeys)
    val callbackState by rememberUpdatedState(onUpdateSelection)
    val haptics = LocalHapticFeedback.current

    Modifier.pointerInput(enabled, gridState) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            val keyIndexMap = keysState.withIndex().associate { it.value to it.index }
            fun keyAt(pos: Offset): Int? {
                val itemInfo = gridState.layoutInfo.visibleItemsInfo.firstOrNull { info ->
                    pos.x >= info.offset.x &&
                        pos.x <= info.offset.x + info.size.width &&
                        pos.y >= info.offset.y &&
                        pos.y <= info.offset.y + info.size.height
                } ?: return null
                val itemKey = itemInfo.key as? String ?: return null
                return keyIndexMap[itemKey]
            }

            val anchorIdx = keyAt(down.position) ?: return@awaitEachGesture
            val baseSelected = selectedState
            val selectRange = keysState.getOrNull(anchorIdx)?.let { it !in baseSelected } ?: true
            var lastIdx = anchorIdx

            fun applyTo(targetIdx: Int) {
                if (keysState.isEmpty()) return
                val lo = minOf(anchorIdx, targetIdx).coerceIn(0, keysState.lastIndex)
                val hi = maxOf(anchorIdx, targetIdx).coerceIn(lo, keysState.lastIndex)
                val rangeKeys = keysState.subList(lo, hi + 1).toSet()
                val next = if (selectRange) baseSelected + rangeKeys else baseSelected - rangeKeys
                callbackState(next)
            }

            applyTo(anchorIdx)
            down.consume()

            while (true) {
                val event = awaitPointerEvent()
                val change = event.changes.firstOrNull() ?: break
                if (!change.pressed) break
                change.consume()

                val pos = change.position
                val vpHeight = gridState.layoutInfo.viewportSize.height.toFloat().coerceAtLeast(1f)
                if (pos.y < edgeZonePx) {
                    scope.launch { gridState.scrollBy(-18f) }
                } else if (pos.y > vpHeight - edgeZonePx) {
                    scope.launch { gridState.scrollBy(18f) }
                }

                val currentIdx = keyAt(pos)
                if (currentIdx != null && currentIdx != lastIdx) {
                    lastIdx = currentIdx
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    applyTo(currentIdx)
                }
            }
        }
    }
}
