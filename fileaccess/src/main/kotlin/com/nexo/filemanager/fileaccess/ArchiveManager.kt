package com.nexo.filemanager.fileaccess

import android.content.Context
import com.nexo.filemanager.core.model.ArchiveEntry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.charset.Charset
import java.util.Locale

class ArchivePasswordRequiredException(message: String) : Exception(message)

internal fun resolveArchiveSafeTarget(
    destDir: File,
    canonicalDestDirPath: String,
    entryName: String,
): File {
    val sanitized = entryName.replace('\\', '/').trimStart('/')
    val targetFile = File(destDir, sanitized)
    val targetCanonical = targetFile.canonicalPath
    if (targetCanonical != canonicalDestDirPath &&
        !targetCanonical.startsWith(canonicalDestDirPath + File.separator)
    ) {
        error("Security exception: Zip slip directory traversal attempt in $entryName")
    }
    return targetFile
}

class ArchiveManager(private val context: Context) {

    private val tempArchiveCacheDir: File
        get() = File(context.cacheDir, "nexo_archive_preview").apply { mkdirs() }

    fun clearPreviewCache(
        maxAgeMillis: Long = 0L,
        maxTotalBytes: Long = 0L,
    ): Long {
        val dir = File(context.cacheDir, "nexo_archive_preview")
        if (!dir.exists()) return 0L
        val now = System.currentTimeMillis()
        var reclaimed = 0L
        val children = dir.listFiles()?.toList().orEmpty()
        if (maxAgeMillis <= 0L && maxTotalBytes <= 0L) {
            for (child in children) {
                val bytes = folderOrFileSize(child)
                if (child.deleteRecursively()) {
                    reclaimed += bytes
                }
            }
            return reclaimed
        }

        val remaining = mutableListOf<Pair<File, Long>>()
        for (child in children) {
            val age = now - child.lastModified()
            val bytes = folderOrFileSize(child)
            if (child.isDirectory && child.name.startsWith("zip_move_") && age < 600_000L) {
                // Skip active zip move staging dir
                remaining.add(child to bytes)
                continue
            }
            if (maxAgeMillis > 0L && age > maxAgeMillis) {
                if (child.deleteRecursively()) reclaimed += bytes
            } else {
                remaining.add(child to bytes)
            }
        }
        if (maxTotalBytes > 0L) {
            var totalBytes = remaining.sumOf { it.second }
            if (totalBytes > maxTotalBytes) {
                val sorted = remaining.sortedBy { it.first.lastModified() }
                for ((file, bytes) in sorted) {
                    if (totalBytes <= maxTotalBytes) break
                    if (file.deleteRecursively()) {
                        totalBytes = (totalBytes - bytes).coerceAtLeast(0L)
                        reclaimed += bytes
                    }
                }
            }
        }
        return reclaimed
    }

    private fun folderOrFileSize(file: File): Long {
        if (!file.exists()) return 0L
        if (file.isFile) return file.length()
        return file.walkTopDown().filter { it.isFile }.sumOf { it.length() }
    }

    fun isArchive(path: String): Boolean {
        val lower = path.lowercase(Locale.ROOT)
        return lower.endsWith(".zip") ||
            lower.endsWith(".7z") ||
            lower.endsWith(".tar") ||
            lower.endsWith(".tar.gz") ||
            lower.endsWith(".tgz") ||
            lower.endsWith(".tar.bz2") ||
            lower.endsWith(".tbz2") ||
            lower.endsWith(".tar.xz") ||
            lower.endsWith(".txz") ||
            lower.endsWith(".gz") ||
            lower.endsWith(".bz2") ||
            lower.endsWith(".rar") ||
            lower.endsWith(".xz")
    }

    fun isApkPackage(path: String): Boolean {
        val lower = path.lowercase(Locale.ROOT)
        return lower.endsWith(".apk") || lower.endsWith(".apks") || lower.endsWith(".xapk")
    }

    private fun isZipContainer(lowerName: String): Boolean =
        lowerName.endsWith(".zip") ||
            lowerName.endsWith(".apk") ||
            lowerName.endsWith(".apks") ||
            lowerName.endsWith(".xapk")

    suspend fun listArchiveEntries(
        archivePath: String,
        password: String? = null,
        charsetName: String = "UTF-8",
    ): List<ArchiveEntry> = withContext(Dispatchers.IO) {
        val file = File(archivePath)
        if (!file.exists() || !file.canRead()) return@withContext emptyList()
        val lower = file.name.lowercase(Locale.ROOT)
        val charset = runCatching { Charset.forName(charsetName) }.getOrDefault(Charsets.UTF_8)

        val results = when {
            isZipContainer(lower) -> ZipArchiveOps.listZipEntries(file, password, charset)
            lower.endsWith(".7z") -> SevenZipArchiveOps.listSevenZEntries(file, password)
            lower.endsWith(".rar") -> TarRarArchiveOps.listRarEntries(file)
            lower.endsWith(".tar") || lower.endsWith(".tar.gz") || lower.endsWith(".tgz") ||
                lower.endsWith(".tar.bz2") || lower.endsWith(".tbz2") ||
                lower.endsWith(".tar.xz") || lower.endsWith(".txz") -> TarRarArchiveOps.listTarEntries(file, lower, charset)
            lower.endsWith(".gz") || lower.endsWith(".bz2") || lower.endsWith(".xz") -> {
                val innerName = file.name.substringBeforeLast('.').ifBlank { "data" }
                listOf(
                    ArchiveEntry(
                        name = innerName,
                        path = innerName,
                        sizeBytes = file.length(),
                        compressedSizeBytes = file.length(),
                        modifiedAtMillis = file.lastModified(),
                        isDirectory = false,
                    )
                )
            }
            else -> ZipArchiveOps.listZipEntries(file, password, charset)
        }
        results.sortedWith(compareByDescending<ArchiveEntry> { it.isDirectory }.thenBy { it.name.lowercase(Locale.ROOT) })
    }

    suspend fun extractSingleEntry(
        archivePath: String,
        entryPath: String,
        password: String? = null,
        charsetName: String = "UTF-8",
    ): File? = withContext(Dispatchers.IO) {
        val archiveFile = File(archivePath)
        if (!archiveFile.exists()) return@withContext null
        val lower = archiveFile.name.lowercase(Locale.ROOT)
        val charset = runCatching { Charset.forName(charsetName) }.getOrDefault(Charsets.UTF_8)
        val safeFileName = entryPath.trimEnd('/').substringAfterLast('/')
        if (safeFileName.isBlank()) return@withContext null
        val destFile = File(tempArchiveCacheDir, "${System.currentTimeMillis()}_$safeFileName")

        when {
            isZipContainer(lower) -> ZipArchiveOps.extractSingleZipEntry(archiveFile, entryPath, destFile, password, charset)
            lower.endsWith(".7z") -> SevenZipArchiveOps.extractSingleSevenZEntry(archiveFile, entryPath, destFile, password)
            lower.endsWith(".tar") || lower.endsWith(".tar.gz") || lower.endsWith(".tgz") ||
                lower.endsWith(".tar.bz2") || lower.endsWith(".tbz2") ||
                lower.endsWith(".tar.xz") || lower.endsWith(".txz") ->
                TarRarArchiveOps.extractSingleTarEntry(archiveFile, lower, entryPath, destFile, charset)
            else -> null
        }
    }

    suspend fun deleteZipEntries(
        archivePath: String,
        entryPaths: List<String>,
        password: String? = null,
        charsetName: String = "UTF-8",
    ) = ZipArchiveOps.deleteZipEntries(archivePath, entryPaths, password, charsetName)

    suspend fun addFilesToZip(
        archivePath: String,
        sourcePaths: List<String>,
        targetFolderInZip: String = "",
        password: String? = null,
        charsetName: String = "UTF-8",
        onProgress: (Long, Long, String, Long) -> Unit = { _, _, _, _ -> },
        checkCancel: suspend () -> Unit = {},
    ) = ZipArchiveOps.addFilesToZip(
        archivePath = archivePath,
        sourcePaths = sourcePaths,
        targetFolderInZip = targetFolderInZip,
        password = password,
        charsetName = charsetName,
        onProgress = onProgress,
        checkCancel = checkCancel,
    )

    suspend fun extractSelectedEntries(
        archivePath: String,
        selectedEntryPaths: List<String>,
        destDirPath: String,
        stripPrefix: String = "",
        removeFromZipAfterExtract: Boolean = false,
        password: String? = null,
        charsetName: String = "UTF-8",
        onProgress: (Long, Long, String, Long) -> Unit = { _, _, _, _ -> },
        checkCancel: suspend () -> Unit = {},
    ): List<String> = ZipArchiveOps.extractSelectedEntries(
        archivePath = archivePath,
        selectedEntryPaths = selectedEntryPaths,
        destDirPath = destDirPath,
        stripPrefix = stripPrefix,
        removeFromZipAfterExtract = removeFromZipAfterExtract,
        password = password,
        charsetName = charsetName,
        onProgress = onProgress,
        checkCancel = checkCancel,
    )

    suspend fun copyOrMoveZipEntriesInside(
        archivePath: String,
        selectedEntryPaths: List<String>,
        sourceParentSubPath: String,
        targetFolderInZip: String,
        isMove: Boolean,
        password: String? = null,
        charsetName: String = "UTF-8",
        onProgress: (Long, Long, String, Long) -> Unit = { _, _, _, _ -> },
        checkCancel: suspend () -> Unit = {},
    ) = withContext(Dispatchers.IO) {
        if (selectedEntryPaths.isEmpty()) return@withContext
        val cleanSourceParent = sourceParentSubPath.trim('/')
        val cleanTarget = targetFolderInZip.trim('/')
        if (cleanSourceParent == cleanTarget) return@withContext

        val archiveFile = File(archivePath)
        val stagingDir = File(tempArchiveCacheDir, "zip_move_${System.nanoTime()}").apply { mkdirs() }
        val workingArchive = File(
            archiveFile.parentFile ?: tempArchiveCacheDir,
            ".nexo_zipwork_${System.nanoTime()}_${archiveFile.name}",
        )
        try {
            extractSelectedEntries(
                archivePath = archivePath,
                selectedEntryPaths = selectedEntryPaths,
                destDirPath = stagingDir.absolutePath,
                stripPrefix = cleanSourceParent,
                removeFromZipAfterExtract = false,
                password = password,
                charsetName = charsetName,
                onProgress = onProgress,
                checkCancel = checkCancel,
            )
            val stagedChildren = stagingDir.listFiles()?.map { it.absolutePath }.orEmpty()
            if (stagedChildren.isNotEmpty()) {
                checkCancel()
                archiveFile.copyTo(workingArchive, overwrite = true)
                if (isMove) {
                    deleteZipEntries(workingArchive.absolutePath, selectedEntryPaths, password, charsetName)
                }
                addFilesToZip(
                    archivePath = workingArchive.absolutePath,
                    sourcePaths = stagedChildren,
                    targetFolderInZip = cleanTarget,
                    password = password,
                    charsetName = charsetName,
                    onProgress = onProgress,
                    checkCancel = checkCancel,
                )
                replaceFileAtomically(staged = workingArchive, finalTarget = archiveFile)
            }
        } finally {
            runCatching { stagingDir.deleteRecursively() }
            runCatching { if (workingArchive.exists()) workingArchive.delete() }
        }
    }

    suspend fun compressFiles(
        sources: List<String>,
        destArchivePath: String,
        format: String = "ZIP",
        compressionLevel: Int = 6,
        password: String? = null,
        sevenZipMethodName: String = "LZMA2",
        charsetName: String = "UTF-8",
        deleteAfterCompression: Boolean = false,
        onProgress: (bytesWritten: Long, totalBytes: Long, currentName: String, bytesPerSec: Long) -> Unit = { _, _, _, _ -> },
        checkCancel: suspend () -> Unit = {},
    ): File = withContext(Dispatchers.IO) {
        val sourceFiles = sources.map { File(it) }.filter { it.exists() }
        if (sourceFiles.isEmpty()) error("No valid source files to compress")

        val requestedDest = File(destArchivePath)
        val parentDir = requestedDest.parentFile?.apply { mkdirs() } ?: tempArchiveCacheDir
        val sourceCanons = sourceFiles.map { runCatching { it.canonicalFile }.getOrDefault(it.absoluteFile) }
        val conflictsWithSource = { candidate: File ->
            val candCanon = runCatching { candidate.canonicalFile }.getOrDefault(candidate.absoluteFile)
            sourceCanons.any { srcCanon ->
                candCanon == srcCanon || candCanon.toPath().startsWith(srcCanon.toPath())
            }
        }
        val finalDest = if (conflictsWithSource(requestedDest)) {
            uniqueArchiveTarget(requestedDest, conflictsWithSource)
        } else {
            requestedDest
        }

        val tempDest = File(parentDir, ".nexo_compress_${System.nanoTime()}_${finalDest.name}")
        if (tempDest.exists()) tempDest.delete()

        var totalBytes = 0L
        fun calcSize(f: File) {
            if (f.isDirectory) f.listFiles()?.forEach { calcSize(it) } else totalBytes += f.length()
        }
        sourceFiles.forEach { calcSize(it) }

        val fmt = format.uppercase(Locale.ROOT)
        try {
            when {
                fmt.contains("7Z") -> SevenZipArchiveOps.compressSevenZ(
                    sourceFiles, tempDest, totalBytes, sevenZipMethodName, onProgress, checkCancel
                )
                fmt.contains("TAR.GZ") || fmt.contains("TGZ") -> TarRarArchiveOps.compressTar(
                    sourceFiles, tempDest, totalBytes, gzip = true, charsetName = charsetName, onProgress, checkCancel
                )
                fmt.contains("TAR") -> TarRarArchiveOps.compressTar(
                    sourceFiles, tempDest, totalBytes, gzip = false, charsetName = charsetName, onProgress, checkCancel
                )
                else -> ZipArchiveOps.compressZip4j(
                    sourceFiles, tempDest, compressionLevel, password, charsetName, totalBytes, onProgress, checkCancel
                )
            }

            replaceFileAtomically(staged = tempDest, finalTarget = finalDest)

            if (deleteAfterCompression) {
                sourceFiles.forEach { it.deleteRecursively() }
            }
            onProgress(totalBytes, totalBytes, "", 0L)
            finalDest
        } catch (t: Throwable) {
            runCatching { if (tempDest.exists()) tempDest.delete() }
            throw t
        } finally {
            runCatching { if (tempDest.exists()) tempDest.delete() }
        }
    }

    private fun uniqueArchiveTarget(
        requested: File,
        conflictsWithSource: (File) -> Boolean,
    ): File {
        val parent = requested.parentFile ?: tempArchiveCacheDir
        val name = requested.name
        val dot = name.lastIndexOf('.')
        val base = if (dot > 0) name.substring(0, dot) else name
        val ext = if (dot > 0) name.substring(dot) else ""
        var index = 1
        while (true) {
            val candidate = File(parent, "$base ($index)$ext")
            if (!candidate.exists() && !conflictsWithSource(candidate)) return candidate
            index++
        }
    }

    private fun replaceFileAtomically(staged: File, finalTarget: File) {
        val parent = finalTarget.parentFile ?: error("Missing archive destination directory")
        val hadExisting = finalTarget.exists()
        val backup = File(parent, ".nexo_zipbak_${System.nanoTime()}_${finalTarget.name}")
        if (hadExisting && !finalTarget.renameTo(backup)) {
            error("Failed to prepare archive replacement for ${finalTarget.name}")
        }
        val moved = staged.renameTo(finalTarget) || runCatching {
            staged.copyTo(finalTarget, overwrite = true)
            staged.delete()
            true
        }.getOrDefault(false)
        if (!moved) {
            if (hadExisting) backup.renameTo(finalTarget)
            error("Failed to write archive ${finalTarget.name}")
        }
        if (hadExisting) {
            backup.delete()
        }
    }

    suspend fun extractArchive(
        archivePath: String,
        destDirPath: String,
        password: String? = null,
        charsetName: String = "UTF-8",
        onProgress: (bytesExtracted: Long, totalBytes: Long, currentName: String, bytesPerSec: Long) -> Unit = { _, _, _, _ -> },
        checkCancel: suspend () -> Unit = {},
    ): List<String> = withContext(Dispatchers.IO) {
        val archiveFile = File(archivePath)
        if (!archiveFile.exists()) error("Archive file not found: $archivePath")
        val destDir = File(destDirPath).apply { mkdirs() }
        val canonicalDestDirPath = destDir.canonicalPath
        val lower = archiveFile.name.lowercase(Locale.ROOT)
        val charset = runCatching { Charset.forName(charsetName) }.getOrDefault(Charsets.UTF_8)

        val extracted = when {
            isZipContainer(lower) -> ZipArchiveOps.extractZip4j(
                archiveFile, destDir, canonicalDestDirPath, password, charset, onProgress, checkCancel
            )
            lower.endsWith(".7z") -> SevenZipArchiveOps.extractSevenZ(
                archiveFile, destDir, canonicalDestDirPath, password, onProgress, checkCancel
            )
            lower.endsWith(".rar") -> TarRarArchiveOps.extractRar(
                archiveFile, destDir, canonicalDestDirPath, onProgress, checkCancel
            )
            lower.endsWith(".tar") || lower.endsWith(".tar.gz") || lower.endsWith(".tgz") ||
                lower.endsWith(".tar.bz2") || lower.endsWith(".tbz2") ||
                lower.endsWith(".tar.xz") || lower.endsWith(".txz") -> TarRarArchiveOps.extractTar(
                archiveFile, lower, destDir, canonicalDestDirPath, charset, onProgress, checkCancel
            )
            lower.endsWith(".gz") || lower.endsWith(".bz2") || lower.endsWith(".xz") ->
                TarRarArchiveOps.extractSingleStreamArchive(
                    archiveFile, lower, destDir, canonicalDestDirPath, onProgress, checkCancel
                )
            else -> ZipArchiveOps.extractZip4j(
                archiveFile, destDir, canonicalDestDirPath, password, charset, onProgress, checkCancel
            )
        }
        onProgress(100L, 100L, "", 0L)
        extracted
    }
}
