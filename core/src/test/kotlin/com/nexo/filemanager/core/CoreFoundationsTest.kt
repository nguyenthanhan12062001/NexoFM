package com.nexo.filemanager.core

import com.nexo.filemanager.core.coroutines.DefaultDispatcherProvider
import com.nexo.filemanager.core.format.NaturalOrderComparator
import com.nexo.filemanager.core.fs.FileRef
import com.nexo.filemanager.core.result.NexoError
import com.nexo.filemanager.core.result.NexoOutcome
import com.nexo.filemanager.core.result.runSuspendCatching
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CoreFoundationsTest {

    @Test
    fun `natural order comparator sorts numbers naturally`() {
        val input = listOf("item10.txt", "item2.txt", "item1.txt", "item02.txt", "alpha.txt")
        val sorted = input.sortedWith(NaturalOrderComparator)
        assertEquals(
            listOf("alpha.txt", "item1.txt", "item2.txt", "item02.txt", "item10.txt"),
            sorted,
        )
    }

    @Test
    fun `runSuspendCatching maps exceptions to NexoError and never swallows CancellationException`() {
        val ok = runSuspendCatching { 42 }
        assertEquals(42, ok.getOrNull())

        val failed = runSuspendCatching(
            mapError = { NexoError.NotFound(target = "/tmp/x", message = it.message ?: "") },
        ) {
            error("missing")
        }
        assertTrue(failed is NexoOutcome.Failure)
        assertTrue(failed.errorOrNull() is NexoError.NotFound)

        var caughtCancel = false
        try {
            runSuspendCatching { throw CancellationException("cancelled") }
        } catch (_: CancellationException) {
            caughtCancel = true
        }
        assertTrue(caughtCancel)
    }

    @Test
    fun `FileRef resolves scheme and rawPath cleanly`() {
        val local = FileRef.fromPathOrUri("/storage/emulated/0/Download")
        assertEquals(FileRef.SCHEME_FILE, local.scheme)
        assertEquals("/storage/emulated/0/Download", local.rawPath)

        val saf = FileRef.fromPathOrUri("content://com.android.externalstorage/tree/primary")
        assertEquals(FileRef.SCHEME_CONTENT, saf.scheme)
        assertTrue(saf.isContentUri)

        val archive = FileRef.archiveEntry("/sdcard/a.zip", "docs/readme.md")
        assertEquals(FileRef.SCHEME_ARCHIVE, archive.scheme)
        assertTrue(archive.isArchiveRef)
        assertEquals("archive:///sdcard/a.zip!/docs/readme.md", archive.uri)

        val smb = FileRef.fromPathOrUri("smb://192.168.1.10/share")
        assertTrue(smb.isLanRef)
    }

    @Test
    fun `DefaultDispatcherProvider exposes standard dispatchers`() {
        val provider = DefaultDispatcherProvider()
        assertEquals(Dispatchers.IO, provider.io)
        assertEquals(Dispatchers.Default, provider.default)
    }
}
