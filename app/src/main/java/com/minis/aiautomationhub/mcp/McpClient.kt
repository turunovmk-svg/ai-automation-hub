package com.minis.aiautomationhub.mcp

import kotlinx.coroutines.CancellationException

/**
 * Единый интерфейс MCP-клиента для AI Automation Hub.
 *
 * Предоставляет:
 * - создание/изменение/удаление MCP-подключений,
 * - handshake и проверку совместимости,
 * - обнаружение инструментов (tools/list),
 * - вызов инструментов (tools/call),
 * - отслеживание состояния подключений.
 *
 * Реализация должна использовать transport-абстракцию (HttpMcpTransport)
 * и не знать о UI напрямую.
 */
interface McpClient {

    /**
     * Подключиться к MCP-серверу и выполнить handshake.
     *
     * @param config конфигурация сервера
     * @return результат подключения
     */
    suspend fun connect(config: McpServerConfig): McpConnectionResult

    /**
     * Отключиться от сервера и завершить сессию.
     */
    suspend fun disconnect(serverId: String)

    /**
     * Получить список доступных инструментов с сервера.
     *
     * @param serverId идентификатор сервера
     * @return список инструментов или ошибка
     */
    suspend fun listTools(serverId: String): McpToolsResult

    /**
     * Вызвать инструмент на сервере.
     *
     * @param serverId идентификатор сервера
     * @param toolName исходное имя инструмента из протокола (без перевода)
     * @param arguments аргументы вызова (соответствуют inputSchema)
     * @return результат вызова
     */
    suspend fun callTool(
        serverId: String,
        toolName: String,
        arguments: Map<String, Any>
    ): McpToolCallResult

    /**
     * Получить текущее состояние подключения сервера.
     */
    fun getConnectionState(serverId: String): McpConnectionState

    /**
     * Получить список всех известных серверов и их состояний.
     */
    fun listConnections(): List<McpConnectionRecord>

    /**
     * Получить конфигурацию сервера по id.
     */
    fun getServerConfig(serverId: String): McpServerConfig?

    /**
     * Обновить конфигурацию сервера (имя, URL, токен, заголовки).
     * Не переподключает автоматически.
     */
    fun updateServerConfig(config: McpServerConfig)

    /**
     * Удалить сервер из списка и очистить его состояние.
     * Секретный токен удаляется из безопасного хранилища.
     */
    fun removeServer(serverId: String)

    /**
     * Проверить, подключён ли сервер и готов ли к вызовам инструментов.
     */
    fun isConnected(serverId: String): Boolean =
        getConnectionState(serverId) == McpConnectionState.CONNECTED
}

/**
 * Исключение, когда MCP-клиент не инициализирован.
 */
class McpClientNotInitializedException(message: String) : IllegalStateException(message)

/**
 * Исключение, когда сервер не найден.
 */
class McpServerNotFoundException(serverId: String) :
    IllegalStateException("MCP-сервер не найден: $serverId")
