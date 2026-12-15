package com.nexo.filemanager.index

import androidx.sqlite.driver.AndroidSQLiteDriver
import androidx.sqlite.execSQL
import com.nexo.filemanager.core.model.FileCategory
import com.nexo.filemanager.core.model.FileEntry
import com.nexo.filemanager.core.model.SortDirection
import com.nexo.filemanager.core.model.SortField
import com.nexo.filemanager.core.model.SortSpec
import com.nexo.filemanager.core.search.SearchQueryParser
import com.nexo.filemanager.core.search.SearchScope
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class IndexMigrationTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `migrates schema v2 database cleanly to v3 preserving rows and backfilling name_lower`() = runBlocking {
        val dbFile = File(tempFolder.root, "legacy_v2.db")
        val driver = AndroidSQLiteDriver()

        driver.open(dbFile.absolutePath).use { conn ->
            conn.execSQL(
                """
                CREATE TABLE dirs (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    parent_id INTEGER,
                    volume_id TEXT NOT NULL,
                    name TEXT NOT NULL DEFAULT '',
                    path TEXT UNIQUE NOT NULL,
                    mtime INTEGER NOT NULL DEFAULT 0
                );
                """.trimIndent()
            )
            conn.execSQL(
                """
                CREATE TABLE mime_types (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    mime TEXT UNIQUE NOT NULL
                );
                """.trimIndent()
            )
            conn.execSQL("INSERT INTO mime_types(id, mime) VALUES (1, 'application/pdf');")
            conn.execSQL("INSERT INTO dirs(id, parent_id, volume_id, name, path, mtime) VALUES (1, NULL, 'internal', 'Docs', '/storage/emulated/0/Docs', 12345);")
            conn.execSQL(
                """
                CREATE TABLE entries (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    dir_id INTEGER NOT NULL,
                    volume_id TEXT NOT NULL,
                    name TEXT NOT NULL,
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
            conn.execSQL(
                """
                INSERT INTO entries (id, dir_id, volume_id, name, ext, size, mtime, is_dir, is_hidden, category_id, mime_id)
                VALUES (10, 1, 'internal', 'Quarter_Report_Q4.pdf', 'pdf', 4096, 1765000000000, 0, 0, 4, 1);
                """.trimIndent()
            )
            conn.execSQL("PRAGMA user_version = 2;")
        }

        val db = NexoIndexDatabase(dbFile.absolutePath, driver)
        try {
            assertEquals(1L, db.countTotalIndexedEntries())
            val listed = db.queryDirectoryPaginated("/storage/emulated/0/Docs", SortSpec(), showHidden = false)
            assertEquals(listOf("Quarter_Report_Q4.pdf"), listed.map { it.name })

            val fuzzyRows = db.queryFuzzyCandidates(
                parsed = SearchQueryParser.parse("qrq4"),
                scope = SearchScope.ALL_DEVICE,
                currentFolderPath = "/storage/emulated/0/Docs",
            )
            assertEquals(1, fuzzyRows.size)
            assertEquals("Quarter_Report_Q4.pdf", fuzzyRows.first().name)
            assertNotNull(
                SearchQueryParser.fuzzySubsequenceScoreLowered(
                    candidate = fuzzyRows.first().name,
                    lowerCandidate = fuzzyRows.first().name.lowercase(),
                    lowerTerms = listOf("qrq4"),
                )
            )
        } finally {
            db.close()
        }

        driver.open(dbFile.absolutePath).use { conn ->
            val userVersion = conn.prepare("PRAGMA user_version;").use { stmt ->
                if (stmt.step()) stmt.getLong(0) else 0L
            }
            assertEquals(3L, userVersion)

            val indexes = HashSet<String>()
            conn.prepare("SELECT name FROM sqlite_master WHERE type='index';").use { stmt ->
                while (stmt.step()) indexes.add(stmt.getText(0))
            }
            assertTrue("idx_entries_dir_nocase" in indexes)
            assertTrue("idx_entries_dir_size" in indexes)
            assertTrue("idx_entries_dir_mtime" in indexes)
            assertTrue("idx_entries_fuzzy_scan" in indexes)
        }
    }

    @Test
    fun `queryDirectoryKeyset matches queryDirectoryPaginated across sort orders`() = runBlocking {
        val dbFile = File(tempFolder.root, "keyset_parity.db")
        val db = NexoIndexDatabase(dbFile.absolutePath, AndroidSQLiteDriver())
        try {
            val parent = "/storage/emulated/0/Mixed"
            val entries = (1..47).map { i ->
                val isDir = i <= 7
                val name = if (isDir) "Folder_${(10 - i)}" else "Item_${i.toString().padStart(2, '0')}.bin"
                FileEntry(
                    volumeId = "internal",
                    parentPath = parent,
                    name = name,
                    path = "$parent/$name",
                    extension = if (isDir) "" else "bin",
                    sizeBytes = if (isDir) 0L else ((i % 9) * 1024L + 100L),
                    modifiedAtMillis = 1765000000000L + (i * 100L),
                    isDirectory = isDir,
                    isHidden = false,
                    category = if (isDir) FileCategory.FOLDERS else FileCategory.OTHER,
                    mimeType = if (isDir) "inode/directory" else "application/octet-stream",
                )
            }
            db.upsertEntriesBatch(entries)

            val specs = listOf(
                SortSpec(SortField.NAME, SortDirection.ASC, foldersFirst = true),
                SortSpec(SortField.SIZE, SortDirection.DESC, foldersFirst = true),
                SortSpec(SortField.MODIFIED, SortDirection.DESC, foldersFirst = false),
            )
            for (spec in specs) {
                val expected = db.queryDirectoryPaginated(parent, spec, showHidden = false, limit = 100, offset = 0)
                val collected = mutableListOf<FileEntry>()
                var cursor: DirectoryKeysetCursor? = null
                do {
                    val (page, next) = db.queryDirectoryKeyset(
                        parentPath = parent,
                        sortSpec = spec,
                        showHidden = false,
                        limit = 10,
                        cursor = cursor,
                    )
                    collected.addAll(page)
                    cursor = next
                } while (cursor != null)

                assertNull(cursor)
                assertEquals(expected.map { it.name }, collected.map { it.name })
            }
        } finally {
            db.close()
        }
    }
}
