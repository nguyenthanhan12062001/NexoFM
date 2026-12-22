package com.nexo.filemanager.feature.settings

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ClearAll
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.SaveAlt
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nexo.filemanager.core.diagnostics.BenchmarkPreset
import com.nexo.filemanager.core.format.ByteSizeFormatter
import com.nexo.filemanager.core.model.HackerAccentVariant
import com.nexo.filemanager.core.model.ShellLogcatLevel
import com.nexo.filemanager.designsystem.R
import com.nexo.filemanager.designsystem.theme.CustomFontSlot
import com.nexo.filemanager.designsystem.theme.JetBrainsMono
import com.nexo.filemanager.designsystem.theme.LocalNexoSurfaces
import com.nexo.filemanager.designsystem.theme.ThemeMode

@Composable
internal fun DeveloperConsoleDetailPage(
    state: SettingsUiState,
    developerState: DeveloperConsoleUiState,
    callbacks: DeveloperConsoleCallbacks,
    onChangeThemeMode: (ThemeMode) -> Unit,
    onImportCustomFont: (CustomFontSlot, String) -> Unit,
    onClearCustomFontSlot: (CustomFontSlot) -> Unit,
    onResetCustomFont: () -> Unit,
    onClearImageCache: () -> Unit,
    onToggleFeatureFlag: (String, Boolean) -> Unit,
    onSelectDiagnosticsPreset: (BenchmarkPreset) -> Unit,
    onRunDiagnosticsBenchmark: (BenchmarkPreset) -> Unit,
    onShareDiagnosticsReport: (String) -> Unit,
    onNavigateBackToHub: () -> Unit,
) {
    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    var showDiagnosticsDialog by remember { mutableStateOf(false) }

    LaunchedEffect(selectedTab) {
        if (selectedTab == 2) callbacks.onRefreshInspector()
    }

    val tabTitles = listOf(
        stringResource(R.string.dev_tab_terminal),
        stringResource(R.string.dev_tab_logcat),
        stringResource(R.string.dev_tab_inspector),
        stringResource(R.string.dev_tab_fonts_theme),
    )

    Column(modifier = Modifier.fillMaxSize()) {
        ScrollableTabRow(
            selectedTabIndex = selectedTab,
            edgePadding = 12.dp,
            containerColor = MaterialTheme.colorScheme.background,
        ) {
            tabTitles.forEachIndexed { index, title ->
                Tab(
                    selected = selectedTab == index,
                    onClick = { selectedTab = index },
                    text = { Text(title) },
                    modifier = Modifier.testTag("dev_tab_$index"),
                )
            }
        }
        when (selectedTab) {
            0 -> DeveloperTerminalTab(
                terminal = developerState,
                shizukuGranted = state.shizukuStatus.isGranted,
                callbacks = callbacks,
            )
            1 -> DeveloperLogcatTab(
                logcat = developerState,
                callbacks = callbacks,
            )
            2 -> DeveloperInspectorTab(
                state = state,
                inspector = developerState.inspector,
                callbacks = callbacks,
                onClearImageCache = onClearImageCache,
                onToggleFeatureFlag = onToggleFeatureFlag,
                onOpenBenchmarks = { showDiagnosticsDialog = true },
            )
            else -> DeveloperFontsAndThemeTab(
                state = state,
                onChangeThemeMode = onChangeThemeMode,
                onSetHackerAccentVariant = callbacks.onSetHackerAccentVariant,
                onSetHackerCursorEnabled = callbacks.onSetHackerCursorEnabled,
                onImportCustomFont = onImportCustomFont,
                onClearCustomFontSlot = onClearCustomFontSlot,
                onResetCustomFont = onResetCustomFont,
                onHideDeveloperMode = {
                    callbacks.onHideDeveloperMode()
                    onNavigateBackToHub()
                },
            )
        }
    }

    if (showDiagnosticsDialog) {
        DiagnosticsBenchmarkDialog(
            state = state.diagnosticsState,
            onSelectPreset = onSelectDiagnosticsPreset,
            onRunBenchmark = onRunDiagnosticsBenchmark,
            onShareReport = onShareDiagnosticsReport,
            onDismiss = { showDiagnosticsDialog = false },
        )
    }
}

@Composable
private fun DeveloperLogcatTab(
    logcat: DeveloperConsoleUiState,
    callbacks: DeveloperConsoleCallbacks,
) {
    val context = LocalContext.current
    val surfaces = LocalNexoSurfaces.current
    var level by rememberSaveable { mutableStateOf(logcat.logcatLevel) }
    var tag by rememberSaveable { mutableStateOf(logcat.logcatTag) }
    var pidOnly by rememberSaveable { mutableStateOf(logcat.logcatPidOnly) }
    val listState = rememberLazyListState()

    LaunchedEffect(logcat.logcatLines.size) {
        if (logcat.logcatLines.isNotEmpty()) listState.scrollToItem(logcat.logcatLines.lastIndex)
    }

    Column(
        modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            ShellLogcatLevel.entries.forEach { lvl ->
                FilterChip(
                    selected = level == lvl,
                    onClick = { level = lvl },
                    label = { Text(lvl.label, style = MaterialTheme.typography.labelSmall) },
                )
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedTextField(
                value = tag,
                onValueChange = { tag = it },
                placeholder = { Text(stringResource(R.string.dev_logcat_tag_hint)) },
                singleLine = true,
                textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMono),
                modifier = Modifier.weight(1f),
            )
            FilterChip(
                selected = pidOnly,
                onClick = { pidOnly = !pidOnly },
                label = { Text(stringResource(R.string.dev_logcat_pid_only), style = MaterialTheme.typography.labelSmall) },
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            if (logcat.isLogcatRunning) {
                Button(
                    onClick = callbacks.onStopLogcat,
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier.testTag("dev_logcat_stop_btn"),
                ) {
                    Icon(Icons.Rounded.Stop, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(stringResource(R.string.dev_logcat_stop))
                }
            } else {
                Button(
                    onClick = { callbacks.onStartLogcat(level, tag, pidOnly) },
                    modifier = Modifier.testTag("dev_logcat_start_btn"),
                ) {
                    Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(stringResource(R.string.dev_logcat_start))
                }
            }
            Row {
                IconButton(
                    onClick = {
                        val content = logcat.logcatLines.joinToString("\n")
                        if (content.isNotEmpty()) {
                            copyTextToClipboard(context, "Nexo Logcat", content)
                            Toast.makeText(context, context.getString(R.string.dev_term_copied), Toast.LENGTH_SHORT).show()
                        }
                    },
                    modifier = Modifier.minimumInteractiveComponentSize(),
                ) {
                    Icon(Icons.Rounded.ContentCopy, contentDescription = stringResource(R.string.dev_term_copy), modifier = Modifier.size(18.dp))
                }
                IconButton(
                    onClick = {
                        val content = logcat.logcatLines.joinToString("\n")
                        if (content.isNotEmpty()) callbacks.onExportOutput("logcat", content)
                    },
                    modifier = Modifier.minimumInteractiveComponentSize(),
                ) {
                    Icon(Icons.Rounded.SaveAlt, contentDescription = stringResource(R.string.dev_term_export), modifier = Modifier.size(18.dp))
                }
                IconButton(
                    onClick = callbacks.onClearLogcat,
                    modifier = Modifier.minimumInteractiveComponentSize(),
                ) {
                    Icon(Icons.Rounded.ClearAll, contentDescription = stringResource(R.string.dev_term_clear), modifier = Modifier.size(18.dp))
                }
            }
        }
        Surface(
            shape = RoundedCornerShape(4.dp),
            color = surfaces.panelBase,
            border = BorderStroke(1.dp, surfaces.subtleBorder),
            modifier = Modifier.fillMaxWidth().weight(1f),
        ) {
            if (logcat.logcatLines.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize().padding(14.dp)) {
                    Text(
                        stringResource(R.string.dev_logcat_empty),
                        fontFamily = JetBrainsMono,
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                SelectionContainer {
                    LazyColumn(
                        state = listState,
                        contentPadding = PaddingValues(10.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        items(logcat.logcatLines) { line ->
                            val tint = when {
                                line.contains(" E/") || line.contains(" F/") -> MaterialTheme.colorScheme.error
                                line.contains(" W/") -> surfaces.warningTint
                                line.contains(" I/") -> MaterialTheme.colorScheme.primary
                                else -> MaterialTheme.colorScheme.onSurface
                            }
                            Text(line, fontFamily = JetBrainsMono, fontSize = 10.5.sp, lineHeight = 14.5.sp, color = tint)
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DeveloperInspectorTab(
    state: SettingsUiState,
    inspector: com.nexo.filemanager.core.model.DeveloperInspectorSnapshot,
    callbacks: DeveloperConsoleCallbacks,
    onClearImageCache: () -> Unit,
    onToggleFeatureFlag: (String, Boolean) -> Unit,
    onOpenBenchmarks: () -> Unit,
) {
    val surfaces = LocalNexoSurfaces.current
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            SettingsGroupCard(title = stringResource(R.string.dev_inspector_runtime)) {
                InspectorRow("Native Core", if (inspector.nativeLoaded) "LOADED (${inspector.abi})" else "JVM Fallback (${inspector.abi})")
                HorizontalDivider(thickness = 0.5.dp, color = surfaces.subtleBorder)
                InspectorRow("Version / SDK", "${inspector.appVersion} · API ${inspector.androidSdk}")
                HorizontalDivider(thickness = 0.5.dp, color = surfaces.subtleBorder)
                InspectorRow("Device", inspector.deviceModel.ifBlank { "—" })
                HorizontalDivider(thickness = 0.5.dp, color = surfaces.subtleBorder)
                InspectorRow("RAM", inspector.ramSummary.ifBlank { "—" })
                HorizontalDivider(thickness = 0.5.dp, color = surfaces.subtleBorder)
                InspectorRow("Shizuku", if (inspector.shizukuActive) "Active (UID ${inspector.shizukuUid ?: "?"})" else "Inactive")
            }
        }
        item {
            SettingsGroupCard(title = stringResource(R.string.dev_inspector_sqlite)) {
                InspectorRow("Index DB size", ByteSizeFormatter.format(inspector.dbSizeBytes))
                HorizontalDivider(thickness = 0.5.dp, color = surfaces.subtleBorder)
                InspectorRow("entries / entries_fts", "${inspector.indexedEntriesCount} / ${inspector.ftsEntriesCount}")
                HorizontalDivider(thickness = 0.5.dp, color = surfaces.subtleBorder)
                FlowRow(
                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FilledTonalButton(onClick = callbacks.onRefreshInspector) {
                        Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(stringResource(R.string.dev_inspector_refresh))
                    }
                    FilledTonalButton(onClick = callbacks.onCopyDeviceInfo, modifier = Modifier.testTag("dev_copy_info_btn")) {
                        Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(stringResource(R.string.dev_inspector_copy_info))
                    }
                    OutlinedButton(onClick = callbacks.onVacuumRebuildFts, modifier = Modifier.testTag("dev_vacuum_fts_btn")) {
                        Icon(Icons.Rounded.Storage, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(stringResource(R.string.dev_inspector_vacuum_fts))
                    }
                    OutlinedButton(onClick = onClearImageCache) {
                        Icon(Icons.Rounded.DeleteSweep, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(stringResource(R.string.dev_inspector_clear_cache))
                    }
                    OutlinedButton(onClick = onOpenBenchmarks, modifier = Modifier.testTag("dev_open_benchmarks_btn")) {
                        Icon(Icons.Rounded.Science, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(stringResource(R.string.dev_inspector_benchmarks))
                    }
                }
            }
        }
        item {
            SettingsGroupCard(title = stringResource(R.string.settings_feature_flags)) {
                state.featureFlags.forEachIndexed { idx, flag ->
                    if (idx > 0) HorizontalDivider(thickness = 0.5.dp, color = surfaces.subtleBorder)
                    ListItem(
                        headlineContent = { Text(flag.spec.defaultTitle) },
                        supportingContent = { Text(flag.spec.description, style = MaterialTheme.typography.bodySmall) },
                        trailingContent = {
                            Switch(checked = flag.enabled, onCheckedChange = { onToggleFeatureFlag(flag.spec.id, it) })
                        },
                    )
                }
                HorizontalDivider(thickness = 0.5.dp, color = surfaces.subtleBorder)
                Box(modifier = Modifier.fillMaxWidth().padding(12.dp)) {
                    OutlinedButton(onClick = callbacks.onResetFeatureFlags, modifier = Modifier.testTag("dev_reset_flags_btn")) {
                        Icon(Icons.Rounded.RestartAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(stringResource(R.string.dev_inspector_reset_flags))
                    }
                }
            }
        }
    }
}

@Composable
private fun InspectorRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.width(12.dp))
        Text(value, fontFamily = JetBrainsMono, fontSize = 11.5.sp, color = MaterialTheme.colorScheme.onSurface)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DeveloperFontsAndThemeTab(
    state: SettingsUiState,
    onChangeThemeMode: (ThemeMode) -> Unit,
    onSetHackerAccentVariant: (String) -> Unit,
    onSetHackerCursorEnabled: (Boolean) -> Unit,
    onImportCustomFont: (CustomFontSlot, String) -> Unit,
    onClearCustomFontSlot: (CustomFontSlot) -> Unit,
    onResetCustomFont: () -> Unit,
    onHideDeveloperMode: () -> Unit,
) {
    val surfaces = LocalNexoSurfaces.current
    val isHackerActive = state.themeMode == ThemeMode.HACKER
    val activeVariant = HackerAccentVariant.fromToken(state.hackerAccentVariant)

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            SettingsGroupCard(title = stringResource(R.string.dev_reward_hacker_title)) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Icon(Icons.Rounded.Terminal, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Text(
                            text = stringResource(R.string.dev_reward_hacker_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Button(
                        onClick = { onChangeThemeMode(if (isHackerActive) ThemeMode.DARK else ThemeMode.HACKER) },
                        modifier = Modifier.testTag("dev_activate_hacker_theme_btn"),
                    ) {
                        Text(
                            stringResource(
                                if (isHackerActive) R.string.dev_reward_active else R.string.dev_reward_activate,
                            ),
                        )
                    }
                    Text(stringResource(R.string.settings_hacker_variant), style = MaterialTheme.typography.labelLarge)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        HackerAccentVariant.entries.forEach { variant ->
                            FilterChip(
                                selected = activeVariant == variant,
                                onClick = { onSetHackerAccentVariant(variant.storageToken) },
                                label = {
                                    Text(
                                        when (variant) {
                                            HackerAccentVariant.GREEN -> stringResource(R.string.settings_hacker_green)
                                            HackerAccentVariant.AMBER -> stringResource(R.string.settings_hacker_amber)
                                            HackerAccentVariant.CYAN -> stringResource(R.string.settings_hacker_cyan)
                                        },
                                    )
                                },
                                modifier = Modifier.testTag("dev_hacker_variant_${variant.storageToken.lowercase()}"),
                            )
                        }
                    }
                }
                HorizontalDivider(thickness = 0.5.dp, color = surfaces.subtleBorder)
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_hacker_cursor)) },
                    trailingContent = {
                        Switch(checked = state.hackerCursorEnabled, onCheckedChange = onSetHackerCursorEnabled)
                    },
                )
            }
        }
        item {
            CustomFontImportCard(
                customFontConfig = state.customFontConfig,
                onImportCustomFont = onImportCustomFont,
                onClearCustomFontSlot = onClearCustomFontSlot,
                onResetCustomFont = onResetCustomFont,
            )
        }
        item {
            SettingsGroupCard(title = stringResource(R.string.dev_hide_console)) {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.dev_hide_console)) },
                    supportingContent = { Text(stringResource(R.string.dev_hide_console_desc)) },
                    trailingContent = {
                        OutlinedButton(
                            onClick = onHideDeveloperMode,
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                            modifier = Modifier.testTag("dev_hide_console_btn"),
                        ) {
                            Icon(Icons.Rounded.VisibilityOff, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(stringResource(R.string.action_close))
                        }
                    },
                )
            }
        }
    }
}
