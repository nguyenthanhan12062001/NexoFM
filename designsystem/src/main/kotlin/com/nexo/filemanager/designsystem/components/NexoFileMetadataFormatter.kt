package com.nexo.filemanager.designsystem.components

import android.content.Context
import androidx.compose.ui.graphics.Color
import com.nexo.filemanager.core.format.ByteSizeFormatter
import com.nexo.filemanager.core.model.FileEntry
import com.nexo.filemanager.designsystem.R
import java.text.DateFormat
import java.util.Date

object NexoFileMetadataFormatter {
    private val shortDateFormat = object : ThreadLocal<DateFormat>() {
        override fun initialValue(): DateFormat = DateFormat.getDateInstance(DateFormat.SHORT)
    }
    private val shortTimeFormat = object : ThreadLocal<DateFormat>() {
        override fun initialValue(): DateFormat = DateFormat.getTimeInstance(DateFormat.SHORT)
    }

    fun formatBatch(
        context: Context,
        entries: List<FileEntry>,
        showParentPath: Boolean = false,
        showFileSize: Boolean = true,
        showFileDate: Boolean = true,
        showFileTime: Boolean = false,
    ): Map<String, String> {
        if (entries.isEmpty()) return emptyMap()
        val res = context.resources
        val folderLabel = res.getString(R.string.folder_label)
        val cloudLabel = res.getString(R.string.cloud_label)
        val dateFmt = if (showFileDate) shortDateFormat.get() else null
        val timeFmt = if (showFileTime) shortTimeFormat.get() else null

        val result = HashMap<String, String>(entries.size * 2)
        for (entry in entries) {
            result[entry.path] = formatSingle(
                entry = entry,
                showParentPath = showParentPath,
                showFileSize = showFileSize,
                showFileDate = showFileDate,
                showFileTime = showFileTime,
                itemsCountProvider = { count -> res.getString(R.string.browse_items_count, count) },
                folderLabel = folderLabel,
                cloudLabel = cloudLabel,
                dateFormatter = dateFmt,
                timeFormatter = timeFmt,
            )
        }
        return result
    }

    fun formatSingle(
        entry: FileEntry,
        showParentPath: Boolean,
        showFileSize: Boolean,
        showFileDate: Boolean,
        showFileTime: Boolean,
        itemsCountProvider: (Int) -> String,
        folderLabel: String,
        cloudLabel: String,
        dateFormatter: DateFormat? = if (showFileDate) shortDateFormat.get() else null,
        timeFormatter: DateFormat? = if (showFileTime) shortTimeFormat.get() else null,
    ): String {
        val sb = StringBuilder(48)
        fun appendPart(part: String) {
            if (part.isEmpty()) return
            if (sb.isNotEmpty()) sb.append(" · ")
            sb.append(part)
        }
        if (showParentPath) {
            appendPart(entry.parentPath.removePrefix("/storage/emulated/0").ifBlank { "/" })
        }
        if (showFileSize) {
            if (entry.isDirectory) {
                val count = entry.childCount
                if (count != null && entry.sizeBytes > 0L) {
                    appendPart("${itemsCountProvider(count)} · ${ByteSizeFormatter.format(entry.sizeBytes)}")
                } else if (count != null) {
                    appendPart(itemsCountProvider(count))
                } else if (entry.sizeBytes > 0L) {
                    appendPart(ByteSizeFormatter.format(entry.sizeBytes))
                } else {
                    appendPart(folderLabel)
                }
            } else {
                appendPart(ByteSizeFormatter.format(entry.sizeBytes))
            }
        }
        if (entry.modifiedAtMillis > 0L && (showFileDate || showFileTime)) {
            val dateObj = Date(entry.modifiedAtMillis)
            if (showFileDate && dateFormatter != null) {
                appendPart(dateFormatter.format(dateObj))
            }
            if (showFileTime && timeFormatter != null) {
                appendPart(timeFormatter.format(dateObj))
            }
        }
        if (entry.isCloudOnly) {
            appendPart(cloudLabel)
        }
        return sb.toString()
    }
}

fun nexoTagColor(tagColor: Int): Color = when (tagColor) {
    1 -> Color(0xFFEF4444)
    2 -> Color(0xFFF59E0B)
    3 -> Color(0xFF10B981)
    4 -> Color(0xFF3B82F6)
    5 -> Color(0xFF8B5CF6)
    else -> Color.Transparent
}
