package com.minis.aiautomationhub.script

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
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
typealias CheckpointStateListener = (stepIndex: Int, variables: Map<String, ScriptValue>, completedStepIds: Set<String>, secretDerivedVariables: Set<String>) -> Unit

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
 * PC-11: прогресс хранится как множество завершённых шагов по их УСТОЙЧИВЫМ
 * UUID (не по индексу). Повторяемые Loop/Foreach требуют курсора итерации;
 * если контрольная точка не содержит его, движок останавливает небезопасное
 * продолжение вместо пропуска действий. Индекс сохранён для совместимости.
 */
data class ExecutionCheckpoint(
    val scriptId: String,
    val stepIndex: Int = 0,
    val variables: Map<String, ScriptValue> = emptyMap(),
    val completedStepIds: Set<String> = emptySet(),
    val secretDerivedVariables: Set<String> = emptySet(),
    /** Hash of executable workflow content; legacy checkpoints without it fail closed. */
    val workflowFingerprint: String = ""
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
/**
 * The legacy checkpoint schema has no exact cursor for a partially executed nested
 * branch/container. Resuming by stable IDs can skip or repeat external side effects,
 * so reject checkpoints where child work completed but its enclosing branch did not.
 */
internal fun hasPartialNestedContainer(steps: List<ScriptStep>, completedStepIds: Set<String>): Boolean {
    fun allIds(items: List<ScriptStep>): Set<String> {
        val result = linkedSetOf<String>()
        fun visit(list: List<ScriptStep>) {
            list.forEach { step ->
                result += step.id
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
        return result
    }

    fun visit(items: List<ScriptStep>): Boolean = items.any { step ->
        val children = when (step) {
            is ScriptStep.Condition -> step.onTrue + step.onFalse
            is ScriptStep.UserConfirmation -> step.onConfirm + step.onCancel
            is ScriptStep.Loop -> step.body
            is ScriptStep.Foreach -> step.body
            else -> emptyList()
        }
        if (children.isEmpty()) false
        else {
            val partial = step.id !in completedStepIds &&
                allIds(children).any { it in completedStepIds }
            partial || visit(children)
        }
    }
    return visit(steps)
}

/** Compatibility helper for existing loop/foreach regression tests. */
internal fun hasPartialRepeatedContainer(steps: List<ScriptStep>, completedStepIds: Set<String>): Boolean =
    hasPartialNestedContainer(steps, completedStepIds)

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
    return ids.all { it.matches(Regex("^[A-Za-z0-9_.:-]{1,128}$")) } &&
        ids.size == ids.toSet().size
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
    private val maxHttpTimeoutMs: Long = 60_000L
) {

    private val variables = mutableMapOf<String, ScriptValue>()
    private val logLines = mutableListOf<String>()
    private val toolResults = mutableListOf<ToolResult>()
    private var stepCount = 0
    private var currentTopIndex = 0
    private var totalTopLevelSteps = 0
    private var topLevelStepIds: Set<String> = emptySet()
    private val completedStepIds = mutableSetOf<String>()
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
            this@ScriptEngine.executeSteps(steps, isBranch = true, trackCompletion = trackCompletion)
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

        // Step IDs are used by graph rendering, execution history and checkpoints.
        // Reject duplicates for fresh runs too, not only when resuming: otherwise
        // two side effects can share one identity and later appear as one completed step.
        if (!hasUniqueStepIds(script.steps)) {
            return ExecutionResult(
                status = ScriptStatus.FAILED,
                log = listOf("Сценарий содержит повторяющиеся ID шагов; выполнение остановлено до запуска действий"),
                durationMs = System.currentTimeMillis() - startTime,
                error = "INVALID_STEP_IDENTITIES"
            )
        }

        // Never reinterpret a checkpoint from another workflow or an impossible
        // position as a valid resume; doing so can skip or repeat external side effects.
        if (resumeFrom != null && (
                resumeFrom.scriptId != script.id ||
                !hasUniqueStepIds(script.steps) ||
                resumeFrom.workflowFingerprint != workflowFingerprint(script) ||
                resumeFrom.stepIndex !in script.steps.indices ||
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

        if (resumeFrom != null && hasPartialNestedContainer(script.steps, resumeFrom.completedStepIds)) {
            return ExecutionResult(
                status = ScriptStatus.FAILED,
                log = listOf("Контрольная точка находится внутри незавершённой вложенной ветки/цикла без точного курсора; продолжение остановлено, чтобы не пропустить и не повторить внешние действия"),
                durationMs = System.currentTimeMillis() - startTime,
                error = "UNSAFE_NESTED_CONTAINER_RESUME"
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
            log("Ошибка: ${e.message}")
            val diagnosis = StepErrorClassifier.classify(e, stepId = script.steps.getOrNull(currentTopIndex)?.id)
            log("Диагностика [${diagnosis.category}] transient=${diagnosis.isTransient}: ${diagnosis.explanation} | ${diagnosis.suggestedAction}")
            ExecutionResult(
                status = ScriptStatus.FAILED,
                log = logLines.toList(),
                durationMs = System.currentTimeMillis() - startTime,
                error = e.message,
                toolResults = toolResults.toList()
            )
        } catch (e: CancellationException) {
            // Preserve structured concurrency: cancellation of the caller/WorkManager
            // must propagate to the parent job. Only the engine's explicit cancel flag
            // is converted to a normal CANCELLED result while this coroutine is active.
            if (!currentCoroutineContext().isActive) throw e
            ExecutionResult(
                status = ScriptStatus.CANCELLED,
                log = logLines.toList(),
                durationMs = System.currentTimeMillis() - startTime,
                error = e.message ?: "Выполнение отменено",
                toolResults = toolResults.toList()
            )
        } catch (e: ConfirmationRequiredException) {
            // The prompt may contain page-derived or secret-derived text. Keep it in the
            // dedicated pending-confirmation record, not in the general execution log.
            log("Ожидается подтверждение пользователя для шага ${e.stepId}")
            val diagnosis = StepErrorClassifier.classify(e, stepId = e.stepId)
            log("Диагностика [${diagnosis.category}] transient=${diagnosis.isTransient}: ${diagnosis.explanation} | ${diagnosis.suggestedAction}")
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
            log("Диагностика [${diagnosis.category}] transient=${diagnosis.isTransient}: ${diagnosis.explanation} | ${diagnosis.suggestedAction}")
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
        checkpointStateListener?.invoke(currentTopIndex, vars, completed, secretDerivedVars.toSet())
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
            executeStep(step)
            // Emit completion only after the step returns successfully; UI must not
            // count a merely-started or failed step as completed.
            if (trackCompletion) context.log("✓ ${step.id.take(8)}")
            if (isBranch) {
                // Вложенные шаги (Condition ветка, тело Foreach/Loop с trackCompletion=true):
                // проверяем отмену ПЕРЕД добавлением в completedStepIds, чтобы
                // при отмене шаг не считался завершённым.
                if (isCancelled()) {
                    notifyCheckpoint()
                    throw kotlinx.coroutines.CancellationException("Выполнение отменено")
                }
                if (trackCompletion) {
                    completedStepIds.add(step.id)
                }
                notifyCheckpoint()
            } else {
                // Верхний уровень шага: добавляем в completedStepIds, сохраняем чекпоинт,
                // а затем проверяем отмену — шаг считается выполненным даже при отмене.
                if (trackCompletion) {
                    completedStepIds.add(step.id)
                }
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
        logLines.add(message)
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