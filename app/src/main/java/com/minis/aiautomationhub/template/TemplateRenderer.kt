package com.minis.aiautomationhub.template

import com.minis.aiautomationhub.script.ScriptDefinition
import com.minis.aiautomationhub.script.ScriptStep
import com.minis.aiautomationhub.script.ScriptValue
import com.minis.aiautomationhub.script.PlaceholderResolver
import java.util.UUID

/**
 * Рендер шаблона в конкретный ScriptDefinition.
 *
 * Подстановка параметров:
 *  - Плейсхолдер {{name}}, занимающий всё строковое значение ScriptValue.Str, заменяется
 *    значением параметра с сохранением типа (number -> Num, boolean -> Bool, string -> Str).
 *  - Плейсхолдер, встроенный в большую строку, заменяется текстовым представлением (результат — Str). Плейсхолдер `{{json:name}}` дополнительно экранирует строку для JSON-контекста.
 *  - Для ScriptStep.Delay со значением ms == DELAY_PARAM_SENTINEL используется числовой параметр "ms".
 *  - Экранирование: строковые значения подставляются как данные (через ScriptValue.Str),
 *    без какой-либо интерпретации как JSON/код — частичного сохранения при ошибке не происходит.
 *
 * Новый сценарий получает новый id (UUID), поэтому исходный шаблон и другие экземпляры не изменяются.
 */
object TemplateRenderer {

    /** Маркер в Delay.ms, означающий «взять значение из числового параметра ms». */
    const val DELAY_PARAM_SENTINEL: Long = -1L

    private val PLACEHOLDER = Regex("\\{\\{(?:(json):)?(\\w+)\\}\\}")
    private val EXACT_PLACEHOLDER = Regex("^\\{\\{(\\w+)\\}\\}$")

    /**
     * Валидирует параметры и возвращает карту name -> ScriptValue.
     * Бросает IllegalArgumentException с понятным сообщением при ошибке.
     */
    fun validateParameters(template: ScenarioTemplate, rawParams: Map<String, String>): Map<String, ScriptValue> {
        val result = mutableMapOf<String, ScriptValue>()
        val byName = template.parameters.associateBy { it.name }

        for (spec in template.parameters) {
            val raw = rawParams[spec.name]?.trim()
            if (raw.isNullOrEmpty()) {
                if (spec.required && spec.default == null) {
                    throw IllegalArgumentException("Обязательный параметр не заполнен: ${spec.name} (${spec.description})")
                }
                if (spec.default != null) {
                    result[spec.name] = spec.default
                }
                continue
            }
            result[spec.name] = when (spec.type) {
                TemplateParameter.TYPE_NUMBER -> {
                    val num = raw.toDoubleOrNull()
                        ?: throw IllegalArgumentException("Параметр ${spec.name} должен быть числом, получено: \"$raw\"")
                    if (spec.minValue != null && num < spec.minValue) {
                        throw IllegalArgumentException("Параметр ${spec.name} меньше минимума ${spec.minValue}: $num")
                    }
                    if (spec.maxValue != null && num > spec.maxValue) {
                        throw IllegalArgumentException("Параметр ${spec.name} больше максимума ${spec.maxValue}: $num")
                    }
                    ScriptValue.Num(num)
                }
                TemplateParameter.TYPE_BOOLEAN -> {
                    when (raw.lowercase()) {
                        "true", "1", "да", "yes" -> ScriptValue.Bool(true)
                        "false", "0", "нет", "no" -> ScriptValue.Bool(false)
                        else -> throw IllegalArgumentException("Параметр ${spec.name} должен быть boolean (true/false), получено: \"$raw\"")
                    }
                }
                else -> { // string
                    if (raw.length < spec.minLength) {
                        throw IllegalArgumentException("Параметр ${spec.name} короче минимума ${spec.minLength}: длина ${raw.length}")
                    }
                    if (raw.length > spec.maxLength) {
                        throw IllegalArgumentException("Параметр ${spec.name} длиннее максимума ${spec.maxLength}: длина ${raw.length}")
                    }
                    if (spec.pattern != null && !Regex(spec.pattern).matches(raw)) {
                        throw IllegalArgumentException("Параметр ${spec.name} содержит недопустимые символы.")
                    }
                    ScriptValue.Str(raw)
                }
            }
        }

        // Отклоняем неизвестные параметры, чтобы опечатки не молчали
        for (key in rawParams.keys) {
            if (key !in byName) {
                throw IllegalArgumentException("Неизвестный параметр шаблона: $key")
            }
        }
        return result
    }

    /**
     * Рендерит шаблон в новый ScriptDefinition с новым id.
     * Не изменяет исходный шаблон.
     */
    fun render(template: ScenarioTemplate, params: Map<String, ScriptValue>, newName: String): ScriptDefinition {
        require(newName.isNotBlank()) { "Имя нового сценария не должно быть пустым" }
        val steps = template.steps.map { substituteStep(it, params) }
        return ScriptDefinition(
            id = "tpl-${template.id}-${UUID.randomUUID().toString().take(8)}",
            name = newName.trim(),
            version = 1,
            steps = steps
        )
    }

    /** Предпросмотр: возвращает JSON нового сценария без сохранения. */
    fun previewJson(template: ScenarioTemplate, params: Map<String, ScriptValue>, newName: String): String {
        return com.minis.aiautomationhub.script.ScriptJsonParser.serialize(render(template, params, newName))
    }

    private fun substituteStep(step: ScriptStep, params: Map<String, ScriptValue>): ScriptStep = when (step) {
        is ScriptStep.SetVariable -> step.copy(
            key = substitutePlainString(step.key, params),
            value = substituteValue(step.value, params)
        )
        is ScriptStep.Delay -> {
            if (step.ms == DELAY_PARAM_SENTINEL) {
                val p = params["ms"]
                val ms = when (p) {
                    is ScriptValue.Num -> p.value.toLong()
                    is ScriptValue.Str -> p.value.toLongOrNull()
                    else -> null
                } ?: throw IllegalArgumentException("Для шага Delay требуется числовой параметр ms")
                step.copy(ms = ms)
            } else step
        }
        is ScriptStep.Condition -> step.copy(
            left = substituteValue(step.left, params),
            operator = step.operator,
            right = substituteValue(step.right, params),
            onTrue = step.onTrue.map { substituteStep(it, params) },
            onFalse = step.onFalse.map { substituteStep(it, params) }
        )
        is ScriptStep.Notification -> step.copy(
            title = substitutePlainString(step.title, params),
            message = substitutePlainString(step.message, params)
        )
        is ScriptStep.UserConfirmation -> step.copy(
            prompt = substitutePlainString(step.prompt, params),
            onConfirm = step.onConfirm.map { substituteStep(it, params) },
            onCancel = step.onCancel.map { substituteStep(it, params) }
        )
        is ScriptStep.LaunchApp -> step.copy(packageName = substitutePlainString(step.packageName, params))
        is ScriptStep.OpenUrl -> step.copy(url = substitutePlainString(step.url, params))
        is ScriptStep.BrowserOpen -> step.copy(
            url = substitutePlainString(step.url, params), timeoutMs = step.timeoutMs)
        is ScriptStep.BrowserWait -> step.copy(
            selector = step.selector?.let { substitutePlainString(it, params) }, timeoutMs = step.timeoutMs)
        is ScriptStep.BrowserClick -> step.copy(selector = substitutePlainString(step.selector, params))
        is ScriptStep.BrowserType -> step.copy(
            selector = substitutePlainString(step.selector, params),
            text = substitutePlainString(step.text, params))
        is ScriptStep.BrowserExtractText -> step.copy(
            selector = substitutePlainString(step.selector, params), storeAs = step.storeAs)
        is ScriptStep.BrowserExists -> step.copy(
            selector = substitutePlainString(step.selector, params), storeAs = step.storeAs)
        is ScriptStep.BrowserClose -> step
        is ScriptStep.HttpRequest -> step.copy(
            method = step.method,
            url = substitutePlainString(step.url, params),
            headers = step.headers.mapValues { substitutePlainString(it.value, params) },
            query = step.query.mapValues { substitutePlainString(it.value, params) },
            body = step.body?.let { substitutePlainString(it, params) },
            timeoutMs = step.timeoutMs,
            maxRetries = step.maxRetries,
            retryDelayMs = step.retryDelayMs,
            allowUnsafeRetry = step.allowUnsafeRetry,
            storeResponseAs = step.storeResponseAs,
            storeStatusAs = step.storeStatusAs,
            extract = step.extract.mapValues { substitutePlainString(it.value, params) },
            failOnHttpError = step.failOnHttpError
        )
        is ScriptStep.Loop -> step.copy(
            count = step.count,
            body = step.body.map { substituteStep(it, params) }
        )
        is ScriptStep.ForEach -> step.copy(
            listVariable = substitutePlainString(step.listVariable, params),
            itemVariable = substitutePlainString(step.itemVariable, params),
            body = step.body.map { substituteStep(it, params) }
        )
    }

    private fun substituteValue(value: ScriptValue, params: Map<String, ScriptValue>): ScriptValue {
        if (value !is ScriptValue.Str) return value
        val exact = EXACT_PLACEHOLDER.matchEntire(value.value)
        if (exact != null) {
            val name = exact.groupValues[1]
            return params[name] ?: value // если параметра нет — оставляем как есть (не должно случаться после валидации)
        }
        val replaced = PLACEHOLDER.replace(value.value) { match ->
            val name = match.groupValues[2]
            val parameter = params[name] ?: return@replace match.value
            formatPlaceholderValue(parameter, match.groupValues[1] == "json")
        }
        return ScriptValue.Str(replaced)
    }

    private fun substitutePlainString(text: String, params: Map<String, ScriptValue>): String {
        return PLACEHOLDER.replace(text) { match ->
            val name = match.groupValues[2]
            val parameter = params[name] ?: return@replace match.value
            formatPlaceholderValue(parameter, match.groupValues[1] == "json")
        }
    }

    private fun formatPlaceholderValue(value: ScriptValue, jsonEscaped: Boolean): String {
        val raw = when (value) {
            is ScriptValue.Str -> value.value
            is ScriptValue.Num -> value.value.toString()
            is ScriptValue.Bool -> value.value.toString()
            is ScriptValue.Null -> "null"
        }
        return if (jsonEscaped) PlaceholderResolver.escapeJsonString(raw) else raw
    }
}
