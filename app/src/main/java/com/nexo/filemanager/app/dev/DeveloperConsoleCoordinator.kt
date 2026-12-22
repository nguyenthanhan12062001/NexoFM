package com.nexo.filemanager.app.dev

import android.app.ActivityManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.os.Build
import android.os.Environment
import android.os.Process
import androidx.core.content.FileProvider
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import com.nexo.filemanager.app.BuildConfig
import com.nexo.filemanager.app.MainActivity
import com.nexo.filemanager.app.R
import com.nexo.filemanager.app.prefs.NexoAppPreferences
import com.nexo.filemanager.app.prefs.NexoPreferencesRepository
import com.nexo.filemanager.core.format.ByteSizeFormatter
import com.nexo.filemanager.core.model.AppLogTarget
import com.nexo.filemanager.core.model.AppLogcatCaptureMode
import com.nexo.filemanager.core.model.AppLogcatOutputMode
import com.nexo.filemanager.core.model.DeveloperInspectorSnapshot
import com.nexo.filemanager.core.model.DeveloperShellCatalog
import com.nexo.filemanager.core.model.ShellExecutionMode
import com.nexo.filemanager.core.model.ShellLogcatLevel
import com.nexo.filemanager.core.model.ShellMacro
import com.nexo.filemanager.designsystem.R as DesignR
import com.nexo.filemanager.feature.settings.DeveloperConsoleCallbacks
import com.nexo.filemanager.feature.settings.DeveloperConsoleUiState
import com.nexo.filemanager.fileaccess.LocalShellExecutor
import com.nexo.filemanager.fileaccess.ShizukuManager
import com.nexo.filemanager.index.NexoIndexDatabase
import com.nexo.filemanager.nativecore.NativeCore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

/**
 * Coordinates the hidden Developer Console: streaming terminal execution (Shizuku pipe
 * with app-sandbox fallback), Logcat viewer, Native/SQLite inspector, Macros/Bookmarks/History,
 * output export, and the dynamic Terminal launcher shortcut.
 */
class DeveloperConsoleCoordinator(
    private val context: Context,
    private val scope: CoroutineScope,
    private val prefsRepo: NexoPreferencesRepository,
    private val shizukuManager: ShizukuManager,
    private val database: NexoIndexDatabase,
    private val currentBrowsePath: () -> String,
    private val localizedString: (Int, Array<out Any>) -> String,
    private val onSnackbar: (String) -> Unit,
    private val onOpenConsoleEvent: () -> Unit,
    private val onFileSavedSnackbar: (message: String, filePath: String) -> Unit = { msg, _ -> onSnackbar(msg) },
) {
    private val shellExecutor = LocalShellExecutor(shizukuManager)
    private val _state = MutableStateFlow(DeveloperConsoleUiState())
    val state: StateFlow<DeveloperConsoleUiState> = _state.asStateFlow()

    @Volatile
    private var commandJob: Job? = null
    @Volatile
    private var activeCommandSessionId: String? = null
    @Volatile
    private var logcatJob: Job? = null
    @Volatile
    private var activeLogcatSessionId: String? = null

    fun syncPreferences(prefs: NexoAppPreferences) {
        _state.update {
            it.copy(
                bookmarks = prefs.shellBookmarks,
                history = prefs.shellHistory,
                macros = prefs.shellMacros,
                lastAppLogcatPackage = prefs.lastLogcatPackage,
            )
        }
        syncDynamicTerminalShortcut(prefs.developerModeUnlocked)
    }

    fun buildCallbacks(): DeveloperConsoleCallbacks = DeveloperConsoleCallbacks(
        onRunCommand = ::runCommand,
        onStopCommand = ::stopCommand,
        onClearOutput = ::clearOutput,
        onSetPreferShizuku = ::setPreferShizuku,
        onToggleBookmark = ::toggleBookmark,
        onClearHistory = ::clearHistory,
        onSaveMacro = ::saveMacro,
        onDeleteMacro = ::deleteMacro,
        onRunMacro = ::runMacro,
        onExportOutput = ::exportOutput,
        onStartLogcat = ::startLogcat,
        onStopLogcat = ::stopLogcat,
        onClearLogcat = ::clearLogcat,
        onLoadInstalledApps = ::loadInstalledApps,
        onStartAppLogcat = ::startAppLogcat,
        onOpenFile = ::openExportedFile,
        onShareFile = ::shareExportedFile,
        onDismissSavedAppLogcatBanner = ::dismissSavedAppLogcatBanner,
        onRefreshInspector = ::refreshInspector,
        onVacuumRebuildFts = ::vacuumAndRebuildFts,
        onCopyDeviceInfo = ::copyDeviceInfo,
        onResetFeatureFlags = ::resetFeatureFlags,
        onHideDeveloperMode = ::hideDeveloperMode,
        onSetHackerAccentVariant = { variant -> scope.launch { prefsRepo.setHackerAccentVariant(variant) } },
        onSetHackerCursorEnabled = { enabled -> scope.launch { prefsRepo.setHackerCursorEnabled(enabled) } },
        onUnlockDeveloperMode = ::unlockDeveloperMode,
    )

    fun runCommand(rawCommand: String) {
        val clean = rawCommand.trim()
        if (clean.isEmpty()) return
        stopCommand()
        recordHistory(clean)
        val sessionId = UUID.randomUUID().toString()
        activeCommandSessionId = sessionId
        val workDir = currentBrowsePath().takeIf { it.startsWith("/") && File(it).isDirectory }
            ?: Environment.getExternalStorageDirectory().absolutePath

        appendTerminalLine("$ $clean")
        _state.update { it.copy(isCommandRunning = true, lastExitCode = null, workingDir = workDir) }

        commandJob = scope.launch(Dispatchers.IO) {
            try {
                val result = shellExecutor.executeStreaming(
                    command = clean,
                    workingDir = workDir,
                    preferShizuku = _state.value.preferShizuku,
                    maxLines = DeveloperShellCatalog.MAX_TERMINAL_LINES,
                    sessionId = sessionId,
                    onModeResolved = { mode ->
                        _state.update { it.copy(executionMode = mode) }
                    },
                    onLine = { line ->
                        appendTerminalLine(line)
                    },
                )
                if (!result.errorMessage.isNullOrBlank()) {
                    appendTerminalLine("[error: ${result.errorMessage}]")
                }
                appendTerminalLine("[exit ${result.exitCode}]")
                _state.update { it.copy(isCommandRunning = false, lastExitCode = result.exitCode) }
            } catch (_: CancellationException) {
                appendTerminalLine("[stopped]")
                _state.update { it.copy(isCommandRunning = false) }
            } finally {
                if (activeCommandSessionId == sessionId) {
                    activeCommandSessionId = null
                }
            }
        }
    }

    fun runMacro(macro: ShellMacro) {
        if (macro.commands.isEmpty()) return
        stopCommand()
        val sessionId = UUID.randomUUID().toString()
        activeCommandSessionId = sessionId
        val workDir = currentBrowsePath().takeIf { it.startsWith("/") && File(it).isDirectory }
            ?: Environment.getExternalStorageDirectory().absolutePath
        appendTerminalLine("$ # macro: ${macro.name}")
        _state.update { it.copy(isCommandRunning = true, lastExitCode = null, workingDir = workDir) }

        commandJob = scope.launch(Dispatchers.IO) {
            var lastExit = 0
            try {
                for (cmd in macro.commands) {
                    val clean = cmd.trim()
                    if (clean.isEmpty()) continue
                    appendTerminalLine("$ $clean")
                    val result = shellExecutor.executeStreaming(
                        command = clean,
                        workingDir = workDir,
                        preferShizuku = _state.value.preferShizuku,
                        maxLines = DeveloperShellCatalog.MAX_TERMINAL_LINES,
                        sessionId = sessionId,
                        onModeResolved = { mode -> _state.update { it.copy(executionMode = mode) } },
                        onLine = { line -> appendTerminalLine(line) },
                    )
                    lastExit = result.exitCode
                    if (result.exitCode != 0) break
                }
                appendTerminalLine("[exit $lastExit]")
                _state.update { it.copy(isCommandRunning = false, lastExitCode = lastExit) }
            } catch (_: CancellationException) {
                appendTerminalLine("[stopped]")
                _state.update { it.copy(isCommandRunning = false) }
            } finally {
                if (activeCommandSessionId == sessionId) {
                    activeCommandSessionId = null
                }
            }
        }
    }

    fun stopCommand() {
        val sid = activeCommandSessionId
        activeCommandSessionId = null
        if (sid != null) shellExecutor.stopSession(sid)
        commandJob?.cancel()
        commandJob = null
        _state.update { it.copy(isCommandRunning = false) }
    }

    fun clearOutput() {
        _state.update { it.copy(outputLines = emptyList(), lastExitCode = null) }
    }

    fun setPreferShizuku(prefer: Boolean) {
        _state.update { it.copy(preferShizuku = prefer) }
    }

    fun toggleBookmark(command: String) {
        val clean = command.trim()
        if (clean.isEmpty()) return
        val current = _state.value.bookmarks
        val updated = if (current.contains(clean)) {
            current.filterNot { it == clean }
        } else {
            listOf(clean) + current
        }
        _state.update { it.copy(bookmarks = updated) }
        scope.launch { prefsRepo.saveShellBookmarks(updated) }
    }

    private fun recordHistory(command: String) {
        val updated = (listOf(command) + _state.value.history.filterNot { it == command })
            .take(DeveloperShellCatalog.MAX_HISTORY_ITEMS)
        _state.update { it.copy(history = updated) }
        scope.launch { prefsRepo.saveShellHistory(updated) }
    }

    fun clearHistory() {
        _state.update { it.copy(history = emptyList()) }
        scope.launch { prefsRepo.saveShellHistory(emptyList()) }
    }

    fun saveMacro(macro: ShellMacro) {
        val updated = listOf(macro) + _state.value.macros.filterNot { it.id == macro.id }
        _state.update { it.copy(macros = updated) }
        scope.launch { prefsRepo.saveShellMacros(updated) }
    }

    fun deleteMacro(id: String) {
        val updated = _state.value.macros.filterNot { it.id == id }
        _state.update { it.copy(macros = updated) }
        scope.launch { prefsRepo.saveShellMacros(updated) }
    }

    fun startLogcat(level: ShellLogcatLevel, tag: String, pidOnly: Boolean) {
        stopLogcat()
        val pid = if (pidOnly) Process.myPid() else null
        val cmd = DeveloperShellCatalog.buildLogcatCommand(level, tag, pid)
        val sessionId = UUID.randomUUID().toString()
        activeLogcatSessionId = sessionId
        _state.update {
            it.copy(
                isLogcatRunning = true,
                logcatLevel = level,
                logcatTag = tag,
                logcatPidOnly = pidOnly,
            )
        }
        logcatJob = scope.launch(Dispatchers.IO) {
            try {
                shellExecutor.executeStreaming(
                    command = cmd,
                    workingDir = context.filesDir.absolutePath,
                    preferShizuku = _state.value.preferShizuku,
                    maxLines = DeveloperShellCatalog.MAX_LOGCAT_LINES,
                    sessionId = sessionId,
                    onLine = { line ->
                        _state.update { curr ->
                            val next = if (curr.logcatLines.size >= DeveloperShellCatalog.MAX_LOGCAT_LINES) {
                                curr.logcatLines.drop(1) + line
                            } else {
                                curr.logcatLines + line
                            }
                            curr.copy(logcatLines = next)
                        }
                    },
                )
            } catch (_: CancellationException) {
                // Expected on Stop
            } finally {
                if (activeLogcatSessionId == sessionId) {
                    activeLogcatSessionId = null
                }
                _state.update { it.copy(isLogcatRunning = false) }
            }
        }
    }

    fun stopLogcat() {
        val sid = activeLogcatSessionId
        activeLogcatSessionId = null
        if (sid != null) shellExecutor.stopSession(sid)
        logcatJob?.cancel()
        logcatJob = null
        _state.update { it.copy(isLogcatRunning = false) }
    }

    fun clearLogcat() {
        _state.update { it.copy(logcatLines = emptyList()) }
    }

    fun loadInstalledApps() {
        _state.update { it.copy(isLoadingInstalledApps = true) }
        scope.launch(Dispatchers.IO) {
            val pm = context.packageManager
            val myPkg = context.packageName
            val lastPkg = _state.value.lastAppLogcatPackage
            val apps = runCatching {
                pm.getInstalledApplications(0).map { info ->
                    val label = runCatching { pm.getApplicationLabel(info).toString() }
                        .getOrNull()
                        ?.takeIf { it.isNotBlank() }
                        ?: info.packageName
                    val isSys = (info.flags and ApplicationInfo.FLAG_SYSTEM) != 0 &&
                        (info.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) == 0
                    AppLogTarget(
                        packageName = info.packageName,
                        label = label,
                        uid = info.uid,
                        isSystem = isSys,
                    )
                }
            }.getOrDefault(emptyList())
                .distinctBy { it.packageName }
                .sortedWith(
                    compareByDescending<AppLogTarget> { it.packageName == lastPkg }
                        .thenByDescending { it.packageName == myPkg }
                        .thenBy { it.isSystem }
                        .thenBy { it.label.lowercase() },
                )
            _state.update {
                it.copy(
                    installedApps = apps,
                    isLoadingInstalledApps = false,
                )
            }
        }
    }

    fun startAppLogcat(
        target: AppLogTarget,
        level: ShellLogcatLevel,
        captureMode: AppLogcatCaptureMode,
        outputMode: AppLogcatOutputMode,
        clearBufferFirst: Boolean,
    ) {
        stopCommand()
        _state.update {
            it.copy(
                lastAppLogcatPackage = target.packageName,
                lastAppLogcatSavedPath = null,
            )
        }
        scope.launch { prefsRepo.setLastLogcatPackage(target.packageName) }

        val cmd = DeveloperShellCatalog.buildAppLogcatCommand(
            packageName = target.packageName,
            uid = target.uid,
            sdkInt = Build.VERSION.SDK_INT,
            level = level,
            captureMode = captureMode,
            clearBufferFirst = clearBufferFirst,
        )
        val sessionId = UUID.randomUUID().toString()
        activeCommandSessionId = sessionId
        val workDir = context.filesDir.absolutePath
        appendTerminalLine("$ $cmd")

        if (outputMode == AppLogcatOutputMode.TERMINAL) {
            _state.update { it.copy(isCommandRunning = true, lastExitCode = null) }
            commandJob = scope.launch(Dispatchers.IO) {
                try {
                    val result = shellExecutor.executeStreaming(
                        command = cmd,
                        workingDir = workDir,
                        preferShizuku = _state.value.preferShizuku,
                        maxLines = DeveloperShellCatalog.MAX_TERMINAL_LINES,
                        sessionId = sessionId,
                        onModeResolved = { mode -> _state.update { it.copy(executionMode = mode) } },
                        onLine = { line -> appendTerminalLine(line) },
                    )
                    if (!result.errorMessage.isNullOrBlank()) {
                        appendTerminalLine("[error: ${result.errorMessage}]")
                    }
                    appendTerminalLine("[exit ${result.exitCode}]")
                    _state.update { it.copy(isCommandRunning = false, lastExitCode = result.exitCode) }
                } catch (_: CancellationException) {
                    appendTerminalLine("[stopped]")
                    _state.update { it.copy(isCommandRunning = false) }
                } finally {
                    if (activeCommandSessionId == sessionId) {
                        activeCommandSessionId = null
                    }
                }
            }
        } else {
            val exportDir = resolveExportDir()
            val safePkg = target.packageName.replace(Regex("""[^A-Za-z0-9._-]"""), "_").take(40).ifBlank { "app" }
            val outFile = File(exportDir, "logcat_${safePkg}_${System.currentTimeMillis()}.txt")
            appendTerminalLine("[recording ${target.packageName} -> ${outFile.absolutePath}]")
            _state.update {
                it.copy(
                    isCommandRunning = true,
                    lastExitCode = null,
                    appLogcatRecordingFile = outFile.name,
                    appLogcatLinesWritten = 0L,
                    appLogcatBytesWritten = 0L,
                )
            }
            commandJob = scope.launch(Dispatchers.IO) {
                var writtenLines = 0L
                var exitCode = 0
                try {
                    val result = shellExecutor.executeStreamingToFile(
                        command = cmd,
                        workingDir = workDir,
                        preferShizuku = _state.value.preferShizuku,
                        outputFile = outFile,
                        sessionId = sessionId,
                        onModeResolved = { mode -> _state.update { it.copy(executionMode = mode) } },
                        onProgress = { lines, bytes ->
                            writtenLines = lines
                            _state.update {
                                it.copy(
                                    appLogcatLinesWritten = lines,
                                    appLogcatBytesWritten = bytes,
                                )
                            }
                        },
                    )
                    exitCode = result.exitCode
                    if (!result.errorMessage.isNullOrBlank()) {
                        appendTerminalLine("[error: ${result.errorMessage}]")
                    }
                    appendTerminalLine("[saved ${outFile.name} ($writtenLines lines), exit $exitCode]")
                } catch (_: CancellationException) {
                    writtenLines = _state.value.appLogcatLinesWritten
                    appendTerminalLine("[stopped; saved ${outFile.name} ($writtenLines lines)]")
                } finally {
                    if (activeCommandSessionId == sessionId) {
                        activeCommandSessionId = null
                    }
                    val savedPath = outFile.takeIf { it.exists() }?.absolutePath
                    _state.update {
                        it.copy(
                            isCommandRunning = false,
                            lastExitCode = exitCode,
                            appLogcatRecordingFile = null,
                            lastAppLogcatSavedPath = savedPath ?: it.lastAppLogcatSavedPath,
                        )
                    }
                    if (savedPath != null) {
                        val msg = localizedString(
                            DesignR.string.dev_app_logcat_saved,
                            arrayOf<Any>(outFile.name, writtenLines),
                        )
                        onFileSavedSnackbar(msg, savedPath)
                    }
                }
            }
        }
    }

    fun dismissSavedAppLogcatBanner() {
        _state.update { it.copy(lastAppLogcatSavedPath = null) }
    }

    fun openExportedFile(filePath: String) {
        val file = File(filePath)
        if (!file.exists()) {
            onSnackbar(localizedString(DesignR.string.msg_access_error, emptyArray()))
            return
        }
        runCatching {
            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                file,
            )
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "text/plain")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        }.onFailure {
            onSnackbar(localizedString(DesignR.string.msg_no_app_to_open, arrayOf(file.name)))
        }
    }

    fun shareExportedFile(filePath: String) {
        val file = File(filePath)
        if (!file.exists()) {
            onSnackbar(localizedString(DesignR.string.msg_access_error, emptyArray()))
            return
        }
        runCatching {
            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                file,
            )
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(
                Intent.createChooser(intent, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }.onFailure { err ->
            onSnackbar(err.message ?: localizedString(DesignR.string.msg_access_error, emptyArray()))
        }
    }

    private fun resolveExportDir(): File {
        val downloadsDir = runCatching {
            File(
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                "NexoFM/Terminal",
            )
        }.getOrNull()
        val dir = if (downloadsDir != null && (downloadsDir.exists() || downloadsDir.mkdirs())) {
            downloadsDir
        } else {
            File(context.getExternalFilesDir(Environment.DIRECTORY_DOCUMENTS) ?: context.filesDir, "terminal_exports")
        }
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    fun exportOutput(prefix: String, content: String) {
        scope.launch(Dispatchers.IO) {
            val targetDir = resolveExportDir()
            val result = LocalShellExecutor.saveOutputToTxt(targetDir, prefix, content)
            result.onSuccess { file ->
                _state.update { it.copy(lastAppLogcatSavedPath = file.absolutePath) }
                onFileSavedSnackbar(
                    localizedString(DesignR.string.dev_term_exported, arrayOf(file.absolutePath)),
                    file.absolutePath,
                )
            }.onFailure { err ->
                onSnackbar(err.message ?: "Export failed")
            }
        }
    }

    fun refreshInspector() {
        _state.update { it.copy(inspector = it.inspector.copy(isLoading = true)) }
        scope.launch(Dispatchers.IO) {
            val dbFile = File(context.filesDir, "nexo_index.db")
            val walFile = File("${dbFile.absolutePath}-wal")
            val totalDbBytes = runCatching {
                (if (dbFile.exists()) dbFile.length() else 0L) +
                    (if (walFile.exists()) walFile.length() else 0L)
            }.getOrDefault(0L)
            val entriesCount = runCatching { database.countTotalIndexedEntries() }.getOrDefault(0L)
            val ftsCount = runCatching { database.queryFtsEntryCount() }.getOrDefault(0L)
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
            val memInfo = ActivityManager.MemoryInfo()
            val ramSummary = if (am != null) {
                am.getMemoryInfo(memInfo)
                "${ByteSizeFormatter.format(memInfo.availMem)} free / ${ByteSizeFormatter.format(memInfo.totalMem)}"
            } else {
                ""
            }
            val shizuku = shizukuManager.state.value
            val snap = DeveloperInspectorSnapshot(
                nativeLoaded = NativeCore.isNativeLoaded,
                abi = Build.SUPPORTED_ABIS.firstOrNull().orEmpty(),
                appVersion = "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
                androidSdk = Build.VERSION.SDK_INT,
                deviceModel = "${Build.MANUFACTURER} ${Build.MODEL}".trim(),
                ramSummary = ramSummary,
                shizukuUid = shizuku.privilegeUid,
                shizukuActive = shizuku.isActive,
                dbPath = dbFile.absolutePath,
                dbSizeBytes = totalDbBytes,
                indexedEntriesCount = entriesCount,
                ftsEntriesCount = ftsCount,
                filesDir = context.filesDir.absolutePath,
                cacheDir = context.cacheDir.absolutePath,
                isLoading = false,
            )
            _state.update { it.copy(inspector = snap) }
        }
    }

    fun vacuumAndRebuildFts() {
        scope.launch(Dispatchers.IO) {
            val reclaimed = runCatching { database.rebuildFtsAndVacuum() }.getOrDefault(0L)
            onSnackbar(localizedString(DesignR.string.dev_inspector_vacuum_done, arrayOf(ByteSizeFormatter.format(reclaimed))))
            refreshInspector()
        }
    }

    fun copyDeviceInfo() {
        scope.launch {
            val summary = DeveloperShellCatalog.formatDeviceInfoSummary(_state.value.inspector)
            withContext(Dispatchers.Main) {
                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                cm?.setPrimaryClip(ClipData.newPlainText("NexoFM Diagnostics", summary))
            }
            onSnackbar(localizedString(DesignR.string.dev_term_copied, emptyArray()))
        }
    }

    fun resetFeatureFlags() {
        scope.launch {
            prefsRepo.resetFeatureFlagOverrides()
            onSnackbar(localizedString(DesignR.string.dev_flags_reset_done, emptyArray()))
        }
    }

    fun unlockDeveloperMode() {
        scope.launch {
            prefsRepo.setDeveloperModeUnlocked(true)
            syncDynamicTerminalShortcut(true)
            onSnackbar(localizedString(DesignR.string.dev_access_granted, emptyArray()))
            onOpenConsoleEvent()
        }
    }

    fun hideDeveloperMode() {
        stopCommand()
        stopLogcat()
        scope.launch {
            prefsRepo.setDeveloperModeUnlocked(false)
            syncDynamicTerminalShortcut(false)
        }
    }

    fun syncDynamicTerminalShortcut(unlocked: Boolean) {
        runCatching {
            if (!unlocked) {
                ShortcutManagerCompat.removeDynamicShortcuts(context, listOf(SHORTCUT_ID_TERMINAL))
                return
            }
            val intent = Intent(context, MainActivity::class.java).apply {
                action = ACTION_OPEN_TERMINAL
                putExtra(EXTRA_OPEN_TERMINAL, true)
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val shortcut = ShortcutInfoCompat.Builder(context, SHORTCUT_ID_TERMINAL)
                .setShortLabel(localizedString(DesignR.string.shortcut_terminal_short, emptyArray()))
                .setLongLabel(localizedString(DesignR.string.shortcut_terminal_long, emptyArray()))
                .setIcon(IconCompat.createWithResource(context, R.mipmap.ic_launcher))
                .setIntent(intent)
                .build()
            ShortcutManagerCompat.pushDynamicShortcut(context, shortcut)
        }
    }

    private fun appendTerminalLine(line: String) {
        _state.update { curr ->
            val next = if (curr.outputLines.size >= DeveloperShellCatalog.MAX_TERMINAL_LINES) {
                curr.outputLines.drop(1) + line
            } else {
                curr.outputLines + line
            }
            curr.copy(outputLines = next)
        }
    }

    fun release() {
        stopCommand()
        stopLogcat()
        shellExecutor.stopAll()
    }

    companion object {
        const val SHORTCUT_ID_TERMINAL = "nexo_dev_terminal"
        const val ACTION_OPEN_TERMINAL = "com.nexo.filemanager.action.OPEN_TERMINAL"
        const val EXTRA_OPEN_TERMINAL = "extra_open_terminal"
    }
}
