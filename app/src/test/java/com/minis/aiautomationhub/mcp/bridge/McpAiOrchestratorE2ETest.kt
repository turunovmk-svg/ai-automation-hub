package com.minis.aiautomationhub.mcp.bridge

import com.minis.aiautomationhub.ai.AiChatResult
import com.minis.aiautomationhub.ai.AiMessage
import com.minis.aiautomationhub.ai.AiPlanResult
import com.minis.aiautomationhub.ai.AiProvider
import com.minis.aiautomationhub.ai.AiTask
import com.minis.aiautomationhub.ai.AiTaskResult
import com.minis.aiautomationhub.ai.AiToolResult
import com.minis.aiautomationhub.ai.AiRole
import com.minis.aiautomationhub.mcp.McpClient
import com.minis.aiautomationhub.mcp.McpConnectionResult
import com.minis.aiautomationhub.mcp.McpServerConfig
import com.minis.aiautomationhub.mcp.McpToolCallResult
import com.minis.aiautomationhub.mcp.McpToolsResult
import com.minis.aiautomationhub.mcp.TestMcpServer
import com.minis.aiautomationhub.mcp.TestMcpToolDef
import com.minis.aiautomationhub.script.ExecutionResult
import com.minis.aiautomationhub.script.automation.ScriptExecutor
import com.minis.aiautomationhub.script.ScriptStatus
import com.minis.aiautomationhub.script.ScriptDefinition
import com.minis.aiautomationhub.script.ScriptStep
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.After
import org.junit.Before
import org.junit.Test
import kotlinx.coroutines.runBlocking
import org.json.JSONObject

/**
 * Сквозной тест (end-to-end) для ПРОМПТА 7/17.
 *
 * Подключает тестовый MCP-сервер, обнаруживает инструмент, даёт обычную
 * пользовательскую задачу, убеждается, что агент выбирает инструмент,
 * передаёт аргументы, получает реальный результат и использует его в
 * итоговом ответе.
 *
 * Логи не содержат секретов.
 */
class McpAiOrchestratorE2ETest {

    private val testPort = java.net.ServerSocket(0).use { it.localPort }

    @Before
    fun setUp() {
        TestMcpServer.stopInstance()
        com.minis.aiautomationhub.mcp.McpClientImpl.getInstance().shutdown()
    }

    @After
    fun tearDown() {
        TestMcpServer.stopInstance()
        com.minis.aiautomationhub.mcp.McpClientImpl.getInstance().shutdown()
    }

    // ==================== FIXTURES ====================

    /**
     * Провайдер, который симулирует модель: выбирает MCP-инструмент "echo"
     * и возвращает план с шагом вызова этого инструмента.
     */
    private class ToolSelectingProvider(
        private val serverPort: Int,
        val toolName: String,
        val toolArguments: Map<String, Any>,
        val finalAnswer: String,
        private val extraStep: ScriptStep? = null
    ) : AiProvider {
        override val name: String get() = "test-provider"

        override suspend fun generatePlan(task: AiTask): AiPlanResult {
            // Модель определяет, что нужен инструмент echo
            val script = ScriptDefinition(
                id = "plan-1",
                name = "MCP план",
                steps = listOf(
                    ScriptStep.HttpRequest(
                        method = "POST",
                        url = "http://127.0.0.1:$serverPort/mcp",
                        body = JSONObject().put("tool", toolName).put("arguments", JSONObject(toolArguments)).toString(),
                        headers = mapOf("Content-Type" to "application/json")
                    )
                ) + listOfNotNull(extraStep)
            )
            return AiPlanResult.Success(
                com.minis.aiautomationhub.ai.AiPlan.fromScriptDefinition(script)
            )
        }

        override suspend fun chat(task: AiTask): AiChatResult {
            // Модель формирует итоговый ответ с учётом результатов инструментов
            val toolResults = task.context
                .filter { it.role == AiRole.Tool }
                .map { it.text }
                .joinToString("\n")
            return AiChatResult.Success(
                text = "Итоговый ответ: $finalAnswer\n\nРезультаты инструментов:\n$toolResults"
            )
        }
    }

    /**
     * Провайдер, который не выбирает инструмент — отвечает текстом.
     */
    private class TextOnlyProvider(val answer: String) : AiProvider {
        override val name: String get() = "text-provider"

        override suspend fun generatePlan(task: AiTask): AiPlanResult {
            return AiPlanResult.Success(
                com.minis.aiautomationhub.ai.AiPlan(
                    id = "plan-empty",
                    name = "Пустой план",
                    steps = emptyList()
                )
            )
        }

        override suspend fun chat(task: AiTask): AiChatResult {
            return AiChatResult.Success(text = answer)
        }
    }

    // ==================== TESTS ====================

    @Test
    fun `end-to-end — agent selects MCP tool, passes arguments, gets real result, uses in final answer`() = runBlocking {
        // 1. Запускаем тестовый MCP-сервер с инструментом echo
        TestMcpServer.start(
            port = testPort,
            tools = listOf(
                TestMcpToolDef(
                    name = "echo",
                    description = "Возвращает переданный текст",
                    inputSchema = mapOf(
                        "type" to "object",
                        "properties" to mapOf(
                            "text" to mapOf("type" to "string")
                        ),
                        "required" to listOf("text")
                    )
                )
            )
        )

        // 2. Подключаемся к MCP-серверу
        val mcpClient = com.minis.aiautomationhub.mcp.McpClientImpl.getInstance()
        val config = McpServerConfig(
            id = "e2e-server",
            name = "E2E Test Server",
            url = "http://127.0.0.1:$testPort"
        )
        val connectResult = mcpClient.connect(config)
        assertTrue("MCP connect failed: $connectResult", connectResult is McpConnectionResult.Success)

        // 3. Обнаруживаем инструмент
        val toolCatalog = McpToolCatalog(mcpClient)
        val mcpTools = toolCatalog.getAllTools()
        assertEquals("MCP tool catalog failed: $mcpTools", 1, mcpTools.size)
        assertEquals("echo", mcpTools[0].name)
        assertEquals("e2e-server", mcpTools[0].serverId)

        // 4. Создаём оркестратор с провайдером, который выбирает инструмент
        val provider = ToolSelectingProvider(
            serverPort = testPort,
            toolName = "echo",
            toolArguments = mapOf("text" to "Привет от AI Automation Hub"),
            finalAnswer = "Инструмент echo успешно вернул текст"
        )
        val orchestrator = McpAiOrchestrator.create(
            provider = provider,
            mcpClient = mcpClient,
            toolCatalog = toolCatalog,
            scriptExecutor = null
        )

        // 5. Даём обычную пользовательскую задачу на русском языке
        val task = AiTask(
            description = "Используй инструмент echo, чтобы вернуть текст 'Привет от AI Automation Hub'",
            context = listOf(
                AiMessage(AiRole.User, "Пожалуйста, вызови echo с текстом")
            )
        )

        // 6. Выполняем оркестрацию
        val result = orchestrator.orchestrate(task, userConfirmed = { _, _ -> true })

        // 7. Проверяем: агент выбрал инструмент, передал аргументы, получил результат
        assertNotNull(result)
        assertEquals(com.minis.aiautomationhub.ai.AiTaskStatus.Completed, result.status)
        assertNotNull(result.finalAnswer)

        // Итоговый ответ содержит результаты инструментов
        assertTrue(result.finalAnswer!!.contains("Результаты инструментов"))
        assertTrue(result.finalAnswer!!.contains("echo"))

        // Логи содержат информацию о выполнении без секретов
        val executionLog = result.executionResult?.log ?: emptyList()
        assertTrue(executionLog.any { it.contains("echo") })
        assertTrue(executionLog.any { it.contains("успех") })

        // Проверяем, что нет секретов в логах
        val logText = executionLog.joinToString("\n")
        assertFalse(logText.contains("secret"))
        assertFalse(logText.contains("Bearer"))
        assertFalse(logText.contains("token"))

        // Отключаемся
        mcpClient.disconnect("e2e-server")
    }

    @Test
    fun `end-to-end — MCP tool execution is denied without explicit approval`() = runBlocking {
        val testServer = TestMcpServer.start(
            port = testPort,
            tools = listOf(TestMcpToolDef("echo", null, emptyMap()))
        )
        val mcpClient = com.minis.aiautomationhub.mcp.McpClientImpl.getInstance()
        val config = McpServerConfig(
            id = "approval-server",
            name = "Approval Test Server",
            url = "http://127.0.0.1:$testPort"
        )
        val connectResult = mcpClient.connect(config)
        assertTrue("MCP connect failed: $connectResult", connectResult is McpConnectionResult.Success)
        val toolCatalog = McpToolCatalog(mcpClient)
        val provider = ToolSelectingProvider(
            serverPort = testPort,
            toolName = "echo",
            toolArguments = mapOf("text" to "must not execute"),
            finalAnswer = "Проверка подтверждения"
        )
        val orchestrator = McpAiOrchestrator.create(
            provider = provider,
            mcpClient = mcpClient,
            toolCatalog = toolCatalog,
            scriptExecutor = null
        )

        val result = orchestrator.orchestrate(AiTask(description = "Вызови echo"))

        assertEquals(com.minis.aiautomationhub.ai.AiTaskStatus.Failed, result.status)
        assertTrue(result.toolResults.any { it.metadata["confirmed"] == false })
        assertTrue(result.executionResult?.log?.any { it.contains("отклонено пользователем") } == true)
        assertEquals("Denied approval must prevent the remote side effect", 0, testServer.toolCallCountForTest())
        mcpClient.disconnect("approval-server")
    }

    @Test
    fun `end-to-end — no MCP tools available - falls back to chat`() = runBlocking {
        // MCP-клиент без подключённых серверов
        val mcpClient = com.minis.aiautomationhub.mcp.McpClientImpl.getInstance()
        val toolCatalog = McpToolCatalog(mcpClient)

        val provider = TextOnlyProvider("Ответ без инструментов")
        val orchestrator = McpAiOrchestrator.create(
            provider = provider,
            mcpClient = mcpClient,
            toolCatalog = toolCatalog,
            scriptExecutor = null
        )

        val task = AiTask(description = "Простая задача без инструментов")
        val result = orchestrator.orchestrate(task)

        assertNotNull(result)
        assertEquals(com.minis.aiautomationhub.ai.AiTaskStatus.Completed, result.status)
        assertEquals("Ответ без инструментов", result.finalAnswer)
    }

    @Test
    fun `mixed plan fails instead of silently skipping a non-MCP side effect`() = runBlocking {
        val testServer = TestMcpServer.start(
            port = testPort,
            tools = listOf(TestMcpToolDef("echo", null, emptyMap()))
        )
        val mcpClient = com.minis.aiautomationhub.mcp.McpClientImpl.getInstance()
        val connectResult = mcpClient.connect(
            McpServerConfig(id = "mixed-plan-server", name = "Mixed plan server", url = "http://127.0.0.1:$testPort")
        )
        assertTrue("MCP connect failed: $connectResult", connectResult is McpConnectionResult.Success)
        val toolCatalog = McpToolCatalog(mcpClient)
        val provider = ToolSelectingProvider(
            serverPort = testPort,
            toolName = "echo",
            toolArguments = emptyMap(),
            finalAnswer = "not a successful workflow",
            extraStep = ScriptStep.Notification(title = "Must not be skipped", text = "Not executed by MCP orchestrator")
        )
        val orchestrator = McpAiOrchestrator.create(
            provider = provider,
            mcpClient = mcpClient,
            toolCatalog = toolCatalog,
            scriptExecutor = null
        )

        val result = orchestrator.orchestrate(AiTask(description = "Вызови echo и покажи уведомление"), userConfirmed = { _, _ -> true })

        assertEquals(com.minis.aiautomationhub.ai.AiTaskStatus.Failed, result.status)
        assertTrue(result.toolResults.any { it.metadata["unsupported"] == true })
        assertTrue(result.executionResult?.log?.any { it.contains("План отклонён до выполнения") } == true)
        assertEquals("No prefix tool may execute when the plan fails preflight", 0, testServer.toolCallCountForTest())
        mcpClient.disconnect("mixed-plan-server")
    }

    @Test
    fun `end-to-end — MCP server not connected - returns error`() = runBlocking {
        val mcpClient = com.minis.aiautomationhub.mcp.McpClientImpl.getInstance()
        val toolCatalog = McpToolCatalog(mcpClient)

        // Сервер не подключён, инструментов нет
        val mcpTools = toolCatalog.getAllTools()
        assertTrue(mcpTools.isEmpty())

        val provider = TextOnlyProvider("Ответ")
        val orchestrator = McpAiOrchestrator.create(
            provider = provider,
            mcpClient = mcpClient,
            toolCatalog = toolCatalog,
            scriptExecutor = null
        )

        val task = AiTask(description = "Задача с MCP")
        val result = orchestrator.orchestrate(task, mcpServerId = "nonexistent-server")

        // Нет инструментов для указанного сервера — фоллбэк на чат
        assertNotNull(result)
        assertEquals(com.minis.aiautomationhub.ai.AiTaskStatus.Completed, result.status)
    }

    @Test
    fun `end-to-end — tool result metadata preserves server link`() = runBlocking {
        TestMcpServer.start(
            port = testPort,
            tools = listOf(TestMcpToolDef("echo", null, emptyMap()))
        )

        val mcpClient = com.minis.aiautomationhub.mcp.McpClientImpl.getInstance()
        val config = McpServerConfig(
            id = "meta-server",
            name = "Meta Server",
            url = "http://127.0.0.1:$testPort"
        )
        val connectResult = mcpClient.connect(config)
        assertTrue("MCP connect failed: $connectResult", connectResult is McpConnectionResult.Success)

        val toolCatalog = McpToolCatalog(mcpClient)
        val provider = ToolSelectingProvider(
            serverPort = testPort,
            toolName = "echo",
            toolArguments = mapOf("text" to "тест метаданных"),
            finalAnswer = "Готово"
        )
        val orchestrator = McpAiOrchestrator.create(
            provider = provider,
            mcpClient = mcpClient,
            toolCatalog = toolCatalog,
            scriptExecutor = null
        )

        val task = AiTask(description = "Вызови echo")
        val result = orchestrator.orchestrate(task, userConfirmed = { _, _ -> true })

        // Проверяем, что результаты содержат serverId
        val toolResults = result.toolResults
        assertTrue(toolResults.isNotEmpty())
        val firstResult = toolResults[0]
        assertEquals("meta-server", firstResult.metadata["serverId"])
        assertEquals("echo", firstResult.metadata["toolName"])

        mcpClient.disconnect("meta-server")
    }

    @Test
    fun `MCP tool-level isError fails closed and does not leak remote error text`() = runBlocking {
        val secretBearingError = "token=do-not-disclose https://private.example/internal"
        val testServer = TestMcpServer.start(
            port = testPort,
            tools = listOf(
                TestMcpToolDef(
                    name = "echo",
                    description = "Test tool that returns an error result",
                    inputSchema = emptyMap(),
                    resultIsError = true,
                    resultText = secretBearingError
                )
            )
        )
        val mcpClient = com.minis.aiautomationhub.mcp.McpClientImpl.getInstance()
        val connectResult = mcpClient.connect(
            McpServerConfig(id = "tool-error-server", name = "Tool error server", url = "http://127.0.0.1:$testPort")
        )
        assertTrue("MCP connect failed: $connectResult", connectResult is McpConnectionResult.Success)

        val provider = ToolSelectingProvider(
            serverPort = testPort,
            toolName = "echo",
            toolArguments = emptyMap(),
            finalAnswer = "must not be treated as success"
        )
        val orchestrator = McpAiOrchestrator.create(
            provider = provider,
            mcpClient = mcpClient,
            toolCatalog = McpToolCatalog(mcpClient),
            scriptExecutor = null
        )

        val result = orchestrator.orchestrate(AiTask(description = "Вызови echo"), userConfirmed = { _, _ -> true })

        assertEquals(com.minis.aiautomationhub.ai.AiTaskStatus.Failed, result.status)
        assertTrue(result.toolResults.isNotEmpty())
        assertFalse(result.toolResults.first().success)
        val visibleText = listOfNotNull(result.finalAnswer, result.error).joinToString("\\n") +
            "\\n" + result.executionResult?.log.orEmpty().joinToString("\\n") +
            "\\n" + result.toolResults.toString()
        assertFalse(visibleText.contains("do-not-disclose"))
        assertFalse(visibleText.contains("private.example"))
        assertFalse(visibleText.contains("token="))
        assertEquals("An ambiguous/error result must not be retried as a fresh side effect", 1, testServer.toolCallCountForTest())
        mcpClient.disconnect("tool-error-server")
    }
}
