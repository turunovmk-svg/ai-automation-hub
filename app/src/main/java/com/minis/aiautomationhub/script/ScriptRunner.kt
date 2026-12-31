package com.minis.aiautomationhub.script

import android.content.Context
import android.util.Log
import com.minis.aiautomationhub.backend.SecurePreferences
import com.minis.aiautomationhub.backend.SecureStringReadResult
import com.minis.aiautomationhub.script.automation.ScriptExecutor
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.withContext
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean

internal fun isExecutionCancellationRequested(flag: AtomicBoolean, job: Job?): Boolean =
    flag.get() || (job != null && !job.isActive)

/** Treat unavailable encrypted storage as a recovery barrier, never as proof that no checkpoint exists. */
internal fun checkpointExistsOrStorageUnavailable(storageAvailable: Boolean, checkpointPresent: Boolean): Boolean =
    !storageAvailable || checkpointPresent

/** Fixed-size lock striping avoids retaining one monitor forever for every workflow ever seen. */
internal const val CONFIRMATION_DECISION_STRIPE_COUNT = 64

/** A reset must not orphan a durable pending approval whose checkpoint it would invalidate. */
internal fun shouldAllowCheckpointReset(hasPendingConfirmation: Boolean): Boolean = !hasPendingConfirmation

/** Restore a consumed approval only when execution never crossed the side-effect boundary. */
internal fun shouldRestoreConsumedConfirmation(executionStarted: Boolean): Boolean = !executionStarted

/** A durable approval is consumable only with a valid checkpoint for the exact approved step. */
internal fun canConsumePendingConfirmation(
    checkpointValid: Boolean,
    approvedStepId: String?,
    checkpointStepId: String?
): Boolean = checkpointValid && approvedStepId != null && approvedStepId == checkpointStepId

/**
 * Validate persisted checkpoint structure before it can influence resume or approval.
 * Gson can materialize nulls into Kotlin non-null fields, so treat malformed state as
 * untrusted input and fail closed rather than allowing it to skip or replay side effects.
 */
internal fun isCheckpointStructurallyValid(
    checkpoint: ExecutionCheckpoint,
    expectedScriptId: String,
    expectedFingerprint: String,
    stepCount: Int,
    knownStepIds: Set<String>,
    workflowSteps: List<ScriptStep>,
    hasManualGraph: Boolean
): Boolean = try {
    checkpoint.scriptId == expectedScriptId &&
        !checkpoint.invalidated &&
        checkpoint.inFlightStepIds != null &&
        checkpoint.inFlightStepIds.isEmpty() &&
        checkpoint.workflowFingerprint == expectedFingerprint &&
        checkpoint.stepIndex in 0 until stepCount &&
        checkpoint.variables != null &&
        checkpoint.completedStepIds != null &&
        checkpoint.secretDerivedVariables != null &&
        checkpoint.variables.keys.none { it.isBlank() } &&
        checkpoint.variables.keys.containsAll(checkpoint.secretDerivedVariables) &&
        knownStepIds.containsAll(checkpoint.completedStepIds) &&
        isCompletedProgressConsistent(
            workflowSteps,
            checkpoint.completedStepIds,
            allowNonSequentialTopLevel = hasManualGraph
        )
} catch (_: Exception) {
    false
}

/** Serialize approval/rejection/reset transitions using the same bounded lock stripes as production. */
internal inline fun <T> withConfirmationDecisionLock(
    scriptId: String,
    locks: Array<Any>,
    action: () -> T
): T {
    require(locks.isNotEmpty()) { "locks must not be empty" }
    val index = confirmationDecisionStripeIndex(scriptId, locks.size)
    return synchronized(locks[index]) { action() }
}

/** Result of migrating one legacy plaintext checkpoint. */
internal enum class LegacyCheckpointMigrationResult {
    NO_LEGACY_VALUE,
    ENCRYPTED_COPY_READ_FAILED,
    ENCRYPTED_COPY_WRITE_FAILED,
    ENCRYPTED_COPY_CONFLICT,
    LEGACY_DELETE_FAILED,
    MIGRATED,
    LEGACY_REMOVED_AFTER_EXISTING_ENCRYPTED_COPY
}

/**
 * Copy a legacy checkpoint to encrypted storage before removing its plaintext source.
 * A failed removal is observable and leaves the source available for a later retry.
 */
internal fun migrateLegacyCheckpointEntry(
    legacyValue: String?,
    readEncrypted: () -> SecureStringReadResult,
    writeEncrypted: (String) -> Boolean,
    removeLegacy: () -> Boolean
): LegacyCheckpointMigrationResult {
    if (legacyValue == null) return LegacyCheckpointMigrationResult.NO_LEGACY_VALUE
    val initialRead = readEncrypted()
    if (!initialRead.readable) return LegacyCheckpointMigrationResult.ENCRYPTED_COPY_READ_FAILED
    val existingValue = initialRead.value
    if (existingValue != null && existingValue != legacyValue) return LegacyCheckpointMigrationResult.ENCRYPTED_COPY_CONFLICT
    val encryptedCopyAlreadyExists = existingValue != null
    if (!encryptedCopyAlreadyExists && !writeEncrypted(legacyValue)) return LegacyCheckpointMigrationResult.ENCRYPTED_COPY_WRITE_FAILED
    val verification = readEncrypted()
    if (!verification.readable) return LegacyCheckpointMigrationResult.ENCRYPTED_COPY_READ_FAILED
    if (verification.value != legacyValue) {
        return if (verification.value == null) LegacyCheckpointMigrationResult.ENCRYPTED_COPY_WRITE_FAILED
        else LegacyCheckpointMigrationResult.ENCRYPTED_COPY_CONFLICT
    }
    if (!removeLegacy()) return LegacyCheckpointMigrationResult.LEGACY_DELETE_FAILED
    return if (encryptedCopyAlreadyExists) LegacyCheckpointMigrationResult.LEGACY_REMOVED_AFTER_EXISTING_ENCRYPTED_COPY
    else LegacyCheckpointMigrationResult.MIGRATED
}

enum class CheckpointResetResult {
    CLEARED,
    ALREADY_RUNNING,
    PENDING_CONFIRMATION,
    STORAGE_UNAVAILABLE_OR_CLEAR_FAILED
}

/** Atomically claim a workflow's execution slot. The same primitive is used by run, approval, rejection, and reset. */
internal fun reserveExecutionSlot(
    running: ConcurrentHashMap<String, AtomicBoolean>,
    scriptId: String,
    reservation: AtomicBoolean = AtomicBoolean(false)
): AtomicBoolean? = if (running.putIfAbsent(scriptId, reservation) == null) reservation else null

internal fun confirmationDecisionStripeIndex(
    scriptId: String,
    stripeCount: Int = CONFIRMATION_DECISION_STRIPE_COUNT
): Int {
    require(stripeCount > 0) { "stripeCount must be positive" }
    return (scriptId.hashCode() and Int.MAX_VALUE) % stripeCount
}

/**
 * Запуск сценария с записью результата в историю, защитой от дублей,
 * отменой и checkpoint/resume.
 */
class ScriptRunner(
    private val context: Context,
    private val onPersistentProgress: ((scriptId: String, completedSteps: Int) -> Boolean)? = null
) : ScriptExecutor {

    companion object {
        private val running = ConcurrentHashMap<String, AtomicBoolean>()
        // Serialize approval/rejection state transitions without an unbounded per-workflow
        // lock map. A fixed stripe array may serialize unrelated IDs that collide, but it
        // cannot leak one monitor per deleted/ephemeral workflow. Execution ownership
        // remains in running; this lock only protects pending-row decisions.
        private val confirmationDecisionLocks = Array(CONFIRMATION_DECISION_STRIPE_COUNT) { Any() }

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
            val value = runCatching { legacy.getString(key, null) }.getOrNull()
            val result = migrateLegacyCheckpointEntry(
                legacyValue = value,
                readEncrypted = { prefs.readStringResult(key) },
                writeEncrypted = { encryptedValue -> prefs.putStringSync(key, encryptedValue) },
                removeLegacy = { legacy.edit().remove(key).commit() }
            )
            if (result != LegacyCheckpointMigrationResult.NO_LEGACY_VALUE &&
                result != LegacyCheckpointMigrationResult.MIGRATED &&
                result != LegacyCheckpointMigrationResult.LEGACY_REMOVED_AFTER_EXISTING_ENCRYPTED_COPY
            ) {
                // Do not log checkpoint contents or workflow IDs; leave plaintext untouched
                // on failure so a subsequent startup can retry instead of losing recovery data.
                Log.w("ScriptRunner", "Legacy checkpoint migration incomplete: $result")
            }
        }
    }

    /** Проверить, выполняется ли сценарий прямо сейчас. */
    override fun isRunning(scriptId: String): Boolean = running.containsKey(scriptId)

    /** Отменить выполнение сценария. */
    override fun cancel(scriptId: String) {
        running[scriptId]?.set(true)
    }

    /**
     * Выполнить сценарий (или восстановить из чекпоинта).
     *
     * @param resume true — восстановить с последнего чекпоинта, если есть
     * @param confirmationHandler обработчик подтверждений (null в фоне)
     */
    override suspend fun run(
        script: ScriptDefinition,
        resume: Boolean,
        confirmationHandler: UserConfirmationHandler?
    ): ExecutionResult = runInternal(script, resume, confirmationHandler, reservedExecution = null)

    /**
     * Internal execution entry point. Approval can reserve the per-script running slot
     * before consuming a pending confirmation, closing the gap between decision and resume.
     */
    private suspend fun runInternal(
        script: ScriptDefinition,
        resume: Boolean,
        confirmationHandler: UserConfirmationHandler?,
        reservedExecution: AtomicBoolean?,
        executionStarted: AtomicBoolean? = null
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
            if (reservedExecution != null) running.remove(script.id, reservedExecution)
            return@withContext invalid
        }

        // Защита от дублирующего исполнения
        // Any existing entry means another invocation owns this script ID.
        // Checking only the existing flag allowed two callers to run concurrently
        // while the first invocation had not yet requested cancellation.
        val cancelFlag = if (reservedExecution == null) {
            val newGuard = AtomicBoolean(false)
            if (reserveExecutionSlot(running, script.id, newGuard) == null) {
                return@withContext ExecutionResult(
                    status = ScriptStatus.FAILED,
                    log = listOf("Сценарий уже выполняется"),
                    durationMs = 0,
                    error = "ALREADY_RUNNING"
                )
            }
            newGuard
        } else {
            // A reserved invocation must still own the exact slot claimed by approval.
            if (running[script.id] !== reservedExecution) {
                return@withContext ExecutionResult(
                    status = ScriptStatus.FAILED,
                    log = listOf("Резерв выполнения потерян; действие не запускалось"),
                    durationMs = 0,
                    error = "EXECUTION_RESERVATION_LOST"
                )
            }
            reservedExecution
        }

        try {
            // Enforce checkpoint recovery at the shared execution boundary, not only in
            // WorkManager. Foreground UI calls runner.run(script) too; silently treating
            // an existing checkpoint as a fresh run could repeat completed external effects.
            if (shouldRequireExplicitResume(hasCheckpoint(script.id), resume)) {
                val blockedFreshRun = ExecutionResult(
                    status = ScriptStatus.FAILED,
                    log = listOf(
                        "Нельзя начать сценарий заново: контрольная точка существует или защищённое хранилище недоступно. Проверьте состояние и явно возобновите сценарий."
                    ),
                    durationMs = 0,
                    error = "CHECKPOINT_REQUIRES_EXPLICIT_RESUME"
                )
                return@withContext recordExecution(script, blockedFreshRun)
            }

            val host = AndroidScriptHost(context)
            val maxHttpTimeoutMs = context
                .getSharedPreferences("ai_automation_hub_settings", Context.MODE_PRIVATE)
                .getInt("step_timeout_sec", 15)
                .coerceIn(15, 60) * 1_000L
            val engine = ScriptEngine(
                host = host,
                confirmationHandler = confirmationHandler,
                isCancelled = { cancelFlag.get() },
                checkpointStateListener = { index, vars, completed, secretDerived, inFlight ->
                    saveCheckpoint(script, index, vars, completed, secretDerived, inFlight)
                },
                maxHttpTimeoutMs = maxHttpTimeoutMs
            )

            val checkpoint = if (resume) loadCheckpoint(script) else null
            if (resume && checkpoint == null) {
                // Never turn a failed/invalid resume into a fresh run: that could repeat
                // external side effects that completed before the checkpoint was lost.
                val invalidResume = ExecutionResult(
                    status = ScriptStatus.FAILED,
                    log = listOf("Невозможно безопасно продолжить: контрольная точка отсутствует или не соответствует сценарию."),
                    durationMs = 0,
                    error = "RESUME_CHECKPOINT_MISSING_OR_INVALID"
                )
                return@withContext recordExecution(script, invalidResume)
            }
            // Чекпоинт НЕ удаляем заранее: если возобновлённый запуск упадёт,
            // он должен остаться для следующего resume.
            // Once the engine is entered, the outcome may include external side effects;
            // never resurrect the one-shot approval after this boundary.
            executionStarted?.set(true)
            val result = engine.execute(script, resumeFrom = checkpoint)

            // Успешное завершение — чекпоинт больше не нужен
            if (result.status == ScriptStatus.COMPLETED) {
                clearCheckpoint(script.id)
            }

            return@withContext recordExecution(script, result)
        } finally {
            running.remove(script.id, cancelFlag)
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
    override suspend fun approvePending(script: ScriptDefinition): ExecutionResult {
        val repository = ScriptRepository.getInstance(context)
        var pendingForResume: PendingConfirmation? = null
        var approvedStepIdForResume: String? = null
        var reservedExecution: AtomicBoolean? = null

        // Approval/rejection decisions are serialized. Approval also reserves the run slot
        // before consuming the one-shot record, so neither a fresh run nor rejection can
        // slip into the gap before checkpoint resume begins.
        withConfirmationDecisionLock(script.id, confirmationDecisionLocks) {
            val pending = repository.listPendingConfirmations()
                .firstOrNull { it.scriptId == script.id && it.confirmed == null }
                ?: return ExecutionResult(
                    status = ScriptStatus.FAILED,
                    log = listOf("Нет ожидающего подтверждения"),
                    durationMs = 0,
                    error = "NO_PENDING_CONFIRMATION"
                )

            val approvedStepId = pending.stepId ?: return ExecutionResult(
                status = ScriptStatus.FAILED,
                log = listOf("Ожидающее подтверждение не связано с конкретным шагом; отклоните его и запустите сценарий заново"),
                durationMs = 0,
                error = "PENDING_CONFIRMATION_STEP_UNKNOWN"
            )
            val checkpoint = loadCheckpoint(script)
            if (checkpoint == null) {
                return ExecutionResult(
                    status = ScriptStatus.FAILED,
                    log = listOf("Нет корректной контрольной точки для безопасного продолжения; подтверждение сохранено без выполнения"),
                    durationMs = 0,
                    error = "RESUME_CHECKPOINT_MISSING_OR_INVALID"
                )
            }
            // A valid checkpoint for this workflow is not enough: bind the one-shot
            // approval to the exact top-level step at the saved resume index. Otherwise a
            // stale/mismatched pending row could be consumed and turn into a second prompt.
            if (!canConsumePendingConfirmation(
                    checkpointValid = true,
                    approvedStepId = approvedStepId,
                    checkpointStepId = script.steps.getOrNull(checkpoint.stepIndex)?.id
                )
            ) {
                return ExecutionResult(
                    status = ScriptStatus.FAILED,
                    log = listOf("Подтверждение не соответствует шагу контрольной точки; действие не запускалось"),
                    durationMs = 0,
                    error = "PENDING_CONFIRMATION_CHECKPOINT_MISMATCH"
                )
            }

            val reservation = AtomicBoolean(false)
            if (reserveExecutionSlot(running, script.id, reservation) == null) {
                return ExecutionResult(
                    status = ScriptStatus.FAILED,
                    log = listOf("Сценарий уже выполняется; подтверждение не использовано"),
                    durationMs = 0,
                    error = "ALREADY_RUNNING"
                )
            }
            if (!repository.deletePendingConfirmation(pending.id)) {
                running.remove(script.id, reservation)
                return ExecutionResult(
                    status = ScriptStatus.FAILED,
                    log = listOf("Не удалось надёжно использовать одноразовое подтверждение; действие не запускалось"),
                    durationMs = 0,
                    error = "PENDING_CONFIRMATION_CONSUME_FAILED"
                )
            }
            pendingForResume = pending
            approvedStepIdForResume = approvedStepId
            reservedExecution = reservation
        }

        val pending = checkNotNull(pendingForResume)
        val approvedStepId = checkNotNull(approvedStepIdForResume)
        val reservation = checkNotNull(reservedExecution)
        // runInternal normally releases the reservation itself. Keep an outer finally as
        // well: if the coroutine is cancelled before withContext(Dispatchers.IO) starts,
        // its body may never enter the inner try/finally.
        val executionStarted = AtomicBoolean(false)
        try {
            val result = runInternal(
                script,
                resume = true,
                confirmationHandler = { stepId, prompt ->
                    if (stepId == approvedStepId) true
                    else throw ConfirmationRequiredException(prompt, stepId)
                },
                reservedExecution = reservation,
                executionStarted = executionStarted
            )
            if (shouldRestoreConsumedConfirmation(executionStarted.get()) &&
                !repository.savePendingConfirmation(pending)
            ) {
                return result.copy(
                    status = ScriptStatus.FAILED,
                    error = "PENDING_CONFIRMATION_RECOVERY_FAILED",
                    log = result.log + "Не удалось восстановить подтверждение: выполнение не началось, но запись не сохранилась"
                )
            }
            return result
        } catch (cancelled: CancellationException) {
            // Cancellation before the engine boundary is known to be side-effect free.
            // Restore the same durable one-shot row so a transient lifecycle cancellation
            // cannot silently consume the user's approval. After engine entry, fail closed.
            if (shouldRestoreConsumedConfirmation(executionStarted.get()) &&
                !repository.savePendingConfirmation(pending)
            ) {
                // Do not expose workflow IDs or prompt contents in logs.
                Log.e("ScriptRunner", "Could not restore consumed confirmation before execution")
            }
            throw cancelled
        } finally {
            running.remove(script.id, reservation)
        }
    }

    /** Отклонить ожидающее действие: сценарий завершается как CANCELLED. */
    override fun rejectPending(script: ScriptDefinition): Boolean =
        withConfirmationDecisionLock(script.id, confirmationDecisionLocks) {
            // Claim the same per-script execution slot used by run(). A plain isRunning()
            // check has a TOCTOU window in which a run could start immediately after it.
            val rejectionGuard = AtomicBoolean(false)
            if (reserveExecutionSlot(running, script.id, rejectionGuard) == null) return@withConfirmationDecisionLock false
            try {
                val repository = ScriptRepository.getInstance(context)
                val pending = repository.listPendingConfirmations()
                    .firstOrNull { it.scriptId == script.id && it.confirmed == null }
                    ?: return@withConfirmationDecisionLock false

                // Clear the checkpoint before consuming the approval. If durable deletion
                // fails, the pending row remains recoverable. If consuming the row fails
                // after a successful clear, approval still fails closed because no valid
                // checkpoint exists; the user can retry rejection without replaying effects.
                if (!clearCheckpoint(script.id)) return@withConfirmationDecisionLock false
                if (!repository.deletePendingConfirmation(pending.id)) return@withConfirmationDecisionLock false

                recordExecution(
                    script,
                    ExecutionResult(
                        status = ScriptStatus.CANCELLED,
                        log = listOf("Отклонено пользователем: ${pending.prompt}"),
                        durationMs = 0
                    )
                )
                true
            } finally {
                running.remove(script.id, rejectionGuard)
            }
        }

    /**
     * Remove a stale approval only when its exact record belongs to a deleted workflow.
     * The checkpoint is cleared first so a failed record deletion can be retried safely.
     */
    fun discardOrphanedPendingConfirmation(confirmationId: String, scriptId: String): Boolean =
        withConfirmationDecisionLock(scriptId, confirmationDecisionLocks) {
            // A workflow can be deleted from the UI while an already-started execution is
            // still unwinding. Never clear its recovery state underneath an active runner.
            val cleanupGuard = AtomicBoolean(false)
            if (reserveExecutionSlot(running, scriptId, cleanupGuard) == null) return@withConfirmationDecisionLock false
            try {
                val repository = ScriptRepository.getInstance(context)
                if (repository.getScriptById(scriptId) != null) return@withConfirmationDecisionLock false
                val pending = repository.listPendingConfirmations()
                    .firstOrNull {
                        it.id == confirmationId &&
                            it.scriptId == scriptId &&
                            it.confirmed == null
                    } ?: return@withConfirmationDecisionLock false

                if (!clearCheckpoint(scriptId) || hasCheckpoint(scriptId)) return@withConfirmationDecisionLock false
                repository.deletePendingConfirmation(pending.id)
            } finally {
                running.remove(scriptId, cleanupGuard)
            }
        }

    // --- Checkpoints (SharedPreferences + Gson) ---

    private fun saveCheckpoint(
        script: ScriptDefinition,
        stepIndex: Int,
        variables: Map<String, ScriptValue>,
        completed: Set<String>,
        secretDerivedVariables: Set<String>,
        inFlightStepIds: Set<String>
    ) {
        val checkpoint = ExecutionCheckpoint(
            scriptId = script.id,
            stepIndex = stepIndex,
            variables = variables,
            completedStepIds = completed,
            secretDerivedVariables = secretDerivedVariables,
            workflowFingerprint = executionFingerprint(script),
            inFlightStepIds = inFlightStepIds
        )
        val checkpointKey = "cp_${script.id}"
        // Continuing after a failed durable checkpoint is unsafe. The previous checkpoint
        // may still be present and could replay a side effect that just completed, so first
        // try to durably remove it. If removal fails, overwrite it with a durable tombstone.
        // Resume already rejects missing or invalidated checkpoints.
        if (!prefs.putStringSync(checkpointKey, gson.toJson(checkpoint))) {
            val removed = prefs.removeSync(checkpointKey) && prefs.getString(checkpointKey, null) == null
            if (!removed) {
                prefs.putStringSync(checkpointKey, gson.toJson(checkpoint.copy(invalidated = true)))
            }
            // If storage is completely unavailable neither invalidation strategy can be
            // guaranteed; still stop execution and surface a typed checkpoint failure.
            // Never misreport this as a successful checkpoint write.
            throw CheckpointPersistenceException()
        }
        // The persistent lifecycle counter is committed only after the execution checkpoint
        // is durable. If metadata cannot be updated, stop before the next external side effect.
        if (onPersistentProgress?.invoke(script.id, completed.size) == false) {
            throw com.minis.aiautomationhub.persistent.PersistentProgressPersistenceException()
        }
    }

    /** True only when the encrypted checkpoint is structurally valid for this exact workflow. */
    fun hasVerifiedCheckpoint(script: ScriptDefinition): Boolean = loadCheckpoint(script) != null

    private fun loadCheckpoint(script: ScriptDefinition): ExecutionCheckpoint? {
        val stored = prefs.readStringResult("cp_${script.id}")
        if (!stored.readable) return null
        val json = stored.value ?: return null
        return try {
            val checkpoint = gson.fromJson(json, ExecutionCheckpoint::class.java) ?: return null
            // A parseable checkpoint is not necessarily a valid checkpoint. Bind it to
            // this exact workflow and a real top-level step before any resume can skip
            // or repeat side effects.
            if (!isCheckpointStructurallyValid(
                    checkpoint = checkpoint,
                    expectedScriptId = script.id,
                    expectedFingerprint = executionFingerprint(script),
                    stepCount = script.steps.size,
                    knownStepIds = collectKnownStepIdsIterative(script.steps),
                    workflowSteps = script.steps,
                    hasManualGraph = script.connections.values.any { it.isNotEmpty() } ||
                        script.connectionPorts.values.any { ports -> ports.values.any { it.isNotEmpty() } }
                )
            ) return null
            checkpoint
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Atomically reserve the script ID before a user-requested checkpoint reset.
     * This closes the UI check-then-clear race with a fresh/resumed run.
     */
    fun clearCheckpointIfIdle(scriptId: String): CheckpointResetResult =
        withConfirmationDecisionLock(scriptId, confirmationDecisionLocks) {
            // Share the decision lock with approve/reject/orphan cleanup. Otherwise reset
            // could clear the checkpoint between approval's validation and one-shot consume,
            // leaving a durable pending row that can never be resumed safely.
            val resetGuard = AtomicBoolean(false)
            if (reserveExecutionSlot(running, scriptId, resetGuard) == null) {
                return@withConfirmationDecisionLock CheckpointResetResult.ALREADY_RUNNING
            }
            try {
                val hasPendingConfirmation = ScriptRepository.getInstance(context)
                    .listPendingConfirmations()
                    .any { it.scriptId == scriptId && it.confirmed == null }
                if (!shouldAllowCheckpointReset(hasPendingConfirmation)) {
                    return@withConfirmationDecisionLock CheckpointResetResult.PENDING_CONFIRMATION
                }
                if (clearCheckpoint(scriptId)) CheckpointResetResult.CLEARED
                else CheckpointResetResult.STORAGE_UNAVAILABLE_OR_CLEAR_FAILED
            } finally {
                running.remove(scriptId, resetGuard)
            }
        }

    /** Clear a checkpoint only when encrypted storage confirms the removal durably. */
    fun clearCheckpoint(scriptId: String): Boolean {
        if (!prefs.isAvailable) return false
        val key = "cp_$scriptId"
        if (!prefs.removeSync(key)) return false
        val readBack = prefs.readStringResult(key)
        return readBack.readable && readBack.value == null
    }

    fun hasCheckpoint(scriptId: String): Boolean {
        val stored = prefs.readStringResult("cp_$scriptId")
        return checkpointExistsOrStorageUnavailable(storageAvailable = stored.readable, checkpointPresent = stored.value != null)
    }

    private fun formatTimestamp(epochMs: Long): String {
        val format = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", java.util.Locale.US)
        return format.format(java.util.Date(epochMs))
    }
}