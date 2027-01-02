package com.minis.aiautomationhub.workspace

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TermuxRuntimeAvailabilityTest {
    @Test
    fun `command dispatch requires both Termux and RUN_COMMAND permission`() {
        assertFalse(TermuxRuntimeAvailability(installed = false, runCommandPermissionGranted = false).canRequestCommand)
        assertFalse(TermuxRuntimeAvailability(installed = true, runCommandPermissionGranted = false).canRequestCommand)
        assertFalse(TermuxRuntimeAvailability(installed = false, runCommandPermissionGranted = true).canRequestCommand)
        assertTrue(TermuxRuntimeAvailability(installed = true, runCommandPermissionGranted = true).canRequestCommand)
    }
}
