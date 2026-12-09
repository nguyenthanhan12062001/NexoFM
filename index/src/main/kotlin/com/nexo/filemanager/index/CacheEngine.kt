package com.nexo.filemanager.index

import android.util.LruCache
import com.nexo.filemanager.core.model.FileEntry

/**
 * Multi-tier LRU cache for hot directory listings and recent search queries,
 * automatically trimming capacity when the OS signals memory pressure.
 */
class CacheEngine {
    private var directoryCache = LruCache<String, List<FileEntry>>(64)
    private var searchCache = LruCache<String, List<FileEntry>>(32)

    fun getDirectory(key: String): List<FileEntry>? = directoryCache.get(key)

    fun putDirectory(key: String, entries: List<FileEntry>) {
        if (entries.size <= 5_000) {
            directoryCache.put(key, entries)
        }
    }

    fun invalidateDirectory(parentPath: String) {
        val snapshot = directoryCache.snapshot().keys.toList()
        snapshot.filter { it.startsWith("$parentPath|") || it == parentPath }
            .forEach { directoryCache.remove(it) }
        searchCache.evictAll()
    }

    fun getSearch(key: String): List<FileEntry>? = searchCache.get(key)

    fun putSearch(key: String, entries: List<FileEntry>) {
        searchCache.put(key, entries)
    }

    fun trimForLowMemory(aggressive: Boolean) {
        if (aggressive) {
            directoryCache.evictAll()
            searchCache.evictAll()
        } else {
            directoryCache.trimToSize(16)
            searchCache.trimToSize(8)
        }
    }

    fun clearAll() {
        directoryCache.evictAll()
        searchCache.evictAll()
    }
}
