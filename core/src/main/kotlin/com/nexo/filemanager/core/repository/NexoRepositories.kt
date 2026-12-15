package com.nexo.filemanager.core.repository

import com.nexo.filemanager.core.journal.FileOpJournalRecord
import com.nexo.filemanager.core.model.FileEntry
import com.nexo.filemanager.core.search.ParsedSearchQuery
import com.nexo.filemanager.core.search.SearchScope
import kotlinx.coroutines.flow.Flow

interface SearchRepository {
    val history: Flow<List<String>>
    suspend fun search(
        query: String,
        parsed: ParsedSearchQuery,
        scope: SearchScope,
        currentFolderPath: String,
        boostFrequent: Boolean,
    ): List<FileEntry>

    suspend fun recordHistory(query: String)
    suspend fun clearHistory()
}

interface JournalRepository {
    val recentRecords: Flow<List<FileOpJournalRecord>>
    suspend fun undo(record: FileOpJournalRecord): Result<Int>
    suspend fun redo(record: FileOpJournalRecord): Result<Int>
}

interface TrashSummaryRepository {
    val trashCount: Flow<Int>
}
