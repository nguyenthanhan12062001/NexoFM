package com.nexo.filemanager.feature.browse

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.SdStorage
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nexo.filemanager.core.format.ByteSizeFormatter
import com.nexo.filemanager.core.model.BrowseTabUi
import com.nexo.filemanager.core.model.StorageVolumeInfo
import com.nexo.filemanager.designsystem.R
import com.nexo.filemanager.designsystem.theme.LocalNexoSurfaces
import kotlin.math.abs

@Composable
internal fun BrowseStorageDrawerContent(
    currentPath: String,
    volumes: List<StorageVolumeInfo>,
    pinnedFolders: List<Pair<String, String>>,
    onSelectPath: (String) -> Unit,
    onCloseDrawer: () -> Unit,
) {
    val surfaces = LocalNexoSurfaces.current
    ModalDrawerSheet(
        modifier = Modifier
            .widthIn(max = 310.dp)
            .testTag("browse_storage_drawer"),
        drawerContainerColor = surfaces.panelBase,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 12.dp, vertical = 14.dp),
        ) {
            Text(
                text = stringResource(R.string.browse_drawer_title),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            )
            HorizontalDivider(thickness = 0.5.dp, color = surfaces.subtleBorder)
            Spacer(Modifier.height(8.dp))

            Text(
                text = stringResource(R.string.browse_drawer_volumes),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
            )
            volumes.forEach { vol ->
                val isSelected = currentPath.trimEnd('/') == vol.rootPath.trimEnd('/')
                NavigationDrawerItem(
                    selected = isSelected,
                    onClick = {
                        onCloseDrawer()
                        onSelectPath(vol.rootPath)
                    },
                    icon = {
                        Icon(
                            imageVector = if (vol.isRemovable) Icons.Rounded.SdStorage else Icons.Rounded.Storage,
                            contentDescription = null,
                        )
                    },
                    label = {
                        Column {
                            Text(vol.label, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            if (vol.totalBytes > 0L) {
                                Text(
                                    text = "${ByteSizeFormatter.format(vol.availableBytes)} free / ${ByteSizeFormatter.format(vol.totalBytes)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    },
                    modifier = Modifier.testTag("drawer_volume_${vol.id}"),
                )
            }

            if (pinnedFolders.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
                HorizontalDivider(thickness = 0.5.dp, color = surfaces.subtleBorder)
                Spacer(Modifier.height(8.dp))
                Text(
                    text = stringResource(R.string.browse_drawer_pinned),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                )
                pinnedFolders.forEach { (pinName, pinPath) ->
                    val isSelected = currentPath.trimEnd('/') == pinPath.trimEnd('/')
                    NavigationDrawerItem(
                        selected = isSelected,
                        onClick = {
                            onCloseDrawer()
                            onSelectPath(pinPath)
                        },
                        icon = { Icon(Icons.Rounded.PushPin, contentDescription = null) },
                        label = { Text(pinName, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        modifier = Modifier.testTag("drawer_pin_$pinName"),
                    )
                }
            }
        }
    }
}

@Composable
internal fun BrowseTabStrip(
    tabs: List<BrowseTabUi>,
    activeTabId: String,
    onSelectTab: (String) -> Unit,
    onCloseTab: (String) -> Unit,
    onNewTab: () -> Unit,
    onCycleTab: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (tabs.size <= 1) return
    val surfaces = LocalNexoSurfaces.current
    val haptics = LocalHapticFeedback.current

    val swipeModifier = Modifier.pointerInput(tabs.size, activeTabId) {
        awaitPointerEventScope {
            var startX = 0f
            var triggered = false
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Final)
                val first = event.changes.firstOrNull() ?: continue
                if (first.pressed && !first.previousPressed) {
                    startX = first.position.x
                    triggered = false
                } else if (!first.pressed && first.previousPressed && !triggered) {
                    val dx = first.position.x - startX
                    if (abs(dx) > 72.dp.toPx()) {
                        triggered = true
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onCycleTab(if (dx < 0f) 1 else -1)
                    }
                }
            }
        }
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .then(swipeModifier)
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 8.dp, vertical = 2.dp)
            .testTag("browse_tab_strip"),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        tabs.forEach { tab ->
            val isActive = tab.id == activeTabId
            val isVirtualArchive = tab.archivePath != null
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = if (isActive) {
                    MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
                } else {
                    surfaces.panelBase
                },
                border = BorderStroke(
                    1.dp,
                    if (isActive) MaterialTheme.colorScheme.primary.copy(alpha = 0.55f) else surfaces.subtleBorder,
                ),
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clip(RoundedCornerShape(10.dp))
                    .clickable { onSelectTab(tab.id) }
                    .testTag("browse_tab_${tab.id}"),
            ) {
                Row(
                    modifier = Modifier.padding(
                        start = 10.dp,
                        end = if (tabs.size > 1) 2.dp else 10.dp,
                        top = 4.dp,
                        bottom = 4.dp,
                    ),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (isVirtualArchive) {
                        Icon(
                            imageVector = Icons.Rounded.FolderZip,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(14.dp),
                        )
                        Spacer(Modifier.width(5.dp))
                    }
                    Text(
                        text = tab.title.ifBlank { "/" },
                        style = MaterialTheme.typography.labelMedium,
                        color = if (isActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (tabs.size > 1) {
                        Box(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clickable { onCloseTab(tab.id) }
                                .padding(horizontal = 4.dp)
                                .testTag("browse_close_tab_${tab.id}"),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                Icons.Rounded.Close,
                                contentDescription = stringResource(R.string.browse_close_tab),
                                modifier = Modifier.size(14.dp),
                            )
                        }
                    }
                }
            }
        }
        Surface(
            shape = RoundedCornerShape(10.dp),
            color = surfaces.panelBase,
            border = BorderStroke(1.dp, surfaces.subtleBorder),
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .clip(RoundedCornerShape(10.dp))
                .clickable(onClick = onNewTab)
                .testTag("browse_new_tab_chip"),
        ) {
            Icon(
                Icons.Rounded.Add,
                contentDescription = stringResource(R.string.browse_new_tab),
                modifier = Modifier
                    .padding(horizontal = 8.dp, vertical = 6.dp)
                    .size(18.dp),
            )
        }
    }
}
