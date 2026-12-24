package com.nexo.filemanager.nativecore

import com.nexo.filemanager.core.format.NaturalOrderComparator
import com.nexo.filemanager.core.search.SearchQueryParser
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale

class NativeCoreContractTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @After
    fun tearDown() {
        NativeCore.allowFallbackInDebugOverride = null
    }

    @Test
    fun `xxh64 matches standard seed-0 vectors and stays consistent with hashBatch`() = runBlocking {
        val emptyFile = tempFolder.newFile("empty.bin")
        val abcFile = tempFolder.newFile("abc.txt").apply { writeText("abc", Charsets.UTF_8) }
        val seqFile = tempFolder.newFile("seq.bin").apply { writeBytes(ByteArray(100) { it.toByte() }) }
        val bigFile = tempFolder.newFile("big.bin").apply { writeBytes(ByteArray(4096) { (it * 31).toByte() }) }
        val extraFile = tempFolder.newFile("extra.txt").apply { writeText("nexo-hash-batch") }

        assertEquals(-1205034819632174695L, NativeCore.fastHash64(emptyFile.absolutePath, maxBytes = -1L))
        assertEquals(4952883123889572249L, NativeCore.fastHash64(abcFile.absolutePath, maxBytes = -1L))
        assertEquals(7692681977284421015L, NativeCore.fastHash64(seqFile.absolutePath, maxBytes = -1L))
        assertEquals(3803688792395291579L, NativeCore.headTailHash64(emptyFile.absolutePath, sampleBytes = 16 * 1024L))

        val paths = listOf(
            emptyFile.absolutePath,
            abcFile.absolutePath,
            seqFile.absolutePath,
            bigFile.absolutePath,
            extraFile.absolutePath,
            File(tempFolder.root, "missing.bin").absolutePath,
        )

        val expectedFull = paths.map { NativeCore.fastHash64(it, maxBytes = -1L) }.toLongArray()
        val actualFull = NativeCore.hashBatch(paths, mode = NativeCore.HASH_MODE_FULL, param = -1L, workerThreads = 4)
        assertArrayEquals(expectedFull, actualFull)
        assertEquals(0L, actualFull.last())

        val expectedHeadTail = paths.map { NativeCore.headTailHash64(it, sampleBytes = 1024L) }.toLongArray()
        val actualHeadTail = NativeCore.hashBatch(paths, mode = NativeCore.HASH_MODE_HEAD_TAIL, param = 1024L, workerThreads = 4)
        assertArrayEquals(expectedHeadTail, actualHeadTail)
        assertEquals(0L, actualHeadTail.last())
    }

    @Test
    fun `fuzzyScoreBatch aligns with SearchQueryParser including Unicode and empty inputs`() {
        val names = listOf(
            "",
            "Báo_Cáo_Tài_Chính_2026.pdf",
            "report_final.docx",
            "unrelated.bin",
            "CamelCaseReport.kt",
        )
        val terms = listOf("báo", "cáo")
        val scores = NativeCore.fuzzyScoreBatch(names, terms)
        assertEquals(names.size, scores.size)
        for (i in names.indices) {
            val expected = SearchQueryParser.fuzzySubsequenceScoreLowered(
                names[i],
                names[i].lowercase(Locale.ROOT),
                terms,
            ) ?: Int.MIN_VALUE
            assertEquals("Mismatch at index $i (${names[i]})", expected, scores[i])
        }

        val allEmptyScores = NativeCore.fuzzyScoreBatch(listOf("", ""), listOf("a"))
        assertArrayEquals(intArrayOf(Int.MIN_VALUE, Int.MIN_VALUE), allEmptyScores)
    }

    @Test
    fun `when fallback is disallowed and native library is absent every method throws UnsatisfiedLinkError`(): Unit = runBlocking {
        assertFalse("Expected JVM unit tests to run without libnexo_native.so", NativeCore.isNativeLoaded)
        NativeCore.allowFallbackInDebugOverride = false
        assertFalse(NativeCore.isFallbackAllowed())

        val dir = tempFolder.newFolder("strict")
        val file = File(dir, "sample.txt").apply { writeText("hello") }
        val channel = Channel<List<ScannedTreeDirBlock>>(capacity = 4)

        assertThrowsLinkError("scanDirectory") {
            NativeCore.scanDirectory(dir.absolutePath)
        }
        assertThrowsLinkError("scanTreeToChannel") {
            runBlocking {
                NativeCore.scanTreeToChannel(
                    rootPath = dir.absolutePath,
                    includeHidden = true,
                    skipAndroidDir = true,
                    excludedPrefixes = emptyList(),
                    knownDirMtimes = emptyMap(),
                    outChannel = channel,
                )
            }
        }
        assertThrowsLinkError("fastHash64") {
            NativeCore.fastHash64(file.absolutePath)
        }
        assertThrowsLinkError("headTailHash64") {
            NativeCore.headTailHash64(file.absolutePath)
        }
        assertThrowsLinkError("hashBatch") {
            runBlocking {
                NativeCore.hashBatch(listOf(file.absolutePath))
            }
        }
        assertThrowsLinkError("fuzzyScoreBatch") {
            NativeCore.fuzzyScoreBatch(listOf("sample.txt"), listOf("sam"))
        }
        assertThrowsLinkError("isLikelyBinary") {
            NativeCore.isLikelyBinary(file.absolutePath)
        }
        assertThrowsLinkError("computeRecursiveStats") {
            NativeCore.computeRecursiveStats(dir.absolutePath)
        }
        assertThrowsLinkError("getPosixMode") {
            NativeCore.getPosixMode(file.absolutePath)
        }
        assertThrowsLinkError("computeSelectionStats") {
            runBlocking {
                NativeCore.computeSelectionStats(listOf(dir.absolutePath, file.absolutePath))
            }
        }
        assertThrowsLinkError("naturalSortIndices") {
            NativeCore.naturalSortIndices(listOf("a.txt", "b.txt"), booleanArrayOf(false, false))
        }
        channel.close()
    }

    @Test
    fun `naturalSortIndices orders folders first and matches NaturalOrderComparator`() {
        val names = listOf("img10.png", "img2.png", "Docs", "Báo_01.pdf", "alpha")
        val isDirs = booleanArrayOf(false, false, true, false, true)
        val sortedAsc = NativeCore.naturalSortIndices(names, isDirs, foldersFirst = true, ascending = true)
            .map { names[it] }
        assertEquals(listOf("alpha", "Docs", "Báo_01.pdf", "img2.png", "img10.png"), sortedAsc)

        val sortedDesc = NativeCore.naturalSortIndices(names, isDirs, foldersFirst = true, ascending = false)
            .map { names[it] }
        assertEquals(listOf("Docs", "alpha", "img10.png", "img2.png", "Báo_01.pdf"), sortedDesc)
    }

    @Test
    fun `computeSelectionStats aggregates multiple selected roots`() = runBlocking {
        val folder = tempFolder.newFolder("batch_stats")
        File(folder, "a.bin").writeBytes(ByteArray(120))
        File(folder, ".hidden").writeBytes(ByteArray(40))
        val standalone = tempFolder.newFile("single.bin").apply { writeBytes(ByteArray(80)) }

        val stats = NativeCore.computeSelectionStats(
            paths = listOf(folder.absolutePath, standalone.absolutePath),
            includeHidden = false,
        )
        assertEquals(200L, stats.totalBytes)
        assertEquals(2L, stats.fileCount)
        assertEquals(1L, stats.dirCount)
    }

    @Test
    fun `decodeBufferInto aggregates multi-chunk streams beyond 4 MB without truncation`() {
        val totalEntries = 125_000
        val chunkBuffer = ByteBuffer.allocateDirect(512 * 1024).order(ByteOrder.LITTLE_ENDIAN)
        val out = ArrayList<ScannedNativeEntry>()

        var nextIndex = 0
        var chunkCount = 0
        var totalSerializedBytes = 0L

        while (nextIndex < totalEntries) {
            chunkBuffer.clear()
            chunkBuffer.putInt(0) // placeholder for count
            var entriesInChunk = 0
            while (nextIndex < totalEntries) {
                val nameBytes = "entry_${nextIndex}_alpha_item.dat".toByteArray(Charsets.UTF_8)
                val recordBytes = 19 + nameBytes.size
                if (chunkBuffer.remaining() < recordBytes) break

                val isDir = nextIndex % 10 == 0
                val isHidden = nextIndex % 7 == 0
                var flags = 0x04 // hasStat
                if (isDir) flags = flags or 0x01
                if (isHidden) flags = flags or 0x02

                chunkBuffer.put(flags.toByte())
                chunkBuffer.putLong(if (isDir) 0L else nextIndex.toLong() * 32L)
                chunkBuffer.putLong(1_700_000_000_000L + nextIndex)
                chunkBuffer.putShort(nameBytes.size.toShort())
                chunkBuffer.put(nameBytes)

                entriesInChunk++
                nextIndex++
                totalSerializedBytes += recordBytes
            }
            chunkBuffer.putInt(0, entriesInChunk)
            NativeCore.decodeBufferInto(chunkBuffer, entriesInChunk, out)
            chunkCount++
        }

        assertTrue("Expected payload > 4 MB, got $totalSerializedBytes", totalSerializedBytes > 4L * 1024 * 1024)
        assertTrue("Expected multiple chunks, got $chunkCount", chunkCount >= 8)
        assertEquals(totalEntries, out.size)
        assertEquals("entry_0_alpha_item.dat", out.first().name)
        assertTrue(out.first().isDirectory)
        assertTrue(out.first().isHidden)
        assertEquals("entry_124999_alpha_item.dat", out.last().name)
        assertFalse(out.last().isDirectory)
        assertEquals(124_999L * 32L, out.last().sizeBytes)
    }

    @Test
    fun `scanDirectory handles hidden filter and missing folder safely`() {
        val dir = tempFolder.newFolder("scan_dir_contract")
        File(dir, "visible.txt").writeText("v")
        File(dir, ".secret.txt").writeText("s")
        File(dir, "sub").mkdir()

        val visibleOnly = NativeCore.scanDirectory(dir.absolutePath, includeHidden = false)
            .map { it.name }
            .sorted()
        assertEquals(listOf("sub", "visible.txt"), visibleOnly)

        val withHidden = NativeCore.scanDirectory(dir.absolutePath, includeHidden = true)
            .map { it.name }
            .sorted()
        assertEquals(listOf(".secret.txt", "sub", "visible.txt"), withHidden)

        val missing = NativeCore.scanDirectory(File(tempFolder.root, "does_not_exist").absolutePath)
        assertTrue(missing.isEmpty())
    }

    private fun assertThrowsLinkError(label: String, block: () -> Unit) {
        try {
            block()
            fail("Expected UnsatisfiedLinkError for $label when fallback is disabled")
        } catch (e: UnsatisfiedLinkError) {
            assertTrue(
                "Error message should mention libnexo_native.so for $label: ${e.message}",
                e.message?.contains("libnexo_native.so") == true,
            )
        }
    }
}
