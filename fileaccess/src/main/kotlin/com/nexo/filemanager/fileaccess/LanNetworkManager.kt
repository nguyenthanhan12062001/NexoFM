package com.nexo.filemanager.fileaccess

import com.hierynomus.msdtyp.AccessMask
import com.hierynomus.mssmb2.SMB2CreateDisposition
import com.hierynomus.mssmb2.SMB2ShareAccess
import com.hierynomus.smbj.SMBClient
import com.hierynomus.smbj.SmbConfig
import com.hierynomus.smbj.auth.AuthenticationContext
import com.hierynomus.smbj.share.DiskShare
import com.jcraft.jsch.ChannelSftp
import com.jcraft.jsch.JSch
import com.nexo.filemanager.core.model.LanConnectionConfig
import com.nexo.filemanager.core.model.LanFileEntry
import com.nexo.filemanager.core.model.LanProtocol
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Credentials
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import org.apache.commons.net.ftp.FTP
import org.apache.commons.net.ftp.FTPClient
import org.w3c.dom.Element
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.URLDecoder
import java.util.EnumSet
import java.util.Properties
import java.util.concurrent.TimeUnit
import javax.xml.parsers.DocumentBuilderFactory

class LanNetworkManager {

    companion object {
        private const val LIST_CONNECT_TIMEOUT_MS = 4_000
        private const val LIST_READ_TIMEOUT_MS = 8_000
        private const val TRANSFER_CONNECT_TIMEOUT_MS = 10_000
        private const val TRANSFER_READ_TIMEOUT_MS = 30_000
    }

    private val listingHttpClient = OkHttpClient.Builder()
        .connectTimeout(4, TimeUnit.SECONDS)
        .readTimeout(8, TimeUnit.SECONDS)
        .writeTimeout(8, TimeUnit.SECONDS)
        .build()

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()

    suspend fun listDirectory(
        config: LanConnectionConfig,
        remotePath: String = config.basePath,
    ): Result<List<LanFileEntry>> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanPath = normalizeRemotePath(remotePath)
            val entries = when (config.protocol) {
                LanProtocol.FTP -> listFtp(config, cleanPath)
                LanProtocol.SFTP -> listSftp(config, cleanPath)
                LanProtocol.WEBDAV -> listWebDav(config, cleanPath)
                LanProtocol.SMB -> listSmb(config, cleanPath)
            }
            entries.sortedWith(compareByDescending<LanFileEntry> { it.isDirectory }.thenBy { it.name.lowercase() })
        }
    }

    suspend fun downloadFile(
        config: LanConnectionConfig,
        remotePath: String,
        localDestFile: File,
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            localDestFile.parentFile?.mkdirs()
            when (config.protocol) {
                LanProtocol.FTP -> downloadFtp(config, remotePath, localDestFile)
                LanProtocol.SFTP -> downloadSftp(config, remotePath, localDestFile)
                LanProtocol.WEBDAV -> downloadWebDav(config, remotePath, localDestFile)
                LanProtocol.SMB -> downloadSmb(config, remotePath, localDestFile)
            }
            localDestFile
        }
    }

    suspend fun uploadFile(
        config: LanConnectionConfig,
        localFile: File,
        remoteDir: String,
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            if (!localFile.exists() || !localFile.isFile) error("Local file missing")
            val remotePath = combineRemotePath(remoteDir, localFile.name)
            when (config.protocol) {
                LanProtocol.FTP -> uploadFtp(config, localFile, remotePath)
                LanProtocol.SFTP -> uploadSftp(config, localFile, remotePath)
                LanProtocol.WEBDAV -> uploadWebDav(config, localFile, remotePath)
                LanProtocol.SMB -> uploadSmb(config, localFile, remotePath)
            }
            Unit
        }
    }

    suspend fun createFolder(
        config: LanConnectionConfig,
        remoteParent: String,
        folderName: String,
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val remotePath = combineRemotePath(remoteParent, folderName.trim())
            when (config.protocol) {
                LanProtocol.FTP -> withFtp(config) { ftp ->
                    if (!ftp.makeDirectory(remotePath)) error("FTP mkdir failed: ${ftp.replyString}")
                }
                LanProtocol.SFTP -> withSftp(config) { sftp ->
                    sftp.mkdir(remotePath)
                }
                LanProtocol.WEBDAV -> {
                    val url = buildWebDavUrl(config, remotePath, isDir = true)
                    val req = Request.Builder()
                        .url(url)
                        .method("MKCOL", ByteArray(0).toRequestBody(null))
                        .applyWebDavAuth(config)
                        .build()
                    httpClient.newCall(req).execute().use { resp ->
                        if (!resp.isSuccessful) error("WebDAV MKCOL failed: ${resp.code}")
                    }
                }
                LanProtocol.SMB -> withSmbShare(config) { share ->
                    share.mkdir(toSmbPath(remotePath))
                }
            }
        }
    }

    suspend fun deleteEntry(
        config: LanConnectionConfig,
        entry: LanFileEntry,
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            when (config.protocol) {
                LanProtocol.FTP -> withFtp(config) { ftp ->
                    val ok = if (entry.isDirectory) ftp.removeDirectory(entry.remotePath) else ftp.deleteFile(entry.remotePath)
                    if (!ok) error("FTP delete failed: ${ftp.replyString}")
                }
                LanProtocol.SFTP -> withSftp(config) { sftp ->
                    if (entry.isDirectory) sftp.rmdir(entry.remotePath) else sftp.rm(entry.remotePath)
                }
                LanProtocol.WEBDAV -> {
                    val url = buildWebDavUrl(config, entry.remotePath, isDir = entry.isDirectory)
                    val req = Request.Builder().url(url).delete().applyWebDavAuth(config).build()
                    httpClient.newCall(req).execute().use { resp ->
                        if (!resp.isSuccessful) error("WebDAV delete failed: ${resp.code}")
                    }
                }
                LanProtocol.SMB -> withSmbShare(config) { share ->
                    val p = toSmbPath(entry.remotePath)
                    if (entry.isDirectory) share.rmdir(p, true) else share.rm(p)
                }
            }
        }
    }

    private fun <T> withFtp(
        config: LanConnectionConfig,
        connectTimeoutMs: Int = TRANSFER_CONNECT_TIMEOUT_MS,
        readTimeoutMs: Int = TRANSFER_READ_TIMEOUT_MS,
        block: (FTPClient) -> T,
    ): T {
        val ftp = FTPClient()
        ftp.connectTimeout = connectTimeoutMs
        ftp.defaultTimeout = readTimeoutMs
        try {
            ftp.connect(config.host.trim(), config.port)
            ftp.soTimeout = readTimeoutMs
            val user = config.username.ifBlank { "anonymous" }
            val pass = if (config.username.isBlank()) "anonymous@" else config.password
            if (!ftp.login(user, pass)) {
                error("FTP login failed: ${ftp.replyString}")
            }
            ftp.enterLocalPassiveMode()
            ftp.setFileType(FTP.BINARY_FILE_TYPE)
            return block(ftp)
        } finally {
            runCatching {
                if (ftp.isConnected) {
                    ftp.logout()
                    ftp.disconnect()
                }
            }
        }
    }

    private fun listFtp(config: LanConnectionConfig, path: String): List<LanFileEntry> = withFtp(
        config = config,
        connectTimeoutMs = LIST_CONNECT_TIMEOUT_MS,
        readTimeoutMs = LIST_READ_TIMEOUT_MS,
    ) { ftp ->
        ftp.listFiles(path).orEmpty()
            .filter { it.name != "." && it.name != ".." }
            .map { f ->
                LanFileEntry(
                    name = f.name,
                    remotePath = combineRemotePath(path, f.name),
                    isDirectory = f.isDirectory,
                    sizeBytes = f.size.coerceAtLeast(0L),
                    modifiedAtMillis = f.timestamp?.timeInMillis ?: 0L,
                )
            }
    }

    private fun downloadFtp(config: LanConnectionConfig, remotePath: String, dest: File) = withFtp(config) { ftp ->
        BufferedOutputStream(FileOutputStream(dest)).use { out ->
            if (!ftp.retrieveFile(remotePath, out)) error("FTP download failed: ${ftp.replyString}")
        }
    }

    private fun uploadFtp(config: LanConnectionConfig, localFile: File, remotePath: String) = withFtp(config) { ftp ->
        FileInputStream(localFile).use { input ->
            if (!ftp.storeFile(remotePath, input)) error("FTP upload failed: ${ftp.replyString}")
        }
    }

    private fun <T> withSftp(
        config: LanConnectionConfig,
        connectTimeoutMs: Int = TRANSFER_CONNECT_TIMEOUT_MS,
        readTimeoutMs: Int = TRANSFER_READ_TIMEOUT_MS,
        block: (ChannelSftp) -> T,
    ): T {
        val jsch = JSch()
        val session = jsch.getSession(config.username.trim(), config.host.trim(), config.port)
        session.setPassword(config.password)
        val props = Properties().apply {
            put("StrictHostKeyChecking", "no")
        }
        session.setConfig(props)
        session.timeout = readTimeoutMs
        session.connect(connectTimeoutMs)
        val channel = session.openChannel("sftp") as ChannelSftp
        try {
            channel.connect(connectTimeoutMs)
            return block(channel)
        } finally {
            runCatching { channel.disconnect() }
            runCatching { session.disconnect() }
        }
    }

    private fun listSftp(config: LanConnectionConfig, path: String): List<LanFileEntry> = withSftp(
        config = config,
        connectTimeoutMs = LIST_CONNECT_TIMEOUT_MS,
        readTimeoutMs = LIST_READ_TIMEOUT_MS,
    ) { sftp ->
        @Suppress("UNCHECKED_CAST")
        val raw = sftp.ls(path) as? List<ChannelSftp.LsEntry> ?: emptyList()
        raw.filter { it.filename != "." && it.filename != ".." }.map { e ->
            LanFileEntry(
                name = e.filename,
                remotePath = combineRemotePath(path, e.filename),
                isDirectory = e.attrs.isDir,
                sizeBytes = e.attrs.size.coerceAtLeast(0L),
                modifiedAtMillis = e.attrs.mTime.toLong() * 1000L,
            )
        }
    }

    private fun downloadSftp(config: LanConnectionConfig, remotePath: String, dest: File) = withSftp(config) { sftp ->
        BufferedOutputStream(FileOutputStream(dest)).use { out ->
            sftp.get(remotePath, out)
        }
    }

    private fun uploadSftp(config: LanConnectionConfig, localFile: File, remotePath: String) = withSftp(config) { sftp ->
        FileInputStream(localFile).use { input ->
            sftp.put(input, remotePath)
        }
    }

    private fun listWebDav(config: LanConnectionConfig, path: String): List<LanFileEntry> {
        val url = buildWebDavUrl(config, path, isDir = true)
        val body = """
            <?xml version="1.0" encoding="utf-8" ?>
            <D:propfind xmlns:D="DAV:">
              <D:prop><D:displayname/><D:getcontentlength/><D:getlastmodified/><D:resourcetype/></D:prop>
            </D:propfind>
        """.trimIndent().toRequestBody("application/xml".toMediaType())

        val req = Request.Builder()
            .url(url)
            .method("PROPFIND", body)
            .header("Depth", "1")
            .applyWebDavAuth(config)
            .build()

        return listingHttpClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful && resp.code != 207) error("WebDAV PROPFIND failed: ${resp.code}")
            val xml = resp.body?.string().orEmpty()
            parseWebDavResponses(xml, path)
        }
    }

    private fun parseWebDavResponses(xml: String, currentPath: String): List<LanFileEntry> {
        if (xml.isBlank()) return emptyList()
        val factory = DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = true
            runCatching { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
        }
        val doc = factory.newDocumentBuilder().parse(xml.byteInputStream())
        val responses = doc.getElementsByTagNameNS("*", "response")
        val normalizedCur = normalizeRemotePath(currentPath).trimEnd('/')
        val results = mutableListOf<LanFileEntry>()

        for (i in 0 until responses.length) {
            val elem = responses.item(i) as? Element ?: continue
            val hrefRaw = elem.getElementsByTagNameNS("*", "href").item(0)?.textContent?.trim().orEmpty()
            if (hrefRaw.isEmpty()) continue
            val decodedPath = runCatching { URLDecoder.decode(hrefRaw, "UTF-8") }.getOrDefault(hrefRaw)
            val pathOnly = if (decodedPath.startsWith("http")) {
                java.net.URI(decodedPath).path.orEmpty()
            } else decodedPath
            val trimmed = pathOnly.trimEnd('/')
            if (trimmed == normalizedCur || (normalizedCur.isEmpty() && trimmed.isEmpty())) continue

            val name = trimmed.substringAfterLast('/')
            if (name.isBlank()) continue
            val isDir = elem.getElementsByTagNameNS("*", "collection").length > 0 || decodedPath.endsWith("/")
            val lenStr = elem.getElementsByTagNameNS("*", "getcontentlength").item(0)?.textContent?.trim().orEmpty()
            val size = lenStr.toLongOrNull() ?: 0L

            results.add(
                LanFileEntry(
                    name = name,
                    remotePath = if (trimmed.startsWith("/")) trimmed else "/$trimmed",
                    isDirectory = isDir,
                    sizeBytes = size,
                    modifiedAtMillis = 0L,
                )
            )
        }
        return results
    }

    private fun downloadWebDav(config: LanConnectionConfig, remotePath: String, dest: File) {
        val url = buildWebDavUrl(config, remotePath, isDir = false)
        val req = Request.Builder().url(url).get().applyWebDavAuth(config).build()
        httpClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) error("WebDAV download failed: ${resp.code}")
            resp.body?.byteStream()?.use { input ->
                BufferedOutputStream(FileOutputStream(dest)).use { out ->
                    input.copyTo(out)
                }
            }
        }
    }

    private fun uploadWebDav(config: LanConnectionConfig, localFile: File, remotePath: String) {
        val url = buildWebDavUrl(config, remotePath, isDir = false)
        val req = Request.Builder()
            .url(url)
            .put(localFile.asRequestBody("application/octet-stream".toMediaType()))
            .applyWebDavAuth(config)
            .build()
        httpClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) error("WebDAV upload failed: ${resp.code}")
        }
    }

    private fun <T> withSmbShare(
        config: LanConnectionConfig,
        timeoutMs: Int = TRANSFER_READ_TIMEOUT_MS,
        block: (DiskShare) -> T,
    ): T {
        val shareName = config.shareName.trim().ifBlank {
            error("SMB share name is required")
        }
        val smbConfig = SmbConfig.builder()
            .withTimeout(timeoutMs.toLong(), TimeUnit.MILLISECONDS)
            .withSoTimeout(timeoutMs.toLong(), TimeUnit.MILLISECONDS)
            .build()
        val client = SMBClient(smbConfig)
        client.use { c ->
            c.connect(config.host.trim(), config.port).use { conn ->
                val auth = if (config.username.isBlank()) {
                    AuthenticationContext.anonymous()
                } else {
                    AuthenticationContext(config.username.trim(), config.password.toCharArray(), "")
                }
                conn.authenticate(auth).use { session ->
                    (session.connectShare(shareName) as DiskShare).use { share ->
                        return block(share)
                    }
                }
            }
        }
    }

    private fun listSmb(config: LanConnectionConfig, path: String): List<LanFileEntry> = withSmbShare(
        config = config,
        timeoutMs = LIST_READ_TIMEOUT_MS,
    ) { share ->
        val smbDir = toSmbPath(path)
        share.list(smbDir)
            .filter { it.fileName != "." && it.fileName != ".." }
            .map { info ->
                val isDir = (info.fileAttributes and 0x10L) != 0L
                LanFileEntry(
                    name = info.fileName,
                    remotePath = combineRemotePath(path, info.fileName),
                    isDirectory = isDir,
                    sizeBytes = info.endOfFile,
                    modifiedAtMillis = info.lastWriteTime.toEpochMillis(),
                )
            }
    }

    private fun downloadSmb(config: LanConnectionConfig, remotePath: String, dest: File) = withSmbShare(config) { share ->
        val f = share.openFile(
            toSmbPath(remotePath),
            EnumSet.of(AccessMask.GENERIC_READ),
            null,
            SMB2ShareAccess.ALL,
            SMB2CreateDisposition.FILE_OPEN,
            null,
        )
        f.use { remoteFile ->
            remoteFile.inputStream.use { input ->
                BufferedOutputStream(FileOutputStream(dest)).use { out ->
                    input.copyTo(out)
                }
            }
        }
    }

    private fun uploadSmb(config: LanConnectionConfig, localFile: File, remotePath: String) = withSmbShare(config) { share ->
        val f = share.openFile(
            toSmbPath(remotePath),
            EnumSet.of(AccessMask.GENERIC_WRITE),
            null,
            SMB2ShareAccess.ALL,
            SMB2CreateDisposition.FILE_OVERWRITE_IF,
            null,
        )
        f.use { remoteFile ->
            remoteFile.outputStream.use { out ->
                FileInputStream(localFile).use { input ->
                    input.copyTo(out)
                }
            }
        }
    }

    private fun Request.Builder.applyWebDavAuth(config: LanConnectionConfig): Request.Builder {
        if (config.username.isNotBlank()) {
            header("Authorization", Credentials.basic(config.username.trim(), config.password))
        }
        return this
    }

    private fun buildWebDavUrl(config: LanConnectionConfig, path: String, isDir: Boolean): String {
        val scheme = if (config.useHttps) "https" else "http"
        val cleanHost = config.host.trim().removePrefix("http://").removePrefix("https://").trimEnd('/')
        val normalized = normalizeRemotePath(path)
        val suffix = if (isDir && !normalized.endsWith("/")) "$normalized/" else normalized
        return "$scheme://$cleanHost:${config.port}$suffix"
    }

    private fun normalizeRemotePath(path: String): String {
        val p = path.trim().replace('\\', '/')
        return if (p.isEmpty() || p == "/") "/" else "/${p.trim('/')}"
    }

    private fun combineRemotePath(parent: String, child: String): String {
        val cleanParent = normalizeRemotePath(parent).trimEnd('/')
        val cleanChild = child.trim().trim('/')
        return if (cleanParent.isEmpty()) "/$cleanChild" else "$cleanParent/$cleanChild"
    }

    private fun toSmbPath(remotePath: String): String {
        return remotePath.trim('/').replace('/', '\\')
    }
}
