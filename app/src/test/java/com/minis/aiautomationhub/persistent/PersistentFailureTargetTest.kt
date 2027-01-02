package com.minis.aiautomationhub.persistent

import org.junit.Assert.assertEquals
import org.junit.Test

class PersistentFailureTargetTest {
    @Test
    fun ambiguousExecutionFailuresRequireRecoveryInsteadOfBlindReplay() {
        val ambiguous = listOf(
            "CHECKPOINT_PERSISTENCE_FAILED",
            "PERSISTENT_PROGRESS_PERSISTENCE_FAILED",
            "AMBIGUOUS_IN_FLIGHT_STEP",
            "UNSAFE_CONDITIONAL_GRAPH_RESUME",
            "UNSAFE_CONTROL_FLOW_RESUME",
            "INVALID_RESUME_CHECKPOINT",
            "RESUME_CHECKPOINT_MISSING_OR_INVALID",
            "CHECKPOINT_REQUIRES_EXPLICIT_RESUME",
            "UNEXPECTED_STEP_ERROR"
        )
        ambiguous.forEach { error ->
            assertEquals(error, PersistentTaskState.RECOVERY_REQUIRED, persistentFailureTarget(error))
        }
    }

    @Test
    fun knownOrdinaryFailureIsTerminalButUnknownErrorDoesNotMasqueradeAsRecovery() {
        assertEquals(PersistentTaskState.FAILED, persistentFailureTarget("VALIDATION_FAILED"))
        assertEquals(PersistentTaskState.FAILED, persistentFailureTarget(null))
    }
}
