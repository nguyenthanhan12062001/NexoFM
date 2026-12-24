package com.nexo.filemanager.fileaccess

import com.github.junrar.Archive
import com.nexo.filemanager.core.model.ArchiveEntry
import org.apache.commons.compress.archivers.ArchiveInputStream
import org.apache.commons.compress.archivers.tar.TarArchiveEntry
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.apache.commons.compress.archivers.tar.TarArchiveOutputStream
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorInputStream
import org.apache.commons.compress.compressors.gzip.GzipCompressorInputStream
import org.apache.commons.compress.compressors.gzip.GzipCompressorOutputStream
import org.apache.commons.compress.compressors.xz.XZCompressorInputStream
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.nio.charset.Charset

internal object TarRarArchiveOps {

    fun listRarEntries(file: File): List<ArchiveEntry> {
        if (isRar5Signature(file)) {
            error("RAR5 format is proprietary and not supported for preview; RAR4 is supported.")
        }
        return Archive(file).use { rar ->
            rar.fileHeaders.map { h ->
                val rawName = h.fileName.replace('\\', '/')
                val cleanName = rawName.trimEnd('/').substringAfterLast('/')
                ArchiveEntry(
                    name = cleanName.ifEmpty { rawName },
                    path = rawName,
                    sizeBytes = h.fullUnpackSize.coerceAtLeast(0L),
                    compressedSizeBytes = h.fullPackSize.coerceAtLeast(0L),
                    modifiedAtMillis = h.mTime?.time ?: 0L,
                    isDirectory = h.isDirectory,
                )
            }
        }
    }

    fun listTarEntries(file: File, lowerName: String, charset: Charset): List<ArchiveEntry> {
        return openTarInputStream(file, lowerName, charset).use { tis ->
            val list = mutableListOf<ArchiveEntry>()
            var entry = tis.nextEntry
            while (entry != null) {
                val cleanName = entry.name.trimEnd('/').substringAfterLast('/')
                list.add(
                    ArchiveEntry(
                        name = cleanName.ifEmpty { entry.name },
                        path = entry.name,
                        sizeBytes = entry.size.coerceAtLeast(0L),
                        compressedSizeBytes = entry.size.coerceAtLeast(0L),
                        modifiedAtMillis = entry.lastModifiedDate?.time ?: 0L,
                        isDirectory = entry.isDirectory,
                    )
                )
                entry = tis.nextEntry
            }
            list
        }
    }

    fun extractSingleTarEntry(
        archiveFile: File,
        lowerName: String,
        entryPath: String,
        destFile: File,
        charset: Charset,
    ): File? {
        openTarInputStream(archiveFile, lowerName, charset).use { tis ->
            var entry = tis.nextEntry
            while (entry != null) {
                if (entry.name == entryPath && !entry.isDirectory) {
                    BufferedOutputStream(FileOutputStream(destFile)).use { output ->
                        tis.copyTo(output)
                    }
                    return destFile
                }
                entry = tis.nextEntry
            }
        }
        return null
    }

    suspend fun compressTar(
        sourceFiles: List<File>,
        destFile: File,
        totalBytes: Long,
        gzip: Boolean,
        charsetName: String,
        onProgress: (Long, Long, String, Long) -> Unit,
        checkCancel: suspend () -> Unit,
    ) {
        val baseOut = BufferedOutputStream(FileOutputStream(destFile))
        val wrapped = if (gzip) GzipCompressorOutputStream(baseOut) else baseOut
        val startTime = System.currentTimeMillis()
        var writtenBytes = 0L
        val buffer = ByteArray(64 * 1024)

        TarArchiveOutputStream(wrapped, charsetName).use { tos ->
            tos.setLongFileMode(TarArchiveOutputStream.LONGFILE_POSIX)
            tos.setBigNumberMode(TarArchiveOutputStream.BIGNUMBER_POSIX)
            suspend fun addTar(file: File, entryName: String) {
                checkCancel()
                val entry = TarArchiveEntry(file, entryName)
                tos.putArchiveEntry(entry)
                if (!file.isDirectory) {
                    BufferedInputStream(FileInputStream(file)).use { bis ->
                        var r: Int
                        while (bis.read(buffer).also { r = it } != -1) {
                            tos.write(buffer, 0, r)
                            writtenBytes += r
                            val elapsedSec = ((System.currentTimeMillis() - startTime) / 1000L).coerceAtLeast(1L)
                            onProgress(writtenBytes, totalBytes, file.name, writtenBytes / elapsedSec)
                        }
                    }
                }
                tos.closeArchiveEntry()
                if (file.isDirectory) {
                    file.listFiles()?.forEach { child ->
                        addTar(child, "$entryName/${child.name}")
                    }
                }
            }
            for (src in sourceFiles) {
                addTar(src, src.name)
            }
            tos.finish()
        }
    }

    suspend fun extractRar(
        archiveFile: File,
        destDir: File,
        canonicalDestDirPath: String,
        onProgress: (Long, Long, String, Long) -> Unit,
        checkCancel: suspend () -> Unit,
    ): List<String> {
        if (isRar5Signature(archiveFile)) {
            error("RAR5 format is not supported for extraction; RAR4 and ZIP/7z/TAR are supported.")
        }
        val extracted = mutableListOf<String>()
        val startTime = System.currentTimeMillis()
        var extractedBytes = 0L
        Archive(archiveFile).use { rar ->
            if (rar.isEncrypted) {
                throw ArchivePasswordRequiredException("Encrypted RAR archives are not supported")
            }
            val totalBytes = rar.fileHeaders.sumOf { it.fullUnpackSize.coerceAtLeast(0L) }.coerceAtLeast(1L)
            for (h in rar.fileHeaders) {
                checkCancel()
                val targetFile = resolveArchiveSafeTarget(destDir, canonicalDestDirPath, h.fileName)
                if (h.isDirectory) {
                    targetFile.mkdirs()
                } else {
                    targetFile.parentFile?.mkdirs()
                    BufferedOutputStream(FileOutputStream(targetFile)).use { output ->
                        rar.extractFile(h, output)
                    }
                    extractedBytes += h.fullUnpackSize.coerceAtLeast(0L)
                    val elapsedSec = ((System.currentTimeMillis() - startTime) / 1000L).coerceAtLeast(1L)
                    onProgress(extractedBytes, totalBytes, targetFile.name, extractedBytes / elapsedSec)
                    extracted.add(targetFile.absolutePath)
                }
            }
        }
        return extracted
    }

    suspend fun extractTar(
        archiveFile: File,
        lowerName: String,
        destDir: File,
        canonicalDestDirPath: String,
        charset: Charset,
        onProgress: (Long, Long, String, Long) -> Unit,
        checkCancel: suspend () -> Unit,
    ): List<String> {
        val extracted = mutableListOf<String>()
        val totalBytes = archiveFile.length().coerceAtLeast(1L)
        var extractedBytes = 0L
        val startTime = System.currentTimeMillis()
        val buffer = ByteArray(64 * 1024)

        openTarInputStream(archiveFile, lowerName, charset).use { tis ->
            var entry = tis.nextEntry
            while (entry != null) {
                checkCancel()
                val targetFile = resolveArchiveSafeTarget(destDir, canonicalDestDirPath, entry.name)
                if (entry.isDirectory) {
                    targetFile.mkdirs()
                } else {
                    targetFile.parentFile?.mkdirs()
                    BufferedOutputStream(FileOutputStream(targetFile)).use { output ->
                        var read: Int
                        while (tis.read(buffer).also { read = it } != -1) {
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
                entry = tis.nextEntry
            }
        }
        return extracted
    }

    suspend fun extractSingleStreamArchive(
        archiveFile: File,
        lowerName: String,
        destDir: File,
        canonicalDestDirPath: String,
        onProgress: (Long, Long, String, Long) -> Unit,
        checkCancel: suspend () -> Unit,
    ): List<String> {
        val outName = archiveFile.name.substringBeforeLast('.').ifBlank { "extracted_file" }
        val targetFile = resolveArchiveSafeTarget(destDir, canonicalDestDirPath, outName)
        targetFile.parentFile?.mkdirs()
        val bis = BufferedInputStream(FileInputStream(archiveFile))
        val compressorStream: InputStream = when {
            lowerName.endsWith(".gz") -> GzipCompressorInputStream(bis)
            lowerName.endsWith(".bz2") -> BZip2CompressorInputStream(bis)
            lowerName.endsWith(".xz") -> XZCompressorInputStream(bis)
            else -> bis
        }
        val buffer = ByteArray(64 * 1024)
        var written = 0L
        val total = archiveFile.length().coerceAtLeast(1L)
        val start = System.currentTimeMillis()
        compressorStream.use { input ->
            BufferedOutputStream(FileOutputStream(targetFile)).use { output ->
                var r: Int
                while (input.read(buffer).also { r = it } != -1) {
                    checkCancel()
                    output.write(buffer, 0, r)
                    written += r
                    val sec = ((System.currentTimeMillis() - start) / 1000L).coerceAtLeast(1L)
                    onProgress(written.coerceAtMost(total), total, targetFile.name, written / sec)
                }
            }
        }
        return listOf(targetFile.absolutePath)
    }

    private fun openTarInputStream(
        file: File,
        lowerName: String,
        charset: Charset,
    ): ArchiveInputStream<TarArchiveEntry> {
        val bis = BufferedInputStream(FileInputStream(file))
        val inner: InputStream = when {
            lowerName.endsWith(".tar.gz") || lowerName.endsWith(".tgz") -> GzipCompressorInputStream(bis)
            lowerName.endsWith(".tar.bz2") || lowerName.endsWith(".tbz2") -> BZip2CompressorInputStream(bis)
            lowerName.endsWith(".tar.xz") || lowerName.endsWith(".txz") -> XZCompressorInputStream(bis)
            else -> bis
        }
        return TarArchiveInputStream(inner, charset.name())
    }

    private fun isRar5Signature(file: File): Boolean {
        return runCatching {
            val sig = ByteArray(8)
            FileInputStream(file).use { it.read(sig) }
            sig.size == 8 &&
                sig[0] == 0x52.toByte() && sig[1] == 0x61.toByte() &&
                sig[2] == 0x72.toByte() && sig[3] == 0x21.toByte() &&
                sig[4] == 0x1A.toByte() && sig[5] == 0x07.toByte() &&
                sig[6] == 0x01.toByte() && sig[7] == 0x00.toByte()
        }.getOrDefault(false)
    }
}
