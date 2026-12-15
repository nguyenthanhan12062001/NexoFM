package com.nexo.filemanager.feature.tasks

import android.content.res.Configuration
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DoneAll
import androidx.compose.material.icons.rounded.Error
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.TaskAlt
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.nexo.filemanager.designsystem.R
import com.nexo.filemanager.designsystem.components.FeatureDiscoveryCoachmark
import com.nexo.filemanager.designsystem.components.NexoEmptyOrErrorState
import com.nexo.filemanager.designsystem.components.NexoSectionHeader
import com.nexo.filemanager.designsystem.components.NexoVerticalScrollbar
import com.nexo.filemanager.designsystem.components.NexoWorkspacePanel
import com.nexo.filemanager.designsystem.theme.LocalNexoSpacing
import com.nexo.filemanager.designsystem.theme.LocalNexoSurfaces
import com.nexo.filemanager.designsystem.theme.NexoTheme
import com.nexo.filemanager.designsystem.theme.ThemeMode
import com.nexo.filemanager.core.journal.FileOpJournalRecord
import com.nexo.filemanager.core.journal.JournalOpStatus
import com.nexo.filemanager.core.journal.JournalOpType
import com.nexo.filemanager.orchestrator.TaskGroup
import com.nexo.filemanager.orchestrator.TaskPriority
import com.nexo.filemanager.orchestrator.TaskRecord
import com.nexo.filemanager.orchestrator.TaskStatus
import java.text.DateFormat
import java.util.Date
import kotlin.math.roundToInt

private enum class TaskFilter { ALL, RUNNING, COMPLETED, FAILED }

@Composable
fun TasksScreen(
    state: TasksUiState,
    onAction: (TasksUiAction) -> Unit,
    modifier: Modifier = Modifier,
) {
    TasksScreen(
        tasks = state.tasks,
        trashItemCount = state.trashItemCount,
        showDiscoveryCoachmark = state.showDiscoveryCoachmark,
        onPauseTask = { onAction(TasksUiAction.PauseTask(it)) },
        onResumeTask = { onAction(TasksUiAction.ResumeTask(it)) },
        onCancelTask = { onAction(TasksUiAction.CancelTask(it)) },
        onClearCompleted = { onAction(TasksUiAction.ClearCompleted) },
        onOpenTrash = { onAction(TasksUiAction.OpenTrash) },
        onDismissCoachmark = { onAction(TasksUiAction.DismissCoachmark) },
        confirmBeforeCancel = state.confirmBeforeCancel,
        journalRecords = state.journalRecords,
        showUndoJournal = state.showUndoJournal,
        onUndoJournalRecord = { onAction(TasksUiAction.UndoJournal(it)) },
        onRedoJournalRecord = { onAction(TasksUiAction.RedoJournal(it)) },
        modifier = modifier,
    )
}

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
    confirmBeforeCancel: Boolean = true,
    journalRecords: List<FileOpJournalRecord> = emptyList(),
    showUndoJournal: Boolean = true,
    onUndoJournalRecord: (FileOpJournalRecord) -> Unit = {},
    onRedoJournalRecord: (FileOpJournalRecord) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val spacing = LocalNexoSpacing.current
    val surfaces = LocalNexoSurfaces.current
    var selectedFilter by rememberSaveable { mutableStateOf(TaskFilter.ALL) }
    var pendingCancelTaskId by remember { mutableStateOf<String?>(null) }
    val tasksListState = rememberLazyListState()

    val runningTasks = remember(tasks) {
        tasks.filter {
            it.status == TaskStatus.RUNNING || it.status == TaskStatus.QUEUED || it.status == TaskStatus.PAUSED
        }
    }
    val completedTasks = remember(tasks) {
        tasks.filter { it.status == TaskStatus.COMPLETED }
    }
    val failedOrCancelledTasks = remember(tasks) {
        tasks.filter { it.status == TaskStatus.FAILED || it.status == TaskStatus.CANCELLED }
    }
    val historyTasks = remember(tasks, selectedFilter) {
        when (selectedFilter) {
            TaskFilter.ALL -> completedTasks + failedOrCancelledTasks
            TaskFilter.RUNNING -> emptyList()
            TaskFilter.COMPLETED -> completedTasks
            TaskFilter.FAILED -> failedOrCancelledTasks
        }
    }

    Scaffold(
        modifier = modifier,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                expandedHeight = spacing.compactBarHeight,
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                title = {
                    Text(
                        text = stringResource(R.string.tasks_title),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                    )
                },
                actions = {
                    if (completedTasks.isNotEmpty() || failedOrCancelledTasks.isNotEmpty()) {
                        TextButton(
                            onClick = onClearCompleted,
                            modifier = Modifier.minimumInteractiveComponentSize(),
                        ) {
                            Icon(Icons.Rounded.DoneAll, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(stringResource(R.string.tasks_clear_completed))
                        }
                    }
                },
            )
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter,
        ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 840.dp),
        ) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = spacing.screenHorizontal, vertical = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                val filterChips = listOf(
                    TaskFilter.ALL to R.string.tasks_filter_all,
                    TaskFilter.RUNNING to R.string.tasks_filter_running,
                    TaskFilter.COMPLETED to R.string.tasks_filter_completed,
                    TaskFilter.FAILED to R.string.tasks_filter_failed,
                )
                items(filterChips, key = { it.first.name }) { (filter, labelRes) ->
                    FilterChip(
                        selected = selectedFilter == filter,
                        onClick = { selectedFilter = filter },
                        label = { Text(stringResource(labelRes)) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primary,
                            selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                        ),
                    )
                }
            }

            Box(modifier = Modifier.weight(1f)) {
                LazyColumn(
                    state = tasksListState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = spacing.screenHorizontal, vertical = spacing.xs),
                    verticalArrangement = Arrangement.spacedBy(spacing.xs),
                ) {
                if (showDiscoveryCoachmark) {
                    item(key = "tasks_coachmark") {
                        FeatureDiscoveryCoachmark(
                            visible = true,
                            title = stringResource(R.string.coach_tasks_title),
                            description = stringResource(R.string.coach_tasks_desc),
                            dismissLabel = stringResource(R.string.action_got_it),
                            onDismiss = onDismissCoachmark,
                            horizontalPadding = 0.dp,
                        )
                    }
                }

                // Active & Running section
                if (runningTasks.isNotEmpty() && (selectedFilter == TaskFilter.ALL || selectedFilter == TaskFilter.RUNNING)) {
                    item(key = "running_header") {
                        NexoSectionHeader(
                            title = stringResource(R.string.tasks_running_section),
                            trailing = {
                                Text(
                                    text = "${runningTasks.size}",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            },
                        )
                    }
                    items(runningTasks, key = { it.id }) { task ->
                        RunningTaskHeroCard(
                            task = task,
                            onPause = { onPauseTask(task.id) },
                            onResume = { onResumeTask(task.id) },
                            onCancel = {
                                if (confirmBeforeCancel) {
                                    pendingCancelTaskId = task.id
                                } else {
                                    onCancelTask(task.id)
                                }
                            },
                        )
                    }
                }

                // Recent / Completed / Failed section
                if (historyTasks.isNotEmpty()) {
                    item(key = "recent_tasks_header") {
                        NexoSectionHeader(title = stringResource(R.string.tasks_recent_section))
                    }
                    items(historyTasks, key = { it.id }) { task ->
                        HistoryTaskRow(task = task)
                    }
                }

                // Trash quick link
                item(key = "trash_shortcut") {
                    NexoWorkspacePanel(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(MaterialTheme.shapes.medium)
                            .clickable(onClick = onOpenTrash)
                            .testTag("tasks_trash_card"),
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    Icons.Rounded.DeleteOutline,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                            Spacer(Modifier.width(12.dp))
                            Text(
                                text = stringResource(R.string.tasks_trash_card, trashItemCount),
                                style = MaterialTheme.typography.titleMedium,
                                modifier = Modifier.weight(1f),
                            )
                            Icon(
                                Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }

                if (showUndoJournal && journalRecords.isNotEmpty() && selectedFilter == TaskFilter.ALL) {
                    item(key = "undo_journal_header") {
                        NexoSectionHeader(title = stringResource(R.string.journal_section_title))
                    }
                    items(journalRecords, key = { "journal_${it.id}" }) { record ->
                        UndoJournalRow(
                            record = record,
                            onUndo = { onUndoJournalRecord(record) },
                            onRedo = { onRedoJournalRecord(record) },
                        )
                    }
                }

                if (tasks.isEmpty() && (!showUndoJournal || journalRecords.isEmpty())) {
                    item(key = "tasks_empty") {
                        NexoEmptyOrErrorState(
                            title = stringResource(R.string.tasks_empty_title),
                            subtitle = stringResource(R.string.tasks_empty_desc),
                            icon = Icons.Rounded.TaskAlt,
                        )
                    }
                }
            }
            NexoVerticalScrollbar(state = tasksListState)
        }

            // Bottom Activity Summary Strip
            Surface(
                color = surfaces.panelBase,
                border = BorderStroke(1.dp, surfaces.subtleBorder.copy(alpha = 0.7f)),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = spacing.screenHorizontal, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                ) {
                    SummaryMetric(
                        label = stringResource(R.string.tasks_total),
                        value = "${tasks.size}",
                        valueColor = MaterialTheme.colorScheme.primary,
                    )
                    SummaryMetric(
                        label = stringResource(R.string.tasks_success),
                        value = "${completedTasks.size}",
                        valueColor = surfaces.successTint,
                    )
                    SummaryMetric(
                        label = stringResource(R.string.tasks_failed),
                        value = "${failedOrCancelledTasks.size}",
                        valueColor = surfaces.dangerTint,
                    )
                }
            }
        }
        }
    }

    pendingCancelTaskId?.let { taskId ->
        AlertDialog(
            onDismissRequest = { pendingCancelTaskId = null },
            title = { Text(stringResource(R.string.action_cancel)) },
            text = { Text(stringResource(R.string.dialog_cancel_task_confirm)) },
            confirmButton = {
                Button(
                    onClick = {
                        onCancelTask(taskId)
                        pendingCancelTaskId = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingCancelTaskId = null }) {
                    Text(stringResource(R.string.action_no))
                }
            }
        )
    }
}

@Composable
private fun RunningTaskHeroCard(
    task: TaskRecord,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onCancel: () -> Unit,
) {
    val surfaces = LocalNexoSurfaces.current
    val pct = (task.progress * 100f).roundToInt().coerceIn(0, 100)

    NexoWorkspacePanel(
        elevated = true,
        accentBorder = true,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("task_card_${task.id}"),
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.SwapHoriz,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = task.title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val subtitle = task.subtitle.ifBlank { taskStatusLabel(task.status) }
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Text(
                    text = "$pct%",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(end = 6.dp),
                )
                if (task.status == TaskStatus.PAUSED) {
                    IconButton(onClick = onResume, modifier = Modifier.minimumInteractiveComponentSize()) {
                        Icon(Icons.Rounded.PlayArrow, contentDescription = stringResource(R.string.action_resume), tint = MaterialTheme.colorScheme.primary)
                    }
                } else {
                    IconButton(onClick = onPause, modifier = Modifier.minimumInteractiveComponentSize()) {
                        Icon(Icons.Rounded.Pause, contentDescription = stringResource(R.string.action_pause), tint = MaterialTheme.colorScheme.primary)
                    }
                }
                IconButton(onClick = onCancel, modifier = Modifier.minimumInteractiveComponentSize()) {
                    Icon(Icons.Rounded.Cancel, contentDescription = stringResource(R.string.action_cancel), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Spacer(Modifier.height(10.dp))
            LinearProgressIndicator(
                progress = { task.progress.coerceIn(0f, 1f) },
                color = MaterialTheme.colorScheme.primary,
                trackColor = surfaces.subtleBorder,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(3.dp)),
            )
        }
    }
}

@Composable
private fun HistoryTaskRow(task: TaskRecord) {
    val surfaces = LocalNexoSurfaces.current
    val (icon, tint) = when (task.status) {
        TaskStatus.COMPLETED -> Icons.Rounded.CheckCircle to surfaces.successTint
        TaskStatus.FAILED -> Icons.Rounded.Error to surfaces.dangerTint
        TaskStatus.CANCELLED -> Icons.Rounded.Cancel to surfaces.warningTint
        else -> Icons.Rounded.Info to surfaces.infoTint
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("task_card_${task.id}"),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 8.dp, horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(tint.copy(alpha = 0.15f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(icon, contentDescription = taskStatusLabel(task.status), tint = tint, modifier = Modifier.size(20.dp))
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = task.title,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = task.errorMessage ?: task.subtitle.ifBlank { taskStatusLabel(task.status) },
                    style = MaterialTheme.typography.labelSmall,
                    color = if (task.status == TaskStatus.FAILED) surfaces.dangerTint else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        HorizontalDivider(
            modifier = Modifier.padding(start = 52.dp),
            thickness = 0.5.dp,
            color = surfaces.subtleBorder.copy(alpha = 0.5f),
        )
    }
}

@Composable
private fun taskStatusLabel(status: TaskStatus): String = when (status) {
    TaskStatus.QUEUED -> stringResource(R.string.task_status_queued)
    TaskStatus.RUNNING -> stringResource(R.string.task_status_running)
    TaskStatus.PAUSED -> stringResource(R.string.task_status_paused)
    TaskStatus.COMPLETED -> stringResource(R.string.task_status_completed)
    TaskStatus.FAILED -> stringResource(R.string.task_status_failed)
    TaskStatus.CANCELLED -> stringResource(R.string.task_status_cancelled)
}

@Composable
private fun SummaryMetric(
    label: String,
    value: String,
    valueColor: Color,
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = valueColor,
        )
    }
}

@Composable
private fun UndoJournalRow(
    record: FileOpJournalRecord,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
) {
    val surfaces = LocalNexoSurfaces.current
    val opLabel = when (record.opType) {
        JournalOpType.COPY -> stringResource(R.string.journal_op_copy)
        JournalOpType.MOVE -> stringResource(R.string.journal_op_move)
        JournalOpType.RENAME -> stringResource(R.string.journal_op_rename)
        JournalOpType.BATCH_RENAME -> stringResource(R.string.journal_op_batch_rename)
    }
    val dateLabel = remember(record.createdAtMillis) {
        DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(record.createdAtMillis))
    }
    val firstTarget = record.items.firstOrNull()?.destPath?.substringAfterLast('/')
        ?: record.destFolder.orEmpty()

    NexoWorkspacePanel(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("journal_row_${record.id}"),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (firstTarget.isNotBlank()) "$opLabel · $firstTarget" else opLabel,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = stringResource(R.string.journal_items_meta, record.items.size, dateLabel),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (record.status == JournalOpStatus.COMMITTED) {
                TextButton(
                    onClick = onUndo,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("undo_journal_${record.id}"),
                ) {
                    Text(stringResource(R.string.journal_undo_btn))
                }
            } else {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = surfaces.subtleBorder.copy(alpha = 0.45f),
                    ) {
                        Text(
                            text = stringResource(R.string.journal_status_undone),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        )
                    }
                    TextButton(
                        onClick = onRedo,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("redo_journal_${record.id}"),
                    ) {
                        Text(stringResource(R.string.journal_redo_btn))
                    }
                }
            }
        }
    }
}

@Preview(name = "Tasks Dark", uiMode = Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Composable
private fun TasksScreenPreview() {
    NexoTheme(themeMode = ThemeMode.DARK, dynamicColor = false) {
        TasksScreen(
            tasks = listOf(
                TaskRecord(
                    id = "1",
                    title = "Copying 24 files...",
                    subtitle = "2.1 GB / 3.1 GB",
                    group = TaskGroup.FILE_MUTATION,
                    priority = TaskPriority.USER_MUTATION,
                    status = TaskStatus.RUNNING,
                    progress = 0.65f,
                ),
                TaskRecord(
                    id = "2",
                    title = "Move 12 files",
                    subtitle = "Completed",
                    group = TaskGroup.FILE_MUTATION,
                    priority = TaskPriority.USER_MUTATION,
                    status = TaskStatus.COMPLETED,
                    progress = 1f,
                ),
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
