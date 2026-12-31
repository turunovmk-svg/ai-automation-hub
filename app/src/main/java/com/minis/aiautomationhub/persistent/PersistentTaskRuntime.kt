package com.minis.aiautomationhub.persistent

import android.content.Context
import com.minis.aiautomationhub.script.ScriptDefinition
import com.minis.aiautomationhub.script.ScriptRunner
import com.minis.aiautomationhub.script.ScriptStatus
import com.minis.aiautomationhub.script.ScriptRepository
import com.minis.aiautomationhub.script.PendingConfirmation
import com.minis.aiautomationhub.script.UserConfirmationHandler
import kotlinx.coroutines.CancellationException
import java.util.concurrent.ConcurrentHashMap

sealed class PersistentExecutionResult {
    data class Finished(val status: ScriptStatus, val task: PersistentTaskSnapshot) : PersistentExecutionResult()
    data class Rejected(val reason: PersistentCommandFailure) : PersistentExecutionResult()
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
    private val coordinator: PersistentTaskCoordinator = PersistentTaskCoordinator.from(context.applicationContext)
) {
    companion object {
        @Volatile private var instance: PersistentTaskRuntime? = null

        fun getInstance(context: Context): PersistentTaskRuntime =
            instance ?: synchronized(this) {
                instance ?: PersistentTaskRuntime(context.applicationContext).also { instance = it }
            }
    }

    // Reconcile durable state once per process before this runtime starts or resumes work.
    // Interrupted tasks become RECOVERY_REQUIRED (or FAILED at deadline); never replay automatically.
    init {
        coordinator.reconcileAfterProcessRestart(System.currentTimeMillis())
    }

    private val appContext = context.applicationContext
    private val stopRequested = ConcurrentHashMap.newKeySet<String>()
    private val pauseRequested = ConcurrentHashMap.newKeySet<String>()
    private val runner = ScriptRunner(appContext) { scriptId, completed ->
        coordinator.recordProgress(scriptId, completed, System.currentTimeMillis()) is PersistentCommandResult.Applied
    }

    suspend fun start(
        script: ScriptDefinition,
        limits: PersistentTaskLimits,
        nowEpochMs: Long = System.currentTimeMillis(),
        confirmationHandler: UserConfirmationHandler? = null
    ): PersistentExecutionResult {
        val created = coordinator.create(script.id, limits, nowEpochMs)
        if (created !is PersistentCommandResult.Applied) {
            return PersistentExecutionResult.Rejected((created as PersistentCommandResult.Rejected).reason)
        }
        val started = coordinator.transition(
            script.id, PersistentTaskState.RUNNING, PersistentTransitionContext(nowEpochMs)
        )
        if (started !is PersistentCommandResult.Applied) {
            return PersistentExecutionResult.Rejected((started as PersistentCommandResult.Rejected).reason)
        }
        return execute(script, resume = false, confirmationHandler = confirmationHandler)
    }

    suspend fun resume(
        script: ScriptDefinition,
        nowEpochMs: Long = System.currentTimeMillis(),
        confirmationHandler: UserConfirmationHandler? = null
    ): PersistentExecutionResult {
        if (!runner.hasVerifiedCheckpoint(script)) {
            return PersistentExecutionResult.Rejected(PersistentCommandFailure.TRANSITION_DENIED)
        }
        val resumed = coordinator.transition(
            script.id,
            PersistentTaskState.RUNNING,
            PersistentTransitionContext(
                nowEpochMs = nowEpochMs,
                durableCheckpointVerified = true,
                explicitUserResume = true
            )
        )
        if (resumed !is PersistentCommandResult.Applied) {
            return PersistentExecutionResult.Rejected((resumed as PersistentCommandResult.Rejected).reason)
        }
        return execute(script, resume = true, confirmationHandler = confirmationHandler)
    }


    /** Approve only the exact persisted pending confirmation and resume its verified checkpoint. */
    suspend fun approve(script: ScriptDefinition, confirmationId: String): PersistentExecutionResult {
        val current = (coordinator.list() as? PersistentTaskStoreResult.Success)
            ?.tasks?.firstOrNull { it.taskId == script.id }
            ?: return PersistentExecutionResult.Rejected(PersistentCommandFailure.NOT_FOUND)
        if (current.state != PersistentTaskState.WAITING_APPROVAL || current.pendingApprovalId != confirmationId ||
            !runner.hasVerifiedCheckpoint(script) || findPendingApproval(script.id)?.id != confirmationId
        ) return PersistentExecutionResult.Rejected(PersistentCommandFailure.TRANSITION_DENIED)
        val runningState = coordinator.transition(
            script.id, PersistentTaskState.RUNNING,
            PersistentTransitionContext(
                nowEpochMs = System.currentTimeMillis(), durableCheckpointVerified = true,
                explicitUserResume = true, approvedConfirmationId = confirmationId
            ), nextCompletedSteps = current.completedSteps
        )
        if (runningState !is PersistentCommandResult.Applied) {
            return PersistentExecutionResult.Rejected((runningState as PersistentCommandResult.Rejected).reason)
        }
        return try {
            val result = runner.approvePending(script)
            finishResult(script, result)
        } catch (cancelled: CancellationException) {
            runner.cancel(script.id)
            val transitioned = coordinator.transition(
                script.id, PersistentTaskState.RECOVERY_REQUIRED,
                PersistentTransitionContext(System.currentTimeMillis()),
                nextCompletedSteps = latestCompletedSteps(script.id)
            )
            if (transitioned is PersistentCommandResult.Applied) throw cancelled
            PersistentExecutionResult.Rejected((transitioned as PersistentCommandResult.Rejected).reason)
        } catch (_: Exception) {
            markFailed(script.id)
        }
    }

    /** Rejects the exact pending action; the task becomes terminal only if the runner accepts the decision. */
    fun reject(script: ScriptDefinition, confirmationId: String): PersistentExecutionResult {
        val current = (coordinator.list() as? PersistentTaskStoreResult.Success)
            ?.tasks?.firstOrNull { it.taskId == script.id }
            ?: return PersistentExecutionResult.Rejected(PersistentCommandFailure.NOT_FOUND)
        if (current.state != PersistentTaskState.WAITING_APPROVAL || current.pendingApprovalId != confirmationId ||
            findPendingApproval(script.id)?.id != confirmationId
        ) return PersistentExecutionResult.Rejected(PersistentCommandFailure.TRANSITION_DENIED)
        if (!runner.rejectPending(script)) return PersistentExecutionResult.Rejected(PersistentCommandFailure.TRANSITION_DENIED)
        val stopped = coordinator.transition(
            script.id, PersistentTaskState.STOPPED, PersistentTransitionContext(System.currentTimeMillis()),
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


    /** Pause is a cancellation request, not a promise: only a verified boundary becomes PAUSED. */
    fun requestPause(taskId: String): Boolean {
        if (!runner.isRunning(taskId)) return false
        val requested = coordinator.transition(
            taskId, PersistentTaskState.PAUSE_REQUESTED,
            PersistentTransitionContext(System.currentTimeMillis())
        )
        if (requested !is PersistentCommandResult.Applied) return false
        pauseRequested.add(taskId)
        runner.cancel(taskId)
        return true
    }

    /** Requests cancellation; terminal STOPPED is recorded only after the runner confirms it. */
    fun requestStop(taskId: String): Boolean {
        if (!runner.isRunning(taskId)) return false
        stopRequested.add(taskId)
        runner.cancel(taskId)
        return true
    }

    private suspend fun execute(
        script: ScriptDefinition,
        resume: Boolean,
        confirmationHandler: UserConfirmationHandler?
    ): PersistentExecutionResult {
        return try {
            val result = runner.run(script, resume = resume, confirmationHandler = confirmationHandler)
            finishResult(script, result)
        } catch (cancelled: CancellationException) {
            runner.cancel(script.id)
            val target = persistentCancellationTarget(
                stopRequested = stopRequested.remove(script.id),
                pauseRequested = pauseRequested.remove(script.id),
                verifiedCheckpoint = runner.hasVerifiedCheckpoint(script)
            )
            val transitioned = coordinator.transition(
                script.id, target, PersistentTransitionContext(System.currentTimeMillis()),
                nextCompletedSteps = latestCompletedSteps(script.id)
            )
            if (transitioned is PersistentCommandResult.Applied) throw cancelled
            PersistentExecutionResult.Rejected((transitioned as PersistentCommandResult.Rejected).reason)
        } catch (_: Exception) {
            val transitioned = coordinator.transition(
                script.id, PersistentTaskState.FAILED, PersistentTransitionContext(System.currentTimeMillis()),
                nextCompletedSteps = latestCompletedSteps(script.id)
            )
            if (transitioned is PersistentCommandResult.Applied) {
                PersistentExecutionResult.Finished(ScriptStatus.FAILED, transitioned.snapshot)
            } else {
                PersistentExecutionResult.Rejected((transitioned as PersistentCommandResult.Rejected).reason)
            }
        }
    }


    private fun finishResult(script: ScriptDefinition, result: com.minis.aiautomationhub.script.ExecutionResult): PersistentExecutionResult {
        val target = when (result.status) {
            ScriptStatus.COMPLETED -> PersistentTaskState.COMPLETED
            ScriptStatus.CANCELLED -> persistentCancellationTarget(
                stopRequested = stopRequested.remove(script.id),
                pauseRequested = pauseRequested.remove(script.id),
                verifiedCheckpoint = runner.hasVerifiedCheckpoint(script)
            )
            ScriptStatus.WAITING_CONFIRMATION -> PersistentTaskState.WAITING_APPROVAL
            ScriptStatus.FAILED -> when (result.error) {
                // A failed checkpoint write or ambiguous in-flight step cannot prove the
                // task is safely terminal; require explicit recovery and never auto-replay.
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
            else -> PersistentTaskState.FAILED
        }
        val approvalId = if (result.status == ScriptStatus.WAITING_CONFIRMATION) findPendingApproval(script.id)?.id else null
        if (result.status == ScriptStatus.WAITING_CONFIRMATION && approvalId == null) return markFailed(script.id)
        val transitioned = coordinator.transition(
            script.id, target, PersistentTransitionContext(System.currentTimeMillis()),
            nextCompletedSteps = latestCompletedSteps(script.id), nextApprovalId = approvalId
        )
        return if (transitioned is PersistentCommandResult.Applied) {
            PersistentExecutionResult.Finished(result.status, transitioned.snapshot)
        } else PersistentExecutionResult.Rejected((transitioned as PersistentCommandResult.Rejected).reason)
    }

    private fun latestCompletedSteps(taskId: String): Int =
        (coordinator.list() as? PersistentTaskStoreResult.Success)
            ?.tasks?.firstOrNull { it.taskId == taskId }?.completedSteps ?: 0
}

/** Checkpoint metadata failures are fail-closed, before execution advances to another step. */
class PersistentProgressPersistenceException : Exception("PERSISTENT_PROGRESS_PERSISTENCE_FAILED")
