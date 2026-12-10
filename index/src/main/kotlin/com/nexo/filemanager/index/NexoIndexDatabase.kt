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
import java.io.File

/**
 * High-throughput Bundled SQLite FTS5 + B-tree index database with:
 * - Concurrent read connection (WAL + query_only) so UI browse/search never blocks on background indexing
 * - Name-only FTS5 trigram index (5-8x smaller write amplification vs indexing full paths)
 * - Bulk-index mode (suspends triggers & non-browse secondary indexes during rebuild, then single-pass FTS rebuild)
 * - Automatic corruption detection & self-healing database recovery preserving user trash, pins, and folder prefs
 */
class NexoIndexDatabase(
    private val dbPath: String,
    private val driver: SQLiteDriver = BundledSQLiteDriver(),
) : Closeable {
    private val dbMutex = Mutex()
    private val isMemoryDb: Boolean = dbPath == ":memory:" || dbPath.startsWith("file::memory:")
    private val readMutex: Mutex = if (isMemoryDb) dbMutex else Mutex()

    private var connection: SQLiteConnection = driver.open(dbPath)
    private var readConnection: SQLiteConnection = if (isMemoryDb) connection else driver.open(dbPath)

    private var fts5Available: Boolean = true

    @Volatile
    private var isBulkIndexingActive: Boolean = false

    private data class RescuedUserData(
        val pinnedFolders: List<Triple<String, String, Long>> = emptyList(),
        val trashEntries: List<TrashEntry> = emptyList(),
        val folderPrefs: List<FolderPreference> = emptyList(),
        val excludedPaths: List<String> = emptyList(),
    )

    init {
        openAndInitializeSafely()
    }

    private fun openAndInitializeSafely() {
        try {
            initializeSchemaInternal(runIntegrityCheck = true)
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
        return if (isMemoryDb) {
            dbMutex.withLock { block() }
        } else {
            dbMutex.withLock {
                readMutex.withLock { block() }
            }
        }
    }

    private suspend inline fun <T> withWriteRecovery(crossinline block: (SQLiteConnection) -> T): T {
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

        return RescuedUserData(
            pinnedFolders = pins,
            trashEntries = trash,
            folderPrefs = prefs,
            excludedPaths = excluded,
        )
    }

    private fun restoreRescuedUserData(data: RescuedUserData) {
        if (data.pinnedFolders.isEmpty() &&
            data.trashEntries.isEmpty() &&
            data.folderPrefs.isEmpty() &&
            data.excludedPaths.isEmpty()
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
        connection = driver.open(dbPath)
        readConnection = if (isMemoryDb) connection else driver.open(dbPath)
        initializeSchemaInternal(runIntegrityCheck = false)
        restoreRescuedUserData(rescued)
    }

    private fun initializeSchemaInternal(runIntegrityCheck: Boolean) {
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

        createPrimaryBrowseIndex()
        createSecondaryIndexes()

        // Migrate legacy (name, path) FTS5 table to fast name-only FTS5 table if present
        val existingFtsSql = runCatching {
            connection.prepare("SELECT sql FROM sqlite_master WHERE type='table' AND name='entries_fts';").use { stmt ->
                if (stmt.step()) stmt.getText(0) else null
            }
        }.getOrNull()

        val hasLegacyPathFts = existingFtsSql != null && existingFtsSql.contains("path")
        if (hasLegacyPathFts) {
            dropFtsTriggers()
            runCatching { connection.execSQL("DROP TABLE IF EXISTS entries_fts;") }
        }

        fts5Available = createFtsTableIfNeeded()

        if (fts5Available) {
            createFtsTriggers()
            if (hasLegacyPathFts) {
                connection.execSQL("INSERT INTO entries_fts(entries_fts) VALUES('rebuild');")
            }
        }

        connection.execSQL(
            """
            CREATE TABLE IF NOT EXISTS dir_mtimes (
                path TEXT PRIMARY KEY,
                mtime INTEGER NOT NULL,
                volume_id TEXT NOT NULL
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

        if (runIntegrityCheck) {
            val checkResult = connection.prepare("PRAGMA quick_check(1);").use { stmt ->
                if (stmt.step()) stmt.getText(0) else "error"
            }
            if (!checkResult.equals("ok", ignoreCase = true)) {
                error("SQLite database integrity check failed: $checkResult (database disk image is malformed)")
            }

            if (fts5Available) {
                val bulkInterrupted = runCatching {
                    connection.prepare("SELECT value FROM index_state WHERE key = 'bulk_in_progress';").use { stmt ->
                        stmt.step() && stmt.getText(0) == "1"
                    }
                }.getOrDefault(false)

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
        }

        if (!isMemoryDb) {
            configureConnectionPragmas(readConnection, readOnly = true)
        }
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
        connection.execSQL("CREATE INDEX IF NOT EXISTS idx_entries_parent ON entries(parent_path, is_trashed, is_dir, name);")
    }

    private fun createSecondaryIndexes() {
        connection.execSQL("CREATE INDEX IF NOT EXISTS idx_entries_cat ON entries(category, mtime DESC);")
        connection.execSQL("CREATE INDEX IF NOT EXISTS idx_entries_mtime ON entries(mtime DESC);")
        connection.execSQL("CREATE INDEX IF NOT EXISTS idx_entries_size ON entries(size DESC);")
    }

    private fun dropSecondaryIndexes() {
        connection.execSQL("DROP INDEX IF EXISTS idx_entries_cat;")
        connection.execSQL("DROP INDEX IF EXISTS idx_entries_mtime;")
        connection.execSQL("DROP INDEX IF EXISTS idx_entries_size;")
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
     * and non-browse secondary B-tree indexes. Keeps idx_entries_parent active for instant UI browsing.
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

    suspend fun getAllDirMtimes(volumeId: String? = null): Map<String, Long> = withReadRecovery { conn ->
        val result = HashMap<String, Long>(1024)
        val sql = if (volumeId != null) {
            "SELECT path, mtime FROM dir_mtimes WHERE volume_id = ?;"
        } else {
            "SELECT path, mtime FROM dir_mtimes;"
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
                val clean = rawPath.trimEnd('/').ifEmpty { rawPath }
                val childPattern = "$clean/%"
                conn.prepare("DELETE FROM entries WHERE path = ? OR path LIKE ? OR parent_path = ? OR parent_path LIKE ?;").use { stmt ->
                    stmt.bindText(1, clean)
                    stmt.bindText(2, childPattern)
                    stmt.bindText(3, clean)
                    stmt.bindText(4, childPattern)
                    stmt.step()
                }
                conn.prepare("DELETE FROM dir_mtimes WHERE path = ? OR path LIKE ?;").use { stmt ->
                    stmt.bindText(1, clean)
                    stmt.bindText(2, childPattern)
                    stmt.step()
                }
                conn.prepare("DELETE FROM open_stats WHERE path = ? OR path LIKE ?;").use { stmt ->
                    stmt.bindText(1, clean)
                    stmt.bindText(2, childPattern)
                    stmt.step()
                }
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
        val selectSql = "SELECT path FROM entries WHERE parent_path = ? AND is_trashed = 0;"
        val deleteSql = "DELETE FROM entries WHERE path = ?;"
        connection.prepare(selectSql).use { selStmt ->
            connection.prepare(deleteSql).use { delStmt ->
                for ((parentPath, currentChildPaths) in pruneDirs) {
                    val stalePaths = mutableListOf<String>()
                    selStmt.bindText(1, parentPath)
                    while (selStmt.step()) {
                        val existingPath = selStmt.getText(0)
                        if (existingPath !in currentChildPaths) {
                            stalePaths.add(existingPath)
                        }
                    }
                    selStmt.reset()

                    for (stale in stalePaths) {
                        delStmt.bindText(1, stale)
                        delStmt.step()
                        delStmt.reset()
                    }
                }
            }
        }
    }

    private fun upsertDirMtimesInternal(dirMtimes: List<Pair<String, Long>>, volumeId: String) {
        val sql = """
            INSERT INTO dir_mtimes(path, mtime, volume_id)
            VALUES (?, ?, ?)
            ON CONFLICT(path) DO UPDATE SET
                mtime = excluded.mtime,
                volume_id = excluded.volume_id
            WHERE excluded.mtime != dir_mtimes.mtime;
        """.trimIndent()
        connection.prepare(sql).use { stmt ->
            for ((path, mtime) in dirMtimes) {
                if (mtime <= 0L) continue
                stmt.bindText(1, path)
                stmt.bindLong(2, mtime)
                stmt.bindText(3, volumeId)
                stmt.step()
                stmt.reset()
            }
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
                is_trashed = 0
            WHERE excluded.mtime != entries.mtime
               OR excluded.size != entries.size
               OR excluded.is_dir != entries.is_dir
               OR excluded.is_hidden != entries.is_hidden
               OR entries.is_trashed != 0;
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
    ): List<FileEntry> = withReadRecovery { conn ->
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
        conn.prepare(sql).use { stmt ->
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
    ): List<FileEntry> = withReadRecovery { conn ->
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
        conn.prepare(sql).use { stmt ->
            stmt.bindText(1, category.name)
            stmt.bindLong(2, limit.toLong())
            while (stmt.step()) {
                result.add(readEntryRow(stmt))
            }
        }
        result
    }

    suspend fun queryRecentFiles(limit: Int = 20): List<FileEntry> = withReadRecovery { conn ->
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
        conn.prepare(sql).use { stmt ->
            stmt.bindLong(1, limit.toLong())
            while (stmt.step()) result.add(readEntryRow(stmt))
        }
        result
    }

    suspend fun queryFrequentFiles(limit: Int = 20): List<FileEntry> = withReadRecovery { conn ->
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
        conn.prepare(sql).use { stmt ->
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
    ): List<FileEntry> = withReadRecovery { conn ->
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
        conn.prepare(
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

    suspend fun insertTrashEntry(
        originalPath: String,
        trashPath: String,
        name: String,
        size: Long,
        isDir: Boolean,
    ) = withWriteRecovery { conn ->
        conn.prepare(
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
            // Drop FTS5 triggers, virtual table, and secondary indexes BEFORE DELETE FROM entries
            // to prevent SQLITE_CORRUPT and avoid slow per-row index/FTS updates.
            dropFtsTriggers()
            dropSecondaryIndexes()
            runCatching { connection.execSQL("DROP TABLE IF EXISTS entries_fts;") }
            connection.execSQL("BEGIN IMMEDIATE;")
            try {
                connection.execSQL("DELETE FROM entries;")
                connection.execSQL("DELETE FROM dir_mtimes;")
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
            fts5Available = createFtsTableIfNeeded()
            if (keepBulkModePrepared) {
                isBulkIndexingActive = true
            } else {
                createSecondaryIndexes()
                if (fts5Available) {
                    createFtsTriggers()
                }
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
        if (!isMemoryDb) {
            runCatching { readConnection.close() }
        }
        runCatching { connection.close() }
    }
}
