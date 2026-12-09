package com.nexo.filemanager.fileaccess

import android.os.Process
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.Base64
import kotlin.system.exitProcess

/**
 * Runs inside Shizuku's privileged UserService process (shell UID 2000 or root UID 0).
 * Keeps a zero-arg constructor as required by Shizuku.bindUserService.
 */
class ShizukuFileService : IShizukuFileService.Stub() {

    override fun destroy() {
        exitProcess(0)
    }

    override fun getUid(): Int = Process.myUid()

    override fun listDirectoryEncoded(path: String, includeHidden: Boolean): String {
        val dir = File(path)
        val children = dir.listFiles() ?: return ""
        val encoder = Base64.getEncoder()
        val sb = StringBuilder(children.size * 48)
        for (child in children) {
            val name = child.name
            if (name == "." || name == "..") continue
            val isHidden = name.startsWith(".")
            if (!includeHidden && isHidden) continue
            val isDir = child.isDirectory
            val size = if (isDir) 0L else child.length()
            val mtime = child.lastModified()
            val encodedName = encoder.encodeToString(name.toByteArray(Charsets.UTF_8))
            sb.append(if (isDir) '1' else '0').append('\t')
                .append(if (isHidden) '1' else '0').append('\t')
                .append(size).append('\t')
                .append(mtime).append('\t')
                .append(encodedName).append('\n')
        }
        return sb.toString()
    }

    override fun exists(path: String): Boolean = File(path).exists()

    override fun isDirectory(path: String): Boolean = File(path).isDirectory

    override fun mkdirs(path: String): Boolean {
        val target = File(path)
        return target.exists() || target.mkdirs()
    }

    override fun renamePath(srcPath: String, destPath: String): Boolean {
        val src = File(srcPath)
        val dst = File(destPath)
        dst.parentFile?.mkdirs()
        return src.renameTo(dst)
    }

    override fun deletePath(path: String): Boolean {
        val target = File(path)
        return if (target.exists()) target.deleteRecursively() else true
    }

    override fun copyPath(srcPath: String, destPath: String): Boolean {
        val src = File(srcPath)
        if (!src.exists()) return false
        return copyRecursive(src, File(destPath))
    }

    override fun readHead(path: String, maxBytes: Int): ByteArray {
        val file = File(path)
        if (!file.isFile || maxBytes <= 0) return ByteArray(0)
        return runCatching {
            FileInputStream(file).use { input ->
                val buf = ByteArray(maxBytes)
                val read = input.read(buf)
                if (read > 0) buf.copyOf(read) else ByteArray(0)
            }
        }.getOrDefault(ByteArray(0))
    }

    private fun copyRecursive(source: File, target: File): Boolean {
        return runCatching {
            if (source.isDirectory) {
                target.mkdirs()
                source.listFiles()?.forEach { child ->
                    if (!copyRecursive(child, File(target, child.name))) return false
                }
            } else {
                target.parentFile?.mkdirs()
                val buffer = ByteArray(64 * 1024)
                FileInputStream(source).use { input ->
                    FileOutputStream(target).use { output ->
                        while (true) {
                            val read = input.read(buffer)
                            if (read <= 0) break
                            output.write(buffer, 0, read)
                        }
                    }
                }
            }
            true
        }.getOrDefault(false)
    }
}
