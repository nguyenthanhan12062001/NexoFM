package com.nexo.filemanager.feature.search

import android.content.res.Configuration
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.NorthWest
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.nexo.filemanager.core.model.FileEntry
import com.nexo.filemanager.core.search.SearchQueryParser
import com.nexo.filemanager.core.search.SearchScope
import com.nexo.filemanager.designsystem.R
import com.nexo.filemanager.designsystem.components.FeatureDiscoveryCoachmark
import com.nexo.filemanager.designsystem.components.FileRowUiModel
import com.nexo.filemanager.designsystem.components.NexoEmptyOrErrorState
import com.nexo.filemanager.designsystem.components.NexoFileRow
import com.nexo.filemanager.designsystem.components.NexoSectionHeader
import com.nexo.filemanager.designsystem.components.NexoVerticalScrollbar
import com.nexo.filemanager.designsystem.components.NexoWorkspacePanel
import com.nexo.filemanager.designsystem.theme.LocalNexoSpacing
import com.nexo.filemanager.designsystem.theme.LocalNexoSurfaces
import com.nexo.filemanager.designsystem.theme.NexoTheme
import com.nexo.filemanager.designsystem.theme.ThemeMode

@Immutable
data class SearchUiState(
    val query: String = "",
    val scope: SearchScope = SearchScope.ALL_DEVICE,
    val currentFolderName: String = "",
    val results: List<FileEntry> = emptyList(),
    val history: List<String> = emptyList(),
    val isIndexScanning: Boolean = false,
    val showDiscoveryCoachmark: Boolean = false,
    val autoFocusOnEnter: Boolean = false,
    val interpretedChips: List<String> = emptyList(),
)

@Composable
fun SearchScreen(
    state: SearchUiState,
    onAction: (SearchUiAction) -> Unit,
    modifier: Modifier = Modifier,
) {
    SearchScreen(
        state = state,
        onQueryChange = { onAction(SearchUiAction.QueryChange(it)) },
        onScopeChange = { onAction(SearchUiAction.ScopeChange(it)) },
        onToggleFilterToken = { onAction(SearchUiAction.ToggleFilterToken(it)) },
        onClearHistory = { onAction(SearchUiAction.ClearHistory) },
        onOpenEntry = { onAction(SearchUiAction.OpenEntry(it)) },
        onOpenContainingFolder = { onAction(SearchUiAction.OpenContainingFolder(it)) },
        onMoreAction = { onAction(SearchUiAction.MoreAction(it)) },
        onDismissCoachmark = { onAction(SearchUiAction.DismissCoachmark) },
        modifier = modifier,
    )
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SearchScreen(
    state: SearchUiState,
    onQueryChange: (String) -> Unit,
    onScopeChange: (SearchScope) -> Unit,
    onToggleFilterToken: (String) -> Unit,
    onClearHistory: () -> Unit,
    onOpenEntry: (FileEntry) -> Unit,
    onOpenContainingFolder: (FileEntry) -> Unit,
    onDismissCoachmark: () -> Unit,
    onMoreAction: (FileEntry) -> Unit = onOpenContainingFolder,
    modifier: Modifier = Modifier,
) {
    val surfaces = LocalNexoSurfaces.current
    val spacing = LocalNexoSpacing.current
    val focusRequester = remember { FocusRequester() }
    val parsed = remember(state.query) { SearchQueryParser.parse(state.query) }
    var showAdvancedPanel by rememberSaveable { mutableStateOf(false) }

    val historyListState = rememberLazyListState()
    val resultsListState = rememberLazyListState()

    BackHandler(enabled = showAdvancedPanel) {
        showAdvancedPanel = false
    }

    LaunchedEffect(state.autoFocusOnEnter) {
        if (state.autoFocusOnEnter) {
            runCatching { focusRequester.requestFocus() }
        }
    }

    val quickTypeTokens = listOf(
        "Download\\" to stringResource(R.string.cat_downloads),
        "type:image" to stringResource(R.string.cat_images),
        "type:video" to stringResource(R.string.cat_videos),
        "type:audio" to stringResource(R.string.cat_audio),
        "type:doc" to stringResource(R.string.cat_documents),
        "type:archive" to stringResource(R.string.cat_archives),
        "type:apk" to stringResource(R.string.cat_apk),
        "tag:any" to stringResource(R.string.tag_filter_chip),
    )
    val advancedSizeDateTokens = listOf(
        "size:>10mb",
        "size:>100mb",
        "dm:1d",
        "dm:7d",
        "dm:30d",
        "folder:",
        "tag:red",
        "tag:amber",
        "tag:green",
        "tag:blue",
        "tag:purple",
    )

    Scaffold(
        modifier = modifier,
        contentWindowInsets = WindowInsets.statusBars,
        containerColor = MaterialTheme.colorScheme.background,
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter,
        ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 840.dp)
                .padding(top = 4.dp),
        ) {
            // Pill Search Field
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = spacing.screenHorizontal),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedTextField(
                    value = state.query,
                    onValueChange = onQueryChange,
                    placeholder = {
                        Text(
                            text = stringResource(R.string.search_hint),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                    leadingIcon = {
                        Icon(
                            Icons.Rounded.Search,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    },
                    trailingIcon = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (state.query.isNotEmpty()) {
                                IconButton(
                                    onClick = { onQueryChange("") },
                                    modifier = Modifier.minimumInteractiveComponentSize(),
                                ) {
                                    Icon(Icons.Rounded.Clear, contentDescription = stringResource(R.string.cd_clear_search))
                                }
                            }
                            IconButton(
                                onClick = { showAdvancedPanel = !showAdvancedPanel },
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("search_filters_toggle"),
                            ) {
                                Icon(
                                    Icons.Rounded.Tune,
                                    contentDescription = stringResource(R.string.search_filters),
                                    tint = if (showAdvancedPanel) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                )
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = surfaces.panelBase,
                        unfocusedContainerColor = surfaces.panelBase,
                        focusedBorderColor = MaterialTheme.colorScheme.primary,
                        unfocusedBorderColor = surfaces.subtleBorder,
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .focusRequester(focusRequester)
                        .testTag("search_input_field"),
                )
            }

            Spacer(Modifier.height(6.dp))

            // Primary Scope & Category Pills (All / Folders / Images / Video / Docs + Current Scope)
            LazyRow(
                contentPadding = PaddingValues(horizontal = spacing.screenHorizontal),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                val scopes = listOf(
                    SearchScope.ALL_DEVICE to R.string.scope_device,
                    SearchScope.CURRENT_WITH_SUBFOLDERS to R.string.scope_subfolders,
                    SearchScope.CURRENT_FOLDER to R.string.scope_folder,
                )
                items(scopes, key = { it.first.name }) { (scopeItem, labelRes) ->
                    val label = if (scopeItem != SearchScope.ALL_DEVICE && state.currentFolderName.isNotBlank()) {
                        "${stringResource(labelRes)}: ${state.currentFolderName}"
                    } else {
                        stringResource(labelRes)
                    }
                    FilterChip(
                        selected = state.scope == scopeItem,
                        onClick = { onScopeChange(scopeItem) },
                        label = { Text(label, maxLines = 1) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primary,
                            selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                        ),
                        modifier = Modifier.testTag("scope_chip_${scopeItem.name}"),
                    )
                }

                items(quickTypeTokens, key = { it.first }) { (token, label) ->
                    val active = state.query.contains(token, ignoreCase = true)
                    FilterChip(
                        selected = active,
                        onClick = { onToggleFilterToken(token) },
                        label = { Text(label) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.22f),
                            selectedLabelColor = MaterialTheme.colorScheme.primary,
                        ),
                        modifier = Modifier.testTag("filter_chip_$token"),
                    )
                }
            }

            if (state.interpretedChips.isNotEmpty() && state.query.isNotBlank()) {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = spacing.screenHorizontal, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.testTag("nl_interpreted_bar"),
                ) {
                    item(key = "nl_label") {
                        Text(
                            text = stringResource(R.string.search_nl_interpreted_label),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                    items(state.interpretedChips, key = { it }) { chipText ->
                        Surface(
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                            shape = RoundedCornerShape(8.dp),
                        ) {
                            Text(
                                text = chipText,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            )
                        }
                    }
                }
            }

            // Organized Advanced Filter Panel
            AnimatedVisibility(visible = showAdvancedPanel) {
                NexoWorkspacePanel(
                    elevated = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = spacing.screenHorizontal, vertical = 8.dp)
                        .testTag("search_advanced_panel"),
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.search_filters),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            advancedSizeDateTokens.forEach { token ->
                                val active = state.query.contains(token, ignoreCase = true)
                                FilterChip(
                                    selected = active,
                                    onClick = { onToggleFilterToken(token) },
                                    label = { Text(token, style = MaterialTheme.typography.labelMedium) },
                                    modifier = Modifier.testTag("filter_chip_$token"),
                                )
                            }
                        }
                    }
                }
            }

            if (state.isIndexScanning) {
                Surface(
                    color = MaterialTheme.colorScheme.tertiary.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.35f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = spacing.screenHorizontal, vertical = 6.dp),
                    shape = MaterialTheme.shapes.small,
                ) {
                    Text(
                        text = stringResource(R.string.search_partial_warning),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.tertiary,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                    )
                }
            }

            if (state.showDiscoveryCoachmark) {
                FeatureDiscoveryCoachmark(
                    visible = true,
                    title = stringResource(R.string.coach_search_title),
                    description = stringResource(R.string.coach_search_desc),
                    dismissLabel = stringResource(R.string.action_got_it),
                    onDismiss = onDismissCoachmark,
                )
            }

            when {
                state.query.isBlank() && state.history.isNotEmpty() -> {
                    Box(modifier = Modifier.fillMaxSize()) {
                        LazyColumn(
                            state = historyListState,
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(horizontal = spacing.screenHorizontal, vertical = 10.dp),
                        ) {
                            item(key = "history_header") {
                                NexoSectionHeader(
                                    title = stringResource(R.string.search_history_title),
                                    trailing = {
                                        TextButton(onClick = onClearHistory) {
                                            Text(
                                                text = stringResource(R.string.search_clear_history),
                                                color = MaterialTheme.colorScheme.primary,
                                            )
                                        }
                                    },
                                )
                                Spacer(Modifier.height(6.dp))
                            }
                            items(state.history, key = { it }) { item ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .clickable { onQueryChange(item) }
                                        .padding(vertical = 10.dp, horizontal = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.History,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(19.dp),
                                    )
                                    Spacer(Modifier.width(12.dp))
                                    Text(
                                        text = item,
                                        style = MaterialTheme.typography.bodyLarge,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f),
                                    )
                                    Icon(
                                        imageVector = Icons.Rounded.NorthWest,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(17.dp),
                                    )
                                }
                                HorizontalDivider(thickness = 0.5.dp, color = surfaces.subtleBorder.copy(alpha = 0.5f))
                            }
                        }
                        NexoVerticalScrollbar(state = historyListState)
                    }
                }
                state.query.isBlank() -> {
                    NexoEmptyOrErrorState(
                        title = stringResource(R.string.search_idle_title),
                        subtitle = stringResource(R.string.search_idle_desc),
                        icon = Icons.Rounded.Search,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
                state.results.isEmpty() -> {
                    NexoEmptyOrErrorState(
                        title = stringResource(R.string.search_empty_title),
                        subtitle = stringResource(R.string.search_empty_desc),
                        icon = Icons.Rounded.Search,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
                else -> {
                    Column(modifier = Modifier.fillMaxSize()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = spacing.screenHorizontal, vertical = 6.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = stringResource(R.string.search_results_count, state.results.size),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                        Box(modifier = Modifier.fillMaxSize()) {
                            LazyColumn(
                                state = resultsListState,
                                modifier = Modifier.fillMaxSize(),
                                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 2.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                items(
                                    items = state.results,
                                    key = { it.path },
                                    contentType = { "search_row" },
                                ) { entry ->
                                    NexoFileRow(
                                        model = FileRowUiModel(
                                            entry = entry,
                                            matchRanges = SearchQueryParser.findMatchRanges(entry.name, parsed.textTerms),
                                            showParentPath = true,
                                        ),
                                        onClick = { onOpenEntry(entry) },
                                        onLongClick = { onMoreAction(entry) },
                                        onMoreClick = { onMoreAction(entry) },
                                        modifier = Modifier.testTag("open_parent_${entry.name}"),
                                    )
                                }
                            }
                            NexoVerticalScrollbar(state = resultsListState)
                        }
                    }
                }
            }
        }
        }
    }
}

@Preview(name = "Search Dark", uiMode = Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Composable
private fun SearchScreenPreview() {
    NexoTheme(themeMode = ThemeMode.DARK, dynamicColor = false) {
        SearchScreen(
            state = SearchUiState(
                query = "",
                history = listOf("project", "download", ".apk"),
                autoFocusOnEnter = false,
            ),
            onQueryChange = {},
            onScopeChange = {},
            onToggleFilterToken = {},
            onClearHistory = {},
            onOpenEntry = {},
            onOpenContainingFolder = {},
            onDismissCoachmark = {},
        )
    }
}
