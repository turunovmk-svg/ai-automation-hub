package com.minis.aiautomationhub.ai

import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SubAgentOrchestratorTest {
    private class FakeProvider(private val prefix: String, private val fail: Boolean = false) : AiProvider {
        override val name: String = prefix
        override suspend fun generatePlan(task: AiTask) = AiPlanResult.Error("unused", name)
        override suspend fun chat(task: AiTask): AiChatResult {
            delay(15)
            if (fail) return AiChatResult.Error("provider failure", name)
            return AiChatResult.Success(prefix + ":" + task.systemInstruction?.take(30) + ":" + task.description.take(60))
        }
    }

    @Test
    fun runsIsolatedRolePromptsAndSynthesizesBoundedReports() = runBlocking {
        val provider = FakeProvider("fake")
        val result = SubAgentOrchestrator({ provider }).run("Сравни два способа решения задачи")
        assertEquals(SubAgentRunStatus.COMPLETED, result.status)
        assertEquals(3, result.reports.size)
        assertEquals(3, result.reports.map { it.role }.distinct().size)
        assertNotNull(result.synthesis)
        assertTrue(result.synthesis!!.contains("fake"))
        assertTrue(result.reports.all { it.text.length <= SubAgentBudget().maxAgentOutputChars })
    }

    @Test
    fun failedRoleDoesNotInventSuccessAndTeamReturnsPartialResult() = runBlocking {
        val result = SubAgentOrchestrator({ role ->
            if (role == SubAgentRole.CRITIC) FakeProvider("critic", fail = true) else FakeProvider(role.name)
        }).run("Проверь идею")
        assertEquals(SubAgentRunStatus.PARTIAL, result.status)
        assertEquals(1, result.reports.count { it.status == SubAgentRunStatus.FAILED })
        assertNotNull(result.synthesis)
    }

    @Test
    fun refusesEmptyOrOversizedTasksAndInvalidBudgets() = runBlocking {
        val orchestrator = SubAgentOrchestrator({ FakeProvider("fake") })
        assertTrue(runCatching { runBlocking { orchestrator.run(" ") } }.isFailure)
        assertTrue(runCatching { runBlocking { orchestrator.run("x".repeat(8001)) } }.isFailure)
        assertFalse(SubAgentBudget(maxParallelAgents = 4).isValid())
    }

    @Test
    fun reportsFailureWhenNoProviderCanRunAnyRole() = runBlocking {
        val result = SubAgentOrchestrator({ null }).run("Проверь задачу")
        assertEquals(SubAgentRunStatus.FAILED, result.status)
        assertEquals(null, result.synthesis)
    }
}
