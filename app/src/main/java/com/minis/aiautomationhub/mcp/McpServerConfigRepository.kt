package com.minis.aiautomationhub.mcp

import android.content.Context
import com.minis.aiautomationhub.backend.SecurePreferences
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant

sealed class McpConfigStoreResult {
    data class Success(val configs: List<McpServerConfig>) : McpConfigStoreResult()
    data class Failure(val message: String) : McpConfigStoreResult()
}

/** Encrypted device-level MCP configuration. Credentials never leave SecurePreferences. */
class McpServerConfigRepository internal constructor(
    private val read: () -> Pair<Boolean, String?>,
    private val write: (String) -> Boolean
) {
    companion object {
        private const val STORAGE_KEY = "mcp_server_configs_v1"
        private const val MAX_CONFIGS = 50
        private const val MAX_DOCUMENT_CHARS = 256_000

        fun from(context: Context): McpServerConfigRepository {
            val secure = SecurePreferences.getInstance(context.applicationContext)
            return McpServerConfigRepository(
                read = {
                    val result = secure.readStringResult(STORAGE_KEY)
                    result.readable to result.value
                },
                write = { value -> secure.putStringSync(STORAGE_KEY, value) }
            )
        }
    }

    private val lock = Any()

    fun list(): McpConfigStoreResult = synchronized(lock) { readConfigs() }

    fun save(config: McpServerConfig): McpConfigStoreResult = synchronized(lock) {
        val stableConfig = config.copy(createdAt = Instant.ofEpochMilli(config.createdAt.toEpochMilli()))
        validate(stableConfig)?.let { return@synchronized McpConfigStoreResult.Failure(it) }
        when (val current = readConfigs()) {
            is McpConfigStoreResult.Failure -> current
            is McpConfigStoreResult.Success -> {
                val next = current.configs.filterNot { it.id == stableConfig.id } + stableConfig
                if (next.size > MAX_CONFIGS) return@synchronized McpConfigStoreResult.Failure("Достигнут лимит MCP-серверов")
                persist(next)
            }
        }
    }

    fun delete(serverId: String): McpConfigStoreResult = synchronized(lock) {
        if (serverId.isBlank()) return@synchronized McpConfigStoreResult.Failure("Не указан идентификатор MCP-сервера")
        when (val current = readConfigs()) {
            is McpConfigStoreResult.Failure -> current
            is McpConfigStoreResult.Success -> persist(current.configs.filterNot { it.id == serverId })
        }
    }

    private fun validate(config: McpServerConfig): String? {
        if (config.id.isBlank() || config.id.length > 128) return "Некорректный идентификатор MCP-сервера"
        if (config.name.isBlank() || config.name.length > 120) return "Имя MCP-сервера должно содержать от 1 до 120 символов"
        if (config.transport != McpTransportType.HTTP) return "На Android поддерживается только MCP Streamable HTTP"
        McpValidator.checkUrl(config.url)?.let { return it }
        if ((config.bearerToken?.length ?: 0) > 8192) return "Bearer-токен слишком длинный"
        if (config.extraHeaders.size > 32) return "Допускается не более 32 дополнительных заголовков"
        for ((name, value) in config.extraHeaders) {
            if (name.isBlank() || name.length > 128 || !name.matches(Regex("^[!#$%&'*+.^_\\x60|~0-9A-Za-z-]+$"))) {
                return "Некорректное имя HTTP-заголовка"
            }
            if (name.equals("Authorization", true) || name.equals("Content-Type", true) ||
                name.equals("Accept", true) || name.equals(MCP_SESSION_ID_HEADER, true)
            ) return "Заголовок $name управляется приложением и не может быть задан вручную"
            if (value.length > 8192 || value.contains('\r') || value.contains('\n')) return "Некорректное значение заголовка $name"
        }
        return null
    }

    private fun readConfigs(): McpConfigStoreResult {
        val (readable, raw) = try { read() } catch (_: Exception) { false to null }
        if (!readable) return McpConfigStoreResult.Failure("Зашифрованное хранилище MCP недоступно")
        if (raw == null) return McpConfigStoreResult.Success(emptyList())
        if (raw.length > MAX_DOCUMENT_CHARS) return McpConfigStoreResult.Failure("Хранилище MCP превышает допустимый размер")
        return try {
            val root = JSONObject(raw)
            if (root.optInt("schemaVersion", -1) != 1) return McpConfigStoreResult.Failure("Неизвестная версия хранилища MCP")
            val array = root.optJSONArray("servers") ?: return McpConfigStoreResult.Failure("Повреждён список MCP-серверов")
            if (array.length() > MAX_CONFIGS) return McpConfigStoreResult.Failure("В хранилище слишком много MCP-серверов")
            val configs = mutableListOf<McpServerConfig>()
            for (i in 0 until array.length()) {
                val item = array.optJSONObject(i) ?: return McpConfigStoreResult.Failure("Повреждена запись MCP-сервера")
                val headersObject = item.optJSONObject("extraHeaders") ?: JSONObject()
                val headers = mutableMapOf<String, String>()
                val keys = headersObject.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    headers[key] = headersObject.optString(key, "")
                }
                val transport = runCatching { McpTransportType.valueOf(item.optString("transport", "HTTP")) }.getOrNull()
                    ?: return McpConfigStoreResult.Failure("Неизвестный MCP-транспорт")
                val config = McpServerConfig(
                    id = item.optString("id"),
                    name = item.optString("name"),
                    transport = transport,
                    url = item.optString("url"),
                    bearerToken = item.optString("bearerToken").takeIf { it.isNotEmpty() },
                    extraHeaders = headers,
                    enabled = item.optBoolean("enabled", true),
                    boundServer = item.optString("boundServer").takeIf { it.isNotEmpty() },
                    createdAt = Instant.ofEpochMilli(item.optLong("createdAt", 0L))
                )
                validate(config)?.let { return McpConfigStoreResult.Failure("Некорректная сохранённая конфигурация MCP: $it") }
                configs.add(config)
            }
            if (configs.map { it.id }.distinct().size != configs.size) {
                McpConfigStoreResult.Failure("Обнаружены повторяющиеся идентификаторы MCP-серверов")
            } else McpConfigStoreResult.Success(configs)
        } catch (_: Exception) {
            McpConfigStoreResult.Failure("Не удалось прочитать конфигурацию MCP")
        }
    }

    private fun persist(configs: List<McpServerConfig>): McpConfigStoreResult {
        val root = JSONObject().put("schemaVersion", 1)
        val array = JSONArray()
        configs.forEach { config ->
            val headers = JSONObject()
            config.extraHeaders.forEach { (key, value) -> headers.put(key, value) }
            array.put(JSONObject()
                .put("id", config.id)
                .put("name", config.name)
                .put("transport", config.transport.name)
                .put("url", config.url)
                .put("bearerToken", config.bearerToken ?: "")
                .put("extraHeaders", headers)
                .put("enabled", config.enabled)
                .put("boundServer", config.boundServer ?: "")
                .put("createdAt", config.createdAt.toEpochMilli()))
        }
        root.put("servers", array)
        val encoded = root.toString()
        if (encoded.length > MAX_DOCUMENT_CHARS) return McpConfigStoreResult.Failure("Конфигурация MCP слишком велика")
        val saved = try { write(encoded) } catch (_: Exception) { false }
        if (!saved) return McpConfigStoreResult.Failure("Не удалось сохранить MCP-конфигурацию в зашифрованное хранилище")
        return when (val verified = readConfigs()) {
            is McpConfigStoreResult.Failure -> verified
            is McpConfigStoreResult.Success ->
                if (verified.configs == configs) verified else McpConfigStoreResult.Failure("Проверка сохранённой конфигурации MCP не пройдена")
        }
    }
}
