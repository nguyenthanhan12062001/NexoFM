package com.nexo.filemanager.feature.home

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Android
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderOff
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nexo.filemanager.core.format.ByteSizeFormatter
import com.nexo.filemanager.core.model.DuplicateGroup
import com.nexo.filemanager.core.model.FileEntry
import com.nexo.filemanager.core.model.FolderUsageNode
import com.nexo.filemanager.core.model.StorageAnalysisSnapshot
import com.nexo.filemanager.designsystem.R
import com.nexo.filemanager.designsystem.components.NexoFileBadgeIcon
import com.nexo.filemanager.designsystem.theme.LocalNexoSurfaces
import java.text.DateFormat
import java.util.Date

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StorageAnalyzerModal(
    snapshot: StorageAnalysisSnapshot,
    onRescan: () -> Unit,
    onOpenPath: (String) -> Unit,
    onOpenFile: (FileEntry) -> Unit,
    onDeletePaths: (List<String>) -> Unit,
    onCleanAllDuplicates: () -> Unit,
    onCleanEmptyFolders: () -> Unit,
    onDismiss: () -> Unit,
) {
    BackHandler(onBack = onDismiss)
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val surfaces = LocalNexoSurfaces.current
    var selectedTab by rememberSaveable { mutableIntStateOf(0) }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 420.dp, max = 660.dp)
                .padding(bottom = 16.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.analyzer_title),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = if (snapshot.isScanning) {
                            stringResource(R.string.analyzer_scanning, snapshot.scanProgressMessage)
                        } else {
                            stringResource(R.string.analyzer_total_scanned, ByteSizeFormatter.format(snapshot.totalScannedBytes))
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                IconButton(
                    onClick = onRescan,
                    enabled = !snapshot.isScanning,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("analyzer_rescan_button"),
                ) {
                    Icon(Icons.Rounded.Refresh, contentDescription = stringResource(R.string.action_rescan))
                }
                IconButton(onClick = onDismiss, modifier = Modifier.minimumInteractiveComponentSize()) {
                    Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.action_close))
                }
            }

            if (snapshot.isScanning) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(280.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator()
                        Spacer(Modifier.height(12.dp))
                        Text(
                            text = stringResource(R.string.analyzer_scanning, snapshot.scanProgressMessage),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                }
            } else {
                val tabs = listOf(
                    stringResource(R.string.analyzer_tab_folders),
                    stringResource(R.string.analyzer_tab_duplicates),
                    stringResource(R.string.analyzer_tab_large),
                    stringResource(R.string.analyzer_tab_apk_empty),
                )
                PrimaryTabRow(selectedTabIndex = selectedTab) {
                    tabs.forEachIndexed { index, title ->
                        Tab(
                            selected = selectedTab == index,
                            onClick = { selectedTab = index },
                            text = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        )
                    }
                }

                when (selectedTab) {
                    0 -> AnalyzerFoldersTab(
                        nodes = snapshot.folderBreakdown,
                        onOpenFolder = {
                            onDismiss()
                            onOpenPath(it.path)
                        },
                    )
                    1 -> AnalyzerDuplicatesTab(
                        groups = snapshot.duplicateGroups,
                        onDeleteSingle = { entry -> onDeletePaths(listOf(entry.path)) },
                        onCleanAllDuplicates = onCleanAllDuplicates,
                    )
                    2 -> AnalyzerLargeFilesTab(
                        files = snapshot.largeFiles,
                        onOpenFile = { entry ->
                            onDismiss()
                            onOpenFile(entry)
                        },
                        onDeleteSingle = { entry -> onDeletePaths(listOf(entry.path)) },
                    )
                    else -> AnalyzerApkAndEmptyTab(
                        apks = snapshot.apkFiles,
                        emptyFolders = snapshot.emptyFolders,
                        onDeleteApk = { onDeletePaths(listOf(it.path)) },
                        onCleanEmptyFolders = onCleanEmptyFolders,
                        onOpenFolder = {
                            onDismiss()
                            onOpenPath(it)
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun AnalyzerFoldersTab(
    nodes: List<FolderUsageNode>,
    onOpenFolder: (FolderUsageNode) -> Unit,
) {
    val surfaces = LocalNexoSurfaces.current
    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        items(nodes, key = { it.path }) { node ->
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = surfaces.panelElevated,
                border = BorderStroke(1.dp, surfaces.subtleBorder),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(MaterialTheme.shapes.medium)
                    .clickable { onOpenFolder(node) },
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Rounded.Folder,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(22.dp),
                        )
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = node.name,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = stringResource(R.string.analyzer_items_meta, node.fileCount, node.dirCount),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Text(
                            text = ByteSizeFormatter.format(node.totalBytes),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    LinearProgressIndicator(
                        progress = { node.fraction },
                        color = MaterialTheme.colorScheme.primary,
                        trackColor = surfaces.subtleBorder,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(5.dp)
                            .clip(RoundedCornerShape(3.dp)),
                    )
                }
            }
        }
    }
}

@Composable
private fun AnalyzerDuplicatesTab(
    groups: List<DuplicateGroup>,
    onDeleteSingle: (FileEntry) -> Unit,
    onCleanAllDuplicates: () -> Unit,
) {
    val surfaces = LocalNexoSurfaces.current
    if (groups.isEmpty()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(240.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(stringResource(R.string.analyzer_no_duplicates), color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        return
    }
    val totalReclaimable = groups.sumOf { it.wastedBytes }
    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "dup_summary_bar") {
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f),
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = stringResource(
                            R.string.analyzer_dup_summary,
                            groups.size,
                            ByteSizeFormatter.format(totalReclaimable),
                        ),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Button(
                        onClick = onCleanAllDuplicates,
                        modifier = Modifier
                            .fillMaxWidth()
                            .minimumInteractiveComponentSize()
                            .testTag("analyzer_clean_duplicates_button"),
                    ) {
                        Icon(Icons.Rounded.CleaningServices, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.analyzer_clean_duplicates))
                    }
                }
            }
        }

        items(groups, key = { "${it.hashHex}_${it.fileSize}" }) { group ->
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = surfaces.panelElevated,
                border = BorderStroke(1.dp, surfaces.subtleBorder),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "${group.entries.first().name} · ${ByteSizeFormatter.format(group.fileSize)} × ${group.entries.size}",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                    )
                    HorizontalDivider(thickness = 0.5.dp, color = surfaces.subtleBorder)
                    group.entries.forEach { file ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = file.path,
                                    style = MaterialTheme.typography.labelSmall,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = DateFormat.getDateTimeInstance().format(Date(file.modifiedAtMillis)),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            IconButton(
                                onClick = { onDeleteSingle(file) },
                                modifier = Modifier.minimumInteractiveComponentSize(),
                            ) {
                                Icon(
                                    Icons.Rounded.DeleteOutline,
                                    contentDescription = stringResource(R.string.action_delete),
                                    tint = MaterialTheme.colorScheme.error,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AnalyzerLargeFilesTab(
    files: List<FileEntry>,
    onOpenFile: (FileEntry) -> Unit,
    onDeleteSingle: (FileEntry) -> Unit,
) {
    val surfaces = LocalNexoSurfaces.current
    if (files.isEmpty()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(240.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(stringResource(R.string.analyzer_no_large), color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        return
    }
    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(files, key = { it.path }) { entry ->
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = surfaces.panelElevated,
                border = BorderStroke(1.dp, surfaces.subtleBorder),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(MaterialTheme.shapes.medium)
                    .clickable { onOpenFile(entry) },
            ) {
                Row(
                    modifier = Modifier.padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    NexoFileBadgeIcon(entry = entry, contentDescription = null, boxSize = 38.dp)
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(entry.name, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            "${ByteSizeFormatter.format(entry.sizeBytes)} · ${entry.parentPath}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    IconButton(
                        onClick = { onDeleteSingle(entry) },
                        modifier = Modifier.minimumInteractiveComponentSize(),
                    ) {
                        Icon(
                            Icons.Rounded.DeleteOutline,
                            contentDescription = stringResource(R.string.action_delete),
                            tint = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AnalyzerApkAndEmptyTab(
    apks: List<FileEntry>,
    emptyFolders: List<String>,
    onDeleteApk: (FileEntry) -> Unit,
    onCleanEmptyFolders: () -> Unit,
    onOpenFolder: (String) -> Unit,
) {
    val surfaces = LocalNexoSurfaces.current
    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (emptyFolders.isNotEmpty()) {
            item(key = "empty_folders_hdr") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.analyzer_empty_folders_title, emptyFolders.size),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                    )
                    OutlinedButton(
                        onClick = onCleanEmptyFolders,
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    ) {
                        Text(stringResource(R.string.analyzer_clean_empty))
                    }
                }
            }
            items(emptyFolders.take(30), key = { "empty_$it" }) { path ->
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = surfaces.panelElevated,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onOpenFolder(path) },
                ) {
                    Row(modifier = Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.FolderOff, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(path, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }

        item(key = "apks_hdr") {
            Text(
                text = stringResource(R.string.analyzer_apk_files_title, apks.size),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
            )
        }
        items(apks, key = { "apk_${it.path}" }) { apk ->
            Surface(
                shape = MaterialTheme.shapes.small,
                color = surfaces.panelElevated,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(modifier = Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Android, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(apk.name, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(ByteSizeFormatter.format(apk.sizeBytes), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    IconButton(onClick = { onDeleteApk(apk) }) {
                        Icon(Icons.Rounded.DeleteOutline, contentDescription = stringResource(R.string.action_delete), tint = MaterialTheme.colorScheme.error)
                    }
                }
            }
        }
    }
}
