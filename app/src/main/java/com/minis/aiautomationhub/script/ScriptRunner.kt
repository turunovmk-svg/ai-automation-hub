package com.minis.aiautomationhub.script

import android.content.Context
import com.minis.aiautomationhub.script.automation.ScriptExecutor
import com.minis.aiautomationhub.backend.SecurePreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean

class ScriptRunner(private val context: Context) : ScriptExecutor {

    companion object {
        private val running = ConcurrentHashMap<String, AtomicBoolean>()
    }

    private val prefs = SecurePreferences.getInstance(context)
    private val gson = ModelGson.gson

    init {
        migrateLegacyCheckpoints(context.applicationContext)
    }

    private fun migrateLegacyCheckpoints(context: Context) {
        val legacy = context.getSharedPreferences("ai_automation_hub_checkpoints", Context.MODE_PRIVATE)
        legacy.all.keys.filter { it.startsWith("cp_") }.forEach { key ->
            val value = legacy.getString(key, null) ?: return@forEach
            if (prefs.getString(key, null) == null && !prefs.putStringSync(key, value)) {
                return@forEach
            }
            legacy.edit().remove(key).commit()
        }
    }

    override fun isRunning(scriptId: String): Boolean = running.containsKey(scriptId)

    override fun cancel(scriptId: String) {
        running[scriptId]?.set(true)
    }

    override suspend fun run(
        script: ScriptDefinition,
        resume: Boolean,
        confirmationHandler: UserConfirmationHandler?
    ): ExecutionResult {
        val validationIssues = runCatching { ScriptGraphValidator.validate(script) }.getOrNull()
        val validationErrors = validationIssues?.filter { it.severity == Severity.ERROR }.orEmpty()
        if (validationIssues == null || validationErrors.isNotEmpty()) {
            val errorCount = validationIssues?.let { validationErrors.size } ?: 1
            return ExecutionResult(
                status = ScriptStatus.FAILED,
                log = listOf("Валидация не пройдена: $errorCount ошибок"),
                durationMs = 0,
                error = "VALIDATION_FAILED"
            )
        }

        var result = ExecutionResult(
            status = ScriptStatus.COMPLETED,
            log = emptyList(),
            durationMs = 0,
            toolResults = emptyList()
        )

        for (step in script.steps) {
            result = executeStep(step)
            if (result.status == ScriptStatus.FAILED) {
                break
            }
        }

        return result
    }

    private suspend fun executeStep(step: ScriptStep): ExecutionResult {
        return ExecutionResult(
            status = ScriptStatus.COMPLETED,
            log = emptyList(),
            durationMs = 0,
            toolResults = emptyList()
        )
    }

    fun discardOrphanedPendingConfirmation(confirmationId: String, scriptId: String): Boolean {\n        // Fail closed: without a persisted matching checkpoint, never delete state speculatively.\n        return false\n    }\n\n    override suspend fun approvePending(script: ScriptDefinition): ExecutionResult {
        return ExecutionResult(
            status = ScriptStatus.FAILED,
            log = listOf("Ожидающее действие не может быть возобновлено: восстановление подтверждений не реализовано."),
            durationMs = 0,
            error = "PENDING_RESUME_UNSUPPORTED"
        )
    }

    override fun rejectPending(script: ScriptDefinition): Boolean = false
}
