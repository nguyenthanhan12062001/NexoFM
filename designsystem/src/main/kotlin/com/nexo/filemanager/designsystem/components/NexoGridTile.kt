package com.nexo.filemanager.designsystem.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nexo.filemanager.core.format.ByteSizeFormatter
import com.nexo.filemanager.designsystem.R
import com.nexo.filemanager.designsystem.theme.LocalNexoSpacing
import com.nexo.filemanager.designsystem.theme.LocalNexoSurfaces

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun NexoGridTile(
    model: FileRowUiModel,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
    onMoreClick: (() -> Unit)? = null,
    onThumbnailLongClick: (() -> Unit)? = null,
    onToggleSelectClick: (() -> Unit)? = null,
    onSecondaryClick: (() -> Unit)? = null,
) {
    val spacing = LocalNexoSpacing.current
    val surfaces = LocalNexoSurfaces.current
    val haptics = LocalHapticFeedback.current
    val entry = model.entry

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

    val selectAction = onToggleSelectClick ?: onLongClick

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .then(secondaryClickModifier)
            .semantics { selected = model.isSelected }
            .clip(MaterialTheme.shapes.medium)
            .combinedClickable(
                onClick = onClick,
                onLongClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    onLongClick()
                },
            )
            .testTag("file_grid_${entry.name}"),
        color = if (model.isSelected) {
            MaterialTheme.colorScheme.primary.copy(alpha = if (surfaces.isDark) 0.16f else 0.12f)
        } else {
            surfaces.panelBase
        },
        border = BorderStroke(
            width = if (model.isSelected) 1.5.dp else 1.dp,
            color = if (model.isSelected) {
                MaterialTheme.colorScheme.primary.copy(alpha = 0.7f)
            } else {
                surfaces.subtleBorder.copy(alpha = 0.65f)
            },
        ),
        shape = MaterialTheme.shapes.medium,
    ) {
        Column(
            modifier = Modifier.padding(if (model.isMediaGrid) 6.dp else spacing.sm),
            horizontalAlignment = Alignment.Start,
        ) {
            val previewContainerModifier = if (model.isMediaGrid) {
                Modifier
                    .fillMaxWidth()
                    .aspectRatio(1f)
            } else {
                Modifier
                    .fillMaxWidth()
                    .height(78.dp)
            }
            Box(
                modifier = previewContainerModifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(surfaces.panelElevated)
                    .then(
                        if (!model.isSelectionMode && onThumbnailLongClick != null) {
                            Modifier.combinedClickable(
                                onClick = onClick,
                                onLongClick = {
                                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                    onThumbnailLongClick()
                                },
                            )
                        } else {
                            Modifier
                        }
                    ),
            ) {
                if (entry.isDirectory) {
                    NexoFolderThumbnailOrBadge(
                        entry = entry,
                        boxSize = 52.dp,
                        modifier = Modifier.align(Alignment.Center),
                    )
                } else {
                    NexoFileThumbnailOrBadge(
                        entry = entry,
                        showThumbnails = model.showThumbnails,
                        pdfThumbnails = model.pdfThumbnails,
                        videoThumbnails = model.videoThumbnails,
                        musicArtwork = model.musicArtwork,
                        apkIcons = model.apkIcons,
                        boxSize = 52.dp,
                        modifier = Modifier.align(Alignment.Center),
                        fillContainer = model.isMediaGrid,
                        cornerRadius = if (model.isMediaGrid) 10.dp else null,
                    )
                }

                if (model.isMediaGrid && !entry.isDirectory && entry.extension.isNotBlank()) {
                    Surface(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(6.dp),
                        shape = RoundedCornerShape(6.dp),
                        color = Color.Black.copy(alpha = 0.62f),
                    ) {
                        Text(
                            text = entry.extension.uppercase().take(4),
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .minimumInteractiveComponentSize()
                        .clickable {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            selectAction()
                        }
                        .testTag("file_grid_select_${entry.name}"),
                    contentAlignment = Alignment.Center,
                ) {
                    if (model.isSelected) {
                        Icon(
                            imageVector = Icons.Rounded.CheckCircle,
                            contentDescription = stringResource(R.string.cd_selected),
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier
                                .size(22.dp)
                                .background(MaterialTheme.colorScheme.surface, CircleShape),
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.RadioButtonUnchecked,
                            contentDescription = stringResource(R.string.browse_swipe_select),
                            tint = if (model.isMediaGrid) Color.White.copy(alpha = 0.85f) else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f),
                            modifier = Modifier
                                .size(20.dp)
                                .background(
                                    if (model.isMediaGrid) Color.Black.copy(alpha = 0.35f) else Color.Transparent,
                                    CircleShape,
                                ),
                        )
                    }
                }
            }

            Spacer(Modifier.height(spacing.xs))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (entry.tagColor > 0) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(nexoTagColor(entry.tagColor)),
                            )
                            Spacer(Modifier.width(5.dp))
                        }
                        Text(
                            text = entry.name,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                            maxLines = if (model.isMediaGrid) 1 else 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = if (entry.isDirectory) {
                            if (entry.sizeBytes > 0L) ByteSizeFormatter.format(entry.sizeBytes)
                            else entry.childCount?.let { stringResource(R.string.browse_items_count, it) }
                                ?: stringResource(R.string.folder_label)
                        } else {
                            ByteSizeFormatter.format(entry.sizeBytes)
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                }
                if (onMoreClick != null && !model.isSelectionMode) {
                    IconButton(
                        onClick = onMoreClick,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("file_grid_more_${entry.name}"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.MoreVert,
                            contentDescription = stringResource(R.string.cd_more_actions),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
        }
    }
}
