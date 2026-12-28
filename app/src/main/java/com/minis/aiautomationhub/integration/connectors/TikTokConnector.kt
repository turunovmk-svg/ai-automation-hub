package com.minis.aiautomationhub.integration.connectors

import com.minis.aiautomationhub.script.SecretStore
import com.minis.aiautomationhub.script.HttpEngine
import org.json.JSONObject

/**
 * Коннектор TikTok.
 *
 * Поддерживаемые действия:
 * - verifyUser — проверка OAuth-токена через https://open.tiktokapis.com/v2/user/info/
 * - publishText — заглушка для проверки подключения (видео требует отдельного файла)
 *
 * Токен OAuth хранится в Android Keystore.
 */
open class TikTokConnector(
    secretStore: SecretStore,
    httpEngine: HttpEngine = HttpEngine()
) : RestApiConnector(secretStore, httpEngine) {

    override val id: String = "tiktok"
    override val name: String = "TikTok"
    override val authState: ConnectorAuthState = ConnectorAuthState.CONNECTED
    override val description: String? = "Авторизация и публикация в TikTok (OAuth 2.0 PKCE)"
    override val capabilities: List<ConnectorCapability> = listOf(
        ConnectorCapability.READ,
        ConnectorCapability.WRITE,
        ConnectorCapability.REQUIRES_PERMISSION
    )
    // Text publishing is not implemented for TikTok; do not advertise an action that cannot run.
    override val availableActions: List<String> = listOf("verifyUser")

    open override val config: ConnectorConfig = ConnectorConfig(
        id = "tiktok",
        name = "TikTok",
        description = description,
        type = ConnectorType.REST_API,
        authMethod = AuthMethod.OAUTH2_BEARER,
        secretName = "TIKTOK_ACCESS_TOKEN",
        allowedHeaders = mapOf("Content-Type" to "application/json"),
        connectTimeoutMs = 15_000,
        readTimeoutMs = 30_000,
        rateLimitPerMinute = 100
    )

    override suspend fun testEndpoint(): ConnectorTestResult {
        val token = getSecret("TIKTOK_ACCESS_TOKEN") ?: return ConnectorTestResult(
            success = false,
            detail = "Токен TIKTOK_ACCESS_TOKEN не настроен"
        )
        val url = "https://open.tiktokapis.com/v2/user/info/?fields=open_id,display_name"

        val response = makeRequest(
            method = "GET",
            url = url,
            headers = emptyMap(),
            body = null
        )

        return if (response.statusCode == 200) {
            ConnectorTestResult(
                success = true,
                detail = "TikTok подтвердил OAuth-токен"
            )
        } else {
            ConnectorTestResult(
                success = false,
                detail = "TikTok API не подтвердил токен (HTTP ${response.statusCode})"
            )
        }
    }

    override suspend fun callEndpoint(
        action: String,
        params: Map<String, Any>,
        isCancelled: () -> Boolean
    ): ConnectorResult {
        when (action) {
            "verifyUser" -> {
                val result = testEndpoint()
                return if (result.success) {
                    ConnectorResult.Success(data = "verified")
                } else {
                    ConnectorResult.Error(message = result.detail)
                }
            }
            "publishText" -> {
                return ConnectorResult.Error(message = "Прямая публикация текста в TikTok не поддерживается. Используйте загрузку видео через интерфейс приложения.")
            }
            else -> {
                return ConnectorResult.Error(message = "Действие '$action' не поддерживается TikTok коннектором")
            }
        }
    }
}
