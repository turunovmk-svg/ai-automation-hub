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
    fun plannerAndCriticReceiveBoundedResearchHandoffWithOriginalTaskProvenance() = runBlocking {
        val descriptions = java.util.concurrent.ConcurrentHashMap<SubAgentRole, String>()
        val provider = object : AiProvider {
            override val name = "handoff-fake"
            override suspend fun generatePlan(task: AiTask) = AiPlanResult.Error("unused", name)
            override suspend fun chat(task: AiTask): AiChatResult {
                val role = SubAgentRole.values().firstOrNull {
                    task.systemInstruction == it.instruction
                } ?: return AiChatResult.Error("unknown role", name)
                descriptions[role] = task.description
                return AiChatResult.Success(
                    when (role) {
                        SubAgentRole.RESEARCHER -> "research finding: dependency X must be checked"
                        SubAgentRole.PLANNER -> "plan based on research"
                        SubAgentRole.CRITIC -> "risk review based on research"
                        SubAgentRole.SYNTHESIZER -> "synthesis"
                    }
                )
            }
        }

        val task = "Составь проверяемый план"
        val result = SubAgentOrchestrator({ provider }).run(task)

        assertEquals(SubAgentRunStatus.COMPLETED, result.status)
        assertEquals(task, descriptions[SubAgentRole.RESEARCHER])
        for (role in listOf(SubAgentRole.PLANNER, SubAgentRole.CRITIC)) {
            val handoff = descriptions[role]
            assertNotNull(handoff)
            assertTrue(handoff!!.contains(task))
            assertTrue(handoff.contains("Отчёт исследователя"))
            assertTrue(handoff.contains("research finding: dependency X must be checked"))
        }
        assertTrue(descriptions[SubAgentRole.PLANNER]!!.length <=
            SubAgentBudget().maxTaskChars + SubAgentBudget().maxSynthesisInputChars)
    }

    @Test
    fun downstreamRolesSeeResearchFailureInsteadOfAnInventedFinding() = runBlocking {
        val plannerDescription = java.util.concurrent.atomic.AtomicReference<String>()
        val provider = object : AiProvider {
            override val name: String = "failure-handoff"
            override suspend fun generatePlan(task: AiTask) = AiPlanResult.Error("unused", name)
            override suspend fun chat(task: AiTask): AiChatResult {
                return when (task.systemInstruction) {
                    SubAgentRole.RESEARCHER.instruction -> AiChatResult.Error("source unavailable", name)
                    SubAgentRole.PLANNER.instruction -> {
                        plannerDescription.set(task.description)
                        AiChatResult.Success("plan with explicit unknown")
                    }
                    SubAgentRole.CRITIC.instruction -> AiChatResult.Success("independent risk review")
                    SubAgentRole.SYNTHESIZER.instruction -> AiChatResult.Success("partial synthesis")
                    else -> AiChatResult.Error("unknown role", name)
                }
            }
        }

        val result = SubAgentOrchestrator({ provider }).run("Проверь интеграцию")

        assertEquals(SubAgentRunStatus.PARTIAL, result.status)
        assertEquals(SubAgentRunStatus.FAILED, result.reports.first().status)
        assertTrue(plannerDescription.get().contains("Статус: FAILED"))
        assertTrue(plannerDescription.get().contains("Ошибка исследователя: source unavailable"))
        assertFalse(plannerDescription.get().contains("research finding"))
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
    fun perAgentTimeoutProducesPartialReportInsteadOfCancellingWholeTeam() = runBlocking {
        val budget = SubAgentBudget(perAgentTimeoutMs = 1_000, totalTimeoutMs = 6_000)
        val result = SubAgentOrchestrator({ role ->
            object : AiProvider {
                override val name = "timeout-${role.name.lowercase()}"
                override suspend fun generatePlan(task: AiTask) = AiPlanResult.Error("unused", name)
                override suspend fun chat(task: AiTask): AiChatResult {
                    if (role == SubAgentRole.RESEARCHER) delay(1_500)
                    return AiChatResult.Success("${role.title} completed")
                }
            }
        }, budget).run("Проверь задачу")

        assertEquals(SubAgentRunStatus.PARTIAL, result.status)
        assertEquals(SubAgentRunStatus.FAILED, result.reports.first { it.role == SubAgentRole.RESEARCHER }.status)
        assertTrue(result.reports.first { it.role == SubAgentRole.RESEARCHER }.error!!.contains("время ожидания"))
        assertEquals(SubAgentRunStatus.COMPLETED, result.reports.first { it.role == SubAgentRole.PLANNER }.status)
        assertEquals(SubAgentRunStatus.COMPLETED, result.reports.first { it.role == SubAgentRole.CRITIC }.status)
        assertNotNull(result.synthesis)
    }

    @Test
    fun synthesizerTimeoutReturnsPartialTeamResultInsteadOfEscapingAsCancellation() = runBlocking {
        val budget = SubAgentBudget(perAgentTimeoutMs = 1_000, totalTimeoutMs = 6_000)
        val result = SubAgentOrchestrator({ role ->
            object : AiProvider {
                override val name = "timeout-${role.name.lowercase()}"
                override suspend fun generatePlan(task: AiTask) = AiPlanResult.Error("unused", name)
                override suspend fun chat(task: AiTask): AiChatResult {
                    if (role == SubAgentRole.SYNTHESIZER) delay(1_500)
                    return AiChatResult.Success("${role.title} completed")
                }
            }
        }, budget).run("Проверь задачу")

        assertEquals(SubAgentRunStatus.PARTIAL, result.status)
        assertEquals(3, result.reports.size)
        assertEquals(null, result.synthesis)
        assertTrue(result.error!!.contains("время ожидания"))
    }

    @Test
    fun synthesisBudgetPreservesEveryRoleStatusAndMarksTruncatedTask() {
        val budget = SubAgentBudget(maxSynthesisInputChars = 1_000)
        val orchestrator = SubAgentOrchestrator({ null }, budget)
        val reports = listOf(
            SubAgentReport(SubAgentRole.RESEARCHER, "r", SubAgentRunStatus.FAILED, "R".repeat(3_000), "research unavailable"),
            SubAgentReport(SubAgentRole.PLANNER, "p", SubAgentRunStatus.COMPLETED, "P".repeat(3_000)),
            SubAgentReport(SubAgentRole.CRITIC, "c", SubAgentRunStatus.PARTIAL, "C".repeat(3_000), "critic partial")
        )

        val input = orchestrator.buildSynthesisInput("T".repeat(8_000), reports)

        assertTrue(input.length <= budget.maxSynthesisInputChars)
        assertTrue(input.contains("[Задача сокращена]"))
        assertTrue(input.contains("### Исследователь — FAILED"))
        assertTrue(input.contains("### Планировщик — COMPLETED"))
        assertTrue(input.contains("### Критик — PARTIAL"))
        assertTrue(input.contains("Ошибка: research unavailable"))
        assertTrue(input.contains("Ошибка: critic partial"))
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
