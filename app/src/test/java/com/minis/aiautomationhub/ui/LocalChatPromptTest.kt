package com.minis.aiautomationhub.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalChatPromptTest {
    @Test
    fun currentPromptIsAlwaysPresentAtEndWithinLimit() {
        val history = listOf("old" to "a".repeat(100), "recent" to "b".repeat(100))
        val prompt = buildLocalChatPrompt(history, "CURRENT QUESTION", maxChars = 80)

        assertTrue(prompt.length <= 80)
        assertTrue(prompt.contains("CURRENT QUESTION"))
        assertTrue(prompt.endsWith("Помощник:"))
    }

    @Test
    fun includesNewestWholeHistoryTurnsBeforeOlderTurns() {
        val history = listOf("old question" to "old answer", "new question" to "new answer")
        val prompt = buildLocalChatPrompt(history, "current", maxChars = 120)

        assertTrue(prompt.contains("new question"))
        assertTrue(prompt.contains("current"))
        assertTrue(prompt.indexOf("new question") < prompt.indexOf("current"))
    }

    @Test
    fun truncatesAnOversizedCurrentPromptWithoutDroppingItsPrefix() {
        val prompt = buildLocalChatPrompt(emptyList(), "Q".repeat(200), maxChars = 80)

        assertEquals(80, prompt.length)
        assertTrue(prompt.startsWith("Пользователь: Q"))
        assertTrue(prompt.endsWith("Помощник:"))
    }
}
