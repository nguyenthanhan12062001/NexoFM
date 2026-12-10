package com.nexo.filemanager.core.format

import com.nexo.filemanager.core.model.FileCategory
import java.util.Locale
import kotlin.math.ln
import kotlin.math.pow

object FileClassifier {
    private data class ExtensionMeta(
        val category: FileCategory,
        val mimeType: String,
    )

    private val extMetaMap: Map<String, ExtensionMeta> = buildMap {
        fun putAll(exts: Array<String>, category: FileCategory, mimeFor: (String) -> String) {
            for (ext in exts) {
                put(ext, ExtensionMeta(category, mimeFor(ext)))
            }
        }
        putAll(arrayOf("apk", "apks", "xapk"), FileCategory.APK) {
            if (it == "apk") "application/vnd.android.package-archive" else "application/octet-stream"
        }
        putAll(
            arrayOf("jpg", "jpeg", "png", "gif", "webp", "bmp", "heic", "heif", "svg", "avif", "dng"),
            FileCategory.IMAGES,
        ) {
            when (it) {
                "jpg", "jpeg" -> "image/jpeg"
                "png" -> "image/png"
                "webp" -> "image/webp"
                "gif" -> "image/gif"
                else -> "application/octet-stream"
            }
        }
        putAll(
            arrayOf("mp4", "mkv", "avi", "mov", "webm", "flv", "wmv", "3gp", "m4v", "ts"),
            FileCategory.VIDEOS,
        ) {
            when (it) {
                "mp4" -> "video/mp4"
                "mkv" -> "video/x-matroska"
                else -> "application/octet-stream"
            }
        }
        putAll(
            arrayOf("mp3", "flac", "wav", "aac", "ogg", "m4a", "opus", "wma", "alac"),
            FileCategory.AUDIO,
        ) {
            when (it) {
                "mp3" -> "audio/mpeg"
                "flac" -> "audio/flac"
                else -> "application/octet-stream"
            }
        }
        putAll(
            arrayOf(
                "pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "txt", "md", "markdown", "csv", "tsv",
                "json", "json5", "xml", "kt", "kts", "java", "cpp", "cc", "cxx", "c", "h", "hpp",
                "py", "js", "jsx", "ts", "tsx", "html", "htm", "css", "scss", "less", "yml", "yaml",
                "toml", "log", "ini", "conf", "cfg", "env", "properties", "gradle", "aidl", "sh",
                "bash", "zsh", "bat", "ps1", "sql", "rs", "go", "swift", "rb", "php", "lua", "dart",
                "vue", "pro", "rules", "gitignore", "jks", "keystore", "bks", "p12", "pfx", "pem",
                "cer", "crt", "der", "pub", "asc",
            ),
            FileCategory.DOCUMENTS,
        ) {
            when (it) {
                "pdf" -> "application/pdf"
                "md", "markdown" -> "text/markdown"
                "txt", "log", "ini", "conf", "cfg", "env", "properties", "pro", "rules", "gitignore" -> "text/plain"
                "json", "json5" -> "application/json"
                "xml" -> "text/xml"
                "html", "htm" -> "text/html"
                "css", "scss", "less" -> "text/css"
                "csv", "tsv" -> "text/csv"
                "kt", "kts", "java", "cpp", "cc", "cxx", "c", "h", "hpp", "py", "js", "jsx",
                "ts", "tsx", "yml", "yaml", "toml", "gradle", "aidl", "sh", "bash", "zsh",
                "bat", "ps1", "sql", "rs", "go", "swift", "rb", "php", "lua", "dart", "vue" -> "text/x-source-code"
                "jks", "keystore", "bks" -> "application/x-java-keystore"
                "p12", "pfx" -> "application/x-pkcs12"
                "pem", "cer", "crt", "der" -> "application/x-x509-ca-cert"
                else -> "application/octet-stream"
            }
        }
        putAll(
            arrayOf("zip", "7z", "rar", "tar", "gz", "xz", "bz2", "zst", "tgz", "tbz2", "txz"),
            FileCategory.ARCHIVES,
        ) {
            when (it) {
                "zip" -> "application/zip"
                "7z" -> "application/x-7z-compressed"
                "rar" -> "application/vnd.rar"
                "tar" -> "application/x-tar"
                "gz", "tgz" -> "application/gzip"
                "xz", "txz" -> "application/x-xz"
                "bz2", "tbz2" -> "application/x-bzip2"
                else -> "application/octet-stream"
            }
        }
    }

    private val textPreviewableExts = setOf(
        "txt", "md", "markdown", "json", "json5", "xml", "kt", "kts", "java", "cpp", "cc", "cxx",
        "c", "h", "hpp", "py", "js", "jsx", "ts", "tsx", "html", "htm", "css", "scss", "less",
        "yml", "yaml", "toml", "log", "csv", "tsv", "sh", "bash", "zsh", "bat", "ps1", "gradle",
        "pro", "ini", "conf", "cfg", "env", "properties", "aidl", "sql", "rs", "go", "swift",
        "rb", "php", "lua", "dart", "vue", "rules", "gitignore", "pem", "pub", "asc",
    )

    private val markdownExts = setOf("md", "markdown")
    private val keyStoreExts = setOf("jks", "keystore", "bks", "p12", "pfx", "cer", "crt", "der", "pem")

    fun extractExtension(name: String, isDirectory: Boolean): String {
        if (isDirectory) return ""
        val dot = name.lastIndexOf('.')
        if (dot < 0 || dot == name.length - 1) return ""
        if (dot == 0) {
            val bare = name.substring(1).lowercase(Locale.ROOT)
            return if (bare in textPreviewableExts) bare else ""
        }
        return name.substring(dot + 1).lowercase(Locale.ROOT)
    }

    fun classify(extension: String, isDirectory: Boolean): FileCategory {
        if (isDirectory) return FileCategory.FOLDERS
        if (extension.isEmpty()) return FileCategory.OTHER
        val key = if (hasUpperCaseAscii(extension)) extension.lowercase(Locale.ROOT) else extension
        return extMetaMap[key]?.category ?: FileCategory.OTHER
    }

    fun guessMimeType(extension: String, isDirectory: Boolean): String {
        if (isDirectory) return "vnd.android.document/directory"
        if (extension.isEmpty()) return "application/octet-stream"
        val key = if (hasUpperCaseAscii(extension)) extension.lowercase(Locale.ROOT) else extension
        return extMetaMap[key]?.mimeType ?: "application/octet-stream"
    }

    /**
     * Single-lookup classification & MIME resolution for high-throughput indexing when [extensionLower]
     * has already been normalized to lowercase by [extractExtension].
     */
    fun classifyAndMimeNormalized(extensionLower: String, isDirectory: Boolean): Pair<FileCategory, String> {
        if (isDirectory) return FileCategory.FOLDERS to "vnd.android.document/directory"
        if (extensionLower.isEmpty()) return FileCategory.OTHER to "application/octet-stream"
        val meta = extMetaMap[extensionLower]
        return if (meta != null) meta.category to meta.mimeType else FileCategory.OTHER to "application/octet-stream"
    }

    fun isTextPreviewable(extension: String): Boolean {
        if (extension.isEmpty()) return false
        val key = if (hasUpperCaseAscii(extension)) extension.lowercase(Locale.ROOT) else extension
        return key in textPreviewableExts
    }

    fun isMarkdown(extension: String): Boolean =
        extension.lowercase(Locale.ROOT) in markdownExts

    fun isKeyStoreOrCert(extension: String): Boolean =
        extension.lowercase(Locale.ROOT) in keyStoreExts

    private fun hasUpperCaseAscii(s: String): Boolean {
        for (i in 0 until s.length) {
            val c = s[i]
            if (c in 'A'..'Z') return true
        }
        return false
    }
}

object ByteSizeFormatter {
    private val units = arrayOf("B", "KB", "MB", "GB", "TB")

    fun format(bytes: Long, locale: Locale = Locale.getDefault()): String {
        if (bytes < 1024L) return "$bytes B"
        val exp = (ln(bytes.toDouble()) / ln(1024.0)).toInt().coerceIn(1, units.lastIndex)
        val value = bytes / 1024.0.pow(exp.toDouble())
        return String.format(locale, "%.1f %s", value, units[exp])
    }
}
