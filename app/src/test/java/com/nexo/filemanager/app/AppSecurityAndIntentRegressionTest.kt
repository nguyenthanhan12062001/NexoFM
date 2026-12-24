package com.nexo.filemanager.app

import android.app.Application
import android.content.Intent
import android.net.Uri
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import com.nexo.filemanager.app.prefs.NexoPreferencesRepository
import com.nexo.filemanager.app.prefs.NexoSecurityManager
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import java.io.File
import java.security.MessageDigest

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AppSecurityAndIntentRegressionTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `NexoSecurityManager hashes secrets with PBKDF2 100k iterations and still verifies legacy hashes`() {
        val hash = NexoSecurityManager.hashSecret("951753")
        assertTrue(hash.startsWith("pbkdf2\$100000\$"))
        assertTrue(NexoSecurityManager.verifySecret("951753", hash))
        assertFalse(NexoSecurityManager.verifySecret("000000", hash))

        // Legacy 4096-round SHA-256 format compatibility
        val salt = ByteArray(16) { 0x0A }
        val md = MessageDigest.getInstance("SHA-256")
        md.update(salt)
        md.update("4321".toByteArray(Charsets.UTF_8))
        var legacyOut = md.digest()
        repeat(4095) {
            md.reset()
            md.update(salt)
            md.update(legacyOut)
            legacyOut = md.digest()
        }
        val legacyStored = salt.joinToString("") { "%02x".format(it) } + ":" +
            legacyOut.joinToString("") { "%02x".format(it) }
        assertTrue(NexoSecurityManager.verifySecret("4321", legacyStored))
        assertFalse(NexoSecurityManager.verifySecret("9999", legacyStored))
    }

    @Test
    fun `cold-start locked ViewModel queues incoming intent until PIN unlock and sanitizes URIs (#22 & #25)`() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val repo = NexoPreferencesRepository(app)
        repo.clearAll(preserveVaultAndLock = false)
        repo.savePinCredentials(
            pinHash = NexoSecurityManager.hashSecret("1357"),
            securityQuestion = "Q?",
            securityAnswerHash = NexoSecurityManager.hashSecurityAnswer("Ans"),
            enableAppLock = true,
        )

        val folder = tempFolder.newFolder("locked_deep_link")
        val vm = NexoMainViewModel(app)
        try {
            // Immediately locked on construction (#25)
            assertTrue(vm.isAppLocked.value)

            val deepLinkIntent = Intent(app, MainActivity::class.java).apply {
                putExtra(NexoMainViewModel.EXTRA_OPEN_FOLDER_PATH, folder.absolutePath)
            }
            vm.handleIncomingIntent(deepLinkIntent)

            // Queued while locked: browse path must not jump yet
            assertFalse(vm.browseListState.value.currentPath == folder.absolutePath)

            // URI filename sanitization (#22)
            assertEquals("evil.txt", vm.sanitizeIncomingFileName("../../evil.txt"))
            assertEquals("payload.bin", vm.sanitizeIncomingFileName("..\\..\\dir\\payload.bin\u0000"))
            val fallback = vm.sanitizeIncomingFileName("..", "shared")
            assertTrue(fallback.startsWith("shared_"))

            // Block file:// pointing into app internal data directory
            val privateFile = File(app.filesDir, "secret_internal.txt").apply { writeText("secret") }
            assertNull(vm.materializeUri(Uri.fromFile(privateFile)))

            // Wait briefly for initial prefs collection so _isPrefsReady settles
            val deadline = System.currentTimeMillis() + 3_000L
            while (!vm.isPrefsReady.value && System.currentTimeMillis() < deadline) {
                Shadows.shadowOf(Looper.getMainLooper()).idle()
                kotlinx.coroutines.delay(20L)
            }
            assertTrue(vm.unlockWithPin("1357"))
            assertFalse(vm.isAppLocked.value)

            // Queued deep link flushes after unlock
            val waitFlush = System.currentTimeMillis() + 3_000L
            while (vm.browseListState.value.currentPath != folder.absolutePath && System.currentTimeMillis() < waitFlush) {
                Shadows.shadowOf(Looper.getMainLooper()).idle()
                kotlinx.coroutines.delay(20L)
            }
            assertEquals(folder.absolutePath, vm.browseListState.value.currentPath)
        } finally {
            repo.clearAll(preserveVaultAndLock = false)
        }
    }

    @Test
    fun `foreground services handle onTimeout cleanly without crashing (#27)`() {
        val wifiCtrl = Robolectric.buildService(WifiTransferService::class.java).create()
        wifiCtrl.get().onTimeout(1, android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)

        val webCtrl = Robolectric.buildService(WebServerService::class.java).create()
        webCtrl.get().onTimeout(2, android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)

        val taskCtrl = Robolectric.buildService(TaskForegroundService::class.java).create()
        var cancelled = false
        TaskForegroundService.onCancelAllRequested = { cancelled = true }
        try {
            taskCtrl.get().onTimeout(3, android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
            assertTrue(cancelled)
        } finally {
            TaskForegroundService.onCancelAllRequested = null
        }
    }
}
