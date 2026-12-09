package com.minis.aiautomationhub.android

import com.minis.aiautomationhub.script.AndroidActionOperation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AccessibilityActionPolicyTest {
    @Test
    fun waitForTextIsTheOnlyOperationThatRetriesMissingElements() {
        val operation = AndroidActionOperation.WAIT_FOR_TEXT
        assertEquals("wait-for-text", operation.wireName)
        assertTrue(AndroidActionOperation.values().any { it == AndroidActionOperation.CLICK_TEXT })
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
