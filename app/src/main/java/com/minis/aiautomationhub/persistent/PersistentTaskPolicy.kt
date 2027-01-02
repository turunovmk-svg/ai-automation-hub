package com.minis.aiautomationhub.persistent

/**
 * Durable task lifecycle contract for Persistent Mode.
 *
 * This policy deliberately does not start or resume work. Callers must first persist the
 * new state, then invoke the runner, and must never infer a valid checkpoint from UI state.
 */
enum class PersistentTaskState {
    IDLE,
    RUNNING,
    PAUSE_REQUESTED,
    PAUSED,
    WAITING_APPROVAL,
    RECOVERY_REQUIRED,
    COMPLETED,
    FAILED,
    STOPPED
}

data class PersistentTaskLimits(
    val maxSteps: Int,
    val deadlineAtEpochMs: Long,
    val maxConsecutiveFailures: Int = 3
) {
    fun isValid(nowEpochMs: Long): Boolean =
        maxSteps in 1..10_000 &&
            deadlineAtEpochMs > nowEpochMs &&
            maxConsecutiveFailures in 0..20
}

data class PersistentTaskSnapshot(
    val taskId: String,
    val state: PersistentTaskState,
    val revision: Long,
    val completedSteps: Int,
    val limits: PersistentTaskLimits,
    val updatedAtEpochMs: Long,
    val pendingApprovalId: String? = null,
    val scriptId: String? = null
) {
    /** Legacy records used the script ID as taskId; keep those records readable. */
    val sourceScriptId: String
        get() = scriptId?.takeIf { it.isNotBlank() } ?: taskId

    fun isStructurallyValid(): Boolean =
        taskId.isNotBlank() &&
            scriptId?.isNotBlank() != false &&
            revision >= 0 &&
            completedSteps >= 0 &&
            limits.maxSteps in 1..10_000 &&
            limits.deadlineAtEpochMs > 0 &&
            limits.maxConsecutiveFailures in 0..20 &&
            updatedAtEpochMs >= 0 &&
            (state == PersistentTaskState.WAITING_APPROVAL) == (pendingApprovalId != null) &&
            pendingApprovalId?.isNotBlank() != false
}

enum class PersistentTransitionDenial {
    INVALID_SNAPSHOT,
    ILLEGAL_TRANSITION,
    CHECKPOINT_REQUIRED,
    EXPLICIT_RESUME_REQUIRED,
    APPROVAL_ID_MISMATCH,
    DEADLINE_EXPIRED,
    STEP_BUDGET_EXHAUSTED
}

data class PersistentTransitionContext(
    val nowEpochMs: Long,
    val durableCheckpointVerified: Boolean = false,
    val explicitUserResume: Boolean = false,
    val approvedConfirmationId: String? = null
)

sealed class PersistentTransitionResult {
    data class Allowed(val next: PersistentTaskSnapshot) : PersistentTransitionResult()
    data class Denied(val reason: PersistentTransitionDenial) : PersistentTransitionResult()
}

private val allowedPersistentTransitions = mapOf(
    PersistentTaskState.IDLE to setOf(PersistentTaskState.RUNNING, PersistentTaskState.STOPPED),
    PersistentTaskState.RUNNING to setOf(
        PersistentTaskState.PAUSE_REQUESTED,
        PersistentTaskState.WAITING_APPROVAL,
        PersistentTaskState.RECOVERY_REQUIRED,
        PersistentTaskState.COMPLETED,
        PersistentTaskState.FAILED,
        PersistentTaskState.STOPPED
    ),
    // A pause request can race with the runner finishing its final step. If execution
    // already returned COMPLETED, preserve that truthful terminal result instead of
    // leaving the durable record stuck in PAUSE_REQUESTED.
    PersistentTaskState.PAUSE_REQUESTED to setOf(
        PersistentTaskState.PAUSED,
        PersistentTaskState.RECOVERY_REQUIRED,
        PersistentTaskState.COMPLETED,
        PersistentTaskState.FAILED,
        PersistentTaskState.STOPPED
    ),
    PersistentTaskState.PAUSED to setOf(PersistentTaskState.RUNNING, PersistentTaskState.RECOVERY_REQUIRED, PersistentTaskState.FAILED, PersistentTaskState.STOPPED),
    PersistentTaskState.WAITING_APPROVAL to setOf(
        PersistentTaskState.RUNNING,
        PersistentTaskState.PAUSED,
        PersistentTaskState.RECOVERY_REQUIRED,
        PersistentTaskState.FAILED,
        PersistentTaskState.STOPPED
    ),
    PersistentTaskState.RECOVERY_REQUIRED to setOf(PersistentTaskState.RUNNING, PersistentTaskState.STOPPED),
    PersistentTaskState.COMPLETED to emptySet(),
    PersistentTaskState.FAILED to emptySet(),
    PersistentTaskState.STOPPED to emptySet()
)

/**
 * Validate a transition before the caller commits it to durable storage.
 * Resume/recovery are explicit user actions and require a verified checkpoint.
 */
fun transitionPersistentTask(
    current: PersistentTaskSnapshot,
    target: PersistentTaskState,
    context: PersistentTransitionContext,
    nextCompletedSteps: Int = current.completedSteps,
    nextApprovalId: String? = if (target == PersistentTaskState.WAITING_APPROVAL) current.pendingApprovalId else null
): PersistentTransitionResult {
    fun deny(reason: PersistentTransitionDenial) =
        PersistentTransitionResult.Denied(reason)

    if (!current.isStructurallyValid()) return deny(PersistentTransitionDenial.INVALID_SNAPSHOT)
    if (context.nowEpochMs < current.updatedAtEpochMs || context.nowEpochMs < 0 || current.revision == Long.MAX_VALUE) {
        return deny(PersistentTransitionDenial.INVALID_SNAPSHOT)
    }
    if (target !in allowedPersistentTransitions.getValue(current.state)) {
        return deny(PersistentTransitionDenial.ILLEGAL_TRANSITION)
    }
    if (context.nowEpochMs >= current.limits.deadlineAtEpochMs &&
        target !in setOf(PersistentTaskState.FAILED, PersistentTaskState.STOPPED)
    ) {
        return deny(PersistentTransitionDenial.DEADLINE_EXPIRED)
    }
    if (nextCompletedSteps !in 0..current.limits.maxSteps ||
        (target == PersistentTaskState.RUNNING && nextCompletedSteps >= current.limits.maxSteps)
    ) {
        return deny(PersistentTransitionDenial.STEP_BUDGET_EXHAUSTED)
    }
    if (target == PersistentTaskState.PAUSED &&
        current.state in setOf(PersistentTaskState.PAUSE_REQUESTED, PersistentTaskState.WAITING_APPROVAL) &&
        !context.durableCheckpointVerified
    ) return deny(PersistentTransitionDenial.CHECKPOINT_REQUIRED)
    if (target == PersistentTaskState.RUNNING &&
        current.state in setOf(PersistentTaskState.PAUSED, PersistentTaskState.WAITING_APPROVAL, PersistentTaskState.RECOVERY_REQUIRED)
    ) {
        if (!context.explicitUserResume) return deny(PersistentTransitionDenial.EXPLICIT_RESUME_REQUIRED)
        if (!context.durableCheckpointVerified) return deny(PersistentTransitionDenial.CHECKPOINT_REQUIRED)
    }
    if (current.state == PersistentTaskState.WAITING_APPROVAL && target == PersistentTaskState.RUNNING) {
        if (current.pendingApprovalId == null ||
            current.pendingApprovalId != context.approvedConfirmationId
        ) return deny(PersistentTransitionDenial.APPROVAL_ID_MISMATCH)
    }
    if (target == PersistentTaskState.WAITING_APPROVAL &&
        (nextApprovalId.isNullOrBlank() || current.pendingApprovalId != null)
    ) {
        return deny(PersistentTransitionDenial.INVALID_SNAPSHOT)
    }

    val next = current.copy(
        state = target,
        revision = current.revision + 1,
        completedSteps = nextCompletedSteps,
        updatedAtEpochMs = context.nowEpochMs,
        pendingApprovalId = nextApprovalId
    )
    if (!next.isStructurallyValid()) return deny(PersistentTransitionDenial.INVALID_SNAPSHOT)
    return PersistentTransitionResult.Allowed(next)
}


/**
 * Resolve runner cancellation without overstating what was durably achieved.
 * Stop wins over pause; pause is safe only at a verified checkpoint; every other
 * cancellation is ambiguous and must require explicit recovery.
 */
internal fun persistentCancellationTarget(
    stopRequested: Boolean,
    pauseRequested: Boolean,
    verifiedCheckpoint: Boolean
): PersistentTaskState = when {
    stopRequested -> PersistentTaskState.STOPPED
    pauseRequested && verifiedCheckpoint -> PersistentTaskState.PAUSED
    else -> PersistentTaskState.RECOVERY_REQUIRED
}


/** Keep the stop control available while a requested pause is waiting for runner cancellation. */
internal fun persistentTaskShowsLiveControls(state: PersistentTaskState): Boolean =
    state == PersistentTaskState.RUNNING || state == PersistentTaskState.PAUSE_REQUESTED
