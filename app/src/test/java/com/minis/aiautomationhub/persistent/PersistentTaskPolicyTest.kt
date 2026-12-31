package com.minis.aiautomationhub.persistent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PersistentTaskPolicyTest {
    private fun snapshot(
        state: PersistentTaskState,
        approvalId: String? = null,
        completed: Int = 2
    ) = PersistentTaskSnapshot(
        taskId = "task-1",
        state = state,
        revision = 4,
        completedSteps = completed,
        limits = PersistentTaskLimits(maxSteps = 10, deadlineAtEpochMs = 50_000L),
        updatedAtEpochMs = 1_000L,
        pendingApprovalId = approvalId
    )

    private fun context(
        resume: Boolean = false,
        checkpoint: Boolean = false,
        approvalId: String? = null,
        now: Long = 2_000L
    ) = PersistentTransitionContext(
        nowEpochMs = now,
        durableCheckpointVerified = checkpoint,
        explicitUserResume = resume,
        approvedConfirmationId = approvalId
    )

    @Test
    fun pausedTaskRequiresExplicitResumeAndVerifiedCheckpoint() {
        val current = snapshot(PersistentTaskState.PAUSED)
        assertEquals(
            PersistentTransitionDenial.EXPLICIT_RESUME_REQUIRED,
            (transitionPersistentTask(current, PersistentTaskState.RUNNING, context()) as PersistentTransitionResult.Denied).reason
        )
        assertEquals(
            PersistentTransitionDenial.CHECKPOINT_REQUIRED,
            (transitionPersistentTask(current, PersistentTaskState.RUNNING, context(resume = true)) as PersistentTransitionResult.Denied).reason
        )
        assertTrue(
            transitionPersistentTask(current, PersistentTaskState.RUNNING, context(resume = true, checkpoint = true))
                is PersistentTransitionResult.Allowed
        )
    }

    @Test
    fun pauseTransitionRequiresVerifiedCheckpoint() {
        val current = snapshot(PersistentTaskState.PAUSE_REQUESTED)
        assertEquals(
            PersistentTransitionDenial.CHECKPOINT_REQUIRED,
            (transitionPersistentTask(current, PersistentTaskState.PAUSED, context()) as PersistentTransitionResult.Denied).reason
        )
        assertTrue(
            transitionPersistentTask(current, PersistentTaskState.PAUSED, context(checkpoint = true))
                is PersistentTransitionResult.Allowed
        )
    }

    @Test
    fun approvalIsBoundToExactPendingConfirmationId() {
        val current = snapshot(PersistentTaskState.WAITING_APPROVAL, approvalId = "approval-A")
        assertEquals(
            PersistentTransitionDenial.APPROVAL_ID_MISMATCH,
            (transitionPersistentTask(current, PersistentTaskState.RUNNING, context(resume = true, checkpoint = true, approvalId = "approval-B")) as PersistentTransitionResult.Denied).reason
        )
        assertTrue(
            transitionPersistentTask(current, PersistentTaskState.RUNNING, context(resume = true, checkpoint = true, approvalId = "approval-A"))
                is PersistentTransitionResult.Allowed
        )
    }

    @Test
    fun deadlineAndStepBudgetAreHardStops() {
        val current = snapshot(PersistentTaskState.RUNNING)
        assertEquals(
            PersistentTransitionDenial.DEADLINE_EXPIRED,
            (transitionPersistentTask(current, PersistentTaskState.PAUSE_REQUESTED, context(now = 50_000L)) as PersistentTransitionResult.Denied).reason
        )
        assertEquals(
            PersistentTransitionDenial.STEP_BUDGET_EXHAUSTED,
            (transitionPersistentTask(current, PersistentTaskState.PAUSE_REQUESTED, context(), nextCompletedSteps = 11) as PersistentTransitionResult.Denied).reason
        )
    }

    @Test
    fun expiredTaskCanBeMarkedFailedOrStoppedButCannotResume() {
        val current = snapshot(PersistentTaskState.RUNNING)
        assertEquals(
            PersistentTransitionDenial.DEADLINE_EXPIRED,
            (transitionPersistentTask(current, PersistentTaskState.PAUSE_REQUESTED, context(now = 50_000L)) as PersistentTransitionResult.Denied).reason
        )
        assertTrue(
            transitionPersistentTask(current, PersistentTaskState.FAILED, context(now = 50_000L))
                is PersistentTransitionResult.Allowed
        )
        assertTrue(
            transitionPersistentTask(current, PersistentTaskState.STOPPED, context(now = 50_000L))
                is PersistentTransitionResult.Allowed
        )
    }

    @Test
    fun taskAtStepBudgetCannotEnterOrResumeRunning() {
        val idleAtLimit = snapshot(PersistentTaskState.IDLE, completed = 10)
        assertEquals(
            PersistentTransitionDenial.STEP_BUDGET_EXHAUSTED,
            (transitionPersistentTask(idleAtLimit, PersistentTaskState.RUNNING, context()) as PersistentTransitionResult.Denied).reason
        )
        val pausedAtLimit = snapshot(PersistentTaskState.PAUSED, completed = 10)
        assertEquals(
            PersistentTransitionDenial.STEP_BUDGET_EXHAUSTED,
            (transitionPersistentTask(pausedAtLimit, PersistentTaskState.RUNNING, context(resume = true, checkpoint = true)) as PersistentTransitionResult.Denied).reason
        )
    }

    @Test
    fun terminalStatesCannotBeRestarted() {
        val current = snapshot(PersistentTaskState.COMPLETED)
        assertEquals(
            PersistentTransitionDenial.ILLEGAL_TRANSITION,
            (transitionPersistentTask(current, PersistentTaskState.RUNNING, context(resume = true, checkpoint = true)) as PersistentTransitionResult.Denied).reason
        )
    }

    @Test
    fun pauseRequestMayResolveToCompletedWhenFinalStepWinsTheCancellationRace() {
        val pauseRequested = snapshot(PersistentTaskState.PAUSE_REQUESTED, completed = 9)
        val result = transitionPersistentTask(
            pauseRequested,
            PersistentTaskState.COMPLETED,
            context(now = 3_000L),
            nextCompletedSteps = 10
        )
        assertTrue("A runner that completed before cancellation must not remain stuck in PAUSE_REQUESTED",
            result is PersistentTransitionResult.Allowed)
        val completed = (result as PersistentTransitionResult.Allowed).next
        assertEquals(PersistentTaskState.COMPLETED, completed.state)
        assertEquals(10, completed.completedSteps)
    }

    @Test
    fun foregroundServiceOnlyTracksLiveExecutionAndPauseRequests() {
        val limits = PersistentTaskLimits(maxSteps = 10, deadlineAtEpochMs = 50_000L)
        fun task(id: String, state: PersistentTaskState, deadline: Long = limits.deadlineAtEpochMs) =
            PersistentTaskSnapshot(id, state, 0, 0, limits.copy(deadlineAtEpochMs = deadline), 1_000L)

        assertTrue(shouldKeepPersistentExecutionForeground(listOf(task("running", PersistentTaskState.RUNNING)), 2_000L))
        assertTrue(shouldKeepPersistentExecutionForeground(listOf(task("pausing", PersistentTaskState.PAUSE_REQUESTED)), 2_000L))
        assertEquals(false, shouldKeepPersistentExecutionForeground(listOf(task("waiting", PersistentTaskState.WAITING_APPROVAL)), 2_000L))
        assertEquals(false, shouldKeepPersistentExecutionForeground(listOf(task("done", PersistentTaskState.COMPLETED)), 2_000L))
        assertEquals(false, shouldKeepPersistentExecutionForeground(listOf(task("expired", PersistentTaskState.RUNNING, 2_000L)), 2_000L))
    }

    @Test
    fun foregroundServiceReconcilesOnlyWhenAndroidRestartsItWithoutAnIntent() {
        assertTrue(shouldReconcilePersistentServiceStart(null))
        assertEquals(false, shouldReconcilePersistentServiceStart(PersistentExecutionService.ACTION_START))
        assertEquals(false, shouldReconcilePersistentServiceStart(PersistentExecutionService.ACTION_STOP))
    }

    @Test
    fun stopControlRemainsVisibleWhilePauseIsPending() {
        assertTrue(persistentTaskShowsLiveControls(PersistentTaskState.RUNNING))
        assertTrue(persistentTaskShowsLiveControls(PersistentTaskState.PAUSE_REQUESTED))
        assertEquals(false, persistentTaskShowsLiveControls(PersistentTaskState.PAUSED))
        assertEquals(false, persistentTaskShowsLiveControls(PersistentTaskState.COMPLETED))
    }

    @Test
    fun eachAllowedTransitionAdvancesRevisionAndTimestamp() {
        val current = snapshot(PersistentTaskState.RUNNING)
        val result = transitionPersistentTask(current, PersistentTaskState.PAUSE_REQUESTED, context())
        assertTrue(result is PersistentTransitionResult.Allowed)
        val next = (result as PersistentTransitionResult.Allowed).next
        assertEquals(5L, next.revision)
        assertEquals(2_000L, next.updatedAtEpochMs)
        assertEquals(2, next.completedSteps)
    }
}
