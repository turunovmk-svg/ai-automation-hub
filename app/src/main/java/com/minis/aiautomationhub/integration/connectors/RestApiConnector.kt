package com.minis.aiautomationhub.integration.connectors

import com.minis.aiautomationhub.script.HttpEngine
import com.minis.aiautomationhub.script.HttpRequestSpec
import com.minis.aiautomationhub.script.SecretStore
import com.minis.aiautomationhub.script.UrlGuard
import java.net.URI
import kotlin.concurrent.withLock
import kotlinx.coroutines.CancellationException

/**
 * Базовый REST API-коннектор.
 *
 * Использует существующий HttpEngine, SecretStore, UrlGuard.
 * Поддерживает способы авторизации: NONE, BEARER_TOKEN, API_KEY, BASIC_AUTH, OAUTH2_BEARER.
 * Тайм-ауты, валидация URL, ограничение размера запроса/ответа — из конфигурации.
 *
 * Не создаёт произвольные универсальные запросы: action должен быть явно
 * разрешён коннектором, параметры валидируются, секреты не попадают в URL.
 */
abstract class RestApiConnector(
    protected val secretStore: SecretStore,
    protected val httpEngine: HttpEngine = HttpEngine()
) : Connector {

    override val type: ConnectorType = ConnectorType.REST_API

    // Resolve the subclass configuration lazily: accessing an open/overridden property
    // from a base-class initializer runs before the subclass has initialized its config.
    private val rateLimiter by lazy { RateLimiter.create(config.rateLimitPerMinute) }

    override val requiresPermission: Boolean
        get() = ConnectorCapability.REQUIRES_PERMISSION in capabilities

    /**
     * Проверить соединение (read-only).
     * Подклассы переопределяют testEndpoint() для специфичной проверки.
     */
    override suspend fun testConnection(): ConnectorTestResult {
        val start = System.currentTimeMillis()
        return try {
            if (!canProceedRateLimit()) {
                val waitMs = rateLimiter.waitTimeMs()
                return ConnectorTestResult(
                    success = false,
                    detail = "Лимит частоты запросов превышен. Попробуйте через ${waitMs} мс.",
                    latencyMs = System.currentTimeMillis() - start
                )
            }
            rateLimiter.recordRequest()
            val result = testEndpoint()
            ConnectorTestResult(
                success = result.success,
                detail = result.detail,
                latencyMs = System.currentTimeMillis() - start
            )
        } catch (e: Exception) {
            ConnectorTestResult(
                success = false,
                detail = "Ошибка проверки соединения: ${e.message}",
                latencyMs = System.currentTimeMillis() - start
            )
        }
    }

    /**
     * Вызвать операцию REST API.
     *
     * Подклассы переопределяют callEndpoint() для конкретных действий.
     */
    override suspend fun call(
        action: String,
        params: Map<String, Any>,
        isCancelled: () -> Boolean
    ): ConnectorResult {
        if (isCancelled()) throw CancellationException("Отменено")

        if (!canProceedRateLimit()) {
            return ConnectorResult.Error(
                message = "Лимит частоты запросов превышен",
                retryable = true
            )
        }

        if (!availableActions.contains(action)) {
            return ConnectorResult.Error(
                message = "Действие '$action' не поддерживается коннектором $id"
            )
        }

        if (requiresConfirmationForAction(action)) {
            return ConnectorResult.RequiresConfirmation(
                message = "Требуется подтверждение пользователя для действия $action",
                action = action,
                metadata = mapOf("params" to params)
            )
        }

        rateLimiter.recordRequest()

        return try {
            callEndpoint(action, params, isCancelled)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            ConnectorResult.Error(
                message = "Ошибка вызова $action: ${e.message}",
                retryable = false
            )
        }
    }

    override fun info(): ConnectorInfo {
        return ConnectorInfo(
            id = config.id,
            name = config.name,
            description = config.description,
            type = config.type,
            authState = authState,
            capabilities = capabilities,
            availableActions = availableActions,
            requiresPermission = requiresPermission,
            lastCheckedAt = null,
            lastError = null
        )
    }

    // ==================== PROTECTED ====================

    /**
     * Выполнить проверку соединения (read-only).
     * Возвращает успех и детали без раскрытия секретов.
     */
    protected abstract suspend fun testEndpoint(): ConnectorTestResult

    /**
     * Выполнить конкретную операцию API.
     *
     * Подкласс должен валидировать параметры, формировать запрос через
     * makeRequest() и возвращать ConnectorResult.
     */
    protected abstract suspend fun callEndpoint(
        action: String,
        params: Map<String, Any>,
        isCancelled: () -> Boolean
    ): ConnectorResult

    /** Per-action approval policy: connectors may keep read-only actions usable without confirmation. */
    protected open fun requiresConfirmationForAction(action: String): Boolean = requiresPermission

    /**
     * Получить значение секрета из хранилища.
     */
    protected fun getSecret(name: String): String? {
        return secretStore.get(name)
    }

    /**
     * Выполнить HTTP-запрос с применением политик безопасности.
     *
     * Проверяет URL через UrlGuard (SSRF-защита, блок credentials в URL),
     * добавляет авторизационный заголовок согласно authMethod,
     * ограничивает размер тела.
     */
    protected open suspend fun makeRequest(
        method: String,
        url: String,
        headers: Map<String, String> = emptyMap(),
        body: String? = null,
        isCancelled: () -> Boolean = { false }
    ): com.minis.aiautomationhub.script.HttpResult {
        if (isCancelled()) throw CancellationException("Отменено")

        // Валидация URL через UrlGuard (SSRF-защита, блок credentials в URL)
        val urlCheck = UrlGuard.checkSyntax(url)
        if (!urlCheck.valid) {
            return com.minis.aiautomationhub.script.HttpResult(
                success = false,
                statusCode = 0,
                body = "",
                errorMessage = "Некорректный URL: ${urlCheck.error}"
            )
        }

        // Проверка HTTP для нелокальных адресов (только HTTPS для чувствительных данных)
        val uri = java.net.URI(url)
        if (uri.scheme.equals("http", ignoreCase = true)) {
            val host = uri.host ?: ""
            val lowerHost = host.lowercase()
            val localAllowed = setOf("localhost", "127.0.0.1", "::1")
            if (lowerHost !in localAllowed &&
                !lowerHost.startsWith("192.168.") &&
                !lowerHost.startsWith("10.") &&
                !lowerHost.startsWith("172.")
            ) {
                return com.minis.aiautomationhub.script.HttpResult(
                    success = false,
                    statusCode = 0,
                    body = "",
                    errorMessage = "HTTP разрешён только для локальных адресов"
                )
            }
        }

        // Формируем заголовки авторизации
        val requestHeaders = mutableMapOf<String, String>()
        requestHeaders.putAll(config.allowedHeaders)
        requestHeaders.putAll(headers)

        config.authMethod.let { method ->
            when (method) {
                AuthMethod.BEARER_TOKEN, AuthMethod.OAUTH2_BEARER -> {
                    config.secretName?.let { secretName ->
                        val token = secretStore.get(secretName)
                            ?: return com.minis.aiautomationhub.script.HttpResult(
                            success = false,
                            statusCode = 401,
                            body = "",
                            errorMessage = "Секрет '$secretName' не настроен"
                        )
                        requestHeaders["Authorization"] = "Bearer $token"
                    }
                }
                AuthMethod.API_KEY -> {
                    config.secretName?.let { secretName ->
                        val apiKey = secretStore.get(secretName)
                            ?: return com.minis.aiautomationhub.script.HttpResult(
                            success = false,
                            statusCode = 401,
                            body = "",
                            errorMessage = "API-ключ '$secretName' не настроен"
                        )
                        requestHeaders["X-API-Key"] = apiKey
                    }
                }
                AuthMethod.BASIC_AUTH -> {
                    // Базовая аутентификация требует логин:пароль в секрете
                    config.secretName?.let { secretName ->
                        val credentials = secretStore.get(secretName)
                            ?: return com.minis.aiautomationhub.script.HttpResult(
                            success = false,
                            statusCode = 401,
                            body = "",
                            errorMessage = "Учётные данные '$secretName' не настроены"
                        )
                        val encoded = java.util.Base64.getEncoder().encodeToString(credentials.toByteArray())
                        requestHeaders["Authorization"] = "Basic $encoded"
                    }
                }
                AuthMethod.NONE -> Unit
            }
        }

        // Проверка размера тела запроса
        val bodyBytes = body?.toByteArray()?.size ?: 0
        if (bodyBytes > config.maxRequestBytes.toInt()) {
            return com.minis.aiautomationhub.script.HttpResult(
                success = false,
                statusCode = 0,
                body = "",
                errorMessage = "Тело запроса превышает лимит ${config.maxRequestBytes} байт"
            )
        }

        val spec = com.minis.aiautomationhub.script.HttpRequestSpec(
            method = method,
            url = url,
            headers = requestHeaders,
            body = body,
            timeoutMs = config.readTimeoutMs.toLong()
        )

        return httpEngine.execute(spec, isCancelled)
    }

    /**
     * Создать успешный результат с данными.
     */
    protected fun successResult(data: Any?, metadata: Map<String, Any> = emptyMap()): ConnectorResult.Success {
        return ConnectorResult.Success(data, metadata)
    }

    /**
     * Создать ошибку результата.
     */
    protected fun errorResult(message: String, statusCode: Int? = null, retryable: Boolean = false): ConnectorResult.Error {
        return ConnectorResult.Error(message, statusCode, retryable)
    }

    private fun canProceedRateLimit(): Boolean {
        return rateLimiter.canProceed()
    }
}
