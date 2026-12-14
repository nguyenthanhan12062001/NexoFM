package com.nexo.filemanager.fileaccess

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.IBinder
import com.nexo.filemanager.core.model.ArchiveEntry
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import java.io.File

/**
 * Coordinates archive listing & single-entry preview extraction via [ArchiveIsolationService]
 * (`android:process=":archive"`) when isolation is enabled and binding succeeds, cleanly falling
 * back to in-process [ArchiveManager] if IPC binding is unavailable (e.g. unit/Robolectric tests).
 */
class ArchiveIsolationClient(
    private val context: Context,
    private val fallbackManager: ArchiveManager,
    private val isIsolationEnabled: () -> Boolean = { true },
) {
    private val json = Json { ignoreUnknownKeys = true }
    private val bindMutex = Mutex()
    private val ipcDir: File by lazy { File(context.cacheDir, "archive_ipc").apply { mkdirs() } }

    suspend fun listArchiveEntries(
        archivePath: String,
        password: String? = null,
        charsetName: String = "UTF-8",
    ): List<ArchiveEntry> = withContext(Dispatchers.IO) {
        if (!isIsolationEnabled()) {
            return@withContext fallbackManager.listArchiveEntries(archivePath, password, charsetName)
        }

        val remote = connectOrNull()
            ?: return@withContext fallbackManager.listArchiveEntries(archivePath, password, charsetName)

        val tempJson = File(ipcDir, "list_${System.nanoTime()}.json")
        try {
            val rc = remote.service.listEntriesToFile(
                archivePath,
                password,
                charsetName,
                tempJson.absolutePath,
            )
            when (rc) {
                ArchiveIsolationService.RC_OK -> {
                    val raw = tempJson.readText()
                    val dtos = json.decodeFromString<List<IpcArchiveEntryDto>>(raw)
                    dtos.map { dto ->
                        ArchiveEntry(
                            name = dto.name,
                            path = dto.path,
                            sizeBytes = dto.sizeBytes,
                            compressedSizeBytes = dto.compressedSizeBytes,
                            modifiedAtMillis = dto.modifiedAtMillis,
                            isDirectory = dto.isDirectory,
                            crc = dto.crc,
                        )
                    }
                }
                ArchiveIsolationService.RC_PASSWORD_REQUIRED -> {
                    throw ArchivePasswordRequiredException("Password required for archive")
                }
                else -> {
                    val errText = if (tempJson.exists()) tempJson.readText().take(240) else "Archive error"
                    error(errText.ifBlank { "Unable to list archive in isolated process" })
                }
            }
        } catch (ap: ArchivePasswordRequiredException) {
            throw ap
        } catch (dead: android.os.RemoteException) {
            // Remote :archive process crashed or died (e.g., corrupted header); surface cleanly or retry fallback
            throw IllegalStateException("Isolated :archive process terminated safely (${dead.javaClass.simpleName})", dead)
        } finally {
            runCatching { tempJson.delete() }
            remote.unbind()
        }
    }

    suspend fun extractSingleEntry(
        archivePath: String,
        entryPath: String,
        password: String? = null,
        charsetName: String = "UTF-8",
    ): File? = withContext(Dispatchers.IO) {
        if (!isIsolationEnabled()) {
            return@withContext fallbackManager.extractSingleEntry(archivePath, entryPath, password, charsetName)
        }

        val remote = connectOrNull()
            ?: return@withContext fallbackManager.extractSingleEntry(archivePath, entryPath, password, charsetName)

        try {
            val res = remote.service.extractSingleEntry(archivePath, entryPath, password, charsetName).orEmpty()
            when {
                res == "ERR_PWD:" -> throw ArchivePasswordRequiredException("Password required for archive entry")
                res.startsWith("ERR:") -> error(res.removePrefix("ERR:"))
                res.isBlank() -> null
                else -> File(res)
            }
        } finally {
            remote.unbind()
        }
    }

    private class BoundConnection(
        val service: IArchiveIsolationService,
        private val context: Context,
        private val connection: ServiceConnection,
    ) {
        fun unbind() {
            runCatching { context.unbindService(connection) }
        }
    }

    private suspend fun connectOrNull(): BoundConnection? = bindMutex.withLock {
        val deferred = CompletableDeferred<IArchiveIsolationService?>()
        val conn = object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
                val iface = IArchiveIsolationService.Stub.asInterface(service)
                if (!deferred.isCompleted) deferred.complete(iface)
            }

            override fun onServiceDisconnected(name: ComponentName?) {
                if (!deferred.isCompleted) deferred.complete(null)
            }

            override fun onBindingDied(name: ComponentName?) {
                if (!deferred.isCompleted) deferred.complete(null)
            }
        }

        val intent = Intent(context, ArchiveIsolationService::class.java)
        val bound = runCatching {
            context.bindService(intent, conn, Context.BIND_AUTO_CREATE)
        }.getOrDefault(false)

        if (!bound) {
            runCatching { context.unbindService(conn) }
            return@withLock null
        }

        val service = withTimeoutOrNull(3_000L) { deferred.await() }
        if (service == null) {
            runCatching { context.unbindService(conn) }
            null
        } else {
            BoundConnection(service, context, conn)
        }
    }
}
