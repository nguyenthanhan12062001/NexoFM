package com.nexo.filemanager.core.format

import com.nexo.filemanager.core.model.FileCategory
import java.util.Locale
import kotlin.math.ln
import kotlin.math.pow

object FileClassifier {
    private val imageExts = setOf("jpg", "jpeg", "png", "gif", "webp", "bmp", "heic", "heif", "svg", "avif", "dng")
    private val videoExts = setOf("mp4", "mkv", "avi", "mov", "webm", "flv", "wmv", "3gp", "m4v", "ts")
    private val audioExts = setOf("mp3", "flac", "wav", "aac", "ogg", "m4a", "opus", "wma", "alac")
    private val documentExts = setOf(
        "pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "txt", "md", "csv", "json", "xml",
        "kt", "kts", "java", "cpp", "c", "h", "py", "js", "ts", "html", "css", "yml", "yaml", "toml", "log"
    )
    private val archiveExts = setOf("zip", "7z", "rar", "tar", "gz", "xz", "bz2", "zst", "tgz")

    fun extractExtension(name: String, isDirectory: Boolean): String {
        if (isDirectory) return ""
        val dot = name.lastIndexOf('.')
        if (dot <= 0 || dot == name.length - 1) return ""
        return name.substring(dot + 1).lowercase(Locale.ROOT)
    }

    fun classify(extension: String, isDirectory: Boolean): FileCategory {
        if (isDirectory) return FileCategory.FOLDERS
        return when (extension.lowercase(Locale.ROOT)) {
            "apk", "apks", "xapk" -> FileCategory.APK
            in imageExts -> FileCategory.IMAGES
            in videoExts -> FileCategory.VIDEOS
            in audioExts -> FileCategory.AUDIO
            in documentExts -> FileCategory.DOCUMENTS
            in archiveExts -> FileCategory.ARCHIVES
            else -> FileCategory.OTHER
        }
    }

    fun guessMimeType(extension: String, isDirectory: Boolean): String {
        if (isDirectory) return "vnd.android.document/directory"
        return when (extension.lowercase(Locale.ROOT)) {
            "jpg", "jpeg" -> "image/jpeg"
            "png" -> "image/png"
            "webp" -> "image/webp"
            "gif" -> "image/gif"
            "mp4" -> "video/mp4"
            "mkv" -> "video/x-matroska"
            "mp3" -> "audio/mpeg"
            "flac" -> "audio/flac"
            "pdf" -> "application/pdf"
            "txt", "log", "md" -> "text/plain"
            "json" -> "application/json"
            "xml" -> "text/xml"
            "kt", "java", "cpp", "c", "h", "py", "js", "yml", "yaml" -> "text/x-source-code"
            "zip" -> "application/zip"
            "apk" -> "application/vnd.android.package-archive"
            else -> "application/octet-stream"
        }
    }

    fun isTextPreviewable(extension: String): Boolean {
        val ext = extension.lowercase(Locale.ROOT)
        return ext in setOf(
            "txt", "md", "json", "xml", "kt", "kts", "java", "cpp", "c", "h", "hpp",
            "py", "js", "ts", "html", "css", "yml", "yaml", "toml", "log", "csv", "sh", "gradle", "pro"
        )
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
