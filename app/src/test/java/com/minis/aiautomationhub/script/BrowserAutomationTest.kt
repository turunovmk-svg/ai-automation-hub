package com.minis.aiautomationhub.script

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BrowserAutomationTest {
    @Test
    fun `browser accepts only HTTPS URLs`() {
        assertTrue(isSecureBrowserUrl("https://example.com/path"))
        assertTrue(isSecureBrowserUrl("HTTPS://example.com"))
        assertFalse(isSecureBrowserUrl("http://example.com"))
        assertFalse(isSecureBrowserUrl("javascript:alert(1)"))
        assertFalse(isSecureBrowserUrl("file:///etc/passwd"))
        assertFalse(isSecureBrowserUrl("not a url"))
        assertFalse(isSecureBrowserUrl("https:example.com"))
        assertFalse(isSecureBrowserUrl("https:///example.com"))
        assertFalse(isSecureBrowserUrl("https://user:pass@example.com"))
        assertFalse(isSecureBrowserUrl("https://127.0.0.1/"))
        assertFalse(isSecureBrowserUrl("https://localhost/"))
        assertFalse(isSecureBrowserUrl("https://example.com:99999/"))
        assertTrue(isSecureBrowserUrl("https://example.com:8443/secure"))
    }


    @Test
    fun `wire operation parser rejects unknown and whitespace-padded values`() {
        assertTrue(BrowserOperation.fromWireName("read-text") == BrowserOperation.READ_TEXT)
        assertTrue(BrowserOperation.fromWireName("SUBMIT") == BrowserOperation.SUBMIT)
        org.junit.Assert.assertThrows(IllegalArgumentException::class.java) {
            BrowserOperation.fromWireName("submit ")
        }
        org.junit.Assert.assertThrows(IllegalArgumentException::class.java) {
            BrowserOperation.fromWireName("execute-script")
        }
    }

    @Test
    fun `newer navigation invalidates older pending URL validation`() {
        val gate = BrowserNavigationValidationGate()
        val first = gate.beginValidation()
        val second = gate.beginValidation()
        assertFalse(gate.isCurrent(first))
        assertTrue(gate.isCurrent(second))
        gate.invalidate()
        assertFalse(gate.isCurrent(second))
    }

    @Test
    fun `write confirmation is invalidated by same-origin navigation`() {
        assertFalse(isBrowserConfirmationStillValid(
            "https://example.com/account", "https://example.com/pay", 4, 4,
            "https://example.com", "https://example.com"
        ))
    }

    @Test
    fun `write confirmation is invalidated by reload of the same URL`() {
        assertFalse(isBrowserConfirmationStillValid(
            "https://example.com/account", "https://example.com/account", 4, 5,
            "https://example.com", "https://example.com"
        ))
    }

    @Test
    fun `write confirmation remains valid only for unchanged document snapshot`() {
        assertTrue(isBrowserConfirmationStillValid(
            "https://example.com/account", "https://example.com/account", 4, 4,
            "https://example.com", "https://example.com"
        ))
    }

    @Test
    fun `only read operation can run without explicit confirmation`() {
        assertFalse(BrowserOperation.READ_TEXT.requiresExplicitConfirmation())
        assertTrue(BrowserOperation.FILL.requiresExplicitConfirmation())
        assertTrue(BrowserOperation.CLICK.requiresExplicitConfirmation())
        assertTrue(BrowserOperation.SUBMIT.requiresExplicitConfirmation())
    }

    @Test
    fun `confirmation prompt excludes typed values and bounds untrusted labels`() {
        val prompt = BrowserOperation.FILL.confirmationPrompt("example.com", "input[name=password]")
        assertTrue(prompt.contains("example.com"))
        assertTrue(prompt.contains("input[name=password]"))
        assertFalse(prompt.contains("sensitive-value"))
        assertTrue(prompt.contains("недоверенным"))
        assertTrue(prompt.contains("не закрепляет IP фактического соединения"))
    }
    @Test
    fun `coordinator exposes only the active browser origin and clears it on unregister`() {
        val owner = Any()
        BrowserAutomationCoordinator.register(
            ownerToken = owner,
            currentOrigin = { "https://accounts.example.com:8443" }
        ) { request ->
            BrowserActionResult(true, request.operation.wireName)
        }
        try {
            assertTrue(BrowserAutomationCoordinator.currentOrigin() == "https://accounts.example.com:8443")
        } finally {
            BrowserAutomationCoordinator.unregister(owner)
        }
        assertTrue(BrowserAutomationCoordinator.currentOrigin() == null)
    }

    @Test
    fun `confirmation prompt is tied to the supplied full origin`() {
        val prompt = BrowserOperation.SUBMIT.confirmationPrompt(
            "https://accounts.example.com:8443",
            "form#payment"
        )
        assertTrue(prompt.contains("https://accounts.example.com:8443"))
        assertTrue(prompt.contains("form#payment"))
    }

}
