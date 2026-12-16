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
    fun `browser rejects HTTPS URLs without a host or with embedded credentials`() {
        assertFalse(isSecureBrowserUrl("https:///path"))
        assertFalse(isSecureBrowserUrl("https://"))
        assertFalse(isSecureBrowserUrl("https://user:password@example.com"))
        assertFalse(isSecureBrowserUrl("https://@example.com"))
        assertTrue(isSecureBrowserUrl("https://example.com:8443/path?view=1#section"))
    }

    @Test
    fun `manual browser confirmation expires when origin or proxy proof changes`() {
        val origin = "https://accounts.example.com"
        assertTrue(isBrowserConfirmationStillValid(origin, origin, 4, 4, true, true))
        assertFalse(isBrowserConfirmationStillValid(origin, "https://evil.example", 4, 4, true, true))
        assertFalse(isBrowserConfirmationStillValid(origin, "https://accounts.example.com:8443", 4, 4, true, true))
        assertFalse(isBrowserConfirmationStillValid(origin, origin, 4, 5, true, true))
        assertFalse(isBrowserConfirmationStillValid(null, origin, 4, 4, true, true))
        assertFalse(isBrowserConfirmationStillValid(origin, origin, 4, 4, false, true))
        assertFalse(isBrowserConfirmationStillValid(origin, origin, 4, 4, true, false))
    }

    @Test
    fun `remote AI page consent expires when the URL or document changes`() {
        val url = "https://example.com/account"
        assertTrue(isBrowserPageConsentStillValid(url, url, 5, 5, true))
        assertFalse(isBrowserPageConsentStillValid(url, "https://example.com/transfer", 5, 5, true))
        assertFalse(isBrowserPageConsentStillValid(url, url, 5, 6, true))
        assertFalse(isBrowserPageConsentStillValid(url, url, 5, 5, false))
        assertFalse(isBrowserPageConsentStillValid(null, url, 5, 5, true))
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
        assertTrue(prompt.contains("подключается к уже проверенному IP"))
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
