package com.nexo.filemanager.fileaccess

import com.nexo.filemanager.core.fs.FileRef
import com.nexo.filemanager.core.fs.FsCapability
import com.nexo.filemanager.fileaccess.fs.FileSystemRouter
import com.nexo.filemanager.fileaccess.fs.LocalNativeFs
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class FileSystemContractTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `LocalNativeFs and FileSystemRouter handle full lifecycle and stream copy`() = runBlocking {
        val localFs = LocalNativeFs()
        val router = FileSystemRouter(listOf(localFs))
        assertTrue(FsCapability.READ in localFs.capabilities)
        assertTrue(FsCapability.WRITE in localFs.capabilities)

        val workDir = File(tempFolder.root, "workspace")
        val dirRef = FileRef.fromPathOrUri(workDir.absolutePath)
        assertTrue(localFs.mkdir(dirRef))
        assertTrue(workDir.exists())

        val srcRef = FileRef.fromPathOrUri(File(workDir, "alpha.txt").absolutePath)
        localFs.openWrite(srcRef).use { out ->
            out.write("NexoFM Unified FS".toByteArray(Charsets.UTF_8))
        }

        val stat = router.stat(srcRef)
        assertNotNull(stat)
        assertEquals("alpha.txt", stat?.name)

        val dstRef = FileRef.fromPathOrUri(File(workDir, "beta.txt").absolutePath)
        val copied = router.copyStream(srcRef, dstRef)
        assertEquals("NexoFM Unified FS".length.toLong(), copied)

        val listed = router.listAll(dirRef, showHidden = true).map { it.name }.sorted()
        assertEquals(listOf("alpha.txt", "beta.txt"), listed)

        val renamedRef = FileRef.fromPathOrUri(File(workDir, "gamma.txt").absolutePath)
        assertTrue(localFs.rename(dstRef, renamedRef))
        assertNull(router.stat(dstRef))
        assertNotNull(router.stat(renamedRef))

        assertTrue(localFs.delete(srcRef))
        assertNull(router.stat(srcRef))
    }
}
