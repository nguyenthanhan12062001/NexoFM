package com.nexo.filemanager.fileaccess.fs

import com.nexo.filemanager.core.format.FileClassifier
import com.nexo.filemanager.core.fs.FileRef
import com.nexo.filemanager.core.fs.FsCapability
import com.nexo.filemanager.core.fs.NexoFileSystem
import com.nexo.filemanager.core.model.FileEntry
import com.nexo.filemanager.nativecore.NativeCore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.io.OutputStream

class LocalNativeFs(
    private val defaultVolumeId: String = "internal",
) : NexoFileSystem {
    override val scheme: String = FileRef.SCHEME_FILE

    override val capabilities: Set<FsCapability> = setOf(
        FsCapability.READ,
        FsCapability.WRITE,
        FsCapability.RENAME,
        FsCapability.MKDIR,
        FsCapability.DELETE,
        FsCapability.RANDOM_ACCESS,
    )

    override fun list(dir: FileRef, showHidden: Boolean): Flow<FileEntry> = flow {
        val dirPath = dir.rawPath
        val base = dirPath.trimEnd('/').ifEmpty { "/" }
        val scanned = NativeCore.scanDirectory(
            dirPath = dirPath,
            includeHidden = showHidden,
            eagerStat = true,
        )
        for (item in scanned) {
            val fullPath = if (base == "/") "/${item.name}" else "$base/${item.name}"
            val ext = FileClassifier.extractExtension(item.name, item.isDirectory)
            val (category, mimeType) = FileClassifier.classifyAndMimeNormalized(ext, item.isDirectory)
            emit(
                FileEntry(
                    volumeId = defaultVolumeId,
                    parentPath = base,
                    name = item.name,
                    path = fullPath,
                    extension = ext,
                    sizeBytes = item.sizeBytes,
                    modifiedAtMillis = item.modifiedAtMillis,
                    isDirectory = item.isDirectory,
                    isHidden = item.isHidden,
                    category = category,
                    mimeType = mimeType,
                    isSafUri = false,
                )
            )
        }
    }.flowOn(Dispatchers.IO)

    override suspend fun stat(ref: FileRef): FileEntry? = withContext(Dispatchers.IO) {
        val f = File(ref.rawPath)
        if (!f.exists()) return@withContext null
        val isDir = f.isDirectory
        val name = f.name.ifEmpty { "/" }
        val ext = FileClassifier.extractExtension(name, isDir)
        val (category, mime) = FileClassifier.classifyAndMimeNormalized(ext, isDir)
        FileEntry(
            volumeId = defaultVolumeId,
            parentPath = f.parent ?: "/",
            name = name,
            path = f.absolutePath,
            extension = ext,
            sizeBytes = if (isDir) 0L else f.length(),
            modifiedAtMillis = f.lastModified(),
            isDirectory = isDir,
            isHidden = name.startsWith("."),
            category = category,
            mimeType = mime,
            isSafUri = false,
        )
    }

    override suspend fun openRead(ref: FileRef, offset: Long): InputStream = withContext(Dispatchers.IO) {
        val stream = FileInputStream(File(ref.rawPath))
        if (offset > 0L) {
            var remaining = offset
            while (remaining > 0L) {
                val skipped = stream.skip(remaining)
                if (skipped <= 0L) break
                remaining -= skipped
            }
        }
        stream
    }

    override suspend fun openWrite(ref: FileRef, append: Boolean): OutputStream = withContext(Dispatchers.IO) {
        val file = File(ref.rawPath)
        file.parentFile?.mkdirs()
        FileOutputStream(file, append)
    }

    override suspend fun mkdir(ref: FileRef): Boolean = withContext(Dispatchers.IO) {
        val f = File(ref.rawPath)
        f.exists() || f.mkdirs()
    }

    override suspend fun delete(ref: FileRef): Boolean = withContext(Dispatchers.IO) {
        val f = File(ref.rawPath)
        if (!f.exists()) return@withContext true
        if (f.isDirectory) f.deleteRecursively() else f.delete()
    }

    override suspend fun rename(from: FileRef, to: FileRef): Boolean = withContext(Dispatchers.IO) {
        val src = File(from.rawPath)
        val dst = File(to.rawPath)
        dst.parentFile?.mkdirs()
        src.renameTo(dst)
    }
}
