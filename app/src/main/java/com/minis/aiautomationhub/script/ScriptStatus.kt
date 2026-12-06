package com.minis.aiautomationhub.script

/**
 * Статус выполнения сценария.
 */
enum class ScriptStatus {
    QUEUED,
    RUNNING,
    COMPLETED,
    FAILED,
    CANCELLED,
    WAITING_CONFIRMATION
}

/**
 * Итог выполнения сценария.
 *
 * @property status итоговый статус
 * @property completedStepIndex индекс последнего успешно выполненного шага (0-based), или -1 если ни один
 * @property errorMessage безопасное описание ошибки (null если ошибок не было)
 * @property executionLog записи журнала выполнения
 * @property waitingPrompt текст запроса подтверждения пользователя (null если не ожидается)
 * @property finalVariables最終状態 контекста переменных после выполнения
 */
data class ScriptExecutionResult(
    val status: ScriptStatus,
    val completedStepIndex: Int = -1,
    val errorMessage: String? = null,
    val executionLog: List<String> = emptyList(),
    val waitingPrompt: String? = null,
    val finalVariables: Map<String, ScriptValue> = emptyMap()
)
