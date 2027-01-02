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
open class AiEndpointConnector(
    secretStore: SecretStore,
    httpEngine: HttpEngine = HttpEngine()
) : RestApiConnector(secretStore, httpEngine) {

    override val id: String = "ai-endpoint"
    override val name: String = "AI Endpoint"
    override val description: String? = "Проверка доступности endpoint генерации сценариев"
    override val capabilities: List<ConnectorCapability> = listOf(ConnectorCapability.READ)
    override val availableActions: List<String> = listOf("checkHealth")

    override val authState: ConnectorAuthState = ConnectorAuthState.CONNECTED

    open override val config: ConnectorConfig = ConnectorConfig(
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
        val baseUrl = config.baseUrl ?: return ConnectorTestResult(
            success = false,
            detail = "Базовый URL AI endpoint не настроен"
        )
        val trimmed = baseUrl.trim().trimEnd('/')

        val uri = try {
            URI(trimmed)
        } catch (_: Exception) {
            null
        }
        // URI accepts relative references such as "not-a-url"; connectivity checks
        // must only send absolute HTTP(S) URLs with a host.
        if (uri == null || !uri.isAbsolute || uri.isOpaque ||
            uri.scheme?.lowercase() !in setOf("http", "https") ||
            uri.host.isNullOrBlank() || uri.userInfo != null ||
            uri.query != null || uri.fragment != null ||
            (uri.port != -1 && uri.port !in 1..65535)
        ) {
            return ConnectorTestResult(
                success = false,
                detail = "Некорректный URL AI endpoint"
            )
        }

        val response = makeRequest(
            method = "GET",
            url = trimmed,
            headers = emptyMap(),
            body = null
        )

        return if (response.statusCode in 200..499) {
            ConnectorTestResult(
                success = true,
                detail = "Endpoint ответил (HTTP ${response.statusCode})"
            )
        } else {
            ConnectorTestResult(
                success = false,
                detail = "AI endpoint недоступен (HTTP ${response.statusCode})"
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
                val result = testEndpoint()
                return if (result.success) {
                    ConnectorResult.Success(data = "healthy")
                } else {
                    ConnectorResult.Error(message = result.detail)
                }
            }
            else -> {
                return ConnectorResult.Error(message = "Действие '$action' не поддерживается AI Endpoint коннектором")
            }
        }
    }
}
