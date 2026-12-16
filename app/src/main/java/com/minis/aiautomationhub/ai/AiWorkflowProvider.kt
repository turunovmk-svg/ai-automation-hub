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

    private const val MAX_AI_JSON_CHARS = 256_000
    private const val MAX_AI_JSON_NESTING = 64
    private const val MAX_AI_STEPS = 500
    private const val MAX_AI_STEP_NESTING = 16

    /**
     * Проверяет JSON-структуру сценария (формат приложения: дискриминатор "type"
     * в шагах, значения ScriptValue). Бросает IllegalArgumentException при проблеме.
     */
    fun validate(json: String, existingIds: Set<String>): ScriptDefinition {
        if (json.isBlank()) {
            throw IllegalArgumentException("Пустой ответ AI")
        }
        require(json.length <= MAX_AI_JSON_CHARS) { "Ответ AI превышает допустимый размер" }
        val parsed = ScriptDefinition.fromJsonSafe(ModelGson.gson, json)
            ?: throw IllegalArgumentException("Некорректная структура сценария (нужны id, name, version, steps)")
        validateAiSafety(parsed.steps, depth = 0, counter = intArrayOf(0))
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

    private fun validateAiSafety(
        steps: List<com.minis.aiautomationhub.script.ScriptStep>,
        depth: Int,
        counter: IntArray
    ) {
        require(depth <= MAX_AI_STEP_NESTING) { "AI workflow nesting is too deep" }
        steps.forEach { step ->
            counter[0]++
            require(counter[0] <= MAX_AI_STEPS) { "AI workflow contains too many steps" }
            when (step) {
                is com.minis.aiautomationhub.script.ScriptStep.XPublishText -> {
                    require(step.text.isNotBlank() && step.text.codePointCount(0, step.text.length) <= 280) {
                        "AI-сценарий содержит некорректный текст публикации X"
                    }
                    require(!step.text.contains("{{secret:", ignoreCase = true)) {
                        "AI-сценарий не может публиковать секреты в X"
                    }
                }
                is com.minis.aiautomationhub.script.ScriptStep.HttpRequest -> {
                    require(!com.minis.aiautomationhub.script.HeaderSecretValidator
                        .hasUnsafeSensitiveHeaders(step.headers)) {
                        "AI workflow contains an unsafe sensitive HTTP header"
                    }
                }
                is com.minis.aiautomationhub.script.ScriptStep.AndroidAppAction -> {
                    require(step.requireConfirmation) { "AI-сценарий не может отключать подтверждение действий Android" }
                    require(!step.allowPasswordField) { "AI-сценарий не может разрешать ввод в поля пароля" }
                    require(step.sensitiveOutput) { "AI-сценарий не может отключать защиту прочитанного текста" }
                }
                is com.minis.aiautomationhub.script.ScriptStep.Condition -> {
                    validateAiSafety(step.onTrue, depth + 1, counter)
                    validateAiSafety(step.onFalse, depth + 1, counter)
                }
                is com.minis.aiautomationhub.script.ScriptStep.Loop -> validateAiSafety(step.body, depth + 1, counter)
                is com.minis.aiautomationhub.script.ScriptStep.Foreach ->
                    validateAiSafety(step.body, depth + 1, counter)
                is com.minis.aiautomationhub.script.ScriptStep.UserConfirmation -> {
                    validateAiSafety(step.onConfirm, depth + 1, counter)
                    validateAiSafety(step.onCancel, depth + 1, counter)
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
        require(text.length <= MAX_AI_JSON_CHARS) { "Ответ AI превышает допустимый размер" }
        val start = text.indexOf('{')
        if (start < 0) throw IllegalArgumentException("В ответе AI нет JSON-объекта")
        // Track JSON strings/escapes: braces inside prompt text such as "{{name}}"
        // must not change the object boundary.
        var objectDepth = 0
        var containerDepth = 0
        var inString = false
        var escaped = false
        for (i in start until text.length) {
            val char = text[i]
            if (inString) {
                if (escaped) escaped = false
                else if (char == '\\') escaped = true
                else if (char == '"') inString = false
                continue
            }
            when (char) {
                '"' -> inString = true
                '{' -> {
                    objectDepth++
                    containerDepth++
                }
                '[' -> containerDepth++
                '}' -> {
                    objectDepth--
                    containerDepth--
                    if (objectDepth == 0) {
                        require(containerDepth == 0) { "Некорректная структура JSON в ответе AI" }
                        return text.substring(start, i + 1)
                    }
                }
                ']' -> containerDepth--
            }
            require(containerDepth in 0..MAX_AI_JSON_NESTING) {
                "Структура ответа AI слишком глубоко вложена"
            }
        }
        throw IllegalArgumentException("В ответе AI незакрытый JSON-объект")
    }
}
