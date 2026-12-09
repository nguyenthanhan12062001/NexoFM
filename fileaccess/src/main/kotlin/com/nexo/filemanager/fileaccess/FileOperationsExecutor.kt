package com.nexo.filemanager.fileaccess

import android.content.Context
import android.content.Intent
import android.net.Uri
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

/**
 * Executes copy, move, rename, mkdir, trash-move, restore, permanent delete,
 * and FileProvider sharing/APK install intents safely with conflict resolution,
 * optional post-copy hash verification, and Shizuku fallback for restricted paths.
 */
class FileOperationsExecutor(
    private val context: Context,
    private val shizukuManager: ShizukuManager? = null,
    private val isShizukuEnabled: () -> Boolean = { false },
) {

    val trashRootDir: File
        get() = File(context.filesDir, ".nexo_trash").apply { mkdirs() }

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
                        if (verifyAfterCopy && srcFile.isFile && target.isFile) {
                            val srcHash = NativeCore.fastHash64(srcFile.absolutePath, -1L)
                            val dstHash = NativeCore.fastHash64(target.absolutePath, -1L)
                            if (srcHash != dstHash) {
                                target.delete()
                                error("Post-copy integrity check failed for ${srcFile.name}")
                            }
                        }
                        if (move) {
                            srcFile.deleteRecursively()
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

    suspend fun moveToTrash(sourcePaths: List<String>): List<Pair<String, String>> {
        val movedPairs = mutableListOf<Pair<String, String>>()
        val stamp = System.currentTimeMillis()
        for ((idx, srcPath) in sourcePaths.withIndex()) {
            val src = File(srcPath)
            val trashTarget = File(trashRootDir, "${stamp}_${idx}_${src.name}")
            val directOk = src.exists() && (src.renameTo(trashTarget) || runCatching {
                copyRecursive(src, trashTarget)
                src.deleteRecursively()
            }.isSuccess)
            val ok = directOk || (canUseShizuku() &&
                shizukuManager?.copy(srcPath, trashTarget.absolutePath) == true &&
                shizukuManager.delete(srcPath))
            if (ok) {
                movedPairs.add(srcPath to trashTarget.absolutePath)
            }
        }
        return movedPairs
    }

    suspend fun restoreFromTrash(trashPath: String, originalPath: String): Boolean {
        val trashFile = File(trashPath)
        if (!trashFile.exists()) return false
        val target = File(originalPath)
        target.parentFile?.mkdirs()
        val dest = if (target.exists()) uniqueTargetFile(target.parentFile!!, target.name) else target
        val directOk = trashFile.renameTo(dest) || runCatching {
            copyRecursive(trashFile, dest)
            trashFile.deleteRecursively()
        }.isSuccess
        if (directOk) return true
        return canUseShizuku() &&
            shizukuManager?.copy(trashFile.absolutePath, dest.absolutePath) == true &&
            trashFile.deleteRecursively()
    }

    suspend fun permanentlyDelete(path: String): Boolean {
        val file = File(path)
        if (file.exists() && file.deleteRecursively()) return true
        if (canUseShizuku()) {
            return shizukuManager?.delete(path) == true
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
