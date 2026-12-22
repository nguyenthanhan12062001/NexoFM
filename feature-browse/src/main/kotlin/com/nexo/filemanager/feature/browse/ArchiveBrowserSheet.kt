package com.nexo.filemanager.feature.browse

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.DriveFileMove
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.CheckBox
import androidx.compose.material.icons.rounded.CheckBoxOutlineBlank
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Tab
import androidx.compose.material.icons.rounded.Unarchive
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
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
import com.nexo.filemanager.core.archive.ArchiveDisplayNode
import com.nexo.filemanager.core.model.ArchiveEntry
import com.nexo.filemanager.designsystem.R
import com.nexo.filemanager.designsystem.theme.LocalNexoSurfaces
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ArchiveBrowserSheet(
    state: ArchiveViewerUiState,
    archiveName: String,
    currentBrowsePath: String,
    recentDestinations: StableStringList,
    clipboardCount: Int,
    onDismiss: () -> Unit,
    onOpenEntry: (ArchiveEntry) -> Unit,
    onExtractAll: () -> Unit,
    onExtractSelected: (selectedPaths: List<String>, stripPrefix: String, destDir: String, removeAfterExtract: Boolean) -> Unit,
    onDeleteZipEntries: (selectedPaths: List<String>) -> Unit,
    onCopyOrMoveInsideZip: (selectedPaths: List<String>, sourceSubPath: String, targetFolderInZip: String, isMove: Boolean) -> Unit,
    onPasteClipboardIntoZip: (targetFolderInZip: String) -> Unit,
    onOpenAsTab: (() -> Unit)? = null,
) {
    val archivePath = state.archivePath
    val listing = state.listing
    val isLoading = state.isLoading
    val isZip = remember(archivePath) { archivePath.lowercase(Locale.ROOT).endsWith(".zip") }
    var currentSubPath by remember(archivePath) { mutableStateOf("") }
    var selectedPaths by remember(archivePath) { mutableStateOf<Set<String>>(emptySet()) }
    var filterQuery by remember(archivePath) { mutableStateOf("") }
    var sortMode by remember(archivePath) { mutableStateOf(0) } // 0=Name, 1=Size
    var pendingExtractOutMove by remember { mutableStateOf<Boolean?>(null) } // false = copy out, true = move out
    var pendingInsideMove by remember { mutableStateOf<Boolean?>(null) } // false = copy inside, true = move inside
    var showDeleteConfirm by remember { mutableStateOf(false) }

    BackHandler(enabled = selectedPaths.isNotEmpty() || currentSubPath.isNotEmpty()) {
        if (selectedPaths.isNotEmpty()) {
            selectedPaths = emptySet()
        } else if (currentSubPath.isNotEmpty()) {
            currentSubPath = currentSubPath.trimEnd('/').substringBeforeLast('/', "")
        }
    }

    val visibleNodes = remember(listing, currentSubPath, filterQuery, sortMode) {
        val base = listing.childrenOf(currentSubPath)
        val filtered = if (filterQuery.isBlank()) {
            base
        } else {
            val q = filterQuery.trim().lowercase(Locale.ROOT)
            base.filter { it.name.lowercase(Locale.ROOT).contains(q) }
        }
        when (sortMode) {
            1 -> filtered.sortedWith(
                compareByDescending<ArchiveDisplayNode> { it.isDirectory }
                    .thenByDescending { it.sourceEntry?.sizeBytes ?: 0L }
                    .thenBy { it.name.lowercase(Locale.ROOT) }
            )
            else -> filtered.sortedWith(
                compareByDescending<ArchiveDisplayNode> { it.isDirectory }
                    .thenBy { it.name.lowercase(Locale.ROOT) }
            )
        }
    }

    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val surfaces = LocalNexoSurfaces.current

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 16.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = archiveName,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = if (currentSubPath.isEmpty()) {
                            "/${stringResource(R.string.archive_items_count, visibleNodes.size).let { " · $it" }.removePrefix(" · ")}"
                        } else {
                            "/$currentSubPath · ${stringResource(R.string.archive_items_count, visibleNodes.size)}"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (selectedPaths.isNotEmpty()) {
                    TextButton(
                        onClick = { selectedPaths = emptySet() },
                        modifier = Modifier.testTag("zip_clear_selection_button"),
                    ) {
                        Icon(Icons.Rounded.Close, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(stringResource(R.string.zip_selected_count, selectedPaths.size))
                    }
                } else {
                    Button(
                        onClick = {
                            onDismiss()
                            onExtractAll()
                        },
                        modifier = Modifier.testTag("zip_extract_all_button"),
                    ) {
                        Icon(Icons.Rounded.Unarchive, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.archive_extract_all))
                    }
                }
            }

            if (onOpenAsTab != null || isZip) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (onOpenAsTab != null) {
                        AssistChip(
                            onClick = {
                                onDismiss()
                                onOpenAsTab()
                            },
                            label = { Text(stringResource(R.string.browse_open_archive_as_tab)) },
                            leadingIcon = { Icon(Icons.Rounded.Tab, contentDescription = null, modifier = Modifier.size(16.dp)) },
                            modifier = Modifier.testTag("zip_open_as_tab_button"),
                        )
                    }
                    AssistChip(
                        onClick = { sortMode = if (sortMode == 0) 1 else 0 },
                        label = {
                            Text(
                                "${stringResource(R.string.archive_sort_label)}: " +
                                    stringResource(if (sortMode == 0) R.string.sort_name else R.string.sort_size)
                            )
                        },
                    )
                    if (isZip && clipboardCount > 0 && selectedPaths.isEmpty()) {
                        AssistChip(
                            onClick = { onPasteClipboardIntoZip(currentSubPath) },
                            label = { Text(stringResource(R.string.zip_action_paste_clipboard, clipboardCount)) },
                            leadingIcon = { Icon(Icons.Rounded.ContentPaste, contentDescription = null, modifier = Modifier.size(18.dp)) },
                            modifier = Modifier.testTag("zip_paste_clipboard_button"),
                        )
                    }
                }
            }

            OutlinedTextField(
                value = filterQuery,
                onValueChange = { filterQuery = it },
                placeholder = { Text(stringResource(R.string.archive_filter_hint)) },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, modifier = Modifier.size(18.dp)) },
                trailingIcon = {
                    if (filterQuery.isNotEmpty()) {
                        androidx.compose.material3.IconButton(
                            onClick = { filterQuery = "" },
                            modifier = Modifier.minimumInteractiveComponentSize(),
                        ) {
                            Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.browse_quick_filter_clear), modifier = Modifier.size(16.dp))
                        }
                    }
                },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp)
                    .testTag("archive_filter_input"),
            )

            HorizontalDivider()

            if (listing.totalEntryCount == 0 && isLoading) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(220.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(stringResource(R.string.archive_reading))
                }
            } else if (visibleNodes.isEmpty() && currentSubPath.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(220.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(stringResource(R.string.archive_empty))
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 400.dp)
                        .weight(1f, fill = false),
                ) {
                    if (currentSubPath.isNotEmpty()) {
                        item(key = "__zip_parent__", contentType = "archive_parent") {
                            ListItem(
                                headlineContent = { Text(stringResource(R.string.zip_up_folder), fontWeight = FontWeight.Medium) },
                                leadingContent = {
                                    Icon(
                                        Icons.Rounded.ArrowUpward,
                                        contentDescription = stringResource(R.string.cd_parent_folder),
                                        tint = MaterialTheme.colorScheme.primary,
                                    )
                                },
                                modifier = Modifier
                                    .clickable {
                                        selectedPaths = emptySet()
                                        currentSubPath = currentSubPath.trimEnd('/').substringBeforeLast('/', "")
                                    }
                                    .testTag("zip_parent_row"),
                            )
                        }
                    }
                    items(
                        items = visibleNodes,
                        key = { it.entryPath },
                        contentType = { if (it.isDirectory) "archive_folder" else "archive_file" },
                    ) { node ->
                        val isSelected = node.entryPath in selectedPaths
                        ArchiveNodeRow(
                            node = node,
                            isZip = isZip,
                            isSelected = isSelected,
                            onToggleSelect = { checked ->
                                selectedPaths = if (checked) {
                                    selectedPaths + node.entryPath
                                } else {
                                    selectedPaths - node.entryPath
                                }
                            },
                            onClick = {
                                if (isZip && selectedPaths.isNotEmpty()) {
                                    selectedPaths = if (isSelected) selectedPaths - node.entryPath else selectedPaths + node.entryPath
                                } else if (node.isDirectory) {
                                    currentSubPath = node.entryPath.trimEnd('/')
                                } else {
                                    node.sourceEntry?.let { onOpenEntry(it) }
                                }
                            },
                            onLongClick = {
                                if (isZip) {
                                    selectedPaths = if (isSelected) selectedPaths - node.entryPath else selectedPaths + node.entryPath
                                }
                            },
                        )
                    }
                }
            }

            if (isZip && selectedPaths.isNotEmpty()) {
                HorizontalDivider()
                Surface(
                    color = surfaces.panelElevated,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        FilledTonalButton(
                            onClick = { pendingExtractOutMove = false },
                            modifier = Modifier.testTag("zip_copy_out_button"),
                        ) {
                            Icon(Icons.Rounded.Unarchive, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(stringResource(R.string.zip_action_copy_out))
                        }
                        FilledTonalButton(
                            onClick = { pendingExtractOutMove = true },
                            modifier = Modifier.testTag("zip_move_out_button"),
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.DriveFileMove, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(stringResource(R.string.zip_action_move_out))
                        }
                        FilledTonalButton(
                            onClick = { pendingInsideMove = false },
                            modifier = Modifier.testTag("zip_copy_inside_button"),
                        ) {
                            Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(stringResource(R.string.zip_action_copy_inside))
                        }
                        FilledTonalButton(
                            onClick = { pendingInsideMove = true },
                            modifier = Modifier.testTag("zip_move_inside_button"),
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.DriveFileMove, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(stringResource(R.string.zip_action_move_inside))
                        }
                        Button(
                            onClick = { showDeleteConfirm = true },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.error,
                                contentColor = MaterialTheme.colorScheme.onError,
                            ),
                            modifier = Modifier.testTag("zip_delete_entries_button"),
                        ) {
                            Icon(Icons.Rounded.Delete, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(stringResource(R.string.zip_action_delete_entries))
                        }
                    }
                }
            }
        }
    }

    pendingExtractOutMove?.let { moveOut ->
        DestinationPickerDialog(
            title = stringResource(if (moveOut) R.string.zip_action_move_out else R.string.zip_action_copy_out),
            currentPath = currentBrowsePath,
            recentDestinations = recentDestinations.items,
            onDismiss = { pendingExtractOutMove = null },
            onBrowseAndPaste = {
                val chosen = selectedPaths.toList()
                pendingExtractOutMove = null
                selectedPaths = emptySet()
                onExtractSelected(chosen, currentSubPath, currentBrowsePath, moveOut)
            },
            onSelectDestination = { dest ->
                val chosen = selectedPaths.toList()
                pendingExtractOutMove = null
                selectedPaths = emptySet()
                onExtractSelected(chosen, currentSubPath, dest, moveOut)
            },
        )
    }

    pendingInsideMove?.let { isMove ->
        ZipFolderPickerDialog(
            title = stringResource(if (isMove) R.string.zip_action_move_inside else R.string.zip_action_copy_inside),
            folders = listing.allFolders,
            currentFolder = currentSubPath,
            onDismiss = { pendingInsideMove = null },
            onConfirm = { targetFolder ->
                val chosen = selectedPaths.toList()
                pendingInsideMove = null
                selectedPaths = emptySet()
                onCopyOrMoveInsideZip(chosen, currentSubPath, targetFolder, isMove)
            },
        )
    }

    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text(stringResource(R.string.zip_action_delete_entries)) },
            text = { Text(stringResource(R.string.zip_delete_confirm_msg, selectedPaths.size)) },
            confirmButton = {
                Button(
                    onClick = {
                        val chosen = selectedPaths.toList()
                        showDeleteConfirm = false
                        selectedPaths = emptySet()
                        onDeleteZipEntries(chosen)
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError,
                    ),
                ) {
                    Text(stringResource(R.string.action_delete))
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ArchiveNodeRow(
    node: ArchiveDisplayNode,
    isZip: Boolean,
    isSelected: Boolean,
    onToggleSelect: (Boolean) -> Unit,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    ListItem(
        headlineContent = {
            Text(
                text = node.name,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                fontWeight = if (node.isDirectory) FontWeight.SemiBold else FontWeight.Normal,
            )
        },
        supportingContent = {
            Text(
                text = if (node.isDirectory) stringResource(R.string.folder_label) else node.sizeLabel,
                style = MaterialTheme.typography.labelSmall,
            )
        },
        leadingContent = {
            Icon(
                imageVector = if (node.isDirectory) Icons.Rounded.FolderOpen else Icons.Rounded.Description,
                contentDescription = null,
                tint = if (node.isDirectory) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        },
        trailingContent = if (isZip) {
            {
                Checkbox(
                    checked = isSelected,
                    onCheckedChange = onToggleSelect,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("zip_checkbox_${node.name}"),
                )
            }
        } else null,
        modifier = Modifier
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick,
            )
            .testTag("zip_row_${node.name}"),
    )
}

@Composable
private fun ZipFolderPickerDialog(
    title: String,
    folders: List<String>,
    currentFolder: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var selectedFolder by remember { mutableStateOf(currentFolder) }
    var customFolder by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = stringResource(R.string.zip_pick_folder_title),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                LazyColumn(modifier = Modifier.heightIn(max = 220.dp)) {
                    item(key = "__zip_root_target__", contentType = "zip_folder_root") {
                        val isPicked = selectedFolder.isEmpty() && customFolder.isBlank()
                        ListItem(
                            headlineContent = { Text(stringResource(R.string.zip_root_label), fontWeight = if (isPicked) FontWeight.Bold else FontWeight.Normal) },
                            leadingContent = {
                                Icon(
                                    if (isPicked) Icons.Rounded.CheckBox else Icons.Rounded.CheckBoxOutlineBlank,
                                    contentDescription = null,
                                    tint = if (isPicked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            },
                            modifier = Modifier.clickable {
                                selectedFolder = ""
                                customFolder = ""
                            },
                        )
                    }
                    items(folders, key = { it }, contentType = { "zip_folder_target" }) { folderPath ->
                        val isPicked = selectedFolder == folderPath && customFolder.isBlank()
                        ListItem(
                            headlineContent = { Text("/$folderPath", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            leadingContent = {
                                Icon(
                                    if (isPicked) Icons.Rounded.CheckBox else Icons.Rounded.Folder,
                                    contentDescription = null,
                                    tint = if (isPicked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            },
                            modifier = Modifier.clickable {
                                selectedFolder = folderPath
                                customFolder = ""
                            },
                        )
                    }
                }
                OutlinedTextField(
                    value = customFolder,
                    onValueChange = { customFolder = it },
                    label = { Text(stringResource(R.string.zip_new_subfolder_hint)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val dest = if (customFolder.isNotBlank()) customFolder.trim().trim('/') else selectedFolder
                    onConfirm(dest)
                },
            ) {
                Text(stringResource(R.string.action_confirm))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        },
    )
}
