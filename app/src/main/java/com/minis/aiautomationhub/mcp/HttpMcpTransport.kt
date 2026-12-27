package com.minis.aiautomationhub.mcp

import com.squareup.okhttp3.MediaType
import com.squareup.okhttp3.OkHttpClient
import com.squareup.okhttp3.Request
import com.squareup.okhttp3.RequestBody
import com.squareup.okhttp3.Response
import kotlinx.coroutines.CancellationException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.suspendCancellableCoroutine

const val JSON_MEDIA_TYPE = MediaType.get("application/json; charset=utf-8")
const val MCP_SESSION_ID_HEADER = "Mcp-Session-Id"

/**
 * HTTP-транспорт MCP (Streamable HTTP).
 *
 * Использует OkHttp (уже есть в зависимостях проекта).
 * Поддерживает:
 * - Bearer токен в Authorization заголовке,
 * - Произвольные extra headers,
 * - Mcp-Session-Id для сессии,
 * - Тайм-ауты соединения и чтения,
 * - Отмену через корутины.
 *
 * stdio не поддерживается — только HTTP.
 */
class HttpMcpTransport(
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .retryOnConnectionFailure(false)
        .build()
) : McpTransport {

    override val name: String = "http"

    private var sessionId: String? = null
    private var baseUrl: String = ""

    override suspend fun connect(
        config: McpServerConfig,
        timeoutMs: Long,
        isCancelled: () -> Boolean
    ): McpConnectionResult.Success {
        baseUrl = config.url.trimEnd('/')

        // Проверяем URL перед подключением (без сетевого вызова)
        McpValidator.checkUrl(config.url)?.let {
            throw IllegalArgumentException(it)
        }

        if (isCancelled()) throw McpCancellationException("Подключение отменено")

        // Отправляем initialize запрос
        val requestId = java.util.UUID.randomUUID().toString()
        val initParams = mapOf(
            "protocolVersion" to "2024-11-05",
            "capabilities" to mapOf(
                "roots" to mapOf("listChanged" to false),
                "sampling" to mapOf()
            ),
            "clientInfo" to mapOf(
                "name" to "AI Automation Hub",
                "version" to "1.0.0"
            )
        )

        val result = sendRequestRaw(
            method = "initialize",
            params = initParams,
            requestId = requestId,
            config = config,
            timeoutMs = timeoutMs,
            isCancelled = isCancelled
        ) ?: throw IllegalStateException("Пустой ответ от MCP-сервера при handshake")

        // Парсим ответ initialize
        val resultObj = when (val r = result) {
            is JSONObject -> r
            else -> throw IllegalStateException("Ожидался JSON-объект в ответе initialize")
        }

        val protocolVersion = resultObj.optString("protocolVersion", "unknown")
        val serverInfo = resultObj.optJSONObject("serverInfo")
        val serverName = serverInfo?.optString("name", null)
        val serverVersion = serverInfo?.optString("version", null)
        val capabilitiesObj = resultObj.optJSONObject("capabilities")

        val capabilities = McpServerCapabilities(
            tools = capabilitiesObj?.optJSONObject("tools") != null,
            resources = capabilitiesObj?.optJSONObject("resources") != null,
            prompts = capabilitiesObj?.optJSONObject("prompts") != null,
            logging = capabilitiesObj?.optJSONObject("logging") != null
        )

        // Отправляем уведомление initialized (не требует ответа)
        sendNotificationRaw(
            method = "notifications/initialized",
            params = null,
            config = config,
            timeoutMs = timeoutMs,
            isCancelled = isCancelled
        )

        return McpConnectionResult.Success(
            serverId = config.id,
            protocolVersion = protocolVersion,
            serverName = serverName,
            serverVersion = serverVersion,
            capabilities = capabilities
        )
    }

    override suspend fun sendNotification(
        method: String,
        params: Map<String, Any>?,
        timeoutMs: Long,
        isCancelled: () -> Boolean
    ) {
        sendNotificationRaw(method, params, getCurrentConfig(), timeoutMs, isCancelled)
    }

    override suspend fun sendRequest(
        method: String,
        params: Map<String, Any>?,
        timeoutMs: Long,
        isCancelled: () -> Boolean
    ): Any? {
        return sendRequestRaw(
            method = method,
            params = params,
            requestId = java.util.UUID.randomUUID().toString(),
            config = getCurrentConfig(),
            timeoutMs = timeoutMs,
            isCancelled = isCancelled
        )
    }

    override suspend fun close() {
        sessionId = null
        baseUrl = ""
    }

    // ==================== PRIVATE ====================

    private fun getCurrentConfig(): McpServerConfig {
        return McpServerConfig(
            id = "temp",
            name = "temp",
            url = baseUrl
        )
    }

    private suspend fun sendRequestRaw(
        method: String,
        params: Map<String, Any>?,
        requestId: String,
        config: McpServerConfig,
        timeoutMs: Long,
        isCancelled: () -> Boolean
    ): Any? {
        val request = McpRequest(id = requestId, method = method, params = params)
        val bodyJson = McpJson.requestToJson(request)

        return suspendCancellableCoroutine<Any?> { cont ->
            val httpRequest = buildRequest(config, bodyJson, isNotification = false)
            client.newCall(httpRequest).enqueue(object : com.squareup.okhttp3.Callback {
                override fun onFailure(call: com.squareup.okhttp3.Call, e: IOException) {
                    cont.resume(CancellationException("Network error: ${e.message}"))
                }

                override fun onResponse(call: com.squareup.okhttp3.Call, response: Response) {
                    response.body?.string()?.let { body ->
                        cont.resume(parseResponseBody(body, requestId))
                    } ?: run {
                        cont.resume(CancellationException("Empty response body"))
                    }
                    response.close()
                }
            })
        }.let { result ->
            if (result is CancellationException) throw result
            result
        }.also {
            // Check for cancellation after network call
            if (isCancelled()) throw McpCancellationException("Операция отменена после ответа сервера")
        }
    }

    private suspend fun sendNotificationRaw(
        method: String,
        params: Map<String, Any>?,
        config: McpServerConfig,
        timeoutMs: Long,
        isCancelled: () -> Boolean
    ) {
        val notification = McpNotification(method = method, params = params)
        val bodyJson = McpJson.notificationToJson(notification)

        suspendCancellableCoroutine<Unit> { cont ->
            val httpRequest = buildRequest(config, bodyJson, isNotification = true)
            client.newCall(httpRequest).enqueue(object : com.squareup.okhttp3.Callback {
                override fun onFailure(call: com.squareup.okhttp3.Call, e: IOException) {
                    cont.resume(CancellationException("Network error: ${e.message}"))
                }

                override fun onResponse(call: com.squareup.okhttp3.Call, response: Response) {
                    response.close()
                    cont.resume(Unit)
                }
            })
        }.let { result ->
            if (result is CancellationException) throw result
        }.also {
            if (isCancelled()) throw McpCancellationException("Операция отменена после ответа сервера")
        }
    }

    private fun buildRequest(
        config: McpServerConfig,
        bodyJson: String,
        isNotification: Boolean
    ): Request {
        val url = config.url
        val headersBuilder = com.squareup.okhttp3.Headers.Builder()

        // Session id if we have one
        sessionId?.let { headersBuilder.add(MCP_SESSION_ID_HEADER, it) }

        // Bearer token
        config.bearerToken?.let {
            headersBuilder.add("Authorization", "Bearer $it")
        }

        // Extra headers
        config.extraHeaders.forEach { (k, v) ->
            if (!k.equals("authorization", ignoreCase = true)) {
                headersBuilder.add(k, v)
            }
        }

        headersBuilder.add("Content-Type", "application/json")
        headersBuilder.add("Accept", "application/json, text/event-stream")

        return Request.Builder()
            .url(url)
            .headers(headersBuilder.build())
            .post(RequestBody.create(bodyJson, JSON_MEDIA_TYPE))
            .build()
    }

    private fun parseResponseBody(body: String, requestId: String): Any? {
        val trimmed = body.trim()
        if (trimmed.isEmpty()) return null

        // Handle SSE format (data: {...})
        val jsonPayload = if (trimmed.startsWith("data:")) {
            trimmed.substringAfter("data:").trim()
        } else trimmed

        val message = McpJson.parseMessage(jsonPayload)
        return when (message) {
            is McpResponse -> message.result
            is McpRpcError -> throw McpError(message.error.code, message.error.message, message.error.data)
            else -> throw IllegalStateException("Unexpected message type: ${message::class.simpleName}")
        }
    }
}
