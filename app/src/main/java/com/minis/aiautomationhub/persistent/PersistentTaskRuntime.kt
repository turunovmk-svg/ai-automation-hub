package com.minis.aiautomationhub.persistent

import android.content.Context
import com.minis.aiautomationhub.script.ExecutionResult
import com.minis.aiautomationhub.script.ScriptDefinition
import com.minis.aiautomationhub.script.ScriptRunner
import com.minis.aiautomationhub.script.ScriptStatus
import com.minis.aiautomationhub.script.ScriptRepository
import com.minis.aiautomationhub.script.PendingConfirmation
import com.minis.aiautomationhub.script.UserConfirmationHandler
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import java.util.concurrent.ConcurrentHashMap
import java.util.UUID

sealed class PersistentExecutionResult {
    data class Finished(val status: ScriptStatus, val task: PersistentTaskSnapshot) : PersistentExecutionResult()
    data class Rejected(val reason: PersistentCommandFailure) : PersistentExecutionResult()
}

internal interface PersistentScriptExecutor {
    fun isRunning(scriptId: String): Boolean
    fun cancel(scriptId: String)
    fun hasCheckpoint(scriptId: String): Boolean
    fun hasVerifiedCheckpoint(script: ScriptDefinition): Boolean
    suspend fun run(script: ScriptDefinition, resume: Boolean, confirmationHandler: UserConfirmationHandler?): ExecutionResult
    suspend fun approvePending(script: ScriptDefinition): ExecutionResult
    fun rejectPending(script: ScriptDefinition): Boolean
}

private class AndroidPersistentScriptExecutor(
    context: Context,
    onPersistentProgress: (scriptId: String, completedSteps: Int) -> Boolean
) : PersistentScriptExecutor {
    private val delegate = ScriptRunner(context, onPersistentProgress)

    override fun isRunning(scriptId: String) = delegate.isRunning(scriptId)
    override fun cancel(scriptId: String) = delegate.cancel(scriptId)
    override fun hasCheckpoint(scriptId: String) = delegate.hasCheckpoint(scriptId)
    override fun hasVerifiedCheckpoint(script: ScriptDefinition) = delegate.hasVerifiedCheckpoint(script)
    override suspend fun run(script: ScriptDefinition, resume: Boolean, confirmationHandler: UserConfirmationHandler?) =
        delegate.run(script, resume, confirmationHandler)
    override suspend fun approvePending(script: ScriptDefinition) = delegate.approvePending(script)
    override fun rejectPending(script: ScriptDefinition) = delegate.rejectPending(script)
}

/**
 * Connects the durable lifecycle record to the real ScriptRunner.
 *
 * The runner checkpoint is written before progress metadata. A failed metadata write aborts
 * execution, so the lifecycle never silently trails a side effect that the checkpoint says
 * has completed. Recovery remains explicit and requires ScriptRunner to verify the exact
 * workflow fingerprint and an unambiguous checkpoint.
 */
class PersistentTaskRuntime private constructor(
    context: Context,
    private val coordinator: PersistentTaskCoordinator = PersistentTaskCoordinator.from(context.applicationContext),
    private val runnerOverride: PersistentScriptExecutor? = null,
    private val serviceStarter: (Context) -> Unit = { PersistentExecutionService.start(it) }
) {
    companion object {
        @Volatile private var instance: PersistentTaskRuntime? = null

        fun getInstance(context: Context): PersistentTaskRuntime =
            instance ?: synchronized(this) {
                instance ?: PersistentTaskRuntime(context.applicationContext).also { instance = it }
            }

        internal fun createForTesting(
            context: Context,
            coordinator: PersistentTaskCoordinator,
            runner: PersistentScriptExecutor,
            serviceStarter: (Context) -> Unit = { PersistentExecutionService.start(it) }
        ): PersistentTaskRuntime = PersistentTaskRuntime(context.applicationContext, coordinator, runner, serviceStarter)
    }

    // Startup reconciliation is a hard execution gate. If storage cannot be read or an
    // interrupted task cannot be durably reconciled, no new side effects may begin.
    @Volatile
    private var startupRecoveryReady = false

    init {
        val reconciliation = coordinator.reconcileAfterProcessRestart(System.currentTimeMillis())
        startupRecoveryReady = reconciliation.none { it is PersistentCommandResult.Rejected }
    }

    @Synchronized
    private fun ensureStartupRecoveryReady(): Boolean {
        if (startupRecoveryReady) return true
        val reconciliation = coordinator.reconcileAfterProcessRestart(System.currentTimeMillis())
        if (reconciliation.any { it is PersistentCommandResult.Rejected }) return false
        startupRecoveryReady = true
        return true
    }

    private val appContext = context.applicationContext
    // A Compose screen may disappear while a run is active. Keep accepted work in a
    // process-level scope; explicit pause/stop and process-restart recovery remain authoritative.
    private val executionScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val stopRequested = ConcurrentHashMap.newKeySet<String>()
    private val pauseRequested = ConcurrentHashMap.newKeySet<String>()
    private val activeTaskByScript = ConcurrentHashMap<String, String>()
    private val runner: PersistentScriptExecutor = runnerOverride ?: AndroidPersistentScriptExecutor(appContext) { scriptId, completed ->
        val taskId = activeTaskByScript[scriptId] ?: scriptId
        coordinator.recordProgress(taskId, completed, System.currentTimeMillis()) is PersistentCommandResult.Applied
    }

    /**
     * The foreground service is the Android execution-lifetime guard. If Android refuses
     * to start it, never begin external workflow effects without that protection.
     */
    private fun ensureExecutionService(taskId: String, hasRecoverableCheckpoint: Boolean): Boolean {
        if (tryStartPersistentExecutionService { serviceStarter(appContext) }) return true
        // Before the first runner call there is no checkpoint and no workflow side effect.
        // Mark that attempt FAILED so it can be retried as a new run; RECOVERY_REQUIRED is
        // reserved for interruptions where a durable checkpoint can actually be inspected.
        coordinator.transition(
            taskId,
            if (hasRecoverableCheckpoint) PersistentTaskState.RECOVERY_REQUIRED else PersistentTaskState.FAILED,
            PersistentTransitionContext(System.currentTimeMillis()),
            nextCompletedSteps = latestCompletedSteps(taskId)
        )
        return false
    }

    suspend fun start(
        script: ScriptDefinition,
        limits: PersistentTaskLimits,
        nowEpochMs: Long = System.currentTimeMillis(),
        confirmationHandler: UserConfirmationHandler? = null
    ): PersistentExecutionResult {
        if (!ensureStartupRecoveryReady()) {
            return PersistentExecutionResult.Rejected(PersistentCommandFailure.STORE_FAILURE)
        }
        // Checkpoints remain keyed by script ID. Never create a fresh run over an unresolved
        // checkpoint or concurrent execution; either case could replay an external effect.
        if (runner.isRunning(script.id) || runner.hasCheckpoint(script.id)) {
            return PersistentExecutionResult.Rejected(PersistentCommandFailure.ALREADY_EXISTS)
        }
        val taskId = UUID.randomUUID().toString()
        if (activeTaskByScript.putIfAbsent(script.id, taskId) != null) {
            return PersistentExecutionResult.Rejected(PersistentCommandFailure.ALREADY_EXISTS)
        }
        val created = coordinator.create(taskId, limits, nowEpochMs, scriptId = script.id)
        if (created !is PersistentCommandResult.Applied) {
            activeTaskByScript.remove(script.id, taskId)
            return PersistentExecutionResult.Rejected((created as PersistentCommandResult.Rejected).reason)
        }
        val started = coordinator.transition(
            taskId, PersistentTaskState.RUNNING, PersistentTransitionContext(nowEpochMs)
        )
        if (started !is PersistentCommandResult.Applied) {
            activeTaskByScript.remove(script.id, taskId)
            return PersistentExecutionResult.Rejected((started as PersistentCommandResult.Rejected).reason)
        }
        if (!ensureExecutionService(taskId, hasRecoverableCheckpoint = false)) {
            activeTaskByScript.remove(script.id, taskId)
            return PersistentExecutionResult.Rejected(PersistentCommandFailure.EXECUTION_SERVICE_UNAVAILABLE)
        }
        return awaitPersistentExecution(executionScope) {
            execute(script, taskId, resume = false, confirmationHandler = confirmationHandler)
        }
    }

    suspend fun resume(
        script: ScriptDefinition,
        taskId: String = script.id,
        nowEpochMs: Long = System.currentTimeMillis(),
        confirmationHandler: UserConfirmationHandler? = null
    ): PersistentExecutionResult {
        if (!ensureStartupRecoveryReady()) {
            return PersistentExecutionResult.Rejected(PersistentCommandFailure.STORE_FAILURE)
        }
        val current = (coordinator.list() as? PersistentTaskStoreResult.Success)
            ?.tasks?.firstOrNull { it.taskId == taskId }
            ?: return PersistentExecutionResult.Rejected(PersistentCommandFailure.NOT_FOUND)
        if (current.sourceScriptId != script.id) {
            return PersistentExecutionResult.Rejected(PersistentCommandFailure.TRANSITION_DENIED)
        }
        if (!runner.hasVerifiedCheckpoint(script)) {
            return PersistentExecutionResult.Rejected(PersistentCommandFailure.TRANSITION_DENIED)
        }
        if (activeTaskByScript.putIfAbsent(script.id, taskId) != null) {
            return PersistentExecutionResult.Rejected(PersistentCommandFailure.ALREADY_EXISTS)
        }
        val resumed = coordinator.transition(
            taskId,
            PersistentTaskState.RUNNING,
            PersistentTransitionContext(
                nowEpochMs = nowEpochMs,
                durableCheckpointVerified = true,
                explicitUserResume = true
            )
        )
        if (resumed !is PersistentCommandResult.Applied) {
            activeTaskByScript.remove(script.id, taskId)
            return PersistentExecutionResult.Rejected((resumed as PersistentCommandResult.Rejected).reason)
        }
        if (!ensureExecutionService(taskId, hasRecoverableCheckpoint = true)) {
            activeTaskByScript.remove(script.id, taskId)
            return PersistentExecutionResult.Rejected(PersistentCommandFailure.EXECUTION_SERVICE_UNAVAILABLE)
        }
        return awaitPersistentExecution(executionScope) {
            execute(script, taskId, resume = true, confirmationHandler = confirmationHandler)
        }
    }

    /** Approve only the exact persisted confirmation for this durable run and script. */
    suspend fun approve(
        script: ScriptDefinition,
        confirmationId: String,
        taskId: String = script.id
    ): PersistentExecutionResult {
        if (!ensureStartupRecoveryReady()) {
            return PersistentExecutionResult.Rejected(PersistentCommandFailure.STORE_FAILURE)
        }
        val current = (coordinator.list() as? PersistentTaskStoreResult.Success)
            ?.tasks?.firstOrNull { it.taskId == taskId }
            ?: return PersistentExecutionResult.Rejected(PersistentCommandFailure.NOT_FOUND)
        if (current.sourceScriptId != script.id ||
            current.state != PersistentTaskState.WAITING_APPROVAL ||
            current.pendingApprovalId != confirmationId ||
            !runner.hasVerifiedCheckpoint(script) ||
            findPendingApproval(script.id)?.id != confirmationId
        ) return PersistentExecutionResult.Rejected(PersistentCommandFailure.TRANSITION_DENIED)
        if (activeTaskByScript.putIfAbsent(script.id, taskId) != null) {
            return PersistentExecutionResult.Rejected(PersistentCommandFailure.ALREADY_EXISTS)
        }
        val runningState = coordinator.transition(
            taskId, PersistentTaskState.RUNNING,
            PersistentTransitionContext(
                nowEpochMs = System.currentTimeMillis(),
                durableCheckpointVerified = true,
                explicitUserResume = true,
                approvedConfirmationId = confirmationId
            ),
            nextCompletedSteps = current.completedSteps
        )
        if (runningState !is PersistentCommandResult.Applied) {
            activeTaskByScript.remove(script.id, taskId)
            return PersistentExecutionResult.Rejected((runningState as PersistentCommandResult.Rejected).reason)
        }
        if (!ensureExecutionService(taskId, hasRecoverableCheckpoint = true)) {
            activeTaskByScript.remove(script.id, taskId)
            return PersistentExecutionResult.Rejected(PersistentCommandFailure.EXECUTION_SERVICE_UNAVAILABLE)
        }
        return awaitPersistentExecution(executionScope) {
            try {
            finishResult(script, taskId, runner.approvePending(script))
        } catch (cancelled: CancellationException) {
            runner.cancel(script.id)
            val transitioned = coordinator.transition(
                taskId, PersistentTaskState.RECOVERY_REQUIRED,
                PersistentTransitionContext(System.currentTimeMillis()),
                nextCompletedSteps = latestCompletedSteps(taskId)
            )
            if (transitioned is PersistentCommandResult.Applied) throw cancelled
            PersistentExecutionResult.Rejected((transitioned as PersistentCommandResult.Rejected).reason)
        } catch (_: Exception) {
            // Approval may have crossed an external side-effect boundary before throwing.
            // Do not report a clean terminal failure that invites a potentially unsafe replay.
            markRecoveryRequired(taskId)
            } finally {
                activeTaskByScript.remove(script.id, taskId)
            }
        }
    }

    /** Reject the exact pending action; do not change another run's history. */
    fun reject(
        script: ScriptDefinition,
        confirmationId: String,
        taskId: String = script.id
    ): PersistentExecutionResult {
        if (!ensureStartupRecoveryReady()) {
            return PersistentExecutionResult.Rejected(PersistentCommandFailure.STORE_FAILURE)
        }
        val current = (coordinator.list() as? PersistentTaskStoreResult.Success)
            ?.tasks?.firstOrNull { it.taskId == taskId }
            ?: return PersistentExecutionResult.Rejected(PersistentCommandFailure.NOT_FOUND)
        if (current.sourceScriptId != script.id ||
            current.state != PersistentTaskState.WAITING_APPROVAL ||
            current.pendingApprovalId != confirmationId ||
            findPendingApproval(script.id)?.id != confirmationId
        ) return PersistentExecutionResult.Rejected(PersistentCommandFailure.TRANSITION_DENIED)
        if (!runner.rejectPending(script)) return PersistentExecutionResult.Rejected(PersistentCommandFailure.TRANSITION_DENIED)
        val stopped = coordinator.transition(
            taskId, PersistentTaskState.STOPPED, PersistentTransitionContext(System.currentTimeMillis()),
            nextCompletedSteps = current.completedSteps
        )
        return if (stopped is PersistentCommandResult.Applied) {
            PersistentExecutionResult.Finished(ScriptStatus.CANCELLED, stopped.snapshot)
        } else PersistentExecutionResult.Rejected((stopped as PersistentCommandResult.Rejected).reason)
    }

    private fun findPendingApproval(scriptId: String): PendingConfirmation? =
        ScriptRepository.getInstance(appContext).listPendingConfirmations()
            .firstOrNull { it.scriptId == scriptId && it.confirmed == null }

    private fun markFailed(taskId: String): PersistentExecutionResult {
        val failed = coordinator.transition(
            taskId, PersistentTaskState.FAILED, PersistentTransitionContext(System.currentTimeMillis()),
            nextCompletedSteps = latestCompletedSteps(taskId)
        )
        return if (failed is PersistentCommandResult.Applied) {
            PersistentExecutionResult.Finished(ScriptStatus.FAILED, failed.snapshot)
        } else PersistentExecutionResult.Rejected((failed as PersistentCommandResult.Rejected).reason)
    }

    /** Pause is a request; PAUSED is only reported after a verified checkpoint boundary. */
    fun requestPause(taskId: String): Boolean {
        val task = (coordinator.list() as? PersistentTaskStoreResult.Success)
            ?.tasks?.firstOrNull { it.taskId == taskId } ?: return false
        val scriptId = task.sourceScriptId
        if (!runner.isRunning(scriptId)) return false
        val requested = coordinator.transition(
            taskId, PersistentTaskState.PAUSE_REQUESTED,
            PersistentTransitionContext(System.currentTimeMillis())
        )
        if (requested !is PersistentCommandResult.Applied) return false
        pauseRequested.add(taskId)
        runner.cancel(scriptId)
        return true
    }

    /** STOPPED is recorded only after the runner confirms cancellation. */
    fun requestStop(taskId: String): Boolean {
        val task = (coordinator.list() as? PersistentTaskStoreResult.Success)
            ?.tasks?.firstOrNull { it.taskId == taskId } ?: return false
        val scriptId = task.sourceScriptId
        if (!runner.isRunning(scriptId)) return false
        stopRequested.add(taskId)
        runner.cancel(scriptId)
        return true
    }

    private suspend fun execute(
        script: ScriptDefinition,
        taskId: String,
        resume: Boolean,
        confirmationHandler: UserConfirmationHandler?
    ): PersistentExecutionResult {
        return try {
            val result = runner.run(script, resume = resume, confirmationHandler = confirmationHandler)
            finishResult(script, taskId, result)
        } catch (cancelled: CancellationException) {
            runner.cancel(script.id)
            val verifiedCheckpoint = runner.hasVerifiedCheckpoint(script)
            val target = persistentCancellationTarget(
                stopRequested = stopRequested.remove(taskId),
                pauseRequested = pauseRequested.remove(taskId),
                verifiedCheckpoint = verifiedCheckpoint
            )
            val transitioned = coordinator.transition(
                taskId, target,
                PersistentTransitionContext(
                    nowEpochMs = System.currentTimeMillis(),
                    durableCheckpointVerified = verifiedCheckpoint
                ),
                nextCompletedSteps = latestCompletedSteps(taskId)
            )
            if (transitioned is PersistentCommandResult.Applied) throw cancelled
            PersistentExecutionResult.Rejected((transitioned as PersistentCommandResult.Rejected).reason)
        } catch (_: Exception) {
            markRecoveryRequired(taskId)
        } finally {
            activeTaskByScript.remove(script.id, taskId)
        }
    }

    private fun finishResult(
        script: ScriptDefinition,
        taskId: String,
        result: com.minis.aiautomationhub.script.ExecutionResult
    ): PersistentExecutionResult {
        val verifiedCheckpoint = result.status == ScriptStatus.CANCELLED && runner.hasVerifiedCheckpoint(script)
        val target = when (result.status) {
            ScriptStatus.COMPLETED -> PersistentTaskState.COMPLETED
            ScriptStatus.CANCELLED -> persistentCancellationTarget(
                stopRequested = stopRequested.remove(taskId),
                pauseRequested = pauseRequested.remove(taskId),
                verifiedCheckpoint = verifiedCheckpoint
            )
            ScriptStatus.WAITING_CONFIRMATION -> PersistentTaskState.WAITING_APPROVAL
            ScriptStatus.FAILED -> persistentFailureTarget(result.error)
            else -> PersistentTaskState.RECOVERY_REQUIRED
        }
        val approvalId = if (result.status == ScriptStatus.WAITING_CONFIRMATION) findPendingApproval(script.id)?.id else null
        if (result.status == ScriptStatus.WAITING_CONFIRMATION && approvalId == null) return markRecoveryRequired(taskId)
        val transitioned = coordinator.transition(
            taskId, target,
            PersistentTransitionContext(
                nowEpochMs = System.currentTimeMillis(),
                durableCheckpointVerified = verifiedCheckpoint
            ),
            nextCompletedSteps = latestCompletedSteps(taskId), nextApprovalId = approvalId
        )
        return if (transitioned is PersistentCommandResult.Applied) {
            PersistentExecutionResult.Finished(result.status, transitioned.snapshot)
        } else PersistentExecutionResult.Rejected((transitioned as PersistentCommandResult.Rejected).reason)
    }

    private fun markRecoveryRequired(taskId: String): PersistentExecutionResult {
        val recovery = coordinator.transition(
            taskId, PersistentTaskState.RECOVERY_REQUIRED, PersistentTransitionContext(System.currentTimeMillis()),
            nextCompletedSteps = latestCompletedSteps(taskId)
        )
        return if (recovery is PersistentCommandResult.Applied) {
            PersistentExecutionResult.Finished(ScriptStatus.FAILED, recovery.snapshot)
        } else PersistentExecutionResult.Rejected((recovery as PersistentCommandResult.Rejected).reason)
    }

    private fun latestCompletedSteps(taskId: String): Int =
        (coordinator.list() as? PersistentTaskStoreResult.Success)
            ?.tasks?.firstOrNull { it.taskId == taskId }?.completedSteps ?: 0
}

/** Checkpoint metadata failures are fail-closed, before execution advances to another step. */
class PersistentProgressPersistenceException : Exception("PERSISTENT_PROGRESS_PERSISTENCE_FAILED")


/** Ambiguous checkpoint or side-effect failures must require explicit recovery, never blind replay. */
internal fun persistentFailureTarget(error: String?): PersistentTaskState = when (error) {
    "CHECKPOINT_PERSISTENCE_FAILED",
    "PERSISTENT_PROGRESS_PERSISTENCE_FAILED",
    "AMBIGUOUS_IN_FLIGHT_STEP",
    "UNSAFE_CONDITIONAL_GRAPH_RESUME",
    "UNSAFE_CONTROL_FLOW_RESUME",
    "INVALID_RESUME_CHECKPOINT",
    "RESUME_CHECKPOINT_MISSING_OR_INVALID",
    "CHECKPOINT_REQUIRES_EXPLICIT_RESUME",
    "UNEXPECTED_STEP_ERROR" -> PersistentTaskState.RECOVERY_REQUIRED
    else -> PersistentTaskState.FAILED
}
