package com.minis.aiautomationhub.script

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ShiftPlanValidationTest {

    private fun validPlan() = ShiftPlan(
        id = "shift-1",
        scriptId = "workflow-1",
        targetStepId = "step-1",
        expectedScriptVersion = 2,
        expectedWorkflowFingerprint = "a".repeat(64),
        replacementStepJson = """{"type":"Log","id":"step-1","message":"updated"}""",
        scheduledAtEpochMillis = 2_000_000L,
        createdAtEpochMillis = 1_000_000L
    )

    @Test
    fun `accepts a valid scheduled plan`() {
        assertNull(validPlan().validate(now = 1_500_000L))
    }

    @Test
    fun `rejects malformed fingerprint`() {
        assertEquals("INVALID_FINGERPRINT", validPlan().copy(
            expectedWorkflowFingerprint = "not-a-hash"
        ).validate(now = 1_500_000L))
    }

    @Test
    fun `rejects unsafe identifiers`() {
        assertEquals("INVALID_ID", validPlan().copy(scriptId = "../workflow").validate(now = 1_500_000L))
    }

    @Test
    fun `rejects oversized or blank replacement payload`() {
        assertEquals("INVALID_REPLACEMENT", validPlan().copy(replacementStepJson = " ").validate(now = 1_500_000L))
        assertEquals("INVALID_REPLACEMENT", validPlan().copy(replacementStepJson = "x".repeat(256_001)).validate(now = 1_500_000L))
    }

    @Test
    fun `applied plans require a completion timestamp`() {
        assertEquals("MISSING_APPLIED_TIME", validPlan().copy(status = ShiftStatus.APPLIED).validate(now = 1_500_000L))
    }

    @Test
    fun `terminal timestamp is forbidden for non applied plans`() {
        assertEquals("UNEXPECTED_APPLIED_TIME", validPlan().copy(appliedAtEpochMillis = 1_200_000L).validate(now = 1_500_000L))
    }
}
