package com.minis.aiautomationhub.ai

import com.minis.aiautomationhub.script.ScriptDefinition
import com.minis.aiautomationhub.script.ScriptGraphValidator
import com.minis.aiautomationhub.script.Severity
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
 * не выбрасывать ошибки реализации наружу (кроме явной отмены запроса) и не имитировать генерацию заранее
 * заданным ответом. Описание пользователя и секреты приложения не должны
 * отправляться провайдеру без явного согласия пользователя (это контролирует UI).
 */
interface AiWorkflowProvider {
    /** Cancellation must reach blocking network I/O, not only cancel the calling coroutine. */
    fun generate(
        description: String,
        existingScriptIds: Set<String>,
        isCancelled: () -> Boolean = { false }
    ): AiResult
}

/**
 * Провайдер без настройки: честно сообщает, что AI недоступен.
 */
class NoAiProvider : AiWorkflowProvider {
    override fun generate(
        description: String,
        existingScriptIds: Set<String>,
        isCancelled: () -> Boolean
    ): AiResult {
        if (isCancelled()) throw java.util.concurrent.CancellationException("AI request cancelled")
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
        validateAiLimits(parsed.steps)
        validateAiSafety(parsed.steps)
        // Treat model output like an imported workflow: reject invalid graph/runtime
        // contracts before the draft can reach the editor or be saved.
        val graphErrors = ScriptGraphValidator.validate(parsed)
            .filter { it.severity == Severity.ERROR }
        require(graphErrors.isEmpty()) {
            "AI-сценарий не прошёл проверку: ${graphErrors.first().message}"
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

    private const val MAX_AI_TOTAL_STEPS = 100
    private const val MAX_AI_NESTING_DEPTH = 5

    private data class PendingAiSteps(
        val steps: List<com.minis.aiautomationhub.script.ScriptStep>,
        val depth: Int
    )

    /** Enforce the prompt's output budget iteratively before recursive safety checks. */
    private fun validateAiLimits(root: List<com.minis.aiautomationhub.script.ScriptStep>) {
        val pending = java.util.ArrayDeque<PendingAiSteps>()
        pending.addLast(PendingAiSteps(root, depth = 0))
        var count = 0
        while (pending.isNotEmpty()) {
            val group = pending.removeLast()
            for (step in group.steps.asReversed()) {
                count++
                require(count <= MAX_AI_TOTAL_STEPS) {
                    "AI-сценарий превышает лимит 100 шагов"
                }
                val children = when (step) {
                    is com.minis.aiautomationhub.script.ScriptStep.Condition -> step.onTrue + step.onFalse
                    is com.minis.aiautomationhub.script.ScriptStep.Loop -> step.body
                    is com.minis.aiautomationhub.script.ScriptStep.Foreach -> step.body
                    is com.minis.aiautomationhub.script.ScriptStep.UserConfirmation -> step.onConfirm + step.onCancel
                    else -> emptyList()
                }
                if (children.isNotEmpty()) {
                    require(group.depth < MAX_AI_NESTING_DEPTH) {
                        "AI-сценарий превышает максимальную глубину вложенности 5"
                    }
                    pending.addLast(PendingAiSteps(children, group.depth + 1))
                }
            }
        }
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

        // Braces inside JSON strings are data, not structure. Track quoted and
        // escaped characters so model prose like "click {Continue}" is preserved.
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
                    if (depth < 0) throw IllegalArgumentException("В ответе AI некорректная структура JSON")
                }
            }
        }
        throw IllegalArgumentException(
            if (inString) "В ответе AI незакрытая строка JSON"
            else "В ответе AI незакрытый JSON-объект"
        )
    }
}
