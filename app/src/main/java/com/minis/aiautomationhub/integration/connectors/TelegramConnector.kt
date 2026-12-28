package com.minis.aiautomationhub.integration.connectors

import com.minis.aiautomationhub.script.SecretStore
import com.minis.aiautomationhub.script.HttpEngine
import org.json.JSONObject

/**
 * Коннектор Telegram (read-only).
 *
 * Поддерживаемые действия:
 * - getMe — проверка токена бота через https://api.telegram.org/bot<token>/getMe
 *
 * Секретный токен хранится в Android Keystore и никогда не попадает в логи.
 */
open class TelegramConnector(
    secretStore: SecretStore,
    httpEngine: HttpEngine = HttpEngine()
) : RestApiConnector(secretStore, httpEngine) {

    override val id: String = "telegram"
    override val name: String = "Telegram"
    override val authState: ConnectorAuthState = ConnectorAuthState.CONNECTED
    override val description: String? = "Проверка подключения к Telegram Bot API (read-only)"
    override val capabilities: List<ConnectorCapability> = listOf(ConnectorCapability.READ)
    override val availableActions: List<String> = listOf("getMe")

    open override val config: ConnectorConfig = ConnectorConfig(
        id = "telegram",
        name = "Telegram",
        description = description,
        type = ConnectorType.REST_API,
        authMethod = AuthMethod.BEARER_TOKEN,
        secretName = "BOT_TOKEN",
        allowedHeaders = emptyMap(),
        connectTimeoutMs = 10_000,
        readTimeoutMs = 10_000,
        rateLimitPerMinute = 30
    )

    override suspend fun testEndpoint(): ConnectorTestResult {
        val token = getSecret("BOT_TOKEN") ?: return ConnectorTestResult(
            success = false,
            detail = "Токен BOT_TOKEN не настроен"
        )
        val url = "https://api.telegram.org/bot$token/getMe"

        val response = makeRequest(
            method = "GET",
            url = url,
            headers = emptyMap(),
            body = null
        )

        return if (response.statusCode == 200 && response.body.contains("\"ok\":true", ignoreCase = true)) {
            ConnectorTestResult(
                success = true,
                detail = "Telegram getMe подтвердил токен"
            )
        } else {
            ConnectorTestResult(
                success = false,
                detail = "Telegram API не подтвердил токен (HTTP ${response.statusCode})"
            )
        }
    }

    override suspend fun callEndpoint(
        action: String,
        params: Map<String, Any>,
        isCancelled: () -> Boolean
    ): ConnectorResult {
        when (action) {
            "getMe" -> {
                val result = testEndpoint()
                return if (result.success) {
                    ConnectorResult.Success(data = "OK")
                } else {
                    ConnectorResult.Error(message = result.detail)
                }
            }
            else -> {
                return ConnectorResult.Error(message = "Действие '$action' не поддерживается Telegram коннектором")
            }
        }
    }
}
