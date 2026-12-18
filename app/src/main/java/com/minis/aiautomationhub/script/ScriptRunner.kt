package com.minis.aiautomationhub.script

import android.content.Context
import com.minis.aiautomationhub.backend.SecurePreferences
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.Job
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
        private val executionProgress = ConcurrentHashMap<String, ScriptExecutionProgress>()

        // Serialize the execution-start gate with pending-action rejection. The monitor
        // is held only for short state transitions, never across a suspending operation.
        // Fixed stripes avoid retaining one monitor forever for every script ID.
        private val lifecycleLocks = Array(64) { Any() }

        private fun lifecycleLock(scriptId: String): Any =
            lifecycleLocks[(scriptId.hashCode() and Int.MAX_VALUE) % lifecycleLocks.size]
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
            // SharedPreferences.getString throws if a legacy key was written with a
            // different value type. One malformed checkpoint must not prevent every
            // workflow from starting; discard only that unreadable legacy entry.
            val value = try {
                legacy.getString(key, null)
            } catch (_: ClassCastException) {
                legacy.edit().remove(key).commit()
                null
            } catch (_: Exception) {
                null
            } ?: return@forEach

            // Remove plaintext only after the encrypted copy is durably present.
            if (prefs.getString(key, null) == null && !prefs.putStringSync(key, value)) {
                return@forEach
            }
            // If removal fails, leave the entry for a later retry rather than
            // pretending migration completed. The encrypted copy remains available.
            legacy.edit().remove(key).commit()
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
    ): ExecutionResult {
        // WorkManager отменяет корутину doWork через её Job (onStopped() final в 2.9.0).
        // Движок переводит отмену корутины в кооперативную остановку: проверяет и
        // флаг ScriptRunner.cancel(), и живучесть корутины вызывающей стороны.
        currentCoroutineContext().ensureActive()
        val callerJob = currentCoroutineContext()[Job]
        return withContext(Dispatchers.IO) {
        // Coordinate the start gate with rejection's checkpoint cleanup. Without the
        // same monitor, rejection could clear a checkpoint just before a run registers.
        val lifecycleLock = lifecycleLock(script.id)
        val cancelFlag = synchronized(lifecycleLock) {
            val newFlag = AtomicBoolean(false)
            if (running.putIfAbsent(script.id, newFlag) != null) {
                null
            } else {
                newFlag
            }
        }
        if (cancelFlag == null) {
            return@withContext ExecutionResult(
                status = ScriptStatus.FAILED,
                log = listOf("Сценарий уже выполняется"),
                durationMs = 0,
                error = "ALREADY_RUNNING"
            )
        }
        executionProgress[script.id] = ScriptExecutionProgress(totalSteps = script.steps.size)

        try {
            // Register the run before validation so observers cannot miss slow validation.
            // Imports, schedules and background workers must not bypass this execution-boundary gate.
            val preflight = runCatching { WorkflowPreflight.analyze(script) }.getOrNull()
            if (preflight == null || preflight.hasBlockingIssues) {
                val blockingCount = preflight?.warnings?.count { it.startsWith("ОШИБКА:") } ?: 1
                val invalid = ExecutionResult(
                    status = ScriptStatus.FAILED,
                    log = listOf("Предварительная проверка остановила запуск: $blockingCount критических проблем"),
                    durationMs = 0,
                    error = "PREFLIGHT_FAILED"
                )
                return@withContext recordExecution(script, invalid)
            }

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
            // A stale or malformed preference must not abort the whole workflow
            // before the engine starts. Use the conservative default on type mismatch.
            val configuredTimeoutSeconds = try {
                context.getSharedPreferences("ai_automation_hub_settings", Context.MODE_PRIVATE)
                    .getInt("step_timeout_sec", 15)
            } catch (_: ClassCastException) {
                15
            }
            val maxHttpTimeoutMs = configuredTimeoutSeconds.coerceIn(15, 60) * 1_000L
            val engine = ScriptEngine(
                host = host,
                confirmationHandler = confirmationHandler,
                // отмена через флаг (UI/маршруты) или через отмену корутины (воркер WorkManager)
                isCancelled = { cancelFlag.get() || callerJob != null && !callerJob.isActive },
                checkpointStateListener = { index, vars, completed, secretDerived ->
                    saveCheckpoint(script.id, index, vars, completed, secretDerived, workflowFingerprint(script))
                },
                progressListener = { snapshot -> executionProgress[script.id] = snapshot },
                maxHttpTimeoutMs = maxHttpTimeoutMs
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
            // Чекпоинт НЕ удаляем заранее: если возобновлённый запуск упадёт,
            // он должен остаться для следующего resume.
            val executionStartedAt = System.currentTimeMillis()
            var result = try {
                engine.execute(script, resumeFrom = checkpoint)
            } catch (cancelled: CancellationException) {
                // Cancellation may interrupt a side-effecting step before its checkpoint
                // is committed. The previous checkpoint could replay that step, so fail
                // closed by removing it before recording cancellation.
                val checkpointRemoved = clearCheckpoint(script.id)
                val cancellationResult = if (checkpointRemoved) {
                    ExecutionResult(
                        status = ScriptStatus.CANCELLED,
                        log = listOf("Выполнение отменено. Контрольная точка удалена, так как результат текущего действия мог быть неизвестен; безопасное продолжение недоступно."),
                        durationMs = System.currentTimeMillis() - executionStartedAt,
                        error = "EXECUTION_CANCELLED"
                    )
                } else {
                    ExecutionResult(
                        status = ScriptStatus.FAILED,
                        log = listOf("Выполнение отменено, но контрольную точку не удалось удалить. Не возобновляйте сценарий автоматически: внешнее действие могло уже выполниться."),
                        durationMs = System.currentTimeMillis() - executionStartedAt,
                        error = "CANCELLED_CHECKPOINT_CLEANUP_FAILED"
                    )
                }
                // Do not let a history-storage exception mask the original cancellation.
                runCatching { recordExecution(script, cancellationResult) }
                throw cancelled
            }

            // Cancellation may leave the current step's remote outcome unknown even
            // when the caller used ScriptRunner.cancel() instead of cancelling its Job.
            // Never leave an older checkpoint that could replay that step on resume.
            if (result.status == ScriptStatus.CANCELLED) {
                if (!clearCheckpoint(script.id)) {
                    result = result.copy(
                        status = ScriptStatus.FAILED,
                        error = "CANCELLED_CHECKPOINT_CLEANUP_FAILED",
                        log = result.log + "Выполнение отменено, но контрольную точку не удалось удалить. Не возобновляйте сценарий автоматически: внешнее действие могло уже выполниться."
                    )
                } else {
                    result = result.copy(
                        log = result.log + "Контрольная точка удалена после отмены: безопасное продолжение не гарантировано, поскольку результат текущего действия мог быть неизвестен."
                    )
                }
            }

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
            running.remove(script.id)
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
            // A durable pending approval is the source of truth for a paused workflow.
            // Do not turn it into FAILED: the UI/worker might then encourage a fresh run
            // while the actionable pending record and checkpoint still exist.
            if (persistedResult.status == ScriptStatus.WAITING_CONFIRMATION) {
                return persistedResult.copy(
                    log = persistedResult.log +
                        "Ожидающее подтверждение сохранено, но запись истории не удалось сохранить. Не запускайте сценарий заново; откройте список подтверждений и проверьте состояние."
                )
            }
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
        if (!repository.consumePendingConfirmation(pending.id)) {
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
        // Restore the pending approval only for errors that prove execution never
        // reached the engine's side-effecting steps. Never restore it after an arbitrary
        // failure/cancellation: the approved action may already have happened.
        val definitelyNotStarted = result.error in setOf(
            "ALREADY_RUNNING",
            "VALIDATION_FAILED",
            "RESUME_CHECKPOINT_MISSING_OR_INVALID"
        )
        if (definitelyNotStarted && !repository.savePendingConfirmation(pending)) {
            return result.copy(
                status = ScriptStatus.FAILED,
                error = "PENDING_CONFIRMATION_RESTORE_FAILED",
                log = result.log + "Не удалось восстановить ожидающее подтверждение. Автоматическое повторение запрещено; проверьте состояние сценария."
            )
        }
        return result
    }

    /** Отклонить ожидающее действие: сценарий завершается как CANCELLED. */
    fun rejectPending(script: ScriptDefinition): Boolean {
        val repository = ScriptRepository.getInstance(context)
        // Use the same short-lived monitor as run()'s start gate. If a run already
        // owns the script, rejection must not delete its checkpoint underneath it.
        return synchronized(lifecycleLock(script.id)) {
            if (running.containsKey(script.id)) return@synchronized false

            val pending = repository.listPendingConfirmations()
                .firstOrNull { it.scriptId == script.id && it.confirmed == null }
                ?: return@synchronized false

            // Claim the one-time record before mutating the checkpoint. Approval and
            // rejection cannot both consume this same pending action.
            if (!repository.consumePendingConfirmation(pending.id)) return@synchronized false

            if (!clearCheckpoint(script.id)) {
                // Rejection did not commit; restore the prompt for a deliberate retry.
                if (!repository.savePendingConfirmation(pending)) return@synchronized false
                return@synchronized false
            }

            recordExecution(
                script,
                ExecutionResult(
                    status = ScriptStatus.CANCELLED,
                    // Prompts may contain page-derived text or sensitive values; never
                    // copy them into general execution history or diagnostics.
                    log = listOf("Отклонено пользователем: действие отклонено до выполнения."),
                    durationMs = 0
                )
            )
            true
        }
    }

    // --- Checkpoints (SharedPreferences + Gson) ---

    private fun saveCheckpoint(
        scriptId: String,
        stepIndex: Int,
        variables: Map<String, ScriptValue>,
        completed: Set<String>,
        secretDerivedVariables: Set<String>,
        fingerprint: String
    ) {
        val checkpoint = ExecutionCheckpoint(scriptId, stepIndex, variables, completed, secretDerivedVariables, fingerprint)
        // Continuing after a failed durable checkpoint would make "resume" skip or repeat
        // actions unpredictably. Fail the run rather than pretending progress was persisted.
        if (!prefs.putStringSync("cp_$scriptId", gson.toJson(checkpoint))) {
            throw IllegalStateException("CHECKPOINT_PERSISTENCE_FAILED")
        }
    }

    private fun loadCheckpoint(script: ScriptDefinition): ExecutionCheckpoint? {
        // Old or partially migrated preferences may contain a value of the wrong type.
        // A malformed checkpoint is unavailable, never a reason to crash the runner.
        val json = try {
            prefs.getString("cp_${script.id}", null)
        } catch (_: ClassCastException) {
            null
        } catch (_: Exception) {
            null
        } ?: return null
        return try {
            val checkpoint = gson.fromJson(json, ExecutionCheckpoint::class.java) ?: return null
            // A parseable checkpoint is not necessarily a valid checkpoint. Bind it to
            // this exact workflow and a real top-level step before any resume can skip
            // or repeat side effects.
            if (checkpoint.scriptId != script.id ||
                !hasUniqueStepIds(script.steps) ||
                checkpoint.workflowFingerprint != workflowFingerprint(script) ||
                checkpoint.stepIndex !in script.steps.indices ||
                checkpoint.variables == null ||
                checkpoint.completedStepIds == null ||
                checkpoint.secretDerivedVariables == null ||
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
        return prefs.removeSync("cp_$scriptId")
    }

    fun hasCheckpoint(scriptId: String): Boolean {
        if (scriptId.isBlank()) return false
        return try {
            prefs.getString("cp_$scriptId", null) != null
        } catch (_: ClassCastException) {
            false
        } catch (_: Exception) {
            false
        }
    }

    private fun formatTimestamp(epochMs: Long): String {
        val format = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", java.util.Locale.US)
        return format.format(java.util.Date(epochMs))
    }
}