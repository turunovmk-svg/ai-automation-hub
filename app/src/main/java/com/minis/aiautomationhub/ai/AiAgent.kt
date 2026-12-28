package com.minis.aiautomationhub.ai

import com.minis.aiautomationhub.script.ExecutionResult
import com.minis.aiautomationhub.script.ScriptDefinition
import com.minis.aiautomationhub.script.ScriptStatus
import com.minis.aiautomationhub.script.ScriptStep
import kotlinx.coroutines.withTimeoutOrNull
import java.util.UUID

interface ScriptExecutor {
    suspend fun execute(plan: ScriptDefinition): ExecutionResult
}

interface CancellationToken {
    val isCancelled: Boolean
    fun throwIfCancelled()
}

data class AiResourceLimits(
    val maxSteps: Int = 50,
    val timeoutMs: Long = 30000
)

data class AiTask(
    val id: String,
    val maxSteps: Int = 50,
    val timeoutMs: Long = 30000,
    val status: AiTaskStatus = AiTaskStatus.Active
)

enum class AiTaskStatus {
    Active, Completed, Failed, Cancelled
}

data class AiTaskResult(
    val status: AiTaskStatus,
    val taskId: String,
    val finalAnswer: String? = null,
    val error: String? = null,
    val toolResults: List<ExecutionResult>? = null,
    val executionResult: ExecutionResult? = null
)

data class AiTaskResult(
    val status: AiTaskStatus,
    val taskId: String,
    val finalAnswer: String? = null,
    val error: String? = null,
    val toolResults: List<ExecutionResult>? = null,
    val executionResult: ExecutionResult? = null
)

data class AiChatResult(
    val status: AiTaskStatus,
    val text: String? = null,
    val provider: String? = null,
    val message: String? = null
)

data class AiPlan(
    val id: String,
    val name: String,
    val steps: List<ScriptStep>
)

data class AiPlanResult(
    val status: AiTaskStatus,
    val plan: AiPlan? = null,
    val error: AiPlanResult.Error? = null
)

extension fun AiTaskResult.copy(
    status: AiTaskStatus = status,
    taskId: String = taskId,
    finalAnswer: String? = finalAnswer,
    error: String? = error,
    toolResults: List<ExecutionResult>? = toolResults,
    executionResult: ExecutionResult? = executionResult
): AiTaskResult =
    AiTaskResult(
        status = status,
        taskId = taskId,
        finalAnswer = finalAnswer,
        error = error,
        toolResults = toolResults,
        executionResult = executionResult
    )

data class ExecutionResult(
    val status: ScriptStatus,
    val error: String? = null,
    val toolResults: List<ExecutionResult>? = null
)

enum class ScriptStatus {
    COMPLETED, CANCELLED, FAILED, QUEUED, RUNNING
}

sealed class ScriptStep {
    data class HttpRequest(
        val method: String,
        val url: String,
        val headers: Map<String, String>? = null,
        val body: String? = null
    ) : ScriptStep()
    data class LaunchApp(
        val packageName: String
    ) : ScriptStep()
    data class AndroidAppAction(
        val operation: String,
        val targetPackage: String,
        val targetText: String? = null
    ) : ScriptStep()
    data class XPublishText(
        val text: String
    ) : ScriptStep()
    data class Delay(
        val ms: Long
    ) : ScriptStep()
    data class Log(
        val message: String
    ) : ScriptStep()
}

object AiToolRegistry {

    private val tools = mutableMapOf<String, AiTool>()

    init {
        register(
            AiTool(
                name = "http.request",
                description = "Выполняет HTTP-запрос (GET/POST/PUT/DELETE) к указанному URL.",
                inputSchema = mapOf(
                    "type" to "object",
                    "properties" to mapOf(
                        "method" to mapOf("type" to "string"),
                        "url" to mapOf("type" to "string"),
                        "headers" to mapOf("type" to "object"),
                        "body" to mapOf("type" to "string")
                    ),
                    "required" to listOf("method", "url")
                ),
                requiresConfirmation = false,
                isDangerous = false
            )
        )
        register(
            AiTool(
                name = "launch.app",
                description = "Запускает приложение на устройстве по имени пакета.",
                inputSchema = mapOf(
                    "type" to "object",
                    "properties" to mapOf(
                        "packageName" to mapOf("type" to "string")
                    ),
                    "required" to listOf("packageName")
                ),
                requiresConfirmation = true,
                isDangerous = false
            )
        )
        register(
            AiTool(
                name = "android.action",
                description = "Выполняет действие в Android-приложении через сервис доступности.",
                inputSchema = mapOf(
                    "type" to "object",
                    "properties" to mapOf(
                        "operation" to mapOf("type" to "string"),
                        "targetPackage" to mapOf("type" to "string"),
                        "targetText" to mapOf("type" to "string")
                    ),
                    "required" to listOf("operation", "targetPackage")
                ),
                requiresConfirmation = true,
                isDangerous = true
            )
        )
        register(
            AiTool(
                name = "x.publish",
                description = "Публикует текст в X (Twitter). Максимум 280 символов.",
                inputSchema = mapOf(
                    "type" to "object",
                    "properties" to mapOf(
                        "text" to mapOf("type" to "string")
                    ),
                    "required" to listOf("text")
                ),
                requiresConfirmation = true,
                isDangerous = false
            )
        )
        register(
            AiTool(
                name = "delay",
                description = "Ожидает указанное количество миллисекунд.",
                inputSchema = mapOf(
                    "type" to "object",
                    "properties" to mapOf(
                        "ms" to mapOf("type" to "number")
                    ),
                    "required" to listOf("ms")
                ),
                requiresConfirmation = false,
                isDangerous = false
            )
        )
        register(
            AiTool(
                name = "log",
                description = "Записывает сообщение в лог выполнения сценария.",
                inputSchema = mapOf(
                    "type" to "object",
                    "properties" to mapOf(
                        "message" to mapOf("type" to "string")
                    ),
                    "required" to listOf("message")
                ),
                requiresConfirmation = false,
                isDangerous = false
            )
        )
    }

    fun register(tool: AiTool) {
        tools[tool.name] = tool
    }

    fun unregister(name: String) {
        tools.remove(name)
    }

    fun get(name: String): AiTool? = tools[name]

    fun all(): List<AiTool> = tools.values.toList()

    fun names(): Set<String> = tools.keys

    fun descriptionForPrompt(): String {
        return all().joinToString("\n") { tool ->
            val confirm = if (tool.requiresConfirmation) " (требует подтверждения)" else ""
            val danger = if (tool.isDangerous) " [опасное]" else ""
            "- ${tool.name}: ${tool.description}${confirm}${danger}"
        }
    }

    fun toolForStep(step: ScriptStep): AiTool? {
        return when (step) {
            is ScriptStep.HttpRequest -> get("http.request")
            is ScriptStep.LaunchApp -> get("launch.app")
            is ScriptStep.AndroidAppAction -> get("android.action")
            is ScriptStep.XPublishText -> get("x.publish")
            is ScriptStep.Delay -> get("delay")
            is ScriptStep.Log -> get("log")
            else -> null
        }
    }
}

data class AiTool(
    val name: String,
    val description: String,
    val inputSchema: Map<String, Any>,
    val requiresConfirmation: Boolean,
    val isDangerous: Boolean
)

class AiAgent(
    private val provider: AiProvider,
    private val executor: ScriptExecutor?,
    private val limits: AiResourceLimits = AiResourceLimits(),
    private val cancellationToken: CancellationToken = object : CancellationToken {
        override val isCancelled: Boolean get() = false
        override fun throwIfCancelled() {}
    }
) {

    private val jobId = UUID.randomUUID().toString().take(8)

    suspend fun run(task: AiTask): AiTaskResult {
        val start = System.currentTimeMillis()
        cancellationToken.throwIfCancelled()
        val effectiveMaxSteps = task.maxSteps.coerceAtMost(limits.maxSteps)
        val effectiveTimeout = task.timeoutMs.coerceAtMost(limits.timeoutMs)
        val planResult = withTimeoutOrNull(effectiveTimeout) { provider.generatePlan(task) }
        if (planResult == null) {
            return AiTaskResult(
                status = AiTaskStatus.Failed,
                taskId = jobId,
                error = "Тайм-аут генерации плана"
            )
        }
        return when (val result = planResult) {
            is AiPlanResult.Error -> chatFallback(task, result)
            is AiPlanResult.Success -> {
                val plan = result.plan
                if (plan.steps.isEmpty()) {
                    AiTaskResult(
                        status = AiTaskStatus.Completed,
                        taskId = jobId,
                        finalAnswer = "План создан без действий."
                    )
                } else if (plan.steps.size > effectiveMaxSteps) {
                    AiTaskResult(
                        status = AiTaskStatus.Failed,
                        taskId = jobId,
                        error = "План содержит ${plan.steps.size} шагов, превышает лимит $effectiveMaxSteps"
                    )
                } else {
                    cancellationToken.throwIfCancelled()
                    if (executor == null) {
                        AiTaskResult(
                            status = AiTaskStatus.Failed,
                            taskId = jobId,
                            error = "Исполнитель не настроен. План ${plan.id} создан, но не выполнен."
                        )
                    } else {
                        val execResult = withTimeoutOrNull(effectiveTimeout) { executor.execute(toScriptDefinition(plan)) }
                        cancellationToken.throwIfCancelled()
                        if (execResult == null) {
                            AiTaskResult(
                                status = AiTaskStatus.Failed,
                                taskId = jobId,
                                error = "Тайм-аут исполнения плана"
                            )
                        } else {
                            val toolResults = execResult.toolResults
                            val allSuccess = toolResults.all { it.status == ScriptStatus.COMPLETED }
                            when {
                                execResult.status == ScriptStatus.COMPLETED && allSuccess -> {
                                    AiTaskResult(
                                        status = AiTaskStatus.Completed,
                                        taskId = jobId,
                                        toolResults = toolResults,
                                        executionResult = execResult
                                    )
                                }
                                execResult.status == ScriptStatus.CANCELLED -> {
                                    AiTaskResult(
                                        status = AiTaskStatus.Cancelled,
                                        taskId = jobId
                                    )
                                }
                                else -> {
                                    AiTaskResult(
                                        status = AiTaskStatus.Failed,
                                        taskId = jobId,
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
                AiTaskResult(
                    status = AiTaskStatus.Failed,
                    taskId = jobId,
                    error = "Неизвестный результат провайдера"
                )
            }
        }
    }

    suspend fun chat(task: AiTask): AiTaskResult {
        val chatResult = withTimeoutOrNull(task.timeoutMs.coerceAtMost(limits.timeoutMs)) { provider.chat(task) }
        if (chatResult == null) {
            return AiTaskResult(
                status = AiTaskStatus.Failed,
                taskId = jobId,
                error = "Тайм-аут чат-ответа"
            )
        }
        return when (val result = chatResult) {
            is AiChatResult.Success -> AiTaskResult(
                status = AiTaskStatus.Completed,
                taskId = jobId,
                finalAnswer = result.text
            )
            is AiChatResult.Error -> AiTaskResult(
                status = AiTaskStatus.Failed,
                taskId = jobId,
                error = "Ошибка провайдера ${result.provider ?: "неизвестен"}: ${result.message}"
            )
            else -> AiTaskResult(
                status = AiTaskStatus.Failed,
                taskId = jobId,
                error = "Неизвестный ответ"
            )
        }
    }

    private suspend fun chatFallback(task: AiTask, error: AiPlanResult.Error): AiTaskResult {
        val chat = chat(task)
        return when (chat.status) {
            AiTaskStatus.Completed -> AiTaskResult(
                status = AiTaskStatus.Completed,
                taskId = jobId,
                error = null
            )
            else -> AiTaskResult(
                status = AiTaskStatus.Failed,
                taskId = jobId,
                error = "Не удалось сгенерировать план: ${error.message}. Чат-ответ также недоступен."
            )
        }
    }

    private fun toScriptDefinition(plan: AiPlan): ScriptDefinition =
        ScriptDefinition(
            id = plan.id,
            name = plan.name,
            version = 1,
            steps = plan.steps,
            status = ScriptStatus.QUEUED
        )
}
