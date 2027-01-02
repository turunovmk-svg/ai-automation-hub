package com.minis.aiautomationhub.ui

import com.minis.aiautomationhub.script.ScriptDefinition
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

class AiDraftHandoffTest {
    @Test
    fun `saved AI draft opens editor without retaining previous scenario selection`() {
        val draft = ScriptDefinition(
            id = "ai-draft-1",
            name = "Generated plan"
        )

        val handoff = aiDraftHandoffState(draft)

        assertSame(draft, handoff.script)
        assertNull(handoff.scenarioIdToView)
        assertEquals(HubScreenRoute.Routes, handoff.destination)
    }
}
