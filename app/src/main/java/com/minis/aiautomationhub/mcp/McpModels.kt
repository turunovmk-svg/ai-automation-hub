package com.minis.aiautomationhub.mcp

import java.time.Instant

/**
 * Транспортные механизмы MCP, поддерживаемые на Android.
 *
 * stdio deliberately НЕ поддерживается: на Android нет надёжного механизма
 * запуска произвольного дочернего процесса с管道ми (stdin/stdout), который
 * работал бы стабильно во всех целевых версиях (minSdk 26). Поддерживается
 * только Streamable HTTP (HTTP POST + заголовок Mcp-Session-Id).
 */
enum class McpTransportType {
    HTTP,
    /** stdio зарезервировано для будущего, но не реализовано на Android. */
    STDIO_UNSUPPORTED
}

/**
 * Состояние MCP-подключения.
 */
enum class McpConnectionState {
    /** Сервер не подключён. */
    DISCONNECTED,
    /** Идёт установка соединения и handshake. */
    CONNECTING,
    /** Подключено, handshake пройден, инструменты доступны. */
    CONNECTED,
    /** Авторизация не пройдена (401/403 при handshake или вызове инструмента). */
    AUTH_FAILED,
    /** Ошибка сети, протокола или валидации. */
    ERROR
}

/**
 * Конфигурация MCP-сервера.
 *
 * [url] — адрес MCP-эндпоинта (HTTPS, без учётных данных в пути).
 * [bearerToken] — если задан, отправляется как Authorization: Bearer <token>.
 * [extraHeaders] — дополнительные заголовки (кроме Authorization, который управляется отдельно).
 * [enabled] — включён ли сервер в списке.
 * [boundServer] — сервер, к которому привязаны авторизационные заголовки (для ServerBinding).
 */
data class McpServerConfig(
    val id: String,
    val name: String,
    val transport: McpTransportType = McpTransportType.HTTP,
    val url: String,
    val bearerToken: String? = null,
    val extraHeaders: Map<String, String> = emptyMap(),
    val enabled: Boolean = true,
    val boundServer: String? = null,
    val createdAt: Instant = Instant.now()
)

/**
 * Результат подключения к MCP-серверу.
 */
sealed class McpConnectionResult {
    data class Success(
        val serverId: String,
        val protocolVersion: String,
        val serverName: String?,
        val serverVersion: String?,
        val capabilities: McpServerCapabilities
    ) : McpConnectionResult()
    data class Error(
        val serverId: String,
        val message: String,
        val state: McpConnectionState = McpConnectionState.ERROR
    ) : McpConnectionResult()
    data class AuthFailed(
        val serverId: String,
        val message: String
    ) : McpConnectionResult()
}

/**
 * Возможности MCP-сервера (из initialize-ответа).
 */
data class McpServerCapabilities(
    val tools: Boolean = false,
    val resources: Boolean = false,
    val prompts: Boolean = false,
    val logging: Boolean = false
)

/**
 * Инструмент, обнаруженный через MCP discovery.
 *
 * [name] — исходное имя инструмента из протокола (без перевода/изменения).
 * [inputSchema] — JSON-схема аргументов (как вернул сервер).
 */
data class McpTool(
    val name: String,
    val description: String?,
    val inputSchema: Map<String, Any>?,
    val serverId: String,
    /** Время обнаружения инструмента. */
    val discoveredAt: Instant = Instant.now()
)

/**
 * Результат получения списка инструментов.
 */
sealed class McpToolsResult {
    data class Success(val tools: List<McpTool>) : McpToolsResult()
    data class Error(val message: String, val state: McpConnectionState = McpConnectionState.ERROR) : McpToolsResult()
    data class AuthFailed(val message: String) : McpToolsResult()
}

/**
 * Результат вызова инструмента.
 */
sealed class McpToolCallResult {
    data class Success(val output: Any?, val isError: Boolean = false) : McpToolCallResult()
    data class Error(val message: String, val state: McpConnectionState = McpConnectionState.ERROR) : McpToolCallResult()
    data class AuthFailed(val message: String) : McpToolCallResult()
}

/**
 * MCP-ошибка (из JSON-RPC error или HTTP status).
 */
data class McpError(
    val code: Int,
    val message: String,
    val data: Any? = null
)

/**
 * Запись о подключении для Activity Log / UI.
 */
data class McpConnectionRecord(
    val serverId: String,
    val name: String,
    val url: String,
    val state: McpConnectionState,
    val toolCount: Int = 0,
    val lastConnectedAt: Instant? = null,
    val lastError: String? = null
)
