package com.minis.aiautomationhub.script

import kotlinx.coroutines.runBlocking
import org.junit.Test
import kotlin.test.*

class BrowserPauseTest {
    @Test
    fun `pause resumes only after confirmation on the same origin`() = runBlocking {
        val snapshot = BrowserPageSnapshot(
            url = "https://example.com",
            generation = 1,
            urlHash = "https://example.com".hashCode().toLong()
        )
        val accepted = BrowserPauseManager.requestPause(
            reason = "CAPTCHA challenge",
            pageSnapshot = snapshot,
            confirmUser = { true },
            currentUrl = { "https://example.com" }
        )
        assertTrue(accepted)
        assertFalse(BrowserPauseManager.hasPendingPause())
    }

    @Test
    fun `pause rejects denied confirmation`() = runBlocking {
        val snapshot = BrowserPageSnapshot("https://example.com", 1, 123L)
        val accepted = BrowserPauseManager.requestPause(
            reason = "MFA",
            pageSnapshot = snapshot,
            confirmUser = { false },
            currentUrl = { "https://example.com" }
        )
        assertFalse(accepted)
    }

    @Test
    fun `pause rejects origin change after confirmation`() = runBlocking {
        val snapshot = BrowserPageSnapshot("https://example.com", 1, 123L)
        val accepted = BrowserPauseManager.requestPause(
            reason = "CAPTCHA",
            pageSnapshot = snapshot,
            confirmUser = { true },
            currentUrl = { "https://attacker.example" }
        )
        assertFalse(accepted)
    }

    @Test
    fun `snapshot defaults timestamp`() {
        val before = System.currentTimeMillis()
        val snapshot = BrowserPageSnapshot(url = "", generation = 0, urlHash = 0L)
        assertTrue(snapshot.timestamp >= before)
        assertTrue(snapshot.generation == 0)
    }
}
