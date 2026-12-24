package com.nexo.filemanager.index

import androidx.sqlite.SQLiteConnection
import androidx.sqlite.execSQL
import com.nexo.filemanager.index.NexoIndexSchemaManager.DEFAULT_MIME
import java.io.File

internal object NexoIndexCleanupDao {

    fun purgeOrphanDirs(conn: SQLiteConnection) {
        conn.execSQL(
            """
            DELETE FROM dirs
            WHERE mtime = 0
              AND id NOT IN (SELECT DISTINCT dir_id FROM entries);
            """.trimIndent()
        )
    }

    fun clearAllIndexTables(conn: SQLiteConnection, keepBulkModePrepared: Boolean) {
        conn.execSQL("BEGIN IMMEDIATE;")
        try {
            conn.execSQL("DELETE FROM entries;")
            conn.execSQL("DELETE FROM dirs;")
            conn.execSQL("DELETE FROM mime_types;")
            conn.prepare("INSERT OR IGNORE INTO mime_types(mime) VALUES (?);").use { stmt ->
                stmt.bindText(1, DEFAULT_MIME)
                stmt.step()
            }
            conn.execSQL("DELETE FROM index_state;")
            conn.execSQL("DELETE FROM open_stats;")
            conn.execSQL("DELETE FROM search_history;")
            if (keepBulkModePrepared) {
                conn.execSQL(
                    "INSERT INTO index_state(key, value) VALUES ('bulk_in_progress', '1') ON CONFLICT(key) DO UPDATE SET value = '1';"
                )
            }
            conn.execSQL("COMMIT;")
        } catch (t: Throwable) {
            runCatching { conn.execSQL("ROLLBACK;") }
            throw t
        }
    }

    fun queryFtsEntryCount(conn: SQLiteConnection): Long = runCatching {
        conn.prepare("SELECT COUNT(*) FROM entries_fts;").use { stmt ->
            if (stmt.step()) stmt.getLong(0) else 0L
        }
    }.getOrDefault(0L)

    fun isDatabaseBloated(
        conn: SQLiteConnection,
        dbPath: String,
        walThresholdBytes: Long,
        freelistPagesThreshold: Long,
    ): Boolean {
        val walSize = runCatching { File("$dbPath-wal").length() }.getOrDefault(0L)
        val freelistPages = runCatching {
            conn.prepare("PRAGMA freelist_count;").use { stmt ->
                if (stmt.step()) stmt.getLong(0) else 0L
            }
        }.getOrDefault(0L)
        return walSize >= walThresholdBytes || freelistPages >= freelistPagesThreshold
    }

    fun checkpointAndVacuum(conn: SQLiteConnection, forceVacuum: Boolean) {
        runCatching { conn.execSQL("PRAGMA wal_checkpoint(TRUNCATE);") }
        if (forceVacuum) {
            runCatching { conn.execSQL("VACUUM;") }
            runCatching { conn.execSQL("PRAGMA wal_checkpoint(TRUNCATE);") }
        } else {
            val freelistPages = runCatching {
                conn.prepare("PRAGMA freelist_count;").use { stmt ->
                    if (stmt.step()) stmt.getLong(0) else 0L
                }
            }.getOrDefault(0L)
            if (freelistPages > 32L) {
                runCatching { conn.execSQL("PRAGMA incremental_vacuum;") }
                runCatching { conn.execSQL("PRAGMA wal_checkpoint(TRUNCATE);") }
            }
        }
    }
}
