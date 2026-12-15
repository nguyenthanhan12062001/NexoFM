package com.nexo.filemanager.feature.tasks

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nexo.filemanager.core.coroutines.DispatcherProvider
import com.nexo.filemanager.core.repository.JournalRepository
import com.nexo.filemanager.core.repository.TrashSummaryRepository
import com.nexo.filemanager.designsystem.R
import com.nexo.filemanager.designsystem.text.UiText
import com.nexo.filemanager.orchestrator.CentralTaskOrchestrator
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class TasksViewModel(
    private val orchestrator: CentralTaskOrchestrator,
    private val journalRepository: JournalRepository,
    private val trashSummaryRepository: TrashSummaryRepository,
    private val dispatchers: DispatcherProvider,
    policyFlow: Flow<TasksPolicy> = flowOf(TasksPolicy()),
    coachmarkFlow: Flow<Boolean> = flowOf(false),
    private val onDismissCoachmark: suspend () -> Unit = {},
) : ViewModel() {

    private val _events = MutableSharedFlow<TasksUiEvent>(extraBufferCapacity = 16)
    val events: SharedFlow<TasksUiEvent> = _events.asSharedFlow()

    val uiState: StateFlow<TasksUiState> = combine(
        orchestrator.tasks,
        trashSummaryRepository.trashCount,
        journalRepository.recentRecords,
        policyFlow,
        coachmarkFlow,
    ) { tasks, trashCount, journalRecords, policy, showCoachmark ->
        TasksUiState(
            tasks = tasks,
            trashItemCount = trashCount,
            showDiscoveryCoachmark = showCoachmark,
            confirmBeforeCancel = policy.confirmBeforeCancel,
            journalRecords = journalRecords,
            showUndoJournal = policy.showUndoJournal,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = TasksUiState(),
    )

    fun onAction(action: TasksUiAction) {
        when (action) {
            is TasksUiAction.PauseTask -> orchestrator.pause(action.id)
            is TasksUiAction.ResumeTask -> orchestrator.resume(action.id)
            is TasksUiAction.CancelTask -> orchestrator.cancel(action.id)
            TasksUiAction.ClearCompleted -> orchestrator.clearCompleted()
            TasksUiAction.OpenTrash -> {
                _events.tryEmit(TasksUiEvent.OpenTrashRequested)
            }
            TasksUiAction.DismissCoachmark -> {
                viewModelScope.launch(dispatchers.io) {
                    onDismissCoachmark()
                }
                _events.tryEmit(TasksUiEvent.DismissCoachmarkRequested)
            }
            is TasksUiAction.UndoJournal -> {
                viewModelScope.launch(dispatchers.io) {
                    journalRepository.undo(action.record)
                        .onSuccess { count ->
                            _events.emit(
                                TasksUiEvent.Feedback(
                                    UiText.DynamicString("$count ${action.record.opType.name.lowercase()} reverted")
                                )
                            )
                        }
                        .onFailure { err ->
                            val msg = err.message
                            val text = if (!msg.isNullOrBlank()) {
                                UiText.DynamicString(msg)
                            } else {
                                UiText.StringResource(R.string.task_status_failed)
                            }
                            _events.emit(TasksUiEvent.Feedback(text))
                        }
                }
            }
            is TasksUiAction.RedoJournal -> {
                viewModelScope.launch(dispatchers.io) {
                    journalRepository.redo(action.record)
                        .onSuccess { count ->
                            _events.emit(
                                TasksUiEvent.Feedback(
                                    UiText.DynamicString("$count ${action.record.opType.name.lowercase()} reapplied")
                                )
                            )
                        }
                        .onFailure { err ->
                            val msg = err.message
                            val text = if (!msg.isNullOrBlank()) {
                                UiText.DynamicString(msg)
                            } else {
                                UiText.StringResource(R.string.task_status_failed)
                            }
                            _events.emit(TasksUiEvent.Feedback(text))
                        }
                }
            }
        }
    }
}
