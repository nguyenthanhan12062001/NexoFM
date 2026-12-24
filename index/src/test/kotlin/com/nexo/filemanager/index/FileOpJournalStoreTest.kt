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
            val copyUndone = store.getRecentOperations().first { it.id == copyId }
            assertEquals(JournalOpStatus.UNDONE, copyUndone.status)
            assertTrue(store.preflightRedo(copyUndone) is UndoPreflightResult.Ready)
            assertTrue(store.executeRedo(copyUndone, fileOps).isSuccess)
            assertTrue(dstCopy.exists())
            assertEquals(JournalOpStatus.COMMITTED, store.getRecentOperations().first { it.id == copyId }.status)

            // 2. MOVE -> Undo blocks if original path occupied, otherwise moves back cleanly -> Redo re-applies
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

            val moveUndone = store.getRecentOperations().first { it.id == moveId }
            assertEquals(JournalOpStatus.UNDONE, moveUndone.status)
            movedTarget.writeText("dest-occupied")
            assertTrue(store.preflightRedo(moveUndone) is UndoPreflightResult.Blocked)
            movedTarget.delete()
            assertTrue(store.executeRedo(moveUndone, fileOps).isSuccess)
            assertTrue(movedTarget.exists())
            assertFalse(originalMovedPath.exists())
            assertEquals("moved-data", movedTarget.readText())

            // 3. RENAME -> Preflight blocks on size modification, succeeds when intact, and trailing UNDONE trims on new op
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

            // Undo rename stays UNDONE -> Redo works -> Undo again -> recording new op trims trailing UNDONE
            val renameUndone = store.getRecentOperations().first { it.id == renameId }
            assertEquals(JournalOpStatus.UNDONE, renameUndone.status)
            assertTrue(store.executeRedo(renameUndone, fileOps).isSuccess)
            assertFalse(oldName.exists())
            assertTrue(newName.exists())
            val renameRecommitted = store.getRecentOperations().first { it.id == renameId }
            assertTrue(store.executeUndo(renameRecommitted, fileOps).isSuccess)

            val freshSrc = File(workDir, "fresh.txt").apply { writeText("abc") }
            val freshDst = File(destFolder, "fresh.txt").apply { writeText("abc") }
            store.recordOperation(
                opType = JournalOpType.COPY,
                items = listOf(JournalOpItem(freshSrc.absolutePath, freshDst.absolutePath, 3L)),
                destFolder = destFolder.absolutePath,
            )
            assertTrue(store.getRecentOperations().none { it.id == renameId })
        } finally {
            db.close()
        }
    }

    @Test
    fun `COPY directory undo moves folder with new user files into Trash instead of permanently deleting (#6 & #15)`() = runBlocking {
        val context: Context = RuntimeEnvironment.getApplication()
        val workDir = tempFolder.newFolder("journal_copy_dir_trash")
        val db = NexoIndexDatabase(File(tempFolder.root, "journal_trash.db").absolutePath, AndroidSQLiteDriver())
        val store = FileOpJournalStore(db)
        val fileOps = FileOperationsExecutor(context, volumeRootsProvider = { listOf(workDir.absolutePath) })

        try {
            val srcDir = File(workDir, "src_photos").apply { mkdirs() }
            File(srcDir, "a.txt").writeText("one")
            val destRoot = File(workDir, "dest").apply { mkdirs() }
            val copiedDir = File(destRoot, "src_photos").apply { mkdirs() }
            File(copiedDir, "a.txt").writeText("one")
            // User adds an extra file inside copiedDir after the copy finished
            File(copiedDir, "user_added.txt").writeText("precious user file")

            val recordId = store.recordOperation(
                opType = JournalOpType.COPY,
                items = listOf(
                    JournalOpItem(
                        sourcePath = srcDir.absolutePath,
                        destPath = copiedDir.absolutePath,
                        isDirectory = true,
                    )
                ),
                destFolder = destRoot.absolutePath,
            )
            val record = store.getRecentOperations().first { it.id == recordId }
            val undoRes = store.executeUndo(record, fileOps)
            assertTrue(undoRes.isSuccess)
            assertFalse(copiedDir.exists())

            val trashRows = db.getTrashEntries()
            assertEquals(1, trashRows.size)
            val trashedCopy = File(trashRows.single().trashPath)
            assertTrue(trashedCopy.exists())
            assertEquals("precious user file", File(trashedCopy, "user_added.txt").readText())

            // #15 DB split: expired query finds row only when below cutoff and deleteTrashRowsByIds removes only requested IDs
            val noneExpired = db.getExpiredTrashEntries(cutoffMillis = System.currentTimeMillis() - 60_000L)
            assertTrue(noneExpired.isEmpty())
            val expired = db.getExpiredTrashEntries(cutoffMillis = System.currentTimeMillis() + 60_000L)
            assertEquals(1, expired.size)
            db.deleteTrashRowsByIds(emptyList())
            assertEquals(1, db.getTrashEntries().size)
            db.deleteTrashRowsByIds(listOf(expired.single().id))
            assertTrue(db.getTrashEntries().isEmpty())
        } finally {
            db.close()
        }
    }
}
