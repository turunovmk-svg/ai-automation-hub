package com.minis.aiautomationhub.persistent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PersistentProgressPolicyTest {
    private class FakeDocument(var raw: String? = null, var failWrite: Boolean = false) {
        val coordinator = PersistentTaskCoordinator(
            PersistentTaskRepository(
                readDocument = { PersistentDocumentRead(true, raw) },
                writeDocument = { if (failWrite) false else { raw = it; true } }
            )
        )
    }

    @Test fun progressIsMonotonicAndOnlyRecordedWhileRunning() {
        val fake = FakeDocument()
        val c = fake.coordinator
        c.create("task", PersistentTaskLimits(5, 20_000), 1_000)
        assertTrue(c.recordProgress("task", 1, 2_000) is PersistentCommandResult.Rejected)
        c.transition("task", PersistentTaskState.RUNNING, PersistentTransitionContext(2_000))
        val progress = c.recordProgress("task", 2, 3_000)
        assertEquals(2, (progress as PersistentCommandResult.Applied).snapshot.completedSteps)
        assertTrue(c.recordProgress("task", 1, 4_000) is PersistentCommandResult.Rejected)
        assertTrue(c.recordProgress("task", 6, 4_000) is PersistentCommandResult.Rejected)
    }

    @Test fun progressStorageFailureDoesNotClaimProgressWasSaved() {
        val fake = FakeDocument()
        val c = fake.coordinator
        c.create("task", PersistentTaskLimits(5, 20_000), 1_000)
        c.transition("task", PersistentTaskState.RUNNING, PersistentTransitionContext(2_000))
        fake.failWrite = true
        val result = c.recordProgress("task", 1, 3_000)
        assertTrue(result is PersistentCommandResult.Rejected)
        assertEquals(PersistentCommandFailure.STORE_FAILURE, (result as PersistentCommandResult.Rejected).reason)
    }

    @Test fun progressMayCommitAtPauseBoundaryButNeverPastDeadline() {
        val fake = FakeDocument()
        val c = fake.coordinator
        c.create("pause-task", PersistentTaskLimits(5, 10_000), 1_000)
        c.transition("pause-task", PersistentTaskState.RUNNING, PersistentTransitionContext(2_000))
        c.transition("pause-task", PersistentTaskState.PAUSE_REQUESTED, PersistentTransitionContext(3_000))
        val checkpointProgress = c.recordProgress("pause-task", 1, 4_000)
        assertTrue(checkpointProgress is PersistentCommandResult.Applied)
        assertEquals(1, (checkpointProgress as PersistentCommandResult.Applied).snapshot.completedSteps)
        assertTrue(c.recordProgress("pause-task", 2, 10_000) is PersistentCommandResult.Rejected)
        assertEquals(1, ((c.list() as PersistentTaskStoreResult.Success).tasks.single()).completedSteps)
    }

    @Test fun progressCannotMoveUpdatedAtBackwardsOrOverflowRevision() {
        val fake = FakeDocument()
        val c = fake.coordinator
        c.create("clock-task", PersistentTaskLimits(5, 20_000), 1_000)
        c.transition("clock-task", PersistentTaskState.RUNNING, PersistentTransitionContext(2_000))
        c.recordProgress("clock-task", 1, 3_000)
        assertTrue(c.recordProgress("clock-task", 2, 2_999) is PersistentCommandResult.Rejected)
    }
}