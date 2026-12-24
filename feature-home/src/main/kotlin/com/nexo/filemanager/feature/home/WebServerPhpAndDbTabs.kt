package com.nexo.filemanager.feature.home

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.nexo.filemanager.core.webserver.WebServerRuntimeStatus
import com.nexo.filemanager.core.webserver.WebsiteProfile
import com.nexo.filemanager.designsystem.R
import com.nexo.filemanager.designsystem.theme.JetBrainsMono
import com.nexo.filemanager.designsystem.theme.LocalNexoSpacing
import com.nexo.filemanager.designsystem.theme.LocalNexoSurfaces

@Composable
internal fun WebServerPhpConfigTab(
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
internal fun WebServerDatabaseTab(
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
