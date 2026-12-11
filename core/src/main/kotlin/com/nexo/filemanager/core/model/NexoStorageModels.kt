package com.nexo.filemanager.core.model

enum class NexoStorageCategory {
    IMAGE_THUMBNAIL_CACHE,
    ARCHIVE_PREVIEW_CACHE,
    INTENT_STAGING_CACHE,
    WEB_SERVER_TEMP_AND_SESSIONS,
    UPDATE_APKS,
    INDEX_DATABASE,
    INTERNAL_APP_TRASH,
}

data class NexoStorageBreakdown(
    val sharedBudgetLimitBytes: Long = 64L * 1024L * 1024L,
    val sharedRegenerableBytes: Long = 0L,
    val imageThumbnailBytes: Long = 0L,
    val archivePreviewBytes: Long = 0L,
    val intentStagingBytes: Long = 0L,
    val webServerBytes: Long = 0L,
    val updateApkBytes: Long = 0L,
    val indexDbBytes: Long = 0L,
    val internalTrashBytes: Long = 0L,
    val isLoading: Boolean = false,
) {
    val totalManagedBytes: Long
        get() = imageThumbnailBytes +
            archivePreviewBytes +
            intentStagingBytes +
            webServerBytes +
            updateApkBytes +
            indexDbBytes +
            internalTrashBytes
}
