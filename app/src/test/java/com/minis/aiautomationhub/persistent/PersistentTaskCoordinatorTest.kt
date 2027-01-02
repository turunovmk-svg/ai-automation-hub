package com.minis.aiautomationhub.persistent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PersistentTaskCoordinatorTest {
    private class FakeDocument(var raw: String? = null, var readable: Boolean = true, var failWrite: Boolean = false) {
        fun coordinator() = PersistentTaskCoordinator(
            PersistentTaskRepository(
                readDocument = { PersistentDocumentRead(readable, raw) },
                writeDocument = { value -> if (failWrite) false else { raw = value; true } }
            )
        )
    }

    private val limits = PersistentTaskLimits(maxSteps = 5, deadlineAtEpochMs = 20_000L)
    private fun context(now: Long = 2_000L, resume: Boolean = false, checkpoint: Boolean = false, approval: String? = null) =
        PersistentTransitionContext(
            nowEpochMs = now,
            explicitUserResume = resume,
            durableCheckpointVerified = checkpoint,
            approvedConfirmationId = approval
        )

    @Test
    fun startIsPersistedBeforeCoordinatorReportsRunning() {
        val coordinator = FakeDocument().coordinator()
        assertTrue(coordinator.create("task-1", limits, 1_000L) is PersistentCommandResult.Applied)
        val started = coordinator.transition("task-1", PersistentTaskState.RUNNING, context())
        assertTrue(started is PersistentCommandResult.Applied)
        assertEquals(PersistentTaskState.RUNNING, (started as PersistentCommandResult.Applied).snapshot.state)
        assertEquals(1L, started.snapshot.revision)
    }

    @Test
    fun resumeRequiresExplicitIntentAndVerifiedCheckpoint() {
        val coordinator = FakeDocument().coordinator()
        coordinator.create("task-1", limits, 1_000L)
        coordinator.transition("task-1", PersistentTaskState.RUNNING, context())
        coordinator.transition("task-1", PersistentTaskState.PAUSE_REQUESTED, context())
        coordinator.transition("task-1", PersistentTaskState.PAUSED, context(checkpoint = true))
        val denied = coordinator.transition("task-1", PersistentTaskState.RUNNING, context())
        assertEquals(
            PersistentTransitionDenial.EXPLICIT_RESUME_REQUIRED,
            (denied as PersistentCommandResult.Rejected).transitionDenial
        )
        val resumed = coordinator.transition(
            "task-1", PersistentTaskState.RUNNING, context(resume = true, checkpoint = true)
        )
        assertTrue(resumed is PersistentCommandResult.Applied)
    }

    @Test
    fun approvalDecisionMustMatchThePersistedConfirmationId() {
        val coordinator = FakeDocument().coordinator()
        coordinator.create("task-1", limits, 1_000L)
        coordinator.transition("task-1", PersistentTaskState.RUNNING, context())
        val waiting = coordinator.transition(
            "task-1", PersistentTaskState.WAITING_APPROVAL, context(), nextApprovalId = "confirm-7"
        )
        assertTrue(waiting is PersistentCommandResult.Applied)
        val wrong = coordinator.transition(
            "task-1", PersistentTaskState.RUNNING,
            context(resume = true, checkpoint = true, approval = "confirm-8")
        )
        assertEquals(
            PersistentTransitionDenial.APPROVAL_ID_MISMATCH,
            (wrong as PersistentCommandResult.Rejected).transitionDenial
        )
        val right = coordinator.transition(
            "task-1", PersistentTaskState.RUNNING,
            context(resume = true, checkpoint = true, approval = "confirm-7")
        )
        assertTrue(right is PersistentCommandResult.Applied)
    }

    @Test
    fun interruptedRunningTaskMovesToRecoveryRequiredAndExpiredTaskFailsClosed() {
        val fake = FakeDocument()
        val coordinator = fake.coordinator()
        coordinator.create("active", limits, 1_000L)
        coordinator.transition("active", PersistentTaskState.RUNNING, context())
        coordinator.create("expired", limits.copy(deadlineAtEpochMs = 3_000L), 1_000L)
        coordinator.transition("expired", PersistentTaskState.RUNNING, context())

        val result = coordinator.reconcileAfterProcessRestart(4_000L)
        assertEquals(2, result.size)
        val tasks = (coordinator.list() as PersistentTaskStoreResult.Success).tasks
        assertEquals(PersistentTaskState.RECOVERY_REQUIRED, tasks.first { it.taskId == "active" }.state)
        assertEquals(PersistentTaskState.FAILED, tasks.first { it.taskId == "expired" }.state)
    }


    @Test
    fun separateRunIdsCanRetainHistoryForTheSameSavedScript() {
        val coordinator = FakeDocument().coordinator()
        val first = coordinator.create("run-1", limits, 1_000L, scriptId = "saved-script")
        val second = coordinator.create("run-2", limits, 1_100L, scriptId = "saved-script")
        assertTrue(first is PersistentCommandResult.Applied)
        assertTrue(second is PersistentCommandResult.Applied)
        assertEquals("saved-script", (first as PersistentCommandResult.Applied).snapshot.sourceScriptId)
        assertEquals("saved-script", (second as PersistentCommandResult.Applied).snapshot.sourceScriptId)
        assertEquals(listOf("run-2", "run-1"), (coordinator.list() as PersistentTaskStoreResult.Success).tasks.map { it.taskId })
    }

    @Test
    fun creatingAnExistingPersistentTaskNeverOverwritesItsHistory() {
        val coordinator = FakeDocument().coordinator()
        val created = coordinator.create("same-script", limits, 1_000L)
        assertTrue(created is PersistentCommandResult.Applied)
        val running = coordinator.transition("same-script", PersistentTaskState.RUNNING, context())
        assertTrue(running is PersistentCommandResult.Applied)
        coordinator.transition("same-script", PersistentTaskState.COMPLETED, context(now = 3_000L))

        val duplicate = coordinator.create("same-script", limits, 4_000L)
        assertEquals(PersistentCommandFailure.ALREADY_EXISTS, (duplicate as PersistentCommandResult.Rejected).reason)
        val stored = (coordinator.list() as PersistentTaskStoreResult.Success).tasks.single()
        assertEquals(PersistentTaskState.COMPLETED, stored.state)
        assertEquals(2L, stored.revision)
    }


    @Test
    fun restartReconcilesPausedAndPauseRequestedTasksWithoutReplayingThem() {
        val coordinator = FakeDocument().coordinator()
        coordinator.create("pause-requested", limits, 1_000L)
        coordinator.transition("pause-requested", PersistentTaskState.RUNNING, context())
        coordinator.transition("pause-requested", PersistentTaskState.PAUSE_REQUESTED, context(now = 3_000L))

        coordinator.create("paused", limits, 1_000L)
        coordinator.transition("paused", PersistentTaskState.RUNNING, context())
        coordinator.transition("paused", PersistentTaskState.PAUSE_REQUESTED, context(now = 3_000L))
        coordinator.transition("paused", PersistentTaskState.PAUSED, context(now = 4_000L, checkpoint = true))

        val result = coordinator.reconcileAfterProcessRestart(5_000L)
        assertEquals(2, result.size)
        assertTrue(result.all { it is PersistentCommandResult.Applied })
        val tasks = (coordinator.list() as PersistentTaskStoreResult.Success).tasks
        assertEquals(PersistentTaskState.RECOVERY_REQUIRED, tasks.single { it.taskId == "pause-requested" }.state)
        assertEquals(PersistentTaskState.RECOVERY_REQUIRED, tasks.single { it.taskId == "paused" }.state)
    }

    @Test
    fun expiredPausedTaskBecomesFailedDuringRestartReconciliation() {
        val coordinator = FakeDocument().coordinator()
        val shortLimits = PersistentTaskLimits(maxSteps = 5, deadlineAtEpochMs = 3_000L)
        assertTrue(coordinator.create("expired-paused", shortLimits, 1_000L) is PersistentCommandResult.Applied)
        assertTrue(coordinator.transition("expired-paused", PersistentTaskState.RUNNING, context(now = 2_000L)) is PersistentCommandResult.Applied)
        assertTrue(coordinator.transition("expired-paused", PersistentTaskState.PAUSE_REQUESTED, context(now = 2_200L)) is PersistentCommandResult.Applied)
        assertTrue(coordinator.transition("expired-paused", PersistentTaskState.PAUSED, context(now = 2_400L, checkpoint = true)) is PersistentCommandResult.Applied)
        val reconciled = coordinator.reconcileAfterProcessRestart(3_000L)
        assertEquals(1, reconciled.size)
        assertTrue(reconciled.single() is PersistentCommandResult.Applied)
        val stored = (coordinator.list() as PersistentTaskStoreResult.Success).tasks.single()
        assertEquals(PersistentTaskState.FAILED, stored.state)
        assertEquals(4L, stored.revision)
    }

    @Test
    fun expiredApprovalFailsClosedButUnexpiredApprovalSurvivesRestart() {
        val coordinator = FakeDocument().coordinator()
        val shortLimits = PersistentTaskLimits(maxSteps = 5, deadlineAtEpochMs = 3_000L)
        coordinator.create("expired-approval", shortLimits, 1_000L)
        coordinator.transition("expired-approval", PersistentTaskState.RUNNING, context(now = 2_000L))
        coordinator.transition(
            "expired-approval", PersistentTaskState.WAITING_APPROVAL, context(now = 2_200L),
            nextApprovalId = "approval-expired"
        )

        val expiredResult = coordinator.reconcileAfterProcessRestart(3_000L)
        assertEquals(1, expiredResult.size)
        assertTrue(expiredResult.single() is PersistentCommandResult.Applied)
        val expired = (coordinator.list() as PersistentTaskStoreResult.Success).tasks.single()
        assertEquals(PersistentTaskState.FAILED, expired.state)
        assertEquals(null, expired.pendingApprovalId)

        val live = FakeDocument().coordinator()
        live.create("live-approval", shortLimits.copy(deadlineAtEpochMs = 10_000L), 1_000L)
        live.transition("live-approval", PersistentTaskState.RUNNING, context(now = 2_000L))
        live.transition(
            "live-approval", PersistentTaskState.WAITING_APPROVAL, context(now = 2_200L),
            nextApprovalId = "approval-live"
        )
        assertTrue(live.reconcileAfterProcessRestart(2_500L).isEmpty())
        val waiting = (live.list() as PersistentTaskStoreResult.Success).tasks.single()
        assertEquals(PersistentTaskState.WAITING_APPROVAL, waiting.state)
        assertEquals("approval-live", waiting.pendingApprovalId)
    }

    @Test
    fun reconciliationStorageFailureIsReportedAndCanBeRetried() {
        val fake = FakeDocument(readable = false)
        val coordinator = fake.coordinator()
        val first = coordinator.reconcileAfterProcessRestart(2_000L)
        assertEquals(1, first.size)
        assertEquals(PersistentCommandFailure.STORE_FAILURE, (first.single() as PersistentCommandResult.Rejected).reason)

        fake.readable = true
        assertTrue(coordinator.reconcileAfterProcessRestart(2_000L).isEmpty())
    }

    @Test
    fun ambiguousPersistentExecutionFailuresRequireRecovery() {
        listOf(
            "CHECKPOINT_PERSISTENCE_FAILED",
            "PERSISTENT_PROGRESS_PERSISTENCE_FAILED",
            "AMBIGUOUS_IN_FLIGHT_STEP",
            "UNSAFE_CONDITIONAL_GRAPH_RESUME",
            "UNSAFE_CONTROL_FLOW_RESUME",
            "INVALID_RESUME_CHECKPOINT",
            "RESUME_CHECKPOINT_MISSING_OR_INVALID",
            "CHECKPOINT_REQUIRES_EXPLICIT_RESUME",
            "UNEXPECTED_STEP_ERROR"
        ).forEach { error ->
            assertEquals(PersistentTaskState.RECOVERY_REQUIRED, persistentFailureTarget(error))
        }
    }

    @Test
    fun deterministicPreflightFailuresRemainTerminal() {
        assertEquals(PersistentTaskState.FAILED, persistentFailureTarget("VALIDATION_FAILED"))
        assertEquals(PersistentTaskState.FAILED, persistentFailureTarget("HTTP_STEP_FAILED"))
        assertEquals(PersistentTaskState.FAILED, persistentFailureTarget(null))
    }

    @Test
    fun storageFailurePreventsStateTransitionFromBeingReportedAsApplied() {
        val coordinator = FakeDocument(failWrite = true).coordinator()
        val result = coordinator.create("task-1", limits, 1_000L)
        assertEquals(PersistentCommandFailure.STORE_FAILURE, (result as PersistentCommandResult.Rejected).reason)
    }
    @Test
    fun stoppedTaskIsTerminalAndCannotBeResumed() {
        val coordinator = FakeDocument().coordinator()
        coordinator.create("task-stop", limits, 1_000L)
        coordinator.transition("task-stop", PersistentTaskState.RUNNING, context())
        val stopped = coordinator.transition("task-stop", PersistentTaskState.STOPPED, context(now = 3_000L))
        assertTrue(stopped is PersistentCommandResult.Applied)
        assertEquals(PersistentTaskState.STOPPED, (stopped as PersistentCommandResult.Applied).snapshot.state)

        val restart = coordinator.transition("task-stop", PersistentTaskState.RUNNING, context(now = 4_000L, resume = true, checkpoint = true))
        assertEquals(
            PersistentTransitionDenial.ILLEGAL_TRANSITION,
            (restart as PersistentCommandResult.Rejected).transitionDenial
        )
    }

    @Test
    fun pendingApprovalSurvivesReconciliationButCannotResumeWithoutVerifiedCheckpoint() {
        val coordinator = FakeDocument().coordinator()
        coordinator.create("task-approval", limits, 1_000L)
        coordinator.transition("task-approval", PersistentTaskState.RUNNING, context())
        coordinator.transition(
            "task-approval",
            PersistentTaskState.WAITING_APPROVAL,
            context(),
            nextApprovalId = "confirm-exact-42"
        )

        // A process restart must not silently consume, replace, or broaden the approval.
        assertTrue(coordinator.reconcileAfterProcessRestart(3_000L).isEmpty())
        val waiting = (coordinator.list() as PersistentTaskStoreResult.Success).tasks
            .single { it.taskId == "task-approval" }
        assertEquals(PersistentTaskState.WAITING_APPROVAL, waiting.state)
        assertEquals("confirm-exact-42", waiting.pendingApprovalId)

        val unsafeResume = coordinator.transition(
            "task-approval",
            PersistentTaskState.RUNNING,
            context(now = 4_000L, resume = true, checkpoint = false, approval = "confirm-exact-42")
        )
        assertEquals(
            PersistentTransitionDenial.CHECKPOINT_REQUIRED,
            (unsafeResume as PersistentCommandResult.Rejected).transitionDenial
        )
    }

    @Test
    fun startupReconciliationIsIdempotentAndPreservesTerminalHistory() {
        val coordinator = FakeDocument().coordinator()
        coordinator.create("completed", limits, 1_000L)
        coordinator.transition("completed", PersistentTaskState.RUNNING, context())
        coordinator.transition("completed", PersistentTaskState.COMPLETED, context(now = 3_000L))
        coordinator.create("interrupted", limits, 1_000L)
        coordinator.transition("interrupted", PersistentTaskState.RUNNING, context())

        val first = coordinator.reconcileAfterProcessRestart(4_000L)
        assertEquals(1, first.size)
        assertTrue(first.single() is PersistentCommandResult.Applied)
        val second = coordinator.reconcileAfterProcessRestart(5_000L)
        assertTrue(second.isEmpty())

        val tasks = (coordinator.list() as PersistentTaskStoreResult.Success).tasks
        assertEquals(PersistentTaskState.COMPLETED, tasks.single { it.taskId == "completed" }.state)
        assertEquals(PersistentTaskState.RECOVERY_REQUIRED, tasks.single { it.taskId == "interrupted" }.state)
    }

}
