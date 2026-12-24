package com.nexo.filemanager.fileaccess

import com.nexo.filemanager.core.model.WifiShareStatus
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/**
 * Local Wi-Fi File Transfer Server (HTTP browser portal + FTP service)
 * with canonical-path confinement, default auto-generated PIN, per-IP brute-force
 * rate limiting, streaming multipart uploads, non-overwriting target naming, and
 * supervised client coroutine isolation.
 */
class WifiTransferServer(
    private val authLockoutMs: Long = DEFAULT_AUTH_LOCKOUT_MS,
    private val maxAuthFailures: Int = DEFAULT_MAX_AUTH_FAILURES,
    private val nowProvider: () -> Long = { System.currentTimeMillis() },
) {

    private val exceptionHandler = CoroutineExceptionHandler { _, _ -> }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO + exceptionHandler)
    private var httpServerSocket: ServerSocket? = null
    private var ftpServerSocket: ServerSocket? = null
    private var serverJob: Job? = null

    private val secureRandom = SecureRandom()
    internal val uploadWriteLock = Any()
    private val authAttempts = ConcurrentHashMap<String, AuthAttemptState>()

    private val _status = MutableStateFlow(WifiShareStatus())
    val status: StateFlow<WifiShareStatus> = _status.asStateFlow()

    private data class AuthAttemptState(
        val failures: Int,
        val lockedUntilMs: Long,
    )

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
        val effectivePin = pinCode.trim().ifBlank { generateRandomPin() }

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
            pinRequired = effectivePin,
            errorMessage = null,
        )

        serverJob = scope.launch {
            if (httpBind != null) {
                launch {
                    while (isActive && !httpBind.isClosed) {
                        val client = runCatching { httpBind.accept() }.getOrNull() ?: break
                        launch {
                            try {
                                WifiHttpHandler.handleClient(this@WifiTransferServer, client, canonicalRoot, effectivePin)
                            } catch (ce: CancellationException) {
                                throw ce
                            } catch (_: Throwable) {
                                // Isolate client socket / stream errors
                            }
                        }
                    }
                }
            }
            if (ftpBind != null) {
                launch {
                    while (isActive && !ftpBind.isClosed) {
                        val client = runCatching { ftpBind.accept() }.getOrNull() ?: break
                        launch {
                            try {
                                WifiFtpHandler.handleClient(this@WifiTransferServer, client, canonicalRoot, ip, effectivePin)
                            } catch (ce: CancellationException) {
                                throw ce
                            } catch (_: Throwable) {
                                // Isolate FTP client socket / stream errors
                            }
                        }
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
        authAttempts.clear()
        _status.value = _status.value.copy(isRunning = false)
    }

    private fun generateRandomPin(): String =
        String.format(Locale.ROOT, "%06d", secureRandom.nextInt(1_000_000))

    internal fun isIpLocked(clientIp: String): Boolean {
        val state = authAttempts[clientIp] ?: return false
        val now = nowProvider()
        if (state.lockedUntilMs > now) return true
        if (state.lockedUntilMs > 0L) {
            authAttempts.remove(clientIp, state)
        }
        return false
    }

    internal fun recordAuthFailure(clientIp: String): Boolean {
        val now = nowProvider()
        val updated = authAttempts.compute(clientIp) { _, prev ->
            val activeFailures = if (prev != null && (prev.lockedUntilMs == 0L || prev.lockedUntilMs > now)) {
                prev.failures
            } else {
                0
            }
            val nextFailures = activeFailures + 1
            val lockUntil = if (nextFailures >= maxAuthFailures) now + authLockoutMs else 0L
            AuthAttemptState(failures = nextFailures, lockedUntilMs = lockUntil)
        }
        return (updated?.lockedUntilMs ?: 0L) > now
    }

    internal fun clearAuthFailures(clientIp: String) {
        authAttempts.remove(clientIp)
    }

    internal fun constantTimeEquals(a: String, b: String): Boolean {
        return MessageDigest.isEqual(a.toByteArray(Charsets.UTF_8), b.toByteArray(Charsets.UTF_8))
    }

    internal fun resolveSafeFile(canonicalRoot: String, relativePath: String): File? {
        val cleanRel = relativePath.trimStart('/')
        val candidate = if (cleanRel.isEmpty()) File(canonicalRoot) else File(canonicalRoot, cleanRel)
        val canon = runCatching { candidate.canonicalPath }.getOrNull() ?: return null
        if (canon != canonicalRoot && !canon.startsWith(canonicalRoot + File.separator)) {
            return null
        }
        return File(canon)
    }

    internal fun uniqueTargetFile(parent: File, originalName: String): File {
        val dot = originalName.lastIndexOf('.')
        val base = if (dot > 0) originalName.substring(0, dot) else originalName
        val ext = if (dot > 0) originalName.substring(dot) else ""
        var counter = 1
        while (true) {
            val candidate = File(parent, "$base ($counter)$ext")
            if (!candidate.exists()) return candidate
            counter++
        }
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

    private companion object {
        const val DEFAULT_MAX_AUTH_FAILURES = 5
        const val DEFAULT_AUTH_LOCKOUT_MS = 60_000L
    }
}
