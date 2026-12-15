package com.nexo.filemanager.index

import androidx.sqlite.SQLiteConnection
import androidx.sqlite.SQLiteDriver
import androidx.sqlite.SQLiteStatement
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.execSQL
import com.nexo.filemanager.core.model.FileCategory
import com.nexo.filemanager.core.model.FileEntry
import com.nexo.filemanager.core.model.FolderPreference
import com.nexo.filemanager.core.model.FolderUsageNode
import com.nexo.filemanager.core.model.SortDirection
import com.nexo.filemanager.core.model.SortField
import com.nexo.filemanager.core.model.SortSpec
import com.nexo.filemanager.core.model.StorageAnalysisSnapshot
import com.nexo.filemanager.core.model.TrashEntry
import com.nexo.filemanager.core.model.ViewMode
import com.nexo.filemanager.core.search.EntryKindFilter
import com.nexo.filemanager.core.search.ParsedSearchQuery
import com.nexo.filemanager.core.search.SearchScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.Closeable
import java.io.File
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

data class DirectoryKeysetCursor(
    val lastIsDir: Boolean,
    val lastSortText: String,
    val lastSortLong: Long,
    val lastNameLower: String,
    val lastId: Long,
)

data class FuzzyCandidateRow(
    val entry: FileEntry,
    val nameLower: String,
)

/**
 * High-throughput Bundled SQLite FTS5 + B-tree index database (Schema v3):
 * - Normalized `dirs` & `mime_types` tables with integer foreign keys (`dir_id`, `category_id`, `mime_id`)
 *   plus pre-normalized `name_lower` column for index-backed sorting and zero-alloc fuzzy scoring
 * - Covering directory browse indexes (`idx_entries_dir_nocase`, `idx_entries_dir_size`, `idx_entries_dir_mtime`)
 *   and keyset cursor pagination (`queryDirectoryKeyset`) avoiding O(N) OFFSET scans
 * - Partial large-file index (`idx_entries_large_size WHERE size >= 1MB`) for Storage Analyzer
 * - Deferred lazy initialization on IO + concurrent WAL `query_only` reader connection
 * - Automatic v1 -> v2 -> v3 migration preserving entries, dir mtimes, open stats, tags, pins, trash, and prefs
 * - Automatic corruption detection & self-healing recovery
 */
class NexoIndexDatabase(
    private val dbPath: String,
    private val driver: SQLiteDriver = BundledSQLiteDriver(),
) : Closeable {

    companion object {
        private const val SCHEMA_VERSION = 3L
        private const val PARTIAL_LARGE_FILE_BYTES = 1024L * 1024L
        private const val DEFAULT_MIME = "application/octet-stream"
    }

    private val initMutex = Mutex()
    private val dbMutex = Mutex()
    private val isMemoryDb: Boolean = dbPath == ":memory:" || dbPath.startsWith("file::memory:")
    private val readMutex: Mutex = if (isMemoryDb) dbMutex else Mutex()

    @Volatile
    private var isInitialized: Boolean = false
    private lateinit var connection: SQLiteConnection
    private lateinit var readConnection: SQLiteConnection

    private var fts5Available: Boolean = true
    private val inMemoryTags = ConcurrentHashMap<String, Int>()
    private val dirPathToId = ConcurrentHashMap<String, Long>()
    private val mimeToId = ConcurrentHashMap<String, Long>()

    @Volatile
    private var isBulkIndexingActive: Boolean = false

    private data class RescuedUserData(
        val pinnedFolders: List<Triple<String, String, Long>> = emptyList(),
        val trashEntries: List<TrashEntry> = emptyList(),
        val folderPrefs: List<FolderPreference> = emptyList(),
        val excludedPaths: List<String> = emptyList(),
        val fileTags: List<Triple<String, Int, Long>> = emptyList(),
    )

    private fun cleanDirPath(raw: String): String =
        raw.trimEnd('/').ifEmpty { "/" }

    private fun dirBaseName(cleanPath: String): String =
        if (cleanPath == "/") "/" else cleanPath.substringAfterLast('/').ifEmpty { "/" }

    private fun dirParentPathOrNull(cleanPath: String): String? {
        if (cleanPath == "/") return null
        val idx = cleanPath.lastIndexOf('/')
        return when {
            idx < 0 -> null
            idx == 0 -> "/"
            else -> cleanPath.substring(0, idx)
        }
    }

    private fun splitEntryPath(rawPath: String): Pair<String, String> {
        val clean = cleanDirPath(rawPath)
        val idx = clean.lastIndexOf('/')
        return when {
            idx < 0 -> "/" to clean
            idx == 0 -> "/" to clean.substring(1)
            else -> clean.substring(0, idx) to clean.substring(idx + 1)
        }
    }

    private fun categoryToId(category: FileCategory): Int = when (category) {
        FileCategory.FOLDERS -> 0
        FileCategory.IMAGES -> 1
        FileCategory.VIDEOS -> 2
        FileCategory.AUDIO -> 3
        FileCategory.DOCUMENTS -> 4
        FileCategory.ARCHIVES -> 5
        FileCategory.APK -> 6
        FileCategory.DOWNLOADS -> 7
        FileCategory.OTHER -> 8
    }

    private fun idToCategory(id: Int): FileCategory = when (id) {
        0 -> FileCategory.FOLDERS
        1 -> FileCategory.IMAGES
        2 -> FileCategory.VIDEOS
        3 -> FileCategory.AUDIO
        4 -> FileCategory.DOCUMENTS
        5 -> FileCategory.ARCHIVES
        6 -> FileCategory.APK
        7 -> FileCategory.DOWNLOADS
        else -> FileCategory.OTHER
    }

    private suspend fun ensureInitialized() {
        if (isInitialized) return
        initMutex.withLock {
            if (!isInitialized) {
                openAndInitializeSafely()
                isInitialized = true
            }
        }
    }

    private fun openAndInitializeSafely() {
        connection = driver.open(dbPath)
        readConnection = if (isMemoryDb) connection else driver.open(dbPath)
        try {
            initializeSchemaInternal(runIntegrityCheck = false)
        } catch (t: Throwable) {
            if (!isCorruptionError(t) && t !is IllegalStateException) {
                throw t
            }
            rebuildFreshDatabaseFileSync(preserveUserTables = true)
        }
    }

    private fun configureConnectionPragmas(conn: SQLiteConnection, readOnly: Boolean) {
        conn.execSQL("PRAGMA temp_store=MEMORY;")
        conn.execSQL("PRAGMA cache_size=-16384;")
        // Keep mmap disabled on Android multi-connection WAL databases to prevent SIGBUS/SQLITE_CORRUPT
        conn.execSQL("PRAGMA mmap_size=0;")
        conn.execSQL("PRAGMA busy_timeout=5000;")
        if (readOnly) {
            conn.execSQL("PRAGMA query_only=ON;")
        } else {
            conn.execSQL("PRAGMA journal_mode=WAL;")
            conn.execSQL("PRAGMA synchronous=NORMAL;")
            conn.execSQL("PRAGMA wal_autocheckpoint=1000;")
        }
    }

    private fun isCorruptionError(t: Throwable?): Boolean {
        var cur: Throwable? = t
        var hops = 0
        while (cur != null && hops < 8) {
            val msg = cur.message?.lowercase().orEmpty()
            val cls = cur.javaClass.simpleName.lowercase()
            if (msg.contains("malformed") ||
                msg.contains("corrupt") ||
                msg.contains("code: 11") ||
                msg.contains("sqlite_corrupt") ||
                msg.contains("not a database") ||
                cls.contains("databasecorrupt")
            ) {
                return true
            }
            cur = cur.cause
            hops++
        }
        return false
    }

    private suspend inline fun <T> withBothLocks(crossinline block: () -> T): T {
        ensureInitialized()
        return if (isMemoryDb) {
            dbMutex.withLock { block() }
        } else {
            dbMutex.withLock {
                readMutex.withLock { block() }
            }
        }
    }

    internal suspend fun <T> withExternalWrite(block: (SQLiteConnection) -> T): T =
        withWriteRecovery { conn -> block(conn) }

    internal suspend fun <T> withExternalRead(block: (SQLiteConnection) -> T): T =
        withReadRecovery { conn -> block(conn) }

    private suspend inline fun <T> withWriteRecovery(crossinline block: (SQLiteConnection) -> T): T {
        ensureInitialized()
        return dbMutex.withLock {
            try {
                block(connection)
            } catch (t: Throwable) {
                if (!isCorruptionError(t)) throw t
                if (isMemoryDb) {
                    rebuildFreshDatabaseFileSync(preserveUserTables = true)
                } else {
                    readMutex.withLock {
                        rebuildFreshDatabaseFileSync(preserveUserTables = true)
                    }
                }
                block(connection)
            }
        }
    }

    private suspend inline fun <T> withReadRecovery(crossinline block: (SQLiteConnection) -> T): T {
        ensureInitialized()
        try {
            return readMutex.withLock { block(readConnection) }
        } catch (t: Throwable) {
            if (!isCorruptionError(t)) throw t
            withBothLocks {
                rebuildFreshDatabaseFileSync(preserveUserTables = true)
            }
            return readMutex.withLock { block(readConnection) }
        }
    }

    private fun rescueUserDataBeforeRebuild(): RescuedUserData {
        val pins = runCatching {
            val list = mutableListOf<Triple<String, String, Long>>()
            connection.prepare("SELECT path, label, pinned_at FROM pinned_folders;").use { stmt ->
                while (stmt.step()) {
                    list.add(Triple(stmt.getText(0), stmt.getText(1), stmt.getLong(2)))
                }
            }
            list
        }.getOrDefault(emptyList())

        val trash = runCatching {
            val list = mutableListOf<TrashEntry>()
            connection.prepare("SELECT id, original_path, trash_path, name, size, deleted_at, is_dir FROM trash;").use { stmt ->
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
        }.getOrDefault(emptyList())

        val prefs = runCatching {
            val list = mutableListOf<FolderPreference>()
            connection.prepare("SELECT path, view_mode, sort_field, sort_dir, show_hidden FROM folder_prefs;").use { stmt ->
                while (stmt.step()) {
                    list.add(
                        FolderPreference(
                            path = stmt.getText(0),
                            viewMode = runCatching { ViewMode.valueOf(stmt.getText(1)) }.getOrDefault(ViewMode.DETAILS),
                            sortSpec = SortSpec(
                                primary = runCatching { SortField.valueOf(stmt.getText(2)) }.getOrDefault(SortField.NAME),
                                direction = runCatching { SortDirection.valueOf(stmt.getText(3)) }.getOrDefault(SortDirection.ASC),
                            ),
                            showHidden = stmt.getLong(4) != 0L,
                        )
                    )
                }
            }
            list
        }.getOrDefault(emptyList())

        val excluded = runCatching {
            val list = mutableListOf<String>()
            connection.prepare("SELECT path FROM excluded_paths;").use { stmt ->
                while (stmt.step()) {
                    list.add(stmt.getText(0))
                }
            }
            list
        }.getOrDefault(emptyList())

        val tags = runCatching {
            val list = mutableListOf<Triple<String, Int, Long>>()
            connection.prepare("SELECT path, tag_color, updated_at FROM file_tags;").use { stmt ->
                while (stmt.step()) {
                    list.add(Triple(stmt.getText(0), stmt.getLong(1).toInt(), stmt.getLong(2)))
                }
            }
            list
        }.getOrDefault(emptyList())

        return RescuedUserData(
            pinnedFolders = pins,
            trashEntries = trash,
            folderPrefs = prefs,
            excludedPaths = excluded,
            fileTags = tags,
        )
    }

    private fun restoreRescuedUserData(data: RescuedUserData) {
        if (data.pinnedFolders.isEmpty() &&
            data.trashEntries.isEmpty() &&
            data.folderPrefs.isEmpty() &&
            data.excludedPaths.isEmpty() &&
            data.fileTags.isEmpty()
        ) return

        runCatching {
            connection.execSQL("BEGIN IMMEDIATE;")
            try {
                connection.prepare("INSERT OR IGNORE INTO pinned_folders(path, label, pinned_at) VALUES (?, ?, ?);").use { stmt ->
                    for ((path, label, pinnedAt) in data.pinnedFolders) {
                        stmt.bindText(1, path)
                        stmt.bindText(2, label)
                        stmt.bindLong(3, pinnedAt)
                        stmt.step()
                        stmt.reset()
                    }
                }
                connection.prepare(
                    "INSERT INTO trash(original_path, trash_path, name, size, deleted_at, is_dir) VALUES (?, ?, ?, ?, ?, ?);"
                ).use { stmt ->
                    for (item in data.trashEntries) {
                        stmt.bindText(1, item.originalPath)
                        stmt.bindText(2, item.trashPath)
                        stmt.bindText(3, item.name)
                        stmt.bindLong(4, item.sizeBytes)
                        stmt.bindLong(5, item.deletedAtMillis)
                        stmt.bindLong(6, if (item.isDirectory) 1L else 0L)
                        stmt.step()
                        stmt.reset()
                    }
                }
                connection.prepare(
                    "INSERT OR REPLACE INTO folder_prefs(path, view_mode, sort_field, sort_dir, show_hidden) VALUES (?, ?, ?, ?, ?);"
                ).use { stmt ->
                    for (pref in data.folderPrefs) {
                        stmt.bindText(1, pref.path)
                        stmt.bindText(2, pref.viewMode.name)
                        stmt.bindText(3, pref.sortSpec.primary.name)
                        stmt.bindText(4, pref.sortSpec.direction.name)
                        stmt.bindLong(5, if (pref.showHidden) 1L else 0L)
                        stmt.step()
                        stmt.reset()
                    }
                }
                connection.prepare("INSERT OR IGNORE INTO excluded_paths(path) VALUES (?);").use { stmt ->
                    for (p in data.excludedPaths) {
                        stmt.bindText(1, p)
                        stmt.step()
                        stmt.reset()
                    }
                }
                connection.prepare(
                    "INSERT OR REPLACE INTO file_tags(path, tag_color, updated_at) VALUES (?, ?, ?);"
                ).use { stmt ->
                    for ((p, color, updatedAt) in data.fileTags) {
                        stmt.bindText(1, p)
                        stmt.bindLong(2, color.toLong())
                        stmt.bindLong(3, updatedAt)
                        stmt.step()
                        stmt.reset()
                        inMemoryTags[p] = color
                    }
                }
                connection.execSQL("COMMIT;")
            } catch (t: Throwable) {
                runCatching { connection.execSQL("ROLLBACK;") }
                throw t
            }
        }
    }

    private fun rebuildFreshDatabaseFileSync(preserveUserTables: Boolean) {
        val rescued = if (preserveUserTables) rescueUserDataBeforeRebuild() else RescuedUserData()

        if (!isMemoryDb) {
            runCatching { readConnection.close() }
        }
        runCatching { connection.close() }

        if (!isMemoryDb) {
            runCatching { File(dbPath).delete() }
            runCatching { File("$dbPath-wal").delete() }
            runCatching { File("$dbPath-shm").delete() }
            runCatching { File("$dbPath-journal").delete() }
        }

        isBulkIndexingActive = false
        dirPathToId.clear()
        mimeToId.clear()
        connection = driver.open(dbPath)
        readConnection = if (isMemoryDb) connection else driver.open(dbPath)
        initializeSchemaInternal(runIntegrityCheck = false)
        restoreRescuedUserData(rescued)
    }

    private fun tableExists(tableName: String): Boolean = runCatching {
        connection.prepare("SELECT 1 FROM sqlite_master WHERE type='table' AND name = ?;").use { stmt ->
            stmt.bindText(1, tableName)
            stmt.step()
        }
    }.getOrDefault(false)

    private fun createNormalizedCoreTables() {
        connection.execSQL(
            """
            CREATE TABLE IF NOT EXISTS dirs (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                parent_id INTEGER,
                volume_id TEXT NOT NULL,
                name TEXT NOT NULL DEFAULT '',
                path TEXT UNIQUE NOT NULL,
                mtime INTEGER NOT NULL DEFAULT 0
            );
            """.trimIndent()
        )
        connection.execSQL("CREATE INDEX IF NOT EXISTS idx_dirs_volume_mtime ON dirs(volume_id, mtime);")
        connection.execSQL("CREATE INDEX IF NOT EXISTS idx_dirs_parent_id ON dirs(parent_id);")

        connection.execSQL(
            """
            CREATE TABLE IF NOT EXISTS mime_types (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                mime TEXT UNIQUE NOT NULL
            );
            """.trimIndent()
        )
        connection.prepare("INSERT OR IGNORE INTO mime_types(mime) VALUES (?);").use { stmt ->
            stmt.bindText(1, DEFAULT_MIME)
            stmt.step()
        }

        connection.execSQL(
            """
            CREATE TABLE IF NOT EXISTS entries (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                dir_id INTEGER NOT NULL,
                volume_id TEXT NOT NULL,
                name TEXT NOT NULL,
                name_lower TEXT NOT NULL DEFAULT '',
                ext TEXT NOT NULL DEFAULT '',
                size INTEGER NOT NULL DEFAULT 0,
                mtime INTEGER NOT NULL DEFAULT 0,
                is_dir INTEGER NOT NULL DEFAULT 0,
                is_hidden INTEGER NOT NULL DEFAULT 0,
                category_id INTEGER NOT NULL DEFAULT 8,
                mime_id INTEGER NOT NULL DEFAULT 1,
                is_saf INTEGER NOT NULL DEFAULT 0,
                is_cloud INTEGER NOT NULL DEFAULT 0,
                is_trashed INTEGER NOT NULL DEFAULT 0,
                open_count INTEGER NOT NULL DEFAULT 0,
                last_opened_at INTEGER NOT NULL DEFAULT 0,
                tag_color INTEGER NOT NULL DEFAULT 0,
                UNIQUE(dir_id, name)
            );
            """.trimIndent()
        )
    }

    private fun initializeSchemaInternal(runIntegrityCheck: Boolean) {
        val isEmptyNewDb = runCatching {
            connection.prepare("SELECT COUNT(*) FROM sqlite_master WHERE type='table';").use { stmt ->
                stmt.step() && stmt.getLong(0) == 0L
            }
        }.getOrDefault(false)
        if (isEmptyNewDb && !isMemoryDb) {
            runCatching { connection.execSQL("PRAGMA auto_vacuum = INCREMENTAL;") }
        }
        configureConnectionPragmas(connection, readOnly = false)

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
            CREATE TABLE IF NOT EXISTS file_tags (
                path TEXT PRIMARY KEY,
                tag_color INTEGER NOT NULL,
                updated_at INTEGER NOT NULL
            );
            """.trimIndent()
        )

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

        var migratedFromV1 = false
        var needsV2ToV3Backfill = false
        if (tableExists("entries")) {
            val existingColumns = HashSet<String>()
            connection.prepare("PRAGMA table_info(entries);").use { stmt ->
                while (stmt.step()) {
                    existingColumns.add(stmt.getText(1))
                }
            }
            if ("parent_path" in existingColumns || "path" in existingColumns || "category" in existingColumns) {
                migrateV1ToV2Locked(existingColumns)
                migratedFromV1 = true
            } else if ("name_lower" !in existingColumns) {
                needsV2ToV3Backfill = true
            }
        }

        createNormalizedCoreTables()
        if (needsV2ToV3Backfill) {
            migrateV2ToV3Locked()
        }
        createPrimaryBrowseIndex()
        createSecondaryIndexes()
        reloadLookupCachesLocked()

        // Migrate legacy (name, path) FTS5 table if still present without v1 entries table
        val existingFtsSql = runCatching {
            connection.prepare("SELECT sql FROM sqlite_master WHERE type='table' AND name='entries_fts';").use { stmt ->
                if (stmt.step()) stmt.getText(0) else null
            }
        }.getOrNull()

        val hasLegacyPathFts = existingFtsSql != null && existingFtsSql.contains("path")
        if (hasLegacyPathFts || migratedFromV1) {
            dropFtsTriggers()
            runCatching { connection.execSQL("DROP TABLE IF EXISTS entries_fts;") }
        }

        fts5Available = createFtsTableIfNeeded()

        if (fts5Available) {
            createFtsTriggers()
            if (hasLegacyPathFts || migratedFromV1) {
                connection.execSQL("INSERT INTO entries_fts(entries_fts) VALUES('rebuild');")
            }
        }

        // Purge previously indexed noise & OS thumbnail cache entries if present
        purgeNoiseAndThumbArtifactsLocked()

        inMemoryTags.clear()
        runCatching {
            connection.prepare("SELECT path, tag_color FROM file_tags WHERE tag_color > 0;").use { stmt ->
                while (stmt.step()) {
                    inMemoryTags[stmt.getText(0)] = stmt.getLong(1).toInt()
                }
            }
        }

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

        connection.execSQL("PRAGMA user_version = $SCHEMA_VERSION;")

        val bulkInterrupted = runCatching {
            connection.prepare("SELECT value FROM index_state WHERE key = 'bulk_in_progress';").use { stmt ->
                stmt.step() && stmt.getText(0) == "1"
            }
        }.getOrDefault(false)

        if (runIntegrityCheck) {
            val checkResult = connection.prepare("PRAGMA quick_check(1);").use { stmt ->
                if (stmt.step()) stmt.getText(0) else "error"
            }
            if (!checkResult.equals("ok", ignoreCase = true)) {
                error("SQLite database integrity check failed: $checkResult (database disk image is malformed)")
            }
        }

        if (fts5Available && (bulkInterrupted || runIntegrityCheck)) {
            val ftsValid = if (bulkInterrupted) {
                false
            } else {
                runCatching {
                    connection.execSQL("INSERT INTO entries_fts(entries_fts) VALUES('integrity-check');")
                    true
                }.getOrDefault(false)
            }

            if (!ftsValid) {
                repairFtsIndexInternal(rebuild = true)
                runCatching {
                    connection.execSQL(
                        "INSERT INTO index_state(key, value) VALUES ('bulk_in_progress', '0') ON CONFLICT(key) DO UPDATE SET value = '0';"
                    )
                }
            }
        }

        if (!isMemoryDb) {
            val currentAutoVacuum = runCatching {
                connection.prepare("PRAGMA auto_vacuum;").use { stmt ->
                    if (stmt.step()) stmt.getLong(0) else 0L
                }
            }.getOrDefault(0L)
            if (currentAutoVacuum != 2L) {
                runCatching {
                    runCatching { readConnection.close() }
                    connection.execSQL("PRAGMA wal_checkpoint(TRUNCATE);")
                    connection.execSQL("PRAGMA auto_vacuum = INCREMENTAL;")
                    connection.execSQL("VACUUM;")
                    connection.execSQL("PRAGMA wal_checkpoint(TRUNCATE);")
                }
                readConnection = driver.open(dbPath)
            }
            configureConnectionPragmas(readConnection, readOnly = true)
        }
    }

    private fun migrateV2ToV3Locked() {
        runCatching {
            connection.execSQL("ALTER TABLE entries ADD COLUMN name_lower TEXT NOT NULL DEFAULT '';")
        }
        connection.execSQL("UPDATE entries SET name_lower = LOWER(name) WHERE name_lower = '';")
    }

    private fun migrateV1ToV2Locked(v1Columns: Set<String>) {
        dropFtsTriggers()
        runCatching { connection.execSQL("DROP INDEX IF EXISTS idx_entries_parent;") }
        dropSecondaryIndexes()
        runCatching { connection.execSQL("DROP TABLE IF EXISTS entries_fts;") }
        runCatching { connection.execSQL("DROP TABLE IF EXISTS entries_v1;") }

        val hasDirMtimes = tableExists("dir_mtimes")
        connection.execSQL("ALTER TABLE entries RENAME TO entries_v1;")

        connection.execSQL("BEGIN IMMEDIATE;")
        try {
            createNormalizedCoreTables()

            // Collect directories from entries_v1 + dir_mtimes (preserving order/mtimes)
            val dirVolMap = LinkedHashMap<String, String>()
            val dirMtimeMap = HashMap<String, Long>()
            connection.prepare("SELECT DISTINCT volume_id, parent_path FROM entries_v1;").use { stmt ->
                while (stmt.step()) {
                    val volId = stmt.getText(0)
                    val clean = cleanDirPath(stmt.getText(1))
                    dirVolMap.putIfAbsent(clean, volId)
                }
            }
            if (hasDirMtimes) {
                runCatching {
                    connection.prepare("SELECT path, mtime, volume_id FROM dir_mtimes;").use { stmt ->
                        while (stmt.step()) {
                            val clean = cleanDirPath(stmt.getText(0))
                            val mtime = stmt.getLong(1)
                            val volId = stmt.getText(2)
                            dirVolMap.putIfAbsent(clean, volId)
                            dirMtimeMap[clean] = mtime
                        }
                    }
                }
            }

            // Insert directories sorted shallow-to-deep so parent_id links resolve cleanly
            val sortedDirs = dirVolMap.entries.sortedBy { it.key.length }
            connection.prepare("SELECT id FROM dirs WHERE path = ?;").use { selDir ->
                connection.prepare(
                    "INSERT OR IGNORE INTO dirs(parent_id, volume_id, name, path, mtime) VALUES (?, ?, ?, ?, ?);"
                ).use { insStmt ->
                    for ((cleanPath, volId) in sortedDirs) {
                        val parentClean = dirParentPathOrNull(cleanPath)
                        val parentId = if (parentClean != null) {
                            dirPathToId[parentClean] ?: run {
                                selDir.bindText(1, parentClean)
                                val found = if (selDir.step()) selDir.getLong(0) else null
                                selDir.reset()
                                found?.also { dirPathToId[parentClean] = it }
                            }
                        } else {
                            null
                        }
                        val mtime = dirMtimeMap[cleanPath] ?: 0L
                        if (parentId != null) {
                            insStmt.bindLong(1, parentId)
                        } else {
                            insStmt.bindNull(1)
                        }
                        insStmt.bindText(2, volId)
                        insStmt.bindText(3, dirBaseName(cleanPath))
                        insStmt.bindText(4, cleanPath)
                        insStmt.bindLong(5, mtime)
                        insStmt.step()
                        insStmt.reset()

                        selDir.bindText(1, cleanPath)
                        if (selDir.step()) {
                            dirPathToId[cleanPath] = selDir.getLong(0)
                        }
                        selDir.reset()
                    }
                }
            }

            // Populate mime_types from v1
            if ("mime_type" in v1Columns) {
                connection.execSQL(
                    "INSERT OR IGNORE INTO mime_types(mime) SELECT DISTINCT COALESCE(NULLIF(mime_type, ''), '$DEFAULT_MIME') FROM entries_v1;"
                )
            }

            // Migrate rows from entries_v1 -> v2 normalized entries
            val extExpr = if ("ext" in v1Columns) "COALESCE(v.ext, '')" else "''"
            val sizeExpr = if ("size" in v1Columns) "v.size" else "0"
            val mtimeExpr = if ("mtime" in v1Columns) "v.mtime" else "0"
            val isDirExpr = if ("is_dir" in v1Columns) "v.is_dir" else "0"
            val isHiddenExpr = if ("is_hidden" in v1Columns) "v.is_hidden" else "0"
            val isSafExpr = if ("is_saf" in v1Columns) "v.is_saf" else "0"
            val isCloudExpr = if ("is_cloud" in v1Columns) "v.is_cloud" else "0"
            val isTrashedExpr = if ("is_trashed" in v1Columns) "v.is_trashed" else "0"
            val openCountExpr = if ("open_count" in v1Columns) {
                "COALESCE(NULLIF(v.open_count, 0), (SELECT o.open_count FROM open_stats o WHERE o.path = v.path), 0)"
            } else {
                "COALESCE((SELECT o.open_count FROM open_stats o WHERE o.path = v.path), 0)"
            }
            val lastOpenedExpr = if ("last_opened_at" in v1Columns) {
                "COALESCE(NULLIF(v.last_opened_at, 0), (SELECT o.last_opened_at FROM open_stats o WHERE o.path = v.path), 0)"
            } else {
                "COALESCE((SELECT o.last_opened_at FROM open_stats o WHERE o.path = v.path), 0)"
            }
            val tagColorExpr = if ("tag_color" in v1Columns) {
                "COALESCE(NULLIF(v.tag_color, 0), (SELECT t.tag_color FROM file_tags t WHERE t.path = v.path), 0)"
            } else {
                "COALESCE((SELECT t.tag_color FROM file_tags t WHERE t.path = v.path), 0)"
            }
            val catExpr = if ("category" in v1Columns) {
                """
                CASE v.category
                    WHEN 'FOLDERS' THEN 0
                    WHEN 'IMAGES' THEN 1
                    WHEN 'VIDEOS' THEN 2
                    WHEN 'AUDIO' THEN 3
                    WHEN 'DOCUMENTS' THEN 4
                    WHEN 'ARCHIVES' THEN 5
                    WHEN 'APK' THEN 6
                    WHEN 'CODE' THEN 7
                    ELSE 8
                END
                """.trimIndent()
            } else {
                "8"
            }
            val mimeJoin = if ("mime_type" in v1Columns) {
                "INNER JOIN mime_types m ON m.mime = COALESCE(NULLIF(v.mime_type, ''), '$DEFAULT_MIME')"
            } else {
                "INNER JOIN mime_types m ON m.mime = '$DEFAULT_MIME'"
            }
            val idCol = if ("id" in v1Columns) "v.id, " else ""
            val idTargetCol = if ("id" in v1Columns) "id, " else ""

            connection.execSQL(
                """
                INSERT OR IGNORE INTO entries (
                    $idTargetCol dir_id, volume_id, name, ext, size, mtime,
                    is_dir, is_hidden, category_id, mime_id, is_saf, is_cloud, is_trashed,
                    open_count, last_opened_at, tag_color
                )
                SELECT
                    $idCol d.id, v.volume_id, v.name, $extExpr, $sizeExpr, $mtimeExpr,
                    $isDirExpr, $isHiddenExpr, $catExpr, m.id, $isSafExpr, $isCloudExpr, $isTrashedExpr,
                    $openCountExpr, $lastOpenedExpr, $tagColorExpr
                FROM entries_v1 v
                INNER JOIN dirs d ON d.path = COALESCE(NULLIF(rtrim(v.parent_path, '/'), ''), '/')
                $mimeJoin;
                """.trimIndent()
            )

            connection.execSQL("DROP TABLE IF EXISTS entries_v1;")
            connection.execSQL("DROP TABLE IF EXISTS dir_mtimes;")
            connection.execSQL("COMMIT;")
        } catch (t: Throwable) {
            runCatching { connection.execSQL("ROLLBACK;") }
            throw t
        }
    }

    private fun purgeNoiseAndThumbArtifactsLocked() {
        runCatching {
            val hasArtifacts = connection.prepare(
                """
                SELECT 1 FROM entries e
                INNER JOIN dirs d ON d.id = e.dir_id
                WHERE d.path LIKE '%/.thumbnails%'
                   OR d.path LIKE '%/.thumbs%'
                   OR d.path LIKE '%/thumbnails%'
                   OR d.path LIKE '%/thumbcache%'
                   OR d.path LIKE '%/.thumb%'
                   OR d.path LIKE '%/.git%'
                   OR d.path LIKE '%/node_modules%'
                   OR d.path LIKE '%/.cache%'
                   OR d.path LIKE '%/Android/media/%/cache%'
                   OR e.name LIKE '.thumb%'
                   OR e.name IN ('.git', 'node_modules', '.cache', '.NexoTrash')
                LIMIT 1;
                """.trimIndent()
            ).use { it.step() }
            if (hasArtifacts) {
                connection.execSQL(
                    """
                    DELETE FROM entries
                    WHERE dir_id IN (
                        SELECT id FROM dirs
                        WHERE path LIKE '%/.thumbnails%'
                           OR path LIKE '%/.thumbs%'
                           OR path LIKE '%/thumbnails%'
                           OR path LIKE '%/thumbcache%'
                           OR path LIKE '%/.thumb%'
                           OR path LIKE '%/.git%'
                           OR path LIKE '%/node_modules%'
                           OR path LIKE '%/.cache%'
                           OR path LIKE '%/Android/media/%/cache%'
                    )
                    OR name LIKE '.thumb%'
                    OR name IN ('.git', 'node_modules', '.cache', '.NexoTrash');
                    """.trimIndent()
                )
                connection.execSQL(
                    """
                    DELETE FROM dirs
                    WHERE path LIKE '%/.thumbnails%'
                       OR path LIKE '%/.thumbs%'
                       OR path LIKE '%/thumbnails%'
                       OR path LIKE '%/thumbcache%'
                       OR path LIKE '%/.thumb%'
                       OR path LIKE '%/.git%'
                       OR path LIKE '%/node_modules%'
                       OR path LIKE '%/.cache%'
                       OR path LIKE '%/Android/media/%/cache%';
                    """.trimIndent()
                )
            }
        }
    }

    private fun reloadLookupCachesLocked() {
        dirPathToId.clear()
        mimeToId.clear()
        runCatching {
            connection.prepare("SELECT id, path FROM dirs;").use { stmt ->
                while (stmt.step()) {
                    dirPathToId[stmt.getText(1)] = stmt.getLong(0)
                }
            }
        }
        runCatching {
            connection.prepare("SELECT id, mime FROM mime_types;").use { stmt ->
                while (stmt.step()) {
                    mimeToId[stmt.getText(1)] = stmt.getLong(0)
                }
            }
        }
    }

    private fun ensureDirIdLocked(rawParentPath: String, volumeId: String): Long {
        val cleanPath = cleanDirPath(rawParentPath)
        dirPathToId[cleanPath]?.let { return it }

        connection.prepare("SELECT id FROM dirs WHERE path = ?;").use { sel ->
            sel.bindText(1, cleanPath)
            if (sel.step()) {
                val id = sel.getLong(0)
                dirPathToId[cleanPath] = id
                return id
            }
        }

        val parentClean = dirParentPathOrNull(cleanPath)
        val parentId = if (parentClean != null && parentClean != cleanPath) {
            dirPathToId[parentClean]
        } else {
            null
        }

        connection.prepare(
            "INSERT OR IGNORE INTO dirs(parent_id, volume_id, name, path, mtime) VALUES (?, ?, ?, ?, 0);"
        ).use { ins ->
            if (parentId != null) {
                ins.bindLong(1, parentId)
            } else {
                ins.bindNull(1)
            }
            ins.bindText(2, volumeId)
            ins.bindText(3, dirBaseName(cleanPath))
            ins.bindText(4, cleanPath)
            ins.step()
        }

        val resolvedId = connection.prepare("SELECT id FROM dirs WHERE path = ?;").use { sel ->
            sel.bindText(1, cleanPath)
            if (sel.step()) sel.getLong(0) else error("Failed to resolve dir_id for $cleanPath")
        }
        dirPathToId[cleanPath] = resolvedId
        return resolvedId
    }

    private fun ensureMimeIdLocked(rawMime: String): Long {
        val mime = rawMime.ifBlank { DEFAULT_MIME }
        mimeToId[mime]?.let { return it }

        connection.prepare("INSERT OR IGNORE INTO mime_types(mime) VALUES (?);").use { ins ->
            ins.bindText(1, mime)
            ins.step()
        }
        val id = connection.prepare("SELECT id FROM mime_types WHERE mime = ?;").use { sel ->
            sel.bindText(1, mime)
            if (sel.step()) sel.getLong(0) else 1L
        }
        mimeToId[mime] = id
        return id
    }

    private fun repairFtsIndexInternal(rebuild: Boolean) {
        dropFtsTriggers()
        runCatching { connection.execSQL("DROP TABLE IF EXISTS entries_fts;") }
        fts5Available = createFtsTableIfNeeded()
        if (fts5Available) {
            createFtsTriggers()
            if (rebuild) {
                connection.execSQL("INSERT INTO entries_fts(entries_fts) VALUES('rebuild');")
            }
        }
    }

    private fun createPrimaryBrowseIndex() {
        connection.execSQL("CREATE INDEX IF NOT EXISTS idx_entries_dir ON entries(dir_id, is_trashed, is_dir, name);")
        connection.execSQL("CREATE INDEX IF NOT EXISTS idx_entries_dir_nocase ON entries(dir_id, is_trashed, is_dir, name_lower, id);")
    }

    private fun createSecondaryIndexes() {
        connection.execSQL("CREATE INDEX IF NOT EXISTS idx_entries_dir_size ON entries(dir_id, is_trashed, is_dir, size, name_lower, id);")
        connection.execSQL("CREATE INDEX IF NOT EXISTS idx_entries_dir_mtime ON entries(dir_id, is_trashed, is_dir, mtime, name_lower, id);")
        connection.execSQL("CREATE INDEX IF NOT EXISTS idx_entries_cat ON entries(category_id, mtime DESC);")
        connection.execSQL("CREATE INDEX IF NOT EXISTS idx_entries_mtime ON entries(mtime DESC);")
        connection.execSQL(
            "CREATE INDEX IF NOT EXISTS idx_entries_large_size ON entries(size DESC) " +
                "WHERE is_dir = 0 AND is_trashed = 0 AND size >= $PARTIAL_LARGE_FILE_BYTES;"
        )
        connection.execSQL("CREATE INDEX IF NOT EXISTS idx_entries_freq ON entries(open_count DESC, last_opened_at DESC) WHERE open_count > 0;")
        connection.execSQL("CREATE INDEX IF NOT EXISTS idx_entries_fuzzy_scan ON entries(is_trashed, is_hidden, open_count DESC, mtime DESC);")
        connection.execSQL("CREATE INDEX IF NOT EXISTS idx_entries_tag ON entries(tag_color) WHERE tag_color > 0;")
    }

    private fun dropSecondaryIndexes() {
        connection.execSQL("DROP INDEX IF EXISTS idx_entries_dir_size;")
        connection.execSQL("DROP INDEX IF EXISTS idx_entries_dir_mtime;")
        connection.execSQL("DROP INDEX IF EXISTS idx_entries_cat;")
        connection.execSQL("DROP INDEX IF EXISTS idx_entries_mtime;")
        connection.execSQL("DROP INDEX IF EXISTS idx_entries_size;")
        connection.execSQL("DROP INDEX IF EXISTS idx_entries_large_size;")
        connection.execSQL("DROP INDEX IF EXISTS idx_entries_freq;")
        connection.execSQL("DROP INDEX IF EXISTS idx_entries_fuzzy_scan;")
        connection.execSQL("DROP INDEX IF EXISTS idx_entries_tag;")
    }

    private fun createFtsTableIfNeeded(): Boolean {
        return runCatching {
            connection.execSQL(
                """
                CREATE VIRTUAL TABLE IF NOT EXISTS entries_fts USING fts5(
                    name,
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
                        content='entries',
                        content_rowid='id',
                        tokenize='unicode61 remove_diacritics 2'
                    );
                    """.trimIndent()
                )
                true
            }.getOrDefault(false)
        }
    }

    private fun createFtsTriggers() {
        connection.execSQL(
            """
            CREATE TRIGGER IF NOT EXISTS entries_ai AFTER INSERT ON entries BEGIN
                INSERT INTO entries_fts(rowid, name) VALUES (new.id, new.name);
            END;
            """.trimIndent()
        )
        connection.execSQL(
            """
            CREATE TRIGGER IF NOT EXISTS entries_ad AFTER DELETE ON entries BEGIN
                INSERT INTO entries_fts(entries_fts, rowid, name) VALUES ('delete', old.id, old.name);
            END;
            """.trimIndent()
        )
        connection.execSQL(
            """
            CREATE TRIGGER IF NOT EXISTS entries_au AFTER UPDATE ON entries BEGIN
                INSERT INTO entries_fts(entries_fts, rowid, name) VALUES ('delete', old.id, old.name);
                INSERT INTO entries_fts(rowid, name) VALUES (new.id, new.name);
            END;
            """.trimIndent()
        )
    }

    private fun dropFtsTriggers() {
        runCatching { connection.execSQL("DROP TRIGGER IF EXISTS entries_ai;") }
        runCatching { connection.execSQL("DROP TRIGGER IF EXISTS entries_ad;") }
        runCatching { connection.execSQL("DROP TRIGGER IF EXISTS entries_au;") }
    }

    /**
     * Enters bulk-write mode for full rebuilds/initial scans by suspending per-row FTS5 triggers
     * and non-browse secondary B-tree indexes. Keeps idx_entries_dir active for instant UI browsing.
     */
    suspend fun beginBulkIndex() = withWriteRecovery { conn ->
        if (isBulkIndexingActive) return@withWriteRecovery
        isBulkIndexingActive = true
        runCatching {
            conn.execSQL(
                "INSERT INTO index_state(key, value) VALUES ('bulk_in_progress', '1') ON CONFLICT(key) DO UPDATE SET value = '1';"
            )
        }
        dropFtsTriggers()
        dropSecondaryIndexes()
    }

    /**
     * Restores secondary indexes & triggers and runs a single sequential FTS5 rebuild pass.
     * Safe to call in a NonCancellable `finally` block even if indexing was cancelled midway.
     */
    suspend fun endBulkIndex(rebuildFts: Boolean = true) = withBothLocks {
        if (!isBulkIndexingActive) return@withBothLocks
        try {
            try {
                createSecondaryIndexes()
                syncOpenStatsIntoEntriesLocked()
                if (fts5Available) {
                    if (rebuildFts) {
                        val rebuildOk = runCatching {
                            createFtsTriggers()
                            connection.execSQL("INSERT INTO entries_fts(entries_fts) VALUES('rebuild');")
                            true
                        }.getOrDefault(false)
                        if (!rebuildOk) {
                            repairFtsIndexInternal(rebuild = true)
                        }
                    } else {
                        createFtsTriggers()
                    }
                }
                connection.execSQL(
                    "INSERT INTO index_state(key, value) VALUES ('bulk_in_progress', '0') ON CONFLICT(key) DO UPDATE SET value = '0';"
                )
                runCatching {
                    connection.execSQL(
                        """
                        DELETE FROM dirs
                        WHERE mtime = 0
                          AND id NOT IN (SELECT DISTINCT dir_id FROM entries);
                        """.trimIndent()
                    )
                    reloadLookupCachesLocked()
                }
                compactDatabaseLocked(forceVacuum = false)
            } catch (t: Throwable) {
                if (isCorruptionError(t)) {
                    rebuildFreshDatabaseFileSync(preserveUserTables = true)
                } else {
                    throw t
                }
            }
        } finally {
            isBulkIndexingActive = false
        }
    }

    private fun syncOpenStatsIntoEntriesLocked() {
        runCatching {
            val stats = mutableListOf<Triple<String, Int, Long>>()
            connection.prepare("SELECT path, open_count, last_opened_at FROM open_stats WHERE open_count > 0;").use { stmt ->
                while (stmt.step()) {
                    stats.add(Triple(stmt.getText(0), stmt.getLong(1).toInt(), stmt.getLong(2)))
                }
            }
            if (stats.isEmpty()) return
            connection.prepare(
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

    suspend fun getAllDirMtimes(volumeId: String? = null): Map<String, Long> = withReadRecovery { conn ->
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
        result
    }

    suspend fun replaceDirectoryEntries(parentPath: String, entries: List<FileEntry>) = withWriteRecovery { conn ->
        conn.execSQL("BEGIN IMMEDIATE;")
        try {
            val currentPaths = entries.mapTo(HashSet(entries.size * 2 + 1)) { it.path }
            pruneMissingDirectoryEntriesInternal(listOf(parentPath to currentPaths))
            if (entries.isNotEmpty()) {
                upsertEntriesInternal(entries)
            }
            conn.execSQL("COMMIT;")
        } catch (t: Throwable) {
            runCatching { conn.execSQL("ROLLBACK;") }
            throw t
        }
    }

    suspend fun deleteEntriesByPaths(paths: List<String>) = withWriteRecovery { conn ->
        if (paths.isEmpty()) return@withWriteRecovery
        conn.execSQL("BEGIN IMMEDIATE;")
        try {
            for (rawPath in paths) {
                val clean = cleanDirPath(rawPath)
                val childPattern = if (clean == "/") "/%" else "$clean/%"
                val (parentPath, entryName) = splitEntryPath(clean)

                // 1. Delete exact entry matching (parentPath, entryName)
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

                // 2. Delete nested descendants if the deleted path is a directory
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

    suspend fun upsertEntriesBatch(entries: List<FileEntry>) = withWriteRecovery { conn ->
        if (entries.isEmpty()) return@withWriteRecovery
        conn.execSQL("BEGIN IMMEDIATE;")
        try {
            upsertEntriesInternal(entries)
            conn.execSQL("COMMIT;")
        } catch (t: Throwable) {
            runCatching { conn.execSQL("ROLLBACK;") }
            throw t
        }
    }

    /**
     * Commits scanned file entries, directory mtime checkpoints, optional stale file pruning,
     * and scan checkpoint key in a single atomic WAL transaction.
     */
    suspend fun upsertScannedBatch(
        entries: List<FileEntry>,
        dirMtimes: List<Pair<String, Long>>,
        volumeId: String,
        pruneDirs: List<Pair<String, Set<String>>> = emptyList(),
        checkpointDir: String? = null,
    ) = withWriteRecovery { conn ->
        if (entries.isEmpty() && dirMtimes.isEmpty() && pruneDirs.isEmpty() && checkpointDir == null) {
            return@withWriteRecovery
        }
        conn.execSQL("BEGIN IMMEDIATE;")
        try {
            if (pruneDirs.isNotEmpty()) {
                pruneMissingDirectoryEntriesInternal(pruneDirs)
            }
            if (entries.isNotEmpty()) {
                upsertEntriesInternal(entries)
            }
            if (dirMtimes.isNotEmpty()) {
                upsertDirMtimesInternal(dirMtimes, volumeId)
            }
            if (checkpointDir != null) {
                conn.prepare(
                    "INSERT INTO index_state(key, value) VALUES ('last_dir', ?) ON CONFLICT(key) DO UPDATE SET value = excluded.value;"
                ).use { stmt ->
                    stmt.bindText(1, checkpointDir)
                    stmt.step()
                }
            }
            conn.execSQL("COMMIT;")
        } catch (t: Throwable) {
            runCatching { conn.execSQL("ROLLBACK;") }
            throw t
        }
    }

    private fun pruneMissingDirectoryEntriesInternal(pruneDirs: List<Pair<String, Set<String>>>) {
        val selDirSql = "SELECT id FROM dirs WHERE path = ?;"
        val selectSql = "SELECT id, name FROM entries WHERE dir_id = ? AND is_trashed = 0;"
        val deleteSql = "DELETE FROM entries WHERE id = ?;"
        connection.prepare(selDirSql).use { selDirStmt ->
            connection.prepare(selectSql).use { selStmt ->
                connection.prepare(deleteSql).use { delStmt ->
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

    private fun upsertDirMtimesInternal(dirMtimes: List<Pair<String, Long>>, volumeId: String) {
        val sql = """
            INSERT INTO dirs(parent_id, volume_id, name, path, mtime)
            VALUES (?, ?, ?, ?, ?)
            ON CONFLICT(path) DO UPDATE SET
                mtime = excluded.mtime,
                volume_id = excluded.volume_id
            WHERE excluded.mtime != dirs.mtime;
        """.trimIndent()
        connection.prepare(sql).use { stmt ->
            for ((rawPath, mtime) in dirMtimes) {
                if (mtime <= 0L) continue
                val cleanPath = cleanDirPath(rawPath)
                val parentClean = dirParentPathOrNull(cleanPath)
                val parentId = if (parentClean != null) dirPathToId[parentClean] else null
                if (parentId != null) {
                    stmt.bindLong(1, parentId)
                } else {
                    stmt.bindNull(1)
                }
                stmt.bindText(2, volumeId)
                stmt.bindText(3, dirBaseName(cleanPath))
                stmt.bindText(4, cleanPath)
                stmt.bindLong(5, mtime)
                stmt.step()
                stmt.reset()
            }
        }
    }

    private fun upsertEntriesInternal(entries: List<FileEntry>) {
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

        connection.prepare(sql).use { stmt ->
            for (e in entries) {
                val dirId = ensureDirIdLocked(e.parentPath, e.volumeId)
                val mimeId = ensureMimeIdLocked(e.mimeType)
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

    suspend fun queryDirectoryPaginated(
        parentPath: String,
        sortSpec: SortSpec,
        showHidden: Boolean,
        limit: Int = 500,
        offset: Int = 0,
    ): List<FileEntry> = withReadRecovery { conn ->
        val cleanParent = cleanDirPath(parentPath)
        val hiddenClause = if (showHidden) "" else "AND e.is_hidden = 0"
        val foldersOrder = if (sortSpec.foldersFirst) "e.is_dir DESC," else ""
        val dir = if (sortSpec.direction == SortDirection.ASC) "ASC" else "DESC"
        val fieldOrder = when (sortSpec.primary) {
            SortField.NAME -> "e.name_lower $dir, e.id ASC"
            SortField.SIZE -> "e.size $dir, e.name_lower ASC, e.id ASC"
            SortField.MODIFIED -> "e.mtime $dir, e.name_lower ASC, e.id ASC"
            SortField.TYPE -> "e.ext $dir, e.name_lower ASC, e.id ASC"
            SortField.FREQUENCY -> "e.open_count $dir, e.name_lower ASC, e.id ASC"
        }

        val sql = """
            SELECT e.id, e.volume_id, d.path, e.name,
                   CASE WHEN d.path = '/' THEN '/' || e.name ELSE d.path || '/' || e.name END,
                   e.ext, e.size, e.mtime, e.is_dir, e.is_hidden, e.category_id, m.mime,
                   e.is_saf, e.is_cloud, e.open_count, e.tag_color
            FROM entries e
            INNER JOIN dirs d ON d.id = e.dir_id
            INNER JOIN mime_types m ON m.id = e.mime_id
            WHERE d.path = ? AND e.is_trashed = 0 $hiddenClause
            ORDER BY $foldersOrder $fieldOrder
            LIMIT ? OFFSET ?;
        """.trimIndent()

        val result = mutableListOf<FileEntry>()
        conn.prepare(sql).use { stmt ->
            stmt.bindText(1, cleanParent)
            stmt.bindLong(2, limit.toLong())
            stmt.bindLong(3, offset.toLong())
            while (stmt.step()) {
                result.add(readEntryRow(stmt))
            }
        }
        result
    }

    /**
     * Keyset cursor pagination avoiding linear OFFSET scans on 10k-100k+ folders.
     * Returns `(entries, nextCursor)` where `nextCursor == null` when no further page exists.
     */
    suspend fun queryDirectoryKeyset(
        parentPath: String,
        sortSpec: SortSpec,
        showHidden: Boolean,
        limit: Int = 500,
        cursor: DirectoryKeysetCursor? = null,
    ): Pair<List<FileEntry>, DirectoryKeysetCursor?> = withReadRecovery { conn ->
        val cleanParent = cleanDirPath(parentPath)
        val hiddenClause = if (showHidden) "" else "AND e.is_hidden = 0"
        val foldersOrder = if (sortSpec.foldersFirst) "e.is_dir DESC," else ""
        val dir = if (sortSpec.direction == SortDirection.ASC) "ASC" else "DESC"
        val cmp = if (sortSpec.direction == SortDirection.ASC) ">" else "<"
        val fieldOrder = when (sortSpec.primary) {
            SortField.NAME -> "e.name_lower $dir, e.id ASC"
            SortField.SIZE -> "e.size $dir, e.name_lower ASC, e.id ASC"
            SortField.MODIFIED -> "e.mtime $dir, e.name_lower ASC, e.id ASC"
            SortField.TYPE -> "e.ext $dir, e.name_lower ASC, e.id ASC"
            SortField.FREQUENCY -> "e.open_count $dir, e.name_lower ASC, e.id ASC"
        }

        val bindValues = mutableListOf<Any>(cleanParent)
        val cursorClause = if (cursor != null) {
            val isDirNum = if (cursor.lastIsDir) 1L else 0L
            val primaryFieldExpr = when (sortSpec.primary) {
                SortField.NAME -> "(e.name_lower $cmp ? OR (e.name_lower = ? AND e.id > ?))"
                SortField.SIZE -> "(e.size $cmp ? OR (e.size = ? AND (e.name_lower > ? OR (e.name_lower = ? AND e.id > ?))))"
                SortField.MODIFIED -> "(e.mtime $cmp ? OR (e.mtime = ? AND (e.name_lower > ? OR (e.name_lower = ? AND e.id > ?))))"
                SortField.TYPE -> "(e.ext $cmp ? OR (e.ext = ? AND (e.name_lower > ? OR (e.name_lower = ? AND e.id > ?))))"
                SortField.FREQUENCY -> "(e.open_count $cmp ? OR (e.open_count = ? AND (e.name_lower > ? OR (e.name_lower = ? AND e.id > ?))))"
            }
            fun bindPrimaryField() {
                when (sortSpec.primary) {
                    SortField.NAME -> {
                        bindValues.add(cursor.lastNameLower)
                        bindValues.add(cursor.lastNameLower)
                        bindValues.add(cursor.lastId)
                    }
                    SortField.TYPE -> {
                        bindValues.add(cursor.lastSortText)
                        bindValues.add(cursor.lastSortText)
                        bindValues.add(cursor.lastNameLower)
                        bindValues.add(cursor.lastNameLower)
                        bindValues.add(cursor.lastId)
                    }
                    SortField.SIZE, SortField.MODIFIED, SortField.FREQUENCY -> {
                        bindValues.add(cursor.lastSortLong)
                        bindValues.add(cursor.lastSortLong)
                        bindValues.add(cursor.lastNameLower)
                        bindValues.add(cursor.lastNameLower)
                        bindValues.add(cursor.lastId)
                    }
                }
            }
            if (sortSpec.foldersFirst) {
                bindValues.add(isDirNum)
                bindValues.add(isDirNum)
                bindPrimaryField()
                "AND (e.is_dir < ? OR (e.is_dir = ? AND $primaryFieldExpr))"
            } else {
                bindPrimaryField()
                "AND $primaryFieldExpr"
            }
        } else {
            ""
        }
        bindValues.add((limit + 1).toLong())

        val sql = """
            SELECT e.id, e.volume_id, d.path, e.name,
                   CASE WHEN d.path = '/' THEN '/' || e.name ELSE d.path || '/' || e.name END,
                   e.ext, e.size, e.mtime, e.is_dir, e.is_hidden, e.category_id, m.mime,
                   e.is_saf, e.is_cloud, e.open_count, e.tag_color
            FROM entries e
            INNER JOIN dirs d ON d.id = e.dir_id
            INNER JOIN mime_types m ON m.id = e.mime_id
            WHERE d.path = ? AND e.is_trashed = 0 $hiddenClause $cursorClause
            ORDER BY $foldersOrder $fieldOrder
            LIMIT ?;
        """.trimIndent()

        val rows = ArrayList<FileEntry>(limit + 1)
        conn.prepare(sql).use { stmt ->
            bindValues.forEachIndexed { idx, arg ->
                val bindIdx = idx + 1
                when (arg) {
                    is Long -> stmt.bindLong(bindIdx, arg)
                    is Int -> stmt.bindLong(bindIdx, arg.toLong())
                    else -> stmt.bindText(bindIdx, arg.toString())
                }
            }
            while (stmt.step()) {
                rows.add(readEntryRow(stmt))
            }
        }

        val hasMore = rows.size > limit
        val page = if (hasMore) rows.subList(0, limit) else rows
        val nextCursor = if (hasMore && page.isNotEmpty()) {
            val tail = page.last()
            DirectoryKeysetCursor(
                lastIsDir = tail.isDirectory,
                lastSortText = tail.extension,
                lastSortLong = when (sortSpec.primary) {
                    SortField.SIZE -> tail.sizeBytes
                    SortField.MODIFIED -> tail.modifiedAtMillis
                    SortField.FREQUENCY -> tail.openCount.toLong()
                    else -> 0L
                },
                lastNameLower = tail.name.lowercase(Locale.ROOT),
                lastId = tail.id,
            )
        } else {
            null
        }
        page to nextCursor
    }

    suspend fun queryByCategory(
        category: FileCategory,
        limit: Int = 300,
    ): List<FileEntry> = withReadRecovery { conn ->
        val sql = """
            SELECT e.id, e.volume_id, d.path, e.name,
                   CASE WHEN d.path = '/' THEN '/' || e.name ELSE d.path || '/' || e.name END,
                   e.ext, e.size, e.mtime, e.is_dir, e.is_hidden, e.category_id, m.mime,
                   e.is_saf, e.is_cloud, e.open_count, e.tag_color
            FROM entries e
            INNER JOIN dirs d ON d.id = e.dir_id
            INNER JOIN mime_types m ON m.id = e.mime_id
            WHERE e.category_id = ? AND e.is_trashed = 0 AND e.is_hidden = 0
              AND d.path NOT LIKE '%/.%'
              AND d.path NOT LIKE '%/thumbnails%'
              AND d.path NOT LIKE '%/thumbcache%'
              AND e.name NOT LIKE '.thumb%'
            ORDER BY e.mtime DESC
            LIMIT ?;
        """.trimIndent()
        val result = mutableListOf<FileEntry>()
        conn.prepare(sql).use { stmt ->
            stmt.bindLong(1, categoryToId(category).toLong())
            stmt.bindLong(2, limit.toLong())
            while (stmt.step()) {
                result.add(readEntryRow(stmt))
            }
        }
        result
    }

    suspend fun queryRecentFiles(limit: Int = 20): List<FileEntry> = withReadRecovery { conn ->
        val sql = """
            SELECT e.id, e.volume_id, d.path, e.name,
                   CASE WHEN d.path = '/' THEN '/' || e.name ELSE d.path || '/' || e.name END,
                   e.ext, e.size, e.mtime, e.is_dir, e.is_hidden, e.category_id, m.mime,
                   e.is_saf, e.is_cloud, e.open_count, e.tag_color
            FROM entries e
            INNER JOIN dirs d ON d.id = e.dir_id
            INNER JOIN mime_types m ON m.id = e.mime_id
            WHERE e.is_dir = 0 AND e.is_trashed = 0 AND e.is_hidden = 0
              AND d.path NOT LIKE '%/.%'
              AND d.path NOT LIKE '%/thumbnails%'
              AND d.path NOT LIKE '%/thumbcache%'
              AND e.name NOT LIKE '.thumb%'
            ORDER BY e.mtime DESC
            LIMIT ?;
        """.trimIndent()
        val result = mutableListOf<FileEntry>()
        conn.prepare(sql).use { stmt ->
            stmt.bindLong(1, limit.toLong())
            while (stmt.step()) result.add(readEntryRow(stmt))
        }
        result
    }

    suspend fun queryFrequentFiles(limit: Int = 20): List<FileEntry> = withReadRecovery { conn ->
        val sql = """
            SELECT e.id, e.volume_id, d.path, e.name,
                   CASE WHEN d.path = '/' THEN '/' || e.name ELSE d.path || '/' || e.name END,
                   e.ext, e.size, e.mtime, e.is_dir, e.is_hidden, e.category_id, m.mime,
                   e.is_saf, e.is_cloud, e.open_count, e.tag_color
            FROM entries e
            INNER JOIN dirs d ON d.id = e.dir_id
            INNER JOIN mime_types m ON m.id = e.mime_id
            WHERE e.is_trashed = 0 AND e.open_count > 0
            ORDER BY e.open_count DESC, e.last_opened_at DESC
            LIMIT ?;
        """.trimIndent()
        val result = mutableListOf<FileEntry>()
        conn.prepare(sql).use { stmt ->
            stmt.bindLong(1, limit.toLong())
            while (stmt.step()) result.add(readEntryRow(stmt))
        }
        result
    }

    private fun buildSearchFilterConditions(
        parsed: ParsedSearchQuery,
        scope: SearchScope,
        currentFolderPath: String,
    ): Pair<MutableList<String>, MutableList<Any>> {
        val cleanFolder = cleanDirPath(currentFolderPath)
        val conditions = mutableListOf(
            "e.is_trashed = 0",
            "d.path NOT LIKE '%/.thumbnails%'",
            "d.path NOT LIKE '%/.thumbs%'",
            "d.path NOT LIKE '%/thumbnails%'",
            "d.path NOT LIKE '%/thumbcache%'",
            "d.path NOT LIKE '%/.thumb%'",
            "e.name NOT LIKE '.thumb%'",
        )
        val searchingHidden = parsed.textTerms.any { it.startsWith(".") } ||
            parsed.folderPathFragment?.startsWith(".") == true
        if (!searchingHidden) {
            conditions.add("e.is_hidden = 0")
            conditions.add("d.path NOT LIKE '%/.%'")
        }
        val args = mutableListOf<Any>()

        when (scope) {
            SearchScope.CURRENT_FOLDER -> {
                conditions.add("d.path = ?")
                args.add(cleanFolder)
            }
            SearchScope.CURRENT_WITH_SUBFOLDERS -> {
                conditions.add("(d.path = ? OR d.path LIKE ?)")
                args.add(cleanFolder)
                args.add(if (cleanFolder == "/") "/%" else "$cleanFolder/%")
            }
            SearchScope.ALL_DEVICE -> Unit
        }

        if (parsed.categoryFilters.isNotEmpty()) {
            val placeholders = parsed.categoryFilters.joinToString(",") { "?" }
            conditions.add("e.category_id IN ($placeholders)")
            parsed.categoryFilters.forEach { args.add(categoryToId(it)) }
        }

        if (parsed.extensions.isNotEmpty()) {
            val placeholders = parsed.extensions.joinToString(",") { "?" }
            conditions.add("e.ext IN ($placeholders)")
            parsed.extensions.forEach { args.add(it.lowercase()) }
        }

        if (parsed.tagFilters.isNotEmpty()) {
            if (-1 in parsed.tagFilters) {
                conditions.add("e.tag_color > 0")
            } else {
                val placeholders = parsed.tagFilters.joinToString(",") { "?" }
                conditions.add("e.tag_color IN ($placeholders)")
                parsed.tagFilters.forEach { args.add(it) }
            }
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
            conditions.add("d.path LIKE ?")
            args.add("%$frag%")
        }

        return conditions to args
    }

    suspend fun searchEntries(
        parsed: ParsedSearchQuery,
        scope: SearchScope,
        currentFolderPath: String,
        boostFrequent: Boolean = true,
        limit: Int = 250,
    ): List<FileEntry> = withReadRecovery { conn ->
        val (conditions, args) = buildSearchFilterConditions(parsed, scope, currentFolderPath)

        val useFts = fts5Available && !isBulkIndexingActive && parsed.textTerms.any { it.length >= 3 }
        val joinFts = if (useFts) {
            val matchTerms = parsed.textTerms.filter { it.length >= 3 }
                .joinToString(" AND ") { "\"${it.replace("\"", "")}\"" }
            conditions.add("entries_fts MATCH ?")
            args.add(matchTerms)
            parsed.textTerms.filter { it.length < 3 }.forEach { shortTerm ->
                conditions.add("e.name LIKE ?")
                args.add("%$shortTerm%")
            }
            "INNER JOIN entries_fts ON entries_fts.rowid = e.id"
        } else {
            parsed.textTerms.forEach { term ->
                conditions.add("e.name LIKE ?")
                args.add("%$term%")
            }
            ""
        }

        val orderBy = when {
            parsed.isFilterOnly -> "e.mtime DESC"
            boostFrequent -> "e.open_count DESC, e.is_dir DESC, e.mtime DESC"
            else -> "e.is_dir DESC, e.name COLLATE NOCASE ASC"
        }

        val sql = """
            SELECT e.id, e.volume_id, d.path, e.name,
                   CASE WHEN d.path = '/' THEN '/' || e.name ELSE d.path || '/' || e.name END,
                   e.ext, e.size, e.mtime, e.is_dir, e.is_hidden, e.category_id, m.mime,
                   e.is_saf, e.is_cloud, e.open_count, e.tag_color
            FROM entries e
            INNER JOIN dirs d ON d.id = e.dir_id
            INNER JOIN mime_types m ON m.id = e.mime_id
            $joinFts
            WHERE ${conditions.joinToString(" AND ")}
            ORDER BY $orderBy
            LIMIT ?;
        """.trimIndent()
        args.add(limit.toLong())

        val result = mutableListOf<FileEntry>()
        conn.prepare(sql).use { stmt ->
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

    suspend fun queryFuzzyCandidates(
        parsed: ParsedSearchQuery,
        scope: SearchScope,
        currentFolderPath: String,
        limit: Int = 20_000,
    ): List<FileEntry> = withReadRecovery { conn ->
        val (conditions, args) = buildSearchFilterConditions(parsed, scope, currentFolderPath)
        val sql = """
            SELECT e.id, e.volume_id, d.path, e.name,
                   CASE WHEN d.path = '/' THEN '/' || e.name ELSE d.path || '/' || e.name END,
                   e.ext, e.size, e.mtime, e.is_dir, e.is_hidden, e.category_id, m.mime,
                   e.is_saf, e.is_cloud, e.open_count, e.tag_color
            FROM entries e
            INNER JOIN dirs d ON d.id = e.dir_id
            INNER JOIN mime_types m ON m.id = e.mime_id
            WHERE ${conditions.joinToString(" AND ")}
            ORDER BY e.open_count DESC, e.mtime DESC
            LIMIT ?;
        """.trimIndent()
        args.add(limit.toLong())

        val result = mutableListOf<FileEntry>()
        conn.prepare(sql).use { stmt ->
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

    suspend fun recordOpenStat(path: String, timestampMillis: Long = System.currentTimeMillis()) = withWriteRecovery { conn ->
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

    suspend fun setFileTag(path: String, tagColor: Int) = withWriteRecovery { conn ->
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

    fun getTagColorFast(path: String): Int = inMemoryTags[path] ?: 0

    suspend fun saveFolderPreference(pref: FolderPreference) = withWriteRecovery { conn ->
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

    suspend fun getFolderPreference(path: String): FolderPreference? = withReadRecovery { conn ->
        conn.prepare(
            "SELECT view_mode, sort_field, sort_dir, show_hidden FROM folder_prefs WHERE path = ?;"
        ).use { stmt ->
            stmt.bindText(1, path)
            if (!stmt.step()) return@withReadRecovery null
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

    suspend fun countTotalIndexedEntries(): Long = withReadRecovery { conn ->
        conn.prepare("SELECT COUNT(*) FROM entries WHERE is_trashed = 0;").use { stmt ->
            if (stmt.step()) stmt.getLong(0) else 0L
        }
    }

    suspend fun saveIndexCheckpoint(key: String, value: String) = withWriteRecovery { conn ->
        conn.prepare(
            "INSERT INTO index_state(key, value) VALUES (?, ?) ON CONFLICT(key) DO UPDATE SET value = excluded.value;"
        ).use { stmt ->
            stmt.bindText(1, key)
            stmt.bindText(2, value)
            stmt.step()
        }
    }

    suspend fun getIndexCheckpoint(key: String): String? = withReadRecovery { conn ->
        conn.prepare("SELECT value FROM index_state WHERE key = ?;").use { stmt ->
            stmt.bindText(1, key)
            if (stmt.step()) stmt.getText(0) else null
        }
    }

    suspend fun addSearchHistory(query: String) = withWriteRecovery { conn ->
        if (query.isBlank()) return@withWriteRecovery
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

    suspend fun getSearchHistory(limit: Int = 12): List<String> = withReadRecovery { conn ->
        val list = mutableListOf<String>()
        conn.prepare("SELECT query FROM search_history ORDER BY searched_at DESC LIMIT ?;").use { stmt ->
            stmt.bindLong(1, limit.toLong())
            while (stmt.step()) list.add(stmt.getText(0))
        }
        list
    }

    suspend fun clearSearchHistory() = withWriteRecovery { conn ->
        conn.execSQL("DELETE FROM search_history;")
    }

    data class TrashInsertRow(
        val originalPath: String,
        val trashPath: String,
        val name: String,
        val size: Long,
        val isDir: Boolean,
        val deletedAtMillis: Long = System.currentTimeMillis(),
    )

    suspend fun insertTrashEntry(
        originalPath: String,
        trashPath: String,
        name: String,
        size: Long,
        isDir: Boolean,
    ) = insertTrashEntries(
        listOf(
            TrashInsertRow(
                originalPath = originalPath,
                trashPath = trashPath,
                name = name,
                size = size,
                isDir = isDir,
            )
        )
    )

    suspend fun insertTrashEntries(rows: List<TrashInsertRow>) = withWriteRecovery { conn ->
        if (rows.isEmpty()) return@withWriteRecovery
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

    suspend fun getTrashEntries(): List<TrashEntry> = withReadRecovery { conn ->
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
        list
    }

    suspend fun deleteTrashRow(id: Long) = withWriteRecovery { conn ->
        conn.prepare("DELETE FROM trash WHERE id = ?;").use { stmt ->
            stmt.bindLong(1, id)
            stmt.step()
        }
    }

    suspend fun clearAllTrash() = withWriteRecovery { conn ->
        conn.execSQL("DELETE FROM trash;")
    }

    suspend fun deleteExpiredTrash(cutoffMillis: Long): List<TrashEntry> = withWriteRecovery { conn ->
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
        if (expired.isNotEmpty()) {
            conn.prepare("DELETE FROM trash WHERE deleted_at < ?;").use { stmt ->
                stmt.bindLong(1, cutoffMillis)
                stmt.step()
            }
        }
        expired
    }

    suspend fun queryStorageAnalysisFromIndex(rootPath: String): StorageAnalysisSnapshot = withReadRecovery { conn ->
        val cleanRoot = cleanDirPath(rootPath)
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
                val cat = idToCategory(stmt.getLong(0).toInt())
                val bytes = stmt.getLong(1)
                if (bytes > 0L) {
                    categorySizes[cat] = bytes
                    totalScannedBytes += bytes
                }
            }
        }

        // Immediate child folders + recursive size aggregation via dirs table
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

        // Uses partial index idx_entries_large_size (is_dir = 0 AND is_trashed = 0 AND size >= 1MB)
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
              AND e.size >= $PARTIAL_LARGE_FILE_BYTES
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
                largeFiles.add(readEntryRow(stmt))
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
            stmt.bindLong(1, categoryToId(FileCategory.APK).toLong())
            stmt.bindText(2, cleanRoot)
            stmt.bindText(3, prefixLike)
            while (stmt.step()) {
                apkFiles.add(readEntryRow(stmt))
            }
        }

        StorageAnalysisSnapshot(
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

    suspend fun getPinnedFolders(): List<Pair<String, String>> = withReadRecovery { conn ->
        val list = mutableListOf<Pair<String, String>>()
        conn.prepare("SELECT path, label FROM pinned_folders ORDER BY pinned_at DESC;").use { stmt ->
            while (stmt.step()) list.add(stmt.getText(0) to stmt.getText(1))
        }
        list
    }

    suspend fun togglePinFolder(path: String, label: String): Boolean = withWriteRecovery { conn ->
        val exists = conn.prepare("SELECT 1 FROM pinned_folders WHERE path = ?;").use { stmt ->
            stmt.bindText(1, path)
            stmt.step()
        }
        if (exists) {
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

    suspend fun getExcludedPaths(): List<String> = withReadRecovery { conn ->
        val list = mutableListOf<String>()
        conn.prepare("SELECT path FROM excluded_paths ORDER BY path ASC;").use { stmt ->
            while (stmt.step()) list.add(stmt.getText(0))
        }
        list
    }

    suspend fun addExcludedPath(path: String) = withWriteRecovery { conn ->
        conn.prepare("INSERT OR IGNORE INTO excluded_paths(path) VALUES (?);").use { stmt ->
            stmt.bindText(1, path)
            stmt.step()
        }
    }

    suspend fun removeExcludedPath(path: String) = withWriteRecovery { conn ->
        conn.prepare("DELETE FROM excluded_paths WHERE path = ?;").use { stmt ->
            stmt.bindText(1, path)
            stmt.step()
        }
    }

    suspend fun clearAllIndexData(keepBulkModePrepared: Boolean = false) = withBothLocks {
        isBulkIndexingActive = false
        try {
            // Drop FTS5 triggers, virtual table, and secondary indexes BEFORE clearing rows
            dropFtsTriggers()
            dropSecondaryIndexes()
            runCatching { connection.execSQL("DROP TABLE IF EXISTS entries_fts;") }
            connection.execSQL("BEGIN IMMEDIATE;")
            try {
                connection.execSQL("DELETE FROM entries;")
                connection.execSQL("DELETE FROM dirs;")
                connection.execSQL("DELETE FROM mime_types;")
                connection.prepare("INSERT OR IGNORE INTO mime_types(mime) VALUES (?);").use { stmt ->
                    stmt.bindText(1, DEFAULT_MIME)
                    stmt.step()
                }
                connection.execSQL("DELETE FROM index_state;")
                connection.execSQL("DELETE FROM open_stats;")
                connection.execSQL("DELETE FROM search_history;")
                if (keepBulkModePrepared) {
                    connection.execSQL(
                        "INSERT INTO index_state(key, value) VALUES ('bulk_in_progress', '1') ON CONFLICT(key) DO UPDATE SET value = '1';"
                    )
                }
                connection.execSQL("COMMIT;")
            } catch (t: Throwable) {
                runCatching { connection.execSQL("ROLLBACK;") }
                throw t
            }
            reloadLookupCachesLocked()
            fts5Available = createFtsTableIfNeeded()
            if (keepBulkModePrepared) {
                isBulkIndexingActive = true
                compactDatabaseLocked(forceVacuum = false)
            } else {
                createSecondaryIndexes()
                if (fts5Available) {
                    createFtsTriggers()
                }
                compactDatabaseLocked(forceVacuum = true)
            }
        } catch (t: Throwable) {
            isBulkIndexingActive = false
            if (isCorruptionError(t)) {
                rebuildFreshDatabaseFileSync(preserveUserTables = true)
            } else {
                throw t
            }
        }
    }

    /**
     * Reclaims SQLite freelist pages and truncates the -wal file so User Data never balloons
     * across app updates or bulk index rebuilds.
     */
    suspend fun compactDatabase(forceVacuum: Boolean = false) = withBothLocks {
        compactDatabaseLocked(forceVacuum = forceVacuum)
    }

    suspend fun compactIfBloated(
        walThresholdBytes: Long = 8L * 1024L * 1024L,
        freelistPagesThreshold: Long = 512L,
    ): Boolean = withBothLocks {
        if (isMemoryDb || isBulkIndexingActive) return@withBothLocks false
        val walSize = runCatching { File("$dbPath-wal").length() }.getOrDefault(0L)
        val freelistPages = runCatching {
            connection.prepare("PRAGMA freelist_count;").use { stmt ->
                if (stmt.step()) stmt.getLong(0) else 0L
            }
        }.getOrDefault(0L)
        if (walSize >= walThresholdBytes || freelistPages >= freelistPagesThreshold) {
            compactDatabaseLocked(forceVacuum = false)
            true
        } else {
            false
        }
    }

    private fun compactDatabaseLocked(forceVacuum: Boolean) {
        if (isMemoryDb) return
        runCatching { readConnection.close() }
        try {
            runCatching { connection.execSQL("PRAGMA wal_checkpoint(TRUNCATE);") }
            if (forceVacuum) {
                runCatching { connection.execSQL("VACUUM;") }
                runCatching { connection.execSQL("PRAGMA wal_checkpoint(TRUNCATE);") }
            } else {
                val freelistPages = runCatching {
                    connection.prepare("PRAGMA freelist_count;").use { stmt ->
                        if (stmt.step()) stmt.getLong(0) else 0L
                    }
                }.getOrDefault(0L)
                if (freelistPages > 32L) {
                    runCatching { connection.execSQL("PRAGMA incremental_vacuum;") }
                    runCatching { connection.execSQL("PRAGMA wal_checkpoint(TRUNCATE);") }
                }
            }
        } finally {
            readConnection = driver.open(dbPath)
            configureConnectionPragmas(readConnection, readOnly = true)
        }
    }

    private fun readEntryRow(stmt: SQLiteStatement): FileEntry {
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
            category = idToCategory(stmt.getLong(10).toInt()),
            mimeType = stmt.getText(11),
            isSafUri = stmt.getLong(12) != 0L,
            isCloudOnly = stmt.getLong(13) != 0L,
            openCount = stmt.getLong(14).toInt(),
            tagColor = stmt.getLong(15).toInt(),
        )
    }

    override fun close() {
        if (!isInitialized) return
        if (!isMemoryDb) {
            runCatching { readConnection.close() }
        }
        runCatching { connection.close() }
        dirPathToId.clear()
        mimeToId.clear()
        isInitialized = false
    }
}
