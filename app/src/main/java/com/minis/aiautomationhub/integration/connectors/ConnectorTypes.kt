package com.minis.aiautomationhub.integration.connectors

import java.time.Instant

/**
 * Тип коннектора — разделяет MCP-инструменты, REST API и локальные Android-действия.
 *
 * Это разделение критично: у каждого типа свои возможности, модель безопасности
 * и способы вызова. Агент должен знать тип коннектора, чтобы décide, можно ли
 * вызвать инструмент автоматически или требуется подтверждение пользователя.
 */
enum class ConnectorType {
    /** MCP-инструмент (Model Context Protocol через Streamable HTTP). */
    MCP,
    /** REST API-коннектор (базовый URL, авторизация, заголовки). */
    REST_API,
    /** Локальное Android-действие (доступность, запуск приложения, доступность). */
    ANDROID_ACTION
}

/**
 * Возможности коннектора — что агент может делать с этим подключением.
 */
enum class ConnectorCapability {
    /** Чтение данных (безопасно, может выполняться автоматически). */
    READ,
    /** Запись/изменение данных (требует подтверждения пользователя). */
    WRITE,
    /** Действие требует явного разрешения пользователя перед выполнением. */
    REQUIRES_PERMISSION,
    /** Коннектор недоступен (нет токена, ошибка подключения, отозвано). */
    UNAVAILABLE
}

/**
 * Состояние авторизации коннектора.
 */
enum class ConnectorAuthState {
    /** Токен/ключ не настроен. */
    NOT_CONFIGURED,
    /** Секрет сохранён, соединение не проверялось. */
    NOT_VERIFIED,
    /** Соединение подтверждено реальным тестовым вызовом. */
    CONNECTED,
    /** Токен есть, но провайдер вернул ошибку/таймаут. */
    FAILED,
    /** Доступ запрещён (401/403). */
    DENIED
}

/**
 * Способ авторизации для REST API-коннектора.
 */
enum class AuthMethod {
    /** Без авторизации (публичный API). */
    NONE,
    /** Bearer токен в заголовке Authorization. */
    BEARER_TOKEN,
    /** API-ключ в заголовке X-API-Key. */
    API_KEY,
    /** Базовая аутентификация (Basic Auth). */
    BASIC_AUTH,
    /** OAuth 2.0 Bearer (через токен в SecurePreferences). */
    OAUTH2_BEARER
}

/**
 * Конфигурация коннектора.
 *
 * Содержит только несекретные настройки: базовый URL, способ авторизации,
 * допустимые заголовки, тайм-ауты. Значения секретов хранятся отдельно
 * в Android Keystore (через SecretStore).
 */
data class ConnectorConfig(
    /** Идентификатор коннектора (уникальный в пределах приложения). */
    val id: String,
    /** Человекочитаемое имя. */
    val name: String,
    /** Описание для пользователя (без секретов). */
    val description: String?,
    /** Тип коннектора. */
    val type: ConnectorType,
    /** Базовый URL для REST API (HTTPS, без учётных данных в пути). */
    val baseUrl: String? = null,
    /** Способ авторизации. */
    val authMethod: AuthMethod = AuthMethod.NONE,
    /** Имя секрета в хранилище (Bearer токен, API-ключ и т.д.). */
    val secretName: String? = null,
    /** Допустимые заголовки запроса (кроме Authorization, управляемого отдельно). */
    val allowedHeaders: Map<String, String> = emptyMap(),
    /** Тайм-аут подключения в мс. */
    val connectTimeoutMs: Long = 10_000,
    /** Тайм-аут чтения в мс. */
    val readTimeoutMs: Long = 15_000,
    /** Максимальный размер тела запроса в байтах. */
    val maxRequestBytes: Long = 100_000,
    /** Максимальный размер тела ответа в байтах. */
    val maxResponseBytes: Long = 1_000_000,
    /** Лимит запросов в минуту (0 = без лимита). */
    val rateLimitPerMinute: Int = 0,
    /** Коннектор включён пользователем. */
    val enabled: Boolean = true,
    /** Сервер, к которому привязаны авторизационные заголовки. */
    val boundServer: String? = null,
    /** Дата создания/обновления. */
    val updatedAt: Instant = Instant.now()
)

/**
 * Результат вызова коннектора.
 */
sealed class ConnectorResult {
    /** Успешное выполнение с данными. */
    data class Success(
        val data: Any?,
        val metadata: Map<String, Any> = emptyMap()
    ) : ConnectorResult()
    /** Ошибка выполнения (сетевая, провайдера, валидации). */
    data class Error(
        val message: String,
        val statusCode: Int? = null,
        val retryable: Boolean = false
    ) : ConnectorResult()
    /** Требуется подтверждение пользователя (действие не выполнено). */
    data class RequiresConfirmation(
        val message: String,
        val action: String,
        val metadata: Map<String, Any> = emptyMap()
    ) : ConnectorResult()
    /** Доступ запрещён (отсутствует токен или права). */
    data class AccessDenied(
        val message: String,
        val requiredPermission: String?
    ) : ConnectorResult()
}

/**
 * Информация о коннекторе для каталога (без секретных значений).
 */
data class ConnectorInfo(
    val id: String,
    val name: String,
    val description: String?,
    val type: ConnectorType,
    val authState: ConnectorAuthState,
    val capabilities: List<ConnectorCapability>,
    val availableActions: List<String>,
    val requiresPermission: Boolean,
    val lastCheckedAt: Instant? = null,
    val lastError: String? = null
)

/**
 * Результат тестового вызова коннектора.
 */
data class ConnectorTestResult(
    val success: Boolean,
    val detail: String,
    val latencyMs: Long? = null,
    val testedAt: Instant = Instant.now()
)
