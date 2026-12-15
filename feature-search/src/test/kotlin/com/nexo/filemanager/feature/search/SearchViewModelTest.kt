package com.nexo.filemanager.feature.search

import com.nexo.filemanager.core.coroutines.DispatcherProvider
import com.nexo.filemanager.core.model.FileCategory
import com.nexo.filemanager.core.model.FileEntry
import com.nexo.filemanager.core.repository.SearchRepository
import com.nexo.filemanager.core.search.ParsedSearchQuery
import com.nexo.filemanager.core.search.SearchScope
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SearchViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun testDispatchers(): DispatcherProvider = object : DispatcherProvider {
        override val main: CoroutineDispatcher = testDispatcher
        override val io: CoroutineDispatcher = testDispatcher
        override val default: CoroutineDispatcher = testDispatcher
    }

    private class FakeSearchRepository : SearchRepository {
        val historyFlow = MutableStateFlow<List<String>>(emptyList())
        override val history: Flow<List<String>> = historyFlow
        var lastParsed: ParsedSearchQuery? = null
        var lastScope: SearchScope? = null
        var resultsToReturn: List<FileEntry> = listOf(
            FileEntry(
                id = 1L,
                volumeId = "internal",
                parentPath = "/storage/emulated/0/Download",
                name = "invoice.pdf",
                path = "/storage/emulated/0/Download/invoice.pdf",
                extension = "pdf",
                sizeBytes = 4096L,
                modifiedAtMillis = 10_000L,
                isDirectory = false,
                isHidden = false,
                category = FileCategory.DOCUMENTS,
                mimeType = "application/pdf",
            )
        )

        override suspend fun search(
            query: String,
            parsed: ParsedSearchQuery,
            scope: SearchScope,
            currentFolderPath: String,
            boostFrequent: Boolean,
        ): List<FileEntry> {
            lastParsed = parsed
            lastScope = scope
            return resultsToReturn
        }

        override suspend fun recordHistory(query: String) {
            historyFlow.value = (listOf(query) + historyFlow.value).distinct()
        }

        override suspend fun clearHistory() {
            historyFlow.value = emptyList()
        }
    }

    @Test
    fun `debounces query, extracts interpreted chips, and toggles filter tokens`() = runTest(testDispatcher) {
        Dispatchers.setMain(testDispatcher)
        val repo = FakeSearchRepository()
        val vm = SearchViewModel(repo, testDispatchers())
        val job = backgroundScope.launch { vm.uiState.collect {} }

        vm.onAction(SearchUiAction.QueryChange("ext:pdf invoice"))
        advanceTimeBy(250L)
        advanceUntilIdle()

        assertEquals(1, vm.uiState.value.results.size)
        assertTrue(vm.uiState.value.interpretedChips.contains(".pdf"))
        assertEquals(listOf("ext:pdf invoice"), repo.historyFlow.value)

        vm.onAction(SearchUiAction.ScopeChange(SearchScope.CURRENT_FOLDER))
        advanceUntilIdle()
        assertEquals(SearchScope.CURRENT_FOLDER, repo.lastScope)

        vm.onAction(SearchUiAction.ToggleFilterToken("size:large"))
        advanceUntilIdle()
        assertTrue(vm.uiState.value.query.contains("size:large"))

        vm.onAction(SearchUiAction.ClearHistory)
        advanceUntilIdle()
        assertTrue(vm.uiState.value.history.isEmpty())
        job.cancel()
    }
}
