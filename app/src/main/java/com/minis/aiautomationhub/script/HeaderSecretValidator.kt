package com.minis.aiautomationhub.script

import java.util.regex.Pattern

/**
 * Единая проверка чувствительных HTTP-заголовков перед синхронизацией и сохранением.
 *
 * Используется из трёх точек:
 * - [BackendClient.containsInlineSensitiveHeader] — серверная валидация при синхронизации
 * - [StepEditDialog.isSafeSensitiveHeaderValue] — валидация в редакторе шагов UI
 * - [ScriptGraphValidator] — валидация графа сценариев
 *
 * Контракт:
 * - Authorization / Proxy-Authorization: только точное полное значение
 *   `Bearer {{secret:NAME}}`, где NAME — непустое имя секрета по набору
 *   [A-Za-z0-9_.-]+. Нет префиксов, суффиксов, дополнительных подстановок,
 *   лишних скобок или переменных вместо секрета.
 * - Другие чувствительные заголовки: ровно одна подстановка,occupying всю строку.
 *   Допустимы `{{secret:NAME}}` (секрет) и `{{varName}}` (переменная), где имена
 *   соответствуют допустимым наборам символов. Пустые имена, некорректный синтаксис,
 *   произвольный текст вокруг подстановки — недопустимы.
 */
internal object HeaderSecretValidator {

    private val SECRET_NAME = Regex("[A-Za-z0-9_.-]+")
    private val VARIABLE_NAME = Regex("[A-Za-z_][A-Za-z0-9_]*")

    // Пара «ключ: значение» / «ключ=значение». Ключ — опционально в кавычках,
    // значение — либо в кавычках (вся строка до закрывающей кавычки, с суффиксом),
    // либо неквотированный токен до запятой, пробела, '&', '}'.
    private val BODY_FIELD = Regex(
        """["']?([A-Za-z0-9_-]+)["']?\s*[:=]\s*(?:["']([^"']*)["']|([^"'\s,}&#]+))"""
    )

    /**
     * Есть ли в теле запроса чувствительное поле с небезопасным значением.
     * Значение извлекается ЦЕЛИКОМ (включая суффиксы/префиксы вокруг placeholder),
     * поэтому `{{secret:X}} suffix` и `prefix {{secret:X}}` не проходят:
     * [isSafeSensitiveHeaderValue] требует ровно один placeholder на всю строку.
     */
    internal fun hasInlineSensitiveBodyCredential(body: String): Boolean =
        BODY_FIELD.findAll(body).any { match ->
            val key = match.groupValues[1]
            val value = match.groupValues[2].ifEmpty { match.groupValues[3] }.trim()
            isSensitiveHeaderName(key) && value.isNotBlank() &&
                !isSafeSensitiveHeaderValue(key, value)
        }

    /** True if any sensitive header would expose a literal or malformed value at runtime. */
    internal fun hasUnsafeSensitiveHeaders(headers: Map<String, String>): Boolean =
        headers.any { (name, value) ->
            isSensitiveHeaderName(name) && !isSafeSensitiveHeaderValue(name, value)
        }

    /** Является ли имя чувствительным заголовком (регистронезависимо). */
    internal fun isSensitiveHeaderName(name: String): Boolean {
        // Header names are case-insensitive; normalize separators too so a
        // spelling variation cannot bypass redirect stripping or sync validation.
        val key = name.trim().lowercase().replace('-', '_')
        return key in setOf(
            "authorization", "proxy_authorization", "cookie", "set_cookie",
            "x_api_key", "api_key", "apikey", "access_key", "x_access_key", "x_auth_token"
        ) || listOf(
            "auth", "token", "secret", "password", "credential", "session",
            "jwt", "signature", "api_key", "access_key", "client_key", "private_key", "bearer"
        ).any { key.contains(it) }
    }

    /** Является ли заголовок авторизационным (Authorization / Proxy-Authorization). */
    internal fun isAuthorizationHeader(name: String): Boolean {
        val key = name.trim().lowercase().replace('-', '_')
        return key == "authorization" || key == "proxy_authorization"
    }

    /**
     * Проверка значения заголовка Authorization / Proxy-Authorization.
     * Принимает только точную строку `Bearer {{secret:NAME}}`.
     */
    internal fun isSafeAuthorizationHeaderValue(value: String): Boolean {
        val trimmed = value.trim()
        return Pattern.matches(
            """(?i)Bearer\s+\{\{secret:[A-Za-z0-9_.-]+}}""",
            trimmed
        )
    }

    /**
     * Проверка значения любого чувствительного заголовка.
     * Для авторизационных заголовков применяются более строгие правила.
     */
    internal fun isSafeSensitiveHeaderValue(name: String, value: String): Boolean {
        val trimmed = value.trim()
        if (trimmed.isEmpty()) return false
        return if (isAuthorizationHeader(name)) {
            isSafeAuthorizationHeaderValue(trimmed)
        } else {
            // Ровно одна подстановка,occupying всю строку:
            // {{secret:NAME}} или {{varName}}, где имена валидны.
            Pattern.matches(
                """\{\{(secret:[A-Za-z0-9_.-]+|[A-Za-z_][A-Za-z0-9_]*)\}\}""",
                trimmed
            )
        }
    }
}
