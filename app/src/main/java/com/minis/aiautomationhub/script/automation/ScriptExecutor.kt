package com.minis.aiautomationhub.script.automation

import com.minis.aiautomationhub.script.ExecutionResult
import com.minis.aiautomationhub.script.ScriptDefinition
import com.minis.aiautomationhub.script.UserConfirmationHandler

/**
 * Интерфейс исполнителя сценариев.
 *
 * Реализуется [ScriptRunner] (продукционный, с Android Context) и
 * тестовыми двойками (JVM, без Android). AutomationEngine зависит от
 * этого интерфейса, а не от конкретного ScriptRunner, что позволяет
 * тестировать движок автоматизаций в офлайн-JVM окружении.
 */
interface ScriptExecutor {

    /**
     * Выполнить сценарий (или восстановить из чекпоинта).
     */
    suspend fun run(
        script: ScriptDefinition,
        resume: Boolean = false,
        confirmationHandler: UserConfirmationHandler? = null
    ): ExecutionResult

    /** Проверить, выполняется ли сценарий прямо сейчас. */
    fun isRunning(scriptId: String): Boolean

    /** Отменить выполнение сценария. */
    fun cancel(scriptId: String)

    /** Подтвердить ожидающее действие и возобновить сценарий. */
    suspend fun approvePending(script: ScriptDefinition): ExecutionResult

    /** Отклонить ожидающее действие. */
    fun rejectPending(script: ScriptDefinition): Boolean
}
