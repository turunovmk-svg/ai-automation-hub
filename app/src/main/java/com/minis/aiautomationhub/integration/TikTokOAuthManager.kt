package com.minis.aiautomationhub.integration

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import com.google.gson.JsonParser
import com.minis.aiautomationhub.backend.BackendClient
import com.minis.aiautomationhub.backend.SecurePreferences
import com.minis.aiautomationhub.script.AppSecrets
import com.tiktok.open.sdk.auth.AuthApi
import com.tiktok.open.sdk.auth.AuthRequest
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64

data class TikTokAuthorizationConfig(
    val clientKey: String,
    val redirectUri: String,
    val codeVerifier: String,
    val state: String,
)

/**
 * Uses TikTok's official Android OpenSDK for the app-to-app authorization path.
 * The Worker retains the client secret and exchanges one-time authorization codes.
 */
object TikTokOAuthManager {
    fun prepareAuthorization(context: Context): TikTokAuthorizationConfig {
        val backend = BackendClient.getInstance(context)
        require(backend.isConfigured() && backend.isAuthenticated()) {
            "Для входа TikTok сначала настройте HTTPS backend и войдите в аккаунт Hub."
        }
        val secure = SecurePreferences.getInstance(context)
        val state = randomUrlSafe(32)
        val verifier = randomVerifier()
        if (!secure.putStringSync("tiktok_oauth_state", state) ||
            !secure.putStringSync("tiktok_oauth_verifier", verifier)) {
            clearPending(secure)
            throw IllegalStateException("Не удалось безопасно сохранить данные входа TikTok.")
        }

        val response = backend.startTikTokOAuth(state, verifier)
        if (!response.success || response.body.isNullOrBlank()) {
            clearPending(secure)
            throw IllegalStateException(
                if (response.statusCode == 503) "На backend не настроены TikTok Client Key/Secret и HTTPS callback."
                else "Не удалось начать OAuth TikTok. Проверьте вход и настройки backend."
            )
        }
        val payload = runCatching { JsonParser.parseString(response.body).asJsonObject }.getOrNull()
            ?: run {
                clearPending(secure)
                throw IllegalStateException("Backend вернул некорректную конфигурацию TikTok.")
            }
        val clientKey = payload.get("clientKey")?.takeIf { it.isJsonPrimitive }?.asString.orEmpty()
        val redirectUri = payload.get("redirectUri")?.takeIf { it.isJsonPrimitive }?.asString.orEmpty()
        val uri = runCatching { Uri.parse(redirectUri) }.getOrNull()
        if (clientKey.length !in 6..200 || uri == null || uri.scheme != "https" ||
            uri.host.isNullOrBlank() || uri.path != "/oauth/tiktok/callback" ||
            uri.userInfo != null || (uri.port != -1 && uri.port != 443) || uri.fragment != null) {
            clearPending(secure)
            throw IllegalStateException("Backend вернул недопустимые настройки TikTok OAuth.")
        }
        check(secure.putStringSync("tiktok_oauth_redirect_uri", redirectUri))
        return TikTokAuthorizationConfig(clientKey, redirectUri, verifier, state)
    }

    /** Start the official OpenSDK flow on an Activity, on the main thread. */
    fun authorize(activity: Activity, config: TikTokAuthorizationConfig): Boolean {
        val request = AuthRequest(
            clientKey = config.clientKey,
            scope = "user.info.basic,video.publish",
            redirectUri = config.redirectUri,
            codeVerifier = config.codeVerifier,
            state = config.state,
        )
        return AuthApi(activity).authorize(request, AuthApi.AuthMethod.TikTokApp)
    }

    /** Handles TikTok OpenSDK's native Activity result. Returns null if it is not an auth result. */
    fun completeSdkResult(activity: Activity, intent: Intent?): String? {
        val secure = SecurePreferences.getInstance(activity)
        val redirectUri = secure.getString("tiktok_oauth_redirect_uri", null) ?: return null
        val authResponse = runCatching {
            AuthApi(activity).getAuthResponseFromIntent(intent, redirectUri)
        }.getOrNull() ?: return null
        val expectedState = secure.getString("tiktok_oauth_state", null).orEmpty()
        val returnedState = authResponse.state.orEmpty()
        if (!stateMatches(expectedState, returnedState)) {
            return "Проверка state TikTok не пройдена. Запустите вход заново."
        }
        if (authResponse.authCode.isBlank()) {
            clearPending(secure)
            return "TikTok не вернул код авторизации. Проверьте разрешения приложения."
        }
        val response = BackendClient.getInstance(activity).exchangeTikTokOAuth(authResponse.authCode, returnedState)
        if (!response.success || response.body.isNullOrBlank()) {
            clearPending(secure)
            return "Не удалось обменять код TikTok. Проверьте backend и разрешения приложения."
        }
        val payload = runCatching { JsonParser.parseString(response.body).asJsonObject }.getOrNull()
            ?: return "Backend вернул некорректный ответ TikTok."
        return storeTokens(secure, payload)
    }

    /** Handles the Worker's short-lived claim redirect used when the SDK falls back to Chrome Custom Tabs. */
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
        return storeTokens(secure, payload)
    }

    fun refreshIfNeeded(context: Context): Boolean {
        val secure = SecurePreferences.getInstance(context)
        if (!AppSecrets.has("TIKTOK_ACCESS_TOKEN")) return false
        val expiry = secure.getString("tiktok_token_expires_at", null)?.toLongOrNull()
        if (isAccessTokenFresh(expiry, System.currentTimeMillis())) return true
        val refreshToken = AppSecrets.get("TIKTOK_REFRESH_TOKEN")
        // Missing expiry metadata is not proof that a legacy access token is valid.
        // Without a refresh token we cannot safely establish freshness, so require re-auth.
        if (refreshToken.isNullOrBlank()) return false
        val response = BackendClient.getInstance(context).refreshTikTokOAuth(refreshToken)
        if (!response.success || response.body.isNullOrBlank()) return false
        val payload = runCatching { JsonParser.parseString(response.body).asJsonObject }.getOrNull() ?: return false
        val accessToken = payload.get("access_token")?.takeIf { it.isJsonPrimitive }?.asString.orEmpty()
        val rotatedRefreshToken = payload.get("refresh_token")?.takeIf { it.isJsonPrimitive }?.asString.orEmpty()
        if (accessToken.isBlank() || rotatedRefreshToken.isBlank()) return false
        AppSecrets.put("TIKTOK_ACCESS_TOKEN", accessToken)
        AppSecrets.put("TIKTOK_REFRESH_TOKEN", rotatedRefreshToken)
        if (!storeExpiry(secure, "tiktok_token_expires_at", payload.get("expires_in")?.asLong ?: 0L) ||
            !storeExpiry(secure, "tiktok_refresh_expires_at", payload.get("refresh_expires_in")?.asLong ?: 0L)) {
            return false
        }
        return true
    }

    fun clearPending(context: Context) {
        clearPending(SecurePreferences.getInstance(context))
    }

    private fun storeTokens(secure: SecurePreferences, payload: com.google.gson.JsonObject): String {
        val accessToken = payload.get("access_token")?.takeIf { it.isJsonPrimitive }?.asString.orEmpty()
        val refreshToken = payload.get("refresh_token")?.takeIf { it.isJsonPrimitive }?.asString.orEmpty()
        if (accessToken.isBlank() || refreshToken.isBlank()) {
            return "В ответе TikTok отсутствуют обязательные токены."
        }
        try {
            AppSecrets.put("TIKTOK_ACCESS_TOKEN", accessToken)
            AppSecrets.put("TIKTOK_REFRESH_TOKEN", refreshToken)
        } catch (_: Exception) {
            return "TikTok авторизовал запрос, но сохранить токены не удалось. Проверьте защищённое хранилище и повторите вход."
        }

        val openId = payload.get("open_id")?.takeIf { it.isJsonPrimitive }?.asString?.takeIf { it.isNotBlank() }
        if (openId != null && !secure.putStringSync("tiktok_open_id", openId)) {
            return "Токены TikTok сохранены, но профильные данные не удалось сохранить. Проверьте хранилище перед публикацией."
        }
        val scopes = payload.get("scope")?.takeIf { it.isJsonPrimitive }?.asString?.takeIf { it.isNotBlank() }
        if (scopes != null && !secure.putStringSync("tiktok_granted_scopes", scopes)) {
            return "Токены TikTok сохранены, но разрешения не удалось сохранить. Проверьте хранилище перед публикацией."
        }
        if (!storeExpiry(secure, "tiktok_token_expires_at", payload.get("expires_in")?.asLong ?: 0L) ||
            !storeExpiry(secure, "tiktok_refresh_expires_at", payload.get("refresh_expires_in")?.asLong ?: 0L)) {
            return "Токены TikTok сохранены, но срок действия не удалось сохранить. Выполните повторный вход перед публикацией."
        }
        if (!clearPending(secure)) {
            return "Токены TikTok получены, но одноразовые данные OAuth не удалось удалить. Не повторяйте callback; проверьте защищённое хранилище."
        }
        return "Вход TikTok завершён. Токены сохранены в защищённом хранилище."
    }

    private fun storeExpiry(secure: SecurePreferences, key: String, seconds: Long): Boolean {
        // Remove stale metadata when the provider omits an expiry; retaining the previous
        // token's timestamp could incorrectly mark a newly refreshed token as fresh.
        if (seconds <= 0L) return secure.removeSync(key)
        return secure.putStringSync(key, (System.currentTimeMillis() + seconds * 1000L).toString())
    }

    private fun clearPending(secure: SecurePreferences): Boolean {
        // Attempt every removal and report success only if all three persisted.
        val stateRemoved = secure.removeSync("tiktok_oauth_state")
        val verifierRemoved = secure.removeSync("tiktok_oauth_verifier")
        val redirectRemoved = secure.removeSync("tiktok_oauth_redirect_uri")
        return stateRemoved && verifierRemoved && redirectRemoved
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

    private fun randomVerifier(): String {
        val chars = "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789"
        val random = SecureRandom()
        return (1..64).map { chars[random.nextInt(chars.length)] }.joinToString("")
    }
}
