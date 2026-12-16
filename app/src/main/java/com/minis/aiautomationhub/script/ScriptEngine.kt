package com.minis.aiautomationhub.script

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.yield
import java.nio.charset.StandardCharsets
import java.security.MessageDigest

/** Защита от бесконечных/ресурсоёмких циклов (паспорт §4.1). */
const val MAX_LOOP_ITERATIONS = 1000
const val MAX_COLLECTION_CHARS = 100_000
const val MAX_DELAY_MS = 24L * 60L * 60L * 1000L
const val DELAY_CANCEL_QUANTUM_MS = 50L
const val MAX_HTTP_RETRIES = 5
const val MAX_RETRY_DELAY_MS = 60_000L

/** Максимальное число шагов в одном запуске. */
const val MAX_STEPS_PER_RUN = 10_000

/**
 * Интерфейс запроса подтверждения пользователя (Compose-диалог в UI).
 * Фоновый режим (Worker) передаёт null — шаг [ScriptStep.UserConfirmation]
 * завершается явной ошибкой, а не выполняется скрытно.
 */
typealias UserConfirmationHandler = suspend (stepId: String, prompt: String) -> Boolean

/**
 * Интерфейс сохранения чекпоинта выполнения (паспорт §4.1 checkpoint/resume).
 * Вызывается перед каждым шагом верхнего уровня с текущим индексом и переменными.
 */
typealias CheckpointListener = (stepIndex: Int, variables: Map<String, ScriptValue>, completedStepIds: Set<String>) -> Unit
typealias CheckpointStateListener = (stepIndex: Int, variables: Map<String, ScriptValue>, completedStepIds: Set<String>, secretDerivedVariables: Set<String>, resumeSafe: Boolean) -> Unit

/** Immutable snapshot for real-time UI progress; contains IDs/types, never variable values or secrets. */
data class ScriptExecutionProgress(
    val currentStepId: String? = null,
    val currentStepType: String? = null,
    val completedStepIds: Set<String> = emptySet(),
    val totalSteps: Int = 0
)
typealias ExecutionProgressListener = (ScriptExecutionProgress) -> Unit

/**
 * Чекпоинт выполнения для восстановления (resume).
 *
 * PC-11: прогресс хранится по устойчивым ID завершённых шагов. Условные ветки
 * могут возобновляться по ID, но тела Foreach/Loop не сохраняют курсор итерации.
 * Поэтому контрольные точки внутри повторяемого тела помечаются небезопасными и
 * отклоняются при resume, чтобы не повторять внешние действия. Индекс оставлен
 * для совместимости прежних записей и логов.
 */
data class ExecutionCheckpoint(
    val scriptId: String,
    val stepIndex: Int = 0,
    val variables: Map<String, ScriptValue> = emptyMap(),
    val completedStepIds: Set<String> = emptySet(),
    val secretDerivedVariables: Set<String> = emptySet(),
    /** Hash of executable workflow content; legacy checkpoints without it fail closed. */
    val workflowFingerprint: String = "",
    /** False when the cursor is inside a repeated loop body and cannot be resumed safely. */
    val resumeSafe: Boolean = true
)

/**
 * Fingerprint the persisted workflow identity and execution definition, not only its
 * step list. A checkpoint must not survive a rename/version change or altered graph
 * metadata and then be mistaken for the same saved workflow snapshot.
 */
internal fun workflowFingerprint(script: ScriptDefinition): String {
    val workflowSnapshot = mapOf(
        "id" to script.id,
        "name" to script.name,
        "version" to script.version,
        "steps" to script.steps,
        "connections" to script.connections
    )
    val serialized = ModelGson.gson.toJson(workflowSnapshot)
    val digest = MessageDigest.getInstance("SHA-256")
        .digest(serialized.toByteArray(StandardCharsets.UTF_8))
    return digest.joinToString("") { byte -> "%02x".format(byte.toInt() and 0xff) }
}

/**
 * Stable step IDs are the resume cursor. Duplicate IDs make completion ambiguous
 * and could cause resume to skip multiple side effects, so reject such workflows.
 */
internal fun hasUniqueStepIds(steps: List<ScriptStep>): Boolean {
    val ids = mutableListOf<String>()
    fun visit(items: List<ScriptStep>) {
        for (step in items) {
            ids += step.id
            when (step) {
                is ScriptStep.Condition -> { visit(step.onTrue); visit(step.onFalse) }
                is ScriptStep.Foreach -> visit(step.body)
                is ScriptStep.Loop -> visit(step.body)
                is ScriptStep.UserConfirmation -> { visit(step.onConfirm); visit(step.onCancel) }
                else -> Unit
            }
        }
    }
    visit(steps)
    return ids.all { it.isNotBlank() } && ids.size == ids.toSet().size
}

/**
 * A checkpoint index is a top-level resume cursor. Every earlier top-level step
 * must be completed, and no step (including a nested step) owned by a later
 * top-level step may be marked complete. Otherwise resume could silently skip work.
 */
internal fun hasConsistentTopLevelProgress(
    steps: List<ScriptStep>,
    stepIndex: Int,
    completedStepIds: Set<String>
): Boolean {
    fun collectIds(items: List<ScriptStep>): Set<String> {
        val ids = linkedSetOf<String>()
        fun visit(current: List<ScriptStep>) {
            for (step in current) {
                ids += step.id
                when (step) {
                    is ScriptStep.Condition -> { visit(step.onTrue); visit(step.onFalse) }
                    is ScriptStep.Foreach -> visit(step.body)
                    is ScriptStep.Loop -> visit(step.body)
                    is ScriptStep.UserConfirmation -> { visit(step.onConfirm); visit(step.onCancel) }
                    else -> Unit
                }
            }
        }
        visit(items)
        return ids
    }

    if (stepIndex !in steps.indices) return false

    // The global completed-ID set must not claim work from mutually exclusive
    // branches. Otherwise a corrupt checkpoint could mark both sides of a Condition
    // complete and cause whichever side is actually selected to be skipped on resume.
    fun hasCompatibleBranchProgress(step: ScriptStep): Boolean {
        fun ids(items: List<ScriptStep>): Set<String> = collectIds(items)
        return when (step) {
            is ScriptStep.Condition -> {
                val trueProgress = ids(step.onTrue).intersect(completedStepIds).isNotEmpty()
                val falseProgress = ids(step.onFalse).intersect(completedStepIds).isNotEmpty()
                !(trueProgress && falseProgress) &&
                    step.onTrue.all(::hasCompatibleBranchProgress) &&
                    step.onFalse.all(::hasCompatibleBranchProgress)
            }
            is ScriptStep.UserConfirmation -> {
                val confirmProgress = ids(step.onConfirm).intersect(completedStepIds).isNotEmpty()
                val cancelProgress = ids(step.onCancel).intersect(completedStepIds).isNotEmpty()
                !(confirmProgress && cancelProgress) &&
                    step.onConfirm.all(::hasCompatibleBranchProgress) &&
                    step.onCancel.all(::hasCompatibleBranchProgress)
            }
            is ScriptStep.Foreach -> step.body.all(::hasCompatibleBranchProgress)
            is ScriptStep.Loop -> step.body.all(::hasCompatibleBranchProgress)
            else -> true
        }
    }

    // At every ordered step list, completed direct children must form a prefix.
    // The engine skips any ID already in completedStepIds, so a later child marked
    // complete while an earlier sibling is incomplete would silently skip that work.
    fun hasOrderedProgress(items: List<ScriptStep>): Boolean {
        var foundIncomplete = false
        for (step in items) {
            val complete = step.id in completedStepIds
            if (!complete) foundIncomplete = true
            else if (foundIncomplete) return false

            val nestedIsOrdered = when (step) {
                is ScriptStep.Condition ->
                    hasOrderedProgress(step.onTrue) && hasOrderedProgress(step.onFalse)
                is ScriptStep.UserConfirmation ->
                    hasOrderedProgress(step.onConfirm) && hasOrderedProgress(step.onCancel)
                is ScriptStep.Foreach -> hasOrderedProgress(step.body)
                is ScriptStep.Loop -> hasOrderedProgress(step.body)
                else -> true
            }
            if (!nestedIsOrdered) return false
        }
        return true
    }

    val topLevelCursorConsistent = steps.withIndex().all { (index, step) ->
        when {
            index < stepIndex -> step.id in completedStepIds
            index > stepIndex -> collectIds(listOf(step)).none { it in completedStepIds }
            else -> true
        }
    }
    return topLevelCursorConsistent &&
        hasOrderedProgress(steps) &&
        steps.all(::hasCompatibleBranchProgress)
}

/** Результат исполнения сценария. */
data class ExecutionResult(
    val status: ScriptStatus,
    val log: List<String> = emptyList(),
    val durationMs: Long = 0,
    val error: String? = null,
    val toolResults: List<ToolResult> = emptyList(),
    /** Exact step that paused for explicit user approval. */
    val confirmationStepId: String? = null
)

/** Движок исполнения сценариев. */
class ScriptEngine(
    private val host: ScriptHost,
    private val confirmationHandler: UserConfirmationHandler? = null,
    private val isCancelled: () -> Boolean = { false },
    private val checkpointListener: CheckpointListener? = null,
    private val checkpointStateListener: CheckpointStateListener? = null,
    private val progressListener: ExecutionProgressListener? = null,
    private val maxHttpTimeoutMs: Long = 60_000L,
    /** Called immediately before the first not-yet-completed step can cause side effects. */
    private val executionStartListener: (() -> Unit)? = null
) {

    private val variables = mutableMapOf<String, ScriptValue>()
    private val logLines = mutableListOf<String>()
    private val toolResults = mutableListOf<ToolResult>()
    private var stepCount = 0
    private var currentTopIndex = 0
    private var totalTopLevelSteps = 0
    private var topLevelStepIds: Set<String> = emptySet()
    private val completedStepIds = mutableSetOf<String>()
    /** Nested loop bodies have no durable iteration cursor; their checkpoints must fail closed. */
    private var nonResumableNestedDepth = 0
    private var executionStartNotified = false
    /** Durable fail-closed marker around every step that may have side effects. */
    private var checkpointStepInFlight = false
    /** Переменные, значение которых получено из секрета — маскируются в логах/выводе. */
    private val secretDerivedVars = mutableSetOf<String>()

    /** Контекст исполнения, передаваемый каждому шагу. */
    private val context = EngineToolContext()

    private inner class EngineToolContext : ToolExecutionContext {
        override val maxHttpTimeoutMs: Long get() = this@ScriptEngine.maxHttpTimeoutMs
        override val host: ScriptHost get() = this@ScriptEngine.host
        override val variables: MutableMap<String, ScriptValue> get() = this@ScriptEngine.variables
        override val confirmationHandler: UserConfirmationHandler? get() = this@ScriptEngine.confirmationHandler
        override fun isCancelled(): Boolean = this@ScriptEngine.isCancelled()
        override fun log(message: String) = this@ScriptEngine.log(message)
        override fun resolve(text: String): String = this@ScriptEngine.resolve(text)
        override fun resolveMasked(text: String): String = this@ScriptEngine.resolveMasked(text)
        override fun resolveValue(value: ScriptValue): ScriptValue = this@ScriptEngine.resolveValue(value)
        override fun displayValue(value: ScriptValue): String = this@ScriptEngine.displayValue(value)
        override fun trackSecretDerivation(name: String, rawValue: ScriptValue) =
            this@ScriptEngine.trackSecretDerivation(name, rawValue)
        override fun markSecretDerived(name: String) {
            this@ScriptEngine.secretDerivedVars.add(name)
        }
        override fun isSecretDerived(name: String): Boolean =
            this@ScriptEngine.secretDerivedVars.contains(name)
        override suspend fun executeNested(steps: List<ScriptStep>, trackCompletion: Boolean) {
            if (!trackCompletion) nonResumableNestedDepth++
            try {
                if (!trackCompletion) {
                    // Persist an unsafe marker before the first repeated-body action. Otherwise
                    // a crash before the body's first completion could leave the prior safe
                    // checkpoint and replay the whole loop on resume.
                    notifyCheckpoint()
                }
                this@ScriptEngine.executeSteps(steps, isBranch = true, trackCompletion = trackCompletion)
            } finally {
                if (!trackCompletion) nonResumableNestedDepth--
            }
        }
        override suspend fun saveCheckpoint() {
            this@ScriptEngine.notifyCheckpoint()
        }
    }

    suspend fun execute(
        script: ScriptDefinition,
        resumeFrom: ExecutionCheckpoint? = null
    ): ExecutionResult {
        val startTime = System.currentTimeMillis()
        variables.clear()
        nonResumableNestedDepth = 0
        executionStartNotified = false
        checkpointStepInFlight = false
        secretDerivedVars.clear()
        logLines.clear()
        toolResults.clear()
        stepCount = 0
        totalTopLevelSteps = script.steps.size
        topLevelStepIds = script.steps.map { it.id }.toSet()
        completedStepIds.clear()
        progressListener?.invoke(
            ScriptExecutionProgress(completedStepIds = emptySet(), totalSteps = totalTopLevelSteps)
        )

        // Never reinterpret a checkpoint from another workflow or an impossible
        // position as a valid resume; doing so can skip or repeat external side effects.
        if (resumeFrom != null && (
                resumeFrom.scriptId != script.id ||
                !hasUniqueStepIds(script.steps) ||
                resumeFrom.workflowFingerprint != workflowFingerprint(script) ||
                !resumeFrom.resumeSafe ||
                resumeFrom.stepIndex !in script.steps.indices ||
                !hasConsistentTopLevelProgress(script.steps, resumeFrom.stepIndex, resumeFrom.completedStepIds) ||
                resumeFrom.variables.keys.any { it.isBlank() } ||
                !resumeFrom.variables.keys.containsAll(resumeFrom.secretDerivedVariables) ||
                !collectKnownStepIds(script.steps).containsAll(resumeFrom.completedStepIds)
            )) {
            return ExecutionResult(
                status = ScriptStatus.FAILED,
                log = listOf("Контрольная точка не соответствует сценарию или содержит некорректное состояние; продолжение остановлено"),
                durationMs = System.currentTimeMillis() - startTime,
                error = "INVALID_RESUME_CHECKPOINT"
            )
        }

        // Resume: восстанавливаем переменные и множество завершённых шагов
        if (resumeFrom != null && resumeFrom.scriptId == script.id) {
            variables.putAll(resumeFrom.variables)
            completedStepIds.addAll(resumeFrom.completedStepIds)
            secretDerivedVars.addAll(resumeFrom.secretDerivedVariables)
            log("Возобновление: завершено шагов ${resumeFrom.completedStepIds.size}")
        }
        val startIndex = resumeFrom?.stepIndex ?: 0

        return try {
            executeSteps(script.steps, startIndex = startIndex)
            ExecutionResult(
                status = ScriptStatus.COMPLETED,
                log = logLines.toList(),
                durationMs = System.currentTimeMillis() - startTime,
                toolResults = toolResults.toList()
            )
        } catch (e: ScriptExecutionException) {
            // Exception messages may include resolved variables, server text, URLs, or secrets.
            // Keep the classifier's internal input, but never persist free-form details in logs/results.
            val diagnosis = StepErrorClassifier.classify(e, stepId = script.steps.getOrNull(currentTopIndex)?.id)
            log("Ошибка выполнения шага (подробности скрыты для защиты данных)")
            log("Диагностика [${diagnosis.category}] transient=${diagnosis.isTransient}")
            ExecutionResult(
                status = ScriptStatus.FAILED,
                log = logLines.toList(),
                durationMs = System.currentTimeMillis() - startTime,
                error = "STEP_EXECUTION_FAILED",
                toolResults = toolResults.toList()
            )
        } catch (_: CancellationException) {
            ExecutionResult(
                status = ScriptStatus.CANCELLED,
                log = logLines.toList(),
                durationMs = System.currentTimeMillis() - startTime,
                error = "EXECUTION_CANCELLED",
                toolResults = toolResults.toList()
            )
        } catch (e: ConfirmationRequiredException) {
            // The prompt may contain page-derived or secret-derived text. Keep it in the
            // dedicated pending-confirmation record, not in the general execution log.
            log("Ожидается подтверждение пользователя для шага ${e.stepId}")
            val diagnosis = StepErrorClassifier.classify(e, stepId = e.stepId)
            log("Диагностика [${diagnosis.category}] transient=${diagnosis.isTransient}")
            ExecutionResult(
                status = ScriptStatus.WAITING_CONFIRMATION,
                log = logLines.toList(),
                durationMs = System.currentTimeMillis() - startTime,
                error = e.prompt,
                toolResults = toolResults.toList(),
                confirmationStepId = e.stepId
            )
        } catch (e: Exception) {
            // Unexpected host/adapter exceptions must become a recorded failure,
            // not escape the coroutine or leak exception text that may contain secrets.
            log("Ошибка: непредвиденная ошибка шага (${e.javaClass.simpleName})")
            val diagnosis = StepErrorClassifier.classify(e, stepId = script.steps.getOrNull(currentTopIndex)?.id)
            log("Диагностика [${diagnosis.category}] transient=${diagnosis.isTransient}")
            ExecutionResult(
                status = ScriptStatus.FAILED,
                log = logLines.toList(),
                durationMs = System.currentTimeMillis() - startTime,
                error = "UNEXPECTED_STEP_ERROR",
                toolResults = toolResults.toList()
            )
        }
    }

    /** Collect every stable step ID, including nested branch and loop bodies. */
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

    private fun notifyCheckpoint() {
        val vars = variables.toMap()
        val completed = completedStepIds.toSet()
        checkpointListener?.invoke(currentTopIndex, vars, completed)
        checkpointStateListener?.invoke(
            currentTopIndex, vars, completed, secretDerivedVars.toSet(),
            resumeSafe = nonResumableNestedDepth == 0 && !checkpointStepInFlight
        )
    }

    private suspend fun executeSteps(
        steps: List<ScriptStep>,
        isBranch: Boolean = false,
        startIndex: Int = 0,
        trackCompletion: Boolean = true
    ) {
        steps.forEachIndexed { index, step ->
            // PC-11: пропуск по УСТОЙЧИВОМУ UUID — работает на любой глубине
            // (top-level, condition-ветки), но НЕ внутри тела Foreach/Loop,
            // где тело выполняется многократно.
            val alreadyCompleted = step.id in completedStepIds
            if (alreadyCompleted) return@forEachIndexed
            if (!isBranch && !alreadyCompleted) currentTopIndex = index
            if (!isBranch && index < startIndex) return@forEachIndexed

            stepCount++
            if (stepCount > MAX_STEPS_PER_RUN) {
                throw ScriptExecutionException("Превышен лимит шагов за запуск ($MAX_STEPS_PER_RUN)")
            }
            if (isCancelled()) {
                throw kotlinx.coroutines.CancellationException("Выполнение отменено")
            }
            // Живой лог выполнения: каждый запущенный шаг фиксируется с id и типом,
            // чтобы UI мог отрисовать прогресс и состояния шагов в реальном времени.
            context.log("▶ ${step.id.take(8)} ${step::class.simpleName}")
            progressListener?.invoke(
                ScriptExecutionProgress(
                    currentStepId = step.id,
                    currentStepType = step::class.simpleName,
                    completedStepIds = completedStepIds.filterTo(mutableSetOf()) { it in topLevelStepIds },
                    totalSteps = totalTopLevelSteps
                )
            )
            // For resumed approvals, distinguish preflight/cancellation from a step
            // that may have performed an external side effect. Mark immediately before
            // entering the first not-yet-completed step; skipped completed steps do not count.
            if (!executionStartNotified) {
                executionStartNotified = true
                executionStartListener?.invoke()
            }
            // Persist an unsafe in-flight marker BEFORE entering a step. If the process
            // dies after an external side effect but before the completion checkpoint,
            // resume must refuse to replay this step. If this write fails, execution
            // stops before the step is entered.
            checkpointStepInFlight = true
            notifyCheckpoint()
            executeStep(step)
            // Emit completion only after the step returns successfully; UI must not
            // count a merely-started or failed step as completed.
            if (trackCompletion) context.log("✓ ${step.id.take(8)}")
            if (isBranch) {
                // executeStep returned successfully, so persist completion before honoring
                // cancellation. Otherwise a nested side effect could finish, cancellation
                // could arrive, and the checkpoint would omit the step and replay it on resume.
                if (trackCompletion) {
                    completedStepIds.add(step.id)
                }
                checkpointStepInFlight = false
                notifyCheckpoint()
                if (isCancelled()) {
                    throw kotlinx.coroutines.CancellationException("Выполнение отменено")
                }
            } else {
                // Верхний уровень шага: добавляем в completedStepIds, сохраняем чекпоинт,
                // а затем проверяем отмену — шаг считается выполненным даже при отмене.
                if (trackCompletion) {
                    completedStepIds.add(step.id)
                }
                checkpointStepInFlight = false
                notifyCheckpoint()
                if (isCancelled()) {
                    throw kotlinx.coroutines.CancellationException("Выполнение отменено")
                }
            }
            progressListener?.invoke(
                ScriptExecutionProgress(
                    completedStepIds = completedStepIds.filterTo(mutableSetOf()) { it in topLevelStepIds },
                    totalSteps = totalTopLevelSteps
                )
            )
            yield()
        }
    }

    private suspend fun executeStep(step: ScriptStep): ToolResult {
        val result = step.executeTool(context)
        toolResults.add(result)
        return result
    }

    private fun trackSecretDerivation(name: String, raw: ScriptValue) {
        val text = (raw as? ScriptValue.Str)?.value
        val tainted = text != null && (
            SECRET_PATTERN.containsMatchIn(text) ||
                VARIABLE_PATTERN.findAll(text).any { it.groupValues[1] in secretDerivedVars }
            )
        // Reassignment must replace the previous taint state, not only add taint.
        // Otherwise a public value remains masked forever after a secret was overwritten.
        if (tainted) secretDerivedVars.add(name) else secretDerivedVars.remove(name)
    }

    private fun displayValue(value: ScriptValue): String = when (value) {
        is ScriptValue.Str -> resolveMasked(value.value)
        else -> value.toLogString()
    }

    /**
     * PC-09: resolve с маскировкой секретов.
     * Переменные подставляются значениями; {{secret:NAME}} -> "***" (без раскрытия).
     * Используется для любых текстов, покидающих движок (уведомление, история, prompt).
     */
    private fun resolveMasked(text: String): String {
        var masked = text
        SECRET_PATTERN.findAll(text).forEach { match ->
            val name = match.groupValues[1]
            val known = host.resolveSecret(name) != null
            val display = if (known) "***" else "{{не задан}}"
            masked = masked.replace(match.value, display)
        }
        // Переменные, производные от секретов, тоже маскируются.
        VARIABLE_PATTERN.findAll(masked).forEach { match ->
            val name = match.groupValues[1]
            if (name in secretDerivedVars) masked = masked.replace(match.value, "***")
        }
        return resolve(masked)
    }

    private fun resolve(text: String): String {
        if (text.isEmpty()) return text
        var result = text
        // Секреты
        SECRET_PATTERN.findAll(result).forEach { match ->
            val name = match.groupValues[1]
            val secretValue = host.resolveSecret(name)
                ?: if (host.isSecretCorrupted(name)) {
                    throw ScriptExecutionException(
                        "Секрет '$name' повреждён или недоступен (ошибка хранилища). " +
                            "Пересоздайте секрет на экране «Секреты»."
                    )
                } else ""
            result = result.replace(match.value, secretValue)
        }
        // Переменные
        VARIABLE_PATTERN.findAll(result).forEach { match ->
            val name = match.groupValues[1]
            val value = variables[name]?.toDisplayString() ?: ""
            result = result.replace(match.value, value)
        }
        return result
    }

    private fun resolveValue(value: ScriptValue): ScriptValue = when (value) {
        is ScriptValue.Str -> ScriptValue.Str(resolve(value.value))
        else -> value
    }

    private fun log(message: String) {
        ExecutionLogPolicy.appendBounded(logLines, message)
    }

    private fun ScriptValue.toDisplayString(): String = when (this) {
        is ScriptValue.Str -> value
        is ScriptValue.Num -> if (value % 1.0 == 0.0) value.toLong().toString() else value.toString()
        is ScriptValue.Bool -> value.toString()
        is ScriptValue.JsonNull -> ""
    }

    companion object {
        private val VARIABLE_PATTERN = Regex("""\{\{([A-Za-z_][A-Za-z0-9_]*)}}""")
        private val SECRET_PATTERN = Regex("""\{\{secret:([^}]+)}}""")
    }
}

/** Ошибка исполнения сценария. */
class ScriptExecutionException(message: String) : Exception(message)

/**
 * Требуется подтверждение пользователя (шаг [ScriptStep.UserConfirmation])
 * в среде без UI-обработчика (фон). Сценарий приостанавливается,
 * чекпоинт сохраняется для возобновления после решения пользователя.
 */
class ConfirmationRequiredException(
    val prompt: String,
    val stepId: String?
) : Exception("Требуется подтверждение пользователя: $prompt")