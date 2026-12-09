package com.minis.aiautomationhub.integration

import com.minis.aiautomationhub.script.HttpEngine
import com.minis.aiautomationhub.script.HttpRequestSpec
import com.minis.aiautomationhub.script.SecretStore

/**
 * PC-15: проверка соединения для интеграций.
 *
 * Использует только безопасные read-only endpoints, подтверждённые контрактом
 * провайдера (Telegram getMe; AI — корневой запрос переданного endpoint).
 *
 * Результат НЕ содержит значений секретов: только статус и техническое сообщение.
 */
class IntegrationChecker(
    private val secretStore: SecretStore,
    private val httpEngine: HttpEngine = HttpEngine()
) {

    /** Состояние интеграции с точки зрения пользователя. */
    enum class State {
        /** Ключ/токен не добавлен. */
        NOT_CONFIGURED,

        /** Секрет сохранён, соединение ещё не проверено. */
        NOT_VERIFIED,

        /** Фактический успешный ответ провайдера. */
        CONNECTED,

        /** Секрет есть, но провайдер ответил ошибкой/таймаутом. */
        FAILED
    }

    data class Result(
        val state: State,
        val detail: String
    )

    /**
     * Проверить Telegram через getMe: GET https://api.telegram.org/bot<token>/getMe.
     * Сам токен остаётся в заголовке/URL и не попадает в [Result.detail].
     */
    fun checkTelegram(tokenSecretName: String = "BOT_TOKEN"): Result {
        val token = secretStore.get(tokenSecretName)
            ?: return Result(State.NOT_CONFIGURED, "Токен не настроен")
        val url = "https://api.telegram.org/bot$token/getMe"
        val response = httpEngine.execute(
            HttpRequestSpec(
                method = "GET",
                url = url,
                headers = emptyMap(),
                body = null,
                timeoutMs = 10_000
            )
        )
        if (!response.success) {
            // Успех по HTTP-коду 200 и наличию "ok":true
            val ok = response.statusCode == 200 &&
                response.body.contains("\"ok\"", ignoreCase = true) &&
                response.body.contains("true", ignoreCase = true)
            return if (ok) {
                Result(State.CONNECTED, "getMe: ok (HTTP 200)")
            } else {
                Result(
                    State.FAILED,
                    "HTTP ${response.statusCode}: " + response.errorMessage.orEmpty().take(80)
                )
            }
        }
        return Result(State.CONNECTED, "getMe: ok")
    }

    /**
     * Проверить AI-провайдер: GET корня endpoint (без API-ключа и без тела).
     *
     * Не все провайдеры отвечают на корень; отсутствие ошибки соединения
     * считается подтверждением доступности endpoint'а, не модели/ключа.
     */
    fun checkAiEndpoint(baseUrl: String, apiKeySecretName: String = "AI_API_KEY"): Result {
        if (secretStore.get(apiKeySecretName) == null) {
            return Result(State.NOT_CONFIGURED, "API-ключ не настроен")
        }
        if (baseUrl.isBlank()) {
            return Result(State.FAILED, "Endpoint не указан")
        }
        val trimmed = baseUrl.trim().trimEnd('/')
        if (!trimmed.startsWith("http://") && !trimmed.startsWith("https://")) {
            return Result(State.FAILED, "Некорректная схема URL (ожидается http/https)")
        }
        val response = httpEngine.execute(
            HttpRequestSpec(
                method = "GET",
                url = trimmed,
                headers = emptyMap(),
                body = null,
                timeoutMs = 10_000
            )
        )
        return when {
            response.statusCode in 200..499 -> Result(
                State.CONNECTED,
                "Endpoint ответил (HTTP ${response.statusCode}); ключ не отправлялся"
            )
            response.success -> Result(
                State.CONNECTED,
                "Endpoint ответил (HTTP 200); ключ не отправлялся"
            )
            else -> Result(
                State.FAILED,
                "Нет ответа: " + response.errorMessage.orEmpty().take(80)
            )
        }
    }
}