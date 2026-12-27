package com.minis.aiautomationhub.secret

import java.time.Instant

/**
 * Состояние авторизации для токена/секрета.
 *
 * Используется в UI для отображения пользователю понятного статуса
 * без раскрытия значения секрета.
 */
sealed class AuthState {
    /** Токен действителен, истечения нет или оно в будущем. */
    data class Authenticated(
        val secretName: String,
        val boundServer: String?,
        val expiresAt: Instant?
    ) : AuthState()

    /** Токен истёк — требуется обновление/повторный вход. */
    data class Expired(
        val secretName: String,
        val boundServer: String?,
        val expiredAt: Instant
    ) : AuthState()

    /** Секрет не задан — авторизация отсутствует. */
    data class Missing(val secretName: String) : AuthState()

    /** Сервер вернул 401/403 — доступ запрещён, секрет недействителен. */
    data class Denied(
        val secretName: String,
        val boundServer: String?,
        val statusCode: Int
    ) : AuthState()

    /** Состояние неизвестно (ошибка проверки, сеть недоступна). */
    data class Unknown(val secretName: String, val reason: String) : AuthState()
}

/**
 * Проверяет состояние авторизации по secretConfig и текущему времени.
 */
object AuthStateChecker {

    fun check(config: SecretConfig, now: Instant = Instant.now()): AuthState {
        return when {
            config.corrupted -> AuthState.Unknown(config.name, "Секрет повреждён и не может быть расшифрован")
            config.expiresAt != null && !config.expiresAt.isAfter(now) ->
                AuthState.Expired(config.name, config.boundServer, config.expiresAt)
            else -> AuthState.Authenticated(config.name, config.boundServer, config.expiresAt)
        }
    }
}

/**
 * Определяет HTTP-статус ответа как отказ в доступе.
 */
fun Int.isAccessDenied(): Boolean = this in 401..403
