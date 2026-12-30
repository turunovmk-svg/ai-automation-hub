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
    }


    @Test
    fun `only read operation can run without explicit confirmation`() {
        assertFalse(BrowserOperation.READ_TEXT.requiresExplicitConfirmation())
        assertTrue(BrowserOperation.FILL.requiresExplicitConfirmation())
        assertTrue(BrowserOperation.CLICK.requiresExplicitConfirmation())
        assertTrue(BrowserOperation.SUBMIT.requiresExplicitConfirmation())
    }

    @Test
    fun `confirmation prompt bounds untrusted labels and states tunnel limitation`() {
        val prompt = BrowserOperation.FILL.confirmationPrompt("example.com", "input[name=password]")
        assertTrue(prompt.contains("example.com"))
        assertTrue(prompt.contains("input[name=password]"))
        assertTrue(prompt.contains("недоверенным"))
        assertTrue(prompt.contains("не закрепляет IP фактического соединения WebView"))
        assertTrue(prompt.contains("проверки CONNECT текущего хоста"))
        assertFalse(prompt.contains("закрепляет сокет за проверенным IP."))

        val longOrigin = "https://" + "a".repeat(240) + ".example"
        val longSelector = "input[name=" + "x".repeat(340) + "]"
        val bounded = BrowserOperation.SUBMIT.confirmationPrompt(longOrigin, longSelector)
        assertTrue(bounded.contains(longOrigin.take(200)))
        assertFalse(bounded.contains(longOrigin))
        assertTrue(bounded.contains(longSelector.take(300)))
        assertFalse(bounded.contains(longSelector))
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
