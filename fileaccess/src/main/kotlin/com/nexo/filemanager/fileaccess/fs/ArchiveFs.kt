package com.nexo.filemanager.fileaccess.fs

import com.nexo.filemanager.core.archive.ArchiveTreeIndexer
import com.nexo.filemanager.core.format.FileClassifier
import com.nexo.filemanager.core.fs.FileRef
import com.nexo.filemanager.core.fs.FsCapability
import com.nexo.filemanager.core.fs.NexoFileSystem
import com.nexo.filemanager.core.model.FileEntry
import com.nexo.filemanager.fileaccess.ArchiveManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileNotFoundException
import java.io.InputStream
import java.io.OutputStream

class ArchiveFs(
    private val archiveManager: ArchiveManager,
    private val passwordProvider: (archivePath: String) -> String? = { null },
) : NexoFileSystem {
    override val scheme: String = FileRef.SCHEME_ARCHIVE

    override val capabilities: Set<FsCapability> = setOf(
        FsCapability.READ,
        FsCapability.ARCHIVE_ENTRY,
    )

    private fun parseArchiveUri(ref: FileRef): Pair<String, String> {
        val raw = ref.uri.removePrefix("archive://")
        val sep = raw.indexOf("!/")
        return if (sep >= 0) {
            raw.substring(0, sep) to raw.substring(sep + 2).trim('/')
        } else {
            raw to ""
        }
    }

    override fun list(dir: FileRef, showHidden: Boolean): Flow<FileEntry> = flow {
        val (archivePath, innerFolder) = parseArchiveUri(dir)
        val entries = archiveManager.listArchiveEntries(archivePath, passwordProvider(archivePath))
        val indexed = ArchiveTreeIndexer.build(archivePath, entries)
        val children = indexed.childrenOf(innerFolder)
        for (child in children) {
            val name = child.name.trimEnd('/')
            if (!showHidden && name.startsWith(".")) continue
            val ext = FileClassifier.extractExtension(name, child.isDirectory)
            val childRef = FileRef.archiveEntry(archivePath, child.entryPath)
            val mtime = child.sourceEntry?.modifiedAtMillis ?: 0L
            emit(
                FileEntry(
                    volumeId = "archive",
                    parentPath = dir.uri,
                    name = name,
                    path = childRef.uri,
                    extension = ext,
                    sizeBytes = child.sizeBytes,
                    modifiedAtMillis = mtime,
                    isDirectory = child.isDirectory,
                    isHidden = name.startsWith("."),
                    category = FileClassifier.classify(ext, child.isDirectory),
                    mimeType = FileClassifier.guessMimeType(ext, child.isDirectory),
                )
            )
        }
    }.flowOn(Dispatchers.IO)

    override suspend fun stat(ref: FileRef): FileEntry? = withContext(Dispatchers.IO) {
        val (archivePath, innerPath) = parseArchiveUri(ref)
        if (innerPath.isEmpty()) {
            val file = File(archivePath)
            if (!file.exists()) return@withContext null
            val ext = FileClassifier.extractExtension(file.name, false)
            return@withContext FileEntry(
                volumeId = "archive",
                parentPath = file.parent ?: "/",
                name = file.name,
                path = ref.uri,
                extension = ext,
                sizeBytes = file.length(),
                modifiedAtMillis = file.lastModified(),
                isDirectory = true,
                isHidden = file.name.startsWith("."),
                category = FileClassifier.classify(ext, true),
                mimeType = "inode/directory",
            )
        }
        val entries = archiveManager.listArchiveEntries(archivePath, passwordProvider(archivePath))
        val match = entries.firstOrNull { it.path.trim('/') == innerPath } ?: return@withContext null
        val name = match.name.trimEnd('/')
        val ext = FileClassifier.extractExtension(name, match.isDirectory)
        FileEntry(
            volumeId = "archive",
            parentPath = FileRef.archiveEntry(archivePath, innerPath.substringBeforeLast('/', "")).uri,
            name = name,
            path = ref.uri,
            extension = ext,
            sizeBytes = match.sizeBytes,
            modifiedAtMillis = match.modifiedAtMillis,
            isDirectory = match.isDirectory,
            isHidden = name.startsWith("."),
            category = FileClassifier.classify(ext, match.isDirectory),
            mimeType = FileClassifier.guessMimeType(ext, match.isDirectory),
        )
    }

    override suspend fun openRead(ref: FileRef, offset: Long): InputStream = withContext(Dispatchers.IO) {
        val (archivePath, innerPath) = parseArchiveUri(ref)
        val extracted = archiveManager.extractSingleEntry(
            archivePath = archivePath,
            entryPath = innerPath,
            password = passwordProvider(archivePath),
        ) ?: throw FileNotFoundException("Entry not found in archive: $innerPath")
        val stream = FileInputStream(extracted)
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

    override suspend fun openWrite(ref: FileRef, append: Boolean): OutputStream {
        throw UnsupportedOperationException("ArchiveFs is read-only")
    }

    override suspend fun mkdir(ref: FileRef): Boolean = false
    override suspend fun delete(ref: FileRef): Boolean = false
    override suspend fun rename(from: FileRef, to: FileRef): Boolean = false
}
