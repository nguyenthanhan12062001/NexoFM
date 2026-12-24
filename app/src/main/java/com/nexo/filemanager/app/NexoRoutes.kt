package com.nexo.filemanager.app

import com.nexo.filemanager.feature.settings.SettingsSubPage
import kotlinx.serialization.Serializable

@Serializable
sealed interface NexoRoute {
    @Serializable data object Home : NexoRoute
    @Serializable data object Browse : NexoRoute
    @Serializable data object Search : NexoRoute
    @Serializable data object Tasks : NexoRoute
    @Serializable data class Settings(val initialPage: String = SettingsSubPage.HUB.name) : NexoRoute
}
