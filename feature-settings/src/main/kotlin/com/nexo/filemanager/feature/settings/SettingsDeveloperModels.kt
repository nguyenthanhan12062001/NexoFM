package com.nexo.filemanager.feature.settings

import androidx.compose.runtime.Immutable
import com.nexo.filemanager.core.model.AppLogTarget
import com.nexo.filemanager.core.model.AppLogcatCaptureMode
import com.nexo.filemanager.core.model.AppLogcatOutputMode
import com.nexo.filemanager.core.model.DeveloperInspectorSnapshot
import com.nexo.filemanager.core.model.ShellExecutionMode
import com.nexo.filemanager.core.model.ShellLogcatLevel
import com.nexo.filemanager.core.model.ShellMacro

/**
 * UI state for the hidden Developer Console (Terminal, Logcat, Inspector & Fonts/Theme).
 */
@Immutable
data class DeveloperConsoleUiState(
    val inputCommand: String = "",
    val outputLines: List<String> = emptyList(),
    val isCommandRunning: Boolean = false,
    val lastExitCode: Int? = null,
    val executionMode: ShellExecutionMode = ShellExecutionMode.APP_SANDBOX,
    val preferShizuku: Boolean = true,
    val searchQuery: String = "",
    val workingDir: String = "/storage/emulated/0",
    val bookmarks: List<String> = emptyList(),
    val history: List<String> = emptyList(),
    val macros: List<ShellMacro> = emptyList(),
    val logcatLines: List<String> = emptyList(),
    val isLogcatRunning: Boolean = false,
    val logcatLevel: ShellLogcatLevel = ShellLogcatLevel.INFO,
    val logcatTag: String = "",
    val logcatPidOnly: Boolean = false,
    val installedApps: List<AppLogTarget> = emptyList(),
    val isLoadingInstalledApps: Boolean = false,
    val lastAppLogcatPackage: String = "",
    val appLogcatRecordingFile: String? = null,
    val appLogcatLinesWritten: Long = 0L,
    val appLogcatBytesWritten: Long = 0L,
    val lastAppLogcatSavedPath: String? = null,
    val inspector: DeveloperInspectorSnapshot = DeveloperInspectorSnapshot(),
)

/**
 * Callbacks grouped into a single immutable holder so `SettingsScreen` stays clean
 * and existing Robolectric tests calling `SettingsScreen(...)` keep compiling unchanged.
 */
@Immutable
data class DeveloperConsoleCallbacks(
    val onRunCommand: (String) -> Unit = {},
    val onStopCommand: () -> Unit = {},
    val onClearOutput: () -> Unit = {},
    val onSetPreferShizuku: (Boolean) -> Unit = {},
    val onToggleBookmark: (String) -> Unit = {},
    val onClearHistory: () -> Unit = {},
    val onSaveMacro: (ShellMacro) -> Unit = {},
    val onDeleteMacro: (String) -> Unit = {},
    val onRunMacro: (ShellMacro) -> Unit = {},
    val onExportOutput: (prefix: String, content: String) -> Unit = { _, _ -> },
    val onStartLogcat: (ShellLogcatLevel, String, Boolean) -> Unit = { _, _, _ -> },
    val onStopLogcat: () -> Unit = {},
    val onClearLogcat: () -> Unit = {},
    val onLoadInstalledApps: () -> Unit = {},
    val onStartAppLogcat: (
        target: AppLogTarget,
        level: ShellLogcatLevel,
        captureMode: AppLogcatCaptureMode,
        outputMode: AppLogcatOutputMode,
        clearBufferFirst: Boolean,
    ) -> Unit = { _, _, _, _, _ -> },
    val onOpenFile: (String) -> Unit = {},
    val onShareFile: (String) -> Unit = {},
    val onDismissSavedAppLogcatBanner: () -> Unit = {},
    val onRefreshInspector: () -> Unit = {},
    val onVacuumRebuildFts: () -> Unit = {},
    val onCopyDeviceInfo: () -> Unit = {},
    val onResetFeatureFlags: () -> Unit = {},
    val onHideDeveloperMode: () -> Unit = {},
    val onSetHackerAccentVariant: (String) -> Unit = {},
    val onSetHackerCursorEnabled: (Boolean) -> Unit = {},
    val onUnlockDeveloperMode: () -> Unit = {},
)
