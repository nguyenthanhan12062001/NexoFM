package com.nexo.filemanager.fileaccess

import android.content.Context
import android.os.Build
import com.nexo.filemanager.core.webserver.DatabaseStatusInfo
import com.nexo.filemanager.core.webserver.PhpConfig
import com.nexo.filemanager.core.webserver.PhpRuntimeInfo
import com.nexo.filemanager.core.webserver.WebsiteProfile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

data class CgiHttpRequest(
    val method: String,
    val requestUri: String,
    val scriptName: String,
    val pathInfo: String,
    val queryString: String,
    val headers: Map<String, String>,
    val body: ByteArray,
    val remoteAddr: String,
    val serverPort: Int,
)

data class CgiHttpResponse(
    val statusCode: Int,
    val reasonPhrase: String,
    val headers: List<Pair<String, String>>,
    val body: ByteArray,
    val stderrLog: String = "",
)

/**
 * Executes PHP scripts via CGI/1.1 using the cross-compiled `libphp_cgi.so` binary
 * stored in [Context.getApplicationInfo().nativeLibraryDir] (compatible with Android 10+ W^X SELinux
 * when jniLibs.useLegacyPackaging = true) and enforces per-site php.ini sandboxing (`open_basedir`).
 */
class PhpCgiExecutor(
    private val context: Context,
    private val binaryPathOverride: String? = null,
) {

    fun resolveBinaryFile(): File? {
        val override = binaryPathOverride?.trim().orEmpty()
        if (override.isNotEmpty()) {
            val f = File(override)
            if (f.isFile && f.canExecute()) return f
        }
        val nativeLibDir = context.applicationInfo?.nativeLibraryDir
        if (!nativeLibDir.isNullOrBlank()) {
            val candidate = File(nativeLibDir, PHP_CGI_LIB_NAME)
            if (candidate.isFile && candidate.canExecute()) return candidate
        }
        return null
    }

    suspend fun probeRuntime(): PhpRuntimeInfo = withContext(Dispatchers.IO) {
        val abi = Build.SUPPORTED_ABIS?.firstOrNull().orEmpty()
        val bin = resolveBinaryFile()
        if (bin == null) {
            val expectedPath = context.applicationInfo?.nativeLibraryDir?.let {
                File(it, PHP_CGI_LIB_NAME).absolutePath
            } ?: PHP_CGI_LIB_NAME
            return@withContext PhpRuntimeInfo(
                isAvailable = false,
                binaryPath = expectedPath,
                abi = abi,
                diagnosticMessage = "PHP runtime binary ($PHP_CGI_LIB_NAME) is not bundled in this build.",
            )
        }

        val verOut = runCommandCapture(listOf(bin.absolutePath, "-v"), timeoutMs = 4_000L)
        val modOut = runCommandCapture(listOf(bin.absolutePath, "-m"), timeoutMs = 4_000L)
        if (verOut == null) {
            return@withContext PhpRuntimeInfo(
                isAvailable = false,
                binaryPath = bin.absolutePath,
                abi = abi,
                diagnosticMessage = "Failed to execute PHP binary at ${bin.absolutePath}.",
            )
        }

        val firstLine = verOut.lineSequence().firstOrNull { it.isNotBlank() }.orEmpty().trim()
        val versionMatch = Regex("""PHP\s+([0-9]+\.[0-9]+\.[0-9A-Za-z.-]*)""").find(firstLine)
        val version = versionMatch?.groupValues?.getOrNull(1) ?: firstLine
        val sapiMatch = Regex("""\(([^)]+)\)""").find(firstLine)
        val sapi = sapiMatch?.groupValues?.getOrNull(1) ?: "cgi-fcgi"

        val extensions = modOut.orEmpty()
            .lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.startsWith("[") }
            .distinct()
            .sorted()
            .toList()

        PhpRuntimeInfo(
            isAvailable = true,
            binaryPath = bin.absolutePath,
            versionString = version,
            sapiName = sapi,
            extensions = extensions,
            abi = abi,
            diagnosticMessage = "Ready ($firstLine)",
        )
    }

    suspend fun inspectDatabaseStatus(
        websiteRoot: String,
        phpInfo: PhpRuntimeInfo,
    ): DatabaseStatusInfo = withContext(Dispatchers.IO) {
        val extLower = phpInfo.extensions.map { it.lowercase(Locale.ROOT) }.toSet()
        val hasPdoSqlite = "pdo_sqlite" in extLower || "sqlite3" in extLower
        val rootDir = File(websiteRoot)
        val dbFiles = if (rootDir.isDirectory) {
            collectSqliteFiles(rootDir, maxDepth = 4, limit = 50)
        } else {
            emptyList()
        }
        val sqliteReady = hasPdoSqlite || isAndroidSqliteAvailable()
        DatabaseStatusInfo(
            sqliteAvailable = sqliteReady,
            sqliteVersion = if (hasPdoSqlite) "PDO_SQLITE (PHP ${phpInfo.versionString})" else "Android SQLite",
            pdoSqliteAvailable = hasPdoSqlite,
            databaseFiles = dbFiles,
            mariaDbStatus = "MariaDB / MySQL (Future Expansion)",
        )
    }

    fun buildIniContent(
        profile: WebsiteProfile,
        canonicalRoot: String,
        siteTmpDir: File,
        siteSessionDir: File,
    ): String {
        val cfg: PhpConfig = profile.phpConfig
        val memoryMb = cfg.memoryLimitMb.coerceIn(16, 1024)
        val execSec = cfg.maxExecutionTimeSec.coerceIn(5, 300)
        val uploadMb = cfg.uploadMaxFilesizeMb.coerceIn(1, 512)
        val postMb = cfg.postMaxSizeMb.coerceAtLeast(uploadMb).coerceIn(1, 512)
        val gcSec = cfg.sessionGcMaxLifetimeSec.coerceIn(60, 86400)
        val displayErrors = if (cfg.displayErrors) "On" else "Off"

        val baseIni = buildString {
            appendLine("[PHP]")
            appendLine("engine = On")
            appendLine("cgi.force_redirect = 0")
            appendLine("cgi.fix_pathinfo = 1")
            appendLine("doc_root = \"${escapeIniPath(canonicalRoot)}\"")
            appendLine(
                "open_basedir = \"${escapeIniPath(canonicalRoot)}:${escapeIniPath(siteTmpDir.absolutePath)}:${escapeIniPath(siteSessionDir.absolutePath)}\""
            )
            appendLine("sys_temp_dir = \"${escapeIniPath(siteTmpDir.absolutePath)}\"")
            appendLine("upload_tmp_dir = \"${escapeIniPath(siteTmpDir.absolutePath)}\"")
            appendLine("file_uploads = On")
            appendLine("upload_max_filesize = ${uploadMb}M")
            appendLine("post_max_size = ${postMb}M")
            appendLine("memory_limit = ${memoryMb}M")
            appendLine("max_execution_time = $execSec")
            appendLine("display_errors = $displayErrors")
            appendLine("log_errors = On")
            appendLine("error_log = \"${escapeIniPath(File(siteTmpDir, "php_errors.log").absolutePath)}\"")
            appendLine("session.save_handler = files")
            appendLine("session.save_path = \"${escapeIniPath(siteSessionDir.absolutePath)}\"")
            appendLine("session.gc_maxlifetime = $gcSec")
            appendLine("disable_functions = exec,shell_exec,system,passthru,proc_open,popen,pcntl_exec")
        }

        val safeCustom = sanitizeCustomIni(cfg.customIniDirectives)
        return if (safeCustom.isBlank()) baseIni else "$baseIni\n; User custom directives\n$safeCustom\n"
    }

    fun prepareProfileWorkspace(
        profile: WebsiteProfile,
        canonicalRoot: String,
    ): File {
        val safeId = sanitizeProfileId(profile.id)
        val baseDir = File(context.cacheDir, "nexo_webserver/$safeId").apply { mkdirs() }
        val tmpDir = File(baseDir, "tmp").apply { mkdirs() }
        val sessionDir = File(baseDir, "sessions").apply { mkdirs() }
        val iniFile = File(baseDir, "php.ini")
        iniFile.writeText(buildIniContent(profile, canonicalRoot, tmpDir, sessionDir), Charsets.UTF_8)
        return iniFile
    }

    fun clearWorkspaceTemp(profileId: String? = null): Long {
        val webRoot = File(context.cacheDir, "nexo_webserver")
        if (!webRoot.isDirectory) return 0L
        var reclaimed = 0L
        val targetDirs = if (!profileId.isNullOrBlank()) {
            listOf(File(File(webRoot, sanitizeProfileId(profileId)), "tmp"))
        } else {
            webRoot.listFiles().orEmpty().filter { it.isDirectory }.map { File(it, "tmp") }
        }
        for (tmpDir in targetDirs) {
            if (!tmpDir.isDirectory) continue
            tmpDir.listFiles().orEmpty().forEach { child ->
                val len = if (child.isFile) child.length() else child.walkTopDown().filter { it.isFile }.sumOf { it.length() }
                if (child.deleteRecursively()) reclaimed += len
            }
        }
        return reclaimed
    }

    private fun sanitizeProfileId(id: String): String =
        id.replace(Regex("[^A-Za-z0-9_-]"), "_").ifBlank { "default" }

    suspend fun execute(
        scriptFile: File,
        request: CgiHttpRequest,
        profile: WebsiteProfile,
        canonicalRoot: String,
    ): CgiHttpResponse = withContext(Dispatchers.IO) {
        val bin = resolveBinaryFile()
            ?: return@withContext CgiHttpResponse(
                statusCode = 503,
                reasonPhrase = "Service Unavailable",
                headers = listOf("Content-Type" to "text/plain; charset=utf-8"),
                body = "PHP runtime ($PHP_CGI_LIB_NAME) is not available in this build.".toByteArray(Charsets.UTF_8),
                stderrLog = "Missing executable $PHP_CGI_LIB_NAME",
            )

        val iniFile = prepareProfileWorkspace(profile, canonicalRoot)
        val tmpDir = File(iniFile.parentFile, "tmp").apply { mkdirs() }

        val pb = ProcessBuilder(bin.absolutePath, "-c", iniFile.absolutePath)
        pb.directory(scriptFile.parentFile ?: File(canonicalRoot))
        val env = pb.environment()
        env["GATEWAY_INTERFACE"] = "CGI/1.1"
        env["SERVER_SOFTWARE"] = "NexoWebServer/1.0"
        env["SERVER_PROTOCOL"] = "HTTP/1.1"
        env["REQUEST_METHOD"] = request.method
        env["SCRIPT_FILENAME"] = scriptFile.canonicalPath
        env["SCRIPT_NAME"] = request.scriptName
        env["PATH_INFO"] = request.pathInfo
        if (request.pathInfo.isNotEmpty()) {
            env["PATH_TRANSLATED"] = File(canonicalRoot, request.pathInfo.trimStart('/')).absolutePath
        }
        env["DOCUMENT_ROOT"] = canonicalRoot
        env["QUERY_STRING"] = request.queryString
        env["REQUEST_URI"] = request.requestUri
        env["REDIRECT_STATUS"] = "200"
        env["REMOTE_ADDR"] = request.remoteAddr
        env["SERVER_PORT"] = request.serverPort.toString()
        env["SERVER_NAME"] = request.headers["host"]?.substringBefore(':') ?: "localhost"
        env["PHPRC"] = iniFile.parentFile?.absolutePath.orEmpty()
        env["PHP_INI_SCAN_DIR"] = ""
        env["TMPDIR"] = tmpDir.absolutePath

        request.headers["content-type"]?.let { env["CONTENT_TYPE"] = it }
        if (request.body.isNotEmpty() || request.method in setOf("POST", "PUT", "PATCH")) {
            env["CONTENT_LENGTH"] = request.body.size.toString()
        }

        for ((rawKey, value) in request.headers) {
            val normalized = rawKey.uppercase(Locale.ROOT).replace('-', '_')
            if (normalized != "CONTENT_TYPE" && normalized != "CONTENT_LENGTH") {
                env["HTTP_$normalized"] = value
            }
        }

        val process = pb.start()
        val timeoutMs = profile.phpConfig.maxExecutionTimeSec.coerceIn(5, 300) * 1000L + 2_000L
        val timedOut = AtomicBoolean(false)
        val killTask = timeoutScheduler.schedule(
            {
                timedOut.set(true)
                runCatching { process.destroyForcibly() }
            },
            timeoutMs,
            TimeUnit.MILLISECONDS,
        )

        val result = try {
            withTimeoutOrNull(timeoutMs + 500L) {
                coroutineScope {
                    val writeJob = async(Dispatchers.IO) {
                        runCatching {
                            process.outputStream.use { stdin ->
                                if (request.body.isNotEmpty()) {
                                    stdin.write(request.body)
                                }
                                stdin.flush()
                            }
                        }
                    }
                    val stdoutFuture = async(Dispatchers.IO) {
                        process.inputStream.use { readStreamBounded(it, MAX_CGI_STDOUT_BYTES) }
                    }
                    val stderrFuture = async(Dispatchers.IO) {
                        process.errorStream.use { readStreamBounded(it, MAX_CGI_STDERR_BYTES).toString(Charsets.UTF_8) }
                    }

                    writeJob.await()
                    val outBytes = stdoutFuture.await()
                    val errText = stderrFuture.await()
                    process.waitFor(2, TimeUnit.SECONDS)
                    Triple(outBytes, errText, process.exitValue())
                }
            }
        } finally {
            killTask.cancel(false)
        }

        if (result == null || timedOut.get()) {
            runCatching { process.destroyForcibly() }
            return@withContext CgiHttpResponse(
                statusCode = 504,
                reasonPhrase = "Gateway Timeout",
                headers = listOf("Content-Type" to "text/plain; charset=utf-8"),
                body = "PHP script execution timed out after ${profile.phpConfig.maxExecutionTimeSec}s.".toByteArray(Charsets.UTF_8),
                stderrLog = "Execution timed out",
            )
        }

        val (rawOut, stderrText, exitCode) = result
        parseCgiOutput(rawOut, stderrText, exitCode)
    }

    internal fun parseCgiOutput(
        rawBytes: ByteArray,
        stderrText: String,
        exitCode: Int,
    ): CgiHttpResponse {
        val separator = findHeaderBodySplit(rawBytes)
        if (separator == null) {
            return if (exitCode != 0 && rawBytes.isEmpty()) {
                CgiHttpResponse(
                    statusCode = 500,
                    reasonPhrase = "Internal Server Error",
                    headers = listOf("Content-Type" to "text/plain; charset=utf-8"),
                    body = "PHP execution failed (exit=$exitCode): $stderrText".toByteArray(Charsets.UTF_8),
                    stderrLog = stderrText,
                )
            } else {
                CgiHttpResponse(
                    statusCode = 200,
                    reasonPhrase = "OK",
                    headers = listOf("Content-Type" to "text/html; charset=utf-8"),
                    body = rawBytes,
                    stderrLog = stderrText,
                )
            }
        }

        val (headerEndIdx, sepLen) = separator
        val headerBlock = String(rawBytes, 0, headerEndIdx, Charsets.ISO_8859_1)
        val bodyBytes = rawBytes.copyOfRange(headerEndIdx + sepLen, rawBytes.size)

        var statusCode = 200
        var reasonPhrase = "OK"
        val headers = mutableListOf<Pair<String, String>>()
        var hasContentType = false

        for (rawLine in headerBlock.lines()) {
            val line = rawLine.trimEnd('\r')
            if (line.isBlank()) continue
            val colon = line.indexOf(':')
            if (colon <= 0) continue
            val key = line.substring(0, colon).trim()
            val value = line.substring(colon + 1).trim()
            if (key.equals("Status", ignoreCase = true)) {
                val parts = value.split(' ', limit = 2)
                statusCode = parts.firstOrNull()?.toIntOrNull() ?: 200
                reasonPhrase = parts.getOrNull(1)?.takeIf { it.isNotBlank() } ?: defaultReason(statusCode)
            } else {
                if (key.equals("Content-Type", ignoreCase = true)) {
                    hasContentType = true
                }
                headers.add(key to value)
            }
        }

        if (!hasContentType) {
            headers.add("Content-Type" to "text/html; charset=utf-8")
        }

        return CgiHttpResponse(
            statusCode = statusCode,
            reasonPhrase = reasonPhrase,
            headers = headers,
            body = bodyBytes,
            stderrLog = stderrText,
        )
    }

    private fun findHeaderBodySplit(bytes: ByteArray): Pair<Int, Int>? {
        for (i in 0 until bytes.size - 1) {
            if (i <= bytes.size - 4 &&
                bytes[i] == '\r'.code.toByte() &&
                bytes[i + 1] == '\n'.code.toByte() &&
                bytes[i + 2] == '\r'.code.toByte() &&
                bytes[i + 3] == '\n'.code.toByte()
            ) {
                return i to 4
            }
            if (bytes[i] == '\n'.code.toByte() && bytes[i + 1] == '\n'.code.toByte()) {
                return i to 2
            }
        }
        return null
    }

    private fun sanitizeCustomIni(raw: String): String {
        val blockedKeys = setOf(
            "open_basedir",
            "disable_functions",
            "doc_root",
            "extension_dir",
            "auto_prepend_file",
            "auto_append_file",
        )
        return raw.lineSequence()
            .map { it.trim() }
            .filter { line ->
                line.isNotEmpty() && !line.startsWith(";") && !line.startsWith("#") &&
                    blockedKeys.none { blocked ->
                        line.substringBefore('=').trim().equals(blocked, ignoreCase = true)
                    }
            }
            .joinToString("\n")
    }

    private fun escapeIniPath(path: String): String =
        path.replace("\"", "").replace("\n", "").replace("\r", "")

    private fun runCommandCapture(cmd: List<String>, timeoutMs: Long): String? {
        return runCatching {
            val proc = ProcessBuilder(cmd)
                .redirectErrorStream(true)
                .start()
            val timedOut = AtomicBoolean(false)
            val killTask = timeoutScheduler.schedule(
                {
                    timedOut.set(true)
                    runCatching { proc.destroyForcibly() }
                },
                timeoutMs,
                TimeUnit.MILLISECONDS,
            )
            try {
                val out = proc.inputStream.use { readStreamBounded(it, MAX_PROBE_OUTPUT_BYTES) }
                val finished = proc.waitFor(timeoutMs, TimeUnit.MILLISECONDS)
                if (!finished || timedOut.get()) {
                    proc.destroyForcibly()
                    return null
                }
                String(out, Charsets.UTF_8)
            } finally {
                killTask.cancel(false)
            }
        }.getOrNull()
    }

    internal fun readStreamBounded(input: InputStream, maxBytes: Int): ByteArray {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(16 * 1024)
        var total = 0
        while (total < maxBytes) {
            val toRead = minOf(buf.size, maxBytes - total)
            val r = input.read(buf, 0, toRead)
            if (r <= 0) break
            out.write(buf, 0, r)
            total += r
        }
        return out.toByteArray()
    }

    private fun collectSqliteFiles(dir: File, maxDepth: Int, limit: Int): List<String> {
        val result = mutableListOf<String>()
        val queue = ArrayDeque<Pair<File, Int>>()
        queue.add(dir to 0)
        while (queue.isNotEmpty() && result.size < limit) {
            val (cur, depth) = queue.removeFirst()
            val children = cur.listFiles() ?: continue
            for (child in children) {
                if (result.size >= limit) break
                if (child.isDirectory) {
                    if (depth < maxDepth && !child.name.startsWith(".")) {
                        queue.add(child to depth + 1)
                    }
                } else if (child.isFile) {
                    val lower = child.name.lowercase(Locale.ROOT)
                    if (lower.endsWith(".sqlite") || lower.endsWith(".sqlite3") || lower.endsWith(".db")) {
                        result.add(child.absolutePath)
                    }
                }
            }
        }
        return result.sorted()
    }

    private fun isAndroidSqliteAvailable(): Boolean {
        return runCatching {
            Class.forName("android.database.sqlite.SQLiteDatabase")
            true
        }.getOrDefault(false)
    }

    private fun defaultReason(code: Int): String = when (code) {
        200 -> "OK"
        201 -> "Created"
        204 -> "No Content"
        301 -> "Moved Permanently"
        302 -> "Found"
        304 -> "Not Modified"
        400 -> "Bad Request"
        401 -> "Unauthorized"
        403 -> "Forbidden"
        404 -> "Not Found"
        405 -> "Method Not Allowed"
        500 -> "Internal Server Error"
        503 -> "Service Unavailable"
        504 -> "Gateway Timeout"
        else -> "OK"
    }

    companion object {
        const val PHP_CGI_LIB_NAME = "libphp_cgi.so"
        const val MAX_CGI_STDOUT_BYTES = 16 * 1024 * 1024
        const val MAX_CGI_STDERR_BYTES = 1024 * 1024
        private const val MAX_PROBE_OUTPUT_BYTES = 256 * 1024

        private val timeoutScheduler: ScheduledExecutorService = Executors.newSingleThreadScheduledExecutor { r ->
            Thread(r, "nexo-php-watchdog").apply { isDaemon = true }
        }
    }
}
