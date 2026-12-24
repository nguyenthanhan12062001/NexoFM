package com.nexo.filemanager.fileaccess

import com.nexo.filemanager.core.format.ByteSizeFormatter
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.net.Socket
import java.net.URLDecoder
import java.net.URLEncoder
import java.util.Locale

internal object WifiHttpHandler {
    private const val MULTIPART_BUFFER_BYTES = 64 * 1024
    private const val MAX_UPLOAD_BYTES = 2L * 1024L * 1024L * 1024L

    fun handleClient(
        server: WifiTransferServer,
        socket: Socket,
        canonicalRoot: String,
        pinCode: String,
    ) {
        socket.use { s ->
            s.soTimeout = 30_000
            val clientIp = s.inetAddress?.hostAddress ?: "unknown"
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
            val decodedTargetPath = decodeUriPathComponent(targetPath)
            val queryString = fullTarget.substringAfter('?', "")
            val queryParams = parseQuery(queryString)

            val headers = mutableMapOf<String, String>()
            for (line in lines.drop(1)) {
                val idx = line.indexOf(':')
                if (idx > 0) {
                    headers[line.substring(0, idx).trim().lowercase(Locale.ROOT)] = line.substring(idx + 1).trim()
                }
            }

            if (method == "POST" && decodedTargetPath == "/unlock") {
                handleHttpUnlockPost(server, clientIp, headers, input, output, pinCode)
                return
            }

            if (pinCode.isNotBlank()) {
                val headerPin = headers["x-nexo-pin"]
                val cookiePin = headers["cookie"]?.split(';')?.firstNotNullOfOrNull {
                    val kv = it.trim().split('=', limit = 2)
                    if (kv.size == 2 && kv[0] == "nexo_pin") kv[1] else null
                }
                val headerValid = headerPin != null && server.constantTimeEquals(headerPin, pinCode)
                val cookieValid = cookiePin != null && server.constantTimeEquals(cookiePin, pinCode)
                if (!headerValid && !cookieValid) {
                    if (server.isIpLocked(clientIp)) {
                        sendRateLimitedResponse(output)
                        return
                    }
                    val wrongSupplied = headerPin != null || cookiePin != null
                    if (wrongSupplied && server.recordAuthFailure(clientIp)) {
                        sendRateLimitedResponse(output)
                        return
                    }
                    sendPinGateHtml(output, wrong = wrongSupplied)
                    return
                }
                server.clearAuthFailures(clientIp)
            }

            when (method) {
                "GET" -> {
                    val dirParam = queryParams["dir"] ?: decodedTargetPath
                    val downloadParam = queryParams["download"]
                    if (downloadParam != null) {
                        val file = server.resolveSafeFile(canonicalRoot, downloadParam)
                        if (file == null || !file.isFile || !file.canRead()) {
                            sendHttpResponse(output, 404, "text/plain; charset=utf-8", "File not found".toByteArray())
                            return
                        }
                        val safeHeaderName = file.name.replace("\"", "").replace("\r", "").replace("\n", "")
                        val header = buildString {
                            append("HTTP/1.1 200 OK\r\n")
                            append("Content-Type: application/octet-stream\r\n")
                            append("Content-Length: ${file.length()}\r\n")
                            append("Content-Disposition: attachment; filename=\"$safeHeaderName\"\r\n")
                            append("Connection: close\r\n\r\n")
                        }
                        output.write(header.toByteArray(Charsets.UTF_8))
                        FileInputStream(file).use { fis -> fis.copyTo(output) }
                        output.flush()
                    } else {
                        val dir = server.resolveSafeFile(canonicalRoot, dirParam)
                        if (dir == null || !dir.isDirectory) {
                            sendHttpResponse(output, 404, "text/plain; charset=utf-8", "Directory not found".toByteArray())
                            return
                        }
                        val rel = dir.canonicalPath.removePrefix(canonicalRoot).trimStart('/').let {
                            if (it.isEmpty()) "/" else "/$it"
                        }
                        val html = buildDirectoryHtml(dir, rel, pinCode)
                        sendHttpResponse(output, 200, "text/html; charset=utf-8", html.toByteArray(Charsets.UTF_8))
                    }
                }
                "POST" -> {
                    if (decodedTargetPath == "/upload") {
                        val contentType = headers["content-type"].orEmpty()
                        val contentLength = headers["content-length"]?.toLongOrNull() ?: -1L
                        val targetDirRel = queryParams["dir"] ?: "/"
                        val destDir = server.resolveSafeFile(canonicalRoot, targetDirRel)
                        if (destDir == null || !destDir.isDirectory || contentLength <= 0L || contentLength > MAX_UPLOAD_BYTES) {
                            sendHttpResponse(output, 400, "text/plain; charset=utf-8", "Invalid upload request".toByteArray())
                            return
                        }
                        val boundary = contentType.substringAfter("boundary=", "").trim().trim('"')
                        if (boundary.isEmpty() || boundary.length > 200) {
                            sendHttpResponse(output, 400, "text/plain; charset=utf-8", "Missing multipart boundary".toByteArray())
                            return
                        }
                        val saved = streamMultipartUploadToDisk(server, input, contentLength, boundary, destDir)
                        val redirectUrl = "/?dir=${URLEncoder.encode(targetDirRel, "UTF-8")}"
                        val body = if (saved > 0) "Uploaded $saved file(s)" else "No file uploaded"
                        val resp = "HTTP/1.1 303 See Other\r\nLocation: $redirectUrl\r\nContent-Length: ${body.toByteArray(Charsets.UTF_8).size}\r\nConnection: close\r\n\r\n$body"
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

    private fun handleHttpUnlockPost(
        server: WifiTransferServer,
        clientIp: String,
        headers: Map<String, String>,
        input: BufferedInputStream,
        output: BufferedOutputStream,
        pinCode: String,
    ) {
        if (server.isIpLocked(clientIp)) {
            sendRateLimitedResponse(output)
            return
        }
        val contentLength = (headers["content-length"]?.toIntOrNull() ?: 0).coerceIn(0, 4096)
        val bodyBytes = ByteArray(contentLength)
        var readTotal = 0
        while (readTotal < contentLength) {
            val r = input.read(bodyBytes, readTotal, contentLength - readTotal)
            if (r <= 0) break
            readTotal += r
        }
        val formBody = String(bodyBytes, 0, readTotal, Charsets.UTF_8)
        val params = parseQuery(formBody)
        val submittedPin = params["pin"].orEmpty()

        if (pinCode.isBlank() || server.constantTimeEquals(submittedPin, pinCode)) {
            server.clearAuthFailures(clientIp)
            val cookieHeader = if (pinCode.isNotBlank()) {
                "Set-Cookie: nexo_pin=$pinCode; Path=/; HttpOnly; SameSite=Lax\r\n"
            } else {
                ""
            }
            val resp = "HTTP/1.1 303 See Other\r\nLocation: /\r\n${cookieHeader}Content-Length: 0\r\nConnection: close\r\n\r\n"
            output.write(resp.toByteArray(Charsets.UTF_8))
            output.flush()
        } else {
            if (server.recordAuthFailure(clientIp)) {
                sendRateLimitedResponse(output)
            } else {
                sendPinGateHtml(output, wrong = true)
            }
        }
    }

    private fun decodeUriPathComponent(rawPath: String): String {
        return runCatching {
            URLDecoder.decode(rawPath.replace("+", "%2B"), "UTF-8")
        }.getOrDefault(rawPath)
    }

    private fun sendRateLimitedResponse(output: BufferedOutputStream) {
        val body = "Too many failed PIN attempts. Try again later.".toByteArray(Charsets.UTF_8)
        sendHttpResponse(output, 429, "text/plain; charset=utf-8", body)
    }

    private fun streamMultipartUploadToDisk(
        server: WifiTransferServer,
        input: InputStream,
        contentLength: Long,
        boundary: String,
        destDir: File,
    ): Int {
        val destCanon = destDir.canonicalFile
        val destPrefix = destCanon.path + File.separator
        val firstMarker = "--$boundary".toByteArray(Charsets.ISO_8859_1)
        val partMarker = "\r\n--$boundary".toByteArray(Charsets.ISO_8859_1)
        val scanner = BoundedMultipartScanner(input, contentLength)
        var savedCount = 0

        if (!scanner.streamUntilDelimiter(firstMarker, null)) {
            return 0
        }

        while (true) {
            val nextTwo = scanner.peekTwoBytes() ?: break
            if (nextTwo.first == '-'.code && nextTwo.second == '-'.code) {
                break
            }
            scanner.consumeCrlfIfPresent()
            val partHeaders = scanner.readHeadersBlock(maxBytes = 16 * 1024) ?: break
            val safeName = extractUploadFilename(partHeaders)

            if (safeName != null) {
                val tempPartFile = File(destCanon, ".nexo_upload_${System.nanoTime()}.part")
                val tempCanon = runCatching { tempPartFile.canonicalFile }.getOrNull()
                if (tempCanon == null || !tempCanon.path.startsWith(destPrefix)) {
                    scanner.streamUntilDelimiter(partMarker, null)
                    continue
                }

                var boundaryMatched = false
                try {
                    BufferedOutputStream(FileOutputStream(tempPartFile), MULTIPART_BUFFER_BYTES).use { fos ->
                        boundaryMatched = scanner.streamUntilDelimiter(partMarker, fos)
                        fos.flush()
                    }
                    if (boundaryMatched && tempPartFile.exists()) {
                        val committed = synchronized(server.uploadWriteLock) {
                            val candidate = File(destCanon, safeName)
                            val targetFile = if (candidate.exists()) server.uniqueTargetFile(destCanon, safeName) else candidate
                            val targetCanon = runCatching { targetFile.canonicalFile }.getOrNull()
                            if (targetCanon != null && targetCanon.path.startsWith(destPrefix)) {
                                tempPartFile.renameTo(targetFile) || runCatching {
                                    tempPartFile.copyTo(targetFile, overwrite = false)
                                    tempPartFile.delete()
                                    true
                                }.getOrDefault(false)
                            } else {
                                false
                            }
                        }
                        if (committed) savedCount++
                    }
                } finally {
                    if (tempPartFile.exists()) {
                        runCatching { tempPartFile.delete() }
                    }
                }
                if (!boundaryMatched) break
            } else {
                if (!scanner.streamUntilDelimiter(partMarker, null)) break
            }
        }
        return savedCount
    }

    private fun extractUploadFilename(partHeaders: String): String? {
        val rawName = Regex("""filename="([^"]*)"""")
            .find(partHeaders)
            ?.groupValues
            ?.getOrNull(1)
            .orEmpty()
        if (rawName.isBlank()) return null
        val cleaned = rawName
            .replace('\\', '/')
            .substringAfterLast('/')
            .replace("\u0000", "")
            .trim()
            .filterNot { it.isISOControl() }
            .take(240)
            .trim()
        if (cleaned.isEmpty() || cleaned == "." || cleaned == "..") return null
        return cleaned
    }

    private class BoundedMultipartScanner(
        private val input: InputStream,
        private var remaining: Long,
    ) {
        private val buf = ByteArray(MULTIPART_BUFFER_BYTES + 256)
        private var pos = 0
        private var len = 0
        private var eof = false

        private fun compactAndFill(): Int {
            if (pos > 0) {
                val avail = len - pos
                if (avail > 0) {
                    System.arraycopy(buf, pos, buf, 0, avail)
                }
                len = avail
                pos = 0
            }
            if (eof || remaining <= 0L) {
                eof = true
                return 0
            }
            val space = buf.size - len
            if (space <= 0) return 0
            val toRead = minOf(space.toLong(), remaining).toInt()
            val n = input.read(buf, len, toRead)
            if (n <= 0) {
                eof = true
                return 0
            }
            len += n
            remaining -= n.toLong()
            return n
        }

        fun peekTwoBytes(): Pair<Int, Int>? {
            while (len - pos < 2) {
                if (compactAndFill() == 0) return null
            }
            return (buf[pos].toInt() and 0xFF) to (buf[pos + 1].toInt() and 0xFF)
        }

        fun consumeCrlfIfPresent() {
            if (len - pos < 2) compactAndFill()
            if (pos < len && buf[pos] == '\r'.code.toByte()) {
                pos++
                if (pos < len && buf[pos] == '\n'.code.toByte()) {
                    pos++
                } else if (len - pos < 1 && compactAndFill() > 0 && buf[pos] == '\n'.code.toByte()) {
                    pos++
                }
            } else if (pos < len && buf[pos] == '\n'.code.toByte()) {
                pos++
            }
        }

        fun readHeadersBlock(maxBytes: Int): String? {
            val headerOut = ByteArrayOutputStream()
            var p3 = 0
            var p2 = 0
            var p1 = 0
            while (headerOut.size() < maxBytes) {
                if (pos >= len && compactAndFill() == 0) return null
                val b = buf[pos++].toInt() and 0xFF
                headerOut.write(b)
                if (p3 == '\r'.code && p2 == '\n'.code && p1 == '\r'.code && b == '\n'.code) {
                    val arr = headerOut.toByteArray()
                    return String(arr, 0, (arr.size - 4).coerceAtLeast(0), Charsets.UTF_8)
                }
                p3 = p2
                p2 = p1
                p1 = b
            }
            return null
        }

        fun streamUntilDelimiter(delimiter: ByteArray, out: OutputStream?): Boolean {
            while (true) {
                while (len - pos < delimiter.size && !eof) {
                    if (compactAndFill() == 0) break
                }
                val matchAt = indexOfBytes(buf, delimiter, pos, len)
                if (matchAt >= 0) {
                    val dataLen = matchAt - pos
                    if (dataLen > 0) {
                        out?.write(buf, pos, dataLen)
                    }
                    pos = matchAt + delimiter.size
                    return true
                }
                val safeCount = (len - pos) - (delimiter.size - 1)
                if (safeCount > 0) {
                    out?.write(buf, pos, safeCount)
                    pos += safeCount
                }
                if (eof) return false
                if (compactAndFill() == 0 && eof) return false
            }
        }

        private fun indexOfBytes(haystack: ByteArray, needle: ByteArray, start: Int, limit: Int): Int {
            if (needle.isEmpty() || start < 0 || limit - start < needle.size) return -1
            outer@ for (i in start..(limit - needle.size)) {
                for (j in needle.indices) {
                    if (haystack[i + j] != needle[j]) continue@outer
                }
                return i
            }
            return -1
        }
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
            <form method="POST" action="/unlock"><input type="password" name="pin" placeholder="Enter PIN" autofocus>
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
            429 -> "Too Many Requests"
            else -> "Bad Request"
        }
        val headers = "HTTP/1.1 $code $statusText\r\nContent-Type: $contentType\r\nContent-Length: ${body.size}\r\n${extraHeaders}Connection: close\r\n\r\n"
        output.write(headers.toByteArray(Charsets.UTF_8))
        output.write(body)
        output.flush()
    }

    private fun escapeHtml(text: String): String {
        return text
            .replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;")
            .replace("'", "&#39;")
    }
}
