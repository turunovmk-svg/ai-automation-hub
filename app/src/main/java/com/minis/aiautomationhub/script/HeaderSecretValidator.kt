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

    /** Является ли имя чувствительным заголовком (регистронезависимо). */
    internal fun isSensitiveHeaderName(name: String): Boolean {
        val key = name.trim().lowercase()
        return key in setOf(
            "authorization", "proxy-authorization", "cookie", "set-cookie",
            "x-api-key", "api-key", "apikey", "api_key", "x_api_key",
            "access-key", "x-access-key", "x-auth-token"
        ) || key.contains("token") || key.contains("secret") || key.contains("password")
    }

    /** Является ли заголовок авторизационным (Authorization / Proxy-Authorization). */
    internal fun isAuthorizationHeader(name: String): Boolean {
        val key = name.trim().lowercase()
        return key == "authorization" || key == "proxy-authorization"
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
