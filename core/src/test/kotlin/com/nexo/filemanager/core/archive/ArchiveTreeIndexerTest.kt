package com.nexo.filemanager.core.archive

import com.nexo.filemanager.core.model.ArchiveEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ArchiveTreeIndexerTest {

    @Test
    fun `builds sorted folder buckets and skips traversal entries`() {
        val entries = listOf(
            ArchiveEntry(name = "b.txt", path = "docs/b.txt", sizeBytes = 2048L, isDirectory = false),
            ArchiveEntry(name = "a.txt", path = "docs/a.txt", sizeBytes = 512L, isDirectory = false),
            ArchiveEntry(name = "readme.md", path = "readme.md", sizeBytes = 1024L, isDirectory = false),
            ArchiveEntry(name = "evil.sh", path = "../../etc/passwd", sizeBytes = 100L, isDirectory = false),
            ArchiveEntry(name = "sub", path = "docs\\nested\\", sizeBytes = 0L, isDirectory = true),
        )

        val listing = ArchiveTreeIndexer.build("/tmp/test.zip", entries)
        val rootChildren = listing.childrenOf("")
        assertEquals(2, rootChildren.size)
        assertTrue(rootChildren[0].isDirectory)
        assertEquals("docs", rootChildren[0].name)
        assertFalse(rootChildren[1].isDirectory)
        assertEquals("readme.md", rootChildren[1].name)
        assertEquals("1.0 KB", rootChildren[1].sizeLabel)

        val docsChildren = listing.childrenOf("docs")
        assertEquals(listOf("nested", "a.txt", "b.txt"), docsChildren.map { it.name })
        assertEquals("512 B", docsChildren[1].sizeLabel)
        assertEquals("2.0 KB", docsChildren[2].sizeLabel)

        assertEquals(listOf("docs", "docs/nested"), listing.allFolders)
        assertFalse(listing.allFolders.any { it.contains("..") })
    }
}
