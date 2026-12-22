package com.nexo.filemanager.core.model

import kotlinx.serialization.Serializable

data class FolderUsageNode(
    val path: String,
    val name: String,
    val totalBytes: Long,
    val fileCount: Long,
    val dirCount: Long,
    val fraction: Float,
)

data class DuplicateGroup(
    val hashHex: String,
    val fileSize: Long,
    val entries: List<FileEntry>,
) {
    val wastedBytes: Long get() = fileSize * (entries.size - 1).coerceAtLeast(0)
}

data class StorageAnalysisSnapshot(
    val rootPath: String = "/storage/emulated/0",
    val isScanning: Boolean = false,
    val scanProgressMessage: String = "",
    val totalScannedBytes: Long = 0L,
    val folderBreakdown: List<FolderUsageNode> = emptyList(),
    val duplicateGroups: List<DuplicateGroup> = emptyList(),
    val largeFiles: List<FileEntry> = emptyList(),
    val apkFiles: List<FileEntry> = emptyList(),
    val emptyFolders: List<String> = emptyList(),
    val categorySizes: Map<FileCategory, Long> = emptyMap(),
)

data class KeyStoreAliasEntry(
    val alias: String,
    val entryType: String,
    val algorithm: String = "",
    val subject: String = "",
    val issuer: String = "",
    val validFromMillis: Long = 0L,
    val validUntilMillis: Long = 0L,
    val sha1Fingerprint: String = "",
    val sha256Fingerprint: String = "",
)

data class KeyStoreInspectResult(
    val format: String,
    val requiresPassword: Boolean = false,
    val passwordAccepted: Boolean = false,
    val errorMessage: String? = null,
    val aliases: List<KeyStoreAliasEntry> = emptyList(),
)

data class FileChecksumResult(
    val md5: String = "",
    val sha1: String = "",
    val sha256: String = "",
)

data class DeepFileProperties(
    val totalBytes: Long = 0L,
    val fileCount: Long = 0L,
    val dirCount: Long = 0L,
    val posixMode: Int = -1,
    val checksum: FileChecksumResult? = null,
    val isCalculating: Boolean = false,
)

enum class BatchRenameMode {
    PREFIX_SUFFIX,
    FIND_REPLACE,
    NUMBERING,
    LOWER_UPPER,
}

data class BatchRenamePreviewItem(
    val entry: FileEntry,
    val newName: String,
    val hasConflict: Boolean = false,
)

enum class LanProtocol(val defaultPort: Int, val label: String) {
    FTP(21, "FTP"),
    SFTP(22, "SFTP"),
    WEBDAV(8080, "WebDAV"),
    SMB(445, "SMB"),
}

@Serializable
data class LanConnectionConfig(
    val id: String,
    val name: String,
    val protocol: LanProtocol,
    val host: String,
    val port: Int = protocol.defaultPort,
    val username: String = "",
    val password: String = "",
    val basePath: String = "/",
    val shareName: String = "",
    val useHttps: Boolean = false,
)

data class LanFileEntry(
    val name: String,
    val remotePath: String,
    val isDirectory: Boolean,
    val sizeBytes: Long,
    val modifiedAtMillis: Long,
)

data class WifiShareStatus(
    val isRunning: Boolean = false,
    val httpUrl: String = "",
    val ftpUrl: String = "",
    val rootDir: String = "/storage/emulated/0",
    val portHttp: Int = 8088,
    val portFtp: Int = 2121,
    val pinRequired: String = "",
    val errorMessage: String? = null,
)

data class InstalledAppEntry(
    val packageName: String,
    val appName: String,
    val versionName: String,
    val versionCode: Long,
    val isSystemApp: Boolean,
    val apkPath: String,
    val apkSizeBytes: Long,
    val installedAtMillis: Long,
)

data class BrowseTabUi(
    val id: String,
    val title: String,
    val path: String,
    val archivePath: String? = null,
)

data class HomeCategorySummary(
    val imagesCount: Int = 0,
    val imagesBytes: Long = 0L,
    val videosCount: Int = 0,
    val videosBytes: Long = 0L,
    val audioCount: Int = 0,
    val audioBytes: Long = 0L,
    val documentsCount: Int = 0,
    val documentsBytes: Long = 0L,
    val downloadsCount: Int = 0,
    val downloadsBytes: Long = 0L,
    val apkCount: Int = 0,
    val apkBytes: Long = 0L,
    val archivesCount: Int = 0,
    val archivesBytes: Long = 0L,
    val taggedCount: Int = 0,
    val taggedBytes: Long = 0L,
)

data class AudioMiniPlayerState(
    val filePath: String = "",
    val title: String = "",
    val artist: String = "",
    val isPlaying: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val isMinimized: Boolean = false,
) {
    val isActive: Boolean get() = filePath.isNotBlank() && isMinimized
}

enum class FolderDiffStatus {
    ONLY_LEFT,
    ONLY_RIGHT,
    DIFFERENT,
    SAME,
}

data class FolderDiffItem(
    val relativeName: String,
    val leftEntry: FileEntry?,
    val rightEntry: FileEntry?,
    val status: FolderDiffStatus,
)

data class FolderDiffSnapshot(
    val leftPath: String = "",
    val rightPath: String = "",
    val items: List<FolderDiffItem> = emptyList(),
    val onlyLeftCount: Int = 0,
    val onlyRightCount: Int = 0,
    val differentCount: Int = 0,
    val sameCount: Int = 0,
)

enum class DuplicateKeepRule {
    KEEP_NEWEST,
    KEEP_OLDEST,
    KEEP_SHORTEST_PATH,
    PREFER_MEDIA_DOWNLOADS,
}

