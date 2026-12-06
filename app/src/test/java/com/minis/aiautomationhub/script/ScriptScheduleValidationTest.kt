package com.minis.aiautomationhub.script

import org.junit.Test
import org.junit.Assert.*

/**
 * JVM-тесты валидации модели ScriptSchedule (чистая Kotlin-логика, без БД).
 */
class ScriptScheduleValidationTest {

    private val MIN_INTERVAL_MS = 900_000L

    private fun validIntervalSchedule(id: String = "sch-1", scriptId: String = "script-1") = ScriptSchedule(
        id = id,
        scriptId = scriptId,
        triggerType = ScheduleTriggerType.INTERVAL,
        intervalMs = MIN_INTERVAL_MS,
        triggerTime = null,
        enabled = true,
        createdAt = 1000L,
        updatedAt = 1000L
    )

    private fun validDailySchedule(id: String = "sch-1", scriptId: String = "script-1") = ScriptSchedule(
        id = id,
        scriptId = scriptId,
        triggerType = ScheduleTriggerType.DAILY,
        intervalMs = null,
        triggerTime = "09:30",
        enabled = true,
        createdAt = 1000L,
        updatedAt = 1000L
    )

    @Test
    fun `valid interval schedule passes validation`() {
        ScriptSchedule.validate(validIntervalSchedule())
    }

    @Test
    fun `valid daily schedule passes validation`() {
        ScriptSchedule.validate(validDailySchedule())
    }

    @Test
    fun `blank id is rejected`() {
        try {
            ScriptSchedule.validate(validIntervalSchedule(id = "  "))
            fail("Expected IllegalArgumentException")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message!!.contains("id"))
        }
    }

    @Test
    fun `blank scriptId is rejected`() {
        try {
            ScriptSchedule.validate(validIntervalSchedule(scriptId = ""))
            fail("Expected IllegalArgumentException")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message!!.contains("scriptId"))
        }
    }

    @Test
    fun `id exceeding max length is rejected`() {
        try {
            ScriptSchedule.validate(validIntervalSchedule(id = "x".repeat(MAX_ID_LENGTH + 1)))
            fail("Expected IllegalArgumentException")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message!!.contains("max length"))
        }
    }

    @Test
    fun `unknown trigger type is rejected`() {
        val s = validIntervalSchedule().copy(triggerType = "weekly")
        try {
            ScriptSchedule.validate(s)
            fail("Expected IllegalArgumentException")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message!!.contains("Unknown triggerType"))
        }
    }

    @Test
    fun `interval without intervalMs is rejected`() {
        val s = validIntervalSchedule().copy(intervalMs = null)
        try {
            ScriptSchedule.validate(s)
            fail("Expected IllegalArgumentException")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message!!.contains("intervalMs"))
        }
    }

    @Test
    fun `interval below minimum is rejected`() {
        val s = validIntervalSchedule().copy(intervalMs = MIN_INTERVAL_MS - 1)
        try {
            ScriptSchedule.validate(s)
            fail("Expected IllegalArgumentException")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message!!.contains("at least"))
        }
    }

    @Test
    fun `interval at minimum is accepted`() {
        val s = validIntervalSchedule().copy(intervalMs = MIN_INTERVAL_MS)
        ScriptSchedule.validate(s)
    }

    @Test
    fun `interval above minimum is accepted`() {
        val s = validIntervalSchedule().copy(intervalMs = MIN_INTERVAL_MS + 1)
        ScriptSchedule.validate(s)
    }

    @Test
    fun `interval with triggerTime set is rejected`() {
        val s = validIntervalSchedule().copy(triggerTime = "10:00")
        try {
            ScriptSchedule.validate(s)
            fail("Expected IllegalArgumentException")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message!!.contains("triggerTime must be null"))
        }
    }

    @Test
    fun `daily without triggerTime is rejected`() {
        val s = validDailySchedule().copy(triggerTime = null)
        try {
            ScriptSchedule.validate(s)
            fail("Expected IllegalArgumentException")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message!!.contains("triggerTime"))
        }
    }

    @Test
    fun `daily with invalid time format is rejected`() {
        for (bad in listOf("25:00", "9:30", "09:60", "0930", "ab:cd", "")) {
            val s = validDailySchedule().copy(triggerTime = bad)
            try {
                ScriptSchedule.validate(s)
                fail("Expected IllegalArgumentException for time='$bad'")
            } catch (e: IllegalArgumentException) {
                assertTrue(e.message!!.contains("HH:mm"))
            }
        }
    }

    @Test
    fun `daily with valid boundary times passes`() {
        for (good in listOf("00:00", "23:59", "09:05")) {
            ScriptSchedule.validate(validDailySchedule().copy(triggerTime = good))
        }
    }

    @Test
    fun `daily with intervalMs set is rejected`() {
        val s = validDailySchedule().copy(intervalMs = 900_000L)
        try {
            ScriptSchedule.validate(s)
            fail("Expected IllegalArgumentException")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message!!.contains("intervalMs must be null"))
        }
    }

    @Test
    fun `disabled schedule still passes validation`() {
        ScriptSchedule.validate(validIntervalSchedule().copy(enabled = false))
    }
}