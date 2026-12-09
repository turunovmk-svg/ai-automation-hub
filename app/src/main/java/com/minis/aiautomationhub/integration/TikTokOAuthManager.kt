package com.minis.aiautomationhub.integration

import android.content.Context
import android.net.Uri
import com.google.gson.JsonParser
import com.minis.aiautomationhub.backend.BackendClient
import com.minis.aiautomationhub.backend.SecurePreferences
import com.minis.aiautomationhub.script.AppSecrets
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64

/**
 * TikTok's client secret stays in Cloudflare Worker secrets. The Worker handles
 * the HTTPS provider callback and redirects only a short-lived, one-time claim
 * code back to the app; access/refresh tokens are delivered over authenticated HTTPS.
 */
object TikTokOAuthManager {
    const val REDIRECT_URI = "https://<configured-worker-host>/oauth/tiktok/callback"

    fun prepareAuthorization(context: Context): String {
        val backend = BackendClient.getInstance(context)
        require(backend.isConfigured() && backend.isAuthenticated()) {
            "Для входа TikTok сначала настройте HTTPS backend и войдите в аккаунт Hub."
        }
        val secure = SecurePreferences.getInstance(context)
        val state = randomUrlSafe(32)
        val verifier = randomVerifier()
        check(secure.putStringSync("tiktok_oauth_state", state))
        check(secure.putStringSync("tiktok_oauth_verifier", verifier))

        val response = backend.startTikTokOAuth(state, verifier)
        if (!response.success || response.body.isNullOrBlank()) {
            clearPending(secure)
            throw IllegalStateException(
                if (response.statusCode == 503) "На backend не настроены TikTok Client Key/Secret и HTTPS callback."
                else "Не удалось начать OAuth TikTok. Проверьте вход и настройки backend."
            )
        }
        val authUrl = runCatching {
            JsonParser.parseString(response.body).asJsonObject.get("authUrl").asString
        }.getOrNull()
        val uri = authUrl?.let { runCatching { Uri.parse(it) }.getOrNull() }
        if (uri == null || uri.scheme != "https" || uri.host != "www.tiktok.com" ||
            uri.path != "/v2/auth/authorize/" || uri.userInfo != null) {
            clearPending(secure)
            throw IllegalStateException("Backend вернул недопустимый URL авторизации TikTok.")
        }
        return authUrl
    }

    fun completeCallback(context: Context, callback: Uri): String {
        if (callback.scheme != "aiautomationhub" || callback.host != "oauth" || callback.path != "/tiktok") {
            return "Callback авторизации TikTok отклонён."
        }
        val secure = SecurePreferences.getInstance(context)
        val expectedState = secure.getString("tiktok_oauth_state", null).orEmpty()
        val returnedState = callback.getQueryParameter("state").orEmpty()
        if (!stateMatches(expectedState, returnedState)) {
            return "Проверка state TikTok не пройдена. Запустите вход заново."
        }
        if (!callback.getQueryParameter("error").isNullOrBlank()) {
            clearPending(secure)
            return "Авторизация TikTok отменена или завершилась ошибкой."
        }
        val claimCode = callback.getQueryParameter("claim").orEmpty()
        if (!claimCode.matches(Regex("^[A-Za-z0-9_-]{32,128}$"))) {
            clearPending(secure)
            return "TikTok не вернул действительный код передачи. Запустите вход заново."
        }
        val backend = BackendClient.getInstance(context)
        if (!backend.isConfigured() || !backend.isAuthenticated()) {
            return "Для завершения входа TikTok требуется авторизованный Hub backend."
        }
        val response = backend.claimTikTokOAuth(claimCode, returnedState)
        if (!response.success || response.body.isNullOrBlank()) {
            return "Не удалось безопасно получить токены TikTok. Вернитесь в приложение и повторите вход."
        }
        val payload = runCatching { JsonParser.parseString(response.body).asJsonObject }.getOrNull()
            ?: return "Backend вернул некорректный ответ TikTok."
        val accessToken = payload.get("access_token")?.takeIf { it.isJsonPrimitive }?.asString.orEmpty()
        val refreshToken = payload.get("refresh_token")?.takeIf { it.isJsonPrimitive }?.asString.orEmpty()
        if (accessToken.isBlank() || refreshToken.isBlank()) {
            return "В ответе TikTok отсутствуют обязательные токены."
        }
        AppSecrets.put("TIKTOK_ACCESS_TOKEN", accessToken)
        AppSecrets.put("TIKTOK_REFRESH_TOKEN", refreshToken)
        payload.get("open_id")?.takeIf { it.isJsonPrimitive }?.asString?.takeIf { it.isNotBlank() }?.let {
            secure.putStringSync("tiktok_open_id", it)
        }
        storeExpiry(secure, "tiktok_token_expires_at", payload.get("expires_in")?.asLong ?: 0L)
        storeExpiry(secure, "tiktok_refresh_expires_at", payload.get("refresh_expires_in")?.asLong ?: 0L)
        clearPending(secure)
        return "Вход TikTok завершён. Токены сохранены в защищённом хранилище."
    }

    fun refreshIfNeeded(context: Context): Boolean {
        val secure = SecurePreferences.getInstance(context)
        if (!AppSecrets.has("TIKTOK_ACCESS_TOKEN")) return false
        val expiry = secure.getString("tiktok_token_expires_at", null)?.toLongOrNull() ?: return true
        if (System.currentTimeMillis() < expiry - 60_000L) return true
        val refreshToken = AppSecrets.get("TIKTOK_REFRESH_TOKEN") ?: return false
        val response = BackendClient.getInstance(context).refreshTikTokOAuth(refreshToken)
        if (!response.success || response.body.isNullOrBlank()) return false
        val payload = runCatching { JsonParser.parseString(response.body).asJsonObject }.getOrNull() ?: return false
        val accessToken = payload.get("access_token")?.takeIf { it.isJsonPrimitive }?.asString.orEmpty()
        val rotatedRefreshToken = payload.get("refresh_token")?.takeIf { it.isJsonPrimitive }?.asString.orEmpty()
        if (accessToken.isBlank() || rotatedRefreshToken.isBlank()) return false
        AppSecrets.put("TIKTOK_ACCESS_TOKEN", accessToken)
        // TikTok rotates refresh tokens; always replace the old token.
        AppSecrets.put("TIKTOK_REFRESH_TOKEN", rotatedRefreshToken)
        storeExpiry(secure, "tiktok_token_expires_at", payload.get("expires_in")?.asLong ?: 0L)
        storeExpiry(secure, "tiktok_refresh_expires_at", payload.get("refresh_expires_in")?.asLong ?: 0L)
        return true
    }

    private fun storeExpiry(secure: SecurePreferences, key: String, seconds: Long) {
        if (seconds > 0L) secure.putStringSync(key, (System.currentTimeMillis() + seconds * 1000L).toString())
    }

    private fun clearPending(secure: SecurePreferences) {
        secure.removeSync("tiktok_oauth_state")
        secure.removeSync("tiktok_oauth_verifier")
    }

    private fun stateMatches(expected: String, returned: String): Boolean =
        expected.isNotBlank() && returned.isNotBlank() && MessageDigest.isEqual(
            expected.toByteArray(StandardCharsets.UTF_8),
            returned.toByteArray(StandardCharsets.UTF_8)
        )

    private fun randomUrlSafe(bytes: Int): String {
        val value = ByteArray(bytes)
        SecureRandom().nextBytes(value)
        return Base64.getUrlEncoder().withoutPadding().encodeToString(value)
    }

    private fun randomVerifier(): String = randomUrlSafe(48)
}
