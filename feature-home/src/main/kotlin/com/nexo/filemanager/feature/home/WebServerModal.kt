package com.nexo.filemanager.feature.home

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nexo.filemanager.core.webserver.WebHostingMode
import com.nexo.filemanager.core.webserver.WebRequestLogEntry
import com.nexo.filemanager.core.webserver.WebServerRuntimeStatus
import com.nexo.filemanager.core.webserver.WebsiteProfile
import com.nexo.filemanager.designsystem.R
import com.nexo.filemanager.designsystem.theme.JetBrainsMono
import com.nexo.filemanager.designsystem.theme.LocalNexoSpacing
import com.nexo.filemanager.designsystem.theme.LocalNexoSurfaces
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
                0 -> WebServerOverviewTab(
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
                1 -> WebServerWebsitesTab(
                    profiles = profiles,
                    activeProfileId = activeProfile?.id.orEmpty(),
                    runningProfileId = if (status.isRunning) status.activeProfileId else null,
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
                2 -> WebServerPhpConfigTab(
                    activeProfile = activeProfile,
                    status = status,
                    onSavePhpConfig = { updatedProfile ->
                        onSaveProfile(updatedProfile, null)
                    },
                )
                3 -> WebServerDatabaseTab(
                    status = status,
                    activeRootPath = activeProfile?.rootPath.orEmpty(),
                    onCreateSqliteDb = onCreateSqliteDatabase,
                    onRefresh = { onRefreshDiagnostics(activeProfile?.rootPath) },
                )
                4 -> WebServerLogsTab(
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

@Composable
internal fun WebSwitchRow(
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
internal fun WebMetricTile(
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
internal fun webModeLabel(mode: WebHostingMode): String = when (mode) {
    WebHostingMode.STATIC -> stringResource(R.string.webserver_mode_static)
    WebHostingMode.PHP -> stringResource(R.string.webserver_mode_php)
}
