package com.nexo.filemanager.designsystem.components

import android.content.res.Configuration
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.nexo.filemanager.core.format.ByteSizeFormatter
import com.nexo.filemanager.core.model.FileCategory
import com.nexo.filemanager.core.model.FileEntry
import com.nexo.filemanager.core.model.StorageVolumeInfo
import com.nexo.filemanager.designsystem.theme.LocalNexoCategories
import com.nexo.filemanager.designsystem.theme.LocalNexoSpacing
import com.nexo.filemanager.designsystem.theme.LocalNexoSurfaces
import com.nexo.filemanager.designsystem.theme.NexoTheme
import com.nexo.filemanager.designsystem.theme.ThemeMode
import java.io.File
import java.text.DateFormat
import java.util.Date

@Immutable
data class FileRowUiModel(
    val entry: FileEntry,
    val isSelected: Boolean = false,
    val matchRanges: List<IntRange> = emptyList(),
    val showParentPath: Boolean = false,
    val isSelectionMode: Boolean = false,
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
) {
    val spacing = LocalNexoSpacing.current
    val surfaces = LocalNexoSurfaces.current
    val haptics = LocalHapticFeedback.current

    val bgColor by animateColorAsState(
        targetValue = if (model.isSelected) {
            MaterialTheme.colorScheme.primary.copy(alpha = if (surfaces.isDark) 0.14f else 0.11f)
        } else {
            Color.Transparent
        },
        label = "row_selection_bg",
    )

    val entry = model.entry
    val datePart = if (entry.modifiedAtMillis > 0L) {
        DateFormat.getDateInstance(DateFormat.SHORT).format(Date(entry.modifiedAtMillis))
    } else ""

    val metadataText = buildString {
        if (model.showParentPath) {
            val shortParent = entry.parentPath.removePrefix("/storage/emulated/0").ifBlank { "/" }
            append(shortParent)
            if (datePart.isNotEmpty()) append(" · ").append(datePart)
        } else {
            if (entry.isDirectory) {
                entry.childCount?.let { append("$it items") } ?: append("Folder")
            } else {
                append(ByteSizeFormatter.format(entry.sizeBytes))
            }
            if (datePart.isNotEmpty()) append(" · ").append(datePart)
            if (entry.isCloudOnly) append(" · Cloud")
        }
    }

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 60.dp)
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
                .padding(start = spacing.sm, end = 4.dp, top = 8.dp, bottom = 8.dp)
                .testTag("file_row_${entry.name}"),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = if (model.isSelectionMode) {
                    Modifier.clickable {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onLongClick()
                    }
                } else {
                    Modifier
                },
            ) {
                NexoFileBadgeIcon(
                    entry = entry,
                    contentDescription = entry.category.name,
                    boxSize = 42.dp,
                )
                if (model.isSelected) {
                    Icon(
                        imageVector = Icons.Rounded.CheckCircle,
                        contentDescription = "Selected",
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
                Text(
                    text = buildHighlightedName(entry.name, model.matchRanges),
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = if (entry.isDirectory) FontWeight.SemiBold else FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = metadataText,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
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
        if (showDivider && !model.isSelected) {
            HorizontalDivider(
                modifier = Modifier.padding(start = 66.dp, end = 12.dp),
                thickness = 0.5.dp,
                color = surfaces.subtleBorder.copy(alpha = 0.55f),
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun NexoGridTile(
    model: FileRowUiModel,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
    onMoreClick: (() -> Unit)? = null,
) {
    val spacing = LocalNexoSpacing.current
    val surfaces = LocalNexoSurfaces.current
    val haptics = LocalHapticFeedback.current
    val entry = model.entry

    Surface(
        modifier = modifier
            .fillMaxWidth()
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
            modifier = Modifier.padding(spacing.sm),
            horizontalAlignment = Alignment.Start,
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(74.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(surfaces.panelElevated),
            ) {
                if (entry.category == FileCategory.IMAGES && !entry.isCloudOnly) {
                    AsyncImage(
                        model = if (entry.isSafUri) entry.path else File(entry.path),
                        contentDescription = entry.name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.matchParentSize(),
                    )
                } else {
                    NexoFileBadgeIcon(
                        entry = entry,
                        contentDescription = entry.category.name,
                        boxSize = 44.dp,
                        modifier = Modifier.align(Alignment.Center),
                    )
                }

                if (model.isSelected) {
                    Icon(
                        imageVector = Icons.Rounded.CheckCircle,
                        contentDescription = "Selected",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(6.dp)
                            .size(20.dp)
                            .background(MaterialTheme.colorScheme.surface, CircleShape),
                    )
                } else if (onMoreClick != null) {
                    IconButton(
                        onClick = onMoreClick,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .size(34.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.MoreVert,
                            contentDescription = "More actions",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }

            Spacer(Modifier.height(spacing.xs))
            Text(
                text = entry.name,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = if (entry.isDirectory) {
                    entry.childCount?.let { "$it items" } ?: "Folder"
                } else {
                    ByteSizeFormatter.format(entry.sizeBytes)
                },
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun NexoBreadcrumbBar(
    currentPath: String,
    volumes: List<StorageVolumeInfo> = emptyList(),
    onSegmentClick: (String) -> Unit,
    onSegmentLongClick: (String) -> Unit,
    onEditPathClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val surfaces = LocalNexoSurfaces.current
    val scrollState = rememberScrollState()
    var showVolumeMenu by remember { mutableStateOf(false) }

    val matchingVolume = remember(currentPath, volumes) {
        volumes
            .sortedByDescending { it.rootPath.length }
            .firstOrNull { currentPath.startsWith(it.rootPath) }
    }
    val segments = remember(currentPath, matchingVolume) {
        parseBreadcrumbs(currentPath, matchingVolume)
    }

    LaunchedEffect(currentPath) {
        scrollState.animateScrollTo(scrollState.maxValue)
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box {
            IconButton(
                onClick = {
                    if (volumes.size > 1) showVolumeMenu = true
                    else onSegmentClick(matchingVolume?.rootPath ?: "/storage/emulated/0")
                },
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("breadcrumb_root_button"),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Home,
                    contentDescription = "Storage root",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp),
                )
            }
            DropdownMenu(
                expanded = showVolumeMenu,
                onDismissRequest = { showVolumeMenu = false },
            ) {
                volumes.forEach { vol ->
                    DropdownMenuItem(
                        text = { Text(vol.label) },
                        onClick = {
                            showVolumeMenu = false
                            onSegmentClick(vol.rootPath)
                        },
                    )
                }
            }
        }

        Row(
            modifier = Modifier
                .weight(1f)
                .horizontalScroll(scrollState),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            segments.forEachIndexed { index, (label, path) ->
                val isLast = index == segments.lastIndex
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = if (isLast) {
                        MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                    } else {
                        Color.Transparent
                    },
                    border = if (isLast) {
                        BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f))
                    } else null,
                    modifier = Modifier
                        .heightIn(min = 38.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .combinedClickable(
                            onClick = { onSegmentClick(path) },
                            onLongClick = { onSegmentLongClick(path) },
                        )
                        .testTag("breadcrumb_$index"),
                ) {
                    Box(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = if (isLast) FontWeight.SemiBold else FontWeight.Normal,
                            color = if (isLast) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            maxLines = 1,
                        )
                    }
                }
                if (!isLast) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                        contentDescription = null,
                        tint = surfaces.subtleBorder,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
        }

        IconButton(
            onClick = onEditPathClick,
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .testTag("breadcrumb_edit_button"),
        ) {
            Icon(
                imageVector = Icons.Rounded.Edit,
                contentDescription = "Edit path",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(19.dp),
            )
        }
    }
}

private fun parseBreadcrumbs(
    path: String,
    volume: StorageVolumeInfo?,
): List<Pair<String, String>> {
    if (path.startsWith("content://")) {
        return listOf((volume?.label ?: "SAF Storage") to path)
    }
    if (volume != null && path.startsWith(volume.rootPath)) {
        val root = volume.rootPath.trimEnd('/')
        val remainder = path.removePrefix(root).trim('/')
        val result = mutableListOf(volume.label to volume.rootPath)
        if (remainder.isNotEmpty()) {
            val acc = StringBuilder(root)
            for (part in remainder.split('/').filter { it.isNotEmpty() }) {
                acc.append('/').append(part)
                result.add(part to acc.toString())
            }
        }
        return result
    }
    val cleaned = path.trimEnd('/').ifEmpty { "/" }
    if (cleaned == "/") return listOf("/" to "/")
    val parts = cleaned.split('/').filter { it.isNotEmpty() }
    val acc = StringBuilder()
    val result = mutableListOf<Pair<String, String>>()
    for (part in parts) {
        acc.append('/').append(part)
        result.add(part to acc.toString())
    }
    return result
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
