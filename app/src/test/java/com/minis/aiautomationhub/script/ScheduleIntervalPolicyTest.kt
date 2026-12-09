package com.minis.aiautomationhub.script

import org.junit.Assert.assertEquals
import org.junit.Test

class ScheduleIntervalPolicyTest {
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
