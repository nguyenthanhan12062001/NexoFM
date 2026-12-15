package com.nexo.filemanager.feature.tasks

import androidx.compose.runtime.Immutable
import com.nexo.filemanager.core.journal.FileOpJournalRecord
import com.nexo.filemanager.designsystem.text.UiText
import com.nexo.filemanager.orchestrator.TaskRecord

@Immutable
data class TasksPolicy(
    val confirmBeforeCancel: Boolean = true,
    val showUndoJournal: Boolean = true,
)

@Immutable
data class TasksUiState(
    val tasks: List<TaskRecord> = emptyList(),
    val trashItemCount: Int = 0,
    val showDiscoveryCoachmark: Boolean = false,
    val confirmBeforeCancel: Boolean = true,
    val journalRecords: List<FileOpJournalRecord> = emptyList(),
    val showUndoJournal: Boolean = true,
)

sealed interface TasksUiAction {
    data class PauseTask(val id: String) : TasksUiAction
    data class ResumeTask(val id: String) : TasksUiAction
    data class CancelTask(val id: String) : TasksUiAction
    data object ClearCompleted : TasksUiAction
    data object OpenTrash : TasksUiAction
    data class UndoJournal(val record: FileOpJournalRecord) : TasksUiAction
    data class RedoJournal(val record: FileOpJournalRecord) : TasksUiAction
    data object DismissCoachmark : TasksUiAction
}

sealed interface TasksUiEvent {
    data object OpenTrashRequested : TasksUiEvent
    data object DismissCoachmarkRequested : TasksUiEvent
    data class Feedback(val text: UiText) : TasksUiEvent
}
