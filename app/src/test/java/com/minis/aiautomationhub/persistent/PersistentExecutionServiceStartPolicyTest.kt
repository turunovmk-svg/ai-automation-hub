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
    fun stickyRestartRecoveryFailureIsNotReportedAsSuccess() {
        var recoveryCalls = 0
        val recovered = tryReconcilePersistentServiceStart(null) {
            recoveryCalls++
            throw IllegalStateException("encrypted storage unavailable")
        }

        assertFalse(recovered)
        assertEquals(1, recoveryCalls)
    }

    @Test
    fun explicitServiceStartDoesNotRunRestartReconciliation() {
        var recoveryCalls = 0
        val recovered = tryReconcilePersistentServiceStart(PersistentExecutionService.ACTION_START) {
            recoveryCalls++
        }

        assertTrue(recovered)
        assertEquals(0, recoveryCalls)
    }

    @Test
    fun successfulStickyRestartReconciliationIsAccepted() {
        var recoveryCalls = 0
        val recovered = tryReconcilePersistentServiceStart(null) {
            recoveryCalls++
        }

        assertTrue(recovered)
        assertEquals(1, recoveryCalls)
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
