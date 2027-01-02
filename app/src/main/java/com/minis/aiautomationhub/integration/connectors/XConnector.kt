package com.minis.aiautomationhub.integration.connectors

import com.minis.aiautomationhub.script.SecretStore
import com.minis.aiautomationhub.script.HttpEngine
import org.json.JSONObject
import kotlinx.coroutines.CancellationException

/**
 * Коннектор X (Twitter).
 *
 * Поддерживаемые действия:
 * - verifyCredentials — проверка пользовательского OAuth-токена через https://api.x.com/2/users/me
 * - publishText — публикация текстового поста (требует подтверждения пользователя)
 *
 * Токен OAuth хранится в Android Keystore. Используется PKCE для авторизации.
 */
open class XConnector(
    secretStore: SecretStore,
    httpEngine: HttpEngine = HttpEngine()
) : RestApiConnector(secretStore, httpEngine) {

    override val id: String = "x"
    override val name: String = "X (Twitter)"
    override val authState: ConnectorAuthState = ConnectorAuthState.CONNECTED
    override val description: String? = "Авторизация и публикация текстов в X (OAuth 2.0 PKCE)"
    override val capabilities: List<ConnectorCapability> = listOf(
        ConnectorCapability.READ,
        ConnectorCapability.WRITE,
        ConnectorCapability.REQUIRES_PERMISSION
    )
    override val availableActions: List<String> = listOf("verifyCredentials", "publishText")

    // Credential verification is read-only; only publishing mutates the remote account.
    override fun requiresConfirmationForAction(action: String): Boolean = action == "publishText"

    open override val config: ConnectorConfig = ConnectorConfig(
        id = "x",
        name = "X (Twitter)",
        description = description,
        type = ConnectorType.REST_API,
        authMethod = AuthMethod.OAUTH2_BEARER,
        secretName = "X_ACCESS_TOKEN",
        allowedHeaders = mapOf("Content-Type" to "application/json"),
        connectTimeoutMs = 15_000,
        readTimeoutMs = 20_000,
        rateLimitPerMinute = 300
    )

    override suspend fun testEndpoint(): ConnectorTestResult {
        val token = getSecret("X_ACCESS_TOKEN") ?: return ConnectorTestResult(
            success = false,
            detail = "Токен X_ACCESS_TOKEN не настроен"
        )
        val url = "https://api.x.com/2/users/me"

        val response = makeRequest(
            method = "GET",
            url = url,
            headers = emptyMap(),
            body = null
        )

        return if (response.statusCode == 200) {
            ConnectorTestResult(
                success = true,
                detail = "X подтвердил пользовательский токен"
            )
        } else {
            ConnectorTestResult(
                success = false,
                detail = "X API не подтвердил токен (HTTP ${response.statusCode})"
            )
        }
    }

    override suspend fun callEndpoint(
        action: String,
        params: Map<String, Any>,
        isCancelled: () -> Boolean
    ): ConnectorResult {
        when (action) {
            "verifyCredentials" -> {
                val result = testEndpoint()
                return if (result.success) {
                    ConnectorResult.Success(data = "verified")
                } else {
                    ConnectorResult.Error(message = result.detail)
                }
            }
            "publishText" -> {
                val text = params["text"] as? String
                    ?: return ConnectorResult.Error(message = "Параметр 'text' обязателен для publishText")
                if (text.isEmpty() || text.length > 280) {
                    return ConnectorResult.Error(message = "Текст должен содержать от 1 до 280 символов")
                }
                return publishText(text, isCancelled)
            }
            else -> {
                return ConnectorResult.Error(message = "Действие '$action' не поддерживается X коннектором")
            }
        }
    }

    private suspend fun publishText(
        text: String,
        isCancelled: () -> Boolean
    ): ConnectorResult {
        val token = getSecret("X_ACCESS_TOKEN") ?: return ConnectorResult.Error(message = "Токен X_ACCESS_TOKEN не настроен")
        if (isCancelled()) throw CancellationException("Отменено")

        val body = JSONObject().put("text", text).toString()
        val url = "https://api.x.com/2/tweets"

        val response = makeRequest(
            method = "POST",
            url = url,
            headers = emptyMap(),
            body = body,
            isCancelled = isCancelled
        )

        return when {
            response.statusCode == 401 || response.statusCode == 403 -> {
                ConnectorResult.Error(message = "X отклонил токен или разрешение на публикацию", statusCode = response.statusCode)
            }
            response.statusCode == 429 -> {
                ConnectorResult.Error(message = "X ограничил частоту запросов. Попробуйте позже.", statusCode = 429, retryable = true)
            }
            !response.success || response.statusCode !in 200..299 -> {
                ConnectorResult.Error(message = "Публикация в X не подтверждена (HTTP ${response.statusCode})", statusCode = response.statusCode)
            }
            else -> {
                val postId = try {
                    JSONObject(response.body).optJSONObject("data")?.optString("id")
                } catch (_: Exception) {
                    null
                }
                ConnectorResult.Success(
                    data = "Публикация создана в X",
                    metadata = mapOf("postId" to (postId ?: ""), "statusCode" to response.statusCode)
                )
            }
        }
    }
}
