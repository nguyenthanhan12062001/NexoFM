package com.nexo.filemanager.fileaccess

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.Settings
import androidx.core.content.FileProvider
import com.nexo.filemanager.core.model.FileEntry
import com.nexo.filemanager.nativecore.NativeCore
import com.nexo.filemanager.orchestrator.FileErrorResolution
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.concurrent.atomic.AtomicLong

data class FileOpOutcome(
    val succeededPaths: List<String>,
    val createdDestPaths: List<String>,
    val skippedPaths: List<String>,
    val failedErrors: Map<String, String>,
)

data class TrashMoveOutcome(
    val trashedPairs: List<Pair<String, String>> = emptyList(),
    val permanentlyDeletedPaths: List<String> = emptyList(),
    val failedErrors: Map<String, String> = emptyMap(),
) {
    val totalSucceededCount: Int get() = trashedPairs.size + permanentlyDeletedPaths.size
    val allSucceededPaths: List<String> get() = trashedPairs.map { it.first } + permanentlyDeletedPaths
}

/**
 * Executes copy, move, rename, mkdir, trash-move, restore, permanent delete,
 * and FileProvider sharing/APK install intents safely with conflict resolution,
 * optional post-copy hash verification, and Shizuku fallback for restricted paths.
 */
class FileOperationsExecutor(
    private val context: Context,
    private val shizukuManager: ShizukuManager? = null,
    private val isShizukuEnabled: () -> Boolean = { false },
    private val volumeRootsProvider: (() -> List<String>)? = null,
) {

    private val storageRegistry by lazy { StorageSourceRegistry(context) }

    val trashRootDir: File
        get() = File(context.filesDir, ".nexo_trash").apply { mkdirs() }

    val externalTrashRootDir: File?
        get() = context.getExternalFilesDir(".nexo_trash")?.apply { mkdirs() }

    private fun discoverLocalVolumeRoots(): List<String> {
        val roots = linkedSetOf<String>()
        volumeRootsProvider?.invoke()?.forEach { raw ->
            if (raw.startsWith("/")) roots.add(raw.trimEnd('/').ifEmpty { "/" })
        }
        runCatching {
            storageRegistry.discoverVolumes().forEach { vol ->
                if (!vol.rootPath.startsWith("content://") && vol.rootPath.startsWith("/")) {
                    roots.add(vol.rootPath.trimEnd('/').ifEmpty { "/" })
                }
            }
        }
        runCatching {
            android.os.Environment.getExternalStorageDirectory()?.absolutePath?.let { p ->
                roots.add(p.trimEnd('/').ifEmpty { "/" })
            }
        }
        runCatching {
            context.getExternalFilesDirs(null).filterNotNull().forEach { appDir ->
                val marker = "/Android/data/"
                val rootPath = appDir.absolutePath.substringBefore(marker, "")
                if (rootPath.startsWith("/")) {
                    roots.add(rootPath.trimEnd('/').ifEmpty { "/" })
                }
            }
        }
        roots.add("/storage/emulated/0")
        return roots.sortedByDescending { it.length }
    }

    internal fun sharedTrashDirFor(sourcePath: String): File? {
        if (sourcePath.startsWith("content://") || !sourcePath.startsWith("/")) return null
        val normalizedSrc = sourcePath.trimEnd('/').ifEmpty { "/" }
        val matchedRoot = discoverLocalVolumeRoots().firstOrNull { root ->
            val prefix = if (root == "/") "/" else "$root/"
            normalizedSrc == root || normalizedSrc.startsWith(prefix)
        } ?: return null

        val rootDir = File(matchedRoot)
        if (!rootDir.exists() || !rootDir.canWrite()) return null
        val trashDir = File(rootDir, ".NexoTrash")
        if (!trashDir.exists() && !trashDir.mkdirs()) return null
        if (!trashDir.canWrite()) return null
        val nomedia = File(trashDir, ".nomedia")
        if (!nomedia.exists()) {
            runCatching { nomedia.createNewFile() }
        }
        return trashDir
    }

    fun allTrashDirectories(): List<File> {
        val dirs = mutableListOf<File>()
        discoverLocalVolumeRoots().forEach { root ->
            File(root, ".NexoTrash").takeIf { it.exists() && it.isDirectory }?.let(dirs::add)
        }
        File(context.filesDir, ".nexo_trash").takeIf { it.exists() && it.isDirectory }?.let(dirs::add)
        runCatching { context.getExternalFilesDirs(".nexo_trash") }
            .getOrDefault(emptyArray())
            .filterNotNull()
            .filter { it.exists() && it.isDirectory }
            .forEach(dirs::add)
        return dirs.distinctBy { it.absolutePath }
    }

    private fun canUseShizuku(): Boolean =
        isShizukuEnabled() && shizukuManager?.state?.value?.isGranted == true

    suspend fun createFolder(parentPath: String, folderName: String): Result<File> = runCatching {
        val target = File(parentPath, folderName.trim())
        if (target.exists()) error("Folder already exists: ${target.name}")
        val created = target.mkdirs()
        if (!created) {
            if (canUseShizuku() && shizukuManager?.mkdirs(target.absolutePath) == true) {
                return@runCatching target
            }
            error("Failed to create folder: ${target.absolutePath}")
        }
        target
    }

    suspend fun rename(sourcePath: String, newName: String): Result<File> = runCatching {
        val src = File(sourcePath)
        val trimmedName = newName.trim()
        if (trimmedName.isEmpty()) error("New name cannot be empty")
        val parent = src.parentFile ?: error("Missing parent directory")
        val dest = File(parent, trimmedName)
        if (!src.exists()) error("Source does not exist")
        if (src.name == dest.name) return@runCatching src

        val isCaseOnlySameFile = src.name.equals(dest.name, ignoreCase = true) &&
            runCatching { src.canonicalFile == dest.canonicalFile }.getOrDefault(false)

        if (dest.exists() && !isCaseOnlySameFile) {
            error("Target name already exists: ${dest.name}")
        }
        if (isCaseOnlySameFile) {
            val intermediate = uniqueTargetFile(parent, ".nexo_case_${System.nanoTime()}_${src.name}")
            if (src.renameTo(intermediate)) {
                if (intermediate.renameTo(dest)) {
                    return@runCatching dest
                }
                intermediate.renameTo(src)
            }
            if (canUseShizuku() && shizukuManager != null) {
                if (shizukuManager.rename(sourcePath, intermediate.absolutePath) &&
                    shizukuManager.rename(intermediate.absolutePath, dest.absolutePath)
                ) {
                    return@runCatching dest
                }
            }
            error("Unable to rename ${src.name}")
        }
        if (src.renameTo(dest)) {
            return@runCatching dest
        }
        if (canUseShizuku() && shizukuManager?.rename(sourcePath, dest.absolutePath) == true) {
            return@runCatching dest
        }
        error("Unable to rename ${src.name}")
    }

    suspend fun copyOrMove(
        sources: List<String>,
        destinationDir: String,
        move: Boolean,
        verifyAfterCopy: Boolean = false,
        onProgress: (processed: Int, total: Int, currentName: String) -> Unit = { _, _, _ -> },
        onByteProgress: ((bytesCopied: Long, totalBytes: Long, bytesPerSecond: Long, currentName: String) -> Unit)? = null,
        onCheckPauseOrCancel: (suspend () -> Unit)? = null,
        onConflictOrError: suspend (path: String, message: String) -> FileErrorResolution = { _, _ ->
            FileErrorResolution.KEEP_BOTH
        },
    ): FileOpOutcome {
        val succeeded = mutableListOf<String>()
        val created = mutableListOf<String>()
        val skipped = mutableListOf<String>()
        val failed = mutableMapOf<String, String>()
        val destFolder = File(destinationDir).apply {
            if (!mkdirs() && !exists() && canUseShizuku()) {
                shizukuManager?.mkdirs(absolutePath)
            }
        }

        val totalBytes = if (onByteProgress != null) computeTotalBytes(sources) else 0L
        val copiedBytes = AtomicLong(0L)
        val startedAtMs = System.currentTimeMillis()
        val lastProgressEmitMs = AtomicLong(0L)

        fun reportBytes(deltaBytes: Long, currentName: String, force: Boolean = false) {
            val cb = onByteProgress ?: return
            val done = if (deltaBytes > 0L) copiedBytes.addAndGet(deltaBytes) else copiedBytes.get()
            val now = System.currentTimeMillis()
            val prev = lastProgressEmitMs.get()
            if (force || now - prev >= PROGRESS_EMIT_INTERVAL_MS) {
                if (force || lastProgressEmitMs.compareAndSet(prev, now)) {
                    val elapsedMs = (now - startedAtMs).coerceAtLeast(1L)
                    val speed = (done * 1_000L) / elapsedMs
                    cb(done, totalBytes, speed, currentName)
                }
            }
        }

        sources.forEachIndexed { index, srcPath ->
            currentCoroutineContext().ensureActive()
            onCheckPauseOrCancel?.invoke()

            val srcFile = File(srcPath)
            onProgress(index, sources.size, srcFile.name)
            reportBytes(0L, srcFile.name, force = true)

            val srcCanon = runCatching { srcFile.canonicalFile }.getOrDefault(srcFile.absoluteFile)
            val destDirCanon = runCatching { destFolder.canonicalFile }.getOrDefault(destFolder.absoluteFile)
            var target = File(destFolder, srcFile.name)
            val initialTargetCanon = runCatching { target.canonicalFile }.getOrDefault(target.absoluteFile)
            val samePath = srcCanon == initialTargetCanon

            if (!samePath && destDirCanon.toPath().startsWith(srcCanon.toPath())) {
                failed[srcPath] = "Cannot ${if (move) "move" else "copy"} a folder into itself or a subfolder"
                return@forEachIndexed
            }

            var stagedOverwriteTarget: File? = null
            if (samePath) {
                if (move) {
                    skipped.add(srcPath)
                    return@forEachIndexed
                }
                target = uniqueTargetFile(destFolder, srcFile.name)
            } else if (target.exists()) {
                val resolution = onConflictOrError(target.absolutePath, "File already exists: ${target.name}")
                when (resolution) {
                    FileErrorResolution.SKIP -> {
                        skipped.add(srcPath)
                        return@forEachIndexed
                    }
                    FileErrorResolution.OVERWRITE -> {
                        stagedOverwriteTarget = File(
                            destFolder,
                            ".nexo_overwrite_${System.nanoTime()}_${target.name}",
                        )
                    }
                    FileErrorResolution.KEEP_BOTH -> {
                        target = uniqueTargetFile(destFolder, srcFile.name)
                    }
                    FileErrorResolution.RETRY -> {
                        // proceed
                    }
                }
            }

            val useShizukuDirectly = canUseShizuku() && (
                ShizukuPathPolicy.isRestrictedScopedPath(srcPath) ||
                    ShizukuPathPolicy.isRestrictedScopedPath(destinationDir) ||
                    !srcFile.canRead() ||
                    !destFolder.canWrite()
                )

            val srcBytes = if (onByteProgress != null && !useShizukuDirectly) computeSingleBytes(srcFile) else 0L
            val writeTarget = stagedOverwriteTarget ?: target

            val opResult = runCatching {
                if (useShizukuDirectly) {
                    val mgr = shizukuManager ?: error("Shizuku unavailable")
                    if (stagedOverwriteTarget != null) {
                        val copied = mgr.copy(srcPath, writeTarget.absolutePath)
                        if (!copied) error("Shizuku operation failed for ${srcFile.name}")
                        swapStagedTarget(writeTarget, target, mgr, useShizuku = true)
                        if (move && !(mgr.delete(srcPath) && !mgr.exists(srcPath))) {
                            error("Copied to destination, but could not remove source: ${srcFile.name}")
                        }
                    } else {
                        val done = if (move) {
                            mgr.rename(srcPath, target.absolutePath) ||
                                (mgr.copy(srcPath, target.absolutePath) && mgr.delete(srcPath))
                        } else {
                            mgr.copy(srcPath, target.absolutePath)
                        }
                        if (!done) error("Shizuku operation failed for ${srcFile.name}")
                    }
                } else {
                    if (!srcFile.exists()) error("Source missing")
                    if (move && stagedOverwriteTarget == null && srcFile.renameTo(target)) {
                        reportBytes(srcBytes, srcFile.name, force = true)
                    } else {
                        val movedStagedViaRename = move && stagedOverwriteTarget != null && srcFile.renameTo(writeTarget)
                        if (movedStagedViaRename) {
                            reportBytes(srcBytes, srcFile.name, force = true)
                            runCatching {
                                swapStagedTarget(writeTarget, target, shizukuManager, useShizuku = false)
                            }.onFailure { swapErr ->
                                runCatching { writeTarget.renameTo(srcFile) }
                                throw swapErr
                            }
                        } else {
                            copyRecursive(
                                source = srcFile,
                                target = writeTarget,
                                onBytesChunk = { delta, name -> reportBytes(delta, name) },
                                onCheckPauseOrCancel = onCheckPauseOrCancel,
                            )
                            if (verifyAfterCopy) {
                                verifyCopiedIntegrityRecursive(srcFile, writeTarget)
                            }
                            if (stagedOverwriteTarget != null) {
                                swapStagedTarget(writeTarget, target, shizukuManager, useShizuku = false)
                            }
                            if (move) {
                                val deleted = srcFile.deleteRecursively() || !srcFile.exists()
                                if (!deleted && canUseShizuku()) {
                                    shizukuManager?.delete(srcPath)
                                }
                                if (srcFile.exists()) {
                                    error("Copied to destination, but could not remove source: ${srcFile.name}")
                                }
                            }
                        }
                    }
                }
            }

            val err = opResult.exceptionOrNull()
            if (err != null) {
                stagedOverwriteTarget?.let { staged ->
                    if (useShizukuDirectly) {
                        shizukuManager?.delete(staged.absolutePath)
                    }
                    runCatching { staged.deleteRecursively() }
                }
            }
            if (err is CancellationException) {
                throw err
            }
            if (opResult.isSuccess) {
                succeeded.add(srcPath)
                created.add(target.absolutePath)
            } else {
                failed[srcPath] = err?.message ?: "I/O error"
            }
        }
        onProgress(sources.size, sources.size, "")
        reportBytes(0L, "", force = true)
        return FileOpOutcome(succeeded, created, skipped, failed)
    }

    private suspend fun swapStagedTarget(
        staged: File,
        finalTarget: File,
        shizuku: ShizukuManager?,
        useShizuku: Boolean,
    ) {
        val parent = finalTarget.parentFile ?: error("Missing target parent")
        val backup = File(parent, ".nexo_bak_${System.nanoTime()}_${finalTarget.name}")
        if (useShizuku && shizuku != null) {
            val hadExisting = finalTarget.exists() || shizuku.exists(finalTarget.absolutePath)
            if (hadExisting && !shizuku.rename(finalTarget.absolutePath, backup.absolutePath)) {
                error("Failed to stage existing target for overwrite: ${finalTarget.name}")
            }
            if (!shizuku.rename(staged.absolutePath, finalTarget.absolutePath)) {
                if (hadExisting) shizuku.rename(backup.absolutePath, finalTarget.absolutePath)
                error("Failed to commit overwritten target: ${finalTarget.name}")
            }
            if (hadExisting) {
                shizuku.delete(backup.absolutePath)
            }
            return
        }

        val hadExisting = finalTarget.exists()
        if (hadExisting && !finalTarget.renameTo(backup)) {
            error("Failed to stage existing target for overwrite: ${finalTarget.name}")
        }
        if (!staged.renameTo(finalTarget)) {
            if (hadExisting) backup.renameTo(finalTarget)
            error("Failed to commit overwritten target: ${finalTarget.name}")
        }
        if (hadExisting) {
            backup.deleteRecursively()
        }
    }

    suspend fun moveToTrash(sourcePaths: List<String>): TrashMoveOutcome {
        val movedPairs = mutableListOf<Pair<String, String>>()
        val permanentlyDeleted = mutableListOf<String>()
        val failedErrors = mutableMapOf<String, String>()
        val stamp = System.currentTimeMillis()

        for ((idx, srcPath) in sourcePaths.withIndex()) {
            if (srcPath.startsWith("content://")) {
                val safRes = runCatching {
                    DocumentsContract.deleteDocument(context.contentResolver, Uri.parse(srcPath))
                }
                if (safRes.getOrDefault(false)) {
                    permanentlyDeleted.add(srcPath)
                } else {
                    failedErrors[srcPath] = safRes.exceptionOrNull()?.message ?: "SAF delete failed"
                }
                continue
            }

            val src = File(srcPath)
            val destinationTrashDir = sharedTrashDirFor(srcPath) ?: trashRootDir
            val trashTarget = File(destinationTrashDir, "${stamp}_${idx}_${src.name}")

            // 1. Direct filesystem path move/copy+delete
            if (src.exists()) {
                if (src.renameTo(trashTarget)) {
                    movedPairs.add(srcPath to trashTarget.absolutePath)
                    continue
                }

                val copyRes = runCatching { copyRecursive(src, trashTarget) }
                if (copyRes.isSuccess) {
                    val directDeleted = src.deleteRecursively() && !src.exists()
                    val deletedWithShizuku = if (!directDeleted && canUseShizuku()) {
                        shizukuManager?.delete(srcPath) == true && shizukuManager.exists(srcPath) != true
                    } else false

                    if (directDeleted || deletedWithShizuku || !src.exists()) {
                        movedPairs.add(srcPath to trashTarget.absolutePath)
                        continue
                    } else {
                        // Do not keep an orphaned trash copy if the original couldn't be removed
                        trashTarget.deleteRecursively()
                        failedErrors[srcPath] = "Permission denied deleting ${src.name}"
                        continue
                    }
                } else {
                    trashTarget.deleteRecursively()
                }
            }

            // 2. Shizuku privileged path (e.g., Android/data, Android/obb, or unreadable direct File)
            if (canUseShizuku() && shizukuManager != null) {
                val extTarget = externalTrashRootDir?.let { File(it, "${stamp}_${idx}_${src.name}") }
                val stagedTarget = when {
                    shizukuManager.copy(srcPath, trashTarget.absolutePath) -> trashTarget
                    extTarget != null && shizukuManager.copy(srcPath, extTarget.absolutePath) -> extTarget
                    else -> {
                        trashTarget.deleteRecursively()
                        extTarget?.deleteRecursively()
                        null
                    }
                }

                if (stagedTarget != null) {
                    val removed = shizukuManager.delete(srcPath) && !shizukuManager.exists(srcPath)
                    if (removed) {
                        movedPairs.add(srcPath to stagedTarget.absolutePath)
                        continue
                    } else {
                        stagedTarget.deleteRecursively()
                    }
                }

                if (!shizukuManager.exists(srcPath)) {
                    failedErrors[srcPath] = "File not found: ${src.name}"
                } else {
                    failedErrors[srcPath] = "Cannot move ${src.name} to Trash via Shizuku"
                }
                continue
            }

            if (!src.exists()) {
                failedErrors[srcPath] = "File not found: ${src.name}"
            } else {
                failedErrors[srcPath] = "Permission denied deleting ${src.name}"
            }
        }

        return TrashMoveOutcome(
            trashedPairs = movedPairs,
            permanentlyDeletedPaths = permanentlyDeleted,
            failedErrors = failedErrors,
        )
    }

    suspend fun restoreFromTrash(trashPath: String, originalPath: String): Boolean {
        val trashFile = File(trashPath)
        if (!trashFile.exists()) return false
        val target = File(originalPath)
        target.parentFile?.mkdirs()
        val dest = if (target.exists()) uniqueTargetFile(target.parentFile!!, target.name) else target
        if (trashFile.renameTo(dest)) return true
        val directCopyOk = runCatching {
            copyRecursive(trashFile, dest)
            trashFile.deleteRecursively()
        }.isSuccess
        if (directCopyOk && dest.exists()) return true
        if (canUseShizuku() && shizukuManager?.copy(trashFile.absolutePath, dest.absolutePath) == true) {
            trashFile.deleteRecursively()
            return true
        }
        return false
    }

    suspend fun permanentlyDelete(path: String): Boolean {
        if (path.startsWith("content://")) {
            return runCatching {
                DocumentsContract.deleteDocument(context.contentResolver, Uri.parse(path))
            }.getOrDefault(false)
        }
        val file = File(path)
        if (file.exists() && file.deleteRecursively() && !file.exists()) return true
        if (canUseShizuku() && shizukuManager?.delete(path) == true && !shizukuManager.exists(path)) {
            return true
        }
        return !file.exists()
    }

    fun shareEntries(entries: List<FileEntry>) {
        val authority = "${context.packageName}.fileprovider"
        val uris = ArrayList<Uri>()
        for (entry in entries) {
            if (entry.isDirectory) continue
            val uri = if (entry.isSafUri) {
                Uri.parse(entry.path)
            } else {
                FileProvider.getUriForFile(context, authority, File(entry.path))
            }
            uris.add(uri)
        }
        if (uris.isEmpty()) return

        val intent = if (uris.size == 1) {
            Intent(Intent.ACTION_SEND).apply {
                type = entries.first().mimeType
                putExtra(Intent.EXTRA_STREAM, uris.first())
            }
        } else {
            Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                type = "*/*"
                putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
            }
        }.apply {
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(
            Intent.createChooser(intent, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }

    fun canRequestPackageInstalls(): Boolean {
        return context.packageManager.canRequestPackageInstalls()
    }

    fun openInstallUnknownAppsSettings() {
        val intent = Intent(
            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
            Uri.parse("package:${context.packageName}"),
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
    }

    fun launchApkInstall(apkFile: File) {
        val authority = "${context.packageName}.fileprovider"
        val contentUri = FileProvider.getUriForFile(context, authority, apkFile)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(contentUri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }

    private suspend fun copyRecursive(
        source: File,
        target: File,
        onBytesChunk: ((deltaBytes: Long, fileName: String) -> Unit)? = null,
        onCheckPauseOrCancel: (suspend () -> Unit)? = null,
    ) {
        currentCoroutineContext().ensureActive()
        onCheckPauseOrCancel?.invoke()
        if (!source.isDirectory) {
            copySingleFileChunked(source, target, onBytesChunk, onCheckPauseOrCancel)
            return
        }

        // Collect tree so directories are created up front and small files can copy concurrently
        val dirs = mutableListOf<File>()
        val smallFiles = mutableListOf<Pair<File, File>>()
        val largeFiles = mutableListOf<Pair<File, File>>()

        fun collectTree(srcDir: File, dstDir: File) {
            dirs.add(dstDir)
            val children = srcDir.listFiles() ?: return
            for (child in children) {
                val childDst = File(dstDir, child.name)
                if (child.isDirectory) {
                    collectTree(child, childDst)
                } else if (child.length() < SMALL_FILE_PARALLEL_THRESHOLD_BYTES) {
                    smallFiles.add(child to childDst)
                } else {
                    largeFiles.add(child to childDst)
                }
            }
        }

        collectTree(source, target)
        for (dir in dirs) {
            currentCoroutineContext().ensureActive()
            dir.mkdirs()
        }

        if (smallFiles.size > 1) {
            val workerGate = Semaphore(SMALL_FILE_PARALLEL_WORKERS)
            coroutineScope {
                smallFiles.map { (srcFile, dstFile) ->
                    async(Dispatchers.IO) {
                        workerGate.withPermit {
                            copySingleFileChunked(srcFile, dstFile, onBytesChunk, onCheckPauseOrCancel)
                        }
                    }
                }.awaitAll()
            }
        } else {
            for ((srcFile, dstFile) in smallFiles) {
                copySingleFileChunked(srcFile, dstFile, onBytesChunk, onCheckPauseOrCancel)
            }
        }

        for ((srcFile, dstFile) in largeFiles) {
            copySingleFileChunked(srcFile, dstFile, onBytesChunk, onCheckPauseOrCancel)
        }
    }

    private suspend fun copySingleFileChunked(
        source: File,
        target: File,
        onBytesChunk: ((deltaBytes: Long, fileName: String) -> Unit)?,
        onCheckPauseOrCancel: (suspend () -> Unit)?,
    ) {
        currentCoroutineContext().ensureActive()
        onCheckPauseOrCancel?.invoke()
        target.parentFile?.mkdirs()
        val buffer = ByteArray(COPY_BUFFER_BYTES)
        var completed = false
        try {
            FileInputStream(source).use { input ->
                FileOutputStream(target).use { output ->
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        onCheckPauseOrCancel?.invoke()
                        val read = input.read(buffer)
                        if (read <= 0) break
                        output.write(buffer, 0, read)
                        onBytesChunk?.invoke(read.toLong(), source.name)
                    }
                }
            }
            completed = true
        } finally {
            if (!completed) {
                runCatching { target.delete() }
            }
        }
    }

    private fun computeTotalBytes(sources: List<String>): Long {
        var total = 0L
        for (path in sources) {
            total += computeSingleBytes(File(path))
        }
        return total
    }

    private fun computeSingleBytes(file: File): Long {
        if (!file.exists()) return 0L
        if (!file.isDirectory) return file.length().coerceAtLeast(0L)
        var total = 0L
        val stack = ArrayDeque<File>()
        stack.addLast(file)
        while (stack.isNotEmpty()) {
            val cur = stack.removeLast()
            val children = cur.listFiles() ?: continue
            for (c in children) {
                if (c.isDirectory) stack.addLast(c)
                else total += c.length().coerceAtLeast(0L)
            }
        }
        return total
    }

    private fun verifyCopiedIntegrityRecursive(source: File, target: File) {
        if (source.isDirectory) {
            if (!target.isDirectory) {
                target.deleteRecursively()
                error("Post-copy integrity check failed for directory ${source.name}")
            }
            val children = source.listFiles() ?: return
            for (child in children) {
                verifyCopiedIntegrityRecursive(child, File(target, child.name))
            }
        } else if (source.isFile) {
            if (!target.isFile || target.length() != source.length()) {
                target.delete()
                error("Post-copy integrity check failed for ${source.name}")
            }
            val srcHash = NativeCore.fastHash64(source.absolutePath, -1L)
            val dstHash = NativeCore.fastHash64(target.absolutePath, -1L)
            if (srcHash != dstHash) {
                target.delete()
                error("Post-copy integrity check failed for ${source.name}")
            }
        }
    }

    private fun uniqueTargetFile(parent: File, originalName: String): File {
        val dot = originalName.lastIndexOf('.')
        val base = if (dot > 0) originalName.substring(0, dot) else originalName
        val ext = if (dot > 0) originalName.substring(dot) else ""
        var counter = 1
        while (true) {
            val candidate = File(parent, "$base ($counter)$ext")
            if (!candidate.exists()) return candidate
            counter++
        }
    }

    private companion object {
        const val COPY_BUFFER_BYTES = 512 * 1024
        const val SMALL_FILE_PARALLEL_THRESHOLD_BYTES = 4L * 1024L * 1024L
        const val SMALL_FILE_PARALLEL_WORKERS = 3
        const val PROGRESS_EMIT_INTERVAL_MS = 80L
    }
}
