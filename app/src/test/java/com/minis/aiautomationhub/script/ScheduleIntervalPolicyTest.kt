package com.minis.aiautomationhub.script

import org.junit.Assert.assertEquals
import org.junit.Test

class ScheduleIntervalPolicyTest {

    @Test
    fun `network requirement includes browser and URL steps`() {
        assertEquals(true, stepsRequireNetwork(listOf(ScriptStep.OpenUrl("https://example.com"))))
        assertEquals(true, stepsRequireNetwork(listOf(ScriptStep.XPublishText("Post to X"))))
        assertEquals(true, stepsRequireNetwork(listOf(ScriptStep.BrowserAction(BrowserOperation.READ_TEXT))))
        assertEquals(true, stepsRequireNetwork(listOf(ScriptStep.HttpRequest(method = "GET", url = "https://example.com"))))
        assertEquals(false, stepsRequireNetwork(listOf(ScriptStep.Notification("title", "message"))))
        assertEquals(false, stepsRequireNetwork(listOf(ScriptStep.AndroidAppAction(
            operation = AndroidActionOperation.WAIT_FOR_TEXT,
            targetPackage = "com.example.target",
            selector = "Continue"
        ))))
    }

    @Test
    fun `network requirement is detected inside nested branches and loops`() {
        val nested = ScriptStep.Condition(
            left = ScriptValue.Num(1.0),
            operator = "==",
            right = ScriptValue.Num(1.0),
            onTrue = listOf(ScriptStep.Loop(2, listOf(ScriptStep.OpenUrl("https://example.com")))),
            onFalse = emptyList()
        )
        assertEquals(true, stepsRequireNetwork(listOf(nested)))
    }

    @Test
    fun `foreground browser requirement propagates through nested steps`() {
        assertEquals(false, stepsRequireForegroundInteraction(listOf(ScriptStep.XPublishText("Post"))))
        assertEquals(false, stepsRequireForegroundInteraction(listOf(ScriptStep.AndroidAppAction(
            operation = AndroidActionOperation.WAIT_FOR_TEXT,
            targetPackage = "com.example.target",
            selector = "Continue"
        ))))
        val nestedBrowser = ScriptStep.Condition(
            left = ScriptValue.Bool(true),
            operator = "==",
            right = ScriptValue.Bool(true),
            onTrue = listOf(ScriptStep.Foreach("items", "item", listOf(
                ScriptStep.BrowserAction(BrowserOperation.READ_TEXT)
            ))),
            onFalse = emptyList()
        )
        assertEquals(true, stepsRequireForegroundInteraction(listOf(nestedBrowser)))
    }

    @Test
    fun `foreground interaction steps cannot be scheduled as background work`() {
        assertEquals(true, stepsRequireForegroundInteraction(listOf(ScriptStep.OpenUrl("https://example.com"))))
        assertEquals(true, stepsRequireForegroundInteraction(listOf(ScriptStep.LaunchApp("com.example.target"))))
        assertEquals(true, stepsRequireForegroundInteraction(listOf(ScriptStep.AndroidAppAction(
            operation = AndroidActionOperation.WAIT_FOR_TEXT,
            targetPackage = "com.example.target",
            selector = "Continue"
        ))))
        assertEquals(false, stepsRequireForegroundInteraction(listOf(ScriptStep.XPublishText("Post to X"))))
    }

    @Test
    fun `interval is clamped to WorkManager minimum`() {
        assertEquals(MIN_SCHEDULE_INTERVAL_MINUTES, normalizeScheduleIntervalMinutes(1L))
        assertEquals(MIN_SCHEDULE_INTERVAL_MINUTES, normalizeScheduleIntervalMinutes(0L))
    }

    @Test
    fun `valid presets are preserved`() {
        listOf(15L, 60L, 360L, 1_440L).forEach { interval ->
            assertEquals(interval, normalizeScheduleIntervalMinutes(interval))
        }
    }

    @Test
    fun `interval is clamped to one week maximum`() {
        assertEquals(MAX_SCHEDULE_INTERVAL_MINUTES, normalizeScheduleIntervalMinutes(Long.MAX_VALUE))
    }
}
