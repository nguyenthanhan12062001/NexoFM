package com.nexo.filemanager.fileaccess

import java.io.BufferedReader
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.io.PrintWriter
import java.net.ServerSocket
import java.net.Socket
import java.util.Locale

internal object WifiFtpHandler {

    fun handleClient(
        server: WifiTransferServer,
        socket: Socket,
        canonicalRoot: String,
        localIp: String,
        pinCode: String,
    ) {
        socket.use { s ->
            s.soTimeout = 60_000
            val clientIp = s.inetAddress?.hostAddress ?: "unknown"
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
                            if (pinCode.isBlank()) {
                                authenticated = true
                                writer.print("230 Logged in\r\n")
                            } else if (server.isIpLocked(clientIp)) {
                                authenticated = false
                                writer.print("530 Too many failed attempts. Locked temporarily.\r\n")
                            } else if (server.constantTimeEquals(arg, pinCode)) {
                                server.clearAuthFailures(clientIp)
                                authenticated = true
                                writer.print("230 Logged in\r\n")
                            } else {
                                authenticated = false
                                val nowLocked = server.recordAuthFailure(clientIp)
                                writer.print(
                                    if (nowLocked) {
                                        "530 Too many failed attempts. Locked temporarily.\r\n"
                                    } else {
                                        "530 Invalid PIN\r\n"
                                    }
                                )
                            }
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
                                val resolved = server.resolveSafeFile(canonicalRoot, nextRel)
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
                            if (!authenticated) {
                                writer.print("530 Not logged in\r\n")
                            } else {
                                currentDir = currentDir.trimEnd('/').substringBeforeLast('/', "").ifEmpty { "/" }
                                writer.print("250 OK\r\n")
                            }
                        }
                        "PASV" -> {
                            if (!authenticated) {
                                writer.print("530 Not logged in\r\n")
                            } else {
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
                        }
                        "LIST", "NLST" -> {
                            if (!authenticated) {
                                writer.print("530 Not logged in\r\n")
                            } else {
                                val targetDir = server.resolveSafeFile(canonicalRoot, currentDir)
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
                                val target = server.resolveSafeFile(canonicalRoot, resolveRelativePath(currentDir, arg))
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
                                val resolved = server.resolveSafeFile(canonicalRoot, resolveRelativePath(currentDir, arg))
                                val ps = passiveSocket
                                val parentDir = resolved?.parentFile
                                if (resolved == null || parentDir == null || ps == null) {
                                    writer.print("550 Invalid target path\r\n")
                                } else {
                                    parentDir.mkdirs()
                                    val tempFile = File(parentDir, ".nexo_ftp_${System.nanoTime()}.part")
                                    writer.print("150 Opening binary data connection\r\n"); writer.flush()
                                    val ok = runCatching {
                                        ps.accept().use { dataSock ->
                                            FileOutputStream(tempFile).use { fos ->
                                                dataSock.getInputStream().copyTo(fos)
                                            }
                                        }
                                        synchronized(server.uploadWriteLock) {
                                            val dest = if (resolved.exists()) server.uniqueTargetFile(parentDir, resolved.name) else resolved
                                            tempFile.renameTo(dest) || runCatching {
                                                tempFile.copyTo(dest, overwrite = false)
                                                tempFile.delete()
                                                true
                                            }.getOrDefault(false)
                                        }
                                    }.getOrDefault(false)
                                    if (!ok && tempFile.exists()) runCatching { tempFile.delete() }
                                    writer.print(if (ok) "226 Transfer complete\r\n" else "451 Local error in processing\r\n")
                                }
                            }
                        }
                        "MKD" -> {
                            val target = server.resolveSafeFile(canonicalRoot, resolveRelativePath(currentDir, arg))
                            if (authenticated && target != null && target.mkdirs()) {
                                writer.print("257 Created\r\n")
                            } else writer.print("550 Failed\r\n")
                        }
                        "DELE", "RMD" -> {
                            val target = server.resolveSafeFile(canonicalRoot, resolveRelativePath(currentDir, arg))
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
            } catch (_: Throwable) {
                // Socket timeout or client disconnect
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
}
