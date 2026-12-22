package com.nexo.filemanager.feature.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nexo.filemanager.core.coroutines.DispatcherProvider
import com.nexo.filemanager.core.model.IndexProgress
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class HomeViewModel(
    private val repository: HomeRepository,
    private val dispatchers: DispatcherProvider,
) : ViewModel() {

    private val _events = MutableSharedFlow<HomeUiEvent>(extraBufferCapacity = 16)
    val events: SharedFlow<HomeUiEvent> = _events.asSharedFlow()

    val uiState: StateFlow<HomeUiState> = repository.homeState.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = HomeUiState(),
    )

    val breakdownState: StateFlow<HomeBreakdownUiState> = repository.breakdownState.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = HomeBreakdownUiState(),
    )

    val indexProgress: StateFlow<IndexProgress> = repository.indexProgress

    fun onAction(action: HomeUiAction) {
        when (action) {
            is HomeUiAction.OpenVolume -> _events.tryEmit(HomeUiEvent.NavigateToPath(action.volume.rootPath))
            is HomeUiAction.OpenCategory -> _events.tryEmit(HomeUiEvent.OpenCategorySearch(action.category))
            is HomeUiAction.OpenPath -> _events.tryEmit(HomeUiEvent.NavigateToPath(action.path))
            is HomeUiAction.OpenFile -> {
                if (action.file.isDirectory) {
                    _events.tryEmit(HomeUiEvent.NavigateToPath(action.file.path))
                } else {
                    _events.tryEmit(HomeUiEvent.OpenFileRequested(action.file))
                }
            }
            is HomeUiAction.OpenContainingFolder -> {
                _events.tryEmit(HomeUiEvent.NavigateToPath(action.file.parentPath))
            }
            HomeUiAction.SeeAllRecent -> _events.tryEmit(HomeUiEvent.OpenRecentFilesSearch)
            HomeUiAction.PauseIndex -> repository.pauseIndex()
            HomeUiAction.ResumeIndex -> repository.resumeIndex()
            HomeUiAction.RescanIndex -> {
                viewModelScope.launch(dispatchers.io) {
                    repository.rescanIndex()
                }
            }
            HomeUiAction.GrantStoragePermission -> _events.tryEmit(HomeUiEvent.GrantStoragePermissionRequested)
            HomeUiAction.AddSafFolder -> _events.tryEmit(HomeUiEvent.AddSafFolderRequested)
            HomeUiAction.OpenSettings -> _events.tryEmit(HomeUiEvent.OpenSettingsRequested)
            HomeUiAction.OpenUpdates -> _events.tryEmit(HomeUiEvent.OpenUpdatesRequested)
            HomeUiAction.DismissCoachmark -> {
                viewModelScope.launch(dispatchers.io) {
                    repository.dismissCoachmark()
                }
            }
            HomeUiAction.RequestShizuku -> repository.requestShizuku()
            HomeUiAction.OpenStorageAnalyzer -> _events.tryEmit(HomeUiEvent.OpenStorageAnalyzerRequested)
            HomeUiAction.OpenWifiTransfer -> _events.tryEmit(HomeUiEvent.OpenWifiTransferRequested)
            HomeUiAction.OpenLanClients -> _events.tryEmit(HomeUiEvent.OpenLanClientsRequested)
            HomeUiAction.OpenAppManager -> _events.tryEmit(HomeUiEvent.OpenAppManagerRequested)
            HomeUiAction.OpenVault -> _events.tryEmit(HomeUiEvent.OpenVaultRequested)
            HomeUiAction.OpenWebServer -> _events.tryEmit(HomeUiEvent.OpenWebServerRequested)
            HomeUiAction.OpenPluginCenter -> _events.tryEmit(HomeUiEvent.OpenPluginCenterRequested)
            is HomeUiAction.OpenPlugin -> _events.tryEmit(HomeUiEvent.OpenPluginRequested(action.pluginId))
            HomeUiAction.LoadStorageBreakdown -> {
                viewModelScope.launch(dispatchers.io) {
                    repository.loadStorageBreakdown()
                }
            }
            HomeUiAction.OpenCleanup -> _events.tryEmit(HomeUiEvent.OpenCleanupRequested)
            HomeUiAction.OpenSearch -> _events.tryEmit(HomeUiEvent.OpenSearchRequested)
            HomeUiAction.OpenTaggedSearch -> _events.tryEmit(HomeUiEvent.OpenTaggedSearchRequested)
            is HomeUiAction.OpenEntryContextMenu -> _events.tryEmit(HomeUiEvent.MoreActionRequested(action.file))
        }
    }
}
