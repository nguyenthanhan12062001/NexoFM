package com.nexo.filemanager.feature.settings

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.ClearAll
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.ListAlt
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SaveAlt
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nexo.filemanager.core.format.ByteSizeFormatter
import com.nexo.filemanager.core.model.DeveloperShellCatalog
import com.nexo.filemanager.core.model.ShellExecutionMode
import com.nexo.filemanager.core.model.ShellMacro
import com.nexo.filemanager.designsystem.R
import com.nexo.filemanager.designsystem.theme.JetBrainsMono
import com.nexo.filemanager.designsystem.theme.LocalHackerCursorEnabled
import com.nexo.filemanager.designsystem.theme.LocalNexoSurfaces
import com.nexo.filemanager.designsystem.theme.LocalReducedMotion
import java.io.File
import java.util.UUID

private enum class TerminalSheetType {
    PRESETS,
    APP_LOGCAT,
    BOOKMARKS,
    HISTORY,
    MACROS,
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
internal fun DeveloperTerminalTab(
    terminal: DeveloperConsoleUiState,
    shizukuGranted: Boolean,
    callbacks: DeveloperConsoleCallbacks,
) {
    val context = LocalContext.current
    val surfaces = LocalNexoSurfaces.current
    val reducedMotion = LocalReducedMotion.current
    val cursorEnabled = LocalHackerCursorEnabled.current
    var commandText by rememberSaveable { mutableStateOf(terminal.inputCommand) }
    var searchOpen by rememberSaveable { mutableStateOf(false) }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var pendingRiskyCommand by remember { mutableStateOf<String?>(null) }
    var activeSheet by remember { mutableStateOf<TerminalSheetType?>(null) }
    var showAddMacroDialog by remember { mutableStateOf(false) }

    val listState = rememberLazyListState()
    LaunchedEffect(terminal.outputLines.size) {
        if (terminal.outputLines.isNotEmpty()) {
            listState.scrollToItem(terminal.outputLines.lastIndex)
        }
    }

    val isBookmarked = remember(commandText, terminal.bookmarks) {
        val clean = commandText.trim()
        clean.isNotEmpty() && terminal.bookmarks.any { it.equals(clean, ignoreCase = false) }
    }

    val suggestions by remember(commandText, terminal.history) {
        derivedStateOf { DeveloperShellCatalog.suggestCommands(commandText, terminal.history) }
    }

    val matchCount by remember(terminal.outputLines, searchQuery) {
        derivedStateOf {
            val q = searchQuery.trim()
            if (q.isEmpty()) 0 else terminal.outputLines.count { it.contains(q, ignoreCase = true) }
        }
    }

    val triggerRun: (String) -> Unit = { raw ->
        val clean = raw.trim()
        if (clean.isNotEmpty()) {
            commandText = clean
            if (DeveloperShellCatalog.isPotentiallyDestructive(clean)) {
                pendingRiskyCommand = clean
            } else {
                callbacks.onRunCommand(clean)
            }
        }
    }

    val cursorAlpha = if (cursorEnabled && !reducedMotion) {
        val transition = rememberInfiniteTransition(label = "terminal_cursor")
        transition.animateFloat(
            initialValue = 1f,
            targetValue = 0.1f,
            animationSpec = infiniteRepeatable(tween(530), RepeatMode.Reverse),
            label = "cursor_alpha",
        ).value
    } else if (cursorEnabled) {
        1f
    } else {
        0f
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        // Execution mode badge & quick action chips
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            FilterChip(
                selected = terminal.preferShizuku && shizukuGranted,
                onClick = { callbacks.onSetPreferShizuku(!terminal.preferShizuku) },
                label = {
                    Text(
                        if (terminal.executionMode == ShellExecutionMode.SHIZUKU_SHELL || (terminal.preferShizuku && shizukuGranted)) {
                            stringResource(R.string.dev_mode_shizuku)
                        } else {
                            stringResource(R.string.dev_mode_sandbox)
                        },
                        style = MaterialTheme.typography.labelSmall,
                    )
                },
                leadingIcon = { Icon(Icons.Rounded.Terminal, contentDescription = null, modifier = Modifier.size(16.dp)) },
                modifier = Modifier.testTag("dev_term_mode_chip"),
            )
            FilterChip(
                selected = activeSheet == TerminalSheetType.PRESETS,
                onClick = { activeSheet = TerminalSheetType.PRESETS },
                label = { Text(stringResource(R.string.dev_term_presets), style = MaterialTheme.typography.labelSmall) },
                leadingIcon = { Icon(Icons.Rounded.ListAlt, contentDescription = null, modifier = Modifier.size(16.dp)) },
                modifier = Modifier.testTag("dev_term_presets_btn"),
            )
            FilterChip(
                selected = activeSheet == TerminalSheetType.APP_LOGCAT || terminal.appLogcatRecordingFile != null,
                onClick = {
                    callbacks.onLoadInstalledApps()
                    activeSheet = TerminalSheetType.APP_LOGCAT
                },
                label = { Text(stringResource(R.string.dev_app_logcat), style = MaterialTheme.typography.labelSmall) },
                leadingIcon = { Icon(Icons.Rounded.BugReport, contentDescription = null, modifier = Modifier.size(16.dp)) },
                modifier = Modifier.testTag("dev_term_app_logcat_btn"),
            )
            FilterChip(
                selected = activeSheet == TerminalSheetType.BOOKMARKS,
                onClick = { activeSheet = TerminalSheetType.BOOKMARKS },
                label = { Text(stringResource(R.string.dev_term_bookmarks), style = MaterialTheme.typography.labelSmall) },
                leadingIcon = { Icon(Icons.Rounded.Bookmark, contentDescription = null, modifier = Modifier.size(16.dp)) },
                modifier = Modifier.testTag("dev_term_bookmarks_btn"),
            )
            FilterChip(
                selected = activeSheet == TerminalSheetType.HISTORY,
                onClick = { activeSheet = TerminalSheetType.HISTORY },
                label = { Text(stringResource(R.string.dev_term_history), style = MaterialTheme.typography.labelSmall) },
                leadingIcon = { Icon(Icons.Rounded.History, contentDescription = null, modifier = Modifier.size(16.dp)) },
                modifier = Modifier.testTag("dev_term_history_btn"),
            )
            FilterChip(
                selected = activeSheet == TerminalSheetType.MACROS,
                onClick = { activeSheet = TerminalSheetType.MACROS },
                label = { Text(stringResource(R.string.dev_term_macros), style = MaterialTheme.typography.labelSmall) },
                modifier = Modifier.testTag("dev_term_macros_btn"),
            )
        }

        // Command input bar
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            OutlinedTextField(
                value = commandText,
                onValueChange = { commandText = it },
                placeholder = { Text(stringResource(R.string.dev_term_hint)) },
                singleLine = true,
                textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMono),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { if (!terminal.isCommandRunning) triggerRun(commandText) }),
                trailingIcon = {
                    IconButton(
                        onClick = {
                            val clean = commandText.trim()
                            if (clean.isNotEmpty()) callbacks.onToggleBookmark(clean)
                        },
                        modifier = Modifier.minimumInteractiveComponentSize().testTag("dev_term_bookmark_toggle"),
                    ) {
                        Icon(
                            imageVector = if (isBookmarked) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder,
                            contentDescription = stringResource(R.string.dev_term_bookmarks),
                            tint = if (isBookmarked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                modifier = Modifier
                    .weight(1f)
                    .testTag("dev_term_input"),
            )
            if (terminal.isCommandRunning) {
                Button(
                    onClick = callbacks.onStopCommand,
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier.minimumInteractiveComponentSize().testTag("dev_term_stop_btn"),
                ) {
                    Icon(Icons.Rounded.Stop, contentDescription = stringResource(R.string.dev_term_stop), modifier = Modifier.size(18.dp))
                }
            } else {
                Button(
                    onClick = { triggerRun(commandText) },
                    modifier = Modifier.minimumInteractiveComponentSize().testTag("dev_term_run_btn"),
                ) {
                    Icon(Icons.Rounded.PlayArrow, contentDescription = stringResource(R.string.dev_term_run), modifier = Modifier.size(18.dp))
                }
            }
        }

        // Autocomplete suggestions
        AnimatedVisibility(visible = suggestions.isNotEmpty() && !terminal.isCommandRunning) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                suggestions.forEach { suggestion ->
                    Surface(
                        shape = RoundedCornerShape(4.dp),
                        color = surfaces.panelElevated,
                        border = BorderStroke(0.5.dp, surfaces.subtleBorder),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clickable { commandText = suggestion },
                    ) {
                        Text(
                            text = suggestion,
                            fontFamily = JetBrainsMono,
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        )
                    }
                }
            }
        }

        // Output toolbar: status + search + copy + export + clear
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            val statusText = buildString {
                if (terminal.isCommandRunning) append("● RUNNING")
                else if (terminal.lastExitCode != null) append(stringResource(R.string.dev_term_exit_code, terminal.lastExitCode))
                else append("$ ")
                if (searchQuery.isNotBlank()) {
                    append(" · ")
                    append(stringResource(R.string.dev_term_matches, matchCount))
                }
            }
            Text(
                text = statusText,
                fontFamily = JetBrainsMono,
                fontSize = 11.sp,
                color = when {
                    terminal.isCommandRunning -> surfaces.warningTint
                    terminal.lastExitCode != null && terminal.lastExitCode != 0 -> MaterialTheme.colorScheme.error
                    else -> MaterialTheme.colorScheme.primary
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = {
                        searchOpen = !searchOpen
                        if (!searchOpen) searchQuery = ""
                    },
                    modifier = Modifier.minimumInteractiveComponentSize().testTag("dev_term_search_toggle"),
                ) {
                    Icon(Icons.Rounded.Search, contentDescription = stringResource(R.string.dev_term_search_hint), modifier = Modifier.size(18.dp))
                }
                IconButton(
                    onClick = {
                        val content = terminal.outputLines.joinToString("\n")
                        if (content.isNotEmpty()) {
                            copyTextToClipboard(context, "Nexo Terminal", content)
                            Toast.makeText(context, context.getString(R.string.dev_term_copied), Toast.LENGTH_SHORT).show()
                        }
                    },
                    modifier = Modifier.minimumInteractiveComponentSize().testTag("dev_term_copy_btn"),
                ) {
                    Icon(Icons.Rounded.ContentCopy, contentDescription = stringResource(R.string.dev_term_copy), modifier = Modifier.size(18.dp))
                }
                IconButton(
                    onClick = {
                        val content = terminal.outputLines.joinToString("\n")
                        if (content.isNotEmpty()) callbacks.onExportOutput("terminal", content)
                    },
                    modifier = Modifier.minimumInteractiveComponentSize().testTag("dev_term_export_btn"),
                ) {
                    Icon(Icons.Rounded.SaveAlt, contentDescription = stringResource(R.string.dev_term_export), modifier = Modifier.size(18.dp))
                }
                IconButton(
                    onClick = callbacks.onClearOutput,
                    modifier = Modifier.minimumInteractiveComponentSize().testTag("dev_term_clear_btn"),
                ) {
                    Icon(Icons.Rounded.ClearAll, contentDescription = stringResource(R.string.dev_term_clear), modifier = Modifier.size(18.dp))
                }
            }
        }

        AnimatedVisibility(visible = searchOpen) {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text(stringResource(R.string.dev_term_search_hint)) },
                singleLine = true,
                textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMono),
                modifier = Modifier.fillMaxWidth().testTag("dev_term_search_input"),
            )
        }

        // Live .txt recording banner
        AnimatedVisibility(visible = terminal.appLogcatRecordingFile != null) {
            val fileName = terminal.appLogcatRecordingFile.orEmpty()
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = surfaces.panelElevated,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.6f)),
                modifier = Modifier.fillMaxWidth().testTag("dev_app_logcat_recording_banner"),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = stringResource(
                            R.string.dev_app_logcat_recording,
                            fileName,
                            terminal.appLogcatLinesWritten,
                            ByteSizeFormatter.format(terminal.appLogcatBytesWritten),
                        ),
                        fontFamily = JetBrainsMono,
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f).padding(end = 8.dp),
                    )
                    TextButton(
                        onClick = callbacks.onStopCommand,
                        modifier = Modifier.minimumInteractiveComponentSize().testTag("dev_app_logcat_stop_banner_btn"),
                    ) {
                        Icon(Icons.Rounded.Stop, contentDescription = null, modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.error)
                        Spacer(Modifier.width(4.dp))
                        Text(stringResource(R.string.dev_term_stop), color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        }

        // Saved .txt quick Open / Share banner
        AnimatedVisibility(visible = terminal.appLogcatRecordingFile == null && terminal.lastAppLogcatSavedPath != null) {
            val savedPath = terminal.lastAppLogcatSavedPath.orEmpty()
            val savedName = remember(savedPath) { File(savedPath).name }
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = surfaces.panelElevated,
                border = BorderStroke(1.dp, surfaces.subtleBorder),
                modifier = Modifier.fillMaxWidth().testTag("dev_app_logcat_saved_banner"),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = savedName,
                        fontFamily = JetBrainsMono,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(
                        onClick = { callbacks.onOpenFile(savedPath) },
                        modifier = Modifier.minimumInteractiveComponentSize().testTag("dev_app_logcat_open_banner_btn"),
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(stringResource(R.string.plugin_action_open))
                    }
                    TextButton(
                        onClick = { callbacks.onShareFile(savedPath) },
                        modifier = Modifier.minimumInteractiveComponentSize().testTag("dev_app_logcat_share_banner_btn"),
                    ) {
                        Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(stringResource(R.string.action_share))
                    }
                    IconButton(
                        onClick = callbacks.onDismissSavedAppLogcatBanner,
                        modifier = Modifier.minimumInteractiveComponentSize().testTag("dev_app_logcat_dismiss_banner_btn"),
                    ) {
                        Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.action_close), modifier = Modifier.size(16.dp))
                    }
                }
            }
        }

        // Terminal output console
        Surface(
            shape = RoundedCornerShape(4.dp),
            color = surfaces.panelBase,
            border = BorderStroke(1.dp, surfaces.subtleBorder),
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
        ) {
            if (terminal.outputLines.isEmpty()) {
                Box(
                    modifier = Modifier.fillMaxSize().padding(14.dp),
                    contentAlignment = Alignment.TopStart,
                ) {
                    val prompt = buildString {
                        append(stringResource(R.string.dev_term_empty))
                        append("\n\n> ")
                        if (cursorAlpha > 0.2f) append("█")
                    }
                    Text(
                        text = prompt,
                        fontFamily = JetBrainsMono,
                        fontSize = 12.sp,
                        lineHeight = 17.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                val highlightBg = MaterialTheme.colorScheme.primary.copy(alpha = 0.28f)
                val highlightFg = MaterialTheme.colorScheme.onSurface
                SelectionContainer {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(10.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        val query = searchQuery.trim()
                        items(terminal.outputLines) { line ->
                            val isCommandEcho = line.startsWith("$ ")
                            val lineColor = when {
                                isCommandEcho -> MaterialTheme.colorScheme.primary
                                line.startsWith("[exit ") || line.startsWith("[... ") -> surfaces.warningTint
                                line.startsWith("E/") || line.contains("error", ignoreCase = true) -> MaterialTheme.colorScheme.error
                                else -> MaterialTheme.colorScheme.onSurface
                            }
                            if (query.isNotEmpty() && line.contains(query, ignoreCase = true)) {
                                val annotated = buildAnnotatedString {
                                    append(line)
                                    var idx = line.indexOf(query, ignoreCase = true)
                                    while (idx >= 0) {
                                        addStyle(
                                            SpanStyle(background = highlightBg, color = highlightFg, fontWeight = FontWeight.Bold),
                                            idx,
                                            idx + query.length,
                                        )
                                        idx = line.indexOf(query, idx + query.length, ignoreCase = true)
                                    }
                                }
                                Text(text = annotated, fontFamily = JetBrainsMono, fontSize = 11.5.sp, lineHeight = 16.sp, color = lineColor)
                            } else {
                                Text(text = line, fontFamily = JetBrainsMono, fontSize = 11.5.sp, lineHeight = 16.sp, color = lineColor)
                            }
                        }
                        item {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("> ", fontFamily = JetBrainsMono, fontSize = 11.5.sp, color = MaterialTheme.colorScheme.primary)
                                if (cursorEnabled) {
                                    Box(
                                        modifier = Modifier
                                            .size(width = 7.dp, height = 13.dp)
                                            .background(MaterialTheme.colorScheme.primary.copy(alpha = cursorAlpha)),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    pendingRiskyCommand?.let { risky ->
        AlertDialog(
            onDismissRequest = { pendingRiskyCommand = null },
            title = { Text(stringResource(R.string.dev_term_warn_title)) },
            text = {
                Text(
                    text = stringResource(R.string.dev_term_warn_body, risky),
                    fontFamily = JetBrainsMono,
                    fontSize = 12.sp,
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        pendingRiskyCommand = null
                        callbacks.onRunCommand(risky)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier.testTag("dev_term_warn_confirm"),
                ) {
                    Text(stringResource(R.string.dev_term_warn_run))
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingRiskyCommand = null }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }

    activeSheet?.let { sheet ->
        ModalBottomSheet(onDismissRequest = { activeSheet = null }) {
            when (sheet) {
                TerminalSheetType.PRESETS -> PresetsSheetContent(
                    onSelectCommand = { cmd ->
                        activeSheet = null
                        triggerRun(cmd)
                    },
                )
                TerminalSheetType.APP_LOGCAT -> AppLogcatSheetContent(
                    apps = terminal.installedApps,
                    isLoading = terminal.isLoadingInstalledApps,
                    shizukuGranted = shizukuGranted,
                    lastSelectedPackage = terminal.lastAppLogcatPackage,
                    onReload = callbacks.onLoadInstalledApps,
                    onStart = { target, level, captureMode, outputMode, clearBufferFirst ->
                        activeSheet = null
                        callbacks.onStartAppLogcat(target, level, captureMode, outputMode, clearBufferFirst)
                    },
                )
                TerminalSheetType.BOOKMARKS -> BookmarksSheetContent(
                    bookmarks = terminal.bookmarks,
                    onRun = { cmd ->
                        activeSheet = null
                        triggerRun(cmd)
                    },
                    onRemove = { callbacks.onToggleBookmark(it) },
                )
                TerminalSheetType.HISTORY -> HistorySheetContent(
                    history = terminal.history,
                    onRun = { cmd ->
                        activeSheet = null
                        triggerRun(cmd)
                    },
                    onClearHistory = callbacks.onClearHistory,
                )
                TerminalSheetType.MACROS -> MacrosSheetContent(
                    macros = terminal.macros,
                    onAdd = { showAddMacroDialog = true },
                    onRun = { macro ->
                        activeSheet = null
                        callbacks.onRunMacro(macro)
                    },
                    onDelete = { callbacks.onDeleteMacro(it.id) },
                )
            }
        }
    }

    if (showAddMacroDialog) {
        AddMacroDialog(
            onDismiss = { showAddMacroDialog = false },
            onSave = { name, cmds ->
                callbacks.onSaveMacro(ShellMacro(id = UUID.randomUUID().toString(), name = name, commands = cmds))
                showAddMacroDialog = false
            },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PresetsSheetContent(onSelectCommand: (String) -> Unit) {
    var selectedCategory by remember { mutableStateOf(DeveloperShellCatalog.categories.first()) }
    val filtered = remember(selectedCategory) {
        DeveloperShellCatalog.presets.filter { it.category == selectedCategory }
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .padding(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(stringResource(R.string.dev_term_presets), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            DeveloperShellCatalog.categories.forEach { cat ->
                FilterChip(
                    selected = selectedCategory == cat,
                    onClick = { selectedCategory = cat },
                    label = { Text(cat) },
                )
            }
        }
        LazyColumn(modifier = Modifier.heightIn(max = 360.dp)) {
            items(filtered, key = { it.id }) { preset ->
                ListItem(
                    headlineContent = { Text(preset.title, fontWeight = FontWeight.Medium) },
                    supportingContent = {
                        Column {
                            Text(preset.description, style = MaterialTheme.typography.bodySmall)
                            Text(
                                preset.command,
                                fontFamily = JetBrainsMono,
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    },
                    modifier = Modifier.clickable { onSelectCommand(preset.command) },
                )
                HorizontalDivider(thickness = 0.5.dp)
            }
        }
    }
}

@Composable
private fun BookmarksSheetContent(
    bookmarks: List<String>,
    onRun: (String) -> Unit,
    onRemove: (String) -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(stringResource(R.string.dev_term_bookmarks), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        if (bookmarks.isEmpty()) {
            Text(stringResource(R.string.dev_bookmarks_empty), color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else {
            LazyColumn(modifier = Modifier.heightIn(max = 320.dp)) {
                items(bookmarks, key = { it }) { cmd ->
                    ListItem(
                        headlineContent = { Text(cmd, fontFamily = JetBrainsMono, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis) },
                        trailingContent = {
                            IconButton(onClick = { onRemove(cmd) }, modifier = Modifier.minimumInteractiveComponentSize()) {
                                Icon(Icons.Rounded.DeleteOutline, contentDescription = stringResource(R.string.action_delete))
                            }
                        },
                        modifier = Modifier.clickable { onRun(cmd) },
                    )
                    HorizontalDivider(thickness = 0.5.dp)
                }
            }
        }
    }
}

@Composable
private fun HistorySheetContent(
    history: List<String>,
    onRun: (String) -> Unit,
    onClearHistory: () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.dev_term_history), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            if (history.isNotEmpty()) {
                TextButton(onClick = onClearHistory) { Text(stringResource(R.string.dev_term_clear)) }
            }
        }
        if (history.isEmpty()) {
            Text(stringResource(R.string.dev_history_empty), color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else {
            LazyColumn(modifier = Modifier.heightIn(max = 320.dp)) {
                items(history) { cmd ->
                    ListItem(
                        headlineContent = { Text(cmd, fontFamily = JetBrainsMono, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis) },
                        modifier = Modifier.clickable { onRun(cmd) },
                    )
                    HorizontalDivider(thickness = 0.5.dp)
                }
            }
        }
    }
}

@Composable
private fun MacrosSheetContent(
    macros: List<ShellMacro>,
    onAdd: () -> Unit,
    onRun: (ShellMacro) -> Unit,
    onDelete: (ShellMacro) -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.dev_term_macros), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            FilledTonalButton(onClick = onAdd, modifier = Modifier.testTag("dev_macro_add_btn")) {
                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text(stringResource(R.string.dev_macro_add))
            }
        }
        if (macros.isEmpty()) {
            Text(stringResource(R.string.dev_macro_empty), color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else {
            LazyColumn(modifier = Modifier.heightIn(max = 320.dp)) {
                items(macros, key = { it.id }) { macro ->
                    ListItem(
                        headlineContent = { Text(macro.name, fontWeight = FontWeight.SemiBold) },
                        supportingContent = {
                            Text(
                                macro.commands.joinToString(" && "),
                                fontFamily = JetBrainsMono,
                                fontSize = 11.sp,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        },
                        trailingContent = {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                OutlinedButton(onClick = { onRun(macro) }) { Text(stringResource(R.string.dev_macro_run)) }
                                IconButton(onClick = { onDelete(macro) }, modifier = Modifier.minimumInteractiveComponentSize()) {
                                    Icon(Icons.Rounded.DeleteOutline, contentDescription = stringResource(R.string.action_delete))
                                }
                            }
                        },
                    )
                    HorizontalDivider(thickness = 0.5.dp)
                }
            }
        }
    }
}

@Composable
private fun AddMacroDialog(
    onDismiss: () -> Unit,
    onSave: (name: String, commands: List<String>) -> Unit,
) {
    var name by remember { mutableStateOf("") }
    var script by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.dev_macro_add)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(R.string.dev_macro_name_hint)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = script,
                    onValueChange = { script = it },
                    label = { Text(stringResource(R.string.dev_macro_commands_hint)) },
                    minLines = 3,
                    maxLines = 6,
                    textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMono),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val cmds = script.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.toList()
                    if (name.isNotBlank() && cmds.isNotEmpty()) onSave(name.trim(), cmds)
                },
            ) {
                Text(stringResource(R.string.action_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
        },
    )
}

internal fun copyTextToClipboard(context: Context, label: String, text: String) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
    cm.setPrimaryClip(ClipData.newPlainText(label, text))
}
