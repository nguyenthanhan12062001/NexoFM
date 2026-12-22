package com.nexo.filemanager.feature.settings

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SaveAlt
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nexo.filemanager.core.model.AppLogTarget
import com.nexo.filemanager.core.model.AppLogcatCaptureMode
import com.nexo.filemanager.core.model.AppLogcatOutputMode
import com.nexo.filemanager.core.model.ShellLogcatLevel
import com.nexo.filemanager.designsystem.R
import com.nexo.filemanager.designsystem.theme.JetBrainsMono
import com.nexo.filemanager.designsystem.theme.LocalNexoSurfaces

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AppLogcatSheetContent(
    apps: List<AppLogTarget>,
    isLoading: Boolean,
    shizukuGranted: Boolean,
    lastSelectedPackage: String,
    onReload: () -> Unit,
    onStart: (
        target: AppLogTarget,
        level: ShellLogcatLevel,
        captureMode: AppLogcatCaptureMode,
        outputMode: AppLogcatOutputMode,
        clearBufferFirst: Boolean,
    ) -> Unit,
) {
    val surfaces = LocalNexoSurfaces.current
    var query by rememberSaveable { mutableStateOf("") }
    var showSystemApps by rememberSaveable { mutableStateOf(false) }
    var pickerExpanded by rememberSaveable { mutableStateOf(lastSelectedPackage.isBlank()) }
    var selectedPkg by rememberSaveable { mutableStateOf(lastSelectedPackage) }
    var captureMode by rememberSaveable { mutableStateOf(AppLogcatCaptureMode.CONTINUOUS) }
    var clearBufferFirst by rememberSaveable { mutableStateOf(false) }
    var level by rememberSaveable { mutableStateOf(ShellLogcatLevel.ALL) }
    var outputMode by rememberSaveable { mutableStateOf(AppLogcatOutputMode.TERMINAL) }

    LaunchedEffect(apps, lastSelectedPackage) {
        if (apps.isNotEmpty() && apps.none { it.packageName == selectedPkg }) {
            val preferred = apps.firstOrNull { it.packageName == lastSelectedPackage } ?: apps.first()
            selectedPkg = preferred.packageName
        }
    }

    val selectedTarget = remember(apps, selectedPkg) {
        apps.firstOrNull { it.packageName == selectedPkg } ?: apps.firstOrNull()
    }

    val filteredApps = remember(apps, query, showSystemApps, lastSelectedPackage) {
        val q = query.trim()
        val matching = apps.filter { app ->
            val includeType = showSystemApps ||
                !app.isSystem ||
                app.packageName == lastSelectedPackage ||
                app.packageName == selectedPkg
            val includeQuery = q.isEmpty() ||
                app.label.contains(q, ignoreCase = true) ||
                app.packageName.contains(q, ignoreCase = true) ||
                app.uid.toString().contains(q)
            includeType && includeQuery
        }
        matching.sortedWith(
            compareByDescending<AppLogTarget> { it.packageName == lastSelectedPackage }
                .thenByDescending { it.packageName.startsWith("com.nexo.filemanager") }
                .thenBy { it.isSystem }
                .thenBy { it.label.lowercase() },
        )
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .padding(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(Icons.Rounded.BugReport, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Text(
                    text = stringResource(R.string.dev_app_logcat),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            IconButton(
                onClick = onReload,
                modifier = Modifier.minimumInteractiveComponentSize().testTag("dev_app_logcat_reload"),
            ) {
                Icon(Icons.Rounded.Refresh, contentDescription = stringResource(R.string.dev_inspector_refresh))
            }
        }

        if (!shizukuGranted) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = surfaces.panelElevated,
                border = BorderStroke(1.dp, surfaces.warningTint.copy(alpha = 0.5f)),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = stringResource(R.string.dev_app_logcat_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(12.dp),
                )
            }
        }

        // Selected app summary card
        selectedTarget?.let { app ->
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = surfaces.panelElevated,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { pickerExpanded = !pickerExpanded }
                    .testTag("dev_app_logcat_selected_card"),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(
                                text = app.label,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (app.packageName == lastSelectedPackage && lastSelectedPackage.isNotBlank()) {
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                                ) {
                                    Text(
                                        text = stringResource(R.string.dev_app_logcat_recent),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                    )
                                }
                            }
                        }
                        Text(
                            text = "${app.packageName} · UID ${app.uid}",
                            fontFamily = JetBrainsMono,
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    TextButton(
                        onClick = { pickerExpanded = !pickerExpanded },
                        modifier = Modifier.minimumInteractiveComponentSize().testTag("dev_app_logcat_change_btn"),
                    ) {
                        Icon(Icons.Rounded.SwapHoriz, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(stringResource(R.string.dev_app_logcat_change))
                    }
                }
            }
        }

        // Expandable searchable app picker
        AnimatedVisibility(visible = pickerExpanded || selectedTarget == null) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        placeholder = { Text(stringResource(R.string.dev_app_logcat_search_hint)) },
                        leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, modifier = Modifier.size(18.dp)) },
                        singleLine = true,
                        modifier = Modifier.weight(1f).testTag("dev_app_logcat_search"),
                    )
                    FilterChip(
                        selected = showSystemApps,
                        onClick = { showSystemApps = !showSystemApps },
                        label = { Text(stringResource(R.string.dev_app_logcat_show_system), style = MaterialTheme.typography.labelSmall) },
                        modifier = Modifier.minimumInteractiveComponentSize().testTag("dev_app_logcat_system_toggle"),
                    )
                }

                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = surfaces.panelBase,
                    border = BorderStroke(1.dp, surfaces.subtleBorder),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    when {
                        isLoading && apps.isEmpty() -> {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(20.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center,
                            ) {
                                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                                Spacer(Modifier.width(10.dp))
                                Text(stringResource(R.string.dev_app_logcat_loading), style = MaterialTheme.typography.bodySmall)
                            }
                        }
                        filteredApps.isEmpty() -> {
                            Box(modifier = Modifier.fillMaxWidth().padding(20.dp), contentAlignment = Alignment.Center) {
                                Text(
                                    text = stringResource(R.string.dev_app_logcat_empty),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        else -> {
                            LazyColumn(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 120.dp, max = 240.dp),
                            ) {
                                items(filteredApps, key = { it.packageName }) { app ->
                                    val isSelected = app.packageName == selectedPkg
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .minimumInteractiveComponentSize()
                                            .clickable {
                                                selectedPkg = app.packageName
                                                pickerExpanded = false
                                            }
                                            .padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = app.label,
                                                style = MaterialTheme.typography.bodyMedium,
                                                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                            Text(
                                                text = "${app.packageName} · UID ${app.uid}",
                                                fontFamily = JetBrainsMono,
                                                fontSize = 11.sp,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                        if (isSelected) {
                                            Icon(
                                                imageVector = Icons.Rounded.Check,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(18.dp),
                                            )
                                        }
                                    }
                                    HorizontalDivider(color = surfaces.subtleBorder.copy(alpha = 0.45f))
                                }
                            }
                        }
                    }
                }
            }
        }

        // Capture mode
        Text(
            text = stringResource(R.string.dev_app_logcat_mode),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FilterChip(
                selected = captureMode == AppLogcatCaptureMode.DUMP_ALL,
                onClick = { captureMode = AppLogcatCaptureMode.DUMP_ALL },
                label = { Text(stringResource(R.string.dev_app_logcat_dump_all)) },
                modifier = Modifier.weight(1f).minimumInteractiveComponentSize().testTag("dev_app_logcat_mode_dump"),
            )
            FilterChip(
                selected = captureMode == AppLogcatCaptureMode.CONTINUOUS,
                onClick = { captureMode = AppLogcatCaptureMode.CONTINUOUS },
                label = { Text(stringResource(R.string.dev_app_logcat_continuous)) },
                modifier = Modifier.weight(1f).minimumInteractiveComponentSize().testTag("dev_app_logcat_mode_live"),
            )
        }

        // Clear buffer toggle before continuous capture
        AnimatedVisibility(visible = captureMode == AppLogcatCaptureMode.CONTINUOUS) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = surfaces.panelElevated,
                border = BorderStroke(1.dp, surfaces.subtleBorder),
                modifier = Modifier
                    .fillMaxWidth()
                    .minimumInteractiveComponentSize()
                    .clickable { clearBufferFirst = !clearBufferFirst }
                    .testTag("dev_app_logcat_clear_buffer_row"),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = stringResource(R.string.dev_app_logcat_clear_buffer),
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.weight(1f).padding(end = 8.dp),
                    )
                    Switch(
                        checked = clearBufferFirst,
                        onCheckedChange = { clearBufferFirst = it },
                        modifier = Modifier.testTag("dev_app_logcat_clear_buffer_switch"),
                    )
                }
            }
        }

        // Log level chips
        Text(
            text = stringResource(R.string.dev_app_logcat_level),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            ShellLogcatLevel.entries.forEach { lvl ->
                FilterChip(
                    selected = level == lvl,
                    onClick = { level = lvl },
                    label = { Text(lvl.label, fontFamily = JetBrainsMono) },
                    modifier = Modifier.minimumInteractiveComponentSize().testTag("dev_app_logcat_level_${lvl.name.lowercase()}"),
                )
            }
        }

        // Output destination
        Text(
            text = stringResource(R.string.dev_app_logcat_output),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FilterChip(
                selected = outputMode == AppLogcatOutputMode.TERMINAL,
                onClick = { outputMode = AppLogcatOutputMode.TERMINAL },
                leadingIcon = { Icon(Icons.Rounded.Terminal, contentDescription = null, modifier = Modifier.size(16.dp)) },
                label = { Text(stringResource(R.string.dev_app_logcat_out_terminal)) },
                modifier = Modifier.weight(1f).minimumInteractiveComponentSize().testTag("dev_app_logcat_out_terminal"),
            )
            FilterChip(
                selected = outputMode == AppLogcatOutputMode.TXT_FILE,
                onClick = { outputMode = AppLogcatOutputMode.TXT_FILE },
                leadingIcon = { Icon(Icons.Rounded.SaveAlt, contentDescription = null, modifier = Modifier.size(16.dp)) },
                label = { Text(stringResource(R.string.dev_app_logcat_out_txt)) },
                modifier = Modifier.weight(1f).minimumInteractiveComponentSize().testTag("dev_app_logcat_out_txt"),
            )
        }

        Button(
            onClick = {
                selectedTarget?.let { target ->
                    val shouldClear = clearBufferFirst && captureMode == AppLogcatCaptureMode.CONTINUOUS
                    onStart(target, level, captureMode, outputMode, shouldClear)
                }
            },
            enabled = selectedTarget != null,
            modifier = Modifier
                .fillMaxWidth()
                .minimumInteractiveComponentSize()
                .testTag("dev_app_logcat_start_btn"),
        ) {
            Icon(
                imageVector = if (outputMode == AppLogcatOutputMode.TXT_FILE) Icons.Rounded.SaveAlt else Icons.Rounded.PlayArrow,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = if (outputMode == AppLogcatOutputMode.TXT_FILE) {
                    stringResource(R.string.dev_app_logcat_start_file)
                } else {
                    stringResource(R.string.dev_app_logcat_start_terminal)
                },
            )
        }
    }
}
