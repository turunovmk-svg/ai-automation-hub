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
    /** The script is queued but has not executed; never report it as completed. */
    data class Queued(
        val run: AutomationRun
    ) : AutomationRunResult()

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
        // Report the selected execution path, including nested branch/body steps.
        // The execution log records the selected TRUE/FALSE branch for conditions.
        val executedPath = mutableListOf<com.minis.aiautomationhub.script.ScriptStep>()
        fun collect(steps: List<com.minis.aiautomationhub.script.ScriptStep>) {
            for (step in steps) {
                executedPath.add(step)
                when (step) {
                    is com.minis.aiautomationhub.script.ScriptStep.Condition -> {
                        val decision = result.log.lastOrNull {
                            it.contains("Условие", ignoreCase = true) &&
                                (it.contains("TRUE", ignoreCase = true) || it.contains("FALSE", ignoreCase = true))
                        }
                        when {
                            decision?.contains("TRUE", ignoreCase = true) == true -> collect(step.onTrue)
                            decision?.contains("FALSE", ignoreCase = true) == true -> collect(step.onFalse)
                        }
                    }
                    is com.minis.aiautomationhub.script.ScriptStep.UserConfirmation -> {
                        when (result.status) {
                            ScriptStatus.COMPLETED -> collect(step.onConfirm)
                            ScriptStatus.CANCELLED -> collect(step.onCancel)
                            else -> Unit
                        }
                    }
                    is com.minis.aiautomationhub.script.ScriptStep.Loop ->
                        if (result.status == ScriptStatus.COMPLETED) collect(step.body)
                    is com.minis.aiautomationhub.script.ScriptStep.Foreach ->
                        if (result.status == ScriptStatus.COMPLETED) collect(step.body)
                    else -> Unit
                }
            }
        }
        collect(script.steps)

        return executedPath.mapIndexed { index, step ->
            val toolResult = result.toolResults.getOrNull(index)
            val stepStatus = when (result.status) {
                ScriptStatus.COMPLETED -> StepStatus.EXECUTED
                ScriptStatus.FAILED -> when {
                    toolResult == null -> StepStatus.SKIPPED
                    toolResult.success -> StepStatus.EXECUTED
                    else -> StepStatus.ERROR
                }
                ScriptStatus.CANCELLED -> when {
                    toolResult == null -> StepStatus.SKIPPED
                    toolResult.success -> StepStatus.EXECUTED
                    else -> StepStatus.ERROR
                }
                ScriptStatus.WAITING_CONFIRMATION ->
                    if (index == executedPath.lastIndex) StepStatus.WAITING_CONFIRMATION
                    else StepStatus.EXECUTED
                ScriptStatus.QUEUED -> StepStatus.PLANNED
                else -> StepStatus.SKIPPED
            }
            StepExecutionStatus(
                stepId = step.id,
                stepIndex = index,
                status = stepStatus,
                result = toolResult,
                error = if (stepStatus == StepStatus.ERROR) toolResult?.error else null,
                executedAt = if (stepStatus == StepStatus.EXECUTED || stepStatus == StepStatus.ERROR) {
                    Instant.now()
                } else null
            )
        }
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
            finishedAt = Instant.now(),
            durationMs = result.durationMs,
            error = result.error,
            stopReason = stopReason,
            totalSteps = stepStatuses.size,
            completedSteps = completedSteps,
            failedSteps = failedSteps,
            skippedSteps = skippedSteps
        )
    }
}
