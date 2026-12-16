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

/**
 * Чекпоинт выполнения для восстановления (resume).
 *
 * PC-11: прогресс хранится как множество завершённых шагов по их УСТОЙЧИВЫМ
 * UUID (не по индексу), поэтому resume корректен на любой глубине — включая
 * вложенные condition/loop/foreach. Индекс оставлен для совместимости
 * прежних записей и логов.
 */
data class ExecutionCheckpoint(
    val scriptId: String,
    val stepIndex: Int = 0,
    val variables: Map<String, ScriptValue> = emptyMap(),
    val completedStepIds: Set<String> = emptySet(),
    val secretDerivedVariables: Set<String> = emptySet(),
    /** Legacy checkpoints without a fingerprint are rejected rather than replayed. */
    val workflowFingerprint: String = "",
    /** False while a step may have produced an external side effect or inside repeated bodies. */
    val resumeSafe: Boolean = false
)

internal fun workflowFingerprint(script: ScriptDefinition): String {
    val snapshot = mapOf(
        "id" to script.id,
        "name" to script.name,
        "version" to script.version,
        "steps" to script.steps,
        "connections" to script.connections
    )
    val serialized = ModelGson.gson.toJson(snapshot)
    val digest = MessageDigest.getInstance("SHA-256")
        .digest(serialized.toByteArray(StandardCharsets.UTF_8))
    return digest.joinToString("") { byte -> "%02x".format(byte.toInt() and 0xff) }
}

internal fun hasUniqueStepIds(steps: List<ScriptStep>): Boolean {
    val ids = mutableSetOf<String>()
    fun visit(items: List<ScriptStep>): Boolean {
        for (step in items) {
            if (step.id.isBlank() || !ids.add(step.id)) return false
            val nested = when (step) {
                is ScriptStep.Condition -> step.onTrue + step.onFalse
                is ScriptStep.Foreach -> step.body
                is ScriptStep.Loop -> step.body
                is ScriptStep.UserConfirmation -> step.onConfirm + step.onCancel
                else -> emptyList()
            }
            if (!visit(nested)) return false
        }
        return true
    }
    return visit(steps)
}

internal fun hasConsistentTopLevelProgress(
    steps: List<ScriptStep>,
    stepIndex: Int,
    completedStepIds: Set<String>
): Boolean {
    if (stepIndex !in steps.indices) return false
    return steps.indices.all { index ->
        when {
            index < stepIndex -> steps[index].id in completedStepIds
            index > stepIndex -> steps[index].id !in completedStepIds
            else -> true
        }
    }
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
    private val maxHttpTimeoutMs: Long = 60_000L
) {

    private val variables = mutableMapOf<String, ScriptValue>()
    private val logLines = mutableListOf<String>()
    private val toolResults = mutableListOf<ToolResult>()
    private var stepCount = 0
    private var currentTopIndex = 0
    private val completedStepIds = mutableSetOf<String>()
    /** Переменные, значение которых получено из секрета — маскируются в логах/выводе. */
    private val secretDerivedVars = mutableSetOf<String>()
    private var checkpointStepInFlightDepth = 0
    private var nonResumableNestedDepth = 0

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
        secretDerivedVars.clear()
        logLines.clear()
        toolResults.clear()
        stepCount = 0
        completedStepIds.clear()
        checkpointStepInFlightDepth = 0
        nonResumableNestedDepth = 0

        // Stable IDs are the execution identity used by completion tracking. Reject
        // malformed graphs before running any side effect, not only during resume.
        if (!hasUniqueStepIds(script.steps)) {
            return ExecutionResult(
                status = ScriptStatus.FAILED,
                log = listOf("Сценарий содержит пустые или повторяющиеся ID шагов; выполнение остановлено"),
                durationMs = System.currentTimeMillis() - startTime,
                error = "INVALID_WORKFLOW_STEP_IDS"
            )
        }

        // Never reinterpret a checkpoint from another workflow or an impossible
        // position as a valid resume; doing so can skip or repeat external side effects.
        if (resumeFrom != null && (
                resumeFrom.scriptId != script.id ||
                resumeFrom.workflowFingerprint != workflowFingerprint(script) ||
                !resumeFrom.resumeSafe ||
                resumeFrom.stepIndex !in script.steps.indices ||
                resumeFrom.variables == null ||
                resumeFrom.completedStepIds == null ||
                resumeFrom.secretDerivedVariables == null ||
                !hasUniqueStepIds(script.steps) ||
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
            log("Ошибка: ${e.message}")
            ExecutionResult(
                status = ScriptStatus.FAILED,
                log = logLines.toList(),
                durationMs = System.currentTimeMillis() - startTime,
                error = e.message?.let { ExecutionLogPolicy.redactSensitiveText(it).take(ExecutionLogPolicy.MAX_LINE_CHARS) },
                toolResults = toolResults.toList()
            )
        } catch (e: CancellationException) {
            ExecutionResult(
                status = ScriptStatus.CANCELLED,
                log = logLines.toList(),
                durationMs = System.currentTimeMillis() - startTime,
                error = ExecutionLogPolicy.redactSensitiveText(e.message ?: "Выполнение отменено")
                    .take(ExecutionLogPolicy.MAX_LINE_CHARS),
                toolResults = toolResults.toList()
            )
        } catch (e: ConfirmationRequiredException) {
            // A confirmation pause is resumable only outside repeated bodies, whose
            // iteration cursor is not persisted. Commit a safe pre-action snapshot before
            // reporting WAITING_CONFIRMATION so approval can resume the exact workflow.
            if (nonResumableNestedDepth > 0 || checkpointStepInFlightDepth > 1) {
                log("Подтверждение внутри повторяемого тела нельзя безопасно восстановить")
                return ExecutionResult(
                    status = ScriptStatus.FAILED,
                    log = logLines.toList(),
                    durationMs = System.currentTimeMillis() - startTime,
                    error = "UNSAFE_CONFIRMATION_CHECKPOINT",
                    toolResults = toolResults.toList()
                )
            }
            val checkpointSaved = try {
                checkpointStepInFlightDepth = 0
                notifyCheckpoint(includeLegacyListener = false)
                true
            } catch (_: Exception) {
                false
            }
            if (!checkpointSaved) {
                return ExecutionResult(
                    status = ScriptStatus.FAILED,
                    log = logLines.toList() + "Не удалось сохранить безопасную контрольную точку для подтверждения",
                    durationMs = System.currentTimeMillis() - startTime,
                    error = "CHECKPOINT_PERSISTENCE_FAILED",
                    toolResults = toolResults.toList()
                )
            }
            log("Ожидается подтверждение: ${e.prompt}")
            ExecutionResult(
                status = ScriptStatus.WAITING_CONFIRMATION,
                log = logLines.toList(),
                durationMs = System.currentTimeMillis() - startTime,
                error = ExecutionLogPolicy.redactSensitiveText(e.prompt).take(ExecutionLogPolicy.MAX_LINE_CHARS),
                toolResults = toolResults.toList(),
                confirmationStepId = e.stepId
            )
        } catch (e: Exception) {
            // Unexpected host/adapter exceptions must become a recorded failure,
            // not escape the coroutine or leak exception text that may contain secrets.
            log("Ошибка: непредвиденная ошибка шага (${e.javaClass.simpleName})")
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

    private fun notifyCheckpoint(includeLegacyListener: Boolean = true) {
        val vars = variables.toMap()
        val completed = completedStepIds.toSet()
        if (includeLegacyListener) checkpointListener?.invoke(currentTopIndex, vars, completed)
        // The enclosing Loop/Foreach already persisted an unsafe marker. Rewriting the
        // encrypted checkpoint for every repeated body step adds I/O without making that
        // ambiguous mid-iteration state resumable.
        if (nonResumableNestedDepth == 0 && checkpointStepInFlightDepth <= 1) {
            checkpointStateListener?.invoke(
                currentTopIndex, vars, completed, secretDerivedVars.toSet(),
                resumeSafe = checkpointStepInFlightDepth == 0
            )
        }
    }

    private suspend fun executeSteps(
        steps: List<ScriptStep>,
        isBranch: Boolean = false,
        startIndex: Int = 0,
        trackCompletion: Boolean = true
    ) {
        steps.forEachIndexed { index, step ->
            // Stable IDs are used for one-shot steps. Repeated bodies disable completion
            // tracking and are never resumed from an ambiguous mid-iteration cursor.
            val alreadyCompleted = step.id in completedStepIds
            if (alreadyCompleted) return@forEachIndexed
            if (!isBranch && !alreadyCompleted) currentTopIndex = index
            if (!isBranch && index < startIndex) return@forEachIndexed

            stepCount++
            if (stepCount > MAX_STEPS_PER_RUN) {
                throw ScriptExecutionException("Превышен лимит шагов за запуск ($MAX_STEPS_PER_RUN)")
            }
            if (isCancelled()) {
                throw CancellationException("Выполнение отменено")
            }

            // Persist an unsafe marker before entering any step that may have side effects.
            // If storage fails, the action is not entered. If the process dies after the
            // action but before completion is committed, resume will fail closed.
            checkpointStepInFlightDepth++
            notifyCheckpoint(includeLegacyListener = false)
            executeStep(step)

            // A step that returned successfully is complete even if cancellation arrives
            // immediately afterwards; persisting this before observing cancellation avoids
            // replaying a completed external action.
            if (trackCompletion) completedStepIds.add(step.id)
            checkpointStepInFlightDepth--
            notifyCheckpoint()
            if (isCancelled()) {
                throw CancellationException("Выполнение отменено")
            }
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