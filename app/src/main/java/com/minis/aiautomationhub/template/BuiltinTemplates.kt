package com.minis.aiautomationhub.template

import com.minis.aiautomationhub.script.ScriptDefinition
import com.minis.aiautomationhub.script.ScriptStep
import com.minis.aiautomationhub.script.ScriptValue
import java.net.URI

/**
 * Встроенные шаблоны сценариев (P0: пункт 14 OVERHAUL-108).
 *
 * Все шаблоны создают валидные сценарии с корректными параметрами.
 * Шаблоны не содержат секретов — все конфиденциальные данные передаются
 * через подстановку {{secret:имя}} на экране редактирования.
 */
object BuiltinTemplates {

    /** Все доступные шаблоны. */
    fun all(): List<ScenarioTemplate> = listOf(
        variableNotificationTemplate(),
        delayTemplate(),
        conditionalCheckTemplate(),
        httpGetTemplate(),
        telegramNotificationTemplate()
    )

    /** Search names, descriptions and parameter labels, optionally filtering by audience. */
    fun filter(query: String, audience: TemplateAudience? = null): List<ScenarioTemplate> {
        val normalized = query.trim().lowercase()
        return all().filter { template ->
            (audience == null || template.audience == audience) &&
                (normalized.isEmpty() || listOf(template.name, template.description).plus(template.parameters.map { it.label })
                    .any { it.lowercase().contains(normalized) })
        }
    }

    /**
     * Создать сценарий из шаблона с пользовательскими параметрами.
     * Пустой/пробельный ввод трактуется как значение по умолчанию,
     * отсутствующий ключ — тоже дефолт. Некорректные значения не исправляются молча:
     * вызывающий код должен показать пользователю понятную ошибку.
     */
    fun createScenarioWithParams(templateId: String, params: Map<String, String>): ScriptDefinition {
        val effective = params.mapValues { (_, v) -> v.trim() }.filter { it.value.isNotEmpty() }
        return when (templateId) {
            "variable-notification" -> variableNotificationScenario(effective)
            "delay" -> delayScenario(effective)
            "conditional-check" -> conditionalCheckScenario(effective)
            "http-get" -> httpGetScenario(effective)
            "telegram-notification" -> telegramNotificationScenario(effective)
            else -> throw IllegalArgumentException("Неизвестный шаблон: $templateId")
        }
    }

    /** Создать сценарий из шаблона с параметрами по умолчанию. */
    fun createScenario(template: ScenarioTemplate): ScriptDefinition {
        val defaults = template.parameters.associate { it.id to it.default }
        return createScenarioWithParams(template.id, defaults)
    }

    // --- Шаблон: переменная + уведомление ---

    private fun variableNotificationTemplate() = ScenarioTemplate(
        id = "variable-notification",
        name = "Уведомление с переменной",
        description = "Устанавливает переменную и отправляет уведомление с её значением.",
        parameters = listOf(
            TemplateParameter("varName", "Имя переменной", "testValue", "Строка"),
            TemplateParameter("varValue", "Значение переменной", "42", "Число или строка"),
            TemplateParameter("notifyTitle", "Заголовок уведомления", "Результат", "Строка")
        )
    )

    private fun variableNotificationScenario(params: Map<String, String>): ScriptDefinition {
        val varName = requireVariableName(params["varName"] ?: "myVar", "Имя переменной")
        val varValue = params["varValue"] ?: "0"
        val notifyTitle = params["notifyTitle"] ?: "Уведомление"
        return ScriptDefinition(
            id = "template-variable-notification-${java.util.UUID.randomUUID()}",
            name = "Уведомление: $varName",
            version = 1,
            steps = listOf(
                ScriptStep.SetVariable(varName, parseValue(varValue)),
                ScriptStep.Notification(notifyTitle, "{{$varName}}")
            )
        )
    }

    // --- Шаблон: задержка ---

    private fun delayTemplate() = ScenarioTemplate(
        id = "delay",
        name = "Задержка",
        description = "Пауза выполнения на указанное количество миллисекунд.",
        parameters = listOf(
            TemplateParameter("delayMs", "Длительность задержки (мс)", "1000", "Число")
        )
    )

    private fun delayScenario(params: Map<String, String>): ScriptDefinition {
        val ms = (params["delayMs"] ?: "1000").toLongOrNull()
            ?: throw IllegalArgumentException("Длительность задержки должна быть целым числом миллисекунд.")
        require(ms in 0L..86_400_000L) {
            "Длительность задержки должна быть от 0 до 86400000 мс (24 часа)."
        }
        return ScriptDefinition(
            id = "template-delay-${java.util.UUID.randomUUID()}",
            name = "Задержка ${ms}мс",
            version = 1,
            steps = listOf(ScriptStep.Delay(ms))
        )
    }

    // --- Шаблон: условная проверка ---

    private fun conditionalCheckTemplate() = ScenarioTemplate(
        id = "conditional-check",
        name = "Условная проверка",
        description = "Проверяет условие и выполняет разные действия в зависимости от результата.",
        parameters = listOf(
            TemplateParameter("conditionVar", "Переменная для проверки", "score", "Имя переменной"),
            TemplateParameter("threshold", "Пороговое значение", "30", "Число"),
            TemplateParameter("msgTrue", "Сообщение если порог пройден", "Порог пройден", "Строка"),
            TemplateParameter("msgFalse", "Сообщение если порог не пройден", "Порог не пройден", "Строка")
        )
    )

    private fun conditionalCheckScenario(params: Map<String, String>): ScriptDefinition {
        val condVar = requireVariableName(params["conditionVar"] ?: "score", "Переменная для проверки")
        val threshold = params["threshold"] ?: "30"
        val thresholdValue = threshold.toDoubleOrNull()?.takeIf { it.isFinite() }
            ?: throw IllegalArgumentException("Порог должен быть конечным числом.")
        val msgTrue = params["msgTrue"] ?: "Порог пройден"
        val msgFalse = params["msgFalse"] ?: "Порог не пройден"
        return ScriptDefinition(
            id = "template-conditional-${java.util.UUID.randomUUID()}",
            name = "Условие: $condVar >= $threshold",
            version = 1,
            steps = listOf(
                ScriptStep.Condition(
                    left = ScriptValue.Str("{{$condVar}}"),
                    operator = ">=",
                    right = ScriptValue.Num(thresholdValue),
                    onTrue = listOf(ScriptStep.Notification("Результат", msgTrue)),
                    onFalse = listOf(ScriptStep.Notification("Результат", msgFalse))
                )
            )
        )
    }

    // --- Шаблон: HTTP GET ---

    private fun httpGetTemplate() = ScenarioTemplate(
        id = "http-get",
        name = "HTTP GET запрос",
        description = "Выполняет GET запрос к указанному URL и сохраняет ответ в переменную.",
        parameters = listOf(
            TemplateParameter("url", "URL для запроса", "https://example.com", "Строка (http/https)"),
            TemplateParameter("responseVar", "Переменная для сохранения ответа", "httpResponse", "Имя переменной")
        ),
        audience = TemplateAudience.ADVANCED
    )

    private fun httpGetScenario(params: Map<String, String>): ScriptDefinition {
        val url = params["url"] ?: "https://example.com"
        val parsed = try { URI(url) } catch (_: Exception) { null }
        require(parsed != null &&
            (parsed.scheme?.lowercase() == "http" || parsed.scheme?.lowercase() == "https") &&
            !parsed.host.isNullOrBlank() && parsed.rawUserInfo == null) {
            "Укажите корректный HTTP/HTTPS URL без логина и пароля."
        }
        val responseVar = requireVariableName(params["responseVar"] ?: "httpResponse", "Переменная ответа")
        return ScriptDefinition(
            id = "template-http-get-${java.util.UUID.randomUUID()}",
            name = "HTTP GET: $url",
            version = 1,
            steps = listOf(
                ScriptStep.HttpRequest(
                    method = "GET",
                    url = url,
                    storeResponseAs = responseVar
                )
            )
        )
    }

    // --- Шаблон: Telegram уведомление ---

    private fun telegramNotificationTemplate() = ScenarioTemplate(
        id = "telegram-notification",
        name = "Уведомление в Telegram",
        description = "Отправляет уведомление в Telegram через бота (требует настройки секрета BOT_TOKEN и CHAT_ID).",
        parameters = listOf(
            TemplateParameter("message", "Текст сообщения", "Сценарий выполнен", "Строка")
        ),
        audience = TemplateAudience.ADVANCED
    )

    private fun telegramNotificationScenario(params: Map<String, String>): ScriptDefinition {
        val message = params["message"] ?: "Сценарий выполнен"
        return ScriptDefinition(
            id = "template-telegram-${java.util.UUID.randomUUID()}",
            name = "Telegram уведомление",
            version = 1,
            steps = listOf(
                // Keep user text in a variable; HttpEngine URL-encodes query values
                // instead of treating arbitrary text as a variable name or raw form syntax.
                ScriptStep.SetVariable("messageText", ScriptValue.Str(message)),
                ScriptStep.HttpRequest(
                    method = "POST",
                    url = "https://api.telegram.org/bot{{secret:BOT_TOKEN}}/sendMessage",
                    query = mapOf(
                        "chat_id" to "{{secret:CHAT_ID}}",
                        "text" to "{{messageText}}"
                    ),
                    storeResponseAs = "telegramResponse"
                )
            )
        )
    }

    private fun requireVariableName(value: String, label: String): String {
        require(VARIABLE_NAME_PATTERN.matches(value)) {
            "$label: используйте латинские буквы, цифры и _, начиная с буквы или _ (до 64 символов)."
        }
        return value
    }

    private val VARIABLE_NAME_PATTERN = Regex("[A-Za-z_][A-Za-z0-9_]{0,63}")

    private fun parseValue(text: String): ScriptValue {
        return when {
            text.toBooleanStrictOrNull() != null -> ScriptValue.Bool(text.toBoolean())
            text.toIntOrNull() != null -> ScriptValue.Num(text.toInt().toDouble())
            text.toDoubleOrNull() != null -> ScriptValue.Num(text.toDouble())
            else -> ScriptValue.Str(text)
        }
    }
}
