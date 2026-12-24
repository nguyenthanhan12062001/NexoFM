package com.nexo.filemanager.designsystem.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nexo.filemanager.core.model.StorageVolumeInfo
import com.nexo.filemanager.designsystem.R
import com.nexo.filemanager.designsystem.theme.LocalNexoCategories
import com.nexo.filemanager.designsystem.theme.LocalNexoSurfaces

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun NexoBreadcrumbBar(
    currentPath: String,
    volumes: List<StorageVolumeInfo> = emptyList(),
    onSegmentClick: (String) -> Unit,
    onSegmentLongClick: (String) -> Unit,
    onEditPathClick: () -> Unit,
    modifier: Modifier = Modifier,
    onListSubfolders: ((String) -> List<Pair<String, String>>)? = null,
) {
    val surfaces = LocalNexoSurfaces.current
    val scrollState = rememberScrollState()
    var showVolumeMenu by remember { mutableStateOf(false) }
    var expandedSepIndex by remember { mutableStateOf<Int?>(null) }
    var subfolderItems by remember { mutableStateOf<List<Pair<String, String>>>(emptyList()) }

    val matchingVolume = remember(currentPath, volumes) {
        volumes
            .sortedByDescending { it.rootPath.length }
            .firstOrNull { currentPath.startsWith(it.rootPath) }
    }
    val segments = remember(currentPath, matchingVolume) {
        parseBreadcrumbs(currentPath, matchingVolume)
    }

    LaunchedEffect(currentPath) {
        scrollState.animateScrollTo(scrollState.maxValue)
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 0.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box {
            IconButton(
                onClick = {
                    if (volumes.size > 1) showVolumeMenu = true
                    else onSegmentClick(matchingVolume?.rootPath ?: "/storage/emulated/0")
                },
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("breadcrumb_root_button"),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Home,
                    contentDescription = stringResource(R.string.cd_storage_root),
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp),
                )
            }
            DropdownMenu(
                expanded = showVolumeMenu,
                onDismissRequest = { showVolumeMenu = false },
            ) {
                volumes.forEach { vol ->
                    DropdownMenuItem(
                        text = { Text(vol.label) },
                        onClick = {
                            showVolumeMenu = false
                            onSegmentClick(vol.rootPath)
                        },
                    )
                }
            }
        }

        Row(
            modifier = Modifier
                .weight(1f)
                .horizontalScroll(scrollState),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            segments.forEachIndexed { index, (label, path) ->
                val isLast = index == segments.lastIndex
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = if (isLast) {
                        MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                    } else {
                        Color.Transparent
                    },
                    border = if (isLast) {
                        BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f))
                    } else null,
                    modifier = Modifier
                        .heightIn(min = 38.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .combinedClickable(
                            onClick = { onSegmentClick(path) },
                            onLongClick = { onSegmentLongClick(path) },
                        )
                        .testTag("breadcrumb_$index"),
                ) {
                    Box(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = if (isLast) FontWeight.SemiBold else FontWeight.Normal,
                            color = if (isLast) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            maxLines = 1,
                        )
                    }
                }
                if (!isLast) {
                    if (onListSubfolders != null) {
                        Box(contentAlignment = Alignment.Center) {
                            IconButton(
                                onClick = {
                                    subfolderItems = onListSubfolders(path)
                                    expandedSepIndex = index
                                },
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("breadcrumb_sep_$index"),
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                    contentDescription = stringResource(R.string.browse_breadcrumb_subfolders),
                                    tint = surfaces.subtleBorder,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                            DropdownMenu(
                                expanded = expandedSepIndex == index,
                                onDismissRequest = { expandedSepIndex = null },
                            ) {
                                if (subfolderItems.isEmpty()) {
                                    DropdownMenuItem(
                                        text = { Text(stringResource(R.string.browse_breadcrumb_empty_subfolders)) },
                                        enabled = false,
                                        onClick = { expandedSepIndex = null },
                                    )
                                } else {
                                    subfolderItems.take(25).forEach { (subName, subPath) ->
                                        DropdownMenuItem(
                                            text = { Text(subName, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                            leadingIcon = {
                                                Icon(
                                                    imageVector = Icons.Rounded.Folder,
                                                    contentDescription = null,
                                                    tint = LocalNexoCategories.current.folderTint,
                                                    modifier = Modifier.size(18.dp),
                                                )
                                            },
                                            onClick = {
                                                expandedSepIndex = null
                                                onSegmentClick(subPath)
                                            },
                                        )
                                    }
                                }
                            }
                        }
                    } else {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                            contentDescription = null,
                            tint = surfaces.subtleBorder,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            }
        }

        IconButton(
            onClick = onEditPathClick,
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .testTag("breadcrumb_edit_button"),
        ) {
            Icon(
                imageVector = Icons.Rounded.Edit,
                contentDescription = stringResource(R.string.cd_edit_path),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(19.dp),
            )
        }
    }
}

private fun parseBreadcrumbs(
    path: String,
    volume: StorageVolumeInfo?,
): List<Pair<String, String>> {
    if (path.startsWith("content://")) {
        return listOf((volume?.label ?: "SAF Storage") to path)
    }
    if (volume != null && path.startsWith(volume.rootPath)) {
        val root = volume.rootPath.trimEnd('/')
        val remainder = path.removePrefix(root).trim('/')
        val result = mutableListOf(volume.label to volume.rootPath)
        if (remainder.isNotEmpty()) {
            val acc = StringBuilder(root)
            for (part in remainder.split('/').filter { it.isNotEmpty() }) {
                acc.append('/').append(part)
                result.add(part to acc.toString())
            }
        }
        return result
    }
    val cleaned = path.trimEnd('/').ifEmpty { "/" }
    if (cleaned == "/") return listOf("/" to "/")
    val parts = cleaned.split('/').filter { it.isNotEmpty() }
    val acc = StringBuilder()
    val result = mutableListOf<Pair<String, String>>()
    for (part in parts) {
        acc.append('/').append(part)
        result.add(part to acc.toString())
    }
    return result
}
