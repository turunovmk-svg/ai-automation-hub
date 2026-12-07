package com.minis.aiautomationhub.integration

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Base64
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.concurrent.TimeUnit

/**
 * Native X OAuth 2.0 Authorization Code + PKCE flow.
 * Register aiautomationhub://oauth/x as the callback in the X developer portal.
 * This is a public native client: never embed an X client secret in the APK.
 */
class XOAuthClient(context: Context) {
    private val app = context.applicationContext
    private val vault = com.minis.aiautomationhub.android.AndroidSecretStore(app)
    private val http = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .callTimeout(20, TimeUnit.SECONDS)
        .followRedirects(false)
        .followSslRedirects(false)
        .build()

    fun begin(clientId: String) {
        require(clientId.isNotBlank() && clientId.length <= 256 && !clientId.any { it.isWhitespace() }) {
            "Введите X OAuth Client ID из Developer Portal."
        }
        val verifier = randomUrlSafe(32)
        val state = randomUrlSafe(24)
        val challenge = Base64.encodeToString(
            MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray(Charsets.US_ASCII)),
            Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING
        )
        vault.put(KEY_CLIENT_ID, clientId.trim())
        vault.put(KEY_VERIFIER, verifier)
        vault.put(KEY_STATE, state)
        val uri = Uri.parse(AUTH_ENDPOINT).buildUpon()
            .appendQueryParameter("response_type", "code")
            .appendQueryParameter("client_id", clientId.trim())
            .appendQueryParameter("redirect_uri", REDIRECT_URI)
            .appendQueryParameter("scope", SCOPES)
            .appendQueryParameter("state", state)
            .appendQueryParameter("code_challenge", challenge)
            .appendQueryParameter("code_challenge_method", "S256")
            .build()
        app.startActivity(Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    fun finish(callback: Uri): String {
        require(callback.scheme == "aiautomationhub" && callback.host == "oauth" && callback.path == "/x") {
            "Неподдерживаемый OAuth callback."
        }
        val expectedState = vault.get(KEY_STATE) ?: throw IllegalStateException("OAuth-сессия не найдена. Начните подключение заново.")
        val returnedState = callback.getQueryParameter("state").orEmpty()
        require(constantTimeEquals(expectedState, returnedState)) { "Проверка OAuth state не пройдена. Повторите подключение." }
        val oauthError = callback.getQueryParameter("error")
        if (!oauthError.isNullOrBlank()) {
            clearPending()
            throw IllegalStateException("X отменил авторизацию: ${oauthError.take(100)}")
        }
        val clientId = vault.get(KEY_CLIENT_ID) ?: throw IllegalStateException("X Client ID не найден.")
        val verifier = vault.get(KEY_VERIFIER) ?: throw IllegalStateException("PKCE verifier не найден.")
        // Once state matches and the PKCE values are captured, consume the callback state
        // before network I/O so failures cannot leave a replayable pending authorization.
        clearPending()
        val code = callback.getQueryParameter("code").orEmpty()
        require(code.isNotBlank()) { "X не вернул authorization code." }
        val body = FormBody.Builder()
            .add("grant_type", "authorization_code")
            .add("code", code)
            .add("redirect_uri", REDIRECT_URI)
            .add("code_verifier", verifier)
            .add("client_id", clientId)
            .build()
        val request = Request.Builder().url(TOKEN_ENDPOINT)
            .header("Accept", "application/json")
            .post(body).build()
        val response = http.newCall(request).execute()
        val data = response.use {
            val text = it.body?.string().orEmpty().take(64 * 1024)
            val json = try { JSONObject(text) } catch (_: Exception) {
                throw IllegalStateException("X вернул некорректный ответ авторизации (HTTP ${it.code}).")
            }
            if (!it.isSuccessful) {
                val error = json.optString("error_description", json.optString("error", "HTTP ${it.code}"))
                throw IllegalStateException("Не удалось подключить X: ${error.take(180)}")
            }
            json
        }
        val access = data.optString("access_token")
        require(access.isNotBlank()) { "X не вернул access token." }
        vault.put(KEY_ACCESS_TOKEN, access)
        data.optString("refresh_token").takeIf { it.isNotBlank() }?.let { vault.put(KEY_REFRESH_TOKEN, it) }
        vault.put(KEY_EXPIRES_AT, (System.currentTimeMillis() + data.optLong("expires_in", 7200) * 1000L).toString())
        clearPending()
        return "X подключён. Разрешения: ${data.optString("scope", SCOPES)}"
    }

    fun isConnected(): Boolean = !vault.get(KEY_ACCESS_TOKEN).isNullOrBlank()

    /** Refreshes expired OAuth access tokens when X supplied a refresh token. */
    fun accessToken(): String? = synchronized(REFRESH_LOCK) { accessTokenLocked() }

    private fun accessTokenLocked(): String? {
        val current = vault.get(KEY_ACCESS_TOKEN)
        val expiresAt = vault.get(KEY_EXPIRES_AT)?.toLongOrNull() ?: 0L
        if (!current.isNullOrBlank() && expiresAt > System.currentTimeMillis() + 60_000L) return current
        val refresh = vault.get(KEY_REFRESH_TOKEN) ?: return null
        val clientId = vault.get(KEY_CLIENT_ID) ?: return null
        val body = FormBody.Builder()
            .add("grant_type", "refresh_token")
            .add("refresh_token", refresh)
            .add("client_id", clientId)
            .build()
        val request = Request.Builder().url(TOKEN_ENDPOINT)
            .header("Accept", "application/json").post(body).build()
        http.newCall(request).execute().use { response ->
            val raw = response.body?.string().orEmpty().take(64 * 1024)
            val json = try { JSONObject(raw) } catch (_: Exception) { return null }
            if (!response.isSuccessful) return null
            val token = json.optString("access_token").takeIf { it.isNotBlank() } ?: return null
            vault.put(KEY_ACCESS_TOKEN, token)
            json.optString("refresh_token").takeIf { it.isNotBlank() }?.let { vault.put(KEY_REFRESH_TOKEN, it) }
            vault.put(KEY_EXPIRES_AT, (System.currentTimeMillis() + json.optLong("expires_in", 7200) * 1000L).toString())
            return token
        }
    }

    fun verifyConnection(): String {
        val token = accessToken() ?: throw IllegalStateException("Сначала авторизуйте X через браузер.")
        val request = Request.Builder().url("https://api.x.com/2/users/me?user.fields=username")
            .header("Accept", "application/json")
            .header("Authorization", "Bearer $token")
            .get().build()
        http.newCall(request).execute().use { response ->
            val raw = response.body?.string().orEmpty().take(64 * 1024)
            val json = try { JSONObject(raw) } catch (_: Exception) {
                throw IllegalStateException("X вернул некорректный ответ (HTTP ${response.code}).")
            }
            if (!response.isSuccessful) {
                throw IllegalStateException("Проверка X не прошла (HTTP ${response.code}). Проверьте доступ приложения и срок токена.")
            }
            val user = json.optJSONObject("data")
            val username = user?.optString("username").orEmpty()
            return if (username.isNotBlank()) "Подключение успешно · @${username}" else "Подключение X успешно."
        }
    }

    fun disconnect() {
        listOf(KEY_CLIENT_ID, KEY_ACCESS_TOKEN, KEY_REFRESH_TOKEN, KEY_EXPIRES_AT, KEY_VERIFIER, KEY_STATE).forEach(vault::delete)
    }

    private fun clearPending() {
        vault.delete(KEY_VERIFIER)
        vault.delete(KEY_STATE)
    }

    private fun randomUrlSafe(size: Int): String {
        val bytes = ByteArray(size)
        SecureRandom().nextBytes(bytes)
        return Base64.encodeToString(bytes, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
    }

    private fun constantTimeEquals(a: String, b: String): Boolean {
        val aa = a.toByteArray(Charsets.UTF_8)
        val bb = b.toByteArray(Charsets.UTF_8)
        if (aa.size != bb.size) return false
        var diff = 0
        for (i in aa.indices) diff = diff or (aa[i].toInt() xor bb[i].toInt())
        return diff == 0
    }

    companion object {
        private val REFRESH_LOCK = Any()
        const val REDIRECT_URI = "aiautomationhub://oauth/x"
        private const val AUTH_ENDPOINT = "https://twitter.com/i/oauth2/authorize"
        private const val TOKEN_ENDPOINT = "https://api.x.com/2/oauth2/token"
        private const val SCOPES = "tweet.read tweet.write users.read offline.access"
        private const val KEY_CLIENT_ID = "twitter_oauth_client_id"
        private const val KEY_VERIFIER = "twitter_oauth_pkce_verifier"
        private const val KEY_STATE = "twitter_oauth_state"
        private const val KEY_ACCESS_TOKEN = "twitter_oauth_access_token"
        private const val KEY_REFRESH_TOKEN = "twitter_oauth_refresh_token"
        private const val KEY_EXPIRES_AT = "twitter_oauth_expires_at"
    }
}
