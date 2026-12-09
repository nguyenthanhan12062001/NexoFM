package com.nexo.filemanager.feature.browse

import android.content.res.Configuration
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.DriveFileMove
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.automirrored.rounded.ViewList
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DriveFileRenameOutline
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.SelectAll
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.ViewColumn
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.BottomAppBar
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.nexo.filemanager.core.format.ByteSizeFormatter
import com.nexo.filemanager.core.model.FileCategory
import com.nexo.filemanager.core.model.FileEntry
import com.nexo.filemanager.core.model.ShizukuStatusSnapshot
import com.nexo.filemanager.core.model.SortDirection
import com.nexo.filemanager.core.model.SortField
import com.nexo.filemanager.core.model.SortSpec
import com.nexo.filemanager.core.model.ViewMode
import com.nexo.filemanager.designsystem.R
import com.nexo.filemanager.designsystem.components.FeatureDiscoveryCoachmark
import com.nexo.filemanager.designsystem.components.FileRowUiModel
import com.nexo.filemanager.designsystem.components.NexoBreadcrumbBar
import com.nexo.filemanager.designsystem.components.NexoEmptyOrErrorState
import com.nexo.filemanager.designsystem.components.NexoFileRow
import com.nexo.filemanager.designsystem.components.NexoGridTile
import com.nexo.filemanager.designsystem.components.NexoSkeletonFileList
import com.nexo.filemanager.designsystem.theme.JetBrainsMono
import com.nexo.filemanager.designsystem.theme.NexoTheme
import java.io.File
import java.text.DateFormat
import java.util.Date

@Immutable
data class BrowseUiState(
    val currentPath: String = "/storage/emulated/0",
    val entries: List<FileEntry> = emptyList(),
    val selectedPaths: Set<String> = emptySet(),
    val viewMode: ViewMode = ViewMode.DETAILS,
    val sortSpec: SortSpec = SortSpec(),
    val showHidden: Boolean = false,
    val isLoading: Boolean = false,
    val isRefreshing: Boolean = false,
    val isCachedData: Boolean = false,
    val isPinned: Boolean = false,
    val errorMessage: String? = null,
    val previewEntry: FileEntry? = null,
    val previewTextContent: String? = null,
    val showDiscoveryCoachmark: Boolean = false,
    val recentDestinations: List<String> = emptyList(),
    val isRestrictedScopedFolder: Boolean = false,
    val shizukuStatus: ShizukuStatusSnapshot = ShizukuStatusSnapshot(),
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BrowseScreen(
    state: BrowseUiState,
    isExpandedScreen: Boolean,
    onNavigateToPath: (String) -> Unit,
    onNavigateUp: () -> Unit,
    onCopyPathToClipboard: (String) -> Unit,
    onRefresh: () -> Unit,
    onChangeViewMode: (ViewMode) -> Unit,
    onChangeSort: (SortSpec) -> Unit,
    onToggleHidden: () -> Unit,
    onTogglePin: () -> Unit,
    onCreateFolder: (String) -> Unit,
    onEntryClick: (FileEntry) -> Unit,
    onToggleSelect: (String) -> Unit,
    onSelectAll: () -> Unit,
    onInvertSelection: () -> Unit,
    onClearSelection: () -> Unit,
    onCopySelected: (String) -> Unit,
    onMoveSelected: (String) -> Unit,
    onDeleteSelected: () -> Unit,
    onShareSelected: () -> Unit,
    onRenameEntry: (FileEntry, String) -> Unit,
    onDismissPreview: () -> Unit,
    onDismissCoachmark: () -> Unit,
    onRequestShizuku: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val isSelectionMode = state.selectedPaths.isNotEmpty()
    var showSortMenu by remember { mutableStateOf(false) }
    var showNewFolderDialog by remember { mutableStateOf(false) }
    var showPathInputDialog by remember { mutableStateOf(false) }
    var renameTarget by remember { mutableStateOf<FileEntry?>(null) }
    var propertiesTarget by remember { mutableStateOf<FileEntry?>(null) }
    var pendingTransferMode by remember { mutableStateOf<String?>(null) } // "COPY" or "MOVE"

    BackHandler(enabled = isSelectionMode) {
        onClearSelection()
    }

    Scaffold(
        modifier = modifier,
        topBar = {
            if (isSelectionMode) {
                TopAppBar(
                    title = {
                        Text(stringResource(R.string.browse_selected_count, state.selectedPaths.size))
                    },
                    navigationIcon = {
                        IconButton(
                            onClick = onClearSelection,
                            modifier = Modifier.minimumInteractiveComponentSize(),
                        ) {
                            Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.action_close))
                        }
                    },
                    actions = {
                        IconButton(
                            onClick = onSelectAll,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("select_all_button"),
                        ) {
                            Icon(Icons.Rounded.SelectAll, contentDescription = stringResource(R.string.action_select_all))
                        }
                        TextButton(
                            onClick = onInvertSelection,
                            modifier = Modifier.minimumInteractiveComponentSize(),
                        ) {
                            Text(stringResource(R.string.action_invert_selection))
                        }
                    },
                )
            } else {
                TopAppBar(
                    title = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = File(state.currentPath).name.ifBlank { state.currentPath },
                                maxLines = 1,
                            )
                            if (state.isCachedData) {
                                Spacer(Modifier.width(8.dp))
                                Surface(
                                    shape = MaterialTheme.shapes.small,
                                    color = MaterialTheme.colorScheme.secondaryContainer,
                                ) {
                                    Text(
                                        text = stringResource(R.string.browse_cached_badge),
                                        style = MaterialTheme.typography.labelSmall,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                    )
                                }
                            }
                        }
                    },
                    actions = {
                        IconButton(
                            onClick = { showNewFolderDialog = true },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("new_folder_button"),
                        ) {
                            Icon(Icons.Rounded.CreateNewFolder, contentDescription = stringResource(R.string.action_new_folder))
                        }
                        IconButton(
                            onClick = onTogglePin,
                            modifier = Modifier.minimumInteractiveComponentSize(),
                        ) {
                            Icon(
                                Icons.Rounded.PushPin,
                                contentDescription = "Pin folder",
                                tint = if (state.isPinned) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        IconButton(
                            onClick = {
                                val next = when (state.viewMode) {
                                    ViewMode.DETAILS -> ViewMode.GRID
                                    ViewMode.GRID -> if (isExpandedScreen) ViewMode.COLUMNS else ViewMode.DETAILS
                                    ViewMode.COLUMNS -> ViewMode.DETAILS
                                }
                                onChangeViewMode(next)
                            },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("toggle_view_mode_button"),
                        ) {
                            val icon = when (state.viewMode) {
                                ViewMode.DETAILS -> Icons.AutoMirrored.Rounded.ViewList
                                ViewMode.GRID -> Icons.Rounded.GridView
                                ViewMode.COLUMNS -> Icons.Rounded.ViewColumn
                            }
                            Icon(icon, contentDescription = "Switch view mode")
                        }
                        IconButton(
                            onClick = onToggleHidden,
                            modifier = Modifier.minimumInteractiveComponentSize(),
                        ) {
                            Icon(
                                if (state.showHidden) Icons.Rounded.Visibility else Icons.Rounded.VisibilityOff,
                                contentDescription = "Toggle hidden files",
                            )
                        }
                        Box {
                            IconButton(
                                onClick = { showSortMenu = true },
                                modifier = Modifier.minimumInteractiveComponentSize(),
                            ) {
                                Icon(Icons.AutoMirrored.Rounded.Sort, contentDescription = "Sort")
                            }
                            DropdownMenu(expanded = showSortMenu, onDismissRequest = { showSortMenu = false }) {
                                SortField.entries.forEach { field ->
                                    DropdownMenuItem(
                                        text = { Text("${field.name} (${state.sortSpec.direction.name})") },
                                        onClick = {
                                            val dir = if (state.sortSpec.primary == field && state.sortSpec.direction == SortDirection.ASC) {
                                                SortDirection.DESC
                                            } else {
                                                SortDirection.ASC
                                            }
                                            onChangeSort(state.sortSpec.copy(primary = field, direction = dir))
                                            showSortMenu = false
                                        },
                                    )
                                }
                            }
                        }
                    },
                )
            }
        },
        bottomBar = {
            if (isSelectionMode) {
                BottomAppBar {
                    IconButton(
                        onClick = { pendingTransferMode = "COPY" },
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                            .testTag("action_copy"),
                    ) {
                        Icon(Icons.Rounded.ContentCopy, contentDescription = stringResource(R.string.action_copy))
                    }
                    IconButton(
                        onClick = { pendingTransferMode = "MOVE" },
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                            .testTag("action_move"),
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.DriveFileMove, contentDescription = stringResource(R.string.action_move))
                    }
                    IconButton(
                        onClick = onDeleteSelected,
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                            .testTag("action_delete"),
                    ) {
                        Icon(Icons.Rounded.Delete, contentDescription = stringResource(R.string.action_delete))
                    }
                    IconButton(
                        onClick = onShareSelected,
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                            .testTag("action_share"),
                    ) {
                        Icon(Icons.Rounded.Share, contentDescription = stringResource(R.string.action_share))
                    }
                    if (state.selectedPaths.size == 1) {
                        val single = state.entries.firstOrNull { it.path in state.selectedPaths }
                        if (single != null) {
                            IconButton(
                                onClick = { renameTarget = single },
                                modifier = Modifier.weight(1f).minimumInteractiveComponentSize(),
                            ) {
                                Icon(Icons.Rounded.DriveFileRenameOutline, contentDescription = stringResource(R.string.action_rename))
                            }
                            IconButton(
                                onClick = { propertiesTarget = single },
                                modifier = Modifier.weight(1f).minimumInteractiveComponentSize(),
                            ) {
                                Icon(Icons.Rounded.Info, contentDescription = stringResource(R.string.action_properties))
                            }
                        }
                    }
                }
            }
        },
    ) { innerPadding ->
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
            ) {
                NexoBreadcrumbBar(
                    currentPath = state.currentPath,
                    onSegmentClick = onNavigateToPath,
                    onSegmentLongClick = onCopyPathToClipboard,
                    onEditPathClick = { showPathInputDialog = true },
                )

                if (state.isRestrictedScopedFolder) {
                    Surface(
                        color = if (state.shizukuStatus.isActive) {
                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
                        } else {
                            MaterialTheme.colorScheme.secondaryContainer
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("browse_shizuku_banner"),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Security,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                            )
                            Spacer(Modifier.width(10.dp))
                            Text(
                                text = if (state.shizukuStatus.isActive) {
                                    stringResource(
                                        R.string.browse_shizuku_banner_active,
                                        state.shizukuStatus.privilegeLabel,
                                    )
                                } else {
                                    stringResource(R.string.browse_shizuku_banner_needed)
                                },
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.weight(1f),
                            )
                            if (!state.shizukuStatus.isActive) {
                                TextButton(
                                    onClick = onRequestShizuku,
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("browse_shizuku_action"),
                                ) {
                                    Text(stringResource(R.string.home_shizuku_setup))
                                }
                            }
                        }
                    }
                }

                if (state.showDiscoveryCoachmark) {
                    FeatureDiscoveryCoachmark(
                        visible = true,
                        title = stringResource(R.string.coach_browse_title),
                        description = stringResource(R.string.coach_browse_desc),
                        dismissLabel = stringResource(R.string.action_got_it),
                        onDismiss = onDismissCoachmark,
                    )
                }

                PullToRefreshBox(
                    isRefreshing = state.isRefreshing,
                    onRefresh = onRefresh,
                    modifier = Modifier.fillMaxSize(),
                ) {
                    when {
                        state.isLoading && state.entries.isEmpty() -> {
                            NexoSkeletonFileList(rowCount = 10)
                        }
                        state.errorMessage != null && state.entries.isEmpty() -> {
                            NexoEmptyOrErrorState(
                                title = "Unable to read folder",
                                subtitle = state.errorMessage,
                                actionLabel = stringResource(R.string.action_retry),
                                onAction = onRefresh,
                            )
                        }
                        state.entries.isEmpty() -> {
                            NexoEmptyOrErrorState(
                                title = stringResource(R.string.browse_empty_title),
                                subtitle = stringResource(R.string.browse_empty_desc),
                                actionLabel = stringResource(R.string.action_new_folder),
                                onAction = { showNewFolderDialog = true },
                            )
                        }
                        state.viewMode == ViewMode.GRID -> {
                            LazyVerticalGrid(
                                columns = GridCells.Adaptive(140.dp),
                                contentPadding = PaddingValues(12.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.fillMaxSize(),
                            ) {
                                items(
                                    items = state.entries,
                                    key = { it.path },
                                    contentType = { if (it.isDirectory) "dir_grid" else "file_grid" },
                                ) { entry ->
                                    NexoGridTile(
                                        model = FileRowUiModel(
                                            entry = entry,
                                            isSelected = entry.path in state.selectedPaths,
                                        ),
                                        onClick = {
                                            if (isSelectionMode) onToggleSelect(entry.path)
                                            else onEntryClick(entry)
                                        },
                                        onLongClick = { onToggleSelect(entry.path) },
                                    )
                                }
                            }
                        }
                        else -> {
                            LazyColumn(
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                                modifier = Modifier.fillMaxSize(),
                            ) {
                                items(
                                    items = state.entries,
                                    key = { it.path },
                                    contentType = { if (it.isDirectory) "dir_row" else "file_row" },
                                ) { entry ->
                                    NexoFileRow(
                                        model = FileRowUiModel(
                                            entry = entry,
                                            isSelected = entry.path in state.selectedPaths,
                                        ),
                                        onClick = {
                                            if (isSelectionMode) onToggleSelect(entry.path)
                                            else onEntryClick(entry)
                                        },
                                        onLongClick = { onToggleSelect(entry.path) },
                                        onMoreClick = { propertiesTarget = entry },
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Adaptive Tablet / Foldable Fixed Right Preview Pane
            if (isExpandedScreen && state.previewEntry != null) {
                Surface(
                    modifier = Modifier
                        .width(340.dp)
                        .fillMaxHeight(),
                    tonalElevation = 2.dp,
                ) {
                    PreviewPanelContent(
                        entry = state.previewEntry,
                        textContent = state.previewTextContent,
                        onClose = onDismissPreview,
                    )
                }
            }
        }
    }

    // Mobile Bottom Sheet Quick Preview
    if (!isExpandedScreen && state.previewEntry != null) {
        ModalBottomSheet(onDismissRequest = onDismissPreview) {
            PreviewPanelContent(
                entry = state.previewEntry,
                textContent = state.previewTextContent,
                onClose = onDismissPreview,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 24.dp),
            )
        }
    }

    if (showNewFolderDialog) {
        TextPromptDialog(
            title = stringResource(R.string.action_new_folder),
            initialValue = "",
            onDismiss = { showNewFolderDialog = false },
            onConfirm = { name ->
                if (name.isNotBlank()) onCreateFolder(name)
                showNewFolderDialog = false
            },
        )
    }

    if (showPathInputDialog) {
        TextPromptDialog(
            title = "Go to Path",
            initialValue = state.currentPath,
            onDismiss = { showPathInputDialog = false },
            onConfirm = { path ->
                if (path.isNotBlank()) onNavigateToPath(path.trim())
                showPathInputDialog = false
            },
        )
    }

    renameTarget?.let { target ->
        TextPromptDialog(
            title = stringResource(R.string.action_rename),
            initialValue = target.name,
            onDismiss = { renameTarget = null },
            onConfirm = { newName ->
                if (newName.isNotBlank() && newName != target.name) {
                    onRenameEntry(target, newName)
                }
                renameTarget = null
            },
        )
    }

    propertiesTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { propertiesTarget = null },
            title = { Text(target.name) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Path: ${target.path}", style = MaterialTheme.typography.labelMedium)
                    Text(
                        "Size: ${ByteSizeFormatter.format(target.sizeBytes)}",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Text("MIME: ${target.mimeType}", style = MaterialTheme.typography.bodyMedium)
                    Text(
                        "Modified: ${DateFormat.getDateTimeInstance().format(Date(target.modifiedAtMillis))}",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { propertiesTarget = null }) {
                    Text(stringResource(R.string.action_close))
                }
            },
        )
    }

    pendingTransferMode?.let { mode ->
        DestinationPickerDialog(
            title = if (mode == "COPY") stringResource(R.string.action_copy) else stringResource(R.string.action_move),
            currentPath = state.currentPath,
            recentDestinations = state.recentDestinations,
            onDismiss = { pendingTransferMode = null },
            onSelectDestination = { dest ->
                if (mode == "COPY") onCopySelected(dest) else onMoveSelected(dest)
                pendingTransferMode = null
            },
        )
    }
}

@Composable
private fun PreviewPanelContent(
    entry: FileEntry,
    textContent: String?,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.padding(16.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = entry.name,
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = onClose, modifier = Modifier.minimumInteractiveComponentSize()) {
                Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.action_close))
            }
        }
        Spacer(Modifier.height(8.dp))
        when {
            entry.isCloudOnly -> {
                Text(
                    text = "Cloud-only file: automatic download skipped to protect data and latency.",
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            entry.category == FileCategory.IMAGES -> {
                AsyncImage(
                    model = if (entry.isSafUri) entry.path else File(entry.path),
                    contentDescription = entry.name,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(260.dp),
                )
            }
            textContent != null -> {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(300.dp),
                ) {
                    Text(
                        text = textContent.ifEmpty { "(Empty file)" },
                        style = MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMono),
                        modifier = Modifier
                            .padding(12.dp)
                            .verticalScroll(rememberScrollState()),
                    )
                }
            }
            else -> {
                Text(
                    text = "Size: ${ByteSizeFormatter.format(entry.sizeBytes)}\nType: ${entry.mimeType}",
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
    }
}

@Composable
private fun TextPromptDialog(
    title: String,
    initialValue: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var value by remember(initialValue) { mutableStateOf(initialValue) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = value,
                onValueChange = { value = it },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = {
            Button(onClick = { onConfirm(value) }) {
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

@Composable
private fun DestinationPickerDialog(
    title: String,
    currentPath: String,
    recentDestinations: List<String>,
    onDismiss: () -> Unit,
    onSelectDestination: (String) -> Unit,
) {
    var customDest by remember(currentPath) { mutableStateOf(currentPath) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = customDest,
                    onValueChange = { customDest = it },
                    label = { Text("Destination folder") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                recentDestinations.take(4).forEach { dest ->
                    AssistChip(
                        onClick = { customDest = dest },
                        label = { Text(dest, maxLines = 1) },
                    )
                }
            }
        },
        confirmButton = {
            Button(onClick = { onSelectDestination(customDest.trim()) }) {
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

@Preview(name = "Browse Light", showBackground = true)
@Preview(name = "Browse Dark", uiMode = Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Composable
private fun BrowseScreenPreview() {
    NexoTheme(dynamicColor = false) {
        BrowseScreen(
            state = BrowseUiState(
                currentPath = "/storage/emulated/0/Documents",
                entries = listOf(
                    FileEntry(
                        volumeId = "internal",
                        parentPath = "/storage/emulated/0/Documents",
                        name = "Invoices",
                        path = "/storage/emulated/0/Documents/Invoices",
                        extension = "",
                        sizeBytes = 0L,
                        modifiedAtMillis = 1765238400000L,
                        isDirectory = true,
                        isHidden = false,
                        category = FileCategory.FOLDERS,
                        mimeType = "vnd.android.document/directory",
                    )
                ),
                isCachedData = true,
                showDiscoveryCoachmark = true,
            ),
            isExpandedScreen = false,
            onNavigateToPath = {},
            onNavigateUp = {},
            onCopyPathToClipboard = {},
            onRefresh = {},
            onChangeViewMode = {},
            onChangeSort = {},
            onToggleHidden = {},
            onTogglePin = {},
            onCreateFolder = {},
            onEntryClick = {},
            onToggleSelect = {},
            onSelectAll = {},
            onInvertSelection = {},
            onClearSelection = {},
            onCopySelected = {},
            onMoveSelected = {},
            onDeleteSelected = {},
            onShareSelected = {},
            onRenameEntry = { _, _ -> },
            onDismissPreview = {},
            onDismissCoachmark = {},
        )
    }
}
