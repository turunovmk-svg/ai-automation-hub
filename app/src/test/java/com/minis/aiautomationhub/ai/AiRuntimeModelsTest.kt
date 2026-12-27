package com.minis.aiautomationhub.ai

import com.minis.aiautomationhub.script.ScriptStep
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AiRuntimeModelsTest {

    @Test
    fun `ai message creation`() {
        val msg = AiMessage(AiRole.User, "привет")
        assertEquals(AiRole.User, msg.role)
        assertEquals("привет", msg.text)
        assertTrue(msg.timestampMs > 0)
    }

    @Test
    fun `ai task defaults`() {
        val task = AiTask(description = "сделай что-то")
        assertEquals("сделай что-то", task.description)
        assertTrue(task.allowedTools.isEmpty())
        assertTrue(task.context.isEmpty())
        assertNull(task.systemInstruction)
        assertEquals(50, task.maxSteps)
        assertEquals(120_000, task.timeoutMs)
    }

    @Test
    fun `ai task custom values`() {
        val task = AiTask(
            description = "задача",
            allowedTools = setOf("http.request"),
            context = listOf(AiMessage(AiRole.User, "контекст")),
            systemInstruction = "инструкция",
            maxSteps = 10,
            timeoutMs = 30_000
        )
        assertEquals(10, task.maxSteps)
        assertEquals(30_000, task.timeoutMs)
        assertEquals("инструкция", task.systemInstruction)
        assertTrue(task.allowedTools.contains("http.request"))
    }

    @Test
    fun `ai plan from script definition`() {
        val script = com.minis.aiautomationhub.script.ScriptDefinition(
            id = "sd-1",
            name = "Тест",
            steps = listOf(ScriptStep.Log(message = "лог"))
        )
        val plan = AiPlan.fromScriptDefinition(script)
        assertEquals("sd-1", plan.id)
        assertEquals("Тест", plan.name)
        assertEquals(1, plan.steps.size)
        assertEquals(AiPlanSource.AI_GENERATED, plan.source)
    }

    @Test
    fun `ai task result factory methods`() {
        val completed = AiTaskResult.completed("id", "ответ")
        assertEquals(AiTaskStatus.Completed, completed.status)
        assertEquals("ответ", completed.finalAnswer)
        assertFalse(completed.cancelled)

        val withTools = AiTaskResult.completedWithTools(
            taskId = "id",
            toolResults = listOf(com.minis.aiautomationhub.script.ToolResult.success(output = "ok")),
            executionResult = com.minis.aiautomationhub.script.ExecutionResult(
                status = com.minis.aiautomationhub.script.ScriptStatus.COMPLETED
            )
        )
        assertEquals(AiTaskStatus.Completed, withTools.status)
        assertEquals(1, withTools.toolResults.size)

        val failed = AiTaskResult.failed("id", "ошибка")
        assertEquals(AiTaskStatus.Failed, failed.status)
        assertEquals("ошибка", failed.error)

        val cancelled = AiTaskResult.cancelled("id")
        assertEquals(AiTaskStatus.Cancelled, cancelled.status)
        assertTrue(cancelled.cancelled)
    }

    @Test
    fun `ai tool model`() {
        val tool = AiTool(
            name = "test.tool",
            description = "описание",
            requiresConfirmation = true,
            isDangerous = true
        )
        assertEquals("test.tool", tool.name)
        assertEquals("описание", tool.description)
        assertTrue(tool.requiresConfirmation)
        assertTrue(tool.isDangerous)
    }

    @Test
    fun `ai tool call model`() {
        val call = AiToolCall(toolName = "http.request", arguments = mapOf("url" to "https://x"))
        assertEquals("http.request", call.toolName)
        assertEquals("https://x", call.arguments["url"])
        assertFalse(call.requiresConfirmation)
    }

    @Test
    fun `ai resource limits defaults`() {
        val limits = AiResourceLimits()
        assertEquals(50, limits.maxSteps)
        assertEquals(3, limits.maxRetriesPerStep)
        assertEquals(120_000, limits.timeoutMs)
        assertEquals(8_000, limits.maxContextTokens)
    }

    @Test
    fun `ai activity record`() {
        val record = AiActivityRecord(
            id = "rec-1",
            taskId = "task-1",
            status = AiActivityStatus.Running,
            startedAt = System.currentTimeMillis()
        )
        assertEquals("rec-1", record.id)
        assertEquals(AiActivityStatus.Running, record.status)
        assertNull(record.finishedAt)
        assertNull(record.result)
    }

    @Test
    fun `ai provider error message`() {
        val err = AiProviderError("сообщение", "провайдер")
        assertEquals("сообщение", err.message)
        assertEquals("провайдер", err.provider)
    }
}
