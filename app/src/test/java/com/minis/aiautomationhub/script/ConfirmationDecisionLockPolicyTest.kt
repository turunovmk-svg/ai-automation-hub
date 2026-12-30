package com.minis.aiautomationhub.script

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.assertFalse
import org.junit.Test
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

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

    @Test
    fun `only one concurrent caller can reserve the same workflow slot`() {
        val running = ConcurrentHashMap<String, AtomicBoolean>()
        val contenders = 32
        val ready = CountDownLatch(contenders)
        val start = CountDownLatch(1)
        val finished = CountDownLatch(contenders)
        val winners = AtomicInteger(0)
        val pool = Executors.newFixedThreadPool(contenders)
        try {
            repeat(contenders) {
                pool.execute {
                    val reservation = AtomicBoolean(false)
                    ready.countDown()
                    try {
                        if (start.await(5, TimeUnit.SECONDS) &&
                            reserveExecutionSlot(running, "workflow-race", reservation) != null
                        ) {
                            winners.incrementAndGet()
                        }
                    } catch (_: InterruptedException) {
                        Thread.currentThread().interrupt()
                    } finally {
                        finished.countDown()
                    }
                }
            }
            assertTrue("workers did not become ready", ready.await(5, TimeUnit.SECONDS))
            start.countDown()
            assertTrue("workers did not finish", finished.await(5, TimeUnit.SECONDS))
            assertEquals(1, winners.get())
            assertTrue(running.containsKey("workflow-race"))
        } finally {
            pool.shutdownNow()
        }
    }

    @Test
    fun `execution slots are independent for different workflow IDs`() {
        val running = ConcurrentHashMap<String, AtomicBoolean>()
        val first = AtomicBoolean(false)
        val second = AtomicBoolean(false)
        assertTrue(reserveExecutionSlot(running, "workflow-a", first) === first)
        assertTrue(reserveExecutionSlot(running, "workflow-b", second) === second)
        assertEquals(2, running.size)
    }


    @Test
    fun `approval can only consume a checkpoint for the exact approved step after restart`() {
        assertTrue(canConsumePendingConfirmation(true, "step-7", "step-7"))
        assertFalse(canConsumePendingConfirmation(false, "step-7", "step-7"))
        assertFalse(canConsumePendingConfirmation(true, "step-7", "step-8"))
        assertFalse(canConsumePendingConfirmation(true, null, "step-7"))
        assertFalse(canConsumePendingConfirmation(true, "step-7", null))
    }

    @Test
    fun `concurrent approve reject and reset decisions have one winner`() {
        val locks = Array(CONFIRMATION_DECISION_STRIPE_COUNT) { Any() }
        val decisions = listOf("approve", "reject", "reset")
        val ready = CountDownLatch(decisions.size)
        val start = CountDownLatch(1)
        val finished = CountDownLatch(decisions.size)
        val state = java.util.concurrent.atomic.AtomicReference("pending")
        val winners = AtomicInteger(0)
        val pool = Executors.newFixedThreadPool(decisions.size)
        try {
            decisions.forEach { decision ->
                pool.execute {
                    ready.countDown()
                    try {
                        if (start.await(5, TimeUnit.SECONDS)) {
                            withConfirmationDecisionLock("workflow-race", locks) {
                                if (state.compareAndSet("pending", decision)) winners.incrementAndGet()
                            }
                        }
                    } catch (_: InterruptedException) {
                        Thread.currentThread().interrupt()
                    } finally {
                        finished.countDown()
                    }
                }
            }
            assertTrue("workers did not become ready", ready.await(5, TimeUnit.SECONDS))
            start.countDown()
            assertTrue("workers did not finish", finished.await(5, TimeUnit.SECONDS))
            assertEquals(1, winners.get())
            assertTrue(state.get() in decisions)
        } finally {
            pool.shutdownNow()
        }
    }

    @Test
    fun `empty decision lock array is rejected rather than bypassing synchronization`() {
        var rejected = false
        try {
            withConfirmationDecisionLock("workflow-1", emptyArray()) { Unit }
        } catch (_: IllegalArgumentException) {
            rejected = true
        }
        assertTrue(rejected)
    }

    @Test
    fun `consumed approval is restored if execution never starts`() {
        assertTrue(shouldRestoreConsumedConfirmation(executionStarted = false))
    }

    @Test
    fun `consumed approval is not restored after engine execution begins`() {
        assertFalse(shouldRestoreConsumedConfirmation(executionStarted = true))
    }

}
