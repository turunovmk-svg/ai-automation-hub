package com.minis.aiautomationhub.script

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.yield

/** Защита от бесконечных/ресурсоёмких циклов (паспорт §4.1). */
const val MAX_LOOP_ITERATIONS = 1000

/** Максимальное число шагов в одном запуске. */
const val MAX_STEPS_PER_RUN = 10_000

/**
 * Интерфейс запроса подтверждения пользователя (Compose-диалог в UI).
 * Фоновый режим (Worker) передаёт null — шаг [ScriptStep.UserConfirmation]
 * завершается явной ошибкой, а не выполняется скрытно.
 */
typealias UserConfirmationHandler = suspend (prompt: String) -> Boolean

/**
 * Интерфейс сохранения чекпоинта выполнения (паспорт §4.1 checkpoint/resume).
 * Вызывается перед каждым шагом верхнего уровня с текущим индексом и переменными.
 */
typealias CheckpointListener = (stepIndex: Int, variables: Map<String, ScriptValue>) -> Unit

/** Чекпоинт выполнения для восстановления (resume). */
data class ExecutionCheckpoint(
    val scriptId: String,
    val stepIndex: Int,
    val variables: Map<String, ScriptValue>
)

/** Движок исполнения сценариев. */
class ScriptEngine(
    private val host: ScriptHost,
    private val confirmationHandler: UserConfirmationHandler? = null,
    private val isCancelled: () -> Boolean = { false },
    private val checkpointListener: CheckpointListener? = null
) {

    private val variables = mutableMapOf<String, ScriptValue>()
    private val logLines = mutableListOf<String>()
    private var stepCount = 0

    suspend fun execute(
        script: ScriptDefinition,
        resumeFrom: ExecutionCheckpoint? = null
    ): ExecutionResult {
        val startTime = System.currentTimeMillis()
        variables.clear()
        logLines.clear()
        stepCount = 0

        // Resume: восстанавливаем переменные из чекпоинта
        if (resumeFrom != null && resumeFrom.scriptId == script.id) {
            variables.putAll(resumeFrom.variables)
            log("Возобновление с шага ${resumeFrom.stepIndex}")
        }
        val startIndex = resumeFrom?.stepIndex ?: 0

        return try {
            executeSteps(script.steps, startIndex = startIndex)
            ExecutionResult(
                status = ScriptStatus.COMPLETED,
                log = logLines.toList(),
                durationMs = System.currentTimeMillis() - startTime
            )
        } catch (e: ScriptExecutionException) {
            log("Ошибка: ${e.message}")
            ExecutionResult(
                status = ScriptStatus.FAILED,
                log = logLines.toList(),
                durationMs = System.currentTimeMillis() - startTime,
                error = e.message
            )
        } catch (e: CancellationException) {
            ExecutionResult(
                status = ScriptStatus.CANCELLED,
                log = logLines.toList(),
                durationMs = System.currentTimeMillis() - startTime,
                error = e.message ?: "Выполнение отменено"
            )
        }
    }

    private suspend fun executeSteps(
        steps: List<ScriptStep>,
        isBranch: Boolean = false,
        startIndex: Int = 0
    ) {
        steps.forEachIndexed { index, step ->
            // Resume: пропускаем уже выполненные шаги верхнего уровня
            if (!isBranch && index < startIndex) return@forEachIndexed
            stepCount++
            if (stepCount > MAX_STEPS_PER_RUN) {
                throw ScriptExecutionException("Превышен лимит шагов за запуск ($MAX_STEPS_PER_RUN)")
            }
            if (isCancelled()) {
                throw kotlinx.coroutines.CancellationException("Выполнение отменено")
            }
            executeStep(step)
            if (!isBranch) {
                checkpointListener?.invoke(index + 1, variables.toMap())
            }
            yield()
        }
    }

    private suspend fun executeStep(step: ScriptStep) {
        when (step) {
            is ScriptStep.SetVariable -> {
                val value = resolveValue(step.value)
                variables[step.name] = value
                log("Переменная ${step.name} = ${value.toLogString()}")
            }

            is ScriptStep.Notification -> {
                val title = resolve(step.title)
                val text = resolve(step.text)
                log("Уведомление: $title")
                val result = host.postNotification(title, text)
                if (!result.success) {
                    throw ScriptExecutionException("Уведомление не доставлено: ${result.message}")
                }
            }

            is ScriptStep.Delay -> {
                log("Задержка ${step.ms} мс")
                delay(step.ms)
            }

            is ScriptStep.Log -> {
                log("Лог: ${resolve(step.message)}")
            }

            is ScriptStep.HttpRequest -> executeHttpStep(step)

            is ScriptStep.LaunchApp -> {
                val packageName = resolve(step.packageName)
                log("Запуск приложения: $packageName")
                val result = host.launchApp(packageName)
                if (!result.success) {
                    throw ScriptExecutionException("Не удалось запустить приложение: ${result.message}")
                }
            }

            is ScriptStep.OpenUrl -> {
                val url = resolve(step.url)
                log("Открытие URL: ${maskUrl(url)}")
                val result = host.openUrl(url)
                if (!result.success) {
                    throw ScriptExecutionException("Не удалось открыть URL: ${result.message}")
                }
            }

            is ScriptStep.UserConfirmation -> {
                log("Запрос подтверждения: ${resolve(step.prompt)}")
                val handler = confirmationHandler
                    ?: throw ScriptExecutionException(
                        "Шаг требует подтверждения пользователя; в фоне без UI выполнение невозможно"
                    )
                val confirmed = handler(resolve(step.prompt))
                log(if (confirmed) "Подтверждено" else "Отменено пользователем")
                executeSteps(if (confirmed) step.onConfirm else step.onCancel, isBranch = true)
            }

            is ScriptStep.Condition -> {
                val left = resolveValue(step.left)
                val right = resolveValue(step.right)
                val passed = compare(left, step.operator, right)
                val branch = if (passed) step.onTrue else step.onFalse
                log("Условие ${left.toLogString()} ${step.operator} ${right.toLogString()} -> ${if (passed) "TRUE" else "FALSE"}")
                executeSteps(branch, isBranch = true)
            }

            is ScriptStep.Loop -> {
                val count = step.count.coerceAtMost(MAX_LOOP_ITERATIONS)
                log("Цикл: $count итераций (лимит $MAX_LOOP_ITERATIONS)")
                for (i in 0 until count) {
                    if (isCancelled()) throw kotlinx.coroutines.CancellationException("Выполнение отменено")
                    variables["__loop_index"] = ScriptValue.Num(i.toDouble())
                    executeSteps(step.body, isBranch = true)
                }
            }

            is ScriptStep.Foreach -> {
                val collection = variables[step.collectionVariable]
                val items = when (collection) {
                    is ScriptValue.Str -> collection.value.split(",").map { it.trim() }.filter { it.isNotEmpty() }
                    else -> emptyList()
                }
                val limited = items.take(MAX_LOOP_ITERATIONS)
                if (items.size > MAX_LOOP_ITERATIONS) {
                    log("Цикл ограничен лимитом: ${limited.size} из ${items.size}")
                }
                log("Цикл по ${step.collectionVariable}: ${limited.size} элементов")
                limited.forEach { item ->
                    if (isCancelled()) throw kotlinx.coroutines.CancellationException("Выполнение отменено")
                    variables[step.itemVariable] = ScriptValue.Str(item)
                    executeSteps(step.body, isBranch = true)
                }
            }
        }
    }

    private suspend fun executeHttpStep(step: ScriptStep.HttpRequest) {
        val url = resolve(step.url)
        val body = step.body?.let { resolve(it) }
        val headers = step.headers.mapValues { resolve(it.value) }
        val query = step.query.mapValues { resolve(it.value) }

        val spec = HttpRequestSpec(
            method = step.method,
            url = url,
            headers = headers,
            body = body,
            timeoutMs = step.timeoutMs,
            query = query
        )

        var attempt = 0
        var lastResult: HttpResult
        while (true) {
            attempt++
            log("HTTP ${step.method} ${maskUrl(url)} (попытка $attempt)")
            lastResult = host.executeHttp(spec)
            if (lastResult.success || attempt > step.maxRetries || isCancelled()) {
                break
            }
            log("Повтор через ${step.retryDelayMs} мс")
            delay(step.retryDelayMs)
        }

        if (lastResult.success) {
            log("HTTP ${lastResult.statusCode} OK")
            step.storeResponseAs?.let { name ->
                variables[name] = ScriptValue.Str(lastResult.body)
                log("Ответ сохранён в $name (${lastResult.body.length} байт)")
            }
            step.storeStatusAs?.let { name ->
                variables[name] = ScriptValue.Num(lastResult.statusCode.toDouble())
            }
            step.extract.forEach { (jsonPath, varName) ->
                val extracted = JsonPath.extract(lastResult.body, jsonPath)
                if (extracted != null) {
                    variables[varName] = ScriptValue.Str(extracted)
                    log("Извлечено $jsonPath -> $varName")
                } else {
                    log("Поле $jsonPath не найдено в ответе")
                }
            }
        } else {
            if (step.failOnHttpError) {
                throw ScriptExecutionException("HTTP ${lastResult.statusCode}: ${lastResult.errorMessage ?: "ошибка запроса"}")
            } else {
                log("HTTP ошибка проигнорирована (failOnHttpError=false): ${lastResult.errorMessage}")
            }
        }
    }

    private fun resolve(text: String): String {
        if (text.isEmpty()) return text
        var result = text
        // Секреты
        SECRET_PATTERN.findAll(result).forEach { match ->
            val name = match.groupValues[1]
            val secretValue = host.resolveSecret(name) ?: ""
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

    private fun compare(left: ScriptValue, operator: String, right: ScriptValue): Boolean {
        val leftNum = left.toNumberOrNull()
        val rightNum = right.toNumberOrNull()
        return if (leftNum != null && rightNum != null) {
            when (operator) {
                ">=" -> leftNum >= rightNum
                "<=" -> leftNum <= rightNum
                ">" -> leftNum > rightNum
                "<" -> leftNum < rightNum
                "==" -> leftNum == rightNum
                "!=" -> leftNum != rightNum
                else -> throw ScriptExecutionException("Неизвестный оператор: $operator")
            }
        } else {
            val leftStr = left.toLogString()
            val rightStr = right.toLogString()
            when (operator) {
                "==" -> leftStr == rightStr
                "!=" -> leftStr != rightStr
                else -> throw ScriptExecutionException("Сравнение строк с '$operator' не поддерживается")
            }
        }
    }

    private fun log(message: String) {
        logLines.add(message)
    }

    /** Маскирование URL в логах: параметры с секретами не пишутся. */
    private fun maskUrl(url: String): String {
        val qIndex = url.indexOf('?')
        return if (qIndex >= 0) url.substring(0, qIndex) + "?***" else url
    }

    private fun ScriptValue.toDisplayString(): String = when (this) {
        is ScriptValue.Str -> value
        is ScriptValue.Num -> if (value % 1.0 == 0.0) value.toLong().toString() else value.toString()
        is ScriptValue.Bool -> value.toString()
    }

    private fun ScriptValue.toNumberOrNull(): Double? = when (this) {
        is ScriptValue.Num -> value
        is ScriptValue.Str -> value.trim().toDoubleOrNull()
        is ScriptValue.Bool -> null
    }

    companion object {
        private val VARIABLE_PATTERN = Regex("""\{\{([A-Za-z_][A-Za-z0-9_]*)}}""")
        private val SECRET_PATTERN = Regex("""\{\{secret:([^}]+)}}""")
    }
}

/** Ошибка исполнения сценария. */
class ScriptExecutionException(message: String) : Exception(message)

/** Значение для лога. */
internal fun ScriptValue.toLogString(): String = when (this) {
    is ScriptValue.Str -> value
    is ScriptValue.Num -> if (value % 1.0 == 0.0) value.toLong().toString() else value.toString()
    is ScriptValue.Bool -> value.toString()
}