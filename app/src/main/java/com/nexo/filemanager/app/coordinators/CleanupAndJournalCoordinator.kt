package com.nexo.filemanager.app.coordinators

import com.nexo.filemanager.core.cleanup.CleanupCandidate
import com.nexo.filemanager.core.cleanup.CleanupUiState
import com.nexo.filemanager.core.format.ByteSizeFormatter
import com.nexo.filemanager.core.journal.FileOpJournalRecord
import com.nexo.filemanager.core.journal.JournalOpItem
import com.nexo.filemanager.core.journal.JournalOpType
import com.nexo.filemanager.core.journal.UndoPreflightResult
import com.nexo.filemanager.designsystem.R as DesignR
import com.nexo.filemanager.fileaccess.CleanupScanner
import com.nexo.filemanager.fileaccess.FileOperationsExecutor
import com.nexo.filemanager.index.CacheEngine
import com.nexo.filemanager.index.FileOpJournalStore
import com.nexo.filemanager.index.NexoIndexDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File

class CleanupAndJournalCoordinator(
    private val cleanupScanner: CleanupScanner,
    private val journalStore: FileOpJournalStore,
    private val fileOps: FileOperationsExecutor,
    private val database: NexoIndexDatabase,
    private val cacheEngine: CacheEngine,
    private val scope: CoroutineScope,
    private val currentBrowsePath: () -> String,
    private val onRefreshDirectory: (String) -> Unit,
    private val onRefreshHomeLists: suspend () -> Unit,
    private val onEmitSnackbar: (String) -> Unit,
    private val str: (Int, Array<out Any>) -> String,
) {
    private val _cleanupState = MutableStateFlow(CleanupUiState())
    val cleanupState: StateFlow<CleanupUiState> = _cleanupState.asStateFlow()

    private val _journalRecords = MutableStateFlow<List<FileOpJournalRecord>>(emptyList())
    val journalRecords: StateFlow<List<FileOpJournalRecord>> = _journalRecords.asStateFlow()

    fun scanCleanup(rootPath: String, protectedVaultPaths: Set<String>) {
        scope.launch(Dispatchers.IO) {
            _cleanupState.update {
                it.copy(
                    isScanning = true,
                    rootPath = rootPath,
                    lastCleanedCount = null,
                    lastReclaimedBytes = null,
                )
            }
            val summary = runCatching {
                cleanupScanner.scanRoot(
                    rootPath = rootPath,
                    protectedPaths = protectedVaultPaths,
                )
            }.getOrNull()

            if (summary != null) {
                _cleanupState.update {
                    it.copy(
                        isScanning = false,
                        candidates = summary.candidates,
                        selectedPaths = summary.candidates.mapTo(HashSet()) { c -> c.path },
                        scannedFiles = summary.scannedFiles,
                        totalReclaimableBytes = summary.totalReclaimableBytes,
                    )
                }
            } else {
                _cleanupState.update { it.copy(isScanning = false) }
            }
        }
    }

    fun toggleCandidateSelection(path: String) {
        _cleanupState.update { state ->
            val next = if (path in state.selectedPaths) state.selectedPaths - path else state.selectedPaths + path
            state.copy(selectedPaths = next)
        }
    }

    fun selectAllCandidates(selectAll: Boolean) {
        _cleanupState.update { state ->
            state.copy(
                selectedPaths = if (selectAll) state.candidates.mapTo(HashSet()) { it.path } else emptySet()
            )
        }
    }

    fun setMoveToTrash(moveToTrash: Boolean) {
        _cleanupState.update { it.copy(moveToTrash = moveToTrash) }
    }

    fun executeConfirmedCleanup() {
        val state = _cleanupState.value
        val confirmed: List<CleanupCandidate> = state.candidates.filter { it.path in state.selectedPaths }
        if (confirmed.isEmpty() || state.isExecuting) return

        scope.launch(Dispatchers.IO) {
            _cleanupState.update { it.copy(isExecuting = true) }
            val report = cleanupScanner.executeConfirmedCleanup(
                confirmed = confirmed,
                moveToTrash = state.moveToTrash,
            )
            val cleanedSet = confirmed.mapTo(HashSet()) { it.path } - report.failedPaths.toSet()
            if (cleanedSet.isNotEmpty()) {
                runCatching { database.deleteEntriesByPaths(cleanedSet.toList()) }
                cleanedSet.mapNotNull { File(it).parent }.distinct().forEach {
                    cacheEngine.invalidateDirectory(it)
                }
                onRefreshHomeLists()
                onRefreshDirectory(currentBrowsePath())
            }
            _cleanupState.update { cur ->
                val remaining = cur.candidates.filterNot { it.path in cleanedSet }
                cur.copy(
                    isExecuting = false,
                    candidates = remaining,
                    selectedPaths = remaining.mapTo(HashSet()) { it.path },
                    totalReclaimableBytes = remaining.sumOf { it.sizeBytes },
                    lastCleanedCount = report.cleanedCount,
                    lastReclaimedBytes = report.reclaimedBytes,
                )
            }
            onEmitSnackbar(
                str(
                    DesignR.string.cleanup_done_snackbar,
                    arrayOf<Any>(report.cleanedCount, ByteSizeFormatter.format(report.reclaimedBytes)),
                )
            )
        }
    }

    suspend fun refreshJournal() {
        val recent = runCatching { journalStore.getRecentOperations(limit = 30) }.getOrDefault(emptyList())
        _journalRecords.value = recent
    }

    suspend fun recordOperation(
        opType: JournalOpType,
        items: List<JournalOpItem>,
        destFolder: String? = null,
    ): Long {
        if (items.isEmpty()) return -1L
        val rowId = runCatching { journalStore.recordOperation(opType, items, destFolder) }.getOrDefault(-1L)
        refreshJournal()
        return rowId
    }

    fun undoOperationById(id: Long) {
        if (id <= 0L) return
        scope.launch(Dispatchers.IO) {
            val record = _journalRecords.value.firstOrNull { it.id == id }
                ?: runCatching { journalStore.getRecentOperations(limit = 30) }
                    .getOrDefault(emptyList())
                    .firstOrNull { it.id == id }
            if (record != null) {
                undoOperationResult(record).fold(
                    onSuccess = { count ->
                        onEmitSnackbar(str(DesignR.string.journal_undo_success, arrayOf(count)))
                    },
                    onFailure = { err ->
                        onEmitSnackbar(
                            str(DesignR.string.journal_undo_blocked, arrayOf(err.message ?: "Error"))
                        )
                    },
                )
            }
        }
    }

    fun undoLatestCommitted() {
        scope.launch(Dispatchers.IO) {
            val record = _journalRecords.value.firstOrNull {
                it.status == com.nexo.filemanager.core.journal.JournalOpStatus.COMMITTED
            } ?: runCatching { journalStore.getRecentOperations(limit = 30) }
                .getOrDefault(emptyList())
                .firstOrNull { it.status == com.nexo.filemanager.core.journal.JournalOpStatus.COMMITTED }
            if (record != null) {
                undoOperationResult(record).fold(
                    onSuccess = { count ->
                        onEmitSnackbar(str(DesignR.string.journal_undo_success, arrayOf(count)))
                    },
                    onFailure = { err ->
                        onEmitSnackbar(
                            str(DesignR.string.journal_undo_blocked, arrayOf(err.message ?: "Error"))
                        )
                    },
                )
            }
        }
    }

    fun undoOperation(record: FileOpJournalRecord) {
        scope.launch(Dispatchers.IO) {
            undoOperationResult(record).fold(
                onSuccess = { count ->
                    onEmitSnackbar(str(DesignR.string.journal_undo_success, arrayOf(count)))
                },
                onFailure = { err ->
                    onEmitSnackbar(
                        str(DesignR.string.journal_undo_blocked, arrayOf(err.message ?: "Error"))
                    )
                },
            )
        }
    }

    suspend fun undoOperationResult(record: FileOpJournalRecord): Result<Int> {
        return when (val preflight = journalStore.preflightUndo(record)) {
            is UndoPreflightResult.Blocked -> Result.failure(IllegalStateException(preflight.reason))
            is UndoPreflightResult.Ready -> {
                journalStore.executeUndo(record, fileOps).onSuccess {
                    val affectedDirs = record.items.flatMap {
                        listOfNotNull(File(it.sourcePath).parent, File(it.destPath).parent)
                    }.distinct()
                    affectedDirs.forEach { cacheEngine.invalidateDirectory(it) }
                    onRefreshHomeLists()
                    onRefreshDirectory(currentBrowsePath())
                    refreshJournal()
                }
            }
        }
    }

    fun redoOperation(record: FileOpJournalRecord) {
        scope.launch(Dispatchers.IO) {
            redoOperationResult(record).fold(
                onSuccess = { count ->
                    onEmitSnackbar(str(DesignR.string.journal_redo_success, arrayOf(count)))
                },
                onFailure = { err ->
                    onEmitSnackbar(
                        str(DesignR.string.journal_redo_blocked, arrayOf(err.message ?: "Error"))
                    )
                },
            )
        }
    }

    suspend fun redoOperationResult(record: FileOpJournalRecord): Result<Int> {
        return when (val preflight = journalStore.preflightRedo(record)) {
            is UndoPreflightResult.Blocked -> Result.failure(IllegalStateException(preflight.reason))
            is UndoPreflightResult.Ready -> {
                journalStore.executeRedo(record, fileOps).onSuccess {
                    val affectedDirs = record.items.flatMap {
                        listOfNotNull(File(it.sourcePath).parent, File(it.destPath).parent)
                    }.distinct()
                    affectedDirs.forEach { cacheEngine.invalidateDirectory(it) }
                    onRefreshHomeLists()
                    onRefreshDirectory(currentBrowsePath())
                    refreshJournal()
                }
            }
        }
    }

    suspend fun clearJournal() {
        runCatching { journalStore.clearAll() }
        _journalRecords.value = emptyList()
    }
}
