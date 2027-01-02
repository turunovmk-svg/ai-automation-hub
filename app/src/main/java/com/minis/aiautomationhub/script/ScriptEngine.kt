package com.minis.aiautomationhub.script

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.yield
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex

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
typealias CheckpointStateListener = (stepIndex: Int, variables: Map<String, ScriptValue>, completedStepIds: Set<String>, secretDerivedVariables: Set<String>, inFlightStepIds: Set<String>) -> Unit

/**
 * Чекпоинт выполнения для восстановления (resume).
 *
 * PC-11: прогресс хранится как множество завершённых шагов по их УСТОЙЧИВЫМ
 * UUID (не по индексу), поэтому resume корректен на любой глубине — включая
 * вложенные condition/loop/foreach. Для линейного выполнения stepIndex сохраняет
 * прежнюю семантику; в ручном графе с условиями он указывает на выбранный
 * следующий узел, а steps.size означает терминальную позицию после последнего узла.
 */
data class ExecutionCheckpoint(
    val scriptId: String,
    val stepIndex: Int = 0,
    val variables: Map<String, ScriptValue> = emptyMap(),
    val completedStepIds: Set<String> = emptySet(),
    val secretDerivedVariables: Set<String> = emptySet(),
    /** Fingerprint of executable workflow configuration; null means legacy/untrusted checkpoint. */
    val workflowFingerprint: String? = null,
    /** Durable tombstone: this checkpoint must never be resumed, even if deletion failed. */
    val invalidated: Boolean = false,
    /** Steps whose outcome may be ambiguous if the process stopped mid-execution. */
    val inFlightStepIds: Set<String> = emptySet()
)

/**
 * Honest evidence summary. A successful tool response is not itself proof that the
 * user's intended postcondition holds; until a verifier supplies evidence, successful
 * actions remain explicitly unverified.
 */
data class ExecutionVerificationSummary(
    val attemptedStepIds: Set<String> = emptySet(),
    val completedStepIds: Set<String> = emptySet(),
    val failedStepIds: Set<String> = emptySet(),
    val verifiedStepIds: Set<String> = emptySet(),
    val unverifiedStepIds: Set<String> = emptySet(),
    val ambiguousStepIds: Set<String> = emptySet(),
    val note: String = "Постусловия не проверены независимым проверяющим."
)

/** Результат исполнения сценария. */
data class ExecutionResult(
    val status: ScriptStatus,
    val log: List<String> = emptyList(),
    val durationMs: Long = 0,
    val error: String? = null,
    val toolResults: List<ToolResult> = emptyList(),
    /** Exact step that paused for explicit user approval. */
    val confirmationStepId: String? = null,
    val verification: ExecutionVerificationSummary = ExecutionVerificationSummary()
)

/**
 * Optional independent postcondition verifier. Return true only when the intended state was
 * independently observed, false when verification disproves the result, and null when the
 * verifier cannot establish the outcome. A successful tool response alone is never evidence.
 */
fun interface StepPostconditionVerifier {
    suspend fun verify(step: ScriptStep, result: ToolResult, context: ToolExecutionContext): Boolean?
}

/** Движок исполнения сценариев. */
class ScriptEngine(
    private val host: ScriptHost,
    private val confirmationHandler: UserConfirmationHandler? = null,
    private val isCancelled: () -> Boolean = { false },
    private val checkpointListener: CheckpointListener? = null,
    private val checkpointStateListener: CheckpointStateListener? = null,
    private val maxHttpTimeoutMs: Long = 60_000L,
    private val postconditionVerifier: StepPostconditionVerifier? = null
) {

    /** Execution mutates engine-wide state; concurrent calls must never share that state. */
    private val executionMutex = Mutex()

    private val variables = mutableMapOf<String, ScriptValue>()
    private val logLines = mutableListOf<String>()
    private val toolResults = mutableListOf<ToolResult>()
    private var stepCount = 0
    private var currentTopIndex = 0
    private val completedStepIds = mutableSetOf<String>()
    /** Steps with a checked deterministic postcondition in the current run. */
    private val verifiedStepIds = mutableSetOf<String>()
    /** Persisted before invoking each step; non-empty checkpoints fail closed on resume. */
    private val inFlightStepIds = mutableSetOf<String>()
    /** Nested controls inside a repeated body must inherit its non-resumable iteration scope. */
    private var repeatedExecutionDepth = 0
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
            val engine = this@ScriptEngine
            val repeatedScope = engine.repeatedExecutionDepth > 0 || !trackCompletion
            if (!trackCompletion) engine.repeatedExecutionDepth++
            try {
                engine.executeSteps(
                    steps,
                    isBranch = true,
                    trackCompletion = trackCompletion && !repeatedScope
                )
            } finally {
                if (!trackCompletion) engine.repeatedExecutionDepth--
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
        executionMutex.lock()
        try {
            return executeLocked(script, resumeFrom)
        } finally {
            executionMutex.unlock()
        }
    }

    /** All mutable execution state below is protected by [executionMutex]. */
    private suspend fun executeLocked(
        script: ScriptDefinition,
        resumeFrom: ExecutionCheckpoint?
    ): ExecutionResult {
        val startTime = System.currentTimeMillis()
        variables.clear()
        secretDerivedVars.clear()
        logLines.clear()
        toolResults.clear()
        stepCount = 0
        completedStepIds.clear()
        verifiedStepIds.clear()
        inFlightStepIds.clear()
        // Keep reusable engine instances from inheriting a stale nested-loop scope.
        repeatedExecutionDepth = 0

        // Step IDs are the durable identity used by checkpoints. A duplicate anywhere
        // in nested control flow aliases two distinct actions and can make resume skip
        // work or repeat side effects. Reject malformed workflows before the first host call.
        if (!hasUniqueStepIdsIterative(script.steps)) {
            return ExecutionResult(
                status = ScriptStatus.FAILED,
                log = listOf("Сценарий содержит повторяющиеся идентификаторы шагов; выполнение остановлено до внешних действий"),
                durationMs = System.currentTimeMillis() - startTime,
                error = "DUPLICATE_STEP_IDS"
            )
        }

        val hasManualGraph = hasManualConnections(script)
        // Structured controls own their nested execution semantics (including loop
        // iteration and confirmation checkpoints). Do not reinterpret their edges as
        // a flat graph until those control nodes have a dedicated graph interpreter.
        if (hasManualGraph && script.steps.any {
                it is ScriptStep.Loop || it is ScriptStep.Foreach ||
                    it is ScriptStep.UserConfirmation ||
                    (it is ScriptStep.Condition && (
                        it.onTrue.isNotEmpty() || it.onFalse.isNotEmpty() ||
                            !script.connectionPorts[it.id].orEmpty().keys.containsAll(setOf("true", "false"))
                    ))
            }) {
            return ExecutionResult(
                status = ScriptStatus.FAILED,
                log = listOf("Запуск остановлен: ручной граф поддерживает условия только через порты TRUE/FALSE; циклы, подтверждения и вложенные ветки требуют структурного выполнения"),
                durationMs = System.currentTimeMillis() - startTime,
                error = "UNSUPPORTED_STRUCTURED_GRAPH"
            )
        }

        // Legacy graph checkpoints stored the index of the just-completed node.
        // New checkpoints store the continuation index. A legacy checkpoint whose
        // indexed node is already complete has ambiguous branch state and must fail closed.
        if (resumeFrom != null && hasManualGraph && script.steps.any { it is ScriptStep.Condition } &&
            resumeFrom.stepIndex in script.steps.indices &&
            resumeFrom.completedStepIds?.contains(script.steps[resumeFrom.stepIndex].id) == true
        ) {
            return ExecutionResult(
                status = ScriptStatus.FAILED,
                log = listOf("Устаревшая контрольная точка графа не содержит надёжной позиции продолжения; повтор внешних действий запрещён"),
                durationMs = System.currentTimeMillis() - startTime,
                error = "UNSAFE_CONDITIONAL_GRAPH_RESUME"
            )
        }

        val terminalConditionalGraphCheckpoint = resumeFrom != null &&
            hasManualGraph && script.steps.any { it is ScriptStep.Condition } &&
            resumeFrom.stepIndex == script.steps.size &&
            script.steps.any { step ->
                resumeFrom.completedStepIds?.contains(step.id) == true &&
                    script.connections[step.id].orEmpty().isEmpty() &&
                    script.connectionPorts[step.id].orEmpty().values.all { it.isEmpty() }
            }

        // Never reinterpret a checkpoint from another workflow or an impossible
        // position as a valid resume; doing so can skip or repeat external side effects.
        if (resumeFrom != null && (
                resumeFrom.invalidated ||
                resumeFrom.scriptId != script.id ||
                resumeFrom.workflowFingerprint == null ||
                resumeFrom.workflowFingerprint != executionFingerprint(script) ||
                (resumeFrom.stepIndex !in script.steps.indices && !terminalConditionalGraphCheckpoint) ||
                resumeFrom.variables == null ||
                resumeFrom.completedStepIds == null ||
                resumeFrom.secretDerivedVariables == null ||
                resumeFrom.inFlightStepIds == null ||
                resumeFrom.variables.keys.any { it.isBlank() } ||
                !resumeFrom.variables.keys.containsAll(resumeFrom.secretDerivedVariables) ||
                !collectKnownStepIdsIterative(script.steps).containsAll(resumeFrom.completedStepIds) ||
                (resumeFrom.inFlightStepIds.isEmpty() && !isCompletedProgressConsistent(
                    script.steps,
                    resumeFrom.completedStepIds,
                    allowNonSequentialTopLevel = hasManualGraph
                ))
            )) {
            return ExecutionResult(
                status = ScriptStatus.FAILED,
                log = listOf("Контрольная точка не соответствует сценарию или содержит некорректное состояние; продолжение остановлено"),
                durationMs = System.currentTimeMillis() - startTime,
                error = "INVALID_RESUME_CHECKPOINT"
            )
        }

        // A legacy checkpoint records nested step IDs but not the active loop iteration.
        // Resuming an incomplete loop would replay earlier external side effects. Fail closed
        // until iteration-scoped checkpoint state is available instead of silently duplicating work.
        if (resumeFrom != null) {
            // stepIndex is a top-level continuation index. Use the index
            // supplied by the traversal rather than searching the list again for
            // every candidate (quadratic on large imported workflows).
            val activeLoopIndex = script.steps.withIndex().firstOrNull { (index, step) ->
                index == resumeFrom.stepIndex &&
                    (step is ScriptStep.Foreach || step is ScriptStep.Loop) &&
                    step.id !in resumeFrom.completedStepIds
            }?.index ?: -1
            if (activeLoopIndex >= 0) {
                return ExecutionResult(
                    status = ScriptStatus.FAILED,
                    log = listOf("Возобновление внутри незавершённого цикла остановлено: контрольная точка не содержит номер итерации, повтор действий небезопасен"),
                    durationMs = System.currentTimeMillis() - startTime,
                    error = "UNSAFE_CONTROL_FLOW_RESUME"
                )
            }
        }

        // Resume: восстанавливаем переменные и множество завершённых шагов
        if (resumeFrom != null && resumeFrom.scriptId == script.id) {
            variables.putAll(resumeFrom.variables)
            completedStepIds.addAll(resumeFrom.completedStepIds)
            secretDerivedVars.addAll(resumeFrom.secretDerivedVariables)
            if (resumeFrom.inFlightStepIds.isNotEmpty()) {
                return ExecutionResult(
                    status = ScriptStatus.FAILED,
                    log = listOf("Возобновление остановлено: исход одного или нескольких шагов не подтверждён; возможен внешний побочный эффект."),
                    durationMs = System.currentTimeMillis() - startTime,
                    error = "AMBIGUOUS_IN_FLIGHT_STEP"
                )
            }
            log("Возобновление: завершено шагов ${resumeFrom.completedStepIds.size}")
        }
        val startIndex = resumeFrom?.stepIndex ?: 0

        return try {
            if (hasManualGraph && script.steps.any { it is ScriptStep.Condition }) {
                executeConditionalGraph(script, resumeFrom?.stepIndex ?: 0)
            } else if (hasManualGraph) {
                executeConnectedLeafGraph(script)
            } else {
                executeSteps(script.steps, startIndex = startIndex)
            }
            ExecutionResult(
                status = ScriptStatus.COMPLETED,
                log = logLines.toList(),
                durationMs = System.currentTimeMillis() - startTime,
                toolResults = toolResults.toList(),
                verification = verificationSummary()
            )
        } catch (e: ScriptExecutionException) {
            log("Ошибка: ${e.message}")
            ExecutionResult(
                status = ScriptStatus.FAILED,
                log = logLines.toList(),
                durationMs = System.currentTimeMillis() - startTime,
                error = e.message,
                toolResults = toolResults.toList()
            )
        } catch (e: CancellationException) {
            ExecutionResult(
                status = ScriptStatus.CANCELLED,
                log = logLines.toList(),
                durationMs = System.currentTimeMillis() - startTime,
                error = e.message ?: "Выполнение отменено",
                toolResults = toolResults.toList()
            )
        } catch (e: CheckpointPersistenceException) {
            log("Ошибка: контрольная точка не сохранена; продолжение небезопасно")
            ExecutionResult(
                status = ScriptStatus.FAILED,
                log = logLines.toList(),
                durationMs = System.currentTimeMillis() - startTime,
                error = "CHECKPOINT_PERSISTENCE_FAILED",
                toolResults = toolResults.toList()
            )
        } catch (e: ConfirmationRequiredException) {
            if (inFlightStepIds.isNotEmpty()) {
                // A nested control-flow parent is still in-flight. Reporting a resumable
                // confirmation would create an approval that cannot safely resume. Fail
                // closed and require the user to restructure/restart the workflow.
                log("Подтверждение внутри незавершённой ветки не может быть безопасно возобновлено")
                ExecutionResult(
                    status = ScriptStatus.FAILED,
                    log = logLines.toList(),
                    durationMs = System.currentTimeMillis() - startTime,
                    error = "AMBIGUOUS_IN_FLIGHT_STEP",
                    toolResults = toolResults.toList()
                )
            } else {
                log("Ожидается подтверждение: ${e.prompt}")
                ExecutionResult(
                    status = ScriptStatus.WAITING_CONFIRMATION,
                    log = logLines.toList(),
                    durationMs = System.currentTimeMillis() - startTime,
                    error = e.prompt,
                    toolResults = toolResults.toList(),
                    confirmationStepId = e.stepId
                )
            }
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

    private fun hasManualConnections(script: ScriptDefinition): Boolean =
        script.connections.values.any { it.isNotEmpty() } ||
            script.connectionPorts.values.any { ports -> ports.values.any { it.isNotEmpty() } }

    /**
     * Executes a manual graph containing top-level conditions.
     *
     * The graph is fully validated before the first host call. Conditions route
     * through their named TRUE/FALSE ports; ordinary nodes use OUT. This initial
     * interpreter intentionally requires a single successor per port and forbids
     * joins/cycles, which makes branch execution deterministic and prevents a join
     * from running before all selected predecessors have completed.
     */
    private suspend fun executeConditionalGraph(script: ScriptDefinition, startStepIndex: Int = 0) {
        val steps = script.steps
        if (steps.isEmpty()) throw ScriptExecutionException("Граф пуст")
        val indexById = linkedMapOf<String, Int>()
        steps.forEachIndexed { index, step ->
            if (indexById.put(step.id, index) != null) {
                throw ScriptExecutionException("Дубликат идентификатора шага в графе")
            }
            if (step is ScriptStep.Loop || step is ScriptStep.Foreach ||
                step is ScriptStep.UserConfirmation ||
                (step is ScriptStep.Condition && (step.onTrue.isNotEmpty() || step.onFalse.isNotEmpty()))) {
                throw ScriptExecutionException("Узел требует структурного выполнения и не поддерживается ручным графом")
            }
        }

        val ports = linkedMapOf<String, MutableMap<String, List<String>>>()
        script.connections.forEach { (from, targets) ->
            if (from !in indexById) throw ScriptExecutionException("Связь графа начинается с неизвестного шага")
            if (targets.isNotEmpty()) {
                if (steps[indexById.getValue(from)] is ScriptStep.Condition) {
                    throw ScriptExecutionException("Условие должно использовать отдельные порты true/false")
                }
                ports.getOrPut(from) { linkedMapOf() }["out"] = targets
            }
        }
        script.connectionPorts.forEach { (from, byPort) ->
            if (from !in indexById) throw ScriptExecutionException("Связь графа начинается с неизвестного шага")
            val isCondition = steps[indexById.getValue(from)] is ScriptStep.Condition
            byPort.forEach { (port, targets) ->
                if (targets.isEmpty()) return@forEach
                val allowed = if (isCondition) setOf("true", "false") else setOf("out")
                if (port !in allowed) throw ScriptExecutionException("Недопустимый выходной порт '$port'")
                if (targets.size != 1) throw ScriptExecutionException("Каждый выходной порт должен вести ровно к одному следующему узлу")
                val byPortMap = ports.getOrPut(from) { linkedMapOf() }
                val mergedTargets = (byPortMap[port].orEmpty() + targets).distinct()
                if (mergedTargets.size > 1) {
                    throw ScriptExecutionException("Каждый выходной порт должен вести ровно к одному следующему узлу")
                }
                byPortMap[port] = mergedTargets
            }
        }

        ports.forEach { (from, byPort) ->
            byPort.values.flatten().forEach { target ->
                if (target !in indexById) throw ScriptExecutionException("Связь графа указывает на неизвестный шаг")
                if (target == from) throw ScriptExecutionException("Самосвязь графа запрещена")
            }
        }
        // Require a single incoming edge across both condition branches. This
        // avoids ambiguous join semantics until execution checkpoints can record
        // the active path and its pending predecessors.
        val incoming = mutableMapOf<String, Int>()
        ports.values.flatMap { it.values.flatten() }.forEach { target ->
            incoming[target] = (incoming[target] ?: 0) + 1
            if (incoming.getValue(target) > 1) {
                throw ScriptExecutionException("Слияние ветвей пока не поддерживается ручным графом")
            }
        }

        // Validate the union of both branches iteratively before any side effect.
        // An editor/imported graph can be much deeper than the JVM call stack;
        // recursive DFS would turn malformed input into a StackOverflowError.
        val color = mutableMapOf<String, Int>()
        val traversal = ArrayDeque<Pair<String, Boolean>>()
        traversal.addLast(steps.first().id to false)
        while (traversal.isNotEmpty()) {
            val (id, exiting) = traversal.removeLast()
            if (exiting) {
                color[id] = 2
                continue
            }
            when (color[id]) {
                1 -> throw ScriptExecutionException("Обнаружен цикл в ручном графе; выполнение остановлено")
                2 -> continue
            }
            color[id] = 1
            traversal.addLast(id to true)
            val step = steps[indexById.getValue(id)]
            val next = ports[id]
            val targets = if (step is ScriptStep.Condition) {
                listOfNotNull(next?.get("true"), next?.get("false")).flatten()
            } else {
                next?.get("out").orEmpty()
            }
            // Reverse insertion preserves the old recursive DFS visit order.
            targets.asReversed().forEach { target ->
                if (color[target] == 1) {
                    throw ScriptExecutionException("Обнаружен цикл в ручном графе; выполнение остановлено")
                }
                if (color[target] != 2) traversal.addLast(target to false)
            }
        }
        if (color.size != steps.size) {
            throw ScriptExecutionException("Ручной граф содержит недостижимые узлы")
        }

        var currentId: String? = steps.getOrNull(startStepIndex)?.id
        val visited = linkedSetOf<String>()
        val pendingBudget = steps.size
        if (pendingBudget > MAX_STEPS_PER_RUN - stepCount) {
            throw ScriptExecutionException("Превышен лимит шагов за запуск ($MAX_STEPS_PER_RUN)")
        }
        while (currentId != null) {
            val id = currentId
            if (!visited.add(id)) throw ScriptExecutionException("Повторное посещение узла графа запрещено")
            val index = indexById.getValue(id)
            val step = steps[index]
            currentTopIndex = index
            if (isCancelled()) throw CancellationException("Выполнение отменено")
            stepCount++
            if (stepCount > MAX_STEPS_PER_RUN) throw ScriptExecutionException("Превышен лимит шагов за запуск ($MAX_STEPS_PER_RUN)")
            // Persist the ambiguous-outcome marker before executing graph nodes too.
            // Without this, a crash after a graph side effect but before its completion
            // checkpoint could replay the node during resume.
            inFlightStepIds.add(id)
            notifyCheckpoint()
            val result = try {
                executeStep(step)
            } catch (confirmation: ConfirmationRequiredException) {
                if (confirmation.stepId == id) {
                    inFlightStepIds.remove(id)
                    notifyCheckpoint()
                }
                throw confirmation
            } catch (rejected: ActionRejectedException) {
                if (rejected.stepId == id) {
                    inFlightStepIds.remove(id)
                    notifyCheckpoint()
                }
                throw rejected
            }
            inFlightStepIds.remove(id)
            completedStepIds.add(id)
            // Resolve the next node before persisting. The checkpoint program counter
            // points to the chosen successor, so resuming never re-evaluates a
            // condition or replays already-completed nodes on the selected path.
            val nextId = if (step is ScriptStep.Condition) {
                val passed = result.metadata["result"] as? Boolean
                    ?: throw ScriptExecutionException("Условие не вернуло результат TRUE/FALSE")
                ports[id]?.get(if (passed) "true" else "false")?.singleOrNull()
            } else {
                ports[id]?.get("out")?.singleOrNull()
            }
            // An empty condition branch has no persisted successor/decision. Keep its
            // completed condition as the continuation index so a crash before the runner
            // clears the terminal checkpoint fails closed instead of guessing the branch.
            currentTopIndex = nextId?.let(indexById::getValue)
                ?: if (step is ScriptStep.Condition) index else steps.size
            notifyCheckpoint()
            if (isCancelled()) throw CancellationException("Выполнение отменено")
            currentId = nextId
            yield()
        }
    }

    /**
     * Executes a manually connected, flat graph of leaf steps.
     *
     * A source with user-authored edges uses those edges instead of its implicit
     * list-order successor. Sources without explicit edges retain the normal
     * sequential successor, so adding one connection does not disconnect the
     * rest of the workflow by accident. Reachability and a stable topological
     * order are computed before the first host call; malformed edges and cycles
     * therefore fail closed without partial external side effects.
     */
    private suspend fun executeConnectedLeafGraph(script: ScriptDefinition) {
        val steps = script.steps
        if (steps.isEmpty()) throw ScriptExecutionException("Граф пуст")
        val indexById = linkedMapOf<String, Int>()
        steps.forEachIndexed { index, step ->
            if (indexById.put(step.id, index) != null) {
                throw ScriptExecutionException("Дубликат идентификатора шага в графе")
            }
            if (step is ScriptStep.Condition || step is ScriptStep.Loop ||
                step is ScriptStep.Foreach || step is ScriptStep.UserConfirmation) {
                throw ScriptExecutionException("Ручной граф содержит неподдерживаемый управляющий узел")
            }
        }

        val manualTargets = linkedMapOf<String, LinkedHashSet<String>>()
        script.connections.forEach { (fromId, targets) ->
            if (fromId !in indexById) throw ScriptExecutionException("Связь графа начинается с неизвестного шага")
            if (targets.isNotEmpty()) manualTargets.getOrPut(fromId) { linkedSetOf() }.addAll(targets)
        }
        script.connectionPorts.forEach { (fromId, ports) ->
            if (fromId !in indexById) throw ScriptExecutionException("Связь графа начинается с неизвестного шага")
            ports.forEach { (portId, targets) ->
                if (targets.isNotEmpty() && portId != "out") {
                    throw ScriptExecutionException("У обычного шага графа нет выходного порта '$portId'")
                }
                if (targets.isNotEmpty()) {
                    manualTargets.getOrPut(fromId) { linkedSetOf() }.addAll(targets)
                }
            }
        }
        manualTargets.forEach { (fromId, targets) ->
            targets.forEach { toId ->
                if (toId !in indexById) {
                    throw ScriptExecutionException("Связь графа указывает на неизвестный шаг")
                }
                if (toId == fromId) throw ScriptExecutionException("Самосвязь графа запрещена")
            }
        }

        val adjacency = linkedMapOf<String, List<String>>()
        steps.forEachIndexed { index, step ->
            val explicit = manualTargets[step.id]
            val targets = if (explicit != null) explicit.toList()
                else steps.getOrNull(index + 1)?.let { listOf(it.id) }.orEmpty()
            adjacency[step.id] = targets.distinct()
        }

        // Limit execution to nodes reachable from the first workflow step.
        val reachable = linkedSetOf<String>()
        val pending = ArrayDeque<String>()
        pending.addLast(steps.first().id)
        while (pending.isNotEmpty()) {
            val id = pending.removeFirst()
            if (!reachable.add(id)) continue
            adjacency[id].orEmpty().forEach(pending::addLast)
        }

        // Kahn's algorithm with original node order as a deterministic tie-breaker.
        val indegree = reachable.associateWith { 0 }.toMutableMap()
        reachable.forEach { fromId ->
            adjacency[fromId].orEmpty().filter { it in reachable }.forEach { toId ->
                indegree[toId] = (indegree[toId] ?: 0) + 1
            }
        }
        // A priority queue preserves original node order for ties without sorting the
        // entire ready set every time a fan-out edge becomes available. Wide graphs
        // must remain bounded and responsive before the side-effect budget check.
        val ready = java.util.PriorityQueue<String>(
            compareBy<String> { indexById[it] ?: Int.MAX_VALUE }
        )
        reachable.filter { indegree[it] == 0 }.forEach { ready.add(it) }
        val ordered = mutableListOf<String>()
        while (ready.isNotEmpty()) {
            val id = ready.remove()
            ordered.add(id)
            adjacency[id].orEmpty().filter { it in reachable }.forEach { toId ->
                val nextDegree = (indegree[toId] ?: 0) - 1
                indegree[toId] = nextDegree
                if (nextDegree == 0) ready.add(toId)
            }
        }
        if (ordered.size != reachable.size) {
            throw ScriptExecutionException("Обнаружен цикл в ручном графе; выполнение остановлено")
        }

        // Preflight the execution budget before the first external side effect.
        // Otherwise an oversized graph could publish/notify for 10,000 nodes and
        // only then fail on the next node, leaving a partially applied workflow.
        val pendingStepCount = ordered.count { it !in completedStepIds }
        if (pendingStepCount > MAX_STEPS_PER_RUN - stepCount) {
            throw ScriptExecutionException("Превышен лимит шагов за запуск ($MAX_STEPS_PER_RUN)")
        }

        for (id in ordered) {
            if (id in completedStepIds) continue
            currentTopIndex = indexById.getValue(id)
            if (isCancelled()) throw CancellationException("Выполнение отменено")
            stepCount++
            if (stepCount > MAX_STEPS_PER_RUN) {
                throw ScriptExecutionException("Превышен лимит шагов за запуск ($MAX_STEPS_PER_RUN)")
            }
            inFlightStepIds.add(id)
            notifyCheckpoint()
            try {
                executeStep(steps[currentTopIndex])
            } catch (confirmation: ConfirmationRequiredException) {
                if (confirmation.stepId == id) {
                    inFlightStepIds.remove(id)
                    notifyCheckpoint()
                }
                throw confirmation
            } catch (rejected: ActionRejectedException) {
                if (rejected.stepId == id) {
                    inFlightStepIds.remove(id)
                    notifyCheckpoint()
                }
                throw rejected
            }
            inFlightStepIds.remove(id)
            completedStepIds.add(id)
            notifyCheckpoint()
            if (isCancelled()) throw CancellationException("Выполнение отменено")
            yield()
        }
    }

    private fun notifyCheckpoint() {
        val vars = variables.toMap()
        val completed = completedStepIds.toSet()
        // Preserve the legacy listener's "completed step" semantics; the state listener
        // additionally receives pre-execution in-flight snapshots for durable recovery.
        if (inFlightStepIds.isEmpty()) {
            checkpointListener?.invoke(currentTopIndex, vars, completed)
        }
        checkpointStateListener?.invoke(
            currentTopIndex, vars, completed, secretDerivedVars.toSet(), inFlightStepIds.toSet()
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
            val alreadyCompleted = trackCompletion && step.id in completedStepIds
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
            inFlightStepIds.add(step.id)
            notifyCheckpoint()
            try {
                executeStep(step)
            } catch (confirmation: ConfirmationRequiredException) {
                // Only the step named by the exception is awaiting approval. Parent
                // condition/loop markers must remain in-flight so the outer handler
                // fails closed rather than creating an approval that cannot resume.
                if (confirmation.stepId == step.id) {
                    inFlightStepIds.remove(step.id)
                    notifyCheckpoint()
                }
                throw confirmation
            } catch (rejected: ActionRejectedException) {
                // Clear only the exact rejected leaf. A parent loop/condition may have
                // earlier side effects and must remain in-flight so recovery fails closed.
                if (rejected.stepId == step.id) {
                    inFlightStepIds.remove(step.id)
                    notifyCheckpoint()
                }
                throw rejected
            }
            inFlightStepIds.remove(step.id)
            if (isBranch) {
                // executeStep вернул управление успешно: побочный эффект шага уже завершён.
                // Сначала фиксируем его в checkpoint, затем реагируем на отмену. Иначе
                // отмена между возвратом host и этим участком приводила к повторному
                // уведомлению/HTTP-запросу при resume.
                if (trackCompletion) {
                    completedStepIds.add(step.id)
                }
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
                notifyCheckpoint()
                if (isCancelled()) {
                    throw kotlinx.coroutines.CancellationException("Выполнение отменено")
                }
            }
            yield()
        }
    }

    private suspend fun executeStep(step: ScriptStep): ToolResult {
        // Enforce the shared budget at the common boundary. Structured control-flow
        // parents and Delay own their own lifecycle and must not be cut off by a
        // leaf-tool timeout.
        val contract = ToolExecutionContract.forStep(step)
        // Capture the expected value before executing SetVariable so self-references
        // cannot be "verified" against the value that the step just overwrote.
        val expectedVariableValue = (step as? ScriptStep.SetVariable)?.let {
            context.resolveValue(it.value)
        }
        val raw = try {
            if (step.usesLeafToolTimeout()) {
                withTimeout(contract.timeoutMs) { step.executeTool(context) }
            } else {
                step.executeTool(context)
            }
        } catch (timeout: TimeoutCancellationException) {
            // A parent coroutine may cancel this execution with its own timeout.
            // Re-throw that cancellation instead of misreporting it as a leaf-tool timeout.
            currentCoroutineContext().ensureActive()
            val failure = ToolResult.error(
                message = "Инструмент превысил лимит времени",
                metadata = mapOf("timeoutMs" to contract.timeoutMs, "stepId" to step.id),
                failureKind = ToolFailureKind.TIMEOUT,
                retryable = false
            ).bounded(contract.maxOutputChars)
            toolResults.add(failure)
            // Keep the in-flight marker: after a timeout an external effect may have
            // happened, so resume must fail closed instead of replaying the operation.
            throw ScriptExecutionException("TOOL_TIMEOUT")
        }
        if (raw.success && step is ScriptStep.SetVariable) {
            // Verify actual runtime state, not just the tool's success flag.
            val actual = context.variables[step.name]
            if (actual != expectedVariableValue) {
                throw ScriptExecutionException("STEP_POSTCONDITION_FAILED")
            }
            verifiedStepIds.add(step.id)
        } else if (raw.success && postconditionVerifier != null) {
            val independentlyVerified = try {
                postconditionVerifier.verify(step, raw, context)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                throw ScriptExecutionException("STEP_VERIFICATION_FAILED")
            }
            when (independentlyVerified) {
                true -> verifiedStepIds.add(step.id)
                false -> {
                    // The external action may already have happened. Record a sanitized
                    // verification failure and keep the in-flight marker for safe recovery.
                    toolResults.add(
                        ToolResult.error(
                            message = "Постусловие не подтверждено независимой проверкой",
                            metadata = mapOf("stepId" to step.id),
                            failureKind = ToolFailureKind.HOST_FAILURE,
                            retryable = false
                        ).bounded(contract.maxOutputChars)
                    )
                    throw ScriptExecutionException("STEP_POSTCONDITION_FAILED")
                }
                null -> Unit
            }
        }
        val result = raw.copy(
            metadata = raw.metadata + ("stepId" to step.id)
        ).bounded(contract.maxOutputChars)
        toolResults.add(result)
        return result
    }

    private fun verificationSummary(): ExecutionVerificationSummary {
        val attempted = toolResults.mapNotNull { it.metadata["stepId"] as? String }.toSet()
        val completed = toolResults.filter { it.success }
            .mapNotNull { it.metadata["stepId"] as? String }.toSet()
        val failed = toolResults.filterNot { it.success }
            .mapNotNull { it.metadata["stepId"] as? String }.toSet()
        return ExecutionVerificationSummary(
            attemptedStepIds = attempted,
            completedStepIds = completed,
            failedStepIds = failed,
            // No independent postcondition verifier is wired yet. Never infer verification
            // solely from ToolResult.success.
            verifiedStepIds = verifiedStepIds.intersect(completed),
            unverifiedStepIds = completed - verifiedStepIds,
            ambiguousStepIds = inFlightStepIds.toSet(),
            note = when {
                completed.isEmpty() -> "Нет успешно завершённых шагов; постусловия не подтверждены."
                completed.all { it in verifiedStepIds } ->
                    "Постусловия проверены только для детерминированных внутренних операций; внешние эффекты требуют отдельной проверки."
                verifiedStepIds.isNotEmpty() ->
                    "Подтверждено внутреннее состояние для части шагов; постусловия остальных, включая внешние эффекты, не проверены независимым проверяющим."
                else ->
                    "Выполнение инструмента завершилось, но постусловия не проверены независимым проверяющим."
            }
        )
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
                } else {
                    // Never silently turn a missing credential into an empty value.
                    // This can otherwise make authenticated requests look successful
                    // while sending malformed requests, or hide a broken setup.
                    throw ScriptExecutionException(
                        "Секрет '$name' не задан. Добавьте его на экране «Секреты» и повторите запуск."
                    )
                }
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

/**
 * Reject checkpoint completion sets that could skip work or claim impossible nested progress.
 * Repeated bodies intentionally do not persist per-step completion; their descendants therefore
 * must never be treated as completed checkpoint work until iteration-aware cursors are implemented.
 */
internal fun isCompletedProgressConsistent(
    steps: List<ScriptStep>,
    completedStepIds: Set<String>,
    allowNonSequentialTopLevel: Boolean
): Boolean {
    if (!allowNonSequentialTopLevel) {
        var foundGap = false
        for (step in steps) {
            val completed = step.id in completedStepIds
            if (!completed) foundGap = true
            else if (foundGap) return false
        }
    }

    data class Pending(
        val step: ScriptStep,
        val ancestors: List<String>,
        val insideRepeatedBody: Boolean
    )

    fun containsCompleted(roots: List<ScriptStep>): Boolean {
        val pending = ArrayDeque<ScriptStep>()
        roots.asReversed().forEach(pending::addLast)
        while (pending.isNotEmpty()) {
            val step = pending.removeLast()
            if (step.id in completedStepIds) return true
            when (step) {
                is ScriptStep.Condition -> {
                    step.onTrue.asReversed().forEach(pending::addLast)
                    step.onFalse.asReversed().forEach(pending::addLast)
                }
                is ScriptStep.Foreach -> step.body.asReversed().forEach(pending::addLast)
                is ScriptStep.Loop -> step.body.asReversed().forEach(pending::addLast)
                is ScriptStep.UserConfirmation -> {
                    step.onConfirm.asReversed().forEach(pending::addLast)
                    step.onCancel.asReversed().forEach(pending::addLast)
                }
                else -> Unit
            }
        }
        return false
    }

    val pending = ArrayDeque<Pending>()
    steps.asReversed().forEach { pending.addLast(Pending(it, emptyList(), false)) }
    while (pending.isNotEmpty()) {
        val current = pending.removeLast()
        val step = current.step
        val completed = step.id in completedStepIds
        if (completed && current.ancestors.any { it !in completedStepIds }) return false
        if (current.insideRepeatedBody && completed) return false

        when (step) {
            is ScriptStep.Condition -> {
                if (containsCompleted(step.onTrue) && containsCompleted(step.onFalse)) return false
                step.onTrue.asReversed().forEach {
                    pending.addLast(Pending(it, current.ancestors + step.id, current.insideRepeatedBody))
                }
                step.onFalse.asReversed().forEach {
                    pending.addLast(Pending(it, current.ancestors + step.id, current.insideRepeatedBody))
                }
            }
            is ScriptStep.Foreach -> {
                if (containsCompleted(step.body)) return false
                step.body.asReversed().forEach {
                    pending.addLast(Pending(it, current.ancestors + step.id, true))
                }
            }
            is ScriptStep.Loop -> {
                if (containsCompleted(step.body)) return false
                step.body.asReversed().forEach {
                    pending.addLast(Pending(it, current.ancestors + step.id, true))
                }
            }
            is ScriptStep.UserConfirmation -> {
                if (containsCompleted(step.onConfirm) && containsCompleted(step.onCancel)) return false
                step.onConfirm.asReversed().forEach {
                    pending.addLast(Pending(it, current.ancestors + step.id, current.insideRepeatedBody))
                }
                step.onCancel.asReversed().forEach {
                    pending.addLast(Pending(it, current.ancestors + step.id, current.insideRepeatedBody))
                }
            }
            else -> Unit
        }
    }
    return true
}

/**
 * Validate stable step identities across the entire nested workflow without recursion.
 * Checkpoints use IDs as durable progress keys, so duplicates are unsafe even when the
 * duplicated steps live in mutually exclusive branches or repeated bodies.
 */
internal fun hasUniqueStepIdsIterative(steps: List<ScriptStep>): Boolean {
    val seen = HashSet<String>()
    val pending = ArrayDeque<ScriptStep>()
    steps.asReversed().forEach(pending::addLast)
    while (pending.isNotEmpty()) {
        val step = pending.removeLast()
        if (step.id.isBlank() || !seen.add(step.id)) return false
        when (step) {
            is ScriptStep.Condition -> {
                step.onTrue.asReversed().forEach(pending::addLast)
                step.onFalse.asReversed().forEach(pending::addLast)
            }
            is ScriptStep.Foreach -> step.body.asReversed().forEach(pending::addLast)
            is ScriptStep.Loop -> step.body.asReversed().forEach(pending::addLast)
            is ScriptStep.UserConfirmation -> {
                step.onConfirm.asReversed().forEach(pending::addLast)
                step.onCancel.asReversed().forEach(pending::addLast)
            }
            else -> Unit
        }
    }
    return true
}

/**
 * Shared stack-safe step-ID traversal for engine and persisted-checkpoint validation.
 * Imported workflows may be deeply nested; checkpoint validation must not recurse.
 */
internal fun collectKnownStepIdsIterative(steps: List<ScriptStep>): Set<String> {
    val ids = linkedSetOf<String>()
    val pending = ArrayDeque<ScriptStep>()
    steps.asReversed().forEach(pending::addLast)
    while (pending.isNotEmpty()) {
        val step = pending.removeLast()
        ids += step.id
        when (step) {
            is ScriptStep.Condition -> {
                step.onTrue.asReversed().forEach(pending::addLast)
                step.onFalse.asReversed().forEach(pending::addLast)
            }
            is ScriptStep.Foreach -> step.body.asReversed().forEach(pending::addLast)
            is ScriptStep.Loop -> step.body.asReversed().forEach(pending::addLast)
            is ScriptStep.UserConfirmation -> {
                step.onConfirm.asReversed().forEach(pending::addLast)
                step.onCancel.asReversed().forEach(pending::addLast)
            }
            else -> Unit
        }
    }
    return ids
}

/** A checkpoint write failed; continuing or resuming from the older checkpoint is unsafe. */
class CheckpointPersistenceException : Exception("CHECKPOINT_PERSISTENCE_FAILED")

/** Ошибка исполнения сценария. */
class ScriptExecutionException(message: String) : Exception(message)

class ActionRejectedException(val stepId: String, message: String) : CancellationException(message)

/**
 * Требуется подтверждение пользователя (шаг [ScriptStep.UserConfirmation])
 * в среде без UI-обработчика (фон). Сценарий приостанавливается,
 * чекпоинт сохраняется для возобновления после решения пользователя.
 */
class ConfirmationRequiredException(
    val prompt: String,
    val stepId: String?
) : Exception("Требуется подтверждение пользователя: $prompt")