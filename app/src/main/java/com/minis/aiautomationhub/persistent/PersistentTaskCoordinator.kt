package com.minis.aiautomationhub.persistent

import android.content.Context

enum class PersistentCommandFailure {
    INVALID_LIMITS,
    NOT_FOUND,
    STORE_FAILURE,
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

    fun create(taskId: String, limits: PersistentTaskLimits, nowEpochMs: Long): PersistentCommandResult {
        if (taskId.isBlank() || !limits.isValid(nowEpochMs)) {
            return PersistentCommandResult.Rejected(PersistentCommandFailure.INVALID_LIMITS)
        }
        val initial = PersistentTaskSnapshot(
            taskId = taskId,
            state = PersistentTaskState.IDLE,
            revision = 0,
            completedSteps = 0,
            limits = limits,
            updatedAtEpochMs = nowEpochMs
        )
        return when (val result = repository.save(initial)) {
            is PersistentTaskWriteResult.Saved -> PersistentCommandResult.Applied(result.snapshot)
            is PersistentTaskWriteResult.Failure -> PersistentCommandResult.Rejected(
                reason = PersistentCommandFailure.STORE_FAILURE,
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

    fun list(): PersistentTaskStoreResult = repository.list()
}
