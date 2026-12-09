package com.minis.aiautomationhub.backend

import android.content.Context
import com.google.gson.Gson
import com.minis.aiautomationhub.script.ModelGson
import com.minis.aiautomationhub.script.ScriptRepository
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.nio.charset.StandardCharsets

/**
 * Клиент backend API для AI Automation Hub.
 *
 * Общается с сервером по REST:
 *   POST   /auth/login        — вход, возвращает JWT-токен
 *   POST   /auth/sync         — синхронизация сценариев
 *   GET    /api/v1/scripts    — список сценариев
 *   POST   /api/v1/scripts    — сохранить сценарий
 *
 * Все запросы требуют заголовка Authorization: Bearer <token>,
 * кроме /auth/login.
 *
 * Токен и базовый URL хранятся в SharedPreferences.
 */
class BackendClient private constructor(private val context: Context) {

    companion object {
        @Volatile private var instance: BackendClient? = null

        fun getInstance(context: Context): BackendClient {
            return instance ?: synchronized(this) {
                instance ?: BackendClient(context.applicationContext).also { instance = it }
            }
        }
    }

    private val prefs: SecurePreferences = SecurePreferences.getInstance(context)
    private val gson = ModelGson.gson

    /** Базовый URL (из шифрованного хранилища). */
    private val baseUrl: String =
        prefs.getString("backend_base_url", "https://api.example.com") ?: "https://api.example.com"

    /** JWT-токен (из шифрованного хранилища). */
    private val authToken: String? get() = prefs.getString("backend_auth_token", null)


    /** Сохранить базовый URL backend. */
    fun setBaseUrl(url: String) {
        prefs.putString("backend_base_url", url)
    }

    /** Сохранить auth токен после успешного входа (шифрованно). */
    fun setAuthToken(token: String) {
        prefs.putString("backend_auth_token", token)
    }

    /** Очистить токен (выход). */
    fun clearAuthToken() {
        prefs.remove("backend_auth_token")
    }

    /** Проверить, авторизован ли клиент. */
    fun isAuthenticated(): Boolean = !authToken.isNullOrEmpty()

    /** Выполнить HTTP-запрос с заголовками. */
    private fun request(
        method: String,
        path: String,
        body: String? = null,
        requireAuth: Boolean = true
    ): BackendResponse {
        val url = URL("$baseUrl$path")
        val connection = url.openConnection() as HttpURLConnection
        connection.requestMethod = method
        connection.connectTimeout = 10_000
        connection.readTimeout = 15_000
        connection.setRequestProperty("Content-Type", "application/json; charset=utf-8")
        connection.setRequestProperty("Accept", "application/json")

        if (requireAuth) {
            if (!isAuthenticated()) {
                return BackendResponse(
                    success = false,
                    statusCode = 401,
                    body = null,
                    error = "Not authenticated"
                )
            }
            connection.setRequestProperty("Authorization", "Bearer $authToken")
        }

        body?.let {
            connection.doOutput = true
            OutputStreamWriter(connection.outputStream, StandardCharsets.UTF_8).use { writer ->
                writer.write(it)
            }
        }

        return try {
            val statusCode = connection.responseCode
            val stream = if (statusCode in 200..299) connection.inputStream else connection.errorStream
            val responseBody = stream?.bufferedReader(StandardCharsets.UTF_8)?.use { it.readText() }
            BackendResponse(
                success = statusCode in 200..299,
                statusCode = statusCode,
                body = responseBody,
                error = if (statusCode in 200..299) null else responseBody ?: "HTTP $statusCode"
            )
        } catch (e: Exception) {
            BackendResponse(
                success = false,
                statusCode = -1,
                body = null,
                error = e.message ?: e.toString()
            )
        } finally {
            connection.disconnect()
        }
    }

    /** Вход в систему. Возвращает токен при успехе. */
    fun login(username: String, password: String): BackendResponse {
        val payload = gson.toJson(mapOf("username" to username, "password" to password))
        val response = request("POST", "/auth/login", body = payload, requireAuth = false)
        if (!response.success) return response

        // Успешный HTTP-код без токена не означает успешную авторизацию.
        val token = try {
            val data = gson.fromJson(response.body, Map::class.java)
            (data?.get("token") as? String)?.takeIf { it.isNotBlank() }
        } catch (_: Exception) {
            null
        }
        if (token == null) {
            return BackendResponse(
                success = false,
                statusCode = response.statusCode,
                body = response.body,
                error = "Ответ сервера не содержит действительный токен авторизации"
            )
        }
        setAuthToken(token)
        return response
    }

    /** Синхронизация с сервером: загрузить сценарии, отправить локальные. */
    fun sync(): BackendResponse {
        // Отправляем локальные сценарии на сервер
        val localScripts = listLocalScripts()
        val payload = gson.toJson(mapOf("scripts" to localScripts))
        val response = request("POST", "/auth/sync", body = payload)

        if (response.success) {
            // Парсим ответ с удалёнными сценариями
            val data = gson.fromJson(response.body, Map::class.java)
            val remoteScripts = (data?.get("scripts") as? List<*>)?.filterIsInstance<Map<*, *>>() ?: emptyList()
            val repository = ScriptRepository.getInstance(context)
            remoteScripts.forEach { scriptMap ->
                val id = scriptMap["id"] as? String ?: return@forEach
                val name = scriptMap["name"] as? String ?: id
                val version = (scriptMap["version"] as? Number)?.toInt() ?: 1
                val existing = repository.getScriptById(id)
                if (existing != null) {
                    // Обновляем версию только если сервер версия свежее
                    if (version > existing.version) {
                        repository.saveScript(existing.copy(version = version), overwrite = true)
                    }
                } else {
                    // Создаём новый сценарий с сохранением id/name/version.
                    // Полные шаги синхронизируются отдельно через fetchScripts.
                    val newScript = com.minis.aiautomationhub.script.ScriptDefinition(
                        id = id,
                        name = name,
                        version = version,
                        steps = emptyList(),
                        layout = null
                    )
                    repository.saveScript(newScript)
                }
            }
        }
        return response
    }

    /** Получить список сценариев с сервера. */
    fun fetchScripts(): BackendResponse {
        return request("GET", "/api/v1/scripts")
    }

    /** Сохранить сценарий на сервере. */
    fun saveScript(script: Map<String, Any>): BackendResponse {
        val payload = gson.toJson(script)
        return request("POST", "/api/v1/scripts", body = payload)
    }

    /** Список локальных сценариев для синхронизации. */
    private fun listLocalScripts(): List<Map<String, Any>> {
        val repository = ScriptRepository.getInstance(context)
        return repository.getScripts().map { script ->
            mapOf(
                "id" to script.id,
                "name" to script.name,
                "steps" to script.steps.size,
                "version" to script.version
            )
        }
    }
}

/** Ответ от backend API. */
data class BackendResponse(
    val success: Boolean,
    val statusCode: Int,
    val body: String?,
    val error: String?
)
