package com.nexo.filemanager.app.prefs

import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Locale
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/**
 * Cryptographic helper for PIN lock and Security Question answer hashing using
 * PBKDF2WithHmacSHA256 (100,000 iterations) with constant-time verification and
 * backward-compatible verification of legacy iterated SHA-256 hashes.
 */
object NexoSecurityManager {

    private const val SALT_BYTES = 16
    private const val LEGACY_ITERATIONS = 4096
    private const val PBKDF2_PREFIX = "pbkdf2"
    internal const val PBKDF2_ITERATIONS = 100_000
    private const val PBKDF2_KEY_BITS = 256

    fun hashSecret(rawSecret: String): String {
        val salt = ByteArray(SALT_BYTES)
        SecureRandom().nextBytes(salt)
        val digest = computePbkdf2Hash(salt, rawSecret, PBKDF2_ITERATIONS)
        val saltHex = salt.joinToString("") { "%02x".format(it) }
        val hashHex = digest.joinToString("") { "%02x".format(it) }
        return "$PBKDF2_PREFIX$$PBKDF2_ITERATIONS$$saltHex$$hashHex"
    }

    fun verifySecret(rawSecret: String, storedSaltAndHash: String): Boolean {
        if (storedSaltAndHash.startsWith("$PBKDF2_PREFIX$")) {
            val parts = storedSaltAndHash.split('$')
            if (parts.size != 4) return false
            val iterations = parts[1].toIntOrNull()?.coerceIn(10_000, 1_000_000) ?: return false
            val salt = hexToBytes(parts[2]) ?: return false
            val expected = hexToBytes(parts[3]) ?: return false
            val actual = computePbkdf2Hash(salt, rawSecret, iterations)
            return MessageDigest.isEqual(actual, expected)
        }
        val parts = storedSaltAndHash.split(':', limit = 2)
        if (parts.size != 2) return false
        val salt = hexToBytes(parts[0]) ?: return false
        val expected = hexToBytes(parts[1]) ?: return false
        val actual = computeLegacyIteratedHash(salt, rawSecret)
        return MessageDigest.isEqual(actual, expected)
    }

    fun normalizeSecurityAnswer(answer: String): String =
        answer.trim().replace(Regex("\\s+"), " ").lowercase(Locale.ROOT)

    fun hashSecurityAnswer(answer: String): String =
        hashSecret(normalizeSecurityAnswer(answer))

    fun verifySecurityAnswer(answer: String, storedSaltAndHash: String): Boolean =
        verifySecret(normalizeSecurityAnswer(answer), storedSaltAndHash)

    private fun computePbkdf2Hash(salt: ByteArray, secret: String, iterations: Int): ByteArray {
        val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        val spec = PBEKeySpec(secret.toCharArray(), salt, iterations, PBKDF2_KEY_BITS)
        return try {
            factory.generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }

    private fun computeLegacyIteratedHash(salt: ByteArray, secret: String): ByteArray {
        val md = MessageDigest.getInstance("SHA-256")
        md.update(salt)
        md.update(secret.toByteArray(Charsets.UTF_8))
        var out = md.digest()
        for (i in 1 until LEGACY_ITERATIONS) {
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
