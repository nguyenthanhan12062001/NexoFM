package com.nexo.filemanager.app.coordinators

import com.nexo.filemanager.app.prefs.NexoAppPreferences
import com.nexo.filemanager.core.archive.ArchiveTreeIndexer
import com.nexo.filemanager.core.format.FileClassifier
import com.nexo.filemanager.core.model.ArchiveEntry
import com.nexo.filemanager.core.model.FileCategory
import com.nexo.filemanager.core.model.FileEntry
import com.nexo.filemanager.designsystem.R as DesignR
import com.nexo.filemanager.feature.browse.ArchiveViewerUiState
import com.nexo.filemanager.feature.browse.BrowseOverlayState
import com.nexo.filemanager.fileaccess.ArchiveIsolationClient
import com.nexo.filemanager.fileaccess.ArchiveManager
import com.nexo.filemanager.fileaccess.ArchivePasswordRequiredException
import com.nexo.filemanager.fileaccess.FileOperationsExecutor
import com.nexo.filemanager.index.CacheEngine
import com.nexo.filemanager.index.NexoIndexDatabase
import com.nexo.filemanager.orchestrator.CentralTaskOrchestrator
import com.nexo.filemanager.orchestrator.TaskGroup
import com.nexo.filemanager.orchestrator.TaskPriority
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

class ArchiveOperationsCoordinator(
    private val archiveManager: ArchiveManager,
    private val archiveIsolationClient: ArchiveIsolationClient,
    private val cacheEngine: CacheEngine,
    private val database: NexoIndexDatabase,
    private val orchestrator: CentralTaskOrchestrator,
    private val fileOps: FileOperationsExecutor,
    private val appPrefs: StateFlow<NexoAppPreferences>,
    private val scope: CoroutineScope,
    private val currentBrowsePath: () -> String,
    private val onUpdateOverlay: ((BrowseOverlayState) -> BrowseOverlayState) -> Unit,
    private val getCurrentOverlay: () -> BrowseOverlayState,
    private val onUpdateViewer: (ArchiveViewerUiState?) -> Unit,
    private val getCurrentViewer: () -> ArchiveViewerUiState?,
    private val onRefreshDirectory: (String) -> Unit,
    private val onRefreshHomeLists: suspend () -> Unit,
    private val onEmitSnackbar: (String) -> Unit,
    private val onOpenExtractedFile: (FileEntry) -> Unit,
    private val str: (Int, Array<out Any>) -> String,
) {
    private val archivePasswordsByPath = ConcurrentHashMap<String, String>()

    fun isArchive(path: String): Boolean = archiveManager.isArchive(path)
    fun isApkPackage(path: String): Boolean = archiveManager.isApkPackage(path)

    fun passwordFor(path: String): String? = archivePasswordsByPath[path]

    fun compressFiles(
        selected: List<String>,
        name: String,
        format: String,
        destDir: String,
        password: String? = null,
    ) {
        if (selected.isEmpty()) return
        val fmtUpper = format.uppercase(Locale.ROOT)
        val archiveExt = when {
            fmtUpper.contains("7Z") -> ".7z"
            fmtUpper.contains("TAR.GZ") || fmtUpper.contains("TGZ") -> ".tar.gz"
            fmtUpper.contains("TAR") -> ".tar"
            else -> ".zip"
        }
        val cleanName = if (name.endsWith(archiveExt, ignoreCase = true)) name else "$name$archiveExt"
        val targetArchiveFile = File(destDir, cleanName)

        orchestrator.submit(
            title = str(DesignR.string.task_compressing, arrayOf(cleanName)),
            subtitle = destDir,
            group = TaskGroup.ARCHIVE_OPERATION,
            priority = TaskPriority.USER_MUTATION,
            totalItems = selected.size.toLong(),
        ) { ctx ->
            val level = if (archiveExt == ".7z") {
                appPrefs.value.sevenZipCompressionLevel
            } else {
                appPrefs.value.zipCompressionLevel
            }
            try {
                archiveManager.compressFiles(
                    sources = selected,
                    destArchivePath = targetArchiveFile.absolutePath,
                    format = format,
                    compressionLevel = level,
                    password = password,
                    sevenZipMethodName = appPrefs.value.sevenZipMethod,
                    charsetName = appPrefs.value.defaultCharacterEncoding,
                    deleteAfterCompression = appPrefs.value.deleteAfterCompression,
                    onProgress = { bytesWritten, totalBytes, currentEntry, bytesPerSec ->
                        val frac = if (totalBytes > 0L) (bytesWritten.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else 0f
                        ctx.updateProgress(frac, bytesWritten, totalBytes, currentEntry, bytesPerSec)
                    },
                    checkCancel = { ctx.checkPauseOrCancel() },
                )
                if (appPrefs.value.deleteAfterCompression) {
                    runCatching { database.deleteEntriesByPaths(selected) }
                }
                cacheEngine.invalidateDirectory(destDir)
                cacheEngine.invalidateDirectory(currentBrowsePath())
                onRefreshHomeLists()
                onRefreshDirectory(currentBrowsePath())
                onEmitSnackbar(str(DesignR.string.msg_compress_done, arrayOf(cleanName)))
            } catch (ce: CancellationException) {
                cacheEngine.invalidateDirectory(destDir)
                onRefreshDirectory(currentBrowsePath())
                onEmitSnackbar(str(DesignR.string.msg_compress_cancelled, emptyArray()))
                throw ce
            } catch (t: Throwable) {
                onEmitSnackbar(t.message ?: str(DesignR.string.msg_compress_failed, emptyArray()))
                throw t
            }
        }
    }

    fun extractArchive(
        archivePath: String,
        destDir: String,
        password: String? = archivePasswordsByPath[archivePath],
    ) {
        val archiveFile = File(archivePath)
        orchestrator.submit(
            title = str(DesignR.string.task_extracting, arrayOf(archiveFile.name)),
            subtitle = destDir,
            group = TaskGroup.ARCHIVE_OPERATION,
            priority = TaskPriority.USER_MUTATION,
            totalItems = 100L,
        ) { ctx ->
            try {
                archiveManager.extractArchive(
                    archivePath = archivePath,
                    destDirPath = destDir,
                    password = password,
                    charsetName = appPrefs.value.defaultCharacterEncoding,
                    onProgress = { bytesExtracted, totalBytes, currentEntry, bytesPerSec ->
                        val frac = if (totalBytes > 0L) (bytesExtracted.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else 0f
                        ctx.updateProgress(frac, bytesExtracted, totalBytes, currentEntry, bytesPerSec)
                    },
                    checkCancel = { ctx.checkPauseOrCancel() },
                )
                cacheEngine.invalidateDirectory(destDir)
                onRefreshHomeLists()
                onRefreshDirectory(currentBrowsePath())
                onEmitSnackbar(str(DesignR.string.msg_extract_done, arrayOf(archiveFile.name)))
            } catch (_: ArchivePasswordRequiredException) {
                onUpdateOverlay {
                    it.copy(
                        pendingPasswordArchivePath = archivePath,
                        pendingPasswordAction = "EXTRACT:$destDir",
                    )
                }
            } catch (ce: CancellationException) {
                cacheEngine.invalidateDirectory(destDir)
                onRefreshDirectory(currentBrowsePath())
                onEmitSnackbar(str(DesignR.string.msg_extract_cancelled, emptyArray()))
                throw ce
            } catch (t: Throwable) {
                onEmitSnackbar(t.message ?: str(DesignR.string.msg_extract_failed, emptyArray()))
                throw t
            }
        }
    }

    fun browseArchiveContents(
        entry: FileEntry,
        password: String? = archivePasswordsByPath[entry.path],
    ) {
        scope.launch(Dispatchers.IO) {
            onUpdateViewer(ArchiveViewerUiState(archivePath = entry.path, isLoading = true))
            onUpdateOverlay { it.copy(isArchiveViewerOpen = true) }
            try {
                val entries = archiveIsolationClient.listArchiveEntries(
                    archivePath = entry.path,
                    password = password,
                    charsetName = appPrefs.value.defaultCharacterEncoding,
                )
                val listing = withContext(Dispatchers.Default) {
                    ArchiveTreeIndexer.build(entry.path, entries)
                }
                onUpdateViewer(
                    ArchiveViewerUiState(
                        archivePath = entry.path,
                        listing = listing,
                        isLoading = false,
                    )
                )
            } catch (_: ArchivePasswordRequiredException) {
                onUpdateViewer(null)
                onUpdateOverlay {
                    it.copy(
                        isArchiveViewerOpen = false,
                        pendingPasswordArchivePath = entry.path,
                        pendingPasswordAction = "BROWSE",
                    )
                }
            } catch (t: Throwable) {
                onUpdateViewer(null)
                onUpdateOverlay { it.copy(isArchiveViewerOpen = false) }
                onEmitSnackbar(t.message ?: str(DesignR.string.msg_archive_open_failed, emptyArray()))
            }
        }
    }

    fun openArchiveEntry(
        archivePath: String,
        entry: ArchiveEntry,
        password: String? = archivePasswordsByPath[archivePath],
    ) {
        scope.launch(Dispatchers.IO) {
            try {
                val extracted = archiveIsolationClient.extractSingleEntry(
                    archivePath = archivePath,
                    entryPath = entry.path,
                    password = password,
                    charsetName = appPrefs.value.defaultCharacterEncoding,
                )
                if (extracted != null && extracted.exists()) {
                    val ext = FileClassifier.extractExtension(extracted.name, extracted.isDirectory)
                    val (category, mimeType) = FileClassifier.classifyAndMimeNormalized(ext, extracted.isDirectory)
                    val fakeEntry = FileEntry(
                        volumeId = "cache",
                        parentPath = extracted.parent ?: "",
                        name = extracted.name,
                        path = extracted.absolutePath,
                        extension = ext,
                        sizeBytes = extracted.length(),
                        modifiedAtMillis = extracted.lastModified(),
                        isDirectory = extracted.isDirectory,
                        isHidden = false,
                        category = category,
                        mimeType = mimeType,
                    )
                    onOpenExtractedFile(fakeEntry)
                } else {
                    onEmitSnackbar(str(DesignR.string.msg_archive_open_failed, emptyArray()))
                }
            } catch (_: ArchivePasswordRequiredException) {
                onUpdateOverlay {
                    it.copy(
                        pendingPasswordArchivePath = archivePath,
                        pendingPasswordAction = "OPEN_ENTRY:${entry.path}",
                    )
                }
            } catch (t: Throwable) {
                onEmitSnackbar(t.message ?: str(DesignR.string.msg_archive_open_failed, emptyArray()))
            }
        }
    }

    fun submitArchivePassword(password: String) {
        val overlay = getCurrentOverlay()
        val archPath = overlay.pendingPasswordArchivePath ?: return
        val action = overlay.pendingPasswordAction.orEmpty()
        archivePasswordsByPath[archPath] = password
        onUpdateOverlay {
            it.copy(pendingPasswordArchivePath = null, pendingPasswordAction = null)
        }
        when {
            action.startsWith("EXTRACT:") -> {
                val destDir = action.removePrefix("EXTRACT:")
                extractArchive(archPath, destDir, password)
            }
            action.startsWith("OPEN_ENTRY:") -> {
                val entryPath = action.removePrefix("OPEN_ENTRY:")
                openArchiveEntry(
                    archivePath = archPath,
                    entry = ArchiveEntry(
                        name = entryPath.substringAfterLast('/'),
                        path = entryPath,
                        sizeBytes = 0L,
                        compressedSizeBytes = 0L,
                        modifiedAtMillis = 0L,
                        isDirectory = false,
                    ),
                    password = password,
                )
            }
            else -> {
                val file = File(archPath)
                val ext = FileClassifier.extractExtension(file.name, false)
                browseArchiveContents(
                    FileEntry(
                        volumeId = "internal",
                        parentPath = file.parent ?: "/",
                        name = file.name,
                        path = archPath,
                        extension = ext,
                        sizeBytes = file.length(),
                        modifiedAtMillis = file.lastModified(),
                        isDirectory = false,
                        isHidden = false,
                        category = FileCategory.ARCHIVES,
                        mimeType = "application/zip",
                    ),
                    password = password,
                )
            }
        }
    }

    fun dismissArchivePasswordPrompt() {
        onUpdateOverlay { it.copy(pendingPasswordArchivePath = null, pendingPasswordAction = null) }
    }

    fun extractAllFromArchive(archivePath: String) {
        val destDir = currentBrowsePath()
        dismissArchiveViewer()
        extractArchive(archivePath, destDir)
    }

    fun dismissArchiveViewer() {
        onUpdateViewer(null)
        onUpdateOverlay { it.copy(isArchiveViewerOpen = false) }
    }

    private suspend fun reloadActiveArchiveViewerIfOpen(archivePath: String, password: String?) {
        if (getCurrentViewer()?.archivePath != archivePath) return
        runCatching {
            val entries = archiveIsolationClient.listArchiveEntries(
                archivePath = archivePath,
                password = password,
                charsetName = appPrefs.value.defaultCharacterEncoding,
            )
            val listing = withContext(Dispatchers.Default) {
                ArchiveTreeIndexer.build(archivePath, entries)
            }
            if (getCurrentViewer()?.archivePath == archivePath) {
                onUpdateViewer(
                    ArchiveViewerUiState(
                        archivePath = archivePath,
                        listing = listing,
                        isLoading = false,
                    )
                )
            }
        }
    }

    fun extractSelectedFromArchive(
        archivePath: String,
        selectedPaths: List<String>,
        stripPrefix: String,
        destDir: String,
        removeAfterExtract: Boolean,
        password: String? = archivePasswordsByPath[archivePath],
    ) {
        if (selectedPaths.isEmpty()) return
        val archiveFile = File(archivePath)
        orchestrator.submit(
            title = str(DesignR.string.task_extracting, arrayOf(archiveFile.name)),
            subtitle = destDir,
            group = TaskGroup.ARCHIVE_OPERATION,
            priority = TaskPriority.USER_MUTATION,
            totalItems = selectedPaths.size.toLong(),
        ) { ctx ->
            try {
                archiveManager.extractSelectedEntries(
                    archivePath = archivePath,
                    selectedEntryPaths = selectedPaths,
                    destDirPath = destDir,
                    stripPrefix = stripPrefix,
                    removeFromZipAfterExtract = removeAfterExtract,
                    password = password,
                    charsetName = appPrefs.value.defaultCharacterEncoding,
                    onProgress = { done, total, currentName, bytesPerSec ->
                        val frac = if (total > 0L) (done.toFloat() / total.toFloat()).coerceIn(0f, 1f) else 0f
                        ctx.updateProgress(frac, done, total, currentName, bytesPerSec)
                    },
                    checkCancel = { ctx.checkPauseOrCancel() },
                )
                if (removeAfterExtract) {
                    reloadActiveArchiveViewerIfOpen(archivePath, password)
                }
                cacheEngine.invalidateDirectory(destDir)
                archiveFile.parent?.let { cacheEngine.invalidateDirectory(it) }
                onRefreshDirectory(currentBrowsePath())
                onEmitSnackbar(
                    if (removeAfterExtract) str(DesignR.string.msg_zip_updated, emptyArray())
                    else str(DesignR.string.msg_extract_done, arrayOf(archiveFile.name))
                )
            } catch (_: ArchivePasswordRequiredException) {
                onUpdateOverlay {
                    it.copy(pendingPasswordArchivePath = archivePath, pendingPasswordAction = "BROWSE")
                }
            } catch (t: Throwable) {
                if (t is CancellationException) throw t
                onEmitSnackbar(str(DesignR.string.msg_zip_op_failed, arrayOf(t.message.orEmpty())))
            }
        }
    }

    fun deleteZipEntries(
        archivePath: String,
        selectedPaths: List<String>,
        password: String? = archivePasswordsByPath[archivePath],
    ) {
        if (selectedPaths.isEmpty()) return
        val archiveFile = File(archivePath)
        orchestrator.submit(
            title = archiveFile.name,
            subtitle = str(DesignR.string.zip_action_delete_entries, emptyArray()),
            group = TaskGroup.ARCHIVE_OPERATION,
            priority = TaskPriority.USER_MUTATION,
            totalItems = selectedPaths.size.toLong(),
        ) {
            try {
                archiveManager.deleteZipEntries(
                    archivePath = archivePath,
                    entryPaths = selectedPaths,
                    password = password,
                    charsetName = appPrefs.value.defaultCharacterEncoding,
                )
                reloadActiveArchiveViewerIfOpen(archivePath, password)
                archiveFile.parent?.let { cacheEngine.invalidateDirectory(it) }
                onRefreshDirectory(currentBrowsePath())
                onEmitSnackbar(str(DesignR.string.msg_zip_updated, emptyArray()))
            } catch (_: ArchivePasswordRequiredException) {
                onUpdateOverlay {
                    it.copy(pendingPasswordArchivePath = archivePath, pendingPasswordAction = "BROWSE")
                }
            } catch (t: Throwable) {
                if (t is CancellationException) throw t
                onEmitSnackbar(str(DesignR.string.msg_zip_op_failed, arrayOf(t.message.orEmpty())))
            }
        }
    }

    fun copyOrMoveInsideZip(
        archivePath: String,
        selectedPaths: List<String>,
        sourceSubPath: String,
        targetFolderInZip: String,
        isMove: Boolean,
        password: String? = archivePasswordsByPath[archivePath],
    ) {
        if (selectedPaths.isEmpty()) return
        val archiveFile = File(archivePath)
        orchestrator.submit(
            title = archiveFile.name,
            subtitle = if (isMove) str(DesignR.string.zip_action_move_inside, emptyArray())
            else str(DesignR.string.zip_action_copy_inside, emptyArray()),
            group = TaskGroup.ARCHIVE_OPERATION,
            priority = TaskPriority.USER_MUTATION,
            totalItems = selectedPaths.size.toLong(),
        ) { ctx ->
            try {
                archiveManager.copyOrMoveZipEntriesInside(
                    archivePath = archivePath,
                    selectedEntryPaths = selectedPaths,
                    sourceParentSubPath = sourceSubPath,
                    targetFolderInZip = targetFolderInZip,
                    isMove = isMove,
                    password = password,
                    charsetName = appPrefs.value.defaultCharacterEncoding,
                    onProgress = { done, total, currentName, bytesPerSec ->
                        val frac = if (total > 0L) (done.toFloat() / total.toFloat()).coerceIn(0f, 1f) else 0f
                        ctx.updateProgress(frac, done, total, currentName, bytesPerSec)
                    },
                    checkCancel = { ctx.checkPauseOrCancel() },
                )
                reloadActiveArchiveViewerIfOpen(archivePath, password)
                archiveFile.parent?.let { cacheEngine.invalidateDirectory(it) }
                onRefreshDirectory(currentBrowsePath())
                onEmitSnackbar(str(DesignR.string.msg_zip_updated, emptyArray()))
            } catch (_: ArchivePasswordRequiredException) {
                onUpdateOverlay {
                    it.copy(pendingPasswordArchivePath = archivePath, pendingPasswordAction = "BROWSE")
                }
            } catch (t: Throwable) {
                if (t is CancellationException) throw t
                onEmitSnackbar(str(DesignR.string.msg_zip_op_failed, arrayOf(t.message.orEmpty())))
            }
        }
    }

    fun pasteClipboardIntoZip(
        archivePath: String,
        clipPaths: List<String>,
        clipSourceDir: String,
        clipIsMove: Boolean,
        targetFolderInZip: String,
        password: String? = archivePasswordsByPath[archivePath],
    ) {
        if (clipPaths.isEmpty()) return
        val archiveFile = File(archivePath)
        orchestrator.submit(
            title = archiveFile.name,
            subtitle = str(DesignR.string.zip_action_paste_clipboard, arrayOf(clipPaths.size)),
            group = TaskGroup.ARCHIVE_OPERATION,
            priority = TaskPriority.USER_MUTATION,
            totalItems = clipPaths.size.toLong(),
        ) { ctx ->
            try {
                archiveManager.addFilesToZip(
                    archivePath = archivePath,
                    sourcePaths = clipPaths,
                    targetFolderInZip = targetFolderInZip,
                    password = password,
                    charsetName = appPrefs.value.defaultCharacterEncoding,
                    onProgress = { done, total, currentName, bytesPerSec ->
                        val frac = if (total > 0L) (done.toFloat() / total.toFloat()).coerceIn(0f, 1f) else 0f
                        ctx.updateProgress(frac, done, total, currentName, bytesPerSec)
                    },
                    checkCancel = { ctx.checkPauseOrCancel() },
                )
                if (clipIsMove) {
                    clipPaths.forEach { runCatching { fileOps.permanentlyDelete(it) } }
                    runCatching { database.deleteEntriesByPaths(clipPaths) }
                    cacheEngine.invalidateDirectory(clipSourceDir)
                }
                reloadActiveArchiveViewerIfOpen(archivePath, password)
                archiveFile.parent?.let { cacheEngine.invalidateDirectory(it) }
                onRefreshDirectory(currentBrowsePath())
                onEmitSnackbar(str(DesignR.string.msg_zip_updated, emptyArray()))
            } catch (_: ArchivePasswordRequiredException) {
                onUpdateOverlay {
                    it.copy(pendingPasswordArchivePath = archivePath, pendingPasswordAction = "BROWSE")
                }
            } catch (t: Throwable) {
                if (t is CancellationException) throw t
                onEmitSnackbar(str(DesignR.string.msg_zip_op_failed, arrayOf(t.message.orEmpty())))
            }
        }
    }
}
