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
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream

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
        val dest = File(src.parentFile, newName.trim())
        if (src.exists() && dest.exists()) error("Target name already exists: ${dest.name}")
        if (src.exists() && src.renameTo(dest)) {
            return@runCatching dest
        }
        if (canUseShizuku() && shizukuManager?.rename(sourcePath, dest.absolutePath) == true) {
            return@runCatching dest
        }
        if (!src.exists()) error("Source does not exist")
        error("Unable to rename ${src.name}")
    }

    suspend fun copyOrMove(
        sources: List<String>,
        destinationDir: String,
        move: Boolean,
        verifyAfterCopy: Boolean = false,
        onProgress: (processed: Int, total: Int, currentName: String) -> Unit = { _, _, _ -> },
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

        sources.forEachIndexed { index, srcPath ->
            val srcFile = File(srcPath)
            onProgress(index, sources.size, srcFile.name)

            var target = File(destFolder, srcFile.name)
            if (target.exists()) {
                val resolution = onConflictOrError(target.absolutePath, "File already exists: ${target.name}")
                when (resolution) {
                    FileErrorResolution.SKIP -> {
                        skipped.add(srcPath)
                        return@forEachIndexed
                    }
                    FileErrorResolution.OVERWRITE -> {
                        target.deleteRecursively()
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

            val opResult = runCatching {
                if (useShizukuDirectly) {
                    val mgr = shizukuManager ?: error("Shizuku unavailable")
                    val done = if (move) {
                        mgr.rename(srcPath, target.absolutePath) ||
                            (mgr.copy(srcPath, target.absolutePath) && mgr.delete(srcPath))
                    } else {
                        mgr.copy(srcPath, target.absolutePath)
                    }
                    if (!done) error("Shizuku operation failed for ${srcFile.name}")
                } else {
                    if (!srcFile.exists()) error("Source missing")
                    if (move && srcFile.renameTo(target)) {
                        Unit
                    } else {
                        copyRecursive(srcFile, target)
                        if (verifyAfterCopy) {
                            verifyCopiedIntegrityRecursive(srcFile, target)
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

            if (opResult.isSuccess) {
                succeeded.add(srcPath)
                created.add(target.absolutePath)
            } else {
                failed[srcPath] = opResult.exceptionOrNull()?.message ?: "I/O error"
            }
        }
        onProgress(sources.size, sources.size, "")
        return FileOpOutcome(succeeded, created, skipped, failed)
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

                // Fallback: if Shizuku shell UID cannot write trash staging dir, delete via Shizuku directly
                if (shizukuManager.delete(srcPath) && !shizukuManager.exists(srcPath)) {
                    permanentlyDeleted.add(srcPath)
                    continue
                }
            }

            if (!src.exists() && (!canUseShizuku() || shizukuManager?.exists(srcPath) != true)) {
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

    private fun copyRecursive(source: File, target: File) {
        if (source.isDirectory) {
            target.mkdirs()
            source.listFiles()?.forEach { child ->
                copyRecursive(child, File(target, child.name))
            }
        } else {
            target.parentFile?.mkdirs()
            val buffer = ByteArray(64 * 1024)
            FileInputStream(source).use { input ->
                FileOutputStream(target).use { output ->
                    while (true) {
                        val read = input.read(buffer)
                        if (read <= 0) break
                        output.write(buffer, 0, read)
                    }
                }
            }
        }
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
}
