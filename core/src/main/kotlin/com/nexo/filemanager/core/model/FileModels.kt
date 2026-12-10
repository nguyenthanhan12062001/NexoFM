package com.nexo.filemanager.core.model

enum class FileCategory {
    FOLDERS,
    DOWNLOADS,
    IMAGES,
    VIDEOS,
    AUDIO,
    DOCUMENTS,
    ARCHIVES,
    APK,
    OTHER,
}

enum class StorageSourceType {
    INTERNAL,
    SD_CARD,
    USB_OTG,
    SAF,
}

enum class ViewMode {
    DETAILS,
    GRID,
    COLUMNS,
}

enum class SortField {
    NAME,
    SIZE,
    MODIFIED,
    TYPE,
    FREQUENCY,
}

enum class SortDirection {
    ASC,
    DESC,
}

data class SortSpec(
    val primary: SortField = SortField.NAME,
    val direction: SortDirection = SortDirection.ASC,
    val foldersFirst: Boolean = true,
)

data class FolderPreference(
    val path: String,
    val viewMode: ViewMode = ViewMode.DETAILS,
    val sortSpec: SortSpec = SortSpec(),
    val showHidden: Boolean = false,
)

data class StorageVolumeInfo(
    val id: String,
    val label: String,
    val rootPath: String,
    val type: StorageSourceType,
    val totalBytes: Long,
    val availableBytes: Long,
    val isAvailable: Boolean = true,
    val isRemovable: Boolean = false,
    val lastScannedAtMillis: Long = 0L,
) {
    val usedBytes: Long get() = (totalBytes - availableBytes).coerceAtLeast(0L)
    val usageFraction: Float
        get() = if (totalBytes > 0L) (usedBytes.toDouble() / totalBytes.toDouble()).toFloat().coerceIn(0f, 1f) else 0f
}

data class FileEntry(
    val id: Long = 0L,
    val volumeId: String,
    val parentPath: String,
    val name: String,
    val path: String,
    val extension: String,
    val sizeBytes: Long,
    val modifiedAtMillis: Long,
    val isDirectory: Boolean,
    val isHidden: Boolean,
    val category: FileCategory,
    val mimeType: String,
    val isSafUri: Boolean = false,
    val isCloudOnly: Boolean = false,
    val openCount: Int = 0,
    val childCount: Int? = null,
    val tagColor: Int = 0,
)

data class TrashEntry(
    val id: Long,
    val originalPath: String,
    val trashPath: String,
    val name: String,
    val sizeBytes: Long,
    val deletedAtMillis: Long,
    val isDirectory: Boolean,
)

data class IndexProgress(
    val isScanning: Boolean = false,
    val isPaused: Boolean = false,
    val indexedCount: Long = 0L,
    val totalEstimatedCount: Long = 0L,
    val currentPath: String = "",
    val lastCompletedAtMillis: Long = 0L,
    val isComplete: Boolean = false,
)

data class ArchiveEntry(
    val name: String,
    val path: String,
    val sizeBytes: Long,
    val compressedSizeBytes: Long = 0L,
    val modifiedAtMillis: Long = 0L,
    val isDirectory: Boolean = false,
    val crc: Long = 0L,
)

enum class ArchiveFormat(val extension: String, val displayName: String) {
    ZIP("zip", "ZIP (.zip)"),
    SEVEN_ZIP("7z", "7-Zip (.7z)"),
    TAR("tar", "TAR (.tar)"),
    TAR_GZ("tar.gz", "Tar Gzip (.tar.gz)"),
}

