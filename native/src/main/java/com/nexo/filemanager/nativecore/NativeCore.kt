package com.nexo.filemanager.nativecore

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import java.nio.ByteBuffer
import java.nio.ByteOrder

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
            return NativeCoreFallbacks.fallbackScanDirectory(dirPath, includeHidden)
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
        return res ?: NativeCoreFallbacks.fallbackScanDirectory(dirPath, includeHidden)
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
            NativeCoreFallbacks.fallbackScanTreeToChannel(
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

        NativeCoreFallbacks.fallbackScanTreeToChannel(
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
            return NativeCoreFallbacks.fallbackXxh64(filePath, maxBytes)
        }
        return try {
            nativeFastHash64(filePath, maxBytes)
        } catch (t: Throwable) {
            if (!isFallbackAllowed()) throw t
            NativeCoreFallbacks.fallbackXxh64(filePath, maxBytes)
        }
    }

    fun headTailHash64(filePath: String, sampleBytes: Long = 16 * 1024L): Long {
        if (!isNativeLoaded) {
            if (!isFallbackAllowed()) throwNativeUnavailable("headTailHash64")
            return NativeCoreFallbacks.fallbackHeadTailXxh64(filePath, sampleBytes)
        }
        return try {
            nativeHeadTailHash64(filePath, sampleBytes)
        } catch (t: Throwable) {
            if (!isFallbackAllowed()) throw t
            NativeCoreFallbacks.fallbackHeadTailXxh64(filePath, sampleBytes)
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
            return NativeCoreFallbacks.fallbackHashBatch(paths, mode, param, workerThreads)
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
        return res ?: NativeCoreFallbacks.fallbackHashBatch(paths, mode, param, workerThreads)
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
            return NativeCoreFallbacks.fallbackFuzzyScoreBatch(names, lowerTerms, namesLowerHint)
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
        return nativeScores ?: NativeCoreFallbacks.fallbackFuzzyScoreBatch(names, lowerTerms, namesLowerHint)
    }

    fun isLikelyBinary(filePath: String, probeBytes: Int = 8192): Boolean {
        if (!isNativeLoaded) {
            if (!isFallbackAllowed()) throwNativeUnavailable("isLikelyBinary")
            return NativeCoreFallbacks.fallbackIsLikelyBinary(filePath, probeBytes)
        }
        return try {
            nativeIsLikelyBinary(filePath, probeBytes)
        } catch (t: Throwable) {
            if (!isFallbackAllowed()) throw t
            NativeCoreFallbacks.fallbackIsLikelyBinary(filePath, probeBytes)
        }
    }

    fun computeRecursiveStats(rootPath: String, includeHidden: Boolean = true): RecursiveStats {
        if (!isNativeLoaded) {
            if (!isFallbackAllowed()) throwNativeUnavailable("computeRecursiveStats")
            return NativeCoreFallbacks.fallbackComputeRecursiveStats(rootPath, includeHidden)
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
        return stats ?: NativeCoreFallbacks.fallbackComputeRecursiveStats(rootPath, includeHidden)
    }

    fun getPosixMode(filePath: String): Int {
        if (!isNativeLoaded) {
            if (!isFallbackAllowed()) throwNativeUnavailable("getPosixMode")
            return NativeCoreFallbacks.fallbackPosixMode(filePath)
        }
        return try {
            nativeGetPosixMode(filePath)
        } catch (t: Throwable) {
            if (!isFallbackAllowed()) throw t
            NativeCoreFallbacks.fallbackPosixMode(filePath)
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
            return NativeCoreFallbacks.fallbackComputeSelectionStats(paths, includeHidden, onProgress)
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
        return nativeResult ?: NativeCoreFallbacks.fallbackComputeSelectionStats(paths, includeHidden, onProgress)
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
            return NativeCoreFallbacks.fallbackNaturalSortIndices(names, isDirs, foldersFirst, ascending)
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
        return nativeIndices ?: NativeCoreFallbacks.fallbackNaturalSortIndices(names, isDirs, foldersFirst, ascending)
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

    internal fun fallbackXxh64(filePath: String, maxBytes: Long): Long =
        NativeCoreFallbacks.fallbackXxh64(filePath, maxBytes)

    internal fun fallbackHeadTailXxh64(filePath: String, sampleBytes: Long): Long =
        NativeCoreFallbacks.fallbackHeadTailXxh64(filePath, sampleBytes)
}
