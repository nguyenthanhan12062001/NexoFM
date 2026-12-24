package com.nexo.filemanager.feature.home

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nexo.filemanager.core.webserver.WebAuthConfig
import com.nexo.filemanager.core.webserver.WebHostingMode
import com.nexo.filemanager.core.webserver.WebsiteProfile
import com.nexo.filemanager.designsystem.R
import com.nexo.filemanager.designsystem.theme.JetBrainsMono
import com.nexo.filemanager.designsystem.theme.LocalNexoSpacing
import com.nexo.filemanager.designsystem.theme.LocalNexoSurfaces

@Composable
internal fun WebServerWebsitesTab(
    profiles: List<WebsiteProfile>,
    activeProfileId: String,
    runningProfileId: String?,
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
                            text = "${webModeLabel(profile.mode)} · :${profile.port} · ${profile.resolvedDefaultDocument()}",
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
internal fun WebsiteProfileEditorDialog(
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

                WebSwitchRow(
                    label = stringResource(R.string.webserver_dir_listing),
                    checked = dirListing,
                    onCheckedChange = { dirListing = it },
                )
                WebSwitchRow(
                    label = stringResource(R.string.webserver_bind_lan_only),
                    checked = bindLanOnly,
                    onCheckedChange = { bindLanOnly = it },
                )
                WebSwitchRow(
                    label = stringResource(R.string.webserver_auto_start),
                    checked = autoStart,
                    onCheckedChange = { autoStart = it },
                )
                WebSwitchRow(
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
