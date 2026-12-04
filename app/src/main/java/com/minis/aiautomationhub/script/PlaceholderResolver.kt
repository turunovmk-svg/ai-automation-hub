package com.minis.aiautomationhub.script

/**
 * Подстановка переменных и секретов в строки HTTP-шага.
 *
 * Поддерживаются два вида подстановок:
 *  - `{{variableName}}` — значение переменной сценария;
 *  - `{{secret:SECRET_NAME}}` — значение секрета из хранилища.
 *
 * Значения секретов подставляются в текст, но никогда не попадают в лог
 * выполнения: логируется только факт подстановки.
 */
object PlaceholderResolver {

    private val PATTERN = Regex("\\{\\{\\s*([^{}]+?)\\s*\\}\\}")

    class ResolutionException(message: String) : IllegalArgumentException(message)

    /**
     * Разрешает все подстановки в строке.
     * Бросает [ResolutionException], если переменная или секрет не найдены.
     *
     * @param secretLookup функция получения секрета по имени (значения не логируются).
     */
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
                else -> {
                    when (val value = context.get(key)) {
                        null -> {
                            error = "Unknown variable: $key"
                            ""
                        }
                        is ScriptValue.Str -> value.value
                        is ScriptValue.Num -> formatNumber(value.value)
                        is ScriptValue.Bool -> value.value.toString()
                        is ScriptValue.Null -> "null"
                    }
                }
            }
        }
        if (error != null) throw ResolutionException(error!!)
        return result
    }

    /**
     * Разрешает подстановки, возвращая null вместо исключения.
     */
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

    /**
     * Возвращает имена использованных секретов (для аудита и логирования
     * без раскрытия значений).
     */
    fun referencedSecrets(text: String): List<String> {
        return PATTERN.findAll(text)
            .map { it.groupValues[1].trim() }
            .filter { it.startsWith("secret:") }
            .map { it.substring("secret:".length).trim() }
            .distinct()
            .toList()
    }

    private fun formatNumber(value: Double): String {
        return if (value == value.toLong().toDouble()) value.toLong().toString() else value.toString()
    }
}
