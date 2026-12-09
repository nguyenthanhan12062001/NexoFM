package com.nexo.filemanager.designsystem.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.InsertDriveFile
import androidx.compose.material.icons.rounded.Android
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.Image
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
import com.nexo.filemanager.designsystem.theme.LocalNexoCategories

@Composable
fun categoryIconAndTint(category: FileCategory): Pair<ImageVector, Color> {
    val palette = LocalNexoCategories.current
    return when (category) {
        FileCategory.FOLDERS -> Icons.Rounded.Folder to palette.folderTint
        FileCategory.DOWNLOADS -> Icons.Rounded.Download to palette.folderTint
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
fun NexoFileBadgeIcon(
    category: FileCategory,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    boxSize: Dp = 42.dp,
) {
    val (icon, tint) = categoryIconAndTint(category)
    Box(
        modifier = modifier
            .size(boxSize)
            .clip(RoundedCornerShape(12.dp))
            .background(tint.copy(alpha = 0.14f)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier.size(24.dp),
        )
    }
}
