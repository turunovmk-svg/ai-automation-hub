package com.minis.aiautomationhub.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BrowserActionSuggestionTest {
    @Test
    fun acceptsOnlyBoundedBrowserActionSuggestions() {
        val suggestion = parseBrowserActionSuggestion(
            """{"operation":"click","selector":"button.continue","value":"","explanation":"Continue button"}"""
        )
        assertEquals("click", suggestion.operation)
        assertEquals("button.continue", suggestion.selector)
    }

    @Test
    fun rejectsUnknownOperationsMissingSelectorsAndSecrets() {
        val unsafe = listOf(
            """{"operation":"javascript","selector":"x","value":"","explanation":"bad"}""",
            """{"operation":"submit","selector":"","value":"","explanation":"bad"}""",
            """{"operation":"fill","selector":"input[name=password]","value":"{{secret:PASSWORD}}","explanation":"bad"}""",
            """{"operation":"click","selector":"x".repeat(501),"value":"","explanation":"bad"}"""
        )
        unsafe.forEach { raw ->
            val input = if (raw.contains(".repeat(")) {
                """{"operation":"click","selector":"xxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxx","value":"","explanation":"bad"}"""
            } else raw
            assertTrue(runCatching { parseBrowserActionSuggestion(input) }.isFailure)
        }
    }

    @Test
    fun acceptsDoneAsExplicitTaskCompletion() {
        val suggestion = parseBrowserActionSuggestion(
            """{"operation":"done","selector":"","value":"","explanation":"The requested result is visible"}"""
        )
        assertEquals("done", suggestion.operation)
        assertEquals("", suggestion.selector)
    }

}