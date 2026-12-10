package com.nexo.filemanager.feature.browse

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CompareArrows
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nexo.filemanager.core.format.ByteSizeFormatter
import com.nexo.filemanager.core.model.FolderDiffSnapshot
import com.nexo.filemanager.core.model.FolderDiffStatus
import com.nexo.filemanager.designsystem.R
import com.nexo.filemanager.designsystem.theme.LocalNexoSurfaces

@Composable
internal fun FolderDiffDialog(
    snapshot: FolderDiffSnapshot,
    onCopyMissingRight: () -> Unit,
    onCopyMissingLeft: () -> Unit,
    onDismiss: () -> Unit,
) {
    BackHandler(onBack = onDismiss)
    val surfaces = LocalNexoSurfaces.current
    var hideIdentical by remember { mutableStateOf(true) }
    var filterStatus by remember { mutableStateOf<FolderDiffStatus?>(null) }

    val filteredItems = remember(snapshot.items, hideIdentical, filterStatus) {
        snapshot.items.filter { item ->
            when {
                filterStatus != null -> item.status == filterStatus
                hideIdentical -> item.status != FolderDiffStatus.SAME
                else -> true
            }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.CompareArrows, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.diff_title))
            }
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = "L: ${snapshot.leftPath}\nR: ${snapshot.rightPath}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    FilterChip(
                        selected = hideIdentical && filterStatus == null,
                        onClick = {
                            filterStatus = null
                            hideIdentical = !hideIdentical
                        },
                        label = { Text(stringResource(R.string.diff_hide_identical), style = MaterialTheme.typography.labelSmall) },
                    )
                    FilterChip(
                        selected = filterStatus == FolderDiffStatus.ONLY_LEFT,
                        onClick = { filterStatus = if (filterStatus == FolderDiffStatus.ONLY_LEFT) null else FolderDiffStatus.ONLY_LEFT },
                        label = { Text(stringResource(R.string.diff_only_left, snapshot.onlyLeftCount), style = MaterialTheme.typography.labelSmall) },
                    )
                    FilterChip(
                        selected = filterStatus == FolderDiffStatus.ONLY_RIGHT,
                        onClick = { filterStatus = if (filterStatus == FolderDiffStatus.ONLY_RIGHT) null else FolderDiffStatus.ONLY_RIGHT },
                        label = { Text(stringResource(R.string.diff_only_right, snapshot.onlyRightCount), style = MaterialTheme.typography.labelSmall) },
                    )
                    FilterChip(
                        selected = filterStatus == FolderDiffStatus.DIFFERENT,
                        onClick = { filterStatus = if (filterStatus == FolderDiffStatus.DIFFERENT) null else FolderDiffStatus.DIFFERENT },
                        label = { Text(stringResource(R.string.diff_different, snapshot.differentCount), style = MaterialTheme.typography.labelSmall) },
                    )
                }

                HorizontalDivider(thickness = 0.5.dp, color = surfaces.subtleBorder)

                if (filteredItems.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(140.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = stringResource(R.string.diff_empty),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 280.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        items(filteredItems, key = { it.relativeName }) { item ->
                            val badgeText = when (item.status) {
                                FolderDiffStatus.ONLY_LEFT -> "+L"
                                FolderDiffStatus.ONLY_RIGHT -> "+R"
                                FolderDiffStatus.DIFFERENT -> "≠"
                                FolderDiffStatus.SAME -> "="
                            }
                            val badgeColor = when (item.status) {
                                FolderDiffStatus.ONLY_LEFT -> MaterialTheme.colorScheme.primary
                                FolderDiffStatus.ONLY_RIGHT -> MaterialTheme.colorScheme.tertiary
                                FolderDiffStatus.DIFFERENT -> surfaces.warningTint
                                FolderDiffStatus.SAME -> MaterialTheme.colorScheme.onSurfaceVariant
                            }
                            Surface(
                                shape = MaterialTheme.shapes.small,
                                color = surfaces.panelElevated,
                                border = BorderStroke(0.5.dp, surfaces.subtleBorder),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = badgeText,
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = badgeColor,
                                        modifier = Modifier.width(28.dp),
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = item.relativeName,
                                            style = MaterialTheme.typography.bodySmall,
                                            fontWeight = FontWeight.Medium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        val leftSize = item.leftEntry?.let {
                                            if (it.isDirectory) stringResource(R.string.folder_label) else ByteSizeFormatter.format(it.sizeBytes)
                                        } ?: "—"
                                        val rightSize = item.rightEntry?.let {
                                            if (it.isDirectory) stringResource(R.string.folder_label) else ByteSizeFormatter.format(it.sizeBytes)
                                        } ?: "—"
                                        Text(
                                            text = "L: $leftSize · R: $rightSize",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                if (snapshot.onlyLeftCount > 0 || snapshot.onlyRightCount > 0) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (snapshot.onlyLeftCount > 0) {
                            Button(
                                onClick = onCopyMissingRight,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("diff_copy_right_button"),
                            ) {
                                Text(stringResource(R.string.diff_copy_missing_right), style = MaterialTheme.typography.labelSmall, maxLines = 1)
                            }
                        }
                        if (snapshot.onlyRightCount > 0) {
                            OutlinedButton(
                                onClick = onCopyMissingLeft,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("diff_copy_left_button"),
                            ) {
                                Text(stringResource(R.string.diff_copy_missing_left), style = MaterialTheme.typography.labelSmall, maxLines = 1)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_close))
            }
        },
    )
}
