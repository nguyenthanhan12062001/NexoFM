package com.nexo.filemanager.designsystem.components

import android.content.res.Configuration
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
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
import com.nexo.filemanager.core.format.ByteSizeFormatter
import com.nexo.filemanager.core.model.FileCategory
import com.nexo.filemanager.core.model.FileEntry
import com.nexo.filemanager.designsystem.theme.LocalNexoCategories
import com.nexo.filemanager.designsystem.theme.LocalNexoSpacing
import com.nexo.filemanager.designsystem.theme.NexoTheme
import com.nexo.filemanager.designsystem.theme.ThemeMode
import java.text.DateFormat
import java.util.Date

@Immutable
data class FileRowUiModel(
    val entry: FileEntry,
    val isSelected: Boolean = false,
    val matchRanges: List<IntRange> = emptyList(),
)

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun NexoFileRow(
    model: FileRowUiModel,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onMoreClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = LocalNexoSpacing.current
    val haptics = LocalHapticFeedback.current
    val bgColor by animateColorAsState(
        targetValue = if (model.isSelected) {
            MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f)
        } else {
            MaterialTheme.colorScheme.surface
        },
        label = "row_selection_bg",
    )

    val entry = model.entry
    val metadataText = buildString {
        if (entry.isDirectory) {
            entry.childCount?.let { append("$it items") } ?: append("Folder")
        } else {
            append(ByteSizeFormatter.format(entry.sizeBytes))
        }
        if (entry.modifiedAtMillis > 0L) {
            append(" · ")
            append(DateFormat.getDateInstance(DateFormat.SHORT).format(Date(entry.modifiedAtMillis)))
        }
        if (entry.isCloudOnly) {
            append(" · Cloud")
        }
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(bgColor)
            .semantics { selected = model.isSelected }
            .combinedClickable(
                onClick = onClick,
                onLongClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    onLongClick()
                },
            )
            .padding(horizontal = spacing.sm, vertical = spacing.xs)
            .testTag("file_row_${entry.name}"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box {
            NexoFileBadgeIcon(
                category = entry.category,
                contentDescription = entry.category.name,
            )
            if (model.isSelected) {
                Icon(
                    imageVector = Icons.Rounded.CheckCircle,
                    contentDescription = "Selected",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .size(18.dp)
                        .align(Alignment.BottomEnd)
                        .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(9.dp)),
                )
            }
        }

        Spacer(Modifier.width(spacing.sm))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = buildHighlightedName(entry.name, model.matchRanges),
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = if (entry.isDirectory) FontWeight.SemiBold else FontWeight.Normal,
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
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun NexoGridTile(
    model: FileRowUiModel,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = LocalNexoSpacing.current
    val haptics = LocalHapticFeedback.current
    val entry = model.entry

    Card(
        modifier = modifier
            .fillMaxWidth()
            .semantics { selected = model.isSelected }
            .combinedClickable(
                onClick = onClick,
                onLongClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    onLongClick()
                },
            )
            .testTag("file_grid_${entry.name}"),
        colors = CardDefaults.cardColors(
            containerColor = if (model.isSelected) {
                MaterialTheme.colorScheme.secondaryContainer
            } else {
                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
            },
        ),
        shape = MaterialTheme.shapes.medium,
    ) {
        Column(
            modifier = Modifier.padding(spacing.sm),
            horizontalAlignment = Alignment.Start,
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                NexoFileBadgeIcon(category = entry.category, contentDescription = entry.category.name)
                if (model.isSelected) {
                    Icon(
                        imageVector = Icons.Rounded.CheckCircle,
                        contentDescription = "Selected",
                        tint = MaterialTheme.colorScheme.primary,
                    )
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
                text = if (entry.isDirectory) "Folder" else ByteSizeFormatter.format(entry.sizeBytes),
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
    onSegmentClick: (String) -> Unit,
    onSegmentLongClick: (String) -> Unit,
    onEditPathClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val segments = parseBreadcrumbs(currentPath)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .horizontalScroll(rememberScrollState()),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            segments.forEachIndexed { index, (label, path) ->
                val isLast = index == segments.lastIndex
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = if (isLast) {
                        MaterialTheme.colorScheme.primaryContainer
                    } else {
                        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
                    },
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .combinedClickable(
                            onClick = { onSegmentClick(path) },
                            onLongClick = { onSegmentLongClick(path) },
                        )
                        .testTag("breadcrumb_$index"),
                ) {
                    Box(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelMedium,
                            color = if (isLast) {
                                MaterialTheme.colorScheme.onPrimaryContainer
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
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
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
            )
        }
    }
}

private fun parseBreadcrumbs(path: String): List<Pair<String, String>> {
    if (path.startsWith("content://")) {
        return listOf("SAF Storage" to path)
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
    NexoTheme(themeMode = ThemeMode.SYSTEM, dynamicColor = false) {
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
