package com.nexo.filemanager.designsystem.components

import android.content.res.Configuration
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.nexo.filemanager.core.model.FileCategory
import com.nexo.filemanager.core.model.FileEntry
import com.nexo.filemanager.designsystem.R
import com.nexo.filemanager.designsystem.theme.LocalNexoCategories
import com.nexo.filemanager.designsystem.theme.LocalNexoSpacing
import com.nexo.filemanager.designsystem.theme.LocalNexoSurfaces
import com.nexo.filemanager.designsystem.theme.NexoTheme
import com.nexo.filemanager.designsystem.theme.ThemeMode
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

@Immutable
data class FileRowUiModel(
    val entry: FileEntry,
    val isSelected: Boolean = false,
    val matchRanges: List<IntRange> = emptyList(),
    val showParentPath: Boolean = false,
    val isSelectionMode: Boolean = false,
    val listItemSize: String = "Medium",
    val fontSize: String = "Normal",
    val showFileSize: Boolean = true,
    val showFileDate: Boolean = true,
    val showFileTime: Boolean = false,
    val showThumbnails: Boolean = true,
    val pdfThumbnails: Boolean = true,
    val videoThumbnails: Boolean = true,
    val musicArtwork: Boolean = true,
    val apkIcons: Boolean = true,
    val precomputedMeta: String? = null,
    val isMediaGrid: Boolean = false,
)

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun NexoFileRow(
    model: FileRowUiModel,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onMoreClick: () -> Unit,
    modifier: Modifier = Modifier,
    showDivider: Boolean = true,
    onThumbnailLongClick: (() -> Unit)? = null,
    onToggleSelectIconClick: (() -> Unit)? = null,
    enableSwipeActions: Boolean = false,
    onSwipeRight: (() -> Unit)? = null,
    onSwipeLeft: (() -> Unit)? = null,
    onSecondaryClick: (() -> Unit)? = null,
) {
    val spacing = LocalNexoSpacing.current
    val surfaces = LocalNexoSurfaces.current
    val haptics = LocalHapticFeedback.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()

    val bgColor = if (model.isSelected) {
        MaterialTheme.colorScheme.primary.copy(alpha = if (surfaces.isDark) 0.14f else 0.11f)
    } else {
        Color.Transparent
    }

    val entry = model.entry
    val minRowHeight = when (model.listItemSize) {
        "Compact" -> 48.dp
        "Expanded" -> 80.dp
        else -> 62.dp
    }
    val iconBoxSize = when (model.listItemSize) {
        "Compact" -> 34.dp
        "Expanded" -> 48.dp
        else -> 42.dp
    }
    val verticalPadding = when (model.listItemSize) {
        "Compact" -> 4.dp
        "Expanded" -> 12.dp
        else -> 8.dp
    }

    val titleStyle = when (model.fontSize) {
        "Small" -> MaterialTheme.typography.bodyMedium
        "Large" -> MaterialTheme.typography.titleMedium
        else -> MaterialTheme.typography.bodyLarge
    }
    val metaStyle = when (model.fontSize) {
        "Small" -> MaterialTheme.typography.labelSmall
        "Large" -> MaterialTheme.typography.bodyMedium
        else -> MaterialTheme.typography.bodySmall
    }

    val metadataText = model.precomputedMeta ?: run {
        val context = LocalContext.current
        remember(
            entry.path,
            entry.sizeBytes,
            entry.childCount,
            entry.modifiedAtMillis,
            entry.isCloudOnly,
            model.showParentPath,
            model.showFileSize,
            model.showFileDate,
            model.showFileTime,
        ) {
            val res = context.resources
            NexoFileMetadataFormatter.formatSingle(
                entry = entry,
                showParentPath = model.showParentPath,
                showFileSize = model.showFileSize,
                showFileDate = model.showFileDate,
                showFileTime = model.showFileTime,
                itemsCountProvider = { c -> res.getString(R.string.browse_items_count, c) },
                folderLabel = res.getString(R.string.folder_label),
                cloudLabel = res.getString(R.string.cloud_label),
            )
        }
    }

    val swipeOffset = remember(entry.path) { Animatable(0f) }
    val thresholdPx = with(density) { 72.dp.toPx() }
    val maxSwipePx = with(density) { 108.dp.toPx() }
    var crossedThreshold by remember(entry.path) { mutableStateOf(false) }

    val canSwipe = enableSwipeActions && !model.isSelectionMode && (onSwipeRight != null || onSwipeLeft != null)
    val minDrag = if (canSwipe && onSwipeLeft != null) -maxSwipePx else 0f
    val maxDrag = if (canSwipe && onSwipeRight != null) maxSwipePx else 0f

    val draggableModifier = if (canSwipe) {
        Modifier.draggable(
            orientation = Orientation.Horizontal,
            state = rememberDraggableState { delta ->
                scope.launch {
                    val next = (swipeOffset.value + delta).coerceIn(minDrag, maxDrag)
                    swipeOffset.snapTo(next)
                    val crossed = abs(next) >= thresholdPx
                    if (crossed && !crossedThreshold) {
                        crossedThreshold = true
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    } else if (!crossed && crossedThreshold) {
                        crossedThreshold = false
                    }
                }
            },
            onDragStopped = {
                val finalOffset = swipeOffset.value
                crossedThreshold = false
                when {
                    finalOffset >= thresholdPx && onSwipeRight != null -> onSwipeRight()
                    finalOffset <= -thresholdPx && onSwipeLeft != null -> onSwipeLeft()
                }
                scope.launch {
                    swipeOffset.animateTo(0f, spring(stiffness = Spring.StiffnessMediumLow))
                }
            },
        )
    } else {
        Modifier
    }

    val secondaryClickModifier = if (onSecondaryClick != null) {
        Modifier.pointerInput(entry.path, onSecondaryClick) {
            awaitPointerEventScope {
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    if (event.type == PointerEventType.Press && event.buttons.isSecondaryPressed) {
                        onSecondaryClick()
                    }
                }
            }
        }
    } else {
        Modifier
    }

    Column(modifier = modifier.fillMaxWidth()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .then(draggableModifier)
                .then(secondaryClickModifier),
        ) {
            if (canSwipe && abs(swipeOffset.value) > 4f) {
                val isRight = swipeOffset.value > 0f
                val fraction = (abs(swipeOffset.value) / thresholdPx).coerceIn(0f, 1f)
                val pillBg = if (isRight) {
                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f + 0.55f * fraction)
                } else {
                    MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.35f + 0.55f * fraction)
                }
                val iconTint = if (isRight) {
                    MaterialTheme.colorScheme.onPrimaryContainer
                } else {
                    MaterialTheme.colorScheme.onErrorContainer
                }
                Row(
                    modifier = Modifier
                        .matchParentSize()
                        .clip(RoundedCornerShape(12.dp))
                        .background(pillBg)
                        .padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = if (isRight) Arrangement.Start else Arrangement.End,
                ) {
                    Icon(
                        imageVector = if (isRight) Icons.Rounded.CheckCircle else Icons.Rounded.DeleteOutline,
                        contentDescription = null,
                        tint = iconTint,
                        modifier = Modifier.size(20.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = stringResource(if (isRight) R.string.browse_swipe_select else R.string.browse_swipe_trash),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = iconTint,
                    )
                }
            }

            Row(
                modifier = Modifier
                    .offset { IntOffset(swipeOffset.value.roundToInt(), 0) }
                    .fillMaxWidth()
                    .heightIn(min = minRowHeight)
                    .clip(RoundedCornerShape(12.dp))
                    .background(bgColor)
                    .then(
                        if (model.isSelected) {
                            Modifier.border(
                                1.dp,
                                MaterialTheme.colorScheme.primary.copy(alpha = 0.4f),
                                RoundedCornerShape(12.dp),
                            )
                        } else {
                            Modifier
                        }
                    )
                    .semantics { selected = model.isSelected }
                    .combinedClickable(
                        onClick = onClick,
                        onLongClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            onLongClick()
                        },
                    )
                    .padding(start = spacing.xs, end = 4.dp, top = verticalPadding, bottom = verticalPadding)
                    .testTag("file_row_${entry.name}"),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val iconSelectAction = onToggleSelectIconClick ?: onLongClick
                Box(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(8.dp))
                        .combinedClickable(
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                iconSelectAction()
                            },
                            onLongClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                if (!model.isSelectionMode && onThumbnailLongClick != null) {
                                    onThumbnailLongClick()
                                } else {
                                    onLongClick()
                                }
                            },
                        )
                        .testTag("file_row_thumb_${entry.name}"),
                    contentAlignment = Alignment.Center,
                ) {
                    if (entry.isDirectory) {
                        NexoFolderThumbnailOrBadge(
                            entry = entry,
                            boxSize = iconBoxSize,
                        )
                    } else {
                        NexoFileThumbnailOrBadge(
                            entry = entry,
                            showThumbnails = model.showThumbnails,
                            pdfThumbnails = model.pdfThumbnails,
                            videoThumbnails = model.videoThumbnails,
                            musicArtwork = model.musicArtwork,
                            apkIcons = model.apkIcons,
                            boxSize = iconBoxSize,
                        )
                    }
                    if (model.isSelected) {
                        Icon(
                            imageVector = Icons.Rounded.CheckCircle,
                            contentDescription = stringResource(R.string.cd_selected),
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier
                                .size(18.dp)
                                .align(Alignment.BottomEnd)
                                .background(MaterialTheme.colorScheme.background, CircleShape),
                        )
                    }
                }

                Spacer(Modifier.width(spacing.sm))

                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (entry.tagColor > 0) {
                            Box(
                                modifier = Modifier
                                    .size(9.dp)
                                    .clip(CircleShape)
                                    .background(nexoTagColor(entry.tagColor)),
                            )
                            Spacer(Modifier.width(6.dp))
                        }
                        Text(
                            text = buildHighlightedName(entry.name, model.matchRanges),
                            style = titleStyle,
                            fontWeight = if (entry.isDirectory) FontWeight.SemiBold else FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                    }
                    if (metadataText.isNotEmpty()) {
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = metadataText,
                            style = metaStyle,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                IconButton(
                    onClick = onMoreClick,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("file_row_more_${entry.name}"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.MoreVert,
                        contentDescription = "More actions for ${entry.name}",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        if (showDivider && !model.isSelected) {
            HorizontalDivider(
                modifier = Modifier.padding(start = if (model.listItemSize == "Compact") 56.dp else 66.dp, end = 12.dp),
                thickness = 0.5.dp,
                color = surfaces.subtleBorder.copy(alpha = 0.55f),
            )
        }
    }
}

@Composable
private fun buildHighlightedName(name: String, ranges: List<IntRange>): AnnotatedString {
    if (ranges.isEmpty()) return AnnotatedString(name)
    val palette = LocalNexoCategories.current
    return buildAnnotatedString {
        append(name)
        for (range in ranges) {
            val safeStart = range.first.coerceIn(0, name.length)
            val safeEnd = (range.last + 1).coerceIn(safeStart, name.length)
            if (safeEnd > safeStart) {
                addStyle(
                    SpanStyle(
                        background = palette.highlightMatchBg,
                        color = palette.highlightMatchText,
                        fontWeight = FontWeight.Bold,
                    ),
                    start = safeStart,
                    end = safeEnd,
                )
            }
        }
    }
}

@Preview(name = "FileRow Light", showBackground = true)
@Preview(name = "FileRow Dark", uiMode = Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Preview(name = "FileRow Large Font 200%", fontScale = 2.0f, showBackground = true)
@Composable
private fun NexoFileRowPreview() {
    NexoTheme(themeMode = ThemeMode.DARK, dynamicColor = false) {
        NexoFileRow(
            model = FileRowUiModel(
                entry = FileEntry(
                    volumeId = "internal",
                    parentPath = "/storage/emulated/0",
                    name = "extremely_long_project_architecture_release_notes_2026_final_v12.pdf",
                    path = "/storage/emulated/0/extremely_long_project_architecture_release_notes_2026_final_v12.pdf",
                    extension = "pdf",
                    sizeBytes = 14_820_412L,
                    modifiedAtMillis = 1765238400000L,
                    isDirectory = false,
                    isHidden = false,
                    category = FileCategory.DOCUMENTS,
                    mimeType = "application/pdf",
                ),
                isSelected = true,
                matchRanges = listOf(15..21),
            ),
            onClick = {},
            onLongClick = {},
            onMoreClick = {},
        )
    }
}
