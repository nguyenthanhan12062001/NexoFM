package com.nexo.filemanager.feature.home

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nexo.filemanager.core.webserver.PhpConfig
import com.nexo.filemanager.core.webserver.WebAuthConfig
import com.nexo.filemanager.core.webserver.WebHostingMode
import com.nexo.filemanager.core.webserver.WebRequestLogEntry
import com.nexo.filemanager.core.webserver.WebServerRuntimeStatus
import com.nexo.filemanager.core.webserver.WebsiteProfile
import com.nexo.filemanager.designsystem.R
import com.nexo.filemanager.designsystem.theme.JetBrainsMono
import com.nexo.filemanager.designsystem.theme.LocalNexoSpacing
import com.nexo.filemanager.designsystem.theme.LocalNexoSurfaces
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WebServerModal(
    status: WebServerRuntimeStatus,
    profiles: List<WebsiteProfile>,
    activeProfileId: String,
    logs: List<WebRequestLogEntry>,
    currentBrowsePath: String,
    onSelectProfile: (String) -> Unit,
    onSaveProfile: (WebsiteProfile, rawPassword: String?) -> Unit,
    onDeleteProfile: (String) -> Unit,
    onStartServer: (profileId: String?) -> Unit,
    onStopServer: () -> Unit,
    onRefreshDiagnostics: (rootPath: String?) -> Unit,
    onCreateSampleFiles: (rootPath: String, mode: WebHostingMode) -> Unit,
    onCreateSqliteDatabase: (rootPath: String, dbName: String) -> Unit,
    onClearLogs: () -> Unit,
    onCopyUrl: (String) -> Unit,
    onOpenWebsiteRootInBrowse: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    BackHandler(onBack = onDismiss)
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val surfaces = LocalNexoSurfaces.current

    var selectedTab by remember { mutableIntStateOf(0) }
    var editingProfile by remember { mutableStateOf<WebsiteProfile?>(null) }

    val activeProfile = remember(profiles, activeProfileId) {
        profiles.firstOrNull { it.id == activeProfileId } ?: profiles.firstOrNull()
    }

    LaunchedEffect(activeProfile?.id, activeProfile?.rootPath) {
        onRefreshDiagnostics(activeProfile?.rootPath)
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        modifier = Modifier.testTag("webserver_modal_sheet"),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 420.dp, max = 720.dp)
                .padding(bottom = 16.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = LocalNexoSpacing.current.screenHorizontal, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Public,
                    contentDescription = null,
                    tint = if (status.isRunning) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.primary,
                )
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.webserver_title),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = if (status.isRunning) {
                            "${stringResource(R.string.webserver_status_running)} · ${status.activeProfileName} :${status.port}"
                        } else {
                            "${stringResource(R.string.webserver_status_stopped)} · ${activeProfile?.name.orEmpty()}"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = if (status.isRunning) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                IconButton(
                    onClick = { onRefreshDiagnostics(activeProfile?.rootPath) },
                    modifier = Modifier.minimumInteractiveComponentSize(),
                ) {
                    Icon(Icons.Rounded.Refresh, contentDescription = stringResource(R.string.action_rescan))
                }
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("webserver_close_btn"),
                ) {
                    Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.action_close))
                }
            }

            val tabs = listOf(
                stringResource(R.string.webserver_tab_overview),
                stringResource(R.string.webserver_tab_sites),
                stringResource(R.string.webserver_tab_php),
                stringResource(R.string.webserver_tab_db),
                stringResource(R.string.webserver_tab_logs),
            )
            PrimaryScrollableTabRow(
                selectedTabIndex = selectedTab,
                edgePadding = 12.dp,
            ) {
                tabs.forEachIndexed { index, label ->
                    Tab(
                        selected = selectedTab == index,
                        onClick = { selectedTab = index },
                        text = { Text(label, maxLines = 1) },
                        modifier = Modifier.testTag("webserver_tab_$index"),
                    )
                }
            }

            HorizontalDivider(thickness = 0.5.dp, color = surfaces.subtleBorder)

            when (selectedTab) {
                0 -> OverviewTab(
                    status = status,
                    activeProfile = activeProfile,
                    onStart = { onStartServer(activeProfile?.id) },
                    onStop = onStopServer,
                    onCopyUrl = onCopyUrl,
                    onCreateSampleFiles = onCreateSampleFiles,
                    onOpenFolder = {
                        val path = (if (status.isRunning) status.rootPath else activeProfile?.rootPath).orEmpty()
                        if (path.isNotBlank()) {
                            onOpenWebsiteRootInBrowse(path)
                            onDismiss()
                        }
                    },
                )
                1 -> WebsitesTab(
                    profiles = profiles,
                    activeProfileId = activeProfile?.id.orEmpty(),
                    runningProfileId = if (status.isRunning) status.activeProfileId else null,
                    currentBrowsePath = currentBrowsePath,
                    onSelectProfile = onSelectProfile,
                    onAddProfile = {
                        editingProfile = WebsiteProfile(
                            id = "site_${UUID.randomUUID().toString().take(8)}",
                            name = "Site ${profiles.size + 1}",
                            rootPath = currentBrowsePath.ifBlank { "/storage/emulated/0/nexo_www" },
                            mode = WebHostingMode.STATIC,
                            port = 8080,
                        )
                    },
                    onEditProfile = { editingProfile = it },
                    onDeleteProfile = onDeleteProfile,
                    onStartProfile = { onStartServer(it.id) },
                )
                2 -> PhpConfigTab(
                    activeProfile = activeProfile,
                    status = status,
                    onSavePhpConfig = { updatedProfile ->
                        onSaveProfile(updatedProfile, null)
                    },
                )
                3 -> DatabaseTab(
                    status = status,
                    activeRootPath = activeProfile?.rootPath.orEmpty(),
                    onCreateSqliteDb = onCreateSqliteDatabase,
                    onRefresh = { onRefreshDiagnostics(activeProfile?.rootPath) },
                )
                4 -> LogsTab(
                    logs = logs,
                    onClearLogs = onClearLogs,
                )
            }
        }
    }

    editingProfile?.let { target ->
        WebsiteProfileEditorDialog(
            initial = target,
            currentBrowsePath = currentBrowsePath,
            onDismiss = { editingProfile = null },
            onSave = { updated, rawPassword ->
                onSaveProfile(updated, rawPassword)
                onSelectProfile(updated.id)
                editingProfile = null
            },
            onCreateSampleFiles = onCreateSampleFiles,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun OverviewTab(
    status: WebServerRuntimeStatus,
    activeProfile: WebsiteProfile?,
    onStart: () -> Unit,
    onStop: () -> Unit,
    onCopyUrl: (String) -> Unit,
    onCreateSampleFiles: (rootPath: String, mode: WebHostingMode) -> Unit,
    onOpenFolder: () -> Unit,
) {
    val surfaces = LocalNexoSurfaces.current
    val effectiveRoot = if (status.isRunning) status.rootPath else activeProfile?.rootPath.orEmpty()
    val effectiveMode = if (status.isRunning) status.mode else (activeProfile?.mode ?: WebHostingMode.STATIC)
    val effectivePort = if (status.isRunning) status.port else (activeProfile?.port ?: 8080)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = LocalNexoSpacing.current.screenHorizontal, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Surface(
            shape = MaterialTheme.shapes.medium,
            color = if (status.isRunning) {
                MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
            } else {
                surfaces.panelElevated
            },
            border = BorderStroke(
                1.dp,
                if (status.isRunning) MaterialTheme.colorScheme.primary.copy(alpha = 0.45f) else surfaces.subtleBorder,
            ),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = activeProfile?.name ?: status.activeProfileName.ifBlank { "-" },
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = "${modeLabel(effectiveMode)} · ${stringResource(R.string.webserver_port)} $effectivePort",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Button(
                        onClick = if (status.isRunning) onStop else onStart,
                        colors = if (status.isRunning) {
                            ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                        } else {
                            ButtonDefaults.buttonColors()
                        },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("webserver_start_stop_btn"),
                    ) {
                        Icon(
                            imageVector = if (status.isRunning) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            if (status.isRunning) {
                                stringResource(R.string.webserver_stop_action)
                            } else {
                                stringResource(R.string.webserver_start_action)
                            }
                        )
                    }
                }

                if (status.isRunning && status.accessUrl.isNotBlank()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.webserver_access_url),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                text = status.accessUrl,
                                style = MaterialTheme.typography.bodyMedium,
                                fontFamily = JetBrainsMono,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                        IconButton(
                            onClick = { onCopyUrl(status.accessUrl) },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("webserver_copy_url_btn"),
                        ) {
                            Icon(
                                Icons.Rounded.ContentCopy,
                                contentDescription = stringResource(R.string.action_copy),
                            )
                        }
                    }
                }

                if (!status.lastError.isNullOrBlank()) {
                    Text(
                        text = status.lastError!!,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        }

        // Metrics row
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            MetricTile(
                label = stringResource(R.string.webserver_requests_total),
                value = status.totalRequests.toString(),
                modifier = Modifier.weight(1f),
            )
            MetricTile(
                label = stringResource(R.string.webserver_active_conns),
                value = status.activeConnections.toString(),
                modifier = Modifier.weight(1f),
            )
            MetricTile(
                label = stringResource(R.string.webserver_errors_total),
                value = status.errorRequests.toString(),
                modifier = Modifier.weight(1f),
            )
        }

        // Root Folder & Quick Actions
        Surface(
            shape = MaterialTheme.shapes.medium,
            color = surfaces.panelElevated,
            border = BorderStroke(1.dp, surfaces.subtleBorder),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = stringResource(R.string.webserver_root_path),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = effectiveRoot.ifBlank { "-" },
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = JetBrainsMono,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedButton(
                        onClick = onOpenFolder,
                        enabled = effectiveRoot.isNotBlank(),
                        modifier = Modifier.minimumInteractiveComponentSize(),
                    ) {
                        Icon(Icons.Rounded.FolderOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.action_open_folder))
                    }
                    OutlinedButton(
                        onClick = { if (effectiveRoot.isNotBlank()) onCreateSampleFiles(effectiveRoot, effectiveMode) },
                        enabled = effectiveRoot.isNotBlank(),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("webserver_create_starter_btn"),
                    ) {
                        Text(stringResource(R.string.webserver_create_starter))
                    }
                }
            }
        }

        // PHP & SQLite Diagnostics Card
        Surface(
            shape = MaterialTheme.shapes.medium,
            color = surfaces.panelElevated,
            border = BorderStroke(1.dp, surfaces.subtleBorder),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("webserver_php_diagnostic_card"),
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                val php = status.phpRuntime
                Text(
                    text = stringResource(R.string.webserver_php_runtime),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                if (php.isAvailable) {
                    Text(
                        text = stringResource(R.string.webserver_php_available, php.versionString, php.sapiName),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.tertiary,
                        fontWeight = FontWeight.Medium,
                    )
                    if (php.abi.isNotBlank() || php.binaryPath.isNotBlank()) {
                        Text(
                            text = "${php.abi} · ${php.binaryPath}",
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = JetBrainsMono,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (php.extensions.isNotEmpty()) {
                        Text(
                            text = php.extensions.joinToString(", "),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                } else {
                    Text(
                        text = stringResource(R.string.webserver_php_unavailable),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                    )
                    if (php.diagnosticMessage.isNotBlank()) {
                        Text(
                            text = php.diagnosticMessage,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun WebsitesTab(
    profiles: List<WebsiteProfile>,
    activeProfileId: String,
    runningProfileId: String?,
    currentBrowsePath: String,
    onSelectProfile: (String) -> Unit,
    onAddProfile: () -> Unit,
    onEditProfile: (WebsiteProfile) -> Unit,
    onDeleteProfile: (String) -> Unit,
    onStartProfile: (WebsiteProfile) -> Unit,
) {
    val surfaces = LocalNexoSurfaces.current
    LazyColumn(
        contentPadding = PaddingValues(horizontal = LocalNexoSpacing.current.screenHorizontal, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item(key = "add_site_header") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.webserver_tab_sites),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                Button(
                    onClick = onAddProfile,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("webserver_add_site_btn"),
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(stringResource(R.string.webserver_add_site))
                }
            }
        }

        items(profiles, key = { it.id }) { profile ->
            val isSelected = profile.id == activeProfileId
            val isRunningHere = profile.id == runningProfileId
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = surfaces.panelElevated,
                border = BorderStroke(
                    width = 1.dp,
                    color = when {
                        isRunningHere -> MaterialTheme.colorScheme.tertiary.copy(alpha = 0.65f)
                        isSelected -> MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)
                        else -> surfaces.subtleBorder
                    },
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(MaterialTheme.shapes.medium)
                    .clickable { onSelectProfile(profile.id) },
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RadioButton(
                        selected = isSelected,
                        onClick = { onSelectProfile(profile.id) },
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = profile.name,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            text = "${modeLabel(profile.mode)} · :${profile.port} · ${profile.resolvedDefaultDocument()}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Text(
                            text = profile.rootPath,
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = JetBrainsMono,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    IconButton(
                        onClick = { onStartProfile(profile) },
                        modifier = Modifier.minimumInteractiveComponentSize(),
                    ) {
                        Icon(
                            Icons.Rounded.PlayArrow,
                            contentDescription = stringResource(R.string.webserver_start_action),
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    }
                    IconButton(
                        onClick = { onEditProfile(profile) },
                        modifier = Modifier.minimumInteractiveComponentSize(),
                    ) {
                        Icon(Icons.Rounded.Edit, contentDescription = stringResource(R.string.webserver_edit_site))
                    }
                    if (profiles.size > 1) {
                        IconButton(
                            onClick = { onDeleteProfile(profile.id) },
                            modifier = Modifier.minimumInteractiveComponentSize(),
                        ) {
                            Icon(
                                Icons.Rounded.DeleteOutline,
                                contentDescription = stringResource(R.string.action_delete),
                                tint = MaterialTheme.colorScheme.error,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PhpConfigTab(
    activeProfile: WebsiteProfile?,
    status: WebServerRuntimeStatus,
    onSavePhpConfig: (WebsiteProfile) -> Unit,
) {
    if (activeProfile == null) return
    var memoryLimit by remember(activeProfile.id, activeProfile.phpConfig) {
        mutableStateOf(activeProfile.phpConfig.memoryLimitMb.toString())
    }
    var execTime by remember(activeProfile.id, activeProfile.phpConfig) {
        mutableStateOf(activeProfile.phpConfig.maxExecutionTimeSec.toString())
    }
    var uploadMax by remember(activeProfile.id, activeProfile.phpConfig) {
        mutableStateOf(activeProfile.phpConfig.uploadMaxFilesizeMb.toString())
    }
    var postMax by remember(activeProfile.id, activeProfile.phpConfig) {
        mutableStateOf(activeProfile.phpConfig.postMaxSizeMb.toString())
    }
    var displayErrors by remember(activeProfile.id, activeProfile.phpConfig) {
        mutableStateOf(activeProfile.phpConfig.displayErrors)
    }
    var customIni by remember(activeProfile.id, activeProfile.phpConfig) {
        mutableStateOf(activeProfile.phpConfig.customIniDirectives)
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = LocalNexoSpacing.current.screenHorizontal, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = "${activeProfile.name} · ${if (status.phpRuntime.isAvailable) "PHP ${status.phpRuntime.versionString}" else stringResource(R.string.webserver_php_unavailable)}",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedTextField(
                value = memoryLimit,
                onValueChange = { memoryLimit = it.filter(Char::isDigit).take(4) },
                label = { Text(stringResource(R.string.webserver_php_memory)) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                singleLine = true,
                modifier = Modifier.weight(1f),
            )
            OutlinedTextField(
                value = execTime,
                onValueChange = { execTime = it.filter(Char::isDigit).take(4) },
                label = { Text(stringResource(R.string.webserver_php_exec_time)) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                singleLine = true,
                modifier = Modifier.weight(1f),
            )
        }

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedTextField(
                value = uploadMax,
                onValueChange = { uploadMax = it.filter(Char::isDigit).take(4) },
                label = { Text(stringResource(R.string.webserver_php_upload_max)) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                singleLine = true,
                modifier = Modifier.weight(1f),
            )
            OutlinedTextField(
                value = postMax,
                onValueChange = { postMax = it.filter(Char::isDigit).take(4) },
                label = { Text(stringResource(R.string.webserver_php_post_max)) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                singleLine = true,
                modifier = Modifier.weight(1f),
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.webserver_php_display_errors),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f),
            )
            Switch(
                checked = displayErrors,
                onCheckedChange = { displayErrors = it },
            )
        }

        OutlinedTextField(
            value = customIni,
            onValueChange = { customIni = it },
            label = { Text(stringResource(R.string.webserver_php_custom_ini)) },
            minLines = 3,
            maxLines = 6,
            modifier = Modifier.fillMaxWidth(),
        )

        Button(
            onClick = {
                val nextPhp = activeProfile.phpConfig.copy(
                    memoryLimitMb = (memoryLimit.toIntOrNull() ?: 128).coerceIn(16, 1024),
                    maxExecutionTimeSec = (execTime.toIntOrNull() ?: 30).coerceIn(5, 300),
                    uploadMaxFilesizeMb = (uploadMax.toIntOrNull() ?: 32).coerceIn(1, 512),
                    postMaxSizeMb = (postMax.toIntOrNull() ?: 32).coerceIn(1, 512),
                    displayErrors = displayErrors,
                    customIniDirectives = customIni,
                )
                onSavePhpConfig(activeProfile.copy(phpConfig = nextPhp))
            },
            modifier = Modifier
                .fillMaxWidth()
                .minimumInteractiveComponentSize()
                .testTag("webserver_save_php_btn"),
        ) {
            Text(stringResource(R.string.action_save))
        }
    }
}

@Composable
private fun DatabaseTab(
    status: WebServerRuntimeStatus,
    activeRootPath: String,
    onCreateSqliteDb: (rootPath: String, dbName: String) -> Unit,
    onRefresh: () -> Unit,
) {
    val surfaces = LocalNexoSurfaces.current
    var newDbName by remember { mutableStateOf("app.sqlite") }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = LocalNexoSpacing.current.screenHorizontal, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Surface(
            shape = MaterialTheme.shapes.medium,
            color = surfaces.panelElevated,
            border = BorderStroke(1.dp, surfaces.subtleBorder),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(Icons.Rounded.Storage, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Text(
                        text = stringResource(R.string.webserver_db_sqlite_title),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(onClick = onRefresh) {
                        Icon(Icons.Rounded.Refresh, contentDescription = stringResource(R.string.action_rescan))
                    }
                }
                Text(
                    text = "SQLite: ${if (status.databaseStatus.sqliteAvailable) "Ready" else "Unavailable"} · PDO_SQLITE: ${if (status.databaseStatus.pdoSqliteAvailable) "Ready" else "Requires PHP runtime"}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                OutlinedTextField(
                    value = newDbName,
                    onValueChange = { newDbName = it },
                    label = { Text(stringResource(R.string.webserver_db_create_name)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Button(
                    onClick = {
                        if (activeRootPath.isNotBlank() && newDbName.isNotBlank()) {
                            onCreateSqliteDb(activeRootPath, newDbName)
                        }
                    },
                    enabled = activeRootPath.isNotBlank() && newDbName.isNotBlank(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .minimumInteractiveComponentSize()
                        .testTag("webserver_create_db_btn"),
                ) {
                    Text(stringResource(R.string.webserver_db_create_btn))
                }

                if (status.databaseStatus.databaseFiles.isNotEmpty()) {
                    HorizontalDivider(thickness = 0.5.dp, color = surfaces.subtleBorder)
                    status.databaseStatus.databaseFiles.forEach { filePath ->
                        Text(
                            text = filePath,
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = JetBrainsMono,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }
        }

        Surface(
            shape = MaterialTheme.shapes.medium,
            color = surfaces.panelBase,
            border = BorderStroke(1.dp, surfaces.subtleBorder),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = status.databaseStatus.mariaDbStatus,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = stringResource(R.string.webserver_db_mariadb_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun LogsTab(
    logs: List<WebRequestLogEntry>,
    onClearLogs: () -> Unit,
) {
    val surfaces = LocalNexoSurfaces.current
    val timeFormatter = remember { SimpleDateFormat("HH:mm:ss", Locale.US) }

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = LocalNexoSpacing.current.screenHorizontal, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "${logs.size} requests",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            TextButton(onClick = onClearLogs, enabled = logs.isNotEmpty()) {
                Text(stringResource(R.string.webserver_clear_logs))
            }
        }

        if (logs.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(200.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = stringResource(R.string.webserver_logs_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            LazyColumn(
                contentPadding = PaddingValues(horizontal = LocalNexoSpacing.current.screenHorizontal, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(logs) { item ->
                    Surface(
                        shape = MaterialTheme.shapes.small,
                        color = surfaces.panelElevated,
                        border = BorderStroke(1.dp, surfaces.subtleBorder),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Row(
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(
                                    text = "${item.statusCode} ${item.method} ${item.path}",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontFamily = JetBrainsMono,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (item.statusCode >= 400) {
                                        MaterialTheme.colorScheme.error
                                    } else {
                                        MaterialTheme.colorScheme.primary
                                    },
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                Text(
                                    text = "${item.durationMs}ms",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontFamily = JetBrainsMono,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Text(
                                text = "${timeFormatter.format(Date(item.timestampMillis))} · ${item.handlerType} · ${item.clientIp}${if (item.detail.isNotBlank()) " · ${item.detail}" else ""}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun WebsiteProfileEditorDialog(
    initial: WebsiteProfile,
    currentBrowsePath: String,
    onDismiss: () -> Unit,
    onSave: (WebsiteProfile, rawPassword: String?) -> Unit,
    onCreateSampleFiles: (rootPath: String, mode: WebHostingMode) -> Unit,
) {
    var name by remember { mutableStateOf(initial.name) }
    var rootPath by remember { mutableStateOf(initial.rootPath) }
    var mode by remember { mutableStateOf(initial.mode) }
    var port by remember { mutableStateOf(initial.port.toString()) }
    var defaultDoc by remember { mutableStateOf(initial.defaultDocument) }
    var dirListing by remember { mutableStateOf(initial.directoryListing) }
    var bindLanOnly by remember { mutableStateOf(initial.bindLanOnly) }
    var autoStart by remember { mutableStateOf(initial.autoStart) }
    var authEnabled by remember { mutableStateOf(initial.authConfig.enabled) }
    var authUser by remember { mutableStateOf(initial.authConfig.username) }
    var authPassword by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.webserver_edit_site)) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(R.string.webserver_site_name)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = rootPath,
                    onValueChange = { rootPath = it },
                    label = { Text(stringResource(R.string.webserver_root_path)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (currentBrowsePath.isNotBlank()) {
                        OutlinedButton(onClick = { rootPath = currentBrowsePath }) {
                            Text(stringResource(R.string.webserver_use_current_folder))
                        }
                    }
                    OutlinedButton(
                        onClick = {
                            if (rootPath.isNotBlank()) onCreateSampleFiles(rootPath.trim(), mode)
                        },
                    ) {
                        Text(stringResource(R.string.webserver_create_starter))
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = mode == WebHostingMode.STATIC,
                        onClick = {
                            mode = WebHostingMode.STATIC
                            if (defaultDoc == "index.php") defaultDoc = "index.html"
                        },
                        label = { Text(stringResource(R.string.webserver_mode_static)) },
                    )
                    FilterChip(
                        selected = mode == WebHostingMode.PHP,
                        onClick = {
                            mode = WebHostingMode.PHP
                            if (defaultDoc == "index.html") defaultDoc = "index.php"
                        },
                        label = { Text(stringResource(R.string.webserver_mode_php)) },
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = port,
                        onValueChange = { port = it.filter(Char::isDigit).take(5) },
                        label = { Text(stringResource(R.string.webserver_port)) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = defaultDoc,
                        onValueChange = { defaultDoc = it },
                        label = { Text(stringResource(R.string.webserver_default_doc)) },
                        singleLine = true,
                        modifier = Modifier.weight(1.4f),
                    )
                }

                SwitchRow(
                    label = stringResource(R.string.webserver_dir_listing),
                    checked = dirListing,
                    onCheckedChange = { dirListing = it },
                )
                SwitchRow(
                    label = stringResource(R.string.webserver_bind_lan_only),
                    checked = bindLanOnly,
                    onCheckedChange = { bindLanOnly = it },
                )
                SwitchRow(
                    label = stringResource(R.string.webserver_auto_start),
                    checked = autoStart,
                    onCheckedChange = { autoStart = it },
                )
                SwitchRow(
                    label = stringResource(R.string.webserver_auth_title),
                    checked = authEnabled,
                    onCheckedChange = { authEnabled = it },
                )
                if (authEnabled) {
                    OutlinedTextField(
                        value = authUser,
                        onValueChange = { authUser = it },
                        label = { Text(stringResource(R.string.webserver_auth_user)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = authPassword,
                        onValueChange = { authPassword = it },
                        label = { Text(stringResource(R.string.webserver_auth_password)) },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val updated = initial.copy(
                        name = name.trim().ifBlank { "Website" },
                        rootPath = rootPath.trim(),
                        mode = mode,
                        port = (port.toIntOrNull() ?: 8080).coerceIn(1024, 65535),
                        defaultDocument = defaultDoc.trim(),
                        directoryListing = dirListing,
                        bindLanOnly = bindLanOnly,
                        autoStart = autoStart,
                        authConfig = WebAuthConfig(
                            enabled = authEnabled,
                            username = authUser.trim().ifBlank { "admin" },
                            passwordSaltAndHash = initial.authConfig.passwordSaltAndHash,
                        ),
                    )
                    onSave(updated, authPassword.takeIf { it.isNotBlank() })
                },
                enabled = rootPath.isNotBlank(),
            ) {
                Text(stringResource(R.string.action_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        },
    )
}

@Composable
private fun SwitchRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.weight(1f),
        )
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun MetricTile(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
) {
    val surfaces = LocalNexoSurfaces.current
    Surface(
        shape = MaterialTheme.shapes.small,
        color = surfaces.panelElevated,
        border = BorderStroke(1.dp, surfaces.subtleBorder),
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = value,
                style = MaterialTheme.typography.titleMedium,
                fontFamily = JetBrainsMono,
                fontWeight = FontWeight.Bold,
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun modeLabel(mode: WebHostingMode): String = when (mode) {
    WebHostingMode.STATIC -> stringResource(R.string.webserver_mode_static)
    WebHostingMode.PHP -> stringResource(R.string.webserver_mode_php)
}
