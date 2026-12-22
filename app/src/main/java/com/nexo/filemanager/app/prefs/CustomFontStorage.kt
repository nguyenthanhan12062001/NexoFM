package com.nexo.filemanager.app.prefs

import android.content.Context
import android.graphics.Typeface
import android.net.Uri
import android.provider.OpenableColumns
import com.nexo.filemanager.designsystem.theme.CustomFontSlot
import com.nexo.filemanager.designsystem.theme.inspectFontFile
import java.io.File
import java.io.FileOutputStream

sealed interface CustomFontImportResult {
    data class Success(
        val displayName: String,
        val filePath: String,
        val isVariableWeight: Boolean,
    ) : CustomFontImportResult

    data object TooLarge : CustomFontImportResult
    data object InvalidFormat : CustomFontImportResult
    data object IoError : CustomFontImportResult
}

object CustomFontStorage {
    const val MAX_FONT_FILE_BYTES: Long = 15L * 1024L * 1024L
    private const val FONTS_DIR_NAME = "custom_fonts"
    private val ALLOWED_EXTENSIONS = setOf("ttf", "otf")

    private fun fontsDir(context: Context): File =
        File(context.filesDir, FONTS_DIR_NAME).apply { mkdirs() }

    /**
     * Streams a user-selected font URI into internal app storage, validates its SFNT header,
     * detects variable weight (`fvar`) support, and verifies Android Typeface loading.
     * Replaces the previous file for [slot] using a unique timestamped filename so Compose
     * never serves stale cached glyphs.
     */
    fun importFromUri(
        context: Context,
        uri: Uri,
        slot: CustomFontSlot,
        oldSlotPath: String,
    ): CustomFontImportResult {
        val dir = fontsDir(context)
        val rawName = resolveDisplayName(context, uri).ifBlank { "custom_${slot.fileStem}.ttf" }
        val ext = rawName.substringAfterLast('.', "").lowercase()
        val targetExt = if (ext in ALLOWED_EXTENSIONS) ext else "ttf"
        val cleanDisplayName = rawName.substringBeforeLast('.').ifBlank { rawName }

        val tempFile = File(dir, "tmp_${slot.fileStem}_${System.currentTimeMillis()}.$targetExt")
        return try {
            val copiedBytes = copyWithLimit(context, uri, tempFile, MAX_FONT_FILE_BYTES)
                ?: return CustomFontImportResult.TooLarge
            if (copiedBytes < 12L) {
                return CustomFontImportResult.InvalidFormat
            }

            val inspection = inspectFontFile(tempFile)
            if (!inspection.isValidSfnt) {
                return CustomFontImportResult.InvalidFormat
            }

            val typeface = runCatching { Typeface.createFromFile(tempFile) }.getOrNull()
                ?: return CustomFontImportResult.InvalidFormat
            if (typeface === Typeface.DEFAULT) {
                // On some devices broken fonts silently return Typeface.DEFAULT; double-check size.
                if (tempFile.length() < 1024L) {
                    return CustomFontImportResult.InvalidFormat
                }
            }

            val finalFile = File(dir, "font_${slot.fileStem}_${System.currentTimeMillis()}.$targetExt")
            if (!tempFile.renameTo(finalFile)) {
                tempFile.copyTo(finalFile, overwrite = true)
                tempFile.delete()
            }

            deleteOwnedFile(context, oldSlotPath)
            CustomFontImportResult.Success(
                displayName = cleanDisplayName,
                filePath = finalFile.absolutePath,
                isVariableWeight = inspection.isVariableWeight,
            )
        } catch (_: Exception) {
            CustomFontImportResult.IoError
        } finally {
            if (tempFile.exists()) {
                tempFile.delete()
            }
        }
    }

    fun deleteOwnedFile(context: Context, path: String) {
        if (path.isBlank()) return
        val dir = fontsDir(context).canonicalFile
        val target = File(path).canonicalFile
        if (target.parentFile == dir && target.exists()) {
            runCatching { target.delete() }
        }
    }

    fun clearAllFonts(context: Context) {
        val dir = File(context.filesDir, FONTS_DIR_NAME)
        if (!dir.exists()) return
        dir.listFiles()?.forEach { file ->
            runCatching { file.delete() }
        }
    }

    private fun copyWithLimit(
        context: Context,
        uri: Uri,
        dest: File,
        maxBytes: Long,
    ): Long? {
        val input = context.contentResolver.openInputStream(uri) ?: throw IllegalStateException("Cannot open URI")
        input.use { stream ->
            FileOutputStream(dest).use { out ->
                val buffer = ByteArray(16 * 1024)
                var total = 0L
                while (true) {
                    val read = stream.read(buffer)
                    if (read <= 0) break
                    total += read
                    if (total > maxBytes) return null
                    out.write(buffer, 0, read)
                }
                out.flush()
                return total
            }
        }
    }

    private fun resolveDisplayName(context: Context, uri: Uri): String {
        return runCatching {
            context.contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME),
                null,
                null,
                null,
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) cursor.getString(idx).orEmpty() else ""
                } else {
                    ""
                }
            }.orEmpty()
        }.getOrDefault("")
    }
}
