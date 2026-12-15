package com.nexo.filemanager.feature.search

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nexo.filemanager.core.coroutines.DispatcherProvider
import com.nexo.filemanager.core.model.FileCategory
import com.nexo.filemanager.core.model.FileEntry
import com.nexo.filemanager.core.repository.SearchRepository
import com.nexo.filemanager.core.search.ParsedSearchQuery
import com.nexo.filemanager.core.search.SearchQueryParser
import com.nexo.filemanager.core.search.SearchScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class SearchViewModel(
    private val searchRepository: SearchRepository,
    private val dispatchers: DispatcherProvider,
    isIndexScanningFlow: Flow<Boolean> = flowOf(false),
    boostFrequentFlow: Flow<Boolean> = flowOf(true),
    coachmarkFlow: Flow<Boolean> = flowOf(false),
    private val onDismissCoachmark: suspend () -> Unit = {},
) : ViewModel() {

    private data class LocalSearchState(
        val query: String = "",
        val scope: SearchScope = SearchScope.ALL_DEVICE,
        val currentFolderPath: String = "/storage/emulated/0",
        val currentFolderName: String = "",
        val results: List<FileEntry> = emptyList(),
        val interpretedChips: List<String> = emptyList(),
        val autoFocusOnEnter: Boolean = false,
    )

    private val localState = MutableStateFlow(LocalSearchState())
    private val _events = MutableSharedFlow<SearchUiEvent>(extraBufferCapacity = 16)
    val events: SharedFlow<SearchUiEvent> = _events.asSharedFlow()

    private var boostFrequentLatest = true
    private var searchJob: Job? = null

    init {
        viewModelScope.launch(dispatchers.main) {
            boostFrequentFlow.collect { boostFrequentLatest = it }
        }
    }

    val uiState: StateFlow<SearchUiState> = combine(
        localState,
        searchRepository.history,
        isIndexScanningFlow,
        coachmarkFlow,
    ) { local, history, scanning, showCoachmark ->
        SearchUiState(
            query = local.query,
            scope = local.scope,
            currentFolderName = local.currentFolderName,
            results = local.results,
            history = history,
            isIndexScanning = scanning,
            showDiscoveryCoachmark = showCoachmark,
            autoFocusOnEnter = local.autoFocusOnEnter,
            interpretedChips = local.interpretedChips,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = SearchUiState(),
    )

    fun configureContext(
        currentFolderPath: String,
        scope: SearchScope? = null,
        initialQuery: String? = null,
        autoFocus: Boolean = false,
    ) {
        val folderName = currentFolderPath.trimEnd('/').substringAfterLast('/').ifEmpty { "Storage" }
        val nextQuery = initialQuery ?: localState.value.query
        val nextScope = scope ?: localState.value.scope
        localState.update {
            it.copy(
                currentFolderPath = currentFolderPath,
                currentFolderName = folderName,
                scope = nextScope,
                query = nextQuery,
                autoFocusOnEnter = autoFocus,
            )
        }
        triggerSearch(nextQuery, immediate = initialQuery != null)
    }

    fun onAction(action: SearchUiAction) {
        when (action) {
            is SearchUiAction.QueryChange -> {
                localState.update { it.copy(query = action.query) }
                triggerSearch(action.query, immediate = action.query.isBlank())
            }
            is SearchUiAction.ScopeChange -> {
                localState.update { it.copy(scope = action.scope) }
                triggerSearch(localState.value.query, immediate = true)
            }
            is SearchUiAction.ToggleFilterToken -> toggleToken(action.token)
            SearchUiAction.ClearHistory -> {
                viewModelScope.launch(dispatchers.io) {
                    searchRepository.clearHistory()
                }
            }
            is SearchUiAction.OpenEntry -> {
                _events.tryEmit(SearchUiEvent.OpenEntryRequested(action.entry))
            }
            is SearchUiAction.OpenContainingFolder -> {
                _events.tryEmit(SearchUiEvent.OpenContainingFolderRequested(action.entry))
            }
            is SearchUiAction.MoreAction -> {
                _events.tryEmit(SearchUiEvent.MoreActionRequested(action.entry))
            }
            SearchUiAction.DismissCoachmark -> {
                viewModelScope.launch(dispatchers.io) {
                    onDismissCoachmark()
                }
                _events.tryEmit(SearchUiEvent.DismissCoachmarkRequested)
            }
        }
    }

    private fun toggleToken(token: String) {
        val current = localState.value.query.trim()
        val parts = current.split(Regex("\\s+")).filter { it.isNotEmpty() }.toMutableList()
        val existingIdx = parts.indexOfFirst { it.equals(token, ignoreCase = true) }
        if (existingIdx >= 0) {
            parts.removeAt(existingIdx)
        } else {
            parts.add(0, token)
        }
        val nextQuery = parts.joinToString(" ")
        localState.update { it.copy(query = nextQuery) }
        triggerSearch(nextQuery, immediate = true)
    }

    private fun triggerSearch(query: String, immediate: Boolean) {
        searchJob?.cancel()
        if (query.isBlank()) {
            localState.update { it.copy(results = emptyList(), interpretedChips = emptyList()) }
            return
        }
        searchJob = viewModelScope.launch(dispatchers.main) {
            if (!immediate) {
                delay(180L)
            }
            val parsed = withContext(dispatchers.default) {
                SearchQueryParser.parse(query)
            }
            val chips = buildInterpretedChips(parsed)
            val snap = localState.value
            val hits = withContext(dispatchers.io) {
                searchRepository.search(
                    query = query,
                    parsed = parsed,
                    scope = snap.scope,
                    currentFolderPath = snap.currentFolderPath,
                    boostFrequent = boostFrequentLatest,
                )
            }
            if (localState.value.query == query) {
                localState.update { it.copy(results = hits, interpretedChips = chips) }
                if (hits.isNotEmpty() && query.trim().length >= 2) {
                    withContext(dispatchers.io) {
                        searchRepository.recordHistory(query.trim())
                    }
                }
            }
        }
    }

    private fun buildInterpretedChips(parsed: ParsedSearchQuery): List<String> {
        val chips = mutableListOf<String>()
        parsed.categoryFilters.forEach { cat ->
            val label = when (cat) {
                FileCategory.IMAGES -> "Images"
                FileCategory.VIDEOS -> "Videos"
                FileCategory.AUDIO -> "Audio"
                FileCategory.DOCUMENTS -> "Documents"
                FileCategory.ARCHIVES -> "Archives"
                FileCategory.APK -> "APKs"
                FileCategory.DOWNLOADS -> "Downloads"
                FileCategory.FOLDERS -> "Folders"
                FileCategory.OTHER -> "Other"
            }
            chips.add("type:$label")
        }
        parsed.extensions.forEach { chips.add(".$it") }
        parsed.sizeRange?.let { chips.add("size:${it.rawToken}") }
        parsed.dateRange?.let { chips.add("date:${it.rawToken}") }
        parsed.folderPathFragment?.let { chips.add("in:$it") }
        parsed.contentTerm?.let { chips.add("content:$it") }
        return chips
    }
}
