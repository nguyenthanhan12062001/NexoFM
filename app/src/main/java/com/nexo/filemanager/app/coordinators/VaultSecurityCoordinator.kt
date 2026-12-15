package com.nexo.filemanager.app.coordinators

import com.nexo.filemanager.app.prefs.NexoAppPreferences
import com.nexo.filemanager.app.prefs.NexoPreferencesRepository
import com.nexo.filemanager.app.prefs.NexoSecurityManager
import com.nexo.filemanager.designsystem.R as DesignR
import com.nexo.filemanager.fileaccess.VaultCryptoEngine
import com.nexo.filemanager.index.CacheEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.io.File

class VaultSecurityCoordinator(
    private val prefsRepo: NexoPreferencesRepository,
    private val cacheEngine: CacheEngine,
    private val appPrefs: StateFlow<NexoAppPreferences>,
    private val isAppLocked: MutableStateFlow<Boolean>,
    private val scope: CoroutineScope,
    private val currentBrowsePath: () -> String,
    private val onRefreshDirectory: (String) -> Unit,
    private val onEmitSnackbar: (String) -> Unit,
    private val str: (Int, Array<out Any>) -> String,
) {
    @Volatile
    private var lastBackgroundedAtMillis: Long = 0L

    fun onAppBackgrounded(nowMillis: Long = System.currentTimeMillis()) {
        lastBackgroundedAtMillis = nowMillis
        val prefs = appPrefs.value
        if (prefs.appLockEnabled && prefs.pinHash.isNotBlank() && prefs.vaultAutoLockTimeoutMinutes == 0) {
            isAppLocked.value = true
        }
    }

    fun onAppForegrounded(nowMillis: Long = System.currentTimeMillis()) {
        val prefs = appPrefs.value
        val bgAt = lastBackgroundedAtMillis
        if (bgAt > 0L && prefs.appLockEnabled && prefs.pinHash.isNotBlank()) {
            val timeoutMinutes = prefs.vaultAutoLockTimeoutMinutes
            val shouldLock = when {
                timeoutMinutes < 0 -> false
                timeoutMinutes == 0 -> true
                else -> (nowMillis - bgAt) >= timeoutMinutes * 60_000L
            }
            if (shouldLock) {
                isAppLocked.value = true
            }
        }
        lastBackgroundedAtMillis = 0L
    }

    fun unlockWithPin(pin: String): Boolean {
        val storedHash = appPrefs.value.pinHash
        if (storedHash.isBlank()) {
            isAppLocked.value = false
            return true
        }
        val ok = NexoSecurityManager.verifySecret(pin, storedHash)
        if (ok) isAppLocked.value = false
        return ok
    }

    fun unlockWithBiometricsSucceeded() {
        isAppLocked.value = false
    }

    fun recoverPinWithAnswer(answer: String, newPin: String): Boolean {
        val storedAnswerHash = appPrefs.value.securityAnswerHash
        if (storedAnswerHash.isBlank()) return false
        val ok = NexoSecurityManager.verifySecurityAnswer(answer, storedAnswerHash)
        if (ok) {
            val newHash = NexoSecurityManager.hashSecret(newPin)
            scope.launch {
                prefsRepo.updatePinOnly(newHash)
                isAppLocked.value = false
                onEmitSnackbar(str(DesignR.string.msg_pin_saved, emptyArray()))
            }
        }
        return ok
    }

    fun encryptToNxVault(
        sourcePaths: List<String>,
        destVaultPath: String,
        passphrase: String,
    ) {
        scope.launch(Dispatchers.IO) {
            val files = sourcePaths.map { File(it) }.filter { it.exists() }
            if (files.isEmpty()) {
                onEmitSnackbar(str(DesignR.string.msg_nxvault_no_sources, emptyArray()))
                return@launch
            }
            val destFile = File(
                if (destVaultPath.endsWith(".nxvault", ignoreCase = true)) destVaultPath else "$destVaultPath.nxvault"
            )
            runCatching {
                VaultCryptoEngine.encryptToNxVault(
                    sourceFiles = files,
                    destVaultFile = destFile,
                    passphrase = passphrase,
                )
            }.onSuccess { out ->
                out.parent?.let { cacheEngine.invalidateDirectory(it) }
                onRefreshDirectory(currentBrowsePath())
                onEmitSnackbar(str(DesignR.string.msg_nxvault_created, arrayOf(out.name)))
            }.onFailure { err ->
                onEmitSnackbar(err.message ?: str(DesignR.string.msg_access_error, emptyArray()))
            }
        }
    }

    fun decryptNxVault(
        vaultPath: String,
        destDirPath: String,
        passphrase: String,
    ) {
        scope.launch(Dispatchers.IO) {
            val vaultFile = File(vaultPath)
            val destDir = File(destDirPath)
            runCatching {
                VaultCryptoEngine.decryptFromNxVault(
                    vaultFile = vaultFile,
                    destDir = destDir,
                    passphrase = passphrase,
                )
            }.onSuccess { extracted ->
                cacheEngine.invalidateDirectory(destDir.absolutePath)
                onRefreshDirectory(currentBrowsePath())
                onEmitSnackbar(
                    str(DesignR.string.msg_nxvault_decrypted, arrayOf(extracted.size, destDir.name))
                )
            }.onFailure { err ->
                onEmitSnackbar(err.message ?: str(DesignR.string.msg_nxvault_wrong_passphrase, emptyArray()))
            }
        }
    }
}
