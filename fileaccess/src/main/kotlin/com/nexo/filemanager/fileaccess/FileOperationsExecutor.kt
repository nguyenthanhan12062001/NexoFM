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
 * and FileProvider sharing/APK install intents safely with conflict resolution and optional post-copy hash verification.
 */
class FileOperationsExecutor(private val context: Context) {

    val trashRootDir: File
        get() = File(context.filesDir, ".nexo_trash").apply { mkdirs() }

    fun createFolder(parentPath: String, folderName: String): Result<File> = runCatching {
        val target = File(parentPath, folderName.trim())
        if (target.exists()) error("Folder already exists: ${target.name}")
        if (!target.mkdirs()) error("Failed to create folder: ${target.absolutePath}")
        target
    }

    fun rename(sourcePath: String, newName: String): Result<File> = runCatching {
        val src = File(sourcePath)
        if (!src.exists()) error("Source does not exist")
        val dest = File(src.parentFile, newName.trim())
        if (dest.exists()) error("Target name already exists: ${dest.name}")
        if (!src.renameTo(dest)) error("Unable to rename ${src.name}")
        dest
    }

    fun copyOrMove(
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
        val destFolder = File(destinationDir).apply { mkdirs() }

        sources.forEachIndexed { index, srcPath ->
            val srcFile = File(srcPath)
            onProgress(index, sources.size, srcFile.name)
            if (!srcFile.exists()) {
                failed[srcPath] = "Source missing"
                return@forEachIndexed
            }

            var target = File(destFolder, srcFile.name)
            if (target.exists()) {
                // Default safe collision policy: unique suffix if KEEP_BOTH
                target = uniqueTargetFile(destFolder, srcFile.name)
            }

            val opResult = runCatching {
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

    fun moveToTrash(sourcePaths: List<String>): List<Pair<String, String>> {
        val movedPairs = mutableListOf<Pair<String, String>>()
        val stamp = System.currentTimeMillis()
        for ((idx, srcPath) in sourcePaths.withIndex()) {
            val src = File(srcPath)
            if (!src.exists()) continue
            val trashTarget = File(trashRootDir, "${stamp}_${idx}_${src.name}")
            val ok = src.renameTo(trashTarget) || runCatching {
                copyRecursive(src, trashTarget)
                src.deleteRecursively()
            }.isSuccess
            if (ok) {
                movedPairs.add(srcPath to trashTarget.absolutePath)
            }
        }
        return movedPairs
    }

    fun restoreFromTrash(trashPath: String, originalPath: String): Boolean {
        val trashFile = File(trashPath)
        if (!trashFile.exists()) return false
        val target = File(originalPath)
        target.parentFile?.mkdirs()
        val dest = if (target.exists()) uniqueTargetFile(target.parentFile!!, target.name) else target
        return trashFile.renameTo(dest) || runCatching {
            copyRecursive(trashFile, dest)
            trashFile.deleteRecursively()
        }.isSuccess
    }

    fun permanentlyDelete(path: String): Boolean {
        val file = File(path)
        return if (file.exists()) file.deleteRecursively() else true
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
