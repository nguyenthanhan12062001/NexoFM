package com.nexo.filemanager.nativecore

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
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
 * JNI bridge to C++ native core with automatic JVM/Kotlin fallback
 * when running on Robolectric JVM or containers without compiled .so binaries
 * or when specific native symbols are missing.
 */
object NativeCore {
    private const val DEFAULT_BUFFER_BYTES = 512 * 1024
    private const val MAX_SINGLE_DIR_BUFFER_BYTES = 4 * 1024 * 1024

    @Volatile
    var isNativeLoaded: Boolean = false
        private set

    private val threadLocalBuffer: ThreadLocal<ByteBuffer> = ThreadLocal.withInitial {
        ByteBuffer.allocateDirect(DEFAULT_BUFFER_BYTES).order(ByteOrder.LITTLE_ENDIAN)
    }

    init {
        isNativeLoaded = try {
            System.loadLibrary("nexo_native")
            true
        } catch (_: Throwable) {
            false
        }
    }

    private external fun nativeScanDirectoryToBuffer(
        path: String,
        includeHidden: Boolean,
        eagerStat: Boolean,
        directBuffer: ByteBuffer,
    ): Int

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

    private external fun nativeIsLikelyBinary(path: String, probeBytes: Int): Boolean

    private external fun nativeComputeRecursiveStats(path: String, includeHidden: Boolean): LongArray

    private external fun nativeGetPosixMode(path: String): Int

    /**
     * Scans [dirPath] using a reused ThreadLocal zero-copy DirectByteBuffer when native C++ is loaded,
     * expanding cleanly on unusually huge folders and falling back to JVM File API on non-NDK / unit-test environments.
     */
    fun scanDirectory(
        dirPath: String,
        includeHidden: Boolean = false,
        eagerStat: Boolean = true,
        bufferCapacityBytes: Int = DEFAULT_BUFFER_BYTES,
    ): List<ScannedNativeEntry> {
        if (isNativeLoaded) {
            val res = runCatching {
                var buffer = if (bufferCapacityBytes == DEFAULT_BUFFER_BYTES) {
                    threadLocalBuffer.get()!!
                } else {
                    ByteBuffer.allocateDirect(bufferCapacityBytes).order(ByteOrder.LITTLE_ENDIAN)
                }
                var count = nativeScanDirectoryToBuffer(dirPath, includeHidden, eagerStat, buffer)
                while (count == -100 && buffer.capacity() < MAX_SINGLE_DIR_BUFFER_BYTES) {
                    val nextCap = (buffer.capacity() * 2).coerceAtMost(MAX_SINGLE_DIR_BUFFER_BYTES)
                    buffer = ByteBuffer.allocateDirect(nextCap).order(ByteOrder.LITTLE_ENDIAN)
                    count = nativeScanDirectoryToBuffer(dirPath, includeHidden, eagerStat, buffer)
                }
                if (count >= 0) decodeBuffer(buffer, count) else null
            }.getOrNull()
            if (res != null) return res
        }
        return fallbackScanDirectory(dirPath, includeHidden)
    }

    /**
     * Multi-threaded recursive tree scanner streaming compact directory blocks into [outChannel].
     * Uses C++ worker threads + fstatat + incremental folder mtime skipping when [isNativeLoaded],
     * or multi-coroutine Dispatchers.IO worker fallback on Robolectric / non-NDK JVM.
     */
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
        if (isNativeLoaded) {
            val success = runCatching {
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
                        nativeCancelTreeScan(handle)
                        nativeCloseTreeScan(handle)
                    }
                    true
                } else false
            }.getOrDefault(false)
            if (success) return
        }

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
        if (isNativeLoaded) {
            val res = runCatching { nativeFastHash64(filePath, maxBytes) }.getOrNull()
            if (res != null) return res
        }
        return fallbackFnv64(filePath, maxBytes)
    }

    fun headTailHash64(filePath: String, sampleBytes: Long = 16 * 1024L): Long {
        if (isNativeLoaded) {
            val res = runCatching { nativeHeadTailHash64(filePath, sampleBytes) }.getOrNull()
            if (res != null) return res
        }
        return fallbackHeadTailHash64(filePath, sampleBytes)
    }

    fun isLikelyBinary(filePath: String, probeBytes: Int = 8192): Boolean {
        if (isNativeLoaded) {
            val res = runCatching { nativeIsLikelyBinary(filePath, probeBytes) }.getOrNull()
            if (res != null) return res
        }
        return fallbackIsLikelyBinary(filePath, probeBytes)
    }

    fun computeRecursiveStats(rootPath: String, includeHidden: Boolean = true): RecursiveStats {
        if (isNativeLoaded) {
            val arr = runCatching { nativeComputeRecursiveStats(rootPath, includeHidden) }.getOrNull()
            if (arr != null && arr.size >= 3) {
                return RecursiveStats(arr[0], arr[1], arr[2])
            }
        }
        return fallbackComputeRecursiveStats(rootPath, includeHidden)
    }

    fun getPosixMode(filePath: String): Int {
        if (isNativeLoaded) {
            val res = runCatching { nativeGetPosixMode(filePath) }.getOrNull()
            if (res != null) return res
        }
        return fallbackPosixMode(filePath)
    }

    fun listArchiveEntries(archivePath: String): List<com.nexo.filemanager.core.model.ArchiveEntry> {
        val file = File(archivePath)
        if (!file.exists()) return emptyList()
        val list = ArrayList<com.nexo.filemanager.core.model.ArchiveEntry>()
        runCatching {
            java.util.zip.ZipFile(file).use { zip ->
                val entries = zip.entries()
                while (entries.hasMoreElements()) {
                    val entry = entries.nextElement()
                    val cleanName = entry.name.trimEnd('/').substringAfterLast('/')
                    list.add(
                        com.nexo.filemanager.core.model.ArchiveEntry(
                            name = cleanName.ifEmpty { entry.name },
                            path = entry.name,
                            sizeBytes = entry.size.coerceAtLeast(0L),
                            compressedSizeBytes = entry.compressedSize.coerceAtLeast(0L),
                            modifiedAtMillis = entry.time.coerceAtLeast(0L),
                            isDirectory = entry.isDirectory,
                            crc = entry.crc,
                        )
                    )
                }
            }
        }
        return list
    }

    fun extractSingleEntry(archivePath: String, entryName: String, destPath: String): Boolean {
        return runCatching {
            java.util.zip.ZipFile(File(archivePath)).use { zip ->
                val entry = zip.getEntry(entryName) ?: return false
                val destFile = File(destPath)
                destFile.parentFile?.mkdirs()
                zip.getInputStream(entry).use { input ->
                    java.io.FileOutputStream(destFile).use { output ->
                        input.copyTo(output)
                    }
                }
                true
            }
        }.getOrDefault(false)
    }

    internal fun decodeBuffer(buffer: ByteBuffer, expectedCount: Int): List<ScannedNativeEntry> {
        buffer.rewind()
        val count = buffer.int.coerceAtMost(expectedCount)
        val result = ArrayList<ScannedNativeEntry>(count.coerceAtLeast(0))
        for (i in 0 until count) {
            if (buffer.remaining() < 19) break
            val flags = buffer.get().toInt()
            val size = buffer.long
            val mtime = buffer.long
            val nameLen = buffer.short.toInt() and 0xFFFF
            if (buffer.remaining() < nameLen) break
            val nameBytes = ByteArray(nameLen)
            buffer.get(nameBytes)
            result.add(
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
        return result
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

    private fun fallbackFnv64(filePath: String, maxBytes: Long): Long {
        val file = File(filePath)
        if (!file.isFile || !file.canRead()) return 0L
        return runCatching {
            var hash = -3750763034362895579L
            val prime = 1099511628211L
            val buf = ByteArray(64 * 1024)
            var remaining = if (maxBytes > 0) maxBytes else Long.MAX_VALUE
            FileInputStream(file).use { input ->
                while (remaining > 0) {
                    val readLen = input.read(buf, 0, minOf(buf.size.toLong(), remaining).toInt())
                    if (readLen <= 0) break
                    for (i in 0 until readLen) {
                        hash = (hash xor (buf[i].toLong() and 0xFFL)) * prime
                    }
                    remaining -= readLen
                }
            }
            hash
        }.getOrDefault(0L)
    }

    private fun fallbackHeadTailHash64(filePath: String, sampleBytes: Long): Long {
        val file = File(filePath)
        if (!file.isFile || !file.canRead()) return 0L
        return runCatching {
            val fsize = file.length()
            val cap = sampleBytes.coerceIn(1024L, 128 * 1024L).toInt()
            val buf = ByteArray(cap)
            var hash = -3750763034362895579L
            val prime = 1099511628211L
            for (b in 0 until 8) {
                hash = (hash xor ((fsize ushr (b * 8)) and 0xFFL)) * prime
            }
            java.io.RandomAccessFile(file, "r").use { raf ->
                val headRead = raf.read(buf, 0, cap)
                for (i in 0 until headRead.coerceAtLeast(0)) {
                    hash = (hash xor (buf[i].toLong() and 0xFFL)) * prime
                }
                if (fsize > cap) {
                    raf.seek((fsize - cap).coerceAtLeast(0L))
                    val tailRead = raf.read(buf, 0, cap)
                    for (i in 0 until tailRead.coerceAtLeast(0)) {
                        hash = (hash xor (buf[i].toLong() and 0xFFL)) * prime
                    }
                }
            }
            hash
        }.getOrDefault(0L)
    }

    private fun fallbackIsLikelyBinary(filePath: String, probeBytes: Int): Boolean {
        val file = File(filePath)
        if (!file.isFile || !file.canRead()) return false
        return runCatching {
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
        }.getOrDefault(false)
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

    private fun fallbackPosixMode(filePath: String): Int {
        return runCatching {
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
        }.getOrDefault(-1)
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
