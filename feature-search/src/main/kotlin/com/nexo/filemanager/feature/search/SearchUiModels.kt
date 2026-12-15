package com.nexo.filemanager.feature.search

import com.nexo.filemanager.core.model.FileEntry
import com.nexo.filemanager.core.search.SearchScope

sealed interface SearchUiAction {
    data class QueryChange(val query: String) : SearchUiAction
    data class ScopeChange(val scope: SearchScope) : SearchUiAction
    data class ToggleFilterToken(val token: String) : SearchUiAction
    data object ClearHistory : SearchUiAction
    data class OpenEntry(val entry: FileEntry) : SearchUiAction
    data class OpenContainingFolder(val entry: FileEntry) : SearchUiAction
    data class MoreAction(val entry: FileEntry) : SearchUiAction
    data object DismissCoachmark : SearchUiAction
}

sealed interface SearchUiEvent {
    data class OpenEntryRequested(val entry: FileEntry) : SearchUiEvent
    data class OpenContainingFolderRequested(val entry: FileEntry) : SearchUiEvent
    data class MoreActionRequested(val entry: FileEntry) : SearchUiEvent
    data object DismissCoachmarkRequested : SearchUiEvent
}
