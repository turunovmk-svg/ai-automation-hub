package com.minis.aiautomationhub.integration

import com.minis.aiautomationhub.script.AppSecrets
import com.minis.aiautomationhub.script.HttpEngine
import com.minis.aiautomationhub.script.HttpRequestSpec

enum class State {
    NOT_CONFIGURED, NOT_VERIFIED, CONNECTED, FAILED, DENIED
}

sealed class Result<out T> {
    data class Success<T>(val data: T) : Result<T>()
    data class Error<T>(val message: String, val statusCode: Int? = null, val retryable: Boolean = false) : Result<Nothing>()

    val state: State
        get() = when (this) {
            is Success -> State.CONNECTED
            is Error -> if (message == "Not configured") State.NOT_CONFIGURED else State.FAILED
        }

    val detail: String
        get() = when (this) {
            is Success -> "Проверка пройдена"
            is Error -> message
        }
}

object IntegrationChecker {

    fun checkTelegram(): Result<Boolean> {
        val botToken = AppSecrets.get("BOT_TOKEN") ?: return Result.Error<Boolean>("Not configured")
        val chatId = AppSecrets.get("CHAT_ID")
        if (chatId == null) {
            return Result.Error<Boolean>("Not configured")
        }
        return checkTelegramConnection(botToken, chatId)
    }

    private fun checkTelegramConnection(botToken: String, chatId: String): Result<Boolean> {
        val engine = HttpEngine()
        val url = "https://api.telegram.org/bot$botToken/getMe"
        val request = HttpRequestSpec(
            method = "GET",
            url = url,
            headers = emptyMap(),
            body = null,
            timeoutMs = 10_000L
        )
        val result = engine.execute(request)
        return when (result.statusCode) {
            200 -> Result.Success(true)
            else -> Result.Error<Boolean>("HTTP ${result.statusCode}")
        }
    }

    fun checkX(): Result<Boolean> {
        val token = AppSecrets.get("X_ACCESS_TOKEN") ?: return Result.Error<Boolean>("Not configured")
        return checkXConnection(token)
    }

    private fun checkXConnection(token: String): Result<Boolean> {
        val engine = HttpEngine()
        val url = "https://api.twitter.com/2/users/me"
        val request = HttpRequestSpec(
            method = "GET",
            url = url,
            headers = mapOf("Authorization" to "Bearer $token"),
            body = null,
            timeoutMs = 10_000L
        )
        val result = engine.execute(request)
        return when (result.statusCode) {
            200 -> Result.Success(true)
            else -> Result.Error<Boolean>("HTTP ${result.statusCode}")
        }
    }

    fun checkTikTok(): Result<Boolean> {
        val token = AppSecrets.get("TIKTOK_ACCESS_TOKEN") ?: return Result.Error<Boolean>("Not configured")
        return checkTikTokConnection(token)
    }

    private fun checkTikTokConnection(token: String): Result<Boolean> {
        val engine = HttpEngine()
        val url = "https://open.tiktokapis.com/v2/user/info/"
        val request = HttpRequestSpec(
            method = "GET",
            url = url,
            headers = mapOf("Authorization" to "Bearer $token"),
            body = null,
            timeoutMs = 10_000L
        )
        val result = engine.execute(request)
        return when (result.statusCode) {
            200 -> Result.Success(true)
            else -> Result.Error<Boolean>("HTTP ${result.statusCode}")
        }
    }

    fun checkAiEndpoint(baseUrl: String = "", secretName: String = "AI_API_KEY"): Result<Boolean> {
        if (baseUrl.isBlank()) return Result.Error<Boolean>("URL AI endpoint не настроен")
        val apiKey = AppSecrets.get(secretName)
            ?: return Result.Error<Boolean>("Не найден секрет $secretName")
        val engine = HttpEngine()
        val url = baseUrl.trim().trimEnd('/')
        val request = HttpRequestSpec(
            method = "GET",
            url = url,
            headers = mapOf("Authorization" to "Bearer $apiKey"),
            body = null,
            timeoutMs = 10_000L
        )
        val result = engine.execute(request)
        return when (result.statusCode) {
            in 200..299 -> Result.Success(true)
            else -> Result.Error<Boolean>("HTTP ${result.statusCode}")
        }
    }

    private fun xTokenResponseConfirmsUser(statusCode: Int, body: String): Boolean {
        if (statusCode != 200) return false
        val root = com.minis.aiautomationhub.script.ModelGson.gson.fromJson(body, Map::class.java) as? Map<*, *>
        val data = root?.get("data") as? Map<*, *>
        val id = data?.get("id") as? String
        return id?.isNotBlank() == true
    }

    private fun tikTokTokenResponseConfirmsUser(statusCode: Int, body: String): Boolean {
        if (statusCode != 200) return false
        val root = com.minis.aiautomationhub.script.ModelGson.gson.fromJson(body, Map::class.java) as? Map<*, *>
        val data = root?.get("data") as? Map<*, *>
        val user = data?.get("user") as? Map<*, *>
        val error = root?.get("error") as? Map<*, *>
        val openId = user?.get("open_id") as? String
        val errorCode = error?.get("code") as? String
        return openId?.isNotBlank() == true && errorCode == "ok"
    }
}
