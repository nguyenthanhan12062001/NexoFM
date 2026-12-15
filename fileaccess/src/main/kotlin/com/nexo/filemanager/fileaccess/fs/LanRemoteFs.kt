package com.nexo.filemanager.fileaccess.fs

import com.nexo.filemanager.core.format.FileClassifier
import com.nexo.filemanager.core.fs.FileRef
import com.nexo.filemanager.core.fs.FsCapability
import com.nexo.filemanager.core.fs.NexoFileSystem
import com.nexo.filemanager.core.model.FileEntry
import com.nexo.filemanager.core.model.LanConnectionConfig
import com.nexo.filemanager.core.model.LanFileEntry
import com.nexo.filemanager.core.model.LanProtocol
import com.nexo.filemanager.fileaccess.LanNetworkManager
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

class LanRemoteFs(
    override val scheme: String,
    private val lanNetworkManager: LanNetworkManager,
    private val stagingCacheDir: File,
    private val configResolver: (FileRef) -> LanConnectionConfig?,
) : NexoFileSystem {

    override val capabilities: Set<FsCapability> = setOf(
        FsCapability.READ,
        FsCapability.WRITE,
        FsCapability.MKDIR,
        FsCapability.DELETE,
        FsCapability.REMOTE,
    )

    private fun extractRemotePath(ref: FileRef, config: LanConnectionConfig): String {
        val prefix = "${scheme}://${config.host}"
        val raw = if (ref.uri.startsWith(prefix)) {
            ref.uri.removePrefix(prefix)
        } else {
            val afterScheme = ref.uri.substringAfter("://", "")
            val slash = afterScheme.indexOf('/')
            if (slash >= 0) afterScheme.substring(slash) else config.basePath
        }
        return raw.ifEmpty { "/" }
    }

    private fun toRemoteUri(config: LanConnectionConfig, remotePath: String): String {
        val clean = if (remotePath.startsWith("/")) remotePath else "/$remotePath"
        return "$scheme://${config.host}$clean"
    }

    override fun list(dir: FileRef, showHidden: Boolean): Flow<FileEntry> = flow {
        val config = configResolver(dir) ?: return@flow
        val remotePath = extractRemotePath(dir, config)
        val items = lanNetworkManager.listDirectory(config, remotePath).getOrDefault(emptyList())
        for (item in items) {
            if (!showHidden && item.name.startsWith(".")) continue
            val ext = FileClassifier.extractExtension(item.name, item.isDirectory)
            emit(
                FileEntry(
                    volumeId = "lan_${config.id}",
                    parentPath = dir.uri,
                    name = item.name,
                    path = toRemoteUri(config, item.remotePath),
                    extension = ext,
                    sizeBytes = item.sizeBytes,
                    modifiedAtMillis = item.modifiedAtMillis,
                    isDirectory = item.isDirectory,
                    isHidden = item.name.startsWith("."),
                    category = FileClassifier.classify(ext, item.isDirectory),
                    mimeType = FileClassifier.guessMimeType(ext, item.isDirectory),
                )
            )
        }
    }.flowOn(Dispatchers.IO)

    override suspend fun stat(ref: FileRef): FileEntry? = withContext(Dispatchers.IO) {
        val config = configResolver(ref) ?: return@withContext null
        val remotePath = extractRemotePath(ref, config).trimEnd('/')
        val parentPath = remotePath.substringBeforeLast('/', "/")
        val targetName = remotePath.substringAfterLast('/')
        val list = lanNetworkManager.listDirectory(config, parentPath.ifEmpty { "/" }).getOrNull() ?: return@withContext null
        val match = list.firstOrNull { it.name == targetName } ?: return@withContext null
        val ext = FileClassifier.extractExtension(match.name, match.isDirectory)
        FileEntry(
            volumeId = "lan_${config.id}",
            parentPath = toRemoteUri(config, parentPath.ifEmpty { "/" }),
            name = match.name,
            path = toRemoteUri(config, match.remotePath),
            extension = ext,
            sizeBytes = match.sizeBytes,
            modifiedAtMillis = match.modifiedAtMillis,
            isDirectory = match.isDirectory,
            isHidden = match.name.startsWith("."),
            category = FileClassifier.classify(ext, match.isDirectory),
            mimeType = FileClassifier.guessMimeType(ext, match.isDirectory),
        )
    }

    override suspend fun openRead(ref: FileRef, offset: Long): InputStream = withContext(Dispatchers.IO) {
        val config = configResolver(ref)
            ?: throw FileNotFoundException("No LAN connection config for ${ref.uri}")
        val remotePath = extractRemotePath(ref, config)
        stagingCacheDir.mkdirs()
        val staged = File(stagingCacheDir, "lan_read_${System.nanoTime()}_${remotePath.substringAfterLast('/')}")
        val downloaded = lanNetworkManager.downloadFile(config, remotePath, staged)
            .getOrElse { throw FileNotFoundException(it.message ?: "Failed to download ${ref.uri}") }
        val stream = FileInputStream(downloaded)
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
        val config = configResolver(ref)
            ?: throw FileNotFoundException("No LAN connection config for ${ref.uri}")
        val remotePath = extractRemotePath(ref, config)
        val remoteDir = remotePath.substringBeforeLast('/', "/").ifEmpty { "/" }
        val fileName = remotePath.substringAfterLast('/').ifEmpty { "upload.bin" }
        val jobDir = File(stagingCacheDir, "lan_write_${System.nanoTime()}").apply { mkdirs() }
        val staged = File(jobDir, fileName)
        object : FileOutputStream(staged, false) {
            override fun close() {
                super.close()
                try {
                    kotlinx.coroutines.runBlocking {
                        lanNetworkManager.uploadFile(config, staged, remoteDir)
                    }
                } finally {
                    jobDir.deleteRecursively()
                }
            }
        }
    }

    override suspend fun mkdir(ref: FileRef): Boolean {
        val config = configResolver(ref) ?: return false
        val remotePath = extractRemotePath(ref, config).trimEnd('/')
        val parent = remotePath.substringBeforeLast('/', "/").ifEmpty { "/" }
        val name = remotePath.substringAfterLast('/')
        if (name.isEmpty()) return false
        return lanNetworkManager.createFolder(config, parent, name).isSuccess
    }

    override suspend fun delete(ref: FileRef): Boolean {
        val config = configResolver(ref) ?: return false
        val entry = stat(ref)
        val remotePath = extractRemotePath(ref, config)
        val lanEntry = LanFileEntry(
            name = entry?.name ?: remotePath.substringAfterLast('/'),
            remotePath = remotePath,
            isDirectory = entry?.isDirectory ?: false,
            sizeBytes = entry?.sizeBytes ?: 0L,
            modifiedAtMillis = entry?.modifiedAtMillis ?: 0L,
        )
        return lanNetworkManager.deleteEntry(config, lanEntry).isSuccess
    }

    override suspend fun rename(from: FileRef, to: FileRef): Boolean = false

    companion object {
        fun protocolToScheme(protocol: LanProtocol): String = when (protocol) {
            LanProtocol.SMB -> FileRef.SCHEME_SMB
            LanProtocol.FTP -> FileRef.SCHEME_FTP
            LanProtocol.SFTP -> FileRef.SCHEME_SFTP
            LanProtocol.WEBDAV -> FileRef.SCHEME_WEBDAV
        }
    }
}
