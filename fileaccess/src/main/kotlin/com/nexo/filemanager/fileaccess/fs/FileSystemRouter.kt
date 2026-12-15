package com.nexo.filemanager.fileaccess.fs

import com.nexo.filemanager.core.fs.FileRef
import com.nexo.filemanager.core.fs.NexoFileSystem
import com.nexo.filemanager.core.model.FileEntry
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.toList

/**
 * Central router dispatching [FileRef] operations across registered [NexoFileSystem] providers
 * (Local, SAF, Shizuku, Archive, SMB/FTP/SFTP/WebDAV) and enabling cross-backend stream copies.
 */
class FileSystemRouter(
    providers: List<NexoFileSystem>,
) {
    private val providerMap: Map<String, NexoFileSystem> = providers.associateBy { it.scheme }

    fun resolve(ref: FileRef): NexoFileSystem =
        providerMap[ref.scheme]
            ?: providerMap[FileRef.SCHEME_FILE]
            ?: throw IllegalStateException("No NexoFileSystem registered for scheme: ${ref.scheme}")

    fun listFlow(dir: FileRef, showHidden: Boolean = false): Flow<FileEntry> =
        resolve(dir).list(dir, showHidden)

    suspend fun listAll(dir: FileRef, showHidden: Boolean = false): List<FileEntry> =
        listFlow(dir, showHidden).toList()

    suspend fun stat(ref: FileRef): FileEntry? = resolve(ref).stat(ref)

    suspend fun copyStream(
        source: FileRef,
        destination: FileRef,
        bufferSize: Int = 64 * 1024,
        onBytesCopied: (Long) -> Unit = {},
    ): Long {
        val srcFs = resolve(source)
        val dstFs = resolve(destination)
        var total = 0L
        srcFs.openRead(source).use { input ->
            dstFs.openWrite(destination, append = false).use { output ->
                val buf = ByteArray(bufferSize)
                while (true) {
                    val read = input.read(buf)
                    if (read <= 0) break
                    output.write(buf, 0, read)
                    total += read
                    onBytesCopied(total)
                }
                output.flush()
            }
        }
        return total
    }
}
