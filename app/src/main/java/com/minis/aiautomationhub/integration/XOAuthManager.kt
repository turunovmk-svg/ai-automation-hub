package com.minis.aiautomationhub.integration

import android.content.Context
import android.content.Intent
import android.net.Uri
import com.minis.aiautomationhub.backend.SecurePreferences
import com.minis.aiautomationhub.script.AppSecrets
import com.minis.aiautomationhub.script.HttpEngine
import com.minis.aiautomationhub.script.HttpRequestSpec
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import org.json.JSONObject

/**
 * Native public-client OAuth 2.0 PKCE for X.
 *
 * Register the exact callback URI in the X developer console:
 * aiautomationhub://oauth/x
 * No client secret is embedded in the APK. Tokens are stored in the device's
 * Keystore-backed secret store and pending state/verifier values in encrypted prefs.
 */
internal fun xPkceChallenge(verifier: String): String =
    Base64.getUrlEncoder().withoutPadding().encodeToString(
        MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray(StandardCharsets.US_ASCII))
    )

internal fun xStateMatches(expected: String, returned: String): Boolean =
    expected.isNotBlank() && returned.isNotBlank() && MessageDigest.isEqual(
        expected.toByteArray(StandardCharsets.UTF_8),
        returned.toByteArray(StandardCharsets.UTF_8)
    )

internal fun isValidXClientId(value: String): Boolean =
    value.trim().matches(Regex("^[A-Za-z0-9_-]{8,200}$"))

internal fun isValidXPostText(value: String): Boolean {
    val text = value.trim()
    return text.isNotEmpty() && text.codePointCount(0, text.length) <= 280
}

object XOAuthManager {
    const val REDIRECT_URI = "aiautomationhub://oauth/x"
    private const val AUTH_URL = "https://twitter.com/i/oauth2/authorize"
    private const val TOKEN_URL = "https://api.x.com/2/oauth2/token"
    private const val API_POST_URL = "https://api.x.com/2/tweets"

    fun beginAuthorization(context: Context, clientId: String): String {
        val normalizedClientId = clientId.trim()
        require(isValidXClientId(normalizedClientId)) {
            "Введите корректный X OAuth 2.0 Client ID"
        }
        val secure = SecurePreferences.getInstance(context)
        val verifier = randomUrlSafe(48)
        val state = randomUrlSafe(32)
        val challenge = xPkceChallenge(verifier)
        check(secure.putStringSync("x_oauth_client_id", normalizedClientId))
        if (!secure.putStringSync("x_oauth_state", state) ||
            !secure.putStringSync("x_oauth_verifier", verifier)) {
            clearPending(secure)
            throw IllegalStateException("Не удалось безопасно сохранить данные входа X.")
        }

        val uri = Uri.parse(AUTH_URL).buildUpon()
            .appendQueryParameter("response_type", "code")
            .appendQueryParameter("client_id", normalizedClientId)
            .appendQueryParameter("redirect_uri", REDIRECT_URI)
            .appendQueryParameter("scope", "tweet.read tweet.write users.read offline.access")
            .appendQueryParameter("state", state)
            .appendQueryParameter("code_challenge", challenge)
            .appendQueryParameter("code_challenge_method", "S256")
            .build()
        context.startActivity(
            Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
        return "Откройте X и подтвердите доступ. Возврат: $REDIRECT_URI"
    }

    /** Called only for the app's registered custom-scheme callback. */
    fun completeCallback(context: Context, callback: Uri): String {
        if (callback.scheme != "aiautomationhub" || callback.host != "oauth" || callback.path != "/x") {
            return "Callback авторизации X отклонён."
        }
        val secure = SecurePreferences.getInstance(context)
        val expectedState = secure.getString("x_oauth_state", null).orEmpty()
        val returnedState = callback.getQueryParameter("state").orEmpty()
        if (!xStateMatches(expectedState, returnedState)) {
            return "Проверка state не пройдена. Запустите вход X заново."
        }

        val providerError = callback.getQueryParameter("error")
        if (!providerError.isNullOrBlank()) {
            return if (clearPending(secure)) {
                "Авторизация X отменена или отклонена провайдером."
            } else {
                "Не удалось очистить одноразовые данные OAuth X. Повторный вход заблокирован до очистки хранилища."
            }
        }
        val code = callback.getQueryParameter("code")
        val verifier = secure.getString("x_oauth_verifier", null)
        val clientId = secure.getString("x_oauth_client_id", null)
        if (code.isNullOrBlank() || verifier.isNullOrBlank() || clientId.isNullOrBlank()) {
            return if (clearPending(secure)) {
                "Ответ авторизации X неполный. Запустите вход заново."
            } else {
                "Ответ X неполный, а одноразовые данные не удалось очистить. Не повторяйте вход до восстановления защищённого хранилища."
            }
        }

        // Remove one-time state before exchange to prevent callback replay. Do not
        // exchange the code if persistence cannot confirm that the state was consumed.
        if (!clearPending(secure)) {
            return "Не удалось безопасно завершить OAuth X: одноразовые данные не удалены. Запустите вход заново после восстановления хранилища."
        }
        val form = formBody(
            "grant_type" to "authorization_code",
            "code" to code,
            "redirect_uri" to REDIRECT_URI,
            "code_verifier" to verifier,
            "client_id" to clientId
        )
        val response = HttpEngine().execute(
            HttpRequestSpec(
                method = "POST",
                url = TOKEN_URL,
                headers = mapOf("Content-Type" to "application/x-www-form-urlencoded"),
                body = form,
                timeoutMs = 15_000
            )
        )
        if (!response.success || response.statusCode !in 200..299) {
            return "X не выдал токен (HTTP ${response.statusCode}). Проверьте Client ID и callback URI."
        }
        val payload = runCatching { JSONObject(response.body) }.getOrNull()
            ?: return "X вернул некорректный ответ авторизации."
        val accessToken = payload.optString("access_token").takeIf { it.isNotBlank() }
            ?: return "В ответе X отсутствует access token."
        try {
            AppSecrets.put("X_ACCESS_TOKEN", accessToken)
            payload.optString("refresh_token").takeIf { it.isNotBlank() }?.let {
                AppSecrets.put("X_REFRESH_TOKEN", it)
            }
        } catch (_: Exception) {
            return "X авторизовал запрос, но сохранить токены не удалось. Повторите вход после проверки защищённого хранилища."
        }
        val expiresIn = payload.optLong("expires_in", 0L)
        val expirySaved = if (expiresIn > 0L) {
            secure.putStringSync(
                "x_token_expires_at",
                (System.currentTimeMillis() + expiresIn * 1000L).toString()
            )
        } else {
            secure.removeSync("x_token_expires_at")
        }
        if (!expirySaved) {
            return "Токен X сохранён, но срок действия не удалось надёжно обновить. Выполните повторный вход перед публикацией."
        }
        return "Вход X завершён. Токен сохранён в защищённом хранилище."
    }

    /** Refresh the X access token when it is near expiry; no raw response is exposed. */
    fun refreshIfNeeded(context: Context, isCancelled: () -> Boolean = { false }): Boolean {
        if (isCancelled()) return false
        val secure = SecurePreferences.getInstance(context)
        if (!AppSecrets.has("X_ACCESS_TOKEN")) return false
        val expiresAt = secure.getString("x_token_expires_at", null)?.toLongOrNull()
        if (isAccessTokenFresh(expiresAt, System.currentTimeMillis())) return true
        val refreshToken = AppSecrets.get("X_REFRESH_TOKEN")
        // Missing expiry metadata is not proof that a legacy access token is valid.
        // Without a refresh token we cannot safely establish freshness, so require re-auth.
        if (refreshToken.isNullOrBlank()) return false
        val clientId = secure.getString("x_oauth_client_id", null) ?: return false
        val response = HttpEngine().execute(
            HttpRequestSpec(
                method = "POST",
                url = TOKEN_URL,
                headers = mapOf("Content-Type" to "application/x-www-form-urlencoded"),
                body = formBody(
                    "grant_type" to "refresh_token",
                    "refresh_token" to refreshToken,
                    "client_id" to clientId
                ),
                timeoutMs = 15_000
            ),
            isCancelled
        )
        if (isCancelled() || !response.success || response.statusCode !in 200..299) return false
        val payload = runCatching { JSONObject(response.body) }.getOrNull() ?: return false
        val accessToken = payload.optString("access_token").takeIf { it.isNotBlank() } ?: return false
        try {
            AppSecrets.put("X_ACCESS_TOKEN", accessToken)
            payload.optString("refresh_token").takeIf { it.isNotBlank() }?.let {
                AppSecrets.put("X_REFRESH_TOKEN", it)
            }
        } catch (_: Exception) {
            return false
        }
        val expiresIn = payload.optLong("expires_in", 0L)
        val expirySaved = if (expiresIn > 0L) {
            secure.putStringSync(
                "x_token_expires_at",
                (System.currentTimeMillis() + expiresIn * 1000L).toString()
            )
        } else {
            secure.removeSync("x_token_expires_at")
        }
        if (!expirySaved) return false
        return true
    }

    /** Publish a single text post only after an explicit user confirmation in the UI. */
    fun publishText(context: Context, text: String, isCancelled: () -> Boolean = { false }): String {
        val post = text.trim()
        if (!isValidXPostText(post)) return "Текст должен содержать от 1 до 280 символов."
        if (isCancelled()) return "Публикация отменена до отправки."
        if (!refreshIfNeeded(context, isCancelled)) {
            return if (isCancelled()) "Публикация отменена до отправки." else "Токен X отсутствует или истёк. Выполните вход заново."
        }
        if (isCancelled()) return "Публикация отменена до отправки."
        val token = AppSecrets.get("X_ACCESS_TOKEN") ?: return "Сначала выполните вход через X."
        val body = JSONObject().put("text", post).toString()
        val response = HttpEngine().execute(
            HttpRequestSpec(
                method = "POST",
                url = API_POST_URL,
                headers = mapOf(
                    "Authorization" to "Bearer $token",
                    "Content-Type" to "application/json"
                ),
                body = body,
                timeoutMs = 20_000
            ),
            isCancelled
        )
        if (!response.success || response.statusCode !in 200..299) {
            return when (response.statusCode) {
                401, 403 -> "X отклонил токен или разрешение на публикацию. Проверьте доступ приложения."
                429 -> "X ограничил частоту запросов. Попробуйте позже."
                else -> "Публикация не подтверждена (HTTP ${response.statusCode}). Проверьте журнал и права X."
            }
        }
        val postId = runCatching {
            JSONObject(response.body).optJSONObject("data")?.optString("id")
                ?.takeIf { it.matches(Regex("^[0-9]{1,40}$")) }
        }.getOrNull()
        if (postId.isNullOrBlank()) return "X не подтвердил созданную публикацию."
        return "Публикация создана в X (ID: ${postId.take(24)})."
    }

    private fun clearPending(secure: SecurePreferences): Boolean {
        // Evaluate both operations even if the first fails; callers must not claim
        // that the one-time authorization transaction was consumed unless both persist.
        val stateRemoved = secure.removeSync("x_oauth_state")
        val verifierRemoved = secure.removeSync("x_oauth_verifier")
        return stateRemoved && verifierRemoved
    }

    private fun randomUrlSafe(bytes: Int): String {
        val raw = ByteArray(bytes)
        SecureRandom().nextBytes(raw)
        return Base64.getUrlEncoder().withoutPadding().encodeToString(raw)
    }

    private fun formBody(vararg fields: Pair<String, String>): String =
        fields.joinToString("&") { (key, value) ->
            "${encode(key)}=${encode(value)}"
        }

    private fun encode(value: String): String = URLEncoder.encode(value, "UTF-8")
}
