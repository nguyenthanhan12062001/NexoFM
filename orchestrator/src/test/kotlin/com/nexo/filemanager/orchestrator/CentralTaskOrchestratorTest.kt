package com.nexo.filemanager.orchestrator

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger

class CentralTaskOrchestratorTest {

    @Test
    fun `same-volume mutations serialize while distinct volumes execute concurrently`() = runBlocking {
        val orchestrator = CentralTaskOrchestrator(
            ioDispatcher = Dispatchers.IO,
            defaultDispatcher = Dispatchers.Default,
        )

        // 1. Two tasks on the same volume must serialize (max concurrent == 1)
        val sameVolActive = AtomicInteger(0)
        val sameVolMax = AtomicInteger(0)
        val sameVolDone1 = CompletableDeferred<Unit>()
        val sameVolDone2 = CompletableDeferred<Unit>()

        orchestrator.submit(
            title = "internal-1",
            group = TaskGroup.FILE_MUTATION,
            priority = TaskPriority.USER_MUTATION,
            volumeKeys = listOf("internal"),
        ) {
            val now = sameVolActive.incrementAndGet()
            sameVolMax.updateAndGet { prev -> maxOf(prev, now) }
            delay(80L)
            sameVolActive.decrementAndGet()
            sameVolDone1.complete(Unit)
        }
        orchestrator.submit(
            title = "internal-2",
            group = TaskGroup.FILE_MUTATION,
            priority = TaskPriority.USER_MUTATION,
            volumeKeys = listOf("internal"),
        ) {
            val now = sameVolActive.incrementAndGet()
            sameVolMax.updateAndGet { prev -> maxOf(prev, now) }
            delay(80L)
            sameVolActive.decrementAndGet()
            sameVolDone2.complete(Unit)
        }

        withTimeout(5_000L) {
            sameVolDone1.await()
            sameVolDone2.await()
        }
        assertEquals(1, sameVolMax.get())

        // 2. Tasks on distinct volumes run concurrently (barrier meets inside tasks)
        val internalEntered = CompletableDeferred<Unit>()
        val sdEntered = CompletableDeferred<Unit>()
        val internalDone = CompletableDeferred<Unit>()
        val sdDone = CompletableDeferred<Unit>()

        orchestrator.submit(
            title = "vol-internal",
            group = TaskGroup.FILE_MUTATION,
            priority = TaskPriority.USER_MUTATION,
            volumeKeys = listOf("internal"),
        ) {
            internalEntered.complete(Unit)
            sdEntered.await()
            internalDone.complete(Unit)
        }
        orchestrator.submit(
            title = "vol-sd",
            group = TaskGroup.FILE_MUTATION,
            priority = TaskPriority.USER_MUTATION,
            volumeKeys = listOf("sd_card"),
        ) {
            sdEntered.complete(Unit)
            internalEntered.await()
            sdDone.complete(Unit)
        }

        withTimeout(5_000L) {
            internalDone.await()
            sdDone.await()
        }

        // 3. Multi-volume transfers in opposite key order serialize cleanly without deadlock
        val cross1 = CompletableDeferred<Unit>()
        val cross2 = CompletableDeferred<Unit>()
        orchestrator.submit(
            title = "cross-a-to-b",
            group = TaskGroup.FILE_MUTATION,
            priority = TaskPriority.USER_MUTATION,
            volumeKeys = listOf("volA", "volB"),
        ) {
            delay(40L)
            cross1.complete(Unit)
        }
        orchestrator.submit(
            title = "cross-b-to-a",
            group = TaskGroup.FILE_MUTATION,
            priority = TaskPriority.USER_MUTATION,
            volumeKeys = listOf("volB", "volA"),
        ) {
            delay(40L)
            cross2.complete(Unit)
        }
        withTimeout(5_000L) {
            cross1.await()
            cross2.await()
        }
        assertTrue(cross1.isCompleted && cross2.isCompleted)
    }

    @Test
    fun `runUiCritical returns Result failure on timeout without cancelling caller coroutine`() = runBlocking {
        val orchestrator = CentralTaskOrchestrator(
            ioDispatcher = Dispatchers.IO,
            defaultDispatcher = Dispatchers.Default,
        )

        val result = orchestrator.runUiCritical(
            coalesceKey = "slow_dir",
            timeoutMillis = 60L,
        ) {
            delay(1_000L)
            "late"
        }

        assertTrue("Timeout must return Result.failure rather than cancelling caller", result.isFailure)
        assertTrue(result.exceptionOrNull() is kotlinx.coroutines.TimeoutCancellationException)
    }
}
