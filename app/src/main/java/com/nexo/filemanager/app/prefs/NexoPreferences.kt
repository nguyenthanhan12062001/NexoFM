package com.nexo.filemanager.app.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.nexo.filemanager.core.model.LanConnectionConfig
import com.nexo.filemanager.core.versioning.UpdateChannel
import com.nexo.filemanager.core.webserver.WebsiteProfile
import com.nexo.filemanager.designsystem.theme.CustomFontConfig
import com.nexo.filemanager.designsystem.theme.CustomFontSlot
import com.nexo.filemanager.designsystem.theme.ThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import com.nexo.filemanager.core.model.ShellMacro
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private val Context.nexoDataStore: DataStore<Preferences> by preferencesDataStore(name = "nexo_prefs")

data class StartupPrefsSnapshot(
    val isCachePrimed: Boolean,
    val preferences: NexoAppPreferences,
)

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

    // 1. General
    val sourceDirectory: String = "/storage/emulated/0",
    val externalStorageAction: String = "Browse",
    val storageOpenAction: String = "Open",
    val fileOpenAction: String = "View",
    val confirmBeforeCancel: Boolean = true,
    val confirmBeforeOverwrite: Boolean = true,
    val backButtonBehavior: String = "Parent Folder",
    val deleteAfterCompression: Boolean = false,
    val interactivePaste: Boolean = true,
    val useCustomArchiveDir: Boolean = false,
    val archiveDirectory: String = "/storage/emulated/0/Download",

    // 2. Interface
    val toolbarColor: String = "Default",
    val fileIconTheme: String = "Modern",
    val folderColor: String = "Default",
    val showFab: Boolean = true,
    val transparentAddButtons: Boolean = false,
    val listItemSize: String = "Medium",
    val fontSize: String = "Normal",
    val customFontDisplayName: String = "",
    val customFontRegularPath: String = "",
    val customFontMediumPath: String = "",
    val customFontSemiBoldPath: String = "",
    val customFontBoldPath: String = "",
    val customFontIsVariable: Boolean = false,
    val backgroundStyle: String = "Default",
    val customBackgroundPath: String = "",
    val enableAnimations: Boolean = true,
    val enableFastScroll: Boolean = true,
    val showFavoritesPanel: Boolean = true,

    // 3. File Management
    val defaultSortField: String = "NAME",
    val defaultSortDirection: String = "ASCENDING",
    val showParentDirectory: Boolean = true,
    val showHiddenFiles: Boolean = false,
    val defaultViewMode: String = "DETAILS",
    val showFileSize: Boolean = true,
    val showFileDate: Boolean = true,
    val showFileTime: Boolean = false,
    val showThumbnails: Boolean = true,
    val pdfThumbnails: Boolean = true,
    val videoThumbnails: Boolean = true,
    val musicArtwork: Boolean = true,
    val apkIcons: Boolean = true,
    val showFolderSizes: Boolean = false,

    // 4. Compression
    val openFilesDirectlyFromArchive: Boolean = true,
    val sevenZipCompressionLevel: Int = 5,
    val zipCompressionLevel: Int = 6,
    val forceAllCompressionLevels: Boolean = false,
    val defaultCharacterEncoding: String = "UTF-8",
    val compressionParallelism: Int = 4,
    val sevenZipMethod: String = "LZMA2",
    val solidCompression: Boolean = true,
    val combinePipelineOperations: Boolean = true,

    // 5. Security, Vault & LAN
    val appLockEnabled: Boolean = false,
    val biometricUnlockEnabled: Boolean = false,
    val pinHash: String = "",
    val securityQuestion: String = "",
    val securityAnswerHash: String = "",
    val vaultPaths: Set<String> = emptySet(),
    val vaultAutoLockTimeoutMinutes: Int = 5,
    val lanConnections: List<LanConnectionConfig> = emptyList(),

    // 6. Plugin System, Web Server & Feature Flags
    val disabledPluginIds: Set<String> = emptySet(),
    val websiteProfiles: List<WebsiteProfile> = emptyList(),
    val activeWebsiteProfileId: String = "",
    val webServerWasRunning: Boolean = false,
    val featureFlagOverrides: Map<String, Boolean> = emptyMap(),

    // 7. Hidden Developer Console, Hacker Theme & Terminal
    val developerModeUnlocked: Boolean = false,
    val hackerAccentVariant: String = "Green",
    val hackerCursorEnabled: Boolean = true,
    val shellBookmarks: List<String> = emptyList(),
    val shellHistory: List<String> = emptyList(),
    val shellMacros: List<ShellMacro> = emptyList(),
    val lastLogcatPackage: String = "",
) {
    fun toCustomFontConfig(): CustomFontConfig = CustomFontConfig(
        displayName = customFontDisplayName,
        regularPath = customFontRegularPath,
        mediumPath = customFontMediumPath,
        semiBoldPath = customFontSemiBoldPath,
        boldPath = customFontBoldPath,
        isVariableWeight = customFontIsVariable,
    )
}

class NexoPreferencesRepository(private val context: Context) {

    private val startupPrefs by lazy(LazyThreadSafetyMode.NONE) {
        context.getSharedPreferences(STARTUP_PREFS_NAME, Context.MODE_PRIVATE)
    }

    private object StartupKeys {
        const val CACHE_PRIMED = "startup_cache_primed"
        const val ONBOARDING_DONE = "onboarding_done"
        const val DISCOVERED_FEATURES = "discovered_features"
        const val THEME_MODE = "theme_mode"
        const val DYNAMIC_COLOR = "dynamic_color"
        const val LANGUAGE_TAG = "language_tag"
        const val SOURCE_DIRECTORY = "source_directory"
        const val USE_SHIZUKU = "use_shizuku"
        const val APP_LOCK_ENABLED = "app_lock_enabled"
        const val TOOLBAR_COLOR = "toolbar_color"
        const val FOLDER_COLOR = "folder_color"
        const val DISABLED_PLUGIN_IDS = "disabled_plugin_ids"
        const val WEB_SERVER_WAS_RUNNING = "web_server_was_running"
        const val ACTIVE_WEB_PROFILE_JSON = "active_web_profile_json"
        const val DEVELOPER_MODE_UNLOCKED = "developer_mode_unlocked"
        const val HACKER_ACCENT_VARIANT = "hacker_accent_variant"
        const val HACKER_CURSOR_ENABLED = "hacker_cursor_enabled"
    }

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

        // General keys
        val SOURCE_DIRECTORY = stringPreferencesKey("source_directory")
        val EXTERNAL_STORAGE_ACTION = stringPreferencesKey("external_storage_action")
        val STORAGE_OPEN_ACTION = stringPreferencesKey("storage_open_action")
        val FILE_OPEN_ACTION = stringPreferencesKey("file_open_action")
        val CONFIRM_BEFORE_CANCEL = booleanPreferencesKey("confirm_before_cancel")
        val CONFIRM_BEFORE_OVERWRITE = booleanPreferencesKey("confirm_before_overwrite")
        val BACK_BUTTON_BEHAVIOR = stringPreferencesKey("back_button_behavior")
        val DELETE_AFTER_COMPRESSION = booleanPreferencesKey("delete_after_compression")
        val INTERACTIVE_PASTE = booleanPreferencesKey("interactive_paste")
        val USE_CUSTOM_ARCHIVE_DIR = booleanPreferencesKey("use_custom_archive_dir")
        val ARCHIVE_DIRECTORY = stringPreferencesKey("archive_directory")

        // Interface keys
        val TOOLBAR_COLOR = stringPreferencesKey("toolbar_color")
        val FILE_ICON_THEME = stringPreferencesKey("file_icon_theme")
        val FOLDER_COLOR = stringPreferencesKey("folder_color")
        val SHOW_FAB = booleanPreferencesKey("show_fab")
        val TRANSPARENT_ADD_BUTTONS = booleanPreferencesKey("transparent_add_buttons")
        val LIST_ITEM_SIZE = stringPreferencesKey("list_item_size")
        val FONT_SIZE = stringPreferencesKey("font_size")
        val CUSTOM_FONT_DISPLAY_NAME = stringPreferencesKey("custom_font_display_name")
        val CUSTOM_FONT_REGULAR_PATH = stringPreferencesKey("custom_font_regular_path")
        val CUSTOM_FONT_MEDIUM_PATH = stringPreferencesKey("custom_font_medium_path")
        val CUSTOM_FONT_SEMIBOLD_PATH = stringPreferencesKey("custom_font_semibold_path")
        val CUSTOM_FONT_BOLD_PATH = stringPreferencesKey("custom_font_bold_path")
        val CUSTOM_FONT_IS_VARIABLE = booleanPreferencesKey("custom_font_is_variable")
        val BACKGROUND_STYLE = stringPreferencesKey("background_style")
        val CUSTOM_BACKGROUND_PATH = stringPreferencesKey("custom_background_path")
        val ENABLE_ANIMATIONS = booleanPreferencesKey("enable_animations")
        val ENABLE_FAST_SCROLL = booleanPreferencesKey("enable_fast_scroll")
        val SHOW_FAVORITES_PANEL = booleanPreferencesKey("show_favorites_panel")

        // File Management keys
        val DEFAULT_SORT_FIELD = stringPreferencesKey("default_sort_field")
        val DEFAULT_SORT_DIRECTION = stringPreferencesKey("default_sort_direction")
        val SHOW_PARENT_DIRECTORY = booleanPreferencesKey("show_parent_directory")
        val SHOW_HIDDEN_FILES = booleanPreferencesKey("show_hidden_files")
        val DEFAULT_VIEW_MODE = stringPreferencesKey("default_view_mode")
        val SHOW_FILE_SIZE = booleanPreferencesKey("show_file_size")
        val SHOW_FILE_DATE = booleanPreferencesKey("show_file_date")
        val SHOW_FILE_TIME = booleanPreferencesKey("show_file_time")
        val SHOW_THUMBNAILS = booleanPreferencesKey("show_thumbnails")
        val PDF_THUMBNAILS = booleanPreferencesKey("pdf_thumbnails")
        val VIDEO_THUMBNAILS = booleanPreferencesKey("video_thumbnails")
        val MUSIC_ARTWORK = booleanPreferencesKey("music_artwork")
        val APK_ICONS = booleanPreferencesKey("apk_icons")
        val SHOW_FOLDER_SIZES = booleanPreferencesKey("show_folder_sizes")

        // Compression keys
        val OPEN_FILES_DIRECTLY = booleanPreferencesKey("open_files_directly")
        val SEVEN_ZIP_LEVEL = intPreferencesKey("seven_zip_level")
        val ZIP_LEVEL = intPreferencesKey("zip_level")
        val FORCE_ALL_LEVELS = booleanPreferencesKey("force_all_levels")
        val DEFAULT_ENCODING = stringPreferencesKey("default_encoding")
        val COMPRESSION_PARALLELISM = intPreferencesKey("compression_parallelism")
        val SEVEN_ZIP_METHOD = stringPreferencesKey("seven_zip_method")
        val SOLID_COMPRESSION = booleanPreferencesKey("solid_compression")
        val COMBINE_PIPELINE = booleanPreferencesKey("combine_pipeline")

        // Security, Vault & LAN keys
        val APP_LOCK_ENABLED = booleanPreferencesKey("app_lock_enabled")
        val BIOMETRIC_UNLOCK_ENABLED = booleanPreferencesKey("biometric_unlock_enabled")
        val PIN_HASH = stringPreferencesKey("pin_hash")
        val SECURITY_QUESTION = stringPreferencesKey("security_question")
        val SECURITY_ANSWER_HASH = stringPreferencesKey("security_answer_hash")
        val VAULT_PATHS = stringSetPreferencesKey("vault_paths")
        val VAULT_AUTO_LOCK_MINUTES = intPreferencesKey("vault_auto_lock_minutes")
        val LAN_CONNECTIONS_JSON = stringPreferencesKey("lan_connections_json")

        // Plugin System, Web Server & Feature Flags keys
        val DISABLED_PLUGIN_IDS = stringSetPreferencesKey("disabled_plugin_ids")
        val WEBSITE_PROFILES_JSON = stringPreferencesKey("website_profiles_json")
        val ACTIVE_WEBSITE_PROFILE_ID = stringPreferencesKey("active_website_profile_id")
        val WEB_SERVER_WAS_RUNNING = booleanPreferencesKey("web_server_was_running")
        val FEATURE_FLAG_OVERRIDES_JSON = stringPreferencesKey("feature_flag_overrides_json")

        // Hidden Developer Console, Hacker Theme & Terminal keys
        val DEVELOPER_MODE_UNLOCKED = booleanPreferencesKey("developer_mode_unlocked")
        val HACKER_ACCENT_VARIANT = stringPreferencesKey("hacker_accent_variant")
        val HACKER_CURSOR_ENABLED = booleanPreferencesKey("hacker_cursor_enabled")
        val SHELL_BOOKMARKS_JSON = stringPreferencesKey("shell_bookmarks_json")
        val SHELL_HISTORY_JSON = stringPreferencesKey("shell_history_json")
        val SHELL_MACROS_JSON = stringPreferencesKey("shell_macros_json")
        val LAST_LOGCAT_PACKAGE = stringPreferencesKey("last_logcat_package")
    }

    fun readStartupSnapshot(): StartupPrefsSnapshot {
        val sp = startupPrefs
        val primed = sp.getBoolean(StartupKeys.CACHE_PRIMED, false)
        if (!primed) {
            return StartupPrefsSnapshot(
                isCachePrimed = false,
                preferences = NexoAppPreferences(),
            )
        }
        val themeMode = runCatching {
            ThemeMode.valueOf(sp.getString(StartupKeys.THEME_MODE, ThemeMode.SYSTEM.name).orEmpty())
        }.getOrDefault(ThemeMode.SYSTEM)
        val discovered = sp.getStringSet(StartupKeys.DISCOVERED_FEATURES, emptySet())
            ?.toSet()
            ?: emptySet()
        return StartupPrefsSnapshot(
            isCachePrimed = true,
            preferences = NexoAppPreferences(
                themeMode = themeMode,
                dynamicColor = sp.getBoolean(StartupKeys.DYNAMIC_COLOR, true),
                languageTag = sp.getString(StartupKeys.LANGUAGE_TAG, "").orEmpty(),
                onboardingCompleted = sp.getBoolean(StartupKeys.ONBOARDING_DONE, false),
                discoveredFeatures = discovered,
                useShizuku = sp.getBoolean(StartupKeys.USE_SHIZUKU, true),
                sourceDirectory = sp.getString(StartupKeys.SOURCE_DIRECTORY, "/storage/emulated/0")
                    ?: "/storage/emulated/0",
                toolbarColor = sp.getString(StartupKeys.TOOLBAR_COLOR, "Default") ?: "Default",
                folderColor = sp.getString(StartupKeys.FOLDER_COLOR, "Default") ?: "Default",
                appLockEnabled = sp.getBoolean(StartupKeys.APP_LOCK_ENABLED, false),
                disabledPluginIds = sp.getStringSet(StartupKeys.DISABLED_PLUGIN_IDS, emptySet())
                    ?.toSet()
                    ?: emptySet(),
                webServerWasRunning = sp.getBoolean(StartupKeys.WEB_SERVER_WAS_RUNNING, false),
                developerModeUnlocked = sp.getBoolean(StartupKeys.DEVELOPER_MODE_UNLOCKED, false),
                hackerAccentVariant = sp.getString(StartupKeys.HACKER_ACCENT_VARIANT, "Green") ?: "Green",
                hackerCursorEnabled = sp.getBoolean(StartupKeys.HACKER_CURSOR_ENABLED, true),
            ),
        )
    }

    private fun syncStartupCache(mapped: NexoAppPreferences) {
        val sp = startupPrefs
        val alreadyPrimed = sp.getBoolean(StartupKeys.CACHE_PRIMED, false)
        val cachedDiscovered = sp.getStringSet(StartupKeys.DISCOVERED_FEATURES, emptySet())
        val needsUpdate = !alreadyPrimed ||
            sp.getBoolean(StartupKeys.ONBOARDING_DONE, false) != mapped.onboardingCompleted ||
            cachedDiscovered != mapped.discoveredFeatures ||
            sp.getString(StartupKeys.THEME_MODE, "") != mapped.themeMode.name ||
            sp.getBoolean(StartupKeys.DYNAMIC_COLOR, true) != mapped.dynamicColor ||
            sp.getString(StartupKeys.LANGUAGE_TAG, "") != mapped.languageTag ||
            sp.getString(StartupKeys.SOURCE_DIRECTORY, "") != mapped.sourceDirectory ||
            sp.getString(StartupKeys.TOOLBAR_COLOR, "") != mapped.toolbarColor ||
            sp.getString(StartupKeys.FOLDER_COLOR, "") != mapped.folderColor ||
            sp.getBoolean(StartupKeys.USE_SHIZUKU, true) != mapped.useShizuku ||
            sp.getBoolean(StartupKeys.APP_LOCK_ENABLED, false) != mapped.appLockEnabled ||
            sp.getStringSet(StartupKeys.DISABLED_PLUGIN_IDS, emptySet()) != mapped.disabledPluginIds ||
            sp.getBoolean(StartupKeys.WEB_SERVER_WAS_RUNNING, false) != mapped.webServerWasRunning ||
            sp.getBoolean(StartupKeys.DEVELOPER_MODE_UNLOCKED, false) != mapped.developerModeUnlocked ||
            sp.getString(StartupKeys.HACKER_ACCENT_VARIANT, "Green") != mapped.hackerAccentVariant ||
            sp.getBoolean(StartupKeys.HACKER_CURSOR_ENABLED, true) != mapped.hackerCursorEnabled
        if (!needsUpdate) return

        sp.edit()
            .putBoolean(StartupKeys.CACHE_PRIMED, true)
            .putBoolean(StartupKeys.ONBOARDING_DONE, mapped.onboardingCompleted)
            .putStringSet(StartupKeys.DISCOVERED_FEATURES, mapped.discoveredFeatures.toSet())
            .putString(StartupKeys.THEME_MODE, mapped.themeMode.name)
            .putBoolean(StartupKeys.DYNAMIC_COLOR, mapped.dynamicColor)
            .putString(StartupKeys.LANGUAGE_TAG, mapped.languageTag)
            .putString(StartupKeys.SOURCE_DIRECTORY, mapped.sourceDirectory)
            .putString(StartupKeys.TOOLBAR_COLOR, mapped.toolbarColor)
            .putString(StartupKeys.FOLDER_COLOR, mapped.folderColor)
            .putBoolean(StartupKeys.USE_SHIZUKU, mapped.useShizuku)
            .putBoolean(StartupKeys.APP_LOCK_ENABLED, mapped.appLockEnabled)
            .putStringSet(StartupKeys.DISABLED_PLUGIN_IDS, mapped.disabledPluginIds.toSet())
            .putBoolean(StartupKeys.WEB_SERVER_WAS_RUNNING, mapped.webServerWasRunning)
            .putBoolean(StartupKeys.DEVELOPER_MODE_UNLOCKED, mapped.developerModeUnlocked)
            .putString(StartupKeys.HACKER_ACCENT_VARIANT, mapped.hackerAccentVariant)
            .putBoolean(StartupKeys.HACKER_CURSOR_ENABLED, mapped.hackerCursorEnabled)
            .apply()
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

            sourceDirectory = prefs[Keys.SOURCE_DIRECTORY] ?: "/storage/emulated/0",
            externalStorageAction = prefs[Keys.EXTERNAL_STORAGE_ACTION] ?: "Browse",
            storageOpenAction = prefs[Keys.STORAGE_OPEN_ACTION] ?: "Open",
            fileOpenAction = prefs[Keys.FILE_OPEN_ACTION] ?: "View",
            confirmBeforeCancel = prefs[Keys.CONFIRM_BEFORE_CANCEL] ?: true,
            confirmBeforeOverwrite = prefs[Keys.CONFIRM_BEFORE_OVERWRITE] ?: true,
            backButtonBehavior = prefs[Keys.BACK_BUTTON_BEHAVIOR] ?: "Parent Folder",
            deleteAfterCompression = prefs[Keys.DELETE_AFTER_COMPRESSION] ?: false,
            interactivePaste = prefs[Keys.INTERACTIVE_PASTE] ?: true,
            useCustomArchiveDir = prefs[Keys.USE_CUSTOM_ARCHIVE_DIR] ?: false,
            archiveDirectory = prefs[Keys.ARCHIVE_DIRECTORY] ?: "/storage/emulated/0/Download",

            toolbarColor = prefs[Keys.TOOLBAR_COLOR] ?: "Default",
            fileIconTheme = prefs[Keys.FILE_ICON_THEME] ?: "Modern",
            folderColor = prefs[Keys.FOLDER_COLOR] ?: "Default",
            showFab = prefs[Keys.SHOW_FAB] ?: true,
            transparentAddButtons = prefs[Keys.TRANSPARENT_ADD_BUTTONS] ?: false,
            listItemSize = prefs[Keys.LIST_ITEM_SIZE] ?: "Medium",
            fontSize = prefs[Keys.FONT_SIZE] ?: "Normal",
            customFontDisplayName = prefs[Keys.CUSTOM_FONT_DISPLAY_NAME] ?: "",
            customFontRegularPath = prefs[Keys.CUSTOM_FONT_REGULAR_PATH] ?: "",
            customFontMediumPath = prefs[Keys.CUSTOM_FONT_MEDIUM_PATH] ?: "",
            customFontSemiBoldPath = prefs[Keys.CUSTOM_FONT_SEMIBOLD_PATH] ?: "",
            customFontBoldPath = prefs[Keys.CUSTOM_FONT_BOLD_PATH] ?: "",
            customFontIsVariable = prefs[Keys.CUSTOM_FONT_IS_VARIABLE] ?: false,
            backgroundStyle = prefs[Keys.BACKGROUND_STYLE] ?: "Default",
            customBackgroundPath = prefs[Keys.CUSTOM_BACKGROUND_PATH] ?: "",
            enableAnimations = prefs[Keys.ENABLE_ANIMATIONS] ?: true,
            enableFastScroll = prefs[Keys.ENABLE_FAST_SCROLL] ?: true,
            showFavoritesPanel = prefs[Keys.SHOW_FAVORITES_PANEL] ?: true,

            defaultSortField = prefs[Keys.DEFAULT_SORT_FIELD] ?: "NAME",
            defaultSortDirection = prefs[Keys.DEFAULT_SORT_DIRECTION] ?: "ASCENDING",
            showParentDirectory = prefs[Keys.SHOW_PARENT_DIRECTORY] ?: true,
            showHiddenFiles = prefs[Keys.SHOW_HIDDEN_FILES] ?: false,
            defaultViewMode = prefs[Keys.DEFAULT_VIEW_MODE] ?: "DETAILS",
            showFileSize = prefs[Keys.SHOW_FILE_SIZE] ?: true,
            showFileDate = prefs[Keys.SHOW_FILE_DATE] ?: true,
            showFileTime = prefs[Keys.SHOW_FILE_TIME] ?: false,
            showThumbnails = prefs[Keys.SHOW_THUMBNAILS] ?: true,
            pdfThumbnails = prefs[Keys.PDF_THUMBNAILS] ?: true,
            videoThumbnails = prefs[Keys.VIDEO_THUMBNAILS] ?: true,
            musicArtwork = prefs[Keys.MUSIC_ARTWORK] ?: true,
            apkIcons = prefs[Keys.APK_ICONS] ?: true,
            showFolderSizes = prefs[Keys.SHOW_FOLDER_SIZES] ?: false,

            openFilesDirectlyFromArchive = prefs[Keys.OPEN_FILES_DIRECTLY] ?: true,
            sevenZipCompressionLevel = prefs[Keys.SEVEN_ZIP_LEVEL] ?: 5,
            zipCompressionLevel = prefs[Keys.ZIP_LEVEL] ?: 6,
            forceAllCompressionLevels = prefs[Keys.FORCE_ALL_LEVELS] ?: false,
            defaultCharacterEncoding = prefs[Keys.DEFAULT_ENCODING] ?: "UTF-8",
            compressionParallelism = prefs[Keys.COMPRESSION_PARALLELISM] ?: 4,
            sevenZipMethod = prefs[Keys.SEVEN_ZIP_METHOD] ?: "LZMA2",
            solidCompression = prefs[Keys.SOLID_COMPRESSION] ?: true,
            combinePipelineOperations = prefs[Keys.COMBINE_PIPELINE] ?: true,

            appLockEnabled = prefs[Keys.APP_LOCK_ENABLED] ?: false,
            biometricUnlockEnabled = prefs[Keys.BIOMETRIC_UNLOCK_ENABLED] ?: false,
            pinHash = prefs[Keys.PIN_HASH] ?: "",
            securityQuestion = prefs[Keys.SECURITY_QUESTION] ?: "",
            securityAnswerHash = prefs[Keys.SECURITY_ANSWER_HASH] ?: "",
            vaultPaths = prefs[Keys.VAULT_PATHS] ?: emptySet(),
            vaultAutoLockTimeoutMinutes = prefs[Keys.VAULT_AUTO_LOCK_MINUTES] ?: 5,
            lanConnections = decodeLanConnections(prefs[Keys.LAN_CONNECTIONS_JSON].orEmpty()),
            disabledPluginIds = prefs[Keys.DISABLED_PLUGIN_IDS] ?: emptySet(),
            websiteProfiles = decodeWebsiteProfiles(prefs[Keys.WEBSITE_PROFILES_JSON].orEmpty()),
            activeWebsiteProfileId = prefs[Keys.ACTIVE_WEBSITE_PROFILE_ID] ?: "",
            webServerWasRunning = prefs[Keys.WEB_SERVER_WAS_RUNNING] ?: false,
            featureFlagOverrides = decodeFeatureFlags(prefs[Keys.FEATURE_FLAG_OVERRIDES_JSON].orEmpty()),
            developerModeUnlocked = prefs[Keys.DEVELOPER_MODE_UNLOCKED] ?: false,
            hackerAccentVariant = prefs[Keys.HACKER_ACCENT_VARIANT] ?: "Green",
            hackerCursorEnabled = prefs[Keys.HACKER_CURSOR_ENABLED] ?: true,
            shellBookmarks = decodeStringList(prefs[Keys.SHELL_BOOKMARKS_JSON].orEmpty()),
            shellHistory = decodeStringList(prefs[Keys.SHELL_HISTORY_JSON].orEmpty()),
            shellMacros = decodeShellMacros(prefs[Keys.SHELL_MACROS_JSON].orEmpty()),
            lastLogcatPackage = prefs[Keys.LAST_LOGCAT_PACKAGE] ?: "",
        ).also(::syncStartupCache)
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        startupPrefs.edit().putString(StartupKeys.THEME_MODE, mode.name).apply()
        context.nexoDataStore.edit { it[Keys.THEME_MODE] = mode.name }
    }
    suspend fun setDynamicColor(enabled: Boolean) {
        startupPrefs.edit().putBoolean(StartupKeys.DYNAMIC_COLOR, enabled).apply()
        context.nexoDataStore.edit { it[Keys.DYNAMIC_COLOR] = enabled }
    }
    suspend fun setLanguageTag(tag: String) {
        context.getSharedPreferences(LOCALE_PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(LOCALE_PREF_KEY, tag)
            .commit()
        startupPrefs.edit().putString(StartupKeys.LANGUAGE_TAG, tag).apply()
        context.nexoDataStore.edit { it[Keys.LANGUAGE_TAG] = tag }
    }
    suspend fun setUpdateChannel(channel: UpdateChannel) { context.nexoDataStore.edit { it[Keys.UPDATE_CHANNEL] = channel.name } }
    suspend fun completeOnboarding() {
        startupPrefs.edit()
            .putBoolean(StartupKeys.CACHE_PRIMED, true)
            .putBoolean(StartupKeys.ONBOARDING_DONE, true)
            .apply()
        context.nexoDataStore.edit { it[Keys.ONBOARDING_DONE] = true }
    }
    suspend fun resetOnboardingAndDiscovery() {
        startupPrefs.edit()
            .putBoolean(StartupKeys.CACHE_PRIMED, true)
            .putBoolean(StartupKeys.ONBOARDING_DONE, false)
            .putStringSet(StartupKeys.DISCOVERED_FEATURES, emptySet())
            .apply()
        context.nexoDataStore.edit {
            it[Keys.ONBOARDING_DONE] = false
            it[Keys.DISCOVERED_FEATURES] = emptySet()
        }
    }
    suspend fun markFeatureDiscovered(featureKey: String) {
        val currentCached = startupPrefs.getStringSet(StartupKeys.DISCOVERED_FEATURES, emptySet())
            ?.toSet()
            ?: emptySet()
        startupPrefs.edit()
            .putBoolean(StartupKeys.CACHE_PRIMED, true)
            .putStringSet(StartupKeys.DISCOVERED_FEATURES, currentCached + featureKey)
            .apply()
        context.nexoDataStore.edit { prefs ->
            val current = prefs[Keys.DISCOVERED_FEATURES] ?: emptySet()
            prefs[Keys.DISCOVERED_FEATURES] = current + featureKey
        }
    }
    suspend fun setVerifyAfterCopy(enabled: Boolean) { context.nexoDataStore.edit { it[Keys.VERIFY_COPY] = enabled } }
    suspend fun setBoostFrequentSearch(enabled: Boolean) { context.nexoDataStore.edit { it[Keys.BOOST_FREQUENT] = enabled } }
    suspend fun setSaveSearchHistory(enabled: Boolean) { context.nexoDataStore.edit { it[Keys.SAVE_SEARCH_HISTORY] = enabled } }
    suspend fun addRecentDestination(path: String) {
        context.nexoDataStore.edit { prefs ->
            val existing = (prefs[Keys.RECENT_DESTINATIONS] ?: "").split("|").filter { it.isNotBlank() }
            val updated = (listOf(path) + existing.filter { it != path }).take(6)
            prefs[Keys.RECENT_DESTINATIONS] = updated.joinToString("|")
        }
    }
    suspend fun setUseShizuku(enabled: Boolean) {
        startupPrefs.edit().putBoolean(StartupKeys.USE_SHIZUKU, enabled).apply()
        context.nexoDataStore.edit { it[Keys.USE_SHIZUKU] = enabled }
    }

    // General Setters
    suspend fun setSourceDirectory(dir: String) {
        startupPrefs.edit().putString(StartupKeys.SOURCE_DIRECTORY, dir).apply()
        context.nexoDataStore.edit { it[Keys.SOURCE_DIRECTORY] = dir }
    }
    suspend fun setExternalStorageAction(action: String) { context.nexoDataStore.edit { it[Keys.EXTERNAL_STORAGE_ACTION] = action } }
    suspend fun setStorageOpenAction(action: String) { context.nexoDataStore.edit { it[Keys.STORAGE_OPEN_ACTION] = action } }
    suspend fun setFileOpenAction(action: String) { context.nexoDataStore.edit { it[Keys.FILE_OPEN_ACTION] = action } }
    suspend fun setConfirmBeforeCancel(enabled: Boolean) { context.nexoDataStore.edit { it[Keys.CONFIRM_BEFORE_CANCEL] = enabled } }
    suspend fun setConfirmBeforeOverwrite(enabled: Boolean) { context.nexoDataStore.edit { it[Keys.CONFIRM_BEFORE_OVERWRITE] = enabled } }
    suspend fun setBackButtonBehavior(behavior: String) { context.nexoDataStore.edit { it[Keys.BACK_BUTTON_BEHAVIOR] = behavior } }
    suspend fun setDeleteAfterCompression(enabled: Boolean) { context.nexoDataStore.edit { it[Keys.DELETE_AFTER_COMPRESSION] = enabled } }
    suspend fun setInteractivePaste(enabled: Boolean) { context.nexoDataStore.edit { it[Keys.INTERACTIVE_PASTE] = enabled } }
    suspend fun setUseCustomArchiveDir(enabled: Boolean) { context.nexoDataStore.edit { it[Keys.USE_CUSTOM_ARCHIVE_DIR] = enabled } }
    suspend fun setArchiveDirectory(dir: String) { context.nexoDataStore.edit { it[Keys.ARCHIVE_DIRECTORY] = dir } }

    // Interface Setters
    suspend fun setToolbarColor(color: String) {
        startupPrefs.edit().putString(StartupKeys.TOOLBAR_COLOR, color).apply()
        context.nexoDataStore.edit { it[Keys.TOOLBAR_COLOR] = color }
    }
    suspend fun setFileIconTheme(theme: String) { context.nexoDataStore.edit { it[Keys.FILE_ICON_THEME] = theme } }
    suspend fun setFolderColor(color: String) {
        startupPrefs.edit().putString(StartupKeys.FOLDER_COLOR, color).apply()
        context.nexoDataStore.edit { it[Keys.FOLDER_COLOR] = color }
    }
    suspend fun setShowFab(enabled: Boolean) { context.nexoDataStore.edit { it[Keys.SHOW_FAB] = enabled } }
    suspend fun setTransparentAddButtons(enabled: Boolean) { context.nexoDataStore.edit { it[Keys.TRANSPARENT_ADD_BUTTONS] = enabled } }
    suspend fun setListItemSize(size: String) { context.nexoDataStore.edit { it[Keys.LIST_ITEM_SIZE] = size } }
    suspend fun setFontSize(size: String) { context.nexoDataStore.edit { it[Keys.FONT_SIZE] = size } }
    suspend fun saveCustomFontSlot(
        slot: CustomFontSlot,
        filePath: String,
        displayName: String? = null,
        isVariableWeight: Boolean? = null,
    ) {
        context.nexoDataStore.edit { prefs ->
            when (slot) {
                CustomFontSlot.REGULAR -> {
                    prefs[Keys.CUSTOM_FONT_REGULAR_PATH] = filePath
                    if (displayName != null) prefs[Keys.CUSTOM_FONT_DISPLAY_NAME] = displayName
                    if (isVariableWeight != null) prefs[Keys.CUSTOM_FONT_IS_VARIABLE] = isVariableWeight
                }
                CustomFontSlot.MEDIUM -> prefs[Keys.CUSTOM_FONT_MEDIUM_PATH] = filePath
                CustomFontSlot.SEMIBOLD -> prefs[Keys.CUSTOM_FONT_SEMIBOLD_PATH] = filePath
                CustomFontSlot.BOLD -> prefs[Keys.CUSTOM_FONT_BOLD_PATH] = filePath
            }
        }
    }
    suspend fun clearCustomFontSlot(slot: CustomFontSlot) {
        context.nexoDataStore.edit { prefs ->
            when (slot) {
                CustomFontSlot.REGULAR -> {
                    prefs.remove(Keys.CUSTOM_FONT_DISPLAY_NAME)
                    prefs.remove(Keys.CUSTOM_FONT_REGULAR_PATH)
                    prefs.remove(Keys.CUSTOM_FONT_MEDIUM_PATH)
                    prefs.remove(Keys.CUSTOM_FONT_SEMIBOLD_PATH)
                    prefs.remove(Keys.CUSTOM_FONT_BOLD_PATH)
                    prefs.remove(Keys.CUSTOM_FONT_IS_VARIABLE)
                }
                CustomFontSlot.MEDIUM -> prefs.remove(Keys.CUSTOM_FONT_MEDIUM_PATH)
                CustomFontSlot.SEMIBOLD -> prefs.remove(Keys.CUSTOM_FONT_SEMIBOLD_PATH)
                CustomFontSlot.BOLD -> prefs.remove(Keys.CUSTOM_FONT_BOLD_PATH)
            }
        }
    }
    suspend fun resetCustomFont() {
        clearCustomFontSlot(CustomFontSlot.REGULAR)
    }
    suspend fun setBackgroundStyle(style: String) { context.nexoDataStore.edit { it[Keys.BACKGROUND_STYLE] = style } }
    suspend fun setCustomBackgroundPath(path: String) { context.nexoDataStore.edit { it[Keys.CUSTOM_BACKGROUND_PATH] = path } }
    suspend fun setEnableAnimations(enabled: Boolean) { context.nexoDataStore.edit { it[Keys.ENABLE_ANIMATIONS] = enabled } }
    suspend fun setEnableFastScroll(enabled: Boolean) { context.nexoDataStore.edit { it[Keys.ENABLE_FAST_SCROLL] = enabled } }
    suspend fun setShowFavoritesPanel(enabled: Boolean) { context.nexoDataStore.edit { it[Keys.SHOW_FAVORITES_PANEL] = enabled } }

    // File Management Setters
    suspend fun setDefaultSortField(field: String) { context.nexoDataStore.edit { it[Keys.DEFAULT_SORT_FIELD] = field } }
    suspend fun setDefaultSortDirection(dir: String) { context.nexoDataStore.edit { it[Keys.DEFAULT_SORT_DIRECTION] = dir } }
    suspend fun setShowParentDirectory(enabled: Boolean) { context.nexoDataStore.edit { it[Keys.SHOW_PARENT_DIRECTORY] = enabled } }
    suspend fun setShowHiddenFiles(enabled: Boolean) { context.nexoDataStore.edit { it[Keys.SHOW_HIDDEN_FILES] = enabled } }
    suspend fun setDefaultViewMode(mode: String) { context.nexoDataStore.edit { it[Keys.DEFAULT_VIEW_MODE] = mode } }
    suspend fun setShowFileSize(enabled: Boolean) { context.nexoDataStore.edit { it[Keys.SHOW_FILE_SIZE] = enabled } }
    suspend fun setShowFileDate(enabled: Boolean) { context.nexoDataStore.edit { it[Keys.SHOW_FILE_DATE] = enabled } }
    suspend fun setShowFileTime(enabled: Boolean) { context.nexoDataStore.edit { it[Keys.SHOW_FILE_TIME] = enabled } }
    suspend fun setShowThumbnails(enabled: Boolean) { context.nexoDataStore.edit { it[Keys.SHOW_THUMBNAILS] = enabled } }
    suspend fun setPdfThumbnails(enabled: Boolean) { context.nexoDataStore.edit { it[Keys.PDF_THUMBNAILS] = enabled } }
    suspend fun setVideoThumbnails(enabled: Boolean) { context.nexoDataStore.edit { it[Keys.VIDEO_THUMBNAILS] = enabled } }
    suspend fun setMusicArtwork(enabled: Boolean) { context.nexoDataStore.edit { it[Keys.MUSIC_ARTWORK] = enabled } }
    suspend fun setApkIcons(enabled: Boolean) { context.nexoDataStore.edit { it[Keys.APK_ICONS] = enabled } }
    suspend fun setShowFolderSizes(enabled: Boolean) { context.nexoDataStore.edit { it[Keys.SHOW_FOLDER_SIZES] = enabled } }
    suspend fun setTrashRetentionDays(days: Int) { context.nexoDataStore.edit { it[Keys.TRASH_RETENTION_DAYS] = days } }

    // Compression Setters
    suspend fun setOpenFilesDirectlyFromArchive(enabled: Boolean) { context.nexoDataStore.edit { it[Keys.OPEN_FILES_DIRECTLY] = enabled } }
    suspend fun setSevenZipCompressionLevel(level: Int) { context.nexoDataStore.edit { it[Keys.SEVEN_ZIP_LEVEL] = level } }
    suspend fun setZipCompressionLevel(level: Int) { context.nexoDataStore.edit { it[Keys.ZIP_LEVEL] = level } }
    suspend fun setForceAllCompressionLevels(enabled: Boolean) { context.nexoDataStore.edit { it[Keys.FORCE_ALL_LEVELS] = enabled } }
    suspend fun setDefaultCharacterEncoding(encoding: String) { context.nexoDataStore.edit { it[Keys.DEFAULT_ENCODING] = encoding } }
    suspend fun setCompressionParallelism(threads: Int) { context.nexoDataStore.edit { it[Keys.COMPRESSION_PARALLELISM] = threads } }
    suspend fun setSevenZipMethod(method: String) { context.nexoDataStore.edit { it[Keys.SEVEN_ZIP_METHOD] = method } }
    suspend fun setSolidCompression(enabled: Boolean) { context.nexoDataStore.edit { it[Keys.SOLID_COMPRESSION] = enabled } }
    suspend fun setCombinePipelineOperations(enabled: Boolean) { context.nexoDataStore.edit { it[Keys.COMBINE_PIPELINE] = enabled } }

    // Security, Vault & LAN Setters
    suspend fun setAppLockEnabled(enabled: Boolean) {
        startupPrefs.edit().putBoolean(StartupKeys.APP_LOCK_ENABLED, enabled).apply()
        context.nexoDataStore.edit { it[Keys.APP_LOCK_ENABLED] = enabled }
    }
    suspend fun setBiometricUnlockEnabled(enabled: Boolean) { context.nexoDataStore.edit { it[Keys.BIOMETRIC_UNLOCK_ENABLED] = enabled } }
    suspend fun savePinCredentials(
        pinHash: String,
        securityQuestion: String,
        securityAnswerHash: String,
        enableAppLock: Boolean = true,
    ) {
        startupPrefs.edit().putBoolean(StartupKeys.APP_LOCK_ENABLED, enableAppLock).apply()
        context.nexoDataStore.edit {
            it[Keys.PIN_HASH] = pinHash
            it[Keys.SECURITY_QUESTION] = securityQuestion
            it[Keys.SECURITY_ANSWER_HASH] = securityAnswerHash
            it[Keys.APP_LOCK_ENABLED] = enableAppLock
        }
    }
    suspend fun updatePinOnly(pinHash: String) {
        context.nexoDataStore.edit { it[Keys.PIN_HASH] = pinHash }
    }
    suspend fun updateSecurityQuestion(question: String, answerHash: String) {
        context.nexoDataStore.edit {
            it[Keys.SECURITY_QUESTION] = question
            it[Keys.SECURITY_ANSWER_HASH] = answerHash
        }
    }
    suspend fun clearPinCredentials() {
        startupPrefs.edit().putBoolean(StartupKeys.APP_LOCK_ENABLED, false).apply()
        context.nexoDataStore.edit {
            it[Keys.APP_LOCK_ENABLED] = false
            it[Keys.BIOMETRIC_UNLOCK_ENABLED] = false
            it.remove(Keys.PIN_HASH)
            it.remove(Keys.SECURITY_QUESTION)
            it.remove(Keys.SECURITY_ANSWER_HASH)
        }
    }
    suspend fun addVaultPath(path: String) {
        context.nexoDataStore.edit { prefs ->
            val current = prefs[Keys.VAULT_PATHS] ?: emptySet()
            prefs[Keys.VAULT_PATHS] = current + path
        }
    }
    suspend fun removeVaultPath(path: String) {
        context.nexoDataStore.edit { prefs ->
            val current = prefs[Keys.VAULT_PATHS] ?: emptySet()
            prefs[Keys.VAULT_PATHS] = current - path
        }
    }
    suspend fun setVaultAutoLockTimeoutMinutes(minutes: Int) {
        context.nexoDataStore.edit { it[Keys.VAULT_AUTO_LOCK_MINUTES] = minutes }
    }
    suspend fun setFeatureFlagOverride(flagId: String, enabled: Boolean) {
        context.nexoDataStore.edit { prefs ->
            val existing = decodeFeatureFlags(prefs[Keys.FEATURE_FLAG_OVERRIDES_JSON].orEmpty()).toMutableMap()
            existing[flagId] = enabled
            prefs[Keys.FEATURE_FLAG_OVERRIDES_JSON] = runCatching { jsonCodec.encodeToString(existing) }.getOrDefault("{}")
        }
    }
    suspend fun saveLanConnections(list: List<LanConnectionConfig>) {
        val encoded = runCatching { jsonCodec.encodeToString(list) }.getOrDefault("[]")
        context.nexoDataStore.edit { it[Keys.LAN_CONNECTIONS_JSON] = encoded }
    }

    private fun decodeLanConnections(raw: String): List<LanConnectionConfig> {
        if (raw.isBlank()) return emptyList()
        return runCatching { jsonCodec.decodeFromString<List<LanConnectionConfig>>(raw) }.getOrDefault(emptyList())
    }

    suspend fun setPluginEnabled(pluginId: String, enabled: Boolean) {
        val currentCached = startupPrefs.getStringSet(StartupKeys.DISABLED_PLUGIN_IDS, emptySet())
            ?.toSet()
            ?: emptySet()
        val updatedCached = if (enabled) currentCached - pluginId else currentCached + pluginId
        startupPrefs.edit().putStringSet(StartupKeys.DISABLED_PLUGIN_IDS, updatedCached).apply()
        context.nexoDataStore.edit { prefs ->
            val current = prefs[Keys.DISABLED_PLUGIN_IDS] ?: emptySet()
            prefs[Keys.DISABLED_PLUGIN_IDS] = if (enabled) current - pluginId else current + pluginId
        }
    }

    suspend fun saveWebsiteProfiles(profiles: List<WebsiteProfile>, activeId: String? = null) {
        val encoded = runCatching { jsonCodec.encodeToString(profiles) }.getOrDefault("[]")
        context.nexoDataStore.edit { prefs ->
            prefs[Keys.WEBSITE_PROFILES_JSON] = encoded
            if (activeId != null) {
                prefs[Keys.ACTIVE_WEBSITE_PROFILE_ID] = activeId
            }
        }
        val activeProfile = profiles.firstOrNull { it.id == activeId }
        if (activeProfile != null) {
            cacheActiveWebProfileSync(activeProfile)
        }
    }

    suspend fun setActiveWebsiteProfileId(profileId: String) {
        context.nexoDataStore.edit { it[Keys.ACTIVE_WEBSITE_PROFILE_ID] = profileId }
    }

    fun cacheActiveWebProfileSync(profile: WebsiteProfile?) {
        val raw = if (profile != null) runCatching { jsonCodec.encodeToString(profile) }.getOrNull() else null
        startupPrefs.edit().putString(StartupKeys.ACTIVE_WEB_PROFILE_JSON, raw).apply()
    }

    fun setWebServerRunningSync(running: Boolean, activeProfile: WebsiteProfile? = null) {
        val edit = startupPrefs.edit().putBoolean(StartupKeys.WEB_SERVER_WAS_RUNNING, running)
        if (activeProfile != null) {
            val raw = runCatching { jsonCodec.encodeToString(activeProfile) }.getOrNull()
            edit.putString(StartupKeys.ACTIVE_WEB_PROFILE_JSON, raw)
        }
        edit.apply()
    }

    suspend fun setWebServerWasRunning(wasRunning: Boolean) {
        startupPrefs.edit().putBoolean(StartupKeys.WEB_SERVER_WAS_RUNNING, wasRunning).apply()
        context.nexoDataStore.edit { it[Keys.WEB_SERVER_WAS_RUNNING] = wasRunning }
    }

    fun readRestartableWebProfileSync(): WebsiteProfile? {
        if (!startupPrefs.getBoolean(StartupKeys.WEB_SERVER_WAS_RUNNING, false)) return null
        val disabled = startupPrefs.getStringSet(StartupKeys.DISABLED_PLUGIN_IDS, emptySet()).orEmpty()
        if ("web_server" in disabled) return null
        val raw = startupPrefs.getString(StartupKeys.ACTIVE_WEB_PROFILE_JSON, null) ?: return null
        return runCatching { jsonCodec.decodeFromString<WebsiteProfile>(raw) }.getOrNull()
    }

    private fun decodeWebsiteProfiles(raw: String): List<WebsiteProfile> {
        if (raw.isBlank()) return emptyList()
        return runCatching { jsonCodec.decodeFromString<List<WebsiteProfile>>(raw) }.getOrDefault(emptyList())
    }

    private fun decodeFeatureFlags(raw: String): Map<String, Boolean> {
        if (raw.isBlank()) return emptyMap()
        return runCatching { jsonCodec.decodeFromString<Map<String, Boolean>>(raw) }.getOrDefault(emptyMap())
    }

    private fun decodeStringList(raw: String): List<String> {
        if (raw.isBlank()) return emptyList()
        return runCatching { jsonCodec.decodeFromString<List<String>>(raw) }.getOrDefault(emptyList())
    }

    private fun decodeShellMacros(raw: String): List<ShellMacro> {
        if (raw.isBlank()) return emptyList()
        return runCatching { jsonCodec.decodeFromString<List<ShellMacro>>(raw) }.getOrDefault(emptyList())
    }

    suspend fun resetFeatureFlagOverrides() {
        context.nexoDataStore.edit { it.remove(Keys.FEATURE_FLAG_OVERRIDES_JSON) }
    }

    suspend fun setDeveloperModeUnlocked(unlocked: Boolean) {
        startupPrefs.edit().putBoolean(StartupKeys.DEVELOPER_MODE_UNLOCKED, unlocked).apply()
        context.nexoDataStore.edit { it[Keys.DEVELOPER_MODE_UNLOCKED] = unlocked }
    }

    suspend fun setHackerAccentVariant(variant: String) {
        startupPrefs.edit().putString(StartupKeys.HACKER_ACCENT_VARIANT, variant).apply()
        context.nexoDataStore.edit { it[Keys.HACKER_ACCENT_VARIANT] = variant }
    }

    suspend fun setHackerCursorEnabled(enabled: Boolean) {
        startupPrefs.edit().putBoolean(StartupKeys.HACKER_CURSOR_ENABLED, enabled).apply()
        context.nexoDataStore.edit { it[Keys.HACKER_CURSOR_ENABLED] = enabled }
    }

    suspend fun saveShellBookmarks(bookmarks: List<String>) {
        val encoded = runCatching { jsonCodec.encodeToString(bookmarks) }.getOrDefault("[]")
        context.nexoDataStore.edit { it[Keys.SHELL_BOOKMARKS_JSON] = encoded }
    }

    suspend fun saveShellHistory(history: List<String>) {
        val encoded = runCatching { jsonCodec.encodeToString(history) }.getOrDefault("[]")
        context.nexoDataStore.edit { it[Keys.SHELL_HISTORY_JSON] = encoded }
    }

    suspend fun saveShellMacros(macros: List<ShellMacro>) {
        val encoded = runCatching { jsonCodec.encodeToString(macros) }.getOrDefault("[]")
        context.nexoDataStore.edit { it[Keys.SHELL_MACROS_JSON] = encoded }
    }

    suspend fun setLastLogcatPackage(packageName: String) {
        context.nexoDataStore.edit { it[Keys.LAST_LOGCAT_PACKAGE] = packageName }
    }

    suspend fun clearAll(preserveVaultAndLock: Boolean = false) {
        context.getSharedPreferences(LOCALE_PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .remove(LOCALE_PREF_KEY)
            .apply()
        val keepAppLock = if (preserveVaultAndLock) {
            startupPrefs.getBoolean(StartupKeys.APP_LOCK_ENABLED, false)
        } else false
        startupPrefs.edit()
            .clear()
            .putBoolean(StartupKeys.CACHE_PRIMED, true)
            .putBoolean(StartupKeys.APP_LOCK_ENABLED, keepAppLock)
            .apply()
        context.nexoDataStore.edit { prefs ->
            val savedVault = prefs[Keys.VAULT_PATHS]
            val savedAppLock = prefs[Keys.APP_LOCK_ENABLED]
            val savedBiometric = prefs[Keys.BIOMETRIC_UNLOCK_ENABLED]
            val savedPin = prefs[Keys.PIN_HASH]
            val savedQ = prefs[Keys.SECURITY_QUESTION]
            val savedA = prefs[Keys.SECURITY_ANSWER_HASH]
            val savedTimeout = prefs[Keys.VAULT_AUTO_LOCK_MINUTES]
            prefs.clear()
            if (preserveVaultAndLock) {
                if (savedVault != null) prefs[Keys.VAULT_PATHS] = savedVault
                if (savedAppLock != null) prefs[Keys.APP_LOCK_ENABLED] = savedAppLock
                if (savedBiometric != null) prefs[Keys.BIOMETRIC_UNLOCK_ENABLED] = savedBiometric
                if (savedPin != null) prefs[Keys.PIN_HASH] = savedPin
                if (savedQ != null) prefs[Keys.SECURITY_QUESTION] = savedQ
                if (savedA != null) prefs[Keys.SECURITY_ANSWER_HASH] = savedA
                if (savedTimeout != null) prefs[Keys.VAULT_AUTO_LOCK_MINUTES] = savedTimeout
            }
        }
    }

    companion object {
        const val LOCALE_PREFS_NAME = "nexo_locale_sync"
        const val LOCALE_PREF_KEY = "language_tag"
        const val STARTUP_PREFS_NAME = "nexo_startup_sync"
        private val jsonCodec = Json { ignoreUnknownKeys = true }
    }
}
