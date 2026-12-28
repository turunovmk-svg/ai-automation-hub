package com.minis.aiautomationhub.script.scheduling

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

class SchedulerModelsTest {

    @Test
    fun `schedule config creation and validity`() {
        val config = ScheduleConfig(
            id = "schedule_1",
            scriptId = "script-1",
            intervalMinutes = 60,
            requiresNetwork = true,
            enabled = true,
            createdAt = Instant.now(),
            updatedAt = Instant.now()
        )
        assertEquals("schedule_1", config.id)
        assertEquals("script-1", config.scriptId)
        assertEquals(60, config.intervalMinutes)
        assertTrue(config.requiresNetwork)
        assertTrue(config.enabled)
        assertTrue(config.isValidInterval())
    }

    @Test
    fun `schedule config interval validation`() {
        // Too small
        val tooSmall = ScheduleConfig(
            id = "s1", scriptId = "s1", intervalMinutes = 5,
            requiresNetwork = false, enabled = true,
            createdAt = Instant.now(), updatedAt = Instant.now()
        )
        assertFalse(tooSmall.isValidInterval())

        // Valid min
        val validMin = ScheduleConfig(
            id = "s2", scriptId = "s2", intervalMinutes = 15,
            requiresNetwork = false, enabled = true,
            createdAt = Instant.now(), updatedAt = Instant.now()
        )
        assertTrue(validMin.isValidInterval())

        // Valid max
        val validMax = ScheduleConfig(
            id = "s3", scriptId = "s3", intervalMinutes = 10_080,
            requiresNetwork = false, enabled = true,
            createdAt = Instant.now(), updatedAt = Instant.now()
        )
        assertTrue(validMax.isValidInterval())

        // Too large
        val tooLarge = ScheduleConfig(
            id = "s4", scriptId = "s4", intervalMinutes = 20_000,
            requiresNetwork = false, enabled = true,
            createdAt = Instant.now(), updatedAt = Instant.now()
        )
        assertFalse(tooLarge.isValidInterval())
    }

    @Test
    fun `job execution status enum values`() {
        assertEquals(7, JobExecutionStatus.values().size)
        assertTrue(JobExecutionStatus.values().any { it == JobExecutionStatus.PLANNED })
        assertTrue(JobExecutionStatus.values().any { it == JobExecutionStatus.RUNNING })
        assertTrue(JobExecutionStatus.values().any { it == JobExecutionStatus.COMPLETED })
        assertTrue(JobExecutionStatus.values().any { it == JobExecutionStatus.FAILED })
        assertTrue(JobExecutionStatus.values().any { it == JobExecutionStatus.CANCELLED })
        assertTrue(JobExecutionStatus.values().any { it == JobExecutionStatus.WAITING_CONFIRMATION })
        assertTrue(JobExecutionStatus.values().any { it == JobExecutionStatus.DEFERRED })
    }

    @Test
    fun `job execution record creation`() {
        val planned = Instant.parse("2026-12-27T10:00:00Z")
        val actual = Instant.parse("2026-12-27T10:05:00Z")
        val record = JobExecutionRecord(
            id = "job-1",
            scheduleId = "schedule-1",
            scriptId = "script-1",
            plannedTime = planned,
            actualTime = actual,
            status = JobExecutionStatus.COMPLETED,
            delayReason = null,
            error = null,
            durationMs = 300_000L
        )
        assertEquals("job-1", record.id)
        assertEquals(planned, record.plannedTime)
        assertEquals(actual, record.actualTime)
        assertEquals(JobExecutionStatus.COMPLETED, record.status)
        assertEquals(300_000L, record.durationMs)
    }

    @Test
    fun `job execution record with delay`() {
        val planned = Instant.parse("2026-12-27T10:00:00Z")
        val actual = Instant.parse("2026-12-27T10:10:00Z")
        val record = JobExecutionRecord(
            id = "job-2",
            scheduleId = "schedule-2",
            scriptId = "script-2",
            plannedTime = planned,
            actualTime = actual,
            status = JobExecutionStatus.DEFERRED,
            delayReason = "Battery Saver mode",
            error = null,
            durationMs = null
        )
        assertEquals(JobExecutionStatus.DEFERRED, record.status)
        assertEquals("Battery Saver mode", record.delayReason)
        assertNull(record.durationMs)
    }

    @Test
    fun `scheduler result sealed classes`() {
        val success: SchedulerResult = SchedulerResult.Success(data = "ok")
        assertTrue(success is SchedulerResult.Success)
        assertEquals("ok", (success as SchedulerResult.Success).data)

        val failed: SchedulerResult = SchedulerResult.Failed("error message", "CODE")
        assertTrue(failed is SchedulerResult.Failed)
        assertEquals("error message", (failed as SchedulerResult.Failed).message)
        assertEquals("CODE", (failed as SchedulerResult.Failed).code)

        val cancelled: SchedulerResult = SchedulerResult.Cancelled("cancelled by user")
        assertTrue(cancelled is SchedulerResult.Cancelled)
        assertEquals("cancelled by user", (cancelled as SchedulerResult.Cancelled).message)
    }

    @Test
    fun `scheduler state enum values`() {
        assertEquals(5, SchedulerState.values().size)
        assertTrue(SchedulerState.values().any { it == SchedulerState.IDLE })
        assertTrue(SchedulerState.values().any { it == SchedulerState.SCHEDULED })
        assertTrue(SchedulerState.values().any { it == SchedulerState.RUNNING })
        assertTrue(SchedulerState.values().any { it == SchedulerState.PAUSED })
        assertTrue(SchedulerState.values().any { it == SchedulerState.DISABLED })
    }

    @Test
    fun `android limitations description`() {
        val desc = AndroidBackgroundLimitations.getLimitationsDescription(requiresNetwork = true)
        assertFalse(desc.isBlank())
        assertTrue(desc.contains("15 минут"))

        val noNetwork = AndroidBackgroundLimitations.getLimitationsDescription(requiresNetwork = false)
        assertFalse(noNetwork.contains("сетевого подключения"))

        val disclaimer = AndroidBackgroundLimitations.getExactTimeDisclaimer()
        assertFalse(disclaimer.isBlank())
        assertTrue(disclaimer.contains("не гарантируется"))
    }

    @Test
    fun `schedule info creation`() {
        val config = ScheduleConfig(
            id = "sched-1", scriptId = "script-1", intervalMinutes = 60,
            requiresNetwork = true, enabled = true,
            createdAt = Instant.now(), updatedAt = Instant.now()
        )
        val info = ScheduleInfo(
            config = config,
            status = com.minis.aiautomationhub.script.ScheduleStatus.SCHEDULED,
            nextRun = Instant.now().plusSeconds(3600),
            lastRun = null,
            requiresNetwork = true,
            canRunInBackground = true,
            limitationsDescription = "Test limitations"
        )
        assertEquals("sched-1", info.config.id)
        assertTrue(info.canRunInBackground)
        assertEquals("Test limitations", info.limitationsDescription)
    }
}
