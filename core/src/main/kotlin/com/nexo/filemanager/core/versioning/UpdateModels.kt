package com.nexo.filemanager.core.versioning

import kotlinx.serialization.Serializable

@Serializable
enum class UpdateChannel {
    STABLE,
    BETA,
}

@Serializable
data class ChannelReleaseInfo(
    val versionName: String,
    val versionCode: Int,
    val minimumSupportedVersionCode: Int,
    val releaseDate: String,
    val tag: String,
    val status: String,
    val apkName: String,
    val sha256: String = "",
    val releaseNotes: Map<String, String> = emptyMap(),
)

@Serializable
data class RemoteVersionManifest(
    val schemaVersion: Int = 1,
    val repository: String = "nguyenthanhan12062001/NexoFM",
    val defaultChannel: String = "stable",
    val stable: ChannelReleaseInfo,
    val beta: ChannelReleaseInfo,
)

sealed interface UpdateStatus {
    data object Idle : UpdateStatus
    data object Checking : UpdateStatus
    data class UpToDate(val channel: UpdateChannel, val currentVersionName: String) : UpdateStatus
    data class UpdateAvailable(
        val channel: UpdateChannel,
        val release: ChannelReleaseInfo,
        val downloadUrl: String,
        val expectedSha256: String,
        val isMandatory: Boolean,
        val notes: String,
        val expectedSizeBytes: Long = -1L,
        val releaseUrl: String = "",
    ) : UpdateStatus

    data class Downloading(
        val release: ChannelReleaseInfo,
        val downloadedBytes: Long,
        val totalBytes: Long,
    ) : UpdateStatus {
        val progress: Float
            get() = if (totalBytes > 0L) (downloadedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else 0f
    }

    data class ReadyToInstall(
        val release: ChannelReleaseInfo,
        val localApkPath: String,
        val verifiedSha256: String,
        val fileSizeBytes: Long = 0L,
    ) : UpdateStatus

    data class Error(
        val message: String,
        val fallbackUrl: String = "",
    ) : UpdateStatus
}
