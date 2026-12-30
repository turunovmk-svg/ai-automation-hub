package com.minis.aiautomationhub.script

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.assertFalse
import org.junit.Test

class ConfirmationDecisionLockPolicyTest {
    @Test
    fun `checkpoint reset is blocked while an unresolved approval exists`() {
        assertFalse(shouldAllowCheckpointReset(hasPendingConfirmation = true))
    }

    @Test
    fun `checkpoint reset is allowed when no unresolved approval exists`() {
        assertTrue(shouldAllowCheckpointReset(hasPendingConfirmation = false))
    }

    @Test
    fun `stripe assignment is deterministic for a workflow ID`() {
        assertEquals(
            confirmationDecisionStripeIndex("workflow-42"),
            confirmationDecisionStripeIndex("workflow-42")
        )
    }

    @Test
    fun `stripe assignment always stays within the fixed lock array`() {
        repeat(10_000) { index ->
            val stripe = confirmationDecisionStripeIndex("workflow-$index")
            assertTrue(stripe >= 0)
            assertTrue(stripe < CONFIRMATION_DECISION_STRIPE_COUNT)
        }
    }

    @Test
    fun `minimum integer hash does not overflow into a negative stripe`() {
        // Java/Kotlin String.hashCode() for this value is Int.MIN_VALUE.
        assertEquals(Int.MIN_VALUE, "polygenelubricants".hashCode())
        assertEquals(0, confirmationDecisionStripeIndex("polygenelubricants"))
    }

    @Test(expected = IllegalArgumentException::class)
    fun `stripe count must be positive`() {
        confirmationDecisionStripeIndex("workflow-1", stripeCount = 0)
    }
}
