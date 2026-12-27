package com.minis.aiautomationhub.mcp.bridge

import com.minis.aiautomationhub.ai.AiTool
import com.minis.aiautomationhub.mcp.McpClient
import com.minis.aiautomationhub.mcp.McpServerConfig
import com.minis.aiautomationhub.mcp.McpTool
import com.minis.aiautomationhub.mcp.McpToolsResult

/**
 * Каталог инструментов MCP для AI Runtime.
 *
 * Обнаруживает инструменты с подключённых MCP-серверов и предоставляет
 * их в формате [AiTool] для промпта AI-провайдера.
 *
 * Исходные имена инструментов сохраняются без изменений — не переводятся,
 * не сокращаются, не модифицируются.
 */
class McpToolCatalog(private val mcpClient: McpClient) {

    /**
     * Получает все инструменты со всех подключённых MCP-серверов.
     *
     * Возвращает список [AiTool] с описаниями, подходящими для промпта.
     * Каждый инструмент помечает, к какому серверу он относится.
     */
    suspend fun getAllTools(): List<McpToolDescriptor> {
        val descriptors = mutableListOf<McpToolDescriptor>()
        val connections = mcpClient.listConnections()

        for (conn in connections) {
            if (conn.state != com.minis.aiautomationhub.mcp.McpConnectionState.CONNECTED) continue

            val toolsResult = mcpClient.listTools(conn.serverId)
            if (toolsResult is com.minis.aiautomationhub.mcp.McpToolsResult.Success) {
                for (tool in toolsResult.tools) {
                    descriptors.add(
                        McpToolDescriptor(
                            name = tool.name,
                            description = tool.description,
                            inputSchema = tool.inputSchema,
                            serverId = tool.serverId,
                            serverName = conn.name,
                            aiTool = toAiTool(tool, conn.serverId)
                        )
                    )
                }
            }
        }

        return descriptors
    }

    /**
     * Находит инструмент по исходному имени и серверу.
     */
    fun findTool(tools: List<McpToolDescriptor>, serverId: String, toolName: String): McpToolDescriptor? {
        return tools.firstOrNull { it.serverId == serverId && it.name == toolName }
    }

    /**
     * Формирует текстовое описание всех инструментов для промпта провайдера.
     * Не содержит секретов, только имена и схемы.
     */
    fun descriptionForPrompt(tools: List<McpToolDescriptor>): String {
        if (tools.isEmpty()) {
            return "Доступных MCP-инструментов нет."
        }
        return tools.joinToString("\n") { tool ->
            val schemaStr = tool.inputSchema?.toString() ?: "{}"
            "- ${tool.name} (сервер: ${tool.serverName}): ${tool.description ?: "без описания"}" +
                "\n  Аргументы: $schemaStr"
        }
    }

    private fun toAiTool(tool: McpTool, serverId: String): AiTool {
        return AiTool(
            name = tool.name,
            description = tool.description ?: "MCP-инструмент от сервера $serverId",
            inputSchema = tool.inputSchema,
            requiresConfirmation = true, // MCP-инструменты требуют подтверждения пользователя
            isDangerous = false
        )
    }
}

/**
 * Дескриптор инструмента MCP с привязкой к серверу.
 */
data class McpToolDescriptor(
    /** Исходное имя инструмента из протокола MCP (без перевода). */
    val name: String,
    /** Описание инструмента от сервера. */
    val description: String?,
    /** JSON-схема аргументов от сервера. */
    val inputSchema: Map<String, Any>?,
    /** Идентификатор MCP-сервера. */
    val serverId: String,
    /** Имя сервера для отображения в UI. */
    val serverName: String,
    /** Эквивалент в формате AiTool для промпта. */
    val aiTool: AiTool
)
