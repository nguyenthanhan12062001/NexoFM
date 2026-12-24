package com.nexo.filemanager.fileaccess

import java.io.File
import java.util.Locale

internal object WebServerDirectoryRenderer {

    fun isProtectedDbFile(name: String): Boolean {
        val lower = name.lowercase(Locale.ROOT)
        return lower.endsWith(".sqlite") ||
            lower.endsWith(".sqlite3") ||
            lower.endsWith(".db") ||
            lower.endsWith(".db-wal") ||
            lower.endsWith(".db-shm") ||
            lower.endsWith(".ini")
    }

    fun buildDirectoryListingHtml(decodedPath: String, dir: File): String {
        val safeTitle = escapeHtml(decodedPath.ifBlank { "/" })
        val children = dir.listFiles()
            ?.sortedWith(compareBy({ !it.isDirectory }, { it.name.lowercase(Locale.ROOT) }))
            .orEmpty()
        return buildString {
            append("<!doctype html><html><head><meta charset='utf-8'><title>Index of $safeTitle</title>")
            append("<style>body{font-family:sans-serif;padding:24px;background:#0f172a;color:#e2e8f0}a{color:#38bdf8;text-decoration:none}li{margin:6px 0}</style></head>")
            append("<body><h2>Index of $safeTitle</h2><ul>")
            if (decodedPath != "/") {
                append("<li><a href='../'>../</a></li>")
            }
            for (child in children) {
                if (child.name.startsWith(".")) continue
                val suffix = if (child.isDirectory) "/" else ""
                val escName = escapeHtml(child.name + suffix)
                append("<li><a href='$escName'>$escName</a></li>")
            }
            append("</ul></body></html>")
        }
    }

    private fun escapeHtml(raw: String): String = raw
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")
}
