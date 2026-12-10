package com.nexo.filemanager.fileaccess

import android.content.Context
import com.github.junrar.Archive
import com.nexo.filemanager.core.model.ArchiveEntry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import net.lingala.zip4j.ZipFile as Zip4jFile
import net.lingala.zip4j.exception.ZipException
import net.lingala.zip4j.model.ZipParameters
import net.lingala.zip4j.model.enums.AesKeyStrength
import net.lingala.zip4j.model.enums.CompressionLevel
import net.lingala.zip4j.model.enums.EncryptionMethod
import org.apache.commons.compress.archivers.ArchiveInputStream
import org.apache.commons.compress.archivers.sevenz.SevenZMethod
import org.apache.commons.compress.archivers.sevenz.SevenZOutputFile
import org.apache.commons.compress.archivers.sevenz.SevenZFile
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
import java.util.Locale

class ArchivePasswordRequiredException(message: String) : Exception(message)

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
            isZipContainer(lower) -> listZipEntries(file, password, charset)
            lower.endsWith(".7z") -> listSevenZEntries(file, password)
            lower.endsWith(".rar") -> listRarEntries(file)
            lower.endsWith(".tar") || lower.endsWith(".tar.gz") || lower.endsWith(".tgz") ||
                lower.endsWith(".tar.bz2") || lower.endsWith(".tbz2") ||
                lower.endsWith(".tar.xz") || lower.endsWith(".txz") -> listTarEntries(file, lower, charset)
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
            else -> listZipEntries(file, password, charset)
        }
        results.sortedWith(compareByDescending<ArchiveEntry> { it.isDirectory }.thenBy { it.name.lowercase(Locale.ROOT) })
    }

    private fun listZipEntries(file: File, password: String?, charset: Charset): List<ArchiveEntry> {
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

    private fun listSevenZEntries(file: File, password: String?): List<ArchiveEntry> {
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

    private fun listRarEntries(file: File): List<ArchiveEntry> {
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

    private fun listTarEntries(file: File, lowerName: String, charset: Charset): List<ArchiveEntry> {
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
            isZipContainer(lower) -> {
                val z4j = Zip4jFile(archiveFile).apply {
                    this.charset = charset
                    if (!password.isNullOrEmpty()) setPassword(password.toCharArray())
                }
                val header = z4j.getFileHeader(entryPath) ?: return@withContext null
                if (header.isEncrypted && password.isNullOrEmpty()) {
                    throw ArchivePasswordRequiredException("Password required for ZIP entry")
                }
                try {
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
            lower.endsWith(".7z") -> {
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
                            return@withContext destFile
                        }
                        entry = sz.nextEntry
                    }
                }
                null
            }
            lower.endsWith(".tar") || lower.endsWith(".tar.gz") || lower.endsWith(".tgz") ||
                lower.endsWith(".tar.bz2") || lower.endsWith(".tbz2") ||
                lower.endsWith(".tar.xz") || lower.endsWith(".txz") -> {
                openTarInputStream(archiveFile, lower, charset).use { tis ->
                    var entry = tis.nextEntry
                    while (entry != null) {
                        if (entry.name == entryPath && !entry.isDirectory) {
                            BufferedOutputStream(FileOutputStream(destFile)).use { output ->
                                tis.copyTo(output)
                            }
                            return@withContext destFile
                        }
                        entry = tis.nextEntry
                    }
                }
                null
            }
            else -> null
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
                onProgress(done.coerceAtMost(totalBytes.coerceAtLeast(1L)), totalBytes.coerceAtLeast(1L), src.name, done / sec)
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
                val targetFile = resolveSafeTarget(destDir, canonicalDestDirPath, relPath)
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

        val stagingDir = File(tempArchiveCacheDir, "zip_move_${System.nanoTime()}").apply { mkdirs() }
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
                if (isMove) {
                    deleteZipEntries(archivePath, selectedEntryPaths, password, charsetName)
                }
                addFilesToZip(
                    archivePath = archivePath,
                    sourcePaths = stagedChildren,
                    targetFolderInZip = cleanTarget,
                    password = password,
                    charsetName = charsetName,
                    onProgress = onProgress,
                    checkCancel = checkCancel,
                )
            }
        } finally {
            runCatching { stagingDir.deleteRecursively() }
        }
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
        val destFile = File(destArchivePath)
        destFile.parentFile?.mkdirs()
        if (destFile.exists()) destFile.delete()

        val sourceFiles = sources.map { File(it) }.filter { it.exists() }
        if (sourceFiles.isEmpty()) error("No valid source files to compress")

        var totalBytes = 0L
        fun calcSize(f: File) {
            if (f.isDirectory) f.listFiles()?.forEach { calcSize(it) } else totalBytes += f.length()
        }
        sourceFiles.forEach { calcSize(it) }

        val fmt = format.uppercase(Locale.ROOT)
        try {
            when {
                fmt.contains("7Z") -> compressSevenZ(
                    sourceFiles, destFile, totalBytes, sevenZipMethodName, onProgress, checkCancel
                )
                fmt.contains("TAR.GZ") || fmt.contains("TGZ") -> compressTar(
                    sourceFiles, destFile, totalBytes, gzip = true, charsetName = charsetName, onProgress, checkCancel
                )
                fmt.contains("TAR") -> compressTar(
                    sourceFiles, destFile, totalBytes, gzip = false, charsetName = charsetName, onProgress, checkCancel
                )
                else -> compressZip4j(
                    sourceFiles, destFile, compressionLevel, password, charsetName, totalBytes, onProgress, checkCancel
                )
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

    private suspend fun compressZip4j(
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

    private suspend fun compressSevenZ(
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

    private suspend fun compressTar(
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
            isZipContainer(lower) -> extractZip4j(
                archiveFile, destDir, canonicalDestDirPath, password, charset, onProgress, checkCancel
            )
            lower.endsWith(".7z") -> extractSevenZ(
                archiveFile, destDir, canonicalDestDirPath, password, onProgress, checkCancel
            )
            lower.endsWith(".rar") -> extractRar(
                archiveFile, destDir, canonicalDestDirPath, onProgress, checkCancel
            )
            lower.endsWith(".tar") || lower.endsWith(".tar.gz") || lower.endsWith(".tgz") ||
                lower.endsWith(".tar.bz2") || lower.endsWith(".tbz2") ||
                lower.endsWith(".tar.xz") || lower.endsWith(".txz") -> extractTar(
                archiveFile, lower, destDir, canonicalDestDirPath, charset, onProgress, checkCancel
            )
            lower.endsWith(".gz") || lower.endsWith(".bz2") || lower.endsWith(".xz") -> extractSingleStreamArchive(
                archiveFile, lower, destDir, canonicalDestDirPath, onProgress, checkCancel
            )
            else -> extractZip4j(
                archiveFile, destDir, canonicalDestDirPath, password, charset, onProgress, checkCancel
            )
        }
        onProgress(100L, 100L, "", 0L)
        extracted
    }

    private fun resolveSafeTarget(destDir: File, canonicalDestDirPath: String, entryName: String): File {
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

    private suspend fun extractZip4j(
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
                val targetFile = resolveSafeTarget(destDir, canonicalDestDirPath, h.fileName)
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

    private suspend fun extractSevenZ(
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
                    val targetFile = resolveSafeTarget(destDir, canonicalDestDirPath, entry.name)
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
                                onProgress(extractedBytes.coerceAtMost(totalBytes), totalBytes, targetFile.name, extractedBytes / elapsedSec)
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

    private suspend fun extractRar(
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
                val targetFile = resolveSafeTarget(destDir, canonicalDestDirPath, h.fileName)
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

    private suspend fun extractTar(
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
                val targetFile = resolveSafeTarget(destDir, canonicalDestDirPath, entry.name)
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
                            onProgress(extractedBytes.coerceAtMost(totalBytes), totalBytes, targetFile.name, extractedBytes / elapsedSec)
                        }
                    }
                    extracted.add(targetFile.absolutePath)
                }
                entry = tis.nextEntry
            }
        }
        return extracted
    }

    private suspend fun extractSingleStreamArchive(
        archiveFile: File,
        lowerName: String,
        destDir: File,
        canonicalDestDirPath: String,
        onProgress: (Long, Long, String, Long) -> Unit,
        checkCancel: suspend () -> Unit,
    ): List<String> {
        val outName = archiveFile.name.substringBeforeLast('.').ifBlank { "extracted_file" }
        val targetFile = resolveSafeTarget(destDir, canonicalDestDirPath, outName)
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

    private fun openTarInputStream(file: File, lowerName: String, charset: Charset): ArchiveInputStream<TarArchiveEntry> {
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
