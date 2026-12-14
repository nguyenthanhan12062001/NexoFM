package com.nexo.filemanager.index

import android.content.Context
import androidx.sqlite.driver.AndroidSQLiteDriver
import com.nexo.filemanager.core.journal.JournalOpItem
import com.nexo.filemanager.core.journal.JournalOpStatus
import com.nexo.filemanager.core.journal.JournalOpType
import com.nexo.filemanager.core.journal.UndoPreflightResult
import com.nexo.filemanager.fileaccess.FileOperationsExecutor
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class FileOpJournalStoreTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `records COPY, MOVE, and RENAME, runs preflight integrity checks, and executes undo`() = runBlocking {
        val context: Context = RuntimeEnvironment.getApplication()
        val workDir = tempFolder.newFolder("journal_work")
        val dbFile = File(tempFolder.root, "journal.db")
        val db = NexoIndexDatabase(dbFile.absolutePath, AndroidSQLiteDriver())
        val store = FileOpJournalStore(db)
        val fileOps = FileOperationsExecutor(context, volumeRootsProvider = { listOf(workDir.absolutePath) })

        try {
            val destFolder = File(workDir, "dest").apply { mkdirs() }

            // 1. COPY -> Undo deletes copied artifact
            val srcCopy = File(workDir, "note.txt").apply { writeText("hello-copy") }
            val dstCopy = File(destFolder, "note.txt").apply { writeText("hello-copy") }
            val copyId = store.recordOperation(
                opType = JournalOpType.COPY,
                items = listOf(
                    JournalOpItem(
                        sourcePath = srcCopy.absolutePath,
                        destPath = dstCopy.absolutePath,
                        expectedSizeBytes = dstCopy.length(),
                        expectedMtimeMillis = dstCopy.lastModified(),
                    )
                ),
                destFolder = destFolder.absolutePath,
            )
            assertTrue(copyId > 0L)

            val recentBeforeUndo = store.getRecentOperations()
            val copyRecord = recentBeforeUndo.first { it.id == copyId }
            assertTrue(store.preflightUndo(copyRecord) is UndoPreflightResult.Ready)

            val copyUndo = store.executeUndo(copyRecord, fileOps)
            assertTrue(copyUndo.isSuccess)
            assertFalse(dstCopy.exists())
            assertTrue(srcCopy.exists())
            assertEquals(JournalOpStatus.UNDONE, store.getRecentOperations().first { it.id == copyId }.status)

            // 2. MOVE -> Undo blocks if original path occupied, otherwise moves back cleanly
            val movedTarget = File(destFolder, "moved.txt").apply { writeText("moved-data") }
            val originalMovedPath = File(workDir, "moved.txt")
            val moveId = store.recordOperation(
                opType = JournalOpType.MOVE,
                items = listOf(
                    JournalOpItem(
                        sourcePath = originalMovedPath.absolutePath,
                        destPath = movedTarget.absolutePath,
                        expectedSizeBytes = movedTarget.length(),
                    )
                ),
                destFolder = destFolder.absolutePath,
            )
            val moveRecord = store.getRecentOperations().first { it.id == moveId }

            // Simulate conflict at original path
            originalMovedPath.writeText("conflict")
            assertTrue(store.preflightUndo(moveRecord) is UndoPreflightResult.Blocked)
            originalMovedPath.delete()

            assertTrue(store.preflightUndo(moveRecord) is UndoPreflightResult.Ready)
            val moveUndo = store.executeUndo(moveRecord, fileOps)
            assertTrue(moveUndo.isSuccess)
            assertFalse(movedTarget.exists())
            assertTrue(originalMovedPath.exists())
            assertEquals("moved-data", originalMovedPath.readText())

            // 3. RENAME -> Preflight blocks on size modification, succeeds when intact
            val oldName = File(workDir, "before_rename.txt")
            val newName = File(workDir, "after_rename.txt").apply { writeText("123456") }
            val renameId = store.recordOperation(
                opType = JournalOpType.RENAME,
                items = listOf(
                    JournalOpItem(
                        sourcePath = oldName.absolutePath,
                        destPath = newName.absolutePath,
                        expectedSizeBytes = 6L,
                    )
                ),
                destFolder = workDir.absolutePath,
            )
            val renameRecord = store.getRecentOperations().first { it.id == renameId }

            // Modify file size externally -> blocked
            newName.writeText("1234567890")
            assertTrue(store.preflightUndo(renameRecord) is UndoPreflightResult.Blocked)

            // Restore expected content & size -> ready & undo succeeds
            newName.writeText("123456")
            assertTrue(store.preflightUndo(renameRecord) is UndoPreflightResult.Ready)
            assertTrue(store.executeUndo(renameRecord, fileOps).isSuccess)
            assertTrue(oldName.exists())
            assertFalse(newName.exists())
        } finally {
            db.close()
        }
    }
}
