package com.minis.aiautomationhub.ai

import com.minis.aiautomationhub.script.ExecutionResult
import com.minis.aiautomationhub.script.ScriptDefinition
import com.minis.aiautomationhub.script.ScriptStatus
import kotlinx.coroutines.withTimeoutOrNull
import java.util.UUID

interface ScriptExecutor {
    suspend fun execute(plan: ScriptDefinition): ExecutionResult
}

interface CancellationToken {
    val isCancelled: Boolean
    fun throwIfCancelled()
}

class AiAgent(
    private val provider: AiProvider,
    private val executor: ScriptExecutor?,
    private val limits: AiResourceLimits = AiResourceLimits(),
    private val token: CancellationToken = DefaultCancellationToken
) {

    private val jobId = UUID.randomUUID().toString().take(8)

    suspend fun run(task: AiTask): AiTaskResult {
        val start = System.currentTimeMillis()
        if (token.isCancelled) return AiTaskResult.cancelled(taskId = jobId)
        val effectiveMaxSteps = task.maxSteps.coerceAtMost(limits.maxSteps)
        val effectiveTimeout = task.timeoutMs.coerceAtMost(limits.timeoutMs)
        val planResult = withTimeoutOrNull(effectiveTimeout) { provider.generatePlan(task) }
        if (planResult == null) {
            return AiTaskResult.failed(taskId = jobId, error = "Тайм-аут генерации плана")
        }
        return when (val result = planResult) {
            is AiPlanResult.Error -> chatFallback(task, result)
            is AiPlanResult.Success -> {
                val plan = result.plan
                if (plan.steps.isEmpty()) {
                    AiTaskResult.completed(taskId = jobId, finalAnswer = "План создан без действий.")
                } else if (plan.steps.size > effectiveMaxSteps) {
                    AiTaskResult.failed(taskId = jobId, error = "План содержит ${plan.steps.size} шагов, превышает лимит $effectiveMaxSteps")
                } else {
                    token.throwIfCancelled()
                    if (executor == null) {
                        val executionResult = com.minis.aiautomationhub.script.ExecutionResult(
                            status = com.minis.aiautomationhub.script.ScriptStatus.FAILED,
                            error = "Исполнитель не настроен. План ${plan.id} создан, но не выполнен."
                        )
                        AiTaskResult(
                            status = AiTaskStatus.Failed,
                            taskId = jobId,
                            error = executionResult.error,
                            executionResult = executionResult
                        )
                    } else {
                        val execResult = withTimeoutOrNull(effectiveTimeout) { executor.execute(toScriptDefinition(plan)) }
                        token.throwIfCancelled()
                        if (execResult == null) {
                            AiTaskResult.failed(taskId = jobId, error = "Тайм-аут исполнения плана")
                        } else {
                            val toolResults = execResult.toolResults
                            val allSuccess = toolResults.all { it.success }
                            when {
                                execResult.status == com.minis.aiautomationhub.script.ScriptStatus.COMPLETED && allSuccess -> {
                                    AiTaskResult.completedWithTools(
                                        taskId = jobId,
                                        toolResults = toolResults,
                                        executionResult = execResult
                                    )
                                }
                                execResult.status == com.minis.aiautomationhub.script.ScriptStatus.CANCELLED -> {
                                    AiTaskResult.cancelled(taskId = jobId)
                                }
                                else -> {
                                    AiTaskResult(
                                AiTaskStatus.Failed, jobId,
                                error = "План выполнен с ошибками: ${execResult.error ?: "неизвестная ошибка"}",
                                executionResult = execResult
                            )
                                }
                            }
                        }
                    }
                }
            }
            else -> {
                AiTaskResult.failed(taskId = jobId, error = "Неизвестный результат провайдера")
            }
        }
    }

    suspend fun chat(task: AiTask): AiTaskResult {
        val chatResult = withTimeoutOrNull(task.timeoutMs.coerceAtMost(limits.timeoutMs)) { provider.chat(task) }
        if (chatResult == null) {
            return AiTaskResult.failed(taskId = jobId, error = "Тайм-аут чат-ответа")
        }
        return when (val result = chatResult) {
            is AiChatResult.Success -> {
                if (result.text.isBlank()) {
                    AiTaskResult.failed(taskId = jobId, error = "Получен пустой ответ от AI-провайдера")
                } else {
                    AiTaskResult.completed(taskId = jobId, finalAnswer = result.text)
                }
            }
            is AiChatResult.Error -> AiTaskResult.failed(
                taskId = jobId,
                error = "Ошибка провайдера ${result.provider ?: "неизвестен"}: ${result.message}"
            )
            else -> AiTaskResult.failed(taskId = jobId, error = "Неизвестный ответ")
        }
    }

    private suspend fun chatFallback(task: AiTask, error: AiPlanResult.Error): AiTaskResult {
        val chat = chat(task)
        return when (chat.status) {
            AiTaskStatus.Completed -> chat.copy(error = null)
            else -> AiTaskResult.failed(
                taskId = jobId,
                error = "Не удалось сгенерировать план: ${error.message}. Чат-ответ также недоступен."
            )
        }
    }

    private fun toScriptDefinition(plan: AiPlan): ScriptDefinition =
        com.minis.aiautomationhub.script.ScriptDefinition(
            id = plan.id,
            name = plan.name,
            version = 1,
            steps = plan.steps,
            status = com.minis.aiautomationhub.script.ScriptStatus.QUEUED
        )

    private object DefaultCancellationToken : CancellationToken {
        override val isCancelled: Boolean get() = false
        override fun throwIfCancelled() {}
    }
}

typealias AiExecutionResult = ExecutionResult
