package com.nexo.filemanager.index

import android.content.Context
import androidx.sqlite.driver.AndroidSQLiteDriver
import androidx.sqlite.execSQL
import com.nexo.filemanager.core.format.FileClassifier
import com.nexo.filemanager.core.model.FileCategory
import com.nexo.filemanager.core.model.FileEntry
import com.nexo.filemanager.core.model.SortSpec
import com.nexo.filemanager.core.model.StorageSourceType
import com.nexo.filemanager.core.model.StorageVolumeInfo
import com.nexo.filemanager.core.search.SearchQueryParser
import com.nexo.filemanager.core.search.SearchScope
import com.nexo.filemanager.fileaccess.FileAccessGateway
import com.nexo.filemanager.orchestrator.CentralTaskOrchestrator
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class IndexingOptimizationTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `bulk index defers FTS rebuild then supports concurrent WAL read and search`() = runBlocking {
        val dbFile = File(tempFolder.root, "bulk_test.db")
        val db = NexoIndexDatabase(dbFile.absolutePath, AndroidSQLiteDriver())
        try {
            db.beginBulkIndex()

            val parent = "/storage/emulated/0/Projects"
            val entries = (1..250).map { i ->
                val name = "sprint_report_${i.toString().padStart(3, '0')}.pdf"
                val ext = FileClassifier.extractExtension(name, false)
                val (cat, mime) = FileClassifier.classifyAndMimeNormalized(ext, false)
                FileEntry(
                    volumeId = "internal",
                    parentPath = parent,
                    name = name,
                    path = "$parent/$name",
                    extension = ext,
                    sizeBytes = i * 1024L,
                    modifiedAtMillis = 1765000000000L + i,
                    isDirectory = false,
                    isHidden = false,
                    category = cat,
                    mimeType = mime,
                )
            }
            db.upsertScannedBatch(
                entries = entries,
                dirMtimes = listOf(parent to 1765000000500L),
                volumeId = "internal",
                checkpointDir = parent,
            )

            // Even while bulk mode is active, browse & fallback search work cleanly
            val midBrowse = db.queryDirectoryPaginated(parent, SortSpec(), showHidden = false, limit = 10)
            assertEquals(10, midBrowse.size)

            db.endBulkIndex(rebuildFts = true)

            assertEquals(250L, db.countTotalIndexedEntries())
            assertEquals(1765000000500L, db.getAllDirMtimes("internal")[parent])

            val found = db.searchEntries(
                parsed = SearchQueryParser.parse("sprint_report_042"),
                scope = SearchScope.ALL_DEVICE,
                currentFolderPath = parent,
            )
            assertEquals(1, found.size)
            assertEquals("sprint_report_042.pdf", found.first().name)
        } finally {
            db.close()
        }
    }

    @Test
    fun `incremental batch prunes deleted files when changed dir is rescanned`() = runBlocking {
        val dbFile = File(tempFolder.root, "prune_test.db")
        val db = NexoIndexDatabase(dbFile.absolutePath, AndroidSQLiteDriver())
        try {
            val parent = "/storage/emulated/0/Docs"
            val f1 = FileEntry(
                volumeId = "internal",
                parentPath = parent,
                name = "keep.txt",
                path = "$parent/keep.txt",
                extension = "txt",
                sizeBytes = 10L,
                modifiedAtMillis = 1000L,
                isDirectory = false,
                isHidden = false,
                category = FileCategory.DOCUMENTS,
                mimeType = "text/plain",
            )
            val f2 = FileEntry(
                volumeId = "internal",
                parentPath = parent,
                name = "deleted.txt",
                path = "$parent/deleted.txt",
                extension = "txt",
                sizeBytes = 20L,
                modifiedAtMillis = 1000L,
                isDirectory = false,
                isHidden = false,
                category = FileCategory.DOCUMENTS,
                mimeType = "text/plain",
            )
            db.upsertEntriesBatch(listOf(f1, f2))
            assertEquals(2L, db.countTotalIndexedEntries())

            // Simulate folder change where deleted.txt was removed
            db.upsertScannedBatch(
                entries = listOf(f1),
                dirMtimes = listOf(parent to 2000L),
                volumeId = "internal",
                pruneDirs = listOf(parent to setOf(f1.path)),
            )

            val remaining = db.queryDirectoryPaginated(parent, SortSpec(), showHidden = false)
            assertEquals(1, remaining.size)
            assertEquals("keep.txt", remaining.first().name)

            val staleSearch = db.searchEntries(
                parsed = SearchQueryParser.parse("deleted"),
                scope = SearchScope.ALL_DEVICE,
                currentFolderPath = parent,
            )
            assertTrue(staleSearch.isEmpty())
        } finally {
            db.close()
        }
    }

    @Test
    fun `legacy FTS5 schema with path column migrates cleanly to name-only FTS5`() = runBlocking {
        val dbFile = File(tempFolder.root, "legacy_migrate.db")
        val driver = AndroidSQLiteDriver()
        val fts5Supported = runCatching {
            driver.open(dbFile.absolutePath).use { conn ->
                conn.execSQL(
                    """
                    CREATE TABLE entries (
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
                conn.execSQL(
                    "INSERT INTO entries(volume_id, parent_path, name, path, category, mime_type) VALUES ('internal', '/storage/emulated/0/Download', 'invoice.pdf', '/storage/emulated/0/Download/invoice.pdf', 'DOCUMENTS', 'application/pdf');"
                )
                conn.execSQL(
                    """
                    CREATE VIRTUAL TABLE entries_fts USING fts5(
                        name,
                        path,
                        content='entries',
                        content_rowid='id',
                        tokenize='unicode61'
                    );
                    """.trimIndent()
                )
            }
            true
        }.getOrDefault(false)

        val migrated = NexoIndexDatabase(dbFile.absolutePath, driver)
        try {
            val found = migrated.searchEntries(
                parsed = SearchQueryParser.parse("invoice"),
                scope = SearchScope.ALL_DEVICE,
                currentFolderPath = "/",
            )
            assertEquals(1, found.size)
            assertFalse(found.first().name.isBlank())
            if (fts5Supported) {
                assertTrue(found.first().name == "invoice.pdf")
            }
        } finally {
            migrated.close()
        }
    }

    @Test
    fun `IndexingEngine completes full scan and incremental rescan with deletion pruning`() = runBlocking {
        val context: Context = RuntimeEnvironment.getApplication()
        val root = tempFolder.newFolder("vol_root")
        val docsDir = File(root, "Documents").apply { mkdirs() }
        val fileA = File(docsDir, "alpha.txt").apply { writeText("hello") }
        val fileB = File(docsDir, "beta.txt").apply { writeText("world") }

        val dbFile = File(tempFolder.root, "engine_test.db")
        val db = NexoIndexDatabase(dbFile.absolutePath, AndroidSQLiteDriver())
        val gateway = FileAccessGateway(context)
        val cache = CacheEngine()
        val orchestrator = CentralTaskOrchestrator()
        val engine = IndexingEngine(db, gateway, cache, orchestrator, context = null)

        try {
            val vol = StorageVolumeInfo(
                id = "test_vol",
                label = "Test",
                rootPath = root.absolutePath,
                type = StorageSourceType.INTERNAL,
                totalBytes = 1_000_000L,
                availableBytes = 500_000L,
                isAvailable = true,
            )

            engine.startBackgroundIndex(listOf(vol), rebuild = true)
            var waited = 0
            while (!engine.progress.value.isComplete && waited < 100) {
                delay(50)
                waited++
            }
            assertTrue(engine.progress.value.isComplete)
            // Documents folder + alpha.txt + beta.txt = 3 entries
            assertEquals(3L, db.countTotalIndexedEntries())

            // Delete beta.txt and bump folder mtime explicitly for deterministic filesystem timestamp change
            fileB.delete()
            docsDir.setLastModified(System.currentTimeMillis() + 5_000L)

            engine.startBackgroundIndex(listOf(vol), rebuild = false)
            waited = 0
            while (!engine.progress.value.isComplete && waited < 100) {
                delay(50)
                waited++
            }
            assertTrue(engine.progress.value.isComplete)
            // Only Documents + alpha.txt should remain
            assertEquals(2L, db.countTotalIndexedEntries())
            val docsEntries = db.queryDirectoryPaginated(docsDir.absolutePath, SortSpec(), showHidden = true)
            assertEquals(listOf(fileA.name), docsEntries.map { it.name })
        } finally {
            db.close()
        }
    }

    @Test
    fun `database self-heals when file is corrupt or FTS5 shadow state is malformed`() = runBlocking {
        val dbFile = File(tempFolder.root, "corrupted.db")
        // Write garbage bytes simulating a malformed SQLite disk image on device
        dbFile.writeBytes("SQLite format 3\u0000corrupted_payload_bytes".toByteArray())

        val recovered = NexoIndexDatabase(dbFile.absolutePath, AndroidSQLiteDriver())
        try {
            val parent = "/storage/emulated/0/Download"
            val sample = FileEntry(
                volumeId = "internal",
                parentPath = parent,
                name = "thunghiem.zip",
                path = "$parent/thunghiem.zip",
                extension = "zip",
                sizeBytes = 4096L,
                modifiedAtMillis = 1765000001000L,
                isDirectory = false,
                isHidden = false,
                category = FileCategory.ARCHIVES,
                mimeType = "application/zip",
            )
            recovered.replaceDirectoryEntries(parent, listOf(sample))
            recovered.insertTrashEntry(
                originalPath = "$parent/old.txt",
                trashPath = "${tempFolder.root}/trash_old.txt",
                name = "old.txt",
                size = 12L,
                isDir = false,
            )

            assertEquals(listOf("thunghiem.zip"), recovered.queryDirectoryPaginated(parent, SortSpec(), showHidden = false).map { it.name })
            assertEquals(1, recovered.getTrashEntries().size)

            recovered.deleteEntriesByPaths(listOf(sample.path))
            assertTrue(recovered.queryDirectoryPaginated(parent, SortSpec(), showHidden = false).isEmpty())

            recovered.clearAllIndexData()
            assertEquals(0L, recovered.countTotalIndexedEntries())
            // Trash entry survives clearAllIndexData()
            assertEquals(1, recovered.getTrashEntries().size)
        } finally {
            recovered.close()
        }
    }

    @Test
    fun `FileOperationsExecutor moveToTrash removes files and reports missing targets cleanly`() = runBlocking {
        val context: Context = RuntimeEnvironment.getApplication()
        val executor = com.nexo.filemanager.fileaccess.FileOperationsExecutor(context)
        val workDir = tempFolder.newFolder("trash_work")
        val targetFile = File(workDir, "sample.txt").apply { writeText("hello trash") }
        val targetDir = File(workDir, "nested_dir").apply {
            mkdirs()
            File(this, "inner.txt").writeText("nested")
        }
        val missingPath = File(workDir, "does_not_exist.txt").absolutePath

        val outcome = executor.moveToTrash(listOf(targetFile.absolutePath, targetDir.absolutePath, missingPath))

        assertEquals(2, outcome.trashedPairs.size)
        assertFalse(targetFile.exists())
        assertFalse(targetDir.exists())
        assertEquals(1, outcome.failedErrors.size)
        assertTrue(outcome.failedErrors.containsKey(missingPath))
        outcome.trashedPairs.forEach { (_, trashPath) ->
            assertTrue(File(trashPath).exists())
        }
    }

    @Test
    fun `IndexingEngine handles repeated rebuilds, rescan, and rapid restarts without clobbering state`() = runBlocking {
        val context: Context = RuntimeEnvironment.getApplication()
        val root = tempFolder.newFolder("repeat_idx_root")
        val docsDir = File(root, "Docs").apply { mkdirs() }
        File(docsDir, "report_1.pdf").writeText("content one")
        File(docsDir, "report_2.pdf").writeText("content two")

        val dbFile = File(tempFolder.root, "repeat_idx.db")
        val db = NexoIndexDatabase(dbFile.absolutePath, AndroidSQLiteDriver())
        val gateway = FileAccessGateway(context)
        val cache = CacheEngine()
        val orchestrator = CentralTaskOrchestrator()
        val engine = IndexingEngine(db, gateway, cache, orchestrator, context = null)

        try {
            val vol = StorageVolumeInfo(
                id = "repeat_vol",
                label = "Internal",
                rootPath = root.absolutePath,
                type = StorageSourceType.INTERNAL,
                totalBytes = 1_000_000L,
                availableBytes = 500_000L,
                isAvailable = true,
            )

            suspend fun awaitScanDone() {
                var waited = 0
                while ((engine.progress.value.isScanning || !engine.progress.value.isComplete) && waited < 200) {
                    delay(25)
                    waited++
                }
                assertFalse(engine.progress.value.isScanning)
                assertTrue(engine.progress.value.isComplete)
            }

            // 1st rebuild
            engine.startBackgroundIndex(listOf(vol), rebuild = true)
            awaitScanDone()
            assertEquals(3L, db.countTotalIndexedEntries())

            // 2nd rebuild immediately after 1st completed
            engine.startBackgroundIndex(listOf(vol), rebuild = true)
            awaitScanDone()
            assertEquals(3L, db.countTotalIndexedEntries())

            // Explicit rescan with ignoreMtimeCache = true
            engine.startBackgroundIndex(listOf(vol), rebuild = false, ignoreMtimeCache = true)
            awaitScanDone()
            assertEquals(3L, db.countTotalIndexedEntries())

            // Rapid double restart race: fire two rebuilds back-to-back
            engine.startBackgroundIndex(listOf(vol), rebuild = true)
            delay(5)
            engine.startBackgroundIndex(listOf(vol), rebuild = true)
            awaitScanDone()
            assertEquals(3L, db.countTotalIndexedEntries())

            // Verify FTS search works after repeated rebuilds and no tasks remain stuck
            val found = db.searchEntries(
                parsed = SearchQueryParser.parse("report_1"),
                scope = SearchScope.ALL_DEVICE,
                currentFolderPath = root.absolutePath,
            )
            assertEquals(1, found.size)
            val stuckTasks = orchestrator.tasks.value.filter {
                it.status == com.nexo.filemanager.orchestrator.TaskStatus.QUEUED ||
                    it.status == com.nexo.filemanager.orchestrator.TaskStatus.RUNNING
            }
            assertTrue(stuckTasks.isEmpty())
        } finally {
            db.close()
        }
    }

    @Test
    fun `StorageAnalyzerEngine handles over 70 directories without deadlock and detects duplicates accurately`() = runBlocking {
        val root = tempFolder.newFolder("analyzer_root")
        // Create 75 subdirectories (> Channel.BUFFERED capacity 64) to guard against channel deadlocks
        for (i in 1..75) {
            val dir = File(root, "Folder_$i").apply { mkdirs() }
            if (i <= 70) {
                File(dir, "note_$i.txt").writeText("unique note payload $i")
            }
        }
        // Duplicate pair <= 32 KB (covered completely by headTailHash64)
        val smallBytes = ByteArray(2048) { (it % 127).toByte() }
        File(root, "Folder_1/small_dup_a.bin").writeBytes(smallBytes)
        File(root, "Folder_2/small_dup_b.bin").writeBytes(smallBytes)

        // Duplicate pair > 32 KB (triggers fastHash64) + non-duplicate with same size & head/tail
        val largeA = ByteArray(48 * 1024) { 0x5A.toByte() }
        val largeDiffMid = ByteArray(48 * 1024) { 0x5A.toByte() }.apply {
            this[24 * 1024] = 0x11.toByte()
        }
        File(root, "Folder_3/large_dup_a.dat").writeBytes(largeA)
        File(root, "Folder_4/large_dup_b.dat").writeBytes(largeA)
        File(root, "Folder_5/large_not_dup.dat").writeBytes(largeDiffMid)

        // APK file
        File(root, "Folder_6/sample.apk").writeBytes(ByteArray(1200))

        val engine = StorageAnalyzerEngine()
        val snapshot = engine.analyze(rootPath = root.absolutePath, includeHidden = false)

        assertFalse(snapshot.isScanning)
        assertTrue(snapshot.folderBreakdown.size == 75)
        assertEquals(1, snapshot.apkFiles.size)
        assertEquals(5, snapshot.emptyFolders.size) // Folders 71..75 are empty
        assertEquals(2, snapshot.duplicateGroups.size)

        val largeGroup = snapshot.duplicateGroups.first { it.fileSize == 48L * 1024L }
        assertEquals(2, largeGroup.entries.size)
        val smallGroup = snapshot.duplicateGroups.first { it.fileSize == 2048L }
        assertEquals(2, smallGroup.entries.size)

        val dupOnlyGroups = engine.analyzeDuplicatesOnly(rootPath = root.absolutePath, includeHidden = false)
        assertEquals(2, dupOnlyGroups.size)
    }

    @Test
    fun `database supports file color tags, tag queries, expired trash cleanup, and index analyzer fast-path`() = runBlocking {
        val dbFile = File(tempFolder.root, "power_features.db")
        val db = NexoIndexDatabase(dbFile.absolutePath, AndroidSQLiteDriver())
        try {
            val root = "/storage/emulated/0"
            val docs = "$root/Docs"
            val photos = "$root/Photos"
            val docEntry = FileEntry(
                volumeId = "internal",
                parentPath = docs,
                name = "budget.xlsx",
                path = "$docs/budget.xlsx",
                extension = "xlsx",
                sizeBytes = 15L * 1024L * 1024L,
                modifiedAtMillis = 1765000001000L,
                isDirectory = false,
                isHidden = false,
                category = FileCategory.DOCUMENTS,
                mimeType = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
            )
            val docsFolder = FileEntry(
                volumeId = "internal",
                parentPath = root,
                name = "Docs",
                path = docs,
                extension = "",
                sizeBytes = 0L,
                modifiedAtMillis = 1765000001000L,
                isDirectory = true,
                isHidden = false,
                category = FileCategory.FOLDERS,
                mimeType = "vnd.android.document/directory",
            )
            val photoEntry = FileEntry(
                volumeId = "internal",
                parentPath = photos,
                name = "vacation.jpg",
                path = "$photos/vacation.jpg",
                extension = "jpg",
                sizeBytes = 4L * 1024L * 1024L,
                modifiedAtMillis = 1765000002000L,
                isDirectory = false,
                isHidden = false,
                category = FileCategory.IMAGES,
                mimeType = "image/jpeg",
            )
            db.upsertEntriesBatch(listOf(docsFolder, docEntry, photoEntry))

            // Tagging & tag: search
            db.setFileTag(docEntry.path, 1) // Red
            db.setFileTag(photoEntry.path, 4) // Blue
            assertEquals(1, db.getTagColorFast(docEntry.path))
            assertEquals(4, db.getTagColorFast(photoEntry.path))

            val redFound = db.searchEntries(SearchQueryParser.parse("tag:red"), SearchScope.ALL_DEVICE, root)
            assertEquals(listOf("budget.xlsx"), redFound.map { it.name })
            val anyTagged = db.searchEntries(SearchQueryParser.parse("tag:any"), SearchScope.ALL_DEVICE, root)
            assertEquals(2, anyTagged.size)

            db.setFileTag(docEntry.path, 0)
            assertEquals(0, db.getTagColorFast(docEntry.path))

            // Index-backed instant storage analysis
            val snap = db.queryStorageAnalysisFromIndex(root)
            assertEquals(19L * 1024L * 1024L, snap.totalScannedBytes)
            assertEquals(1, snap.largeFiles.size)
            assertEquals("budget.xlsx", snap.largeFiles.first().name)
            assertEquals(1, snap.folderBreakdown.size)
            assertEquals(15L * 1024L * 1024L, snap.folderBreakdown.first().totalBytes)

            // Expired trash cleanup
            db.insertTrashEntry("$docs/old_draft.txt", "${tempFolder.root}/t1", "old_draft.txt", 10L, false)
            val futureCutoff = System.currentTimeMillis() + 60_000L
            val expired = db.deleteExpiredTrash(futureCutoff)
            assertEquals(1, expired.size)
            assertTrue(db.getTrashEntries().isEmpty())
        } finally {
            db.close()
        }
    }

    @Test
    fun `CacheEngine selective invalidation keeps search cache intact when requested`() {
        val cache = CacheEngine()
        val entry = FileEntry(
            volumeId = "internal",
            parentPath = "/storage/emulated/0/Download",
            name = "file.txt",
            path = "/storage/emulated/0/Download/file.txt",
            extension = "txt",
            sizeBytes = 10L,
            modifiedAtMillis = 100L,
            isDirectory = false,
            isHidden = false,
            category = FileCategory.DOCUMENTS,
            mimeType = "text/plain",
        )
        cache.putDirectory("/storage/emulated/0/Download|NAME|ASC|false", listOf(entry))
        cache.putSearch("file|ALL_DEVICE|/", listOf(entry))
        cache.putFolderStats("/storage/emulated/0/Download", Triple(10L, 1L, 0L))

        cache.invalidateDirectory("/storage/emulated/0/Download", invalidateSearch = false)
        assertEquals(null, cache.getDirectory("/storage/emulated/0/Download|NAME|ASC|false"))
        assertEquals(null, cache.getFolderStats("/storage/emulated/0/Download"))
        assertEquals(1, cache.getSearch("file|ALL_DEVICE|/")?.size)
    }

    @Test
    fun `image category and search exclude video and OS thumbnail cache images`() = runBlocking {
        val context: Context = RuntimeEnvironment.getApplication()
        val root = tempFolder.newFolder("thumb_filter_root")
        val cameraDir = File(root, "DCIM/Camera").apply { mkdirs() }
        val hiddenThumbDir = File(root, "DCIM/.thumbnails").apply { mkdirs() }
        val movieThumbDir = File(root, "Movies/.thumbs").apply { mkdirs() }
        val hiddenCacheDir = File(root, "Android/media/.video_cache").apply { mkdirs() }
        val thumbCacheDir = File(root, "Pictures/thumbnails").apply { mkdirs() }

        File(cameraDir, "holiday_photo.jpg").writeBytes(ByteArray(128))
        File(hiddenThumbDir, "1700001.jpg").writeBytes(ByteArray(64))
        File(movieThumbDir, "clip_preview.jpg").writeBytes(ByteArray(64))
        File(hiddenCacheDir, "vid_frame.jpg").writeBytes(ByteArray(64))
        File(thumbCacheDir, "thumb_999.jpg").writeBytes(ByteArray(64))

        val dbFile = File(tempFolder.root, "thumb_filter.db")
        val db = NexoIndexDatabase(dbFile.absolutePath, AndroidSQLiteDriver())
        val gateway = FileAccessGateway(context)
        val cache = CacheEngine()
        val orchestrator = CentralTaskOrchestrator()
        val engine = IndexingEngine(db, gateway, cache, orchestrator, context = null)

        try {
            val vol = StorageVolumeInfo(
                id = "thumb_vol",
                label = "Test",
                rootPath = root.absolutePath,
                type = StorageSourceType.INTERNAL,
                totalBytes = 1_000_000L,
                availableBytes = 500_000L,
                isAvailable = true,
            )
            engine.startBackgroundIndex(listOf(vol), rebuild = true)
            var waited = 0
            while (!engine.progress.value.isComplete && waited < 100) {
                delay(50)
                waited++
            }
            assertTrue(engine.progress.value.isComplete)

            val categoryImages = db.queryByCategory(FileCategory.IMAGES, limit = 50)
            assertEquals(listOf("holiday_photo.jpg"), categoryImages.map { it.name })

            val searchImages = db.searchEntries(
                parsed = SearchQueryParser.parse("type:image"),
                scope = SearchScope.ALL_DEVICE,
                currentFolderPath = root.absolutePath,
            )
            assertEquals(listOf("holiday_photo.jpg"), searchImages.map { it.name })
        } finally {
            db.close()
        }
    }

    @Test
    fun `clearAllIndexData and compactDatabase truncate wal and shrink database size`() = runBlocking {
        val dbFile = File(tempFolder.root, "compact_test.db")
        val db = NexoIndexDatabase(dbFile.absolutePath, AndroidSQLiteDriver())
        try {
            val batch = (1..2_500).map { i ->
                FileEntry(
                    volumeId = "internal",
                    parentPath = "/storage/emulated/0/BulkFolder",
                    name = "long_sample_media_filename_item_${i}_alpha_beta_gamma.bin",
                    path = "/storage/emulated/0/BulkFolder/long_sample_media_filename_item_${i}_alpha_beta_gamma.bin",
                    extension = "bin",
                    sizeBytes = 1024L * i,
                    modifiedAtMillis = 1765000000000L + i,
                    isDirectory = false,
                    isHidden = false,
                    category = FileCategory.OTHER,
                    mimeType = "application/octet-stream",
                )
            }
            db.upsertEntriesBatch(batch)
            val populatedTotalBytes = dbFile.length() + File("${dbFile.absolutePath}-wal").length()

            db.clearAllIndexData(keepBulkModePrepared = false)
            val afterClearTotalBytes = dbFile.length() + File("${dbFile.absolutePath}-wal").length()
            assertTrue(
                "Expected compacted DB+WAL ($afterClearTotalBytes) to be smaller than populated ($populatedTotalBytes)",
                afterClearTotalBytes < populatedTotalBytes,
            )
            assertEquals(0L, File("${dbFile.absolutePath}-wal").length())

            for (i in 1..70) {
                db.addSearchHistory("query_$i")
            }
            assertEquals(50, db.getSearchHistory(limit = 100).size)
        } finally {
            db.close()
        }
    }

    @Test
    fun `default exclusions skip git node_modules cache and Android media cache while browse still lists them`() = runBlocking {
        val context: Context = RuntimeEnvironment.getApplication()
        val root = tempFolder.newFolder("exclusion_root")
        val normalDir = File(root, "Projects/nexo").apply { mkdirs() }
        val gitDir = File(normalDir, ".git/objects").apply { mkdirs() }
        val nodeModulesDir = File(normalDir, "node_modules/pkg").apply { mkdirs() }
        val dotCacheDir = File(root, "Projects/.cache/pip").apply { mkdirs() }
        val mediaCacheDir = File(root, "Backup/Android/media/com.chat/cache").apply { mkdirs() }

        File(normalDir, "README.md").writeText("# Nexo")
        File(gitDir, "pack_index.idx").writeBytes(ByteArray(32))
        File(nodeModulesDir, "index.js").writeText("console.log('hi');")
        File(dotCacheDir, "wheel.bin").writeBytes(ByteArray(64))
        File(mediaCacheDir, "sticker.webp").writeBytes(ByteArray(48))

        val dbFile = File(tempFolder.root, "exclusion_test.db")
        val db = NexoIndexDatabase(dbFile.absolutePath, AndroidSQLiteDriver())
        val gateway = FileAccessGateway(context)
        val cache = CacheEngine()
        val orchestrator = CentralTaskOrchestrator()
        val engine = IndexingEngine(db, gateway, cache, orchestrator, context = null)

        try {
            val vol = StorageVolumeInfo(
                id = "excl_vol",
                label = "Test",
                rootPath = root.absolutePath,
                type = StorageSourceType.INTERNAL,
                totalBytes = 1_000_000L,
                availableBytes = 500_000L,
                isAvailable = true,
            )
            engine.startBackgroundIndex(listOf(vol), rebuild = true)
            var waited = 0
            while (!engine.progress.value.isComplete && waited < 100) {
                delay(50)
                waited++
            }
            assertTrue(engine.progress.value.isComplete)

            assertTrue(
                db.searchEntries(SearchQueryParser.parse("pack_index"), SearchScope.ALL_DEVICE, root.absolutePath).isEmpty()
            )
            assertTrue(
                db.searchEntries(SearchQueryParser.parse("index.js"), SearchScope.ALL_DEVICE, root.absolutePath).isEmpty()
            )
            assertTrue(
                db.searchEntries(SearchQueryParser.parse("wheel"), SearchScope.ALL_DEVICE, root.absolutePath).isEmpty()
            )
            assertTrue(
                db.searchEntries(SearchQueryParser.parse("sticker"), SearchScope.ALL_DEVICE, root.absolutePath).isEmpty()
            )
            val readmeResults = db.searchEntries(
                SearchQueryParser.parse("README"),
                SearchScope.ALL_DEVICE,
                root.absolutePath,
            )
            assertEquals(listOf("README.md"), readmeResults.map { it.name })

            // Direct folder browsing MUST still show .git and node_modules
            val browsed = gateway.listDirectory(normalDir.absolutePath, volumeId = vol.id, showHidden = true)
            val browsedNames = browsed.map { it.name }.toSet()
            assertTrue(".git" in browsedNames)
            assertTrue("node_modules" in browsedNames)
            assertTrue("README.md" in browsedNames)
        } finally {
            db.close()
        }
    }

    @Test
    fun `schema v2 creates normalized dirs and mime_types tables and queries large files via partial index`() = runBlocking {
        val dbFile = File(tempFolder.root, "schema_v2.db")
        val driver = AndroidSQLiteDriver()
        val db = NexoIndexDatabase(dbFile.absolutePath, driver)
        try {
            val root = "/storage/emulated/0"
            val downloads = "$root/Download"
            db.upsertEntriesBatch(
                listOf(
                    FileEntry(
                        volumeId = "internal",
                        parentPath = downloads,
                        name = "ubuntu.iso",
                        path = "$downloads/ubuntu.iso",
                        extension = "iso",
                        sizeBytes = 64L * 1024L * 1024L,
                        modifiedAtMillis = 1765000001000L,
                        isDirectory = false,
                        isHidden = false,
                        category = FileCategory.OTHER,
                        mimeType = "application/x-iso9660-image",
                    ),
                    FileEntry(
                        volumeId = "internal",
                        parentPath = downloads,
                        name = "small_note.txt",
                        path = "$downloads/small_note.txt",
                        extension = "txt",
                        sizeBytes = 128L,
                        modifiedAtMillis = 1765000002000L,
                        isDirectory = false,
                        isHidden = false,
                        category = FileCategory.DOCUMENTS,
                        mimeType = "text/plain",
                    ),
                )
            )
            val analysis = db.queryStorageAnalysisFromIndex(root)
            assertEquals(listOf("ubuntu.iso"), analysis.largeFiles.map { it.name })
        } finally {
            db.close()
        }

        driver.open(dbFile.absolutePath).use { conn ->
            val tables = HashSet<String>()
            conn.prepare("SELECT name FROM sqlite_master WHERE type='table';").use { stmt ->
                while (stmt.step()) tables.add(stmt.getText(0))
            }
            assertTrue("dirs" in tables)
            assertTrue("mime_types" in tables)
            assertFalse("dir_mtimes" in tables)

            val hasPartialIndex = conn.prepare(
                "SELECT 1 FROM sqlite_master WHERE type='index' AND name='idx_entries_large_size';"
            ).use { it.step() }
            assertTrue(hasPartialIndex)

            val userVersion = conn.prepare("PRAGMA user_version;").use { stmt ->
                if (stmt.step()) stmt.getLong(0) else 0L
            }
            assertEquals(2L, userVersion)
        }
    }

    @Test
    fun `queryFuzzyCandidates honors scope and extension filters for fuzzy subsequence fallback`() = runBlocking {
        val dbFile = File(tempFolder.root, "fuzzy_fallback.db")
        val db = NexoIndexDatabase(dbFile.absolutePath, AndroidSQLiteDriver())
        try {
            val root = "/storage/emulated/0"
            val docs = "$root/Documents"
            val dl = "$root/Download"
            db.upsertEntriesBatch(
                listOf(
                    FileEntry(
                        volumeId = "internal",
                        parentPath = docs,
                        name = "budget_draft_report.pdf",
                        path = "$docs/budget_draft_report.pdf",
                        extension = "pdf",
                        sizeBytes = 4096L,
                        modifiedAtMillis = 1765000001000L,
                        isDirectory = false,
                        isHidden = false,
                        category = FileCategory.DOCUMENTS,
                        mimeType = "application/pdf",
                    ),
                    FileEntry(
                        volumeId = "internal",
                        parentPath = docs,
                        name = "budget_draft_notes.txt",
                        path = "$docs/budget_draft_notes.txt",
                        extension = "txt",
                        sizeBytes = 512L,
                        modifiedAtMillis = 1765000002000L,
                        isDirectory = false,
                        isHidden = false,
                        category = FileCategory.DOCUMENTS,
                        mimeType = "text/plain",
                    ),
                    FileEntry(
                        volumeId = "internal",
                        parentPath = dl,
                        name = "backup_data_release.pdf",
                        path = "$dl/backup_data_release.pdf",
                        extension = "pdf",
                        sizeBytes = 2048L,
                        modifiedAtMillis = 1765000003000L,
                        isDirectory = false,
                        isHidden = false,
                        category = FileCategory.DOCUMENTS,
                        mimeType = "application/pdf",
                    ),
                )
            )
            val parsed = SearchQueryParser.parse("ext:pdf bdr")
            assertTrue(db.searchEntries(parsed, SearchScope.CURRENT_WITH_SUBFOLDERS, docs).isEmpty())

            val candidates = db.queryFuzzyCandidates(parsed, SearchScope.CURRENT_WITH_SUBFOLDERS, docs)
            assertEquals(listOf("budget_draft_report.pdf"), candidates.map { it.name })
            val scored = candidates.mapNotNull { entry ->
                SearchQueryParser.fuzzySubsequenceScore(entry.name, parsed.textTerms)?.let { it to entry.name }
            }
            assertEquals(1, scored.size)
            assertTrue(scored.first().first > 0)
        } finally {
            db.close()
        }
    }
}

