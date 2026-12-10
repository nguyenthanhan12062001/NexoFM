package com.nexo.filemanager.designsystem.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.InsertDriveFile
import androidx.compose.material.icons.rounded.Android
import androidx.compose.material.icons.rounded.Article
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.Slideshow
import androidx.compose.material.icons.rounded.TableChart
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.VideoFile
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nexo.filemanager.core.model.FileCategory
import com.nexo.filemanager.core.model.FileEntry
import com.nexo.filemanager.designsystem.theme.LocalNexoCategories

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
        "md", "markdown" -> Icons.Rounded.Article to palette.docTint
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

@Composable
fun NexoFileBadgeIcon(
    category: FileCategory,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    boxSize: Dp = 42.dp,
) {
    val (icon, tint) = categoryIconAndTint(category)
    NexoTintedIconBox(
        icon = icon,
        tint = tint,
        contentDescription = contentDescription,
        modifier = modifier,
        boxSize = boxSize,
    )
}

@Composable
fun NexoFileBadgeIcon(
    entry: FileEntry,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    boxSize: Dp = 42.dp,
) {
    val (icon, tint) = entryIconAndTint(entry)
    NexoTintedIconBox(
        icon = icon,
        tint = tint,
        contentDescription = contentDescription,
        modifier = modifier,
        boxSize = boxSize,
    )
}

@Composable
private fun NexoTintedIconBox(
    icon: ImageVector,
    tint: Color,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    boxSize: Dp = 42.dp,
) {
    val corner = (boxSize.value * 0.28f).dp
    val iconSize = (boxSize.value * 0.56f).dp
    Box(
        modifier = modifier
            .size(boxSize)
            .clip(RoundedCornerShape(corner))
            .background(tint.copy(alpha = 0.14f))
            .border(1.dp, tint.copy(alpha = 0.22f), RoundedCornerShape(corner)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier.size(iconSize),
        )
    }
}
