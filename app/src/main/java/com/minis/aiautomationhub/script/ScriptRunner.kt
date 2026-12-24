package com.minis.aiautomationhub.script

import android.content.Context
import com.minis.aiautomationhub.backend.SecurePreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.withContext
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean

/** Combines explicit stop requests with structured coroutine cancellation. */
internal fun isExecutionCancellationRequested(cancelFlag: AtomicBoolean, executionJob: Job?): Boolean =
    cancelFlag.get() || executionJob?.isActive == false

/**
 * Approval is consumed before resume to prevent replay. Restore it only when the runner
 * proves it stopped before entering the execution engine, so a temporary preflight
 * failure (for example a missing secret) does not silently destroy the user's decision.
 */
internal fun shouldRestorePendingConfirmationAfterApproval(result: ExecutionResult): Boolean =
    result.error?.let { error ->
        error in setOf(
            "ALREADY_RUNNING",
            "MISSING_SECRETS",
            "SECRET_PREFLIGHT_FAILED",
            "VALIDATION_FAILED",
            "RESUME_CHECKPOINT_MISSING_OR_INVALID"
        )
    } == true

/**
 * Select the exact pending confirmation shown in the UI. The optional ID preserves
 * source compatibility for non-UI callers while UI decisions are always ID-bound.
 */
internal fun isOrphanedConfirmationDiscardable(scriptExists: Boolean, pending: PendingConfirmation?, pendingId: String, scriptId: String): Boolean =
    !scriptExists && pending != null && pending.id == pendingId && pending.scriptId == scriptId && pending.confirmed == null

internal fun findPendingConfirmationForDecision(
    pending: List<PendingConfirmation>,
    scriptId: String,
    pendingConfirmationId: String? = null
): PendingConfirmation? = pending.firstOrNull { item ->
    item.scriptId == scriptId &&
        item.confirmed == null &&
        (pendingConfirmationId == null || item.id == pendingConfirmationId)
}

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
        // Keep the actual execution Job visible to the engine. WorkManager may cancel
        // this coroutine while ScriptRunner's running-map entry is removed in finally;
        // relying on a later runner.cancel() alone can therefore lose the stop signal.
        val executionJob = currentCoroutineContext()[Job]

        // Fail before any external side effect if a referenced credential is absent or
        // unreadable. Checking names only avoids putting credential values in logs.
        val missingSecrets = runCatching {
            ScriptSecretRequirements.missingNames(
                script,
                ScriptSecretRequirements.usableNames(
                    AppSecrets.names().toSet(),
                    AppSecrets.corruptedNames()
                )
            )
        }.getOrNull()
        if (missingSecrets == null || missingSecrets.isNotEmpty()) {
            val blocked = ExecutionResult(
                status = ScriptStatus.FAILED,
                log = listOf(
                    if (missingSecrets == null) {
                        "Запуск остановлен до выполнения: не удалось проверить ссылки на секреты"
                    } else {
                        "Запуск остановлен до выполнения: отсутствуют или недоступны секреты: ${missingSecrets.joinToString(", ")}"
                    }
                ),
                durationMs = 0,
                error = if (missingSecrets == null) "SECRET_PREFLIGHT_FAILED" else "MISSING_SECRETS"
            )
            recordExecution(script, blocked)
            return@withContext blocked
        }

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
            val engine = ScriptEngine(
                host = host,
                confirmationHandler = confirmationHandler,
                isCancelled = { isExecutionCancellationRequested(cancelFlag, executionJob) },
                checkpointStateListener = { index, vars, completed, secretDerived ->
                    saveCheckpoint(script, index, vars, completed, secretDerived)
                },
                maxHttpTimeoutMs = maxHttpTimeoutMs
            )

            val checkpoint = if (resume) loadCheckpoint(script) else null
            if (resume && checkpoint == null) {
                return@withContext recordExecution(
                    script,
                    ExecutionResult(
                        status = ScriptStatus.FAILED,
                        log = listOf("Контрольная точка отсутствует, устарела или относится к другой версии сценария; повторный запуск с начала запрещён"),
                        durationMs = 0,
                        error = "RESUME_CHECKPOINT_MISSING_OR_INVALID"
                    )
                )
            }
            // Чекпоинт НЕ удаляем заранее: если возобновлённый запуск упадёт,
            // он должен остаться для следующего resume.
            var result = engine.execute(script, resumeFrom = checkpoint)

            // A failed checkpoint write means the previous persisted checkpoint may
            // describe an earlier program counter. Invalidate it before exposing failure,
            // otherwise a later "resume" could replay an already executed side effect.
            if (result.error == "CHECKPOINT_PERSISTENCE_FAILED" &&
                !clearCheckpoint(script.id) && !invalidateCheckpoint(script)
            ) {
                result = result.copy(
                    error = "CHECKPOINT_INVALIDATION_FAILED",
                    log = result.log + "Не удалось удалить или пометить недействительной контрольную точку; не возобновляйте этот сценарий автоматически"
                )
            }

            // A stale pre-final-step checkpoint must never be resumable after completion.
            // If removal fails, persist a tombstone into the same key before reporting success.
            if (result.status == ScriptStatus.COMPLETED) {
                if (!clearCheckpoint(script.id)) {
                    if (invalidateCheckpoint(script)) {
                        result = result.copy(
                            log = result.log + "Контрольная точка удалена логически: повторное возобновление заблокировано"
                        )
                    } else {
                        result = result.copy(
                            status = ScriptStatus.FAILED,
                            error = "CHECKPOINT_CLEANUP_FAILED",
                            log = result.log + "Действия могли завершиться, но состояние возобновления не удалось безопасно очистить; не запускайте сценарий повторно автоматически"
                        )
                    }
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
        repository.saveExecutionRecord(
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
        return persistedResult
    }

    /**
     * Подтвердить ожидающее действие и возобновить сценарий.
     * Подтверждение идемпотентно: повторный approve отклоняется, если
     * подтверждение уже решено (confirmed != null).
     *
     * @return реальный результат возобновлённого выполнения (не фиктивный COMPLETED).
     */
    suspend fun approvePending(script: ScriptDefinition, pendingConfirmationId: String? = null): ExecutionResult {
        val repository = ScriptRepository.getInstance(context)
        val pending = findPendingConfirmationForDecision(
            repository.listPendingConfirmations(),
            script.id,
            pendingConfirmationId
        )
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
        // Preflight failures occur before the engine can execute an action. Restore the
        // consumed one-time approval so fixing a missing secret or invalid workflow does
        // not silently erase the user's pending decision. Never restore after an ambiguous
        // engine failure: an external side effect may already have happened.
        if (shouldRestorePendingConfirmationAfterApproval(result) &&
            !repository.savePendingConfirmation(pending)
        ) {
            return result.copy(
                status = ScriptStatus.FAILED,
                error = "PENDING_CONFIRMATION_RESTORE_FAILED",
                log = result.log + "Не удалось восстановить ожидающее подтверждение; автоматический повтор запрещён"
            )
        }
        return result
    }

    /** Отклонить ожидающее действие: сценарий завершается как CANCELLED. */
    fun rejectPending(script: ScriptDefinition, pendingConfirmationId: String? = null): Boolean {
        val repository = ScriptRepository.getInstance(context)
        val pending = findPendingConfirmationForDecision(
            repository.listPendingConfirmations(),
            script.id,
            pendingConfirmationId
        )
            ?: return false
        // Invalidate the checkpoint first. If storage cannot remove it, write a
        // durable tombstone so a stale checkpoint cannot later replay the rejected action.
        // A pending approval left behind by a failed delete will then fail closed on resume.
        if (!clearCheckpoint(script.id) && !invalidateCheckpoint(script)) return false
        if (!repository.deletePendingConfirmation(pending.id)) return false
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

    /**
     * Remove an orphaned approval only after its checkpoint is durably removed.
     * This is intentionally unavailable for existing scripts: a live workflow must use
     * the normal reject path so its exact checkpoint can be invalidated with its fingerprint.
     */
    fun discardOrphanedPendingConfirmation(pendingConfirmationId: String, scriptId: String): Boolean {
        if (scriptId.isBlank()) return false
        val repository = ScriptRepository.getInstance(context)
        val scriptExists = repository.getScriptById(scriptId) != null
        val pending = repository.listPendingConfirmations().firstOrNull { it.id == pendingConfirmationId }
        if (!isOrphanedConfirmationDiscardable(scriptExists, pending, pendingConfirmationId, scriptId)) return false
        pending ?: return false

        // The script is gone, so there is no trustworthy definition from which to create
        // a fingerprinted tombstone. Deletion must therefore succeed before the orphan row
        // is removed; otherwise leave the row visible and fail closed.
        if (!clearCheckpoint(scriptId)) return false
        if (repository.getScriptById(scriptId) != null) return false
        return repository.deletePendingConfirmation(pending.id)
    }

    // --- Checkpoints (SharedPreferences + Gson) ---

    private fun saveCheckpoint(
        script: ScriptDefinition,
        stepIndex: Int,
        variables: Map<String, ScriptValue>,
        completed: Set<String>,
        secretDerivedVariables: Set<String>
    ) {
        val checkpoint = ExecutionCheckpoint(
            scriptId = script.id,
            stepIndex = stepIndex,
            variables = variables,
            completedStepIds = completed,
            secretDerivedVariables = secretDerivedVariables,
            workflowFingerprint = executionFingerprint(script)
        )
        // Continuing after a failed durable checkpoint would make "resume" skip or repeat
        // actions unpredictably. Fail the run rather than pretending progress was persisted.
        if (!prefs.putStringSync("cp_${script.id}", gson.toJson(checkpoint))) {
            throw CheckpointPersistenceException()
        }
    }

    private fun loadCheckpoint(script: ScriptDefinition): ExecutionCheckpoint? {
        val json = prefs.getString("cp_${script.id}", null) ?: return null
        return try {
            val checkpoint = gson.fromJson(json, ExecutionCheckpoint::class.java) ?: return null
            // A parseable checkpoint is not necessarily a valid checkpoint. Bind it to
            // this exact workflow and a valid continuation position before any resume can skip
            // or repeat side effects.
            val hasManualGraph = script.connections.values.any { it.isNotEmpty() } ||
                script.connectionPorts.values.any { ports -> ports.values.any { it.isNotEmpty() } }
            val terminalConditionalGraphCheckpoint = hasManualGraph &&
                script.steps.any { it is ScriptStep.Condition } &&
                checkpoint.stepIndex == script.steps.size &&
                script.steps.any { step ->
                    checkpoint.completedStepIds?.contains(step.id) == true &&
                        script.connections[step.id].orEmpty().isEmpty() &&
                        script.connectionPorts[step.id].orEmpty().values.all { it.isEmpty() }
                }
            if (checkpoint.invalidated ||
                checkpoint.scriptId != script.id ||
                checkpoint.workflowFingerprint == null ||
                checkpoint.workflowFingerprint != executionFingerprint(script) ||
                (checkpoint.stepIndex !in script.steps.indices && !terminalConditionalGraphCheckpoint) ||
                checkpoint.variables == null ||
                checkpoint.completedStepIds == null ||
                checkpoint.secretDerivedVariables == null ||
                checkpoint.variables.keys.any { it.isBlank() } ||
                !checkpoint.variables.keys.containsAll(checkpoint.secretDerivedVariables) ||
                !collectKnownStepIdsIterative(script.steps).containsAll(checkpoint.completedStepIds)
            ) return null
            checkpoint
        } catch (_: Exception) {
            null
        }
    }

    fun clearCheckpoint(scriptId: String): Boolean =
        prefs.removeSync("cp_$scriptId")

    fun hasCheckpoint(scriptId: String): Boolean {
        val json = prefs.getString("cp_$scriptId", null) ?: return false
        return runCatching {
            gson.fromJson(json, ExecutionCheckpoint::class.java)
                ?.let { it.scriptId == scriptId && !it.invalidated }
                ?: false
        }.getOrDefault(false)
    }

    /** Replace an undeletable checkpoint with a durable, non-resumable tombstone. */
    private fun invalidateCheckpoint(script: ScriptDefinition): Boolean {
        val tombstone = ExecutionCheckpoint(
            scriptId = script.id,
            workflowFingerprint = executionFingerprint(script),
            invalidated = true
        )
        return prefs.putStringSync("cp_${script.id}", gson.toJson(tombstone))
    }

    private fun formatTimestamp(epochMs: Long): String {
        val format = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", java.util.Locale.US)
        return format.format(java.util.Date(epochMs))
    }
}