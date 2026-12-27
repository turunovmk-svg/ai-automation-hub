package com.minis.aiautomationhub.script.automation

import com.minis.aiautomationhub.script.ExecutionResult
import com.minis.aiautomationhub.script.ScriptDefinition
import com.minis.aiautomationhub.script.ScriptStatus
import com.minis.aiautomationhub.script.ToolResult
import java.time.Instant

/**
 * Статус отдельного шага в рамках запуска сценария.
 */
enum class StepStatus {
    PLANNED,      // Шаг запланирован, ещё не выполнен
    EXECUTED,     // Шаг успешно выполнен
    SKIPPED,      // Шаг пропущен (ветка условия не taken, цикл не выполнен)
    ERROR,        // Шаг завершился с ошибкой
    WAITING_CONFIRMATION  // Шаг ожидает подтверждения пользователя
}

/**
 * Результат выполнения отдельного шага.
 */
data class StepExecutionStatus(
    val stepId: String,
    val stepIndex: Int,
    val status: StepStatus,
    val result: ToolResult? = null,
    val error: String? = null,
    val executedAt: Instant? = null,
    val retryCount: Int = 0,
    val isIdempotent: Boolean = false
)

/**
 * Результат запуска сценария через AutomationEngine.
 * Содержит как общий статус, так и детальный статус каждого шага.
 */
sealed class AutomationRunResult {
    data class Completed(
        val run: AutomationRun
    ) : AutomationRunResult()

    data class Failed(
        val run: AutomationRun,
        val stopReason: String,
        val error: String
    ) : AutomationRunResult()

    data class Cancelled(
        val run: AutomationRun
    ) : AutomationRunResult()

    data class WaitingConfirmation(
        val run: AutomationRun,
        val confirmationStepId: String,
        val prompt: String
    ) : AutomationRunResult()
}

/**
 * Полная информация о запуске сценария.
 */
data class AutomationRun(
    val id: String,
    val scriptId: String,
    val scriptName: String,
    val scriptVersion: Int,
    val status: ScriptStatus,
    val stepStatuses: List<StepExecutionStatus>,
    val startedAt: Instant,
    val finishedAt: Instant?,
    val durationMs: Long,
    val error: String?,
    val stopReason: String?,
    val totalSteps: Int,
    val completedSteps: Int,
    val failedSteps: Int,
    val skippedSteps: Int
)

/**
 * Результат проверки доступности подключений перед запуском.
 */
data class ConnectionAvailabilityCheck(
    val allAvailable: Boolean,
    val unavailable: List<String>,
    val checkedSecrets: List<String>,
    val checkedMcpServers: List<String>,
    val checkedConnectors: List<String>
)

/**
 * Информация о модификации сценария с версионированием.
 */
data class ScriptModificationResult(
    val script: ScriptDefinition,
    val previousVersion: Int,
    val newVersion: Int,
    val changeDescription: String
)

/**
 * Результат повторного выполнения шага (idempotent retry).
 */
data class RetryDecision(
    val shouldRetry: Boolean,
    val retryDelayMs: Long,
    val reason: String?
)

/**
 * Вспомогательные функции для преобразования ExecutionResult в шаги со статусами.
 */
object AutomationRunStatusHelper {

    fun stepStatusesFromExecutionResult(
        result: ExecutionResult,
        script: ScriptDefinition
    ): List<StepExecutionStatus> {
        val stepStatuses = mutableListOf<StepExecutionStatus>()
        var index = 0
        for (step in script.steps) {
            val stepStatus = when (result.status) {
                ScriptStatus.COMPLETED -> StepStatus.EXECUTED
                ScriptStatus.FAILED -> {
                    if (index < result.toolResults.size) {
                        val tr = result.toolResults[index]
                        if (tr.success) StepStatus.EXECUTED else StepStatus.ERROR
                    } else StepStatus.ERROR
                }
                ScriptStatus.CANCELLED -> StepStatus.SKIPPED
                ScriptStatus.WAITING_CONFIRMATION -> StepStatus.WAITING_CONFIRMATION
                ScriptStatus.QUEUED -> StepStatus.PLANNED
            }
            val tr = if (index < result.toolResults.size) result.toolResults[index] else null
            stepStatuses.add(
                StepExecutionStatus(
                    stepId = step.id,
                    stepIndex = index,
                    status = stepStatus,
                    result = tr,
                    error = if (stepStatus == StepStatus.ERROR) tr?.error else null,
                    executedAt = if (stepStatus == StepStatus.EXECUTED || stepStatus == StepStatus.ERROR) {
                        result.finishedAt?.let { Instant.ofEpochMilli(it) }
                    } else null
                )
            )
            index++
        }
        return stepStatuses
    }

    fun automationRunFromExecutionResult(
        id: String,
        result: ExecutionResult,
        script: ScriptDefinition,
        startedAt: Instant,
        stopReason: String? = null
    ): AutomationRun {
        val stepStatuses = stepStatusesFromExecutionResult(result, script)
        val completedSteps = stepStatuses.count { it.status == StepStatus.EXECUTED }
        val failedSteps = stepStatuses.count { it.status == StepStatus.ERROR }
        val skippedSteps = stepStatuses.count { it.status == StepStatus.SKIPPED }
        return AutomationRun(
            id = id,
            scriptId = script.id,
            scriptName = script.name,
            scriptVersion = script.version,
            status = result.status,
            stepStatuses = stepStatuses,
            startedAt = startedAt,
            finishedAt = if (result.finishedAt != null) Instant.ofEpochMilli(result.finishedAt) else null,
            durationMs = result.durationMs,
            error = result.error,
            stopReason = stopReason,
            totalSteps = script.steps.size,
            completedSteps = completedSteps,
            failedSteps = failedSteps,
            skippedSteps = skippedSteps
        )
    }
}
