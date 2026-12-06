package com.minis.aiautomationhub.template

import com.minis.aiautomationhub.script.ScriptDefinition
import com.minis.aiautomationhub.script.ScriptStep
import com.minis.aiautomationhub.script.ScriptValue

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

    /** Создать ScenarioDefinition из шаблона с заданными параметрами. */
    fun createScenario(template: ScenarioTemplate): ScriptDefinition {
        return when (template.id) {
            "variable-notification" -> variableNotificationScenario(template.parameters)
            "delay" -> delayScenario(template.parameters)
            "conditional-check" -> conditionalCheckScenario(template.parameters)
            "http-get" -> httpGetScenario(template.parameters)
            "telegram-notification" -> telegramNotificationScenario(template.parameters)
            else -> throw IllegalArgumentException("Неизвестный шаблон: ${template.id}")
        }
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
        val varName = params["varName"] ?: "myVar"
        val varValue = params["varValue"] ?: "0"
        val notifyTitle = params["notifyTitle"] ?: "Уведомление"
        return ScriptDefinition(
            id = "template-variable-notification-${System.currentTimeMillis()}",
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
        val ms = (params["delayMs"] ?: "1000").toLongOrNull() ?: 1000L
        return ScriptDefinition(
            id = "template-delay-${System.currentTimeMillis()}",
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
        val condVar = params["conditionVar"] ?: "score"
        val threshold = params["threshold"] ?: "30"
        val msgTrue = params["msgTrue"] ?: "Порог пройден"
        val msgFalse = params["msgFalse"] ?: "Порог не пройден"
        return ScriptDefinition(
            id = "template-conditional-${System.currentTimeMillis()}",
            name = "Условие: $condVar >= $threshold",
            version = 1,
            steps = listOf(
                ScriptStep.Condition(
                    left = ScriptValue.Str("{{$condVar}}"),
                    operator = ">=",
                    right = ScriptValue.Num(threshold.toDoubleOrNull() ?: 30.0),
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
        )
    )

    private fun httpGetScenario(params: Map<String, String>): ScriptDefinition {
        val url = params["url"] ?: "https://example.com"
        val responseVar = params["responseVar"] ?: "httpResponse"
        return ScriptDefinition(
            id = "template-http-get-${System.currentTimeMillis()}",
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
        )
    )

    private fun telegramNotificationScenario(params: Map<String, String>): ScriptDefinition {
        val message = params["message"] ?: "Сценарий выполнен"
        return ScriptDefinition(
            id = "template-telegram-${System.currentTimeMillis()}",
            name = "Telegram уведомление",
            version = 1,
            steps = listOf(
                ScriptStep.HttpRequest(
                    method = "POST",
                    url = "https://api.telegram.org/bot{{secret:BOT_TOKEN}}/sendMessage",
                    body = "chat_id={{secret:CHAT_ID}}&text={{$message}}&parse_mode=HTML",
                    headers = mapOf("Content-Type" to "application/x-www-form-urlencoded"),
                    storeResponseAs = "telegramResponse"
                )
            )
        )
    }

    private fun parseValue(text: String): ScriptValue {
        return when {
            text.equals("true", ignoreCase = true) || text.equals("false", ignoreCase = true) ->
                ScriptValue.Bool(text.equals("true", ignoreCase = true))
            text.toIntOrNull() != null -> ScriptValue.Num(text.toInt().toDouble())
            text.toDoubleOrNull() != null -> ScriptValue.Num(text.toDouble())
            else -> ScriptValue.Str(text)
        }
    }
}
