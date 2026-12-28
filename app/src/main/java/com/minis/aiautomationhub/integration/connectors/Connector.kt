package com.minis.aiautomationhub.integration.connectors

import com.minis.aiautomationhub.script.SecretStore
import kotlinx.coroutines.CancellationException

/**
 * Единый интерфейс коннектора для подключения внешних сервисов и вызова операций.
 *
 * Все коннекторы (MCP, REST API, Android действия) реализуют этот интерфейс,
 * что позволяет AI Runtime и UI работать с ними унифицированно.
 *
 * Коннектор НЕ должен:
 * - создавать произвольные универсальные запросы, способные бесконтрольно отправлять секреты;
 * - выполнять операции без проверки разрешений;
 * - имитировать успешный вызов, если сервер не ответил.
 */
interface Connector {

    /** Идентификатор коннектора. */
    val id: String

    /** Человекочитаемое имя. */
    val name: String

    /** Тип коннектора. */
    val type: ConnectorType

    /** Описание для пользователя (без секретов). */
    val description: String?

    /** Конфигурация (несекретная часть). */
    val config: ConnectorConfig

    /** Текущее состояние авторизации. */
    val authState: ConnectorAuthState

    /** Список возможностей (READ, WRITE, REQUIRES_PERMISSION, UNAVAILABLE). */
    val capabilities: List<ConnectorCapability>

    /** Список доступных действий (имена операций). */
    val availableActions: List<String>

    /** Требует ли коннектор подтверждения пользователя для вызова. */
    val requiresPermission: Boolean

    /**
     * Проверить соединение с сервисом (read-only, без побочных эффектов).
     *
     * Возвращает результат теста с задержкой и деталями.
     * Не отправляет секреты в тело запроса.
     */
    suspend fun testConnection(): ConnectorTestResult

    /**
     * Вызвать операцию коннектора.
     *
     * @param action имя операции (из availableActions)
     * @param params параметры операции (соответствуют схеме коннектора)
     * @param isCancelled функция проверки отмены
     * @return результат вызова
     *
     * Выбрасывает CancellationException при отмене.
     * Никогда не возвращает фиктивный успех при ошибке сервера.
     */
    suspend fun call(
        action: String,
        params: Map<String, Any>,
        isCancelled: () -> Boolean = { false }
    ): ConnectorResult

    /**
     * Получить полную информацию о коннекторе для каталога.
     */
    fun info(): ConnectorInfo
}

/**
 * Ограничение частоты запросов (rate limiting).
 *
 * Используется коннекторами для соблюдения лимитов провайдеров
 * (например, TikTok 429, X 429).
 */
class RateLimiter private constructor(
    private val maxRequestsPerMinute: Int,
    private val timestamps: MutableList<Long> = mutableListOf()
) {

    companion object {
        fun create(rateLimitPerMinute: Int): RateLimiter {
            return if (rateLimitPerMinute <= 0) {
                RateLimiter(0)
            } else {
                RateLimiter(rateLimitPerMinute)
            }
        }
    }

    /**
     * Проверяет, можно ли выполнить запрос сейчас.
     * Возвращает true если лимит не превышен, false если нужно подождать.
     * Очищает старые записи (старше 1 минуты).
     */
    synchronized fun canProceed(): Boolean {
        if (maxRequestsPerMinute <= 0) return true
        val now = System.currentTimeMillis()
        val oneMinuteAgo = now - 60_000L
        timestamps.removeAll { it < oneMinuteAgo }
        return timestamps.size < maxRequestsPerMinute
    }

    /**
     * Записывает время выполнения запроса.
     */
    synchronized fun recordRequest() {
        if (maxRequestsPerMinute <= 0) return
        timestamps.add(System.currentTimeMillis())
    }

    /**
     * Возвращает время в мс до следующего допустимого запроса, или 0 если можно сразу.
     */
    synchronized fun waitTimeMs(): Long {
        if (maxRequestsPerMinute <= 0) return 0
        val now = System.currentTimeMillis()
        val oneMinuteAgo = now - 60_000L
        timestamps.removeAll { it < oneMinuteAgo }
        if (timestamps.size < maxRequestsPerMinute) return 0
        val oldest = timestamps.minOrNull() ?: 0L
        return (oldest + 60_000L - now).coerceAtLeast(0)
    }
}

/**
 * Исключение, когда коннектор не инициализирован.
 */
class ConnectorNotInitializedException(message: String) : IllegalStateException(message)

/**
 * Исключение, когда действие не поддерживается коннектором.
 */
class ConnectorActionNotSupportedException(action: String) :
    IllegalStateException("Действие '$action' не поддерживается коннектором")
