package com.nexo.filemanager.designsystem.theme

import android.graphics.Typeface
import android.os.Build
import androidx.compose.runtime.Immutable
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import java.io.File
import java.io.RandomAccessFile

enum class CustomFontSlot(val fileStem: String) {
    REGULAR("regular"),
    MEDIUM("medium"),
    SEMIBOLD("semibold"),
    BOLD("bold"),
}

@Immutable
data class CustomFontConfig(
    val displayName: String = "",
    val regularPath: String = "",
    val mediumPath: String = "",
    val semiBoldPath: String = "",
    val boldPath: String = "",
    val isVariableWeight: Boolean = false,
) {
    val isActive: Boolean
        get() = regularPath.isNotBlank()

    fun pathFor(slot: CustomFontSlot): String = when (slot) {
        CustomFontSlot.REGULAR -> regularPath
        CustomFontSlot.MEDIUM -> mediumPath
        CustomFontSlot.SEMIBOLD -> semiBoldPath
        CustomFontSlot.BOLD -> boldPath
    }
}

data class FontFileInspection(
    val isValidSfnt: Boolean,
    val isVariableWeight: Boolean,
)

/**
 * Inspects the SFNT header of a .ttf / .otf file to confirm it is a valid font container
 * and checks whether it includes the OpenType `fvar` table (variable font axes).
 */
fun inspectFontFile(file: File): FontFileInspection {
    if (!file.exists() || !file.isFile || file.length() < 12L) {
        return FontFileInspection(isValidSfnt = false, isVariableWeight = false)
    }
    return runCatching {
        RandomAccessFile(file, "r").use { raf ->
            val sfntVersion = raf.readInt()
            val isValidVersion = sfntVersion == 0x00010000 || // TrueType
                sfntVersion == 0x4F54544F || // 'OTTO' OpenType CFF
                sfntVersion == 0x74727565 || // 'true' Apple TrueType
                sfntVersion == 0x74797031    // 'typ1'
            if (!isValidVersion) {
                return@use FontFileInspection(isValidSfnt = false, isVariableWeight = false)
            }
            val numTables = raf.readUnsignedShort()
            if (numTables <= 0 || numTables > 512) {
                return@use FontFileInspection(isValidSfnt = false, isVariableWeight = false)
            }
            // Skip searchRange, entrySelector, rangeShift (6 bytes)
            raf.skipBytes(6)
            val tagBytes = ByteArray(4)
            var hasFvar = false
            val maxTableBytes = 12L + numTables.toLong() * 16L
            if (file.length() < maxTableBytes) {
                return@use FontFileInspection(isValidSfnt = false, isVariableWeight = false)
            }
            for (i in 0 until numTables) {
                raf.readFully(tagBytes)
                if (tagBytes[0] == 'f'.code.toByte() &&
                    tagBytes[1] == 'v'.code.toByte() &&
                    tagBytes[2] == 'a'.code.toByte() &&
                    tagBytes[3] == 'r'.code.toByte()
                ) {
                    hasFvar = true
                    break
                }
                // Skip checksum (4), offset (4), length (4)
                raf.skipBytes(12)
            }
            FontFileInspection(isValidSfnt = true, isVariableWeight = hasFvar)
        }
    }.getOrDefault(FontFileInspection(isValidSfnt = false, isVariableWeight = false))
}

/**
 * Safely constructs a Compose [FontFamily] from user-imported font files.
 * Returns `null` if the primary file is missing or cannot be loaded by Android.
 */
fun buildCustomFontFamily(config: CustomFontConfig): FontFamily? {
    if (!config.isActive) return null
    val regularFile = File(config.regularPath)
    if (!regularFile.exists() || !regularFile.canRead()) return null

    // Verify native Typeface loading up front so a corrupt file falls back cleanly.
    val regularTypeface = runCatching { Typeface.createFromFile(regularFile) }.getOrNull() ?: return null
    if (regularTypeface === Typeface.DEFAULT && regularFile.length() == 0L) return null

    val mediumFile = config.mediumPath.takeIf { it.isNotBlank() }?.let(::File)?.takeIf { it.exists() && it.canRead() }
    val semiBoldFile = config.semiBoldPath.takeIf { it.isNotBlank() }?.let(::File)?.takeIf { it.exists() && it.canRead() }
    val boldFile = config.boldPath.takeIf { it.isNotBlank() }?.let(::File)?.takeIf { it.exists() && it.canRead() }

    val fonts = buildList {
        val supportsVariation = config.isVariableWeight && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O

        if (supportsVariation) {
            add(fileFont(regularFile, FontWeight.Normal, useWeightVariation = true))
            add(
                if (mediumFile != null) fileFont(mediumFile, FontWeight.Medium, useWeightVariation = false)
                else fileFont(regularFile, FontWeight.Medium, useWeightVariation = true),
            )
            add(
                if (semiBoldFile != null) fileFont(semiBoldFile, FontWeight.SemiBold, useWeightVariation = false)
                else fileFont(regularFile, FontWeight.SemiBold, useWeightVariation = true),
            )
            add(
                if (boldFile != null) fileFont(boldFile, FontWeight.Bold, useWeightVariation = false)
                else fileFont(regularFile, FontWeight.Bold, useWeightVariation = true),
            )
        } else {
            add(fileFont(regularFile, FontWeight.Normal, useWeightVariation = false))
            mediumFile?.let { add(fileFont(it, FontWeight.Medium, useWeightVariation = false)) }
            semiBoldFile?.let { add(fileFont(it, FontWeight.SemiBold, useWeightVariation = false)) }
            boldFile?.let { add(fileFont(it, FontWeight.Bold, useWeightVariation = false)) }
        }
    }

    return runCatching { FontFamily(fonts) }.getOrNull()
}

private fun fileFont(
    file: File,
    weight: FontWeight,
    useWeightVariation: Boolean,
): Font = if (useWeightVariation) {
    Font(
        file = file,
        weight = weight,
        style = FontStyle.Normal,
        variationSettings = FontVariation.Settings(
            weight = weight,
            style = FontStyle.Normal,
        ),
    )
} else {
    Font(
        file = file,
        weight = weight,
        style = FontStyle.Normal,
    )
}
