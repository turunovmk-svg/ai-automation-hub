package com.minis.aiautomationhub.backend

import android.content.Context
import com.google.gson.Gson
import com.minis.aiautomationhub.script.HeaderSecretValidator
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
        private const val MAX_REQUEST_BYTES = 900 * 1024
        private const val MAX_RESPONSE_BYTES = 2 * 1024 * 1024
        private const val MAX_AUTH_TOKEN_CHARS = 16_384
        @Volatile private var instance: BackendClient? = null

        fun getInstance(context: Context): BackendClient {
            return instance ?: synchronized(this) {
                instance ?: BackendClient(context.applicationContext).also { instance = it }
            }
        }
    }

    private val prefs: SecurePreferences = SecurePreferences.getInstance(context)
    private val gson = ModelGson.gson

    /** Читаем URL при каждом запросе, чтобы изменение настроек применялось сразу. */
    private val baseUrl: String
        get() = prefs.getString("backend_base_url", "")?.trim().orEmpty().trimEnd('/')

    /** JWT-токен (из шифрованного хранилища). */
    private val authToken: String? get() = prefs.getString("backend_auth_token", null)


    /** Истина только когда настроен валидный HTTPS endpoint. */
    fun isConfigured(): Boolean {
        val uri = try { java.net.URI(baseUrl) } catch (_: Exception) { null }
        return uri != null && uri.scheme.equals("https", true) && !uri.host.isNullOrBlank() &&
            uri.userInfo == null && uri.query == null && uri.fragment == null
    }

    /** Сохранить базовый URL backend. */
    fun setBaseUrl(url: String) {
        val normalized = url.trim().trimEnd('/')
        val uri = try { java.net.URI(normalized) } catch (_: Exception) { null }
        require(uri != null && uri.scheme.equals("https", ignoreCase = true) &&
            !uri.host.isNullOrBlank() && uri.userInfo == null &&
            uri.query == null && uri.fragment == null
        ) { "Backend URL must be a valid HTTPS origin/path without credentials, query, or fragment" }
        check(prefs.putStringSync("backend_base_url", normalized)) {
            "Could not securely persist backend URL"
        }
    }

    /** Сохранить auth токен после успешного входа (шифрованно и синхронно). */
    fun setAuthToken(token: String): Boolean {
        val normalized = token.trim()
        if (normalized.isEmpty() || normalized.length > MAX_AUTH_TOKEN_CHARS ||
            normalized.any { it.isWhitespace() || it.isISOControl() }
        ) return false
        return prefs.putStringSync("backend_auth_token", normalized)
    }

    /** Очистить токен (выход). */
    fun clearAuthToken(): Boolean = prefs.removeSync("backend_auth_token")

    /** Проверить, авторизован ли клиент. */
    fun isAuthenticated(): Boolean = !authToken.isNullOrEmpty()

    /** Probe the configured Worker health endpoint without requiring an account token. */
    fun checkHealth(): BackendResponse = request("GET", "/health", requireAuth = false)

    /** Start a TikTok PKCE authorization using the server-side client secret. */
    fun startTikTokOAuth(state: String, codeVerifier: String): BackendResponse =
        request("POST", "/oauth/tiktok/start", body = gson.toJson(mapOf(
            "state" to state,
            "codeVerifier" to codeVerifier
        )))

    /** Exchange a native OpenSDK authorization code using the encrypted server-side PKCE verifier. */
    fun exchangeTikTokOAuth(code: String, state: String): BackendResponse =
        request("POST", "/oauth/tiktok/exchange", body = gson.toJson(mapOf(
            "code" to code,
            "state" to state
        )))

    /** Claim a short-lived, one-time TikTok token response after callback state verification. */
    fun claimTikTokOAuth(claimCode: String, state: String): BackendResponse =
        request("POST", "/oauth/tiktok/claim", body = gson.toJson(mapOf(
            "claimCode" to claimCode,
            "state" to state
        )))

    /** Refresh TikTok tokens through the Worker; client secret never leaves the server. */
    fun refreshTikTokOAuth(refreshToken: String): BackendResponse =
        request("POST", "/oauth/tiktok/refresh", body = gson.toJson(mapOf(
            "refreshToken" to refreshToken
        )))

    /** Выполнить HTTP-запрос с заголовками. */
    private fun request(
        method: String,
        path: String,
        body: String? = null,
        requireAuth: Boolean = true
    ): BackendResponse {
        if (requireAuth && !isAuthenticated()) {
            return BackendResponse(false, 401, null, "Not authenticated")
        }
        if (baseUrl.isBlank()) {
            return BackendResponse(false, 0, null, "Backend URL is not configured")
        }
        val configuredUri = try { java.net.URI(baseUrl) } catch (_: Exception) { null }
        if (configuredUri == null ||
            !configuredUri.scheme.equals("https", ignoreCase = true) ||
            configuredUri.host.isNullOrBlank() || configuredUri.userInfo != null ||
            configuredUri.query != null || configuredUri.fragment != null
        ) {
            return BackendResponse(false, 0, null, "Backend must use a valid HTTPS URL; reconfigure it in settings")
        }

        var connection: HttpURLConnection? = null
        return try {
            val url = URL("$baseUrl$path")
            connection = url.openConnection() as HttpURLConnection
            connection.instanceFollowRedirects = false
            connection.requestMethod = method
            connection.connectTimeout = 10_000
            connection.readTimeout = 15_000
            connection.setRequestProperty("Content-Type", "application/json; charset=utf-8")
            connection.setRequestProperty("Accept", "application/json")

            if (requireAuth) connection.setRequestProperty("Authorization", "Bearer $authToken")

            if (body != null) {
                val bytes = body.toByteArray(StandardCharsets.UTF_8)
                if (bytes.size > MAX_REQUEST_BYTES) {
                    return BackendResponse(false, 0, null,
                        "Request is too large; reduce the workflow or vault payload before retrying")
                }
                connection.doOutput = true
                connection.setFixedLengthStreamingMode(bytes.size)
                connection.outputStream.use { it.write(bytes) }
            }

            val statusCode = connection.responseCode
            val authTokenCleared = if (statusCode == 401 && requireAuth) {
                // Do not silently ignore a failed credential cleanup: otherwise the
                // client keeps presenting an expired token on every subsequent request.
                clearAuthToken()
            } else {
                true
            }
            if (statusCode in 300..399) {
                return BackendResponse(false, statusCode, null,
                    "Backend redirects are not followed for security; verify the configured HTTPS URL")
            }
            val stream = if (statusCode in 200..299) connection.inputStream else connection.errorStream
            val responseBody = stream?.use { input ->
                val output = java.io.ByteArrayOutputStream()
                val buffer = ByteArray(8192)
                var total = 0
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    total += count
                    if (total > MAX_RESPONSE_BYTES) throw java.io.IOException("Backend response too large")
                    output.write(buffer, 0, count)
                }
                output.toString("UTF-8")
            }
            val successful = statusCode in 200..299
            // Only extract a typed remote workflow from the Worker conflict contract.
            // Never expose the raw error body to UI/logging.
            val conflictScript = if (!successful && statusCode == 409 && path == "/auth/sync") {
                try {
                    val data = gson.fromJson(responseBody, Map::class.java)
                    val raw = data?.get("remoteScript") ?: return BackendResponse(
                        false, statusCode, null,
                        "Workflow version conflict: remote copy is unavailable; local data was preserved"
                    )
                    val remote = gson.fromJson(gson.toJson(raw), com.minis.aiautomationhub.script.ScriptDefinition::class.java)
                    val conflictId = data["conflictId"] as? String
                    @Suppress("UNCHECKED_CAST")
                    val remoteMap = gson.fromJson(gson.toJson(remote), Map::class.java) as? Map<String, Any>
                    if (remote.id.isBlank() || remote.id != conflictId || remote.name.isBlank() ||
                        remoteMap == null || containsInlineSensitiveHeader(remoteMap)) null else remote
                } catch (_: Exception) { null }
            } else null
            BackendResponse(
                success = successful,
                statusCode = statusCode,
                // Error bodies are untrusted and may echo submitted credentials or payloads.
                body = responseBody.takeIf { successful },
                conflictScript = conflictScript,
                error = when {
                    successful -> null
                    statusCode == 401 && requireAuth && !authTokenCleared ->
                        "Session expired or was rejected, and the saved token could not be cleared. Retry after checking secure storage; do not assume the session is signed out."
                    statusCode == 401 && requireAuth ->
                        "Session expired or was rejected. Sign in again."
                    statusCode == 409 && (path == "/auth/sync" || path == "/api/v1/scripts") ->
                        "Workflow version conflict: another device has different edits at the same version. Keep the local copy and resolve the conflict before retrying."
                    else -> "Backend request failed (HTTP $statusCode)"
                }
            )
        } catch (_: Exception) {
            BackendResponse(false, -1, null, "Backend request failed; check network and server configuration")
        } finally {
            connection?.disconnect()
        }
    }

    /**
     * A successful login/register response whose new token cannot be persisted must
     * not leave an older account's token silently active. Attempt to clear it and
     * report cleanup failure explicitly instead of claiming the client is signed out.
     */
    private fun tokenPersistenceFailure(statusCode: Int): BackendResponse {
        val oldTokenCleared = clearAuthToken()
        return BackendResponse(
            success = false,
            statusCode = statusCode,
            body = null,
            error = if (oldTokenCleared) {
                "Не удалось безопасно сохранить новый токен. Старая сессия очищена; проверьте защищённое хранилище и повторите вход."
            } else {
                "Не удалось сохранить новый токен и очистить старую сессию. Защищённое хранилище недоступно; не считайте выход выполненным."
            }
        )
    }

    /** Создать новый аккаунт и сохранить полученный токен. */
    fun register(username: String, password: String): BackendResponse {
        val payload = gson.toJson(mapOf("username" to username, "password" to password))
        val response = request("POST", "/auth/register", body = payload, requireAuth = false)
        if (!response.success) return response
        val token = try {
            val data = gson.fromJson(response.body, Map::class.java)
            (data?.get("token") as? String)?.takeIf { it.isNotBlank() }
        } catch (_: Exception) { null }
        if (token == null) return BackendResponse(false, response.statusCode, null,
            "Ответ сервера не содержит действительный токен авторизации")
        if (!setAuthToken(token)) return tokenPersistenceFailure(response.statusCode)
        return response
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
                body = null,
                error = "Ответ сервера не содержит действительный токен авторизации"
            )
        }
        if (!setAuthToken(token)) return tokenPersistenceFailure(response.statusCode)
        return response
    }

    /** Синхронизация с сервером: передаёт полные сценарии, а не только их счётчики. */
    fun sync(): BackendResponse = sync(allowDeletionRetry = true)

    private fun sync(allowDeletionRetry: Boolean): BackendResponse {
        val localScripts = listLocalScripts() ?: return BackendResponse(
            success = false,
            statusCode = 0,
            body = null,
            error = "Sync stopped: one or more local workflows could not be serialized safely"
        )
        if (localScripts.any(::containsInlineSensitiveHeader)) {
            return BackendResponse(
                success = false,
                statusCode = 0,
                body = null,
                error = "Sync blocked: replace inline HTTP credentials with {{secret:NAME}} before syncing"
            )
        }
        val repository = ScriptRepository.getInstance(context)
        val deletions = repository.getDeletionTombstones()
        val payload = gson.toJson(mapOf("scripts" to localScripts, "deletions" to deletions))
        val response = request("POST", "/auth/sync", body = payload)
        if (!response.success || response.body.isNullOrBlank()) return response

        return try {
            val data = gson.fromJson(response.body, Map::class.java)
            val remoteScriptsRaw = data?.get("scripts") as? List<*>
                ?: return BackendResponse(false, response.statusCode, null, "Server synchronization response is incomplete")
            val remoteDeletionsRaw = data?.get("deletedScripts") as? List<*>
                ?: return BackendResponse(false, response.statusCode, null, "Server deletion list is invalid")

            // Validate the complete response before mutating any local script/deletion state.
            val parsedDeletions = remoteDeletionsRaw.map { raw ->
                val deletion = raw as? Map<*, *>
                    ?: return BackendResponse(false, response.statusCode, null, "Server deletion record is invalid")
                val id = deletion["id"] as? String
                    ?: return BackendResponse(false, response.statusCode, null, "Server deletion identity is invalid")
                val versionNumber = deletion["version"] as? Number
                    ?: return BackendResponse(false, response.statusCode, null, "Server deletion version is invalid")
                val versionLong = versionNumber.toLong()
                if (!id.matches(Regex("^[A-Za-z0-9_.:-]{1,128}$")) ||
                    versionLong !in 1L..Int.MAX_VALUE.toLong() || versionNumber.toDouble() != versionLong.toDouble()) {
                    return BackendResponse(false, response.statusCode, null, "Server deletion record is invalid")
                }
                id to versionLong.toInt()
            }
            val parsedScripts = remoteScriptsRaw.map { raw ->
                val scriptMap = raw as? Map<*, *>
                    ?: return BackendResponse(false, response.statusCode, null, "Server workflow record is invalid")
                val id = scriptMap["id"] as? String
                    ?: return BackendResponse(false, response.statusCode, null, "Server workflow identity is invalid")
                val versionNumber = scriptMap["version"] as? Number
                    ?: return BackendResponse(false, response.statusCode, null, "Server workflow version is invalid")
                val versionLong = versionNumber.toLong()
                if (versionLong !in 1L..Int.MAX_VALUE.toLong() || versionNumber.toDouble() != versionLong.toDouble()) {
                    return BackendResponse(false, response.statusCode, null, "Server workflow version is invalid")
                }
                if (scriptMap["steps"] !is List<*> || containsInlineSensitiveHeader(scriptMap)) {
                    return BackendResponse(false, response.statusCode, null,
                        "Server returned an incomplete or unsafe workflow; local data was preserved")
                }
                val remote = com.minis.aiautomationhub.script.ScriptDefinition.fromJsonSafe(gson, gson.toJson(scriptMap))
                    ?: return BackendResponse(false, response.statusCode, null,
                        "Server returned an invalid workflow; local data was preserved")
                if (remote.id != id || remote.name.isBlank() ||
                    !id.matches(Regex("^[A-Za-z0-9_.:-]{1,128}$")) || remote.version <= 0) {
                    return BackendResponse(false, response.statusCode, null,
                        "Server workflow identity or version is invalid; local data was preserved")
                }
                remote
            }

            // A server response must not describe one workflow more than once, nor
            // describe the same ID as both live and deleted. Otherwise response order
            // would decide whether data is deleted/restored, making sync ambiguous.
            if (!hasUniqueSyncIdentities(
                    parsedScripts.map { it.id },
                    parsedDeletions.map { it.first }
                )) {
                return BackendResponse(
                    false, response.statusCode, null,
                    "Server synchronization response contains duplicate or contradictory workflow identities"
                )
            }

            // Preflight semantic conflicts for the entire validated response before applying
            // any remote tombstone. Otherwise a conflict on a later deletion could leave
            // earlier local workflows deleted even though sync returns failure.
            for ((id, version) in parsedDeletions) {
                val localTombstoneVersion = repository.getDeletionTombstones()
                    .firstOrNull { it["id"] == id }?.get("version") as? Number
                if (localTombstoneVersion != null && localTombstoneVersion.toInt() > version) {
                    continue
                }
                val local = repository.getScriptById(id)
                if (local != null && local.version > version) {
                    return BackendResponse(
                        false, response.statusCode, null,
                        "Remote deletion conflicts with a newer local workflow; local data was preserved"
                    )
                }
            }

            // Equal versions are only safe when they describe the same workflow. Detect
            // divergent edits before applying deletions or saving any other remote row.
            val localTombstonesBeforeApply = repository.getDeletionTombstones()
                .associateBy { it["id"] as? String ?: "" }
            for (remote in parsedScripts) {
                if (remote.id in localTombstonesBeforeApply) continue
                val local = repository.getScriptById(remote.id) ?: continue
                if (local.version == remote.version && gson.toJson(local) != gson.toJson(remote)) {
                    return BackendResponse(
                        false, response.statusCode, null,
                        "Workflow version conflict; local data was preserved"
                    )
                }
            }

            if (!repository.applyRemoteDeletionsAtomically(parsedDeletions)) {
                return BackendResponse(
                    false, response.statusCode, null,
                    "Remote deletions could not be applied atomically; local data was preserved"
                )
            }
            var needsDeletionResync = false
            val pendingDeletions = repository.getDeletionTombstones()
                .associateBy { it["id"] as? String ?: "" }
            for (remote in parsedScripts) {
                val id = remote.id
                // An explicit local delete is intent, not a missing local record.
                // If the server copy advanced concurrently, raise the tombstone and
                // retry sync once rather than silently resurrecting the deleted workflow.
                val pendingDeletion = pendingDeletions[id]
                if (pendingDeletion != null) {
                    val tombstoneVersion = (pendingDeletion["version"] as? Number)?.toInt() ?: 1
                    if (remote.version >= tombstoneVersion) {
                        val nextVersion = if (remote.version == Int.MAX_VALUE) Int.MAX_VALUE else remote.version + 1
                        if (nextVersion <= remote.version ||
                            !repository.advanceDeletionTombstone(id, nextVersion)) {
                            return BackendResponse(false, response.statusCode, null,
                                "Deletion conflict for '$id': could not preserve the local delete intent")
                        }
                        needsDeletionResync = true
                    }
                    continue
                }

                val existing = repository.getScriptById(id)
                if (existing == null) {
                    if (!repository.saveScript(remote)) {
                        return BackendResponse(false, response.statusCode, null,
                            "Could not persist a remote workflow locally; retry sync")
                    }
                } else if (remote.version > existing.version) {
                    if (!repository.saveScript(remote, overwrite = true)) {
                        return BackendResponse(false, response.statusCode, null,
                            "Could not update the local workflow from the server; local data was preserved")
                    }
                }
            }
            if (needsDeletionResync) {
                if (allowDeletionRetry) return sync(allowDeletionRetry = false)
                return BackendResponse(false, response.statusCode, null,
                    "A newer server copy conflicted with a local deletion. Retry sync to finish applying the deletion.")
            }
            response
        } catch (_: Exception) {
            BackendResponse(false, response.statusCode, null,
                "Server returned an invalid synchronization response")
        }
    }

    /** Fetch encrypted vault metadata and ciphertext; the backend never receives the passphrase or plaintext. */
    fun fetchEncryptedVault(): BackendResponse = request("GET", "/auth/vault")

    /** Store a client-encrypted vault blob. */
    fun saveEncryptedVault(vault: EncryptedVaultPayload): BackendResponse =
        request("PUT", "/auth/vault", body = gson.toJson(vault))

    /** Получить список сценариев с сервера. */
    fun fetchScripts(): BackendResponse {
        return request("GET", "/api/v1/scripts")
    }

    /** Сохранить сценарий на сервере. */
    fun saveScript(script: Map<String, Any>): BackendResponse {
        if (containsInlineSensitiveHeader(script)) {
            return BackendResponse(
                success = false,
                statusCode = 0,
                body = null,
                error = "Save blocked: replace inline HTTP credentials with {{secret:NAME}} before syncing"
            )
        }
        // Worker API accepts an envelope to keep single-save and bulk-sync payloads distinct.
        val payload = gson.toJson(mapOf("script" to script))
        return request("POST", "/api/v1/scripts", body = payload)
    }

    /** Полное сериализуемое содержимое сценариев для синхронизации. */
    private fun listLocalScripts(): List<Map<String, Any>>? {
        val repository = ScriptRepository.getInstance(context)
        val local = repository.getScripts()
        val serialized = ArrayList<Map<String, Any>>(local.size)
        for (script in local) {
            val item = try {
                @Suppress("UNCHECKED_CAST")
                gson.fromJson(gson.toJson(script), Map::class.java) as? Map<String, Any>
            } catch (_: Exception) {
                null
            } ?: return null
            serialized += item
        }
        // Never sync a partial snapshot: silently dropping one unserializable workflow
        // can make a later conflict/deletion decision destructive on another device.
        return serialized.takeIf { it.size == local.size }
    }
}
 

private fun hasLiteralSensitiveBodyCredential(body: String): Boolean =
    HeaderSecretValidator.hasInlineSensitiveBodyCredential(body)

private fun hasLiteralSensitiveQueryCredential(rawUrl: String): Boolean {
    val query = if (rawUrl.contains('?')) rawUrl.substringAfter('?').substringBefore('#') else return false
    // Normalize hyphen/underscore variants before checking so the sync guard
    // cannot be bypassed with alternate spellings of the same credential field.
    val sensitiveNames = setOf(
        "key", "api_key", "apikey", "x_api_key", "token", "access_token",
        "refresh_token", "auth", "authorization", "proxy_authorization", "password", "secret",
        "client_secret", "session", "cookie", "set_cookie", "access_key", "x_access_key", "x_auth_token"
    )
    return query.split('&').any { part ->
        if (part.isBlank()) false else {
            val pieces = part.split('=', limit = 2)
            val name = runCatching {
                java.net.URLDecoder.decode(pieces[0], StandardCharsets.UTF_8.name())
            }.getOrDefault(pieces[0]).lowercase()
            val normalizedName = name.replace('-', '_')
            val value = pieces.getOrElse(1) { "" }.trim()
            normalizedName in sensitiveNames && value.isNotBlank() &&
                !HeaderSecretValidator.isSafeSensitiveHeaderValue(name, value)
        }
    }
}

/**
 * Reject inline credentials in sensitive HTTP headers, credential query parameters, and recognizable credential fields inside legacy HTTP bodies before cloud sync.
 * Secret values belong in the device's encrypted secret store. Walk nested maps/lists because
 * HTTP steps may appear inside loop/condition bodies.
 */
internal fun containsInlineSensitiveHeader(value: Any?): Boolean {
    val placeholder = Regex("""\{\{secret:[A-Za-z0-9_.-]+}}""")
    val anyPlaceholder = Regex("""\{\{[^}]+\}""")
    val bearerPlaceholder = Regex("""(?i)Bearer\s+\{\{secret:[A-Za-z0-9_.-]+}}""")
    val sensitiveNames = setOf(
        "authorization", "proxy-authorization", "cookie", "set-cookie",
        "x-api-key", "api-key", "apikey", "api_key", "x_api_key", "access-key", "x-access-key", "x-auth-token"
    )
    return when (value) {
        is Map<*, *> -> {
            val unsafeXPost = (value["type"] as? String) == "x-publish-text" &&
                (value["text"] as? String)?.let { Regex("""(?i)\{\{\s*secret:[A-Za-z0-9_.-]+}}""").containsMatchIn(it) } == true
            val headers = value.entries.firstOrNull {
                it.key is String && (it.key as String).equals("headers", ignoreCase = true)
            }?.value
            val unsafeHeader = (headers as? Map<*, *>)?.entries?.any { (rawName, rawValue) ->
                val name = (rawName as? String)?.trim()?.lowercase().orEmpty()
                val text = rawValue as? String ?: ""
                val sensitive = HeaderSecretValidator.isSensitiveHeaderName(name)
                val trimmed = text.trim()
                val isSafe = HeaderSecretValidator.isSafeSensitiveHeaderValue(name, trimmed)
                sensitive && !text.isBlank() && !isSafe
            } == true
            val unsafeUrl = value.entries.any { (rawName, rawValue) ->
                (rawName as? String)?.equals("url", ignoreCase = true) == true &&
                    rawValue is String && hasLiteralSensitiveQueryCredential(rawValue)
            }
            val unsafeBody = value.entries.any { (rawName, rawValue) ->
                (rawName as? String)?.equals("body", ignoreCase = true) == true &&
                    rawValue is String && hasLiteralSensitiveBodyCredential(rawValue)
            }
            unsafeXPost || unsafeHeader || unsafeUrl || unsafeBody || value.values.any(::containsInlineSensitiveHeader)
        }
        is Iterable<*> -> value.any(::containsInlineSensitiveHeader)
        is Array<*> -> value.any(::containsInlineSensitiveHeader)
        else -> false
    }
}

/** Opaque client-encrypted settings/secret vault payload. Plaintext is never sent to the Worker. */
data class EncryptedVaultPayload(
    val version: Int,
    val salt: String,
    val iv: String,
    val ciphertext: String,
    /** 0 = legacy ciphertext without AAD; 1 = AES-GCM authenticated version metadata. */
    val aadVersion: Int = 0
)

/** Ответ от backend API. */
data class BackendResponse(
    val success: Boolean,
    val statusCode: Int,
    val body: String?,
    val error: String?,
    val conflictScript: com.minis.aiautomationhub.script.ScriptDefinition? = null
)

/**
 * Require the health payload contract implemented by this Android client.
 * A generic 200/"service" response is not proof that auth/sync endpoints match.
 */
internal fun isCompatibleBackendHealth(response: BackendResponse): Boolean {
    if (!response.success || response.statusCode != 200 || response.body.isNullOrBlank()) return false
    return try {
        val json = com.google.gson.JsonParser.parseString(response.body).asJsonObject
        val successElement = json.get("success")
        val success = successElement != null && !successElement.isJsonNull &&
            successElement.isJsonPrimitive && successElement.asJsonPrimitive.isBoolean &&
            successElement.asBoolean
        val serviceElement = json.get("service")
        val service = serviceElement?.takeUnless { it.isJsonNull }
        val serviceName = service?.takeIf { it.isJsonPrimitive && it.asJsonPrimitive.isString }?.asString
        val versionElement = json.get("version")
        val version = versionElement != null && !versionElement.isJsonNull &&
            versionElement.isJsonPrimitive && versionElement.asJsonPrimitive.isNumber &&
            try {
                java.math.BigDecimal(versionElement.asString).compareTo(java.math.BigDecimal.ONE) == 0
            } catch (_: NumberFormatException) {
                false
            }
        success && serviceName == "ai-automation-hub-backend" && version
    } catch (_: Exception) {
        false
    }
}


/**
 * Reject duplicate identities in a sync batch, including an ID present in both
 * the live workflow list and the deletion tombstones. This pure guard is shared
 * with JVM tests so malformed server responses cannot trigger order-dependent writes.
 */
internal fun hasUniqueSyncIdentities(scriptIds: List<String>, deletionIds: List<String>): Boolean {
    val allIds = scriptIds + deletionIds
    return allIds.size == allIds.toSet().size
}
