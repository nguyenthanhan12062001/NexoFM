package com.nexo.filemanager.app

import android.content.Context
import androidx.sqlite.driver.AndroidSQLiteDriver
import androidx.test.core.app.ApplicationProvider
import com.nexo.filemanager.app.coordinators.VaultSecurityCoordinator
import com.nexo.filemanager.app.prefs.NexoAppPreferences
import com.nexo.filemanager.app.prefs.NexoPreferencesRepository
import com.nexo.filemanager.app.prefs.NexoSecurityManager
import com.nexo.filemanager.fileaccess.FileOperationsExecutor
import com.nexo.filemanager.index.CacheEngine
import com.nexo.filemanager.index.NexoIndexDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class TrashAndVaultFeatureTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `VaultSecurityCoordinator enforces immediate, timed, and never auto-lock modes`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefsRepo = NexoPreferencesRepository(context)
        val cacheEngine = CacheEngine()
        val pinHash = NexoSecurityManager.hashSecret("1234")
        val prefsFlow = MutableStateFlow(
            NexoAppPreferences(
                appLockEnabled = true,
                pinHash = pinHash,
                vaultAutoLockTimeoutMinutes = 0,
            )
        )
        val isLocked = MutableStateFlow(false)
        val coordinator = VaultSecurityCoordinator(
            prefsRepo = prefsRepo,
            cacheEngine = cacheEngine,
            appPrefs = prefsFlow,
            isAppLocked = isLocked,
            scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined),
            currentBrowsePath = { "/storage/emulated/0" },
            onRefreshDirectory = {},
            onEmitSnackbar = {},
            str = { _, _ -> "" },
        )

        // Immediate (0 min) locks on background
        coordinator.onAppBackgrounded(nowMillis = 1_000L)
        assertTrue(isLocked.value)

        // Timed (1 min): background at 1_000, foreground at 30_000 remains unlocked; at 70_000 locks
        assertTrue(coordinator.unlockWithPin("1234"))
        assertFalse(isLocked.value)
        prefsFlow.value = prefsFlow.value.copy(vaultAutoLockTimeoutMinutes = 1)
        coordinator.onAppBackgrounded(nowMillis = 1_000L)
        assertFalse(isLocked.value)
        coordinator.onAppForegrounded(nowMillis = 30_000L)
        assertFalse(isLocked.value)

        coordinator.onAppBackgrounded(nowMillis = 1_000L)
        coordinator.onAppForegrounded(nowMillis = 70_000L)
        assertTrue(isLocked.value)

        // Never (-1): stays unlocked even after long background duration
        assertTrue(coordinator.unlockWithPin("1234"))
        prefsFlow.value = prefsFlow.value.copy(vaultAutoLockTimeoutMinutes = -1)
        coordinator.onAppBackgrounded(nowMillis = 1_000L)
        coordinator.onAppForegrounded(nowMillis = 999_999_000L)
        assertFalse(isLocked.value)
    }

    @Test
    fun `NexoPreferencesRepository clearAll honors preserveVaultAndLock flag`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val repo = NexoPreferencesRepository(context)
        repo.clearAll(preserveVaultAndLock = false)

        val pinHash = NexoSecurityManager.hashSecret("5678")
        val ansHash = NexoSecurityManager.hashSecurityAnswer("Nexo")
        repo.savePinCredentials(pinHash, "App?", ansHash, enableAppLock = true)
        repo.addVaultPath("/storage/emulated/0/PrivateVault")
        repo.setVaultAutoLockTimeoutMinutes(15)
        repo.setSourceDirectory("/storage/emulated/0/Work")

        // Preserving vault & lock wipes general prefs while keeping lock & vault paths
        repo.clearAll(preserveVaultAndLock = true)
        val preserved = repo.preferences.first()
        assertEquals("/storage/emulated/0", preserved.sourceDirectory)
        assertTrue(preserved.appLockEnabled)
        assertEquals(pinHash, preserved.pinHash)
        assertTrue("/storage/emulated/0/PrivateVault" in preserved.vaultPaths)
        assertEquals(15, preserved.vaultAutoLockTimeoutMinutes)

        // Full wipe clears everything including vault & lock
        repo.clearAll(preserveVaultAndLock = false)
        val wiped = repo.preferences.first()
        assertFalse(wiped.appLockEnabled)
        assertEquals("", wiped.pinHash)
        assertTrue(wiped.vaultPaths.isEmpty())
    }

    @Test
    fun `Trash batch restore and permanent delete work cleanly with NexoIndexDatabase`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val volRoot = tempFolder.newFolder("vol_trash")
        val f1 = File(volRoot, "a.txt").apply { writeText("alpha") }
        val f2 = File(volRoot, "b.txt").apply { writeText("beta") }
        val db = NexoIndexDatabase(File(tempFolder.root, "trash.db").absolutePath, AndroidSQLiteDriver())
        val executor = FileOperationsExecutor(context, volumeRootsProvider = { listOf(volRoot.absolutePath) })

        try {
            val outcome = executor.moveToTrash(listOf(f1.absolutePath, f2.absolutePath))
            assertEquals(2, outcome.trashedPairs.size)
            assertFalse(f1.exists())
            assertFalse(f2.exists())

            outcome.trashedPairs.forEach { (orig, trash) ->
                val f = File(trash)
                db.insertTrashEntry(
                    originalPath = orig,
                    trashPath = trash,
                    name = File(orig).name,
                    size = f.length(),
                    isDir = false,
                )
            }
            val entries = db.getTrashEntries()
            assertEquals(2, entries.size)

            // Restore all
            entries.forEach { entry ->
                assertTrue(executor.restoreFromTrash(entry.trashPath, entry.originalPath))
                db.deleteTrashRow(entry.id)
            }
            assertTrue(f1.exists() && f2.exists())
            assertTrue(db.getTrashEntries().isEmpty())

            val outcome2 = executor.moveToTrash(listOf(f1.absolutePath, f2.absolutePath))
            outcome2.trashedPairs.forEach { (orig, trash) ->
                db.insertTrashEntry(
                    originalPath = orig,
                    trashPath = trash,
                    name = File(orig).name,
                    size = 5L,
                    isDir = false,
                )
            }
            db.getTrashEntries().forEach { entry ->
                assertTrue(executor.permanentlyDelete(entry.trashPath))
                assertFalse(File(entry.trashPath).exists())
            }
            db.clearAllTrash()
            assertTrue(db.getTrashEntries().isEmpty())
        } finally {
            db.close()
        }
    }
}
