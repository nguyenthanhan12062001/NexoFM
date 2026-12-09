package com.nexo.filemanager.fileaccess

import android.content.Context
import com.nexo.filemanager.core.model.ArchiveEntry
import com.nexo.filemanager.core.model.ArchiveFormat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

class ArchiveManager(private val context: Context) {

    private val tempArchiveCacheDir: File
        get() = File(context.cacheDir, "nexo_archive_preview").apply { mkdirs() }

    fun isArchive(path: String): Boolean {
        val lower = path.lowercase()
        return lower.endsWith(".zip") ||
            lower.endsWith(".7z") ||
            lower.endsWith(".tar") ||
            lower.endsWith(".tar.gz") ||
            lower.endsWith(".tgz") ||
            lower.endsWith(".gz") ||
            lower.endsWith(".bz2") ||
            lower.endsWith(".rar") ||
            lower.endsWith(".xz")
    }

    suspend fun listArchiveEntries(archivePath: String): List<ArchiveEntry> = withContext(Dispatchers.IO) {
        val file = File(archivePath)
        if (!file.exists() || !file.canRead()) return@withContext emptyList()
        val results = mutableListOf<ArchiveEntry>()
        runCatching {
            ZipFile(file).use { zip ->
                val entries = zip.entries()
                while (entries.hasMoreElements()) {
                    val entry = entries.nextElement()
                    val cleanName = entry.name.trimEnd('/').substringAfterLast('/')
                    results.add(
                        ArchiveEntry(
                            name = cleanName.ifEmpty { entry.name },
                            path = entry.name,
                            sizeBytes = entry.size.coerceAtLeast(0L),
                            compressedSizeBytes = entry.compressedSize.coerceAtLeast(0L),
                            modifiedAtMillis = entry.time.coerceAtLeast(0L),
                            isDirectory = entry.isDirectory,
                            crc = entry.crc,
                        )
                    )
                }
            }
        }
        results.sortedWith(compareByDescending<ArchiveEntry> { it.isDirectory }.thenBy { it.name.lowercase() })
    }

    suspend fun extractSingleEntry(
        archivePath: String,
        entryPath: String,
    ): File? = withContext(Dispatchers.IO) {
        val archiveFile = File(archivePath)
        if (!archiveFile.exists()) return@withContext null
        runCatching {
            ZipFile(archiveFile).use { zip ->
                val entry = zip.getEntry(entryPath) ?: return@withContext null
                val safeFileName = entry.name.trimEnd('/').substringAfterLast('/')
                if (safeFileName.isBlank()) return@withContext null
                val destFile = File(tempArchiveCacheDir, "${System.currentTimeMillis()}_$safeFileName")
                zip.getInputStream(entry).use { input ->
                    BufferedOutputStream(FileOutputStream(destFile)).use { output ->
                        input.copyTo(output)
                    }
                }
                destFile
            }
        }.getOrNull()
    }

    suspend fun compressFiles(
        sources: List<String>,
        destArchivePath: String,
        compressionLevel: Int = 6,
        deleteAfterCompression: Boolean = false,
        onProgress: (bytesWritten: Long, totalBytes: Long, currentName: String, bytesPerSec: Long) -> Unit = { _, _, _, _ -> },
        checkCancel: suspend () -> Unit = {},
    ): File = withContext(Dispatchers.IO) {
        val destFile = File(destArchivePath)
        destFile.parentFile?.mkdirs()
        if (destFile.exists()) destFile.delete()

        val sourceFiles = sources.map { File(it) }.filter { it.exists() }
        if (sourceFiles.isEmpty()) error("No valid source files to compress")

        var totalBytes = 0L
        fun calcSize(f: File) {
            if (f.isDirectory) {
                f.listFiles()?.forEach { calcSize(it) }
            } else {
                totalBytes += f.length()
            }
        }
        sourceFiles.forEach { calcSize(it) }

        var writtenBytes = 0L
        val startTime = System.currentTimeMillis()
        val buffer = ByteArray(64 * 1024)

        try {
            ZipOutputStream(BufferedOutputStream(FileOutputStream(destFile))).use { zos ->
                val deflaterLevel = compressionLevel.coerceIn(0, 9)
                zos.setLevel(deflaterLevel)

                fun addFileToZip(file: File, baseName: String) {
                    val entryName = if (file.isDirectory) "$baseName/" else baseName
                    val entry = ZipEntry(entryName).apply {
                        time = file.lastModified()
                    }
                    if (file.isDirectory) {
                        zos.putNextEntry(entry)
                        zos.closeEntry()
                        file.listFiles()?.forEach { child ->
                            addFileToZip(child, "$baseName/${child.name}")
                        }
                    } else {
                        zos.putNextEntry(entry)
                        BufferedInputStream(FileInputStream(file)).use { bis ->
                            var read: Int
                            while (bis.read(buffer).also { read = it } != -1) {
                                zos.write(buffer, 0, read)
                                writtenBytes += read
                                val elapsedSec = ((System.currentTimeMillis() - startTime) / 1000L).coerceAtLeast(1L)
                                val speed = writtenBytes / elapsedSec
                                onProgress(writtenBytes, totalBytes, file.name, speed)
                            }
                        }
                        zos.closeEntry()
                    }
                }

                for (src in sourceFiles) {
                    checkCancel()
                    addFileToZip(src, src.name)
                }
            }

            if (deleteAfterCompression) {
                sourceFiles.forEach { it.deleteRecursively() }
            }

            onProgress(totalBytes, totalBytes, "", 0L)
            destFile
        } catch (t: Throwable) {
            if (destFile.exists()) destFile.delete()
            throw t
        }
    }

    suspend fun extractArchive(
        archivePath: String,
        destDirPath: String,
        onProgress: (bytesExtracted: Long, totalBytes: Long, currentName: String, bytesPerSec: Long) -> Unit = { _, _, _, _ -> },
        checkCancel: suspend () -> Unit = {},
    ): List<String> = withContext(Dispatchers.IO) {
        val archiveFile = File(archivePath)
        if (!archiveFile.exists()) error("Archive file not found: $archivePath")
        val destDir = File(destDirPath).apply { mkdirs() }
        val canonicalDestDirPath = destDir.canonicalPath
        val extractedPaths = mutableListOf<String>()

        var totalBytes = 0L
        ZipFile(archiveFile).use { zip ->
            val countEntries = zip.entries()
            while (countEntries.hasMoreElements()) {
                val e = countEntries.nextElement()
                if (!e.isDirectory && e.size > 0) {
                    totalBytes += e.size
                }
            }
        }

        var extractedBytes = 0L
        val startTime = System.currentTimeMillis()
        val buffer = ByteArray(64 * 1024)

        ZipFile(archiveFile).use { zip ->
            val entries = zip.entries()
            while (entries.hasMoreElements()) {
                checkCancel()
                val entry = entries.nextElement()
                val targetFile = File(destDir, entry.name)
                val targetCanonical = targetFile.canonicalPath
                if (targetCanonical != canonicalDestDirPath &&
                    !targetCanonical.startsWith(canonicalDestDirPath + File.separator)
                ) {
                    error("Security exception: Zip slip directory traversal attempt in ${entry.name}")
                }

                if (entry.isDirectory) {
                    targetFile.mkdirs()
                } else {
                    targetFile.parentFile?.mkdirs()
                    zip.getInputStream(entry).use { input ->
                        BufferedOutputStream(FileOutputStream(targetFile)).use { output ->
                            var read: Int
                            while (input.read(buffer).also { read = it } != -1) {
                                output.write(buffer, 0, read)
                                extractedBytes += read
                                val elapsedSec = ((System.currentTimeMillis() - startTime) / 1000L).coerceAtLeast(1L)
                                val speed = extractedBytes / elapsedSec
                                onProgress(extractedBytes, totalBytes, targetFile.name, speed)
                            }
                        }
                    }
                    extractedPaths.add(targetFile.absolutePath)
                }
            }
        }

        onProgress(totalBytes, totalBytes, "", 0L)
        extractedPaths
    }
}
