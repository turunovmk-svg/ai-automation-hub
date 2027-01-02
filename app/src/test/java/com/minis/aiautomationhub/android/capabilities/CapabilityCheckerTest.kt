package com.minis.aiautomationhub.android.capabilities

import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CapabilityCheckerTest {
    @Test
    fun `accessibility service is not treated as a runtime permission`() {
        assertNull(AndroidCapability.ANDROID_APP_ACTION.permission)
    }

    @Test
    fun `only exact enabled accessibility service component matches`() {
        val expected = "com.minis.aiautomationhub/com.minis.aiautomationhub.android.AutomationAccessibilityService"
        assertTrue(accessibilityServiceComponentEnabled(expected, expected))
        assertTrue(accessibilityServiceComponentEnabled("other/service:$expected", expected))
        assertFalse(accessibilityServiceComponentEnabled(null, expected))
        assertFalse(accessibilityServiceComponentEnabled("com.other/.AutomationAccessibilityService", expected))
        assertFalse(accessibilityServiceComponentEnabled("prefix$expected", expected))
    }
}
