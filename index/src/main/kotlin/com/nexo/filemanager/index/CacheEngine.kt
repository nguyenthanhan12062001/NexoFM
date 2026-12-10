package com.nexo.filemanager.index

import android.util.LruCache
import com.nexo.filemanager.core.model.FileEntry

/**
 * Multi-tier LRU cache for hot directory listings and recent search queries,
 * automatically trimming capacity when the OS signals memory pressure.
 */
class CacheEngine {
    private var directoryCache = LruCache<String, List<FileEntry>>(96)
    private var searchCache = LruCache<String, List<FileEntry>>(32)
    private var folderStatsCache = LruCache<String, Triple<Long, Long, Long>>(256)

    fun getDirectory(key: String): List<FileEntry>? = directoryCache.get(key)

    fun putDirectory(key: String, entries: List<FileEntry>) {
        if (entries.size <= 10_000) {
            directoryCache.put(key, entries)
        }
    }

    fun invalidateDirectory(parentPath: String, invalidateSearch: Boolean = true) {
        val snapshot = directoryCache.snapshot().keys.toList()
        snapshot.filter { it.startsWith("$parentPath|") || it == parentPath }
            .forEach { directoryCache.remove(it) }
        folderStatsCache.remove(parentPath)
        if (invalidateSearch) {
            searchCache.evictAll()
        }
    }

    fun getFolderStats(path: String): Triple<Long, Long, Long>? = folderStatsCache.get(path)

    fun putFolderStats(path: String, stats: Triple<Long, Long, Long>) {
        folderStatsCache.put(path, stats)
    }

    fun invalidateFolderStats(path: String) {
        folderStatsCache.remove(path)
    }

    fun getSearch(key: String): List<FileEntry>? = searchCache.get(key)

    fun putSearch(key: String, entries: List<FileEntry>) {
        searchCache.put(key, entries)
    }

    fun trimForLowMemory(aggressive: Boolean) {
        if (aggressive) {
            directoryCache.evictAll()
            searchCache.evictAll()
            folderStatsCache.evictAll()
        } else {
            directoryCache.trimToSize(24)
            searchCache.trimToSize(8)
            folderStatsCache.trimToSize(64)
        }
    }

    fun clearAll() {
        directoryCache.evictAll()
        searchCache.evictAll()
        folderStatsCache.evictAll()
    }
}
