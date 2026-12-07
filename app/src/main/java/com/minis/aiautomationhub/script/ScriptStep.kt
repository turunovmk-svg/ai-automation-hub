package com.minis.aiautomationhub.script

/**
 * Типизированные шаги сценария.
 * Каждый шаг имеет обратную связь с шагом для условий (ветвление внутри шага).
 */
sealed class ScriptStep {
    data class SetVariable(
        val key: String,
        val value: ScriptValue
    ) : ScriptStep()

    data class Delay(
        val ms: Long
    ) : ScriptStep()

    data class Condition(
        val left: ScriptValue,
        val operator: String,
        val right: ScriptValue,
        val onTrue: List<ScriptStep>,
        val onFalse: List<ScriptStep>
    ) : ScriptStep()

    data class Notification(
        val title: String,
        val message: String
    ) : ScriptStep()

    data class UserConfirmation(
        val prompt: String,
        val onConfirm: List<ScriptStep>,
        val onCancel: List<ScriptStep>
    ) : ScriptStep()

    data class LaunchApp(
        val packageName: String
    ) : ScriptStep()

    /**
     * Открыть URL во внешнем браузере (или приложении по intent).
     * Поддерживает подстановки {{var}} / {{secret:NAME}} в URL.
     */
    data class OpenUrl(
        val url: String
    ) : ScriptStep()

    /** Браузерная автоматизация (локальный WebView executor). */
    data class BrowserOpen(val url: String, val timeoutMs: Long = 20_000) : ScriptStep()
    /** Ждать загрузки (selector == null) или появления элемента. */
    data class BrowserWait(val selector: String? = null, val timeoutMs: Long = 15_000) : ScriptStep()
    data class BrowserClick(val selector: String) : ScriptStep()
    data class BrowserType(val selector: String, val text: String) : ScriptStep()
    /** Текст элемента → переменная. */
    data class BrowserExtractText(val selector: String, val storeAs: String) : ScriptStep()
    /** Наличие элемента → булева переменная. */
    data class BrowserExists(val selector: String, val storeAs: String) : ScriptStep()
    object BrowserClose : ScriptStep()

    /**
     * HTTP-запрос к внешнему сервису.
     *
     * Поддерживает подстановку переменных (`{{name}}`) и секретов
     * (`{{secret:NAME}}`) в URL, заголовках и теле. Внутри JSON-строк используйте
     * `{{json:name}}` или `{{json:secret:NAME}}`, чтобы экранировать кавычки и control chars.
     * Ответ может быть сохранён в переменную целиком, а отдельные поля
     * JSON могут быть извлечены по пути (`extract`).
     */
    data class HttpRequest(
        val method: String,
        val url: String,
        val headers: Map<String, String> = emptyMap(),
        val query: Map<String, String> = emptyMap(),
        val body: String? = null,
        val timeoutMs: Long = 15_000,
        val maxRetries: Int = 0,
        val retryDelayMs: Long = 1_000,
        val allowUnsafeRetry: Boolean = false,
        val storeResponseAs: String? = null,
        val storeStatusAs: String? = null,
        val extract: Map<String, String> = emptyMap(),
        val failOnHttpError: Boolean = true
    ) : ScriptStep()

    /**
     * Цикл с фиксированным числом итераций.
     * Число итераций ограничено лимитом движка для защиты от
     * бесконечного выполнения.
     */
    data class Loop(
        val count: Int,
        val body: List<ScriptStep>
    ) : ScriptStep()

    /**
     * Перебор элементов списка, сохранённого в переменной.
     * Текущий элемент доступен в переменной [itemVariable].
     */
    data class ForEach(
        val listVariable: String,
        val itemVariable: String,
        val body: List<ScriptStep>
    ) : ScriptStep()
}


/**
 * Возвращает первый шаг, который нельзя безопасно выполнять в фоне.
 *
 * Подтверждения пока запрещены в фоновых сценариях: сохранённый чекпоинт
 * хранит только индекс верхнеуровневого шага, поэтому возобновление ветки/цикла
 * может повторить уже выполненные действия. LaunchApp также требует foreground.
 * Обход рекурсивный, чтобы вложенный шаг не обходил проверку Worker/UI.
 */
fun findUnsupportedBackgroundStep(steps: List<ScriptStep>): ScriptStep? {
    for (step in steps) {
        when (step) {
            is ScriptStep.UserConfirmation,
            is ScriptStep.LaunchApp -> return step
            is ScriptStep.Condition -> {
                findUnsupportedBackgroundStep(step.onTrue)?.let { return it }
                findUnsupportedBackgroundStep(step.onFalse)?.let { return it }
            }
            is ScriptStep.Loop -> findUnsupportedBackgroundStep(step.body)?.let { return it }
            is ScriptStep.ForEach -> findUnsupportedBackgroundStep(step.body)?.let { return it }
            else -> Unit
        }
    }
    return null
}
