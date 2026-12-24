package com.minis.aiautomationhub.script

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class WorkflowFingerprintTest {

    private fun workflow(
        name: String = "Automation",
        status: ScriptStatus = ScriptStatus.QUEUED,
        version: Int = 1,
        message: String = "first",
        layout: Map<String, NodePosition>? = null,
        connections: Map<String, List<String>> = emptyMap(),
        connectionPorts: Map<String, Map<String, List<String>>> = emptyMap()
    ) = ScriptDefinition(
        id = "workflow-1",
        name = name,
        version = version,
        steps = listOf(ScriptStep.Log(message, id = "step-1")),
        status = status,
        layout = layout,
        connections = connections,
        connectionPorts = connectionPorts
    )

    @Test
    fun `presentation only changes do not invalidate a checkpoint`() {
        val original = workflow()
        val presentationEdit = workflow(
            name = "Renamed automation",
            status = ScriptStatus.RUNNING,
            layout = emptyMap()
        )

        assertEquals(executionFingerprint(original), executionFingerprint(presentationEdit))
    }

    @Test
    fun `executable step changes invalidate a checkpoint`() {
        assertNotEquals(
            executionFingerprint(workflow(message = "first")),
            executionFingerprint(workflow(message = "different action"))
        )
    }

    @Test
    fun `workflow version changes invalidate a checkpoint`() {
        assertNotEquals(
            executionFingerprint(workflow(version = 1)),
            executionFingerprint(workflow(version = 2))
        )
    }

    @Test
    fun `legacy graph edge changes invalidate a checkpoint`() {
        assertNotEquals(
            executionFingerprint(workflow()),
            executionFingerprint(workflow(connections = mapOf("step-1" to emptyList())))
        )
    }

    @Test
    fun `port aware graph changes invalidate a checkpoint`() {
        assertNotEquals(
            executionFingerprint(workflow()),
            executionFingerprint(
                workflow(connectionPorts = mapOf("step-1" to mapOf("out" to emptyList())))
            )
        )
    }
}
