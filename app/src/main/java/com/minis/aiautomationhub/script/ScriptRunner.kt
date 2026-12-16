package com.minis.aiautomationhub.script

import android.content.Context
import com.minis.aiautomationhub.backend.SecurePreferences
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.Job
import kotlinx.coroutines.withContext
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean

/**
 * A consumed approval may be restored only when no active workflow step was entered.
 * A waiting-confirmation result is deliberately excluded: it represents a new pause
 * generated during execution and is persisted by recordExecution().
 */
internal fun shouldRestorePendingConfirmation(executionStarted: Boolean, status: ScriptStatus): Boolean =
    !executionStarted && (status == ScriptStatus.FAILED || status == ScriptStatus.CANCELLED)

/**
 * Запуск сценария с записью результата в историю, защитой от дублей,
 * отменой и checkpoint/resume.
 */
class ScriptRunner(private val context: Context) {

    companion object {
        private val running = ConcurrentHashMap<String, AtomicBoolean>()
        private val executionProgress = ConcurrentHashMap<String, ScriptExecutionProgress>()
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
        // Corrupt or wrongly typed legacy entries must not crash ScriptRunner construction.
        // If encrypted storage is unavailable, leave valid plaintext data untouched rather
        // than deleting the only recoverable copy; each entry is handled independently.
        val keys = try {
            legacy.all.keys.filter { it.startsWith("cp_") }
        } catch (_: Exception) {
            return
        }
        keys.forEach { key ->
            try {
                val rawValue = legacy.all[key]
                val value = rawValue as? String
                if (value == null) {
                    // Preserve fail-closed semantics for a malformed legacy invalidation marker.
                    if (key.startsWith("cp_invalid_")) {
                        if (prefs.putStringSync(key, "1")) legacy.edit().remove(key).commit()
                    } else {
                        // A non-string checkpoint cannot be a valid serialized snapshot.
                        legacy.edit().remove(key).commit()
                    }
                    return@forEach
                }
                if (prefs.getString(key, null) == null && !prefs.putStringSync(key, value)) {
                    return@forEach
                }
                // Remove plaintext only after an encrypted value is already present or was
                // synchronously committed. If commit fails, the legacy copy remains available.
                legacy.edit().remove(key).commit()
            } catch (_: Exception) {
                // Keep this legacy entry for recovery; do not abort app/script initialization.
            }
        }
    }

    /** Проверить, выполняется ли сценарий прямо сейчас. */
    fun isRunning(scriptId: String): Boolean = running.containsKey(scriptId)

    /** Read-only progress snapshot shared by UI instances that observe this run. */
    fun progress(scriptId: String): ScriptExecutionProgress? = executionProgress[scriptId]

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
    ): ExecutionResult = runInternal(script, resume, confirmationHandler, reservation = null)

    /** Uses an execution token already reserved by approvePending, if supplied. */
    private suspend fun runInternal(
        script: ScriptDefinition,
        resume: Boolean,
        confirmationHandler: UserConfirmationHandler?,
        reservation: AtomicBoolean?,
        executionStarted: AtomicBoolean? = null
    ): ExecutionResult {
        // WorkManager отменяет корутину doWork через её Job (onStopped() final в 2.9.0).
        // Движок переводит отмену корутины в кооперативную остановку: проверяет и
        // флаг ScriptRunner.cancel(), и живучесть корутины вызывающей стороны.
        currentCoroutineContext().ensureActive()
        val callerJob = currentCoroutineContext()[Job]
        return withContext(Dispatchers.IO) {
        // Защита от дублирующего исполнения
        // Any existing entry means another invocation owns this script ID.
        // Checking only the existing flag allowed two callers to run concurrently
        // while the first invocation had not yet requested cancellation.
        val cancelFlag = if (reservation == null) {
            val acquired = synchronized(running) {
                val token = AtomicBoolean(false)
                if (running.putIfAbsent(script.id, token) == null) token else null
            }
            acquired ?: return@withContext ExecutionResult(
                status = ScriptStatus.FAILED,
                log = listOf("Сценарий уже выполняется"),
                durationMs = 0,
                error = "ALREADY_RUNNING"
            )
        } else {
            if (running[script.id] !== reservation) {
                return@withContext ExecutionResult(
                    status = ScriptStatus.FAILED,
                    log = listOf("Резерв выполнения потерян; действие не запускалось"),
                    durationMs = 0,
                    error = "EXECUTION_RESERVATION_LOST"
                )
            }
            reservation
        }
        executionProgress[script.id] = ScriptExecutionProgress(totalSteps = script.steps.size)

        try {
            // Register the run before validation so observers cannot miss slow validation.
            // Imports, schedules and background workers must not bypass this execution-boundary gate.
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
                // Return the persisted result: history persistence can fail, and
                // callers must not receive a stale validation result that hides it.
                return@withContext recordExecution(script, invalid)
            }

            val host = AndroidScriptHost(context)
            val maxHttpTimeoutMs = context
                .getSharedPreferences("ai_automation_hub_settings", Context.MODE_PRIVATE)
                .getInt("step_timeout_sec", 15)
                .coerceIn(15, 60) * 1_000L
            val engine = ScriptEngine(
                host = host,
                confirmationHandler = confirmationHandler,
                // отмена через флаг (UI/маршруты) или через отмену корутины (воркер WorkManager)
                isCancelled = { cancelFlag.get() || callerJob != null && !callerJob.isActive },
                checkpointStateListener = { index, vars, completed, secretDerived, resumeSafe ->
                    saveCheckpoint(script.id, index, vars, completed, secretDerived, workflowFingerprint(script), resumeSafe)
                },
                progressListener = { snapshot -> executionProgress[script.id] = snapshot },
                maxHttpTimeoutMs = maxHttpTimeoutMs,
                executionStartListener = { executionStarted?.set(true) }
            )

            val checkpoint = if (resume) loadCheckpoint(script) else null
            if (resume && checkpoint == null) {
                // A resume request must never silently fall back to a fresh run:
                // that could repeat HTTP requests, publications, or other side effects.
                val invalidResume = ExecutionResult(
                    status = ScriptStatus.FAILED,
                    log = listOf("Продолжение остановлено: корректная контрольная точка отсутствует. Сценарий не запускался с начала."),
                    durationMs = 0,
                    error = "RESUME_CHECKPOINT_MISSING_OR_INVALID"
                )
                return@withContext recordExecution(script, invalidResume)
            }
            if (!resume && !clearCheckpoint(script.id)) {
                // A fresh run must not inherit a checkpoint from an earlier invocation.
                // If invalidation cannot be committed, abort before any side effects.
                val invalidationFailed = ExecutionResult(
                    status = ScriptStatus.FAILED,
                    log = listOf("Новый запуск остановлен: не удалось безопасно сбросить старую контрольную точку. Действия не запускались."),
                    durationMs = 0,
                    error = "CHECKPOINT_INVALIDATION_FAILED"
                )
                return@withContext recordExecution(script, invalidationFailed)
            }
            // A resumed checkpoint is retained until execution ends so interruption
            // can be retried from the last durable state.
            var result = engine.execute(script, resumeFrom = checkpoint)

            // A stale checkpoint can replay external side effects after a completed run.
            // If its durable removal fails, report the cleanup failure explicitly.
            if (result.status == ScriptStatus.COMPLETED && !clearCheckpoint(script.id)) {
                result = result.copy(
                    status = ScriptStatus.FAILED,
                    error = "CHECKPOINT_CLEANUP_FAILED",
                    log = result.log + "Сценарий выполнился, но контрольную точку не удалось удалить. Не возобновляйте сценарий автоматически: внешние действия могли уже выполниться."
                )
            }

            return@withContext recordExecution(script, result)
        } finally {
            running.remove(script.id, cancelFlag)
            executionProgress.remove(script.id)
        }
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
        val historySaved = repository.saveExecutionRecord(
            ExecutionRecord(
                id = UUID.randomUUID().toString(),
                scriptId = script.id,
                scriptName = script.name,
                status = persistedResult.status,
                startedAt = formatTimestamp(now - persistedResult.durationMs),
                finishedAt = formatTimestamp(now),
                durationMs = persistedResult.durationMs,
                log = persistedResult.log
            )
        )
        if (!historySaved) {
            // The side effects may already have happened; never silently report a fully
            // recorded run when its audit/history record could not be durably committed.
            return persistedResult.copy(
                status = ScriptStatus.FAILED,
                error = "EXECUTION_HISTORY_PERSISTENCE_FAILED",
                log = persistedResult.log + "Не удалось сохранить запись в истории. Внешние действия могли уже выполниться; проверьте их результат перед повторным запуском."
            )
        }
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
        // Read a candidate only to validate the step/checkpoint before claiming it.
        // The actual one-time claim below re-reads and consumes it atomically.
        val candidate = repository.listPendingConfirmations()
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
        if (candidate.stepId == null) return ExecutionResult(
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
        // Reserve execution ownership BEFORE consuming the approval. A competing fresh
        // run or second approval cannot acquire this script ID between claim and resume.
        val reservation = synchronized(running) {
            val token = AtomicBoolean(false)
            if (running.putIfAbsent(script.id, token) == null) token else null
        } ?: return ExecutionResult(
            status = ScriptStatus.FAILED,
            log = listOf("Сценарий уже выполняется; ожидающее подтверждение сохранено"),
            durationMs = 0,
            error = "ALREADY_RUNNING"
        )

        var claimedPending: PendingConfirmation? = null
        val executionStarted = AtomicBoolean(false)
        try {
            currentCoroutineContext().ensureActive()
            val pending = repository.consumePendingConfirmation(candidate.id, script.id, candidate.stepId)
                ?: return ExecutionResult(
                    status = ScriptStatus.FAILED,
                    log = listOf("Подтверждение уже использовано или изменено другим запросом; действие не запускалось этим запросом"),
                    durationMs = 0,
                    error = "PENDING_CONFIRMATION_ALREADY_CONSUMED"
                )
            claimedPending = pending
            val claimedStepId = pending.stepId ?: return ExecutionResult(
                status = ScriptStatus.FAILED,
                log = listOf("Ожидающее подтверждение не связано с конкретным шагом; действие не запускалось"),
                durationMs = 0,
                error = "PENDING_CONFIRMATION_STEP_UNKNOWN"
            )
            val result = runInternal(
                script,
                resume = true,
                confirmationHandler = { stepId, prompt ->
                    if (stepId == claimedStepId) true
                    else throw ConfirmationRequiredException(prompt, stepId)
                },
                reservation = reservation,
                executionStarted = executionStarted
            )
            // Restore the approval based on the engine's side-effect boundary, not a
            // brittle allowlist of error strings. Validation, checkpoint/history writes,
            // and future preflight failures can all fail before the first active step.
            if (shouldRestorePendingConfirmation(executionStarted.get(), result.status) &&
                !repository.restorePendingConfirmation(pending)
            ) {
                return result.copy(
                    status = ScriptStatus.FAILED,
                    error = "PENDING_CONFIRMATION_RESTORE_FAILED",
                    log = result.log + "Не удалось восстановить ожидающее подтверждение. Автоматическое повторение запрещено; проверьте состояние сценария."
                )
            }
            return result
        } catch (cancelled: CancellationException) {
            // If cancellation prevented the internal runner from entering its execution
            // block, no workflow step could have run; restore the consumed approval.
            val pending = claimedPending
            if (pending != null && !executionStarted.get()) {
                val restored = repository.restorePendingConfirmation(pending)
                if (!restored) {
                    // Preserve cancellation semantics, but make failed recovery visible in
                    // history so the UI/operator has a durable diagnostic when possible.
                    recordExecution(
                        script,
                        ExecutionResult(
                            status = ScriptStatus.FAILED,
                            log = listOf("Отмена до начала действий; не удалось восстановить ожидающее подтверждение. Не повторяйте запуск автоматически."),
                            durationMs = 0,
                            error = "PENDING_CONFIRMATION_RESTORE_FAILED"
                        )
                    )
                }
            }
            throw cancelled
        } catch (_: Exception) {
            // Unexpected failures between consuming approval and entering the engine
            // must not silently discard a still-unexecuted approval. Once the start
            // marker fires, restoring it could authorize duplicate external effects.
            val pending = claimedPending
            if (pending != null && !executionStarted.get()) {
                if (!repository.restorePendingConfirmation(pending)) {
                    return recordExecution(
                        script,
                        ExecutionResult(
                            status = ScriptStatus.FAILED,
                            log = listOf("Подготовка продолжения завершилась ошибкой; подтверждение не удалось восстановить. Не повторяйте запуск автоматически."),
                            durationMs = 0,
                            error = "PENDING_CONFIRMATION_RESTORE_FAILED"
                        )
                    )
                }
            }
            return recordExecution(
                script,
                ExecutionResult(
                    status = ScriptStatus.FAILED,
                    log = listOf("Не удалось безопасно продолжить сценарий; проверьте состояние перед повторным запуском."),
                    durationMs = 0,
                    error = "APPROVAL_RESUME_FAILED"
                )
            )
        } finally {
            running.remove(script.id, reservation)
            if (claimedPending == null) executionProgress.remove(script.id)
        }
    }

    /** Отклонить ожидающее действие: сценарий завершается как CANCELLED. */
    fun rejectPending(script: ScriptDefinition): Boolean = synchronized(running) {
        val repository = ScriptRepository.getInstance(context)
        // Coordinate with run() registration so rejection cannot clear a checkpoint
        // while a new execution is acquiring ownership of the same script ID.
        if (running.containsKey(script.id)) return@synchronized false
        val candidate = repository.listPendingConfirmations()
            .firstOrNull { it.scriptId == script.id && it.confirmed == null }
            ?: return@synchronized false
        // Claim the same record used by approvePending before invalidating the checkpoint.
        // Only one of approve/reject can consume it. If checkpoint invalidation fails,
        // restore the record so the user can retry the rejection safely.
        val pending = repository.consumePendingConfirmation(candidate.id, script.id)
            ?: return@synchronized false
        if (!clearCheckpoint(script.id)) {
            if (!repository.restorePendingConfirmation(pending)) return@synchronized false
            return@synchronized false
        }
        val recorded = recordExecution(
            script,
            ExecutionResult(
                status = ScriptStatus.CANCELLED,
                // Prompts can contain page-derived text or sensitive values; keep them
                // out of execution history and diagnostics.
                log = listOf("Отклонено пользователем: действие отклонено до выполнения."),
                durationMs = 0
            )
        )
        recorded.status == ScriptStatus.CANCELLED
    }

    // --- Checkpoints (SharedPreferences + Gson) ---

    private fun saveCheckpoint(
        scriptId: String,
        stepIndex: Int,
        variables: Map<String, ScriptValue>,
        completed: Set<String>,
        secretDerivedVariables: Set<String>,
        fingerprint: String,
        resumeSafe: Boolean
    ) {
        val checkpoint = ExecutionCheckpoint(
            scriptId, stepIndex, variables, completed, secretDerivedVariables, fingerprint, resumeSafe
        )
        // A durable invalidation marker closes the stale-checkpoint window. If the
        // process dies during replacement, loadCheckpoint refuses the old snapshot.
        // The marker is cleared only after the new checkpoint is synchronously committed.
        val invalidKey = "cp_invalid_$scriptId"
        try {
            if (!prefs.putStringSync(invalidKey, "1")) {
                throw IllegalStateException("CHECKPOINT_PERSISTENCE_FAILED")
            }
            if (!prefs.putStringSync("cp_$scriptId", gson.toJson(checkpoint))) {
                throw IllegalStateException("CHECKPOINT_PERSISTENCE_FAILED")
            }
            if (!prefs.removeSync(invalidKey)) {
                throw IllegalStateException("CHECKPOINT_PERSISTENCE_FAILED")
            }
        } catch (_: Exception) {
            // Storage APIs can throw as well as return false. Best-effort removal avoids
            // leaving an older checkpoint available after a partially failed replacement.
            // Never expose storage exception text in logs/results.
            try {
                prefs.removeSync("cp_$scriptId")
            } catch (_: Exception) {
                // If storage itself is unavailable, the caller still fails this execution.
            }
            throw IllegalStateException("CHECKPOINT_PERSISTENCE_FAILED")
        }
    }

    private fun loadCheckpoint(script: ScriptDefinition): ExecutionCheckpoint? {
        // A marker means a checkpoint write/cleanup was interrupted or failed.
        // Never fall back to the older value that may still exist under cp_<id>.
        if (prefs.getString("cp_invalid_${script.id}", null) != null) return null
        val json = prefs.getString("cp_${script.id}", null) ?: return null
        return try {
            val checkpoint = gson.fromJson(json, ExecutionCheckpoint::class.java) ?: return null
            // A parseable checkpoint is not necessarily a valid checkpoint. Bind it to
            // this exact workflow and a real top-level step before any resume can skip
            // or repeat side effects.
            if (checkpoint.scriptId != script.id ||
                !hasUniqueStepIds(script.steps) ||
                checkpoint.workflowFingerprint != workflowFingerprint(script) ||
                !checkpoint.resumeSafe ||
                checkpoint.stepIndex !in script.steps.indices ||
                checkpoint.variables == null ||
                checkpoint.completedStepIds == null ||
                checkpoint.secretDerivedVariables == null ||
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

    fun clearCheckpoint(scriptId: String): Boolean {
        // Mark invalid first so a crash between the two removals cannot expose a stale
        // checkpoint to a later resume request. Treat thrown storage errors as failure too.
        val invalidKey = "cp_invalid_$scriptId"
        return try {
            if (!prefs.putStringSync(invalidKey, "1")) return false
            if (!prefs.removeSync("cp_$scriptId")) return false
            prefs.removeSync(invalidKey)
        } catch (_: Exception) {
            // If invalidation fails, best-effort removal prevents reuse of a stale snapshot.
            try {
                prefs.removeSync("cp_$scriptId")
            } catch (_: Exception) {
                // Keep failure closed at the caller; storage is unavailable.
            }
            false
        }
    }

    fun hasCheckpoint(scriptId: String): Boolean = try {
        prefs.getString("cp_invalid_$scriptId", null) == null &&
            prefs.getString("cp_$scriptId", null) != null
    } catch (_: Exception) {
        false
    }

    private fun formatTimestamp(epochMs: Long): String {
        val format = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", java.util.Locale.US)
        return format.format(java.util.Date(epochMs))
    }
}