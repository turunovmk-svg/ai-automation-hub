package com.minis.aiautomationhub.integration.connectors

import com.minis.aiautomationhub.script.SecretStore
import com.minis.aiautomationhub.script.HttpEngine
import java.net.URI

/**
 * Коннектор для проверки доступности AI-провайдера.
 *
 * Проверяет только connectivity к базовому URL (GET корня) без отправки API-ключа.
 * Не выполняет никаких операций с моделью.
 */
class AiEndpointConnector(
    secretStore: SecretStore,
    httpEngine: HttpEngine = HttpEngine()
) : RestApiConnector(secretStore, httpEngine) {

    override val id: String = "ai-endpoint"
    override val name: String = "AI Endpoint"
    override val description: String? = "Проверка доступности endpoint генерации сценариев"
    override val capabilities: List<ConnectorCapability> = listOf(ConnectorCapability.READ)
    override val availableActions: List<String> = listOf("checkHealth")

    override val authState: ConnectorAuthState = ConnectorAuthState.CONNECTED

    override val config: ConnectorConfig = ConnectorConfig(
        id = "ai-endpoint",
        name = "AI Endpoint",
        description = description,
        type = ConnectorType.REST_API,
        authMethod = AuthMethod.NONE,
        secretName = null,
        allowedHeaders = emptyMap(),
        connectTimeoutMs = 10_000,
        readTimeoutMs = 10_000,
        rateLimitPerMinute = 10
    )

    override suspend fun testEndpoint(): ConnectorTestResult {
        val baseUrl = config.baseUrl ?: return errorResult("Базовый URL AI endpoint не настроен")
        val trimmed = baseUrl.trim().trimEnd('/')

        try {
            java.net.URI(trimmed)
        } catch (_: Exception) {
            return errorResult(message = "Некорректный URL AI endpoint")
        }

        val response = makeRequest(
            method = "GET",
            url = trimmed,
            headers = emptyMap(),
            body = null
        )

        return if (response.statusCode in 200..499) {
            successResult(
                data = "Endpoint ответил (HTTP ${response.statusCode})",
                metadata = mapOf("statusCode" to response.statusCode)
            )
        } else {
            errorResult(
                message = "AI endpoint недоступен (HTTP ${response.statusCode})",
                statusCode = response.statusCode,
                retryable = response.statusCode in 500..599
            )
        }
    }

    override suspend fun callEndpoint(
        action: String,
        params: Map<String, Any>,
        isCancelled: () -> Boolean
    ): ConnectorResult {
        when (action) {
            "checkHealth" -> {
                return testEndpoint().let { result ->
                    if (result.success) successResult(data = "healthy") else errorResult(result.detail)
                }
            }
            else -> {
                return errorResult(message = "Действие '$action' не поддерживается AI Endpoint коннектором")
            }
        }
    }
}
