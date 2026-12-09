package com.nexo.filemanager.fileaccess

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import com.nexo.filemanager.core.format.FileClassifier
import com.nexo.filemanager.core.model.FileEntry
import com.nexo.filemanager.nativecore.NativeCore
import java.io.File

/**
 * Unified read gateway abstracting native direct filesystem access, Android SAF DocumentProvider URIs,
 * and privileged Shizuku UserService traversal for scoped directories (e.g. Android/data, Android/obb).
 * Cloud-only virtual files are flagged and never downloaded automatically for preview.
 */
class FileAccessGateway(
    private val context: Context,
    private val shizukuManager: ShizukuManager? = null,
    private val isShizukuEnabled: () -> Boolean = { false },
) {

    suspend fun listDirectory(
        pathOrUri: String,
        volumeId: String = "internal",
        showHidden: Boolean = false,
    ): List<FileEntry> {
        if (pathOrUri.startsWith("content://")) {
            return listSafDirectory(pathOrUri, volumeId, showHidden)
        }

        val shizukuReady = isShizukuEnabled() && shizukuManager?.state?.value?.isGranted == true
        val dirFile = File(pathOrUri)
        val shouldPreferShizuku = shizukuReady &&
            (ShizukuPathPolicy.isRestrictedScopedPath(pathOrUri) || !dirFile.canRead())

        if (shouldPreferShizuku) {
            val shizukuResult = shizukuManager?.listDirectory(pathOrUri, volumeId, showHidden)
            if (shizukuResult != null && shizukuResult.isSuccess) {
                return shizukuResult.getOrDefault(emptyList())
            }
        }

        val base = if (pathOrUri.endsWith("/")) pathOrUri.dropLast(1) else pathOrUri
        val scanned = NativeCore.scanDirectory(
            dirPath = pathOrUri,
            includeHidden = showHidden,
            eagerStat = true,
        )
        return scanned.map { item ->
            val fullPath = if (base.isEmpty()) "/${item.name}" else "$base/${item.name}"
            val ext = FileClassifier.extractExtension(item.name, item.isDirectory)
            val (category, mimeType) = FileClassifier.classifyAndMimeNormalized(ext, item.isDirectory)
            FileEntry(
                volumeId = volumeId,
                parentPath = base.ifEmpty { "/" },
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
        }
    }

    private fun listSafDirectory(
        treeOrDocUri: String,
        volumeId: String,
        showHidden: Boolean,
    ): List<FileEntry> {
        val uri = Uri.parse(treeOrDocUri)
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

        val entries = mutableListOf<FileEntry>()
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

                entries.add(
                    FileEntry(
                        volumeId = volumeId,
                        parentPath = treeOrDocUri,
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
        return entries
    }

    /**
     * Reads up to [maxBytes] for instant text/code preview without blocking UI or fetching virtual cloud files.
     */
    suspend fun readTextPreview(entry: FileEntry, maxBytes: Int = 64 * 1024): String {
        if (entry.isCloudOnly) {
            return "[Cloud-only file — preview disabled to prevent automatic download]"
        }
        return runCatching {
            val bytes = if (entry.isSafUri) {
                context.contentResolver.openInputStream(Uri.parse(entry.path))?.use { input ->
                    val buf = ByteArray(maxBytes)
                    val read = input.read(buf)
                    if (read > 0) buf.copyOf(read) else ByteArray(0)
                } ?: ByteArray(0)
            } else {
                val file = File(entry.path)
                if (file.isFile && file.canRead()) {
                    file.inputStream().use { input ->
                        val buf = ByteArray(maxBytes)
                        val read = input.read(buf)
                        if (read > 0) buf.copyOf(read) else ByteArray(0)
                    }
                } else if (isShizukuEnabled() && shizukuManager?.state?.value?.isGranted == true) {
                    shizukuManager.readHeadBytes(entry.path, maxBytes).getOrDefault(ByteArray(0))
                } else {
                    ByteArray(0)
                }
            }
            String(bytes, Charsets.UTF_8)
        }.getOrDefault("")
    }
}
