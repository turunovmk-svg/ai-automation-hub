package com.minis.aiautomationhub.ui

import com.minis.aiautomationhub.script.ScriptDefinition
import com.minis.aiautomationhub.script.ScriptStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.assertFalse
import org.junit.Test

class HomeScreenLogicTest {
    @Test
    fun `queued available scenario is preferred over older completed scenario`() {
        val completed = ScriptDefinition("done", "Completed", status = ScriptStatus.COMPLETED)
        val queued = ScriptDefinition("queued", "Queued", status = ScriptStatus.QUEUED)
        assertEquals(queued, selectNextHomeScript(listOf(completed, queued)) { false })
    }

    @Test
    fun `running and confirmation scenarios are not offered as new runs`() {
        val running = ScriptDefinition("running", "Running", status = ScriptStatus.RUNNING)
        val waiting = ScriptDefinition("waiting", "Waiting", status = ScriptStatus.WAITING_CONFIRMATION)
        val failed = ScriptDefinition("failed", "Failed", status = ScriptStatus.FAILED)
        assertEquals(failed, selectNextHomeScript(listOf(running, waiting, failed)) { it == "running" })
    }

    @Test
    fun `no available scenario returns null instead of suggesting a duplicate run`() {
        val running = ScriptDefinition("running", "Running", status = ScriptStatus.RUNNING)
        val queuedButActive = ScriptDefinition("active", "Active", status = ScriptStatus.QUEUED)
        assertNull(selectNextHomeScript(listOf(running, queuedButActive)) { it == "active" })
    }

    @Test
    fun `telemetry ignores non terminal statuses when calculating outcome metrics`() {
        assertTrue(isTerminalHomeExecution(ScriptStatus.COMPLETED))
        assertTrue(isTerminalHomeExecution(ScriptStatus.FAILED))
        assertTrue(isTerminalHomeExecution(ScriptStatus.CANCELLED))
        assertFalse(isTerminalHomeExecution(ScriptStatus.QUEUED))
        assertFalse(isTerminalHomeExecution(ScriptStatus.RUNNING))
        assertFalse(isTerminalHomeExecution(ScriptStatus.WAITING_CONFIRMATION))
    }
}
