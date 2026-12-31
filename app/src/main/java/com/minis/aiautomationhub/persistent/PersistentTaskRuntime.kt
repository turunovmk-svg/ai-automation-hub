package com.minis.aiautomationhub.persistent

import android.content.Context
import com.minis.aiautomationhub.script.ScriptDefinition
import com.minis.aiautomationhub.script.ScriptRunner
import com.minis.aiautomationhub.script.ScriptStatus
import com.minis.aiautomationhub.script.UserConfirmationHandler
import kotlinx.coroutines.CancellationException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean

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
class PersistentTaskRuntime(
    context: Context,
    private val coordinator: PersistentTaskCoordinator = PersistentTaskCoordinator.from(context.applicationContext)
) {
    private val stopRequested = ConcurrentHashMap.newKeySet<String>()
    private val runner = ScriptRunner(context.applicationContext) { scriptId, completed ->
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
            val target = when (result.status) {
                ScriptStatus.COMPLETED -> PersistentTaskState.COMPLETED
                ScriptStatus.CANCELLED -> if (stopRequested.remove(script.id)) PersistentTaskState.STOPPED else PersistentTaskState.RECOVERY_REQUIRED
                ScriptStatus.WAITING_CONFIRMATION -> PersistentTaskState.RECOVERY_REQUIRED
                ScriptStatus.FAILED -> PersistentTaskState.FAILED
                else -> PersistentTaskState.FAILED
            }
            val transitioned = coordinator.transition(
                script.id, target,
                PersistentTransitionContext(System.currentTimeMillis()),
                nextCompletedSteps = latestCompletedSteps(script.id)
            )
            if (transitioned is PersistentCommandResult.Applied) {
                PersistentExecutionResult.Finished(result.status, transitioned.snapshot)
            } else {
                PersistentExecutionResult.Rejected((transitioned as PersistentCommandResult.Rejected).reason)
            }
        } catch (cancelled: CancellationException) {
            runner.cancel(script.id)
            val target = if (stopRequested.remove(script.id)) PersistentTaskState.STOPPED else PersistentTaskState.RECOVERY_REQUIRED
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

    private fun latestCompletedSteps(taskId: String): Int =
        (coordinator.list() as? PersistentTaskStoreResult.Success)
            ?.tasks?.firstOrNull { it.taskId == taskId }?.completedSteps ?: 0
}

/** Checkpoint metadata failures are fail-closed, before execution advances to another step. */
class PersistentProgressPersistenceException : Exception("PERSISTENT_PROGRESS_PERSISTENCE_FAILED")
