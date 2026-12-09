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
                "pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "txt", "md", "csv", "json", "xml",
                "kt", "kts", "java", "cpp", "c", "h", "py", "js", "ts", "html", "css", "yml", "yaml", "toml", "log",
            ),
            FileCategory.DOCUMENTS,
        ) {
            when (it) {
                "pdf" -> "application/pdf"
                "txt", "log", "md" -> "text/plain"
                "json" -> "application/json"
                "xml" -> "text/xml"
                "kt", "java", "cpp", "c", "h", "py", "js", "yml", "yaml" -> "text/x-source-code"
                else -> "application/octet-stream"
            }
        }
        putAll(
            arrayOf("zip", "7z", "rar", "tar", "gz", "xz", "bz2", "zst", "tgz"),
            FileCategory.ARCHIVES,
        ) {
            if (it == "zip") "application/zip" else "application/octet-stream"
        }
    }

    private val textPreviewableExts = setOf(
        "txt", "md", "json", "xml", "kt", "kts", "java", "cpp", "c", "h", "hpp",
        "py", "js", "ts", "html", "css", "yml", "yaml", "toml", "log", "csv", "sh", "gradle", "pro",
    )

    fun extractExtension(name: String, isDirectory: Boolean): String {
        if (isDirectory) return ""
        val dot = name.lastIndexOf('.')
        if (dot <= 0 || dot == name.length - 1) return ""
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
