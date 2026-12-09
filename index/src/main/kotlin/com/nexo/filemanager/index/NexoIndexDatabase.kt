package com.nexo.filemanager.index

import androidx.sqlite.SQLiteConnection
import androidx.sqlite.SQLiteDriver
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.execSQL
import com.nexo.filemanager.core.model.FileCategory
import com.nexo.filemanager.core.model.FileEntry
import com.nexo.filemanager.core.model.FolderPreference
import com.nexo.filemanager.core.model.SortDirection
import com.nexo.filemanager.core.model.SortField
import com.nexo.filemanager.core.model.SortSpec
import com.nexo.filemanager.core.model.TrashEntry
import com.nexo.filemanager.core.model.ViewMode
import com.nexo.filemanager.core.search.EntryKindFilter
import com.nexo.filemanager.core.search.ParsedSearchQuery
import com.nexo.filemanager.core.search.SearchScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.Closeable

/**
 * Bundled SQLite FTS5 + B-tree index database guaranteeing consistent FTS5 trigram search
 * across Android 8.0+ (minSdk 26) without relying on OEM system SQLite builds.
 */
class NexoIndexDatabase(
    private val dbPath: String,
    private val driver: SQLiteDriver = BundledSQLiteDriver(),
) : Closeable {
    private val dbMutex = Mutex()
    private val connection: SQLiteConnection = driver.open(dbPath)
    private var fts5Available: Boolean = true

    init {
        initializeSchema()
    }

    private fun initializeSchema() {
        connection.execSQL("PRAGMA journal_mode=WAL;")
        connection.execSQL("PRAGMA synchronous=NORMAL;")
        connection.execSQL("PRAGMA temp_store=MEMORY;")
        connection.execSQL("PRAGMA cache_size=-16384;")

        connection.execSQL(
            """
            CREATE TABLE IF NOT EXISTS volumes (
                id TEXT PRIMARY KEY,
                name TEXT NOT NULL,
                root_path TEXT NOT NULL,
                type TEXT NOT NULL,
                last_scanned_at INTEGER NOT NULL DEFAULT 0,
                status TEXT NOT NULL DEFAULT 'ready'
            );
            """.trimIndent()
        )

        connection.execSQL(
            """
            CREATE TABLE IF NOT EXISTS entries (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                volume_id TEXT NOT NULL,
                parent_path TEXT NOT NULL,
                name TEXT NOT NULL,
                path TEXT UNIQUE NOT NULL,
                ext TEXT NOT NULL DEFAULT '',
                size INTEGER NOT NULL DEFAULT 0,
                mtime INTEGER NOT NULL DEFAULT 0,
                is_dir INTEGER NOT NULL DEFAULT 0,
                is_hidden INTEGER NOT NULL DEFAULT 0,
                category TEXT NOT NULL,
                mime_type TEXT NOT NULL,
                is_saf INTEGER NOT NULL DEFAULT 0,
                is_cloud INTEGER NOT NULL DEFAULT 0,
                is_trashed INTEGER NOT NULL DEFAULT 0
            );
            """.trimIndent()
        )

        connection.execSQL("CREATE INDEX IF NOT EXISTS idx_entries_parent ON entries(parent_path, is_trashed, is_dir, name);")
        connection.execSQL("CREATE INDEX IF NOT EXISTS idx_entries_cat ON entries(category, mtime DESC);")
        connection.execSQL("CREATE INDEX IF NOT EXISTS idx_entries_mtime ON entries(mtime DESC);")
        connection.execSQL("CREATE INDEX IF NOT EXISTS idx_entries_size ON entries(size DESC);")

        fts5Available = runCatching {
            connection.execSQL(
                """
                CREATE VIRTUAL TABLE IF NOT EXISTS entries_fts USING fts5(
                    name,
                    path,
                    content='entries',
                    content_rowid='id',
                    tokenize='trigram'
                );
                """.trimIndent()
            )
            true
        }.getOrElse {
            runCatching {
                connection.execSQL(
                    """
                    CREATE VIRTUAL TABLE IF NOT EXISTS entries_fts USING fts5(
                        name,
                        path,
                        content='entries',
                        content_rowid='id',
                        tokenize='unicode61 remove_diacritics 2'
                    );
                    """.trimIndent()
                )
                true
            }.getOrDefault(false)
        }

        if (fts5Available) {
            connection.execSQL(
                """
                CREATE TRIGGER IF NOT EXISTS entries_ai AFTER INSERT ON entries BEGIN
                    INSERT INTO entries_fts(rowid, name, path) VALUES (new.id, new.name, new.path);
                END;
                """.trimIndent()
            )
            connection.execSQL(
                """
                CREATE TRIGGER IF NOT EXISTS entries_ad AFTER DELETE ON entries BEGIN
                    INSERT INTO entries_fts(entries_fts, rowid, name, path) VALUES ('delete', old.id, old.name, old.path);
                END;
                """.trimIndent()
            )
            connection.execSQL(
                """
                CREATE TRIGGER IF NOT EXISTS entries_au AFTER UPDATE ON entries BEGIN
                    INSERT INTO entries_fts(entries_fts, rowid, name, path) VALUES ('delete', old.id, old.name, old.path);
                    INSERT INTO entries_fts(rowid, name, path) VALUES (new.id, new.name, new.path);
                END;
                """.trimIndent()
            )
        }

        connection.execSQL(
            """
            CREATE TABLE IF NOT EXISTS index_state (
                key TEXT PRIMARY KEY,
                value TEXT NOT NULL
            );
            """.trimIndent()
        )

        connection.execSQL(
            """
            CREATE TABLE IF NOT EXISTS open_stats (
                path TEXT PRIMARY KEY,
                open_count INTEGER NOT NULL DEFAULT 1,
                last_opened_at INTEGER NOT NULL
            );
            """.trimIndent()
        )

        connection.execSQL(
            """
            CREATE TABLE IF NOT EXISTS folder_prefs (
                path TEXT PRIMARY KEY,
                view_mode TEXT NOT NULL,
                sort_field TEXT NOT NULL,
                sort_dir TEXT NOT NULL,
                show_hidden INTEGER NOT NULL DEFAULT 0
            );
            """.trimIndent()
        )

        connection.execSQL(
            """
            CREATE TABLE IF NOT EXISTS ops_journal (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                op_type TEXT NOT NULL,
                source_paths TEXT NOT NULL,
                dest_path TEXT,
                status TEXT NOT NULL,
                created_at INTEGER NOT NULL
            );
            """.trimIndent()
        )

        connection.execSQL(
            """
            CREATE TABLE IF NOT EXISTS trash (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                original_path TEXT NOT NULL,
                trash_path TEXT NOT NULL,
                name TEXT NOT NULL,
                size INTEGER NOT NULL DEFAULT 0,
                deleted_at INTEGER NOT NULL,
                is_dir INTEGER NOT NULL DEFAULT 0
            );
            """.trimIndent()
        )

        connection.execSQL(
            """
            CREATE TABLE IF NOT EXISTS excluded_paths (
                path TEXT PRIMARY KEY
            );
            """.trimIndent()
        )

        connection.execSQL(
            """
            CREATE TABLE IF NOT EXISTS pinned_folders (
                path TEXT PRIMARY KEY,
                label TEXT NOT NULL,
                pinned_at INTEGER NOT NULL
            );
            """.trimIndent()
        )

        connection.execSQL(
            """
            CREATE TABLE IF NOT EXISTS search_history (
                query TEXT PRIMARY KEY,
                searched_at INTEGER NOT NULL
            );
            """.trimIndent()
        )
    }

    suspend fun replaceDirectoryEntries(parentPath: String, entries: List<FileEntry>) = dbMutex.withLock {
        connection.execSQL("BEGIN IMMEDIATE;")
        try {
            connection.prepare("DELETE FROM entries WHERE parent_path = ? AND is_trashed = 0;").use { del ->
                del.bindText(1, parentPath)
                del.step()
            }
            upsertEntriesInternal(entries)
            connection.execSQL("COMMIT;")
        } catch (t: Throwable) {
            runCatching { connection.execSQL("ROLLBACK;") }
            throw t
        }
    }

    suspend fun upsertEntriesBatch(entries: List<FileEntry>) = dbMutex.withLock {
        if (entries.isEmpty()) return@withLock
        connection.execSQL("BEGIN IMMEDIATE;")
        try {
            upsertEntriesInternal(entries)
            connection.execSQL("COMMIT;")
        } catch (t: Throwable) {
            runCatching { connection.execSQL("ROLLBACK;") }
            throw t
        }
    }

    private fun upsertEntriesInternal(entries: List<FileEntry>) {
        val sql = """
            INSERT INTO entries (
                volume_id, parent_path, name, path, ext, size, mtime,
                is_dir, is_hidden, category, mime_type, is_saf, is_cloud, is_trashed
            ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 0)
            ON CONFLICT(path) DO UPDATE SET
                volume_id = excluded.volume_id,
                parent_path = excluded.parent_path,
                name = excluded.name,
                ext = excluded.ext,
                size = excluded.size,
                mtime = excluded.mtime,
                is_dir = excluded.is_dir,
                is_hidden = excluded.is_hidden,
                category = excluded.category,
                mime_type = excluded.mime_type,
                is_saf = excluded.is_saf,
                is_cloud = excluded.is_cloud,
                is_trashed = 0;
        """.trimIndent()

        connection.prepare(sql).use { stmt ->
            for (e in entries) {
                stmt.bindText(1, e.volumeId)
                stmt.bindText(2, e.parentPath)
                stmt.bindText(3, e.name)
                stmt.bindText(4, e.path)
                stmt.bindText(5, e.extension)
                stmt.bindLong(6, e.sizeBytes)
                stmt.bindLong(7, e.modifiedAtMillis)
                stmt.bindLong(8, if (e.isDirectory) 1L else 0L)
                stmt.bindLong(9, if (e.isHidden) 1L else 0L)
                stmt.bindText(10, e.category.name)
                stmt.bindText(11, e.mimeType)
                stmt.bindLong(12, if (e.isSafUri) 1L else 0L)
                stmt.bindLong(13, if (e.isCloudOnly) 1L else 0L)
                stmt.step()
                stmt.reset()
            }
        }
    }

    suspend fun queryDirectoryPaginated(
        parentPath: String,
        sortSpec: SortSpec,
        showHidden: Boolean,
        limit: Int = 500,
        offset: Int = 0,
    ): List<FileEntry> = dbMutex.withLock {
        val hiddenClause = if (showHidden) "" else "AND e.is_hidden = 0"
        val foldersOrder = if (sortSpec.foldersFirst) "e.is_dir DESC," else ""
        val dir = if (sortSpec.direction == SortDirection.ASC) "ASC" else "DESC"
        val fieldOrder = when (sortSpec.primary) {
            SortField.NAME -> "e.name COLLATE NOCASE $dir"
            SortField.SIZE -> "e.size $dir, e.name COLLATE NOCASE ASC"
            SortField.MODIFIED -> "e.mtime $dir, e.name COLLATE NOCASE ASC"
            SortField.TYPE -> "e.ext $dir, e.name COLLATE NOCASE ASC"
            SortField.FREQUENCY -> "COALESCE(o.open_count, 0) $dir, e.name COLLATE NOCASE ASC"
        }

        val sql = """
            SELECT e.id, e.volume_id, e.parent_path, e.name, e.path, e.ext, e.size, e.mtime,
                   e.is_dir, e.is_hidden, e.category, e.mime_type, e.is_saf, e.is_cloud,
                   COALESCE(o.open_count, 0) AS open_count
            FROM entries e
            LEFT JOIN open_stats o ON o.path = e.path
            WHERE e.parent_path = ? AND e.is_trashed = 0 $hiddenClause
            ORDER BY $foldersOrder $fieldOrder
            LIMIT ? OFFSET ?;
        """.trimIndent()

        val result = mutableListOf<FileEntry>()
        connection.prepare(sql).use { stmt ->
            stmt.bindText(1, parentPath)
            stmt.bindLong(2, limit.toLong())
            stmt.bindLong(3, offset.toLong())
            while (stmt.step()) {
                result.add(readEntryRow(stmt))
            }
        }
        result
    }

    suspend fun queryByCategory(
        category: FileCategory,
        limit: Int = 300,
    ): List<FileEntry> = dbMutex.withLock {
        val sql = """
            SELECT e.id, e.volume_id, e.parent_path, e.name, e.path, e.ext, e.size, e.mtime,
                   e.is_dir, e.is_hidden, e.category, e.mime_type, e.is_saf, e.is_cloud,
                   COALESCE(o.open_count, 0) AS open_count
            FROM entries e
            LEFT JOIN open_stats o ON o.path = e.path
            WHERE e.category = ? AND e.is_trashed = 0 AND e.is_hidden = 0
            ORDER BY e.mtime DESC
            LIMIT ?;
        """.trimIndent()
        val result = mutableListOf<FileEntry>()
        connection.prepare(sql).use { stmt ->
            stmt.bindText(1, category.name)
            stmt.bindLong(2, limit.toLong())
            while (stmt.step()) {
                result.add(readEntryRow(stmt))
            }
        }
        result
    }

    suspend fun queryRecentFiles(limit: Int = 20): List<FileEntry> = dbMutex.withLock {
        val sql = """
            SELECT e.id, e.volume_id, e.parent_path, e.name, e.path, e.ext, e.size, e.mtime,
                   e.is_dir, e.is_hidden, e.category, e.mime_type, e.is_saf, e.is_cloud,
                   COALESCE(o.open_count, 0) AS open_count
            FROM entries e
            LEFT JOIN open_stats o ON o.path = e.path
            WHERE e.is_dir = 0 AND e.is_trashed = 0 AND e.is_hidden = 0
            ORDER BY e.mtime DESC
            LIMIT ?;
        """.trimIndent()
        val result = mutableListOf<FileEntry>()
        connection.prepare(sql).use { stmt ->
            stmt.bindLong(1, limit.toLong())
            while (stmt.step()) result.add(readEntryRow(stmt))
        }
        result
    }

    suspend fun queryFrequentFiles(limit: Int = 20): List<FileEntry> = dbMutex.withLock {
        val sql = """
            SELECT e.id, e.volume_id, e.parent_path, e.name, e.path, e.ext, e.size, e.mtime,
                   e.is_dir, e.is_hidden, e.category, e.mime_type, e.is_saf, e.is_cloud,
                   o.open_count
            FROM open_stats o
            INNER JOIN entries e ON e.path = o.path
            WHERE e.is_trashed = 0
            ORDER BY o.open_count DESC, o.last_opened_at DESC
            LIMIT ?;
        """.trimIndent()
        val result = mutableListOf<FileEntry>()
        connection.prepare(sql).use { stmt ->
            stmt.bindLong(1, limit.toLong())
            while (stmt.step()) result.add(readEntryRow(stmt))
        }
        result
    }

    suspend fun searchEntries(
        parsed: ParsedSearchQuery,
        scope: SearchScope,
        currentFolderPath: String,
        boostFrequent: Boolean = true,
        limit: Int = 250,
    ): List<FileEntry> = dbMutex.withLock {
        val conditions = mutableListOf("e.is_trashed = 0")
        val args = mutableListOf<Any>()

        when (scope) {
            SearchScope.CURRENT_FOLDER -> {
                conditions.add("e.parent_path = ?")
                args.add(currentFolderPath)
            }
            SearchScope.CURRENT_WITH_SUBFOLDERS -> {
                conditions.add("(e.parent_path = ? OR e.parent_path LIKE ?)")
                args.add(currentFolderPath)
                args.add("${currentFolderPath.trimEnd('/')}/%")
            }
            SearchScope.ALL_DEVICE -> Unit
        }

        if (parsed.categoryFilters.isNotEmpty()) {
            val placeholders = parsed.categoryFilters.joinToString(",") { "?" }
            conditions.add("e.category IN ($placeholders)")
            parsed.categoryFilters.forEach { args.add(it.name) }
        }

        if (parsed.extensions.isNotEmpty()) {
            val placeholders = parsed.extensions.joinToString(",") { "?" }
            conditions.add("e.ext IN ($placeholders)")
            parsed.extensions.forEach { args.add(it.lowercase()) }
        }

        when (parsed.kindFilter) {
            EntryKindFilter.FILE_ONLY -> conditions.add("e.is_dir = 0")
            EntryKindFilter.FOLDER_ONLY -> conditions.add("e.is_dir = 1")
            EntryKindFilter.ANY -> Unit
        }

        parsed.sizeRange?.let { sr ->
            conditions.add("e.size BETWEEN ? AND ?")
            args.add(sr.minBytes)
            args.add(sr.maxBytes)
        }

        parsed.dateRange?.let { dr ->
            conditions.add("e.mtime BETWEEN ? AND ?")
            args.add(dr.startMillis)
            args.add(dr.endMillis)
        }

        parsed.folderPathFragment?.let { frag ->
            conditions.add("e.parent_path LIKE ?")
            args.add("%$frag%")
        }

        val useFts = fts5Available && parsed.textTerms.any { it.length >= 3 }
        val joinFts = if (useFts) {
            val matchTerms = parsed.textTerms.filter { it.length >= 3 }
                .joinToString(" AND ") { "\"${it.replace("\"", "")}\"" }
            conditions.add("entries_fts MATCH ?")
            args.add(matchTerms)
            "INNER JOIN entries_fts ON entries_fts.rowid = e.id"
        } else {
            parsed.textTerms.forEach { term ->
                conditions.add("(e.name LIKE ? OR e.path LIKE ?)")
                args.add("%$term%")
                args.add("%$term%")
            }
            ""
        }

        val orderBy = when {
            parsed.isFilterOnly -> "e.mtime DESC"
            boostFrequent -> "COALESCE(o.open_count, 0) DESC, e.is_dir DESC, e.mtime DESC"
            else -> "e.is_dir DESC, e.name COLLATE NOCASE ASC"
        }

        val sql = """
            SELECT e.id, e.volume_id, e.parent_path, e.name, e.path, e.ext, e.size, e.mtime,
                   e.is_dir, e.is_hidden, e.category, e.mime_type, e.is_saf, e.is_cloud,
                   COALESCE(o.open_count, 0) AS open_count
            FROM entries e
            $joinFts
            LEFT JOIN open_stats o ON o.path = e.path
            WHERE ${conditions.joinToString(" AND ")}
            ORDER BY $orderBy
            LIMIT ?;
        """.trimIndent()
        args.add(limit.toLong())

        val result = mutableListOf<FileEntry>()
        connection.prepare(sql).use { stmt ->
            args.forEachIndexed { idx, arg ->
                val bindIdx = idx + 1
                when (arg) {
                    is Long -> stmt.bindLong(bindIdx, arg)
                    is Int -> stmt.bindLong(bindIdx, arg.toLong())
                    else -> stmt.bindText(bindIdx, arg.toString())
                }
            }
            while (stmt.step()) {
                result.add(readEntryRow(stmt))
            }
        }
        result
    }

    suspend fun recordOpenStat(path: String, timestampMillis: Long = System.currentTimeMillis()) = dbMutex.withLock {
        connection.prepare(
            """
            INSERT INTO open_stats(path, open_count, last_opened_at)
            VALUES (?, 1, ?)
            ON CONFLICT(path) DO UPDATE SET
                open_count = open_count + 1,
                last_opened_at = excluded.last_opened_at;
            """.trimIndent()
        ).use { stmt ->
            stmt.bindText(1, path)
            stmt.bindLong(2, timestampMillis)
            stmt.step()
        }
    }

    suspend fun saveFolderPreference(pref: FolderPreference) = dbMutex.withLock {
        connection.prepare(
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

    suspend fun getFolderPreference(path: String): FolderPreference? = dbMutex.withLock {
        connection.prepare(
            "SELECT view_mode, sort_field, sort_dir, show_hidden FROM folder_prefs WHERE path = ?;"
        ).use { stmt ->
            stmt.bindText(1, path)
            if (!stmt.step()) return@withLock null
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

    suspend fun countTotalIndexedEntries(): Long = dbMutex.withLock {
        connection.prepare("SELECT COUNT(*) FROM entries WHERE is_trashed = 0;").use { stmt ->
            if (stmt.step()) stmt.getLong(0) else 0L
        }
    }

    suspend fun saveIndexCheckpoint(key: String, value: String) = dbMutex.withLock {
        connection.prepare(
            "INSERT INTO index_state(key, value) VALUES (?, ?) ON CONFLICT(key) DO UPDATE SET value = excluded.value;"
        ).use { stmt ->
            stmt.bindText(1, key)
            stmt.bindText(2, value)
            stmt.step()
        }
    }

    suspend fun getIndexCheckpoint(key: String): String? = dbMutex.withLock {
        connection.prepare("SELECT value FROM index_state WHERE key = ?;").use { stmt ->
            stmt.bindText(1, key)
            if (stmt.step()) stmt.getText(0) else null
        }
    }

    suspend fun addSearchHistory(query: String) = dbMutex.withLock {
        if (query.isBlank()) return@withLock
        connection.prepare(
            "INSERT INTO search_history(query, searched_at) VALUES (?, ?) ON CONFLICT(query) DO UPDATE SET searched_at = excluded.searched_at;"
        ).use { stmt ->
            stmt.bindText(1, query.trim())
            stmt.bindLong(2, System.currentTimeMillis())
            stmt.step()
        }
    }

    suspend fun getSearchHistory(limit: Int = 12): List<String> = dbMutex.withLock {
        val list = mutableListOf<String>()
        connection.prepare("SELECT query FROM search_history ORDER BY searched_at DESC LIMIT ?;").use { stmt ->
            stmt.bindLong(1, limit.toLong())
            while (stmt.step()) list.add(stmt.getText(0))
        }
        list
    }

    suspend fun clearSearchHistory() = dbMutex.withLock {
        connection.execSQL("DELETE FROM search_history;")
    }

    suspend fun insertTrashEntry(
        originalPath: String,
        trashPath: String,
        name: String,
        size: Long,
        isDir: Boolean,
    ) = dbMutex.withLock {
        connection.prepare(
            "INSERT INTO trash(original_path, trash_path, name, size, deleted_at, is_dir) VALUES (?, ?, ?, ?, ?, ?);"
        ).use { stmt ->
            stmt.bindText(1, originalPath)
            stmt.bindText(2, trashPath)
            stmt.bindText(3, name)
            stmt.bindLong(4, size)
            stmt.bindLong(5, System.currentTimeMillis())
            stmt.bindLong(6, if (isDir) 1L else 0L)
            stmt.step()
        }
    }

    suspend fun getTrashEntries(): List<TrashEntry> = dbMutex.withLock {
        val list = mutableListOf<TrashEntry>()
        connection.prepare(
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
        list
    }

    suspend fun deleteTrashRow(id: Long) = dbMutex.withLock {
        connection.prepare("DELETE FROM trash WHERE id = ?;").use { stmt ->
            stmt.bindLong(1, id)
            stmt.step()
        }
    }

    suspend fun getPinnedFolders(): List<Pair<String, String>> = dbMutex.withLock {
        val list = mutableListOf<Pair<String, String>>()
        connection.prepare("SELECT path, label FROM pinned_folders ORDER BY pinned_at DESC;").use { stmt ->
            while (stmt.step()) list.add(stmt.getText(0) to stmt.getText(1))
        }
        list
    }

    suspend fun togglePinFolder(path: String, label: String): Boolean = dbMutex.withLock {
        val exists = connection.prepare("SELECT 1 FROM pinned_folders WHERE path = ?;").use { stmt ->
            stmt.bindText(1, path)
            stmt.step()
        }
        if (exists) {
            connection.prepare("DELETE FROM pinned_folders WHERE path = ?;").use { stmt ->
                stmt.bindText(1, path)
                stmt.step()
            }
            false
        } else {
            connection.prepare("INSERT INTO pinned_folders(path, label, pinned_at) VALUES (?, ?, ?);").use { stmt ->
                stmt.bindText(1, path)
                stmt.bindText(2, label)
                stmt.bindLong(3, System.currentTimeMillis())
                stmt.step()
            }
            true
        }
    }

    suspend fun getExcludedPaths(): List<String> = dbMutex.withLock {
        val list = mutableListOf<String>()
        connection.prepare("SELECT path FROM excluded_paths ORDER BY path ASC;").use { stmt ->
            while (stmt.step()) list.add(stmt.getText(0))
        }
        list
    }

    suspend fun addExcludedPath(path: String) = dbMutex.withLock {
        connection.prepare("INSERT OR IGNORE INTO excluded_paths(path) VALUES (?);").use { stmt ->
            stmt.bindText(1, path)
            stmt.step()
        }
    }

    suspend fun removeExcludedPath(path: String) = dbMutex.withLock {
        connection.prepare("DELETE FROM excluded_paths WHERE path = ?;").use { stmt ->
            stmt.bindText(1, path)
            stmt.step()
        }
    }

    suspend fun clearAllIndexData() = dbMutex.withLock {
        connection.execSQL("DELETE FROM entries;")
        if (fts5Available) {
            runCatching { connection.execSQL("INSERT INTO entries_fts(entries_fts) VALUES('rebuild');") }
        }
        connection.execSQL("DELETE FROM index_state;")
        connection.execSQL("DELETE FROM open_stats;")
        connection.execSQL("DELETE FROM search_history;")
    }

    private fun readEntryRow(stmt: androidx.sqlite.SQLiteStatement): FileEntry {
        return FileEntry(
            id = stmt.getLong(0),
            volumeId = stmt.getText(1),
            parentPath = stmt.getText(2),
            name = stmt.getText(3),
            path = stmt.getText(4),
            extension = stmt.getText(5),
            sizeBytes = stmt.getLong(6),
            modifiedAtMillis = stmt.getLong(7),
            isDirectory = stmt.getLong(8) != 0L,
            isHidden = stmt.getLong(9) != 0L,
            category = runCatching { FileCategory.valueOf(stmt.getText(10)) }.getOrDefault(FileCategory.OTHER),
            mimeType = stmt.getText(11),
            isSafUri = stmt.getLong(12) != 0L,
            isCloudOnly = stmt.getLong(13) != 0L,
            openCount = stmt.getLong(14).toInt(),
        )
    }

    override fun close() {
        runCatching { connection.close() }
    }
}
