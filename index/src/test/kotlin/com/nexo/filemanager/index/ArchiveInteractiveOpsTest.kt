package com.nexo.filemanager.index

import android.content.Context
import com.nexo.filemanager.fileaccess.ArchiveManager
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
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ArchiveInteractiveOpsTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `interactive ZIP add, copy inside, move inside, extract selected, move out, and delete work reliably`() = runBlocking {
        val context: Context = RuntimeEnvironment.getApplication()
        val archiveManager = ArchiveManager(context)

        val srcDir = tempFolder.newFolder("zip_src")
        val f1 = File(srcDir, "alpha.txt").apply { writeText("alpha payload") }
        val f2 = File(srcDir, "beta.txt").apply { writeText("beta payload") }
        val extra = File(srcDir, "gamma.txt").apply { writeText("gamma payload") }

        val zipFile = File(tempFolder.root, "bundle.zip")
        archiveManager.compressFiles(
            sources = listOf(f1.absolutePath, f2.absolutePath),
            destArchivePath = zipFile.absolutePath,
            format = "ZIP",
        )

        var entries = archiveManager.listArchiveEntries(zipFile.absolutePath)
        assertTrue(entries.any { it.path == "alpha.txt" })
        assertTrue(entries.any { it.path == "beta.txt" })

        // Add gamma.txt into docs/ inside ZIP
        archiveManager.addFilesToZip(
            archivePath = zipFile.absolutePath,
            sourcePaths = listOf(extra.absolutePath),
            targetFolderInZip = "docs",
        )
        entries = archiveManager.listArchiveEntries(zipFile.absolutePath)
        assertTrue(entries.any { it.path == "docs/gamma.txt" })

        // Copy alpha.txt inside ZIP into backup/
        archiveManager.copyOrMoveZipEntriesInside(
            archivePath = zipFile.absolutePath,
            selectedEntryPaths = listOf("alpha.txt"),
            sourceParentSubPath = "",
            targetFolderInZip = "backup",
            isMove = false,
        )
        entries = archiveManager.listArchiveEntries(zipFile.absolutePath)
        assertTrue(entries.any { it.path == "alpha.txt" })
        assertTrue(entries.any { it.path == "backup/alpha.txt" })

        // Move docs/gamma.txt inside ZIP into archive/
        archiveManager.copyOrMoveZipEntriesInside(
            archivePath = zipFile.absolutePath,
            selectedEntryPaths = listOf("docs/gamma.txt"),
            sourceParentSubPath = "docs",
            targetFolderInZip = "archive",
            isMove = true,
        )
        entries = archiveManager.listArchiveEntries(zipFile.absolutePath)
        assertFalse(entries.any { it.path == "docs/gamma.txt" })
        assertTrue(entries.any { it.path == "archive/gamma.txt" })

        // Extract selected with Move Out (removeFromZipAfterExtract = true)
        val outDir = tempFolder.newFolder("zip_out")
        val extracted = archiveManager.extractSelectedEntries(
            archivePath = zipFile.absolutePath,
            selectedEntryPaths = listOf("backup/alpha.txt"),
            destDirPath = outDir.absolutePath,
            stripPrefix = "backup",
            removeFromZipAfterExtract = true,
        )
        assertEquals(1, extracted.size)
        val extractedFile = File(outDir, "alpha.txt")
        assertTrue(extractedFile.exists())
        assertEquals("alpha payload", extractedFile.readText())
        entries = archiveManager.listArchiveEntries(zipFile.absolutePath)
        assertFalse(entries.any { it.path == "backup/alpha.txt" })

        // Delete beta.txt from ZIP
        archiveManager.deleteZipEntries(
            archivePath = zipFile.absolutePath,
            entryPaths = listOf("beta.txt"),
        )
        entries = archiveManager.listArchiveEntries(zipFile.absolutePath)
        assertFalse(entries.any { it.path == "beta.txt" })
        assertTrue(entries.any { it.path == "alpha.txt" })
        assertTrue(entries.any { it.path == "archive/gamma.txt" })
    }
}
