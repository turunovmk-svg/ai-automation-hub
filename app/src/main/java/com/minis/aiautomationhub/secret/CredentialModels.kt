package com.minis.aiautomationhub.secret

import java.time.Instant

/**
 * Несекретная конфигурация приложения.
 *
 * Может экспортироваться, показываться в UI и логироваться без ограничений.
 * Содержит только имена секретов (ссылки), никогда их значения.
 */
data class AppConfig(
    /** Базовый URL AI-провайдера (HTTPS, без учётных данных в пути). */
    val aiEndpoint: String = "",
    /** Модель AI (имя, не секрет). */
    val aiModel: String = "",
    /** Таймаут HTTP-запросов в мс. */
    val httpTimeoutMs: Long = 60_000,
    /** Максимальное число шагов сценария. */
    val maxScriptSteps: Int = 50,
    /** Имена секретов, на которые ссылается конфигурация (только имена, без значений). */
    val secretNames: List<String> = emptyList(),
    /** Серверы, которым разрешено отправлять авторизационные заголовки. */
    val authorisedServers: List<String> = emptyList(),
    /** Дата последнего изменения конфигурации. */
    val updatedAt: Instant = Instant.now()
) {
    /** Проверяет, что сервер входит в список авторизованных для получения заголовков Auth. */
    fun isServerAuthorised(host: String): Boolean =
        authorisedServers.any { s ->
            s.equals(host, ignoreCase = true) ||
                host.endsWith("." + s.removePrefix(".").lowercase(), ignoreCase = true)
        }
}

/**
 * Конфигурация секретов — только метаданные, значения не хранятся здесь.
 *
 * Используется для отображения в настройках: пользователь видит, какие
 * секреты заданы, но не их содержимое.
 */
data class SecretConfig(
    /** Имя секрета (например, "AI_API_KEY", "X_BEARER_TOKEN"). */
    val name: String,
    /** Тип секрета для отображения пользователю. */
    val type: SecretType,
    /** Дата создания/обновления секрета. */
    val updatedAt: Instant,
    /** Срок истечения токена (если известен). */
    val expiresAt: Instant? = null,
    /** Сервер, к которому привязан секрет (для проверки при отправке заголовков). */
    val boundServer: String? = null,
    /** Секрет считается повреждённым (не удалось расшифровать). */
    val corrupted: Boolean = false
)

enum class SecretType {
    API_KEY, BEARER_TOKEN, OAUTH_TOKEN, WEBHOOK_SECRET, CUSTOM
}

/**
 * Обёртка над значением секрета, которая никогда не раскрывает его в toString.
 *
 * Используется для передачи секрета между слоями без риска случайного
 * логирования через toString() или data class copy.
 */
class SecretValue private constructor(
    private val value: String
) {
    fun get(): String = value

    /** Маскированное представление для логов и UI (последние 4 символа). */
    fun masked(): String {
        if (value.isBlank()) return ""
        return if (value.length <= 4) "••••" else "••••" + value.substring(value.length - 4)
    }

    override fun toString(): String = "SecretValue(masked=${masked()})"

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is SecretValue) return false
        return value == other.value
    }

    override fun hashCode(): Int = value.hashCode()

    companion object {
        fun of(value: String): SecretValue = SecretValue(value)
        fun empty(): SecretValue = SecretValue("")
    }
}

/**
 * Метаданные учётной записи/подключения (не секретное значение).
 */
data class ConnectionRecord(
    val id: String,
    val name: String,
    val server: String,
    val secretName: String,
    val createdAt: Instant,
    val lastUsedAt: Instant? = null,
    val active: Boolean = true
)
