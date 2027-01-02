package com.minis.aiautomationhub.persistent

import android.content.Context
import com.minis.aiautomationhub.script.ExecutionResult
import com.minis.aiautomationhub.script.PendingConfirmation
import com.minis.aiautomationhub.script.ScriptDefinition
import com.minis.aiautomationhub.script.ScriptRepository
import com.minis.aiautomationhub.script.ScriptStatus
import com.minis.aiautomationhub.script.UserConfirmationHandler
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import java.util.UUID

@RunWith(RobolectricTestRunner::class)
class PersistentTaskRuntimeIntegrationTest {
    private class FakeDocument(var raw: String? = null, var readable: Boolean = true) {
        fun coordinator() = PersistentTaskCoordinator(
            PersistentTaskRepository(
                readDocument = { PersistentDocumentRead(readable, raw) },
                writeDocument = { value -> raw = value; true }
            )
        )
    }

    private class FakeRunner : PersistentScriptExecutor {
        var running = false
        var verifiedCheckpoint = true
        var checkpointPresent = false
        var runFailure: Exception? = null
        var approvalFailure: Exception? = null
        var runCalls = 0
        var approvalCalls = 0
        var rejectionCalls = 0
        var runGate: CompletableDeferred<ExecutionResult>? = null
        val started = CompletableDeferred<Unit>()

        override fun isRunning(scriptId: String) = running
        override fun cancel(scriptId: String) {
            runGate?.cancel(CancellationException("cancel requested"))
        }
        override fun hasCheckpoint(scriptId: String) = checkpointPresent
        override fun hasVerifiedCheckpoint(script: ScriptDefinition) = verifiedCheckpoint

        override suspend fun run(
            script: ScriptDefinition,
            resume: Boolean,
            confirmationHandler: UserConfirmationHandler?
        ): ExecutionResult {
            runCalls++
            running = true
            started.complete(Unit)
            try {
                runFailure?.let { throw it }
                return runGate?.await() ?: ExecutionResult(ScriptStatus.COMPLETED, emptyList(), 0, null)
            } finally {
                running = false
            }
        }

        override suspend fun approvePending(script: ScriptDefinition): ExecutionResult {
            approvalCalls++
            approvalFailure?.let { throw it }
            return ExecutionResult(ScriptStatus.COMPLETED, emptyList(), 0, null)
        }

        override fun rejectPending(script: ScriptDefinition): Boolean {
            rejectionCalls++
            return true
        }
    }

    private fun limits(now: Long) = PersistentTaskLimits(maxSteps = 10, deadlineAtEpochMs = now + 60_000L)
    private fun context(now: Long) = PersistentTransitionContext(nowEpochMs = now)

    private fun runtime(
        context: Context,
        coordinator: PersistentTaskCoordinator,
        runner: FakeRunner,
        serviceStarter: (Context) -> Unit = { }
    ) = PersistentTaskRuntime.createForTesting(context, coordinator, runner, serviceStarter)

    @Test
    fun startupRecoveryStorageFailureBlocksSideEffectsAndRetriesWhenStorageRecovers() = runTest {
        val context = RuntimeEnvironment.getApplication()
        val document = FakeDocument(readable = false)
        val coordinator = document.coordinator()
        val runner = FakeRunner()
        val runtime = runtime(context, coordinator, runner)
        val now = System.currentTimeMillis()
        val script = ScriptDefinition(id = "startup-recovery-gate", name = "Startup recovery gate")

        val blocked = runtime.start(script, limits(now), now)
        assertTrue(blocked is PersistentExecutionResult.Rejected)
        assertEquals(PersistentCommandFailure.STORE_FAILURE, (blocked as PersistentExecutionResult.Rejected).reason)
        assertEquals("A storage failure must not permit any runner call", 0, runner.runCalls)
        assertTrue("No task should be created while startup state cannot be read",
            (coordinator.list() as PersistentTaskStoreResult.Failure).reason == PersistentStoreFailure.STORAGE_UNAVAILABLE)

        document.readable = true
        val retried = runtime.start(script, limits(now + 1), now + 1)
        assertTrue("Recovery gate must retry after storage becomes readable", retried is PersistentExecutionResult.Finished)
        assertEquals(1, runner.runCalls)
        assertEquals(PersistentTaskState.COMPLETED,
            (retried as PersistentExecutionResult.Finished).task.state)
    }

    @Test
    fun foregroundServiceStartFailurePreventsRunnerAndPersistsRecoveryRequired() = runTest {
        val context = RuntimeEnvironment.getApplication()
        val coordinator = FakeDocument().coordinator()
        val runner = FakeRunner()
        val runtime = runtime(context, coordinator, runner) {
            throw IllegalStateException("foreground service denied")
        }
        val now = System.currentTimeMillis()

        val result = runtime.start(
            ScriptDefinition(id = "service-denied-script", name = "Service denied"),
            limits(now),
            now
        )

        assertTrue(result is PersistentExecutionResult.Rejected)
        assertEquals(
            PersistentCommandFailure.EXECUTION_SERVICE_UNAVAILABLE,
            (result as PersistentExecutionResult.Rejected).reason
        )
        assertEquals("Runner must not execute without foreground protection", 0, runner.runCalls)
        val stored = (coordinator.list() as PersistentTaskStoreResult.Success).tasks.single()
        assertEquals(
            "No runner call means no workflow side effect or checkpoint to recover",
            PersistentTaskState.FAILED,
            stored.state
        )
        assertTrue("A clean service-start failure must not invent a recovery checkpoint", !runner.checkpointPresent)
    }

    @Test
    fun foregroundServiceDenialReleasesRunReservationForExplicitRetry() = runTest {
        val context = RuntimeEnvironment.getApplication()
        val coordinator = FakeDocument().coordinator()
        val runner = FakeRunner()
        var startAttempts = 0
        val runtime = runtime(context, coordinator, runner) {
            startAttempts++
            if (startAttempts == 1) throw IllegalStateException("foreground service temporarily denied")
        }
        val script = ScriptDefinition(id = "service-retry-script", name = "Retry after service denial")
        val now = System.currentTimeMillis()

        val rejected = runtime.start(script, limits(now), now)
        assertTrue(rejected is PersistentExecutionResult.Rejected)
        assertEquals(0, runner.runCalls)

        val retried = runtime.start(script, limits(now + 1), now + 1)
        assertTrue("A clean pre-execution failure must allow a new explicit attempt", retried is PersistentExecutionResult.Finished)
        assertEquals(2, startAttempts)
        assertEquals("Only the successful attempt may invoke the runner", 1, runner.runCalls)
        val tasks = (coordinator.list() as PersistentTaskStoreResult.Success).tasks
        assertEquals(2, tasks.size)
        assertEquals(
            setOf(PersistentTaskState.FAILED, PersistentTaskState.COMPLETED),
            tasks.map { it.state }.toSet()
        )
    }

    @Test
    fun pauseOnlyBecomesPausedAfterCancellationAtVerifiedCheckpoint() = runTest {
        val context = RuntimeEnvironment.getApplication()
        val coordinator = FakeDocument().coordinator()
        val runner = FakeRunner().apply { runGate = CompletableDeferred() }
        val runtime = runtime(context, coordinator, runner)
        val script = ScriptDefinition(id = "pause-script", name = "Pause scenario")
        val now = System.currentTimeMillis()
        val execution = async { runtime.start(script, limits(now), now) }

        runner.started.await()
        val task = (coordinator.list() as PersistentTaskStoreResult.Success).tasks.single()
        assertTrue(runtime.requestPause(task.taskId))
        try {
            execution.await()
            fail("Cancellation should be propagated after durable pause state is saved")
        } catch (_: CancellationException) {
            // Expected: the caller is cancelled only after the runtime commits PAUSED.
        }
        val stored = (coordinator.list() as PersistentTaskStoreResult.Success).tasks.single()
        assertEquals(PersistentTaskState.PAUSED, stored.state)
    }

    @Test
    fun pauseWithoutVerifiedCheckpointRequiresRecovery() = runTest {
        val context = RuntimeEnvironment.getApplication()
        val coordinator = FakeDocument().coordinator()
        val runner = FakeRunner().apply {
            runGate = CompletableDeferred()
            verifiedCheckpoint = false
        }
        val runtime = runtime(context, coordinator, runner)
        val script = ScriptDefinition(id = "pause-uncertain-script", name = "Uncertain pause scenario")
        val now = System.currentTimeMillis()
        val execution = async { runtime.start(script, limits(now), now) }

        runner.started.await()
        val task = (coordinator.list() as PersistentTaskStoreResult.Success).tasks.single()
        assertTrue(runtime.requestPause(task.taskId))
        try {
            execution.await()
            fail("Cancellation should be propagated after recovery state is saved")
        } catch (_: CancellationException) {
            // Expected.
        }
        val stored = (coordinator.list() as PersistentTaskStoreResult.Success).tasks.single()
        assertEquals(PersistentTaskState.RECOVERY_REQUIRED, stored.state)
    }

    @Test
    fun stopRequestCommitsStoppedOnlyAfterRunnerCancellation() = runTest {
        val context = RuntimeEnvironment.getApplication()
        val coordinator = FakeDocument().coordinator()
        val runner = FakeRunner().apply { runGate = CompletableDeferred() }
        val runtime = runtime(context, coordinator, runner)
        val script = ScriptDefinition(id = "stop-script", name = "Stop scenario")
        val now = System.currentTimeMillis()
        val execution = async { runtime.start(script, limits(now), now) }

        runner.started.await()
        val task = (coordinator.list() as PersistentTaskStoreResult.Success).tasks.single()
        assertTrue(runtime.requestStop(task.taskId))
        try {
            execution.await()
            fail("Cancellation should propagate after STOPPED is persisted")
        } catch (_: CancellationException) {
            // Expected.
        }
        val stored = (coordinator.list() as PersistentTaskStoreResult.Success).tasks.single()
        assertEquals(PersistentTaskState.STOPPED, stored.state)
    }

    @Test
    fun unexpectedRunnerExceptionRequiresRecoveryRatherThanFreshRetry() = runTest {
        val context = RuntimeEnvironment.getApplication()
        val coordinator = FakeDocument().coordinator()
        val runner = FakeRunner().apply { runFailure = IllegalStateException("ambiguous side effect") }
        val runtime = runtime(context, coordinator, runner)
        val now = System.currentTimeMillis()

        val result = runtime.start(ScriptDefinition(id = "exception-script", name = "Exception scenario"), limits(now), now)
        assertTrue(result is PersistentExecutionResult.Finished)
        assertEquals(PersistentTaskState.RECOVERY_REQUIRED, (result as PersistentExecutionResult.Finished).task.state)
    }

    @Test
    fun approvalExceptionRequiresRecoveryAndNeverLooksLikeCleanFailure() = runTest {
        val context = RuntimeEnvironment.getApplication()
        val coordinator = FakeDocument().coordinator()
        val now = System.currentTimeMillis()
        val scriptId = "approval-script-" + UUID.randomUUID().toString()
        val taskId = "run-" + UUID.randomUUID().toString()
        val approvalId = UUID.randomUUID().toString()
        val script = ScriptDefinition(id = scriptId, name = "Approval scenario")
        val taskLimits = limits(now)
        assertTrue(coordinator.create(taskId, taskLimits, now, scriptId) is PersistentCommandResult.Applied)
        assertTrue(coordinator.transition(taskId, PersistentTaskState.RUNNING, context(now + 1)) is PersistentCommandResult.Applied)
        assertTrue(coordinator.transition(
            taskId, PersistentTaskState.WAITING_APPROVAL, context(now + 2), nextApprovalId = approvalId
        ) is PersistentCommandResult.Applied)
        val saved = ScriptRepository.getInstance(context).savePendingConfirmation(
            PendingConfirmation(
                id = approvalId,
                scriptId = scriptId,
                prompt = "Confirm test action",
                createdAt = now.toString(),
                confirmed = null,
                stepId = "step-1"
            )
        )
        assertTrue(saved)
        val runner = FakeRunner().apply { approvalFailure = IllegalStateException("ambiguous side effect") }
        val runtime = runtime(context, coordinator, runner)

        val result = runtime.approve(script, approvalId, taskId)
        assertTrue(result is PersistentExecutionResult.Finished)
        assertEquals(PersistentTaskState.RECOVERY_REQUIRED, (result as PersistentExecutionResult.Finished).task.state)
    }

    @Test
    fun exactPendingApprovalContinuesTheSameDurableRun() = runTest {
        val context = RuntimeEnvironment.getApplication()
        val coordinator = FakeDocument().coordinator()
        val now = System.currentTimeMillis()
        val scriptId = "approval-success-script-" + UUID.randomUUID()
        val taskId = "run-" + UUID.randomUUID()
        val approvalId = UUID.randomUUID().toString()
        val script = ScriptDefinition(id = scriptId, name = "Approval success scenario")
        assertTrue(coordinator.create(taskId, limits(now), now, scriptId) is PersistentCommandResult.Applied)
        assertTrue(coordinator.transition(taskId, PersistentTaskState.RUNNING, context(now + 1)) is PersistentCommandResult.Applied)
        assertTrue(coordinator.transition(
            taskId, PersistentTaskState.WAITING_APPROVAL, context(now + 2), nextApprovalId = approvalId
        ) is PersistentCommandResult.Applied)
        assertTrue(ScriptRepository.getInstance(context).savePendingConfirmation(
            PendingConfirmation(
                id = approvalId,
                scriptId = scriptId,
                prompt = "Confirm test action",
                createdAt = now.toString(),
                confirmed = null,
                stepId = "step-1"
            )
        ))
        val runner = FakeRunner()
        val runtime = runtime(context, coordinator, runner)

        val result = runtime.approve(script, approvalId, taskId)

        assertTrue(result is PersistentExecutionResult.Finished)
        assertEquals(PersistentTaskState.COMPLETED, (result as PersistentExecutionResult.Finished).task.state)
        assertEquals(1, runner.approvalCalls)
    }

    @Test
    fun mismatchedApprovalIdCannotResumeOrMutateTheRun() = runTest {
        val context = RuntimeEnvironment.getApplication()
        val coordinator = FakeDocument().coordinator()
        val now = System.currentTimeMillis()
        val scriptId = "approval-mismatch-script-" + UUID.randomUUID()
        val taskId = "run-" + UUID.randomUUID()
        val approvalId = UUID.randomUUID().toString()
        val script = ScriptDefinition(id = scriptId, name = "Approval mismatch scenario")
        assertTrue(coordinator.create(taskId, limits(now), now, scriptId) is PersistentCommandResult.Applied)
        assertTrue(coordinator.transition(taskId, PersistentTaskState.RUNNING, context(now + 1)) is PersistentCommandResult.Applied)
        assertTrue(coordinator.transition(
            taskId, PersistentTaskState.WAITING_APPROVAL, context(now + 2), nextApprovalId = approvalId
        ) is PersistentCommandResult.Applied)
        assertTrue(ScriptRepository.getInstance(context).savePendingConfirmation(
            PendingConfirmation(
                id = approvalId,
                scriptId = scriptId,
                prompt = "Confirm test action",
                createdAt = now.toString(),
                confirmed = null,
                stepId = "step-1"
            )
        ))
        val runner = FakeRunner()
        val runtime = runtime(context, coordinator, runner)

        val result = runtime.approve(script, "different-confirmation-id", taskId)

        assertTrue(result is PersistentExecutionResult.Rejected)
        assertEquals(0, runner.approvalCalls)
        val stored = (coordinator.list() as PersistentTaskStoreResult.Success).tasks.single()
        assertEquals(PersistentTaskState.WAITING_APPROVAL, stored.state)
        assertEquals(approvalId, stored.pendingApprovalId)
    }

    @Test
    fun rejectingExactPendingApprovalStopsOnlyThatRun() = runTest {
        val context = RuntimeEnvironment.getApplication()
        val coordinator = FakeDocument().coordinator()
        val now = System.currentTimeMillis()
        val scriptId = "approval-reject-script-" + UUID.randomUUID()
        val taskId = "run-" + UUID.randomUUID()
        val approvalId = UUID.randomUUID().toString()
        val script = ScriptDefinition(id = scriptId, name = "Approval reject scenario")
        assertTrue(coordinator.create(taskId, limits(now), now, scriptId) is PersistentCommandResult.Applied)
        assertTrue(coordinator.transition(taskId, PersistentTaskState.RUNNING, context(now + 1)) is PersistentCommandResult.Applied)
        assertTrue(coordinator.transition(
            taskId, PersistentTaskState.WAITING_APPROVAL, context(now + 2), nextApprovalId = approvalId
        ) is PersistentCommandResult.Applied)
        assertTrue(ScriptRepository.getInstance(context).savePendingConfirmation(
            PendingConfirmation(
                id = approvalId,
                scriptId = scriptId,
                prompt = "Confirm test action",
                createdAt = now.toString(),
                confirmed = null,
                stepId = "step-1"
            )
        ))
        val runner = FakeRunner()
        val runtime = runtime(context, coordinator, runner)

        val result = runtime.reject(script, approvalId, taskId)

        assertTrue(result is PersistentExecutionResult.Finished)
        assertEquals(PersistentTaskState.STOPPED, (result as PersistentExecutionResult.Finished).task.state)
        assertEquals(1, runner.rejectionCalls)
    }


    @Test
    fun concurrentStartForSameScenarioIsRejectedWithoutStartingASecondRunner() = runTest {
        val context = RuntimeEnvironment.getApplication()
        val coordinator = FakeDocument().coordinator()
        val runner = FakeRunner().apply { runGate = CompletableDeferred() }
        val runtime = runtime(context, coordinator, runner)
        val script = ScriptDefinition(id = "duplicate-start-script", name = "Duplicate start")
        val now = System.currentTimeMillis()

        val first = async { runtime.start(script, limits(now), now) }
        runner.started.await()

        val duplicate = runtime.start(script, limits(now + 1), now + 1)

        assertTrue(duplicate is PersistentExecutionResult.Rejected)
        assertEquals(
            PersistentCommandFailure.ALREADY_EXISTS,
            (duplicate as PersistentExecutionResult.Rejected).reason
        )
        assertEquals("Only one runner may cross the execution boundary", 1, runner.runCalls)

        runner.runGate!!.complete(ExecutionResult(ScriptStatus.COMPLETED, emptyList(), 0, null))
        val firstResult = first.await()
        assertTrue(firstResult is PersistentExecutionResult.Finished)
        assertEquals(1, runner.runCalls)
        val tasks = (coordinator.list() as PersistentTaskStoreResult.Success).tasks
        assertEquals("A duplicate request must not create another durable run", 1, tasks.size)
        assertEquals(PersistentTaskState.COMPLETED, tasks.single().state)
    }

}
