package com.nexo.filemanager.fileaccess

import android.content.Context
import com.nexo.filemanager.core.model.BatchRenameMode
import com.nexo.filemanager.core.model.FileCategory
import com.nexo.filemanager.core.model.FileEntry
import com.nexo.filemanager.core.webserver.WebHostingMode
import com.nexo.filemanager.core.webserver.WebsiteProfile
import com.nexo.filemanager.orchestrator.FileErrorResolution
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.BufferedReader
import java.io.ByteArrayInputStream
import java.io.File
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.io.PrintWriter
import java.net.HttpURLConnection
import java.net.Socket
import java.net.URL
import java.net.URLEncoder

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class BugFixesRegressionTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `copyOrMove blocks nested self-copy and handles same-dir cut vs copy safely`() = runBlocking {
        val context: Context = RuntimeEnvironment.getApplication()
        val executor = FileOperationsExecutor(context)

        val root = tempFolder.newFolder("ops_root")
        val folderA = File(root, "FolderA").apply { mkdirs() }
        val innerSub = File(folderA, "sub").apply { mkdirs() }
        val leafFile = File(folderA, "note.txt").apply { writeText("important") }

        // #1: Copying or moving FolderA into FolderA/sub must fail without infinite recursion or deleting FolderA
        val nestedCopy = executor.copyOrMove(
            sources = listOf(folderA.absolutePath),
            destinationDir = innerSub.absolutePath,
            move = false,
        )
        assertTrue(nestedCopy.failedErrors.containsKey(folderA.absolutePath))
        assertTrue(leafFile.exists())

        val nestedMove = executor.copyOrMove(
            sources = listOf(folderA.absolutePath),
            destinationDir = innerSub.absolutePath,
            move = true,
        )
        assertTrue(nestedMove.failedErrors.containsKey(folderA.absolutePath))
        assertTrue(leafFile.exists())

        // #2 & #14: Same-dir move skips cleanly without prompt or deleting source
        var promptCalls = 0
        val sameDirMove = executor.copyOrMove(
            sources = listOf(leafFile.absolutePath),
            destinationDir = folderA.absolutePath,
            move = true,
            onConflictOrError = { _, _ ->
                promptCalls++
                FileErrorResolution.OVERWRITE
            },
        )
        assertEquals(0, promptCalls)
        assertTrue(leafFile.exists())
        assertEquals(listOf(leafFile.absolutePath), sameDirMove.skippedPaths)

        // Same-dir copy auto-renames without overwriting original
        val sameDirCopy = executor.copyOrMove(
            sources = listOf(leafFile.absolutePath),
            destinationDir = folderA.absolutePath,
            move = false,
            onConflictOrError = { _, _ ->
                promptCalls++
                FileErrorResolution.OVERWRITE
            },
        )
        assertEquals(0, promptCalls)
        assertEquals(1, sameDirCopy.createdDestPaths.size)
        val duplicateFile = File(sameDirCopy.createdDestPaths.single())
        assertTrue(duplicateFile.exists())
        assertEquals("note (1).txt", duplicateFile.name)
        assertEquals("important", leafFile.readText())
    }

    @Test
    fun `copyOrMove OVERWRITE cancellation preserves original destination file`() = runBlocking {
        val context: Context = RuntimeEnvironment.getApplication()
        val executor = FileOperationsExecutor(context)

        val srcDir = tempFolder.newFolder("ow_src")
        val dstDir = tempFolder.newFolder("ow_dst")
        val srcFile = File(srcDir, "data.bin").apply { writeBytes(ByteArray(128 * 1024) { 0x55 }) }
        val dstFile = File(dstDir, "data.bin").apply { writeText("ORIGINAL_SAFE_DATA") }

        var checkCount = 0
        try {
            executor.copyOrMove(
                sources = listOf(srcFile.absolutePath),
                destinationDir = dstDir.absolutePath,
                move = false,
                onCheckPauseOrCancel = {
                    checkCount++
                    if (checkCount >= 3) throw CancellationException("User cancelled")
                },
                onConflictOrError = { _, _ -> FileErrorResolution.OVERWRITE },
            )
        } catch (_: CancellationException) {
            // Expected
        }

        assertTrue(dstFile.exists())
        assertEquals("ORIGINAL_SAFE_DATA", dstFile.readText())
        assertTrue(srcFile.exists())
        assertTrue(dstDir.listFiles().orEmpty().none { it.name.startsWith(".nexo_overwrite_") })
    }

    @Test
    fun `FileOperationsExecutor rename supports case-only rename and PowerFileTools preserves extension case`() = runBlocking {
        val context: Context = RuntimeEnvironment.getApplication()
        val dir = tempFolder.newFolder("rename_case")
        val src = File(dir, "Holiday.JPG").apply { writeText("img") }
        val executor = FileOperationsExecutor(context)
        val tools = PowerFileTools(context, fileOps = executor)

        val entry = FileEntry(
            volumeId = "test",
            parentPath = dir.absolutePath,
            name = src.name,
            path = src.absolutePath,
            extension = "jpg",
            sizeBytes = src.length(),
            modifiedAtMillis = src.lastModified(),
            isDirectory = false,
            isHidden = false,
            category = FileCategory.IMAGES,
            mimeType = "image/jpeg",
        )

        // #23: LOWER_UPPER preserves original ".JPG" extension case
        val preview = tools.buildBatchRenamePreview(
            entries = listOf(entry),
            mode = BatchRenameMode.LOWER_UPPER,
            paramA = "upper",
            paramB = "",
        )
        assertEquals(1, preview.size)
        assertEquals("HOLIDAY.JPG", preview[0].newName)
        assertFalse(preview[0].hasConflict)

        val (ok, fail) = tools.executeBatchRename(preview)
        assertEquals(1, ok)
        assertEquals(0, fail)
        assertTrue(File(dir, "HOLIDAY.JPG").exists())
    }

    @Test
    fun `ArchiveManager compressFiles and copyOrMoveZipEntriesInside preserve existing archives on error or cancel`() = runBlocking {
        val context: Context = RuntimeEnvironment.getApplication()
        val archiveManager = ArchiveManager(context)

        val workDir = tempFolder.newFolder("arc_work")
        val existingZip = File(workDir, "existing.zip").apply { writeText("KEEP_ME") }

        // #4: Invalid sources must not delete existing archive
        val failed = runCatching {
            archiveManager.compressFiles(
                sources = listOf(File(workDir, "missing.txt").absolutePath),
                destArchivePath = existingZip.absolutePath,
            )
        }
        assertTrue(failed.isFailure)
        assertTrue(existingZip.exists())
        assertEquals("KEEP_ME", existingZip.readText())

        // Cancelled compression must preserve pre-existing archive
        val srcFile = File(workDir, "hello.txt").apply { writeText("hello") }
        val cancelled = runCatching {
            archiveManager.compressFiles(
                sources = listOf(srcFile.absolutePath),
                destArchivePath = existingZip.absolutePath,
                checkCancel = { throw CancellationException("cancelled") },
            )
        }
        assertTrue(cancelled.exceptionOrNull() is CancellationException)
        assertEquals("KEEP_ME", existingZip.readText())

        // #5: Cancelled internal ZIP move preserves original entries intact
        val realZip = File(workDir, "real.zip")
        val f1 = File(workDir, "a.txt").apply { writeText("alpha") }
        val f2 = File(workDir, "b.txt").apply { writeText("beta") }
        archiveManager.compressFiles(listOf(f1.absolutePath, f2.absolutePath), realZip.absolutePath)

        var step = 0
        val moveCancel = runCatching {
            archiveManager.copyOrMoveZipEntriesInside(
                archivePath = realZip.absolutePath,
                selectedEntryPaths = listOf("a.txt"),
                sourceParentSubPath = "",
                targetFolderInZip = "sub",
                isMove = true,
                checkCancel = {
                    step++
                    if (step >= 2) throw CancellationException("cancelled mid-move")
                },
            )
        }
        assertTrue(moveCancel.exceptionOrNull() is CancellationException)
        val entriesAfter = archiveManager.listArchiveEntries(realZip.absolutePath)
        assertTrue(entriesAfter.any { it.path == "a.txt" })
        assertTrue(entriesAfter.any { it.path == "b.txt" })
        assertFalse(entriesAfter.any { it.path == "sub/a.txt" })
    }

    @Test
    fun `VaultCryptoEngine decrypts without silently overwriting existing files`() = runBlocking {
        val srcDir = tempFolder.newFolder("vault_src_no_clobber")
        val doc = File(srcDir, "secret.txt").apply { writeText("NEW_DECRYPTED_PAYLOAD") }
        val vault = File(tempFolder.root, "safe.nxvault")
        VaultCryptoEngine.encryptToNxVault(listOf(doc), vault, "Pass!1234")

        val destDir = tempFolder.newFolder("vault_out_no_clobber")
        val preExisting = File(destDir, "secret.txt").apply { writeText("PRE_EXISTING_FILE") }

        val extracted = VaultCryptoEngine.decryptFromNxVault(vault, destDir, "Pass!1234")
        assertEquals(1, extracted.size)
        assertEquals("PRE_EXISTING_FILE", preExisting.readText())
        assertEquals("secret (1).txt", extracted.single().name)
        assertEquals("NEW_DECRYPTED_PAYLOAD", extracted.single().readText())
    }

    @Test
    fun `WifiTransferServer enforces PIN default, POST unlock rate limit, URI plus-percent safety, streaming non-overwrite upload`() {
        val rootDir = tempFolder.newFolder("wifi_root")
        val plusPercentFile = File(rootDir, "Báo cáo + 100% xong.txt").apply {
            writeText("vietnamese + plus % content")
        }

        // #8: Blank PIN auto-generates 6-digit PIN
        val defaultServer = WifiTransferServer()
        try {
            defaultServer.start(rootDirPath = rootDir.absolutePath, portHttp = 0, portFtp = 0, pinCode = "")
            val status = defaultServer.status.value
            assertTrue(status.isRunning)
            assertTrue(status.pinRequired.matches(Regex("^\\d{6}$")))
        } finally {
            defaultServer.stop()
        }

        val server = WifiTransferServer(authLockoutMs = 30_000L, maxAuthFailures = 5)
        try {
            server.start(rootDirPath = rootDir.absolutePath, portHttp = 0, portFtp = 0, pinCode = "246810")
            val st = server.status.value
            val base = "http://127.0.0.1:${st.portHttp}"

            // #26: Abrupt client disconnect must not crash server
            Socket("127.0.0.1", st.portHttp).use { it.getOutputStream().write("GET /".toByteArray()) }

            // #9: GET ?pin= does NOT unlock; returns 401
            val getPinConn = (URL("$base/?pin=246810").openConnection() as HttpURLConnection)
            assertEquals(401, getPinConn.responseCode)
            getPinConn.disconnect()

            // #10: Authenticated download preserves '+' and '%'
            val encodedName = URLEncoder.encode("/Báo cáo + 100% xong.txt", "UTF-8")
            val dlConn = (URL("$base/?download=$encodedName").openConnection() as HttpURLConnection).apply {
                setRequestProperty("X-Nexo-Pin", "246810")
            }
            assertEquals(200, dlConn.responseCode)
            assertEquals("vietnamese + plus % content", dlConn.inputStream.bufferedReader().readText())
            dlConn.disconnect()

            // #11 & #12: Streaming multipart upload creates file without overwriting existing
            val existingUpload = File(rootDir, "upload.txt").apply { writeText("ORIGINAL_UPLOAD") }
            val boundary = "NexoBoundary777"
            val multipartBody = buildString {
                append("--$boundary\r\n")
                append("Content-Disposition: form-data; name=\"file\"; filename=\"../../upload.txt\"\r\n")
                append("Content-Type: text/plain\r\n\r\n")
                append("STREAMED_NEW_UPLOAD")
                append("\r\n--$boundary--\r\n")
            }.toByteArray(Charsets.UTF_8)

            val upConn = (URL("$base/upload?dir=/").openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                requestMethod = "POST"
                doOutput = true
                setRequestProperty("X-Nexo-Pin", "246810")
                setRequestProperty("Content-Type", "multipart/form-data; boundary=$boundary")
                setFixedLengthStreamingMode(multipartBody.size)
                outputStream.use { it.write(multipartBody) }
            }
            assertEquals(303, upConn.responseCode)
            upConn.disconnect()

            assertEquals("ORIGINAL_UPLOAD", existingUpload.readText())
            val renamedUpload = File(rootDir, "upload (1).txt")
            assertTrue(renamedUpload.exists())
            assertEquals("STREAMED_NEW_UPLOAD", renamedUpload.readText())

            // #9: Valid POST /unlock sets HttpOnly cookie and clears failure counter
            val unlockOk = (URL("$base/unlock").openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                requestMethod = "POST"
                doOutput = true
                setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
                outputStream.use { it.write("pin=246810".toByteArray()) }
            }
            assertEquals(303, unlockOk.responseCode)
            assertTrue(unlockOk.getHeaderField("Set-Cookie").orEmpty().contains("nexo_pin=246810"))
            unlockOk.disconnect()

            // Rate limit on 5 failed POST /unlock attempts -> 5th returns 429
            repeat(4) {
                val bad = (URL("$base/unlock").openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    doOutput = true
                    outputStream.use { it.write("pin=000000".toByteArray()) }
                }
                assertEquals(401, bad.responseCode)
                bad.disconnect()
            }
            val fifth = (URL("$base/unlock").openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                doOutput = true
                outputStream.use { it.write("pin=000000".toByteArray()) }
            }
            assertEquals(429, fifth.responseCode)
            fifth.disconnect()

            // FTP also shares per-IP rate limit and literal filename safety
            Socket("127.0.0.1", st.portFtp).use { sock ->
                val r = BufferedReader(InputStreamReader(sock.getInputStream()))
                val w = PrintWriter(OutputStreamWriter(sock.getOutputStream()), true)
                assertTrue(r.readLine().orEmpty().startsWith("220"))
                w.print("PASS 246810\r\n"); w.flush()
                assertTrue(r.readLine().orEmpty().contains("Locked"))
            }
            assertTrue(plusPercentFile.exists())
        } finally {
            server.stop()
        }
    }

    @Test
    fun `WebServerEngine rejects oversized Content-Length with 413 without allocating payload buffer`() = runBlocking {
        val context: Context = RuntimeEnvironment.getApplication()
        val siteDir = tempFolder.newFolder("web_oversized")
        File(siteDir, "index.html").writeText("<h1>OK</h1>")

        val engine = WebServerEngine(context)
        val profile = WebsiteProfile(
            id = "size_guard",
            name = "Size Guard",
            rootPath = siteDir.absolutePath,
            mode = WebHostingMode.STATIC,
            port = 0,
        )
        val status = engine.start(profile).getOrThrow()
        try {
            Socket("127.0.0.1", status.port).use { sock ->
                sock.soTimeout = 5_000
                val out = sock.getOutputStream()
                val req = "POST /index.html HTTP/1.1\r\nHost: 127.0.0.1\r\nContent-Length: 536870912\r\nConnection: close\r\n\r\n"
                out.write(req.toByteArray(Charsets.ISO_8859_1))
                out.flush()
                val respLine = BufferedReader(InputStreamReader(sock.getInputStream())).readLine().orEmpty()
                assertTrue("Expected 413, got: $respLine", respLine.contains("413"))
            }
        } finally {
            engine.stop()
        }
    }

    @Test
    fun `PhpCgiExecutor readStreamBounded caps oversized stdout streams cleanly`() {
        val context: Context = RuntimeEnvironment.getApplication()
        val executor = PhpCgiExecutor(context)
        val oversized = ByteArray(100_000) { 'A'.code.toByte() }
        val bounded = executor.readStreamBounded(ByteArrayInputStream(oversized), maxBytes = 4096)
        assertEquals(4096, bounded.size)
    }
}
