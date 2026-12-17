package com.minis.aiautomationhub.integration

import com.minis.aiautomationhub.script.HttpEngine
import com.minis.aiautomationhub.script.HttpRequestSpec
import com.minis.aiautomationhub.script.SecretStore

/**
 * PC-15: проверка соединения для интеграций.
 *
 * Использует только read-only endpoints: Telegram getMe, X users/me, TikTok user/info
 * и проверку доступности AI endpoint без отправки API-ключа.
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
        val confirmedOk = telegramTokenResponseConfirmsOk(response.statusCode, response.body)
        if (confirmedOk) return Result(State.CONNECTED, "Telegram getMe подтвердил токен")
        return Result(
            State.FAILED,
            if (response.statusCode in 200..299) "Неожиданный ответ Telegram API"
            else sanitizedIntegrationFailure("Telegram API", response.statusCode)
        )
    }

    /** Validate an X user-context OAuth token against the read-only account endpoint. */
    fun checkX(tokenSecretName: String = "X_ACCESS_TOKEN"): Result {
        val token = secretStore.get(tokenSecretName)
            ?: return Result(State.NOT_CONFIGURED, "Пользовательский OAuth-токен не настроен")
        val response = httpEngine.execute(
            HttpRequestSpec(
                method = "GET",
                url = "https://api.x.com/2/users/me",
                headers = mapOf("Authorization" to "Bearer $token"),
                body = null,
                timeoutMs = 10_000
            )
        )
        val confirmed = xTokenResponseConfirmsUser(response.statusCode, response.body)
        return if (confirmed) Result(State.CONNECTED, "X подтвердил пользовательский токен (users/me)")
        else Result(State.FAILED, sanitizedIntegrationFailure("X API", response.statusCode))
    }

    /** Validate TikTok OAuth user token using the read-only user-info endpoint. */
    fun checkTikTok(tokenSecretName: String = "TIKTOK_ACCESS_TOKEN"): Result {
        val token = secretStore.get(tokenSecretName)
            ?: return Result(State.NOT_CONFIGURED, "OAuth-токен не настроен")
        val response = httpEngine.execute(
            HttpRequestSpec(
                method = "GET",
                url = "https://open.tiktokapis.com/v2/user/info/?fields=open_id,display_name",
                headers = mapOf("Authorization" to "Bearer $token"),
                body = null,
                timeoutMs = 10_000
            )
        )
        val confirmed = tikTokTokenResponseConfirmsUser(response.statusCode, response.body)
        return if (confirmed) Result(State.CONNECTED, "TikTok подтвердил OAuth-токен (user/info)")
        else Result(State.FAILED, sanitizedIntegrationFailure("TikTok API", response.statusCode))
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
        val state = aiEndpointProbeState(response.statusCode)
        return if (state == State.NOT_VERIFIED) {
            Result(
                state,
                "Endpoint доступен (HTTP ${response.statusCode}); API-ключ и модель этим тестом не проверялись"
            )
        } else {
            Result(
                State.FAILED,
                sanitizedIntegrationFailure("AI endpoint", response.statusCode)
            )
        }
    }
}

/**
 * Never expose raw transport errors here: they may contain a request URL, and
 * Telegram bot tokens are embedded in that URL path.
 */
internal fun sanitizedIntegrationFailure(provider: String, statusCode: Int): String {
    val providerLabel = when (provider) {
        "Telegram API" -> "Telegram API"
        "X API" -> "X API"
        "TikTok API" -> "TikTok API"
        else -> "AI endpoint"
    }
    return if (statusCode > 0) "$providerLabel request failed (HTTP $statusCode)"
    else "$providerLabel request failed; check network and endpoint settings"
}


/** Only a literal top-level JSON boolean ok=true from Telegram confirms the token. */
internal fun telegramTokenResponseConfirmsOk(statusCode: Int, body: String): Boolean {
    if (statusCode != 200) return false
    return runCatching {
        val root = com.minis.aiautomationhub.script.ModelGson.gson.fromJson(body, Map::class.java)
        root?.get("ok") == true
    }.getOrDefault(false)
}

/** Strictly validate the provider's successful user-context response, not status alone. */
internal fun xTokenResponseConfirmsUser(statusCode: Int, body: String): Boolean {
    if (statusCode != 200) return false
    return runCatching {
        val root = com.minis.aiautomationhub.script.ModelGson.gson.fromJson(body, Map::class.java)
        val data = root?.get("data") as? Map<*, *>
        val id = data?.get("id") as? String
        id.isNullOrBlank().not()
    }.getOrDefault(false)
}

internal fun tikTokTokenResponseConfirmsUser(statusCode: Int, body: String): Boolean {
    if (statusCode != 200) return false
    return runCatching {
        val root = com.minis.aiautomationhub.script.ModelGson.gson.fromJson(body, Map::class.java)
        val data = root?.get("data") as? Map<*, *>
        val user = data?.get("user") as? Map<*, *>
        val error = root?.get("error") as? Map<*, *>
        (user?.get("open_id") as? String).isNullOrBlank().not() && error?.get("code") == "ok"
    }.getOrDefault(false)
}


/** An unauthenticated root probe proves reachability only, never valid credentials/model access. */
internal fun aiEndpointProbeState(statusCode: Int): IntegrationChecker.State =
    if (statusCode in 200..499) IntegrationChecker.State.NOT_VERIFIED
    else IntegrationChecker.State.FAILED
