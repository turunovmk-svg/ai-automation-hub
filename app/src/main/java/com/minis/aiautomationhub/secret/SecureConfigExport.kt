package com.minis.aiautomationhub.secret


/**
 * Экспорт конфигурации: только несекретные данные.
 *
 * Секреты никогда не включаются в экспорт. Пользователь должен вводить
 * их заново при импорте на другом устройстве.
 */
object SecureConfigExport {

    /**
     * Подготавливает конфигурацию к экспорту.
     * Секретные значения заменяются на имена (ссылки) без содержимого.
     */
    fun exportableConfig(appConfig: AppConfig): AppConfig {
        return AppConfig(
            aiEndpoint = appConfig.aiEndpoint,
            aiModel = appConfig.aiModel,
            httpTimeoutMs = appConfig.httpTimeoutMs,
            maxScriptSteps = appConfig.maxScriptSteps,
            // Имена секретов — это не их значения, можно экспортировать
            secretNames = appConfig.secretNames,
            authorisedServers = appConfig.authorisedServers,
            updatedAt = appConfig.updatedAt
        )
    }

    /**
     * Сериализует конфигурацию в JSON без секретов.
     * Результат безопасен для передачи, хранения в файле, отправки по сети.
     */
    fun toExportJson(config: AppConfig): String {
        return buildString {
            append("{")
            append("\"aiEndpoint\":${jsonString(config.aiEndpoint)},")
            append("\"aiModel\":${jsonString(config.aiModel)},")
            append("\"httpTimeoutMs\":${config.httpTimeoutMs},")
            append("\"maxScriptSteps\":${config.maxScriptSteps},")
            append("\"secretNames\":[${config.secretNames.joinToString { jsonString(it) }}],")
            append("\"authorisedServers\":[${config.authorisedServers.joinToString { jsonString(it) }}],")
            append("\"updatedAt\":\"${config.updatedAt.toString()}\"")
            append("}")
        }
    }

    /**
     * Проверяет, не содержит ли экспортируемая строка значений секретов.
     * Возвращает true, если экспорт безопасен (нет значений секретов).
     */
    fun isExportSafe(exportedJson: String, secretValues: Map<String, String>): Boolean {
        if (exportedJson.isBlank()) return false
        return !SecretMasker.containsUnmaskedSecret(exportedJson, secretValues)
    }

    private fun jsonString(s: String): String = buildString {
        append('"')
        s.forEach { ch ->
            when (ch) {
                '\\' -> append("\\\\")
                '"' -> append("\\\"")
                '\b' -> append("\\b")
                '\u000C' -> append("\\f")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                '\t' -> append("\\t")
                else -> if (ch.code < 0x20) {
                    append("\\u")
                    append(ch.code.toString(16).padStart(4, '0'))
                } else {
                    append(ch)
                }
            }
        }
        append('"')
    }
}
