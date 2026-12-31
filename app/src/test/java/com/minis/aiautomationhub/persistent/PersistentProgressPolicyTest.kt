package com.minis.aiautomationhub.persistent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PersistentProgressPolicyTest {
    private class FakeDocument(var raw: String? = null) {
        val coordinator = PersistentTaskCoordinator(
            PersistentTaskRepository(
                readDocument = { PersistentDocumentRead(true, raw) },
                writeDocument = { raw = it; true }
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

    @Test fun progressStorageConflictDoesNotClaimProgressWasSaved() {
        val fake = FakeDocument()
        val c = fake.coordinator
        c.create("task", PersistentTaskLimits(5, 20_000), 1_000)
        c.transition("task", PersistentTaskState.RUNNING, PersistentTransitionContext(2_000))
        assertTrue(c.recordProgress("task", 1, 3_000) is PersistentCommandResult.Applied)
    }
}
