package com.nexo.filemanager.index

import androidx.sqlite.SQLiteConnection
import androidx.sqlite.execSQL
import com.nexo.filemanager.core.model.FileEntry
import com.nexo.filemanager.index.NexoIndexSchemaManager.categoryToId
import com.nexo.filemanager.index.NexoIndexSchemaManager.cleanDirPath
import com.nexo.filemanager.index.NexoIndexSchemaManager.dirBaseName
import com.nexo.filemanager.index.NexoIndexSchemaManager.dirParentPathOrNull
import com.nexo.filemanager.index.NexoIndexSchemaManager.splitEntryPath
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

internal object NexoIndexStatsDao {

    fun syncOpenStatsIntoEntries(
        conn: SQLiteConnection,
        dirPathToId: ConcurrentHashMap<String, Long>,
    ) {
        runCatching {
            val stats = mutableListOf<Triple<String, Int, Long>>()
            conn.prepare("SELECT path, open_count, last_opened_at FROM open_stats WHERE open_count > 0;").use { stmt ->
                while (stmt.step()) {
                    stats.add(Triple(stmt.getText(0), stmt.getLong(1).toInt(), stmt.getLong(2)))
                }
            }
            if (stats.isEmpty()) return
            conn.prepare(
                "UPDATE entries SET open_count = ?, last_opened_at = ? WHERE dir_id = ? AND name = ?;"
            ).use { upd ->
                for ((fullPath, count, lastOpened) in stats) {
                    val (parent, name) = splitEntryPath(fullPath)
                    val dirId = dirPathToId[parent] ?: continue
                    upd.bindLong(1, count.toLong())
                    upd.bindLong(2, lastOpened)
                    upd.bindLong(3, dirId)
                    upd.bindText(4, name)
                    upd.step()
                    upd.reset()
                }
            }
        }
    }

    fun getAllDirMtimes(conn: SQLiteConnection, volumeId: String?): Map<String, Long> {
        val result = HashMap<String, Long>(1024)
        val sql = if (volumeId != null) {
            "SELECT path, mtime FROM dirs WHERE volume_id = ? AND mtime > 0;"
        } else {
            "SELECT path, mtime FROM dirs WHERE mtime > 0;"
        }
        conn.prepare(sql).use { stmt ->
            if (volumeId != null) stmt.bindText(1, volumeId)
            while (stmt.step()) {
                result[stmt.getText(0)] = stmt.getLong(1)
            }
        }
        return result
    }

    fun deleteEntriesByPaths(
        conn: SQLiteConnection,
        paths: List<String>,
        dirPathToId: ConcurrentHashMap<String, Long>,
    ) {
        if (paths.isEmpty()) return
        conn.execSQL("BEGIN IMMEDIATE;")
        try {
            for (rawPath in paths) {
                val clean = cleanDirPath(rawPath)
                val childPattern = if (clean == "/") "/%" else "$clean/%"
                val (parentPath, entryName) = splitEntryPath(clean)

                val exactDirId = dirPathToId[parentPath]
                    ?: conn.prepare("SELECT id FROM dirs WHERE path = ?;").use { stmt ->
                        stmt.bindText(1, parentPath)
                        if (stmt.step()) stmt.getLong(0) else null
                    }
                if (exactDirId != null) {
                    conn.prepare("DELETE FROM entries WHERE dir_id = ? AND name = ?;").use { stmt ->
                        stmt.bindLong(1, exactDirId)
                        stmt.bindText(2, entryName)
                        stmt.step()
                    }
                }

                conn.prepare(
                    "DELETE FROM entries WHERE dir_id IN (SELECT id FROM dirs WHERE path = ? OR path LIKE ?);"
                ).use { stmt ->
                    stmt.bindText(1, clean)
                    stmt.bindText(2, childPattern)
                    stmt.step()
                }
                conn.prepare("DELETE FROM dirs WHERE path = ? OR path LIKE ?;").use { stmt ->
                    stmt.bindText(1, clean)
                    stmt.bindText(2, childPattern)
                    stmt.step()
                }
                conn.prepare("DELETE FROM open_stats WHERE path = ? OR path LIKE ?;").use { stmt ->
                    stmt.bindText(1, clean)
                    stmt.bindText(2, childPattern)
                    stmt.step()
                }

                dirPathToId.keys.removeIf { it == clean || it.startsWith("$clean/") }
            }
            conn.execSQL("COMMIT;")
        } catch (t: Throwable) {
            runCatching { conn.execSQL("ROLLBACK;") }
            throw t
        }
    }

    fun pruneMissingDirectoryEntries(
        conn: SQLiteConnection,
        pruneDirs: List<Pair<String, Set<String>>>,
        dirPathToId: ConcurrentHashMap<String, Long>,
    ) {
        val selDirSql = "SELECT id FROM dirs WHERE path = ?;"
        val selectSql = "SELECT id, name FROM entries WHERE dir_id = ? AND is_trashed = 0;"
        val deleteSql = "DELETE FROM entries WHERE id = ?;"
        conn.prepare(selDirSql).use { selDirStmt ->
            conn.prepare(selectSql).use { selStmt ->
                conn.prepare(deleteSql).use { delStmt ->
                    for ((rawParentPath, currentChildPaths) in pruneDirs) {
                        val cleanParent = cleanDirPath(rawParentPath)
                        val dirId = dirPathToId[cleanParent] ?: run {
                            selDirStmt.bindText(1, cleanParent)
                            val foundId = if (selDirStmt.step()) selDirStmt.getLong(0) else null
                            selDirStmt.reset()
                            if (foundId != null) dirPathToId[cleanParent] = foundId
                            foundId
                        } ?: continue

                        val staleIds = mutableListOf<Long>()
                        selStmt.bindLong(1, dirId)
                        while (selStmt.step()) {
                            val rowId = selStmt.getLong(0)
                            val childName = selStmt.getText(1)
                            val existingPath = if (cleanParent == "/") "/$childName" else "$cleanParent/$childName"
                            if (existingPath !in currentChildPaths) {
                                staleIds.add(rowId)
                            }
                        }
                        selStmt.reset()

                        for (staleId in staleIds) {
                            delStmt.bindLong(1, staleId)
                            delStmt.step()
                            delStmt.reset()
                        }
                    }
                }
            }
        }
    }

    fun upsertDirMtimes(
        conn: SQLiteConnection,
        dirMtimes: List<Pair<String, Long>>,
        volumeId: String,
        dirPathToId: ConcurrentHashMap<String, Long>,
    ) {
        val sql = """
            INSERT INTO dirs(parent_id, volume_id, name, path, mtime)
            VALUES (?, ?, ?, ?, ?)
            ON CONFLICT(path) DO UPDATE SET
                mtime = excluded.mtime,
                volume_id = excluded.volume_id
            WHERE excluded.mtime != dirs.mtime;
        """.trimIndent()
        conn.prepare(sql).use { stmt ->
            for ((rawPath, mtime) in dirMtimes) {
                if (mtime <= 0L) continue
                val cleanPath = cleanDirPath(rawPath)
                val parentClean = dirParentPathOrNull(cleanPath)
                val parentId = if (parentClean != null) dirPathToId[parentClean] else null
                if (parentId != null) stmt.bindLong(1, parentId) else stmt.bindNull(1)
                stmt.bindText(2, volumeId)
                stmt.bindText(3, dirBaseName(cleanPath))
                stmt.bindText(4, cleanPath)
                stmt.bindLong(5, mtime)
                stmt.step()
                stmt.reset()
            }
        }
    }

    fun upsertEntries(
        conn: SQLiteConnection,
        entries: List<FileEntry>,
        inMemoryTags: ConcurrentHashMap<String, Int>,
        ensureDirId: (String, String) -> Long,
        ensureMimeId: (String) -> Long,
    ) {
        val sql = """
            INSERT INTO entries (
                dir_id, volume_id, name, name_lower, ext, size, mtime,
                is_dir, is_hidden, category_id, mime_id, is_saf, is_cloud, is_trashed,
                open_count, last_opened_at, tag_color
            ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 0, ?, 0, ?)
            ON CONFLICT(dir_id, name) DO UPDATE SET
                volume_id = excluded.volume_id,
                name_lower = excluded.name_lower,
                ext = excluded.ext,
                size = excluded.size,
                mtime = excluded.mtime,
                is_dir = excluded.is_dir,
                is_hidden = excluded.is_hidden,
                category_id = excluded.category_id,
                mime_id = excluded.mime_id,
                is_saf = excluded.is_saf,
                is_cloud = excluded.is_cloud,
                is_trashed = 0
            WHERE excluded.mtime != entries.mtime
               OR excluded.size != entries.size
               OR excluded.is_dir != entries.is_dir
               OR excluded.is_hidden != entries.is_hidden
               OR entries.is_trashed != 0;
        """.trimIndent()

        conn.prepare(sql).use { stmt ->
            for (e in entries) {
                val dirId = ensureDirId(e.parentPath, e.volumeId)
                val mimeId = ensureMimeId(e.mimeType)
                val resolvedTag = inMemoryTags[e.path] ?: e.tagColor
                stmt.bindLong(1, dirId)
                stmt.bindText(2, e.volumeId)
                stmt.bindText(3, e.name)
                stmt.bindText(4, e.name.lowercase(Locale.ROOT))
                stmt.bindText(5, e.extension)
                stmt.bindLong(6, e.sizeBytes)
                stmt.bindLong(7, e.modifiedAtMillis)
                stmt.bindLong(8, if (e.isDirectory) 1L else 0L)
                stmt.bindLong(9, if (e.isHidden) 1L else 0L)
                stmt.bindLong(10, categoryToId(e.category).toLong())
                stmt.bindLong(11, mimeId)
                stmt.bindLong(12, if (e.isSafUri) 1L else 0L)
                stmt.bindLong(13, if (e.isCloudOnly) 1L else 0L)
                stmt.bindLong(14, e.openCount.toLong())
                stmt.bindLong(15, resolvedTag.toLong())
                stmt.step()
                stmt.reset()
            }
        }
    }

    fun recordOpenStat(
        conn: SQLiteConnection,
        path: String,
        timestampMillis: Long,
        dirPathToId: ConcurrentHashMap<String, Long>,
    ) {
        val clean = cleanDirPath(path)
        val (parentPath, entryName) = splitEntryPath(clean)
        conn.execSQL("BEGIN IMMEDIATE;")
        try {
            conn.prepare(
                """
                INSERT INTO open_stats(path, open_count, last_opened_at)
                VALUES (?, 1, ?)
                ON CONFLICT(path) DO UPDATE SET
                    open_count = open_count + 1,
                    last_opened_at = excluded.last_opened_at;
                """.trimIndent()
            ).use { stmt ->
                stmt.bindText(1, clean)
                stmt.bindLong(2, timestampMillis)
                stmt.step()
            }
            val dirId = dirPathToId[parentPath]
                ?: conn.prepare("SELECT id FROM dirs WHERE path = ?;").use { stmt ->
                    stmt.bindText(1, parentPath)
                    if (stmt.step()) stmt.getLong(0) else null
                }
            if (dirId != null) {
                conn.prepare(
                    "UPDATE entries SET open_count = open_count + 1, last_opened_at = ? WHERE dir_id = ? AND name = ?;"
                ).use { stmt ->
                    stmt.bindLong(1, timestampMillis)
                    stmt.bindLong(2, dirId)
                    stmt.bindText(3, entryName)
                    stmt.step()
                }
            }
            conn.execSQL("COMMIT;")
        } catch (t: Throwable) {
            runCatching { conn.execSQL("ROLLBACK;") }
            throw t
        }
    }

    fun setFileTag(
        conn: SQLiteConnection,
        path: String,
        tagColor: Int,
        dirPathToId: ConcurrentHashMap<String, Long>,
        inMemoryTags: ConcurrentHashMap<String, Int>,
    ) {
        val now = System.currentTimeMillis()
        val (parentPath, entryName) = splitEntryPath(path)
        conn.execSQL("BEGIN IMMEDIATE;")
        try {
            val dirId = dirPathToId[parentPath]
                ?: conn.prepare("SELECT id FROM dirs WHERE path = ?;").use { stmt ->
                    stmt.bindText(1, parentPath)
                    if (stmt.step()) stmt.getLong(0) else null
                }
            if (tagColor <= 0) {
                inMemoryTags.remove(path)
                conn.prepare("DELETE FROM file_tags WHERE path = ?;").use { stmt ->
                    stmt.bindText(1, path)
                    stmt.step()
                }
                if (dirId != null) {
                    conn.prepare("UPDATE entries SET tag_color = 0 WHERE dir_id = ? AND name = ?;").use { stmt ->
                        stmt.bindLong(1, dirId)
                        stmt.bindText(2, entryName)
                        stmt.step()
                    }
                }
            } else {
                inMemoryTags[path] = tagColor
                conn.prepare(
                    """
                    INSERT INTO file_tags(path, tag_color, updated_at)
                    VALUES (?, ?, ?)
                    ON CONFLICT(path) DO UPDATE SET
                        tag_color = excluded.tag_color,
                        updated_at = excluded.updated_at;
                    """.trimIndent()
                ).use { stmt ->
                    stmt.bindText(1, path)
                    stmt.bindLong(2, tagColor.toLong())
                    stmt.bindLong(3, now)
                    stmt.step()
                }
                if (dirId != null) {
                    conn.prepare("UPDATE entries SET tag_color = ? WHERE dir_id = ? AND name = ?;").use { stmt ->
                        stmt.bindLong(1, tagColor.toLong())
                        stmt.bindLong(2, dirId)
                        stmt.bindText(3, entryName)
                        stmt.step()
                    }
                }
            }
            conn.execSQL("COMMIT;")
        } catch (t: Throwable) {
            runCatching { conn.execSQL("ROLLBACK;") }
            throw t
        }
    }
}
