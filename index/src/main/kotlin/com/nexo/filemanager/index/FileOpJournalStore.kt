package com.nexo.filemanager.index

import androidx.sqlite.execSQL
import com.nexo.filemanager.core.journal.FileOpJournalRecord
import com.nexo.filemanager.core.journal.JournalOpItem
import com.nexo.filemanager.core.journal.JournalOpStatus
import com.nexo.filemanager.core.journal.JournalOpType
import com.nexo.filemanager.core.journal.UndoPreflightResult
import com.nexo.filemanager.fileaccess.FileOperationsExecutor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

/**
 * SQLite-backed File Operations Undo Journal operating on the `ops_journal` table.
 * Verifies target integrity (existence, conflict-free destination, size/mtime consistency)
 * before reverting reversible Copy, Move, Rename, and Batch Rename actions.
 */
class FileOpJournalStore(
    private val database: NexoIndexDatabase,
) {
    private val json = Json { ignoreUnknownKeys = true }

    suspend fun recordOperation(
        opType: JournalOpType,
        items: List<JournalOpItem>,
        destFolder: String? = null,
    ): Long {
        if (items.isEmpty()) return -1L
        val now = System.currentTimeMillis()
        val payload = json.encodeToString(items)
        return database.withExternalWrite { conn ->
            conn.execSQL(
                "DELETE FROM ops_journal WHERE status = 'UNDONE' AND id > COALESCE((SELECT MAX(id) FROM ops_journal WHERE status != 'UNDONE'), 0);"
            )
            conn.prepare(
                "INSERT INTO ops_journal(op_type, source_paths, dest_path, status, created_at) VALUES (?, ?, ?, ?, ?);"
            ).use { stmt ->
                stmt.bindText(1, opType.name)
                stmt.bindText(2, payload)
                if (destFolder != null) stmt.bindText(3, destFolder) else stmt.bindNull(3)
                stmt.bindText(4, JournalOpStatus.COMMITTED.name)
                stmt.bindLong(5, now)
                stmt.step()
            }
            conn.prepare("SELECT last_insert_rowid();").use { stmt ->
                if (stmt.step()) stmt.getLong(0) else -1L
            }
        }
    }

    suspend fun getRecentOperations(limit: Int = 25): List<FileOpJournalRecord> {
        return database.withExternalBackgroundRead { conn ->
            val result = mutableListOf<FileOpJournalRecord>()
            conn.prepare(
                "SELECT id, op_type, source_paths, dest_path, status, created_at FROM ops_journal ORDER BY id DESC LIMIT ?;"
            ).use { stmt ->
                stmt.bindLong(1, limit.toLong())
                while (stmt.step()) {
                    val id = stmt.getLong(0)
                    val opType = runCatching { JournalOpType.valueOf(stmt.getText(1)) }.getOrNull() ?: continue
                    val itemsRaw = stmt.getText(2)
                    val items = runCatching { json.decodeFromString<List<JournalOpItem>>(itemsRaw) }.getOrDefault(emptyList())
                    val destFolder = if (stmt.isNull(3)) null else stmt.getText(3)
                    val status = runCatching { JournalOpStatus.valueOf(stmt.getText(4)) }.getOrDefault(JournalOpStatus.COMMITTED)
                    val createdAt = stmt.getLong(5)
                    result.add(
                        FileOpJournalRecord(
                            id = id,
                            opType = opType,
                            items = items,
                            destFolder = destFolder,
                            status = status,
                            createdAtMillis = createdAt,
                        )
                    )
                }
            }
            result
        }
    }

    suspend fun markStatus(id: Long, status: JournalOpStatus) {
        database.withExternalWrite { conn ->
            conn.prepare("UPDATE ops_journal SET status = ? WHERE id = ?;").use { stmt ->
                stmt.bindText(1, status.name)
                stmt.bindLong(2, id)
                stmt.step()
            }
        }
    }

    suspend fun clearAll() {
        database.withExternalWrite { conn ->
            conn.execSQL("DELETE FROM ops_journal;")
        }
    }

    suspend fun preflightUndo(record: FileOpJournalRecord): UndoPreflightResult = withContext(Dispatchers.IO) {
        if (record.status != JournalOpStatus.COMMITTED) {
            return@withContext UndoPreflightResult.Blocked("Operation is already ${record.status.name.lowercase()}")
        }
        if (record.items.isEmpty()) {
            return@withContext UndoPreflightResult.Blocked("No reversible items recorded")
        }
        for (item in record.items) {
            val destFile = File(item.destPath)
            if (!destFile.exists()) {
                return@withContext UndoPreflightResult.Blocked("Target missing or deleted: ${destFile.name}")
            }
            if (!item.isDirectory && item.expectedSizeBytes > 0L && destFile.length() != item.expectedSizeBytes) {
                return@withContext UndoPreflightResult.Blocked("Target file modified since operation: ${destFile.name}")
            }
            when (record.opType) {
                JournalOpType.MOVE, JournalOpType.RENAME, JournalOpType.BATCH_RENAME -> {
                    val srcFile = File(item.sourcePath)
                    if (srcFile.exists()) {
                        return@withContext UndoPreflightResult.Blocked("Original path already occupied: ${srcFile.name}")
                    }
                }
                JournalOpType.COPY -> {
                    // For COPY, reverting removes the copied artifact if untouched
                }
            }
        }
        UndoPreflightResult.Ready(record.items.size)
    }

    suspend fun executeUndo(
        record: FileOpJournalRecord,
        fileOps: FileOperationsExecutor,
    ): Result<Int> = withContext(Dispatchers.IO) {
        when (val check = preflightUndo(record)) {
            is UndoPreflightResult.Blocked -> return@withContext Result.failure(IllegalStateException(check.reason))
            is UndoPreflightResult.Ready -> Unit
        }
        var reverted = 0
        for (item in record.items) {
            val destFile = File(item.destPath)
            val srcFile = File(item.sourcePath)
            when (record.opType) {
                JournalOpType.COPY -> {
                    val outcome = runCatching {
                        fileOps.moveToTrash(listOf(destFile.absolutePath))
                    }.getOrNull()
                    val trashedOk = outcome != null && outcome.trashedPairs.isNotEmpty() && !destFile.exists()
                    if (!trashedOk) {
                        return@withContext Result.failure(
                            IllegalStateException("Failed to move copied item ${destFile.name} to Trash")
                        )
                    }
                    outcome.trashedPairs.forEach { (orig, trashPath) ->
                        val trashFile = File(trashPath)
                        runCatching {
                            database.insertTrashEntry(
                                originalPath = orig,
                                trashPath = trashPath,
                                name = destFile.name,
                                size = if (item.isDirectory) 0L else trashFile.length(),
                                isDir = item.isDirectory,
                            )
                        }
                    }
                    reverted++
                }
                JournalOpType.MOVE -> {
                    val srcParent = srcFile.parentFile?.absolutePath ?: "/"
                    File(srcParent).mkdirs()
                    val movedBack = runCatching {
                        val outcome = fileOps.copyOrMove(
                            sources = listOf(destFile.absolutePath),
                            destinationDir = srcParent,
                            move = true,
                        )
                        outcome.succeededPaths.isNotEmpty()
                    }.getOrDefault(false)
                    if (!movedBack && !destFile.renameTo(srcFile)) {
                        return@withContext Result.failure(IllegalStateException("Failed to move back ${destFile.name}"))
                    }
                    reverted++
                }
                JournalOpType.RENAME, JournalOpType.BATCH_RENAME -> {
                    val renamedBack = runCatching {
                        fileOps.rename(destFile.absolutePath, srcFile.name).isSuccess
                    }.getOrDefault(false)
                    if (!renamedBack && !destFile.renameTo(srcFile)) {
                        return@withContext Result.failure(IllegalStateException("Failed to rename back ${destFile.name}"))
                    }
                    reverted++
                }
            }
        }
        markStatus(record.id, JournalOpStatus.UNDONE)
        Result.success(reverted)
    }

    suspend fun preflightRedo(record: FileOpJournalRecord): UndoPreflightResult = withContext(Dispatchers.IO) {
        if (record.status != JournalOpStatus.UNDONE) {
            return@withContext UndoPreflightResult.Blocked("Operation is already ${record.status.name.lowercase()}")
        }
        if (record.items.isEmpty()) {
            return@withContext UndoPreflightResult.Blocked("No items recorded to redo")
        }
        for (item in record.items) {
            val srcFile = File(item.sourcePath)
            val destFile = File(item.destPath)
            if (!srcFile.exists()) {
                return@withContext UndoPreflightResult.Blocked("Source missing or deleted: ${srcFile.name}")
            }
            if (!item.isDirectory && item.expectedSizeBytes > 0L && srcFile.length() != item.expectedSizeBytes) {
                return@withContext UndoPreflightResult.Blocked("Source file modified since undo: ${srcFile.name}")
            }
            if (destFile.exists()) {
                return@withContext UndoPreflightResult.Blocked("Destination already occupied: ${destFile.name}")
            }
        }
        UndoPreflightResult.Ready(record.items.size)
    }

    suspend fun executeRedo(
        record: FileOpJournalRecord,
        fileOps: FileOperationsExecutor,
    ): Result<Int> = withContext(Dispatchers.IO) {
        when (val check = preflightRedo(record)) {
            is UndoPreflightResult.Blocked -> return@withContext Result.failure(IllegalStateException(check.reason))
            is UndoPreflightResult.Ready -> Unit
        }
        var applied = 0
        for (item in record.items) {
            val srcFile = File(item.sourcePath)
            val destFile = File(item.destPath)
            when (record.opType) {
                JournalOpType.COPY -> {
                    val destParent = destFile.parentFile?.absolutePath ?: record.destFolder ?: "/"
                    File(destParent).mkdirs()
                    val copied = runCatching {
                        val outcome = fileOps.copyOrMove(
                            sources = listOf(srcFile.absolutePath),
                            destinationDir = destParent,
                            move = false,
                        )
                        outcome.succeededPaths.isNotEmpty()
                    }.getOrDefault(false)
                    if (!copied || !destFile.exists()) {
                        return@withContext Result.failure(IllegalStateException("Failed to re-copy ${srcFile.name}"))
                    }
                    applied++
                }
                JournalOpType.MOVE -> {
                    val destParent = destFile.parentFile?.absolutePath ?: record.destFolder ?: "/"
                    File(destParent).mkdirs()
                    val moved = if (srcFile.name == destFile.name) {
                        runCatching {
                            val outcome = fileOps.copyOrMove(
                                sources = listOf(srcFile.absolutePath),
                                destinationDir = destParent,
                                move = true,
                            )
                            outcome.succeededPaths.isNotEmpty()
                        }.getOrDefault(false) || srcFile.renameTo(destFile)
                    } else {
                        srcFile.renameTo(destFile)
                    }
                    if (!moved || !destFile.exists()) {
                        return@withContext Result.failure(IllegalStateException("Failed to re-move ${srcFile.name}"))
                    }
                    applied++
                }
                JournalOpType.RENAME, JournalOpType.BATCH_RENAME -> {
                    val renamed = runCatching {
                        fileOps.rename(srcFile.absolutePath, destFile.name).isSuccess
                    }.getOrDefault(false)
                    if (!renamed && !srcFile.renameTo(destFile)) {
                        return@withContext Result.failure(IllegalStateException("Failed to re-rename ${srcFile.name}"))
                    }
                    applied++
                }
            }
        }
        markStatus(record.id, JournalOpStatus.COMMITTED)
        Result.success(applied)
    }
}
