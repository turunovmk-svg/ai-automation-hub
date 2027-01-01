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
            val locatedSteps = flattenWithContext(script.steps)
            val issues = ScriptGraphValidator.validate(script)
            val actions = locatedSteps.mapIndexed { index, located ->
                val step = located.step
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
                    is ScriptStep.TermuxCommand -> Triple("Команда Termux", "Выполнение внешнего процесса", true)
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
                val contract = ToolExecutionContract.forStep(step)
                PreflightAction(
                    index = index + 1,
                    stepId = step.id,
                    label = label,
                    effect = effect,
                    requiresConfirmation = needsConsent || contract.requiresConfirmation,
                    executionPath = located.executionPath,
                    capability = contract.capability,
                    sideEffect = contract.sideEffect,
                    retrySafety = contract.retrySafety,
                    supportsCancellation = contract.supportsCancellation,
                    timeoutMs = contract.timeoutMs,
                    maxOutputChars = contract.maxOutputChars
                )
            }
            val missingSecrets = availableSecretNames?.let { available ->
                ScriptSecretRequirements.requiredNames(script).filterNot(available::contains).sorted()
            }.orEmpty()
            return ScriptPreflight(
                scriptName = script.name,
                stepCount = locatedSteps.size,
                actions = actions,
                validationIssues = issues,
                canRun = issues.none { it.severity == Severity.ERROR } && missingSecrets.isEmpty(),
                warningCount = issues.count { it.severity == Severity.WARNING },
                missingSecrets = missingSecrets
            )
        }

        private data class LocatedStep(
            val step: ScriptStep,
            val executionPath: String
        )

        /**
         * Keep control-flow context alongside each nested action. A preflight is a review
         * projection, not a promise that every listed action runs: condition branches are
         * mutually exclusive, while loop bodies repeat.
         */
        private fun flattenWithContext(root: List<ScriptStep>): List<LocatedStep> {
            val result = mutableListOf<LocatedStep>()
            val pending = ArrayDeque<LocatedStep>()
            root.asReversed().forEach { pending.addLast(LocatedStep(it, "")) }
            while (pending.isNotEmpty()) {
                val located = pending.removeLast()
                val step = located.step
                result += located
                fun childPath(segment: String): String =
                    if (located.executionPath.isBlank()) segment
                    else "${located.executionPath} › $segment"

                val children: List<LocatedStep> = when (step) {
                    is ScriptStep.Condition -> {
                        val yes = step.onTrue.map {
                            LocatedStep(it, childPath("Условие → ветка «Да»"))
                        }
                        val no = step.onFalse.map {
                            LocatedStep(it, childPath("Условие → ветка «Нет»"))
                        }
                        yes + no
                    }
                    is ScriptStep.UserConfirmation -> {
                        val yes = step.onConfirm.map {
                            LocatedStep(it, childPath("Подтверждение → «Продолжить»"))
                        }
                        val no = step.onCancel.map {
                            LocatedStep(it, childPath("Подтверждение → «Отмена»"))
                        }
                        yes + no
                    }
                    is ScriptStep.Loop -> step.body.map {
                        LocatedStep(it, childPath("Цикл → повторение до ${step.count} раз"))
                    }
                    is ScriptStep.Foreach -> step.body.map {
                        LocatedStep(it, childPath("Для каждого элемента коллекции"))
                    }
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
    val requiresConfirmation: Boolean,
    /** Human-readable control-flow context; contains no user-provided values. */
    val executionPath: String = "",
    val capability: ToolCapability = ToolCapability.CONTROL_FLOW,
    val sideEffect: ToolSideEffect = ToolSideEffect.NONE,
    val retrySafety: ToolRetrySafety = ToolRetrySafety.NEVER_AUTOMATIC,
    val supportsCancellation: Boolean = true,
    val timeoutMs: Long = ToolExecutionContract.DEFAULT_STEP_TIMEOUT_MS,
    val maxOutputChars: Int = ToolExecutionContract.DEFAULT_MAX_OUTPUT_CHARS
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
