package com.nexo.filemanager.core.journal

import kotlinx.serialization.Serializable

enum class JournalOpType {
    COPY,
    MOVE,
    RENAME,
    BATCH_RENAME,
}

enum class JournalOpStatus {
    COMMITTED,
    UNDONE,
    EXPIRED,
}

@Serializable
data class JournalOpItem(
    val sourcePath: String,
    val destPath: String,
    val expectedSizeBytes: Long = 0L,
    val expectedMtimeMillis: Long = 0L,
    val isDirectory: Boolean = false,
)

data class FileOpJournalRecord(
    val id: Long,
    val opType: JournalOpType,
    val items: List<JournalOpItem>,
    val destFolder: String?,
    val status: JournalOpStatus,
    val createdAtMillis: Long,
)

sealed class UndoPreflightResult {
    data class Ready(val itemCount: Int) : UndoPreflightResult()
    data class Blocked(val reason: String) : UndoPreflightResult()
}
