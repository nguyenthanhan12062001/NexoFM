package com.nexo.filemanager.index

import androidx.sqlite.SQLiteConnection
import androidx.sqlite.SQLiteDriver
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.execSQL
import com.nexo.filemanager.core.model.FileCategory
import com.nexo.filemanager.core.model.FileEntry
import com.nexo.filemanager.core.model.FolderPreference
import com.nexo.filemanager.core.model.HomeCategorySummary
import com.nexo.filemanager.core.model.SortSpec
import com.nexo.filemanager.core.model.StorageAnalysisSnapshot
import com.nexo.filemanager.core.model.TrashEntry
import com.nexo.filemanager.core.search.ParsedSearchQuery
import com.nexo.filemanager.core.search.SearchScope
import com.nexo.filemanager.index.NexoIndexSchemaManager.DEFAULT_MIME
import com.nexo.filemanager.index.NexoIndexSchemaManager.SCHEMA_VERSION
import com.nexo.filemanager.index.NexoIndexSchemaManager.cleanDirPath
import com.nexo.filemanager.index.NexoIndexSchemaManager.configureConnectionPragmas
import com.nexo.filemanager.index.NexoIndexSchemaManager.createAuxiliaryTables
import com.nexo.filemanager.index.NexoIndexSchemaManager.createFtsTableIfNeeded
import com.nexo.filemanager.index.NexoIndexSchemaManager.createFtsTriggers
import com.nexo.filemanager.index.NexoIndexSchemaManager.createNormalizedCoreTables
import com.nexo.filemanager.index.NexoIndexSchemaManager.createPrimaryBrowseIndex
import com.nexo.filemanager.index.NexoIndexSchemaManager.createSecondaryIndexes
import com.nexo.filemanager.index.NexoIndexSchemaManager.dirBaseName
import com.nexo.filemanager.index.NexoIndexSchemaManager.dirParentPathOrNull
import com.nexo.filemanager.index.NexoIndexSchemaManager.dropFtsTriggers
import com.nexo.filemanager.index.NexoIndexSchemaManager.dropSecondaryIndexes
import com.nexo.filemanager.index.NexoIndexSchemaManager.isCorruptionError
import com.nexo.filemanager.index.NexoIndexSchemaManager.migrateV1ToV2Locked
import com.nexo.filemanager.index.NexoIndexSchemaManager.migrateV2ToV3Locked
import com.nexo.filemanager.index.NexoIndexSchemaManager.purgeNoiseAndThumbArtifactsLocked
import com.nexo.filemanager.index.NexoIndexSchemaManager.rescueUserDataBeforeRebuild
import com.nexo.filemanager.index.NexoIndexSchemaManager.restoreRescuedUserData
import com.nexo.filemanager.index.NexoIndexSchemaManager.tableExists
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.Closeable
import java.io.File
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
 * - Covering directory browse indexes and keyset cursor pagination (`queryDirectoryKeyset`)
 * - Partial large-file index (`size >= 1MB`) for Storage Analyzer
 * - Deferred lazy initialization on IO + concurrent WAL `query_only` reader connection
 * - Automatic v1 -> v2 -> v3 migration and corruption self-healing recovery
 */
class NexoIndexDatabase(
    private val dbPath: String,
    private val driver: SQLiteDriver = BundledSQLiteDriver(),
) : Closeable {

    private val initMutex = Mutex()
    private val dbMutex = Mutex()
    private val isMemoryDb: Boolean = dbPath == ":memory:" || dbPath.startsWith("file::memory:")
    private val readMutex: Mutex = if (isMemoryDb) dbMutex else Mutex()
    private val bgReadMutex: Mutex = if (isMemoryDb) dbMutex else Mutex()

    @Volatile
    private var isInitialized: Boolean = false
    private lateinit var connection: SQLiteConnection
    private lateinit var readConnection: SQLiteConnection
    private lateinit var bgReadConnection: SQLiteConnection

    private var fts5Available: Boolean = true
    private val inMemoryTags = ConcurrentHashMap<String, Int>()
    private val dirPathToId = ConcurrentHashMap<String, Long>()
    private val mimeToId = ConcurrentHashMap<String, Long>()

    @Volatile
    private var isBulkIndexingActive: Boolean = false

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
        bgReadConnection = if (isMemoryDb) connection else driver.open(dbPath)
        try {
            initializeSchemaInternal(runIntegrityCheck = false)
        } catch (t: Throwable) {
            if (!isCorruptionError(t) && t !is IllegalStateException) {
                throw t
            }
            rebuildFreshDatabaseFileSync(preserveUserTables = true)
        }
    }

    private suspend inline fun <T> withBothLocks(crossinline block: () -> T): T {
        ensureInitialized()
        return if (isMemoryDb) {
            dbMutex.withLock { block() }
        } else {
            dbMutex.withLock {
                readMutex.withLock {
                    bgReadMutex.withLock { block() }
                }
            }
        }
    }

    internal suspend fun <T> withExternalWrite(block: (SQLiteConnection) -> T): T =
        withWriteRecovery { conn -> block(conn) }

    internal suspend fun <T> withExternalRead(block: (SQLiteConnection) -> T): T =
        withReadRecovery { conn -> block(conn) }

    internal suspend fun <T> withExternalBackgroundRead(block: (SQLiteConnection) -> T): T =
        withBackgroundReadRecovery { conn -> block(conn) }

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
                        bgReadMutex.withLock {
                            rebuildFreshDatabaseFileSync(preserveUserTables = true)
                        }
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

    private suspend inline fun <T> withBackgroundReadRecovery(crossinline block: (SQLiteConnection) -> T): T {
        ensureInitialized()
        try {
            return bgReadMutex.withLock { block(bgReadConnection) }
        } catch (t: Throwable) {
            if (!isCorruptionError(t)) throw t
            withBothLocks {
                rebuildFreshDatabaseFileSync(preserveUserTables = true)
            }
            return bgReadMutex.withLock { block(bgReadConnection) }
        }
    }

    private fun rebuildFreshDatabaseFileSync(preserveUserTables: Boolean) {
        val rescued = if (preserveUserTables) {
            rescueUserDataBeforeRebuild(connection)
        } else {
            NexoIndexSchemaManager.RescuedUserData()
        }

        if (!isMemoryDb) {
            runCatching { readConnection.close() }
            runCatching { bgReadConnection.close() }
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
        bgReadConnection = if (isMemoryDb) connection else driver.open(dbPath)
        initializeSchemaInternal(runIntegrityCheck = false)
        restoreRescuedUserData(connection, rescued, inMemoryTags)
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
        if (tableExists(connection, "entries")) {
            val existingColumns = HashSet<String>()
            connection.prepare("PRAGMA table_info(entries);").use { stmt ->
                while (stmt.step()) {
                    existingColumns.add(stmt.getText(1))
                }
            }
            if ("parent_path" in existingColumns || "path" in existingColumns || "category" in existingColumns) {
                migrateV1ToV2Locked(connection, existingColumns, dirPathToId)
                migratedFromV1 = true
            } else if ("name_lower" !in existingColumns) {
                needsV2ToV3Backfill = true
            }
        }

        createNormalizedCoreTables(connection)
        if (needsV2ToV3Backfill) {
            migrateV2ToV3Locked(connection)
        }
        createPrimaryBrowseIndex(connection)
        createSecondaryIndexes(connection)
        reloadLookupCachesLocked()

        val existingFtsSql = runCatching {
            connection.prepare("SELECT sql FROM sqlite_master WHERE type='table' AND name='entries_fts';").use { stmt ->
                if (stmt.step()) stmt.getText(0) else null
            }
        }.getOrNull()

        val hasLegacyPathFts = existingFtsSql != null && existingFtsSql.contains("path")
        if (hasLegacyPathFts || migratedFromV1) {
            dropFtsTriggers(connection)
            runCatching { connection.execSQL("DROP TABLE IF EXISTS entries_fts;") }
        }

        fts5Available = createFtsTableIfNeeded(connection)
        if (fts5Available) {
            createFtsTriggers(connection)
            if (hasLegacyPathFts || migratedFromV1) {
                connection.execSQL("INSERT INTO entries_fts(entries_fts) VALUES('rebuild');")
            }
        }

        purgeNoiseAndThumbArtifactsLocked(connection)

        inMemoryTags.clear()
        runCatching {
            connection.prepare("SELECT path, tag_color FROM file_tags WHERE tag_color > 0;").use { stmt ->
                while (stmt.step()) {
                    inMemoryTags[stmt.getText(0)] = stmt.getLong(1).toInt()
                }
            }
        }

        createAuxiliaryTables(connection)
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
                    runCatching { bgReadConnection.close() }
                    connection.execSQL("PRAGMA wal_checkpoint(TRUNCATE);")
                    connection.execSQL("PRAGMA auto_vacuum = INCREMENTAL;")
                    connection.execSQL("VACUUM;")
                    connection.execSQL("PRAGMA wal_checkpoint(TRUNCATE);")
                }
                readConnection = driver.open(dbPath)
                bgReadConnection = driver.open(dbPath)
            }
            configureConnectionPragmas(readConnection, readOnly = true)
            configureConnectionPragmas(bgReadConnection, readOnly = true)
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
            if (parentId != null) ins.bindLong(1, parentId) else ins.bindNull(1)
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
        dropFtsTriggers(connection)
        runCatching { connection.execSQL("DROP TABLE IF EXISTS entries_fts;") }
        fts5Available = createFtsTableIfNeeded(connection)
        if (fts5Available) {
            createFtsTriggers(connection)
            if (rebuild) {
                connection.execSQL("INSERT INTO entries_fts(entries_fts) VALUES('rebuild');")
            }
        }
    }

    suspend fun beginBulkIndex() = withWriteRecovery { conn ->
        if (isBulkIndexingActive) return@withWriteRecovery
        isBulkIndexingActive = true
        runCatching {
            conn.execSQL(
                "INSERT INTO index_state(key, value) VALUES ('bulk_in_progress', '1') ON CONFLICT(key) DO UPDATE SET value = '1';"
            )
        }
        dropFtsTriggers(conn)
        dropSecondaryIndexes(conn)
    }

    suspend fun endBulkIndex(rebuildFts: Boolean = true) = withBothLocks {
        if (!isBulkIndexingActive) return@withBothLocks
        try {
            try {
                createSecondaryIndexes(connection)
                NexoIndexStatsDao.syncOpenStatsIntoEntries(connection, dirPathToId)
                if (fts5Available) {
                    if (rebuildFts) {
                        val rebuildOk = runCatching {
                            createFtsTriggers(connection)
                            connection.execSQL("INSERT INTO entries_fts(entries_fts) VALUES('rebuild');")
                            true
                        }.getOrDefault(false)
                        if (!rebuildOk) {
                            repairFtsIndexInternal(rebuild = true)
                        }
                    } else {
                        createFtsTriggers(connection)
                    }
                }
                connection.execSQL(
                    "INSERT INTO index_state(key, value) VALUES ('bulk_in_progress', '0') ON CONFLICT(key) DO UPDATE SET value = '0';"
                )
                runCatching {
                    NexoIndexCleanupDao.purgeOrphanDirs(connection)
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

    suspend fun getAllDirMtimes(volumeId: String? = null): Map<String, Long> = withReadRecovery { conn ->
        NexoIndexStatsDao.getAllDirMtimes(conn, volumeId)
    }

    suspend fun replaceDirectoryEntries(parentPath: String, entries: List<FileEntry>) = withWriteRecovery { conn ->
        conn.execSQL("BEGIN IMMEDIATE;")
        try {
            val currentPaths = entries.mapTo(HashSet(entries.size * 2 + 1)) { it.path }
            NexoIndexStatsDao.pruneMissingDirectoryEntries(conn, listOf(parentPath to currentPaths), dirPathToId)
            if (entries.isNotEmpty()) {
                NexoIndexStatsDao.upsertEntries(conn, entries, inMemoryTags, ::ensureDirIdLocked, ::ensureMimeIdLocked)
            }
            conn.execSQL("COMMIT;")
        } catch (t: Throwable) {
            runCatching { conn.execSQL("ROLLBACK;") }
            throw t
        }
    }

    suspend fun deleteEntriesByPaths(paths: List<String>) = withWriteRecovery { conn ->
        NexoIndexStatsDao.deleteEntriesByPaths(conn, paths, dirPathToId)
    }

    suspend fun upsertEntriesBatch(entries: List<FileEntry>) = withWriteRecovery { conn ->
        if (entries.isEmpty()) return@withWriteRecovery
        conn.execSQL("BEGIN IMMEDIATE;")
        try {
            NexoIndexStatsDao.upsertEntries(conn, entries, inMemoryTags, ::ensureDirIdLocked, ::ensureMimeIdLocked)
            conn.execSQL("COMMIT;")
        } catch (t: Throwable) {
            runCatching { conn.execSQL("ROLLBACK;") }
            throw t
        }
    }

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
                NexoIndexStatsDao.pruneMissingDirectoryEntries(conn, pruneDirs, dirPathToId)
            }
            if (entries.isNotEmpty()) {
                NexoIndexStatsDao.upsertEntries(conn, entries, inMemoryTags, ::ensureDirIdLocked, ::ensureMimeIdLocked)
            }
            if (dirMtimes.isNotEmpty()) {
                NexoIndexStatsDao.upsertDirMtimes(conn, dirMtimes, volumeId, dirPathToId)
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

    suspend fun queryDirectoryPaginated(
        parentPath: String,
        sortSpec: SortSpec,
        showHidden: Boolean,
        limit: Int = 500,
        offset: Int = 0,
    ): List<FileEntry> = withReadRecovery { conn ->
        NexoIndexQueryDao.queryDirectoryPaginated(conn, parentPath, sortSpec, showHidden, limit, offset)
    }

    suspend fun queryDirectoryKeyset(
        parentPath: String,
        sortSpec: SortSpec,
        showHidden: Boolean,
        limit: Int = 500,
        cursor: DirectoryKeysetCursor? = null,
    ): Pair<List<FileEntry>, DirectoryKeysetCursor?> = withReadRecovery { conn ->
        NexoIndexQueryDao.queryDirectoryKeyset(conn, parentPath, sortSpec, showHidden, limit, cursor)
    }

    suspend fun queryByCategory(
        category: FileCategory,
        limit: Int = 300,
    ): List<FileEntry> = withReadRecovery { conn ->
        NexoIndexQueryDao.queryByCategory(conn, category, limit)
    }

    suspend fun queryRecentFiles(limit: Int = 20): List<FileEntry> = withBackgroundReadRecovery { conn ->
        NexoIndexQueryDao.queryRecentFiles(conn, limit)
    }

    suspend fun queryFrequentFiles(limit: Int = 20): List<FileEntry> = withBackgroundReadRecovery { conn ->
        NexoIndexQueryDao.queryFrequentFiles(conn, limit)
    }

    suspend fun queryTaggedFiles(limit: Int = 200): List<FileEntry> = withBackgroundReadRecovery { conn ->
        NexoIndexQueryDao.queryTaggedFiles(conn, limit)
    }

    suspend fun queryHomeCategorySummary(): HomeCategorySummary = withBackgroundReadRecovery { conn ->
        NexoIndexMaintenanceDao.queryHomeCategorySummary(conn)
    }

    suspend fun searchEntries(
        parsed: ParsedSearchQuery,
        scope: SearchScope,
        currentFolderPath: String,
        boostFrequent: Boolean = true,
        limit: Int = 250,
    ): List<FileEntry> = withReadRecovery { conn ->
        NexoIndexQueryDao.searchEntries(
            conn = conn,
            parsed = parsed,
            scope = scope,
            currentFolderPath = currentFolderPath,
            boostFrequent = boostFrequent,
            limit = limit,
            fts5Enabled = fts5Available && !isBulkIndexingActive,
        )
    }

    suspend fun queryFuzzyCandidates(
        parsed: ParsedSearchQuery,
        scope: SearchScope,
        currentFolderPath: String,
        limit: Int = 20_000,
    ): List<FileEntry> = withReadRecovery { conn ->
        NexoIndexQueryDao.queryFuzzyCandidates(conn, parsed, scope, currentFolderPath, limit)
    }

    suspend fun recordOpenStat(path: String, timestampMillis: Long = System.currentTimeMillis()) = withWriteRecovery { conn ->
        NexoIndexStatsDao.recordOpenStat(conn, path, timestampMillis, dirPathToId)
    }

    suspend fun setFileTag(path: String, tagColor: Int) = withWriteRecovery { conn ->
        NexoIndexStatsDao.setFileTag(conn, path, tagColor, dirPathToId, inMemoryTags)
    }

    fun getTagColorFast(path: String): Int = inMemoryTags[path] ?: 0

    suspend fun saveFolderPreference(pref: FolderPreference) = withWriteRecovery { conn ->
        NexoIndexMaintenanceDao.saveFolderPreference(conn, pref)
    }

    suspend fun getFolderPreference(path: String): FolderPreference? = withReadRecovery { conn ->
        NexoIndexMaintenanceDao.getFolderPreference(conn, path)
    }

    suspend fun deleteFolderPreference(path: String) = withWriteRecovery { conn ->
        NexoIndexMaintenanceDao.deleteFolderPreference(conn, path)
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
        NexoIndexMaintenanceDao.addSearchHistory(conn, query)
    }

    suspend fun getSearchHistory(limit: Int = 12): List<String> = withReadRecovery { conn ->
        NexoIndexMaintenanceDao.getSearchHistory(conn, limit)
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
        NexoIndexMaintenanceDao.insertTrashEntries(conn, rows)
    }

    suspend fun getTrashEntries(): List<TrashEntry> = withReadRecovery { conn ->
        NexoIndexMaintenanceDao.getTrashEntries(conn)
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

    suspend fun getExpiredTrashEntries(cutoffMillis: Long): List<TrashEntry> = withReadRecovery { conn ->
        NexoIndexMaintenanceDao.getExpiredTrashEntries(conn, cutoffMillis)
    }

    suspend fun deleteTrashRowsByIds(ids: List<Long>) = withWriteRecovery { conn ->
        NexoIndexMaintenanceDao.deleteTrashRowsByIds(conn, ids)
    }

    suspend fun deleteExpiredTrash(cutoffMillis: Long): List<TrashEntry> = withWriteRecovery { conn ->
        NexoIndexMaintenanceDao.deleteExpiredTrash(conn, cutoffMillis)
    }

    suspend fun queryStorageAnalysisFromIndex(rootPath: String): StorageAnalysisSnapshot = withBackgroundReadRecovery { conn ->
        NexoIndexMaintenanceDao.queryStorageAnalysisFromIndex(conn, rootPath)
    }

    suspend fun getPinnedFolders(): List<Pair<String, String>> = withReadRecovery { conn ->
        NexoIndexMaintenanceDao.getPinnedFolders(conn)
    }

    suspend fun togglePinFolder(path: String, label: String): Boolean = withWriteRecovery { conn ->
        NexoIndexMaintenanceDao.togglePinFolder(conn, path, label)
    }

    suspend fun getExcludedPaths(): List<String> = withReadRecovery { conn ->
        NexoIndexMaintenanceDao.getExcludedPaths(conn)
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
            dropFtsTriggers(connection)
            dropSecondaryIndexes(connection)
            runCatching { connection.execSQL("DROP TABLE IF EXISTS entries_fts;") }
            NexoIndexCleanupDao.clearAllIndexTables(connection, keepBulkModePrepared)
            reloadLookupCachesLocked()
            fts5Available = createFtsTableIfNeeded(connection)
            if (keepBulkModePrepared) {
                isBulkIndexingActive = true
                compactDatabaseLocked(forceVacuum = false)
            } else {
                createSecondaryIndexes(connection)
                if (fts5Available) {
                    createFtsTriggers(connection)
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

    suspend fun compactDatabase(forceVacuum: Boolean = false) = withBothLocks {
        compactDatabaseLocked(forceVacuum = forceVacuum)
    }

    suspend fun queryFtsEntryCount(): Long = withBackgroundReadRecovery { conn ->
        if (!fts5Available) return@withBackgroundReadRecovery 0L
        NexoIndexCleanupDao.queryFtsEntryCount(conn)
    }

    suspend fun rebuildFtsAndVacuum(): Long = withBothLocks {
        if (fts5Available) {
            runCatching {
                connection.execSQL("INSERT INTO entries_fts(entries_fts) VALUES('rebuild');")
            }.onFailure {
                repairFtsIndexInternal(rebuild = true)
            }
        }
        val beforeBytes = if (isMemoryDb) 0L else runCatching { File(dbPath).length() + File("$dbPath-wal").length() }.getOrDefault(0L)
        compactDatabaseLocked(forceVacuum = true)
        val afterBytes = if (isMemoryDb) 0L else runCatching { File(dbPath).length() + File("$dbPath-wal").length() }.getOrDefault(0L)
        (beforeBytes - afterBytes).coerceAtLeast(0L)
    }

    suspend fun compactIfBloated(
        walThresholdBytes: Long = 8L * 1024L * 1024L,
        freelistPagesThreshold: Long = 512L,
    ): Boolean = withBothLocks {
        if (isMemoryDb || isBulkIndexingActive) return@withBothLocks false
        if (NexoIndexCleanupDao.isDatabaseBloated(connection, dbPath, walThresholdBytes, freelistPagesThreshold)) {
            compactDatabaseLocked(forceVacuum = false)
            true
        } else {
            false
        }
    }

    private fun compactDatabaseLocked(forceVacuum: Boolean) {
        if (isMemoryDb) return
        runCatching { readConnection.close() }
        runCatching { bgReadConnection.close() }
        try {
            NexoIndexCleanupDao.checkpointAndVacuum(connection, forceVacuum)
        } finally {
            readConnection = driver.open(dbPath)
            configureConnectionPragmas(readConnection, readOnly = true)
            bgReadConnection = driver.open(dbPath)
            configureConnectionPragmas(bgReadConnection, readOnly = true)
        }
    }

    override fun close() {
        if (!isInitialized) return
        if (!isMemoryDb) {
            runCatching { readConnection.close() }
            runCatching { bgReadConnection.close() }
        }
        runCatching { connection.close() }
        dirPathToId.clear()
        mimeToId.clear()
        isInitialized = false
    }
}
