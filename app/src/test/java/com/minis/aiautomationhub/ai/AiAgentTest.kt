package com.minis.aiautomationhub.ai

import com.minis.aiautomationhub.script.ExecutionResult
import com.minis.aiautomationhub.script.ScriptStep
import com.minis.aiautomationhub.script.ScriptStatus
import com.minis.aiautomationhub.script.ToolResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CancellationException
import kotlin.concurrent.withLock

class AiAgentTest {

    // ==================== FIXTURES ====================

    private class FakeProvider(
        val planResult: AiPlanResult,
        val chatResult: AiChatResult,
        override val name: String = "fake"
    ) : AiProvider {
        override suspend fun generatePlan(task: AiTask): AiPlanResult = planResult
        override suspend fun chat(task: AiTask): AiChatResult = chatResult
    }

    private class FakeExecutor(
        val result: ExecutionResult,
        val shouldCancel: Boolean = false
    ) : ScriptExecutor {
        override suspend fun execute(plan: com.minis.aiautomationhub.script.ScriptDefinition): ExecutionResult {
            if (shouldCancel) throw CancellationException("cancelled")
            return result
        }
    }

    private class FakeToken(
        var cancelled: Boolean = false
    ) : CancellationToken {
        override val isCancelled: Boolean get() = cancelled
        override fun throwIfCancelled() {
            if (cancelled) throw CancellationException("cancelled")
        }
    }

    private fun successPlan(steps: Int = 2): AiPlanResult.Success {
        val scriptSteps = (1..steps).map { i ->
            ScriptStep.Log(message = "Шаг $i")
        }
        return AiPlanResult.Success(
            AiPlan(
                id = "plan-1",
                name = "Тестовый план",
                steps = scriptSteps
            )
        )
    }

    private fun successExecution(): ExecutionResult =
        ExecutionResult(
            status = ScriptStatus.COMPLETED,
            toolResults = listOf(ToolResult.success(output = "ok")),
            durationMs = 100
        )

    // ==================== TESTS ====================

    @Test
    fun `provider error returns failed task result`() = runBlockingTest {
        val agent = AiAgent(
            provider = FakeProvider(
                planResult = AiPlanResult.Error(message = "провайдер недоступен", provider = "fake"),
                chatResult = AiChatResult.Error(message = "чат недоступен", provider = "fake")
            ),
            executor = null
        )
        val result = agent.run(AiTask(description = "сделай что-то"))
        assertEquals(AiTaskStatus.Failed, result.status)
        assertNotNull(result.error)
    }

    @Test
    fun `empty plan steps returns completed without execution`() = runBlockingTest {
        val agent = AiAgent(
            provider = FakeProvider(
                planResult = AiPlanResult.Success(AiPlan(id = "p", name = "пустой", steps = emptyList())),
                chatResult = AiChatResult.Error("нет", "fake")
            ),
            executor = null
        )
        val result = agent.run(AiTask(description = "ничего"))
        assertEquals(AiTaskStatus.Completed, result.status)
        assertNotNull(result.finalAnswer)
    }

    @Test
    fun `plan exceeds max steps returns failed`() = runBlockingTest {
        val agent = AiAgent(
            provider = FakeProvider(
                planResult = successPlan(steps = 100),
                chatResult = AiChatResult.Error("нет", "fake")
            ),
            executor = null,
            limits = AiResourceLimits(maxSteps = 10)
        )
        val result = agent.run(AiTask(description = "слишком много шагов"))
        assertEquals(AiTaskStatus.Failed, result.status)
        assertTrue((result.error ?: "").contains("превышает лимит"))
    }

    @Test
    fun `successful plan execution returns completed with tools`() = runBlockingTest {
        val agent = AiAgent(
            provider = FakeProvider(
                planResult = successPlan(steps = 2),
                chatResult = AiChatResult.Error("нет", "fake")
            ),
            executor = FakeExecutor(result = successExecution())
        )
        val result = agent.run(AiTask(description = "выполни план"))
        assertEquals(AiTaskStatus.Completed, result.status)
        assertNotNull(result.executionResult)
        assertEquals(1, result.toolResults.size)
        assertTrue(result.toolResults.first().success)
    }

    @Test
    fun `cancelled execution returns cancelled status`() = runBlockingTest {
        val token = FakeToken(cancelled = true)
        val agent = AiAgent(
            provider = FakeProvider(
                planResult = successPlan(steps = 1),
                chatResult = AiChatResult.Error("нет", "fake")
            ),
            executor = FakeExecutor(result = successExecution()),
            token = token
        )
        val result = agent.run(AiTask(description = "отменено"))
        assertEquals(AiTaskStatus.Cancelled, result.status)
        assertTrue(result.cancelled)
    }

    @Test
    fun `no executor returns plan created but not executed`() = runBlockingTest {
        val agent = AiAgent(
            provider = FakeProvider(
                planResult = successPlan(steps = 1),
                chatResult = AiChatResult.Error("нет", "fake")
            ),
            executor = null
        )
        val result = agent.run(AiTask(description = "без исполнителя"))
        assertEquals(AiTaskStatus.Failed, result.status)
        assertNotNull(result.executionResult)
        assertTrue(result.toolResults.isEmpty())
        assertTrue((result.error ?: "").contains("не настроен"))
        assertTrue((result.executionResult!!.error ?: "").contains("не настроен"))
    }

    @Test
    fun `chat returns text answer without plan`() = runBlockingTest {
        val agent = AiAgent(
            provider = FakeProvider(
                planResult = AiPlanResult.Error("не нужен план", "fake"),
                chatResult = AiChatResult.Success(text = "Привет! Я ассистент.")
            ),
            executor = null
        )
        val result = agent.chat(AiTask(description = "привет"))
        assertEquals(AiTaskStatus.Completed, result.status)
        assertEquals("Привет! Я ассистент.", result.finalAnswer)
    }

    @Test
    fun `chat with empty text returns error`() = runBlockingTest {
        val agent = AiAgent(
            provider = FakeProvider(
                planResult = AiPlanResult.Error("no", "fake"),
                chatResult = AiChatResult.Success(text = "")
            ),
            executor = null
        )
        val result = agent.chat(AiTask(description = "пустой ответ"))
        assertEquals(AiTaskStatus.Failed, result.status)
        assertTrue((result.error ?: "").contains("пустой ответ"))
    }

    @Test
    fun `context is passed to provider`() = runBlockingTest {
        var receivedContext: List<AiMessage>? = null
        val provider = object : AiProvider {
            override val name: String get() = "ctx"
            override suspend fun generatePlan(task: AiTask): AiPlanResult {
                receivedContext = task.context
                return successPlan(steps = 1)
            }
            override suspend fun chat(task: AiTask): AiChatResult = AiChatResult.Error("no", "ctx")
        }
        val agent = AiAgent(provider = provider, executor = null)
        val context = listOf(
            AiMessage(AiRole.User, "ранее"),
            AiMessage(AiRole.Assistant, "ответ ранее")
        )
        agent.run(AiTask(description = "задача", context = context))
        assertNotNull(receivedContext)
        assertEquals(2, receivedContext!!.size)
        assertEquals(AiRole.User, receivedContext!![0].role)
        assertEquals("ранее", receivedContext!![0].text)
    }

    @Test
    fun `system instruction is passed to provider`() = runBlockingTest {
        var receivedInstruction: String? = null
        val provider = object : AiProvider {
            override val name: String get() = "sys"
            override suspend fun generatePlan(task: AiTask): AiPlanResult {
                receivedInstruction = task.systemInstruction
                return successPlan(steps = 1)
            }
            override suspend fun chat(task: AiTask): AiChatResult = AiChatResult.Error("no", "sys")
        }
        val agent = AiAgent(provider = provider, executor = null)
        agent.run(AiTask(description = "задача", systemInstruction = "будь краток"))
        assertEquals("будь краток", receivedInstruction)
    }

    @Test
    fun `task result has correct statuses`() {
        assertEquals(AiTaskStatus.Completed, AiTaskResult.completed("id", "ответ").status)
        assertEquals("ответ", AiTaskResult.completed("id", "ответ").finalAnswer)
        assertEquals(AiTaskStatus.Failed, AiTaskResult.failed("id", "ошибка").status)
        assertEquals("ошибка", AiTaskResult.failed("id", "ошибка").error)
        assertEquals(AiTaskStatus.Cancelled, AiTaskResult.cancelled("id").status)
        assertTrue(AiTaskResult.cancelled("id").cancelled)
    }

    @Test
    fun `ai provider error remains a provider failure not cancellation`() {
        val err = AiProviderError("тест", "провайдер")
        assertEquals("тест", err.message)
        assertEquals("провайдер", err.provider)
        assertFalse(kotlinx.coroutines.CancellationException::class.java.isInstance(err))
    }

    // ==================== HELPERS ====================

    private fun <T> runBlockingTest(block: suspend () -> T): T {
        return kotlinx.coroutines.runBlocking { block() }
    }
}
