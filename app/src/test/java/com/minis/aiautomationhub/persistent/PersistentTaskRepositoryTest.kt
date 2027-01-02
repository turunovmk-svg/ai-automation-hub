package com.minis.aiautomationhub.persistent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PersistentTaskRepositoryTest {
    private class FakeDocument(
        var raw: String? = null,
        var readable: Boolean = true,
        var failWrite: Boolean = false,
        var unreadableAfterWrite: Boolean = false,
        var corruptAfterWrite: Boolean = false
    ) {
        fun repository() = PersistentTaskRepository(
            readDocument = { PersistentDocumentRead(readable, raw) },
            writeDocument = { value ->
                if (failWrite) false else {
                    raw = if (corruptAfterWrite) "$value-corrupted" else value
                    if (unreadableAfterWrite) readable = false
                    true
                }
            }
        )
    }

    private fun snapshot(
        id: String = "task-a",
        state: PersistentTaskState = PersistentTaskState.IDLE,
        revision: Long = 0,
        updated: Long = 1_000L
    ) = PersistentTaskSnapshot(
        taskId = id,
        state = state,
        revision = revision,
        completedSteps = 0,
        limits = PersistentTaskLimits(maxSteps = 20, deadlineAtEpochMs = 100_000L),
        updatedAtEpochMs = updated
    )

    @Test
    fun createsReadsAndListsTaskMetadataWithoutOverwritingExistingTasks() {
        val fake = FakeDocument()
        val repository = fake.repository()
        assertTrue(repository.save(snapshot()) is PersistentTaskWriteResult.Saved)
        assertTrue(repository.save(snapshot()) is PersistentTaskWriteResult.Failure)
        assertEquals("task-a", (repository.get("task-a") as PersistentTaskWriteResult.Saved).snapshot.taskId)
        assertEquals(1, (repository.list() as PersistentTaskStoreResult.Success).tasks.size)
    }

    @Test
    fun updatesRequireExactExpectedRevisionAndIncrement() {
        val repository = FakeDocument().repository()
        repository.save(snapshot())
        val next = snapshot(state = PersistentTaskState.RUNNING, revision = 1, updated = 2_000L)
        assertTrue(repository.save(next, expectedRevision = 9) is PersistentTaskWriteResult.Failure)
        assertTrue(repository.save(next, expectedRevision = 0) is PersistentTaskWriteResult.Saved)
        assertTrue(repository.save(snapshot(state = PersistentTaskState.PAUSED, revision = 1, updated = 3_000L), expectedRevision = 0)
            is PersistentTaskWriteResult.Failure)
    }

    @Test
    fun storageAndWriteFailuresAreVisibleAndNeverReportedAsSaved() {
        val unreadable = FakeDocument(readable = false).repository()
        assertEquals(
            PersistentStoreFailure.STORAGE_UNAVAILABLE,
            (unreadable.list() as PersistentTaskStoreResult.Failure).reason
        )
        val brokenWrite = FakeDocument(failWrite = true).repository()
        assertEquals(
            PersistentStoreFailure.WRITE_FAILED,
            (brokenWrite.save(snapshot()) as PersistentTaskWriteResult.Failure).reason
        )
    }

    @Test
    fun writeIsNotReportedAsSavedWhenReadbackDiffersFromCommittedDocument() {
        val repository = FakeDocument(corruptAfterWrite = true).repository()
        val result = repository.save(snapshot())
        assertEquals(
            PersistentStoreFailure.WRITE_FAILED,
            (result as PersistentTaskWriteResult.Failure).reason
        )
    }

    @Test
    fun writeIsNotReportedAsSavedWhenStorageBecomesUnreadableDuringVerification() {
        val repository = FakeDocument(unreadableAfterWrite = true).repository()
        val result = repository.save(snapshot())
        assertEquals(
            PersistentStoreFailure.STORAGE_UNAVAILABLE,
            (result as PersistentTaskWriteResult.Failure).reason
        )
    }

    @Test
    fun taskCountLimitIsEnforcedWithoutDroppingExistingTasks() {
        val fake = FakeDocument()
        val repository = fake.repository()
        repeat(100) { index ->
            assertTrue(repository.save(snapshot(id = "task-$index")) is PersistentTaskWriteResult.Saved)
        }
        assertEquals(
            PersistentStoreFailure.TASK_LIMIT_REACHED,
            (repository.save(snapshot(id = "task-over-limit")) as PersistentTaskWriteResult.Failure).reason
        )
        assertEquals(100, (repository.list() as PersistentTaskStoreResult.Success).tasks.size)
    }

    @Test
    fun refusesMalformedRecordsAndUnsafeCreationStates() {
        val malformed = FakeDocument(raw = """{"schemaVersion":99,"tasks":{}}""").repository()
        assertEquals(
            PersistentStoreFailure.CORRUPT_DOCUMENT,
            (malformed.list() as PersistentTaskStoreResult.Failure).reason
        )
        val invalidStart = FakeDocument().repository()
        assertEquals(
            PersistentStoreFailure.INVALID_SNAPSHOT,
            (invalidStart.save(snapshot(state = PersistentTaskState.RUNNING)) as PersistentTaskWriteResult.Failure).reason
        )
    }

    @Test
    fun pendingApprovalSnapshotsArePersistedAndDeadlineFailureCanBeRecorded() {
        val fake = FakeDocument()
        val repository = fake.repository()
        repository.save(snapshot())
        val waiting = snapshot(state = PersistentTaskState.WAITING_APPROVAL, revision = 1, updated = 2_000L)
            .copy(pendingApprovalId = "confirm-1")
        assertTrue(repository.save(waiting, expectedRevision = 0) is PersistentTaskWriteResult.Saved)
        val failedAfterDeadline = snapshot(state = PersistentTaskState.FAILED, revision = 2, updated = 101_000L)
        assertTrue(repository.save(failedAfterDeadline, expectedRevision = 1) is PersistentTaskWriteResult.Saved)
        val stored = repository.list() as PersistentTaskStoreResult.Success
        assertEquals(PersistentTaskState.FAILED, stored.tasks.single().state)
    }

    @Test
    fun onlyTerminalTasksCanBeDeletedAndDeleteUsesRevisionGuard() {
        val fake = FakeDocument()
        val repository = fake.repository()
        repository.save(snapshot())
        assertTrue(repository.delete("task-a", 0) is PersistentTaskWriteResult.Failure)
        val completed = snapshot(state = PersistentTaskState.COMPLETED, revision = 1, updated = 2_000L)
        assertTrue(repository.save(completed, expectedRevision = 0) is PersistentTaskWriteResult.Saved)
        assertTrue(repository.delete("task-a", 0) is PersistentTaskWriteResult.Failure)
        assertTrue(repository.delete("task-a", 1) is PersistentTaskWriteResult.Saved)
        assertTrue((repository.list() as PersistentTaskStoreResult.Success).tasks.isEmpty())
    }
}
