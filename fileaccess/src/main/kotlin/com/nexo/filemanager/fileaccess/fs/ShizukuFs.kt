package com.nexo.filemanager.fileaccess.fs

import com.nexo.filemanager.core.format.FileClassifier
import com.nexo.filemanager.core.fs.FileRef
import com.nexo.filemanager.core.fs.FsCapability
import com.nexo.filemanager.core.fs.NexoFileSystem
import com.nexo.filemanager.core.model.FileEntry
import com.nexo.filemanager.fileaccess.ShizukuManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileNotFoundException
import java.io.FileOutputStream
import java.io.InputStream
import java.io.OutputStream

class ShizukuFs(
    private val shizukuManager: ShizukuManager,
    private val stagingCacheDir: File,
) : NexoFileSystem {
    override val scheme: String = FileRef.SCHEME_SHIZUKU

    override val capabilities: Set<FsCapability> = setOf(
        FsCapability.READ,
        FsCapability.WRITE,
        FsCapability.RENAME,
        FsCapability.MKDIR,
        FsCapability.DELETE,
    )

    override fun list(dir: FileRef, showHidden: Boolean): Flow<FileEntry> = flow {
        val entries = shizukuManager.listDirectory(
            path = dir.rawPath,
            volumeId = "internal",
            includeHidden = showHidden,
        ).getOrDefault(emptyList())
        for (entry in entries) {
            emit(entry)
        }
    }.flowOn(Dispatchers.IO)

    override suspend fun stat(ref: FileRef): FileEntry? = withContext(Dispatchers.IO) {
        val raw = ref.rawPath.trimEnd('/')
        val parent = raw.substringBeforeLast('/', "/").ifEmpty { "/" }
        val name = raw.substringAfterLast('/')
        val list = shizukuManager.listDirectory(
            path = parent,
            volumeId = "internal",
            includeHidden = true,
        ).getOrNull()
        list?.firstOrNull { it.name == name } ?: run {
            val f = File(raw)
            if (!f.exists()) return@run null
            val ext = FileClassifier.extractExtension(name, f.isDirectory)
            FileEntry(
                volumeId = "internal",
                parentPath = parent,
                name = name,
                path = raw,
                extension = ext,
                sizeBytes = f.length(),
                modifiedAtMillis = f.lastModified(),
                isDirectory = f.isDirectory,
                isHidden = name.startsWith("."),
                category = FileClassifier.classify(ext, f.isDirectory),
                mimeType = FileClassifier.guessMimeType(ext, f.isDirectory),
            )
        }
    }

    override suspend fun openRead(ref: FileRef, offset: Long): InputStream = withContext(Dispatchers.IO) {
        val direct = File(ref.rawPath)
        val sourceFile = if (direct.exists() && direct.canRead()) {
            direct
        } else {
            stagingCacheDir.mkdirs()
            val staged = File(stagingCacheDir, "shizuku_read_${System.nanoTime()}_${direct.name}")
            val copied = shizukuManager.copy(ref.rawPath, staged.absolutePath)
            if (!copied || !staged.exists()) {
                throw FileNotFoundException("Cannot read Shizuku path: ${ref.rawPath}")
            }
            staged
        }
        val stream = FileInputStream(sourceFile)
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
        val direct = File(ref.rawPath)
        if (direct.parentFile?.canWrite() == true) {
            direct.parentFile?.mkdirs()
            FileOutputStream(direct, append)
        } else {
            stagingCacheDir.mkdirs()
            val staged = File(stagingCacheDir, "shizuku_write_${System.nanoTime()}_${direct.name}")
            object : FileOutputStream(staged, false) {
                override fun close() {
                    super.close()
                    try {
                        kotlinx.coroutines.runBlocking {
                            shizukuManager.copy(staged.absolutePath, ref.rawPath)
                        }
                    } finally {
                        staged.delete()
                    }
                }
            }
        }
    }

    override suspend fun mkdir(ref: FileRef): Boolean =
        shizukuManager.mkdirs(ref.rawPath)

    override suspend fun delete(ref: FileRef): Boolean =
        shizukuManager.delete(ref.rawPath)

    override suspend fun rename(from: FileRef, to: FileRef): Boolean =
        shizukuManager.rename(from.rawPath, to.rawPath)
}
