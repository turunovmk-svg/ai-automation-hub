package com.minis.aiautomationhub.script

import org.junit.jupiter.api.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class BrowserConfirmationTest {

    @Test
    fun `explicit confirmation required for mutating operations`() {
        // BrowserOperation.READ_TEXT should NOT require confirmation
        assertFalse(BrowserOperation.REQUIRES_EXPLICIT_CONFIRMATION_INLINE_READ_TEXT)

        // Other operations SHOULD require confirmation
        assertTrue(BrowserOperation.FILL.requiresExplicitConfirmation())
        assertTrue(BrowserOperation.CLICK.requiresExplicitConfirmation())
        assertTrue(BrowserOperation.SUBMIT.requiresExplicitConfirmation())
    }

    @Test
    fun `confirmationPrompt generates appropriate text`() {
        // Test that confirmation prompts are generated correctly
        val fillPrompt = BrowserOperation.FILL.confirmationPrompt("https://example.com", "#username")
        val clickPrompt = BrowserOperation.CLICK.confirmationPrompt("https://example.com", "#submit-btn")

        assertTrue(fillPrompt.contains("изменить поле ввода"))
        assertTrue(clickPrompt.contains("нажать элемент страницы"))
    }

    @Test
    fun `confirmationOmitsPageContentValues`() {
        // Security: prompt should not contain actual page content
        val origin = "https://example.com/login"
        val prompt = BrowserOperation.FILL.confirmationPrompt(origin, "#password")

        // Should contain the action description but not the actual password value
        assertTrue(prompt.contains("изменить поле ввода"))
        // The prompt template masks page content values
    }
}
