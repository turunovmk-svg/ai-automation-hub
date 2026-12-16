package com.minis.aiautomationhub.script

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WorkflowCheckpointPolicyTest {
    private fun script(
        name: String = "Workflow",
        version: Int = 1,
        steps: List<ScriptStep> = listOf(
            ScriptStep.Delay(100L, id = "first"),
            ScriptStep.Delay(200L, id = "second")
        ),
        connections: Map<String, List<String>> = emptyMap()
    ) = ScriptDefinition(
        id = "workflow-id",
        name = name,
        version = version,
        steps = steps,
        connections = connections
    )

    @Test
    fun `fingerprint binds identity name version and execution graph`() {
        val baseline = script()
        val fingerprint = workflowFingerprint(baseline)
        assertEquals(64, fingerprint.length)
        assertEquals(fingerprint, workflowFingerprint(baseline.copy()))
        assertNotEquals(fingerprint, workflowFingerprint(script(name = "Renamed")))
        assertNotEquals(fingerprint, workflowFingerprint(script(version = 2)))
        assertNotEquals(
            fingerprint,
            workflowFingerprint(script(connections = mapOf("first" to listOf("second"))))
        )
        assertNotEquals(
            fingerprint,
            workflowFingerprint(script(steps = listOf(
                ScriptStep.Delay(101L, id = "first"),
                ScriptStep.Delay(200L, id = "second")
            )))
        )
    }

    @Test
    fun `step identity must be unique recursively`() {
        val duplicate = script(steps = listOf(
            ScriptStep.Loop(
                count = 1,
                body = listOf(ScriptStep.Delay(10L, id = "duplicate")),
                id = "loop"
            ),
            ScriptStep.Delay(20L, id = "duplicate")
        ))
        assertFalse(hasUniqueStepIds(duplicate.steps))
        assertTrue(hasUniqueStepIds(script().steps))
    }

    @Test
    fun `checkpoint cursor requires a completed prefix`() {
        val steps = script().steps
        assertTrue(hasConsistentTopLevelProgress(steps, 1, setOf("first")))
        assertFalse(hasConsistentTopLevelProgress(steps, 1, emptySet()))
        assertFalse(hasConsistentTopLevelProgress(steps, 1, setOf("second")))
        assertFalse(hasConsistentTopLevelProgress(steps, 0, setOf("first", "second")))
    }

    @Test
    fun `checkpoint rejects unknown and blank completed step ids`() {
        val steps = script().steps
        assertFalse(hasConsistentTopLevelProgress(steps, 1, setOf("first", "not-in-workflow")))
        assertFalse(hasUniqueStepIds(listOf(ScriptStep.Delay(1L, id = " "))))
    }
}
