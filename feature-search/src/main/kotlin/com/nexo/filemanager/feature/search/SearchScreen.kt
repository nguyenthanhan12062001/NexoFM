package com.nexo.filemanager.feature.search

import android.content.res.Configuration
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AssistChip
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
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
import com.nexo.filemanager.designsystem.theme.NexoTheme

@Immutable
data class SearchUiState(
    val query: String = "",
    val scope: SearchScope = SearchScope.ALL_DEVICE,
    val results: List<FileEntry> = emptyList(),
    val history: List<String> = emptyList(),
    val isIndexScanning: Boolean = false,
    val showDiscoveryCoachmark: Boolean = false,
    val autoFocusOnEnter: Boolean = true,
)

@OptIn(ExperimentalMaterial3Api::class)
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
    modifier: Modifier = Modifier,
) {
    val focusRequester = remember { FocusRequester() }
    val parsed = remember(state.query) { SearchQueryParser.parse(state.query) }

    LaunchedEffect(state.autoFocusOnEnter) {
        if (state.autoFocusOnEnter) {
            runCatching { focusRequester.requestFocus() }
        }
    }

    val quickTokens = listOf(
        "type:image",
        "type:video",
        "type:doc",
        "type:apk",
        "size:>10mb",
        "dm:7d",
        "folder:",
    )

    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.nav_search)) },
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            OutlinedTextField(
                value = state.query,
                onValueChange = onQueryChange,
                placeholder = { Text(stringResource(R.string.search_hint)) },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                trailingIcon = {
                    if (state.query.isNotEmpty()) {
                        IconButton(
                            onClick = { onQueryChange("") },
                            modifier = Modifier.minimumInteractiveComponentSize(),
                        ) {
                            Icon(Icons.Rounded.Clear, contentDescription = "Clear search")
                        }
                    }
                },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .focusRequester(focusRequester)
                    .testTag("search_input_field"),
            )

            Spacer(Modifier.height(8.dp))

            // Scope chips
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                val scopes = listOf(
                    SearchScope.CURRENT_FOLDER to R.string.scope_folder,
                    SearchScope.CURRENT_WITH_SUBFOLDERS to R.string.scope_subfolders,
                    SearchScope.ALL_DEVICE to R.string.scope_device,
                )
                items(scopes, key = { it.first.name }) { (scopeItem, labelRes) ->
                    FilterChip(
                        selected = state.scope == scopeItem,
                        onClick = { onScopeChange(scopeItem) },
                        label = { Text(stringResource(labelRes)) },
                        modifier = Modifier.testTag("scope_chip_${scopeItem.name}"),
                    )
                }
            }

            // Two-way synchronized syntax filter chips
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(quickTokens, key = { it }) { token ->
                    val active = state.query.contains(token, ignoreCase = true)
                    FilterChip(
                        selected = active,
                        onClick = { onToggleFilterToken(token) },
                        label = { Text(token, style = MaterialTheme.typography.labelMedium) },
                        modifier = Modifier.testTag("filter_chip_$token"),
                    )
                }
            }

            if (state.isIndexScanning) {
                Surface(
                    color = MaterialTheme.colorScheme.tertiaryContainer,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                    shape = MaterialTheme.shapes.small,
                ) {
                    Text(
                        text = stringResource(R.string.search_partial_warning),
                        style = MaterialTheme.typography.labelMedium,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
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

            if (state.query.isBlank() && state.history.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.search_history_title),
                        style = MaterialTheme.typography.titleMedium,
                    )
                    TextButton(onClick = onClearHistory) {
                        Text(stringResource(R.string.search_clear_history))
                    }
                }
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(state.history, key = { it }) { item ->
                        AssistChip(
                            onClick = { onQueryChange(item) },
                            label = { Text(item) },
                            leadingIcon = { Icon(Icons.Rounded.History, contentDescription = null) },
                        )
                    }
                }
            }

            if (state.results.isEmpty() && state.query.isNotBlank()) {
                NexoEmptyOrErrorState(
                    title = stringResource(R.string.search_empty_title),
                    subtitle = stringResource(R.string.search_empty_desc),
                    icon = Icons.Rounded.Search,
                )
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    items(
                        items = state.results,
                        key = { it.path },
                        contentType = { "search_row" },
                    ) { entry ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            NexoFileRow(
                                model = FileRowUiModel(
                                    entry = entry,
                                    matchRanges = SearchQueryParser.findMatchRanges(entry.name, parsed.textTerms),
                                ),
                                onClick = { onOpenEntry(entry) },
                                onLongClick = { onOpenContainingFolder(entry) },
                                onMoreClick = { onOpenContainingFolder(entry) },
                                modifier = Modifier.weight(1f),
                            )
                            IconButton(
                                onClick = { onOpenContainingFolder(entry) },
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("open_parent_${entry.name}"),
                            ) {
                                Icon(
                                    Icons.Rounded.FolderOpen,
                                    contentDescription = stringResource(R.string.action_open_folder),
                                )
                            }
                            Spacer(Modifier.width(4.dp))
                        }
                    }
                }
            }
        }
    }
}

@Preview(name = "Search Light", showBackground = true)
@Preview(name = "Search Dark", uiMode = Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Composable
private fun SearchScreenPreview() {
    NexoTheme(dynamicColor = false) {
        SearchScreen(
            state = SearchUiState(
                query = "type:doc report",
                history = listOf("invoice 2026", "*.apk"),
                isIndexScanning = true,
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
