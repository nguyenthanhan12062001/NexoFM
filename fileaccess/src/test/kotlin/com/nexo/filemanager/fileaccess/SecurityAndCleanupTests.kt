package com.nexo.filemanager.fileaccess

import android.content.Context
import com.nexo.filemanager.core.cleanup.CleanupRuleCategory
import com.nexo.filemanager.core.webserver.WebAuthConfig
import com.nexo.filemanager.core.webserver.WebAuthCredentialCodec
import com.nexo.filemanager.core.webserver.WebHostingMode
import com.nexo.filemanager.core.webserver.WebsiteProfile
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.BufferedOutputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.Base64
import java.util.concurrent.TimeUnit
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import javax.crypto.Cipher
import javax.crypto.CipherOutputStream
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SecurityAndCleanupTests {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `VaultCryptoEngine round-trips files and directories, rejects wrong passphrase, and blocks zip-slip`() = runBlocking {
        val srcRoot = tempFolder.newFolder("vault_src")
        val docFile = File(srcRoot, "secret.txt").apply { writeText("top-secret-payload-12345") }
        val nestedDir = File(srcRoot, "nested").apply { mkdirs() }
        File(nestedDir, "keys.json").writeText("{\"k\":42}")

        val vaultFile = File(tempFolder.root, "archive.nxvault")
        VaultCryptoEngine.encryptToNxVault(
            sourceFiles = listOf(docFile, nestedDir),
            destVaultFile = vaultFile,
            passphrase = "StrongVaultPass!99",
        )
        assertTrue(vaultFile.isFile && vaultFile.length() > 40L)

        // Wrong passphrase must throw
        val wrongOut = tempFolder.newFolder("wrong_out")
        try {
            VaultCryptoEngine.decryptFromNxVault(vaultFile, wrongOut, "WrongPassphrase")
            fail("Expected AEAD authentication failure for wrong passphrase")
        } catch (_: IllegalArgumentException) {
            // Expected
        }

        // Valid passphrase restores structure cleanly
        val okOut = tempFolder.newFolder("ok_out")
        val restored = VaultCryptoEngine.decryptFromNxVault(vaultFile, okOut, "StrongVaultPass!99")
        assertEquals(2, restored.size)
        assertEquals("top-secret-payload-12345", File(okOut, "secret.txt").readText())
        assertEquals("{\"k\":42}", File(okOut, "nested/keys.json").readText())

        // Crafted malicious zip-slip entry inside .nxvault MUST be rejected
        val maliciousVault = File(tempFolder.root, "malicious.nxvault")
        val salt = ByteArray(16) { 0x11 }
        val iv = ByteArray(12) { 0x22 }
        val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        val keyBytes = factory.generateSecret(PBEKeySpec("SlipPass!".toCharArray(), salt, 100_000, 256)).encoded
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(keyBytes, "AES"), GCMParameterSpec(128, iv))
        DataOutputStream(BufferedOutputStream(FileOutputStream(maliciousVault))).use { dos ->
            dos.write("NXVAULT1".toByteArray())
            dos.writeInt(100_000)
            dos.write(salt)
            dos.write(iv)
            dos.flush()
            CipherOutputStream(dos, cipher).use { cos ->
                ZipOutputStream(BufferedOutputStream(cos)).use { zos ->
                    zos.putNextEntry(ZipEntry("../../outside_pwned.txt"))
                    zos.write("bad".toByteArray())
                    zos.closeEntry()
                    zos.finish()
                }
            }
        }

        val slipOut = tempFolder.newFolder("slip_out")
        try {
            VaultCryptoEngine.decryptFromNxVault(maliciousVault, slipOut, "SlipPass!")
            fail("Expected zip-slip traversal check to fail")
        } catch (err: Throwable) {
            assertTrue(err.message.orEmpty().contains("Security exception", ignoreCase = true))
        }
        assertFalse(File(tempFolder.root, "outside_pwned.txt").exists())
    }

    @Test
    fun `CleanupScanner classifies junk without auto-deleting, skips protected paths, and deletes only confirmed selections`() = runBlocking {
        val context: Context = RuntimeEnvironment.getApplication()
        val scanRoot = tempFolder.newFolder("scan_root")
        val tmpFile = File(scanRoot, "build.tmp").apply { writeBytes(ByteArray(256)) }
        val logFile = File(scanRoot, "crash.log").apply { writeBytes(ByteArray(128)) }
        val thumbFile = File(scanRoot, "Thumbs.db").apply { writeBytes(ByteArray(64)) }
        val staleApk = File(scanRoot, "old_installer.apk").apply {
            writeBytes(ByteArray(512))
            setLastModified(System.currentTimeMillis() - TimeUnit.DAYS.toMillis(10))
        }
        val emptyDir = File(scanRoot, "empty_temp_folder").apply { mkdirs() }
        val protectedDir = File(scanRoot, "SafeVaultFolder").apply { mkdirs() }
        val protectedTmp = File(protectedDir, "vault_keep.tmp").apply { writeBytes(ByteArray(99)) }
        val normalDoc = File(scanRoot, "report.pdf").apply { writeText("important") }

        val executor = FileOperationsExecutor(context, volumeRootsProvider = { listOf(scanRoot.absolutePath) })
        val scanner = CleanupScanner(executor)

        val summary = scanner.scanRoot(
            rootPath = scanRoot.absolutePath,
            protectedPaths = setOf(protectedDir.absolutePath),
        )

        val paths = summary.candidates.map { it.path }.toSet()
        assertTrue(tmpFile.absolutePath in paths)
        assertTrue(logFile.absolutePath in paths)
        assertTrue(thumbFile.absolutePath in paths)
        assertTrue(staleApk.absolutePath in paths)
        assertTrue(emptyDir.absolutePath in paths)
        assertFalse(protectedTmp.absolutePath in paths)
        assertFalse(normalDoc.absolutePath in paths)
        assertEquals(
            CleanupRuleCategory.STALE_INSTALLERS,
            summary.candidates.first { it.path == staleApk.absolutePath }.category,
        )

        // Scan MUST NOT auto-delete anything
        assertTrue(tmpFile.exists())
        assertTrue(logFile.exists())
        assertTrue(staleApk.exists())
        assertTrue(emptyDir.exists())

        // Execute confirmed cleanup for ONLY tmpFile & emptyDir (permanent) and check logFile moves to trash when confirmed
        val confirmedOnlyTmpAndDir = summary.candidates.filter { it.path == tmpFile.absolutePath || it.path == emptyDir.absolutePath }
        val permReport = scanner.executeConfirmedCleanup(confirmedOnlyTmpAndDir, moveToTrash = false)
        assertEquals(2, permReport.cleanedCount)
        assertFalse(tmpFile.exists())
        assertFalse(emptyDir.exists())
        assertTrue(logFile.exists())
        assertTrue(staleApk.exists())

        // Trash mode for logFile
        val logCandidate = listOf(summary.candidates.first { it.path == logFile.absolutePath })
        val trashReport = scanner.executeConfirmedCleanup(logCandidate, moveToTrash = true)
        assertEquals(1, trashReport.cleanedCount)
        assertFalse(logFile.exists())
        assertTrue(File(scanRoot, ".NexoTrash").listFiles()?.any { it.name.endsWith("crash.log") } == true)
    }

    @Test
    fun `WebServerEngine enforces Basic Auth credentials and blocks path traversal`() = runBlocking {
        val context: Context = RuntimeEnvironment.getApplication()
        val siteDir = tempFolder.newFolder("web_site")
        File(tempFolder.root, "secret_outside.txt").writeText("OUTSIDE")
        File(siteDir, "index.html").writeText("<h1>Protected</h1>")

        val engine = WebServerEngine(context)
        val profile = WebsiteProfile(
            id = "auth_site",
            name = "Protected Site",
            rootPath = siteDir.absolutePath,
            mode = WebHostingMode.STATIC,
            port = 0,
            authConfig = WebAuthConfig(
                enabled = true,
                username = "nexo",
                passwordSaltAndHash = WebAuthCredentialCodec.hashPassword("s3cr3t"),
            ),
        )
        val started = engine.start(profile).getOrThrow()
        try {
            val base = "http://127.0.0.1:${started.port}"

            // Unauthenticated -> 401
            val unauthConn = (URL("$base/index.html").openConnection() as HttpURLConnection)
            assertEquals(401, unauthConn.responseCode)
            unauthConn.disconnect()

            // Authenticated -> 200
            val validCreds = Base64.getEncoder().encodeToString("nexo:s3cr3t".toByteArray())
            val okConn = (URL("$base/index.html").openConnection() as HttpURLConnection).apply {
                setRequestProperty("Authorization", "Basic $validCreds")
            }
            assertEquals(200, okConn.responseCode)
            okConn.disconnect()

            // Traversal -> 403
            val travConn = (URL("$base/../secret_outside.txt").openConnection() as HttpURLConnection).apply {
                setRequestProperty("Authorization", "Basic $validCreds")
            }
            assertEquals(403, travConn.responseCode)
            travConn.disconnect()
        } finally {
            engine.stop()
        }
    }
}
