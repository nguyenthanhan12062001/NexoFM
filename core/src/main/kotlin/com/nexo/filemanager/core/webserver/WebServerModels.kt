package com.nexo.filemanager.core.webserver

import kotlinx.serialization.Serializable
import java.security.MessageDigest
import java.security.SecureRandom

@Serializable
enum class WebHostingMode {
    STATIC,
    PHP,
}

@Serializable
data class PhpConfig(
    val memoryLimitMb: Int = 128,
    val maxExecutionTimeSec: Int = 30,
    val uploadMaxFilesizeMb: Int = 32,
    val postMaxSizeMb: Int = 32,
    val displayErrors: Boolean = false,
    val sessionGcMaxLifetimeSec: Int = 1440,
    val customIniDirectives: String = "",
)

@Serializable
data class WebAuthConfig(
    val enabled: Boolean = false,
    val username: String = "admin",
    val passwordSaltAndHash: String = "",
)

@Serializable
data class WebsiteProfile(
    val id: String,
    val name: String,
    val rootPath: String,
    val mode: WebHostingMode = WebHostingMode.STATIC,
    val port: Int = 8080,
    val defaultDocument: String = "index.html",
    val directoryListing: Boolean = false,
    val bindLanOnly: Boolean = true,
    val autoStart: Boolean = false,
    val phpConfig: PhpConfig = PhpConfig(),
    val authConfig: WebAuthConfig = WebAuthConfig(),
) {
    fun resolvedDefaultDocument(): String {
        val clean = defaultDocument.trim().trimStart('/')
        if (clean.isNotEmpty()) return clean
        return if (mode == WebHostingMode.PHP) "index.php" else "index.html"
    }
}

data class PhpRuntimeInfo(
    val isAvailable: Boolean = false,
    val binaryPath: String = "",
    val versionString: String = "",
    val sapiName: String = "",
    val extensions: List<String> = emptyList(),
    val abi: String = "",
    val diagnosticMessage: String = "",
)

enum class DatabaseEngineType {
    SQLITE,
    MARIADB_PLANNED,
}

data class DatabaseStatusInfo(
    val sqliteAvailable: Boolean = false,
    val sqliteVersion: String = "",
    val pdoSqliteAvailable: Boolean = false,
    val databaseFiles: List<String> = emptyList(),
    val mariaDbStatus: String = "MariaDB / MySQL (Future Expansion)",
)

data class WebRequestLogEntry(
    val timestampMillis: Long,
    val method: String,
    val path: String,
    val statusCode: Int,
    val durationMs: Long,
    val clientIp: String,
    val handlerType: String,
    val detail: String = "",
)

data class WebServerRuntimeStatus(
    val isRunning: Boolean = false,
    val activeProfileId: String? = null,
    val activeProfileName: String = "",
    val mode: WebHostingMode = WebHostingMode.STATIC,
    val rootPath: String = "",
    val port: Int = 8080,
    val lanIp: String = "",
    val accessUrl: String = "",
    val totalRequests: Long = 0L,
    val activeConnections: Int = 0,
    val errorRequests: Long = 0L,
    val lastError: String? = null,
    val phpRuntime: PhpRuntimeInfo = PhpRuntimeInfo(),
    val databaseStatus: DatabaseStatusInfo = DatabaseStatusInfo(),
)

/**
 * Salted iterated SHA-256 hashing for Web Server HTTP Basic Auth passwords so no plaintext credentials are stored.
 */
object WebAuthCredentialCodec {
    private const val SALT_BYTES = 16
    private const val ITERATIONS = 4096

    fun hashPassword(rawPassword: String): String {
        val salt = ByteArray(SALT_BYTES)
        SecureRandom().nextBytes(salt)
        val digest = iterateHash(salt, rawPassword)
        val saltHex = salt.joinToString("") { "%02x".format(it) }
        val hashHex = digest.joinToString("") { "%02x".format(it) }
        return "$saltHex:$hashHex"
    }

    fun verifyPassword(rawPassword: String, storedSaltAndHash: String): Boolean {
        val parts = storedSaltAndHash.split(':', limit = 2)
        if (parts.size != 2) return false
        val salt = hexToBytes(parts[0]) ?: return false
        val expected = hexToBytes(parts[1]) ?: return false
        val actual = iterateHash(salt, rawPassword)
        return MessageDigest.isEqual(actual, expected)
    }

    private fun iterateHash(salt: ByteArray, secret: String): ByteArray {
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
