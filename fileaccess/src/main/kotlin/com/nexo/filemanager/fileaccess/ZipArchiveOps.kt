package com.nexo.filemanager.fileaccess

import com.nexo.filemanager.core.model.ArchiveEntry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import net.lingala.zip4j.ZipFile as Zip4jFile
import net.lingala.zip4j.exception.ZipException
import net.lingala.zip4j.model.ZipParameters
import net.lingala.zip4j.model.enums.AesKeyStrength
import net.lingala.zip4j.model.enums.CompressionLevel
import net.lingala.zip4j.model.enums.EncryptionMethod
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.nio.charset.Charset

internal object ZipArchiveOps {

    fun listZipEntries(file: File, password: String?, charset: Charset): List<ArchiveEntry> {
        val z4j = Zip4jFile(file).apply {
            this.charset = charset
            if (!password.isNullOrEmpty()) setPassword(password.toCharArray())
        }
        return z4j.fileHeaders.map { h ->
            val cleanName = h.fileName.trimEnd('/').substringAfterLast('/')
            ArchiveEntry(
                name = cleanName.ifEmpty { h.fileName },
                path = h.fileName,
                sizeBytes = h.uncompressedSize.coerceAtLeast(0L),
                compressedSizeBytes = h.compressedSize.coerceAtLeast(0L),
                modifiedAtMillis = h.lastModifiedTimeEpoch.coerceAtLeast(0L),
                isDirectory = h.isDirectory,
                crc = h.crc,
            )
        }
    }

    fun extractSingleZipEntry(
        archiveFile: File,
        entryPath: String,
        destFile: File,
        password: String?,
        charset: Charset,
    ): File? {
        val z4j = Zip4jFile(archiveFile).apply {
            this.charset = charset
            if (!password.isNullOrEmpty()) setPassword(password.toCharArray())
        }
        val header = z4j.getFileHeader(entryPath) ?: return null
        if (header.isEncrypted && password.isNullOrEmpty()) {
            throw ArchivePasswordRequiredException("Password required for ZIP entry")
        }
        return try {
            z4j.getInputStream(header).use { input ->
                BufferedOutputStream(FileOutputStream(destFile)).use { output ->
                    input.copyTo(output)
                }
            }
            destFile
        } catch (ze: ZipException) {
            destFile.delete()
            if (ze.type == ZipException.Type.WRONG_PASSWORD) {
                throw ArchivePasswordRequiredException("Wrong or missing password")
            }
            throw ze
        }
    }

    suspend fun deleteZipEntries(
        archivePath: String,
        entryPaths: List<String>,
        password: String? = null,
        charsetName: String = "UTF-8",
    ) = withContext(Dispatchers.IO) {
        if (entryPaths.isEmpty()) return@withContext
        val archiveFile = File(archivePath)
        if (!archiveFile.exists()) error("Archive file not found: $archivePath")
        val charset = runCatching { Charset.forName(charsetName) }.getOrDefault(Charsets.UTF_8)
        val zipFile = Zip4jFile(archiveFile).apply {
            this.charset = charset
            if (!password.isNullOrEmpty()) setPassword(password.toCharArray())
        }
        val headers = zipFile.fileHeaders
        if (headers.any { it.isEncrypted } && password.isNullOrEmpty()) {
            throw ArchivePasswordRequiredException("Password required to modify encrypted ZIP")
        }
        val toRemove = collectMatchingZipHeaderNames(headers.map { it.fileName }, entryPaths)
        if (toRemove.isEmpty()) return@withContext
        try {
            zipFile.removeFiles(toRemove)
        } catch (ze: ZipException) {
            if (ze.type == ZipException.Type.WRONG_PASSWORD) {
                throw ArchivePasswordRequiredException("Incorrect password for ZIP archive")
            }
            throw ze
        }
    }

    suspend fun addFilesToZip(
        archivePath: String,
        sourcePaths: List<String>,
        targetFolderInZip: String = "",
        password: String? = null,
        charsetName: String = "UTF-8",
        onProgress: (Long, Long, String, Long) -> Unit = { _, _, _, _ -> },
        checkCancel: suspend () -> Unit = {},
    ) = withContext(Dispatchers.IO) {
        val archiveFile = File(archivePath)
        if (!archiveFile.exists()) error("Archive file not found: $archivePath")
        val sourceFiles = sourcePaths.map { File(it) }.filter { it.exists() }
        if (sourceFiles.isEmpty()) return@withContext
        val charset = runCatching { Charset.forName(charsetName) }.getOrDefault(Charsets.UTF_8)
        val zipFile = Zip4jFile(archiveFile).apply {
            this.charset = charset
            if (!password.isNullOrEmpty()) setPassword(password.toCharArray())
        }
        val headers = runCatching { zipFile.fileHeaders }.getOrDefault(emptyList())
        if (headers.any { it.isEncrypted } && password.isNullOrEmpty()) {
            throw ArchivePasswordRequiredException("Password required to modify encrypted ZIP")
        }
        val cleanRoot = targetFolderInZip.trim('/').takeIf { it.isNotEmpty() }
        val params = ZipParameters().apply {
            compressionLevel = CompressionLevel.NORMAL
            if (cleanRoot != null) {
                rootFolderNameInZip = cleanRoot
            }
            if (!password.isNullOrEmpty()) {
                isEncryptFiles = true
                encryptionMethod = EncryptionMethod.AES
                aesKeyStrength = AesKeyStrength.KEY_STRENGTH_256
            }
        }
        var totalBytes = 0L
        fun calcSize(f: File) {
            if (f.isDirectory) f.listFiles()?.forEach { calcSize(it) } else totalBytes += f.length()
        }
        sourceFiles.forEach { calcSize(it) }
        val start = System.currentTimeMillis()
        var done = 0L
        try {
            for (src in sourceFiles) {
                checkCancel()
                if (src.isDirectory) {
                    zipFile.addFolder(src, params)
                    var dirBytes = 0L
                    src.walkTopDown().filter { it.isFile }.forEach { dirBytes += it.length() }
                    done += dirBytes
                } else {
                    zipFile.addFile(src, params)
                    done += src.length()
                }
                val sec = ((System.currentTimeMillis() - start) / 1000L).coerceAtLeast(1L)
                onProgress(
                    done.coerceAtMost(totalBytes.coerceAtLeast(1L)),
                    totalBytes.coerceAtLeast(1L),
                    src.name,
                    done / sec,
                )
            }
        } catch (ze: ZipException) {
            if (ze.type == ZipException.Type.WRONG_PASSWORD) {
                throw ArchivePasswordRequiredException("Incorrect password for ZIP archive")
            }
            throw ze
        }
    }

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
    ): List<String> = withContext(Dispatchers.IO) {
        if (selectedEntryPaths.isEmpty()) return@withContext emptyList()
        val archiveFile = File(archivePath)
        if (!archiveFile.exists()) error("Archive file not found: $archivePath")
        val destDir = File(destDirPath).apply { mkdirs() }
        val canonicalDestDirPath = destDir.canonicalPath
        val charset = runCatching { Charset.forName(charsetName) }.getOrDefault(Charsets.UTF_8)

        val zipFile = Zip4jFile(archiveFile).apply {
            this.charset = charset
            if (!password.isNullOrEmpty()) setPassword(password.toCharArray())
        }
        val headers = zipFile.fileHeaders
        if (headers.any { it.isEncrypted } && password.isNullOrEmpty()) {
            throw ArchivePasswordRequiredException("Password required for encrypted ZIP")
        }
        val matchedNames = collectMatchingZipHeaderNames(headers.map { it.fileName }, selectedEntryPaths).toSet()
        val matchedHeaders = headers.filter { it.fileName in matchedNames }
        val totalBytes = matchedHeaders.sumOf { it.uncompressedSize.coerceAtLeast(0L) }.coerceAtLeast(1L)
        var extractedBytes = 0L
        val start = System.currentTimeMillis()
        val buffer = ByteArray(64 * 1024)
        val extracted = mutableListOf<String>()
        val cleanStrip = stripPrefix.trim('/').let { if (it.isEmpty()) "" else "$it/" }

        try {
            for (h in matchedHeaders) {
                checkCancel()
                val relPath = if (cleanStrip.isNotEmpty() && h.fileName.startsWith(cleanStrip)) {
                    h.fileName.removePrefix(cleanStrip)
                } else {
                    h.fileName
                }
                if (relPath.isBlank()) continue
                val targetFile = resolveArchiveSafeTarget(destDir, canonicalDestDirPath, relPath)
                if (h.isDirectory) {
                    targetFile.mkdirs()
                } else {
                    targetFile.parentFile?.mkdirs()
                    zipFile.getInputStream(h).use { input ->
                        BufferedOutputStream(FileOutputStream(targetFile)).use { output ->
                            var r: Int
                            while (input.read(buffer).also { r = it } != -1) {
                                output.write(buffer, 0, r)
                                extractedBytes += r
                                val sec = ((System.currentTimeMillis() - start) / 1000L).coerceAtLeast(1L)
                                onProgress(extractedBytes, totalBytes, targetFile.name, extractedBytes / sec)
                            }
                        }
                    }
                    extracted.add(targetFile.absolutePath)
                }
            }
            if (removeFromZipAfterExtract && matchedNames.isNotEmpty()) {
                zipFile.removeFiles(matchedNames.toList())
            }
        } catch (ze: ZipException) {
            if (ze.type == ZipException.Type.WRONG_PASSWORD) {
                throw ArchivePasswordRequiredException("Incorrect password for ZIP archive")
            }
            throw ze
        }
        extracted
    }

    suspend fun compressZip4j(
        sourceFiles: List<File>,
        destFile: File,
        compressionLevel: Int,
        password: String?,
        charsetName: String,
        totalBytes: Long,
        onProgress: (Long, Long, String, Long) -> Unit,
        checkCancel: suspend () -> Unit,
    ) {
        val charset = runCatching { Charset.forName(charsetName) }.getOrDefault(Charsets.UTF_8)
        val zipFile = Zip4jFile(destFile).apply {
            this.charset = charset
            if (!password.isNullOrEmpty()) setPassword(password.toCharArray())
        }
        val params = ZipParameters().apply {
            this.compressionLevel = when {
                compressionLevel <= 0 -> CompressionLevel.NO_COMPRESSION
                compressionLevel <= 3 -> CompressionLevel.FAST
                compressionLevel <= 6 -> CompressionLevel.NORMAL
                else -> CompressionLevel.MAXIMUM
            }
            if (!password.isNullOrEmpty()) {
                isEncryptFiles = true
                encryptionMethod = EncryptionMethod.AES
                aesKeyStrength = AesKeyStrength.KEY_STRENGTH_256
            }
        }
        val startTime = System.currentTimeMillis()
        var doneBytes = 0L

        for (src in sourceFiles) {
            checkCancel()
            if (src.isDirectory) {
                zipFile.addFolder(src, params)
            } else {
                zipFile.addFile(src, params)
                doneBytes += src.length()
            }
            val elapsedSec = ((System.currentTimeMillis() - startTime) / 1000L).coerceAtLeast(1L)
            onProgress(doneBytes.coerceAtMost(totalBytes), totalBytes, src.name, doneBytes / elapsedSec)
        }
    }

    suspend fun extractZip4j(
        archiveFile: File,
        destDir: File,
        canonicalDestDirPath: String,
        password: String?,
        charset: Charset,
        onProgress: (Long, Long, String, Long) -> Unit,
        checkCancel: suspend () -> Unit,
    ): List<String> {
        val zipFile = Zip4jFile(archiveFile).apply {
            this.charset = charset
            if (!password.isNullOrEmpty()) setPassword(password.toCharArray())
        }
        val headers = zipFile.fileHeaders
        if (headers.any { it.isEncrypted } && password.isNullOrEmpty()) {
            throw ArchivePasswordRequiredException("Password required for encrypted ZIP")
        }
        val totalBytes = headers.sumOf { it.uncompressedSize.coerceAtLeast(0L) }.coerceAtLeast(1L)
        var extractedBytes = 0L
        val startTime = System.currentTimeMillis()
        val buffer = ByteArray(64 * 1024)
        val extracted = mutableListOf<String>()

        try {
            for (h in headers) {
                checkCancel()
                val targetFile = resolveArchiveSafeTarget(destDir, canonicalDestDirPath, h.fileName)
                if (h.isDirectory) {
                    targetFile.mkdirs()
                } else {
                    targetFile.parentFile?.mkdirs()
                    zipFile.getInputStream(h).use { input ->
                        BufferedOutputStream(FileOutputStream(targetFile)).use { output ->
                            var read: Int
                            while (input.read(buffer).also { read = it } != -1) {
                                output.write(buffer, 0, read)
                                extractedBytes += read
                                val elapsedSec = ((System.currentTimeMillis() - startTime) / 1000L).coerceAtLeast(1L)
                                onProgress(extractedBytes, totalBytes, targetFile.name, extractedBytes / elapsedSec)
                            }
                        }
                    }
                    extracted.add(targetFile.absolutePath)
                }
            }
        } catch (ze: ZipException) {
            if (ze.type == ZipException.Type.WRONG_PASSWORD) {
                throw ArchivePasswordRequiredException("Incorrect password for ZIP archive")
            }
            throw ze
        }
        return extracted
    }

    private fun collectMatchingZipHeaderNames(
        allHeaderNames: List<String>,
        selectedEntryPaths: List<String>,
    ): List<String> {
        val exactSet = HashSet<String>(selectedEntryPaths.size * 2)
        val dirPrefixes = ArrayList<String>()
        for (raw in selectedEntryPaths) {
            val normalized = raw.replace('\\', '/')
            exactSet.add(normalized)
            val trimmed = normalized.trimEnd('/')
            if (trimmed.isNotEmpty()) {
                exactSet.add("$trimmed/")
                dirPrefixes.add("$trimmed/")
            }
        }
        return allHeaderNames.filter { name ->
            name in exactSet || dirPrefixes.any { name.startsWith(it) }
        }
    }
}
