package com.minis.aiautomationhub.script.scheduling

import android.content.Context
import com.minis.aiautomationhub.script.ScriptRepository
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import androidx.work.testing.WorkManagerTestInitHelper
import java.util.UUID

/** JVM-level scheduler tests using Robolectric's real Context and the public service API. */
@RunWith(RobolectricTestRunner::class)
class SchedulerServiceTest {
    private lateinit var context: Context
    private lateinit var service: SchedulerService

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        WorkManagerTestInitHelper.initializeTestWorkManager(context)
        context.getSharedPreferences("ai_automation_hub_schedules", Context.MODE_PRIVATE)
            .edit().clear().commit()
        service = SchedulerService.getInstance(context)
    }

    @Test
    fun creatingScheduleForMissingScriptFailsClosed() = runBlocking {
        val result = service.createOrUpdateSchedule(
            scriptId = "missing-${UUID.randomUUID()}",
            intervalMinutes = 60,
            requiresNetwork = false,
            enabled = true
        )
        assertTrue(result is SchedulerResult.Failed)
        assertEquals("SCRIPT_NOT_FOUND", (result as SchedulerResult.Failed).code)
    }

    @Test
    fun missingScheduleHasNoConfiguration() {
        assertEquals(null, service.getScheduleConfig("missing-${UUID.randomUUID()}"))
    }

    @Test
    fun scheduleIntervalPolicyClampsToSupportedWorkManagerRange() {
        assertEquals(15L, clampScheduleIntervalMinutes(5L))
        assertEquals(60L, clampScheduleIntervalMinutes(60L))
        assertEquals(10_080L, clampScheduleIntervalMinutes(20_000L))
    }
}
