package com.minis.aiautomationhub.ui

import com.minis.aiautomationhub.script.ExecutionRecord
import com.minis.aiautomationhub.script.ScriptStatus
import org.junit.Assert.assertEquals
import org.junit.Test

class HistoryFilterTest {
    private val records = listOf(
        record("ok", ScriptStatus.COMPLETED),
        record("error", ScriptStatus.FAILED),
        record("cancelled", ScriptStatus.CANCELLED),
        record("waiting", ScriptStatus.WAITING_CONFIRMATION),
        record("running", ScriptStatus.RUNNING)
    )

    @Test
    fun `all filter preserves repository order and every record`() {
        assertEquals(records, filterExecutionHistory(records, ExecutionHistoryFilter.ALL))
    }

    @Test
    fun `success filter includes only completed records`() {
        assertEquals(listOf("ok"), filterExecutionHistory(records, ExecutionHistoryFilter.SUCCESS).map { it.id })
    }

    @Test
    fun `attention filter includes failures cancellations and pending confirmation`() {
        assertEquals(
            listOf("error", "cancelled", "waiting"),
            filterExecutionHistory(records, ExecutionHistoryFilter.ATTENTION).map { it.id }
        )
    }

    private fun record(id: String, status: ScriptStatus) = ExecutionRecord(
        id = id,
        scriptId = "script-$id",
        scriptName = id,
        status = status,
        startedAt = "2026-12-23 10:00:00",
        finishedAt = null,
        durationMs = 0,
        log = emptyList()
    )
}
