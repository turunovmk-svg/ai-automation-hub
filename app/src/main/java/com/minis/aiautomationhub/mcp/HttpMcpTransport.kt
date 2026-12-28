package com.minis.aiautomationhub.mcp

import okhttp3.MediaType
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.Response
import kotlinx.coroutines.CancellationException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

val JSON_MEDIA_TYPE: MediaType = "application/json; charset=utf-8".toMediaType()
const val MCP_SESSION_ID_HEADER = "Mcp-Session-Id"

class HttpMcpTransport(
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .retryOnConnectionFailure(false)
        .build()
) : McpTransport {

    override val name: String = "http"

    @Volatile private var sessionId: String? = null
    @Volatile private var activeConfig: McpServerConfig? = null
    private var baseUrl: String = ""

    override suspend fun connect(
        config: McpServerConfig,
        timeoutMs: Long,
        isCancelled: () -> Boolean
    ): McpConnectionResult.Success {
        baseUrl = config.url.trimEnd('/')
        activeConfig = config
        McpValidator.checkUrl(config.url)?.let {
            throw IllegalArgumentException(it)
        }
        if (isCancelled()) throw McpCancellationException("Подключение отменено")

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

        // McpJson.parseMessage normalizes nested JSON objects into Maps.
        // Accept that normalized representation as well as a JSONObject so the
        // handshake works consistently for all JSON-RPC response paths.
        val resultObj = when (val r = result) {
            is org.json.JSONObject -> r
            is Map<*, *> -> org.json.JSONObject(r)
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
        activeConfig = null
        baseUrl = ""
    }

    private fun getCurrentConfig(): McpServerConfig {
        // Keep authentication and caller-supplied headers for tools/list and tools/call.
        // Rebuilding a URL-only config here silently dropped the Bearer token after
        // initialize, causing servers to reject every subsequent JSON-RPC request.
        return activeConfig ?: McpServerConfig(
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
        if (isCancelled()) throw McpCancellationException("Операция отменена до отправки запроса")
        val request = McpRequest(id = requestId, method = method, params = params)
        val bodyJson = McpJson.requestToJson(request)
        return suspendCancellableCoroutine<Any?> { cont ->
            val call = client.newCall(buildRequest(config, bodyJson, isNotification = false))
            call.timeout().timeout(timeoutMs, TimeUnit.MILLISECONDS)
            cont.invokeOnCancellation { call.cancel() }
            call.enqueue(object : okhttp3.Callback {
                override fun onFailure(call: okhttp3.Call, e: java.io.IOException) {
                    if (cont.isActive) cont.resumeWith(Result.failure(e))
                }

                override fun onResponse(call: okhttp3.Call, response: Response) {
                    response.use {
                        try {
                            if (!it.isSuccessful) {
                                throw McpTransportException(
                                    code = it.code,
                                    message = "MCP HTTP ${it.code}"
                                )
                            }
                            // Streamable HTTP servers may assign a session during initialize.
                            // Preserve it for notifications and subsequent JSON-RPC requests.
                            sessionId = it.header(MCP_SESSION_ID_HEADER) ?: sessionId
                            val body = it.body?.string()
                                ?: throw IllegalStateException("Пустой ответ MCP-сервера")
                            val result = parseResponseBody(body, requestId)
                            if (cont.isActive) cont.resume(result)
                        } catch (error: Throwable) {
                            if (cont.isActive) cont.resumeWith(Result.failure(error))
                        }
                    }
                }
            })
        }.also {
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
        if (isCancelled()) throw McpCancellationException("Операция отменена до отправки уведомления")
        val notification = McpNotification(method = method, params = params)
        val bodyJson = McpJson.notificationToJson(notification)
        suspendCancellableCoroutine<Unit> { cont ->
            val call = client.newCall(buildRequest(config, bodyJson, isNotification = true))
            call.timeout().timeout(timeoutMs, TimeUnit.MILLISECONDS)
            cont.invokeOnCancellation { call.cancel() }
            call.enqueue(object : okhttp3.Callback {
                override fun onFailure(call: okhttp3.Call, e: java.io.IOException) {
                    if (cont.isActive) cont.resumeWith(Result.failure(e))
                }

                override fun onResponse(call: okhttp3.Call, response: Response) {
                    response.use {
                        if (!it.isSuccessful) {
                            if (cont.isActive) cont.resumeWith(
                                Result.failure(java.io.IOException("MCP HTTP ${it.code}"))
                            )
                        } else if (cont.isActive) {
                            cont.resume(Unit)
                        }
                    }
                }
            })
        }
        if (isCancelled()) throw McpCancellationException("Операция отменена после отправки уведомления")
    }

    private fun buildRequest(
        config: McpServerConfig,
        bodyJson: String,
        isNotification: Boolean
    ): Request {
        val url = config.url
        val headersBuilder = okhttp3.Headers.Builder()
        sessionId?.let { headersBuilder.add(MCP_SESSION_ID_HEADER, it) }
        config.bearerToken?.let {
            headersBuilder.add("Authorization", "Bearer $it")
        }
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
            .post(bodyJson.toRequestBody(JSON_MEDIA_TYPE))
            .build()
    }

    private fun parseResponseBody(body: String, requestId: String): Any? {
        val trimmed = body.trim()
        if (trimmed.isEmpty()) return null
        val jsonPayload = if (trimmed.startsWith("data:")) {
            trimmed.substringAfter("data:").trim()
        } else trimmed
        val message = McpJson.parseMessage(jsonPayload)
        return when (message) {
            is McpResponse -> message.result
            is McpRpcError -> throw McpRpcErrorException(message.error.code, message.error.message, message.error.data)
            else -> throw IllegalStateException("Unexpected message type: ${message::class.simpleName}")
        }
    }
}

class McpRpcErrorException(
    val code: Int,
    override val message: String,
    val data: Any? = null
) : Exception(message)
