package com.minis.aiautomationhub.ui

import com.minis.aiautomationhub.script.ExecutionRecord
import com.minis.aiautomationhub.persistent.PersistentTaskSnapshot
import com.minis.aiautomationhub.persistent.PersistentTaskState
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

    @Test
    fun pollingContinuesOnlyForStatesThatCanChangeInTheBackground() {
        assertEquals(true, shouldPollPersistentTasks(listOf(persistentTask(PersistentTaskState.RUNNING))))
        assertEquals(true, shouldPollPersistentTasks(listOf(persistentTask(PersistentTaskState.PAUSE_REQUESTED))))
        val nonPollingStates = listOf(
            PersistentTaskState.IDLE, PersistentTaskState.PAUSED, PersistentTaskState.WAITING_APPROVAL,
            PersistentTaskState.RECOVERY_REQUIRED, PersistentTaskState.COMPLETED,
            PersistentTaskState.FAILED, PersistentTaskState.STOPPED
        )
        nonPollingStates.forEach { state ->
            assertEquals("Polling should stop for $state", false, shouldPollPersistentTasks(listOf(persistentTask(state))))
        }
    }

    @Test
    fun everyPersistentTaskStateHasAReadableLocalizedLabel() {
        val labels = PersistentTaskState.values().map(::persistentTaskStateLabel)
        assertEquals(PersistentTaskState.values().size, labels.size)
        labels.forEach { label ->
            assertEquals(false, label.isBlank())
            assertEquals(false, label in PersistentTaskState.values().map { it.name })
        }
        assertEquals(labels.size, labels.toSet().size)
    }

    private fun persistentTask(state: PersistentTaskState) = PersistentTaskSnapshot(
        taskId = "task-test", state = state, revision = 1, completedSteps = 1,
        limits = com.minis.aiautomationhub.persistent.PersistentTaskLimits(maxSteps = 10, deadlineAtEpochMs = 100_000L),
        updatedAtEpochMs = 1_000L,
        pendingApprovalId = if (state == PersistentTaskState.WAITING_APPROVAL) "approval-test" else null
    )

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
