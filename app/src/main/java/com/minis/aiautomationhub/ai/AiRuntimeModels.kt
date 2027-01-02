package com.minis.aiautomationhub.ai

import com.minis.aiautomationhub.script.ScriptStep
import com.minis.aiautomationhub.script.ToolResult
import kotlinx.coroutines.CancellationException

/**
 * Сообщение в контексте диалога AI-агента.
 *
 * Историю диалога передаёт UI; отсюда она уходит в провайдера вместе с
 * системной инструкцией. Сообщения содержат только пользовательский текст —
 * секреты и технические URL не попадают в контекст диалога.
 */
data class AiMessage(
    val role: AiRole,
    val text: String,
    val timestampMs: Long = System.currentTimeMillis()
)

enum class AiRole {
    System, User, Assistant, Tool
}

/**
 * Задача, которую ставит пользователь (или автоматизация) перед AI-агентом.
 *
 * [description] — свободное текстовое описание задачи.
 * [allowedTools] — имена инструментов, доступных для этой задачи (пусто = все из [AiToolRegistry]).
 * [context] — предыдущие сообщения диалога (история).
 * [systemInstruction] — системная инструкция (режим работы агента).
 * [maxSteps] — максимальное число шагов плана (защита от зацикливания).
 * [timeoutMs] — тайм-аут whole task.
 */
data class AiTask(
    val description: String,
    val allowedTools: Set<String> = emptySet(),
    val context: List<AiMessage> = emptyList(),
    val systemInstruction: String? = null,
    val maxSteps: Int = 50,
    val timeoutMs: Long = 120_000
)

/**
 * Статус выполнения задачи AI-агентом.
 */
enum class AiTaskStatus {
    Pending, Planned, Running, Completed, Failed, Cancelled
}

/**
 * Результат задачи, выполненной AI-агентом.
 *
 * [status] — финальный статус. [finalAnswer] — текстовый ответ, если агент
 * ответил без инструментов (чат-режим). [toolResults] — результаты вызовов
 * инструментов (шагов сценария). [executionResult] — исходный результат
 * исполнения плана из [ScriptRunner].
 * [error] — сообщение об ошибке, если задача не удалась.
 */
data class AiTaskResult(
    val status: AiTaskStatus,
    val taskId: String,
    val finalAnswer: String? = null,
    val toolResults: List<ToolResult> = emptyList(),
    val executionResult: com.minis.aiautomationhub.script.ExecutionResult? = null,
    val error: String? = null,
    val durationMs: Long = 0,
    val cancelled: Boolean = false
) {
    companion object {
        fun completed(taskId: String, finalAnswer: String): AiTaskResult =
            AiTaskResult(AiTaskStatus.Completed, taskId, finalAnswer = finalAnswer)

        fun completedWithTools(
            taskId: String,
            toolResults: List<ToolResult>,
            executionResult: com.minis.aiautomationhub.script.ExecutionResult
        ): AiTaskResult =
            AiTaskResult(
                AiTaskStatus.Completed, taskId,
                toolResults = toolResults,
                executionResult = executionResult
            )

        fun failed(taskId: String, error: String): AiTaskResult =
            AiTaskResult(AiTaskStatus.Failed, taskId, error = error)

        fun cancelled(taskId: String): AiTaskResult =
            AiTaskResult(AiTaskStatus.Cancelled, taskId, cancelled = true)
    }
}

/**
 * Описание инструмента, доступного агенту.
 *
 * Провайдер видит список [AiTool] и решает, использовать ли их.
 * Описание должно быть кратким и не содержать секретов.
 */
data class AiTool(
    val name: String,
    val description: String,
    val inputSchema: Map<String, Any>? = null,
    val requiresConfirmation: Boolean = false,
    val isDangerous: Boolean = false
)

/**
 * Единый интерфейс AI-провайдера.
 *
 * Реализация должна быть заменяемой (HttpAiProvider / NoAiProvider).
 * Метод generatePlan переводит задачу в сценарий [ScriptDefinition].
 * Метод chat отвечает текстом без создания плана (Agent понимает, когда
 * достаточно ответить без инструментов).
 */
interface AiProvider {
    /**
     * Генерирует план (сценарий) по описанию задачи.
     * Возвращает [AiPlan] или [AiProviderError]. Никогда не бросает исключений.
     */
    suspend fun generatePlan(task: AiTask): AiPlanResult

    /**
     * Отвечает текстом без создания плана (чат-режим).
     * Используется, когда инструменты не нужны.
     */
    suspend fun chat(task: AiTask): AiChatResult

    /**
     * Название провайдера (для отладки и отображения).
     */
    val name: String
}

/**
 * Результат генерации плана.
 */
sealed class AiPlanResult {
    data class Success(val plan: AiPlan) : AiPlanResult()
    data class Error(val message: String, val provider: String?) : AiPlanResult()
}

/**
 * Результат текстового ответа.
 */
sealed class AiChatResult {
    data class Success(val text: String) : AiChatResult()
    data class Error(val message: String, val provider: String?) : AiChatResult()
}

/**
 * План задачи — совместимая с существующей модель [ScriptDefinition].
 *
 * [id] — уникальный идентификатор плана.
 * [name] — человекочитаемое имя.
 * [steps] — шаги плана ([ScriptStep]).
 * [source] — откуда план пришёл (ai / manual / template).
 */
data class AiPlan(
    val id: String,
    val name: String,
    val steps: List<ScriptStep>,
    val source: AiPlanSource = AiPlanSource.AI_GENERATED,
    val maxStepsUsed: Int = 0
) {
    companion object {
        fun fromScriptDefinition(sd: com.minis.aiautomationhub.script.ScriptDefinition): AiPlan =
            AiPlan(
                id = sd.id,
                name = sd.name,
                steps = sd.steps,
                maxStepsUsed = sd.steps.size
            )
    }
}

enum class AiPlanSource { AI_GENERATED, MANUAL, TEMPLATE }

/**
 * Ошибка AI-провайдера.
 */
class AiProviderError(
    override val message: String,
    val provider: String?,
    override val cause: Throwable? = null
) : Exception(message, cause)

/**
 * Статус шага плана.
 */
enum class AiStepStatus {
    Pending, Running, Completed, Failed, Skipped
}

/**
 * Вызов инструмента в шаге плана.
 */
data class AiToolCall(
    val toolName: String,
    val arguments: Map<String, Any> = emptyMap(),
    val requiresConfirmation: Boolean = false
)

/**
 * Результат вызова инструмента.
 */
typealias AiToolResult = ToolResult

/**
 * Источник подтверждения шага.
 */
enum class AiConfirmationSource { Agent, User }

/**
 * Проверка необходимости подтверждения для шага.
 */
data class AiStepConfirmation(
    val stepId: String,
    val toolName: String,
    val source: AiConfirmationSource,
    val reason: String,
    val autoApprove: Boolean = false
)

/**
 * Ограничения ресурсов для выполнения задачи AI-агентом.
 */
data class AiResourceLimits(
    val maxSteps: Int = 50,
    val maxRetriesPerStep: Int = 3,
    val timeoutMs: Long = 120_000,
    val maxContextTokens: Int = 8_000
)

/**
 * Статус задач в Activity Log (единый для чата и автоматизаций).
 */
enum class AiActivityStatus { Queued, Running, Completed, Failed, Cancelled }

/**
 * Запись активности AI-агента для Activity Log.
 */
data class AiActivityRecord(
    val id: String,
    val taskId: String,
    val status: AiActivityStatus,
    val startedAt: Long,
    val finishedAt: Long? = null,
    val result: AiTaskResult? = null,
    val error: String? = null
)
