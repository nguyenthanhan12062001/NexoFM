package com.nexo.filemanager.app.coordinators

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import com.nexo.filemanager.app.MainUiEvent
import com.nexo.filemanager.app.NexoMainViewModel
import com.nexo.filemanager.app.dev.DeveloperConsoleCoordinator
import com.nexo.filemanager.app.prefs.NexoAppPreferences
import com.nexo.filemanager.core.format.FileClassifier
import com.nexo.filemanager.core.model.FileEntry
import com.nexo.filemanager.designsystem.R as DesignR
import com.nexo.filemanager.feature.browse.BrowseListState
import com.nexo.filemanager.fileaccess.ArchiveManager
import com.nexo.filemanager.index.CacheEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.io.File
import java.io.FileOutputStream

internal class IncomingIntentCoordinator(
    private val context: Context,
    private val archiveManager: ArchiveManager,
    private val cacheEngine: CacheEngine,
    private val appPrefs: StateFlow<NexoAppPreferences>,
    private val isPrefsReady: StateFlow<Boolean>,
    private val isAppLocked: StateFlow<Boolean>,
    private val browseListRaw: StateFlow<BrowseListState>,
    private val events: MutableSharedFlow<MainUiEvent>,
    private val scope: CoroutineScope,
    private val onLoadDirectory: (String, Boolean) -> Unit,
    private val onBrowseArchiveContents: (FileEntry) -> Unit,
    private val onOpenEntry: (FileEntry) -> Unit,
    private val str: (Int, Array<out Any>) -> String,
) {
    @Volatile
    private var pendingIncomingIntent: Intent? = null

    fun handleIncomingIntent(intent: Intent?) {
        if (intent == null) return
        if (!isPrefsReady.value || isAppLocked.value) {
            if (isActionableIncomingIntent(intent)) {
                pendingIncomingIntent = Intent(intent)
            }
            return
        }
        dispatchIncomingIntent(intent)
    }

    fun flushPendingIncomingIntent() {
        val pending = pendingIncomingIntent ?: return
        pendingIncomingIntent = null
        dispatchIncomingIntent(pending)
    }

    private fun isActionableIncomingIntent(intent: Intent): Boolean {
        if (intent.action == DeveloperConsoleCoordinator.ACTION_OPEN_TERMINAL ||
            intent.getBooleanExtra(DeveloperConsoleCoordinator.EXTRA_OPEN_TERMINAL, false)
        ) {
            return true
        }
        if (!intent.getStringExtra(NexoMainViewModel.EXTRA_OPEN_FOLDER_PATH).isNullOrBlank()) return true
        return when (intent.action) {
            Intent.ACTION_VIEW -> intent.data != null
            Intent.ACTION_SEND, Intent.ACTION_SEND_MULTIPLE -> true
            else -> false
        }
    }

    private fun dispatchIncomingIntent(intent: Intent) {
        if (intent.action == DeveloperConsoleCoordinator.ACTION_OPEN_TERMINAL ||
            intent.getBooleanExtra(DeveloperConsoleCoordinator.EXTRA_OPEN_TERMINAL, false)
        ) {
            if (appPrefs.value.developerModeUnlocked) {
                events.tryEmit(MainUiEvent.NavigateToDeveloperConsole)
            }
            return
        }
        val folderExtra = intent.getStringExtra(NexoMainViewModel.EXTRA_OPEN_FOLDER_PATH)
        if (!folderExtra.isNullOrBlank()) {
            onLoadDirectory(folderExtra, true)
            events.tryEmit(MainUiEvent.NavigateToBrowse)
            return
        }

        when (intent.action) {
            Intent.ACTION_VIEW -> {
                val uri = intent.data ?: return
                scope.launch(Dispatchers.IO) {
                    val file = materializeUri(uri) ?: return@launch
                    val ext = FileClassifier.extractExtension(file.name, false)
                    val (cat, mime) = FileClassifier.classifyAndMimeNormalized(ext, false)
                    val entry = FileEntry(
                        volumeId = "intent",
                        parentPath = file.parent ?: "/storage/emulated/0/Download",
                        name = file.name,
                        path = file.absolutePath,
                        extension = ext,
                        sizeBytes = file.length(),
                        modifiedAtMillis = file.lastModified(),
                        isDirectory = false,
                        isHidden = false,
                        category = cat,
                        mimeType = mime,
                    )
                    if (archiveManager.isArchive(file.absolutePath)) {
                        onBrowseArchiveContents(entry)
                    } else {
                        onOpenEntry(entry)
                    }
                    events.tryEmit(MainUiEvent.NavigateToBrowse)
                }
            }
            Intent.ACTION_SEND -> {
                val uri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(Intent.EXTRA_STREAM)
                } ?: return
                importSharedUrisToCurrentFolder(listOf(uri))
            }
            Intent.ACTION_SEND_MULTIPLE -> {
                val uris = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM)
                } ?: return
                importSharedUrisToCurrentFolder(uris)
            }
        }
    }

    private fun importSharedUrisToCurrentFolder(uris: List<Uri>) {
        if (uris.isEmpty()) return
        val destDirPath = browseListRaw.value.currentPath.ifBlank { "/storage/emulated/0/Download" }
        scope.launch(Dispatchers.IO) {
            val destDir = File(destDirPath).apply { mkdirs() }
            val destCanon = runCatching { destDir.canonicalFile }.getOrDefault(destDir.absoluteFile)
            val destPrefix = if (destCanon.path == "/") "/" else "${destCanon.path}/"
            var count = 0
            for (uri in uris) {
                val safeName = sanitizeIncomingFileName(
                    rawName = queryUriDisplayName(uri),
                    fallbackPrefix = "shared",
                )
                var target = File(destCanon, safeName)
                var suffix = 1
                while (target.exists()) {
                    val base = safeName.substringBeforeLast('.')
                    val ext = if ('.' in safeName) ".${safeName.substringAfterLast('.')}" else ""
                    target = File(destCanon, "${base}_$suffix$ext")
                    suffix++
                }
                val targetCanon = runCatching { target.canonicalFile }.getOrNull() ?: continue
                if (!targetCanon.path.startsWith(destPrefix)) continue
                val ok = runCatching {
                    context.contentResolver.openInputStream(uri)?.use { input ->
                        FileOutputStream(target).use { out -> input.copyTo(out) }
                    }
                    target.exists()
                }.getOrDefault(false)
                if (ok) count++
            }
            if (count > 0) {
                cacheEngine.invalidateDirectory(destDirPath)
                onLoadDirectory(destDirPath, true)
                events.tryEmit(MainUiEvent.Snackbar(str(DesignR.string.msg_copied_items, arrayOf(count))))
                events.tryEmit(MainUiEvent.NavigateToBrowse)
            }
        }
    }

    fun materializeUri(uri: Uri): File? {
        if (uri.scheme == "file") {
            val f = File(uri.path ?: return null)
            val canon = runCatching { f.canonicalFile }.getOrNull() ?: return null
            val appDataDir = runCatching { context.filesDir.parentFile?.canonicalPath }.getOrNull()
            if (!appDataDir.isNullOrBlank()) {
                val blockedPrefix = if (appDataDir == "/") "/" else "$appDataDir/"
                if (canon.path == appDataDir || canon.path.startsWith(blockedPrefix)) {
                    return null
                }
            }
            if (canon.exists() && canon.canRead()) return canon
            return null
        }
        val safeName = sanitizeIncomingFileName(
            rawName = queryUriDisplayName(uri),
            fallbackPrefix = "opened",
        )
        val cacheDir = File(context.cacheDir, "nexo_intent_files").apply { mkdirs() }
        val cacheCanon = runCatching { cacheDir.canonicalFile }.getOrDefault(cacheDir.absoluteFile)
        val cachePrefix = if (cacheCanon.path == "/") "/" else "${cacheCanon.path}/"
        val target = File(cacheCanon, safeName)
        val targetCanon = runCatching { target.canonicalFile }.getOrNull() ?: return null
        if (!targetCanon.path.startsWith(cachePrefix)) return null
        return runCatching {
            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(target).use { out -> input.copyTo(out) }
            }
            if (target.exists()) target else null
        }.getOrNull()
    }

    fun queryUriDisplayName(uri: Uri): String? {
        runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) return c.getString(idx)
                }
            }
        }
        return uri.lastPathSegment?.substringAfterLast('/')
    }

    fun sanitizeIncomingFileName(
        rawName: String?,
        fallbackPrefix: String = "file",
    ): String {
        val candidate = rawName
            .orEmpty()
            .replace('\\', '/')
            .substringAfterLast('/')
            .replace("\u0000", "")
            .trim()
            .filterNot { it.isISOControl() }
            .take(240)
            .trim()
        if (candidate.isEmpty() || candidate == "." || candidate == "..") {
            return "${fallbackPrefix}_${System.currentTimeMillis()}"
        }
        return candidate
    }
}
