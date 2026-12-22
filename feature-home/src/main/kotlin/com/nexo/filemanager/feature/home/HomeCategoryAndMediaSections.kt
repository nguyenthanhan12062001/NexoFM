package com.nexo.filemanager.feature.home

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Android
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.PlayCircleFilled
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.VideoFile
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nexo.filemanager.core.format.ByteSizeFormatter
import com.nexo.filemanager.core.model.FileCategory
import com.nexo.filemanager.core.model.FileEntry
import com.nexo.filemanager.core.model.HomeCategorySummary
import com.nexo.filemanager.designsystem.R
import com.nexo.filemanager.designsystem.components.NexoFileThumbnailOrBadge
import com.nexo.filemanager.designsystem.components.NexoSectionHeader
import com.nexo.filemanager.designsystem.theme.LocalNexoCategories
import com.nexo.filemanager.designsystem.theme.LocalNexoSurfaces

@Composable
internal fun HomeSearchPill(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val surfaces = LocalNexoSurfaces.current
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(24.dp))
            .clickable(onClick = onClick)
            .testTag("home_search_pill"),
        shape = RoundedCornerShape(24.dp),
        color = surfaces.panelBase,
        border = BorderStroke(1.dp, surfaces.subtleBorder.copy(alpha = 0.85f)),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = Icons.Rounded.Search,
                contentDescription = stringResource(R.string.nav_search),
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp),
            )
            Spacer(Modifier.width(12.dp))
            Text(
                text = stringResource(R.string.home_search_pill_hint),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

private data class QuickCategoryItem(
    val id: String,
    val label: String,
    val icon: ImageVector,
    val tint: Color,
    val count: Int,
    val bytes: Long,
    val onClick: () -> Unit,
)

@Composable
internal fun HomeQuickCategoriesGrid(
    summary: HomeCategorySummary,
    onOpenCategory: (FileCategory) -> Unit,
    onOpenTagged: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalNexoCategories.current
    val tiles = listOf(
        QuickCategoryItem(
            id = "images",
            label = stringResource(R.string.cat_images),
            icon = Icons.Rounded.Image,
            tint = palette.imageTint,
            count = summary.imagesCount,
            bytes = summary.imagesBytes,
            onClick = { onOpenCategory(FileCategory.IMAGES) },
        ),
        QuickCategoryItem(
            id = "videos",
            label = stringResource(R.string.cat_videos),
            icon = Icons.Rounded.VideoFile,
            tint = palette.videoTint,
            count = summary.videosCount,
            bytes = summary.videosBytes,
            onClick = { onOpenCategory(FileCategory.VIDEOS) },
        ),
        QuickCategoryItem(
            id = "audio",
            label = stringResource(R.string.cat_audio),
            icon = Icons.Rounded.AudioFile,
            tint = palette.audioTint,
            count = summary.audioCount,
            bytes = summary.audioBytes,
            onClick = { onOpenCategory(FileCategory.AUDIO) },
        ),
        QuickCategoryItem(
            id = "documents",
            label = stringResource(R.string.cat_documents),
            icon = Icons.Rounded.Description,
            tint = palette.docTint,
            count = summary.documentsCount,
            bytes = summary.documentsBytes,
            onClick = { onOpenCategory(FileCategory.DOCUMENTS) },
        ),
        QuickCategoryItem(
            id = "downloads",
            label = stringResource(R.string.cat_downloads),
            icon = Icons.Rounded.Download,
            tint = palette.codeTint,
            count = summary.downloadsCount,
            bytes = summary.downloadsBytes,
            onClick = { onOpenCategory(FileCategory.DOWNLOADS) },
        ),
        QuickCategoryItem(
            id = "apk",
            label = stringResource(R.string.cat_apk),
            icon = Icons.Rounded.Android,
            tint = palette.apkTint,
            count = summary.apkCount,
            bytes = summary.apkBytes,
            onClick = { onOpenCategory(FileCategory.APK) },
        ),
        QuickCategoryItem(
            id = "archives",
            label = stringResource(R.string.cat_archives),
            icon = Icons.Rounded.FolderZip,
            tint = palette.archiveTint,
            count = summary.archivesCount,
            bytes = summary.archivesBytes,
            onClick = { onOpenCategory(FileCategory.ARCHIVES) },
        ),
        QuickCategoryItem(
            id = "tagged",
            label = stringResource(R.string.home_cat_tagged),
            icon = Icons.Rounded.Bookmark,
            tint = MaterialTheme.colorScheme.primary,
            count = summary.taggedCount,
            bytes = summary.taggedBytes,
            onClick = onOpenTagged,
        ),
    )

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        NexoSectionHeader(title = stringResource(R.string.home_quick_categories_title))
        tiles.chunked(4).forEach { rowItems ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                rowItems.forEach { item ->
                    QuickCategoryCard(
                        item = item,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

@Composable
private fun QuickCategoryCard(
    item: QuickCategoryItem,
    modifier: Modifier = Modifier,
) {
    val surfaces = LocalNexoSurfaces.current
    Surface(
        modifier = modifier
            .clip(MaterialTheme.shapes.medium)
            .clickable(onClick = item.onClick)
            .testTag("home_cat_${item.id}"),
        shape = MaterialTheme.shapes.medium,
        color = surfaces.panelBase,
        border = BorderStroke(1.dp, surfaces.subtleBorder.copy(alpha = 0.7f)),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(item.tint.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = item.icon,
                    contentDescription = item.label,
                    tint = item.tint,
                    modifier = Modifier.size(18.dp),
                )
            }
            Spacer(Modifier.height(6.dp))
            Text(
                text = item.label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = if (item.bytes > 0L) ByteSizeFormatter.format(item.bytes)
                else if (item.count > 0) stringResource(R.string.browse_items_count, item.count)
                else stringResource(R.string.home_cat_count_zero),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun HomeRecentMediaStrip(
    mediaFiles: List<FileEntry>,
    onOpenFile: (FileEntry) -> Unit,
    onLongPressFile: (FileEntry) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (mediaFiles.isEmpty()) return
    val haptics = LocalHapticFeedback.current
    val surfaces = LocalNexoSurfaces.current

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        NexoSectionHeader(title = stringResource(R.string.home_recent_media_title))
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            contentPadding = PaddingValues(vertical = 2.dp),
            modifier = Modifier.testTag("home_recent_media_strip"),
        ) {
            items(mediaFiles.take(16), key = { it.path }) { entry ->
                Surface(
                    modifier = Modifier
                        .size(92.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .combinedClickable(
                            onClick = { onOpenFile(entry) },
                            onLongClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                onLongPressFile(entry)
                            },
                        )
                        .testTag("home_media_thumb_${entry.name}"),
                    shape = RoundedCornerShape(12.dp),
                    color = surfaces.panelElevated,
                    border = BorderStroke(1.dp, surfaces.subtleBorder.copy(alpha = 0.65f)),
                ) {
                    Box {
                        NexoFileThumbnailOrBadge(
                            entry = entry,
                            boxSize = 44.dp,
                            fillContainer = true,
                            cornerRadius = 12.dp,
                        )
                        if (entry.category == FileCategory.VIDEOS) {
                            Icon(
                                imageVector = Icons.Rounded.PlayCircleFilled,
                                contentDescription = null,
                                tint = Color.White.copy(alpha = 0.9f),
                                modifier = Modifier
                                    .size(26.dp)
                                    .align(Alignment.Center),
                            )
                        }
                        if (entry.extension.isNotBlank()) {
                            Surface(
                                modifier = Modifier
                                    .align(Alignment.BottomStart)
                                    .padding(5.dp),
                                shape = RoundedCornerShape(5.dp),
                                color = Color.Black.copy(alpha = 0.62f),
                            ) {
                                Text(
                                    text = entry.extension.uppercase().take(4),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color.White,
                                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
