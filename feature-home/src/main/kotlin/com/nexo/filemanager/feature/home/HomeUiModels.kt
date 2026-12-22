package com.nexo.filemanager.feature.home

import androidx.compose.runtime.Immutable
import com.nexo.filemanager.core.model.FileCategory
import com.nexo.filemanager.core.model.FileEntry
import com.nexo.filemanager.core.model.IndexProgress
import com.nexo.filemanager.core.model.StorageVolumeInfo
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

@Immutable
data class HomeBreakdownUiState(
    val categoryBreakdown: Map<FileCategory, Long> = emptyMap(),
    val totalAnalyzedBytes: Long = 0L,
    val isAnalyzingBreakdown: Boolean = false,
    val showCleanupAction: Boolean = false,
)

interface HomeRepository {
    val homeState: Flow<HomeUiState>
    val breakdownState: Flow<HomeBreakdownUiState>
    val indexProgress: StateFlow<IndexProgress>

    fun pauseIndex()
    fun resumeIndex()
    suspend fun rescanIndex()
    suspend fun loadStorageBreakdown()
    suspend fun dismissCoachmark()
    fun requestShizuku()
}

sealed interface HomeUiAction {
    data class OpenVolume(val volume: StorageVolumeInfo) : HomeUiAction
    data class OpenCategory(val category: FileCategory) : HomeUiAction
    data class OpenPath(val path: String) : HomeUiAction
    data class OpenFile(val file: FileEntry) : HomeUiAction
    data object PauseIndex : HomeUiAction
    data object ResumeIndex : HomeUiAction
    data object RescanIndex : HomeUiAction
    data object GrantStoragePermission : HomeUiAction
    data object AddSafFolder : HomeUiAction
    data object OpenSettings : HomeUiAction
    data object OpenUpdates : HomeUiAction
    data object DismissCoachmark : HomeUiAction
    data object RequestShizuku : HomeUiAction
    data class OpenContainingFolder(val file: FileEntry) : HomeUiAction
    data object SeeAllRecent : HomeUiAction
    data object OpenStorageAnalyzer : HomeUiAction
    data object OpenWifiTransfer : HomeUiAction
    data object OpenLanClients : HomeUiAction
    data object OpenAppManager : HomeUiAction
    data object OpenVault : HomeUiAction
    data object OpenWebServer : HomeUiAction
    data object OpenPluginCenter : HomeUiAction
    data class OpenPlugin(val pluginId: String) : HomeUiAction
    data object LoadStorageBreakdown : HomeUiAction
    data object OpenCleanup : HomeUiAction
    data object OpenSearch : HomeUiAction
    data object OpenTaggedSearch : HomeUiAction
    data class OpenEntryContextMenu(val file: FileEntry) : HomeUiAction
}

sealed interface HomeUiEvent {
    data class NavigateToPath(val path: String) : HomeUiEvent
    data class OpenFileRequested(val file: FileEntry) : HomeUiEvent
    data class OpenCategorySearch(val category: FileCategory) : HomeUiEvent
    data object OpenRecentFilesSearch : HomeUiEvent
    data object OpenSearchRequested : HomeUiEvent
    data object OpenTaggedSearchRequested : HomeUiEvent
    data class MoreActionRequested(val file: FileEntry) : HomeUiEvent
    data object GrantStoragePermissionRequested : HomeUiEvent
    data object AddSafFolderRequested : HomeUiEvent
    data object OpenSettingsRequested : HomeUiEvent
    data object OpenUpdatesRequested : HomeUiEvent
    data object OpenStorageAnalyzerRequested : HomeUiEvent
    data object OpenWifiTransferRequested : HomeUiEvent
    data object OpenLanClientsRequested : HomeUiEvent
    data object OpenAppManagerRequested : HomeUiEvent
    data object OpenVaultRequested : HomeUiEvent
    data object OpenWebServerRequested : HomeUiEvent
    data object OpenPluginCenterRequested : HomeUiEvent
    data class OpenPluginRequested(val pluginId: String) : HomeUiEvent
    data object OpenCleanupRequested : HomeUiEvent
}
