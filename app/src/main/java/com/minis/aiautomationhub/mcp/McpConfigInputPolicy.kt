package com.minis.aiautomationhub.mcp

sealed class McpExtraHeadersResult {
    data class Success(val headers: Map<String, String>) : McpExtraHeadersResult()
    data class Failure(val message: String) : McpExtraHeadersResult()
}

/** Parse custom headers entered as one KEY: VALUE pair per line. */
fun parseMcpExtraHeaders(raw: String): McpExtraHeadersResult {
    if (raw.length > 16_384) return McpExtraHeadersResult.Failure("Блок заголовков слишком длинный")
    if (raw.contains('\r')) return McpExtraHeadersResult.Failure("Заголовки не должны содержать символ возврата каретки")
    val result = linkedMapOf<String, String>()
    raw.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.forEach { line ->
        val separator = line.indexOf(':')
        if (separator <= 0) return McpExtraHeadersResult.Failure("Каждый заголовок должен иметь формат «Имя: значение»")
        val name = line.substring(0, separator).trim()
        val value = line.substring(separator + 1).trim()
        if (name.isBlank() || value.isBlank()) return McpExtraHeadersResult.Failure("Имя и значение заголовка не могут быть пустыми")
        if (name.equals("Authorization", true) || name.equals("Content-Type", true) ||
            name.equals("Accept", true) || name.equals(MCP_SESSION_ID_HEADER, true)
        ) return McpExtraHeadersResult.Failure("Заголовок $name задаётся приложением отдельно")
        if (!name.matches(Regex("^[!#$%&'*+.^_\\x60|~0-9A-Za-z-]+$")) ||
            value.contains('\r') || value.contains('\n') || value.length > 8192
        ) return McpExtraHeadersResult.Failure("Недопустимое имя или значение заголовка")
        if (result.keys.any { it.equals(name, true) }) return McpExtraHeadersResult.Failure("Повторяется заголовок $name")
        if (result.size >= 32) return McpExtraHeadersResult.Failure("Допускается не более 32 заголовков")
        result[name] = value
    }
    return McpExtraHeadersResult.Success(result)
}
