package com.nexo.filemanager.nativecore

import java.io.File
import java.io.FileInputStream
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

/**
 * JNI bridge to C++ native core with automatic JVM/Kotlin fallback
 * when running on Robolectric JVM or containers without compiled .so binaries.
 */
object NativeCore {
    @Volatile
    var isNativeLoaded: Boolean = false
        private set

    init {
        isNativeLoaded = try {
            System.loadLibrary("nexo_native")
            true
        } catch (_: UnsatisfiedLinkError) {
            false
        }
    }

    private external fun nativeScanDirectoryToBuffer(
        path: String,
        includeHidden: Boolean,
        eagerStat: Boolean,
        directBuffer: ByteBuffer,
    ): Int

    private external fun nativeFastHash64(path: String, maxBytes: Long): Long

    /**
     * Scans [dirPath] using zero-copy DirectByteBuffer when native C++ is loaded,
     * falling back transparently to JVM File API on non-NDK / unit-test environments.
     */
    fun scanDirectory(
        dirPath: String,
        includeHidden: Boolean = false,
        eagerStat: Boolean = true,
        bufferCapacityBytes: Int = 512 * 1024,
    ): List<ScannedNativeEntry> {
        if (isNativeLoaded) {
            val buffer = ByteBuffer.allocateDirect(bufferCapacityBytes)
                .order(ByteOrder.LITTLE_ENDIAN)
            val count = nativeScanDirectoryToBuffer(dirPath, includeHidden, eagerStat, buffer)
            if (count >= 0) {
                return decodeBuffer(buffer, count)
            }
        }
        return fallbackScanDirectory(dirPath, includeHidden)
    }

    fun fastHash64(filePath: String, maxBytes: Long = 256 * 1024L): Long {
        if (isNativeLoaded) {
            return nativeFastHash64(filePath, maxBytes)
        }
        return fallbackFnv64(filePath, maxBytes)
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
        if (!file.isFile) return 0L
        var hash = -3750763034362895579L // 0xcbf29ce484222325UL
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
        return hash
    }
}
