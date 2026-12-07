package com.minis.aiautomationhub.script

import com.minis.aiautomationhub.script.LOCK_HEARTBEAT_INTERVAL_MS
import com.minis.aiautomationhub.script.LOCK_TTL_MS
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * Интерфейс для обработки запроса подтверждения пользователя.
 * Реализуется в UI слое (Compose диалог).
 */
interface UserConfirmationHandler {
    /**
     * Запрашивает подтверждение у пользователя.
     * [callback] должен быть вызван с true (подтвердить) или false (отменить).
     * Вызывается не из главного потока UI.
     */
    fun requestConfirmation(prompt: String, callback: (Boolean) -> Unit)
}

/**
 * Интерпретатор детерминированных JSON-сценариев.
 * Выполняет шаги последовательно, поддерживает переменные, условия и отмену.
 * Не вызывает side effects вне себя (нет доступа к сети, файловой системе и т.д.).
 */
class ScriptEngine(
    private val stepExecutor: StepExecutor,
    private val confirmationHandler: UserConfirmationHandler? = null,
    private val lockCheck: () -> Boolean = { true },
    private val acquireLock: ((scriptId: String, ownerId: String, ttlMs: Long) -> Boolean)? = null,
    private val releaseLock: ((scriptId: String, ownerId: String) -> Boolean)? = null,
) {

    private val executor: ExecutorService = Executors.newSingleThreadExecutor { r ->
        Thread(r, "script-engine").apply { isDaemon = true }
    }

    @Volatile private var isCancelled = false

    /**
     * Слушатель выполняемых шагов (для подсветки текущего узла в редакторе).
     * Вызывается с (индекс, шаг) перед выполнением каждого шага (top-level и в ветках).
     */
    @Volatile var stepListener: ((Int, ScriptStep) -> Unit)? = null
    @Volatile private var currentResult: ScriptExecutionResult? = null
    @Volatile private var isRunning = false

    /**
     * Проверяет, выполняется ли в данный момент сценарий.
     */
    fun isRunning(): Boolean = isRunning

    /**
     * Синхронно выполняет сценарий (блокирующий вызов).
     * Предназначен для вызова из фонового потока (тесты, сервисы).
     *
     * Шаги user-confirmation:
     *  - без [onConfirmationRequired] завершаются ошибкой (старое поведение);
     *  - с [onConfirmationRequired] вызывается обработчик, а выполнение
     *    приостанавливается со статусом [ScriptStatus.WAITING_CONFIRMATION] —
     *    например, Worker сохраняет ожидающее подтверждение в БД.
     */
    fun runSync(
        script: ScriptDefinition,
        onConfirmationRequired: ((prompt: String) -> Unit)? = null,
        checkpointStore: CheckpointStore? = null,
        runId: String? = null,
        startIndex: Int = 0,
        initialVariables: Map<String, ScriptValue>? = null,
        autoConfirm: Boolean = false
    ): ScriptExecutionResult {
        validateScript(script)
        stepExecutor.resetContext()
        // Resume: восстанавливаем переменные из чекпоинта
        if (initialVariables != null) {
            for ((key, value) in initialVariables) {
                stepExecutor.context.put(key, value)
            }
        }
        isCancelled = false
        isRunning = true
        currentResult = null
        val log = mutableListOf<String>()

        var result: ScriptExecutionResult? = null
        var currentStepIndex = startIndex.coerceIn(0, script.steps.size)

        try {
            while (currentStepIndex < script.steps.size && result == null) {
                // Чекпоинт перед каждым шагом верхнего уровня: при падении процесса
                // или ожидании подтверждения выполнение продолжится с этого шага.
                if (checkpointStore != null && runId != null) {
                    checkpointStore.save(
                        ExecutionCheckpoint(
                            runId = runId,
                            scriptId = script.id,
                            ownerId = runId,
                            nextStepIndex = currentStepIndex,
                            variables = stepExecutor.context.snapshot()
                        )
                    )
                }
                if (isCancelled) {
                    result = ScriptExecutionResult(
                        status = ScriptStatus.CANCELLED,
                        completedStepIndex = currentStepIndex - 1,
                        executionLog = log.toList(),
                        finalVariables = stepExecutor.context.snapshot()
                    )
                    break
                }

                // Проверяем владение lease перед каждым шагом. Если блокировка
                // потеряна (истекла или перехвачена другим владельцем),
                // останавливаем выполнение при ближайшей безопасной точке.
                if (!lockCheck()) {
                    result = ScriptExecutionResult(
                        status = ScriptStatus.CANCELLED,
                        completedStepIndex = currentStepIndex - 1,
                        errorMessage = "Execution lock lost: scenario is no longer owned by this runner",
                        executionLog = log.toList(),
                        finalVariables = stepExecutor.context.snapshot()
                    )
                    break
                }

                val step = script.steps[currentStepIndex]
                stepListener?.invoke(currentStepIndex, step)
                when (step) {
                    is ScriptStep.Condition -> {
                        val evalResult = stepExecutor.evaluateCondition(step)
                        if (!evalResult.success) {
                            result = ScriptExecutionResult(
                                status = ScriptStatus.FAILED,
                                completedStepIndex = currentStepIndex - 1,
                                errorMessage = evalResult.errorMessage,
                                executionLog = log.toList(),
                                finalVariables = stepExecutor.context.snapshot()
                            )
                            break
                        }
                        val branch = if (evalResult.booleanValue == true) step.onTrue else step.onFalse
                        log.add("Condition -> ${if (evalResult.booleanValue == true) "onTrue" else "onFalse"} (${branch.size} steps)")
                        val branchResult = executeBranch(branch, log, autoConfirm)
                        if (!branchResult.success) {
                            val nestedPrompt = nestedConfirmationPrompt(branchResult.errorMessage)
                            if (nestedPrompt != null && onConfirmationRequired != null) {
                                onConfirmationRequired(nestedPrompt)
                                result = waitingResult(nestedPrompt, currentStepIndex - 1, log)
                            } else {
                                result = ScriptExecutionResult(
                                    status = ScriptStatus.FAILED,
                                    completedStepIndex = currentStepIndex,
                                    errorMessage = branchResult.errorMessage,
                                    executionLog = log.toList(),
                                    finalVariables = stepExecutor.context.snapshot()
                                )
                            }
                            break
                        }
                    }
                    is ScriptStep.UserConfirmation -> {
                        if (autoConfirm) {
                            // Resume после подтверждения: выполняем ветку onConfirm
                            // без повторного запроса пользователю, затем — к следующему шагу.
                            log.add("Auto-confirmed (resumed): ${step.prompt}")
                            val branchResult = executeBranch(step.onConfirm, log, autoConfirm = true)
                            if (!branchResult.success) {
                                result = ScriptExecutionResult(
                                    status = ScriptStatus.FAILED,
                                    completedStepIndex = currentStepIndex,
                                    errorMessage = branchResult.errorMessage,
                                    executionLog = log.toList(),
                                    finalVariables = stepExecutor.context.snapshot()
                                )
                                break
                            }
                        } else if (confirmationHandler != null) {
                            // Foreground: блокирующе ждём ответа пользователя в UI-диалоге.
                            val prompt = stepExecutor.resolve(step.prompt) ?: step.prompt
                            val confirmed = awaitConfirmation(prompt)
                            if (isCancelled || confirmed == null) {
                                result = ScriptExecutionResult(
                                    status = if (isCancelled) ScriptStatus.CANCELLED else ScriptStatus.FAILED,
                                    completedStepIndex = currentStepIndex - 1,
                                    errorMessage = if (isCancelled) "Cancelled" else "User confirmation timed out",
                                    executionLog = log.toList(),
                                    finalVariables = stepExecutor.context.snapshot()
                                )
                                break
                            }
                            val branch = if (confirmed) {
                                log.add("User confirmed: $prompt")
                                step.onConfirm
                            } else {
                                log.add("User cancelled confirmation: $prompt")
                                step.onCancel
                            }
                            val branchResult = executeBranch(branch, log, autoConfirm = false)
                            if (!branchResult.success) {
                                result = ScriptExecutionResult(
                                    status = ScriptStatus.FAILED,
                                    completedStepIndex = currentStepIndex,
                                    errorMessage = branchResult.errorMessage,
                                    executionLog = log.toList(),
                                    finalVariables = stepExecutor.context.snapshot()
                                )
                                break
                            }
                        } else {
                            if (onConfirmationRequired != null) {
                                // Фоновое выполнение: фиксируем ожидание подтверждения
                                // и приостанавливаем сценарий со статусом WAITING_CONFIRMATION.
                                onConfirmationRequired(stepExecutor.resolve(step.prompt) ?: step.prompt)
                                result = ScriptExecutionResult(
                                    status = ScriptStatus.WAITING_CONFIRMATION,
                                    completedStepIndex = currentStepIndex - 1,
                                    errorMessage = null,
                                    executionLog = log.toList(),
                                    finalVariables = stepExecutor.context.snapshot()
                                )
                            } else {
                                result = ScriptExecutionResult(
                                    status = ScriptStatus.FAILED,
                                    completedStepIndex = currentStepIndex - 1,
                                    errorMessage = "User confirmation requires UI (not supported in runSync)",
                                    executionLog = log.toList(),
                                    finalVariables = stepExecutor.context.snapshot()
                                )
                            }
                            break
                        }
                    }
                    is ScriptStep.Loop -> {
                        log.add("Loop: ${step.count} iterations")
                        val loopResult = executeLoopSync(step, log, autoConfirm)
                        if (!loopResult.success) {
                            val nestedPrompt = nestedConfirmationPrompt(loopResult.errorMessage)
                            if (nestedPrompt != null && onConfirmationRequired != null && !isCancelled) {
                                onConfirmationRequired(nestedPrompt)
                                result = waitingResult(nestedPrompt, currentStepIndex - 1, log)
                            } else {
                                result = ScriptExecutionResult(
                                    status = if (isCancelled) ScriptStatus.CANCELLED else ScriptStatus.FAILED,
                                    completedStepIndex = currentStepIndex,
                                    errorMessage = loopResult.errorMessage,
                                    executionLog = log.toList(),
                                    finalVariables = stepExecutor.context.snapshot()
                                )
                            }
                            break
                        }
                    }
                    is ScriptStep.ForEach -> {
                        log.add("ForEach over ${step.listVariable}")
                        val feResult = executeForEachSync(step, log, autoConfirm)
                        if (!feResult.success) {
                            val nestedPrompt = nestedConfirmationPrompt(feResult.errorMessage)
                            if (nestedPrompt != null && onConfirmationRequired != null && !isCancelled) {
                                onConfirmationRequired(nestedPrompt)
                                result = waitingResult(nestedPrompt, currentStepIndex - 1, log)
                            } else {
                                result = ScriptExecutionResult(
                                    status = if (isCancelled) ScriptStatus.CANCELLED else ScriptStatus.FAILED,
                                    completedStepIndex = currentStepIndex,
                                    errorMessage = feResult.errorMessage,
                                    executionLog = log.toList(),
                                    finalVariables = stepExecutor.context.snapshot()
                                )
                            }
                            break
                        }
                    }
                    else -> {
                        val stepResult = stepExecutor.execute(step)
                        if (!stepResult.success) {
                            result = ScriptExecutionResult(
                                status = ScriptStatus.FAILED,
                                completedStepIndex = currentStepIndex - 1,
                                errorMessage = stepResult.errorMessage,
                                executionLog = log.toList(),
                                finalVariables = stepExecutor.context.snapshot()
                            )
                            break
                        }
                        stepResult.logMessage?.let { log.add(it) }
                    }
                }
                currentStepIndex++
            }

            if (result == null) {
                result = ScriptExecutionResult(
                    status = ScriptStatus.COMPLETED,
                    completedStepIndex = script.steps.size - 1,
                    executionLog = log.toList(),
                    finalVariables = stepExecutor.context.snapshot()
                )
            }
        } catch (e: InterruptedException) {
            result = ScriptExecutionResult(
                status = ScriptStatus.CANCELLED,
                completedStepIndex = -1,
                errorMessage = "Execution interrupted",
                executionLog = emptyList(),
                finalVariables = stepExecutor.context.snapshot()
            )
        } catch (e: Exception) {
            result = ScriptExecutionResult(
                status = ScriptStatus.FAILED,
                completedStepIndex = -1,
                errorMessage = "Unexpected error: ${e.message}",
                executionLog = emptyList(),
                finalVariables = stepExecutor.context.snapshot()
            )
        } finally {
            isRunning = false
            // Run завершился (любым статусом, кроме WAITING_CONFIRMATION, где чекпоинт
            // сохраняется намеренно): удаляем чекпоинт, чтобы не возобновлять завершённый run.
            if (checkpointStore != null && runId != null &&
                (result?.status ?: ScriptStatus.FAILED) != ScriptStatus.WAITING_CONFIRMATION
            ) {
                checkpointStore.delete(runId)
            }
        }

        return result ?: ScriptExecutionResult(
            status = ScriptStatus.FAILED,
            errorMessage = "Unknown execution error",
            finalVariables = stepExecutor.context.snapshot()
        )
    }

    /**
     * Асинхронно выполняет сценарий с поддержкой подтверждения пользователя.
     * [callback] вызывается в фоновом потоке.
     *
     * @deprecated Используйте [runSync] с coordinated блокировкой через ScriptRepository.
     * Метод не использует SQLite-lease и может запустить сценарий в обход общей защиты от конкуренции.
     * Оставлен только для обратной совместимости; при вызове без [scriptRepository] завершается ошибкой.
     */
    @Deprecated(
        message = "Используйте runSync() с coordinated SQLite-блокировкой. runAsync() не защищён от параллельного запуска без предоставления acquireLock/releaseLock.",
        level = DeprecationLevel.WARNING
    )
    fun runAsync(
        script: ScriptDefinition,
        handler: UserConfirmationHandler,
        callback: (ScriptExecutionResult) -> Unit
    ) {
        // Защита от обхода общей блокировки: если нет колбэков блокировки,
        // не можем гарантировать атомарность захвата lease — отказываем.
        if (acquireLock == null || releaseLock == null) {
            callback(ScriptExecutionResult(
                status = ScriptStatus.FAILED,
                errorMessage = "runAsync() is disabled: lock callbacks not provided. Use runSync() with lock coordination."
            ))
            return
        }

        // Validate before acquiring the persistent lease; otherwise an invalid
        // definition could throw after locking and leave the scenario blocked until TTL.
        try {
            validateScript(script)
        } catch (e: Exception) {
            callback(ScriptExecutionResult(
                status = ScriptStatus.FAILED,
                errorMessage = "Invalid scenario: ${e.message}"
            ))
            return
        }

        val ownerId = UUID.randomUUID().toString()
        if (!(acquireLock?.invoke(script.id, ownerId, LOCK_TTL_MS) ?: false)) {
            callback(ScriptExecutionResult(
                status = ScriptStatus.FAILED,
                errorMessage = "Scenario is already running: ${script.id}"
            ))
            return
        }

        if (isRunning) {
            releaseLock?.invoke(script.id, ownerId)
            callback(ScriptExecutionResult(
                status = ScriptStatus.FAILED,
                errorMessage = "Another script is already running"
            ))
            return
        }

        isCancelled = false
        isRunning = true

        val heartbeat = LockHeartbeat(
            renewLock = acquireLock!!,
            scriptId = script.id,
            ownerId = ownerId,
            ttlMs = LOCK_TTL_MS,
            intervalMs = LOCK_HEARTBEAT_INTERVAL_MS,
        )
        heartbeat.start()

        executor.execute {
            var result: ScriptExecutionResult? = null
            try {
                result = executeAsyncInternal(script, handler)
            } catch (e: Exception) {
                result = ScriptExecutionResult(
                    status = ScriptStatus.FAILED,
                    errorMessage = "Unexpected error: ${e.message}"
                )
            } finally {
                // Блокировка освобождается ДО вызова callback: иначе запуск,
                // инициированный из обработчика завершения, был бы отклонён
                // как "уже выполняется".
                heartbeat.stop()
                releaseLock?.invoke(script.id, ownerId)
                isRunning = false
            }
            callback(result ?: ScriptExecutionResult(
                status = ScriptStatus.FAILED,
                errorMessage = "Unknown execution error"
            ))
        }
    }

    /**
     * Отменяет выполнение текущего сценария.
     * Безопасно вызывать из любого потока.
     */
    fun cancel() {
        isCancelled = true
    }

    private fun executeAsyncInternal(
        script: ScriptDefinition,
        handler: UserConfirmationHandler
    ): ScriptExecutionResult {
        stepExecutor.resetContext()
        val log = mutableListOf<String>()
        var currentStepIndex = 0

        while (currentStepIndex < script.steps.size) {
            if (isCancelled) {
                return ScriptExecutionResult(
                    status = ScriptStatus.CANCELLED,
                    completedStepIndex = currentStepIndex - 1,
                    executionLog = log.toList(),
                    finalVariables = stepExecutor.context.snapshot()
                )
            }

            val step = script.steps[currentStepIndex]
            when (step) {
                is ScriptStep.SetVariable -> {
                    val stepResult = stepExecutor.execute(step)
                    if (!stepResult.success) {
                        return ScriptExecutionResult(
                            status = ScriptStatus.FAILED,
                            completedStepIndex = currentStepIndex - 1,
                            errorMessage = stepResult.errorMessage,
                            executionLog = log.toList(),
                            finalVariables = stepExecutor.context.snapshot()
                        )
                    }
                    stepResult.logMessage?.let { log.add(it) }
                }
                is ScriptStep.Delay -> {
                    val stepResult = stepExecutor.execute(step)
                    if (!stepResult.success) {
                        return ScriptExecutionResult(
                            status = ScriptStatus.FAILED,
                            completedStepIndex = currentStepIndex - 1,
                            errorMessage = stepResult.errorMessage,
                            executionLog = log.toList(),
                            finalVariables = stepExecutor.context.snapshot()
                        )
                    }
                    stepResult.logMessage?.let { log.add(it) }
                }
                is ScriptStep.Condition -> {
                    val evalResult = stepExecutor.evaluateCondition(step)
                    if (!evalResult.success) {
                        return ScriptExecutionResult(
                            status = ScriptStatus.FAILED,
                            completedStepIndex = currentStepIndex - 1,
                            errorMessage = evalResult.errorMessage,
                            executionLog = log.toList(),
                            finalVariables = stepExecutor.context.snapshot()
                        )
                    }
                    val branch = if (evalResult.booleanValue == true) step.onTrue else step.onFalse
                    log.add("Condition -> ${if (evalResult.booleanValue == true) "onTrue" else "onFalse"} (${branch.size} steps)")
                    val branchResult = executeBranch(branch, log)
                    if (!branchResult.success) {
                        return ScriptExecutionResult(
                            status = ScriptStatus.FAILED,
                            completedStepIndex = currentStepIndex,
                            errorMessage = branchResult.errorMessage,
                            executionLog = log.toList(),
                            finalVariables = stepExecutor.context.snapshot()
                        )
                    }
                }
                is ScriptStep.Notification -> {
                    val stepResult = stepExecutor.execute(step)
                    if (!stepResult.success) {
                        return ScriptExecutionResult(
                            status = ScriptStatus.FAILED,
                            completedStepIndex = currentStepIndex - 1,
                            errorMessage = stepResult.errorMessage,
                            executionLog = log.toList(),
                            finalVariables = stepExecutor.context.snapshot()
                        )
                    }
                    stepResult.logMessage?.let { log.add(it) }
                }
                is ScriptStep.UserConfirmation -> {
                    val latch = CountDownLatch(1)
                    var confirmationResult: Boolean? = null

                    handler.requestConfirmation(step.prompt) { confirmed ->
                        confirmationResult = confirmed
                        latch.countDown()
                    }

                    val waited = awaitConfirmationSignal(latch)
                    val confirmed = confirmationResult
                    if (isCancelled) {
                        return ScriptExecutionResult(
                            status = ScriptStatus.CANCELLED,
                            completedStepIndex = currentStepIndex - 1,
                            errorMessage = "Cancelled",
                            executionLog = log.toList(),
                            finalVariables = stepExecutor.context.snapshot()
                        )
                    }
                    if (!waited || confirmed == null) {
                        return ScriptExecutionResult(
                            status = ScriptStatus.FAILED,
                            completedStepIndex = currentStepIndex - 1,
                            errorMessage = "User confirmation timed out",
                            executionLog = log.toList(),
                            finalVariables = stepExecutor.context.snapshot()
                        )
                    }

                    if (confirmed) {
                        log.add("User confirmed: ${step.prompt}")
                        val branchResult = executeBranchAsync(step.onConfirm, log, handler)
                        if (!branchResult.success) {
                            return ScriptExecutionResult(
                                status = ScriptStatus.FAILED,
                                completedStepIndex = currentStepIndex,
                                errorMessage = branchResult.errorMessage,
                                executionLog = log.toList(),
                                finalVariables = stepExecutor.context.snapshot()
                            )
                        }
                    } else {
                        log.add("User cancelled confirmation: ${step.prompt}")
                        val branchResult = executeBranchAsync(step.onCancel, log, handler)
                        if (!branchResult.success) {
                            return ScriptExecutionResult(
                                status = ScriptStatus.FAILED,
                                completedStepIndex = currentStepIndex,
                                errorMessage = branchResult.errorMessage,
                                executionLog = log.toList(),
                                finalVariables = stepExecutor.context.snapshot()
                            )
                        }
                    }
                }
                is ScriptStep.HttpRequest -> {
                    val stepResult = stepExecutor.execute(step)
                    if (!stepResult.success) {
                        return ScriptExecutionResult(
                            status = ScriptStatus.FAILED,
                            completedStepIndex = currentStepIndex - 1,
                            errorMessage = stepResult.errorMessage,
                            executionLog = log.toList(),
                            finalVariables = stepExecutor.context.snapshot()
                        )
                    }
                    stepResult.logMessage?.let { log.add(it) }
                }
                is ScriptStep.LaunchApp -> {
                    val stepResult = stepExecutor.execute(step)
                    if (!stepResult.success) {
                        return ScriptExecutionResult(
                            status = ScriptStatus.FAILED,
                            completedStepIndex = currentStepIndex - 1,
                            errorMessage = stepResult.errorMessage,
                            executionLog = log.toList(),
                            finalVariables = stepExecutor.context.snapshot()
                        )
                    }
                    stepResult.logMessage?.let { log.add(it) }
                }
                is ScriptStep.OpenUrl -> {
                    val stepResult = stepExecutor.execute(step)
                    if (!stepResult.success) {
                        return ScriptExecutionResult(
                            status = ScriptStatus.FAILED,
                            completedStepIndex = currentStepIndex - 1,
                            errorMessage = stepResult.errorMessage,
                            executionLog = log.toList(),
                            finalVariables = stepExecutor.context.snapshot()
                        )
                    }
                    stepResult.logMessage?.let { log.add(it) }
                }
                is ScriptStep.BrowserOpen, is ScriptStep.BrowserWait, is ScriptStep.BrowserClick,
                is ScriptStep.BrowserType, is ScriptStep.BrowserExtractText, is ScriptStep.BrowserExists,
                is ScriptStep.BrowserClose -> {
                    val stepResult = stepExecutor.execute(step)
                    if (!stepResult.success) {
                        return ScriptExecutionResult(
                            status = ScriptStatus.FAILED,
                            completedStepIndex = currentStepIndex - 1,
                            errorMessage = stepResult.errorMessage,
                            executionLog = log.toList(),
                            finalVariables = stepExecutor.context.snapshot()
                        )
                    }
                    stepResult.logMessage?.let { log.add(it) }
                }
                is ScriptStep.Loop -> {
                    log.add("Loop: ${step.count} iterations")
                    val loopResult = executeLoopAsync(step, log, handler)
                    if (!loopResult.success) {
                        return ScriptExecutionResult(
                            status = if (isCancelled) ScriptStatus.CANCELLED else ScriptStatus.FAILED,
                            completedStepIndex = currentStepIndex,
                            errorMessage = loopResult.errorMessage,
                            executionLog = log.toList(),
                            finalVariables = stepExecutor.context.snapshot()
                        )
                    }
                }
                is ScriptStep.ForEach -> {
                    log.add("ForEach over ${step.listVariable}")
                    val feResult = executeForEachAsync(step, log, handler)
                    if (!feResult.success) {
                        return ScriptExecutionResult(
                            status = if (isCancelled) ScriptStatus.CANCELLED else ScriptStatus.FAILED,
                            completedStepIndex = currentStepIndex,
                            errorMessage = feResult.errorMessage,
                            executionLog = log.toList(),
                            finalVariables = stepExecutor.context.snapshot()
                        )
                    }
                }
            }
            currentStepIndex++
        }

        return ScriptExecutionResult(
            status = ScriptStatus.COMPLETED,
            completedStepIndex = script.steps.size - 1,
            executionLog = log.toList(),
            finalVariables = stepExecutor.context.snapshot()
        )
    }

    private fun executeBranch(
        steps: List<ScriptStep>,
        log: MutableList<String>,
        autoConfirm: Boolean = false
    ): StepBranchResult {
        var branchIndex = 0
        while (branchIndex < steps.size) {
            if (isCancelled) {
                return StepBranchResult(false, "Cancelled", branchIndex)
            }
            val step = steps[branchIndex]
            stepListener?.invoke(branchIndex, step)
            log.add("  Branch step $branchIndex: ${step::class.simpleName}")

            when (step) {
                is ScriptStep.SetVariable -> {
                    val stepResult = stepExecutor.execute(step)
                    if (!stepResult.success) {
                        return StepBranchResult(false, stepResult.errorMessage, branchIndex)
                    }
                    stepResult.logMessage?.let { log.add("  ${stepResult.logMessage}") }
                }
                is ScriptStep.Delay -> {
                    val stepResult = stepExecutor.execute(step)
                    if (!stepResult.success) {
                        return StepBranchResult(false, stepResult.errorMessage, branchIndex)
                    }
                    stepResult.logMessage?.let { log.add("  ${stepResult.logMessage}") }
                }
                is ScriptStep.Condition -> {
                    val evalResult = stepExecutor.evaluateCondition(step)
                    if (!evalResult.success) {
                        return StepBranchResult(false, evalResult.errorMessage, branchIndex)
                    }
                    val subBranch = if (evalResult.booleanValue == true) step.onTrue else step.onFalse
                    log.add("  Condition -> ${if (evalResult.booleanValue == true) "onTrue" else "onFalse"} (${subBranch.size} steps)")
                    val subResult = executeBranch(subBranch, log, autoConfirm)
                    if (!subResult.success) {
                        return StepBranchResult(false, subResult.errorMessage, branchIndex)
                    }
                }
                is ScriptStep.Notification -> {
                    val stepResult = stepExecutor.execute(step)
                    if (!stepResult.success) {
                        return StepBranchResult(false, stepResult.errorMessage, branchIndex)
                    }
                    stepResult.logMessage?.let { log.add("  ${stepResult.logMessage}") }
                }
                is ScriptStep.UserConfirmation -> {
                    if (autoConfirm) {
                        // Resume: вложенное подтверждение одобрено заранее — выполняем onConfirm.
                        log.add("  Auto-confirmed (resumed, nested): ${step.prompt}")
                        val confirmResult = executeBranch(step.onConfirm, log, autoConfirm = true)
                        if (!confirmResult.success) {
                            return StepBranchResult(false, confirmResult.errorMessage, branchIndex)
                        }
                    } else if (confirmationHandler != null) {
                        // Foreground: блокирующий диалог даже для вложенного подтверждения.
                        val resolvedPrompt = stepExecutor.resolve(step.prompt) ?: step.prompt
                        val confirmed = awaitConfirmation(resolvedPrompt)
                        if (confirmed == null) {
                            return StepBranchResult(false, "User confirmation timed out", branchIndex)
                        }
                        val branch = if (confirmed) {
                            log.add("  User confirmed: $resolvedPrompt")
                            step.onConfirm
                        } else {
                            log.add("  User cancelled confirmation: $resolvedPrompt")
                            step.onCancel
                        }
                        val r = executeBranch(branch, log, autoConfirm = false)
                        if (!r.success) {
                            return StepBranchResult(false, r.errorMessage, branchIndex)
                        }
                    } else {
                        // Сентинел: runSync превратит в WAITING_CONFIRMATION при фоновом выполнении.
                        // Промпт резолвим, чтобы пользователю показывался итоговый текст.
                        val resolvedPrompt = stepExecutor.resolve(step.prompt) ?: step.prompt
                        return StepBranchResult(false, NESTED_CONFIRMATION_PREFIX + resolvedPrompt, branchIndex)
                    }
                }
                is ScriptStep.HttpRequest -> {
                    val stepResult = stepExecutor.execute(step)
                    if (!stepResult.success) {
                        return StepBranchResult(false, stepResult.errorMessage, branchIndex)
                    }
                    stepResult.logMessage?.let { log.add("  ${stepResult.logMessage}") }
                }
                is ScriptStep.LaunchApp -> {
                    val stepResult = stepExecutor.execute(step)
                    if (!stepResult.success) {
                        return StepBranchResult(false, stepResult.errorMessage, branchIndex)
                    }
                    stepResult.logMessage?.let { log.add("  ${stepResult.logMessage}") }
                }
                is ScriptStep.OpenUrl -> {
                    val stepResult = stepExecutor.execute(step)
                    if (!stepResult.success) {
                        return StepBranchResult(false, stepResult.errorMessage, branchIndex)
                    }
                    stepResult.logMessage?.let { log.add("  ${stepResult.logMessage}") }
                }
                is ScriptStep.BrowserOpen, is ScriptStep.BrowserWait, is ScriptStep.BrowserClick,
                is ScriptStep.BrowserType, is ScriptStep.BrowserExtractText, is ScriptStep.BrowserExists,
                is ScriptStep.BrowserClose -> {
                    val stepResult = stepExecutor.execute(step)
                    if (!stepResult.success) {
                        return StepBranchResult(false, stepResult.errorMessage, branchIndex)
                    }
                    stepResult.logMessage?.let { log.add("  ${stepResult.logMessage}") }
                }
                is ScriptStep.Loop -> {
                    log.add("  Loop: ${step.count} iterations")
                    val loopResult = executeLoopSync(step, log, autoConfirm)
                    if (!loopResult.success) {
                        return StepBranchResult(false, loopResult.errorMessage, branchIndex)
                    }
                }
                is ScriptStep.ForEach -> {
                    log.add("  ForEach over ${step.listVariable}")
                    val feResult = executeForEachSync(step, log, autoConfirm)
                    if (!feResult.success) {
                        return StepBranchResult(false, feResult.errorMessage, branchIndex)
                    }
                }
            }
            branchIndex++
        }
        return StepBranchResult(true, null, branchIndex)
    }

    private fun executeBranchAsync(
        steps: List<ScriptStep>,
        log: MutableList<String>,
        handler: UserConfirmationHandler
    ): StepBranchResult {
        var branchIndex = 0
        while (branchIndex < steps.size) {
            if (isCancelled) {
                return StepBranchResult(false, "Cancelled", branchIndex)
            }
            val step = steps[branchIndex]
            stepListener?.invoke(branchIndex, step)
            log.add("  Branch step $branchIndex: ${step::class.simpleName}")

            when (step) {
                is ScriptStep.SetVariable -> {
                    val stepResult = stepExecutor.execute(step)
                    if (!stepResult.success) {
                        return StepBranchResult(false, stepResult.errorMessage, branchIndex)
                    }
                    stepResult.logMessage?.let { log.add("  ${stepResult.logMessage}") }
                }
                is ScriptStep.Delay -> {
                    val stepResult = stepExecutor.execute(step)
                    if (!stepResult.success) {
                        return StepBranchResult(false, stepResult.errorMessage, branchIndex)
                    }
                    stepResult.logMessage?.let { log.add("  ${stepResult.logMessage}") }
                }
                is ScriptStep.Condition -> {
                    val evalResult = stepExecutor.evaluateCondition(step)
                    if (!evalResult.success) {
                        return StepBranchResult(false, evalResult.errorMessage, branchIndex)
                    }
                    val subBranch = if (evalResult.booleanValue == true) step.onTrue else step.onFalse
                    log.add("  Condition -> ${if (evalResult.booleanValue == true) "onTrue" else "onFalse"} (${subBranch.size} steps)")
                    val subResult = executeBranchAsync(subBranch, log, handler)
                    if (!subResult.success) {
                        return StepBranchResult(false, subResult.errorMessage, branchIndex)
                    }
                }
                is ScriptStep.Notification -> {
                    val stepResult = stepExecutor.execute(step)
                    if (!stepResult.success) {
                        return StepBranchResult(false, stepResult.errorMessage, branchIndex)
                    }
                    stepResult.logMessage?.let { log.add("  ${stepResult.logMessage}") }
                }
                is ScriptStep.UserConfirmation -> {
                    val latch = CountDownLatch(1)
                    var confirmationResult: Boolean? = null

                    handler.requestConfirmation(step.prompt) { confirmed ->
                        confirmationResult = confirmed
                        latch.countDown()
                    }

                    val waited = awaitConfirmationSignal(latch)
                    val confirmed = confirmationResult
                    if (isCancelled) {
                        return StepBranchResult(false, "Cancelled", branchIndex)
                    }
                    if (!waited || confirmed == null) {
                        return StepBranchResult(false, "User confirmation timed out", branchIndex)
                    }
                    if (confirmed) {
                        log.add("  User confirmed: ${step.prompt}")
                        val subResult = executeBranchAsync(step.onConfirm, log, handler)
                        if (!subResult.success) {
                            return StepBranchResult(false, subResult.errorMessage, branchIndex)
                        }
                    } else {
                        log.add("  User cancelled confirmation: ${step.prompt}")
                        val subResult = executeBranchAsync(step.onCancel, log, handler)
                        if (!subResult.success) {
                            return StepBranchResult(false, subResult.errorMessage, branchIndex)
                        }
                    }
                }
                is ScriptStep.HttpRequest -> {
                    val stepResult = stepExecutor.execute(step)
                    if (!stepResult.success) {
                        return StepBranchResult(false, stepResult.errorMessage, branchIndex)
                    }
                    stepResult.logMessage?.let { log.add("  ${stepResult.logMessage}") }
                }
                is ScriptStep.LaunchApp -> {
                    val stepResult = stepExecutor.execute(step)
                    if (!stepResult.success) {
                        return StepBranchResult(false, stepResult.errorMessage, branchIndex)
                    }
                    stepResult.logMessage?.let { log.add("  ${stepResult.logMessage}") }
                }
                is ScriptStep.OpenUrl -> {
                    val stepResult = stepExecutor.execute(step)
                    if (!stepResult.success) {
                        return StepBranchResult(false, stepResult.errorMessage, branchIndex)
                    }
                    stepResult.logMessage?.let { log.add("  ${stepResult.logMessage}") }
                }
                is ScriptStep.BrowserOpen, is ScriptStep.BrowserWait, is ScriptStep.BrowserClick,
                is ScriptStep.BrowserType, is ScriptStep.BrowserExtractText, is ScriptStep.BrowserExists,
                is ScriptStep.BrowserClose -> {
                    val stepResult = stepExecutor.execute(step)
                    if (!stepResult.success) {
                        return StepBranchResult(false, stepResult.errorMessage, branchIndex)
                    }
                    stepResult.logMessage?.let { log.add("  ${stepResult.logMessage}") }
                }
                is ScriptStep.Loop -> {
                    log.add("  Loop: ${step.count} iterations")
                    val loopResult = executeLoopAsync(step, log, handler)
                    if (!loopResult.success) {
                        return StepBranchResult(false, loopResult.errorMessage, branchIndex)
                    }
                }
                is ScriptStep.ForEach -> {
                    log.add("  ForEach over ${step.listVariable}")
                    val feResult = executeForEachAsync(step, log, handler)
                    if (!feResult.success) {
                        return StepBranchResult(false, feResult.errorMessage, branchIndex)
                    }
                }
            }
            branchIndex++
        }
        return StepBranchResult(true, null, branchIndex)
    }

    /** Если ошибка — сентинел вложенного подтверждения, возвращает текст промпта. */
    private fun nestedConfirmationPrompt(errorMessage: String?): String? {
        if (errorMessage != null && errorMessage.startsWith(NESTED_CONFIRMATION_PREFIX)) {
            return errorMessage.removePrefix(NESTED_CONFIRMATION_PREFIX)
        }
        return null
    }

    /** Результат паузы на подтверждении (WAITING_CONFIRMATION). */
    private fun waitingResult(prompt: String, completedIndex: Int, log: List<String>): ScriptExecutionResult {
        return ScriptExecutionResult(
            status = ScriptStatus.WAITING_CONFIRMATION,
            completedStepIndex = completedIndex,
            errorMessage = null,
            executionLog = log.toList(),
            finalVariables = stepExecutor.context.snapshot()
        )
    }

    /**
     * Ожидание подтверждения с короткими интервалами, чтобы cancel() не зависел
     * от ответа UI и не блокировал поток на все 300 секунд.
     */
    private fun awaitConfirmationSignal(latch: CountDownLatch): Boolean {
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(300)
        while (!isCancelled) {
            val remainingNanos = deadline - System.nanoTime()
            if (remainingNanos <= 0L) return false
            val waitNanos = minOf(remainingNanos, TimeUnit.MILLISECONDS.toNanos(100))
            if (latch.await(waitNanos, TimeUnit.NANOSECONDS)) return true
        }
        return false
    }

    /**
     * Блокирующе ждёт ответа пользователя через confirmationHandler (до 300 с).
     * Возвращает true/false, либо null при таймауте/отмене.
     */
    private fun awaitConfirmation(prompt: String): Boolean? {
        val handler = confirmationHandler ?: return null
        val latch = CountDownLatch(1)
        var confirmed: Boolean? = null
        handler.requestConfirmation(prompt) { c ->
            confirmed = c
            latch.countDown()
        }
        val waited = awaitConfirmationSignal(latch)
        if (isCancelled) return null
        return if (waited) confirmed else null
    }

    private fun validateScript(script: ScriptDefinition) {
        if (script.id.isBlank()) {
            throw IllegalArgumentException("Script id cannot be blank")
        }
        if (script.name.isBlank()) {
            throw IllegalArgumentException("Script name cannot be blank")
        }
        if (script.version < 1) {
            throw IllegalArgumentException("Script version must be positive")
        }
        if (script.steps.isEmpty()) {
            throw IllegalArgumentException("Script must have at least one step")
        }
        if (script.steps.size > 1000) {
            throw IllegalArgumentException("Script exceeds maximum of 1000 steps")
        }
        checkNestingDepth(script.steps, 0)
        checkExpandedExecutionBudget(script.steps)
    }

    /**
     * Bounds worst-case repeated work before execution. Parser node-count limits alone
     * do not prevent nested loops from multiplying into billions of runtime steps.
     */
    private fun checkExpandedExecutionBudget(steps: List<ScriptStep>) {
        val limit = MAX_EXPANDED_STEPS.toLong()
        fun estimate(list: List<ScriptStep>): Long {
            var total = 0L
            for (step in list) {
                val nestedCost = when (step) {
                    is ScriptStep.Condition -> maxOf(estimate(step.onTrue), estimate(step.onFalse))
                    is ScriptStep.UserConfirmation -> maxOf(estimate(step.onConfirm), estimate(step.onCancel))
                    is ScriptStep.Loop -> {
                        if (step.count !in 1..MAX_LOOP_ITERATIONS) {
                            throw IllegalArgumentException("Loop count must be between 1 and $MAX_LOOP_ITERATIONS")
                        }
                        (maxOf(1L, estimate(step.body)) * step.count.toLong()).coerceAtMost(limit + 1)
                    }
                    is ScriptStep.ForEach -> (maxOf(1L, estimate(step.body)) * MAX_LOOP_ITERATIONS.toLong()).coerceAtMost(limit + 1)
                    else -> 0L
                }
                total = (total + 1L + nestedCost).coerceAtMost(limit + 1)
                if (total > limit) return total
            }
            return total
        }
        if (estimate(steps) > limit) {
            throw IllegalArgumentException("Script exceeds maximum expanded execution budget of $MAX_EXPANDED_STEPS steps")
        }
    }

    private fun checkNestingDepth(steps: List<ScriptStep>, depth: Int) {
        val maxDepth = 10
        if (depth > maxDepth) {
            throw IllegalArgumentException("Script exceeds maximum nesting depth of $maxDepth")
        }
        for (step in steps) {
            when (step) {
                is ScriptStep.Condition -> {
                    checkNestingDepth(step.onTrue, depth + 1)
                    checkNestingDepth(step.onFalse, depth + 1)
                }
                is ScriptStep.UserConfirmation -> {
                    checkNestingDepth(step.onConfirm, depth + 1)
                    checkNestingDepth(step.onCancel, depth + 1)
                }
                is ScriptStep.Loop -> {
                    checkNestingDepth(step.body, depth + 1)
                }
                is ScriptStep.ForEach -> {
                    checkNestingDepth(step.body, depth + 1)
                }
                else -> { /* no nesting */ }
            }
        }
    }

    private fun executeLoopSync(
        step: ScriptStep.Loop,
        log: MutableList<String>,
        autoConfirm: Boolean = false
    ): StepBranchResult {
        if (step.count > MAX_LOOP_ITERATIONS) {
            return StepBranchResult(false, "Loop count exceeds maximum of $MAX_LOOP_ITERATIONS", 0)
        }
        for (i in 1..step.count) {
            if (isCancelled) return StepBranchResult(false, "Cancelled", i)
            log.add("  Loop iteration $i/${step.count}")
            val r = executeBranch(step.body, log, autoConfirm)
            if (!r.success) return StepBranchResult(false, r.errorMessage, i)
        }
        return StepBranchResult(true, null, step.count)
    }

    private fun executeLoopAsync(
        step: ScriptStep.Loop,
        log: MutableList<String>,
        handler: UserConfirmationHandler
    ): StepBranchResult {
        if (step.count > MAX_LOOP_ITERATIONS) {
            return StepBranchResult(false, "Loop count exceeds maximum of $MAX_LOOP_ITERATIONS", 0)
        }
        for (i in 1..step.count) {
            if (isCancelled) return StepBranchResult(false, "Cancelled", i)
            log.add("  Loop iteration $i/${step.count}")
            val r = executeBranchAsync(step.body, log, handler)
            if (!r.success) return StepBranchResult(false, r.errorMessage, i)
        }
        return StepBranchResult(true, null, step.count)
    }

    private fun executeForEachSync(
        step: ScriptStep.ForEach,
        log: MutableList<String>,
        autoConfirm: Boolean = false
    ): StepBranchResult {
        return executeForEach(step, log) { body, l -> executeBranch(body, l, autoConfirm) }
    }

    private fun executeForEachAsync(
        step: ScriptStep.ForEach,
        log: MutableList<String>,
        handler: UserConfirmationHandler
    ): StepBranchResult {
        return executeForEach(step, log) { body, l -> executeBranchAsync(body, l, handler) }
    }

    private fun executeForEach(
        step: ScriptStep.ForEach,
        log: MutableList<String>,
        runBody: (List<ScriptStep>, MutableList<String>) -> StepBranchResult
    ): StepBranchResult {
        val listValue = stepExecutor.context.get(step.listVariable)
            ?: return StepBranchResult(false, "Unknown variable: ${step.listVariable}", 0)
        if (listValue !is ScriptValue.Str) {
            return StepBranchResult(false, "List variable '${step.listVariable}' must be a JSON array string", 0)
        }
        val array = try {
            org.json.JSONArray(listValue.value)
        } catch (e: Exception) {
            return StepBranchResult(false, "List variable '${step.listVariable}' is not a valid JSON array", 0)
        }
        if (array.length() > MAX_LOOP_ITERATIONS) {
            return StepBranchResult(false, "List size exceeds maximum of $MAX_LOOP_ITERATIONS", 0)
        }
        for (i in 0 until array.length()) {
            if (isCancelled) return StepBranchResult(false, "Cancelled", i)
            log.add("  ForEach[$i/${array.length()}]")
            stepExecutor.context.put(step.itemVariable, JsonPath.anyToScriptValue(array.get(i)))
            val r = runBody(step.body, log)
            if (!r.success) return StepBranchResult(false, r.errorMessage, i)
        }
        return StepBranchResult(true, null, array.length())
    }

    private data class StepBranchResult(
        val success: Boolean,
        val errorMessage: String?,
        val stepsExecuted: Int
    )

    private companion object {
        const val MAX_LOOP_ITERATIONS = 1000
        const val MAX_EXPANDED_STEPS = 10_000
        /** Сентинел: вложенное подтверждение внутри ветки/цикла при фоновом выполнении. */
        const val NESTED_CONFIRMATION_PREFIX = "NESTED_CONFIRMATION_REQUIRED: "
    }
}
