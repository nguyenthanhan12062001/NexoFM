package com.nexo.filemanager.app.prefs

import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Locale

/**
 * Cryptographic helper for PIN lock and Security Question answer hashing using salted SHA-256
 * with constant-time verification.
 */
object NexoSecurityManager {

    private const val SALT_BYTES = 16
    private const val ITERATIONS = 4096

    fun hashSecret(rawSecret: String): String {
        val salt = ByteArray(SALT_BYTES)
        SecureRandom().nextBytes(salt)
        val digest = computeIteratedHash(salt, rawSecret)
        val saltHex = salt.joinToString("") { "%02x".format(it) }
        val hashHex = digest.joinToString("") { "%02x".format(it) }
        return "$saltHex:$hashHex"
    }

    fun verifySecret(rawSecret: String, storedSaltAndHash: String): Boolean {
        val parts = storedSaltAndHash.split(':', limit = 2)
        if (parts.size != 2) return false
        val salt = hexToBytes(parts[0]) ?: return false
        val expected = hexToBytes(parts[1]) ?: return false
        val actual = computeIteratedHash(salt, rawSecret)
        return MessageDigest.isEqual(actual, expected)
    }

    fun normalizeSecurityAnswer(answer: String): String =
        answer.trim().replace(Regex("\\s+"), " ").lowercase(Locale.ROOT)

    fun hashSecurityAnswer(answer: String): String =
        hashSecret(normalizeSecurityAnswer(answer))

    fun verifySecurityAnswer(answer: String, storedSaltAndHash: String): Boolean =
        verifySecret(normalizeSecurityAnswer(answer), storedSaltAndHash)

    private fun computeIteratedHash(salt: ByteArray, secret: String): ByteArray {
        val md = MessageDigest.getInstance("SHA-256")
        md.update(salt)
        md.update(secret.toByteArray(Charsets.UTF_8))
        var out = md.digest()
        for (i in 1 until ITERATIONS) {
            md.reset()
            md.update(salt)
            md.update(out)
            out = md.digest()
        }
        return out
    }

    private fun hexToBytes(hex: String): ByteArray? {
        if (hex.isEmpty() || hex.length % 2 != 0) return null
        return runCatching {
            ByteArray(hex.length / 2) { idx ->
                hex.substring(idx * 2, idx * 2 + 2).toInt(16).toByte()
            }
        }.getOrNull()
    }
}
