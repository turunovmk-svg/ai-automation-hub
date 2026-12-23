package com.minis.aiautomationhub.script

/**
 * Безопасный предварительный просмотр сценария.
 *
 * This class is intentionally side-effect free: it inspects the saved definition and
 * never creates a host, resolves secrets, opens a URL, or executes a step. Labels are
 * authored from step types and never include user-provided bodies, tokens, selectors,
 * URLs, or variable values.
 */
data class ScriptPreflight(
    val scriptName: String,
    val stepCount: Int,
    val actions: List<PreflightAction>,
    val validationIssues: List<ValidationIssue>,
    val canRun: Boolean,
    val warningCount: Int,
    /** Names only; never contains secret values. */
    val missingSecrets: List<String> = emptyList()
) {
    companion object {
        fun inspect(
            script: ScriptDefinition,
            availableSecretNames: Set<String>? = null
        ): ScriptPreflight {
            val steps = flatten(script.steps)
            val issues = ScriptGraphValidator.validate(script)
            val actions = steps.mapIndexed { index, step ->
                val (label, effect, needsConsent) = when (step) {
                    is ScriptStep.HttpRequest -> Triple("HTTP-запрос (${step.method.uppercase()})", "Сетевой запрос", true)
                    is ScriptStep.OpenUrl -> Triple("Открыть веб-страницу", "Переход во внешний браузер", true)
                    is ScriptStep.BrowserAction -> when (step.operation) {
                        BrowserOperation.READ_TEXT -> Triple("Прочитать текст страницы", "Только чтение страницы", false)
                        else -> Triple("Действие в браузере", "Изменение страницы или ввод данных", true)
                    }
                    is ScriptStep.AndroidAppAction -> when (step.operation) {
                        AndroidActionOperation.READ_TEXT_BY_VIEW_ID ->
                            Triple("Прочитать элемент интерфейса", "Чтение данных на экране", false)
                        AndroidActionOperation.WAIT_FOR_TEXT ->
                            Triple("Дождаться текста", "Ожидание появления текста без изменения состояния", false)
                        AndroidActionOperation.SCROLL_FORWARD,
                        AndroidActionOperation.SCROLL_BACKWARD ->
                            Triple("Прокрутить экран", "Изменение положения прокрутки", true)
                        AndroidActionOperation.PRESS_BACK ->
                            Triple("Нажать «Назад»", "Навигационное действие в приложении", true)
                        else -> Triple("Действие Android", "Возможное изменение данных в приложении", true)
                    }
                    is ScriptStep.LaunchApp -> Triple("Запустить приложение", "Открытие другого приложения", true)
                    is ScriptStep.XPublishText -> Triple("Публикация в X", "Публикация во внешнем сервисе", true)
                    is ScriptStep.Notification -> Triple("Показать уведомление", "Локальное уведомление", true)
                    is ScriptStep.SetVariable -> Triple("Установить переменную", "Изменение внутреннего состояния сценария", false)
                    is ScriptStep.Condition -> Triple("Проверить условие", "Выбор ветви выполнения", false)
                    is ScriptStep.Loop -> Triple("Цикл (${step.count} итераций)", "Повтор вложенных действий", false)
                    is ScriptStep.Foreach -> Triple("Перебор коллекции", "Повтор вложенных действий", false)
                    is ScriptStep.UserConfirmation -> Triple("Запросить подтверждение", "Ожидание решения пользователя", false)
                    is ScriptStep.Delay -> Triple("Задержка", "Ожидание", false)
                    is ScriptStep.Log -> Triple("Запись в журнал", "Локальная запись в журнал", false)
                }
                PreflightAction(
                    index = index + 1,
                    stepId = step.id,
                    label = label,
                    effect = effect,
                    requiresConfirmation = needsConsent
                )
            }
            val missingSecrets = availableSecretNames?.let { available ->
                ScriptSecretRequirements.requiredNames(script).filterNot(available::contains).sorted()
            }.orEmpty()
            return ScriptPreflight(
                scriptName = script.name,
                stepCount = steps.size,
                actions = actions,
                validationIssues = issues,
                canRun = issues.none { it.severity == Severity.ERROR } && missingSecrets.isEmpty(),
                warningCount = issues.count { it.severity == Severity.WARNING },
                missingSecrets = missingSecrets
            )
        }

        private fun flatten(root: List<ScriptStep>): List<ScriptStep> {
            val result = mutableListOf<ScriptStep>()
            // Iterative traversal avoids stack overflow on deeply nested imported workflows.
            val pending = ArrayDeque<ScriptStep>()
            root.asReversed().forEach(pending::addLast)
            while (pending.isNotEmpty()) {
                val step = pending.removeLast()
                result += step
                val children = when (step) {
                    is ScriptStep.Condition -> step.onTrue + step.onFalse
                    is ScriptStep.UserConfirmation -> step.onConfirm + step.onCancel
                    is ScriptStep.Loop -> step.body
                    is ScriptStep.Foreach -> step.body
                    else -> emptyList()
                }
                children.asReversed().forEach(pending::addLast)
            }
            return result
        }
    }
}

data class PreflightAction(
    val index: Int,
    val stepId: String,
    val label: String,
    val effect: String,
    val requiresConfirmation: Boolean
)


/**
 * Finds secret references across all serialized step configuration before execution.
 * Gson serialization keeps nested branches in scope; only reference names are returned,
 * and no secret values are ever read or serialized.
 */
object ScriptSecretRequirements {
    private val reference = Regex("""\{\{secret:([^}]+)}}""")

    fun requiredNames(script: ScriptDefinition): Set<String> {
        val serializedSteps = ModelGson.gson.toJson(script.steps)
        return reference.findAll(serializedSteps)
            .map { it.groupValues[1] }
            .toSet()
    }

    fun usableNames(knownNames: Set<String>, corruptedNames: Set<String>): Set<String> =
        knownNames - corruptedNames

    fun missingNames(script: ScriptDefinition, availableSecretNames: Set<String>): List<String> =
        requiredNames(script).filterNot(availableSecretNames::contains).sorted()
}
