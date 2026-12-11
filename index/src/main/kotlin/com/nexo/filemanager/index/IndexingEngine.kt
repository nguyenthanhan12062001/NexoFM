package com.nexo.filemanager.index

import android.content.Context
import android.os.Build
import android.os.FileObserver
import android.provider.MediaStore
import com.nexo.filemanager.core.format.FileClassifier
import com.nexo.filemanager.core.model.FileEntry
import com.nexo.filemanager.core.model.IndexProgress
import com.nexo.filemanager.core.model.StorageSourceType
import com.nexo.filemanager.core.model.StorageVolumeInfo
import com.nexo.filemanager.fileaccess.FileAccessGateway
import com.nexo.filemanager.nativecore.NativeCore
import com.nexo.filemanager.nativecore.ScannedTreeDirBlock
import com.nexo.filemanager.orchestrator.CentralTaskOrchestrator
import com.nexo.filemanager.orchestrator.TaskGroup
import com.nexo.filemanager.orchestrator.TaskPriority
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.yield
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

/**
 * High-throughput background indexing engine combining:
 * - Bulk SQLite FTS5 trigger/index deferral on initial & rebuild scans
 * - Optional MediaStore pre-warm for sub-second initial visibility of primary storage files
 * - Producer-consumer Channel pipeline fed by C++ multi-threaded fstatat tree scanner
 * - Folder mtime caching + stale-file pruning on incremental rescans
 * - Active-directory FileObserver for instant incremental invalidation
 */
class IndexingEngine(
    private val database: NexoIndexDatabase,
    @Suppress("unused") private val gateway: FileAccessGateway,
    private val cache: CacheEngine,
    private val orchestrator: CentralTaskOrchestrator,
    private val context: Context? = null,
) {
    companion object {
        private const val SQLITE_BATCH_TARGET = 5_000
        private const val DIR_MTIME_BATCH_TARGET = 500
        private const val UI_EMIT_INTERVAL_MS = 100L
    }

    private val _progress = MutableStateFlow(IndexProgress())
    val progress: StateFlow<IndexProgress> = _progress.asStateFlow()

    private val scanGeneration = AtomicLong(0L)
    private val activeTaskLock = Any()
    @Volatile
    private var activeTaskId: String? = null
    private var activeObserver: FileObserver? = null
    @Volatile
    private var watchedDirPath: String? = null
    @Volatile
    private var watchCallback: (() -> Unit)? = null
    private val watcherScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var watcherDebounceJob: Job? = null

    suspend fun refreshProgressFromDb() {
        val count = database.countTotalIndexedEntries()
        val lastCompleted = database.getIndexCheckpoint("last_completed_at")?.toLongOrNull() ?: 0L
        _progress.update { current ->
            if (current.isScanning) {
                current
            } else {
                current.copy(
                    indexedCount = count,
                    lastCompletedAtMillis = lastCompleted,
                    isComplete = count > 0L,
                )
            }
        }
    }

    fun startBackgroundIndex(
        volumes: List<StorageVolumeInfo>,
        rebuild: Boolean = false,
        taskTitle: String? = null,
        ignoreMtimeCache: Boolean = false,
    ) {
        val myGen = scanGeneration.incrementAndGet()
        val prevTaskId = synchronized(activeTaskLock) {
            val prev = activeTaskId
            activeTaskId = null
            prev
        }
        prevTaskId?.let { orchestrator.cancel(it) }

        _progress.update { current ->
            current.copy(
                isScanning = true,
                isPaused = false,
                isComplete = false,
                indexedCount = if (rebuild) 0L else current.indexedCount,
                currentPath = "",
            )
        }

        val taskFinished = AtomicBoolean(false)
        val taskId = orchestrator.submit(
            title = taskTitle ?: if (rebuild) "Rebuilding File Index" else "Indexing Storage",
            group = TaskGroup.INDEXING,
            priority = TaskPriority.BACKGROUND_INDEX,
            coalesceKey = "global_index_scan",
        ) { execCtx ->
            var completedCleanly = false
            try {
                if (rebuild) {
                    database.clearAllIndexData(keepBulkModePrepared = true)
                    cache.clearAll()
                }
                val excluded = database.getExcludedPaths()
                val initialCount = if (rebuild) 0L else database.countTotalIndexedEntries()
                val useBulkMode = rebuild || initialCount == 0L

                var prewarmedCount = 0L
                var treeScannedCount = 0L
                var lastUiEmitTime = 0L

                fun displayCount(): Long = if (initialCount == 0L) {
                    maxOf(prewarmedCount, treeScannedCount)
                } else {
                    initialCount + treeScannedCount
                }

                if (useBulkMode) {
                    database.beginBulkIndex()
                }

                try {
                    // Fast-path: pre-warm primary internal storage from OS MediaStore when index starts empty
                    if (initialCount == 0L && context != null) {
                        val primaryVol = volumes.firstOrNull {
                            it.isAvailable &&
                                it.type == StorageSourceType.INTERNAL &&
                                !it.rootPath.startsWith("content://")
                        }
                        if (primaryVol != null) {
                            val prewarmed = prewarmFromMediaStore(
                                appContext = context,
                                volume = primaryVol,
                                excluded = excluded,
                                onBatchCommitted = { delta, samplePath ->
                                    prewarmedCount += delta
                                    if (scanGeneration.get() == myGen) {
                                        val now = System.currentTimeMillis()
                                        if (now - lastUiEmitTime >= UI_EMIT_INTERVAL_MS) {
                                            lastUiEmitTime = now
                                            emitScanProgress(displayCount(), samplePath, execCtx)
                                        }
                                    }
                                },
                                checkPauseOrCancel = { execCtx.checkPauseOrCancel() },
                            )
                            if (prewarmed > 0L && scanGeneration.get() == myGen) {
                                emitScanProgress(displayCount(), primaryVol.rootPath, execCtx)
                            }
                        }
                    }

                    // Deep multi-threaded C++ / parallel JVM tree crawl per volume
                    for (vol in volumes) {
                        if (!vol.isAvailable || vol.rootPath.startsWith("content://")) continue
                        execCtx.checkPauseOrCancel()

                        val knownDirMtimes = if (useBulkMode || ignoreMtimeCache) {
                            emptyMap()
                        } else {
                            database.getAllDirMtimes(vol.id)
                        }

                        val chunkChannel = Channel<List<ScannedTreeDirBlock>>(capacity = 4)
                        val entriesBatch = ArrayList<FileEntry>(SQLITE_BATCH_TARGET)
                        val dirMtimesBatch = ArrayList<Pair<String, Long>>(DIR_MTIME_BATCH_TARGET)
                        val pruneDirsBatch = ArrayList<Pair<String, Set<String>>>(128)
                        var latestDirPath = vol.rootPath

                        val effectiveExcluded = (excluded + listOf(
                            "${vol.rootPath.trimEnd('/')}/DCIM/.thumbnails",
                            "${vol.rootPath.trimEnd('/')}/Pictures/.thumbnails",
                            "${vol.rootPath.trimEnd('/')}/Movies/.thumbnails",
                            "${vol.rootPath.trimEnd('/')}/.NexoTrash",
                        )).distinct()

                        coroutineScope {
                            val producer = launch(Dispatchers.IO) {
                                try {
                                    NativeCore.scanTreeToChannel(
                                        rootPath = vol.rootPath,
                                        includeHidden = true,
                                        skipAndroidDir = true,
                                        excludedPrefixes = effectiveExcluded,
                                        knownDirMtimes = knownDirMtimes,
                                        outChannel = chunkChannel,
                                        onPauseCheck = { execCtx.checkPauseOrCancel() },
                                    )
                                } finally {
                                    chunkChannel.close()
                                }
                            }

                            suspend fun flushBatch(includeCheckpoint: Boolean) {
                                if (entriesBatch.isEmpty() && dirMtimesBatch.isEmpty() && pruneDirsBatch.isEmpty()) {
                                    return
                                }
                                database.upsertScannedBatch(
                                    entries = entriesBatch,
                                    dirMtimes = dirMtimesBatch,
                                    volumeId = vol.id,
                                    pruneDirs = pruneDirsBatch,
                                    checkpointDir = if (includeCheckpoint) latestDirPath else null,
                                )
                                treeScannedCount += entriesBatch.size
                                entriesBatch.clear()
                                dirMtimesBatch.clear()
                                pruneDirsBatch.clear()

                                if (scanGeneration.get() == myGen) {
                                    val now = System.currentTimeMillis()
                                    if (now - lastUiEmitTime >= UI_EMIT_INTERVAL_MS) {
                                        lastUiEmitTime = now
                                        emitScanProgress(displayCount(), latestDirPath, execCtx)
                                    }
                                }
                                yield()
                            }

                            for (blocks in chunkChannel) {
                                execCtx.checkPauseOrCancel()
                                for (block in blocks) {
                                    if (isDefaultExcludedPath(block.parentPath, "") ||
                                        isThumbnailArtifactPath(block.parentPath, "")
                                    ) {
                                        continue
                                    }
                                    val parentBase = block.parentPath.trimEnd('/')
                                    val prefix = if (parentBase.isEmpty()) "/" else "$parentBase/"
                                    latestDirPath = block.parentPath

                                    if (block.dirMtimeMillis > 0L) {
                                        dirMtimesBatch.add(block.parentPath to block.dirMtimeMillis)
                                    }

                                    val prunePaths = if (!useBulkMode && block.isCompleteSingleChunk) {
                                        HashSet<String>(block.entries.size * 2 + 1)
                                    } else null

                                    for (item in block.entries) {
                                        val fullPath = prefix + item.name
                                        prunePaths?.add(fullPath)
                                        if (isDefaultExcludedPath(block.parentPath, item.name) ||
                                            isThumbnailArtifactPath(block.parentPath, item.name)
                                        ) {
                                            continue
                                        }
                                        val isHiddenEffective = item.isHidden || hasHiddenSegment(block.parentPath, vol.rootPath)
                                        val ext = FileClassifier.extractExtension(item.name, item.isDirectory)
                                        val (category, mimeType) = FileClassifier.classifyAndMimeNormalized(ext, item.isDirectory)
                                        entriesBatch.add(
                                            FileEntry(
                                                volumeId = vol.id,
                                                parentPath = block.parentPath,
                                                name = item.name,
                                                path = fullPath,
                                                extension = ext,
                                                sizeBytes = item.sizeBytes,
                                                modifiedAtMillis = item.modifiedAtMillis,
                                                isDirectory = item.isDirectory,
                                                isHidden = isHiddenEffective,
                                                category = category,
                                                mimeType = mimeType,
                                                isSafUri = false,
                                            )
                                        )
                                    }

                                    if (prunePaths != null) {
                                        pruneDirsBatch.add(block.parentPath to prunePaths)
                                    }
                                }

                                @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
                                val shouldFlush = entriesBatch.size >= SQLITE_BATCH_TARGET ||
                                    dirMtimesBatch.size >= DIR_MTIME_BATCH_TARGET ||
                                    (chunkChannel.isEmpty && entriesBatch.isNotEmpty())
                                if (shouldFlush) {
                                    flushBatch(includeCheckpoint = true)
                                }
                            }

                            producer.join()
                            flushBatch(includeCheckpoint = true)
                        }
                    }
                } finally {
                    if (useBulkMode) {
                        val superseded = scanGeneration.get() != myGen
                        withContext(NonCancellable) {
                            runCatching { database.endBulkIndex(rebuildFts = !superseded) }
                        }
                    }
                }

                val completedAt = System.currentTimeMillis()
                database.saveIndexCheckpoint("last_completed_at", completedAt.toString())
                if (!useBulkMode && scanGeneration.get() == myGen) {
                    runCatching { database.compactIfBloated() }
                }
                val finalCount = database.countTotalIndexedEntries()
                completedCleanly = true
                if (scanGeneration.get() == myGen) {
                    _progress.update {
                        it.copy(
                            isScanning = false,
                            isPaused = false,
                            indexedCount = finalCount,
                            currentPath = "",
                            lastCompletedAtMillis = completedAt,
                            isComplete = true,
                        )
                    }
                }
            } finally {
                synchronized(activeTaskLock) {
                    taskFinished.set(true)
                    if (scanGeneration.get() == myGen) {
                        activeTaskId = null
                    }
                }
                if (!completedCleanly && scanGeneration.get() == myGen) {
                    val fallbackCount = withContext(NonCancellable) {
                        runCatching { database.countTotalIndexedEntries() }.getOrNull()
                    }
                    _progress.update {
                        it.copy(
                            isScanning = false,
                            isPaused = false,
                            indexedCount = fallbackCount ?: it.indexedCount,
                            currentPath = "",
                        )
                    }
                }
            }
        }
        synchronized(activeTaskLock) {
            if (scanGeneration.get() == myGen && !taskFinished.get()) {
                activeTaskId = taskId
            }
        }
    }

    private fun emitScanProgress(
        totalIndexed: Long,
        dirPath: String,
        execCtx: com.nexo.filemanager.orchestrator.TaskExecutionContext,
    ) {
        _progress.update {
            it.copy(
                indexedCount = totalIndexed,
                currentPath = dirPath,
                isScanning = true,
                isPaused = false,
            )
        }
        execCtx.updateProgress(
            progress = 0.5f,
            processedItems = totalIndexed,
            subtitle = dirPath,
        )
    }

    private suspend fun prewarmFromMediaStore(
        appContext: Context,
        volume: StorageVolumeInfo,
        excluded: List<String>,
        onBatchCommitted: (Int, String) -> Unit,
        checkPauseOrCancel: suspend () -> Unit,
    ): Long {
        val rootPrefix = volume.rootPath.trimEnd('/') + "/"
        val androidScopedPrefix = rootPrefix + "Android/"
        var prewarmedCount = 0L

        runCatching {
            val uri = MediaStore.Files.getContentUri("external")
            @Suppress("DEPRECATION")
            val projection = arrayOf(
                MediaStore.Files.FileColumns.DATA,
                MediaStore.Files.FileColumns.SIZE,
                MediaStore.Files.FileColumns.DATE_MODIFIED,
                MediaStore.Files.FileColumns.MIME_TYPE,
            )
            val batch = ArrayList<FileEntry>(SQLITE_BATCH_TARGET)
            @Suppress("DEPRECATION")
            appContext.contentResolver.query(uri, projection, null, null, null)?.use { cursor ->
                val dataIdx = cursor.getColumnIndex(MediaStore.Files.FileColumns.DATA)
                val sizeIdx = cursor.getColumnIndex(MediaStore.Files.FileColumns.SIZE)
                val modIdx = cursor.getColumnIndex(MediaStore.Files.FileColumns.DATE_MODIFIED)
                val mimeIdx = cursor.getColumnIndex(MediaStore.Files.FileColumns.MIME_TYPE)
                if (dataIdx < 0) return@use

                while (cursor.moveToNext()) {
                    checkPauseOrCancel()
                    val fullPath = cursor.getString(dataIdx) ?: continue
                    if (!fullPath.startsWith(rootPrefix) || fullPath.startsWith(androidScopedPrefix)) continue
                    if (excluded.any { fullPath.startsWith(it) }) continue

                    val size = if (sizeIdx >= 0) cursor.getLong(sizeIdx) else 0L
                    val rawMime = if (mimeIdx >= 0) cursor.getString(mimeIdx) else null
                    // Skip 0-byte untyped rows that may represent folders in MediaStore
                    if (size <= 0L && rawMime.isNullOrBlank()) continue

                    val lastSlash = fullPath.lastIndexOf('/')
                    if (lastSlash <= 0 || lastSlash >= fullPath.length - 1) continue
                    val parentPath = fullPath.substring(0, lastSlash)
                    val name = fullPath.substring(lastSlash + 1)
                    if (isDefaultExcludedPath(parentPath, name) ||
                        isThumbnailArtifactPath(parentPath, name)
                    ) continue
                    val mtimeMillis = if (modIdx >= 0) cursor.getLong(modIdx) * 1000L else 0L
                    val ext = FileClassifier.extractExtension(name, isDirectory = false)
                    val (category, guessedMime) = FileClassifier.classifyAndMimeNormalized(ext, isDirectory = false)

                    val isHiddenEffective = name.startsWith(".") || hasHiddenSegment(parentPath, volume.rootPath)
                    batch.add(
                        FileEntry(
                            volumeId = volume.id,
                            parentPath = parentPath,
                            name = name,
                            path = fullPath,
                            extension = ext,
                            sizeBytes = size,
                            modifiedAtMillis = mtimeMillis,
                            isDirectory = false,
                            isHidden = isHiddenEffective,
                            category = category,
                            mimeType = rawMime?.takeIf { it.isNotBlank() } ?: guessedMime,
                            isSafUri = false,
                        )
                    )

                    if (batch.size >= SQLITE_BATCH_TARGET) {
                        val sizeNow = batch.size
                        database.upsertEntriesBatch(batch)
                        prewarmedCount += sizeNow
                        batch.clear()
                        onBatchCommitted(sizeNow, parentPath)
                        yield()
                    }
                }
            }

            if (batch.isNotEmpty()) {
                val sizeNow = batch.size
                val lastParent = batch.last().parentPath
                database.upsertEntriesBatch(batch)
                prewarmedCount += sizeNow
                batch.clear()
                onBatchCommitted(sizeNow, lastParent)
            }
        }
        return prewarmedCount
    }

    fun pauseIndex() {
        activeTaskId?.let { orchestrator.pause(it) }
        _progress.update { it.copy(isPaused = true) }
    }

    fun resumeIndex() {
        activeTaskId?.let { orchestrator.resume(it) }
        _progress.update { it.copy(isPaused = false) }
    }

    fun watchActiveDirectory(dirPath: String, onChanged: () -> Unit) {
        watchCallback = onChanged
        if (dirPath.startsWith("content://") || !File(dirPath).isDirectory) {
            stopWatching()
            return
        }
        if (watchedDirPath == dirPath && activeObserver != null) {
            return
        }

        stopWatching()
        watchCallback = onChanged
        watchedDirPath = dirPath

        val mask = FileObserver.CREATE or FileObserver.DELETE or
            FileObserver.MOVED_FROM or FileObserver.MOVED_TO or
            FileObserver.CLOSE_WRITE or FileObserver.MODIFY or
            FileObserver.DELETE_SELF or FileObserver.MOVE_SELF

        val handleEvent: (Int, String?) -> Unit = { event, path ->
            val relevant = (event and mask) != 0
            val selfEvent = (event and (FileObserver.DELETE_SELF or FileObserver.MOVE_SELF)) != 0
            if (relevant && (path != null || selfEvent)) {
                cache.invalidateDirectory(dirPath, invalidateSearch = false)
                watcherDebounceJob?.cancel()
                watcherDebounceJob = watcherScope.launch {
                    delay(180L)
                    watchCallback?.invoke()
                }
            }
        }

        val observer = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            object : FileObserver(File(dirPath), mask) {
                override fun onEvent(event: Int, path: String?) {
                    handleEvent(event, path)
                }
            }
        } else {
            @Suppress("DEPRECATION")
            object : FileObserver(dirPath, mask) {
                override fun onEvent(event: Int, path: String?) {
                    handleEvent(event, path)
                }
            }
        }

        runCatching {
            observer.startWatching()
            activeObserver = observer
        }
    }

    fun stopWatching() {
        watcherDebounceJob?.cancel()
        watcherDebounceJob = null
        activeObserver?.stopWatching()
        activeObserver = null
        watchedDirPath = null
    }

    private fun hasHiddenSegment(parentPath: String, volumeRoot: String): Boolean {
        val cleanRoot = volumeRoot.trimEnd('/')
        val relative = if (parentPath.startsWith(cleanRoot)) {
            parentPath.removePrefix(cleanRoot)
        } else {
            parentPath
        }
        return relative.split('/').any { it.startsWith('.') }
    }

    private fun isDefaultExcludedPath(parentPath: String, name: String): Boolean {
        val segments = parentPath.split('/').filter { it.isNotEmpty() }
        if (name.isNotEmpty()) {
            val lowerName = name.lowercase()
            if (lowerName == ".git" ||
                lowerName == "node_modules" ||
                lowerName == ".cache" ||
                lowerName == ".gradle" ||
                lowerName == "__pycache__" ||
                lowerName == ".nexotrash"
            ) {
                return true
            }
            if (lowerName == "cache" && segments.size >= 3 &&
                segments[segments.size - 3].equals("Android", ignoreCase = true) &&
                segments[segments.size - 2].equals("media", ignoreCase = true)
            ) {
                return true
            }
        }
        for (i in segments.indices) {
            val seg = segments[i].lowercase()
            if (seg == ".git" ||
                seg == "node_modules" ||
                seg == ".cache" ||
                seg == ".gradle" ||
                seg == "__pycache__" ||
                seg == ".nexotrash"
            ) {
                return true
            }
            if (seg == "cache" && i >= 2 &&
                segments[i - 2].equals("Android", ignoreCase = true) &&
                segments[i - 1].equals("media", ignoreCase = true)
            ) {
                return true
            }
        }
        return false
    }

    private fun isThumbnailArtifactPath(parentPath: String, name: String): Boolean {
        val lowerParent = parentPath.lowercase()
        val lowerName = name.lowercase()
        val segments = lowerParent.split('/').filter { it.isNotEmpty() }
        val hasThumbDir = segments.any { seg ->
            seg == ".thumbnails" ||
                seg == ".thumbs" ||
                seg == "thumbnails" ||
                seg == "thumbcache" ||
                seg.startsWith(".thumb") ||
                seg.contains("video_thumb") ||
                seg.contains("videothumb") ||
                (seg.startsWith(".") && (seg.contains("thumb") || seg.contains("cache")))
        }
        return hasThumbDir ||
            lowerParent.contains("/.thumbnails") ||
            lowerParent.contains("/thumbnails/.cache") ||
            lowerParent.contains("/.cache/") ||
            lowerName.startsWith(".thumb") ||
            lowerName.startsWith("thumbdata") ||
            lowerName == ".nomedia"
    }
}
