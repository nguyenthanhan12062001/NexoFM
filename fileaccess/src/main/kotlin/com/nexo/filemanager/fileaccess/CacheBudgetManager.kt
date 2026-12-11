package com.nexo.filemanager.fileaccess

import android.content.Context
import com.nexo.filemanager.core.model.NexoStorageBreakdown
import com.nexo.filemanager.core.model.NexoStorageCategory
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * Enforces a single unified 64 MB disk LRU budget across all regenerable Nexo caches,
 * removes legacy `nexo_thumbs`, bounds PHP session data separately, and reports
 * per-category storage consumption for the Settings -> "Nexo Storage" breakdown page.
 */
class CacheBudgetManager(
    private val context: Context,
    private val sharedBudgetBytes: Long = DEFAULT_SHARED_BUDGET_BYTES,
    private val phpSessionBudgetBytes: Long = DEFAULT_PHP_SESSION_BUDGET_BYTES,
) {

    private data class EvictableUnit(
        val files: List<File>,
        val bytes: Long,
        val lastModifiedMillis: Long,
    )

    fun cacheDirsRoot(): File = context.cacheDir

    fun enforceBudget(nowMillis: Long = System.currentTimeMillis()): Long {
        var reclaimed = 0L

        // 1. Delete legacy NexoThumbnailCache directory (all thumbnails now live in Coil image_cache)
        val legacyThumbs = File(context.cacheDir, LEGACY_THUMBS_DIR)
        if (legacyThumbs.exists()) {
            reclaimed += deleteRecursivelyCountingBytes(legacyThumbs)
        }

        // 2. Hard-expire very old items first
        val intentGraceMillis = TimeUnit.MINUTES.toMillis(15)
        val intentMaxAgeMillis = TimeUnit.HOURS.toMillis(24)
        val previewMaxAgeMillis = TimeUnit.HOURS.toMillis(12)
        val activeZipMoveGraceMillis = TimeUnit.MINUTES.toMillis(15)
        val rootTmpMaxAgeMillis = TimeUnit.HOURS.toMillis(1)
        val webSessionMaxAgeMillis = TimeUnit.HOURS.toMillis(24)

        reclaimed += pruneStaleInDir(
            dir = File(context.cacheDir, ARCHIVE_PREVIEW_DIR),
            maxAgeMillis = previewMaxAgeMillis,
            nowMillis = nowMillis,
            shouldSkip = { child ->
                child.isDirectory &&
                    child.name.startsWith("zip_move_") &&
                    (nowMillis - child.lastModified()) < activeZipMoveGraceMillis
            },
        )
        reclaimed += pruneStaleInDir(
            dir = File(context.cacheDir, INTENT_FILES_DIR),
            maxAgeMillis = intentMaxAgeMillis,
            nowMillis = nowMillis,
            shouldSkip = { false },
        )
        reclaimed += pruneRootTmpFiles(nowMillis = nowMillis, maxAgeMillis = rootTmpMaxAgeMillis)
        reclaimed += pruneWebServerDirs(nowMillis = nowMillis, sessionMaxAgeMillis = webSessionMaxAgeMillis)

        // 3. Enforce unified 64 MB LRU across all regenerable caches
        val units = collectSharedEvictableUnits(
            nowMillis = nowMillis,
            intentGraceMillis = intentGraceMillis,
            activeZipMoveGraceMillis = activeZipMoveGraceMillis,
        )
        var currentTotal = calculateSharedRegenerableBytes()
        if (currentTotal > sharedBudgetBytes) {
            val sorted = units.sortedBy { it.lastModifiedMillis }
            for (unit in sorted) {
                if (currentTotal <= sharedBudgetBytes) break
                var deletedBytes = 0L
                for (f in unit.files) {
                    deletedBytes += deleteRecursivelyCountingBytes(f)
                }
                if (deletedBytes > 0L) {
                    currentTotal = (currentTotal - deletedBytes).coerceAtLeast(0L)
                    reclaimed += deletedBytes
                }
            }
        }
        return reclaimed
    }

    fun inspectStorageUsage(
        databaseFile: File = File(context.filesDir, "nexo_index.db"),
        internalTrashDirs: List<File> = defaultInternalTrashDirs(),
    ): NexoStorageBreakdown {
        val imageCacheBytes = folderSize(File(context.cacheDir, COIL_IMAGE_CACHE_DIR)) +
            folderSize(File(context.cacheDir, LEGACY_THUMBS_DIR))
        val archivePreviewBytes = folderSize(File(context.cacheDir, ARCHIVE_PREVIEW_DIR))
        val intentStagingBytes = folderSize(File(context.cacheDir, INTENT_FILES_DIR)) +
            rootTmpFilesSize()
        val webServerBytes = webServerTempSize() + webServerSessionsSize()
        val updateApkBytes = folderSize(File(context.cacheDir, UPDATES_DIR))
        val indexDbBytes = indexDatabaseTotalSize(databaseFile)
        val internalTrashBytes = internalTrashDirs.distinctBy { it.absolutePath }.sumOf { folderSize(it) }

        val sharedRegenerableBytes = imageCacheBytes +
            archivePreviewBytes +
            intentStagingBytes +
            webServerTempSize()

        return NexoStorageBreakdown(
            sharedBudgetLimitBytes = sharedBudgetBytes,
            sharedRegenerableBytes = sharedRegenerableBytes,
            imageThumbnailBytes = imageCacheBytes,
            archivePreviewBytes = archivePreviewBytes,
            intentStagingBytes = intentStagingBytes,
            webServerBytes = webServerBytes,
            updateApkBytes = updateApkBytes,
            indexDbBytes = indexDbBytes,
            internalTrashBytes = internalTrashBytes,
            isLoading = false,
        )
    }

    fun clearCategory(
        category: NexoStorageCategory,
        internalTrashDirs: List<File> = defaultInternalTrashDirs(),
    ): Long {
        return when (category) {
            NexoStorageCategory.IMAGE_THUMBNAIL_CACHE -> {
                val legacy = deleteRecursivelyCountingBytes(File(context.cacheDir, LEGACY_THUMBS_DIR))
                val coil = deleteChildrenCountingBytes(File(context.cacheDir, COIL_IMAGE_CACHE_DIR))
                legacy + coil
            }
            NexoStorageCategory.ARCHIVE_PREVIEW_CACHE -> {
                val now = System.currentTimeMillis()
                val dir = File(context.cacheDir, ARCHIVE_PREVIEW_DIR)
                if (!dir.exists()) 0L else {
                    dir.listFiles().orEmpty().sumOf { child ->
                        // Preserve very recent zip_move staging (<2m) to avoid corrupting active edits
                        if (child.isDirectory && child.name.startsWith("zip_move_") && (now - child.lastModified()) < 120_000L) {
                            0L
                        } else {
                            deleteRecursivelyCountingBytes(child)
                        }
                    }
                }
            }
            NexoStorageCategory.INTENT_STAGING_CACHE -> {
                val intentBytes = deleteChildrenCountingBytes(File(context.cacheDir, INTENT_FILES_DIR))
                val tmpBytes = pruneRootTmpFiles(nowMillis = System.currentTimeMillis(), maxAgeMillis = 0L)
                intentBytes + tmpBytes
            }
            NexoStorageCategory.WEB_SERVER_TEMP_AND_SESSIONS -> {
                clearWebServerTempAndSessions(includeSessions = true)
            }
            NexoStorageCategory.UPDATE_APKS -> {
                deleteChildrenCountingBytes(File(context.cacheDir, UPDATES_DIR))
            }
            NexoStorageCategory.INDEX_DATABASE -> 0L // Handled by NexoIndexDatabase.compactDatabase(forceVacuum = true)
            NexoStorageCategory.INTERNAL_APP_TRASH -> {
                internalTrashDirs.distinctBy { it.absolutePath }.sumOf { dir ->
                    deleteChildrenCountingBytes(dir, keepNames = setOf(".nomedia"))
                }
            }
        }
    }

    fun clearAllRegenerableCaches(): Long {
        var freed = 0L
        freed += clearCategory(NexoStorageCategory.IMAGE_THUMBNAIL_CACHE)
        freed += clearCategory(NexoStorageCategory.ARCHIVE_PREVIEW_CACHE)
        freed += clearCategory(NexoStorageCategory.INTENT_STAGING_CACHE)
        freed += clearWebServerTempAndSessions(includeSessions = false)
        return freed
    }

    fun clearWebServerTemp(profileSafeId: String? = null): Long {
        val webRoot = File(context.cacheDir, WEB_SERVER_DIR)
        if (!webRoot.exists()) return 0L
        var freed = 0L
        if (!profileSafeId.isNullOrBlank()) {
            val tmp = File(File(webRoot, profileSafeId), "tmp")
            freed += deleteChildrenCountingBytes(tmp)
        } else {
            webRoot.listFiles().orEmpty().forEach { siteDir ->
                if (siteDir.isDirectory) {
                    freed += deleteChildrenCountingBytes(File(siteDir, "tmp"))
                }
            }
        }
        return freed
    }

    private fun clearWebServerTempAndSessions(includeSessions: Boolean): Long {
        val webRoot = File(context.cacheDir, WEB_SERVER_DIR)
        if (!webRoot.exists()) return 0L
        var freed = 0L
        webRoot.listFiles().orEmpty().forEach { siteDir ->
            if (siteDir.isDirectory) {
                freed += deleteChildrenCountingBytes(File(siteDir, "tmp"))
                if (includeSessions) {
                    freed += deleteChildrenCountingBytes(File(siteDir, "sessions"))
                }
            }
        }
        return freed
    }

    private fun collectSharedEvictableUnits(
        nowMillis: Long,
        intentGraceMillis: Long,
        activeZipMoveGraceMillis: Long,
    ): List<EvictableUnit> {
        val units = mutableListOf<EvictableUnit>()

        // Coil image_cache: group <hash>.0 + <hash>.1 by stem and never delete journal files
        val coilDir = File(context.cacheDir, COIL_IMAGE_CACHE_DIR)
        if (coilDir.isDirectory) {
            val grouped = linkedMapOf<String, MutableList<File>>()
            coilDir.listFiles().orEmpty().forEach { file ->
                val name = file.name
                if (!file.isFile || name.startsWith("journal")) return@forEach
                val stem = name.substringBeforeLast('.', name)
                grouped.getOrPut(stem) { mutableListOf() }.add(file)
            }
            grouped.values.forEach { files ->
                val bytes = files.sumOf { it.length() }
                val latestMtime = files.maxOfOrNull { it.lastModified() } ?: 0L
                if (bytes > 0L) {
                    units.add(EvictableUnit(files = files, bytes = bytes, lastModifiedMillis = latestMtime))
                }
            }
        }

        // Archive previews
        val previewDir = File(context.cacheDir, ARCHIVE_PREVIEW_DIR)
        if (previewDir.isDirectory) {
            previewDir.listFiles().orEmpty().forEach { child ->
                if (child.isDirectory && child.name.startsWith("zip_move_") &&
                    (nowMillis - child.lastModified()) < activeZipMoveGraceMillis
                ) {
                    return@forEach
                }
                val bytes = folderSize(child)
                if (bytes > 0L) {
                    units.add(EvictableUnit(listOf(child), bytes, child.lastModified()))
                }
            }
        }

        // Intent staging files (respect 15-min grace for active share/open intents)
        val intentDir = File(context.cacheDir, INTENT_FILES_DIR)
        if (intentDir.isDirectory) {
            intentDir.listFiles().orEmpty().forEach { child ->
                if ((nowMillis - child.lastModified()) < intentGraceMillis) return@forEach
                val bytes = folderSize(child)
                if (bytes > 0L) {
                    units.add(EvictableUnit(listOf(child), bytes, child.lastModified()))
                }
            }
        }

        // WebServer tmp files (>5 min old so active CGI request isn't touched)
        val webRoot = File(context.cacheDir, WEB_SERVER_DIR)
        if (webRoot.isDirectory) {
            val tmpGrace = TimeUnit.MINUTES.toMillis(5)
            webRoot.listFiles().orEmpty().forEach { siteDir ->
                val tmpDir = File(siteDir, "tmp")
                if (tmpDir.isDirectory) {
                    tmpDir.listFiles().orEmpty().forEach { child ->
                        if ((nowMillis - child.lastModified()) < tmpGrace) return@forEach
                        val bytes = folderSize(child)
                        if (bytes > 0L) {
                            units.add(EvictableUnit(listOf(child), bytes, child.lastModified()))
                        }
                    }
                }
            }
        }

        // Root cacheDir nexo_*.tmp files (>5 min old)
        val tmpGrace = TimeUnit.MINUTES.toMillis(5)
        context.cacheDir.listFiles().orEmpty().forEach { file ->
            if (file.isFile && file.name.startsWith("nexo_") && file.name.endsWith(".tmp")) {
                if ((nowMillis - file.lastModified()) >= tmpGrace) {
                    val bytes = file.length()
                    if (bytes > 0L) {
                        units.add(EvictableUnit(listOf(file), bytes, file.lastModified()))
                    }
                }
            }
        }

        return units
    }

    private fun calculateSharedRegenerableBytes(): Long {
        return folderSize(File(context.cacheDir, COIL_IMAGE_CACHE_DIR)) +
            folderSize(File(context.cacheDir, ARCHIVE_PREVIEW_DIR)) +
            folderSize(File(context.cacheDir, INTENT_FILES_DIR)) +
            webServerTempSize() +
            rootTmpFilesSize()
    }

    private fun pruneWebServerDirs(nowMillis: Long, sessionMaxAgeMillis: Long): Long {
        val webRoot = File(context.cacheDir, WEB_SERVER_DIR)
        if (!webRoot.isDirectory) return 0L
        var reclaimed = 0L
        val sessionFiles = mutableListOf<Triple<File, Long, Long>>()
        webRoot.listFiles().orEmpty().forEach { siteDir ->
            if (!siteDir.isDirectory) return@forEach
            val sessionDir = File(siteDir, "sessions")
            if (sessionDir.isDirectory) {
                sessionDir.listFiles().orEmpty().forEach { sf ->
                    val len = folderSize(sf)
                    val mtime = sf.lastModified()
                    if ((nowMillis - mtime) > sessionMaxAgeMillis) {
                        reclaimed += deleteRecursivelyCountingBytes(sf)
                    } else if (len > 0L) {
                        sessionFiles.add(Triple(sf, len, mtime))
                    }
                }
            }
        }
        var totalSessionBytes = sessionFiles.sumOf { it.second }
        if (totalSessionBytes > phpSessionBudgetBytes) {
            for ((file, len, _) in sessionFiles.sortedBy { it.third }) {
                if (totalSessionBytes <= phpSessionBudgetBytes) break
                val deleted = deleteRecursivelyCountingBytes(file)
                if (deleted > 0L) {
                    totalSessionBytes = (totalSessionBytes - len).coerceAtLeast(0L)
                    reclaimed += deleted
                }
            }
        }
        return reclaimed
    }

    private fun pruneStaleInDir(
        dir: File,
        maxAgeMillis: Long,
        nowMillis: Long,
        shouldSkip: (File) -> Boolean,
    ): Long {
        if (!dir.isDirectory) return 0L
        var reclaimed = 0L
        dir.listFiles().orEmpty().forEach { child ->
            if (shouldSkip(child)) return@forEach
            if (maxAgeMillis > 0L && (nowMillis - child.lastModified()) > maxAgeMillis) {
                reclaimed += deleteRecursivelyCountingBytes(child)
            }
        }
        return reclaimed
    }

    private fun pruneRootTmpFiles(nowMillis: Long, maxAgeMillis: Long): Long {
        var reclaimed = 0L
        context.cacheDir.listFiles().orEmpty().forEach { file ->
            if (file.isFile && file.name.startsWith("nexo_") && file.name.endsWith(".tmp")) {
                if (maxAgeMillis <= 0L || (nowMillis - file.lastModified()) > maxAgeMillis) {
                    val len = file.length()
                    if (file.delete()) reclaimed += len
                }
            }
        }
        return reclaimed
    }

    private fun rootTmpFilesSize(): Long {
        return context.cacheDir.listFiles().orEmpty().sumOf { file ->
            if (file.isFile && file.name.startsWith("nexo_") && file.name.endsWith(".tmp")) {
                file.length()
            } else {
                0L
            }
        }
    }

    private fun webServerTempSize(): Long {
        val webRoot = File(context.cacheDir, WEB_SERVER_DIR)
        if (!webRoot.isDirectory) return 0L
        return webRoot.listFiles().orEmpty().sumOf { siteDir ->
            if (siteDir.isDirectory) folderSize(File(siteDir, "tmp")) else 0L
        }
    }

    private fun webServerSessionsSize(): Long {
        val webRoot = File(context.cacheDir, WEB_SERVER_DIR)
        if (!webRoot.isDirectory) return 0L
        return webRoot.listFiles().orEmpty().sumOf { siteDir ->
            if (siteDir.isDirectory) folderSize(File(siteDir, "sessions")) else 0L
        }
    }

    private fun indexDatabaseTotalSize(dbFile: File): Long {
        val parent = dbFile.parentFile ?: return 0L
        val base = dbFile.name
        val main = dbFile.takeIf { it.exists() }?.length() ?: 0L
        val wal = File(parent, "$base-wal").takeIf { it.exists() }?.length() ?: 0L
        val shm = File(parent, "$base-shm").takeIf { it.exists() }?.length() ?: 0L
        return main + wal + shm
    }

    private fun defaultInternalTrashDirs(): List<File> {
        val list = mutableListOf<File>()
        list.add(File(context.filesDir, ".nexo_trash"))
        runCatching { context.getExternalFilesDirs(".nexo_trash") }
            .getOrDefault(emptyArray())
            .filterNotNull()
            .forEach(list::add)
        return list.distinctBy { it.absolutePath }
    }

    private fun deleteChildrenCountingBytes(dir: File, keepNames: Set<String> = emptySet()): Long {
        if (!dir.isDirectory) return 0L
        var reclaimed = 0L
        dir.listFiles().orEmpty().forEach { child ->
            if (child.name in keepNames) return@forEach
            reclaimed += deleteRecursivelyCountingBytes(child)
        }
        return reclaimed
    }

    private fun deleteRecursivelyCountingBytes(target: File): Long {
        if (!target.exists()) return 0L
        val bytes = folderSize(target)
        return if (target.deleteRecursively()) bytes else 0L
    }

    private fun folderSize(file: File): Long {
        if (!file.exists()) return 0L
        if (file.isFile) return file.length()
        var sum = 0L
        file.walkTopDown().forEach { node ->
            if (node.isFile) sum += node.length()
        }
        return sum
    }

    companion object {
        const val DEFAULT_SHARED_BUDGET_BYTES = 64L * 1024L * 1024L
        const val DEFAULT_PHP_SESSION_BUDGET_BYTES = 16L * 1024L * 1024L
        const val COIL_IMAGE_CACHE_DIR = "image_cache"
        const val LEGACY_THUMBS_DIR = "nexo_thumbs"
        const val ARCHIVE_PREVIEW_DIR = "nexo_archive_preview"
        const val INTENT_FILES_DIR = "nexo_intent_files"
        const val WEB_SERVER_DIR = "nexo_webserver"
        const val UPDATES_DIR = "updates"
    }
}
