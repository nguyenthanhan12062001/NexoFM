package com.nexo.filemanager.index

import androidx.sqlite.SQLiteConnection
import com.nexo.filemanager.core.model.FileCategory
import com.nexo.filemanager.core.model.FileEntry
import com.nexo.filemanager.core.model.SortDirection
import com.nexo.filemanager.core.model.SortField
import com.nexo.filemanager.core.model.SortSpec
import com.nexo.filemanager.core.search.EntryKindFilter
import com.nexo.filemanager.core.search.ParsedSearchQuery
import com.nexo.filemanager.core.search.SearchScope
import java.util.Locale

internal object NexoIndexQueryDao {

    fun queryDirectoryPaginated(
        conn: SQLiteConnection,
        parentPath: String,
        sortSpec: SortSpec,
        showHidden: Boolean,
        limit: Int,
        offset: Int,
    ): List<FileEntry> {
        val cleanParent = NexoIndexSchemaManager.cleanDirPath(parentPath)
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
                result.add(NexoIndexSchemaManager.readEntryRow(stmt))
            }
        }
        return result
    }

    fun queryDirectoryKeyset(
        conn: SQLiteConnection,
        parentPath: String,
        sortSpec: SortSpec,
        showHidden: Boolean,
        limit: Int,
        cursor: DirectoryKeysetCursor?,
    ): Pair<List<FileEntry>, DirectoryKeysetCursor?> {
        val cleanParent = NexoIndexSchemaManager.cleanDirPath(parentPath)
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
                rows.add(NexoIndexSchemaManager.readEntryRow(stmt))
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
        return page to nextCursor
    }

    fun queryByCategory(conn: SQLiteConnection, category: FileCategory, limit: Int): List<FileEntry> {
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
            stmt.bindLong(1, NexoIndexSchemaManager.categoryToId(category).toLong())
            stmt.bindLong(2, limit.toLong())
            while (stmt.step()) {
                result.add(NexoIndexSchemaManager.readEntryRow(stmt))
            }
        }
        return result
    }

    fun queryRecentFiles(conn: SQLiteConnection, limit: Int): List<FileEntry> {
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
            while (stmt.step()) result.add(NexoIndexSchemaManager.readEntryRow(stmt))
        }
        return result
    }

    fun queryFrequentFiles(conn: SQLiteConnection, limit: Int): List<FileEntry> {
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
            while (stmt.step()) result.add(NexoIndexSchemaManager.readEntryRow(stmt))
        }
        return result
    }

    fun queryTaggedFiles(conn: SQLiteConnection, limit: Int): List<FileEntry> {
        val sql = """
            SELECT e.id, e.volume_id, d.path, e.name,
                   CASE WHEN d.path = '/' THEN '/' || e.name ELSE d.path || '/' || e.name END,
                   e.ext, e.size, e.mtime, e.is_dir, e.is_hidden, e.category_id, m.mime,
                   e.is_saf, e.is_cloud, e.open_count, e.tag_color
            FROM entries e
            INNER JOIN dirs d ON d.id = e.dir_id
            INNER JOIN mime_types m ON m.id = e.mime_id
            WHERE e.is_trashed = 0 AND e.tag_color > 0
            ORDER BY e.mtime DESC
            LIMIT ?;
        """.trimIndent()
        val result = mutableListOf<FileEntry>()
        conn.prepare(sql).use { stmt ->
            stmt.bindLong(1, limit.toLong())
            while (stmt.step()) result.add(NexoIndexSchemaManager.readEntryRow(stmt))
        }
        return result
    }

    private fun buildSearchFilterConditions(
        parsed: ParsedSearchQuery,
        scope: SearchScope,
        currentFolderPath: String,
    ): Pair<MutableList<String>, MutableList<Any>> {
        val cleanFolder = NexoIndexSchemaManager.cleanDirPath(currentFolderPath)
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
            parsed.categoryFilters.forEach { args.add(NexoIndexSchemaManager.categoryToId(it)) }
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

    fun searchEntries(
        conn: SQLiteConnection,
        parsed: ParsedSearchQuery,
        scope: SearchScope,
        currentFolderPath: String,
        boostFrequent: Boolean,
        limit: Int,
        fts5Enabled: Boolean,
    ): List<FileEntry> {
        val (conditions, args) = buildSearchFilterConditions(parsed, scope, currentFolderPath)

        val useFts = fts5Enabled && parsed.textTerms.any { it.length >= 3 }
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
                result.add(NexoIndexSchemaManager.readEntryRow(stmt))
            }
        }
        return result
    }

    fun queryFuzzyCandidates(
        conn: SQLiteConnection,
        parsed: ParsedSearchQuery,
        scope: SearchScope,
        currentFolderPath: String,
        limit: Int,
    ): List<FileEntry> {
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
                result.add(NexoIndexSchemaManager.readEntryRow(stmt))
            }
        }
        return result
    }
}
