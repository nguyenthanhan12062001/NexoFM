package com.nexo.filemanager.fileaccess

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.security.SecureRandom
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.CipherInputStream
import javax.crypto.CipherOutputStream
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Portable AES-256-GCM encrypted `.nxvault` archive container backed by PBKDF2WithHmacSHA256.
 * Format:
 *   [8 bytes MAGIC "NXVAULT1"]
 *   [4 bytes PBKDF2 iterations]
 *   [16 bytes random salt]
 *   [12 bytes random GCM IV]
 *   [AES-256-GCM ciphertext of standard ZIP payload + 128-bit auth tag]
 */
object VaultCryptoEngine {

    private val MAGIC = byteArrayOf('N'.code.toByte(), 'X'.code.toByte(), 'V'.code.toByte(), 'A'.code.toByte(), 'U'.code.toByte(), 'L'.code.toByte(), 'T'.code.toByte(), '1'.code.toByte())
    private const val PBKDF2_ITERATIONS = 100_000
    private const val SALT_BYTES = 16
    private const val IV_BYTES = 12
    private const val KEY_BITS = 256
    private const val GCM_TAG_BITS = 128

    suspend fun encryptToNxVault(
        sourceFiles: List<File>,
        destVaultFile: File,
        passphrase: String,
    ): File = withContext(Dispatchers.IO) {
        require(passphrase.length >= 4) { "Passphrase must be at least 4 characters" }
        val validSources = sourceFiles.filter { it.exists() }
        require(validSources.isNotEmpty()) { "No valid source files to lock into .nxvault" }

        destVaultFile.parentFile?.mkdirs()
        val tempOut = File(destVaultFile.parentFile, "${destVaultFile.name}.tmp")
        val rng = SecureRandom()
        val salt = ByteArray(SALT_BYTES).also { rng.nextBytes(it) }
        val iv = ByteArray(IV_BYTES).also { rng.nextBytes(it) }
        val secretKey = deriveAesKey(passphrase, salt, PBKDF2_ITERATIONS)

        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, secretKey, GCMParameterSpec(GCM_TAG_BITS, iv))

        try {
            DataOutputStream(BufferedOutputStream(FileOutputStream(tempOut))).use { headerOut ->
                headerOut.write(MAGIC)
                headerOut.writeInt(PBKDF2_ITERATIONS)
                headerOut.write(salt)
                headerOut.write(iv)
                headerOut.flush()

                CipherOutputStream(headerOut, cipher).use { cipherOut ->
                    ZipOutputStream(BufferedOutputStream(cipherOut)).use { zos ->
                        for (src in validSources) {
                            addFileOrDirToZip(src, src.name, zos)
                        }
                        zos.finish()
                    }
                }
            }
            if (destVaultFile.exists()) destVaultFile.delete()
            if (!tempOut.renameTo(destVaultFile)) {
                tempOut.copyTo(destVaultFile, overwrite = true)
                tempOut.delete()
            }
            destVaultFile
        } catch (t: Throwable) {
            tempOut.delete()
            throw t
        }
    }

    suspend fun decryptFromNxVault(
        vaultFile: File,
        destDir: File,
        passphrase: String,
    ): List<File> = withContext(Dispatchers.IO) {
        require(vaultFile.isFile) { "Encrypted container not found: ${vaultFile.absolutePath}" }
        require(passphrase.isNotEmpty()) { "Passphrase is required" }
        destDir.mkdirs()
        val canonicalDestDir = destDir.canonicalPath
        val extracted = mutableListOf<File>()

        try {
            DataInputStream(BufferedInputStream(FileInputStream(vaultFile))).use { dis ->
                val magic = ByteArray(MAGIC.size)
                dis.readFully(magic)
                if (!magic.contentEquals(MAGIC)) {
                    error("Invalid .nxvault container header")
                }
                val iterations = dis.readInt().coerceIn(10_000, 1_000_000)
                val salt = ByteArray(SALT_BYTES).also { dis.readFully(it) }
                val iv = ByteArray(IV_BYTES).also { dis.readFully(it) }
                val secretKey = deriveAesKey(passphrase, salt, iterations)

                val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                cipher.init(Cipher.DECRYPT_MODE, secretKey, GCMParameterSpec(GCM_TAG_BITS, iv))

                CipherInputStream(dis, cipher).use { cis ->
                    ZipInputStream(BufferedInputStream(cis)).use { zis ->
                        val buf = ByteArray(32 * 1024)
                        var entry = zis.nextEntry
                        while (entry != null) {
                            val cleanName = entry.name.replace('\\', '/').trimStart('/')
                            val outFile = File(destDir, cleanName)
                            val canonOut = outFile.canonicalPath
                            if (canonOut != canonicalDestDir && !canonOut.startsWith(canonicalDestDir + File.separator)) {
                                error("Security exception: invalid path inside .nxvault ($cleanName)")
                            }
                            if (entry.isDirectory) {
                                outFile.mkdirs()
                            } else {
                                outFile.parentFile?.mkdirs()
                                val finalOutFile = if (outFile.exists()) {
                                    uniqueExtractFile(outFile.parentFile ?: destDir, outFile.name)
                                } else {
                                    outFile
                                }
                                val finalCanon = finalOutFile.canonicalPath
                                if (finalCanon != canonicalDestDir && !finalCanon.startsWith(canonicalDestDir + File.separator)) {
                                    error("Security exception: invalid path inside .nxvault ($cleanName)")
                                }
                                BufferedOutputStream(FileOutputStream(finalOutFile)).use { bos ->
                                    var r: Int
                                    while (zis.read(buf).also { r = it } != -1) {
                                        bos.write(buf, 0, r)
                                    }
                                }
                                extracted.add(finalOutFile)
                            }
                            zis.closeEntry()
                            entry = zis.nextEntry
                        }
                    }
                }
            }
            extracted
        } catch (badTag: AEADBadTagException) {
            extracted.forEach { runCatching { it.delete() } }
            throw IllegalArgumentException("Incorrect .nxvault passphrase or corrupted encrypted container", badTag)
        } catch (t: Throwable) {
            if (t.cause is AEADBadTagException || t.message?.contains("Tag mismatch", ignoreCase = true) == true) {
                extracted.forEach { runCatching { it.delete() } }
                throw IllegalArgumentException("Incorrect .nxvault passphrase or corrupted encrypted container", t)
            }
            throw t
        }
    }

    private fun deriveAesKey(passphrase: String, salt: ByteArray, iterations: Int): SecretKeySpec {
        val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        val spec = PBEKeySpec(passphrase.toCharArray(), salt, iterations, KEY_BITS)
        val bytes = factory.generateSecret(spec).encoded
        return SecretKeySpec(bytes, "AES")
    }

    private fun addFileOrDirToZip(file: File, entryPath: String, zos: ZipOutputStream) {
        if (file.isDirectory) {
            val dirEntry = ZipEntry("${entryPath.trimEnd('/')}/")
            zos.putNextEntry(dirEntry)
            zos.closeEntry()
            file.listFiles()?.forEach { child ->
                addFileOrDirToZip(child, "${entryPath.trimEnd('/')}/${child.name}", zos)
            }
        } else {
            val entry = ZipEntry(entryPath).apply { time = file.lastModified() }
            zos.putNextEntry(entry)
            BufferedInputStream(FileInputStream(file)).use { bis ->
                bis.copyTo(zos, bufferSize = 32 * 1024)
            }
            zos.closeEntry()
        }
    }

    private fun uniqueExtractFile(parent: File, originalName: String): File {
        val dot = originalName.lastIndexOf('.')
        val base = if (dot > 0) originalName.substring(0, dot) else originalName
        val ext = if (dot > 0) originalName.substring(dot) else ""
        var counter = 1
        while (true) {
            val candidate = File(parent, "$base ($counter)$ext")
            if (!candidate.exists()) return candidate
            counter++
        }
    }
}
