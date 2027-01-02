package com.minis.aiautomationhub.mcp

import java.net.URI
import java.util.concurrent.TimeUnit

object McpValidator {

    const val MAX_URL_LENGTH = 2048
    const val MAX_TOOL_NAME_LENGTH = 128
    const val MAX_ARGUMENTS_SIZE_BYTES = 50_000

    fun checkUrl(url: String): String? {
        if (url.isBlank()) {
            return "URL MCP-сервера не может быть пустым"
        }
        if (url.length > MAX_URL_LENGTH) {
            return "URL превышает максимальную длину $MAX_URL_LENGTH символов"
        }
        val uri = try {
            URI(url)
        } catch (_: Exception) {
            return "Некорректный синтаксис URL"
        }
        val scheme = uri.scheme?.lowercase()
        if (scheme != "https" && scheme != "http") {
            return "Поддерживаются только схемы http и https"
        }
        if (scheme == "http") {
            val host = uri.host ?: ""
            val lowerHost = host.lowercase()
            val allowedLocal = setOf("localhost", "127.0.0.1", "::1")
            if (lowerHost !in allowedLocal && !lowerHost.startsWith("192.168.") &&
                !lowerHost.startsWith("10.") && !lowerHost.startsWith("172.")
            ) {
                return "HTTP разрешён только для локальных адресов (localhost, 127.0.0.1, локальные сети)"
            }
        }
        if (uri.userInfo != null) {
            return "URL не должен содержать учётные данные (используйте Authorization заголовок)"
        }
        if (uri.host.isNullOrBlank()) {
            return "URL должен содержать хост"
        }
        if (uri.port != -1 && uri.port !in 1..65535) {
            return "Порт должен быть в диапазоне 1–65535"
        }
        return null
    }

    /** Strip credentials, query parameters and fragments before displaying a URL. */
    fun redactUrl(url: String): String {
        return try {
            val uri = URI(url)
            val scheme = uri.scheme ?: return "[некорректный URL]"
            val host = uri.host ?: return "[некорректный URL]"
            URI(scheme, null, host, uri.port, uri.path, null, null).toASCIIString()
        } catch (_: Exception) {
            "[некорректный URL]"
        }
    }

    /** Redact credentials and URL query/fragment data from untrusted transport errors. */
    fun redactSensitiveText(message: String): String {
        val urlPattern = Regex("""https?://[^\s"'<>]+""", RegexOption.IGNORE_CASE)
        var safe = urlPattern.replace(message) { match ->
            val raw = match.value
            val trailing = raw.takeLastWhile { it in ".,;:!?)" }
            redactUrl(raw.dropLast(trailing.length)) + trailing
        }
        safe = Regex("""(?i)\bBearer\s+[^\s,;]+""").replace(safe, "Bearer [скрыто]")
        safe = Regex("""(?i)\b(token|secret|api[_-]?key|authorization)\s*[:=]\s*[^,\s;]+""")
            .replace(safe, "\$1=[скрыто]")
        return safe.take(500)
    }

    fun checkToolName(name: String): String? {
        if (name.isBlank()) {
            return "Имя инструмента не может быть пустым"
        }
        if (name.length > MAX_TOOL_NAME_LENGTH) {
            return "Имя инструмента превышает $MAX_TOOL_NAME_LENGTH символов"
        }
        if (!name.matches(Regex("^[A-Za-z0-9._/-]+$"))) {
            return "Имя инструмента содержит недопустимые символы"
        }
        return null
    }

    fun checkArgumentsSize(arguments: Map<String, Any>, maxSizeBytes: Int): String? {
        val serialized = arguments.toString().toByteArray().size
        if (serialized > maxSizeBytes) {
            return "Аргументы инструмента превышают $maxSizeBytes байт"
        }
        return null
    }

    fun checkTimeoutMs(timeoutMs: Long): String? {
        if (timeoutMs <= 0) {
            return "Тайм-аут должен быть положительным"
        }
        if (timeoutMs > TimeUnit.MINUTES.toMillis(5)) {
            return "Тайм-аут не может превышать 5 минут"
        }
        return null
    }

    fun checkProtocolVersion(version: String): String? {
        if (version.isBlank()) {
            return "Протокол сервера не указан"
        }
        if (!version.startsWith("2024-") && !version.startsWith("2025-")) {
            return "Версия протокола $version может быть несовместима"
        }
        return null
    }
}
