package com.minis.aiautomationhub.script.automation

import com.minis.aiautomationhub.integration.connectors.ConnectorRegistry
import com.minis.aiautomationhub.mcp.McpClient
import com.minis.aiautomationhub.mcp.McpConnectionState
import com.minis.aiautomationhub.script.ExecutionResult
import com.minis.aiautomationhub.script.ScriptDefinition
import com.minis.aiautomationhub.script.ScriptStatus
import com.minis.aiautomationhub.script.ScriptStep
import com.minis.aiautomationhub.script.SecretStore
import com.minis.aiautomationhub.script.UserConfirmationHandler
import kotlinx.coroutines.CancellationException
import java.util.UUID
import java.time.Instant
import java.util.regex.Pattern

/**
 * Высокоуровневый Automation Engine для AI Automation Hub.
 *
 * Обёртка над [ScriptExecutor], добавляющая:
 * 1. Проверку доступности подключений (MCP/REST/секреты) перед стартом
 * 2. Отслеживание статуса каждого шага (PLANNED/EXECUTED/SKIPPED/ERROR)
 * 3. Версионирование сценария при модификации
 * 4. Решение о повторном выполнении (idempotent retry)
 * 5. Паузу и безопасное возобновление
 *
 * Разделение ответственности:
 * - AI-планирование (generation plans) — через AiProvider (не здесь)
 * - Детерминированное исполнение — через ScriptExecutor → ScriptEngine
 * - Оркестрация запуска/проверок/статусов — здесь
 */
class AutomationEngine(
    private val scriptExecutor: ScriptExecutor,
    private val secretStore: SecretStore,
    private val mcpClient: McpClient? = null,
    private val connectorRegistry: ConnectorRegistry? = null
) {

    private val SECRET_PATTERN = Pattern.compile("""\{\{secret:([A-Za-z0-9_.-]+)}}""")

    /**
     * Запуск сценария с полной проверкой готовности.
     *
     * Порядок действий:
     * 1. Валидация сценария (через ScriptExecutor → ScriptRunner → ScriptGraphValidator)
     * 2. Проверка доступности всех подключений (секреты, MCP, коннекторы)
     * 3. Запуск через ScriptExecutor (детерминированное исполнение)
     * 4. Преобразование результата в AutomationRunResult со статусами шагов
     *
     * @param script сценарий для выполнения
     * @param resume восстановить из чекпоинта, если есть
     * @param confirmationHandler обработчик подтверждений пользователя
     * @param checkConnections выполнять ли предварительную проверку подключений
     * @return результат запуска
     */
    suspend fun runScript(
        script: ScriptDefinition,
        resume: Boolean = false,
        confirmationHandler: UserConfirmationHandler? = null,
        checkConnections: Boolean = true
    ): AutomationRunResult {
        val startedAt = Instant.now()
        val runId = UUID.randomUUID().toString()

        // 2. Предварительная проверка подключений (только для нового запуска, не resume)
        if (checkConnections && !resume) {
            val connCheck = checkConnections(script)
            if (!connCheck.allAvailable) {
                val failedRun = AutomationRunStatusHelper.automationRunFromExecutionResult(
                    id = runId,
                    result = ExecutionResult(
                        status = ScriptStatus.FAILED,
                        log = listOf("Проверка подключений не пройдена: ${connCheck.unavailable.joinToString { it }}"),
                        durationMs = 0,
                        error = "CONNECTION_UNAVAILABLE"
                    ),
                    script = script,
                    startedAt = startedAt,
                    stopReason = "CONNECTION_UNAVAILABLE"
                )
                return AutomationRunResult.Failed(
                    run = failedRun,
                    stopReason = "CONNECTION_UNAVAILABLE",
                    error = "Не все подключения доступны: ${connCheck.unavailable.joinToString { it }}"
                )
            }
        }

        // 3. Запуск через ScriptExecutor
        try {
            val result = scriptExecutor.run(script, resume, confirmationHandler)
            val finishedAt = Instant.now()

            return when (result.status) {
                ScriptStatus.COMPLETED -> {
                    val run = AutomationRunStatusHelper.automationRunFromExecutionResult(
                        id = runId,
                        result = result,
                        script = script,
                        startedAt = startedAt
                    ).copy(finishedAt = finishedAt, durationMs = finishedAt.toEpochMilli() - startedAt.toEpochMilli())
                    AutomationRunResult.Completed(run = run)
                }
                ScriptStatus.FAILED -> {
                    val run = AutomationRunStatusHelper.automationRunFromExecutionResult(
                        id = runId,
                        result = result,
                        script = script,
                        startedAt = startedAt,
                        stopReason = result.error ?: "UNKNOWN_ERROR"
                    ).copy(finishedAt = finishedAt, durationMs = finishedAt.toEpochMilli() - startedAt.toEpochMilli())
                    AutomationRunResult.Failed(
                        run = run,
                        stopReason = result.error ?: "UNKNOWN_ERROR",
                        error = result.error ?: "Неизвестная ошибка выполнения"
                    )
                }
                ScriptStatus.CANCELLED -> {
                    val run = AutomationRunStatusHelper.automationRunFromExecutionResult(
                        id = runId,
                        result = result,
                        script = script,
                        startedAt = startedAt,
                        stopReason = "CANCELLED"
                    ).copy(finishedAt = finishedAt, durationMs = finishedAt.toEpochMilli() - startedAt.toEpochMilli())
                    AutomationRunResult.Cancelled(run = run)
                }
                ScriptStatus.WAITING_CONFIRMATION -> {
                    val run = AutomationRunStatusHelper.automationRunFromExecutionResult(
                        id = runId,
                        result = result,
                        script = script,
                        startedAt = startedAt,
                        stopReason = "WAITING_CONFIRMATION"
                    )
                    AutomationRunResult.WaitingConfirmation(
                        run = run,
                        confirmationStepId = result.confirmationStepId ?: "unknown",
                        prompt = result.error ?: "Требуется подтверждение"
                    )
                }
                ScriptStatus.QUEUED -> {
                    val run = AutomationRunStatusHelper.automationRunFromExecutionResult(
                        id = runId,
                        result = result,
                        script = script,
                        startedAt = startedAt
                    )
                    AutomationRunResult.Queued(run = run)
                }
                else -> {
                    AutomationRunResult.Failed(
                        run = AutomationRunStatusHelper.automationRunFromExecutionResult(
                            id = runId,
                            result = result,
                            script = script,
                            startedAt = startedAt,
                            stopReason = "UNKNOWN_STATUS"
                        ),
                        stopReason = "UNKNOWN_STATUS",
                        error = "Неизвестный статус выполнения: ${result.status}"
                    )
                }
            }
        } catch (e: CancellationException) {
            val finishedAt = Instant.now()
            val run = AutomationRunStatusHelper.automationRunFromExecutionResult(
                id = runId,
                result = ExecutionResult(
                    status = ScriptStatus.CANCELLED,
                    log = listOf("Выполнение отменено"),
                    durationMs = finishedAt.toEpochMilli() - startedAt.toEpochMilli(),
                    error = e.message
                ),
                script = script,
                startedAt = startedAt,
                stopReason = "CANCELLED"
            ).copy(finishedAt = finishedAt, durationMs = finishedAt.toEpochMilli() - startedAt.toEpochMilli())
            return AutomationRunResult.Cancelled(run = run)
        } catch (e: Exception) {
            val finishedAt = Instant.now()
            val run = AutomationRunStatusHelper.automationRunFromExecutionResult(
                id = runId,
                result = ExecutionResult(
                    status = ScriptStatus.FAILED,
                    log = listOf("Непредвиденная ошибка: ${e.javaClass.simpleName}"),
                    durationMs = finishedAt.toEpochMilli() - startedAt.toEpochMilli(),
                    error = "UNEXPECTED_ERROR"
                ),
                script = script,
                startedAt = startedAt,
                stopReason = "UNEXPECTED_ERROR"
            ).copy(finishedAt = finishedAt, durationMs = finishedAt.toEpochMilli() - startedAt.toEpochMilli())
            return AutomationRunResult.Failed(
                run = run,
                stopReason = "UNEXPECTED_ERROR",
                error = "Непредвиденная ошибка: ${e.message}"
            )
        }
    }

    /**
     * Проверка доступности всех подключений, на которые ссылается сценарий.
     *
     * Проверяются:
     * - Секреты ({{secret:NAME}}) — существуют ли в SecretStore
     *   MCP-серверы — подключены ли (через McpClient, если передан)
     * - REST-коннекторы — в состоянии CONNECTED (через ConnectorRegistry, если передан)
     */
    fun checkConnections(script: ScriptDefinition): ConnectionAvailabilityCheck {
        val checkedSecrets = mutableListOf<String>()
        val checkedMcpServers = mutableListOf<String>()
        val checkedConnectors = mutableListOf<String>()
        val unavailable = mutableListOf<String>()

        // Извлекаем ссылки на секреты из всех шагов (включая вложенные)
        val secretNames = extractSecretNames(script.steps)
        for (secretName in secretNames) {
            checkedSecrets.add(secretName)
            val value = secretStore.get(secretName)
            if (value == null) {
                unavailable.add("Секрет '$secretName' не настроен")
            }
        }

        // Извлекаем URL HTTP-запросов и проверяем MCP-серверы
        val httpUrls = extractHttpUrls(script.steps)
        for (url in httpUrls) {
            checkedMcpServers.add(url)
            if (mcpClient != null) {
                // Ищем MCP-сервер с совпадающим URL
                val server = mcpClient.listConnections().firstOrNull { it.url == url }
                if (server == null || server.state != McpConnectionState.CONNECTED) {
                    unavailable.add("MCP-сервер '$url' не подключен (состояние: ${server?.state?.name ?: "неизвестно"})")
                }
            }
        }

        // Проверяем коннекторы из реестра (если передан)
        if (connectorRegistry != null) {
            for (connector in connectorRegistry.all()) {
                checkedConnectors.add(connector.id)
                if (connector.authState == com.minis.aiautomationhub.integration.connectors.ConnectorAuthState.NOT_CONFIGURED ||
                    connector.authState == com.minis.aiautomationhub.integration.connectors.ConnectorAuthState.FAILED ||
                    connector.authState == com.minis.aiautomationhub.integration.connectors.ConnectorAuthState.DENIED
                ) {
                    unavailable.add("Коннектор '${connector.name}' (${connector.id}) не авторизован (${connector.authState})")
                }
            }
        }

        return ConnectionAvailabilityCheck(
            allAvailable = unavailable.isEmpty(),
            unavailable = unavailable,
            checkedSecrets = checkedSecrets,
            checkedMcpServers = checkedMcpServers,
            checkedConnectors = checkedConnectors
        )
    }

    /**
     * Принятие решения о повторном выполнении неидемпотентного шага.
     *
     * Автоматический повтор допустим только если:
     * - HTTP-метод идемпотентен (GET/HEAD/OPTIONS/DELETE);
     * - Ошибка распознана как временная сетевая (timeout, 429, 5xx);
     * - Лимит повторов ещё не исчерпан.
     *
     * Неидемпотентные запросы не повторяются автоматически даже при timeout:
     * сервер мог выполнить действие до разрыва соединения, поэтому исход неоднозначен.
     */
    fun decideRetry(
        step: ScriptStep,
        lastError: String?,
        retryCount: Int,
        maxRetries: Int = 3
    ): RetryDecision {
        if (retryCount >= maxRetries) {
            return RetryDecision(
                shouldRetry = false,
                retryDelayMs = 0,
                reason = "Достигнут лимит повторов ($maxRetries)"
            )
        }

        val isIdempotent = when (step) {
            is com.minis.aiautomationhub.script.ScriptStep.HttpRequest -> {
                val method = step.method.uppercase()
                method == "GET" || method == "HEAD" || method == "OPTIONS" || method == "DELETE"
            }
            else -> false
        }

        val isNetworkError = lastError != null && (
            lastError.contains("timeout", ignoreCase = true) ||
                lastError.contains("network", ignoreCase = true) ||
                lastError.contains("500", ignoreCase = true) ||
                lastError.contains("502", ignoreCase = true) ||
                lastError.contains("503", ignoreCase = true) ||
                lastError.contains("504", ignoreCase = true) ||
                lastError.contains("429", ignoreCase = true)
        )

        // A network timeout does not prove that a remote side effect did not happen.
        // Retry only when the HTTP method is idempotent AND the failure is transient.
        // In particular, never automatically replay POST after an ambiguous outcome.
        val shouldRetry = isIdempotent && isNetworkError
        val delayMs = if (shouldRetry) (1000L * (retryCount + 1)) else 0L

        return RetryDecision(
            shouldRetry = shouldRetry,
            retryDelayMs = delayMs,
            reason = when {
                shouldRetry -> "Повтор разрешён (идемпотентный метод и временная сетевая ошибка)"
                !isIdempotent && isNetworkError -> "Повтор запрещён: результат неидемпотентной операции неоднозначен"
                isIdempotent -> "Повтор запрещён: ошибка не распознана как временная сетевая"
                else -> "Повтор запрещён: неидемпотентная операция"
            }
        )
    }

    /**
     * Модификация сохранённого сценария с инкрементом версии.
     *
     * Возвращает новый ScriptDefinition с version + 1.
     * Исходный сценарий не модифицируется (иммутабельность).
     */
    fun modifyScript(
        script: ScriptDefinition,
        newSteps: List<com.minis.aiautomationhub.script.ScriptStep>,
        changeDescription: String
    ): ScriptModificationResult {
        val newVersion = script.version + 1
        val newScript = script.copy(
            version = newVersion,
            steps = newSteps,
            status = com.minis.aiautomationhub.script.ScriptStatus.QUEUED
        )
        return ScriptModificationResult(
            script = newScript,
            previousVersion = script.version,
            newVersion = newVersion,
            changeDescription = changeDescription
        )
    }

    /**
     * Пауза выполнения сценария (через ScriptExecutor.cancel + сохранение чекпоинта).
     * Возвращает true, если сценарий был найден и отправлена команда отмены.
     */
    fun pause(scriptId: String): Boolean {
        if (!scriptExecutor.isRunning(scriptId)) return false
        scriptExecutor.cancel(scriptId)
        return true
    }

    /**
     * Возобновление выполнения из чекпоинта.
     * Делегирует ScriptExecutor.run(script, resume = true).
     */
    suspend fun resume(
        script: ScriptDefinition,
        confirmationHandler: UserConfirmationHandler? = null
    ): AutomationRunResult {
        return runScript(script, resume = true, confirmationHandler = confirmationHandler, checkConnections = false)
    }

    // ==================== PRIVATE ====================

    private fun extractSecretNames(steps: List<com.minis.aiautomationhub.script.ScriptStep>): List<String> {
        val names = linkedSetOf<String>()
        fun collect(steps: List<com.minis.aiautomationhub.script.ScriptStep>) {
            for (step in steps) {
                // Проверяем текстовые поля шага на {{secret:NAME}}
                val textFields = when (step) {
                    is com.minis.aiautomationhub.script.ScriptStep.HttpRequest -> listOf(step.url, step.body ?: "") + step.headers.values + step.query.values
                    is com.minis.aiautomationhub.script.ScriptStep.XPublishText -> listOf(step.text)
                    is com.minis.aiautomationhub.script.ScriptStep.Notification -> listOf(step.title, step.text)
                    is com.minis.aiautomationhub.script.ScriptStep.Log -> listOf(step.message)
                    is com.minis.aiautomationhub.script.ScriptStep.UserConfirmation -> listOf(step.prompt)
                    is com.minis.aiautomationhub.script.ScriptStep.SetVariable -> listOf(step.value.toString())
                    is com.minis.aiautomationhub.script.ScriptStep.Delay -> emptyList()
                    is com.minis.aiautomationhub.script.ScriptStep.Condition -> emptyList()
                    is com.minis.aiautomationhub.script.ScriptStep.Loop -> emptyList()
                    is com.minis.aiautomationhub.script.ScriptStep.Foreach -> emptyList()
                    is com.minis.aiautomationhub.script.ScriptStep.LaunchApp -> listOf(step.packageName)
                    is com.minis.aiautomationhub.script.ScriptStep.AndroidAppAction -> listOf(step.targetPackage, step.selector, step.value)
                    is com.minis.aiautomationhub.script.ScriptStep.OpenUrl -> listOf(step.url)
                    is com.minis.aiautomationhub.script.ScriptStep.BrowserAction -> listOf(step.selector, step.value)
                    else -> emptyList()
                }
                for (text in textFields) {
                    val matcher = SECRET_PATTERN.matcher(text)
                    val matches = mutableListOf<java.util.regex.MatchResult>()
                    while (matcher.find()) {
                        matches.add(matcher.toMatchResult())
                    }
                    for (match in matches) {
                        names.add(match.group(1))
                    }
                }

                // Рекурсивно обходим вложенные шаги
                when (step) {
                    is com.minis.aiautomationhub.script.ScriptStep.Condition -> {
                        collect(step.onTrue)
                        collect(step.onFalse)
                    }
                    is com.minis.aiautomationhub.script.ScriptStep.UserConfirmation -> {
                        collect(step.onConfirm)
                        collect(step.onCancel)
                    }
                    is com.minis.aiautomationhub.script.ScriptStep.Loop -> collect(step.body)
                    is com.minis.aiautomationhub.script.ScriptStep.Foreach -> collect(step.body)
                    else -> Unit
                }
            }
        }
        collect(steps)
        return names.toList()
    }

    private fun extractHttpUrls(steps: List<com.minis.aiautomationhub.script.ScriptStep>): List<String> {
        val urls = linkedSetOf<String>()
        fun collect(steps: List<com.minis.aiautomationhub.script.ScriptStep>) {
            for (step in steps) {
                when (step) {
                    is com.minis.aiautomationhub.script.ScriptStep.HttpRequest -> urls.add(step.url)
                    is com.minis.aiautomationhub.script.ScriptStep.OpenUrl -> urls.add(step.url)
                    else -> Unit
                }
                when (step) {
                    is com.minis.aiautomationhub.script.ScriptStep.Condition -> {
                        collect(step.onTrue)
                        collect(step.onFalse)
                    }
                    is com.minis.aiautomationhub.script.ScriptStep.UserConfirmation -> {
                        collect(step.onConfirm)
                        collect(step.onCancel)
                    }
                    is com.minis.aiautomationhub.script.ScriptStep.Loop -> collect(step.body)
                    is com.minis.aiautomationhub.script.ScriptStep.Foreach -> collect(step.body)
                    else -> Unit
                }
            }
        }
        collect(steps)
        return urls.toList()
    }
}
