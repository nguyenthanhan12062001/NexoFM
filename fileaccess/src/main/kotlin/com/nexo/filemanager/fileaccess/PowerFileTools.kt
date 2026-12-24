package com.nexo.filemanager.fileaccess

import android.content.Context
import android.net.Uri
import com.nexo.filemanager.core.model.BatchRenameMode
import com.nexo.filemanager.core.model.BatchRenamePreviewItem
import com.nexo.filemanager.core.model.DeepFileProperties
import com.nexo.filemanager.core.model.FileChecksumResult
import com.nexo.filemanager.core.model.FileEntry
import com.nexo.filemanager.nativecore.NativeCore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.nio.charset.Charset
import java.nio.file.Files
import java.nio.file.attribute.PosixFilePermission
import java.security.MessageDigest
import java.util.Locale

class PowerFileTools(
    private val context: Context,
    private val shizukuManager: ShizukuManager? = null,
    private val isShizukuEnabled: () -> Boolean = { false },
    private val fileOps: FileOperationsExecutor,
) {
    private fun canUseShizuku(): Boolean =
        isShizukuEnabled() && shizukuManager?.state?.value?.isGranted == true

    suspend fun computeDeepProperties(entry: FileEntry): DeepFileProperties = withContext(Dispatchers.IO) {
        if (entry.isSafUri) {
            return@withContext DeepFileProperties(
                totalBytes = entry.sizeBytes,
                fileCount = if (entry.isDirectory) 0L else 1L,
                dirCount = if (entry.isDirectory) 1L else 0L,
                posixMode = -1,
                isCalculating = false,
            )
        }
        val stats = if (entry.isDirectory) {
            NativeCore.computeRecursiveStats(entry.path, includeHidden = true)
        } else {
            com.nexo.filemanager.nativecore.RecursiveStats(entry.sizeBytes, 1L, 0L)
        }
        val mode = NativeCore.getPosixMode(entry.path)
        DeepFileProperties(
            totalBytes = stats.totalBytes,
            fileCount = stats.fileCount,
            dirCount = stats.dirCount,
            posixMode = mode,
            checksum = null,
            isCalculating = false,
        )
    }

    suspend fun computeChecksums(entry: FileEntry): FileChecksumResult = withContext(Dispatchers.IO) {
        if (entry.isDirectory) return@withContext FileChecksumResult()
        val md5 = MessageDigest.getInstance("MD5")
        val sha1 = MessageDigest.getInstance("SHA-1")
        val sha256 = MessageDigest.getInstance("SHA-256")
        val buf = ByteArray(64 * 1024)

        val opened = runCatching {
            val stream = if (entry.isSafUri) {
                context.contentResolver.openInputStream(Uri.parse(entry.path))
            } else {
                val f = File(entry.path)
                if (f.canRead()) FileInputStream(f) else null
            }
            if (stream != null) {
                stream.use { input ->
                    var read: Int
                    while (input.read(buf).also { read = it } != -1) {
                        md5.update(buf, 0, read)
                        sha1.update(buf, 0, read)
                        sha256.update(buf, 0, read)
                    }
                }
                true
            } else false
        }.getOrDefault(false)

        if (!opened) return@withContext FileChecksumResult()

        FileChecksumResult(
            md5 = md5.digest().joinToString("") { "%02x".format(it) },
            sha1 = sha1.digest().joinToString("") { "%02x".format(it) },
            sha256 = sha256.digest().joinToString("") { "%02x".format(it) },
        )
    }

    suspend fun readEditableText(
        entry: FileEntry,
        charsetName: String = "UTF-8",
        maxBytes: Int = 512 * 1024,
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val charset = runCatching { Charset.forName(charsetName) }.getOrDefault(Charsets.UTF_8)
            val bytes = if (entry.isSafUri) {
                context.contentResolver.openInputStream(Uri.parse(entry.path))?.use { input ->
                    val out = java.io.ByteArrayOutputStream()
                    val buf = ByteArray(16 * 1024)
                    var total = 0
                    while (total < maxBytes) {
                        val r = input.read(buf, 0, minOf(buf.size, maxBytes - total))
                        if (r <= 0) break
                        out.write(buf, 0, r)
                        total += r
                    }
                    out.toByteArray()
                } ?: ByteArray(0)
            } else {
                val file = File(entry.path)
                if (file.isFile && file.canRead()) {
                    file.inputStream().use { input ->
                        val cap = minOf(file.length(), maxBytes.toLong()).toInt().coerceAtLeast(0)
                        val buf = ByteArray(cap)
                        var offset = 0
                        while (offset < cap) {
                            val r = input.read(buf, offset, cap - offset)
                            if (r <= 0) break
                            offset += r
                        }
                        if (offset == buf.size) buf else buf.copyOf(offset)
                    }
                } else if (canUseShizuku()) {
                    shizukuManager?.readHeadBytes(entry.path, maxBytes)?.getOrThrow() ?: ByteArray(0)
                } else {
                    error("Cannot read ${entry.name}")
                }
            }
            String(bytes, charset)
        }
    }

    suspend fun saveTextFile(
        entry: FileEntry,
        content: String,
        charsetName: String = "UTF-8",
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val charset = runCatching { Charset.forName(charsetName) }.getOrDefault(Charsets.UTF_8)
            val data = content.toByteArray(charset)
            if (entry.isSafUri) {
                context.contentResolver.openOutputStream(Uri.parse(entry.path), "wt")?.use { out ->
                    out.write(data)
                    out.flush()
                } ?: error("Unable to open SAF output stream")
            } else {
                val file = File(entry.path)
                val writtenDirect = runCatching {
                    FileOutputStream(file, false).use { out ->
                        out.write(data)
                        out.flush()
                    }
                    true
                }.getOrDefault(false)
                if (!writtenDirect) {
                    if (canUseShizuku()) {
                        val tempFile = File(context.cacheDir, "nexo_save_${System.currentTimeMillis()}.tmp")
                        try {
                            tempFile.writeBytes(data)
                            val ok = shizukuManager?.copy(tempFile.absolutePath, entry.path) == true
                            if (!ok) error("Shizuku write failed for ${entry.name}")
                        } finally {
                            tempFile.delete()
                        }
                    } else {
                        error("Write permission denied for ${entry.name}")
                    }
                }
            }
        }
    }

    suspend fun readHexPreview(entry: FileEntry, maxBytes: Int = 4096): String = withContext(Dispatchers.IO) {
        runCatching {
            val bytes = if (entry.isSafUri) {
                context.contentResolver.openInputStream(Uri.parse(entry.path))?.use { input ->
                    val buf = ByteArray(maxBytes)
                    val r = input.read(buf)
                    if (r > 0) buf.copyOf(r) else ByteArray(0)
                } ?: ByteArray(0)
            } else {
                val f = File(entry.path)
                if (f.canRead()) {
                    f.inputStream().use { input ->
                        val buf = ByteArray(maxBytes)
                        val r = input.read(buf)
                        if (r > 0) buf.copyOf(r) else ByteArray(0)
                    }
                } else if (canUseShizuku()) {
                    shizukuManager?.readHeadBytes(entry.path, maxBytes)?.getOrDefault(ByteArray(0)) ?: ByteArray(0)
                } else ByteArray(0)
            }
            formatHexDump(bytes)
        }.getOrDefault("")
    }

    fun formatHexDump(bytes: ByteArray): String {
        if (bytes.isEmpty()) return ""
        val sb = StringBuilder()
        var offset = 0
        while (offset < bytes.size) {
            sb.append(String.format(Locale.ROOT, "%06X  ", offset))
            val ascii = StringBuilder()
            for (i in 0 until 16) {
                if (offset + i < bytes.size) {
                    val b = bytes[offset + i].toInt() and 0xFF
                    sb.append(String.format(Locale.ROOT, "%02X ", b))
                    ascii.append(if (b in 32..126) b.toChar() else '.')
                } else {
                    sb.append("   ")
                }
                if (i == 7) sb.append(' ')
            }
            sb.append(" |").append(ascii).append("|\n")
            offset += 16
        }
        return sb.toString()
    }

    suspend fun createEmptyFile(parentPath: String, fileName: String): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val target = File(parentPath, fileName.trim())
            if (target.exists()) error("File already exists: ${target.name}")
            val created = runCatching { target.createNewFile() }.getOrDefault(false)
            if (!created) {
                if (canUseShizuku()) {
                    val temp = File(context.cacheDir, "nexo_empty_${System.currentTimeMillis()}.tmp")
                    try {
                        temp.createNewFile()
                        val ok = shizukuManager?.copy(temp.absolutePath, target.absolutePath) == true
                        if (!ok) error("Failed to create file: ${target.name}")
                    } finally {
                        temp.delete()
                    }
                } else {
                    error("Failed to create file: ${target.name}")
                }
            }
            target
        }
    }

    suspend fun applyChmod(path: String, octalMode: Int): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val permSet = mutableSetOf<PosixFilePermission>()
            if ((octalMode and 0b100_000_000) != 0) permSet.add(PosixFilePermission.OWNER_READ)
            if ((octalMode and 0b010_000_000) != 0) permSet.add(PosixFilePermission.OWNER_WRITE)
            if ((octalMode and 0b001_000_000) != 0) permSet.add(PosixFilePermission.OWNER_EXECUTE)
            if ((octalMode and 0b000_100_000) != 0) permSet.add(PosixFilePermission.GROUP_READ)
            if ((octalMode and 0b000_010_000) != 0) permSet.add(PosixFilePermission.GROUP_WRITE)
            if ((octalMode and 0b000_001_000) != 0) permSet.add(PosixFilePermission.GROUP_EXECUTE)
            if ((octalMode and 0b000_000_100) != 0) permSet.add(PosixFilePermission.OTHERS_READ)
            if ((octalMode and 0b000_000_010) != 0) permSet.add(PosixFilePermission.OTHERS_WRITE)
            if ((octalMode and 0b000_000_001) != 0) permSet.add(PosixFilePermission.OTHERS_EXECUTE)

            val doneLocal = runCatching {
                Files.setPosixFilePermissions(File(path).toPath(), permSet)
                true
            }.getOrDefault(false)
            if (!doneLocal) {
                if (canUseShizuku()) {
                    // Fallback info: Shizuku IPC exposes copy/move/delete/mkdirs
                    error("POSIX chmod requires direct ownership or root shell")
                } else {
                    error("Permission denied")
                }
            }
        }
    }

    fun buildBatchRenamePreview(
        entries: List<FileEntry>,
        mode: BatchRenameMode,
        paramA: String,
        paramB: String,
        startIndex: Int = 1,
    ): List<BatchRenamePreviewItem> {
        val sorted = entries.sortedBy { it.name.lowercase(Locale.ROOT) }
        val proposedNames = mutableSetOf<String>()
        return sorted.mapIndexed { idx, entry ->
            val lastDot = entry.name.lastIndexOf('.')
            val hasExtension = !entry.isDirectory && lastDot > 0 && lastDot < entry.name.length - 1
            val baseName = if (hasExtension) entry.name.substring(0, lastDot) else entry.name
            val extSuffix = if (hasExtension) entry.name.substring(lastDot) else ""

            val renamedBase = when (mode) {
                BatchRenameMode.PREFIX_SUFFIX -> "${paramA}${baseName}${paramB}"
                BatchRenameMode.FIND_REPLACE -> if (paramA.isEmpty()) baseName else baseName.replace(paramA, paramB)
                BatchRenameMode.NUMBERING -> {
                    val prefix = paramA.ifBlank { "File_" }
                    val num = (startIndex + idx).toString().padStart(3, '0')
                    "$prefix$num"
                }
                BatchRenameMode.LOWER_UPPER -> when (paramA.lowercase(Locale.ROOT)) {
                    "upper" -> baseName.uppercase(Locale.ROOT)
                    "title" -> baseName.split(' ', '_', '-').joinToString(" ") { w ->
                        w.replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.ROOT) else it.toString() }
                    }
                    else -> baseName.lowercase(Locale.ROOT)
                }
            }
            val finalName = (renamedBase.trim().ifEmpty { baseName }) + extSuffix
            val dup = !proposedNames.add(finalName.lowercase(Locale.ROOT))
            val candidateFile = File(entry.parentPath, finalName)
            val isCaseOnlySelfRename = finalName != entry.name &&
                finalName.equals(entry.name, ignoreCase = true) &&
                runCatching { candidateFile.canonicalFile == File(entry.path).canonicalFile }.getOrDefault(false)
            val existsOnDisk = finalName != entry.name && candidateFile.exists() && !isCaseOnlySelfRename
            BatchRenamePreviewItem(
                entry = entry,
                newName = finalName,
                hasConflict = dup || existsOnDisk,
            )
        }
    }

    suspend fun executeBatchRename(items: List<BatchRenamePreviewItem>): Pair<Int, Int> = withContext(Dispatchers.IO) {
        var ok = 0
        var fail = 0
        for (item in items) {
            if (item.hasConflict || item.newName == item.entry.name) continue
            val res = fileOps.rename(item.entry.path, item.newName)
            if (res.isSuccess) ok++ else fail++
        }
        ok to fail
    }
}
