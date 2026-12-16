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
        originalStepJson = """{"type":"Log","id":"step-1","message":"original"}""",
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
    fun `rejects invalid time zone identifiers`() {
        assertEquals("INVALID_TIME_ZONE", validPlan().copy(timeZoneId = "Mars/Olympus").validate(now = 1_500_000L))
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
    fun `undo requires an original step snapshot`() {
        assertEquals("INVALID_ORIGINAL_STEP", validPlan().copy(originalStepJson = "").validate(now = 1_500_000L))
    }

    @Test
    fun `applied plans require a completion timestamp`() {
        assertEquals("MISSING_APPLIED_TIME", validPlan().copy(status = ShiftStatus.APPLIED).validate(now = 1_500_000L))
    }

    @Test
    fun `applied plans require a valid post-apply fingerprint`() {
        assertEquals("MISSING_APPLIED_FINGERPRINT", validPlan().copy(
            status = ShiftStatus.APPLIED,
            appliedAtEpochMillis = 1_600_000L
        ).validate(now = 1_500_000L))
    }

    @Test
    fun `terminal timestamp is forbidden for non applied plans`() {
        assertEquals("UNEXPECTED_APPLIED_TIME", validPlan().copy(appliedAtEpochMillis = 1_200_000L).validate(now = 1_500_000L))
    }

    @Test
    fun `only scheduled plans can be claimed and applying plans can finish once`() {
        assertEquals(true, ShiftStatus.SCHEDULED.canTransitionTo(ShiftStatus.APPLYING))
        assertEquals(true, ShiftStatus.APPLYING.canTransitionTo(ShiftStatus.APPLIED))
        assertEquals(true, ShiftStatus.APPLYING.canTransitionTo(ShiftStatus.CONFLICT))
        assertEquals(true, ShiftStatus.APPLIED.canTransitionTo(ShiftStatus.UNDONE))
        assertEquals(false, ShiftStatus.UNDONE.canTransitionTo(ShiftStatus.APPLIED))
        assertEquals(false, ShiftStatus.APPLIED.canTransitionTo(ShiftStatus.FAILED))
        assertEquals(false, ShiftStatus.CANCELLED.canTransitionTo(ShiftStatus.SCHEDULED))
        assertEquals(false, ShiftStatus.FAILED.canTransitionTo(ShiftStatus.APPLYING))
    }

    @Test
    fun `future schedule predicate rejects already due plans`() {
        val plan = validPlan().copy(scheduledAtEpochMillis = 1_400_000L, createdAtEpochMillis = 1_000_000L)
        assertEquals(null, plan.validate(now = 1_500_000L))
        assertEquals(false, isFutureShiftSchedule(plan.scheduledAtEpochMillis, 1_500_000L))
        assertEquals(true, isFutureShiftSchedule(1_600_000L, 1_500_000L))
        assertEquals(false, isFutureShiftSchedule(1_500_000L, 1_500_000L))
        assertEquals(false, isFutureShiftSchedule(1_600_000L, 0L))
    }
    @Test
    fun `applied marker is not trusted after workflow changed`() {
        val plan = validPlan().copy(status = ShiftStatus.APPLYING)
        val applied = ScriptDefinition(
            id = plan.scriptId,
            name = "workflow",
            version = plan.expectedScriptVersion + 1,
            steps = listOf(ScriptStep.Log("updated", id = plan.targetStepId))
        )
        assertEquals(true, matchesAppliedShift(plan, applied))
        assertEquals(false, matchesAppliedShift(plan, applied.copy(version = applied.version + 1)))
        assertEquals(false, matchesAppliedShift(
            plan,
            applied.copy(steps = listOf(ScriptStep.Log("changed again", id = plan.targetStepId)))
        ))
        assertEquals(false, matchesAppliedShift(
            plan,
            applied.copy(steps = listOf(ScriptStep.Log("updated", id = "other-step")))
        ))
    }

}
