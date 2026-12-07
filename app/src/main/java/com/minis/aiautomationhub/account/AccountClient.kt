package com.minis.aiautomationhub.account

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.io.ByteArrayOutputStream
import java.text.SimpleDateFormat
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import org.json.JSONArray
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit

data class AccountUser(val id: String, val email: String, val createdAt: String)

data class AccountSession(val token: String, val user: AccountUser, val expiresAt: String)

/**
 * Minimal account API client. The server URL must be explicitly configured and HTTPS.
 * Session tokens are encrypted with an Android Keystore AES-GCM key before persistence.
 */
class AccountClient(context: Context) {

    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences("ai_automation_hub_account_secure", Context.MODE_PRIVATE)
    private val http = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .callTimeout(20, TimeUnit.SECONDS)
        .followRedirects(false)
        .followSslRedirects(false)
        .build()
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    fun register(baseUrl: String, email: String, password: String): String {
        val response = request(baseUrl, "/auth/register", JSONObject()
            .put("email", email.trim())
            .put("password", password), null)
        val user = response.optJSONObject("user") ?: throw AccountApiException("Сервер вернул некорректный ответ.")
        return user.optString("email", email.trim())
    }

    fun login(baseUrl: String, email: String, password: String): AccountSession {
        val response = request(baseUrl, "/auth/login", JSONObject()
            .put("email", email.trim())
            .put("password", password), null)
        val userJson = response.optJSONObject("user") ?: throw AccountApiException("Сервер вернул некорректный ответ.")
        val token = response.optString("token")
        if (token.isBlank()) throw AccountApiException("Сервер не вернул токен сессии.")
        val user = AccountUser(userJson.optString("id"), userJson.optString("email"), userJson.optString("createdAt"))
        val session = AccountSession(token, user, response.optString("expiresAt"))
        saveSession(session, baseUrl)
        return session
    }

    fun currentUser(baseUrl: String): AccountUser {
        val token = tokenFor(baseUrl) ?: throw AccountApiException("Выполните вход на этом сервере.")
        val data = request(baseUrl, "/auth/me", null, tokenFor(baseUrl))
        val user = data.optJSONObject("user") ?: throw AccountApiException("Сервер вернул некорректный ответ.")
        return AccountUser(user.optString("id"), user.optString("email"), user.optString("createdAt"))
    }

    private fun formatUtcTimestamp(epochMillis: Long): String {
        val formatter = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US)
        formatter.timeZone = TimeZone.getTimeZone("UTC")
        return formatter.format(Date(epochMillis))
    }

    /** Push timestamped script definitions. The caller never sends credentials or execution history. */
    fun pushSyncRecords(baseUrl: String, records: List<SyncPayload>): SyncPushResult {
        val array = JSONArray()
        records.take(500).forEach { record ->
            array.put(JSONObject()
                .put("scenarioId", record.scenarioId)
                .put("name", record.name)
                .put("payload", record.payload)
                .put("version", record.version.coerceAtLeast(1))
                .put("updatedAt", formatUtcTimestamp(record.updatedAtMillis))
                .put("deleted", record.deleted))
        }
        val response = request(baseUrl, "/sync/push", JSONObject().put("records", array), tokenFor(baseUrl))
        return SyncPushResult(
            accepted = response.optJSONArray("accepted").toStringList(),
            rejected = response.optJSONArray("rejected").toStringList()
        )
    }

    fun pullSyncRecords(baseUrl: String): List<RemoteSyncRecord> {
        val response = request(baseUrl, "/sync/pull", null, tokenFor(baseUrl))
        val array = response.optJSONArray("records") ?: return emptyList()
        return buildList {
            for (i in 0 until array.length()) {
                val item = array.optJSONObject(i) ?: continue
                add(RemoteSyncRecord(
                    scenarioId = item.optString("scenarioId"),
                    name = item.optString("name"),
                    payload = item.optString("payload"),
                    version = item.optInt("version", 1),
                    updatedAt = item.optString("updatedAt"),
                    deleted = item.optBoolean("deleted", false)
                ))
            }
        }
    }

    fun logout(baseUrl: String) {
        val token = tokenFor(baseUrl)
        try {
            if (token != null) request(baseUrl, "/auth/logout", null, token)
        } finally {
            clearSession()
        }
    }

    fun isSignedInLocally(): Boolean = loadToken() != null

    fun canUseSession(baseUrl: String): Boolean = tokenFor(baseUrl) != null

    private fun request(baseUrl: String, path: String, body: JSONObject?, token: String?): JSONObject {
        val normalized = baseUrl.trim().trimEnd('/')
        val uri = try { java.net.URI(normalized) } catch (_: Exception) {
            throw AccountApiException("Укажите корректный HTTPS-адрес сервера.")
        }
        if (!uri.scheme.equals("https", true) || uri.host.isNullOrBlank() || uri.userInfo != null ||
            uri.rawQuery != null || uri.rawFragment != null) {
            throw AccountApiException("Для аккаунта разрешён только HTTPS-адрес без логина, пароля, query и fragment.")
        }
        val builder = Request.Builder().url(normalized + path).header("Accept", "application/json")
        if (token != null) builder.header("Authorization", "Bearer $token")
        if (body != null) {
            builder.post(body.toString().toRequestBody(jsonMediaType))
        } else if (path == "/auth/logout") {
            builder.post(ByteArray(0).toRequestBody(jsonMediaType))
        } else {
            builder.get()
        }
        val response = try { http.newCall(builder.build()).execute() } catch (_: Exception) {
            throw AccountApiException("Не удалось связаться с сервером. Проверьте адрес и подключение.")
        }
        response.use { res ->
            val raw = try {
                res.body?.byteStream()?.use { input ->
                    val output = ByteArrayOutputStream()
                    val buffer = ByteArray(8192)
                    var total = 0
                    while (true) {
                        val count = input.read(buffer)
                        if (count < 0) break
                        total += count
                        if (total > MAX_RESPONSE_BYTES) {
                            throw AccountApiException("Ответ сервера превышает допустимый размер.")
                        }
                        output.write(buffer, 0, count)
                    }
                    output.toString(Charsets.UTF_8.name())
                }.orEmpty()
            } catch (e: AccountApiException) {
                throw e
            } catch (_: Exception) {
                throw AccountApiException("Не удалось прочитать ответ сервера.")
            }
            val parsed = try { JSONObject(raw) } catch (_: Exception) {
                throw AccountApiException("Сервер вернул ответ в неизвестном формате (HTTP ${res.code}).")
            }
            if (!res.isSuccessful) {
                val message = parsed.optJSONObject("error")?.optString("message")
                throw AccountApiException(message?.takeIf { it.isNotBlank() } ?: "Ошибка сервера (HTTP ${res.code}).")
            }
            return parsed.optJSONObject("data") ?: throw AccountApiException("Сервер вернул ответ без данных.")
        }
    }

    private fun JSONArray?.toStringList(): List<String> {
        if (this == null) return emptyList()
        return buildList { for (i in 0 until length()) add(optString(i)) }
    }

    private fun saveSession(session: AccountSession, baseUrl: String) {
        val ivAndCipher = encrypt(session.token.toByteArray(Charsets.UTF_8))
        val ivSize = 12
        val iv = ivAndCipher.copyOfRange(0, ivSize)
        val cipherText = ivAndCipher.copyOfRange(ivSize, ivAndCipher.size)
        prefs.edit()
            .putString("session_iv", Base64.encodeToString(iv, Base64.NO_WRAP))
            .putString("session_ciphertext", Base64.encodeToString(cipherText, Base64.NO_WRAP))
            .putString("user_email", session.user.email)
            .putString("session_expires_at", session.expiresAt)
            .putString("session_origin", originKey(baseUrl))
            .apply()
    }

    private fun tokenFor(baseUrl: String): String? {
        val requestedOrigin = try { originKey(baseUrl) } catch (_: Exception) { return null }
        if (prefs.getString("session_origin", null) != requestedOrigin) return null
        return loadToken()
    }

    private fun originKey(baseUrl: String): String {
        val uri = java.net.URI(baseUrl.trim().trimEnd('/'))
        if (!uri.scheme.equals("https", true) || uri.host.isNullOrBlank() || uri.userInfo != null ||
            uri.rawQuery != null || uri.rawFragment != null) {
            throw AccountApiException("Для аккаунта разрешён только корректный HTTPS-адрес без логина, пароля, query и fragment.")
        }
        val port = if (uri.port == -1 || uri.port == 443) "" else ":${uri.port}"
        return "https://${uri.host.lowercase()}$port"
    }

    private fun clearSession() {
        prefs.edit().remove("session_iv").remove("session_ciphertext")
            .remove("session_origin").remove("user_email").remove("session_expires_at").apply()
    }

    private fun loadToken(): String? {
        val ivText = prefs.getString("session_iv", null) ?: return null
        val cipherText = prefs.getString("session_ciphertext", null) ?: return null
        return try {
            val iv = Base64.decode(ivText, Base64.NO_WRAP)
            val encrypted = Base64.decode(cipherText, Base64.NO_WRAP)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(128, iv))
            String(cipher.doFinal(encrypted), Charsets.UTF_8).takeIf { it.isNotBlank() }
        } catch (_: Exception) {
            prefs.edit().remove("session_iv").remove("session_ciphertext").apply()
            null
        }
    }

    private fun encrypt(plain: ByteArray): ByteArray {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        return cipher.iv + cipher.doFinal(plain)
    }

    private fun getOrCreateKey(): SecretKey {
        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (keyStore.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        ).setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setRandomizedEncryptionRequired(true)
            .build())
        return generator.generateKey()
    }

    companion object {
        const val MAX_RESPONSE_BYTES = 512 * 1024
        private const val KEY_ALIAS = "ai_automation_hub_account_session_v1"
    }
}

class AccountApiException(message: String) : Exception(message)

/** Local-only sync payload; never include API keys, schedules or execution logs. */
data class SyncPayload(
    val scenarioId: String,
    val name: String,
    val payload: String,
    val version: Int,
    val updatedAtMillis: Long,
    val deleted: Boolean = false
)

data class RemoteSyncRecord(
    val scenarioId: String,
    val name: String,
    val payload: String,
    val version: Int,
    val updatedAt: String,
    val deleted: Boolean
)

data class SyncPushResult(val accepted: List<String>, val rejected: List<String>)
