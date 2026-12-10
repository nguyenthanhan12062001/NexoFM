package com.nexo.filemanager.fileaccess

import com.nexo.filemanager.core.model.KeyStoreAliasEntry
import com.nexo.filemanager.core.model.KeyStoreInspectResult
import java.io.BufferedInputStream
import java.io.ByteArrayInputStream
import java.io.DataInputStream
import java.io.File
import java.io.FileInputStream
import java.security.KeyStore
import java.security.MessageDigest
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate

/**
 * Inspects Java KeyStore (.jks / .keystore), PKCS#12 (.p12 / .pfx), BKS (.bks),
 * and X.509 certificates (.cer / .crt / .der / .pem) on Android.
 * Includes a pure-Kotlin JKS binary parser because Android's security providers omit SUN JKS.
 */
object KeyStoreInspector {

    private const val JKS_MAGIC = -17957139 // 0xFEEDFEED

    fun inspect(file: File, password: String? = null): KeyStoreInspectResult {
        if (!file.exists() || !file.canRead()) {
            return KeyStoreInspectResult(format = "Unknown", errorMessage = "Cannot read file")
        }
        val ext = file.extension.lowercase()
        return when (ext) {
            "pem", "cer", "crt", "der" -> inspectCertificateFile(file)
            "p12", "pfx" -> inspectJavaKeyStoreProvider(file, "PKCS12", password)
            "bks" -> inspectJavaKeyStoreProvider(file, "BKS", password)
            "jks", "keystore" -> inspectJksOrFallback(file, password)
            else -> inspectJksOrFallback(file, password)
        }
    }

    private fun inspectCertificateFile(file: File): KeyStoreInspectResult {
        return runCatching {
            val factory = CertificateFactory.getInstance("X.509")
            val certs = BufferedInputStream(FileInputStream(file)).use { bis ->
                factory.generateCertificates(bis).filterIsInstance<X509Certificate>()
            }
            if (certs.isEmpty()) {
                return KeyStoreInspectResult(
                    format = "X.509 Certificate",
                    errorMessage = "No valid X.509 certificates found",
                )
            }
            val aliases = certs.mapIndexed { idx, cert ->
                toAliasEntry("cert_${idx + 1}", "X509Certificate", cert)
            }
            KeyStoreInspectResult(
                format = "X.509 Certificate",
                requiresPassword = false,
                passwordAccepted = true,
                aliases = aliases,
            )
        }.getOrElse { err ->
            KeyStoreInspectResult(
                format = "X.509 Certificate",
                errorMessage = err.message ?: "Failed to parse certificate",
            )
        }
    }

    private fun inspectJavaKeyStoreProvider(
        file: File,
        type: String,
        password: String?,
    ): KeyStoreInspectResult {
        val pwdChars = password?.toCharArray()
        return runCatching {
            val ks = KeyStore.getInstance(type)
            FileInputStream(file).use { fis ->
                ks.load(fis, pwdChars)
            }
            val entries = mutableListOf<KeyStoreAliasEntry>()
            val aliases = ks.aliases()
            while (aliases.hasMoreElements()) {
                val alias = aliases.nextElement()
                val cert = ks.getCertificate(alias) as? X509Certificate
                val entryType = when {
                    ks.isKeyEntry(alias) -> "PrivateKeyEntry"
                    ks.isCertificateEntry(alias) -> "TrustedCertEntry"
                    else -> "KeyStoreEntry"
                }
                if (cert != null) {
                    entries.add(toAliasEntry(alias, entryType, cert))
                } else {
                    entries.add(KeyStoreAliasEntry(alias = alias, entryType = entryType))
                }
            }
            KeyStoreInspectResult(
                format = type,
                requiresPassword = true,
                passwordAccepted = true,
                aliases = entries,
            )
        }.getOrElse { err ->
            KeyStoreInspectResult(
                format = type,
                requiresPassword = true,
                passwordAccepted = false,
                errorMessage = err.message ?: "Password required or invalid keystore",
            )
        }
    }

    private fun inspectJksOrFallback(file: File, password: String?): KeyStoreInspectResult {
        val jksAttempt = runCatching { parseJksBinary(file, password) }
        val res = jksAttempt.getOrNull()
        if (res != null && res.errorMessage != "NOT_JKS_MAGIC") {
            return res
        }
        // Fallback: some .keystore files are actually PKCS12 or BKS
        val pkcs12 = inspectJavaKeyStoreProvider(file, "PKCS12", password)
        if (pkcs12.passwordAccepted) return pkcs12
        val bks = inspectJavaKeyStoreProvider(file, "BKS", password)
        if (bks.passwordAccepted) return bks
        return res ?: pkcs12
    }

    private fun parseJksBinary(file: File, password: String?): KeyStoreInspectResult {
        DataInputStream(BufferedInputStream(FileInputStream(file))).use { dis ->
            val magic = dis.readInt()
            if (magic != JKS_MAGIC) {
                return KeyStoreInspectResult(format = "JKS", errorMessage = "NOT_JKS_MAGIC")
            }
            val version = dis.readInt()
            if (version != 1 && version != 2) {
                return KeyStoreInspectResult(format = "JKS", errorMessage = "Unsupported JKS version: $version")
            }

            val count = dis.readInt()
            if (count < 0 || count > 10_000) {
                return KeyStoreInspectResult(format = "JKS", errorMessage = "Invalid entry count: $count")
            }

            val certFactory = CertificateFactory.getInstance("X.509")
            val entries = ArrayList<KeyStoreAliasEntry>(count)

            for (i in 0 until count) {
                val tag = dis.readInt()
                val alias = dis.readUTF()
                val timestamp = dis.readLong()
                when (tag) {
                    1 -> { // PrivateKeyEntry
                        val keyLen = dis.readInt()
                        if (keyLen < 0 || keyLen > 1024 * 1024) {
                            return KeyStoreInspectResult(format = "JKS v$version", errorMessage = "Invalid key payload")
                        }
                        dis.skipBytes(keyLen)
                        val chainLen = dis.readInt()
                        var firstCert: X509Certificate? = null
                        for (c in 0 until chainLen.coerceIn(0, 64)) {
                            if (version == 2) {
                                dis.readUTF() // cert type e.g. "X.509"
                            }
                            val certBytesLen = dis.readInt()
                            if (certBytesLen > 0 && certBytesLen < 1024 * 1024) {
                                val certBytes = ByteArray(certBytesLen)
                                dis.readFully(certBytes)
                                if (firstCert == null) {
                                    firstCert = runCatching {
                                        certFactory.generateCertificate(ByteArrayInputStream(certBytes)) as? X509Certificate
                                    }.getOrNull()
                                }
                            }
                        }
                        if (firstCert != null) {
                            entries.add(toAliasEntry(alias, "PrivateKeyEntry", firstCert))
                        } else {
                            entries.add(
                                KeyStoreAliasEntry(
                                    alias = alias,
                                    entryType = "PrivateKeyEntry",
                                    validFromMillis = timestamp,
                                )
                            )
                        }
                    }
                    2 -> { // TrustedCertEntry
                        if (version == 2) {
                            dis.readUTF()
                        }
                        val certBytesLen = dis.readInt()
                        var cert: X509Certificate? = null
                        if (certBytesLen > 0 && certBytesLen < 1024 * 1024) {
                            val certBytes = ByteArray(certBytesLen)
                            dis.readFully(certBytes)
                            cert = runCatching {
                                certFactory.generateCertificate(ByteArrayInputStream(certBytes)) as? X509Certificate
                            }.getOrNull()
                        }
                        if (cert != null) {
                            entries.add(toAliasEntry(alias, "TrustedCertEntry", cert))
                        } else {
                            entries.add(
                                KeyStoreAliasEntry(
                                    alias = alias,
                                    entryType = "TrustedCertEntry",
                                    validFromMillis = timestamp,
                                )
                            )
                        }
                    }
                    else -> {
                        return KeyStoreInspectResult(format = "JKS v$version", errorMessage = "Unknown entry tag: $tag")
                    }
                }
            }

            // Note: JKS metadata/public cert chain is readable without password; integrity digest (20-byte SHA-1) uses password
            val hasPassword = !password.isNullOrEmpty()
            return KeyStoreInspectResult(
                format = "JKS v$version",
                requiresPassword = !hasPassword,
                passwordAccepted = true,
                aliases = entries,
            )
        }
    }

    private fun toAliasEntry(alias: String, entryType: String, cert: X509Certificate): KeyStoreAliasEntry {
        val encoded = runCatching { cert.encoded }.getOrDefault(ByteArray(0))
        return KeyStoreAliasEntry(
            alias = alias,
            entryType = entryType,
            algorithm = "${cert.sigAlgName} (${cert.publicKey.algorithm})",
            subject = cert.subjectX500Principal.name,
            issuer = cert.issuerX500Principal.name,
            validFromMillis = cert.notBefore.time,
            validUntilMillis = cert.notAfter.time,
            sha1Fingerprint = digestColonHex(encoded, "SHA-1"),
            sha256Fingerprint = digestColonHex(encoded, "SHA-256"),
        )
    }

    private fun digestColonHex(bytes: ByteArray, algo: String): String {
        if (bytes.isEmpty()) return ""
        val digest = MessageDigest.getInstance(algo).digest(bytes)
        return digest.joinToString(":") { "%02X".format(it) }
    }
}
