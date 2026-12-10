package com.nexo.filemanager.fileaccess

import com.nexo.filemanager.core.format.ByteSizeFormatter
import com.nexo.filemanager.core.model.WifiShareStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.BufferedReader
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.io.PrintWriter
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import java.net.URLEncoder
import java.util.Locale

/**
 * Local Wi-Fi File Transfer Server (HTTP browser portal + FTP service)
 * with strict canonical-path confinement, HTML escaping, and optional PIN verification.
 */
class WifiTransferServer {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var httpServerSocket: ServerSocket? = null
    private var ftpServerSocket: ServerSocket? = null
    private var serverJob: Job? = null

    private val _status = MutableStateFlow(WifiShareStatus())
    val status: StateFlow<WifiShareStatus> = _status.asStateFlow()

    fun start(
        rootDirPath: String = "/storage/emulated/0",
        portHttp: Int = 8088,
        portFtp: Int = 2121,
        pinCode: String = "",
    ) {
        stop()
        val rootDir = File(rootDirPath).let { if (it.isDirectory) it else File("/storage/emulated/0") }
        val canonicalRoot = rootDir.canonicalPath
        val ip = resolveLocalWifiIpv4() ?: "127.0.0.1"

        val httpBind = runCatching { ServerSocket(portHttp) }.getOrNull()
        val ftpBind = runCatching { ServerSocket(portFtp) }.getOrNull()
        if (httpBind == null && ftpBind == null) {
            _status.value = WifiShareStatus(
                isRunning = false,
                errorMessage = "Unable to bind ports $portHttp / $portFtp",
            )
            return
        }

        httpServerSocket = httpBind
        ftpServerSocket = ftpBind
        val actualHttpPort = httpBind?.localPort ?: portHttp
        val actualFtpPort = ftpBind?.localPort ?: portFtp

        _status.value = WifiShareStatus(
            isRunning = true,
            httpUrl = if (httpBind != null) "http://$ip:$actualHttpPort" else "",
            ftpUrl = if (ftpBind != null) "ftp://$ip:$actualFtpPort" else "",
            rootDir = canonicalRoot,
            portHttp = actualHttpPort,
            portFtp = actualFtpPort,
            pinRequired = pinCode,
            errorMessage = null,
        )

        serverJob = scope.launch {
            if (httpBind != null) {
                launch {
                    while (isActive && !httpBind.isClosed) {
                        val client = runCatching { httpBind.accept() }.getOrNull() ?: break
                        launch { handleHttpClient(client, canonicalRoot, pinCode) }
                    }
                }
            }
            if (ftpBind != null) {
                launch {
                    while (isActive && !ftpBind.isClosed) {
                        val client = runCatching { ftpBind.accept() }.getOrNull() ?: break
                        launch { handleFtpClient(client, canonicalRoot, ip, pinCode) }
                    }
                }
            }
        }
    }

    fun stop() {
        runCatching { httpServerSocket?.close() }
        runCatching { ftpServerSocket?.close() }
        httpServerSocket = null
        ftpServerSocket = null
        serverJob?.cancel()
        serverJob = null
        _status.value = _status.value.copy(isRunning = false)
    }

    private fun resolveSafeFile(canonicalRoot: String, relativePath: String): File? {
        val cleanRel = URLDecoder.decode(relativePath, "UTF-8").trimStart('/')
        val candidate = if (cleanRel.isEmpty()) File(canonicalRoot) else File(canonicalRoot, cleanRel)
        val canon = runCatching { candidate.canonicalPath }.getOrNull() ?: return null
        if (canon != canonicalRoot && !canon.startsWith(canonicalRoot + File.separator)) {
            return null
        }
        return File(canon)
    }

    private fun handleHttpClient(socket: Socket, canonicalRoot: String, pinCode: String) {
        socket.use { s ->
            s.soTimeout = 30_000
            val input = BufferedInputStream(s.getInputStream())
            val output = BufferedOutputStream(s.getOutputStream())

            val headerText = readHttpHeader(input)
            if (headerText.isBlank()) return
            val lines = headerText.split("\r\n")
            val requestLine = lines.firstOrNull().orEmpty().split(" ")
            if (requestLine.size < 2) return
            val method = requestLine[0].uppercase(Locale.ROOT)
            val fullTarget = requestLine[1]
            val targetPath = fullTarget.substringBefore('?')
            val queryString = fullTarget.substringAfter('?', "")
            val queryParams = parseQuery(queryString)

            val headers = mutableMapOf<String, String>()
            for (line in lines.drop(1)) {
                val idx = line.indexOf(':')
                if (idx > 0) {
                    headers[line.substring(0, idx).trim().lowercase(Locale.ROOT)] = line.substring(idx + 1).trim()
                }
            }

            if (pinCode.isNotBlank()) {
                val suppliedPin = queryParams["pin"] ?: headers["x-nexo-pin"]
                val cookiePin = headers["cookie"]?.split(';')?.firstNotNullOfOrNull {
                    val kv = it.trim().split('=', limit = 2)
                    if (kv.size == 2 && kv[0] == "nexo_pin") kv[1] else null
                }
                if (suppliedPin != pinCode && cookiePin != pinCode) {
                    sendPinGateHtml(output, wrong = suppliedPin != null)
                    return
                }
            }

            when (method) {
                "GET" -> {
                    val dirParam = queryParams["dir"] ?: targetPath
                    val downloadParam = queryParams["download"]
                    if (downloadParam != null) {
                        val file = resolveSafeFile(canonicalRoot, downloadParam)
                        if (file == null || !file.isFile || !file.canRead()) {
                            sendHttpResponse(output, 404, "text/plain; charset=utf-8", "File not found".toByteArray())
                            return
                        }
                        val header = buildString {
                            append("HTTP/1.1 200 OK\r\n")
                            append("Content-Type: application/octet-stream\r\n")
                            append("Content-Length: ${file.length()}\r\n")
                            append("Content-Disposition: attachment; filename=\"${file.name.replace("\"", "")}\"\r\n")
                            append("Connection: close\r\n\r\n")
                        }
                        output.write(header.toByteArray(Charsets.UTF_8))
                        FileInputStream(file).use { fis -> fis.copyTo(output) }
                        output.flush()
                    } else {
                        val dir = resolveSafeFile(canonicalRoot, dirParam)
                        if (dir == null || !dir.isDirectory) {
                            sendHttpResponse(output, 404, "text/plain; charset=utf-8", "Directory not found".toByteArray())
                            return
                        }
                        val rel = dir.canonicalPath.removePrefix(canonicalRoot).trimStart('/').let {
                            if (it.isEmpty()) "/" else "/$it"
                        }
                        val html = buildDirectoryHtml(dir, rel, pinCode)
                        val extraHeader = if (pinCode.isNotBlank() && queryParams["pin"] == pinCode) {
                            "Set-Cookie: nexo_pin=$pinCode; Path=/; HttpOnly; SameSite=Lax\r\n"
                        } else ""
                        sendHttpResponse(output, 200, "text/html; charset=utf-8", html.toByteArray(Charsets.UTF_8), extraHeader)
                    }
                }
                "POST" -> {
                    if (targetPath == "/upload") {
                        val contentType = headers["content-type"].orEmpty()
                        val contentLength = headers["content-length"]?.toIntOrNull() ?: 0
                        val targetDirRel = queryParams["dir"] ?: "/"
                        val destDir = resolveSafeFile(canonicalRoot, targetDirRel)
                        if (destDir == null || !destDir.isDirectory || contentLength <= 0 || contentLength > 512 * 1024 * 1024) {
                            sendHttpResponse(output, 400, "text/plain; charset=utf-8", "Invalid upload request".toByteArray())
                            return
                        }
                        val boundary = contentType.substringAfter("boundary=", "").trim().trim('"')
                        if (boundary.isEmpty()) {
                            sendHttpResponse(output, 400, "text/plain; charset=utf-8", "Missing multipart boundary".toByteArray())
                            return
                        }
                        val payload = ByteArray(contentLength)
                        var readTotal = 0
                        while (readTotal < contentLength) {
                            val r = input.read(payload, readTotal, contentLength - readTotal)
                            if (r <= 0) break
                            readTotal += r
                        }
                        val saved = saveMultipartFile(payload, readTotal, boundary, destDir)
                        val redirectUrl = "/?dir=${URLEncoder.encode(targetDirRel, "UTF-8")}"
                        val body = if (saved > 0) "Uploaded $saved file(s)" else "No file uploaded"
                        val resp = "HTTP/1.1 303 See Other\r\nLocation: $redirectUrl\r\nContent-Length: ${body.length}\r\nConnection: close\r\n\r\n$body"
                        output.write(resp.toByteArray(Charsets.UTF_8))
                        output.flush()
                    } else {
                        sendHttpResponse(output, 404, "text/plain; charset=utf-8", "Not found".toByteArray())
                    }
                }
                else -> sendHttpResponse(output, 405, "text/plain; charset=utf-8", "Method Not Allowed".toByteArray())
            }
        }
    }

    private fun saveMultipartFile(payload: ByteArray, length: Int, boundary: String, destDir: File): Int {
        val marker = "--$boundary".toByteArray(Charsets.ISO_8859_1)
        var pos = indexOfBytes(payload, marker, 0, length)
        var savedCount = 0
        while (pos >= 0) {
            val headerStart = pos + marker.size
            if (headerStart + 2 <= length && payload[headerStart] == '-'.code.toByte() && payload[headerStart + 1] == '-'.code.toByte()) {
                break
            }
            val sep = "\r\n\r\n".toByteArray(Charsets.ISO_8859_1)
            val headerEnd = indexOfBytes(payload, sep, headerStart, length)
            if (headerEnd < 0) break
            val partHeaders = String(payload, headerStart, headerEnd - headerStart, Charsets.UTF_8)
            val dataStart = headerEnd + sep.size
            val nextBoundary = indexOfBytes(payload, marker, dataStart, length)
            if (nextBoundary < 0) break
            val dataEnd = (nextBoundary - 2).coerceAtLeast(dataStart)

            val rawName = Regex("filename=\"([^\"]+)\"").find(partHeaders)?.groupValues?.getOrNull(1).orEmpty()
            val safeName = File(rawName.replace('\\', '/')).name
            if (safeName.isNotBlank() && safeName != "." && safeName != "..") {
                val outFile = File(destDir, safeName)
                if (outFile.canonicalPath.startsWith(destDir.canonicalPath + File.separator)) {
                    FileOutputStream(outFile).use { fos ->
                        fos.write(payload, dataStart, dataEnd - dataStart)
                    }
                    savedCount++
                }
            }
            pos = nextBoundary
        }
        return savedCount
    }

    private fun indexOfBytes(haystack: ByteArray, needle: ByteArray, start: Int, limit: Int): Int {
        if (needle.isEmpty() || start < 0) return -1
        outer@ for (i in start..(limit - needle.size)) {
            for (j in needle.indices) {
                if (haystack[i + j] != needle[j]) continue@outer
            }
            return i
        }
        return -1
    }

    private fun readHttpHeader(input: BufferedInputStream): String {
        val out = ByteArrayOutputStream()
        var prev1 = 0
        var prev2 = 0
        var prev3 = 0
        while (out.size() < 32 * 1024) {
            val b = input.read()
            if (b == -1) break
            out.write(b)
            if (prev3 == '\r'.code && prev2 == '\n'.code && prev1 == '\r'.code && b == '\n'.code) {
                break
            }
            prev3 = prev2
            prev2 = prev1
            prev1 = b
        }
        return String(out.toByteArray(), Charsets.UTF_8)
    }

    private fun parseQuery(query: String): Map<String, String> {
        if (query.isBlank()) return emptyMap()
        return query.split('&').mapNotNull { part ->
            val idx = part.indexOf('=')
            if (idx <= 0) null else {
                val k = runCatching { URLDecoder.decode(part.substring(0, idx), "UTF-8") }.getOrDefault("")
                val v = runCatching { URLDecoder.decode(part.substring(idx + 1), "UTF-8") }.getOrDefault("")
                k to v
            }
        }.toMap()
    }

    private fun sendPinGateHtml(output: BufferedOutputStream, wrong: Boolean) {
        val msg = if (wrong) "<p style='color:#ff6b6b'>Incorrect PIN</p>" else ""
        val html = """
            <!doctype html><html><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
            <title>Nexo File Wi-Fi Transfer</title>
            <style>body{font-family:sans-serif;background:#0d131a;color:#e6edf3;display:flex;justify-content:center;align-items:center;height:100vh;margin:0}
            .card{background:#161f29;padding:24px;border-radius:14px;border:1px solid #283545;width:300px;text-align:center}
            input{width:100%;padding:10px;border-radius:8px;border:1px solid #334;background:#0d131a;color:#fff;margin:12px 0;box-sizing:border-box}
            button{width:100%;padding:10px;border-radius:8px;border:none;background:#00d2d3;color:#081014;font-weight:700;cursor:pointer}</style>
            </head><body><div class="card"><h2>Nexo File Wi-Fi</h2>$msg
            <form method="GET"><input type="password" name="pin" placeholder="Enter PIN" autofocus>
            <button type="submit">Unlock</button></form></div></body></html>
        """.trimIndent()
        sendHttpResponse(output, 401, "text/html; charset=utf-8", html.toByteArray(Charsets.UTF_8))
    }

    private fun buildDirectoryHtml(dir: File, relPath: String, pinCode: String): String {
        val escapedPath = escapeHtml(relPath)
        val encodedDir = URLEncoder.encode(relPath, "UTF-8")
        val parentRel = relPath.trimEnd('/').substringBeforeLast('/', "").ifEmpty { "/" }
        val entries = dir.listFiles().orEmpty()
            .sortedWith(compareByDescending<File> { it.isDirectory }.thenBy { it.name.lowercase() })

        val rows = buildString {
            if (relPath != "/") {
                append("<tr><td><a href=\"/?dir=${URLEncoder.encode(parentRel, "UTF-8")}\">.. (Parent)</a></td><td>Folder</td><td>-</td></tr>")
            }
            for (f in entries) {
                val childRel = if (relPath == "/") "/${f.name}" else "$relPath/${f.name}"
                val encodedChild = URLEncoder.encode(childRel, "UTF-8")
                val safeName = escapeHtml(f.name)
                if (f.isDirectory) {
                    append("<tr><td><a href=\"/?dir=$encodedChild\">&#128193; $safeName</a></td><td>Folder</td><td>-</td></tr>")
                } else {
                    append("<tr><td><a href=\"/?download=$encodedChild\">&#128196; $safeName</a></td><td>${ByteSizeFormatter.format(f.length())}</td><td><a href=\"/?download=$encodedChild\">Download</a></td></tr>")
                }
            }
        }

        val pinBadge = if (pinCode.isNotBlank()) " · PIN protected" else ""
        return """
            <!doctype html><html><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
            <title>Nexo File Wi-Fi - $escapedPath</title>
            <style>body{font-family:system-ui,sans-serif;background:#0d131a;color:#e6edf3;margin:0;padding:20px}
            .wrap{max-width:860px;margin:0 auto}h2{color:#00d2d3;margin-bottom:4px}
            .bar{background:#161f29;padding:14px;border-radius:12px;border:1px solid #263240;margin:14px 0;display:flex;gap:10px;flex-wrap:wrap;align-items:center}
            table{width:100%;border-collapse:collapse;background:#161f29;border-radius:12px;overflow:hidden}
            th,td{padding:10px 14px;text-align:left;border-bottom:1px solid #222e3b}a{color:#6ce5e8;text-decoration:none}
            button{background:#00d2d3;color:#081014;border:none;padding:8px 14px;border-radius:8px;font-weight:700;cursor:pointer}</style>
            </head><body><div class="wrap">
            <h2>Nexo File Wi-Fi Transfer</h2><div>Path: <code>$escapedPath</code>$pinBadge</div>
            <form class="bar" method="POST" enctype="multipart/form-data" action="/upload?dir=$encodedDir">
              <input type="file" name="file" required>
              <button type="submit">Upload Here</button>
            </form>
            <table><thead><tr><th>Name</th><th>Size</th><th>Action</th></tr></thead><tbody>$rows</tbody></table>
            </div></body></html>
        """.trimIndent()
    }

    private fun sendHttpResponse(
        output: BufferedOutputStream,
        code: Int,
        contentType: String,
        body: ByteArray,
        extraHeaders: String = "",
    ) {
        val statusText = when (code) {
            200 -> "OK"
            401 -> "Unauthorized"
            404 -> "Not Found"
            405 -> "Method Not Allowed"
            else -> "Bad Request"
        }
        val headers = "HTTP/1.1 $code $statusText\r\nContent-Type: $contentType\r\nContent-Length: ${body.size}\r\n${extraHeaders}Connection: close\r\n\r\n"
        output.write(headers.toByteArray(Charsets.UTF_8))
        output.write(body)
        output.flush()
    }

    private fun handleFtpClient(socket: Socket, canonicalRoot: String, localIp: String, pinCode: String) {
        socket.use { s ->
            s.soTimeout = 60_000
            val reader = BufferedReader(InputStreamReader(s.getInputStream()))
            val writer = PrintWriter(OutputStreamWriter(s.getOutputStream()), true)
            writer.print("220 Nexo File FTP Service Ready\r\n"); writer.flush()

            var currentDir = "/"
            var authenticated = pinCode.isBlank()
            var passiveSocket: ServerSocket? = null

            try {
                while (true) {
                    val line = reader.readLine() ?: break
                    val spaceIdx = line.indexOf(' ')
                    val cmd = (if (spaceIdx > 0) line.substring(0, spaceIdx) else line).uppercase(Locale.ROOT)
                    val arg = if (spaceIdx > 0) line.substring(spaceIdx + 1) else ""

                    when (cmd) {
                        "USER" -> {
                            writer.print(if (pinCode.isBlank()) "230 Logged in\r\n" else "331 PIN required as password\r\n")
                        }
                        "PASS" -> {
                            authenticated = pinCode.isBlank() || arg == pinCode
                            writer.print(if (authenticated) "230 Logged in\r\n" else "530 Invalid PIN\r\n")
                        }
                        "SYST" -> writer.print("215 UNIX Type: L8\r\n")
                        "FEAT" -> writer.print("211-Features\r\n UTF8\r\n SIZE\r\n211 End\r\n")
                        "OPTS" -> writer.print("200 OK\r\n")
                        "TYPE" -> writer.print("200 Type set to $arg\r\n")
                        "PWD", "XPWD" -> writer.print("257 \"$currentDir\" is current directory\r\n")
                        "CWD" -> {
                            if (!authenticated) {
                                writer.print("530 Not logged in\r\n")
                            } else {
                                val nextRel = resolveRelativePath(currentDir, arg)
                                val resolved = resolveSafeFile(canonicalRoot, nextRel)
                                if (resolved != null && resolved.isDirectory) {
                                    currentDir = resolved.canonicalPath.removePrefix(canonicalRoot).ifEmpty { "/" }.let {
                                        if (it.startsWith("/")) it else "/$it"
                                    }
                                    writer.print("250 Directory changed to $currentDir\r\n")
                                } else {
                                    writer.print("550 Directory not found\r\n")
                                }
                            }
                        }
                        "CDUP" -> {
                            currentDir = currentDir.trimEnd('/').substringBeforeLast('/', "").ifEmpty { "/" }
                            writer.print("250 OK\r\n")
                        }
                        "PASV" -> {
                            runCatching { passiveSocket?.close() }
                            val ps = ServerSocket(0)
                            passiveSocket = ps
                            val p = ps.localPort
                            val parts = localIp.split('.')
                            if (parts.size == 4) {
                                writer.print("227 Entering Passive Mode (${parts[0]},${parts[1]},${parts[2]},${parts[3]},${p / 256},${p % 256})\r\n")
                            } else {
                                writer.print("227 Entering Passive Mode (127,0,0,1,${p / 256},${p % 256})\r\n")
                            }
                        }
                        "LIST", "NLST" -> {
                            if (!authenticated) {
                                writer.print("530 Not logged in\r\n")
                            } else {
                                val targetDir = resolveSafeFile(canonicalRoot, currentDir)
                                val ps = passiveSocket
                                if (targetDir == null || !targetDir.isDirectory || ps == null) {
                                    writer.print("425 Can't open data connection\r\n")
                                } else {
                                    writer.print("150 Opening ASCII mode data connection\r\n"); writer.flush()
                                    ps.accept().use { dataSock ->
                                        PrintWriter(OutputStreamWriter(dataSock.getOutputStream()), true).use { dw ->
                                            targetDir.listFiles().orEmpty().forEach { f ->
                                                if (cmd == "NLST") {
                                                    dw.print("${f.name}\r\n")
                                                } else {
                                                    val perm = if (f.isDirectory) "drwxr-xr-x" else "-rw-r--r--"
                                                    dw.print("$perm 1 owner group ${f.length()} Jan 01 00:00 ${f.name}\r\n")
                                                }
                                            }
                                            dw.flush()
                                        }
                                    }
                                    writer.print("226 Transfer complete\r\n")
                                }
                            }
                        }
                        "RETR" -> {
                            if (!authenticated) {
                                writer.print("530 Not logged in\r\n")
                            } else {
                                val target = resolveSafeFile(canonicalRoot, resolveRelativePath(currentDir, arg))
                                val ps = passiveSocket
                                if (target == null || !target.isFile || ps == null) {
                                    writer.print("550 File unavailable\r\n")
                                } else {
                                    writer.print("150 Opening binary data connection\r\n"); writer.flush()
                                    ps.accept().use { dataSock ->
                                        FileInputStream(target).use { fis -> fis.copyTo(dataSock.getOutputStream()) }
                                    }
                                    writer.print("226 Transfer complete\r\n")
                                }
                            }
                        }
                        "STOR" -> {
                            if (!authenticated) {
                                writer.print("530 Not logged in\r\n")
                            } else {
                                val target = resolveSafeFile(canonicalRoot, resolveRelativePath(currentDir, arg))
                                val ps = passiveSocket
                                if (target == null || ps == null) {
                                    writer.print("550 Invalid target path\r\n")
                                } else {
                                    writer.print("150 Opening binary data connection\r\n"); writer.flush()
                                    ps.accept().use { dataSock ->
                                        FileOutputStream(target).use { fos -> dataSock.getInputStream().copyTo(fos) }
                                    }
                                    writer.print("226 Transfer complete\r\n")
                                }
                            }
                        }
                        "MKD" -> {
                            val target = resolveSafeFile(canonicalRoot, resolveRelativePath(currentDir, arg))
                            if (authenticated && target != null && target.mkdirs()) {
                                writer.print("257 Created\r\n")
                            } else writer.print("550 Failed\r\n")
                        }
                        "DELE", "RMD" -> {
                            val target = resolveSafeFile(canonicalRoot, resolveRelativePath(currentDir, arg))
                            if (authenticated && target != null && target.delete()) {
                                writer.print("250 Deleted\r\n")
                            } else writer.print("550 Failed\r\n")
                        }
                        "QUIT" -> {
                            writer.print("221 Goodbye\r\n"); writer.flush()
                            break
                        }
                        else -> writer.print("502 Command not implemented\r\n")
                    }
                    writer.flush()
                }
            } finally {
                runCatching { passiveSocket?.close() }
            }
        }
    }

    private fun resolveRelativePath(currentDir: String, arg: String): String {
        if (arg.startsWith("/")) return arg
        val base = currentDir.trimEnd('/')
        return if (base.isEmpty()) "/$arg" else "$base/$arg"
    }

    private fun escapeHtml(text: String): String {
        return text
            .replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;")
            .replace("'", "&#39;")
    }

    private fun resolveLocalWifiIpv4(): String? {
        return runCatching {
            NetworkInterface.getNetworkInterfaces().toList()
                .filter { !it.isLoopback && it.isUp }
                .flatMap { it.inetAddresses.toList() }
                .firstOrNull { addr -> addr is Inet4Address && !addr.isLoopbackAddress }
                ?.hostAddress
        }.getOrNull()
    }
}
