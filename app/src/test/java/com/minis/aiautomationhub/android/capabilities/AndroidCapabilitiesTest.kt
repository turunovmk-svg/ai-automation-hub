package com.minis.aiautomationhub.android.capabilities

import android.os.Build
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Focused JVM tests for capability policy models. Android framework behavior is not mocked by hand. */
class AndroidCapabilitiesTest {
    @Test
    fun sensitiveCapabilitiesRequireConfirmation() {
        assertTrue(AndroidCapability.LAUNCH_APP.requiresConfirmation)
        assertTrue(AndroidCapability.LAUNCH_APP.mustNeverRunSilently())
        assertTrue(AndroidCapability.ANDROID_APP_ACTION.requiresConfirmation)
        assertTrue(AndroidCapability.ANDROID_APP_ACTION.mustNeverRunSilently())
    }

    @Test
    fun passiveCapabilitiesDoNotRequireConfirmation() {
        assertFalse(AndroidCapability.POST_NOTIFICATION.requiresConfirmation)
        assertFalse(AndroidCapability.POST_NOTIFICATION.mustNeverRunSilently())
    }

    @Test
    fun capabilityInfoPreservesAvailabilityAndPlatformMetadata() {
        val info = CapabilityInfo(
            capability = AndroidCapability.LAUNCH_APP,
            status = CapabilityStatus.AVAILABLE,
            permissionGranted = true,
            sdkVersion = Build.VERSION.SDK_INT,
            minSdkVersion = Build.VERSION_CODES.LOLLIPOP,
            explanation = "Test explanation"
        )
        assertEquals(AndroidCapability.LAUNCH_APP, info.capability)
        assertEquals(CapabilityStatus.AVAILABLE, info.status)
        assertTrue(info.permissionGranted)
        assertEquals(Build.VERSION.SDK_INT, info.sdkVersion)
        assertEquals(null, info.unavailableReason)
    }

    @Test
    fun capabilityResultVariantsExposeExpectedFields() {
        val success = CapabilityResult.Success(message = "OK", metadata = mapOf("key" to "value"))
        assertEquals("OK", success.message)
        assertEquals("value", success.metadata["key"])

        val error = CapabilityResult.Error(message = "Failed", code = "ERR")
        assertEquals("Failed", error.message)
        assertEquals("ERR", error.code)

        val permission = CapabilityResult.PermissionRequired(
            permission = "android.permission.POST_NOTIFICATIONS",
            rationale = "Need notifications"
        )
        assertEquals("android.permission.POST_NOTIFICATIONS", permission.permission)
        assertEquals("Need notifications", permission.rationale)
        assertTrue(CapabilityResult.UserDeclined() is CapabilityResult.UserDeclined)
    }
}
