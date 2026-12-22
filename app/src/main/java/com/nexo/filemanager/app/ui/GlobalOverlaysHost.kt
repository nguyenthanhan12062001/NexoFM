package com.nexo.filemanager.app.ui

import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nexo.filemanager.app.NexoMainViewModel
import com.nexo.filemanager.app.security.NxVaultPassphraseDialog
import com.nexo.filemanager.core.cleanup.CleanupCandidate
import com.nexo.filemanager.core.cleanup.CleanupRuleCategory
import com.nexo.filemanager.core.cleanup.CleanupUiState
import com.nexo.filemanager.core.format.ByteSizeFormatter
import com.nexo.filemanager.core.model.ArchiveEntry
import com.nexo.filemanager.core.model.FileCategory
import com.nexo.filemanager.core.model.FileEntry
import com.nexo.filemanager.core.plugin.BuiltInPluginIds
import com.nexo.filemanager.core.plugin.PluginRecord
import com.nexo.filemanager.designsystem.R as DesignR
import com.nexo.filemanager.feature.browse.ArchiveBrowserSheet
import com.nexo.filemanager.feature.browse.ArchivePasswordPromptDialog
import com.nexo.filemanager.feature.browse.DeepPropertiesDialog
import com.nexo.filemanager.feature.browse.DestinationPickerDialog
import com.nexo.filemanager.feature.browse.EntryContextMenuSheet
import com.nexo.filemanager.feature.browse.ExtractActionDialog
import com.nexo.filemanager.feature.browse.RichFileViewerDialog
import com.nexo.filemanager.feature.browse.StableStringList
import com.nexo.filemanager.feature.browse.TextPromptDialog
import kotlinx.coroutines.flow.StateFlow

@Composable
fun PluginDisabledModalSyncHost(
    pluginRecordsFlow: StateFlow<List<PluginRecord>>,
    onDisableStorageAnalyzer: () -> Unit,
    onDisableWifiTransfer: () -> Unit,
    onDisableLanClients: () -> Unit,
    onDisableAppManager: () -> Unit,
    onDisableSafeVault: () -> Unit,
    onDisableWebServer: () -> Unit,
) {
    val pluginRecords by pluginRecordsFlow.collectAsStateWithLifecycle()
    LaunchedEffect(pluginRecords) {
        val disabled = pluginRecords.filterNot { it.enabled }.map { it.metadata.id }.toSet()
        if (BuiltInPluginIds.STORAGE_ANALYZER in disabled) onDisableStorageAnalyzer()
        if (BuiltInPluginIds.WIFI_TRANSFER in disabled) onDisableWifiTransfer()
        if (BuiltInPluginIds.LAN_CLIENT in disabled) onDisableLanClients()
        if (BuiltInPluginIds.APP_MANAGER in disabled) onDisableAppManager()
        if (BuiltInPluginIds.SAFE_VAULT in disabled) onDisableSafeVault()
        if (BuiltInPluginIds.WEB_SERVER in disabled) onDisableWebServer()
    }
}

@Composable
fun GlobalBrowseAndSearchOverlaysHost(
    viewModel: NexoMainViewModel,
    searchContextEntry: FileEntry?,
    onClearSearchContextEntry: () -> Unit,
    onNavigateToBrowse: () -> Unit,
) {
    val overlayState by viewModel.browseOverlayState.collectAsStateWithLifecycle()
    val nxVaultPrompt by viewModel.nxVaultPromptState.collectAsStateWithLifecycle()
    val showCleanupDialog by viewModel.showCleanupDialog.collectAsStateWithLifecycle()
    val cleanupState by viewModel.cleanupState.collectAsStateWithLifecycle()

    var searchRenameTarget by remember { mutableStateOf<FileEntry?>(null) }
    var searchPendingTransfer by remember { mutableStateOf<Pair<FileEntry, Boolean>?>(null) }
    var globalExtractDestArchivePath by remember { mutableStateOf<String?>(null) }

    overlayState.previewEntry?.let { previewTarget ->
        val browseListState by viewModel.browseListState.collectAsStateWithLifecycle()
        val searchState by viewModel.searchState.collectAsStateWithLifecycle()
        val siblingImages = remember(browseListState.entries, searchState.results, previewTarget.path) {
            val browseImages = browseListState.entries.filter { it.category == FileCategory.IMAGES }
            if (browseImages.any { it.path == previewTarget.path }) {
                browseImages
            } else {
                val searchImages = searchState.results.filter { it.category == FileCategory.IMAGES }
                if (searchImages.any { it.path == previewTarget.path }) searchImages else listOf(previewTarget)
            }
        }
        val isMarkdown = previewTarget.extension.lowercase() in setOf("md", "markdown")
        RichFileViewerDialog(
            entry = previewTarget,
            siblingImages = siblingImages,
            initialText = overlayState.previewTextContent,
            hexContent = overlayState.previewHexContent,
            keyStoreResult = overlayState.previewKeyStoreResult,
            selectedCharset = overlayState.previewCharset,
            isMarkdownMode = isMarkdown,
            isEditMode = overlayState.previewOpenInEditMode,
            onChangeCharset = { e, c -> viewModel.changePreviewCharset(e, c) },
            onSaveText = { e, txt, c -> viewModel.saveEditedTextFile(e, txt, c) },
            onInspectKeyStore = { e, pwd -> viewModel.inspectKeyStoreFile(e, pwd) },
            onLoadHex = { viewModel.loadHexPreview(it) },
            onCopyText = { viewModel.copyPathToClipboard(it) },
            onOpenWithSystem = { viewModel.openWithSystem(it) },
            onShare = { viewModel.shareEntry(it) },
            onClose = { viewModel.dismissPreview() },
            onMinimizeToMiniPlayer = { target, posMs, durMs, isPlaying ->
                viewModel.minimizeAudioPlayer(target, posMs, durMs, isPlaying)
            },
        )
    }

    overlayState.pendingPasswordArchivePath?.let { archPath ->
        ArchivePasswordPromptDialog(
            archiveName = archPath.substringAfterLast('/'),
            onDismiss = { viewModel.dismissArchivePasswordPrompt() },
            onSubmit = { viewModel.submitArchivePassword(it) },
        )
    }

    overlayState.pendingArchiveActionEntry?.let { target ->
        val isApkPkg = target.extension.lowercase() in setOf("apk", "apks", "xapk")
        val defaultHereDir = target.parentPath.ifBlank { viewModel.currentBrowsePath() }
        ExtractActionDialog(
            archiveEntry = target,
            isApkPackage = isApkPkg,
            onInstallApk = if (isApkPkg) {
                {
                    viewModel.dismissArchiveActionPrompt()
                    viewModel.openWithSystem(target)
                }
            } else null,
            onDismiss = { viewModel.dismissArchiveActionPrompt() },
            onExtractHere = {
                viewModel.dismissArchiveActionPrompt()
                viewModel.extractArchive(target.path, defaultHereDir)
            },
            onExtractTo = {
                viewModel.dismissArchiveActionPrompt()
                globalExtractDestArchivePath = target.path
            },
            onBrowseContents = {
                viewModel.dismissArchiveActionPrompt()
                viewModel.browseArchiveContents(target)
            },
        )
    }

    globalExtractDestArchivePath?.let { archPath ->
        val currentBrowsePath = viewModel.currentBrowsePath()
        DestinationPickerDialog(
            title = stringResource(DesignR.string.dialog_pick_extract_dir),
            currentPath = currentBrowsePath,
            recentDestinations = overlayState.recentDestinations,
            onDismiss = { globalExtractDestArchivePath = null },
            onBrowseAndPaste = {
                viewModel.extractArchive(archPath, currentBrowsePath)
                globalExtractDestArchivePath = null
            },
            onSelectDestination = { dest ->
                viewModel.extractArchive(archPath, dest)
                globalExtractDestArchivePath = null
            },
        )
    }

    val archiveViewerState by viewModel.archiveViewerState.collectAsStateWithLifecycle()
    val clipboardCount by viewModel.clipboardCount.collectAsStateWithLifecycle()

    archiveViewerState?.let { archState ->
        val archivePath = archState.archivePath
        val archiveName = remember(archivePath) { archivePath.substringAfterLast('/') }
        val recentWrapped = remember(overlayState.recentDestinations) { StableStringList(overlayState.recentDestinations) }
        val onDismissArchive = remember(viewModel) { { viewModel.dismissArchiveViewer() } }
        val onOpenArchiveEntry = remember(viewModel, archivePath) { { entry: ArchiveEntry -> viewModel.openArchiveEntry(archivePath, entry) } }
        val onExtractAllArchive = remember(viewModel, archivePath) { { viewModel.extractAllFromArchive(archivePath) } }
        val onExtractSelectedArchive = remember(viewModel, archivePath) {
            { selectedPaths: List<String>, stripPrefix: String, destDir: String, removeAfter: Boolean ->
                viewModel.extractSelectedFromArchive(archivePath, selectedPaths, stripPrefix, destDir, removeAfter)
            }
        }
        val onDeleteZipEntries = remember(viewModel, archivePath) {
            { selectedPaths: List<String> -> viewModel.deleteZipEntries(archivePath, selectedPaths) }
        }
        val onCopyOrMoveInsideZip = remember(viewModel, archivePath) {
            { selectedPaths: List<String>, sourceSubPath: String, targetFolderInZip: String, isMove: Boolean ->
                viewModel.copyOrMoveInsideZip(archivePath, selectedPaths, sourceSubPath, targetFolderInZip, isMove)
            }
        }
        val onPasteClipboardIntoZip = remember(viewModel, archivePath) {
            { targetFolderInZip: String -> viewModel.pasteClipboardIntoZip(archivePath, targetFolderInZip) }
        }
        val onOpenAsTab = remember(viewModel, archivePath) {
            {
                val f = java.io.File(archivePath)
                val ext = com.nexo.filemanager.core.format.FileClassifier.extractExtension(f.name, false)
                val (cat, mime) = com.nexo.filemanager.core.format.FileClassifier.classifyAndMimeNormalized(ext, false)
                viewModel.openArchiveAsTab(
                    FileEntry(
                        volumeId = "internal",
                        parentPath = f.parent ?: "/",
                        name = f.name,
                        path = archivePath,
                        extension = ext,
                        sizeBytes = f.length(),
                        modifiedAtMillis = f.lastModified(),
                        isDirectory = false,
                        isHidden = f.name.startsWith("."),
                        category = cat,
                        mimeType = mime,
                    )
                )
                viewModel.dismissArchiveViewer()
                onNavigateToBrowse()
            }
        }
        ArchiveBrowserSheet(
            state = archState,
            archiveName = archiveName,
            currentBrowsePath = viewModel.currentBrowsePath(),
            recentDestinations = recentWrapped,
            clipboardCount = clipboardCount,
            onDismiss = onDismissArchive,
            onOpenEntry = onOpenArchiveEntry,
            onExtractAll = onExtractAllArchive,
            onExtractSelected = onExtractSelectedArchive,
            onDeleteZipEntries = onDeleteZipEntries,
            onCopyOrMoveInsideZip = onCopyOrMoveInsideZip,
            onPasteClipboardIntoZip = onPasteClipboardIntoZip,
            onOpenAsTab = onOpenAsTab,
        )
    }

    overlayState.deepPropertiesTarget?.let { target ->
        val displayPrefs by viewModel.browseDisplayPrefs.collectAsStateWithLifecycle()
        DeepPropertiesDialog(
            target = target,
            deepProps = overlayState.deepProperties,
            isInVault = target.path in displayPrefs.vaultPaths,
            showVaultAction = displayPrefs.isSafeVaultEnabled,
            onComputeChecksums = { viewModel.computeEntryChecksums(it) },
            onApplyChmod = { e, m -> viewModel.applyEntryChmod(e, m) },
            onCopyText = { viewModel.copyPathToClipboard(it) },
            onPinHomeShortcut = { viewModel.pinFolderShortcut(it) },
            onToggleVault = { viewModel.toggleVaultEntry(it) },
            onDismiss = { viewModel.dismissDeepProperties() },
        )
    }

    searchContextEntry?.let { target ->
        val displayPrefs by viewModel.browseDisplayPrefs.collectAsStateWithLifecycle()
        val extLower = target.extension.lowercase()
        val isArch = !target.isDirectory && (
            target.category == FileCategory.ARCHIVES ||
                extLower in setOf("zip", "7z", "tar", "gz", "tgz", "bz2", "tbz2", "xz", "txz", "rar", "apk", "apks", "xapk")
            )
        val isNxVault = !target.isDirectory && extLower == "nxvault"
        EntryContextMenuSheet(
            entry = target,
            onDismiss = onClearSearchContextEntry,
            onOpen = {
                if (target.isDirectory) {
                    viewModel.loadDirectory(target.path)
                    onNavigateToBrowse()
                } else {
                    viewModel.openWithSystem(target)
                }
            },
            onGoToFolder = {
                viewModel.loadDirectory(target.parentPath)
                onNavigateToBrowse()
            },
            onCopy = { searchPendingTransfer = target to false },
            onMove = { searchPendingTransfer = target to true },
            onCompress = {
                val destDir = target.parentPath.ifBlank { viewModel.currentBrowsePath() }
                viewModel.compressSelected(
                    name = "${target.name}.zip",
                    format = "ZIP",
                    destDir = destDir,
                    password = null,
                    explicitSources = listOf(target.path),
                )
            },
            onExtract = if (isArch) {
                {
                    onClearSearchContextEntry()
                    viewModel.promptArchiveOrApkAction(target)
                }
            } else null,
            onBrowseAsZip = if (isArch) {
                {
                    onClearSearchContextEntry()
                    viewModel.browseArchiveContents(target)
                }
            } else null,
            onOpenArchiveAsTab = if (isArch) {
                {
                    onClearSearchContextEntry()
                    viewModel.openArchiveAsTab(target)
                    onNavigateToBrowse()
                }
            } else null,
            onEncryptToNxVault = if (displayPrefs.isNxVaultEnabled && !target.isSafUri && !isNxVault) {
                { viewModel.promptEncryptToNxVault(target) }
            } else null,
            onDecryptNxVault = if (displayPrefs.isNxVaultEnabled && !target.isSafUri && isNxVault) {
                { viewModel.promptDecryptNxVault(target) }
            } else null,
            onRename = { searchRenameTarget = target },
            onShare = { viewModel.shareEntry(target) },
            onCopyPath = { viewModel.copyPathToClipboard(target.path) },
            onPinFolder = { viewModel.togglePinFolder(target.path) },
            isInVault = target.path in displayPrefs.vaultPaths,
            showVaultAction = displayPrefs.isSafeVaultEnabled,
            onPinHomeShortcut = { viewModel.pinFolderShortcut(target) },
            onToggleVault = { viewModel.toggleVaultEntry(target) },
            onAddToShelf = { viewModel.addEntryToShelf(target) },
            onProperties = { viewModel.loadDeepProperties(target) },
            onDelete = { viewModel.deleteEntryToTrash(target) },
        )
    }

    searchRenameTarget?.let { target ->
        TextPromptDialog(
            title = stringResource(DesignR.string.action_rename),
            initialValue = target.name,
            onDismiss = { searchRenameTarget = null },
            onConfirm = { newName ->
                if (newName.isNotBlank() && newName != target.name) {
                    viewModel.renameEntry(target, newName)
                }
                searchRenameTarget = null
            },
        )
    }

    searchPendingTransfer?.let { (target, isMove) ->
        DestinationPickerDialog(
            title = if (isMove) stringResource(DesignR.string.action_move) else stringResource(DesignR.string.action_copy),
            currentPath = target.parentPath.ifBlank { viewModel.currentBrowsePath() },
            recentDestinations = overlayState.recentDestinations,
            onDismiss = { searchPendingTransfer = null },
            onBrowseAndPaste = {
                viewModel.stageClipboardSingle(target, isMove)
                searchPendingTransfer = null
                onNavigateToBrowse()
            },
            onSelectDestination = { dest ->
                viewModel.copyOrMoveSingle(target, dest, isMove)
                searchPendingTransfer = null
            },
        )
    }

    nxVaultPrompt?.let { prompt ->
        NxVaultPassphraseDialog(
            fileName = prompt.entry.name,
            isEncryptMode = prompt.isEncrypt,
            onDismiss = { viewModel.dismissNxVaultPrompt() },
            onConfirm = { passphrase -> viewModel.confirmNxVaultPassphrase(passphrase) },
        )
    }

    if (showCleanupDialog) {
        CleanupConfirmDialog(
            state = cleanupState,
            onToggleCandidate = { viewModel.toggleCleanupCandidate(it) },
            onSelectAll = { viewModel.selectAllCleanupCandidates(it) },
            onToggleMoveToTrash = { viewModel.setCleanupMoveToTrash(it) },
            onRescan = { viewModel.openCleanupModal() },
            onConfirmClean = { viewModel.executeConfirmedCleanup() },
            onDismiss = { viewModel.dismissCleanupModal() },
        )
    }
}

@Composable
private fun CleanupConfirmDialog(
    state: CleanupUiState,
    onToggleCandidate: (String) -> Unit,
    onSelectAll: (Boolean) -> Unit,
    onToggleMoveToTrash: (Boolean) -> Unit,
    onRescan: () -> Unit,
    onConfirmClean: () -> Unit,
    onDismiss: () -> Unit,
) {
    val selectedCandidates = remember(state.candidates, state.selectedPaths) {
        state.candidates.filter { it.path in state.selectedPaths }
    }
    val selectedBytes = remember(selectedCandidates) {
        selectedCandidates.sumOf { it.sizeBytes }
    }
    val allSelected = state.candidates.isNotEmpty() && selectedCandidates.size == state.candidates.size

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                Icons.Rounded.CleaningServices,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
            )
        },
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = stringResource(DesignR.string.cleanup_title),
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f),
                )
                IconButton(
                    onClick = onRescan,
                    enabled = !state.isScanning && !state.isExecuting,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("cleanup_rescan_button"),
                ) {
                    Icon(
                        Icons.Rounded.Refresh,
                        contentDescription = stringResource(DesignR.string.cleanup_scan_btn),
                    )
                }
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 420.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (state.isScanning) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.padding(vertical = 12.dp),
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.5.dp)
                        Text(
                            text = stringResource(
                                DesignR.string.cleanup_scanning,
                                state.rootPath.ifBlank { "/" },
                            ),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                } else if (state.candidates.isEmpty()) {
                    Text(
                        text = stringResource(DesignR.string.cleanup_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 8.dp),
                    )
                } else {
                    Text(
                        text = stringResource(
                            DesignR.string.cleanup_summary_reclaim,
                            selectedCandidates.size,
                            state.candidates.size,
                            ByteSizeFormatter.format(selectedBytes),
                            state.scannedFiles,
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(
                            checked = allSelected,
                            onCheckedChange = { onSelectAll(it) },
                            modifier = Modifier.testTag("cleanup_select_all_checkbox"),
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = stringResource(DesignR.string.cleanup_select_all),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                    HorizontalDivider()
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f, fill = false)
                            .heightIn(max = 220.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        items(state.candidates, key = { it.path }) { item ->
                            CleanupCandidateRow(
                                item = item,
                                checked = item.path in state.selectedPaths,
                                onToggle = { onToggleCandidate(item.path) },
                            )
                        }
                    }
                    HorizontalDivider()
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = stringResource(DesignR.string.cleanup_move_to_trash),
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.weight(1f),
                        )
                        Spacer(Modifier.width(8.dp))
                        Switch(
                            checked = state.moveToTrash,
                            onCheckedChange = onToggleMoveToTrash,
                            modifier = Modifier.testTag("cleanup_move_to_trash_switch"),
                        )
                    }
                }
            }
        },
        confirmButton = {
            if (!state.isScanning && state.candidates.isNotEmpty()) {
                Button(
                    onClick = onConfirmClean,
                    enabled = selectedCandidates.isNotEmpty() && !state.isExecuting,
                    modifier = Modifier.testTag("cleanup_confirm_execute_button"),
                ) {
                    if (state.isExecuting) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary,
                        )
                        Spacer(Modifier.width(8.dp))
                    }
                    Text(
                        stringResource(
                            DesignR.string.cleanup_confirm_btn,
                            selectedCandidates.size,
                            ByteSizeFormatter.format(selectedBytes),
                        )
                    )
                }
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("cleanup_dismiss_button"),
            ) {
                Text(stringResource(DesignR.string.action_close))
            }
        },
    )
}

@Composable
private fun CleanupCandidateRow(
    item: CleanupCandidate,
    checked: Boolean,
    onToggle: () -> Unit,
) {
    val categoryLabel = when (item.category) {
        CleanupRuleCategory.TEMP_LOGS -> stringResource(DesignR.string.cleanup_cat_temp)
        CleanupRuleCategory.STALE_INSTALLERS -> stringResource(DesignR.string.cleanup_cat_apk)
        CleanupRuleCategory.THUMB_CACHE_JUNK -> stringResource(DesignR.string.cleanup_cat_thumb)
        CleanupRuleCategory.EMPTY_FOLDERS -> stringResource(DesignR.string.cleanup_cat_empty)
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(
            checked = checked,
            onCheckedChange = { onToggle() },
            modifier = Modifier.testTag("cleanup_item_checkbox_${item.name}"),
        )
        Spacer(Modifier.width(4.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = item.name,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = item.path,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(8.dp))
        Column(horizontalAlignment = Alignment.End) {
            Surface(
                shape = RoundedCornerShape(6.dp),
                color = MaterialTheme.colorScheme.secondaryContainer,
            ) {
                Text(
                    text = categoryLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                )
            }
            Spacer(Modifier.height(2.dp))
            Text(
                text = ByteSizeFormatter.format(item.sizeBytes),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
