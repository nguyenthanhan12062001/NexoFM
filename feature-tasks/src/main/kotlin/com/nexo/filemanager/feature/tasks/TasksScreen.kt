package com.nexo.filemanager.feature.tasks

import android.content.res.Configuration
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DoneAll
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.TaskAlt
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.nexo.filemanager.designsystem.R
import com.nexo.filemanager.designsystem.components.FeatureDiscoveryCoachmark
import com.nexo.filemanager.designsystem.components.NexoEmptyOrErrorState
import com.nexo.filemanager.designsystem.theme.LocalNexoSpacing
import com.nexo.filemanager.designsystem.theme.NexoTheme
import com.nexo.filemanager.orchestrator.TaskGroup
import com.nexo.filemanager.orchestrator.TaskPriority
import com.nexo.filemanager.orchestrator.TaskRecord
import com.nexo.filemanager.orchestrator.TaskStatus

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TasksScreen(
    tasks: List<TaskRecord>,
    trashItemCount: Int,
    showDiscoveryCoachmark: Boolean,
    onPauseTask: (String) -> Unit,
    onResumeTask: (String) -> Unit,
    onCancelTask: (String) -> Unit,
    onClearCompleted: () -> Unit,
    onOpenTrash: () -> Unit,
    onDismissCoachmark: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = LocalNexoSpacing.current

    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.tasks_title)) },
                actions = {
                    if (tasks.any {
                            it.status == TaskStatus.COMPLETED ||
                                it.status == TaskStatus.CANCELLED ||
                                it.status == TaskStatus.FAILED
                        }
                    ) {
                        TextButton(
                            onClick = onClearCompleted,
                            modifier = Modifier.minimumInteractiveComponentSize(),
                        ) {
                            Icon(Icons.Rounded.DoneAll, contentDescription = null)
                            Spacer(Modifier.width(4.dp))
                            Text(stringResource(R.string.tasks_clear_completed))
                        }
                    }
                },
            )
        },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(spacing.md),
            verticalArrangement = Arrangement.spacedBy(spacing.sm),
        ) {
            if (showDiscoveryCoachmark) {
                item(key = "tasks_coachmark") {
                    FeatureDiscoveryCoachmark(
                        visible = true,
                        title = stringResource(R.string.coach_tasks_title),
                        description = stringResource(R.string.coach_tasks_desc),
                        dismissLabel = stringResource(R.string.action_got_it),
                        onDismiss = onDismissCoachmark,
                    )
                }
            }

            item(key = "trash_shortcut") {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClick = onOpenTrash)
                        .testTag("tasks_trash_card"),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)),
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Rounded.DeleteOutline, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(12.dp))
                        Text(
                            text = stringResource(R.string.tasks_trash_card, trashItemCount),
                            style = MaterialTheme.typography.titleMedium,
                        )
                    }
                }
            }

            if (tasks.isEmpty()) {
                item(key = "tasks_empty") {
                    NexoEmptyOrErrorState(
                        title = stringResource(R.string.tasks_empty_title),
                        subtitle = stringResource(R.string.tasks_empty_desc),
                        icon = Icons.Rounded.TaskAlt,
                    )
                }
            } else {
                items(tasks, key = { it.id }) { task ->
                    TaskCard(
                        task = task,
                        onPause = { onPauseTask(task.id) },
                        onResume = { onResumeTask(task.id) },
                        onCancel = { onCancelTask(task.id) },
                    )
                }
            }
        }
    }
}

@Composable
private fun TaskCard(
    task: TaskRecord,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onCancel: () -> Unit,
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("task_card_${task.id}"),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)),
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = task.title,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val detail = task.errorMessage ?: task.subtitle.ifBlank { task.status.name }
                    Text(
                        text = detail,
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (task.status == TaskStatus.FAILED) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (task.status == TaskStatus.RUNNING || task.status == TaskStatus.QUEUED) {
                    IconButton(
                        onClick = onPause,
                        modifier = Modifier.minimumInteractiveComponentSize(),
                    ) {
                        Icon(Icons.Rounded.Pause, contentDescription = stringResource(R.string.action_pause))
                    }
                    IconButton(
                        onClick = onCancel,
                        modifier = Modifier.minimumInteractiveComponentSize(),
                    ) {
                        Icon(Icons.Rounded.Cancel, contentDescription = stringResource(R.string.action_cancel))
                    }
                } else if (task.status == TaskStatus.PAUSED) {
                    IconButton(
                        onClick = onResume,
                        modifier = Modifier.minimumInteractiveComponentSize(),
                    ) {
                        Icon(Icons.Rounded.PlayArrow, contentDescription = stringResource(R.string.action_resume))
                    }
                    IconButton(
                        onClick = onCancel,
                        modifier = Modifier.minimumInteractiveComponentSize(),
                    ) {
                        Icon(Icons.Rounded.Cancel, contentDescription = stringResource(R.string.action_cancel))
                    }
                }
            }
            if (task.status == TaskStatus.RUNNING || task.status == TaskStatus.PAUSED) {
                Spacer(Modifier.height(8.dp))
                LinearProgressIndicator(
                    progress = { task.progress },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

@Preview(name = "Tasks Dark", uiMode = Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Composable
private fun TasksScreenPreview() {
    NexoTheme(dynamicColor = false) {
        TasksScreen(
            tasks = listOf(
                TaskRecord(
                    id = "1",
                    title = "Indexing Internal Storage",
                    subtitle = "/storage/emulated/0/Documents",
                    group = TaskGroup.INDEXING,
                    priority = TaskPriority.BACKGROUND_INDEX,
                    status = TaskStatus.RUNNING,
                    progress = 0.65f,
                )
            ),
            trashItemCount = 3,
            showDiscoveryCoachmark = false,
            onPauseTask = {},
            onResumeTask = {},
            onCancelTask = {},
            onClearCompleted = {},
            onOpenTrash = {},
            onDismissCoachmark = {},
        )
    }
}
