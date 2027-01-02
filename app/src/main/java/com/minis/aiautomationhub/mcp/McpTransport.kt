package com.minis.aiautomationhub.mcp

import kotlinx.coroutines.CancellationException

/**
 * Транспорт MCP: отправка сообщений и получение ответов.
 *
 * Реализация должна обеспечивать:
 * - отправку JSON-RPC запросов и уведомлений,
 * - ожидание ответа с тайм-аутом,
 * - обработку обрыва соединения и отмены.
 *
 * На Android поддерживается только HTTP-транспорт (Streamable HTTP).
 * stdio не поддерживается — нет механизма запуска дочернего процесса.
 */
interface McpTransport {

    /**
     * Имя транспорта (для логов и отладки).
     */
    val name: String

    /**
     * Подключиться к серверу. Должен выполнять handshake (initialize + initialized).
     *
     * @param config конфигурация сервера
     * @param timeoutMs тайм-аут подключения
     * @param isCancelled функция проверки отмены
     * @return результат подключения с возможностями сервера
     */
    suspend fun connect(
        config: McpServerConfig,
        timeoutMs: Long,
        isCancelled: () -> Boolean
    ): McpConnectionResult.Success

    /**
     * Отправить уведомление без ожидания ответа.
     */
    suspend fun sendNotification(
        method: String,
        params: Map<String, Any>? = null,
        timeoutMs: Long,
        isCancelled: () -> Boolean
    )

    /**
     * Отправить запрос и дождаться ответа.
     */
    suspend fun sendRequest(
        method: String,
        params: Map<String, Any>? = null,
        timeoutMs: Long,
        isCancelled: () -> Boolean
    ): Any?

    /**
     * Закрыть транспорт (завершить сессию).
     */
    suspend fun close()
}

/**
 * Результат handshake от сервера.
 */
data class McpHandshakeResult(
    val protocolVersion: String,
    val serverName: String?,
    val serverVersion: String?,
    val capabilities: McpServerCapabilities
)

/**
 * Исключение отмены MCP-операции.
 */
class McpCancellationException(message: String) : CancellationException(message)
