package com.example.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.nexo.filemanager.core.versioning.UpdateChannel
import com.nexo.filemanager.designsystem.theme.ThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.nexoDataStore: DataStore<Preferences> by preferencesDataStore(name = "nexo_prefs")

data class NexoAppPreferences(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val dynamicColor: Boolean = true,
    val languageTag: String = "",
    val updateChannel: UpdateChannel = UpdateChannel.STABLE,
    val onboardingCompleted: Boolean = false,
    val discoveredFeatures: Set<String> = emptySet(),
    val verifyAfterCopy: Boolean = false,
    val boostFrequentSearch: Boolean = true,
    val saveSearchHistory: Boolean = true,
    val trashRetentionDays: Int = 14,
    val recentDestinations: List<String> = emptyList(),
    val useShizuku: Boolean = true,
)

class NexoPreferencesRepository(private val context: Context) {

    private object Keys {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val DYNAMIC_COLOR = booleanPreferencesKey("dynamic_color")
        val LANGUAGE_TAG = stringPreferencesKey("language_tag")
        val UPDATE_CHANNEL = stringPreferencesKey("update_channel")
        val ONBOARDING_DONE = booleanPreferencesKey("onboarding_done")
        val DISCOVERED_FEATURES = stringSetPreferencesKey("discovered_features")
        val VERIFY_COPY = booleanPreferencesKey("verify_copy")
        val BOOST_FREQUENT = booleanPreferencesKey("boost_frequent")
        val SAVE_SEARCH_HISTORY = booleanPreferencesKey("save_search_history")
        val TRASH_RETENTION_DAYS = intPreferencesKey("trash_retention_days")
        val RECENT_DESTINATIONS = stringPreferencesKey("recent_destinations")
        val USE_SHIZUKU = booleanPreferencesKey("use_shizuku")
    }

    val preferences: Flow<NexoAppPreferences> = context.nexoDataStore.data.map { prefs ->
        NexoAppPreferences(
            themeMode = runCatching { ThemeMode.valueOf(prefs[Keys.THEME_MODE] ?: "") }
                .getOrDefault(ThemeMode.SYSTEM),
            dynamicColor = prefs[Keys.DYNAMIC_COLOR] ?: true,
            languageTag = prefs[Keys.LANGUAGE_TAG] ?: "",
            updateChannel = runCatching { UpdateChannel.valueOf(prefs[Keys.UPDATE_CHANNEL] ?: "") }
                .getOrDefault(UpdateChannel.STABLE),
            onboardingCompleted = prefs[Keys.ONBOARDING_DONE] ?: false,
            discoveredFeatures = prefs[Keys.DISCOVERED_FEATURES] ?: emptySet(),
            verifyAfterCopy = prefs[Keys.VERIFY_COPY] ?: false,
            boostFrequentSearch = prefs[Keys.BOOST_FREQUENT] ?: true,
            saveSearchHistory = prefs[Keys.SAVE_SEARCH_HISTORY] ?: true,
            trashRetentionDays = prefs[Keys.TRASH_RETENTION_DAYS] ?: 14,
            recentDestinations = (prefs[Keys.RECENT_DESTINATIONS] ?: "")
                .split("|").filter { it.isNotBlank() },
            useShizuku = prefs[Keys.USE_SHIZUKU] ?: true,
        )
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.nexoDataStore.edit { it[Keys.THEME_MODE] = mode.name }
    }

    suspend fun setDynamicColor(enabled: Boolean) {
        context.nexoDataStore.edit { it[Keys.DYNAMIC_COLOR] = enabled }
    }

    suspend fun setLanguageTag(tag: String) {
        context.nexoDataStore.edit { it[Keys.LANGUAGE_TAG] = tag }
    }

    suspend fun setUpdateChannel(channel: UpdateChannel) {
        context.nexoDataStore.edit { it[Keys.UPDATE_CHANNEL] = channel.name }
    }

    suspend fun completeOnboarding() {
        context.nexoDataStore.edit { it[Keys.ONBOARDING_DONE] = true }
    }

    suspend fun resetOnboardingAndDiscovery() {
        context.nexoDataStore.edit {
            it[Keys.ONBOARDING_DONE] = false
            it[Keys.DISCOVERED_FEATURES] = emptySet()
        }
    }

    suspend fun markFeatureDiscovered(featureKey: String) {
        context.nexoDataStore.edit { prefs ->
            val current = prefs[Keys.DISCOVERED_FEATURES] ?: emptySet()
            prefs[Keys.DISCOVERED_FEATURES] = current + featureKey
        }
    }

    suspend fun setVerifyAfterCopy(enabled: Boolean) {
        context.nexoDataStore.edit { it[Keys.VERIFY_COPY] = enabled }
    }

    suspend fun setBoostFrequentSearch(enabled: Boolean) {
        context.nexoDataStore.edit { it[Keys.BOOST_FREQUENT] = enabled }
    }

    suspend fun setSaveSearchHistory(enabled: Boolean) {
        context.nexoDataStore.edit { it[Keys.SAVE_SEARCH_HISTORY] = enabled }
    }

    suspend fun addRecentDestination(path: String) {
        context.nexoDataStore.edit { prefs ->
            val existing = (prefs[Keys.RECENT_DESTINATIONS] ?: "").split("|").filter { it.isNotBlank() }
            val updated = (listOf(path) + existing.filter { it != path }).take(6)
            prefs[Keys.RECENT_DESTINATIONS] = updated.joinToString("|")
        }
    }

    suspend fun setUseShizuku(enabled: Boolean) {
        context.nexoDataStore.edit { it[Keys.USE_SHIZUKU] = enabled }
    }

    suspend fun clearAll() {
        context.nexoDataStore.edit { it.clear() }
    }
}
