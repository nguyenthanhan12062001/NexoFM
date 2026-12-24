package com.nexo.filemanager.fileaccess

import com.nexo.filemanager.core.webserver.WebAuthCredentialCodec
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.net.Inet4Address
import java.net.InetAddress
import java.net.NetworkInterface
import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import java.text.SimpleDateFormat
import java.util.Base64
import java.util.Date
import java.util.Locale
import java.util.TimeZone

internal data class ParsedHttpRequest(
    val method: String,
    val rawTarget: String,
    val headers: Map<String, String>,
    val body: ByteArray,
)

internal sealed interface ReadRequestResult {
    data class Ok(val request: ParsedHttpRequest) : ReadRequestResult
    data object TooLarge : ReadRequestResult
    data object BadRequest : ReadRequestResult
}

internal object WebServerHttpParser {

    fun safeDecodePath(rawPath: String): String? {
        if (rawPath.contains('\u0000') || rawPath.contains('\\')) return null
        val decoded = runCatching {
            URLDecoder.decode(rawPath.replace("+", "%2B"), StandardCharsets.UTF_8.name())
        }.getOrNull() ?: return null
        if (decoded.contains('\u0000') || decoded.contains('\\')) return null
        val segments = decoded.split('/')
        if (segments.any { it == ".." }) return null
        return decoded
    }

    fun verifyBasicAuth(
        authHeader: String?,
        expectedUser: String,
        storedHash: String,
    ): Boolean {
        if (storedHash.isBlank()) return true
        val raw = authHeader?.trim().orEmpty()
        if (!raw.startsWith("Basic ", ignoreCase = true)) return false
        val encoded = raw.substring(6).trim()
        val decoded = runCatching {
            String(Base64.getDecoder().decode(encoded), Charsets.UTF_8)
        }.getOrNull() ?: return false
        val sep = decoded.indexOf(':')
        if (sep < 0) return false
        val user = decoded.substring(0, sep)
        val pass = decoded.substring(sep + 1)
        if (user != expectedUser) return false
        return WebAuthCredentialCodec.verifyPassword(pass, storedHash)
    }

    fun readHttpRequest(input: BufferedInputStream, maxBodyBytes: Long): ReadRequestResult {
        val headerBuf = ByteArrayOutputStream()
        var matched = 0
        while (headerBuf.size() < 64 * 1024) {
            val b = input.read()
            if (b == -1) return ReadRequestResult.BadRequest
            headerBuf.write(b)
            matched = when {
                (matched == 0 || matched == 2) && b == '\r'.code -> matched + 1
                (matched == 1 || matched == 3) && b == '\n'.code -> matched + 1
                b == '\n'.code && matched == 1 -> 4 // LF-LF tolerant
                else -> 0
            }
            if (matched == 4) break
        }
        if (matched != 4) return ReadRequestResult.BadRequest

        val headerText = headerBuf.toString(Charsets.ISO_8859_1.name())
        val lines = headerText.split("\r\n", "\n").filter { it.isNotEmpty() }
        if (lines.isEmpty()) return ReadRequestResult.BadRequest

        val requestLineParts = lines.first().split(' ')
        if (requestLineParts.size < 2) return ReadRequestResult.BadRequest
        val method = requestLineParts[0].uppercase(Locale.ROOT)
        val target = requestLineParts[1]

        val headers = linkedMapOf<String, String>()
        for (i in 1 until lines.size) {
            val line = lines[i]
            val idx = line.indexOf(':')
            if (idx > 0) {
                val key = line.substring(0, idx).trim().lowercase(Locale.ROOT)
                val value = line.substring(idx + 1).trim()
                headers[key] = value
            }
        }

        val rawLenHeader = headers["content-length"]
        val contentLength = if (rawLenHeader == null) {
            0L
        } else {
            val parsedLen = rawLenHeader.toLongOrNull() ?: return ReadRequestResult.BadRequest
            if (parsedLen < 0L) return ReadRequestResult.BadRequest
            parsedLen
        }
        if (contentLength > maxBodyBytes) {
            return ReadRequestResult.TooLarge
        }

        val body = if (contentLength > 0L) {
            val bodyOut = ByteArrayOutputStream(minOf(contentLength, 64 * 1024L).toInt())
            val chunk = ByteArray(16 * 1024)
            var remaining = contentLength
            while (remaining > 0L) {
                val toRead = minOf(chunk.size.toLong(), remaining).toInt()
                val read = input.read(chunk, 0, toRead)
                if (read <= 0) break
                bodyOut.write(chunk, 0, read)
                remaining -= read.toLong()
            }
            bodyOut.toByteArray()
        } else {
            ByteArray(0)
        }

        return ReadRequestResult.Ok(ParsedHttpRequest(method, target, headers, body))
    }

    fun writeSimpleResponse(
        output: BufferedOutputStream,
        statusCode: Int,
        reason: String,
        bodyText: String,
        extraHeaders: List<Pair<String, String>> = emptyList(),
    ) {
        val bytes = bodyText.toByteArray(Charsets.UTF_8)
        val headers = listOf("Content-Type" to "text/plain; charset=utf-8") + extraHeaders
        writeBytesResponse(output, statusCode, reason, headers, bytes, headOnly = false)
    }

    fun writeBytesResponse(
        output: BufferedOutputStream,
        statusCode: Int,
        reason: String,
        headers: List<Pair<String, String>>,
        body: ByteArray,
        headOnly: Boolean,
    ) {
        val hasLength = headers.any { it.first.equals("Content-Length", ignoreCase = true) }
        val hasConnection = headers.any { it.first.equals("Connection", ignoreCase = true) }
        val headerStr = buildString {
            append("HTTP/1.1 $statusCode $reason\r\n")
            for ((k, v) in headers) {
                append("$k: $v\r\n")
            }
            if (!hasLength) {
                append("Content-Length: ${body.size}\r\n")
            }
            if (!hasConnection) {
                append("Connection: close\r\n")
            }
            append("\r\n")
        }
        output.write(headerStr.toByteArray(Charsets.ISO_8859_1))
        if (!headOnly && body.isNotEmpty()) {
            output.write(body)
        }
        output.flush()
    }

    fun formatHttpDate(millis: Long): String {
        val fmt = SimpleDateFormat("EEE, dd MMM yyyy HH:mm:ss 'GMT'", Locale.US)
        fmt.timeZone = TimeZone.getTimeZone("GMT")
        return fmt.format(Date(millis))
    }

    fun isAllowedLanOrLoopback(addr: InetAddress?): Boolean {
        if (addr == null) return false
        if (addr.isLoopbackAddress || addr.isSiteLocalAddress || addr.isLinkLocalAddress) return true
        val bytes = addr.address
        if (bytes.size == 4) {
            val b0 = bytes[0].toInt() and 0xFF
            val b1 = bytes[1].toInt() and 0xFF
            // 10.0.0.0/8, 172.16.0.0/12, 192.168.0.0/16, 127.0.0.0/8, 169.254.0.0/16
            return b0 == 10 || b0 == 127 ||
                (b0 == 172 && b1 in 16..31) ||
                (b0 == 192 && b1 == 168) ||
                (b0 == 169 && b1 == 254)
        }
        return false
    }

    fun resolveLanIpv4(): String? {
        return runCatching {
            val interfaces = NetworkInterface.getNetworkInterfaces() ?: return null
            for (iface in interfaces) {
                if (!iface.isUp || iface.isLoopback) continue
                val addrs = iface.inetAddresses
                while (addrs.hasMoreElements()) {
                    val addr = addrs.nextElement()
                    if (addr is Inet4Address && !addr.isLoopbackAddress && addr.isSiteLocalAddress) {
                        return addr.hostAddress
                    }
                }
            }
            null
        }.getOrNull()
    }

    fun resolveMimeType(fileName: String): String {
        val ext = fileName.substringAfterLast('.', "").lowercase(Locale.ROOT)
        return when (ext) {
            "html", "htm" -> "text/html; charset=utf-8"
            "css" -> "text/css; charset=utf-8"
            "js", "mjs" -> "application/javascript; charset=utf-8"
            "json" -> "application/json; charset=utf-8"
            "svg" -> "image/svg+xml"
            "png" -> "image/png"
            "jpg", "jpeg" -> "image/jpeg"
            "gif" -> "image/gif"
            "webp" -> "image/webp"
            "ico" -> "image/x-icon"
            "woff" -> "font/woff"
            "woff2" -> "font/woff2"
            "ttf" -> "font/ttf"
            "otf" -> "font/otf"
            "pdf" -> "application/pdf"
            "txt", "log" -> "text/plain; charset=utf-8"
            "md", "markdown" -> "text/markdown; charset=utf-8"
            "xml" -> "application/xml; charset=utf-8"
            "wasm" -> "application/wasm"
            "csv" -> "text/csv; charset=utf-8"
            "mp4" -> "video/mp4"
            "webm" -> "video/webm"
            "mp3" -> "audio/mpeg"
            "ogg" -> "audio/ogg"
            "wav" -> "audio/wav"
            "zip" -> "application/zip"
            else -> "application/octet-stream"
        }
    }
}
