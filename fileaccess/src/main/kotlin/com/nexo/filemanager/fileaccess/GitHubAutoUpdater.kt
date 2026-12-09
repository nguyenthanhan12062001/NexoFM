package com.nexo.filemanager.fileaccess

import android.content.Context
import com.nexo.filemanager.core.versioning.RemoteVersionManifest
import com.nexo.filemanager.core.versioning.UpdateChannel
import com.nexo.filemanager.core.versioning.UpdateStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * Checks https://github.com/nguyenthanhan12062001/NexoFM for Stable or Beta updates,
 * verifies minimumSupportedVersionCode, streams APK download, verifies SHA-256, and triggers installer.
 */
class GitHubAutoUpdater(
    private val context: Context,
    private val currentVersionCode: Int,
    private val currentVersionName: String,
    private val repository: String = "nguyenthanhan12062001/NexoFM",
) {
    private val json = Json { ignoreUnknownKeys = true }
    private val client = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()

    private val _status = MutableStateFlow<UpdateStatus>(UpdateStatus.Idle)
    val status: StateFlow<UpdateStatus> = _status.asStateFlow()

    val manifestUrl: String
        get() = "https://raw.githubusercontent.com/$repository/main/version.json"

    suspend fun checkForUpdate(channel: UpdateChannel): UpdateStatus = withContext(Dispatchers.IO) {
        _status.value = UpdateStatus.Checking
        val result = runCatching {
            val request = Request.Builder()
                .url(manifestUrl)
                .header("Accept", "application/json")
                .build()
            val bodyStr = client.newCall(request).execute().use { resp ->
                if (!resp.isSuccessful) error("HTTP ${resp.code} while checking updates")
                resp.body?.string() ?: error("Empty response from update manifest")
            }
            val manifest = json.decodeFromString<RemoteVersionManifest>(bodyStr)
            val targetRelease = when (channel) {
                UpdateChannel.STABLE -> manifest.stable
                UpdateChannel.BETA -> manifest.beta
            }

            if (targetRelease.versionCode <= currentVersionCode) {
                UpdateStatus.UpToDate(channel, currentVersionName)
            } else {
                val downloadUrl = "https://github.com/$repository/releases/download/${targetRelease.tag}/${targetRelease.apkName}"
                val lang = Locale.getDefault().language
                val notes = targetRelease.releaseNotes[lang]
                    ?: targetRelease.releaseNotes["en"]
                    ?: targetRelease.releaseNotes.values.firstOrNull()
                    ?: ""
                UpdateStatus.UpdateAvailable(
                    channel = channel,
                    release = targetRelease,
                    downloadUrl = downloadUrl,
                    expectedSha256 = targetRelease.sha256,
                    isMandatory = currentVersionCode < targetRelease.minimumSupportedVersionCode,
                    notes = notes,
                )
            }
        }

        val nextState = result.getOrElse { UpdateStatus.Error(it.message ?: "Update check failed") }
        _status.value = nextState
        nextState
    }

    suspend fun downloadAndVerify(
        available: UpdateStatus.UpdateAvailable,
        onProgress: (Long, Long) -> Unit = { _, _ -> },
    ): UpdateStatus = withContext(Dispatchers.IO) {
        val updatesDir = File(context.cacheDir, "updates").apply { mkdirs() }
        val targetApk = File(updatesDir, available.release.apkName)

        val outcome = runCatching {
            val request = Request.Builder().url(available.downloadUrl).build()
            client.newCall(request).execute().use { resp ->
                if (!resp.isSuccessful) error("Download failed (HTTP ${resp.code})")
                val body = resp.body ?: error("Empty APK stream")
                val total = body.contentLength()
                var downloaded = 0L
                val digest = MessageDigest.getInstance("SHA-256")
                val buffer = ByteArray(32 * 1024)

                body.byteStream().use { input ->
                    FileOutputStream(targetApk).use { output ->
                        while (true) {
                            val read = input.read(buffer)
                            if (read <= 0) break
                            output.write(buffer, 0, read)
                            digest.update(buffer, 0, read)
                            downloaded += read
                            _status.value = UpdateStatus.Downloading(available.release, downloaded, total)
                            onProgress(downloaded, total)
                        }
                    }
                }

                val computedSha = digest.digest().joinToString("") { "%02x".format(it) }
                val expected = available.expectedSha256.trim().lowercase(Locale.ROOT)
                if (expected.isNotEmpty() && computedSha != expected) {
                    targetApk.delete()
                    error("APK checksum mismatch! Expected $expected, got $computedSha")
                }

                UpdateStatus.ReadyToInstall(
                    release = available.release,
                    localApkPath = targetApk.absolutePath,
                    verifiedSha256 = computedSha,
                )
            }
        }

        val finalState = outcome.getOrElse { UpdateStatus.Error(it.message ?: "APK download failed") }
        _status.value = finalState
        finalState
    }

    fun resetStatus() {
        _status.value = UpdateStatus.Idle
    }
}
