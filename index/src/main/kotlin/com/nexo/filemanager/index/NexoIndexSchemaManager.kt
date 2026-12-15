package com.nexo.filemanager.index

import androidx.sqlite.SQLiteConnection
import androidx.sqlite.SQLiteStatement
import androidx.sqlite.execSQL
import com.nexo.filemanager.core.model.FileCategory
import com.nexo.filemanager.core.model.FileEntry
import com.nexo.filemanager.core.model.FolderPreference
import com.nexo.filemanager.core.model.SortDirection
import com.nexo.filemanager.core.model.SortField
import com.nexo.filemanager.core.model.SortSpec
import com.nexo.filemanager.core.model.TrashEntry
import com.nexo.filemanager.core.model.ViewMode
import java.util.concurrent.ConcurrentHashMap

internal object NexoIndexSchemaManager {
    const val SCHEMA_VERSION = 3L
    const val PARTIAL_LARGE_FILE_BYTES = 1024L * 1024L
    const val DEFAULT_MIME = "application/octet-stream"

    data class RescuedUserData(
        val pinnedFolders: List<Triple<String, String, Long>> = emptyList(),
        val trashEntries: List<TrashEntry> = emptyList(),
        val folderPrefs: List<FolderPreference> = emptyList(),
        val excludedPaths: List<String> = emptyList(),
        val fileTags: List<Triple<String, Int, Long>> = emptyList(),
    )

    fun cleanDirPath(raw: String): String = raw.trimEnd('/').ifEmpty { "/" }

    fun dirBaseName(cleanPath: String): String =
        if (cleanPath == "/") "/" else cleanPath.substringAfterLast('/').ifEmpty { "/" }

    fun dirParentPathOrNull(cleanPath: String): String? {
        if (cleanPath == "/") return null
        val idx = cleanPath.lastIndexOf('/')
        return when {
            idx < 0 -> null
            idx == 0 -> "/"
            else -> cleanPath.substring(0, idx)
        }
    }

    fun splitEntryPath(rawPath: String): Pair<String, String> {
        val clean = cleanDirPath(rawPath)
        val idx = clean.lastIndexOf('/')
        return when {
            idx < 0 -> "/" to clean
            idx == 0 -> "/" to clean.substring(1)
            else -> clean.substring(0, idx) to clean.substring(idx + 1)
        }
    }

    fun categoryToId(category: FileCategory): Int = when (category) {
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

    fun idToCategory(id: Int): FileCategory = when (id) {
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

    fun readEntryRow(stmt: SQLiteStatement): FileEntry {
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

    fun configureConnectionPragmas(conn: SQLiteConnection, readOnly: Boolean) {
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

    fun isCorruptionError(t: Throwable?): Boolean {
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

    fun tableExists(conn: SQLiteConnection, tableName: String): Boolean = runCatching {
        conn.prepare("SELECT 1 FROM sqlite_master WHERE type='table' AND name = ?;").use { stmt ->
            stmt.bindText(1, tableName)
            stmt.step()
        }
    }.getOrDefault(false)

    fun rescueUserDataBeforeRebuild(conn: SQLiteConnection): RescuedUserData {
        val pins = runCatching {
            val list = mutableListOf<Triple<String, String, Long>>()
            conn.prepare("SELECT path, label, pinned_at FROM pinned_folders;").use { stmt ->
                while (stmt.step()) {
                    list.add(Triple(stmt.getText(0), stmt.getText(1), stmt.getLong(2)))
                }
            }
            list
        }.getOrDefault(emptyList())

        val trash = runCatching {
            val list = mutableListOf<TrashEntry>()
            conn.prepare("SELECT id, original_path, trash_path, name, size, deleted_at, is_dir FROM trash;").use { stmt ->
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
            conn.prepare("SELECT path, view_mode, sort_field, sort_dir, show_hidden FROM folder_prefs;").use { stmt ->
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
            conn.prepare("SELECT path FROM excluded_paths;").use { stmt ->
                while (stmt.step()) {
                    list.add(stmt.getText(0))
                }
            }
            list
        }.getOrDefault(emptyList())

        val tags = runCatching {
            val list = mutableListOf<Triple<String, Int, Long>>()
            conn.prepare("SELECT path, tag_color, updated_at FROM file_tags;").use { stmt ->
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

    fun restoreRescuedUserData(
        conn: SQLiteConnection,
        data: RescuedUserData,
        inMemoryTags: ConcurrentHashMap<String, Int>,
    ) {
        if (data.pinnedFolders.isEmpty() &&
            data.trashEntries.isEmpty() &&
            data.folderPrefs.isEmpty() &&
            data.excludedPaths.isEmpty() &&
            data.fileTags.isEmpty()
        ) return

        runCatching {
            conn.execSQL("BEGIN IMMEDIATE;")
            try {
                conn.prepare("INSERT OR IGNORE INTO pinned_folders(path, label, pinned_at) VALUES (?, ?, ?);").use { stmt ->
                    for ((path, label, pinnedAt) in data.pinnedFolders) {
                        stmt.bindText(1, path)
                        stmt.bindText(2, label)
                        stmt.bindLong(3, pinnedAt)
                        stmt.step()
                        stmt.reset()
                    }
                }
                conn.prepare(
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
                conn.prepare(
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
                conn.prepare("INSERT OR IGNORE INTO excluded_paths(path) VALUES (?);").use { stmt ->
                    for (p in data.excludedPaths) {
                        stmt.bindText(1, p)
                        stmt.step()
                        stmt.reset()
                    }
                }
                conn.prepare(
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
                conn.execSQL("COMMIT;")
            } catch (t: Throwable) {
                runCatching { conn.execSQL("ROLLBACK;") }
                throw t
            }
        }
    }

    fun createNormalizedCoreTables(conn: SQLiteConnection) {
        conn.execSQL(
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
        conn.execSQL("CREATE INDEX IF NOT EXISTS idx_dirs_volume_mtime ON dirs(volume_id, mtime);")
        conn.execSQL("CREATE INDEX IF NOT EXISTS idx_dirs_parent_id ON dirs(parent_id);")

        conn.execSQL(
            """
            CREATE TABLE IF NOT EXISTS mime_types (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                mime TEXT UNIQUE NOT NULL
            );
            """.trimIndent()
        )
        conn.prepare("INSERT OR IGNORE INTO mime_types(mime) VALUES (?);").use { stmt ->
            stmt.bindText(1, DEFAULT_MIME)
            stmt.step()
        }

        conn.execSQL(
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

    fun createAuxiliaryTables(conn: SQLiteConnection) {
        conn.execSQL(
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
        conn.execSQL(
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
        conn.execSQL(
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
        conn.execSQL(
            """
            CREATE TABLE IF NOT EXISTS excluded_paths (
                path TEXT PRIMARY KEY
            );
            """.trimIndent()
        )
        conn.execSQL(
            """
            CREATE TABLE IF NOT EXISTS pinned_folders (
                path TEXT PRIMARY KEY,
                label TEXT NOT NULL,
                pinned_at INTEGER NOT NULL
            );
            """.trimIndent()
        )
        conn.execSQL(
            """
            CREATE TABLE IF NOT EXISTS search_history (
                query TEXT PRIMARY KEY,
                searched_at INTEGER NOT NULL
            );
            """.trimIndent()
        )
    }

    fun migrateV2ToV3Locked(conn: SQLiteConnection) {
        runCatching {
            conn.execSQL("ALTER TABLE entries ADD COLUMN name_lower TEXT NOT NULL DEFAULT '';")
        }
        conn.execSQL("UPDATE entries SET name_lower = LOWER(name) WHERE name_lower = '';")
    }

    fun migrateV1ToV2Locked(
        conn: SQLiteConnection,
        v1Columns: Set<String>,
        dirPathToId: ConcurrentHashMap<String, Long>,
    ) {
        dropFtsTriggers(conn)
        runCatching { conn.execSQL("DROP INDEX IF EXISTS idx_entries_parent;") }
        dropSecondaryIndexes(conn)
        runCatching { conn.execSQL("DROP TABLE IF EXISTS entries_fts;") }
        runCatching { conn.execSQL("DROP TABLE IF EXISTS entries_v1;") }

        val hasDirMtimes = tableExists(conn, "dir_mtimes")
        conn.execSQL("ALTER TABLE entries RENAME TO entries_v1;")

        conn.execSQL("BEGIN IMMEDIATE;")
        try {
            createNormalizedCoreTables(conn)

            val dirVolMap = LinkedHashMap<String, String>()
            val dirMtimeMap = HashMap<String, Long>()
            conn.prepare("SELECT DISTINCT volume_id, parent_path FROM entries_v1;").use { stmt ->
                while (stmt.step()) {
                    val volId = stmt.getText(0)
                    val clean = cleanDirPath(stmt.getText(1))
                    dirVolMap.putIfAbsent(clean, volId)
                }
            }
            if (hasDirMtimes) {
                runCatching {
                    conn.prepare("SELECT path, mtime, volume_id FROM dir_mtimes;").use { stmt ->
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

            val sortedDirs = dirVolMap.entries.sortedBy { it.key.length }
            conn.prepare("SELECT id FROM dirs WHERE path = ?;").use { selDir ->
                conn.prepare(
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
                        if (parentId != null) insStmt.bindLong(1, parentId) else insStmt.bindNull(1)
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

            if ("mime_type" in v1Columns) {
                conn.execSQL(
                    "INSERT OR IGNORE INTO mime_types(mime) SELECT DISTINCT COALESCE(NULLIF(mime_type, ''), '$DEFAULT_MIME') FROM entries_v1;"
                )
            }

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

            conn.execSQL(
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

            conn.execSQL("DROP TABLE IF EXISTS entries_v1;")
            conn.execSQL("DROP TABLE IF EXISTS dir_mtimes;")
            conn.execSQL("COMMIT;")
        } catch (t: Throwable) {
            runCatching { conn.execSQL("ROLLBACK;") }
            throw t
        }
    }

    fun purgeNoiseAndThumbArtifactsLocked(conn: SQLiteConnection) {
        runCatching {
            val hasArtifacts = conn.prepare(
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
                conn.execSQL(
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
                conn.execSQL(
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

    fun createPrimaryBrowseIndex(conn: SQLiteConnection) {
        conn.execSQL("CREATE INDEX IF NOT EXISTS idx_entries_dir ON entries(dir_id, is_trashed, is_dir, name);")
        conn.execSQL("CREATE INDEX IF NOT EXISTS idx_entries_dir_nocase ON entries(dir_id, is_trashed, is_dir, name_lower, id);")
    }

    fun createSecondaryIndexes(conn: SQLiteConnection) {
        conn.execSQL("CREATE INDEX IF NOT EXISTS idx_entries_dir_size ON entries(dir_id, is_trashed, is_dir, size, name_lower, id);")
        conn.execSQL("CREATE INDEX IF NOT EXISTS idx_entries_dir_mtime ON entries(dir_id, is_trashed, is_dir, mtime, name_lower, id);")
        conn.execSQL("CREATE INDEX IF NOT EXISTS idx_entries_cat ON entries(category_id, mtime DESC);")
        conn.execSQL("CREATE INDEX IF NOT EXISTS idx_entries_mtime ON entries(mtime DESC);")
        conn.execSQL(
            "CREATE INDEX IF NOT EXISTS idx_entries_large_size ON entries(size DESC) " +
                "WHERE is_dir = 0 AND is_trashed = 0 AND size >= $PARTIAL_LARGE_FILE_BYTES;"
        )
        conn.execSQL("CREATE INDEX IF NOT EXISTS idx_entries_freq ON entries(open_count DESC, last_opened_at DESC) WHERE open_count > 0;")
        conn.execSQL("CREATE INDEX IF NOT EXISTS idx_entries_fuzzy_scan ON entries(is_trashed, is_hidden, open_count DESC, mtime DESC);")
        conn.execSQL("CREATE INDEX IF NOT EXISTS idx_entries_tag ON entries(tag_color) WHERE tag_color > 0;")
    }

    fun dropSecondaryIndexes(conn: SQLiteConnection) {
        conn.execSQL("DROP INDEX IF EXISTS idx_entries_dir_size;")
        conn.execSQL("DROP INDEX IF EXISTS idx_entries_dir_mtime;")
        conn.execSQL("DROP INDEX IF EXISTS idx_entries_cat;")
        conn.execSQL("DROP INDEX IF EXISTS idx_entries_mtime;")
        conn.execSQL("DROP INDEX IF EXISTS idx_entries_size;")
        conn.execSQL("DROP INDEX IF EXISTS idx_entries_large_size;")
        conn.execSQL("DROP INDEX IF EXISTS idx_entries_freq;")
        conn.execSQL("DROP INDEX IF EXISTS idx_entries_fuzzy_scan;")
        conn.execSQL("DROP INDEX IF EXISTS idx_entries_tag;")
    }

    fun createFtsTableIfNeeded(conn: SQLiteConnection): Boolean {
        return runCatching {
            conn.execSQL(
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
                conn.execSQL(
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

    fun createFtsTriggers(conn: SQLiteConnection) {
        conn.execSQL(
            """
            CREATE TRIGGER IF NOT EXISTS entries_ai AFTER INSERT ON entries BEGIN
                INSERT INTO entries_fts(rowid, name) VALUES (new.id, new.name);
            END;
            """.trimIndent()
        )
        conn.execSQL(
            """
            CREATE TRIGGER IF NOT EXISTS entries_ad AFTER DELETE ON entries BEGIN
                INSERT INTO entries_fts(entries_fts, rowid, name) VALUES ('delete', old.id, old.name);
            END;
            """.trimIndent()
        )
        conn.execSQL(
            """
            CREATE TRIGGER IF NOT EXISTS entries_au AFTER UPDATE ON entries BEGIN
                INSERT INTO entries_fts(entries_fts, rowid, name) VALUES ('delete', old.id, old.name);
                INSERT INTO entries_fts(rowid, name) VALUES (new.id, new.name);
            END;
            """.trimIndent()
        )
    }

    fun dropFtsTriggers(conn: SQLiteConnection) {
        runCatching { conn.execSQL("DROP TRIGGER IF EXISTS entries_ai;") }
        runCatching { conn.execSQL("DROP TRIGGER IF EXISTS entries_ad;") }
        runCatching { conn.execSQL("DROP TRIGGER IF EXISTS entries_au;") }
    }
}
