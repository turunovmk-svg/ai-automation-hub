package com.minis.aiautomationhub.android

import com.minis.aiautomationhub.script.AndroidActionOperation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AccessibilityActionPolicyTest {
    @Test
    fun waitForTextIsTheOnlyOperationThatRetriesMissingElements() {
        assertTrue(
            shouldRetryAccessibilityAction(
                AndroidActionOperation.WAIT_FOR_TEXT,
                "Android UI element was not found"
            )
        )
        AndroidActionOperation.values()
            .filter { it != AndroidActionOperation.WAIT_FOR_TEXT }
            .forEach {
                assertFalse(
                    "$it must fail immediately when its target is missing",
                    shouldRetryAccessibilityAction(it, "Android UI element was not found")
                )
            }
    }

    @Test
    fun everyOperationMayWaitForTheTargetAppToReachForeground() {
        AndroidActionOperation.values().forEach {
            assertTrue(
                "$it should wait for the target app, not fail immediately",
                shouldRetryAccessibilityAction(it, "Target app is not in the foreground")
            )
        }
    }

    @Test
    fun ordinaryActionFailuresAreNotRetried() {
        AndroidActionOperation.values().forEach {
            assertFalse(shouldRetryAccessibilityAction(it, "Android UI click failed"))
        }
    }

    @Test
    fun timeoutMessageDistinguishesForegroundWaitFromElementWait() {
        assertEquals(
            "Timed out waiting for the target Android app to become active",
            accessibilityActionTimeoutMessage("Target app is not in the foreground")
        )
        assertEquals(
            "Timed out waiting for Android UI text",
            accessibilityActionTimeoutMessage("Android UI element was not found")
        )
    }

    @Test
    fun actionOperationNamesRemainStableForPersistedWorkflows() {
        assertEquals(
            listOf(
                "click-text", "click-view-id", "set-text-by-view-id", "read-text-by-view-id",
                "wait-for-text", "scroll-forward", "scroll-backward", "press-back"
            ),
            AndroidActionOperation.values().map { it.wireName }
        )
    }
}
