package com.nexo.filemanager.fileaccess

import android.app.Service
import android.content.Intent
import android.os.IBinder
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

@Serializable
internal data class IpcArchiveEntryDto(
    val name: String,
    val path: String,
    val sizeBytes: Long,
    val compressedSizeBytes: Long = 0L,
    val modifiedAtMillis: Long = 0L,
    val isDirectory: Boolean = false,
    val crc: Long = 0L,
)

/**
 * Isolated worker Service running in android:process=":archive" so malformed/corrupted archives
 * or heavy 7z/RAR5/ZIP parsing never destabilize or OOM the main UI process.
 */
class ArchiveIsolationService : Service() {

    private val json = Json { ignoreUnknownKeys = true }
    private lateinit var archiveManager: ArchiveManager

    override fun onCreate() {
        super.onCreate()
        archiveManager = ArchiveManager(applicationContext)
    }

    private val binder = object : IArchiveIsolationService.Stub() {
        override fun listEntriesToFile(
            archivePath: String,
            password: String?,
            charsetName: String?,
            outJsonPath: String,
        ): Int {
            return runBlocking {
                try {
                    val entries = archiveManager.listArchiveEntries(
                        archivePath = archivePath,
                        password = password,
                        charsetName = charsetName ?: "UTF-8",
                    )
                    val dtos = entries.map { e ->
                        IpcArchiveEntryDto(
                            name = e.name,
                            path = e.path,
                            sizeBytes = e.sizeBytes,
                            compressedSizeBytes = e.compressedSizeBytes,
                            modifiedAtMillis = e.modifiedAtMillis,
                            isDirectory = e.isDirectory,
                            crc = e.crc,
                        )
                    }
                    val outFile = File(outJsonPath)
                    outFile.parentFile?.mkdirs()
                    outFile.writeText(json.encodeToString(dtos))
                    RC_OK
                } catch (_: ArchivePasswordRequiredException) {
                    RC_PASSWORD_REQUIRED
                } catch (t: Throwable) {
                    runCatching {
                        File(outJsonPath).apply { parentFile?.mkdirs() }.writeText(t.message ?: "Archive error")
                    }
                    RC_ERROR
                }
            }
        }

        override fun extractSingleEntry(
            archivePath: String,
            entryPath: String,
            password: String?,
            charsetName: String?,
        ): String {
            return runBlocking {
                try {
                    val file = archiveManager.extractSingleEntry(
                        archivePath = archivePath,
                        entryPath = entryPath,
                        password = password,
                        charsetName = charsetName ?: "UTF-8",
                    )
                    file?.absolutePath ?: ""
                } catch (_: ArchivePasswordRequiredException) {
                    "ERR_PWD:"
                } catch (t: Throwable) {
                    "ERR:${t.message ?: "Extract failed"}"
                }
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder = binder

    companion object {
        const val RC_OK = 0
        const val RC_ERROR = 1
        const val RC_PASSWORD_REQUIRED = 2
    }
}
