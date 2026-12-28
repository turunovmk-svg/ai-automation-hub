package com.minis.aiautomationhub.mcp

import kotlinx.coroutines.CancellationException
import java.time.Instant
import java.util.concurrent.ConcurrentHashMap

/**
 * Реализация [McpClient].
 *
 * Управляет жизненным циклом подключений к MCP-серверам:
 * - транспорт (HttpMcpTransport) на сервер,
 * - состояние подключения (McpConnectionState),
 * - кэш найденных инструментов,
 * - отмена операций.
 *
 * Не хранит значения секретов — токены передаются через McpServerConfig.bearerToken,
 * который должен быть получен из CredentialStore (Android Keystore) перед вызовом.
 */
class McpClientImpl(
    private val transportFactory: (McpServerConfig) -> McpTransport = {
        HttpMcpTransport()
    },
    private val defaultTimeoutMs: Long = 30_000,
    private val maxToolsSize: Int = 50_000
) : McpClient {

    private val transports = ConcurrentHashMap<String, McpTransport>()
    private val states = ConcurrentHashMap<String, McpConnectionState>()
    private val configs = ConcurrentHashMap<String, McpServerConfig>()
    private val toolsCache = ConcurrentHashMap<String, List<McpTool>>()
    private val errors = ConcurrentHashMap<String, String>()

    private val connectTimeoutMs: Long
        get() = defaultTimeoutMs

    override suspend fun connect(config: McpServerConfig): McpConnectionResult {
        // Проверяем валидность URL и транспорта
        McpValidator.checkUrl(config.url)?.let {
            return McpConnectionResult.Error(
                serverId = config.id,
                message = it,
                state = McpConnectionState.ERROR
            )
        }

        if (config.transport == McpTransportType.STDIO_UNSUPPORTED) {
            return McpConnectionResult.Error(
                serverId = config.id,
                message = "Транспорт stdio не поддерживается на Android. Используйте HTTP.",
                state = McpConnectionState.ERROR
            )
        }

        // Сохраняем конфигурацию
        configs[config.id] = config
        states[config.id] = McpConnectionState.CONNECTING
        errors.remove(config.id)

        val transport = transportFactory(config)
        transports[config.id] = transport

        return try {
            val handshake = transport.connect(
                config = config,
                timeoutMs = connectTimeoutMs,
                isCancelled = { Thread.interrupted() }
            )

            states[config.id] = McpConnectionState.CONNECTED
            errors.remove(config.id)

            McpConnectionResult.Success(
                serverId = config.id,
                protocolVersion = handshake.protocolVersion,
                serverName = handshake.serverName,
                serverVersion = handshake.serverVersion,
                capabilities = handshake.capabilities
            )
        } catch (e: McpCancellationException) {
            states[config.id] = McpConnectionState.DISCONNECTED
            transports.remove(config.id)
            McpConnectionResult.Error(
                serverId = config.id,
                message = "Подключение отменено",
                state = McpConnectionState.DISCONNECTED
            )
        } catch (e: McpTransportError) {
            val state = if (e.code in 401..403) McpConnectionState.AUTH_FAILED else McpConnectionState.ERROR
            states[config.id] = state
            errors[config.id] = e.message
            transports.remove(config.id)
            if (state == McpConnectionState.AUTH_FAILED) {
                McpConnectionResult.AuthFailed(
                    serverId = config.id,
                    message = e.message
                )
            } else {
                McpConnectionResult.Error(
                    serverId = config.id,
                    message = e.message,
                    state = state
                )
            }
        } catch (e: Exception) {
            states[config.id] = McpConnectionState.ERROR
            errors[config.id] = e.message
            transports.remove(config.id)
            McpConnectionResult.Error(
                serverId = config.id,
                message = "Ошибка подключения: ${e.message}",
                state = McpConnectionState.ERROR
            )
        }
    }

    override suspend fun disconnect(serverId: String) {
        val transport = transports.remove(serverId)
        transport?.close()
        states[serverId] = McpConnectionState.DISCONNECTED
        toolsCache.remove(serverId)
        errors.remove(serverId)
    }

    override suspend fun listTools(serverId: String): McpToolsResult {
        ensureConnected(serverId) ?: return McpToolsResult.Error(
            message = "Сервер не подключён",
            state = states[serverId] ?: McpConnectionState.DISCONNECTED
        )

        val transport = transports[serverId]
            ?: return McpToolsResult.Error(
            message = "Транспорт не найден",
            state = McpConnectionState.ERROR
        )

        return try {
            val result = transport.sendRequest(
                method = "tools/list",
                params = null,
                timeoutMs = connectTimeoutMs,
                isCancelled = { Thread.interrupted() }
            )

            val tools = parseToolsResult(result, serverId)
            toolsCache[serverId] = tools

            McpToolsResult.Success(tools = tools)
        } catch (e: McpCancellationException) {
            McpToolsResult.Error(
                message = "Операция отменена",
                state = McpConnectionState.DISCONNECTED
            )
        } catch (e: McpTransportError) {
            val state = if (e.code in 401..403) McpConnectionState.AUTH_FAILED else McpConnectionState.ERROR
            states[serverId] = state
            errors[serverId] = e.message
            if (state == McpConnectionState.AUTH_FAILED) {
                McpToolsResult.AuthFailed(message = e.message)
            } else {
                McpToolsResult.Error(message = e.message, state = state)
            }
        } catch (e: Exception) {
            states[serverId] = McpConnectionState.ERROR
            errors[serverId] = e.message
            McpToolsResult.Error(
                message = "Ошибка получения инструментов: ${e.message}",
                state = McpConnectionState.ERROR
            )
        }
    }

    override suspend fun callTool(
        serverId: String,
        toolName: String,
        arguments: Map<String, Any>
    ): McpToolCallResult {
        ensureConnected(serverId) ?: return McpToolCallResult.Error(
            message = "Сервер не подключён",
            state = states[serverId] ?: McpConnectionState.DISCONNECTED
        )

        // Валидируем имя инструмента (только исходное имя из протокола)
        McpValidator.checkToolName(toolName)?.let {
            return McpToolCallResult.Error(
                message = it,
                state = McpConnectionState.ERROR
            )
        }

        // Валидируем размер аргументов
        McpValidator.checkArgumentsSize(arguments, maxToolsSize)?.let {
            return McpToolCallResult.Error(
                message = it,
                state = McpConnectionState.ERROR
            )
        }

        val transport = transports[serverId]
            ?: return McpToolCallResult.Error(
            message = "Транспорт не найден",
            state = McpConnectionState.ERROR
        )

        return try {
            val result = transport.sendRequest(
                method = "tools/call",
                params = mapOf(
                    "name" to toolName,
                    "arguments" to arguments
                ),
                timeoutMs = connectTimeoutMs,
                isCancelled = { Thread.interrupted() }
            )

            McpToolCallResult.Success(output = result)
        } catch (e: McpCancellationException) {
            McpToolCallResult.Error(
                message = "Операция отменена",
                state = McpConnectionState.DISCONNECTED
            )
        } catch (e: McpTransportError) {
            val state = if (e.code in 401..403) McpConnectionState.AUTH_FAILED else McpConnectionState.ERROR
            states[serverId] = state
            errors[serverId] = e.message
            if (state == McpConnectionState.AUTH_FAILED) {
                McpToolCallResult.AuthFailed(message = e.message)
            } else {
                McpToolCallResult.Error(message = e.message, state = state)
            }
        } catch (e: Exception) {
            states[serverId] = McpConnectionState.ERROR
            errors[serverId] = e.message
            McpToolCallResult.Error(
                message = "Ошибка вызова инструмента: ${e.message}",
                state = McpConnectionState.ERROR
            )
        }
    }

    override fun getConnectionState(serverId: String): McpConnectionState {
        return states[serverId] ?: McpConnectionState.DISCONNECTED
    }

    override fun listConnections(): List<McpConnectionRecord> {
        return configs.values.map { config ->
            val state = states[config.id] ?: McpConnectionState.DISCONNECTED
            val toolCount = toolsCache[config.id]?.size ?: 0
            McpConnectionRecord(
                serverId = config.id,
                name = config.name,
                url = config.url,
                state = state,
                toolCount = toolCount,
                lastConnectedAt = if (state == McpConnectionState.CONNECTED) Instant.now() else null,
                lastError = errors[config.id]
            )
        }
    }

    override fun getServerConfig(serverId: String): McpServerConfig? {
        return configs[serverId]
    }

    override fun updateServerConfig(config: McpServerConfig) {
        configs[config.id] = config
    }

    override fun removeServer(serverId: String) {
        disconnect(serverId)
        configs.remove(serverId)
        states.remove(serverId)
        toolsCache.remove(serverId)
        errors.remove(serverId)
    }

    // ==================== PRIVATE ====================

    private fun ensureConnected(serverId: String): Boolean {
        val state = states[serverId]
        return state == McpConnectionState.CONNECTED
    }

    private fun parseToolsResult(result: Any?, serverId: String): List<McpTool> {
        val resultObj = when (val r = result) {
            is org.json.JSONObject -> r
            else -> throw IllegalStateException("Ожидался JSON-объект в ответе tools/list")
        }

        val toolsArray = resultObj.optJSONArray("tools")
            ?: return emptyList()

        val tools = mutableListOf<McpTool>()
        for (i in 0 until toolsArray.length()) {
            val toolObj = toolsArray.getJSONObject(i)
            val name = toolObj.optString("name", null)
                ?: throw IllegalStateException("Инструмент без имени в ответе сервера")
            val description = toolObj.optString("description", null)
            val inputSchemaObj = toolObj.optJSONObject("inputSchema")
            val inputSchema = if (inputSchemaObj != null) inputSchemaObj.toMap() else null

            tools.add(
                McpTool(
                    name = name,
                    description = description,
                    inputSchema = inputSchema,
                    serverId = serverId
                )
            )
        }

        return tools
    }

    fun shutdown() {
        transports.keys.toList().forEach { id ->
            transports[id]?.close()
        }
        transports.clear()
        states.clear()
        configs.clear()
        toolsCache.clear()
        errors.clear()
    }

    companion object {
        @Volatile private var instance: McpClientImpl? = null

        fun getInstance(): McpClientImpl {
            return instance ?: synchronized(this) {
                instance ?: McpClientImpl().also { instance = it }
            }
        }
    }
}

/**
 * Расширение JSONObject для удобного преобразования в Map.
 */
private fun org.json.JSONObject.toMap(): Map<String, Any> {
    val map = mutableMapOf<String, Any>()
    val keys = keys()
    while (keys.hasNext()) {
        val key = keys.next()
        map[key] = fromJsonValue(get(key))
    }
    return map
}

private fun fromJsonValue(any: Any?): Any {
    return when (any) {
        is org.json.JSONObject -> any.toMap()
        is org.json.JSONArray -> {
            val list = mutableListOf<Any>()
            for (i in 0 until any.length()) {
                list.add(fromJsonValue(any.get(i)))
            }
            list
        }
        else -> any
    }
}

/**
 * Исключение для ошибок протокола MCP с кодом HTTP-статуса.
 */
class McpTransportError(
    val code: Int,
    val message: String,
    val data: Any? = null
) : Exception(message)
