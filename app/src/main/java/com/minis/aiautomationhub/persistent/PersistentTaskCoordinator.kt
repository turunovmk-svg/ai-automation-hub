package com.minis.aiautomationhub.persistent

import android.content.Context

enum class PersistentCommandFailure {
    INVALID_LIMITS,
    ALREADY_EXISTS,
    NOT_FOUND,
    STORE_FAILURE,
    EXECUTION_SERVICE_UNAVAILABLE,
    TRANSITION_DENIED,
    REVISION_CONFLICT
}

sealed class PersistentCommandResult {
    data class Applied(val snapshot: PersistentTaskSnapshot) : PersistentCommandResult()
    data class Rejected(
        val reason: PersistentCommandFailure,
        val transitionDenial: PersistentTransitionDenial? = null,
        val storeFailure: PersistentStoreFailure? = null
    ) : PersistentCommandResult()
}

/**
 * Coordinates policy validation and encrypted persistence. Callers must only start external
 * work after Applied(RUNNING) has been durably returned, and must not resume execution from
 * UI state alone. This coordinator deliberately does not launch side effects itself.
 */
class PersistentTaskCoordinator(private val repository: PersistentTaskRepository) {
    companion object {
        fun from(context: Context) = PersistentTaskCoordinator(PersistentTaskRepository.from(context))
    }

    fun create(
        taskId: String,
        limits: PersistentTaskLimits,
        nowEpochMs: Long,
        scriptId: String? = null
    ): PersistentCommandResult {
        if (taskId.isBlank() || !limits.isValid(nowEpochMs)) {
            return PersistentCommandResult.Rejected(PersistentCommandFailure.INVALID_LIMITS)
        }
        val initial = PersistentTaskSnapshot(
            taskId = taskId,
            state = PersistentTaskState.IDLE,
            revision = 0,
            completedSteps = 0,
            limits = limits,
            updatedAtEpochMs = nowEpochMs,
            scriptId = scriptId
        )
        return when (val result = repository.save(initial)) {
            is PersistentTaskWriteResult.Saved -> PersistentCommandResult.Applied(result.snapshot)
            is PersistentTaskWriteResult.Failure -> PersistentCommandResult.Rejected(
                reason = if (result.reason == PersistentStoreFailure.ALREADY_EXISTS) {
                    PersistentCommandFailure.ALREADY_EXISTS
                } else {
                    PersistentCommandFailure.STORE_FAILURE
                },
                storeFailure = result.reason
            )
        }
    }

    fun transition(
        taskId: String,
        target: PersistentTaskState,
        context: PersistentTransitionContext,
        nextCompletedSteps: Int? = null,
        nextApprovalId: String? = if (target == PersistentTaskState.WAITING_APPROVAL) null else null
    ): PersistentCommandResult {
        val current = when (val result = repository.get(taskId)) {
            is PersistentTaskWriteResult.Saved -> result.snapshot
            is PersistentTaskWriteResult.Failure -> {
                val reason = if (result.reason == PersistentStoreFailure.NOT_FOUND) {
                    PersistentCommandFailure.NOT_FOUND
                } else {
                    PersistentCommandFailure.STORE_FAILURE
                }
                return PersistentCommandResult.Rejected(reason, storeFailure = result.reason)
            }
        }
        val transition = transitionPersistentTask(
            current = current,
            target = target,
            context = context,
            nextCompletedSteps = nextCompletedSteps ?: current.completedSteps,
            nextApprovalId = nextApprovalId
        )
        if (transition is PersistentTransitionResult.Denied) {
            return PersistentCommandResult.Rejected(
                PersistentCommandFailure.TRANSITION_DENIED,
                transitionDenial = transition.reason
            )
        }
        val next = (transition as PersistentTransitionResult.Allowed).next
        return when (val saved = repository.save(next, expectedRevision = current.revision)) {
            is PersistentTaskWriteResult.Saved -> PersistentCommandResult.Applied(saved.snapshot)
            is PersistentTaskWriteResult.Failure -> PersistentCommandResult.Rejected(
                reason = if (saved.reason == PersistentStoreFailure.REVISION_CONFLICT) {
                    PersistentCommandFailure.REVISION_CONFLICT
                } else {
                    PersistentCommandFailure.STORE_FAILURE
                },
                storeFailure = saved.reason
            )
        }
    }


    /** Persist runner progress without changing lifecycle state; stale writes are rejected. */
    fun recordProgress(taskId: String, completedSteps: Int, nowEpochMs: Long): PersistentCommandResult {
        val current = when (val result = repository.get(taskId)) {
            is PersistentTaskWriteResult.Saved -> result.snapshot
            is PersistentTaskWriteResult.Failure -> return PersistentCommandResult.Rejected(
                if (result.reason == PersistentStoreFailure.NOT_FOUND) PersistentCommandFailure.NOT_FOUND
                else PersistentCommandFailure.STORE_FAILURE,
                storeFailure = result.reason
            )
        }
        if (current.state !in setOf(PersistentTaskState.RUNNING, PersistentTaskState.PAUSE_REQUESTED) ||
            completedSteps < current.completedSteps || completedSteps > current.limits.maxSteps ||
            nowEpochMs < current.updatedAtEpochMs || nowEpochMs >= current.limits.deadlineAtEpochMs ||
            current.revision == Long.MAX_VALUE
        ) return PersistentCommandResult.Rejected(PersistentCommandFailure.TRANSITION_DENIED)
        if (completedSteps == current.completedSteps) return PersistentCommandResult.Applied(current)
        val next = current.copy(
            revision = current.revision + 1,
            completedSteps = completedSteps,
            updatedAtEpochMs = nowEpochMs
        )
        return when (val saved = repository.save(next, expectedRevision = current.revision)) {
            is PersistentTaskWriteResult.Saved -> PersistentCommandResult.Applied(saved.snapshot)
            is PersistentTaskWriteResult.Failure -> PersistentCommandResult.Rejected(
                if (saved.reason == PersistentStoreFailure.REVISION_CONFLICT) PersistentCommandFailure.REVISION_CONFLICT
                else PersistentCommandFailure.STORE_FAILURE,
                storeFailure = saved.reason
            )
        }
    }

    /**
     * Called once when a new app process starts. Metadata that says work was active in a prior
     * process is never treated as proof that it is still running. Without a verified runner
     * checkpoint it moves to RECOVERY_REQUIRED (or FAILED if its deadline expired).
     */
    fun reconcileAfterProcessRestart(nowEpochMs: Long): List<PersistentCommandResult> {
        val stored = repository.list()
        if (stored is PersistentTaskStoreResult.Failure) {
            return listOf(PersistentCommandResult.Rejected(
                reason = PersistentCommandFailure.STORE_FAILURE,
                storeFailure = stored.reason
            ))
        }
        val activeStates = setOf(
            PersistentTaskState.RUNNING,
            PersistentTaskState.PAUSE_REQUESTED,
            PersistentTaskState.PAUSED
        )
        return (stored as PersistentTaskStoreResult.Success).tasks
            .filter {
                it.state in activeStates ||
                    (it.state == PersistentTaskState.WAITING_APPROVAL && nowEpochMs >= it.limits.deadlineAtEpochMs)
            }
            .map { snapshot ->
                val target = if (nowEpochMs >= snapshot.limits.deadlineAtEpochMs) {
                    PersistentTaskState.FAILED
                } else {
                    PersistentTaskState.RECOVERY_REQUIRED
                }
                transition(
                    taskId = snapshot.taskId,
                    target = target,
                    context = PersistentTransitionContext(nowEpochMs = nowEpochMs),
                    nextCompletedSteps = snapshot.completedSteps
                )
            }
    }

    fun list(): PersistentTaskStoreResult = repository.list()
}


/** One reconciliation attempt per process; storage failures remain retryable in this process. */
object PersistentTaskRecoveryBootstrap {
    private val reconciled = java.util.concurrent.atomic.AtomicBoolean(false)

    @Synchronized
    fun reconcile(context: Context): List<PersistentCommandResult> {
        if (reconciled.get()) return emptyList()
        val result = PersistentTaskCoordinator.from(context.applicationContext)
            .reconcileAfterProcessRestart(System.currentTimeMillis())
        val reconciliationFailed = result.any { it is PersistentCommandResult.Rejected }
        if (!reconciliationFailed) reconciled.set(true)
        return result
    }
}
