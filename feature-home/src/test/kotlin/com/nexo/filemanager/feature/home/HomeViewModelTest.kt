package com.nexo.filemanager.feature.home

import com.nexo.filemanager.core.coroutines.DispatcherProvider
import com.nexo.filemanager.core.model.FileCategory
import com.nexo.filemanager.core.model.FileEntry
import com.nexo.filemanager.core.model.IndexProgress
import com.nexo.filemanager.core.model.StorageSourceType
import com.nexo.filemanager.core.model.StorageVolumeInfo
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class HomeViewModelTest {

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

    private class FakeHomeRepository : HomeRepository {
        val homeStateFlow = MutableStateFlow(HomeUiState())
        val breakdownFlow = MutableStateFlow(HomeBreakdownUiState())
        override val homeState: Flow<HomeUiState> = homeStateFlow
        override val breakdownState: Flow<HomeBreakdownUiState> = breakdownFlow
        override val indexProgress: StateFlow<IndexProgress> = MutableStateFlow(IndexProgress())

        var paused = false
        var resumed = false
        var rescanned = false
        var breakdownLoaded = false
        var coachmarkDismissed = false
        var shizukuRequested = false

        override fun pauseIndex() {
            paused = true
        }

        override fun resumeIndex() {
            resumed = true
        }

        override suspend fun rescanIndex() {
            rescanned = true
        }

        override suspend fun loadStorageBreakdown() {
            breakdownLoaded = true
        }

        override suspend fun dismissCoachmark() {
            coachmarkDismissed = true
        }

        override fun requestShizuku() {
            shizukuRequested = true
        }
    }

    @Test
    fun `routes volume, file, and index actions cleanly`() = runTest(testDispatcher) {
        Dispatchers.setMain(testDispatcher)
        val repo = FakeHomeRepository()
        val vm = HomeViewModel(repo, testDispatchers())
        backgroundScope.launch { vm.uiState.collect {} }

        val vol = StorageVolumeInfo(
            id = "internal",
            label = "Internal",
            rootPath = "/storage/emulated/0",
            type = StorageSourceType.INTERNAL,
            totalBytes = 1000L,
            availableBytes = 500L,
        )
        repo.homeStateFlow.value = HomeUiState(volumes = listOf(vol))
        advanceUntilIdle()
        assertEquals(1, vm.uiState.value.volumes.size)

        val navEvent = backgroundScope.async(start = CoroutineStart.UNDISPATCHED) { vm.events.first() }
        vm.onAction(HomeUiAction.OpenVolume(vol))
        assertEquals(HomeUiEvent.NavigateToPath("/storage/emulated/0"), navEvent.await())

        val doc = FileEntry(
            volumeId = "internal",
            parentPath = "/storage/emulated/0",
            name = "notes.txt",
            path = "/storage/emulated/0/notes.txt",
            extension = "txt",
            sizeBytes = 64L,
            modifiedAtMillis = 1L,
            isDirectory = false,
            isHidden = false,
            category = FileCategory.DOCUMENTS,
            mimeType = "text/plain",
        )
        val openEvent = backgroundScope.async(start = CoroutineStart.UNDISPATCHED) { vm.events.first() }
        vm.onAction(HomeUiAction.OpenFile(doc))
        assertEquals(HomeUiEvent.OpenFileRequested(doc), openEvent.await())

        vm.onAction(HomeUiAction.PauseIndex)
        vm.onAction(HomeUiAction.ResumeIndex)
        vm.onAction(HomeUiAction.RescanIndex)
        vm.onAction(HomeUiAction.LoadStorageBreakdown)
        vm.onAction(HomeUiAction.DismissCoachmark)
        vm.onAction(HomeUiAction.RequestShizuku)
        advanceUntilIdle()

        assertTrue(repo.paused)
        assertTrue(repo.resumed)
        assertTrue(repo.rescanned)
        assertTrue(repo.breakdownLoaded)
        assertTrue(repo.coachmarkDismissed)
        assertTrue(repo.shizukuRequested)
    }
}
