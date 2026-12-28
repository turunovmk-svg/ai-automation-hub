package com.minis.aiautomationhub.secret
import com.minis.aiautomationhub.script.SecretStore

import java.util.regex.Pattern

/**
 * Маскировка секретов в логах, сообщениях об ошибках, crash-репортах и диагностике.
 *
 * Все методы гарантируют, что незашифрованное значение секрета не попадает
 * в строку, предназначенную для вывода или диагностики.
 */
object SecretMasker {

    /** Маркер маскированного значения в логах. */
    private const val MASKED = "••••"

    /** Шаблон подстановки секрета в сценариях: {{secret:NAME}}. */
    private val SECRET_TEMPLATE = Pattern.compile("\\{\\{\\s*secret:([A-Za-z0-9_.-]+)\\s*\\}}")

    /** Шаблон Bearer-токена в заголовке Authorization. */
    private val AUTH_HEADER = Pattern.compile("(?i)^authorization\\s*:\\s*Bearer\\s+(.+)$")

    /**
     * Маскирует значение секрета: показывает только последние 4 символа.
     * Пустое/null значение → пустая строка.
     */
    fun maskSecret(value: String?): String {
        if (value.isNullOrBlank()) return ""
        return if (value.length <= 4) MASKED else MASKED.repeat(2) + value.substring(value.length - 4)
    }

    /**
     * Маскирует все значения секретов в тексте.
     *
     * Заменяет:
     * - подстановки {{secret:NAME}} → [SECRET:NAME]
     * - значения секретов из переданного набора → маска
     * - Authorization: Bearer <токен> → Authorization: Bearer ••••••••
     */
    fun mask(text: String, secrets: Map<String, String> = emptyMap()): String {
        var result = text

        // 1. Подстановки сценариев → имя без значения
        result = SECRET_TEMPLATE.matcher(result).replaceAll("[SECRET:$1]")

        // 2. Точные значения секретов → маска (сначала длинные, чтобы не masking частично)
        val sorted = secrets.entries.sortedByDescending { it.value.length }
        for ((name, value) in sorted) {
            if (value.isNotBlank()) {
                result = result.replace(value, maskSecret(value))
            }
        }

        // 3. Bearer-токены в заголовках Authorization
        result = AUTH_HEADER.matcher(result).replaceAll("Authorization: Bearer $MASKED")

        return result
    }

    /**
     * Маскирует сообщение об ошибке перед записью в лог или crash-репорт.
     *
     * Гарантирует, что значения секретов не просочатся через стек-трейс
     * или сообщение исключения.
     */
    fun safeErrorMessage(throwable: Throwable, secrets: Map<String, String> = emptyMap()): String {
        val message = throwable.message.orEmpty()
        return mask(message, secrets)
    }

    /**
     * Маскирует HTTP-заголовки перед логированием.
     * Заголовок Authorization полностью маскируется.
     */
    fun maskHeaders(headers: Map<String, String>): Map<String, String> {
        return headers.mapValues { (name, value) ->
            val normalized = name.lowercase().replace("-", "").replace("_", "")
            if (normalized == "authorization") {
                "Authorization: $MASKED"
            } else if (
                normalized.contains("token") ||
                normalized.contains("secret") ||
                normalized.contains("credential") ||
                normalized.contains("apikey") ||
                normalized.contains("password") ||
                normalized.contains("cookie") ||
                normalized.contains("session") ||
                normalized == "key"
            ) {
                // Header names themselves indicate sensitive values; mask them fully.
                MASKED
            } else {
                value
            }
        }
    }

    /**
     * Маскирует тело запроса, если оно содержит секретные поля.
     * Не парсит JSON (избегаем зависимости), заменяет только известные значения секретов.
     */
    fun maskBody(body: String?, secrets: Map<String, String> = emptyMap()): String? {
        if (body.isNullOrBlank()) return body
        return mask(body, secrets)
    }

    /**
     * Проверяет, содержит ли текст не mask-ированные значения секретов.
     * Используется для аудита перед записью в лог.
     */
    fun containsUnmaskedSecret(text: String, secrets: Map<String, String>): Boolean {
        if (text.isBlank()) return false
        return secrets.values.any { it.isNotBlank() && text.contains(it) }
    }
}

/**
 * Расширение для SecretStore: получить маскированное имя+статус без значения.
 */
fun SecretStore.maskedNames(): List<String> =
    names().map { name ->
        val corrupted = corruptedNames().contains(name)
        "$name${if (corrupted) " (повреждён)" else ""}"
    }
