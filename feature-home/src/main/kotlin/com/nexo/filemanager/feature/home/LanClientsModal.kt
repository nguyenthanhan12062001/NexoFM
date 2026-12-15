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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.InsertDriveFile
import androidx.compose.material.icons.rounded.Lan
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Upload
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nexo.filemanager.core.format.ByteSizeFormatter
import com.nexo.filemanager.core.model.LanConnectionConfig
import com.nexo.filemanager.core.model.LanFileEntry
import com.nexo.filemanager.core.model.LanProtocol
import com.nexo.filemanager.designsystem.R
import com.nexo.filemanager.designsystem.theme.LocalNexoSpacing
import com.nexo.filemanager.designsystem.theme.LocalNexoSurfaces
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

data class LanBrowserUiState(
    val savedServers: List<LanConnectionConfig> = emptyList(),
    val activeServer: LanConnectionConfig? = null,
    val remotePath: String = "/",
    val entries: List<LanFileEntry> = emptyList(),
    val isLoading: Boolean = false,
    val isOfflineCache: Boolean = false,
    val cachedAtMillis: Long? = null,
    val errorMessage: String? = null,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LanClientsModal(
    state: LanBrowserUiState,
    onAddServer: (LanConnectionConfig) -> Unit,
    onDeleteServer: (String) -> Unit,
    onConnectServer: (LanConnectionConfig) -> Unit,
    onDisconnectServer: () -> Unit,
    onOpenRemoteDir: (String) -> Unit,
    onNavigateRemoteUp: () -> Unit,
    onRefreshRemote: () -> Unit,
    onDownloadFile: (LanFileEntry) -> Unit,
    onUploadLocalFile: (String) -> Unit,
    onCreateRemoteFolder: (String) -> Unit,
    onDeleteRemoteEntry: (LanFileEntry) -> Unit,
    onDismiss: () -> Unit,
) {
    BackHandler(enabled = state.activeServer != null) { onDisconnectServer() }
    BackHandler(enabled = state.activeServer == null) { onDismiss() }

    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val surfaces = LocalNexoSurfaces.current
    val spacing = LocalNexoSpacing.current
    var showAddDialog by remember { mutableStateOf(false) }
    var showMkdirDialog by remember { mutableStateOf(false) }
    var showUploadDialog by remember { mutableStateOf(false) }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 380.dp, max = 640.dp)
                .padding(bottom = 16.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = spacing.screenHorizontal, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (state.activeServer != null) {
                    IconButton(onClick = onDisconnectServer, modifier = Modifier.minimumInteractiveComponentSize()) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.cd_back))
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = state.activeServer?.name ?: stringResource(R.string.lan_title),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                    )
                    if (state.activeServer != null) {
                        Text(
                            text = "${state.activeServer.protocol.label} · ${state.remotePath}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                if (state.activeServer == null) {
                    Button(
                        onClick = { showAddDialog = true },
                        modifier = Modifier.testTag("lan_add_server_button"),
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(stringResource(R.string.lan_add_server))
                    }
                } else {
                    IconButton(onClick = { showUploadDialog = true }) {
                        Icon(Icons.Rounded.Upload, contentDescription = stringResource(R.string.lan_upload_file))
                    }
                    IconButton(onClick = { showMkdirDialog = true }) {
                        Icon(Icons.Rounded.CreateNewFolder, contentDescription = stringResource(R.string.action_new_folder))
                    }
                    IconButton(onClick = onRefreshRemote) {
                        Icon(Icons.Rounded.Refresh, contentDescription = stringResource(R.string.action_rescan))
                    }
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.action_close))
                }
            }

            HorizontalDivider(thickness = 0.5.dp, color = surfaces.subtleBorder)

            if (state.activeServer == null) {
                if (state.savedServers.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(240.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = stringResource(R.string.lan_no_servers),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                } else {
                    LazyColumn(
                        contentPadding = PaddingValues(horizontal = spacing.screenHorizontal, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        items(state.savedServers, key = { it.id }) { srv ->
                            Surface(
                                shape = MaterialTheme.shapes.medium,
                                color = surfaces.panelElevated,
                                border = BorderStroke(1.dp, surfaces.subtleBorder),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(MaterialTheme.shapes.medium)
                                    .clickable { onConnectServer(srv) },
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Icon(Icons.Rounded.Lan, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                    Spacer(Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(srv.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                        Text(
                                            "${srv.protocol.label} · ${srv.host}:${srv.port}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    OutlinedButton(onClick = { onConnectServer(srv) }) {
                                        Text(stringResource(R.string.lan_connect))
                                    }
                                    IconButton(onClick = { onDeleteServer(srv.id) }) {
                                        Icon(Icons.Rounded.DeleteOutline, contentDescription = stringResource(R.string.action_delete), tint = MaterialTheme.colorScheme.error)
                                    }
                                }
                            }
                        }
                    }
                }
            } else {
                when {
                    state.isLoading -> {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(260.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            CircularProgressIndicator()
                        }
                    }
                    state.errorMessage != null && !state.isOfflineCache -> {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(20.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Text(state.errorMessage, color = MaterialTheme.colorScheme.error)
                            Button(onClick = onRefreshRemote) {
                                Text(stringResource(R.string.action_retry))
                            }
                        }
                    }
                    else -> {
                        if (state.isOfflineCache) {
                            val formattedTime = remember(state.cachedAtMillis) {
                                state.cachedAtMillis?.let {
                                    SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(it))
                                } ?: "--:--"
                            }
                            Surface(
                                color = MaterialTheme.colorScheme.secondaryContainer,
                                shape = MaterialTheme.shapes.small,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = spacing.screenHorizontal, vertical = 6.dp)
                                    .testTag("lan_offline_cache_banner"),
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Text(
                                        text = stringResource(R.string.lan_offline_cache_banner, formattedTime),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                                        modifier = Modifier.weight(1f),
                                    )
                                    TextButton(onClick = onRefreshRemote) {
                                        Text(stringResource(R.string.action_retry))
                                    }
                                }
                            }
                        }
                        LazyColumn(
                            contentPadding = PaddingValues(horizontal = spacing.screenHorizontal, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            if (state.remotePath != "/" && state.remotePath.isNotBlank()) {
                                item(key = "__remote_up__") {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(8.dp))
                                            .clickable(onClick = onNavigateRemoteUp)
                                            .padding(10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                        Spacer(Modifier.width(10.dp))
                                        Text("..", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                                    }
                                }
                            }
                            items(state.entries, key = { it.remotePath }) { item ->
                                Surface(
                                    shape = MaterialTheme.shapes.small,
                                    color = surfaces.panelElevated,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(MaterialTheme.shapes.small)
                                        .clickable {
                                            if (item.isDirectory) onOpenRemoteDir(item.remotePath) else onDownloadFile(item)
                                        },
                                ) {
                                    Row(
                                        modifier = Modifier.padding(10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Icon(
                                            if (item.isDirectory) Icons.Rounded.Folder else Icons.Rounded.InsertDriveFile,
                                            contentDescription = null,
                                            tint = if (item.isDirectory) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                        Spacer(Modifier.width(10.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(item.name, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            if (!item.isDirectory) {
                                                Text(
                                                    ByteSizeFormatter.format(item.sizeBytes),
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                )
                                            }
                                        }
                                        if (!item.isDirectory) {
                                            IconButton(onClick = { onDownloadFile(item) }) {
                                                Icon(Icons.Rounded.Download, contentDescription = stringResource(R.string.lan_download_here))
                                            }
                                        }
                                        IconButton(onClick = { onDeleteRemoteEntry(item) }) {
                                            Icon(Icons.Rounded.DeleteOutline, contentDescription = stringResource(R.string.action_delete), tint = MaterialTheme.colorScheme.error)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAddDialog) {
        AddLanServerDialog(
            onDismiss = { showAddDialog = false },
            onSave = { cfg ->
                showAddDialog = false
                onAddServer(cfg)
            },
        )
    }

    if (showMkdirDialog) {
        var folderName by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showMkdirDialog = false },
            title = { Text(stringResource(R.string.action_new_folder)) },
            text = {
                OutlinedTextField(value = folderName, onValueChange = { folderName = it }, singleLine = true)
            },
            confirmButton = {
                Button(onClick = {
                    if (folderName.isNotBlank()) onCreateRemoteFolder(folderName.trim())
                    showMkdirDialog = false
                }) { Text(stringResource(R.string.action_confirm)) }
            },
            dismissButton = {
                TextButton(onClick = { showMkdirDialog = false }) { Text(stringResource(R.string.action_cancel)) }
            },
        )
    }

    if (showUploadDialog) {
        var localPath by remember { mutableStateOf("/storage/emulated/0/Download/") }
        AlertDialog(
            onDismissRequest = { showUploadDialog = false },
            title = { Text(stringResource(R.string.lan_upload_file)) },
            text = {
                OutlinedTextField(
                    value = localPath,
                    onValueChange = { localPath = it },
                    label = { Text(stringResource(R.string.lan_upload_hint)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                Button(onClick = {
                    if (localPath.isNotBlank()) onUploadLocalFile(localPath.trim())
                    showUploadDialog = false
                }) { Text(stringResource(R.string.lan_upload_file)) }
            },
            dismissButton = {
                TextButton(onClick = { showUploadDialog = false }) { Text(stringResource(R.string.action_cancel)) }
            },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AddLanServerDialog(
    onDismiss: () -> Unit,
    onSave: (LanConnectionConfig) -> Unit,
) {
    var protocol by remember { mutableStateOf(LanProtocol.FTP) }
    var name by remember { mutableStateOf("") }
    var host by remember { mutableStateOf("") }
    var port by remember { mutableStateOf(LanProtocol.FTP.defaultPort.toString()) }
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var pwdVisible by remember { mutableStateOf(false) }
    var shareName by remember { mutableStateOf("") }
    var basePath by remember { mutableStateOf("/") }
    var useHttps by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.lan_add_server)) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(stringResource(R.string.lan_protocol), style = MaterialTheme.typography.labelMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    LanProtocol.entries.forEach { p ->
                        FilterChip(
                            selected = protocol == p,
                            onClick = {
                                protocol = p
                                port = p.defaultPort.toString()
                            },
                            label = { Text(p.label) },
                        )
                    }
                }
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(R.string.lan_display_name)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = host,
                    onValueChange = { host = it },
                    label = { Text(stringResource(R.string.lan_host)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = port,
                    onValueChange = { port = it.filter { c -> c.isDigit() } },
                    label = { Text(stringResource(R.string.lan_port)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth(),
                )
                if (protocol == LanProtocol.SMB) {
                    OutlinedTextField(
                        value = shareName,
                        onValueChange = { shareName = it },
                        label = { Text(stringResource(R.string.lan_share_name)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                OutlinedTextField(
                    value = username,
                    onValueChange = { username = it },
                    label = { Text(stringResource(R.string.lan_username)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text(stringResource(R.string.lan_password)) },
                    singleLine = true,
                    visualTransformation = if (pwdVisible) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(onClick = { pwdVisible = !pwdVisible }) {
                            Icon(
                                if (pwdVisible) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                contentDescription = null,
                            )
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = basePath,
                    onValueChange = { basePath = it },
                    label = { Text(stringResource(R.string.lan_base_path)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (protocol == LanProtocol.WEBDAV) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(stringResource(R.string.lan_use_https))
                        Switch(checked = useHttps, onCheckedChange = { useHttps = it })
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (host.isNotBlank()) {
                        onSave(
                            LanConnectionConfig(
                                id = UUID.randomUUID().toString(),
                                name = name.ifBlank { "${protocol.label} (${host.trim()})" },
                                protocol = protocol,
                                host = host.trim(),
                                port = port.toIntOrNull() ?: protocol.defaultPort,
                                username = username.trim(),
                                password = password,
                                basePath = basePath.ifBlank { "/" },
                                shareName = shareName.trim(),
                                useHttps = useHttps,
                            )
                        )
                    }
                },
            ) { Text(stringResource(R.string.action_save)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
        },
    )
}
