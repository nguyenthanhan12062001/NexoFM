package com.nexo.filemanager.nativecore

import com.nexo.filemanager.core.format.NaturalOrderComparator
import com.nexo.filemanager.core.search.SearchQueryParser
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File
import java.io.FileInputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale
import java.util.concurrent.atomic.AtomicInteger

data class ScannedNativeEntry(
    val name: String,
    val isDirectory: Boolean,
    val isHidden: Boolean,
    val hasStat: Boolean,
    val sizeBytes: Long,
    val modifiedAtMillis: Long,
)

data class ScannedTreeDirBlock(
    val parentPath: String,
    val dirMtimeMillis: Long,
    val isCompleteSingleChunk: Boolean,
    val entries: List<ScannedNativeEntry>,
)

data class RecursiveStats(
    val totalBytes: Long,
    val fileCount: Long,
    val dirCount: Long,
)

/**
 * JNI bridge to the C++ native core (`libnexo_native.so`).
 *
 * Release builds (`BuildConfig.DEBUG == false`) strictly require the native library
 * and fail fast with [UnsatisfiedLinkError] instead of falling back to Kotlin/JVM.
 * Fallback to Kotlin/JVM is allowed only in debug/unit-test builds.
 */
object NativeCore {
    private const val DEFAULT_BUFFER_BYTES = 512 * 1024
    private const val MAX_SINGLE_DIR_BUFFER_BYTES = 64 * 1024 * 1024
    private const val IO_HASH_BUFFER_BYTES = 256 * 1024

    const val HASH_MODE_FULL = 0
    const val HASH_MODE_HEAD_TAIL = 1

    @Volatile
    var isNativeLoaded: Boolean = false
        private set

    @Volatile
    private var nativeLoadError: Throwable? = null

    /**
     * Test-only hook to exercise release fail-fast behavior from debug unit tests.
     * Ignored unconditionally when [BuildConfig.DEBUG] is false.
     */
    @Volatile
    internal var allowFallbackInDebugOverride: Boolean? = null

    internal fun isFallbackAllowed(): Boolean =
        BuildConfig.DEBUG && (allowFallbackInDebugOverride ?: true)

    private fun throwNativeUnavailable(
        operation: String,
        cause: Throwable? = nativeLoadError,
    ): Nothing {
        val error = UnsatisfiedLinkError(
            "Native library libnexo_native.so is required in release builds for $operation"
        )
        if (cause != null) {
            error.initCause(cause)
        }
        throw error
    }

    private val threadLocalBuffer: ThreadLocal<ByteBuffer> = ThreadLocal.withInitial {
        ByteBuffer.allocateDirect(DEFAULT_BUFFER_BYTES).order(ByteOrder.LITTLE_ENDIAN)
    }

    init {
        isNativeLoaded = try {
            System.loadLibrary("nexo_native")
            nativeLoadError = null
            true
        } catch (t: Throwable) {
            nativeLoadError = t
            false
        }
    }

    private external fun nativeScanDirectoryToBuffer(
        path: String,
        includeHidden: Boolean,
        eagerStat: Boolean,
        directBuffer: ByteBuffer,
    ): Int

    private external fun nativeStartDirScan(
        path: String,
        includeHidden: Boolean,
        eagerStat: Boolean,
    ): Long

    private external fun nativePollDirScanChunk(
        handle: Long,
        directBuffer: ByteBuffer,
    ): Int

    private external fun nativeCloseDirScan(handle: Long)

    private external fun nativeStartTreeScan(
        rootPath: String,
        includeHidden: Boolean,
        skipAndroidDir: Boolean,
        excludedPrefixes: Array<String>,
        knownDirPaths: Array<String>,
        knownDirMtimes: LongArray,
        threadCount: Int,
    ): Long

    private external fun nativePollTreeChunk(
        handle: Long,
        directBuffer: ByteBuffer,
        waitMillis: Int,
    ): Int

    private external fun nativeCancelTreeScan(handle: Long)

    private external fun nativeCloseTreeScan(handle: Long)

    private external fun nativeFastHash64(path: String, maxBytes: Long): Long

    private external fun nativeHeadTailHash64(path: String, sampleBytes: Long): Long

    private external fun nativeHashBatch(
        paths: Array<String>,
        mode: Int,
        param: Long,
        threads: Int,
    ): LongArray

    private external fun nativeFuzzyScoreBatch(
        namesBuffer: ByteBuffer,
        offsets: IntArray,
        lengths: IntArray,
        lowerTerms: Array<String>,
        outScores: IntArray,
    ): Int

    private external fun nativeIsLikelyBinary(path: String, probeBytes: Int): Boolean

    private external fun nativeComputeRecursiveStats(path: String, includeHidden: Boolean): LongArray

    private external fun nativeGetPosixMode(path: String): Int

    private external fun nativeStartBatchStats(paths: Array<String>, includeHidden: Boolean): Long

    private external fun nativePollBatchStats(handle: Long, outStats: LongArray): Int

    private external fun nativeCancelBatchStats(handle: Long)

    private external fun nativeCloseBatchStats(handle: Long)

    private external fun nativeNaturalSortIndices(
        namesBuffer: ByteBuffer,
        offsets: IntArray,
        lengths: IntArray,
        isDirs: BooleanArray,
        foldersFirst: Boolean,
        ascending: Boolean,
        outIndices: IntArray,
    ): Int

    fun scanDirectory(
        dirPath: String,
        includeHidden: Boolean = false,
        eagerStat: Boolean = true,
        bufferCapacityBytes: Int = DEFAULT_BUFFER_BYTES,
    ): List<ScannedNativeEntry> {
        if (!isNativeLoaded) {
            if (!isFallbackAllowed()) throwNativeUnavailable("scanDirectory")
            return fallbackScanDirectory(dirPath, includeHidden)
        }
        val res = try {
            scanDirectoryStreamingNative(
                dirPath = dirPath,
                includeHidden = includeHidden,
                eagerStat = eagerStat,
                bufferCapacityBytes = bufferCapacityBytes,
            )
        } catch (_: UnsatisfiedLinkError) {
            // Backward compatibility if a prebuilt libnexo_native.so lacks nativeStartDirScan.
            try {
                legacyScanDirectorySingleShot(
                    dirPath = dirPath,
                    includeHidden = includeHidden,
                    eagerStat = eagerStat,
                    bufferCapacityBytes = bufferCapacityBytes,
                )
            } catch (legacyErr: Throwable) {
                if (!isFallbackAllowed()) throw legacyErr
                null
            }
        } catch (t: Throwable) {
            if (!isFallbackAllowed()) throw t
            null
        }
        return res ?: fallbackScanDirectory(dirPath, includeHidden)
    }

    private fun scanDirectoryStreamingNative(
        dirPath: String,
        includeHidden: Boolean,
        eagerStat: Boolean,
        bufferCapacityBytes: Int,
    ): List<ScannedNativeEntry>? {
        val handle = nativeStartDirScan(dirPath, includeHidden, eagerStat)
        if (handle == 0L) {
            return if (!isFallbackAllowed()) {
                emptyList() // opendir failed (missing/unreadable dir)
            } else {
                null
            }
        }
        var buffer = if (bufferCapacityBytes == DEFAULT_BUFFER_BYTES) {
            threadLocalBuffer.get()!!
        } else {
            ByteBuffer.allocateDirect(bufferCapacityBytes.coerceAtLeast(4096))
                .order(ByteOrder.LITTLE_ENDIAN)
        }
        val entries = ArrayList<ScannedNativeEntry>()
        try {
            while (true) {
                var count = nativePollDirScanChunk(handle, buffer)
                while (count == -100 && buffer.capacity() < MAX_SINGLE_DIR_BUFFER_BYTES) {
                    val nextCap = (buffer.capacity() * 2).coerceAtMost(MAX_SINGLE_DIR_BUFFER_BYTES)
                    buffer = ByteBuffer.allocateDirect(nextCap).order(ByteOrder.LITTLE_ENDIAN)
                    count = nativePollDirScanChunk(handle, buffer)
                }
                when {
                    count > 0 -> decodeBufferInto(buffer, count, entries)
                    count == 0 -> break
                    !isFallbackAllowed() -> throw IllegalStateException(
                        "nativePollDirScanChunk failed with code $count for $dirPath"
                    )
                    else -> return null
                }
            }
            return entries
        } finally {
            try {
                nativeCloseDirScan(handle)
            } catch (t: UnsatisfiedLinkError) {
                if (!isFallbackAllowed()) throw t
            }
        }
    }

    private fun legacyScanDirectorySingleShot(
        dirPath: String,
        includeHidden: Boolean,
        eagerStat: Boolean,
        bufferCapacityBytes: Int,
    ): List<ScannedNativeEntry>? {
        var buffer = if (bufferCapacityBytes == DEFAULT_BUFFER_BYTES) {
            threadLocalBuffer.get()!!
        } else {
            ByteBuffer.allocateDirect(bufferCapacityBytes.coerceAtLeast(4096))
                .order(ByteOrder.LITTLE_ENDIAN)
        }
        var count = nativeScanDirectoryToBuffer(dirPath, includeHidden, eagerStat, buffer)
        while (count == -100 && buffer.capacity() < MAX_SINGLE_DIR_BUFFER_BYTES) {
            val nextCap = (buffer.capacity() * 2).coerceAtMost(MAX_SINGLE_DIR_BUFFER_BYTES)
            buffer = ByteBuffer.allocateDirect(nextCap).order(ByteOrder.LITTLE_ENDIAN)
            count = nativeScanDirectoryToBuffer(dirPath, includeHidden, eagerStat, buffer)
        }
        return when {
            count >= 0 -> decodeBuffer(buffer, count)
            count == -4 && !isFallbackAllowed() -> emptyList() // opendir failed (missing/unreadable dir)
            !isFallbackAllowed() -> throw IllegalStateException(
                "nativeScanDirectoryToBuffer failed with code $count for $dirPath"
            )
            else -> null
        }
    }

    suspend fun scanTreeToChannel(
        rootPath: String,
        includeHidden: Boolean,
        skipAndroidDir: Boolean,
        excludedPrefixes: List<String>,
        knownDirMtimes: Map<String, Long>,
        outChannel: Channel<List<ScannedTreeDirBlock>>,
        onPauseCheck: suspend () -> Unit = {},
        workerThreads: Int = 0,
    ) {
        if (!isNativeLoaded) {
            if (!isFallbackAllowed()) throwNativeUnavailable("scanTreeToChannel")
            fallbackScanTreeToChannel(
                rootPath = rootPath,
                includeHidden = includeHidden,
                skipAndroidDir = skipAndroidDir,
                excludedPrefixes = excludedPrefixes,
                knownDirMtimes = knownDirMtimes,
                outChannel = outChannel,
                onPauseCheck = onPauseCheck,
                workerCount = if (workerThreads > 0) workerThreads else 4,
            )
            return
        }

        val success = try {
            val knownPaths = knownDirMtimes.keys.toTypedArray()
            val knownTimes = LongArray(knownPaths.size) { idx -> knownDirMtimes[knownPaths[idx]] ?: 0L }
            val handle = nativeStartTreeScan(
                rootPath = rootPath,
                includeHidden = includeHidden,
                skipAndroidDir = skipAndroidDir,
                excludedPrefixes = excludedPrefixes.toTypedArray(),
                knownDirPaths = knownPaths,
                knownDirMtimes = knownTimes,
                threadCount = workerThreads,
            )
            if (handle != 0L) {
                val buffer = ByteBuffer.allocateDirect(DEFAULT_BUFFER_BYTES).order(ByteOrder.LITTLE_ENDIAN)
                try {
                    while (true) {
                        onPauseCheck()
                        val res = nativePollTreeChunk(handle, buffer, 50)
                        when {
                            res > 0 -> {
                                val blocks = decodeTreeChunk(buffer)
                                if (blocks.isNotEmpty()) {
                                    outChannel.send(blocks)
                                }
                            }
                            res == -1 -> continue
                            res <= 0 -> break
                        }
                    }
                } finally {
                    try {
                        nativeCancelTreeScan(handle)
                        nativeCloseTreeScan(handle)
                    } catch (t: UnsatisfiedLinkError) {
                        if (!isFallbackAllowed()) throw t
                    }
                }
                true
            } else {
                if (!isFallbackAllowed()) {
                    throw IllegalStateException("nativeStartTreeScan returned null handle for $rootPath")
                }
                false
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            if (!isFallbackAllowed()) throw t
            false
        }
        if (success) return

        fallbackScanTreeToChannel(
            rootPath = rootPath,
            includeHidden = includeHidden,
            skipAndroidDir = skipAndroidDir,
            excludedPrefixes = excludedPrefixes,
            knownDirMtimes = knownDirMtimes,
            outChannel = outChannel,
            onPauseCheck = onPauseCheck,
            workerCount = if (workerThreads > 0) workerThreads else 4,
        )
    }

    fun fastHash64(filePath: String, maxBytes: Long = 256 * 1024L): Long {
        if (!isNativeLoaded) {
            if (!isFallbackAllowed()) throwNativeUnavailable("fastHash64")
            return fallbackXxh64(filePath, maxBytes)
        }
        return try {
            nativeFastHash64(filePath, maxBytes)
        } catch (t: Throwable) {
            if (!isFallbackAllowed()) throw t
            fallbackXxh64(filePath, maxBytes)
        }
    }

    fun headTailHash64(filePath: String, sampleBytes: Long = 16 * 1024L): Long {
        if (!isNativeLoaded) {
            if (!isFallbackAllowed()) throwNativeUnavailable("headTailHash64")
            return fallbackHeadTailXxh64(filePath, sampleBytes)
        }
        return try {
            nativeHeadTailHash64(filePath, sampleBytes)
        } catch (t: Throwable) {
            if (!isFallbackAllowed()) throw t
            fallbackHeadTailXxh64(filePath, sampleBytes)
        }
    }

    suspend fun hashBatch(
        paths: List<String>,
        mode: Int = HASH_MODE_FULL,
        param: Long = -1L,
        workerThreads: Int = 0,
    ): LongArray {
        if (paths.isEmpty()) return LongArray(0)
        if (!isNativeLoaded) {
            if (!isFallbackAllowed()) throwNativeUnavailable("hashBatch")
            return fallbackHashBatch(paths, mode, param, workerThreads)
        }
        val res = try {
            val nativeRes = nativeHashBatch(paths.toTypedArray(), mode, param, workerThreads)
            if (nativeRes.size == paths.size) {
                nativeRes
            } else if (!isFallbackAllowed()) {
                throw IllegalStateException(
                    "nativeHashBatch returned ${nativeRes.size} results for ${paths.size} paths"
                )
            } else {
                null
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            if (!isFallbackAllowed()) throw t
            null
        }
        return res ?: fallbackHashBatch(paths, mode, param, workerThreads)
    }

    fun fuzzyScoreBatch(
        names: List<String>,
        lowerTerms: List<String>,
        namesLowerHint: List<String>? = null,
    ): IntArray {
        val count = names.size
        if (count == 0) return IntArray(0)
        if (lowerTerms.isEmpty()) return IntArray(count) { Int.MIN_VALUE }

        if (!isNativeLoaded) {
            if (!isFallbackAllowed()) throwNativeUnavailable("fuzzyScoreBatch")
            return fallbackFuzzyScoreBatch(names, lowerTerms, namesLowerHint)
        }

        val nativeScores = try {
            var totalBytes = 0
            val utf8Names = ArrayList<ByteArray>(count)
            for (i in 0 until count) {
                val bytes = names[i].toByteArray(Charsets.UTF_8)
                utf8Names.add(bytes)
                totalBytes += bytes.size
            }
            if (totalBytes == 0) {
                IntArray(count) { Int.MIN_VALUE }
            } else {
                val buf = ByteBuffer.allocateDirect(totalBytes).order(ByteOrder.LITTLE_ENDIAN)
                val offsets = IntArray(count)
                val lengths = IntArray(count)
                var cursor = 0
                for (i in 0 until count) {
                    val b = utf8Names[i]
                    offsets[i] = cursor
                    lengths[i] = b.size
                    buf.put(b)
                    cursor += b.size
                }
                buf.rewind()
                val out = IntArray(count) { Int.MIN_VALUE }
                val rc = nativeFuzzyScoreBatch(buf, offsets, lengths, lowerTerms.toTypedArray(), out)
                when {
                    rc >= 0 -> out
                    !isFallbackAllowed() -> throw IllegalStateException(
                        "nativeFuzzyScoreBatch failed with code $rc"
                    )
                    else -> null
                }
            }
        } catch (t: Throwable) {
            if (!isFallbackAllowed()) throw t
            null
        }
        return nativeScores ?: fallbackFuzzyScoreBatch(names, lowerTerms, namesLowerHint)
    }

    private fun fallbackFuzzyScoreBatch(
        names: List<String>,
        lowerTerms: List<String>,
        namesLowerHint: List<String>?,
    ): IntArray = IntArray(names.size) { idx ->
        val name = names[idx]
        val lower = if (namesLowerHint != null && idx < namesLowerHint.size) {
            namesLowerHint[idx]
        } else {
            name.lowercase(Locale.ROOT)
        }
        SearchQueryParser.fuzzySubsequenceScoreLowered(name, lower, lowerTerms) ?: Int.MIN_VALUE
    }

    fun isLikelyBinary(filePath: String, probeBytes: Int = 8192): Boolean {
        if (!isNativeLoaded) {
            if (!isFallbackAllowed()) throwNativeUnavailable("isLikelyBinary")
            return fallbackIsLikelyBinary(filePath, probeBytes)
        }
        return try {
            nativeIsLikelyBinary(filePath, probeBytes)
        } catch (t: Throwable) {
            if (!isFallbackAllowed()) throw t
            fallbackIsLikelyBinary(filePath, probeBytes)
        }
    }

    fun computeRecursiveStats(rootPath: String, includeHidden: Boolean = true): RecursiveStats {
        if (!isNativeLoaded) {
            if (!isFallbackAllowed()) throwNativeUnavailable("computeRecursiveStats")
            return fallbackComputeRecursiveStats(rootPath, includeHidden)
        }
        val stats = try {
            val arr = nativeComputeRecursiveStats(rootPath, includeHidden)
            if (arr.size >= 3) {
                RecursiveStats(arr[0], arr[1], arr[2])
            } else if (!isFallbackAllowed()) {
                throw IllegalStateException(
                    "nativeComputeRecursiveStats returned ${arr.size} elements"
                )
            } else {
                null
            }
        } catch (t: Throwable) {
            if (!isFallbackAllowed()) throw t
            null
        }
        return stats ?: fallbackComputeRecursiveStats(rootPath, includeHidden)
    }

    fun getPosixMode(filePath: String): Int {
        if (!isNativeLoaded) {
            if (!isFallbackAllowed()) throwNativeUnavailable("getPosixMode")
            return fallbackPosixMode(filePath)
        }
        return try {
            nativeGetPosixMode(filePath)
        } catch (t: Throwable) {
            if (!isFallbackAllowed()) throw t
            fallbackPosixMode(filePath)
        }
    }

    suspend fun computeSelectionStats(
        paths: List<String>,
        includeHidden: Boolean = true,
        onProgress: ((RecursiveStats) -> Unit)? = null,
    ): RecursiveStats {
        if (paths.isEmpty()) return RecursiveStats(0L, 0L, 0L)
        if (!isNativeLoaded) {
            if (!isFallbackAllowed()) throwNativeUnavailable("computeSelectionStats")
            return fallbackComputeSelectionStats(paths, includeHidden, onProgress)
        }
        val nativeResult = try {
            val handle = nativeStartBatchStats(paths.toTypedArray(), includeHidden)
            if (handle == 0L) {
                if (!isFallbackAllowed()) {
                    throw IllegalStateException("nativeStartBatchStats returned null handle")
                }
                null
            } else {
                val outStats = LongArray(3)
                var polledResult: RecursiveStats? = null
                try {
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val rc = nativePollBatchStats(handle, outStats)
                        if (rc < 0) {
                            if (!isFallbackAllowed()) {
                                throw IllegalStateException("nativePollBatchStats failed with code $rc")
                            }
                            break
                        }
                        val snap = RecursiveStats(outStats[0], outStats[1], outStats[2])
                        onProgress?.invoke(snap)
                        if (rc == 1) {
                            polledResult = snap
                            break
                        }
                        delay(40L)
                    }
                    polledResult
                } finally {
                    try {
                        nativeCancelBatchStats(handle)
                        nativeCloseBatchStats(handle)
                    } catch (t: UnsatisfiedLinkError) {
                        if (!isFallbackAllowed()) throw t
                    }
                }
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            if (!isFallbackAllowed()) throw t
            null
        }
        return nativeResult ?: fallbackComputeSelectionStats(paths, includeHidden, onProgress)
    }

    fun naturalSortIndices(
        names: List<String>,
        isDirs: BooleanArray,
        foldersFirst: Boolean = true,
        ascending: Boolean = true,
    ): IntArray {
        val count = names.size
        if (count == 0) return IntArray(0)
        if (!isNativeLoaded) {
            if (!isFallbackAllowed()) throwNativeUnavailable("naturalSortIndices")
            return fallbackNaturalSortIndices(names, isDirs, foldersFirst, ascending)
        }
        val nativeIndices = try {
            var totalBytes = 0
            val utf8Names = ArrayList<ByteArray>(count)
            for (i in 0 until count) {
                val bytes = names[i].toByteArray(Charsets.UTF_8)
                utf8Names.add(bytes)
                totalBytes += bytes.size
            }
            val buf = ByteBuffer.allocateDirect(totalBytes.coerceAtLeast(1)).order(ByteOrder.LITTLE_ENDIAN)
            val offsets = IntArray(count)
            val lengths = IntArray(count)
            var cursor = 0
            for (i in 0 until count) {
                val b = utf8Names[i]
                offsets[i] = cursor
                lengths[i] = b.size
                if (b.isNotEmpty()) buf.put(b)
                cursor += b.size
            }
            buf.rewind()
            val outIndices = IntArray(count)
            val rc = nativeNaturalSortIndices(buf, offsets, lengths, isDirs, foldersFirst, ascending, outIndices)
            when {
                rc == 0 -> outIndices
                !isFallbackAllowed() -> throw IllegalStateException("nativeNaturalSortIndices failed with code $rc")
                else -> null
            }
        } catch (t: Throwable) {
            if (!isFallbackAllowed()) throw t
            null
        }
        return nativeIndices ?: fallbackNaturalSortIndices(names, isDirs, foldersFirst, ascending)
    }

    internal fun decodeBuffer(buffer: ByteBuffer, expectedCount: Int): List<ScannedNativeEntry> {
        val result = ArrayList<ScannedNativeEntry>(expectedCount.coerceAtLeast(0))
        decodeBufferInto(buffer, expectedCount, result)
        return result
    }

    internal fun decodeBufferInto(
        buffer: ByteBuffer,
        expectedCount: Int,
        out: MutableList<ScannedNativeEntry>,
    ) {
        buffer.rewind()
        if (buffer.remaining() < 4) return
        val count = buffer.int.coerceAtMost(expectedCount).coerceAtLeast(0)
        if (out is ArrayList<ScannedNativeEntry>) {
            out.ensureCapacity(out.size + count)
        }
        for (i in 0 until count) {
            if (buffer.remaining() < 19) break
            val flags = buffer.get().toInt()
            val size = buffer.long
            val mtime = buffer.long
            val nameLen = buffer.short.toInt() and 0xFFFF
            if (buffer.remaining() < nameLen) break
            val nameBytes = ByteArray(nameLen)
            buffer.get(nameBytes)
            out.add(
                ScannedNativeEntry(
                    name = String(nameBytes, Charsets.UTF_8),
                    isDirectory = (flags and 0x01) != 0,
                    isHidden = (flags and 0x02) != 0,
                    hasStat = (flags and 0x04) != 0,
                    sizeBytes = size,
                    modifiedAtMillis = mtime,
                )
            )
        }
    }

    internal fun decodeTreeChunk(buffer: ByteBuffer): List<ScannedTreeDirBlock> {
        buffer.rewind()
        if (buffer.remaining() < 4) return emptyList()
        val dirBlockCount = buffer.int
        if (dirBlockCount <= 0) return emptyList()
        val blocks = ArrayList<ScannedTreeDirBlock>(dirBlockCount)
        for (d in 0 until dirBlockCount) {
            if (buffer.remaining() < 15) break
            val parentLen = buffer.short.toInt() and 0xFFFF
            if (buffer.remaining() < parentLen + 13) break
            val parentBytes = ByteArray(parentLen)
            buffer.get(parentBytes)
            val parentPath = String(parentBytes, Charsets.UTF_8)
            val dirMtime = buffer.long
            val dirFlags = buffer.get().toInt()
            val entryCount = buffer.int
            val entries = ArrayList<ScannedNativeEntry>(entryCount.coerceAtLeast(0))
            for (i in 0 until entryCount) {
                if (buffer.remaining() < 19) break
                val flags = buffer.get().toInt()
                val size = buffer.long
                val mtime = buffer.long
                val nameLen = buffer.short.toInt() and 0xFFFF
                if (buffer.remaining() < nameLen) break
                val nameBytes = ByteArray(nameLen)
                buffer.get(nameBytes)
                entries.add(
                    ScannedNativeEntry(
                        name = String(nameBytes, Charsets.UTF_8),
                        isDirectory = (flags and 0x01) != 0,
                        isHidden = (flags and 0x02) != 0,
                        hasStat = (flags and 0x04) != 0,
                        sizeBytes = size,
                        modifiedAtMillis = mtime,
                    )
                )
            }
            blocks.add(
                ScannedTreeDirBlock(
                    parentPath = parentPath,
                    dirMtimeMillis = dirMtime,
                    isCompleteSingleChunk = (dirFlags and 0x02) != 0,
                    entries = entries,
                )
            )
        }
        return blocks
    }

    private suspend fun fallbackHashBatch(
        paths: List<String>,
        mode: Int,
        param: Long,
        workerThreads: Int,
    ): LongArray = coroutineScope {
        val threads = (if (workerThreads > 0) workerThreads else 4).coerceIn(1, 4)
        val out = LongArray(paths.size)
        if (paths.size <= 4 || threads == 1) {
            for (i in paths.indices) {
                out[i] = if (mode == HASH_MODE_HEAD_TAIL) {
                    fallbackHeadTailXxh64(paths[i], param)
                } else {
                    fallbackXxh64(paths[i], param)
                }
            }
            return@coroutineScope out
        }
        val next = AtomicInteger(0)
        val jobs = List(threads) {
            async(Dispatchers.IO) {
                while (true) {
                    val idx = next.getAndIncrement()
                    if (idx >= paths.size) break
                    out[idx] = if (mode == HASH_MODE_HEAD_TAIL) {
                        fallbackHeadTailXxh64(paths[idx], param)
                    } else {
                        fallbackXxh64(paths[idx], param)
                    }
                }
            }
        }
        jobs.awaitAll()
        out
    }

    private suspend fun fallbackScanTreeToChannel(
        rootPath: String,
        includeHidden: Boolean,
        skipAndroidDir: Boolean,
        excludedPrefixes: List<String>,
        knownDirMtimes: Map<String, Long>,
        outChannel: Channel<List<ScannedTreeDirBlock>>,
        onPauseCheck: suspend () -> Unit,
        workerCount: Int,
    ) = coroutineScope {
        val normalizedRoot = rootPath.trimEnd('/').ifEmpty { "/" }
        val dirChannel = Channel<String>(Channel.UNLIMITED)
        val pendingDirs = AtomicInteger(1)
        val closeMutex = Mutex()
        dirChannel.send(normalizedRoot)

        fun CoroutineScope.launchWorker() = launch(Dispatchers.IO) {
            val localBatch = ArrayList<ScannedTreeDirBlock>(16)
            var localEntryCount = 0

            suspend fun flushLocal() {
                if (localBatch.isNotEmpty()) {
                    outChannel.send(localBatch.toList())
                    localBatch.clear()
                    localEntryCount = 0
                }
            }

            for (dirPath in dirChannel) {
                if (!isActive) break
                onPauseCheck()

                val isExcluded = isDefaultExcludedScanDir(dirPath) ||
                    excludedPrefixes.any { prefix ->
                        prefix.isNotEmpty() && dirPath.startsWith(prefix)
                    }
                if (!isExcluded) {
                    val dir = File(dirPath)
                    val dirMtime = dir.lastModified()
                    val knownMtime = knownDirMtimes[dirPath]
                    val unchanged = dirMtime > 0L && knownMtime != null && knownMtime == dirMtime
                    val children = dir.listFiles()
                    if (children != null) {
                        val scannedEntries = if (unchanged) null else ArrayList<ScannedNativeEntry>(children.size)
                        val subdirs = ArrayList<String>()

                        for (child in children) {
                            val name = child.name
                            val hidden = name.startsWith(".")
                            if (!includeHidden && hidden) continue
                            val isDir = child.isDirectory
                            val childPath = child.absolutePath
                            val skipDefaultExcluded = isDir && (
                                isDefaultExcludedScanName(name) ||
                                    isAndroidMediaCachePath(childPath)
                                )
                            if (skipDefaultExcluded) continue
                            if (isDir && !(skipAndroidDir && name == "Android")) {
                                subdirs.add(childPath)
                            }
                            if (scannedEntries != null) {
                                scannedEntries.add(
                                    ScannedNativeEntry(
                                        name = name,
                                        isDirectory = isDir,
                                        isHidden = hidden,
                                        hasStat = true,
                                        sizeBytes = if (isDir) 0L else child.length(),
                                        modifiedAtMillis = child.lastModified(),
                                    )
                                )
                            }
                        }

                        if (subdirs.isNotEmpty()) {
                            pendingDirs.addAndGet(subdirs.size)
                            for (sub in subdirs) {
                                dirChannel.send(sub)
                            }
                        }

                        if (scannedEntries != null) {
                            localBatch.add(
                                ScannedTreeDirBlock(
                                    parentPath = dirPath,
                                    dirMtimeMillis = dirMtime,
                                    isCompleteSingleChunk = true,
                                    entries = scannedEntries,
                                )
                            )
                            localEntryCount += scannedEntries.size.coerceAtLeast(1)
                            if (localEntryCount >= 1_500 || localBatch.size >= 24) {
                                flushLocal()
                            }
                        }
                    }
                }

                if (pendingDirs.decrementAndGet() == 0) {
                    closeMutex.withLock {
                        dirChannel.close()
                    }
                }
            }
            flushLocal()
        }

        val workers = List(workerCount.coerceIn(1, 6)) { launchWorker() }
        workers.forEach { it.join() }
    }

    private fun fallbackScanDirectory(dirPath: String, includeHidden: Boolean): List<ScannedNativeEntry> {
        val dir = File(dirPath)
        val children = dir.listFiles() ?: return emptyList()
        val result = ArrayList<ScannedNativeEntry>(children.size)
        for (child in children) {
            val name = child.name
            val hidden = name.startsWith(".")
            if (!includeHidden && hidden) continue
            val isDir = child.isDirectory
            result.add(
                ScannedNativeEntry(
                    name = name,
                    isDirectory = isDir,
                    isHidden = hidden,
                    hasStat = true,
                    sizeBytes = if (isDir) 0L else child.length(),
                    modifiedAtMillis = child.lastModified(),
                )
            )
        }
        return result
    }

    internal fun fallbackXxh64(filePath: String, maxBytes: Long): Long {
        val file = File(filePath)
        if (!file.isFile || !file.canRead()) return 0L
        return try {
            val hasher = Xxh64Stream()
            val buf = ByteArray(IO_HASH_BUFFER_BYTES)
            var remaining = if (maxBytes > 0) maxBytes else Long.MAX_VALUE
            FileInputStream(file).use { input ->
                while (remaining > 0) {
                    val readLen = input.read(buf, 0, minOf(buf.size.toLong(), remaining).toInt())
                    if (readLen <= 0) break
                    hasher.update(buf, 0, readLen)
                    remaining -= readLen
                }
            }
            hasher.digest()
        } catch (_: Throwable) {
            0L
        }
    }

    internal fun fallbackHeadTailXxh64(filePath: String, sampleBytes: Long): Long {
        val file = File(filePath)
        if (!file.isFile || !file.canRead()) return 0L
        return try {
            val fsize = file.length()
            val cap = (if (sampleBytes > 0) sampleBytes else 16_384L).coerceIn(1024L, 128 * 1024L).toInt()
            val buf = ByteArray(cap)
            val hasher = Xxh64Stream()
            val sizeLe = ByteArray(8)
            for (b in 0 until 8) {
                sizeLe[b] = ((fsize ushr (b * 8)) and 0xFFL).toByte()
            }
            hasher.update(sizeLe, 0, 8)
            RandomAccessFile(file, "r").use { raf ->
                val headRead = raf.read(buf, 0, cap)
                if (headRead > 0) {
                    hasher.update(buf, 0, headRead)
                }
                if (fsize > cap) {
                    raf.seek((fsize - cap).coerceAtLeast(0L))
                    val tailRead = raf.read(buf, 0, cap)
                    if (tailRead > 0) {
                        hasher.update(buf, 0, tailRead)
                    }
                }
            }
            hasher.digest()
        } catch (_: Throwable) {
            0L
        }
    }

    private class Xxh64Stream(private val seed: Long = 0L) {
        private var totalLen: Long = 0L
        private var v1: Long = seed + PRIME1 + PRIME2
        private var v2: Long = seed + PRIME2
        private var v3: Long = seed
        private var v4: Long = seed - PRIME1
        private val mem64 = ByteArray(32)
        private var memSize = 0

        fun update(input: ByteArray, off: Int, len: Int) {
            if (len <= 0) return
            totalLen += len.toLong()
            var p = off
            val bEnd = off + len

            if (memSize + len < 32) {
                System.arraycopy(input, p, mem64, memSize, len)
                memSize += len
                return
            }

            if (memSize > 0) {
                val fill = 32 - memSize
                System.arraycopy(input, p, mem64, memSize, fill)
                v1 = round(v1, readLe64(mem64, 0))
                v2 = round(v2, readLe64(mem64, 8))
                v3 = round(v3, readLe64(mem64, 16))
                v4 = round(v4, readLe64(mem64, 24))
                p += fill
                memSize = 0
            }

            val limit = bEnd - 32
            if (p <= limit) {
                var lv1 = v1
                var lv2 = v2
                var lv3 = v3
                var lv4 = v4
                while (p <= limit) {
                    lv1 = round(lv1, readLe64(input, p))
                    lv2 = round(lv2, readLe64(input, p + 8))
                    lv3 = round(lv3, readLe64(input, p + 16))
                    lv4 = round(lv4, readLe64(input, p + 24))
                    p += 32
                }
                v1 = lv1
                v2 = lv2
                v3 = lv3
                v4 = lv4
            }

            if (p < bEnd) {
                val rem = bEnd - p
                System.arraycopy(input, p, mem64, 0, rem)
                memSize = rem
            }
        }

        fun digest(): Long {
            var h64 = if (totalLen >= 32) {
                var h = rotl64(v1, 1) + rotl64(v2, 7) + rotl64(v3, 12) + rotl64(v4, 18)
                h = mergeRound(h, v1)
                h = mergeRound(h, v2)
                h = mergeRound(h, v3)
                mergeRound(h, v4)
            } else {
                seed + PRIME5
            }
            h64 += totalLen

            var p = 0
            while (p + 8 <= memSize) {
                val k1 = round(0L, readLe64(mem64, p))
                h64 = h64 xor k1
                h64 = rotl64(h64, 27) * PRIME1 + PRIME4
                p += 8
            }
            if (p + 4 <= memSize) {
                h64 = h64 xor ((readLe32(mem64, p).toLong() and 0xFFFFFFFFL) * PRIME1)
                h64 = rotl64(h64, 23) * PRIME2 + PRIME3
                p += 4
            }
            while (p < memSize) {
                h64 = h64 xor ((mem64[p].toLong() and 0xFFL) * PRIME5)
                h64 = rotl64(h64, 11) * PRIME1
                p++
            }
            h64 = h64 xor (h64 ushr 33)
            h64 *= PRIME2
            h64 = h64 xor (h64 ushr 29)
            h64 *= PRIME3
            return h64 xor (h64 ushr 32)
        }

        companion object {
            private const val PRIME1 = -7046029288634856825L
            private const val PRIME2 = -4417276706812531889L
            private const val PRIME3 = 1609587929392839161L
            private const val PRIME4 = -8796714831421723037L
            private const val PRIME5 = 2870177450012600261L

            private inline fun rotl64(x: Long, r: Int): Long = (x shl r) or (x ushr (64 - r))

            private inline fun round(acc: Long, input: Long): Long =
                rotl64(acc + input * PRIME2, 31) * PRIME1

            private inline fun mergeRound(acc: Long, valIn: Long): Long =
                (acc xor round(0L, valIn)) * PRIME1 + PRIME4

            private inline fun readLe64(buf: ByteArray, off: Int): Long =
                (buf[off].toLong() and 0xFFL) or
                    ((buf[off + 1].toLong() and 0xFFL) shl 8) or
                    ((buf[off + 2].toLong() and 0xFFL) shl 16) or
                    ((buf[off + 3].toLong() and 0xFFL) shl 24) or
                    ((buf[off + 4].toLong() and 0xFFL) shl 32) or
                    ((buf[off + 5].toLong() and 0xFFL) shl 40) or
                    ((buf[off + 6].toLong() and 0xFFL) shl 48) or
                    ((buf[off + 7].toLong() and 0xFFL) shl 56)

            private inline fun readLe32(buf: ByteArray, off: Int): Int =
                (buf[off].toInt() and 0xFF) or
                    ((buf[off + 1].toInt() and 0xFF) shl 8) or
                    ((buf[off + 2].toInt() and 0xFF) shl 16) or
                    ((buf[off + 3].toInt() and 0xFF) shl 24)
        }
    }

    private fun fallbackIsLikelyBinary(filePath: String, probeBytes: Int): Boolean {
        val file = File(filePath)
        if (!file.isFile || !file.canRead()) return false
        return try {
            val buf = ByteArray(probeBytes.coerceIn(256, 65536))
            val read = FileInputStream(file).use { it.read(buf) }
            if (read <= 0) return false
            var nonText = 0
            for (i in 0 until read) {
                val b = buf[i].toInt() and 0xFF
                if (b == 0) return true
                if (b < 0x20 && b != 10 && b != 13 && b != 9 && b != 12 && b != 8) {
                    nonText++
                }
            }
            (nonText * 100 / read) > 15
        } catch (_: Throwable) {
            false
        }
    }

    private fun fallbackComputeRecursiveStats(rootPath: String, includeHidden: Boolean): RecursiveStats {
        val root = File(rootPath)
        if (!root.exists()) return RecursiveStats(0L, 0L, 0L)
        if (root.isFile) return RecursiveStats(root.length(), 1L, 0L)
        var bytes = 0L
        var files = 0L
        var dirs = 0L
        val stack = ArrayDeque<File>()
        stack.addLast(root)
        while (stack.isNotEmpty()) {
            val cur = stack.removeLast()
            val children = cur.listFiles() ?: continue
            for (child in children) {
                if (!includeHidden && child.name.startsWith(".")) continue
                if (java.nio.file.Files.isSymbolicLink(child.toPath())) continue
                if (child.isDirectory) {
                    dirs++
                    stack.addLast(child)
                } else if (child.isFile) {
                    files++
                    bytes += child.length()
                }
            }
        }
        return RecursiveStats(bytes, files, dirs)
    }

    private suspend fun fallbackComputeSelectionStats(
        paths: List<String>,
        includeHidden: Boolean,
        onProgress: ((RecursiveStats) -> Unit)?,
    ): RecursiveStats {
        var bytes = 0L
        var files = 0L
        var dirs = 0L
        val visited = HashSet<String>(paths.size * 2)
        val stack = ArrayDeque<File>()
        for (raw in paths) {
            currentCoroutineContext().ensureActive()
            val f = File(raw)
            if (!f.exists()) continue
            val canonical = runCatching { f.canonicalPath }.getOrDefault(f.absolutePath)
            if (!visited.add(canonical)) continue
            if (f.isDirectory) {
                dirs++
                stack.addLast(f)
            } else if (f.isFile) {
                files++
                bytes += f.length()
            }
        }
        var visitedCount = 0
        while (stack.isNotEmpty()) {
            currentCoroutineContext().ensureActive()
            val cur = stack.removeLast()
            val children = cur.listFiles() ?: continue
            for (child in children) {
                if (!includeHidden && child.name.startsWith(".")) continue
                if (java.nio.file.Files.isSymbolicLink(child.toPath())) continue
                if (child.isDirectory) {
                    val cPath = runCatching { child.canonicalPath }.getOrDefault(child.absolutePath)
                    if (visited.add(cPath)) {
                        dirs++
                        stack.addLast(child)
                    }
                } else if (child.isFile) {
                    files++
                    bytes += child.length()
                }
                if (++visitedCount % 128 == 0) {
                    currentCoroutineContext().ensureActive()
                    onProgress?.invoke(RecursiveStats(bytes, files, dirs))
                }
            }
        }
        val finalStats = RecursiveStats(bytes, files, dirs)
        onProgress?.invoke(finalStats)
        return finalStats
    }

    private fun fallbackNaturalSortIndices(
        names: List<String>,
        isDirs: BooleanArray,
        foldersFirst: Boolean,
        ascending: Boolean,
    ): IntArray {
        val indices = Array(names.size) { it }
        indices.sortWith { idxA, idxB ->
            if (foldersFirst) {
                val dirA = idxA < isDirs.size && isDirs[idxA]
                val dirB = idxB < isDirs.size && isDirs[idxB]
                if (dirA != dirB) {
                    return@sortWith if (dirA) -1 else 1
                }
            }
            val cmp = NaturalOrderComparator.compare(names[idxA], names[idxB])
            if (cmp == 0) idxA.compareTo(idxB) else if (ascending) cmp else -cmp
        }
        return IntArray(indices.size) { indices[it] }
    }

    private fun fallbackPosixMode(filePath: String): Int {
        return try {
            val perms = java.nio.file.Files.getPosixFilePermissions(File(filePath).toPath())
            var mode = 0
            if (java.nio.file.attribute.PosixFilePermission.OWNER_READ in perms) mode = mode or 256
            if (java.nio.file.attribute.PosixFilePermission.OWNER_WRITE in perms) mode = mode or 128
            if (java.nio.file.attribute.PosixFilePermission.OWNER_EXECUTE in perms) mode = mode or 64
            if (java.nio.file.attribute.PosixFilePermission.GROUP_READ in perms) mode = mode or 32
            if (java.nio.file.attribute.PosixFilePermission.GROUP_WRITE in perms) mode = mode or 16
            if (java.nio.file.attribute.PosixFilePermission.GROUP_EXECUTE in perms) mode = mode or 8
            if (java.nio.file.attribute.PosixFilePermission.OTHERS_READ in perms) mode = mode or 4
            if (java.nio.file.attribute.PosixFilePermission.OTHERS_WRITE in perms) mode = mode or 2
            if (java.nio.file.attribute.PosixFilePermission.OTHERS_EXECUTE in perms) mode = mode or 1
            mode
        } catch (_: Throwable) {
            -1
        }
    }

    private fun isDefaultExcludedScanName(name: String): Boolean {
        return name.equals(".git", ignoreCase = true) ||
            name.equals("node_modules", ignoreCase = true) ||
            name.equals(".cache", ignoreCase = true) ||
            name.equals(".gradle", ignoreCase = true) ||
            name.equals("__pycache__", ignoreCase = true) ||
            name.equals(".thumbnails", ignoreCase = true) ||
            name.equals(".thumbs", ignoreCase = true) ||
            name.equals(".NexoTrash", ignoreCase = true)
    }

    private fun isAndroidMediaCachePath(path: String): Boolean {
        val segments = path.split('/').filter { it.isNotEmpty() }
        for (i in 2 until segments.size) {
            if (segments[i].equals("cache", ignoreCase = true) &&
                segments[i - 2].equals("Android", ignoreCase = true) &&
                segments[i - 1].equals("media", ignoreCase = true)
            ) {
                return true
            }
        }
        return false
    }

    private fun isDefaultExcludedScanDir(dirPath: String): Boolean {
        if (isAndroidMediaCachePath(dirPath)) return true
        return dirPath.split('/').any { seg ->
            seg.isNotEmpty() && isDefaultExcludedScanName(seg)
        }
    }
}
