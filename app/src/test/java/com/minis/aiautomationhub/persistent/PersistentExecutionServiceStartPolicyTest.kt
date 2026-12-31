package com.minis.aiautomationhub.persistent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PersistentExecutionServiceStartPolicyTest {
    @Test
    fun successfulForegroundServiceStartAllowsExecution() {
        var starts = 0
        assertTrue(tryStartPersistentExecutionService { starts++ })
        assertEquals(1, starts)
    }

    @Test
    fun refusedForegroundServiceStartFailsClosed() {
        var externalWorkStarted = false
        val serviceStarted = tryStartPersistentExecutionService {
            throw IllegalStateException("Android refused foreground service start")
        }
        if (serviceStarted) externalWorkStarted = true

        assertFalse(serviceStarted)
        assertFalse(externalWorkStarted)
    }
}
