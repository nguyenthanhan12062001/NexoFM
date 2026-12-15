package com.nexo.filemanager.core.fs

import com.nexo.filemanager.core.model.FileEntry
import kotlinx.coroutines.flow.Flow
import java.io.InputStream
import java.io.OutputStream

enum class FsCapability {
    READ,
    WRITE,
    RENAME,
    MKDIR,
    DELETE,
    RANDOM_ACCESS,
    ARCHIVE_ENTRY,
    REMOTE,
}

@JvmInline
value class FileRef(val uri: String) {
    val scheme: String
        get() {
            val idx = uri.indexOf("://")
            if (idx > 0) return uri.substring(0, idx)
            val colon = uri.indexOf(':')
            return if (colon > 0 && !uri.startsWith('/')) uri.substring(0, colon) else SCHEME_FILE
        }

    val rawPath: String
        get() = when {
            uri.startsWith("file://") -> uri.removePrefix("file://")
            uri.startsWith("shizuku://") -> uri.removePrefix("shizuku://")
            else -> uri
        }

    val isContentUri: Boolean
        get() = uri.startsWith("content://")

    val isShizukuRef: Boolean
        get() = uri.startsWith("shizuku://")

    val isArchiveRef: Boolean
        get() = uri.startsWith("archive://")

    val isLanRef: Boolean
        get() = scheme == SCHEME_SMB || scheme == SCHEME_FTP || scheme == SCHEME_SFTP || scheme == SCHEME_WEBDAV

    companion object {
        const val SCHEME_FILE = "file"
        const val SCHEME_CONTENT = "content"
        const val SCHEME_SHIZUKU = "shizuku"
        const val SCHEME_ARCHIVE = "archive"
        const val SCHEME_SMB = "smb"
        const val SCHEME_FTP = "ftp"
        const val SCHEME_SFTP = "sftp"
        const val SCHEME_WEBDAV = "webdav"

        fun fromPathOrUri(pathOrUri: String): FileRef {
            val trimmed = pathOrUri.trim()
            return when {
                trimmed.contains("://") -> FileRef(trimmed)
                trimmed.startsWith("/") -> FileRef("file://$trimmed")
                else -> FileRef(trimmed)
            }
        }

        fun archiveEntry(archivePath: String, innerPath: String): FileRef {
            val cleanInner = innerPath.trimStart('/')
            return FileRef("archive://$archivePath!/$cleanInner")
        }
    }
}

interface NexoFileSystem {
    val scheme: String
    val capabilities: Set<FsCapability>

    fun list(dir: FileRef, showHidden: Boolean = false): Flow<FileEntry>
    suspend fun stat(ref: FileRef): FileEntry?
    suspend fun openRead(ref: FileRef, offset: Long = 0L): InputStream
    suspend fun openWrite(ref: FileRef, append: Boolean = false): OutputStream
    suspend fun mkdir(ref: FileRef): Boolean
    suspend fun delete(ref: FileRef): Boolean
    suspend fun rename(from: FileRef, to: FileRef): Boolean
}
