package com.nexo.filemanager.feature.tasks

import com.nexo.filemanager.core.coroutines.DispatcherProvider
import com.nexo.filemanager.core.journal.FileOpJournalRecord
import com.nexo.filemanager.core.journal.JournalOpStatus
import com.nexo.filemanager.core.journal.JournalOpType
import com.nexo.filemanager.core.repository.JournalRepository
import com.nexo.filemanager.core.repository.TrashSummaryRepository
import com.nexo.filemanager.orchestrator.CentralTaskOrchestrator
import com.nexo.filemanager.orchestrator.TaskGroup
import com.nexo.filemanager.orchestrator.TaskPriority
import com.nexo.filemanager.orchestrator.TaskStatus
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class TasksViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun testDispatchers(): DispatcherProvider = object : DispatcherProvider {
        override val main: CoroutineDispatcher = testDispatcher
        override val io: CoroutineDispatcher = testDispatcher
        override val default: CoroutineDispatcher = testDispatcher
    }

    private class FakeJournalRepository : JournalRepository {
        val recordsFlow = MutableStateFlow<List<FileOpJournalRecord>>(emptyList())
        override val recentRecords: Flow<List<FileOpJournalRecord>> = recordsFlow
        var lastUndone: FileOpJournalRecord? = null
        var lastRedone: FileOpJournalRecord? = null
        var undoResult: Result<Int> = Result.success(1)

        override suspend fun undo(record: FileOpJournalRecord): Result<Int> {
            lastUndone = record
            return undoResult
        }

        override suspend fun redo(record: FileOpJournalRecord): Result<Int> {
            lastRedone = record
            return Result.success(1)
        }
    }

    private class FakeTrashRepository(initialCount: Int = 3) : TrashSummaryRepository {
        val countFlow = MutableStateFlow(initialCount)
        override val trashCount: Flow<Int> = countFlow
    }

    @Test
    fun `combines tasks, trash count, journal, and policy`() = runTest(testDispatcher) {
        Dispatchers.setMain(testDispatcher)
        val orchestrator = CentralTaskOrchestrator(ioDispatcher = testDispatcher, defaultDispatcher = testDispatcher)
        val journalRepo = FakeJournalRepository()
        val trashRepo = FakeTrashRepository(initialCount = 7)
        val policyFlow = MutableStateFlow(TasksPolicy(confirmBeforeCancel = false, showUndoJournal = true))
        val coachmarkFlow = MutableStateFlow(true)
        var dismissed = false

        val vm = TasksViewModel(
            orchestrator = orchestrator,
            journalRepository = journalRepo,
            trashSummaryRepository = trashRepo,
            dispatchers = testDispatchers(),
            policyFlow = policyFlow,
            coachmarkFlow = coachmarkFlow,
            onDismissCoachmark = { dismissed = true },
        )

        backgroundScope.launch { vm.uiState.collect {} }
        orchestrator.submit(
            title = "Copy test.bin",
            group = TaskGroup.FILE_MUTATION,
            priority = TaskPriority.USER_MUTATION,
        ) { ctx ->
            ctx.updateProgress(0.5f, 1, 2)
        }
        val sampleRecord = FileOpJournalRecord(
            id = 1L,
            opType = JournalOpType.MOVE,
            items = emptyList(),
            destFolder = "/storage/emulated/0/Dest",
            status = JournalOpStatus.COMMITTED,
            createdAtMillis = 1000L,
        )
        journalRepo.recordsFlow.value = listOf(sampleRecord)
        advanceUntilIdle()

        val state = vm.uiState.value
        assertEquals(7, state.trashItemCount)
        assertFalse(state.confirmBeforeCancel)
        assertTrue(state.showDiscoveryCoachmark)
        assertEquals(1, state.journalRecords.size)
        assertEquals(1, state.tasks.size)
        assertEquals(TaskStatus.COMPLETED, state.tasks.first().status)

        vm.onAction(TasksUiAction.UndoJournal(sampleRecord))
        vm.onAction(TasksUiAction.DismissCoachmark)
        advanceUntilIdle()

        assertEquals(sampleRecord, journalRepo.lastUndone)
        assertTrue(dismissed)

        val openTrashDeferred = backgroundScope.async(start = CoroutineStart.UNDISPATCHED) { vm.events.first() }
        vm.onAction(TasksUiAction.OpenTrash)
        assertEquals(TasksUiEvent.OpenTrashRequested, openTrashDeferred.await())

        vm.onAction(TasksUiAction.ClearCompleted)
        advanceUntilIdle()
        assertTrue(vm.uiState.value.tasks.isEmpty())
    }
}
