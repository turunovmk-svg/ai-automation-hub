package com.minis.aiautomationhub.script

import android.content.Context
import com.minis.aiautomationhub.backend.SecurePreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Запуск сценария с записью результата в историю, защитой от дублей,
 * отменой и checkpoint/resume.
 */
class ScriptRunner(private val context: Context) {

    companion object {
        private val running = ConcurrentHashMap<String, AtomicBoolean>()
    }

    // Checkpoints include workflow variables, which may contain secret-derived values.
    // Store them in the same Keystore-backed encrypted preferences as auth credentials.
    private val prefs = SecurePreferences.getInstance(context)
    private val gson = ModelGson.gson

    init {
        migrateLegacyCheckpoints(context.applicationContext)
    }

    /**
     * Migrate old plaintext checkpoints into encrypted storage before they can be resumed.
     * Remove each legacy entry only after an encrypted copy is durably committed.
     */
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

    /** Проверить, выполняется ли сценарий прямо сейчас. */
    fun isRunning(scriptId: String): Boolean = running.containsKey(scriptId)

    /** Отменить выполнение сценария. */
    fun cancel(scriptId: String) {
        running[scriptId]?.set(true)
    }

    /**
     * Выполнить сценарий (или восстановить из чекпоинта).
     *
     * @param resume true — восстановить с последнего чекпоинта, если есть
     * @param confirmationHandler обработчик подтверждений (null в фоне)
     */
    suspend fun run(
        script: ScriptDefinition,
        resume: Boolean = false,
        confirmationHandler: UserConfirmationHandler? = null
    ): ExecutionResult = withContext(Dispatchers.IO) {
        // Validate at the execution boundary too: imports, schedules and background workers
        // must not bypass the editor's validation gate.
        val validationIssues = runCatching { ScriptGraphValidator.validate(script) }.getOrNull()
        val validationErrors = validationIssues?.filter { it.severity == Severity.ERROR }.orEmpty()
        if (validationIssues == null || validationErrors.isNotEmpty()) {
            val errorCount = validationIssues?.let { validationErrors.size } ?: 1
            val invalid = ExecutionResult(
                status = ScriptStatus.FAILED,
                log = listOf("Сценарий не прошёл проверку: $errorCount критических ошибок"),
                durationMs = 0,
                error = "VALIDATION_FAILED"
            )
            recordExecution(script, invalid)
            return@withContext invalid
        }

        // Защита от дублирующего исполнения
        // Any existing entry means another invocation owns this script ID.
        // Checking only the existing flag allowed two callers to run concurrently
        // while the first invocation had not yet requested cancellation.
        if (running.putIfAbsent(script.id, AtomicBoolean(false)) != null) {
            return@withContext ExecutionResult(
                status = ScriptStatus.FAILED,
                log = listOf("Сценарий уже выполняется"),
                durationMs = 0,
                error = "ALREADY_RUNNING"
            )
        }
        val cancelFlag = running[script.id]!!

        try {
            val host = AndroidScriptHost(context)
            val maxHttpTimeoutMs = context
                .getSharedPreferences("ai_automation_hub_settings", Context.MODE_PRIVATE)
                .getInt("step_timeout_sec", 15)
                .coerceIn(15, 60) * 1_000L
            val fingerprint = workflowFingerprint(script)
            val engine = ScriptEngine(
                host = host,
                confirmationHandler = confirmationHandler,
                isCancelled = { cancelFlag.get() },
                checkpointStateListener = { index, vars, completed, secretDerived, resumeSafe ->
                    saveCheckpoint(script.id, fingerprint, index, vars, completed, secretDerived, resumeSafe)
                },
                maxHttpTimeoutMs = maxHttpTimeoutMs
            )

            val checkpoint = if (resume) loadCheckpoint(script) else null
            if (resume && checkpoint == null) {
                return@withContext recordExecution(
                    script,
                    ExecutionResult(
                        status = ScriptStatus.FAILED,
                        log = listOf("Нет корректной безопасной контрольной точки; автоматический запуск с начала запрещён"),
                        durationMs = 0,
                        error = "RESUME_CHECKPOINT_MISSING_OR_INVALID"
                    )
                )
            }
            // Чекпоинт НЕ удаляем заранее: если возобновлённый запуск упадёт,
            // он должен остаться для следующего resume.
            val result = engine.execute(script, resumeFrom = checkpoint)

            // A completed run is not safely finalized until checkpoint cleanup succeeds.
            if (result.status == ScriptStatus.COMPLETED) {
                try {
                    clearCheckpoint(script.id)
                } catch (_: Exception) {
                    return@withContext recordExecution(
                        script,
                        result.copy(
                            status = ScriptStatus.FAILED,
                            error = "CHECKPOINT_CLEANUP_FAILED",
                            log = result.log + "Не удалось надёжно очистить контрольную точку; автоматическое восстановление остановлено"
                        )
                    )
                }
            }

            return@withContext recordExecution(script, result)
        } finally {
            running.remove(script.id)
        }
    }

    /** Сохранить запись в историю и durably persist any pending user approval. */
    private fun recordExecution(script: ScriptDefinition, result: ExecutionResult): ExecutionResult {
        val repository = ScriptRepository.getInstance(context)
        val now = System.currentTimeMillis()
        var persistedResult = result
        // A WAITING_CONFIRMATION result is valid only if the matching pending action was
        // synchronously saved. Never report an actionable pause that the UI cannot recover.
        if (result.status == ScriptStatus.WAITING_CONFIRMATION) {
            val pendingSaved = repository.savePendingConfirmation(
                PendingConfirmation(
                    id = UUID.randomUUID().toString(),
                    scriptId = script.id,
                    prompt = result.error ?: "Подтвердите действие",
                    createdAt = formatTimestamp(now),
                    confirmed = null,
                    stepId = result.confirmationStepId
                )
            )
            if (!pendingSaved) {
                persistedResult = result.copy(
                    status = ScriptStatus.FAILED,
                    error = "PENDING_CONFIRMATION_PERSISTENCE_FAILED",
                    log = result.log + "Не удалось надёжно сохранить ожидающее подтверждение; действие не считается ожидающим одобрения"
                )
            }
        }
        persistedResult = persistedResult.copy(log = ExecutionLogPolicy.boundLines(persistedResult.log))
        repository.saveExecutionRecord(
            ExecutionRecord(
                id = UUID.randomUUID().toString(),
                scriptId = script.id,
                scriptName = ExecutionLogPolicy.redactSensitiveText(script.name)
                    .take(ExecutionLogPolicy.MAX_SCRIPT_NAME_CHARS),
                status = persistedResult.status,
                startedAt = formatTimestamp(now - persistedResult.durationMs),
                finishedAt = formatTimestamp(now),
                durationMs = persistedResult.durationMs,
                log = persistedResult.log
            )
        )
        return persistedResult
    }

    /**
     * Подтвердить ожидающее действие и возобновить сценарий.
     * Подтверждение идемпотентно: повторный approve отклоняется, если
     * подтверждение уже решено (confirmed != null).
     *
     * @return реальный результат возобновлённого выполнения (не фиктивный COMPLETED).
     */
    suspend fun approvePending(script: ScriptDefinition): ExecutionResult {
        val repository = ScriptRepository.getInstance(context)
        val pending = repository.listPendingConfirmations()
            .firstOrNull { it.scriptId == script.id && it.confirmed == null }
            ?: return ExecutionResult(
                status = ScriptStatus.FAILED,
                log = listOf("Нет ожидающего подтверждения"),
                durationMs = 0,
                error = "NO_PENDING_CONFIRMATION"
            )
        // Не удаляем подтверждение до попытки возобновления: если сценарий уже
        // выполняется, run() вернёт ALREADY_RUNNING и пользователь не должен
        // потерять своё ожидающее подтверждение.
        // Old pending records without a step ID cannot be safely matched to a specific
        // action. Fail closed instead of potentially approving unrelated operations.
        val approvedStepId = pending.stepId ?: return ExecutionResult(
            status = ScriptStatus.FAILED,
            log = listOf("Ожидающее подтверждение не связано с конкретным шагом; отклоните его и запустите сценарий заново"),
            durationMs = 0,
            error = "PENDING_CONFIRMATION_STEP_UNKNOWN"
        )
        // Approval must resume from the exact saved execution state. Falling back to
        // a fresh run could repeat earlier side effects before reaching the approved step.
        if (loadCheckpoint(script) == null) {
            return ExecutionResult(
                status = ScriptStatus.FAILED,
                log = listOf("Нет корректной контрольной точки для безопасного продолжения; подтверждение сохранено без выполнения"),
                durationMs = 0,
                error = "RESUME_CHECKPOINT_MISSING_OR_INVALID"
            )
        }
        // Consume this one-time approval durably before resuming. Deleting it only
        // after execution leaves a replay window if persistence fails after side effects.
        if (!repository.deletePendingConfirmation(pending.id)) {
            return ExecutionResult(
                status = ScriptStatus.FAILED,
                log = listOf("Не удалось надёжно использовать одноразовое подтверждение; действие не запускалось"),
                durationMs = 0,
                error = "PENDING_CONFIRMATION_CONSUME_FAILED"
            )
        }
        val result = run(
            script,
            resume = true,
            confirmationHandler = { stepId, prompt ->
                if (stepId == approvedStepId) true
                else throw ConfirmationRequiredException(prompt, stepId)
            }
        )
        if (result.error in setOf("ALREADY_RUNNING", "RESUME_CHECKPOINT_MISSING_OR_INVALID") &&
            !repository.savePendingConfirmation(pending)
        ) {
            return result.copy(
                status = ScriptStatus.FAILED,
                error = "PENDING_CONFIRMATION_RESTORE_FAILED",
                log = result.log + "Не удалось восстановить подтверждение после безопасного отказа; автоматическое действие не запускалось"
            )
        }
        return result
    }

    /** Отклонить ожидающее действие: сценарий завершается как CANCELLED. */
    fun rejectPending(script: ScriptDefinition): Boolean {
        val repository = ScriptRepository.getInstance(context)
        val pending = repository.listPendingConfirmations()
            .firstOrNull { it.scriptId == script.id && it.confirmed == null }
            ?: return false
        // Keep both the pending record and checkpoint if the rejection cannot be
        // durably recorded; otherwise a stale approval could survive a reported cancel.
        if (!repository.deletePendingConfirmation(pending.id)) return false
        try {
            clearCheckpoint(script.id)
        } catch (_: Exception) {
            // Restore the pending item if checkpoint invalidation did not complete.
            repository.savePendingConfirmation(pending)
            return false
        }
        recordExecution(
            script,
            ExecutionResult(
                status = ScriptStatus.CANCELLED,
                log = listOf("Отклонено пользователем: ${pending.prompt}"),
                durationMs = 0
            )
        )
        return true
    }

    // --- Checkpoints (SharedPreferences + Gson) ---

    private fun saveCheckpoint(
        scriptId: String,
        fingerprint: String,
        stepIndex: Int,
        variables: Map<String, ScriptValue>,
        completed: Set<String>,
        secretDerivedVariables: Set<String>,
        resumeSafe: Boolean
    ) {
        val checkpoint = ExecutionCheckpoint(
            scriptId = scriptId,
            stepIndex = stepIndex,
            variables = variables,
            completedStepIds = completed,
            secretDerivedVariables = secretDerivedVariables,
            workflowFingerprint = fingerprint,
            resumeSafe = resumeSafe
        )
        val invalidKey = "cp_invalid_$scriptId"
        // The pre-step snapshot is written with resumeSafe=false before any side effect.
        // If this write fails, the step is not entered and the prior safe snapshot still
        // points before this step. If a post-step write fails, the previous snapshot remains
        // unsafe, so it cannot be replayed. Clear a prior invalidation marker only after the
        // replacement is durable.
        if (!prefs.putStringSync("cp_$scriptId", gson.toJson(checkpoint))) {
            throw IllegalStateException("CHECKPOINT_PERSISTENCE_FAILED")
        }
        if (!prefs.removeSync(invalidKey)) {
            throw IllegalStateException("CHECKPOINT_PERSISTENCE_FAILED")
        }
    }

    private fun loadCheckpoint(script: ScriptDefinition): ExecutionCheckpoint? {
        // A failed/interrupted replacement must never fall back to an older checkpoint.
        if (prefs.getString("cp_invalid_${script.id}", null) != null) return null
        val json = prefs.getString("cp_${script.id}", null) ?: return null
        return try {
            val checkpoint = gson.fromJson(json, ExecutionCheckpoint::class.java) ?: return null
            // A checkpoint must describe this exact workflow and a state safe to resume.
            if (checkpoint.scriptId != script.id ||
                checkpoint.workflowFingerprint != workflowFingerprint(script) ||
                !checkpoint.resumeSafe ||
                checkpoint.stepIndex !in script.steps.indices ||
                checkpoint.variables == null ||
                checkpoint.completedStepIds == null ||
                checkpoint.secretDerivedVariables == null ||
                !hasUniqueStepIds(script.steps) ||
                !hasConsistentTopLevelProgress(script.steps, checkpoint.stepIndex, checkpoint.completedStepIds) ||
                checkpoint.variables.keys.any { it.isBlank() } ||
                !checkpoint.variables.keys.containsAll(checkpoint.secretDerivedVariables) ||
                !collectKnownStepIds(script.steps).containsAll(checkpoint.completedStepIds)
            ) return null
            checkpoint
        } catch (_: Exception) {
            null
        }
    }

    /** Collect valid IDs recursively so corrupt checkpoints cannot skip real steps. */
    private fun collectKnownStepIds(steps: List<ScriptStep>): Set<String> {
        val ids = linkedSetOf<String>()
        fun visit(items: List<ScriptStep>) {
            for (step in items) {
                ids += step.id
                when (step) {
                    is ScriptStep.Condition -> {
                        visit(step.onTrue)
                        visit(step.onFalse)
                    }
                    is ScriptStep.Foreach -> visit(step.body)
                    is ScriptStep.Loop -> visit(step.body)
                    is ScriptStep.UserConfirmation -> {
                        visit(step.onConfirm)
                        visit(step.onCancel)
                    }
                    else -> Unit
                }
            }
        }
        visit(steps)
        return ids
    }

    fun clearCheckpoint(scriptId: String) {
        val invalidKey = "cp_invalid_$scriptId"
        if (!prefs.putStringSync(invalidKey, "1")) {
            throw IllegalStateException("CHECKPOINT_PERSISTENCE_FAILED")
        }
        if (!prefs.removeSync("cp_$scriptId")) {
            throw IllegalStateException("CHECKPOINT_PERSISTENCE_FAILED")
        }
        if (!prefs.removeSync(invalidKey)) {
            throw IllegalStateException("CHECKPOINT_PERSISTENCE_FAILED")
        }
    }

    fun hasCheckpoint(scriptId: String): Boolean {
        if (prefs.getString("cp_invalid_$scriptId", null) != null) return false
        val json = prefs.getString("cp_$scriptId", null) ?: return false
        return runCatching {
            val checkpoint = gson.fromJson(json, ExecutionCheckpoint::class.java) ?: return@runCatching false
            checkpoint.scriptId == scriptId &&
                checkpoint.workflowFingerprint.isNotBlank() &&
                checkpoint.resumeSafe &&
                checkpoint.stepIndex >= 0 &&
                checkpoint.variables != null &&
                checkpoint.completedStepIds != null &&
                checkpoint.secretDerivedVariables != null &&
                checkpoint.variables.keys.none { it.isBlank() } &&
                checkpoint.variables.keys.containsAll(checkpoint.secretDerivedVariables)
        }.getOrDefault(false)
    }

    private fun formatTimestamp(epochMs: Long): String {
        val format = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", java.util.Locale.US)
        return format.format(java.util.Date(epochMs))
    }
}