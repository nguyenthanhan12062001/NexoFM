package com.nexo.filemanager.fileaccess

import android.content.Context
import com.nexo.filemanager.core.webserver.DatabaseStatusInfo
import com.nexo.filemanager.core.webserver.PhpRuntimeInfo
import com.nexo.filemanager.core.webserver.WebHostingMode
import com.nexo.filemanager.core.webserver.WebRequestLogEntry
import com.nexo.filemanager.core.webserver.WebServerRuntimeStatus
import com.nexo.filemanager.core.webserver.WebsiteProfile
import com.nexo.filemanager.nativecore.NativeCore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.net.ServerSocket
import java.net.Socket
import java.util.Locale
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

/**
 * HTTP/1.1 Web Server Engine supporting both Static Hosting and PHP Hosting (via [PhpCgiExecutor])
 * with strict canonical path confinement, LAN-interface access guard, HTTP Basic Auth,
 * ETag/304 caching, and bounded connection concurrency.
 */
class WebServerEngine(
    private val context: Context,
    phpBinaryOverride: String? = null,
) {
    val phpExecutor = PhpCgiExecutor(context, phpBinaryOverride)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val connectionLimiter = Semaphore(MAX_CONCURRENT_CONNECTIONS)
    private val totalRequestsCounter = AtomicLong(0L)
    private val errorRequestsCounter = AtomicLong(0L)
    private val activeConnectionsCounter = AtomicInteger(0)

    private var serverSocket: ServerSocket? = null
    private var acceptJob: Job? = null

    private val _status = MutableStateFlow(WebServerRuntimeStatus())
    val status: StateFlow<WebServerRuntimeStatus> = _status.asStateFlow()

    private val _logs = MutableStateFlow<List<WebRequestLogEntry>>(emptyList())
    val logs: StateFlow<List<WebRequestLogEntry>> = _logs.asStateFlow()

    suspend fun refreshDiagnostics(rootPath: String? = null): WebServerRuntimeStatus {
        val phpInfo = phpExecutor.probeRuntime()
        val targetRoot = rootPath?.takeIf { it.isNotBlank() } ?: _status.value.rootPath
        val dbInfo = if (targetRoot.isNotBlank()) {
            phpExecutor.inspectDatabaseStatus(targetRoot, phpInfo)
        } else {
            DatabaseStatusInfo(
                sqliteAvailable = true,
                pdoSqliteAvailable = "pdo_sqlite" in phpInfo.extensions.map { it.lowercase(Locale.ROOT) },
            )
        }
        val lanIp = WebServerHttpParser.resolveLanIpv4() ?: "127.0.0.1"
        _status.update { cur ->
            val effectivePort = cur.port
            cur.copy(
                lanIp = lanIp,
                accessUrl = if (cur.isRunning) "http://$lanIp:$effectivePort/" else cur.accessUrl,
                phpRuntime = phpInfo,
                databaseStatus = dbInfo,
            )
        }
        return _status.value
    }

    suspend fun createSqliteDatabaseFile(websiteRoot: String, dbFileName: String): Result<File> =
        withContext(Dispatchers.IO) {
            runCatching {
                val rootDir = File(websiteRoot)
                require(rootDir.isDirectory) { "Website root does not exist: $websiteRoot" }
                val cleanName = dbFileName.trim().replace(Regex("[^A-Za-z0-9._-]"), "_")
                require(cleanName.isNotBlank()) { "Database file name is required" }
                val normalizedName = if (cleanName.endsWith(".sqlite", true) ||
                    cleanName.endsWith(".sqlite3", true) ||
                    cleanName.endsWith(".db", true)
                ) {
                    cleanName
                } else {
                    "$cleanName.sqlite"
                }
                val target = File(rootDir, normalizedName)
                val canonRoot = rootDir.canonicalPath
                val canonTarget = target.canonicalPath
                require(canonTarget.startsWith(canonRoot + File.separator)) {
                    "Database path escapes website root"
                }
                if (!target.exists()) {
                    // Write standard SQLite 3 empty header or open via Android SQLiteDatabase when available
                    val opened = runCatching {
                        val dbClass = Class.forName("android.database.sqlite.SQLiteDatabase")
                        val openMethod = dbClass.getMethod(
                            "openOrCreateDatabase",
                            File::class.java,
                            Class.forName("android.database.sqlite.SQLiteDatabase\$CursorFactory"),
                        )
                        val db = openMethod.invoke(null, target, null)
                        val closeMethod = dbClass.getMethod("close")
                        closeMethod.invoke(db)
                        true
                    }.getOrDefault(false)
                    if (!opened) {
                        target.createNewFile()
                    }
                }
                refreshDiagnostics(websiteRoot)
                target
            }
        }

    suspend fun start(profile: WebsiteProfile): Result<WebServerRuntimeStatus> = withContext(Dispatchers.IO) {
        stop()

        val rootDir = File(profile.rootPath)
        if (!rootDir.exists() || !rootDir.isDirectory) {
            val err = "Website root folder does not exist: ${profile.rootPath}"
            _status.update { it.copy(isRunning = false, lastError = err) }
            return@withContext Result.failure(IllegalArgumentException(err))
        }
        val canonicalRoot = runCatching { rootDir.canonicalPath }.getOrNull()
            ?: return@withContext Result.failure(IllegalStateException("Cannot resolve canonical website root"))

        val phpInfo: PhpRuntimeInfo = if (profile.mode == WebHostingMode.PHP) {
            val probed = phpExecutor.probeRuntime()
            if (!probed.isAvailable) {
                val err = probed.diagnosticMessage.ifBlank {
                    "PHP runtime binary (${PhpCgiExecutor.PHP_CGI_LIB_NAME}) is not available."
                }
                _status.update {
                    it.copy(
                        isRunning = false,
                        phpRuntime = probed,
                        lastError = err,
                    )
                }
                return@withContext Result.failure(IllegalStateException(err))
            }
            phpExecutor.prepareProfileWorkspace(profile, canonicalRoot)
            probed
        } else {
            phpExecutor.probeRuntime()
        }

        val dbInfo = phpExecutor.inspectDatabaseStatus(canonicalRoot, phpInfo)

        val boundSocket = runCatching { ServerSocket(profile.port) }.getOrElse { err ->
            val msg = "Unable to bind port ${profile.port}: ${err.message}"
            _status.update { it.copy(isRunning = false, lastError = msg) }
            return@withContext Result.failure(err)
        }

        serverSocket = boundSocket
        val actualPort = boundSocket.localPort
        val lanIp = WebServerHttpParser.resolveLanIpv4() ?: "127.0.0.1"
        val accessUrl = "http://$lanIp:$actualPort/"

        totalRequestsCounter.set(0L)
        errorRequestsCounter.set(0L)
        activeConnectionsCounter.set(0)

        val runningStatus = WebServerRuntimeStatus(
            isRunning = true,
            activeProfileId = profile.id,
            activeProfileName = profile.name,
            mode = profile.mode,
            rootPath = canonicalRoot,
            port = actualPort,
            lanIp = lanIp,
            accessUrl = accessUrl,
            totalRequests = 0L,
            activeConnections = 0,
            errorRequests = 0L,
            lastError = null,
            phpRuntime = phpInfo,
            databaseStatus = dbInfo,
        )
        _status.value = runningStatus
        appendLog(
            WebRequestLogEntry(
                timestampMillis = System.currentTimeMillis(),
                method = "SYSTEM",
                path = "/",
                statusCode = 200,
                durationMs = 0L,
                clientIp = lanIp,
                handlerType = profile.mode.name,
                detail = "Server started on $accessUrl (root=$canonicalRoot)",
            )
        )

        acceptJob = scope.launch {
            while (isActive && !boundSocket.isClosed) {
                val socket = runCatching { boundSocket.accept() }.getOrNull() ?: break
                launch {
                    connectionLimiter.withPermit {
                        handleConnection(socket, profile.copy(port = actualPort), canonicalRoot)
                    }
                }
            }
        }

        Result.success(runningStatus)
    }

    suspend fun stop() {
        val stoppedProfileId = _status.value.activeProfileId
        val sock = serverSocket
        serverSocket = null
        runCatching { sock?.close() }
        val job = acceptJob
        acceptJob = null
        runCatching { job?.cancelAndJoin() }
        activeConnectionsCounter.set(0)
        val wasRunning = _status.value.isRunning
        _status.update {
            it.copy(
                isRunning = false,
                activeConnections = 0,
            )
        }
        withContext(Dispatchers.IO) {
            runCatching { phpExecutor.clearWorkspaceTemp(stoppedProfileId?.takeIf { it.isNotBlank() }) }
        }
        if (wasRunning) {
            appendLog(
                WebRequestLogEntry(
                    timestampMillis = System.currentTimeMillis(),
                    method = "SYSTEM",
                    path = "/",
                    statusCode = 200,
                    durationMs = 0L,
                    clientIp = _status.value.lanIp,
                    handlerType = "STOP",
                    detail = "Server stopped cleanly",
                )
            )
        }
    }

    fun clearLogs() {
        _logs.value = emptyList()
    }

    private suspend fun handleConnection(
        socket: Socket,
        profile: WebsiteProfile,
        canonicalRoot: String,
    ) {
        val startMs = System.currentTimeMillis()
        val clientAddr = socket.inetAddress
        val clientIp = clientAddr?.hostAddress ?: "unknown"
        val activeNow = activeConnectionsCounter.incrementAndGet()
        _status.update { it.copy(activeConnections = activeNow) }

        var loggedMethod = "UNKNOWN"
        var loggedPath = "/"
        var loggedStatus = 500
        var loggedHandler = profile.mode.name
        var loggedDetail = ""

        try {
            socket.soTimeout = 15_000
            val input = BufferedInputStream(socket.getInputStream())
            val output = BufferedOutputStream(socket.getOutputStream())

            if (profile.bindLanOnly && !WebServerHttpParser.isAllowedLanOrLoopback(clientAddr)) {
                loggedStatus = 403
                loggedDetail = "Blocked non-LAN client $clientIp"
                WebServerHttpParser.writeSimpleResponse(output, 403, "Forbidden", "Access restricted to LAN / localhost.")
                return
            }

            val readResult = WebServerHttpParser.readHttpRequest(
                input = input,
                maxBodyBytes = minOf(
                    profile.phpConfig.postMaxSizeMb.coerceIn(1, 512).toLong() * 1024L * 1024L,
                    MAX_BUFFERED_REQUEST_BODY_BYTES,
                ),
            )
            val parsed = when (readResult) {
                is ReadRequestResult.Ok -> readResult.request
                is ReadRequestResult.TooLarge -> {
                    loggedStatus = 413
                    loggedDetail = "HTTP request body exceeds limit"
                    WebServerHttpParser.writeSimpleResponse(output, 413, "Payload Too Large", "Request entity too large.")
                    return
                }
                is ReadRequestResult.BadRequest -> {
                    loggedStatus = 400
                    loggedDetail = "Malformed HTTP request"
                    WebServerHttpParser.writeSimpleResponse(output, 400, "Bad Request", "Malformed HTTP request.")
                    return
                }
            }

            loggedMethod = parsed.method
            loggedPath = parsed.rawTarget

            // HTTP Basic Auth check
            if (profile.authConfig.enabled) {
                if (!WebServerHttpParser.verifyBasicAuth(
                        parsed.headers["authorization"],
                        profile.authConfig.username,
                        profile.authConfig.passwordSaltAndHash,
                    )
                ) {
                    loggedStatus = 401
                    loggedDetail = "Authentication required"
                    WebServerHttpParser.writeSimpleResponse(
                        output = output,
                        statusCode = 401,
                        reason = "Unauthorized",
                        bodyText = "Authentication required.",
                        extraHeaders = listOf("WWW-Authenticate" to "Basic realm=\"Nexo Web Server\""),
                    )
                    return
                }
            }

            val rawTargetNoFragment = parsed.rawTarget.substringBefore('#')
            val qIdx = rawTargetNoFragment.indexOf('?')
            val rawPath = if (qIdx >= 0) rawTargetNoFragment.substring(0, qIdx) else rawTargetNoFragment
            val queryString = if (qIdx >= 0) rawTargetNoFragment.substring(qIdx + 1) else ""

            val decodedPath = WebServerHttpParser.safeDecodePath(rawPath)
            if (decodedPath == null) {
                loggedStatus = 403
                loggedDetail = "Blocked invalid or traversal path: $rawPath"
                WebServerHttpParser.writeSimpleResponse(output, 403, "Forbidden", "Invalid path.")
                return
            }

            val targetResolution = resolveTarget(canonicalRoot, decodedPath, profile)
            if (targetResolution == null) {
                loggedStatus = 403
                loggedDetail = "Blocked path traversal: $decodedPath"
                WebServerHttpParser.writeSimpleResponse(output, 403, "Forbidden", "Access denied.")
                return
            }

            when (targetResolution) {
                is TargetResolution.Forbidden -> {
                    loggedStatus = 403
                    loggedDetail = targetResolution.reason
                    WebServerHttpParser.writeSimpleResponse(output, 403, "Forbidden", targetResolution.reason)
                }
                is TargetResolution.NotFound -> {
                    loggedStatus = 404
                    loggedDetail = "Not found: $decodedPath"
                    WebServerHttpParser.writeSimpleResponse(output, 404, "Not Found", "404 Not Found: $decodedPath")
                }
                is TargetResolution.DirectoryListing -> {
                    if (parsed.method !in setOf("GET", "HEAD")) {
                        loggedStatus = 405
                        WebServerHttpParser.writeSimpleResponse(output, 405, "Method Not Allowed", "Method not allowed.")
                    } else {
                        loggedStatus = 200
                        loggedHandler = "DIR"
                        val html = WebServerDirectoryRenderer.buildDirectoryListingHtml(decodedPath, targetResolution.dir)
                        WebServerHttpParser.writeBytesResponse(
                            output = output,
                            statusCode = 200,
                            reason = "OK",
                            headers = listOf("Content-Type" to "text/html; charset=utf-8"),
                            body = html.toByteArray(Charsets.UTF_8),
                            headOnly = parsed.method == "HEAD",
                        )
                    }
                }
                is TargetResolution.StaticFile -> {
                    val file = targetResolution.file
                    if (profile.mode == WebHostingMode.PHP && file.extension.equals("php", ignoreCase = true)) {
                        loggedHandler = "PHP"
                        val cgiReq = CgiHttpRequest(
                            method = parsed.method,
                            requestUri = parsed.rawTarget,
                            scriptName = targetResolution.scriptName,
                            pathInfo = targetResolution.pathInfo,
                            queryString = queryString,
                            headers = parsed.headers,
                            body = parsed.body,
                            remoteAddr = clientIp,
                            serverPort = profile.port,
                        )
                        val cgiResp = phpExecutor.execute(file, cgiReq, profile, canonicalRoot)
                        loggedStatus = cgiResp.statusCode
                        loggedDetail = cgiResp.stderrLog.take(240)
                        WebServerHttpParser.writeBytesResponse(
                            output = output,
                            statusCode = cgiResp.statusCode,
                            reason = cgiResp.reasonPhrase,
                            headers = cgiResp.headers,
                            body = cgiResp.body,
                            headOnly = parsed.method == "HEAD",
                        )
                    } else if (file.extension.equals("php", ignoreCase = true)) {
                        // Static mode MUST NOT execute PHP or leak PHP source code
                        loggedStatus = 403
                        loggedDetail = "PHP execution disabled in Static Hosting mode"
                        WebServerHttpParser.writeSimpleResponse(output, 403, "Forbidden", "Server-side script execution is disabled in Static mode.")
                    } else {
                        loggedHandler = "STATIC"
                        loggedStatus = serveStaticFile(
                            output = output,
                            file = file,
                            method = parsed.method,
                            requestHeaders = parsed.headers,
                        )
                    }
                }
            }
        } catch (t: Throwable) {
            loggedStatus = 500
            loggedDetail = t.message.orEmpty()
            runCatching {
                WebServerHttpParser.writeSimpleResponse(
                    BufferedOutputStream(socket.getOutputStream()),
                    500,
                    "Internal Server Error",
                    "Internal Server Error",
                )
            }
        } finally {
            runCatching { socket.close() }
            val elapsed = (System.currentTimeMillis() - startMs).coerceAtLeast(0L)
            val total = totalRequestsCounter.incrementAndGet()
            val errors = if (loggedStatus >= 400) errorRequestsCounter.incrementAndGet() else errorRequestsCounter.get()
            val activeLeft = activeConnectionsCounter.decrementAndGet().coerceAtLeast(0)
            _status.update {
                it.copy(
                    totalRequests = total,
                    errorRequests = errors,
                    activeConnections = activeLeft,
                )
            }
            appendLog(
                WebRequestLogEntry(
                    timestampMillis = System.currentTimeMillis(),
                    method = loggedMethod,
                    path = loggedPath,
                    statusCode = loggedStatus,
                    durationMs = elapsed,
                    clientIp = clientIp,
                    handlerType = loggedHandler,
                    detail = loggedDetail,
                )
            )
        }
    }

    private fun serveStaticFile(
        output: BufferedOutputStream,
        file: File,
        method: String,
        requestHeaders: Map<String, String>,
    ): Int {
        if (method != "GET" && method != "HEAD") {
            WebServerHttpParser.writeSimpleResponse(
                output = output,
                statusCode = 405,
                reason = "Method Not Allowed",
                bodyText = "Static hosting supports GET and HEAD only.",
                extraHeaders = listOf("Allow" to "GET, HEAD"),
            )
            return 405
        }
        if (!file.isFile || !file.canRead()) {
            WebServerHttpParser.writeSimpleResponse(output, 404, "Not Found", "File not found.")
            return 404
        }

        val length = file.length()
        val lastModified = file.lastModified()
        val etag = computeETag(file, length, lastModified)
        val mime = WebServerHttpParser.resolveMimeType(file.name)
        val lastModFormatted = WebServerHttpParser.formatHttpDate(lastModified)

        val ifNoneMatch = requestHeaders["if-none-match"]?.trim()
        if (ifNoneMatch != null && (ifNoneMatch == etag || ifNoneMatch == "*")) {
            val headerBytes = buildString {
                append("HTTP/1.1 304 Not Modified\r\n")
                append("ETag: $etag\r\n")
                append("Last-Modified: $lastModFormatted\r\n")
                append("Cache-Control: public, max-age=60\r\n")
                append("Connection: close\r\n\r\n")
            }.toByteArray(Charsets.ISO_8859_1)
            output.write(headerBytes)
            output.flush()
            return 304
        }

        val headers = listOf(
            "Content-Type" to mime,
            "Content-Length" to length.toString(),
            "ETag" to etag,
            "Last-Modified" to lastModFormatted,
            "Cache-Control" to "public, max-age=60",
            "Accept-Ranges" to "none",
            "X-Content-Type-Options" to "nosniff",
        )
        val headerString = buildString {
            append("HTTP/1.1 200 OK\r\n")
            for ((k, v) in headers) {
                append("$k: $v\r\n")
            }
            append("Connection: close\r\n\r\n")
        }
        output.write(headerString.toByteArray(Charsets.ISO_8859_1))

        if (method == "GET") {
            val buffer = ByteArray(32 * 1024)
            FileInputStream(file).use { fis ->
                while (true) {
                    val read = fis.read(buffer)
                    if (read <= 0) break
                    output.write(buffer, 0, read)
                }
            }
        }
        output.flush()
        return 200
    }

    private sealed interface TargetResolution {
        data class StaticFile(
            val file: File,
            val scriptName: String,
            val pathInfo: String,
        ) : TargetResolution

        data class DirectoryListing(val dir: File) : TargetResolution
        data class Forbidden(val reason: String) : TargetResolution
        data object NotFound : TargetResolution
    }

    private fun resolveTarget(
        canonicalRoot: String,
        decodedPath: String,
        profile: WebsiteProfile,
    ): TargetResolution? {
        val normalizedRel = decodedPath.trimStart('/')
        // Block sensitive dotfiles & raw SQLite downloads over HTTP
        val segments = normalizedRel.split('/').filter { it.isNotEmpty() }
        if (segments.any { it.startsWith(".") }) {
            return TargetResolution.Forbidden("Hidden files are restricted.")
        }

        // Check direct path first
        val candidate = if (normalizedRel.isEmpty()) File(canonicalRoot) else File(canonicalRoot, normalizedRel)
        val canonCandidate = runCatching { candidate.canonicalPath }.getOrNull() ?: return null
        if (canonCandidate != canonicalRoot && !canonCandidate.startsWith(canonicalRoot + File.separator)) {
            return null // Path traversal blocked
        }

        val resolved = File(canonCandidate)
        if (resolved.exists()) {
            if (resolved.isDirectory) {
                val defaultCandidates = linkedSetOf(
                    profile.resolvedDefaultDocument(),
                    if (profile.mode == WebHostingMode.PHP) "index.php" else "index.html",
                    "index.html",
                )
                for (docName in defaultCandidates) {
                    val docFile = File(resolved, docName)
                    val docCanon = runCatching { docFile.canonicalPath }.getOrNull() ?: continue
                    if (docCanon.startsWith(canonicalRoot + File.separator) && docFile.isFile) {
                        val relScript = "/" + docFile.relativeTo(File(canonicalRoot)).invariantSeparatorsPath
                        return TargetResolution.StaticFile(docFile, relScript, "")
                    }
                }
                return if (profile.directoryListing) {
                    TargetResolution.DirectoryListing(resolved)
                } else {
                    TargetResolution.Forbidden("Directory listing is disabled.")
                }
            }

            if (WebServerDirectoryRenderer.isProtectedDbFile(resolved.name)) {
                return TargetResolution.Forbidden("Direct HTTP download of database files is disabled.")
            }

            val relScript = "/" + resolved.relativeTo(File(canonicalRoot)).invariantSeparatorsPath
            return TargetResolution.StaticFile(resolved, relScript, "")
        }

        // In PHP mode, support PATH_INFO URLs like /index.php/api/users
        if (profile.mode == WebHostingMode.PHP) {
            val phpIdx = normalizedRel.indexOf(".php/", ignoreCase = true)
            if (phpIdx >= 0) {
                val scriptRel = normalizedRel.substring(0, phpIdx + 4)
                val pathInfo = "/" + normalizedRel.substring(phpIdx + 5)
                val scriptFile = File(canonicalRoot, scriptRel)
                val scriptCanon = runCatching { scriptFile.canonicalPath }.getOrNull() ?: return null
                if (scriptCanon.startsWith(canonicalRoot + File.separator) && scriptFile.isFile) {
                    return TargetResolution.StaticFile(scriptFile, "/$scriptRel", pathInfo)
                }
            }
        }

        return TargetResolution.NotFound
    }

    private fun computeETag(file: File, length: Long, lastModified: Long): String {
        val contentTag = if (length > 64 * 1024) {
            NativeCore.fastHash64(file.absolutePath, 256 * 1024L)
        } else {
            length * 31L + lastModified
        }
        return "\"${length.toString(16)}-${lastModified.toString(16)}-${contentTag.toULong().toString(16)}\""
    }

    private fun appendLog(entry: WebRequestLogEntry) {
        _logs.update { cur ->
            (listOf(entry) + cur).take(MAX_LOG_ENTRIES)
        }
    }

    companion object {
        private const val MAX_CONCURRENT_CONNECTIONS = 24
        private const val MAX_LOG_ENTRIES = 200
        internal const val MAX_BUFFERED_REQUEST_BODY_BYTES = 16L * 1024L * 1024L
    }
}
