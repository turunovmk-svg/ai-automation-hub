package com.minis.aiautomationhub.script

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PendingConfirmationSelectionTest {
    private fun pending(id: String, scriptId: String, confirmed: Boolean? = null) =
        PendingConfirmation(
            id = id,
            scriptId = scriptId,
            prompt = "Approve $id",
            createdAt = "2026-12-24 12:00:00",
            confirmed = confirmed,
            stepId = "step-$id"
        )

    @Test
    fun explicitIdSelectsOnlyTheConfirmationShownInTheRow() {
        val first = pending("pending-a", "script-1")
        val second = pending("pending-b", "script-1")
        assertEquals(
            second,
            findPendingConfirmationForDecision(listOf(first, second), "script-1", "pending-b")
        )
    }

    @Test
    fun explicitIdCannotSelectAnotherScriptsConfirmation() {
        val item = pending("pending-a", "script-1")
        assertNull(findPendingConfirmationForDecision(listOf(item), "script-2", "pending-a"))
    }

    @Test
    fun resolvedConfirmationIsNeverSelected() {
        val item = pending("pending-a", "script-1", confirmed = true)
        assertNull(findPendingConfirmationForDecision(listOf(item), "script-1", "pending-a"))
    }

    @Test
    fun orphanCleanupRequiresMissingScriptAndExactUnresolvedConfirmation() {
        val item = pending("pending-a", "script-1")
        assertEquals(true, isOrphanedConfirmationDiscardable(false, item, "pending-a", "script-1"))
        assertEquals(false, isOrphanedConfirmationDiscardable(true, item, "pending-a", "script-1"))
        assertEquals(false, isOrphanedConfirmationDiscardable(false, item, "pending-b", "script-1"))
        assertEquals(false, isOrphanedConfirmationDiscardable(false, item, "pending-a", "script-2"))
    }

    @Test
    fun orphanCleanupRejectsResolvedOrMissingRows() {
        val resolved = pending("pending-a", "script-1", confirmed = false)
        assertEquals(false, isOrphanedConfirmationDiscardable(false, resolved, "pending-a", "script-1"))
        assertEquals(false, isOrphanedConfirmationDiscardable(false, null, "pending-a", "script-1"))
    }

    @Test
    fun legacyCallerWithoutIdStillSelectsFirstUnresolvedMatchingScript() {
        val resolved = pending("pending-a", "script-1", confirmed = false)
        val secondPending = pending("pending-b", "script-1")
        assertEquals(
            secondPending,
            findPendingConfirmationForDecision(listOf(resolved, secondPending), "script-1")
        )
    }
}
