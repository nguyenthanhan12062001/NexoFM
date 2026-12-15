package com.nexo.filemanager.fileaccess.fs

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import com.nexo.filemanager.core.format.FileClassifier
import com.nexo.filemanager.core.fs.FileRef
import com.nexo.filemanager.core.fs.FsCapability
import com.nexo.filemanager.core.fs.NexoFileSystem
import com.nexo.filemanager.core.model.FileEntry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import java.io.FileNotFoundException
import java.io.InputStream
import java.io.OutputStream

class SafFs(
    private val context: Context,
    private val defaultVolumeId: String = "saf",
) : NexoFileSystem {
    override val scheme: String = FileRef.SCHEME_CONTENT

    override val capabilities: Set<FsCapability> = setOf(
        FsCapability.READ,
        FsCapability.WRITE,
        FsCapability.RENAME,
        FsCapability.MKDIR,
        FsCapability.DELETE,
    )

    override fun list(dir: FileRef, showHidden: Boolean): Flow<FileEntry> = flow {
        val uri = Uri.parse(dir.uri)
        val docId = runCatching { DocumentsContract.getDocumentId(uri) }
            .getOrElse { DocumentsContract.getTreeDocumentId(uri) }
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(uri, docId)
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_SIZE,
            DocumentsContract.Document.COLUMN_LAST_MODIFIED,
            DocumentsContract.Document.COLUMN_FLAGS,
        )

        context.contentResolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
            val idIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
            val nameIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
            val mimeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
            val sizeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE)
            val modIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED)
            val flagsIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_FLAGS)

            while (cursor.moveToNext()) {
                val childDocId = cursor.getString(idIdx) ?: continue
                val name = cursor.getString(nameIdx) ?: continue
                val hidden = name.startsWith(".")
                if (!showHidden && hidden) continue
                val mime = cursor.getString(mimeIdx) ?: "application/octet-stream"
                val isDir = mime == DocumentsContract.Document.MIME_TYPE_DIR
                val size = if (sizeIdx >= 0) cursor.getLong(sizeIdx) else 0L
                val mtime = if (modIdx >= 0) cursor.getLong(modIdx) else 0L
                val flags = if (flagsIdx >= 0) cursor.getInt(flagsIdx) else 0
                val isVirtual = (flags and DocumentsContract.Document.FLAG_VIRTUAL_DOCUMENT) != 0
                val ext = FileClassifier.extractExtension(name, isDir)
                val childUri = DocumentsContract.buildDocumentUriUsingTree(uri, childDocId).toString()

                emit(
                    FileEntry(
                        volumeId = defaultVolumeId,
                        parentPath = dir.uri,
                        name = name,
                        path = childUri,
                        extension = ext,
                        sizeBytes = size,
                        modifiedAtMillis = mtime,
                        isDirectory = isDir,
                        isHidden = hidden,
                        category = FileClassifier.classify(ext, isDir),
                        mimeType = mime,
                        isSafUri = true,
                        isCloudOnly = isVirtual,
                    )
                )
            }
        }
    }.flowOn(Dispatchers.IO)

    override suspend fun stat(ref: FileRef): FileEntry? = withContext(Dispatchers.IO) {
        val uri = Uri.parse(ref.uri)
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_SIZE,
            DocumentsContract.Document.COLUMN_LAST_MODIFIED,
            DocumentsContract.Document.COLUMN_FLAGS,
        )
        context.contentResolver.query(uri, projection, null, null, null)?.use { cursor ->
            if (!cursor.moveToFirst()) return@withContext null
            val nameIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
            val mimeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
            val sizeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE)
            val modIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED)
            val flagsIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_FLAGS)
            val name = if (nameIdx >= 0) cursor.getString(nameIdx) ?: "document" else "document"
            val mime = if (mimeIdx >= 0) cursor.getString(mimeIdx) ?: "application/octet-stream" else "application/octet-stream"
            val isDir = mime == DocumentsContract.Document.MIME_TYPE_DIR
            val size = if (sizeIdx >= 0) cursor.getLong(sizeIdx) else 0L
            val mtime = if (modIdx >= 0) cursor.getLong(modIdx) else 0L
            val flags = if (flagsIdx >= 0) cursor.getInt(flagsIdx) else 0
            val isVirtual = (flags and DocumentsContract.Document.FLAG_VIRTUAL_DOCUMENT) != 0
            val ext = FileClassifier.extractExtension(name, isDir)
            FileEntry(
                volumeId = defaultVolumeId,
                parentPath = "",
                name = name,
                path = ref.uri,
                extension = ext,
                sizeBytes = size,
                modifiedAtMillis = mtime,
                isDirectory = isDir,
                isHidden = name.startsWith("."),
                category = FileClassifier.classify(ext, isDir),
                mimeType = mime,
                isSafUri = true,
                isCloudOnly = isVirtual,
            )
        }
    }

    override suspend fun openRead(ref: FileRef, offset: Long): InputStream = withContext(Dispatchers.IO) {
        val stream = context.contentResolver.openInputStream(Uri.parse(ref.uri))
            ?: throw FileNotFoundException("Cannot open SAF URI: ${ref.uri}")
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
        val mode = if (append) "wa" else "wt"
        context.contentResolver.openOutputStream(Uri.parse(ref.uri), mode)
            ?: throw FileNotFoundException("Cannot open SAF URI for write: ${ref.uri}")
    }

    override suspend fun mkdir(ref: FileRef): Boolean = withContext(Dispatchers.IO) {
        val raw = ref.uri
        val markerIdx = raw.lastIndexOf("|mkdir=")
        if (markerIdx <= 0) return@withContext false
        val parentUri = Uri.parse(raw.substring(0, markerIdx))
        val name = raw.substring(markerIdx + 7)
        runCatching {
            DocumentsContract.createDocument(
                context.contentResolver,
                parentUri,
                DocumentsContract.Document.MIME_TYPE_DIR,
                name,
            ) != null
        }.getOrDefault(false)
    }

    override suspend fun delete(ref: FileRef): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            DocumentsContract.deleteDocument(context.contentResolver, Uri.parse(ref.uri))
        }.getOrDefault(false)
    }

    override suspend fun rename(from: FileRef, to: FileRef): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            DocumentsContract.renameDocument(context.contentResolver, Uri.parse(from.uri), to.rawPath) != null
        }.getOrDefault(false)
    }
}
