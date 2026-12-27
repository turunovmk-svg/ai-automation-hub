package com.minis.aiautomationhub.mcp

import org.json.JSONArray
import org.json.JSONObject

/**
 * JSON-RPC 2.0 сообщение (база протокола MCP).
 *
 * MCP построен поверх JSON-RPC 2.0: запросы, уведомления, ответы и ошибки
 * имеют единую структуру с полем jsonrpc = "2.0".
 */
sealed class McpMessage {
    abstract val jsonrpc: String = "2.0"
}

/** Запрос с id и ожиданием ответа. */
data class McpRequest(
    override val jsonrpc: String = "2.0",
    val id: String,
    val method: String,
    val params: Map<String, Any>? = null
) : McpMessage()

/** Уведомление без id и без ожидания ответа. */
data class McpNotification(
    override val jsonrpc: String = "2.0",
    val method: String,
    val params: Map<String, Any>? = null
) : McpMessage()

/** Успешный ответ. */
data class McpResponse(
    override val jsonrpc: String = "2.0",
    val id: String,
    val result: Any?
) : McpMessage()

/** Ошибка JSON-RPC. */
data class McpRpcError(
    override val jsonrpc: String = "2.0",
    val id: String?,
    val error: McpError
) : McpMessage()

/**
 * Сериализация/десериализация JSON-RPC сообщений.
 *
 * Gson уже есть в зависимостях проекта; здесь используется org.json для
 * совместимости с существующим кодом (HttpAiProvider использует JSONObject).
 */
object McpJson {

    fun requestToJson(request: McpRequest): String {
        val obj = JSONObject().apply {
            put("jsonrpc", request.jsonrpc)
            put("id", request.id)
            put("method", request.method)
            request.params?.let { params ->
                val p = JSONObject()
                params.forEach { (k, v) -> p.put(k, toJsonValue(v)) }
                put("params", p)
            }
        }
        return obj.toString()
    }

    fun notificationToJson(notification: McpNotification): String {
        val obj = JSONObject().apply {
            put("jsonrpc", notification.jsonrpc)
            put("method", notification.method)
            notification.params?.let { params ->
                val p = JSONObject()
                params.forEach { (k, v) -> p.put(k, toJsonValue(v)) }
                put("params", p)
            }
        }
        return obj.toString()
    }

    fun responseToJson(response: McpResponse): String {
        return JSONObject().apply {
            put("jsonrpc", response.jsonrpc)
            put("id", response.id)
            put("result", toJsonValue(response.result))
        }.toString()
    }

    fun errorToJson(error: McpRpcError): String {
        return JSONObject().apply {
            put("jsonrpc", error.jsonrpc)
            error.id?.let { put("id", it) }
            put("error", JSONObject().apply {
                put("code", error.error.code)
                put("message", error.error.message)
                error.data?.let { put("data", toJsonValue(it)) }
            })
        }.toString()
    }

    fun parseMessage(json: String): McpMessage {
        val obj = JSONObject(json)
        val jsonrpc = obj.optString("jsonrpc", null)
        if (jsonrpc != "2.0") {
            throw IllegalArgumentException("Not a JSON-RPC 2.0 message")
        }
        val id = obj.optString("id", null)
        val method = obj.optString("method", null)

        if (obj.has("result")) {
            return McpResponse(
                id = id ?: "",
                result = fromJsonValue(obj.get("result"))
            )
        }
        if (obj.has("error")) {
            val errObj = obj.getJSONObject("error")
            return McpRpcError(
                id = id,
                error = McpError(
                    code = errObj.optInt("code", -32603),
                    message = errObj.optString("message", "Unknown error"),
                    data = fromJsonValue(errObj.opt("data"))
                )
            )
        }
        if (method != null) {
            val params = if (obj.has("params")) obj.getJSONObject("params").toMap() else null
            if (obj.has("id")) {
                return McpRequest(id = id ?: "", method = method, params = params)
            } else {
                return McpNotification(method = method, params = params)
            }
        }
        throw IllegalArgumentException("Invalid JSON-RPC message")
    }

    private fun toJsonValue(any: Any?): Any {
        return when (any) {
            null -> JSONObject.NULL
            is String -> any
            is Number -> any
            is Boolean -> any
            is Map<*, *> -> {
                val obj = JSONObject()
                (any as Map<String, Any>).forEach { (k, v) -> obj.put(k, toJsonValue(v)) }
                obj
            }
            is List<*> -> {
                val arr = JSONArray()
                any.forEach { arr.put(toJsonValue(it)) }
                arr
            }
            else -> any.toString()
        }
    }

    private fun fromJsonValue(any: Any?): Any {
        return when (any) {
            is JSONObject -> any.toMap()
            is JSONArray -> {
                val list = mutableListOf<Any>()
                for (i in 0 until any.length()) {
                    list.add(fromJsonValue(any.get(i)))
                }
                list
            }
            else -> any
        }
    }

    private fun JSONObject.toMap(): Map<String, Any> {
        val map = mutableMapOf<String, Any>()
        val keys = keys()
        while (keys.hasNext()) {
            val key = keys.next()
            map[key] = fromJsonValue(get(key))
        }
        return map
    }
}
