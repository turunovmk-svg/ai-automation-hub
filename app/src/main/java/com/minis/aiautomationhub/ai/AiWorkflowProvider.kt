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
    fun generate(description: String, existingScriptIds: Set<String>, isCancelled: () -> Boolean = { false }): AiResult
}

/**
 * Провайдер без настройки: честно сообщает, что AI недоступен.
 *
 * Реализует единый интерфейс [AiProvider]. Планирование и чат оба возвращают
 * ошибку — пользователю предлагается настроить endpoint или создавать сценарии вручную.
 */
class NoAiProvider : AiProvider, AiWorkflowProvider {
    override val name: String get() = "no-ai"

    override suspend fun generatePlan(task: AiTask): AiPlanResult {
        return AiPlanResult.Error(
            message = "AI-провайдер не настроен. Укажите endpoint, модель и секрет с API-ключом " +
                "в настройках генерации (или создавайте сценарии вручную — приложение полностью работает без AI).",
            provider = name
        )
    }

    override suspend fun chat(task: AiTask): AiChatResult {
        return AiChatResult.Error(
            message = "AI-провайдер не настроен. Укажите endpoint, модель и секрет с API-ключом " +
                "в настройках генерации (или создавайте сценарии вручную — приложение полностью работает без AI).",
            provider = name
        )
    }

    /**
     * Совместимость со старым интерфейсом [AiWorkflowProvider].
     * @deprecated используйте [generatePlan]
     */
    override fun generate(description: String, existingScriptIds: Set<String>, isCancelled: () -> Boolean): AiResult {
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
                is com.minis.aiautomationhub.script.ScriptStep.TermuxCommand -> {
                    require(step.arguments.none { it.contains("{{secret:", ignoreCase = true) }) {
                        "AI-сценарий не может передавать секреты в аргументы Termux"
                    }
                    val request = com.minis.aiautomationhub.workspace.TermuxCommandRequest(
                        executable = step.executable,
                        arguments = step.arguments,
                        workingDirectory = step.workingDirectory,
                        timeoutMs = step.timeoutMs,
                        maxOutputChars = step.maxOutputChars,
                        label = step.label
                    )
                    require(
                        com.minis.aiautomationhub.workspace.TermuxCommandPolicy.validate(request) is
                            com.minis.aiautomationhub.workspace.TermuxCommandPolicyResult.Allowed
                    ) { "AI-сценарий содержит недопустимую команду Termux" }
                    val outputNames = listOf(step.storeStdoutAs, step.storeStderrAs, step.storeExitCodeAs).filterNotNull()
                    require(outputNames.all { Regex("^[A-Za-z_][A-Za-z0-9_]{0,127}$").matches(it) }) {
                        "AI-сценарий содержит недопустимое имя переменной вывода Termux"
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

        // JSON strings may contain braces; only structural braces outside strings
        // may change nesting depth. Track escaped quotes and backslashes as well.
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
                }
            }
        }
        throw IllegalArgumentException("В ответе AI незакрытый JSON-объект")
    }
}
