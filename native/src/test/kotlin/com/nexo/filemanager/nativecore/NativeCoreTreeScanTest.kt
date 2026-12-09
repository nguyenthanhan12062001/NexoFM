package com.nexo.filemanager.nativecore

import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

class NativeCoreTreeScanTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `scanTreeToChannel skips Android subtree, excluded paths, and unchanged regular files while recursing subdirs`() = runBlocking {
        val root = tempFolder.newFolder("storage")
        val docs = File(root, "Documents").apply { mkdirs() }
        val nested = File(docs, "Sub").apply { mkdirs() }
        val androidDir = File(root, "Android").apply { mkdirs() }
        val excludedDir = File(root, "PrivateCache").apply { mkdirs() }

        File(docs, "unchanged.txt").writeText("keep")
        File(nested, "fresh.pdf").writeText("pdf-data")
        File(androidDir, "ignored_inside.bin").writeText("hidden")
        File(excludedDir, "skip.log").writeText("ignored")

        val docsMtime = docs.lastModified()
        val channel = Channel<List<ScannedTreeDirBlock>>(capacity = 8)
        val collected = mutableListOf<ScannedTreeDirBlock>()

        val consumer = launch {
            for (blocks in channel) {
                collected.addAll(blocks)
            }
        }

        NativeCore.scanTreeToChannel(
            rootPath = root.absolutePath,
            includeHidden = true,
            skipAndroidDir = true,
            excludedPrefixes = listOf(excludedDir.absolutePath),
            knownDirMtimes = mapOf(docs.absolutePath to docsMtime),
            outChannel = channel,
            workerThreads = 2,
        )
        channel.close()
        consumer.join()

        val allPaths = collected.flatMap { block ->
            block.entries.map { "${block.parentPath}/${it.name}" }
        }.toSet()

        // Android directory entry itself exists under root, but its children must not be crawled
        assertTrue("${root.absolutePath}/Android" in allPaths)
        assertFalse(allPaths.any { it.contains("ignored_inside.bin") })

        // Excluded prefix must not be crawled
        assertFalse(allPaths.any { it.contains("skip.log") })

        // Unchanged Documents folder skips regular file emission, while still recursing into nested Sub!
        assertFalse("${docs.absolutePath}/unchanged.txt" in allPaths)
        assertTrue("${nested.absolutePath}/fresh.pdf" in allPaths)
    }

    @Test
    fun `decodeTreeChunk decodes multi-dir binary layout accurately`() {
        val buf = ByteBuffer.allocateDirect(4096).order(ByteOrder.LITTLE_ENDIAN)
        val parent = "/storage/emulated/0/Downloads"
        val parentBytes = parent.toByteArray(Charsets.UTF_8)
        val fileName = "report_2026.pdf"
        val nameBytes = fileName.toByteArray(Charsets.UTF_8)

        buf.putInt(1) // dir_block_count
        buf.putShort(parentBytes.size.toShort())
        buf.put(parentBytes)
        buf.putLong(1765000000000L) // dirMtime
        buf.put(0x03.toByte()) // rescanned | completeSingleChunk
        buf.putInt(1) // entryCount

        buf.put(0x04.toByte()) // regular file with stat
        buf.putLong(4096L)
        buf.putLong(1765000001000L)
        buf.putShort(nameBytes.size.toShort())
        buf.put(nameBytes)

        val blocks = NativeCore.decodeTreeChunk(buf)
        assertEquals(1, blocks.size)
        assertEquals(parent, blocks[0].parentPath)
        assertEquals(1765000000000L, blocks[0].dirMtimeMillis)
        assertTrue(blocks[0].isCompleteSingleChunk)
        assertEquals(1, blocks[0].entries.size)
        assertEquals(fileName, blocks[0].entries[0].name)
        assertEquals(4096L, blocks[0].entries[0].sizeBytes)
        assertFalse(blocks[0].entries[0].isDirectory)
    }
}
