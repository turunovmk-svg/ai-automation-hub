package com.minis.aiautomationhub.script

/**
 * Фабрика шагов по идентификатору типа — используется визуальным редактором
 * ("Добавить шаг") и тестами. Каждый создаваемый шаг валиден и сериализуется.
 */
object StepFactory {

    /** (id типа, подпись для UI). */
    val AVAILABLE_TYPES: List<Pair<String, String>> = listOf(
        "set-variable" to "Переменная",
        "delay" to "Задержка",
        "notification" to "Уведомление",
        "http-request" to "HTTP-запрос",
        "condition" to "Условие",
        "loop" to "Цикл",
        "foreach" to "ForEach",
        "launch-app" to "Запуск приложения",
        "open-url" to "Открыть URL",
        "user-confirmation" to "Подтверждение"
    )

    fun typeLabel(type: String): String = AVAILABLE_TYPES.firstOrNull { it.first == type }?.second ?: type

    /**
     * Создаёт шаг типа [type] со значениями по умолчанию.
     * Бросает IllegalArgumentException для неизвестного типа.
     */
    fun create(type: String): ScriptStep {
        return when (type) {
            "set-variable" -> ScriptStep.SetVariable("var1", ScriptValue.Str("value"))
            "delay" -> ScriptStep.Delay(1000)
            "notification" -> ScriptStep.Notification("Заголовок", "Сообщение")
            "http-request" -> ScriptStep.HttpRequest(
                method = "GET",
                url = "https://api.example.com/",
                storeResponseAs = "response",
                storeStatusAs = "status"
            )
            "condition" -> ScriptStep.Condition(
                left = ScriptValue.Str("{{x}}"),
                operator = "==",
                right = ScriptValue.Num(0.0),
                onTrue = emptyList(),
                onFalse = emptyList()
            )
            "loop" -> ScriptStep.Loop(count = 3, body = emptyList())
            "foreach" -> ScriptStep.ForEach(listVariable = "items", itemVariable = "item", body = emptyList())
            "launch-app" -> ScriptStep.LaunchApp("com.android.settings")
            "open-url" -> ScriptStep.OpenUrl("https://example.com")
            "user-confirmation" -> ScriptStep.UserConfirmation("Продолжить?", emptyList(), emptyList())
            else -> throw IllegalArgumentException("Unknown step type: $type")
        }
    }

    /**
     * Является ли шаг контейнером с дочерними списками шагов.
     */
    fun childBranches(step: ScriptStep): List<Pair<String, List<ScriptStep>>> {
        return when (step) {
            is ScriptStep.Condition -> listOf("да" to step.onTrue, "нет" to step.onFalse)
            is ScriptStep.Loop -> listOf("тело" to step.body)
            is ScriptStep.ForEach -> listOf("тело" to step.body)
            is ScriptStep.UserConfirmation -> listOf("подтверждено" to step.onConfirm, "отменено" to step.onCancel)
            else -> emptyList()
        }
    }

    /**
     * Возвращает копию шага с заменённой веткой [branchIndex].
     */
    fun withBranch(step: ScriptStep, branchIndex: Int, newSteps: List<ScriptStep>): ScriptStep {
        return when (step) {
            is ScriptStep.Condition -> when (branchIndex) {
                0 -> step.copy(onTrue = newSteps)
                1 -> step.copy(onFalse = newSteps)
                else -> step
            }
            is ScriptStep.Loop -> if (branchIndex == 0) step.copy(body = newSteps) else step
            is ScriptStep.ForEach -> if (branchIndex == 0) step.copy(body = newSteps) else step
            is ScriptStep.UserConfirmation -> when (branchIndex) {
                0 -> step.copy(onConfirm = newSteps)
                1 -> step.copy(onCancel = newSteps)
                else -> step
            }
            else -> step
        }
    }
}
