package com.nexo.filemanager.feature.browse

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.automirrored.rounded.ViewList
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.ViewColumn
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.nexo.filemanager.core.model.SortDirection
import com.nexo.filemanager.core.model.SortField
import com.nexo.filemanager.core.model.SortSpec
import com.nexo.filemanager.core.model.ViewMode
import com.nexo.filemanager.designsystem.R
import com.nexo.filemanager.designsystem.theme.LocalNexoSurfaces
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BrowseCollapsibleToolbar(
    displayPrefs: BrowseDisplayPrefs,
    listState: BrowseListState,
    toolbarScrollBehavior: TopAppBarScrollBehavior,
    toolbarFullHeightPx: Int,
    onToolbarHeightMeasured: (Int) -> Unit,
    onChangeSort: (SortSpec) -> Unit,
    onChangeViewMode: (ViewMode) -> Unit,
    onToggleShowFolderSizes: () -> Unit,
    onToggleMediaGrid: () -> Unit,
    onToggleFolderSpecificPref: () -> Unit,
    onToggleHidden: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val surfaces = LocalNexoSurfaces.current
    var showSortMenu by remember { mutableStateOf(false) }
    var showViewMenu by remember { mutableStateOf(false) }

    // Collapsible toolbar overlay: updates heightOffsetLimit from placeable.height directly (zero feedback loop)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clipToBounds()
            .layout { measurable, constraints ->
                val placeable = measurable.measure(constraints)
                if (placeable.height > 0 && toolbarFullHeightPx != placeable.height) {
                    onToolbarHeightMeasured(placeable.height)
                }
                val targetLimit = -placeable.height.toFloat()
                if (placeable.height > 0 && toolbarScrollBehavior.state.heightOffsetLimit != targetLimit) {
                    toolbarScrollBehavior.state.heightOffsetLimit = targetLimit
                }
                val offset = toolbarScrollBehavior.state.heightOffset.coerceIn(targetLimit, 0f)
                val visibleHeight = (placeable.height + offset).roundToInt().coerceIn(0, placeable.height)
                layout(placeable.width, visibleHeight) {
                    placeable.placeRelative(0, offset.roundToInt())
                }
            }
            .graphicsLayer {
                alpha = (1f - toolbarScrollBehavior.state.collapsedFraction).coerceIn(0f, 1f)
            }
            .background(MaterialTheme.colorScheme.background),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 8.dp, vertical = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box {
                val activeSortLabel = sortFieldLabel(displayPrefs.sortSpec.primary)
                ToolbarPill(
                    icon = Icons.AutoMirrored.Rounded.Sort,
                    label = "${stringResource(R.string.browse_sort)} · $activeSortLabel",
                    trailingIcon = if (displayPrefs.sortSpec.direction == SortDirection.ASC) {
                        Icons.Rounded.ArrowUpward
                    } else {
                        Icons.Rounded.ArrowDownward
                    },
                    active = false,
                    onClick = { showSortMenu = true },
                    modifier = Modifier.testTag("browse_sort_pill"),
                )
                DropdownMenu(expanded = showSortMenu, onDismissRequest = { showSortMenu = false }) {
                    SortField.entries.forEach { field ->
                        val selected = displayPrefs.sortSpec.primary == field
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = sortFieldLabel(field),
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                    color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                )
                            },
                            trailingIcon = if (selected) {
                                {
                                    Icon(
                                        imageVector = if (displayPrefs.sortSpec.direction == SortDirection.ASC) {
                                            Icons.Rounded.ArrowUpward
                                        } else {
                                            Icons.Rounded.ArrowDownward
                                        },
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(16.dp),
                                    )
                                }
                            } else null,
                            onClick = {
                                val dir = if (selected && displayPrefs.sortSpec.direction == SortDirection.ASC) {
                                    SortDirection.DESC
                                } else {
                                    SortDirection.ASC
                                }
                                onChangeSort(displayPrefs.sortSpec.copy(primary = field, direction = dir))
                                showSortMenu = false
                            },
                        )
                    }
                }
            }

            Box {
                val viewIcon = when (displayPrefs.viewMode) {
                    ViewMode.DETAILS -> Icons.AutoMirrored.Rounded.ViewList
                    ViewMode.GRID -> Icons.Rounded.GridView
                    ViewMode.COLUMNS -> Icons.Rounded.ViewColumn
                }
                val viewLabel = when (displayPrefs.viewMode) {
                    ViewMode.DETAILS -> stringResource(R.string.browse_view_list)
                    ViewMode.GRID -> stringResource(R.string.browse_view_grid)
                    ViewMode.COLUMNS -> stringResource(R.string.browse_view_columns)
                }
                ToolbarPill(
                    icon = viewIcon,
                    label = viewLabel,
                    trailingIcon = Icons.Rounded.KeyboardArrowDown,
                    active = false,
                    onClick = { showViewMenu = true },
                    modifier = Modifier.testTag("toggle_view_mode_button"),
                )
                DropdownMenu(expanded = showViewMenu, onDismissRequest = { showViewMenu = false }) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.browse_view_list)) },
                        leadingIcon = { Icon(Icons.AutoMirrored.Rounded.ViewList, contentDescription = null) },
                        onClick = {
                            showViewMenu = false
                            onChangeViewMode(ViewMode.DETAILS)
                        },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.browse_view_grid)) },
                        leadingIcon = { Icon(Icons.Rounded.GridView, contentDescription = null) },
                        onClick = {
                            showViewMenu = false
                            onChangeViewMode(ViewMode.GRID)
                        },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.browse_view_columns)) },
                        leadingIcon = { Icon(Icons.Rounded.ViewColumn, contentDescription = null) },
                        onClick = {
                            showViewMenu = false
                            onChangeViewMode(ViewMode.COLUMNS)
                        },
                    )
                    HorizontalDivider(thickness = 0.5.dp, color = surfaces.subtleBorder)
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.browse_show_folder_sizes)) },
                        trailingIcon = if (displayPrefs.showFolderSizes) {
                            { Icon(Icons.Rounded.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary) }
                        } else null,
                        onClick = {
                            showViewMenu = false
                            onToggleShowFolderSizes()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.browse_media_grid_toggle)) },
                        trailingIcon = if (listState.isMediaGrid) {
                            { Icon(Icons.Rounded.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary) }
                        } else null,
                        onClick = {
                            showViewMenu = false
                            onToggleMediaGrid()
                        },
                        modifier = Modifier.testTag("browse_media_grid_toggle"),
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.browse_folder_pref_toggle)) },
                        trailingIcon = if (listState.hasCustomFolderPref) {
                            { Icon(Icons.Rounded.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary) }
                        } else null,
                        onClick = {
                            showViewMenu = false
                            onToggleFolderSpecificPref()
                        },
                        modifier = Modifier.testTag("browse_folder_pref_toggle"),
                    )
                }
            }

            ToolbarPill(
                icon = if (displayPrefs.showHidden) Icons.Rounded.Visibility else Icons.Rounded.VisibilityOff,
                label = stringResource(R.string.browse_hidden),
                active = displayPrefs.showHidden,
                onClick = onToggleHidden,
                modifier = Modifier.testTag("browse_hidden_pill"),
            )

            if (listState.entries.isNotEmpty()) {
                Text(
                    text = stringResource(R.string.browse_items_count, listState.entries.size),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
            }
        }
        HorizontalDivider(thickness = 0.5.dp, color = surfaces.subtleBorder.copy(alpha = 0.7f))
    }
}
