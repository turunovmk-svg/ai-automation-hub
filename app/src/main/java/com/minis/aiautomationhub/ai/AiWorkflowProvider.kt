package com.minis.aiautomationhub.ai

import com.minis.aiautomationhub.script.ScriptDefinition
import com.minis.aiautomationhub.script.ModelGson
import java.util.UUID

/**
 * Результат генерации сценария AI-провайдером.
 */
sealed class AiResult {
    data class Success(val script: ScriptDefinition) : AiResult()
    data class Error(val message: String) : AiResult()
}

/**
 * Заменяемый интерфейс AI-провайдера: текстовое описание → черновик сценария.
 *
 * Провайдер обязан вернуть валидный [ScriptDefinition] либо [AiResult.Error] —
 * никогда не бросать исключений наружу и не имитировать генерацию заранее
 * заданным ответом. Описание пользователя и секреты приложения не должны
 * отправляться провайдеру без явного согласия пользователя (это контролирует UI).
 */
interface AiWorkflowProvider {
    fun generate(description: String, existingScriptIds: Set<String>): AiResult
}

/**
 * Провайдер без настройки: честно сообщает, что AI недоступен.
 */
class NoAiProvider : AiWorkflowProvider {
    override fun generate(description: String, existingScriptIds: Set<String>): AiResult {
        return AiResult.Error(
            "AI-провайдер не настроен. Укажите endpoint, модель и секрет с API-ключом " +
                "в настройках генерации (или создавайте сценарии вручную — приложение полностью работает без AI)."
        )
    }
}

/**
 * Валидация и нормализация JSON-ответа AI в [ScriptDefinition].
 */
object WorkflowValidator {

    /**
     * Проверяет JSON-структуру сценария (формат приложения: дискриминатор "type"
     * в шагах, значения ScriptValue). Бросает IllegalArgumentException при проблеме.
     */
    fun validate(json: String, existingIds: Set<String>): ScriptDefinition {
        if (json.isBlank()) {
            throw IllegalArgumentException("Пустой ответ AI")
        }
        val parsed = ScriptDefinition.fromJsonSafe(ModelGson.gson, json)
            ?: throw IllegalArgumentException("Некорректная структура сценария (нужны id, name, version, steps)")
        validateAiSafety(parsed.steps)
        validateAiComplexity(parsed.steps)

        // AI output is untrusted input. Apply the same structural, credential,
        // duplicate-ID, and graph-cycle checks used by the visual editor before
        // the draft can be persisted or executed. Warnings remain visible to the
        // caller's editor; only errors reject the generated workflow.
        val graphErrors = com.minis.aiautomationhub.script.ScriptGraphValidator
            .validate(parsed)
            .filter { it.severity == com.minis.aiautomationhub.script.Severity.ERROR }
        require(graphErrors.isEmpty()) {
            "AI-сценарий не прошёл проверку безопасности: " +
                graphErrors.take(3).joinToString("; ") { it.message.take(180) }
        }

        if (parsed.name.isBlank()) {
            throw IllegalArgumentException("AI вернул сценарий без имени")
        }
        if (parsed.steps.isEmpty()) {
            throw IllegalArgumentException("AI вернул сценарий без шагов")
        }
        // Назначаем новый id, не перезаписывая существующий сценарий
        val baseId = parsed.id.ifBlank { "ai-${UUID.randomUUID().toString().take(8)}" }
        val id = if (baseId in existingIds) "ai-${UUID.randomUUID().toString().take(8)}" else baseId
        return parsed.copy(id = id)
    }

    private fun validateAiComplexity(steps: List<com.minis.aiautomationhub.script.ScriptStep>) {
        var totalSteps = 0
        fun visit(items: List<com.minis.aiautomationhub.script.ScriptStep>, depth: Int) {
            if (items.isEmpty()) return
            require(depth <= 5) { "AI-сценарий превышает допустимую глубину вложенности (5)" }
            totalSteps += items.size
            require(totalSteps <= 100) { "AI-сценарий превышает лимит в 100 шагов" }
            items.forEach { step ->
                when (step) {
                    is com.minis.aiautomationhub.script.ScriptStep.Condition -> {
                        visit(step.onTrue, depth + 1)
                        visit(step.onFalse, depth + 1)
                    }
                    is com.minis.aiautomationhub.script.ScriptStep.Loop -> visit(step.body, depth + 1)
                    is com.minis.aiautomationhub.script.ScriptStep.Foreach -> visit(step.body, depth + 1)
                    is com.minis.aiautomationhub.script.ScriptStep.UserConfirmation -> {
                        visit(step.onConfirm, depth + 1)
                        visit(step.onCancel, depth + 1)
                    }
                    else -> Unit
                }
            }
        }
        visit(steps, 1)
    }

    private fun validateAiSafety(steps: List<com.minis.aiautomationhub.script.ScriptStep>) {
        steps.forEach { step ->
            when (step) {
                is com.minis.aiautomationhub.script.ScriptStep.XPublishText -> {
                    require(step.text.isNotBlank() && step.text.codePointCount(0, step.text.length) <= 280) {
                        "AI-сценарий содержит некорректный текст публикации X"
                    }
                    require(!step.text.contains("{{secret:", ignoreCase = true)) {
                        "AI-сценарий не может публиковать секреты в X"
                    }
                }
                is com.minis.aiautomationhub.script.ScriptStep.BrowserAction -> {
                    require(step.selector.length <= 500 && step.value.length <= 4_000) {
                        "AI-сценарий содержит слишком длинный селектор или значение браузера"
                    }
                    require(!step.selector.contains("{{secret:", ignoreCase = true) &&
                        !step.value.contains("{{secret:", ignoreCase = true)) {
                        "AI-сценарий не может передавать секреты в браузерные поля или селекторы"
                    }
                    if (step.operation != com.minis.aiautomationhub.script.BrowserOperation.READ_TEXT) {
                        require(step.selector.isNotBlank()) { "AI-сценарий не может изменять страницу без CSS-селектора" }
                    }
                }
                is com.minis.aiautomationhub.script.ScriptStep.AndroidAppAction -> {
                    require(step.requireConfirmation) { "AI-сценарий не может отключать подтверждение действий Android" }
                    require(!step.allowPasswordField) { "AI-сценарий не может разрешать ввод в поля пароля" }
                    require(step.sensitiveOutput) { "AI-сценарий не может отключать защиту прочитанного текста" }
                }
                is com.minis.aiautomationhub.script.ScriptStep.Condition -> {
                    validateAiSafety(step.onTrue)
                    validateAiSafety(step.onFalse)
                }
                is com.minis.aiautomationhub.script.ScriptStep.Loop -> validateAiSafety(step.body)
                is com.minis.aiautomationhub.script.ScriptStep.Foreach -> validateAiSafety(step.body)
                is com.minis.aiautomationhub.script.ScriptStep.UserConfirmation -> {
                    validateAiSafety(step.onConfirm)
                    validateAiSafety(step.onCancel)
                }
                else -> Unit
            }
        }
    }

    /**
     * Извлекает первый JSON-объект сценария из текстового ответа модели
     * (ответ может содержать markdown-обёртку ```json ... ```).
     */
    fun extractJsonObject(text: String): String {
        val start = text.indexOf('{')
        if (start < 0) throw IllegalArgumentException("В ответе AI нет JSON-объекта")
        var depth = 0
        var inString = false
        var escaped = false
        for (i in start until text.length) {
            val char = text[i]
            if (inString) {
                when {
                    escaped -> escaped = false
                    char == '\\' -> escaped = true
                    char == '"' -> inString = false
                }
                continue
            }
            when (char) {
                '"' -> inString = true
                '{' -> depth++
                '}' -> {
                    depth--
                    if (depth == 0) return text.substring(start, i + 1)
                    if (depth < 0) throw IllegalArgumentException("В ответе AI некорректные фигурные скобки")
                }
            }
        }
        throw IllegalArgumentException("В ответе AI незакрытый JSON-объект")
    }
}
