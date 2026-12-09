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
    fun `confirmation prompt excludes typed values and bounds untrusted labels`() {
        val prompt = BrowserOperation.FILL.confirmationPrompt("example.com", "input[name=password]")
        assertTrue(prompt.contains("example.com"))
        assertTrue(prompt.contains("input[name=password]"))
        assertFalse(prompt.contains("sensitive-value"))
        assertTrue(prompt.contains("недоверенным"))
        assertTrue(prompt.contains("не закрепляет IP фактического соединения"))
    }
}
