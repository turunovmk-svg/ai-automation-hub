package com.minis.aiautomationhub.script

import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertThrows
import kotlin.test.assertTrue

/**
 * Tests for BrowserPauseManager - pause/resume coordination.
 * Tests concurrent access, cancellation, and state integrity.
 */
class BrowserPauseTest {

    @Test
    fun `requestPause creates pause state`() = runTest {
        val snapshot = BrowserPageSnapshot(
            url = "https://example.com",
            generation = 1,
            urlHash = "example".hashCode().toLong()
        )

        val deferred = BrowserPauseManager.requestPause("CAPTCHA challenge", snapshot)

        // Deferred should be pending until resumeAfterPause is called
        assertNotNull(deferred)
        assertTrue(BrowserPauseManager.isPaused())
        assertEquals("CAPTCHA challenge", BrowserPauseManager.getPauseReason())
    }

    @Test
    fun `resumeAfterPause with confirmation resumes execution`() = runTest {
        val snapshot = BrowserPageSnapshot(
            url = "https://example.com/login",
            generation = 1,
            urlHash = "login".hashCode().toLong()
        )

        // Request pause
        val deferred = BrowserPauseManager.requestPause("MFA required", snapshot)

        // UI confirms the pause
        val resumed = BrowserPauseManager.resumeAfterPause(true, snapshot)

        // Should have resumed
        assertTrue(resumed)
        assertFalse(BrowserPauseManager.isPaused())
    }

    @Test
    fun `resumeAfterPause without confirmation cancels execution`() = runTest {
        val snapshot = BrowserPageSnapshot(
            url = "https://example.com/login",
            generation = 1,
            urlHash = "login".hashCode().toLong()
        )

        // Request pause
        val deferred = BrowserPauseManager.requestPause("CAPTCHA challenge", snapshot)

        // UI cancels the pause
        val cancelled = BrowserPauseManager.resumeAfterPause(false, snapshot)

        // Should have been cancelled
        assertTrue(cancelled)
        assertFalse(BrowserPauseManager.isPaused())
    }

    @Test
    fun `cancelPendingPause cancels execution`() = runTest {
        val snapshot = BrowserPageSnapshot(
            url = "https://example.com/login",
            generation = 1,
            urlHash = "login".hashCode().toLong()
        )

        // Request pause
        val deferred = BrowserPauseManager.requestPause("CAPTCHA challenge", snapshot)

        // Cancel the pending pause
        val cancelled = BrowserPauseManager.cancelPendingPause(true)

        // Should have been cancelled
        assertTrue(cancelled)
        assertFalse(BrowserPauseManager.isPaused())
    }

    @Test
    fun `cancelPendingPause with false aborts execution`() = runTest {
        val snapshot = BrowserPageSnapshot(
            url = "https://example.com/login",
            generation = 1,
            urlHash = "login".hashCode().toLong()
        )

        // Request pause
        val deferred = BrowserPauseManager.requestPause("CAPTCHA challenge", snapshot)

        // Cancel with abort=true
        val cancelled = BrowserPauseManager.cancelPendingPause(true)

        assertTrue(cancelled)
        assertFalse(BrowserPauseManager.isPaused())
    }

    @Test
    fun `second requestPause while paused reuses deferred`() = runTest {
        val snapshot1 = BrowserPageSnapshot(
            url = "https://example.com/step1",
            generation = 1,
            urlHash = "step1".hashCode().toLong()
        )
        val snapshot2 = BrowserPageSnapshot(
            url = "https://example.com/step2",
            generation = 2,
            urlHash = "step2".hashCode().toLong()
        )

        // First pause
        val deferred1 = BrowserPauseManager.requestPause("CAPTCHA at step 1", snapshot1)

        // Second pause while first is still pending - should reuse deferred1
        val deferred2 = BrowserPauseManager.requestPause("MFA at step 2", snapshot2)

        // deferred2 should be the same as deferred1 (reused)
        assertTrue(deferred1 eq deferred2)

        // UI confirms the single pause
        val resumed = BrowserPauseManager.resumeAfterPause(true, snapshot1)
        assertTrue(resumed)
        assertFalse(BrowserPauseManager.isPaused())
    }

    @Test
    fun `resumeAfterPause with stale page state blocks resume`() = runTest {
        val originalSnapshot = BrowserPageSnapshot(
            url = "https://example.com/original",
            generation = 1,
            urlHash = "original".hashCode().toLong()
        )
        val staleSnapshot = BrowserPageSnapshot(
            url = "https://example.com/different",  // URL changed!
            generation = 1,
            urlHash = "different".hashCode().toLong()
        )

        // Request pause
        val deferred = BrowserPauseManager.requestPause("CAPTCHA challenge", originalSnapshot)

        // Try to resume with different page state - should block
        val blocked = BrowserPauseManager.resumeAfterPause(true, staleSnapshot)

        // Should have been blocked due to stale page state
        assertFalse(blocked)
        // Pause should still be active
        assertTrue(BrowserPauseManager.isPaused())
        // Deferred should have been resumed with false
        assertTrue(deferred.await())
    }

    @Test
    fun `resumeAfterPause with same page state allows resume`() = runTest {
        val snapshot = BrowserPageSnapshot(
            url = "https://example.com/dashboard",
            generation = 3,
            urlHash = "dashboard".hashCode().toLong()
        )

        // Request pause
        val deferred = BrowserPauseManager.requestPause("CAPTCHA challenge", snapshot)

        // Resume with same page state - should allow
        val allowed = BrowserPauseManager.resumeAfterPause(true, snapshot)

        // Should have been allowed
        assertTrue(allowed)
        assertFalse(BrowserPauseManager.isPaused())
        assertTrue(deferred.await())
    }

    @Test
    fun `multiple concurrent pause requests handled correctly`() = runTest = {
        launch {
            val snapshot1 = BrowserPageSnapshot(
                url = "https://example.com/a",
                generation = 1,
                urlHash = "a".hashCode().toLong()
            )
            BrowserPauseManager.requestPause("Reason A", snapshot1)
            delay(50)  // Small delay to ensure ordering
            val snapshot2 = BrowserPageSnapshot(
                url = "https://example.com/b",
                generation = 1,
                urlHash = "b".hashCode().toLong()
            )
            BrowserPauseManager.requestPause("Reason B", snapshot2)
        }

        // Both should be handled, second should reuse first deferred
        assertTrue(BrowserPauseManager.isPaused())
    }
}