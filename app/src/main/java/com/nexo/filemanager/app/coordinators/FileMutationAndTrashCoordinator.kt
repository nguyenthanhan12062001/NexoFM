package com.nexo.filemanager.app.coordinators

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import com.nexo.filemanager.app.MainActivity
import com.nexo.filemanager.app.MainUiEvent
import com.nexo.filemanager.app.NexoMainViewModel
import com.nexo.filemanager.app.R as AppR
import com.nexo.filemanager.app.prefs.NexoAppPreferences
import com.nexo.filemanager.app.prefs.NexoPreferencesRepository
import com.nexo.filemanager.core.features.NexoFeatureFlagCatalog
import com.nexo.filemanager.core.format.ByteSizeFormatter
import com.nexo.filemanager.core.journal.JournalOpItem
import com.nexo.filemanager.core.journal.JournalOpType
import com.nexo.filemanager.core.model.BatchRenamePreviewItem
import com.nexo.filemanager.core.model.DeepFileProperties
import com.nexo.filemanager.core.model.FileEntry
import com.nexo.filemanager.core.model.StorageVolumeInfo
import com.nexo.filemanager.core.model.TrashEntry
import com.nexo.filemanager.designsystem.R as DesignR
import com.nexo.filemanager.feature.browse.BrowseListState
import com.nexo.filemanager.feature.browse.BrowseOverlayState
import com.nexo.filemanager.feature.browse.BrowseSelectionState
import com.nexo.filemanager.feature.browse.ConflictPromptUi
import com.nexo.filemanager.feature.search.SearchUiState
import com.nexo.filemanager.fileaccess.FileOperationsExecutor
import com.nexo.filemanager.fileaccess.PowerFileTools
import com.nexo.filemanager.index.CacheEngine
import com.nexo.filemanager.index.NexoIndexDatabase
import com.nexo.filemanager.orchestrator.CentralTaskOrchestrator
import com.nexo.filemanager.orchestrator.FileErrorResolution
import com.nexo.filemanager.orchestrator.TaskGroup
import com.nexo.filemanager.orchestrator.TaskPriority
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import java.util.Locale

internal class FileMutationAndTrashCoordinator(
    private val context: Context,
    private val prefsRepo: NexoPreferencesRepository,
    private val orchestrator: CentralTaskOrchestrator,
    private val fileOps: FileOperationsExecutor,
    private val powerTools: PowerFileTools,
    private val cacheEngine: CacheEngine,
    private val database: NexoIndexDatabase,
    private val cleanupJournalCoordinator: CleanupAndJournalCoordinator,
    private val appPrefs: StateFlow<NexoAppPreferences>,
    private val volumes: StateFlow<List<StorageVolumeInfo>>,
    private val browseListRaw: MutableStateFlow<BrowseListState>,
    private val browseSelectionState: MutableStateFlow<BrowseSelectionState>,
    private val browseOverlayRaw: MutableStateFlow<BrowseOverlayState>,
    private val searchState: MutableStateFlow<SearchUiState>,
    private val trashState: MutableStateFlow<List<TrashEntry>>,
    private val events: MutableSharedFlow<MainUiEvent>,
    private val scope: CoroutineScope,
    private val isFlagEnabled: (String) -> Boolean,
    private val isSearchScreenActive: () -> Boolean,
    private val onClearSelection: () -> Unit,
    private val onClearSecondarySelection: () -> Unit,
    private val onLoadDirectory: (String, Boolean) -> Unit,
    private val onLoadSecondaryDirectory: (String) -> Unit,
    private val onRefreshHomeLists: suspend () -> Unit,
    private val onRefreshStorageBreakdown: () -> Unit,
    private val onReRunSearch: () -> Unit,
    private val str: (Int, Array<out Any>) -> String,
) {
    private var lastTrashedUndoItems: List<TrashEntry> = emptyList()
    private var pendingConflictDeferred: CompletableDeferred<Pair<FileErrorResolution, Boolean>>? = null

    fun hasUndoableTrash(): Boolean = lastTrashedUndoItems.isNotEmpty()

    fun volumeKeysForPaths(paths: List<String>): List<String> {
        val vols = volumes.value.sortedByDescending { it.rootPath.length }
        val keys = ArrayList<String>(paths.size)
        for (raw in paths) {
            when {
                raw.startsWith("content://") -> keys.add("saf:${Uri.parse(raw).authority ?: "provider"}")
                raw.startsWith("lan://") -> keys.add("lan")
                else -> {
                    val matched = vols.firstOrNull { vol ->
                        val root = vol.rootPath.trimEnd('/')
                        raw == root || raw.startsWith("$root/")
                    }
                    keys.add(matched?.id ?: "internal")
                }
            }
        }
        return keys.ifEmpty { listOf("internal") }.distinct()
    }

    fun createFolder(name: String) {
        val parent = browseListRaw.value.currentPath
        scope.launch(Dispatchers.IO) {
            fileOps.createFolder(parent, name).onSuccess {
                cacheEngine.invalidateDirectory(parent)
                onLoadDirectory(parent, true)
            }.onFailure {
                events.tryEmit(MainUiEvent.Snackbar(it.message ?: str(DesignR.string.msg_create_folder_failed, emptyArray())))
            }
        }
    }

    fun createEmptyFile(name: String) {
        val parent = browseListRaw.value.currentPath
        scope.launch(Dispatchers.IO) {
            powerTools.createEmptyFile(parent, name).onSuccess { created ->
                cacheEngine.invalidateDirectory(parent)
                onLoadDirectory(parent, true)
                events.tryEmit(MainUiEvent.Snackbar(str(DesignR.string.msg_file_created, arrayOf(created.name))))
            }.onFailure { err ->
                events.tryEmit(MainUiEvent.Snackbar(err.message ?: str(DesignR.string.msg_access_error, emptyArray())))
            }
        }
    }

    fun renameEntry(entry: FileEntry, newName: String) {
        scope.launch(Dispatchers.IO) {
            val expectedSize = if (!entry.isDirectory) {
                File(entry.path).takeIf { it.exists() }?.length() ?: entry.sizeBytes
            } else 0L
            fileOps.rename(entry.path, newName).onSuccess { renamedFile ->
                val recordedId = if (isFlagEnabled(NexoFeatureFlagCatalog.FLAG_FILE_OPS_UNDO_JOURNAL) && !entry.isSafUri) {
                    cleanupJournalCoordinator.recordOperation(
                        opType = JournalOpType.RENAME,
                        items = listOf(
                            JournalOpItem(
                                sourcePath = entry.path,
                                destPath = renamedFile.absolutePath,
                                expectedSizeBytes = if (!entry.isDirectory && renamedFile.isFile) renamedFile.length() else expectedSize,
                                expectedMtimeMillis = renamedFile.lastModified(),
                                isDirectory = entry.isDirectory,
                            )
                        ),
                        destFolder = entry.parentPath,
                    )
                } else -1L
                runCatching { database.deleteEntriesByPaths(listOf(entry.path)) }
                cacheEngine.invalidateDirectory(entry.parentPath)
                onClearSelection()
                onLoadDirectory(entry.parentPath, true)
                if (searchState.value.query.isNotBlank()) {
                    onReRunSearch()
                }
                events.tryEmit(
                    MainUiEvent.Snackbar(
                        message = "${str(DesignR.string.action_rename, emptyArray())}: $newName",
                        undoJournalRecordId = recordedId.takeIf { it > 0L },
                    )
                )
            }.onFailure {
                events.tryEmit(MainUiEvent.Snackbar(it.message ?: str(DesignR.string.msg_rename_failed, emptyArray())))
            }
        }
    }

    fun copyOrMoveSelected(destinationDir: String, move: Boolean) {
        val sources = browseSelectionState.value.selectedPaths.toList()
        if (sources.isEmpty()) return
        val sourceParent = browseListRaw.value.currentPath
        onClearSelection()
        executeTransfer(sources, sourceParent, destinationDir, move)
    }

    fun copyOrMoveSingle(entry: FileEntry, destinationDir: String, move: Boolean) {
        executeTransfer(listOf(entry.path), entry.parentPath, destinationDir, move)
    }

    fun dropEntriesIntoFolder(sourcePaths: List<String>, targetFolderPath: String, isMove: Boolean) {
        if (sourcePaths.isEmpty() || targetFolderPath.isBlank()) return
        if (targetFolderPath.startsWith("archive://")) return
        val normalizedTarget = targetFolderPath.trimEnd('/')
        val validSources = sourcePaths.filter { src ->
            src != targetFolderPath && File(src).parent?.trimEnd('/') != normalizedTarget
        }
        if (validSources.isEmpty()) return
        val srcParent = File(validSources.first()).parent ?: browseListRaw.value.currentPath
        onClearSelection()
        onClearSecondarySelection()
        executeTransfer(validSources, srcParent, targetFolderPath, isMove)
    }

    fun resolveFileConflict(resolution: FileErrorResolution, applyToAll: Boolean) {
        browseOverlayRaw.update { it.copy(activeConflict = null) }
        pendingConflictDeferred?.complete(resolution to applyToAll)
        pendingConflictDeferred = null
    }

    fun executeTransfer(
        sources: List<String>,
        sourceParent: String,
        destinationDir: String,
        move: Boolean,
    ) {
        scope.launch(Dispatchers.IO) {
            prefsRepo.addRecentDestination(destinationDir)
        }

        orchestrator.submit(
            title = if (move) str(DesignR.string.task_moving_items, arrayOf(sources.size)) else str(DesignR.string.task_copying_items, arrayOf(sources.size)),
            subtitle = destinationDir,
            group = TaskGroup.FILE_MUTATION,
            priority = TaskPriority.USER_MUTATION,
            totalItems = sources.size.toLong(),
            volumeKeys = volumeKeysForPaths(sources + destinationDir),
        ) { ctx ->
            var applyAllResolution: FileErrorResolution? = null
            var hasByteTotal = false
            val outcome = fileOps.copyOrMove(
                sources = sources,
                destinationDir = destinationDir,
                move = move,
                verifyAfterCopy = appPrefs.value.verifyAfterCopy,
                onProgress = { done, total, currentName ->
                    if (!hasByteTotal) {
                        val frac = if (total > 0) done.toFloat() / total.toFloat() else 0f
                        ctx.updateProgress(frac, done.toLong(), total.toLong(), currentName)
                    }
                },
                onByteProgress = { bytesCopied, totalBytes, bytesPerSecond, currentName ->
                    if (totalBytes > 0L) {
                        hasByteTotal = true
                        val frac = (bytesCopied.toDouble() / totalBytes.toDouble()).toFloat().coerceIn(0f, 1f)
                        val detail = buildString {
                            append(ByteSizeFormatter.format(bytesCopied))
                            append(" / ")
                            append(ByteSizeFormatter.format(totalBytes))
                            if (bytesPerSecond > 0L) {
                                append(" · ")
                                append(ByteSizeFormatter.format(bytesPerSecond))
                                append("/s")
                            }
                            if (currentName.isNotBlank()) {
                                append(" · ")
                                append(currentName)
                            }
                        }
                        ctx.updateProgress(frac, bytesCopied, totalBytes, detail, bytesPerSecond)
                    }
                },
                onCheckPauseOrCancel = { ctx.checkPauseOrCancel() },
                onConflictOrError = { conflictPath, _ ->
                    ctx.checkPauseOrCancel()
                    if (!appPrefs.value.confirmBeforeOverwrite) {
                        FileErrorResolution.KEEP_BOTH
                    } else {
                        val cached = applyAllResolution
                        if (cached != null) {
                            cached
                        } else {
                            val deferred = CompletableDeferred<Pair<FileErrorResolution, Boolean>>()
                            pendingConflictDeferred = deferred
                            browseOverlayRaw.update {
                                it.copy(activeConflict = ConflictPromptUi(conflictPath, File(conflictPath).name))
                            }
                            val (choice, applyAll) = try {
                                deferred.await()
                            } finally {
                                browseOverlayRaw.update { it.copy(activeConflict = null) }
                                if (pendingConflictDeferred === deferred) pendingConflictDeferred = null
                            }
                            if (applyAll) applyAllResolution = choice
                            choice
                        }
                    }
                },
            )
            var recordedJournalId = -1L
            if (isFlagEnabled(NexoFeatureFlagCatalog.FLAG_FILE_OPS_UNDO_JOURNAL) && outcome.succeededPaths.isNotEmpty()) {
                val journalItems = outcome.succeededPaths.zip(outcome.createdDestPaths).mapNotNull { (srcP, dstP) ->
                    if (srcP.startsWith("content://") || dstP.startsWith("content://")) null
                    else {
                        val dstFile = File(dstP)
                        JournalOpItem(
                            sourcePath = srcP,
                            destPath = dstP,
                            expectedSizeBytes = if (dstFile.isFile) dstFile.length() else 0L,
                            expectedMtimeMillis = dstFile.lastModified(),
                            isDirectory = dstFile.isDirectory,
                        )
                    }
                }
                if (journalItems.isNotEmpty()) {
                    recordedJournalId = cleanupJournalCoordinator.recordOperation(
                        opType = if (move) JournalOpType.MOVE else JournalOpType.COPY,
                        items = journalItems,
                        destFolder = destinationDir,
                    )
                }
            }
            if (move && outcome.succeededPaths.isNotEmpty()) {
                runCatching { database.deleteEntriesByPaths(outcome.succeededPaths) }
            }
            cacheEngine.invalidateDirectory(sourceParent)
            cacheEngine.invalidateDirectory(destinationDir)
            onRefreshHomeLists()
            onLoadDirectory(browseListRaw.value.currentPath, true)
            if (browseListRaw.value.dualPaneEnabled) {
                onLoadSecondaryDirectory(browseListRaw.value.secondaryPath)
            }
            if (outcome.failedErrors.isNotEmpty()) {
                events.tryEmit(MainUiEvent.Snackbar(str(DesignR.string.msg_items_failed, arrayOf(outcome.failedErrors.size))))
            } else {
                events.tryEmit(
                    MainUiEvent.Snackbar(
                        message = if (move) str(DesignR.string.msg_moved_items, arrayOf(outcome.succeededPaths.size))
                        else str(DesignR.string.msg_copied_items, arrayOf(outcome.succeededPaths.size)),
                        undoJournalRecordId = if (move) recordedJournalId.takeIf { it > 0L } else null,
                    )
                )
            }
        }
    }

    fun deleteSelectedToTrash() {
        val selected = browseSelectionState.value.selectedPaths.toList()
        if (selected.isEmpty()) return
        val currentDir = browseListRaw.value.currentPath
        val entriesMap = browseListRaw.value.entries.associateBy { it.path }
        onClearSelection()
        movePathsToTrash(selected, currentDir, entriesMap)
    }

    fun deleteEntryToTrash(entry: FileEntry) {
        movePathsToTrash(listOf(entry.path), entry.parentPath, mapOf(entry.path to entry))
    }

    private fun movePathsToTrash(
        paths: List<String>,
        parentDir: String,
        entriesMap: Map<String, FileEntry>,
    ) {
        val pathsToRemove = paths.toSet()
        if (browseListRaw.value.currentPath == parentDir) {
            browseListRaw.update { state ->
                state.copy(entries = state.entries.filterNot { it.path in pathsToRemove })
            }
        }
        scope.launch(Dispatchers.IO) {
            val outcome = fileOps.moveToTrash(paths)
            if (outcome.trashedPairs.isNotEmpty()) {
                val now = System.currentTimeMillis()
                val trashRows = outcome.trashedPairs.map { (orig, trashPath) ->
                    val meta = entriesMap[orig]
                    NexoIndexDatabase.TrashInsertRow(
                        originalPath = orig,
                        trashPath = trashPath,
                        name = meta?.name ?: orig.substringAfterLast('/'),
                        size = meta?.sizeBytes ?: 0L,
                        isDir = meta?.isDirectory ?: false,
                        deletedAtMillis = now,
                    )
                }
                runCatching { database.insertTrashEntries(trashRows) }
            }
            if (outcome.allSucceededPaths.isNotEmpty()) {
                runCatching { database.deleteEntriesByPaths(outcome.allSucceededPaths) }
                val deletedSet = outcome.allSucceededPaths.toSet()
                searchState.update { s ->
                    s.copy(results = s.results.filterNot { it.path in deletedSet })
                }
            }
            val latestTrash = runCatching { database.getTrashEntries() }.getOrElse { trashState.value }
            lastTrashedUndoItems = if (outcome.trashedPairs.isNotEmpty()) {
                latestTrash.take(outcome.trashedPairs.size)
            } else {
                emptyList()
            }
            trashState.value = latestTrash
            onRefreshHomeLists()
            cacheEngine.invalidateDirectory(parentDir)
            val activeDir = browseListRaw.value.currentPath
            if (activeDir != parentDir) {
                cacheEngine.invalidateDirectory(activeDir)
            }
            if (outcome.failedErrors.isNotEmpty() || activeDir != parentDir) {
                onLoadDirectory(activeDir, true)
            }
            if (isSearchScreenActive() && searchState.value.query.isNotBlank()) {
                onReRunSearch()
            }

            when {
                outcome.trashedPairs.isNotEmpty() && outcome.failedErrors.isEmpty() -> {
                    events.tryEmit(
                        MainUiEvent.Snackbar(
                            str(DesignR.string.msg_moved_to_trash, arrayOf(outcome.trashedPairs.size)),
                            withUndoTrash = true,
                        )
                    )
                }
                outcome.totalSucceededCount > 0 && outcome.failedErrors.isEmpty() -> {
                    events.tryEmit(
                        MainUiEvent.Snackbar(
                            str(DesignR.string.msg_deleted_items, arrayOf(outcome.totalSucceededCount)),
                            withUndoTrash = false,
                        )
                    )
                }
                outcome.totalSucceededCount > 0 && outcome.failedErrors.isNotEmpty() -> {
                    events.tryEmit(
                        MainUiEvent.Snackbar(
                            str(DesignR.string.msg_items_failed, arrayOf(outcome.failedErrors.size)),
                            withUndoTrash = outcome.trashedPairs.isNotEmpty(),
                        )
                    )
                }
                outcome.failedErrors.isNotEmpty() -> {
                    val firstErr = outcome.failedErrors.values.firstOrNull().orEmpty()
                    events.tryEmit(
                        MainUiEvent.Snackbar(
                            str(DesignR.string.msg_delete_failed, arrayOf(firstErr)),
                            withUndoTrash = false,
                        )
                    )
                }
            }
        }
    }

    fun undoLastTrash() {
        val items = lastTrashedUndoItems
        if (items.isEmpty()) return
        lastTrashedUndoItems = emptyList()
        scope.launch(Dispatchers.IO) {
            items.forEach { item ->
                if (fileOps.restoreFromTrash(item.trashPath, item.originalPath)) {
                    runCatching { database.deleteTrashRow(item.id) }
                    File(item.originalPath).parent?.let { cacheEngine.invalidateDirectory(it) }
                }
            }
            onRefreshHomeLists()
            onLoadDirectory(browseListRaw.value.currentPath, true)
        }
    }

    fun restoreTrashItem(item: TrashEntry) {
        scope.launch(Dispatchers.IO) {
            if (fileOps.restoreFromTrash(item.trashPath, item.originalPath)) {
                runCatching { database.deleteTrashRow(item.id) }
                File(item.originalPath).parent?.let { cacheEngine.invalidateDirectory(it) }
                onRefreshHomeLists()
                onLoadDirectory(browseListRaw.value.currentPath, true)
                events.tryEmit(MainUiEvent.Snackbar(str(DesignR.string.msg_restored_item, arrayOf(item.name))))
            }
        }
    }

    fun deleteTrashForever(item: TrashEntry) {
        scope.launch(Dispatchers.IO) {
            fileOps.permanentlyDelete(item.trashPath)
            runCatching { database.deleteTrashRow(item.id) }
            onRefreshHomeLists()
            onRefreshStorageBreakdown()
        }
    }

    fun restoreAllTrash() {
        val items = trashState.value
        if (items.isEmpty()) return
        scope.launch(Dispatchers.IO) {
            var restored = 0
            items.forEach { item ->
                if (fileOps.restoreFromTrash(item.trashPath, item.originalPath)) {
                    runCatching { database.deleteTrashRow(item.id) }
                    File(item.originalPath).parent?.let { cacheEngine.invalidateDirectory(it) }
                    restored++
                }
            }
            onRefreshHomeLists()
            onLoadDirectory(browseListRaw.value.currentPath, true)
            events.tryEmit(MainUiEvent.Snackbar(str(DesignR.string.msg_trash_restored_all, arrayOf(restored))))
        }
    }

    fun clearAllTrash() {
        val items = trashState.value
        if (items.isEmpty()) return
        scope.launch(Dispatchers.IO) {
            val total = items.size
            items.forEach { item ->
                runCatching { fileOps.permanentlyDelete(item.trashPath) }
            }
            runCatching { database.clearAllTrash() }
            trashState.value = emptyList()
            onRefreshHomeLists()
            events.tryEmit(MainUiEvent.Snackbar(str(DesignR.string.msg_trash_cleared_all, arrayOf(total))))
        }
    }

    fun setEntryTagColor(entry: FileEntry, tagColor: Int) {
        browseListRaw.update { state ->
            state.copy(
                entries = state.entries.map { if (it.path == entry.path) it.copy(tagColor = tagColor) else it },
                secondaryEntries = state.secondaryEntries.map { if (it.path == entry.path) it.copy(tagColor = tagColor) else it },
            )
        }
        scope.launch(Dispatchers.IO) {
            runCatching { database.setFileTag(entry.path, tagColor) }
            cacheEngine.invalidateDirectory(entry.parentPath)
            events.tryEmit(MainUiEvent.Snackbar(str(DesignR.string.msg_tag_updated, emptyArray())))
        }
    }

    fun loadDeepProperties(entry: FileEntry) {
        browseOverlayRaw.update {
            it.copy(
                deepPropertiesTarget = entry,
                deepProperties = DeepFileProperties(isCalculating = true),
            )
        }
        scope.launch(Dispatchers.IO) {
            val props = powerTools.computeDeepProperties(entry)
            browseOverlayRaw.update {
                if (it.deepPropertiesTarget?.path == entry.path) {
                    it.copy(deepProperties = props)
                } else it
            }
        }
    }

    fun dismissDeepProperties() {
        browseOverlayRaw.update {
            it.copy(deepPropertiesTarget = null, deepProperties = DeepFileProperties())
        }
    }

    fun computeEntryChecksums(entry: FileEntry) {
        browseOverlayRaw.update { it.copy(deepProperties = it.deepProperties.copy(isCalculating = true)) }
        scope.launch(Dispatchers.IO) {
            val checksums = powerTools.computeChecksums(entry)
            browseOverlayRaw.update {
                if (it.deepPropertiesTarget?.path == entry.path) {
                    it.copy(deepProperties = it.deepProperties.copy(checksum = checksums, isCalculating = false))
                } else it
            }
        }
    }

    fun applyEntryChmod(entry: FileEntry, octalMode: Int) {
        scope.launch(Dispatchers.IO) {
            powerTools.applyChmod(entry.path, octalMode).onSuccess {
                browseOverlayRaw.update {
                    it.copy(deepProperties = it.deepProperties.copy(posixMode = octalMode))
                }
                val octStr = "%03o".format(Locale.ROOT, octalMode and 0x1FF)
                events.tryEmit(MainUiEvent.Snackbar(str(DesignR.string.msg_chmod_done, arrayOf(octStr))))
            }.onFailure { err ->
                events.tryEmit(MainUiEvent.Snackbar(err.message ?: str(DesignR.string.msg_access_error, emptyArray())))
            }
        }
    }

    fun executeBatchRename(items: List<BatchRenamePreviewItem>) {
        scope.launch(Dispatchers.IO) {
            val (ok, _) = powerTools.executeBatchRename(items)
            var recordedId = -1L
            if (ok > 0 && isFlagEnabled(NexoFeatureFlagCatalog.FLAG_FILE_OPS_UNDO_JOURNAL)) {
                val journalItems = items.mapNotNull { item ->
                    if (item.hasConflict || item.newName == item.entry.name || item.entry.isSafUri) return@mapNotNull null
                    val destFile = File(item.entry.parentPath, item.newName)
                    val srcFile = File(item.entry.path)
                    if (!srcFile.exists() && destFile.exists()) {
                        JournalOpItem(
                            sourcePath = item.entry.path,
                            destPath = destFile.absolutePath,
                            expectedSizeBytes = if (destFile.isFile) destFile.length() else 0L,
                            expectedMtimeMillis = destFile.lastModified(),
                            isDirectory = item.entry.isDirectory,
                        )
                    } else null
                }
                if (journalItems.isNotEmpty()) {
                    recordedId = cleanupJournalCoordinator.recordOperation(
                        opType = JournalOpType.BATCH_RENAME,
                        items = journalItems,
                        destFolder = browseListRaw.value.currentPath,
                    )
                }
            }
            onClearSelection()
            val cur = browseListRaw.value.currentPath
            cacheEngine.invalidateDirectory(cur)
            onLoadDirectory(cur, true)
            events.tryEmit(
                MainUiEvent.Snackbar(
                    message = str(DesignR.string.msg_batch_renamed, arrayOf(ok)),
                    undoJournalRecordId = recordedId.takeIf { it > 0L },
                )
            )
        }
    }

    fun pinFolderShortcut(entry: FileEntry) {
        if (!ShortcutManagerCompat.isRequestPinShortcutSupported(context)) return
        val launchIntent = Intent(context, MainActivity::class.java).apply {
            action = Intent.ACTION_VIEW
            putExtra(NexoMainViewModel.EXTRA_OPEN_FOLDER_PATH, entry.path)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        val shortcut = ShortcutInfoCompat.Builder(context, "nexo_dir_${entry.path.hashCode()}")
            .setShortLabel(entry.name.ifBlank { "Folder" })
            .setLongLabel(entry.path)
            .setIcon(IconCompat.createWithResource(context, AppR.drawable.ic_launcher_foreground))
            .setIntent(launchIntent)
            .build()
        ShortcutManagerCompat.requestPinShortcut(context, shortcut, null)
        events.tryEmit(MainUiEvent.Snackbar(str(DesignR.string.msg_shortcut_pinned, emptyArray())))
    }
}
