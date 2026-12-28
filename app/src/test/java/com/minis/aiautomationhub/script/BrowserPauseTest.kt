package com.minis.aiautomationhub.script

import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class BrowserPauseTest {

    @Test
    fun `page snapshot preserves page identity fields`() {
        val snapshot = BrowserPageSnapshot(
            url = "https://example.com",
            generation = 1,
            urlHash = "example".hashCode().toLong()
        )

        assertTrue(snapshot.url == "https://example.com")
        assertTrue(snapshot.generation == 1)
        assertTrue(snapshot.urlHash != 0L)
    }

    @Test
    fun `pause fails closed when active origin is unknown`() = runBlocking {
        val snapshot = BrowserPageSnapshot(url = "unknown", generation = 0, urlHash = 0L)
        var askedForConfirmation = false

        val result = BrowserPauseManager.requestPause("CAPTCHA challenge", snapshot) {
            askedForConfirmation = true
            true
        }

        assertFalse(result)
        assertFalse(askedForConfirmation)
    }

    @Test
    fun `pause requires confirmation and matching origin`() = runBlocking {
        val owner = Any()
        BrowserAutomationCoordinator.register(
            ownerToken = owner,
            currentOrigin = { "https://test.com" },
            currentGeneration = { 2 },
            actionExecutor = { BrowserActionResult(true, "ok") }
        )
        try {
            val snapshot = BrowserPageSnapshot(
                url = "https://test.com",
                generation = 2,
                urlHash = 123L
            )
            val accepted = BrowserPauseManager.requestPause("MFA", snapshot) { true }
            val declined = BrowserPauseManager.requestPause("MFA", snapshot) { false }

            assertTrue(accepted)
            assertFalse(declined)
        } finally {
            BrowserAutomationCoordinator.unregister(owner)
        }
    }
}
