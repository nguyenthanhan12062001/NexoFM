package com.nexo.filemanager.index

import androidx.sqlite.SQLiteConnection
import androidx.sqlite.execSQL
import com.nexo.filemanager.core.model.FileCategory
import com.nexo.filemanager.core.model.FileEntry
import com.nexo.filemanager.core.model.FolderPreference
import com.nexo.filemanager.core.model.FolderUsageNode
import com.nexo.filemanager.core.model.HomeCategorySummary
import com.nexo.filemanager.core.model.SortDirection
import com.nexo.filemanager.core.model.SortField
import com.nexo.filemanager.core.model.SortSpec
import com.nexo.filemanager.core.model.StorageAnalysisSnapshot
import com.nexo.filemanager.core.model.TrashEntry
import com.nexo.filemanager.core.model.ViewMode

internal object NexoIndexMaintenanceDao {

    fun saveFolderPreference(conn: SQLiteConnection, pref: FolderPreference) {
        conn.prepare(
            """
            INSERT INTO folder_prefs(path, view_mode, sort_field, sort_dir, show_hidden)
            VALUES (?, ?, ?, ?, ?)
            ON CONFLICT(path) DO UPDATE SET
                view_mode = excluded.view_mode,
                sort_field = excluded.sort_field,
                sort_dir = excluded.sort_dir,
                show_hidden = excluded.show_hidden;
            """.trimIndent()
        ).use { stmt ->
            stmt.bindText(1, pref.path)
            stmt.bindText(2, pref.viewMode.name)
            stmt.bindText(3, pref.sortSpec.primary.name)
            stmt.bindText(4, pref.sortSpec.direction.name)
            stmt.bindLong(5, if (pref.showHidden) 1L else 0L)
            stmt.step()
        }
    }

    fun getFolderPreference(conn: SQLiteConnection, path: String): FolderPreference? {
        return conn.prepare(
            "SELECT view_mode, sort_field, sort_dir, show_hidden FROM folder_prefs WHERE path = ?;"
        ).use { stmt ->
            stmt.bindText(1, path)
            if (!stmt.step()) return null
            FolderPreference(
                path = path,
                viewMode = runCatching { ViewMode.valueOf(stmt.getText(0)) }.getOrDefault(ViewMode.DETAILS),
                sortSpec = SortSpec(
                    primary = runCatching { SortField.valueOf(stmt.getText(1)) }.getOrDefault(SortField.NAME),
                    direction = runCatching { SortDirection.valueOf(stmt.getText(2)) }.getOrDefault(SortDirection.ASC),
                ),
                showHidden = stmt.getLong(3) != 0L,
            )
        }
    }

    fun deleteFolderPreference(conn: SQLiteConnection, path: String) {
        conn.prepare("DELETE FROM folder_prefs WHERE path = ?;").use { stmt ->
            stmt.bindText(1, path)
            stmt.step()
        }
    }

    fun queryHomeCategorySummary(conn: SQLiteConnection): HomeCategorySummary {
        val counts = HashMap<FileCategory, Int>()
        val bytes = HashMap<FileCategory, Long>()
        conn.prepare(
            """
            SELECT e.category_id, COUNT(*), COALESCE(SUM(e.size), 0)
            FROM entries e
            INNER JOIN dirs d ON d.id = e.dir_id
            WHERE e.is_trashed = 0 AND e.is_dir = 0 AND e.is_hidden = 0
              AND d.path NOT LIKE '%/.%'
            GROUP BY e.category_id;
            """.trimIndent()
        ).use { stmt ->
            while (stmt.step()) {
                val cat = NexoIndexSchemaManager.idToCategory(stmt.getLong(0).toInt())
                counts[cat] = stmt.getLong(1).toInt()
                bytes[cat] = stmt.getLong(2)
            }
        }

        var downloadsCount = 0
        var downloadsBytes = 0L
        conn.prepare(
            """
            SELECT COUNT(*), COALESCE(SUM(e.size), 0)
            FROM entries e
            INNER JOIN dirs d ON d.id = e.dir_id
            WHERE e.is_trashed = 0 AND e.is_dir = 0 AND e.is_hidden = 0
              AND (LOWER(d.path) LIKE '%/download' OR LOWER(d.path) LIKE '%/downloads'
                   OR LOWER(d.path) LIKE '%/download/%' OR LOWER(d.path) LIKE '%/downloads/%');
            """.trimIndent()
        ).use { stmt ->
            if (stmt.step()) {
                downloadsCount = stmt.getLong(0).toInt()
                downloadsBytes = stmt.getLong(1)
            }
        }

        var taggedCount = 0
        var taggedBytes = 0L
        conn.prepare(
            """
            SELECT COUNT(*), COALESCE(SUM(CASE WHEN e.is_dir = 0 THEN e.size ELSE 0 END), 0)
            FROM entries e
            WHERE e.is_trashed = 0 AND e.tag_color > 0;
            """.trimIndent()
        ).use { stmt ->
            if (stmt.step()) {
                taggedCount = stmt.getLong(0).toInt()
                taggedBytes = stmt.getLong(1)
            }
        }

        return HomeCategorySummary(
            imagesCount = counts[FileCategory.IMAGES] ?: 0,
            imagesBytes = bytes[FileCategory.IMAGES] ?: 0L,
            videosCount = counts[FileCategory.VIDEOS] ?: 0,
            videosBytes = bytes[FileCategory.VIDEOS] ?: 0L,
            audioCount = counts[FileCategory.AUDIO] ?: 0,
            audioBytes = bytes[FileCategory.AUDIO] ?: 0L,
            documentsCount = counts[FileCategory.DOCUMENTS] ?: 0,
            documentsBytes = bytes[FileCategory.DOCUMENTS] ?: 0L,
            downloadsCount = downloadsCount,
            downloadsBytes = downloadsBytes,
            apkCount = counts[FileCategory.APK] ?: 0,
            apkBytes = bytes[FileCategory.APK] ?: 0L,
            archivesCount = counts[FileCategory.ARCHIVES] ?: 0,
            archivesBytes = bytes[FileCategory.ARCHIVES] ?: 0L,
            taggedCount = taggedCount,
            taggedBytes = taggedBytes,
        )
    }

    fun addSearchHistory(conn: SQLiteConnection, query: String) {
        if (query.isBlank()) return
        conn.prepare(
            "INSERT INTO search_history(query, searched_at) VALUES (?, ?) ON CONFLICT(query) DO UPDATE SET searched_at = excluded.searched_at;"
        ).use { stmt ->
            stmt.bindText(1, query.trim())
            stmt.bindLong(2, System.currentTimeMillis())
            stmt.step()
        }
        runCatching {
            conn.execSQL(
                "DELETE FROM search_history WHERE query NOT IN (SELECT query FROM search_history ORDER BY searched_at DESC LIMIT 50);"
            )
        }
    }

    fun getSearchHistory(conn: SQLiteConnection, limit: Int): List<String> {
        val list = mutableListOf<String>()
        conn.prepare("SELECT query FROM search_history ORDER BY searched_at DESC LIMIT ?;").use { stmt ->
            stmt.bindLong(1, limit.toLong())
            while (stmt.step()) list.add(stmt.getText(0))
        }
        return list
    }

    fun insertTrashEntries(conn: SQLiteConnection, rows: List<NexoIndexDatabase.TrashInsertRow>) {
        if (rows.isEmpty()) return
        conn.execSQL("BEGIN IMMEDIATE;")
        try {
            conn.prepare(
                "INSERT INTO trash(original_path, trash_path, name, size, deleted_at, is_dir) VALUES (?, ?, ?, ?, ?, ?);"
            ).use { stmt ->
                for (row in rows) {
                    stmt.reset()
                    stmt.bindText(1, row.originalPath)
                    stmt.bindText(2, row.trashPath)
                    stmt.bindText(3, row.name)
                    stmt.bindLong(4, row.size)
                    stmt.bindLong(5, row.deletedAtMillis)
                    stmt.bindLong(6, if (row.isDir) 1L else 0L)
                    stmt.step()
                }
            }
            conn.execSQL("COMMIT;")
        } catch (t: Throwable) {
            runCatching { conn.execSQL("ROLLBACK;") }
            throw t
        }
    }

    fun getTrashEntries(conn: SQLiteConnection): List<TrashEntry> {
        val list = mutableListOf<TrashEntry>()
        conn.prepare(
            "SELECT id, original_path, trash_path, name, size, deleted_at, is_dir FROM trash ORDER BY deleted_at DESC;"
        ).use { stmt ->
            while (stmt.step()) {
                list.add(
                    TrashEntry(
                        id = stmt.getLong(0),
                        originalPath = stmt.getText(1),
                        trashPath = stmt.getText(2),
                        name = stmt.getText(3),
                        sizeBytes = stmt.getLong(4),
                        deletedAtMillis = stmt.getLong(5),
                        isDirectory = stmt.getLong(6) != 0L,
                    )
                )
            }
        }
        return list
    }

    fun getExpiredTrashEntries(conn: SQLiteConnection, cutoffMillis: Long): List<TrashEntry> {
        val expired = mutableListOf<TrashEntry>()
        conn.prepare(
            "SELECT id, original_path, trash_path, name, size, deleted_at, is_dir FROM trash WHERE deleted_at < ?;"
        ).use { stmt ->
            stmt.bindLong(1, cutoffMillis)
            while (stmt.step()) {
                expired.add(
                    TrashEntry(
                        id = stmt.getLong(0),
                        originalPath = stmt.getText(1),
                        trashPath = stmt.getText(2),
                        name = stmt.getText(3),
                        sizeBytes = stmt.getLong(4),
                        deletedAtMillis = stmt.getLong(5),
                        isDirectory = stmt.getLong(6) != 0L,
                    )
                )
            }
        }
        return expired
    }

    fun deleteTrashRowsByIds(conn: SQLiteConnection, ids: List<Long>) {
        if (ids.isEmpty()) return
        for (chunk in ids.chunked(200)) {
            val placeholders = chunk.joinToString(",") { "?" }
            conn.prepare("DELETE FROM trash WHERE id IN ($placeholders);").use { stmt ->
                chunk.forEachIndexed { idx, id -> stmt.bindLong(idx + 1, id) }
                stmt.step()
            }
        }
    }

    fun deleteExpiredTrash(conn: SQLiteConnection, cutoffMillis: Long): List<TrashEntry> {
        val expired = getExpiredTrashEntries(conn, cutoffMillis)
        if (expired.isNotEmpty()) {
            deleteTrashRowsByIds(conn, expired.map { it.id })
        }
        return expired
    }

    fun queryStorageAnalysisFromIndex(conn: SQLiteConnection, rootPath: String): StorageAnalysisSnapshot {
        val cleanRoot = NexoIndexSchemaManager.cleanDirPath(rootPath)
        val rootPrefix = if (cleanRoot == "/") "/" else "$cleanRoot/"
        val prefixLike = "$rootPrefix%"

        val categorySizes = LinkedHashMap<FileCategory, Long>()
        var totalScannedBytes = 0L

        conn.prepare(
            """
            SELECT e.category_id, COALESCE(SUM(e.size), 0)
            FROM entries e
            INNER JOIN dirs d ON d.id = e.dir_id
            WHERE e.is_trashed = 0 AND e.is_dir = 0 AND (d.path = ? OR d.path LIKE ?)
            GROUP BY e.category_id;
            """.trimIndent()
        ).use { stmt ->
            stmt.bindText(1, cleanRoot)
            stmt.bindText(2, prefixLike)
            while (stmt.step()) {
                val cat = NexoIndexSchemaManager.idToCategory(stmt.getLong(0).toInt())
                val bytes = stmt.getLong(1)
                if (bytes > 0L) {
                    categorySizes[cat] = bytes
                    totalScannedBytes += bytes
                }
            }
        }

        val childFolders = mutableListOf<Pair<String, String>>()
        conn.prepare(
            """
            SELECT CASE WHEN d.path = '/' THEN '/' || e.name ELSE d.path || '/' || e.name END,
                   e.name
            FROM entries e
            INNER JOIN dirs d ON d.id = e.dir_id
            WHERE e.is_trashed = 0 AND e.is_dir = 1 AND d.path = ?
            ORDER BY e.name COLLATE NOCASE ASC;
            """.trimIndent()
        ).use { stmt ->
            stmt.bindText(1, cleanRoot)
            while (stmt.step()) {
                childFolders.add(stmt.getText(0) to stmt.getText(1))
            }
        }

        val folderNodes = ArrayList<FolderUsageNode>(childFolders.size)
        for ((folderPath, folderName) in childFolders) {
            val fPrefix = "${folderPath.trimEnd('/')}/%"
            conn.prepare(
                """
                SELECT COALESCE(SUM(CASE WHEN e.is_dir = 0 THEN e.size ELSE 0 END), 0),
                       COALESCE(SUM(CASE WHEN e.is_dir = 0 THEN 1 ELSE 0 END), 0),
                       COALESCE(SUM(CASE WHEN e.is_dir = 1 THEN 1 ELSE 0 END), 0)
                FROM entries e
                INNER JOIN dirs d ON d.id = e.dir_id
                WHERE e.is_trashed = 0 AND (d.path = ? OR d.path LIKE ?);
                """.trimIndent()
            ).use { stmt ->
                stmt.bindText(1, folderPath)
                stmt.bindText(2, fPrefix)
                if (stmt.step()) {
                    val bytes = stmt.getLong(0)
                    val files = stmt.getLong(1)
                    val dirs = stmt.getLong(2)
                    val frac = if (totalScannedBytes > 0L) {
                        (bytes.toDouble() / totalScannedBytes.toDouble()).toFloat().coerceIn(0f, 1f)
                    } else 0f
                    folderNodes.add(
                        FolderUsageNode(
                            path = folderPath,
                            name = folderName,
                            totalBytes = bytes,
                            fileCount = files,
                            dirCount = dirs,
                            fraction = frac,
                        )
                    )
                }
            }
        }
        val sortedFolders = folderNodes.sortedByDescending { it.totalBytes }

        val largeFiles = mutableListOf<FileEntry>()
        conn.prepare(
            """
            SELECT e.id, e.volume_id, d.path, e.name,
                   CASE WHEN d.path = '/' THEN '/' || e.name ELSE d.path || '/' || e.name END,
                   e.ext, e.size, e.mtime, e.is_dir, e.is_hidden, e.category_id, m.mime,
                   e.is_saf, e.is_cloud, e.open_count, e.tag_color
            FROM entries e
            INNER JOIN dirs d ON d.id = e.dir_id
            INNER JOIN mime_types m ON m.id = e.mime_id
            WHERE e.is_trashed = 0 AND e.is_dir = 0
              AND e.size >= ${NexoIndexSchemaManager.PARTIAL_LARGE_FILE_BYTES}
              AND e.size >= ?
              AND (d.path = ? OR d.path LIKE ?)
            ORDER BY e.size DESC
            LIMIT 50;
            """.trimIndent()
        ).use { stmt ->
            stmt.bindLong(1, 10L * 1024L * 1024L)
            stmt.bindText(2, cleanRoot)
            stmt.bindText(3, prefixLike)
            while (stmt.step()) {
                largeFiles.add(NexoIndexSchemaManager.readEntryRow(stmt))
            }
        }

        val apkFiles = mutableListOf<FileEntry>()
        conn.prepare(
            """
            SELECT e.id, e.volume_id, d.path, e.name,
                   CASE WHEN d.path = '/' THEN '/' || e.name ELSE d.path || '/' || e.name END,
                   e.ext, e.size, e.mtime, e.is_dir, e.is_hidden, e.category_id, m.mime,
                   e.is_saf, e.is_cloud, e.open_count, e.tag_color
            FROM entries e
            INNER JOIN dirs d ON d.id = e.dir_id
            INNER JOIN mime_types m ON m.id = e.mime_id
            WHERE e.is_trashed = 0 AND e.is_dir = 0 AND e.category_id = ?
              AND (d.path = ? OR d.path LIKE ?)
            ORDER BY e.size DESC
            LIMIT 100;
            """.trimIndent()
        ).use { stmt ->
            stmt.bindLong(1, NexoIndexSchemaManager.categoryToId(FileCategory.APK).toLong())
            stmt.bindText(2, cleanRoot)
            stmt.bindText(3, prefixLike)
            while (stmt.step()) {
                apkFiles.add(NexoIndexSchemaManager.readEntryRow(stmt))
            }
        }

        return StorageAnalysisSnapshot(
            rootPath = rootPath,
            isScanning = false,
            scanProgressMessage = "",
            totalScannedBytes = totalScannedBytes,
            folderBreakdown = sortedFolders,
            duplicateGroups = emptyList(),
            largeFiles = largeFiles,
            apkFiles = apkFiles,
            emptyFolders = emptyList(),
            categorySizes = categorySizes,
        )
    }

    fun getPinnedFolders(conn: SQLiteConnection): List<Pair<String, String>> {
        val list = mutableListOf<Pair<String, String>>()
        conn.prepare("SELECT path, label FROM pinned_folders ORDER BY pinned_at DESC;").use { stmt ->
            while (stmt.step()) list.add(stmt.getText(0) to stmt.getText(1))
        }
        return list
    }

    fun togglePinFolder(conn: SQLiteConnection, path: String, label: String): Boolean {
        val exists = conn.prepare("SELECT 1 FROM pinned_folders WHERE path = ?;").use { stmt ->
            stmt.bindText(1, path)
            stmt.step()
        }
        return if (exists) {
            conn.prepare("DELETE FROM pinned_folders WHERE path = ?;").use { stmt ->
                stmt.bindText(1, path)
                stmt.step()
            }
            false
        } else {
            conn.prepare("INSERT INTO pinned_folders(path, label, pinned_at) VALUES (?, ?, ?);").use { stmt ->
                stmt.bindText(1, path)
                stmt.bindText(2, label)
                stmt.bindLong(3, System.currentTimeMillis())
                stmt.step()
            }
            true
        }
    }

    fun getExcludedPaths(conn: SQLiteConnection): List<String> {
        val list = mutableListOf<String>()
        conn.prepare("SELECT path FROM excluded_paths ORDER BY path ASC;").use { stmt ->
            while (stmt.step()) list.add(stmt.getText(0))
        }
        return list
    }
}
