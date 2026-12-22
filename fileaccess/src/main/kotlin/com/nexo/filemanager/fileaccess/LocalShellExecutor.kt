package com.nexo.filemanager.fileaccess

import android.os.ParcelFileDescriptor
import com.nexo.filemanager.core.model.ShellExecutionMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.File
import java.io.FileOutputStream
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

data class ShellExecutionResult(
    val mode: ShellExecutionMode,
    val exitCode: Int,
    val truncated: Boolean,
    val cancelled: Boolean,
    val errorMessage: String? = null,
)

/**
 * Unified streaming command runner supporting Shizuku privileged shell (`ParcelFileDescriptor`
 * pipe from `ShizukuFileService`) with graceful fallback to the app's sandbox `sh`.
 */
class LocalShellExecutor(
    private val shizukuManager: ShizukuManager? = null,
) {
    private val localProcesses = ConcurrentHashMap<String, Process>()

    suspend fun executeStreaming(
        command: String,
        workingDir: String,
        preferShizuku: Boolean,
        maxLines: Int = 1500,
        sessionId: String = UUID.randomUUID().toString(),
        onModeResolved: (ShellExecutionMode) -> Unit = {},
        onLine: (String) -> Unit,
    ): ShellExecutionResult = withContext(Dispatchers.IO) {
        val cleanCommand = command.trim()
        if (cleanCommand.isEmpty()) {
            return@withContext ShellExecutionResult(
                mode = ShellExecutionMode.APP_SANDBOX,
                exitCode = 0,
                truncated = false,
                cancelled = false,
            )
        }

        val manager = shizukuManager
        if (preferShizuku && manager != null && manager.state.value.isGranted) {
            val pfd = manager.execCommandStream(sessionId, cleanCommand, workingDir)
            if (pfd != null) {
                onModeResolved(ShellExecutionMode.SHIZUKU_SHELL)
                return@withContext streamFromPfd(sessionId, pfd, manager, maxLines, onLine)
            }
        }

        onModeResolved(ShellExecutionMode.APP_SANDBOX)
        streamFromLocalProcess(sessionId, cleanCommand, workingDir, maxLines, onLine)
    }

    suspend fun executeStreamingToFile(
        command: String,
        workingDir: String,
        preferShizuku: Boolean,
        outputFile: File,
        sessionId: String = UUID.randomUUID().toString(),
        onModeResolved: (ShellExecutionMode) -> Unit = {},
        onProgress: (lines: Long, bytes: Long) -> Unit = { _, _ -> },
    ): ShellExecutionResult = withContext(Dispatchers.IO) {
        val cleanCommand = command.trim()
        if (cleanCommand.isEmpty()) {
            return@withContext ShellExecutionResult(
                mode = ShellExecutionMode.APP_SANDBOX,
                exitCode = 0,
                truncated = false,
                cancelled = false,
            )
        }

        outputFile.parentFile?.let { parent ->
            if (!parent.exists()) parent.mkdirs()
        }

        val manager = shizukuManager
        if (preferShizuku && manager != null && manager.state.value.isGranted) {
            val pfd = manager.execCommandStream(sessionId, cleanCommand, workingDir)
            if (pfd != null) {
                onModeResolved(ShellExecutionMode.SHIZUKU_SHELL)
                return@withContext streamPfdToFile(sessionId, pfd, manager, outputFile, onProgress)
            }
        }

        onModeResolved(ShellExecutionMode.APP_SANDBOX)
        streamLocalProcessToFile(sessionId, cleanCommand, workingDir, outputFile, onProgress)
    }

    fun stopSession(sessionId: String) {
        localProcesses.remove(sessionId)?.let { proc ->
            runCatching { proc.destroyForcibly() }
        }
        shizukuManager?.stopCommandAsync(sessionId)
    }

    fun stopAll() {
        localProcesses.keys.toList().forEach { id ->
            localProcesses.remove(id)?.let { proc ->
                runCatching { proc.destroyForcibly() }
            }
        }
    }

    private suspend fun streamFromPfd(
        sessionId: String,
        pfd: ParcelFileDescriptor,
        manager: ShizukuManager,
        maxLines: Int,
        onLine: (String) -> Unit,
    ): ShellExecutionResult {
        var lineCount = 0
        var truncated = false
        var cancelled = false
        var errorMessage: String? = null
        try {
            ParcelFileDescriptor.AutoCloseInputStream(pfd).use { input ->
                BufferedReader(InputStreamReader(input, Charsets.UTF_8), 8 * 1024).use { reader ->
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val line = reader.readLine() ?: break
                        if (lineCount < maxLines) {
                            onLine(line)
                            lineCount++
                        } else if (!truncated) {
                            truncated = true
                            onLine("[... output truncated at $maxLines lines ...]")
                            manager.stopCommand(sessionId)
                            break
                        }
                    }
                }
            }
        } catch (ce: kotlinx.coroutines.CancellationException) {
            cancelled = true
            manager.stopCommand(sessionId)
            throw ce
        } catch (t: Throwable) {
            errorMessage = t.message
        } finally {
            runCatching { pfd.close() }
        }
        val exitCode = runCatching { manager.getCommandExitCode(sessionId) }.getOrDefault(-1)
        return ShellExecutionResult(
            mode = ShellExecutionMode.SHIZUKU_SHELL,
            exitCode = if (exitCode == -999) 0 else exitCode,
            truncated = truncated,
            cancelled = cancelled,
            errorMessage = errorMessage,
        )
    }

    private suspend fun streamFromLocalProcess(
        sessionId: String,
        command: String,
        workingDir: String,
        maxLines: Int,
        onLine: (String) -> Unit,
    ): ShellExecutionResult {
        var lineCount = 0
        var truncated = false
        var cancelled = false
        var errorMessage: String? = null
        var process: Process? = null
        try {
            val pb = ProcessBuilder("sh", "-c", command).redirectErrorStream(true)
            val dir = File(workingDir)
            if (workingDir.isNotBlank() && dir.isDirectory) {
                pb.directory(dir)
            }
            process = pb.start()
            localProcesses[sessionId] = process
            BufferedReader(InputStreamReader(process.inputStream, Charsets.UTF_8), 8 * 1024).use { reader ->
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val line = reader.readLine() ?: break
                    if (lineCount < maxLines) {
                        onLine(line)
                        lineCount++
                    } else if (!truncated) {
                        truncated = true
                        onLine("[... output truncated at $maxLines lines ...]")
                        process.destroyForcibly()
                        break
                    }
                }
            }
        } catch (ce: kotlinx.coroutines.CancellationException) {
            cancelled = true
            process?.destroyForcibly()
            throw ce
        } catch (t: Throwable) {
            errorMessage = t.message
        } finally {
            localProcesses.remove(sessionId)
        }
        val exitCode = runCatching { process?.waitFor() ?: -1 }.getOrDefault(-1)
        return ShellExecutionResult(
            mode = ShellExecutionMode.APP_SANDBOX,
            exitCode = exitCode,
            truncated = truncated,
            cancelled = cancelled,
            errorMessage = errorMessage,
        )
    }

    private suspend fun streamPfdToFile(
        sessionId: String,
        pfd: ParcelFileDescriptor,
        manager: ShizukuManager,
        outputFile: File,
        onProgress: (lines: Long, bytes: Long) -> Unit,
    ): ShellExecutionResult {
        var lineCount = 0L
        var byteCount = 0L
        var cancelled = false
        var errorMessage: String? = null
        var lastEmitAt = 0L
        try {
            ParcelFileDescriptor.AutoCloseInputStream(pfd).use { input ->
                BufferedReader(InputStreamReader(input, Charsets.UTF_8), 16 * 1024).use { reader ->
                    BufferedWriter(OutputStreamWriter(FileOutputStream(outputFile), Charsets.UTF_8), 32 * 1024).use { writer ->
                        try {
                            while (true) {
                                currentCoroutineContext().ensureActive()
                                val line = reader.readLine() ?: break
                                writer.write(line)
                                writer.newLine()
                                lineCount++
                                byteCount += line.toByteArray(Charsets.UTF_8).size + 1L
                                val now = System.currentTimeMillis()
                                if (lineCount % 50L == 0L || now - lastEmitAt >= 400L) {
                                    writer.flush()
                                    lastEmitAt = now
                                    onProgress(lineCount, byteCount)
                                }
                            }
                        } finally {
                            runCatching { writer.flush() }
                            onProgress(lineCount, byteCount)
                        }
                    }
                }
            }
        } catch (ce: kotlinx.coroutines.CancellationException) {
            cancelled = true
            runCatching { manager.stopCommand(sessionId) }
            throw ce
        } catch (t: Throwable) {
            errorMessage = t.message
        } finally {
            runCatching { pfd.close() }
        }
        val exitCode = runCatching { manager.getCommandExitCode(sessionId) }.getOrDefault(-1)
        return ShellExecutionResult(
            mode = ShellExecutionMode.SHIZUKU_SHELL,
            exitCode = if (exitCode == -999) 0 else exitCode,
            truncated = false,
            cancelled = cancelled,
            errorMessage = errorMessage,
        )
    }

    private suspend fun streamLocalProcessToFile(
        sessionId: String,
        command: String,
        workingDir: String,
        outputFile: File,
        onProgress: (lines: Long, bytes: Long) -> Unit,
    ): ShellExecutionResult {
        var lineCount = 0L
        var byteCount = 0L
        var cancelled = false
        var errorMessage: String? = null
        var process: Process? = null
        var lastEmitAt = 0L
        try {
            val pb = ProcessBuilder("sh", "-c", command).redirectErrorStream(true)
            val dir = File(workingDir)
            if (workingDir.isNotBlank() && dir.isDirectory) {
                pb.directory(dir)
            }
            process = pb.start()
            localProcesses[sessionId] = process
            BufferedReader(InputStreamReader(process.inputStream, Charsets.UTF_8), 16 * 1024).use { reader ->
                BufferedWriter(OutputStreamWriter(FileOutputStream(outputFile), Charsets.UTF_8), 32 * 1024).use { writer ->
                    try {
                        while (true) {
                            currentCoroutineContext().ensureActive()
                            val line = reader.readLine() ?: break
                            writer.write(line)
                            writer.newLine()
                            lineCount++
                            byteCount += line.toByteArray(Charsets.UTF_8).size + 1L
                            val now = System.currentTimeMillis()
                            if (lineCount % 50L == 0L || now - lastEmitAt >= 400L) {
                                writer.flush()
                                lastEmitAt = now
                                onProgress(lineCount, byteCount)
                            }
                        }
                    } finally {
                        runCatching { writer.flush() }
                        onProgress(lineCount, byteCount)
                    }
                }
            }
        } catch (ce: kotlinx.coroutines.CancellationException) {
            cancelled = true
            runCatching { process?.destroyForcibly() }
            throw ce
        } catch (t: Throwable) {
            errorMessage = t.message
        } finally {
            localProcesses.remove(sessionId)
        }
        val exitCode = runCatching { process?.waitFor() ?: -1 }.getOrDefault(-1)
        return ShellExecutionResult(
            mode = ShellExecutionMode.APP_SANDBOX,
            exitCode = exitCode,
            truncated = false,
            cancelled = cancelled,
            errorMessage = errorMessage,
        )
    }

    companion object {
        fun saveOutputToTxt(
            targetDir: File,
            prefix: String,
            content: String,
        ): Result<File> = runCatching {
            if (!targetDir.exists()) targetDir.mkdirs()
            val safePrefix = prefix.replace(Regex("""[^A-Za-z0-9_-]"""), "_").take(32).ifBlank { "terminal" }
            val file = File(targetDir, "${safePrefix}_${System.currentTimeMillis()}.txt")
            file.writeText(content, Charsets.UTF_8)
            file
        }
    }
}
