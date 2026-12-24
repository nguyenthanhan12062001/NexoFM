package com.nexo.filemanager.fileaccess

import com.nexo.filemanager.core.model.ArchiveEntry
import org.apache.commons.compress.archivers.sevenz.SevenZFile
import org.apache.commons.compress.archivers.sevenz.SevenZMethod
import org.apache.commons.compress.archivers.sevenz.SevenZOutputFile
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.Locale

internal object SevenZipArchiveOps {

    fun listSevenZEntries(file: File, password: String?): List<ArchiveEntry> {
        val builder = SevenZFile.builder().setFile(file)
        if (!password.isNullOrEmpty()) builder.setPassword(password.toCharArray())
        return try {
            builder.get().use { sz ->
                val list = mutableListOf<ArchiveEntry>()
                var entry = sz.nextEntry
                while (entry != null) {
                    val cleanName = entry.name.trimEnd('/').substringAfterLast('/')
                    list.add(
                        ArchiveEntry(
                            name = cleanName.ifEmpty { entry.name },
                            path = entry.name,
                            sizeBytes = entry.size.coerceAtLeast(0L),
                            compressedSizeBytes = 0L,
                            modifiedAtMillis = if (entry.hasLastModifiedDate) entry.lastModifiedDate.time else 0L,
                            isDirectory = entry.isDirectory,
                            crc = entry.crcValue,
                        )
                    )
                    entry = sz.nextEntry
                }
                list
            }
        } catch (t: Throwable) {
            if (t.message?.contains("Password", ignoreCase = true) == true) {
                throw ArchivePasswordRequiredException("Password required for 7z archive")
            }
            throw t
        }
    }

    fun extractSingleSevenZEntry(
        archiveFile: File,
        entryPath: String,
        destFile: File,
        password: String?,
    ): File? {
        val builder = SevenZFile.builder().setFile(archiveFile)
        if (!password.isNullOrEmpty()) builder.setPassword(password.toCharArray())
        builder.get().use { sz ->
            var entry = sz.nextEntry
            while (entry != null) {
                if (entry.name == entryPath && !entry.isDirectory) {
                    BufferedOutputStream(FileOutputStream(destFile)).use { output ->
                        val buf = ByteArray(32 * 1024)
                        var r: Int
                        while (sz.read(buf).also { r = it } > 0) {
                            output.write(buf, 0, r)
                        }
                    }
                    return destFile
                }
                entry = sz.nextEntry
            }
        }
        return null
    }

    suspend fun compressSevenZ(
        sourceFiles: List<File>,
        destFile: File,
        totalBytes: Long,
        methodName: String,
        onProgress: (Long, Long, String, Long) -> Unit,
        checkCancel: suspend () -> Unit,
    ) {
        val method = when (methodName.uppercase(Locale.ROOT)) {
            "LZMA" -> SevenZMethod.LZMA
            "DEFLATE" -> SevenZMethod.DEFLATE
            "BZIP2" -> SevenZMethod.BZIP2
            "COPY" -> SevenZMethod.COPY
            else -> SevenZMethod.LZMA2
        }
        val startTime = System.currentTimeMillis()
        var writtenBytes = 0L
        val buffer = ByteArray(64 * 1024)

        SevenZOutputFile(destFile).use { szOut ->
            szOut.setContentCompression(method)
            suspend fun addFile(file: File, entryName: String) {
                checkCancel()
                val entry = szOut.createArchiveEntry(file, entryName)
                szOut.putArchiveEntry(entry)
                if (!file.isDirectory) {
                    BufferedInputStream(FileInputStream(file)).use { bis ->
                        var r: Int
                        while (bis.read(buffer).also { r = it } != -1) {
                            szOut.write(buffer, 0, r)
                            writtenBytes += r
                            val elapsedSec = ((System.currentTimeMillis() - startTime) / 1000L).coerceAtLeast(1L)
                            onProgress(writtenBytes, totalBytes, file.name, writtenBytes / elapsedSec)
                        }
                    }
                }
                szOut.closeArchiveEntry()
                if (file.isDirectory) {
                    file.listFiles()?.forEach { child ->
                        addFile(child, "$entryName/${child.name}")
                    }
                }
            }
            for (src in sourceFiles) {
                addFile(src, src.name)
            }
            szOut.finish()
        }
    }

    suspend fun extractSevenZ(
        archiveFile: File,
        destDir: File,
        canonicalDestDirPath: String,
        password: String?,
        onProgress: (Long, Long, String, Long) -> Unit,
        checkCancel: suspend () -> Unit,
    ): List<String> {
        val builder = SevenZFile.builder().setFile(archiveFile)
        if (!password.isNullOrEmpty()) builder.setPassword(password.toCharArray())
        val totalBytes = archiveFile.length().coerceAtLeast(1L)
        var extractedBytes = 0L
        val startTime = System.currentTimeMillis()
        val buffer = ByteArray(64 * 1024)
        val extracted = mutableListOf<String>()

        try {
            builder.get().use { sz ->
                var entry = sz.nextEntry
                while (entry != null) {
                    checkCancel()
                    val targetFile = resolveArchiveSafeTarget(destDir, canonicalDestDirPath, entry.name)
                    if (entry.isDirectory) {
                        targetFile.mkdirs()
                    } else {
                        targetFile.parentFile?.mkdirs()
                        BufferedOutputStream(FileOutputStream(targetFile)).use { output ->
                            var read: Int
                            while (sz.read(buffer).also { read = it } > 0) {
                                output.write(buffer, 0, read)
                                extractedBytes += read
                                val elapsedSec = ((System.currentTimeMillis() - startTime) / 1000L).coerceAtLeast(1L)
                                onProgress(
                                    extractedBytes.coerceAtMost(totalBytes),
                                    totalBytes,
                                    targetFile.name,
                                    extractedBytes / elapsedSec,
                                )
                            }
                        }
                        extracted.add(targetFile.absolutePath)
                    }
                    entry = sz.nextEntry
                }
            }
        } catch (t: Throwable) {
            if (t.message?.contains("Password", ignoreCase = true) == true) {
                throw ArchivePasswordRequiredException("Password required or incorrect for 7z archive")
            }
            throw t
        }
        return extracted
    }
}
