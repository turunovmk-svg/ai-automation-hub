package com.minis.aiautomationhub.script

/** Классификация ошибки шага: причина, контекст и рекомендуемое действие. */
data class StepErrorDiagnosis(
    val category: String,
    val isTransient: Boolean,
    val explanation: String,
    val suggestedAction: String
)

/**
 * Классификатор ошибок исполнения шагов (фундамент self-healing, шаг 2).
 *
 * Главная проблема текущих ошибок: [ScriptExecutionException] — плоский
 * String, и вызывающий код не может отличить транзиентную сетевую ошибку
 * (можно повторить) от фатальной (повтор бессмысленен). Этот объект
 * детерминированно (без AI) раскладывает известное исключение в
 * [StepErrorDiagnosis] по типу исключения и — для плоских сообщений —
 * по ключевым словам. Неизвестное → UNKNOWN + неповторяемо (безопасный дефолт).
 */
object StepErrorClassifier {
    private val TRANSIENT_PATTERNS = listOf(
        "timeout", "timed out", "connection refused", "connection reset",
        "temporarily unavailable", "503", "502", "429", "network", "eof", "broken pipe"
    )

    fun classify(error: Throwable, stepId: String? = null, stepType: String? = null): StepErrorDiagnosis {
        return when (error) {
            is ConfirmationRequiredException -> StepErrorDiagnosis(
                category = "CONFIRMATION",
                isTransient = false,
                explanation = "Шаг '${stepId ?: error.stepId ?: "?"}' требует подтверждения пользователя: ${error.prompt}",
                suggestedAction = "Показать запрос подтверждения пользователю; после подтверждения возобновить с чекпоинта."
            )
            is kotlinx.coroutines.CancellationException -> StepErrorDiagnosis(
                category = "CANCELLED",
                isTransient = false,
                explanation = "Выполнение шага '${stepId ?: "?"}' отменено.",
                suggestedAction = "Не повторять автоматически; проверить, инициирована ли отмена пользователем или системой."
            )
            is ScriptExecutionException -> classifyScriptError(error.message.orEmpty(), stepId, stepType)
            is java.net.UnknownHostException -> StepErrorDiagnosis(
                category = "NETWORK",
                isTransient = true,
                explanation = "Шаг '${stepId ?: "?"}' ($stepType): не удалось разрешить имя хоста.",
                suggestedAction = "Проверить адрес и доступность сети, затем повторить (retry/backoff)."
            )
            is java.net.SocketTimeoutException -> StepErrorDiagnosis(
                category = "TRANSIENT",
                isTransient = true,
                explanation = "Шаг '${stepId ?: "?"}' ($stepType): таймаут сети.",
                suggestedAction = "Повторить позже (retry/backoff); при повторении той же ошибки остановиться."
            )
            is java.io.IOException -> {
                val msg = error.message.orEmpty()
                if (msg.contains("Response exceeds maximum size", ignoreCase = true)) {
                    StepErrorDiagnosis(
                        category = "LIMIT_EXCEEDED",
                        isTransient = false,
                        explanation = "Шаг '${stepId ?: "?"}' ($stepType): $msg",
                        suggestedAction = "Ответ слишком большой для лимита; уменьшить запрашиваемый объём или повторить с другим запросом."
                    )
                } else {
                    classifyScriptError(msg, stepId, stepType)
                }
            }
            else -> StepErrorDiagnosis(
                category = "UNKNOWN",
                isTransient = false,
                explanation = "Шаг '${stepId ?: "?"}' завершился ошибкой: ${error.javaClass.simpleName}: ${error.message ?: "(без сообщения)"}",
                suggestedAction = "Зафиксировать в журнале выполнения; автоматический повтор запрещён до ручного разбора причины."
            )
        }
    }

    private fun classifyScriptError(message: String, stepId: String?, stepType: String?): StepErrorDiagnosis {
        val idRef = stepId ?: "?"
        return when {
            message.contains("Таймаут", ignoreCase = true) ||
                message.contains("Превышен лимит шагов", ignoreCase = true) -> StepErrorDiagnosis(
                category = "LIMIT_EXCEEDED",
                isTransient = false,
                explanation = "Шаг '$idRef' ($stepType) превысил лимит: $message",
                suggestedAction = "Разделить сценарий на меньшие части или увеличить лимит в настройках; повтор с тем же входом не поможет."
            )
            message.contains("secret", ignoreCase = true) -> StepErrorDiagnosis(
                category = "SECRET",
                isTransient = false,
                explanation = "Шаг '$idRef' ($stepType) не может использовать секреты в этом контексте: $message",
                suggestedAction = "Проверить, что секрет передаётся через защищённый placeholder {{secret:...}}, а не литералом в значении."
            )
            message.contains("cannot contain", ignoreCase = true) ||
                message.contains("must contain", ignoreCase = true) -> StepErrorDiagnosis(
                category = "VALIDATION",
                isTransient = false,
                explanation = "Шаг '$idRef' ($stepType) отклонён валидацией: $message",
                suggestedAction = "Исправить входные данные шага по сообщению и повторить с начала."
            )
            message.contains("requires", ignoreCase = true) ||
                message.contains("Не удалось", ignoreCase = true) -> StepErrorDiagnosis(
                category = "EXECUTION",
                isTransient = TRANSIENT_PATTERNS.any { it in message.lowercase() },
                explanation = "Шаг '$idRef' ($stepType) не выполнен: $message",
                suggestedAction = "Проверить предусловия шага (доступность приложения/страницы/ресурса) и повторить."
            )
            TRANSIENT_PATTERNS.any { it in message.lowercase() } -> StepErrorDiagnosis(
                category = "TRANSIENT",
                isTransient = true,
                explanation = "Шаг '$idRef' ($stepType) завершился временной ошибкой: $message",
                suggestedAction = "Повторить шаг позже (retry/backoff); при повторении той же ошибки остановиться."
            )
            else -> StepErrorDiagnosis(
                category = "EXECUTION",
                isTransient = false,
                explanation = "Шаг '$idRef' ($stepType) не выполнен: $message",
                suggestedAction = "Проверить журнал выполнения шага и повторить после устранения причины."
            )
        }
    }
}
