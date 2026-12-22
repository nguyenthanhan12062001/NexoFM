package com.nexo.filemanager.designsystem.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Article
import androidx.compose.material.icons.automirrored.rounded.InsertDriveFile
import androidx.compose.material.icons.rounded.Android
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.Slideshow
import androidx.compose.material.icons.rounded.TableChart
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.VideoFile
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nexo.filemanager.core.model.FileCategory
import com.nexo.filemanager.core.model.FileEntry
import com.nexo.filemanager.designsystem.theme.LocalNexoCategories
import com.nexo.filemanager.designsystem.theme.LocalNexoIconStyle

@Composable
fun categoryIconAndTint(category: FileCategory): Pair<ImageVector, Color> {
    val palette = LocalNexoCategories.current
    return when (category) {
        FileCategory.FOLDERS -> Icons.Rounded.Folder to palette.folderTint
        FileCategory.DOWNLOADS -> Icons.Rounded.Download to palette.codeTint
        FileCategory.IMAGES -> Icons.Rounded.Image to palette.imageTint
        FileCategory.VIDEOS -> Icons.Rounded.VideoFile to palette.videoTint
        FileCategory.AUDIO -> Icons.Rounded.AudioFile to palette.audioTint
        FileCategory.DOCUMENTS -> Icons.Rounded.Description to palette.docTint
        FileCategory.ARCHIVES -> Icons.Rounded.FolderZip to palette.archiveTint
        FileCategory.APK -> Icons.Rounded.Android to palette.apkTint
        FileCategory.OTHER -> Icons.AutoMirrored.Rounded.InsertDriveFile to palette.docTint
    }
}

@Composable
fun entryIconAndTint(entry: FileEntry): Pair<ImageVector, Color> {
    val palette = LocalNexoCategories.current
    if (entry.isDirectory) return Icons.Rounded.Folder to palette.folderTint
    val ext = entry.extension.lowercase()
    return when (ext) {
        "pdf" -> Icons.Rounded.PictureAsPdf to palette.pdfTint
        "md", "markdown" -> Icons.AutoMirrored.Rounded.Article to palette.docTint
        "jks", "keystore", "bks", "p12", "pfx" -> Icons.Rounded.Key to palette.archiveTint
        "pem", "cer", "crt", "der", "pub", "asc" -> Icons.Rounded.VerifiedUser to palette.apkTint
        "ppt", "pptx", "odp", "key" -> Icons.Rounded.Slideshow to palette.pdfTint
        "xls", "xlsx", "csv", "tsv", "ods" -> Icons.Rounded.TableChart to palette.apkTint
        "kt", "kts", "java", "cpp", "cc", "cxx", "c", "h", "hpp", "py", "js", "jsx", "ts", "tsx",
        "json", "json5", "xml", "yaml", "yml", "toml", "html", "htm", "css", "scss", "less",
        "sh", "bash", "zsh", "bat", "ps1", "sql", "gradle", "aidl", "rs", "go", "swift", "rb",
        "php", "lua", "dart", "vue", "ini", "conf", "cfg", "env", "properties", "pro", "rules" ->
            Icons.Rounded.Code to palette.codeTint
        else -> categoryIconAndTint(entry.category)
    }
}

private fun smartFolderBadge(folderName: String): ImageVector? {
    return when (folderName.lowercase()) {
        "download", "downloads" -> Icons.Rounded.Download
        "dcim", "pictures", "photos", "camera", "screenshots" -> Icons.Rounded.PhotoLibrary
        "music", "audio", "ringtones", "podcasts", "alarms" -> Icons.Rounded.MusicNote
        "movies", "videos", "video" -> Icons.Rounded.Movie
        "documents", "docs" -> Icons.Rounded.Description
        "android", "apk", "apks" -> Icons.Rounded.Android
        else -> null
    }
}

private fun shortExtensionBadge(ext: String): String? {
    val clean = ext.trim().lowercase()
    return when (clean) {
        "pdf", "zip", "rar", "7z", "tar", "gz", "apk", "xapk", "doc", "docx",
        "xls", "xlsx", "ppt", "pptx", "mp3", "wav", "flac", "mp4", "mkv",
        "jpg", "png", "webp", "json", "xml", "txt", "md", "sql", "sh", "kt", "py", "js" ->
            clean.uppercase()
        else -> null
    }
}

@Composable
fun NexoFileBadgeIcon(
    category: FileCategory,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    boxSize: Dp = 42.dp,
) {
    val (icon, tint) = categoryIconAndTint(category)
    val iconStyle = LocalNexoIconStyle.current
    if (category == FileCategory.FOLDERS && iconStyle != "Minimal") {
        NexoSolidFolderIcon(
            tint = tint,
            badgeIcon = null,
            classicStyle = iconStyle == "Classic",
            contentDescription = contentDescription,
            modifier = modifier,
            boxSize = boxSize,
        )
    } else {
        NexoTintedIconBox(
            icon = icon,
            tint = tint,
            badgeText = null,
            minimal = iconStyle == "Minimal",
            contentDescription = contentDescription,
            modifier = modifier,
            boxSize = boxSize,
        )
    }
}

@Composable
fun NexoFileBadgeIcon(
    entry: FileEntry,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    boxSize: Dp = 42.dp,
) {
    val (icon, tint) = entryIconAndTint(entry)
    val iconStyle = LocalNexoIconStyle.current
    if (entry.isDirectory && iconStyle != "Minimal") {
        NexoSolidFolderIcon(
            tint = tint,
            badgeIcon = smartFolderBadge(entry.name),
            classicStyle = iconStyle == "Classic",
            contentDescription = contentDescription,
            modifier = modifier,
            boxSize = boxSize,
        )
    } else {
        NexoTintedIconBox(
            icon = icon,
            tint = tint,
            badgeText = if (!entry.isDirectory && boxSize >= 38.dp && iconStyle != "Minimal") {
                shortExtensionBadge(entry.extension)
            } else {
                null
            },
            minimal = iconStyle == "Minimal",
            contentDescription = contentDescription,
            modifier = modifier,
            boxSize = boxSize,
        )
    }
}

@Composable
private fun NexoSolidFolderIcon(
    tint: Color,
    badgeIcon: ImageVector?,
    classicStyle: Boolean,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    boxSize: Dp = 42.dp,
) {
    val backColor = lerp(tint, Color.Black, if (classicStyle) 0.24f else 0.16f)
    val frontColor = if (classicStyle) lerp(tint, Color(0xFFFFD54F), 0.12f) else tint
    val badgeTint = lerp(tint, Color.Black, 0.56f)
    val glyphSize = (boxSize.value * 0.34f).dp
    Box(
        modifier = modifier
            .size(boxSize)
            .semantics {
                if (contentDescription != null) this.contentDescription = contentDescription
            },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.size(boxSize * 0.88f)) {
            val w = size.width
            val h = size.height
            val r = w * 0.12f
            val tabHeight = h * 0.22f
            val tabWidth = w * 0.42f
            val topY = h * 0.12f
            val bodyY = topY + h * 0.10f
            val bodyH = h - bodyY - h * 0.08f

            // Back plate + folder tab (darker tone for crisp depth)
            val backPath = Path().apply {
                moveTo(0f, topY + r)
                quadraticTo(0f, topY, r, topY)
                lineTo(tabWidth - r * 0.4f, topY)
                quadraticTo(tabWidth, topY, tabWidth + r * 0.6f, topY + tabHeight * 0.45f)
                lineTo(tabWidth + r * 1.1f, bodyY + h * 0.04f)
                lineTo(w - r, bodyY + h * 0.04f)
                quadraticTo(w, bodyY + h * 0.04f, w, bodyY + h * 0.04f + r)
                lineTo(w, topY + h * 0.62f)
                lineTo(0f, topY + h * 0.62f)
                close()
            }
            drawPath(path = backPath, color = backColor)

            // Front pocket
            drawRoundRect(
                color = frontColor,
                topLeft = Offset(0f, bodyY + h * 0.05f),
                size = Size(w, bodyH),
                cornerRadius = CornerRadius(r, r),
            )

            // Subtle top highlight rim on front flap
            drawRoundRect(
                color = Color.White.copy(alpha = 0.20f),
                topLeft = Offset(w * 0.04f, bodyY + h * 0.065f),
                size = Size(w * 0.92f, h * 0.035f),
                cornerRadius = CornerRadius(h * 0.02f, h * 0.02f),
            )
        }
        if (badgeIcon != null) {
            Icon(
                imageVector = badgeIcon,
                contentDescription = null,
                tint = badgeTint.copy(alpha = 0.85f),
                modifier = Modifier
                    .padding(top = boxSize * 0.14f)
                    .size(glyphSize),
            )
        }
    }
}

@Composable
private fun NexoTintedIconBox(
    icon: ImageVector,
    tint: Color,
    badgeText: String?,
    minimal: Boolean,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    boxSize: Dp = 42.dp,
) {
    val corner = (boxSize.value * 0.28f).dp
    val iconSize = (boxSize.value * if (badgeText != null) 0.50f else 0.58f).dp
    val bgAlpha = if (minimal) 0.12f else 0.18f
    val borderAlpha = if (minimal) 0.20f else 0.30f
    Box(
        modifier = modifier
            .size(boxSize)
            .clip(RoundedCornerShape(corner))
            .background(tint.copy(alpha = bgAlpha))
            .border(1.dp, tint.copy(alpha = borderAlpha), RoundedCornerShape(corner)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier
                .padding(bottom = if (badgeText != null) 6.dp else 0.dp)
                .size(iconSize),
        )
        if (badgeText != null) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 3.dp)
                    .background(tint.copy(alpha = 0.88f), RoundedCornerShape(3.dp))
                    .padding(horizontal = 3.dp, vertical = 0.5.dp),
            ) {
                Text(
                    text = badgeText.take(4),
                    color = Color.White,
                    fontSize = 7.sp,
                    fontWeight = FontWeight.Bold,
                    lineHeight = 8.sp,
                    letterSpacing = 0.2.sp,
                )
            }
        }
    }
}
