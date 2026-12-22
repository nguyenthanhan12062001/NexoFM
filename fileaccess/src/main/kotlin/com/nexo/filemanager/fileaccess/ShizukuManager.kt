package com.nexo.filemanager.fileaccess

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.net.Uri
import android.os.IBinder
import android.os.ParcelFileDescriptor
import com.nexo.filemanager.core.format.FileClassifier
import com.nexo.filemanager.core.model.FileEntry
import com.nexo.filemanager.core.model.ShizukuAccessStatus
import com.nexo.filemanager.core.model.ShizukuStatusSnapshot
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withTimeoutOrNull
import rikka.shizuku.Shizuku
import java.util.Base64

object ShizukuPathPolicy {
    fun isRestrictedScopedPath(path: String): Boolean {
        val normalized = path.replace('\\', '/').trimEnd('/')
        return normalized.contains("/Android/data", ignoreCase = true) ||
            normalized.contains("/Android/obb", ignoreCase = true) ||
            normalized == "/data" ||
            normalized.startsWith("/data/")
    }
}

/**
 * Manages Shizuku binder lifecycle, runtime permission requests, UserService binding,
 * and privileged filesystem delegation.
 */
class ShizukuManager(private val context: Context) {

    companion object {
        const val SHIZUKU_PACKAGE = "moe.shizuku.privileged.api"
        private const val REQUEST_CODE_SHIZUKU = 9401
        private const val SHIZUKU_DOCS_URL = "https://shizuku.rikka.app/"
    }

    private val _state = MutableStateFlow(ShizukuStatusSnapshot())
    val state: StateFlow<ShizukuStatusSnapshot> = _state.asStateFlow()

    @Volatile
    private var fileService: IShizukuFileService? = null
    @Volatile
    private var pendingBindDeferred: CompletableDeferred<IShizukuFileService?>? = null
    @Volatile
    private var onPermissionGrantedCallback: (() -> Unit)? = null

    private val userServiceArgs: Shizuku.UserServiceArgs by lazy {
        Shizuku.UserServiceArgs(
            ComponentName(context.packageName, ShizukuFileService::class.java.name)
        )
            .daemon(false)
            .processNameSuffix("shizuku_fs")
            .debuggable(false)
            .version(2)
    }

    private val serviceConnection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
            val stub = service?.takeIf { it.pingBinder() }?.let {
                IShizukuFileService.Stub.asInterface(it)
            }
            fileService = stub
            val uid = runCatching { stub?.uid }.getOrNull()
            _state.update { it.copy(isServiceBound = stub != null, privilegeUid = uid ?: it.privilegeUid) }
            pendingBindDeferred?.complete(stub)
            pendingBindDeferred = null
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            fileService = null
            _state.update { it.copy(isServiceBound = false, privilegeUid = null) }
        }
    }

    private val binderReceivedListener = Shizuku.OnBinderReceivedListener {
        refreshState()
        if (_state.value.isGranted) {
            ensureServiceBoundAsync()
        }
    }

    private val binderDeadListener = Shizuku.OnBinderDeadListener {
        fileService = null
        _state.update {
            it.copy(
                status = if (isShizukuAppInstalled()) {
                    ShizukuAccessStatus.SERVICE_NOT_RUNNING
                } else {
                    ShizukuAccessStatus.NOT_INSTALLED
                },
                isServiceBound = false,
                privilegeUid = null,
            )
        }
    }

    private val permissionResultListener = Shizuku.OnRequestPermissionResultListener { requestCode, grantResult ->
        if (requestCode == REQUEST_CODE_SHIZUKU) {
            refreshState()
            if (grantResult == PackageManager.PERMISSION_GRANTED) {
                ensureServiceBoundAsync()
                onPermissionGrantedCallback?.invoke()
            }
        }
    }

    init {
        runCatching {
            Shizuku.addBinderReceivedListenerSticky(binderReceivedListener)
            Shizuku.addBinderDeadListener(binderDeadListener)
            Shizuku.addRequestPermissionResultListener(permissionResultListener)
        }
        refreshState()
    }

    fun setOnPermissionGrantedListener(listener: (() -> Unit)?) {
        onPermissionGrantedCallback = listener
    }

    fun isShizukuAppInstalled(): Boolean {
        return runCatching {
            @Suppress("DEPRECATION")
            context.packageManager.getPackageInfo(SHIZUKU_PACKAGE, 0)
            true
        }.getOrDefault(false)
    }

    fun refreshState() {
        val installed = isShizukuAppInstalled()
        val binderAlive = runCatching { Shizuku.pingBinder() }.getOrDefault(false)
        if (!binderAlive) {
            _state.update {
                it.copy(
                    status = if (installed) ShizukuAccessStatus.SERVICE_NOT_RUNNING else ShizukuAccessStatus.NOT_INSTALLED,
                    shizukuVersion = 0,
                    isServiceBound = false,
                    privilegeUid = null,
                )
            }
            return
        }

        val version = runCatching { Shizuku.getVersion() }.getOrDefault(0)
        val granted = runCatching {
            !Shizuku.isPreV11() && Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
        }.getOrDefault(false)

        val status = when {
            granted -> ShizukuAccessStatus.READY
            runCatching { Shizuku.shouldShowRequestPermissionRationale() }.getOrDefault(false) ->
                ShizukuAccessStatus.PERMISSION_DENIED_PERMANENTLY
            else -> ShizukuAccessStatus.PERMISSION_REQUIRED
        }

        _state.update {
            it.copy(
                status = status,
                shizukuVersion = version,
                isServiceBound = fileService?.asBinder()?.isBinderAlive == true,
            )
        }
    }

    fun requestPermission(): Boolean {
        refreshState()
        val current = _state.value.status
        if (current == ShizukuAccessStatus.READY) {
            ensureServiceBoundAsync()
            return true
        }
        if (current == ShizukuAccessStatus.NOT_INSTALLED ||
            current == ShizukuAccessStatus.SERVICE_NOT_RUNNING ||
            current == ShizukuAccessStatus.PERMISSION_DENIED_PERMANENTLY
        ) {
            openShizukuApp()
            return false
        }
        return runCatching {
            if (!Shizuku.isPreV11()) {
                Shizuku.requestPermission(REQUEST_CODE_SHIZUKU)
                true
            } else {
                openShizukuApp()
                false
            }
        }.getOrDefault(false)
    }

    fun openShizukuApp() {
        val launchIntent = context.packageManager.getLaunchIntentForPackage(SHIZUKU_PACKAGE)
        val intent = if (launchIntent != null) {
            launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        } else {
            Intent(Intent.ACTION_VIEW, Uri.parse(SHIZUKU_DOCS_URL)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(intent) }
    }

    fun ensureServiceBoundAsync() {
        if (!_state.value.isGranted) return
        if (fileService?.asBinder()?.isBinderAlive == true) return
        runCatching {
            Shizuku.bindUserService(userServiceArgs, serviceConnection)
        }
    }

    private suspend fun getOrBindService(): IShizukuFileService? {
        if (!_state.value.isGranted) {
            refreshState()
            if (!_state.value.isGranted) return null
        }
        fileService?.takeIf { it.asBinder().isBinderAlive }?.let { return it }

        val deferred = CompletableDeferred<IShizukuFileService?>()
        pendingBindDeferred = deferred
        val bound = runCatching {
            Shizuku.bindUserService(userServiceArgs, serviceConnection)
            true
        }.getOrDefault(false)
        if (!bound) {
            pendingBindDeferred = null
            return null
        }
        return withTimeoutOrNull(4_000L) { deferred.await() }
    }

    suspend fun listDirectory(
        path: String,
        volumeId: String,
        includeHidden: Boolean,
    ): Result<List<FileEntry>> = runCatching {
        val service = getOrBindService() ?: error("Shizuku UserService unavailable")
        val raw = service.listDirectoryEncoded(path, includeHidden)
        if (raw.isEmpty()) return@runCatching emptyList()

        val base = if (path.endsWith("/")) path.dropLast(1) else path
        val decoder = Base64.getDecoder()
        val entries = mutableListOf<FileEntry>()
        for (line in raw.lineSequence()) {
            if (line.isBlank()) continue
            val parts = line.split('\t', limit = 5)
            if (parts.size < 5) continue
            val isDir = parts[0] == "1"
            val isHidden = parts[1] == "1"
            val size = parts[2].toLongOrNull() ?: 0L
            val mtime = parts[3].toLongOrNull() ?: 0L
            val name = String(decoder.decode(parts[4]), Charsets.UTF_8)
            val fullPath = if (base.isEmpty()) "/$name" else "$base/$name"
            val ext = FileClassifier.extractExtension(name, isDir)
            entries.add(
                FileEntry(
                    volumeId = volumeId,
                    parentPath = base.ifEmpty { "/" },
                    name = name,
                    path = fullPath,
                    extension = ext,
                    sizeBytes = size,
                    modifiedAtMillis = mtime,
                    isDirectory = isDir,
                    isHidden = isHidden,
                    category = FileClassifier.classify(ext, isDir),
                    mimeType = FileClassifier.guessMimeType(ext, isDir),
                    isSafUri = false,
                )
            )
        }
        entries
    }

    suspend fun readHeadBytes(path: String, maxBytes: Int): Result<ByteArray> = runCatching {
        val service = getOrBindService() ?: error("Shizuku UserService unavailable")
        service.readHead(path, maxBytes)
    }

    suspend fun exists(path: String): Boolean = runCatching {
        val service = getOrBindService() ?: return false
        service.exists(path)
    }.getOrDefault(false)

    suspend fun mkdirs(path: String): Boolean = runCatching {
        val service = getOrBindService() ?: return false
        service.mkdirs(path)
    }.getOrDefault(false)

    suspend fun rename(srcPath: String, destPath: String): Boolean = runCatching {
        val service = getOrBindService() ?: return false
        service.renamePath(srcPath, destPath)
    }.getOrDefault(false)

    suspend fun delete(path: String): Boolean = runCatching {
        val service = getOrBindService() ?: return false
        service.deletePath(path)
    }.getOrDefault(false)

    suspend fun copy(srcPath: String, destPath: String): Boolean = runCatching {
        val service = getOrBindService() ?: return false
        service.copyPath(srcPath, destPath)
    }.getOrDefault(false)

    suspend fun execCommandStream(
        sessionId: String,
        command: String,
        workingDir: String,
    ): ParcelFileDescriptor? = runCatching {
        val service = getOrBindService() ?: return null
        service.execCommandStream(sessionId, command, workingDir)
    }.getOrNull()

    fun stopCommand(sessionId: String) {
        runCatching { fileService?.stopCommand(sessionId) }
    }

    fun stopCommandAsync(sessionId: String) {
        val svc = fileService ?: return
        Thread {
            runCatching { svc.stopCommand(sessionId) }
        }.start()
    }

    fun getCommandExitCode(sessionId: String): Int {
        return runCatching { fileService?.getCommandExitCode(sessionId) ?: -999 }.getOrDefault(-999)
    }

    fun unbindUserService() {
        runCatching {
            Shizuku.unbindUserService(userServiceArgs, serviceConnection, true)
        }
        fileService = null
        _state.update { it.copy(isServiceBound = false, privilegeUid = null) }
    }

    fun release() {
        onPermissionGrantedCallback = null
        unbindUserService()
        runCatching {
            Shizuku.removeBinderReceivedListener(binderReceivedListener)
            Shizuku.removeBinderDeadListener(binderDeadListener)
            Shizuku.removeRequestPermissionResultListener(permissionResultListener)
        }
    }
}
