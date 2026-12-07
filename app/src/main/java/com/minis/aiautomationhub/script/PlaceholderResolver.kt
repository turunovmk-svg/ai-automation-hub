package com.minis.aiautomationhub.script

/**
 * Подстановка переменных и секретов в строках сценария.
 *
 * Поддерживаются:
 *  - `{{variableName}}` — обычная подстановка переменной;
 *  - `{{secret:SECRET_NAME}}` — обычная подстановка секрета;
 *  - `{{json:variableName}}` и `{{json:secret:SECRET_NAME}}` — JSON-экранирование
 *    значения без внешних кавычек. JSON-вариант предназначен для использования
 *    ВНУТРИ строкового значения JSON, например `"text":"{{json:message}}"`.
 *
 * Значения секретов никогда не попадают в лог выполнения.
 */
object PlaceholderResolver {

    private val PATTERN = Regex("\\{\\{\\s*([^{}]+?)\\s*\\}\\}")

    class ResolutionException(message: String) : IllegalArgumentException(message)

    fun resolve(
        text: String,
        context: ExecutionContext,
        secretLookup: (String) -> String?
    ): String {
        if (!text.contains("{{")) return text
        var error: String? = null
        val result = PATTERN.replace(text) { match ->
            val key = match.groupValues[1].trim()
            when {
                key.startsWith("json:secret:") -> {
                    val secretName = key.removePrefix("json:secret:").trim()
                    val value = secretLookup(secretName)
                    if (value == null) {
                        error = "Unknown secret: $secretName"
                        ""
                    } else {
                        escapeJsonString(value)
                    }
                }
                key.startsWith("secret:") -> {
                    val secretName = key.substring("secret:".length).trim()
                    val value = secretLookup(secretName)
                    if (value == null) {
                        error = "Unknown secret: $secretName"
                        ""
                    } else {
                        value
                    }
                }
                key.startsWith("json:") -> {
                    val variableName = key.removePrefix("json:").trim()
                    val value = context.get(variableName)
                    if (value == null) {
                        error = "Unknown variable: $variableName"
                        ""
                    } else {
                        escapeJsonString(value.toPlaceholderString())
                    }
                }
                else -> {
                    when (val value = context.get(key)) {
                        null -> {
                            error = "Unknown variable: $key"
                            ""
                        }
                        else -> value.toPlaceholderString()
                    }
                }
            }
        }
        if (error != null) throw ResolutionException(error!!)
        return result
    }

    fun resolveOrNull(
        text: String,
        context: ExecutionContext,
        secretLookup: (String) -> String?
    ): String? {
        return try {
            resolve(text, context, secretLookup)
        } catch (e: ResolutionException) {
            null
        }
    }

    fun referencedSecrets(text: String): List<String> =
        PATTERN.findAll(text)
            .map { it.groupValues[1].trim() }
            .mapNotNull { key ->
                when {
                    key.startsWith("json:secret:") -> key.removePrefix("json:secret:").trim()
                    key.startsWith("secret:") -> key.removePrefix("secret:").trim()
                    else -> null
                }
            }
            .filter { it.isNotBlank() }
            .distinct()
            .toList()

    private fun ScriptValue.toPlaceholderString(): String = when (this) {
        is ScriptValue.Str -> value
        is ScriptValue.Num -> formatNumber(value)
        is ScriptValue.Bool -> value.toString()
        is ScriptValue.Null -> "null"
    }

    internal fun escapeJsonString(value: String): String = buildString(value.length) {
        value.forEach { char ->
            when (char) {
                '\\' -> append("\\\\")
                '"' -> append("\\\"")
                '\b' -> append("\\b")
                '\u000C' -> append("\\f")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                '\t' -> append("\\t")
                else -> if (char.code < 0x20) {
                    append("\\u").append(char.code.toString(16).padStart(4, '0'))
                } else {
                    append(char)
                }
            }
        }
    }

    private fun formatNumber(value: Double): String {
        return if (value == value.toLong().toDouble()) value.toLong().toString() else value.toString()
    }
}
