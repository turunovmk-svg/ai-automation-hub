package com.minis.aiautomationhub.script

import kotlinx.coroutines.delay

/**
 * Хост исполнения — абстракция над платформенными возможностями.
 *
 * Реализация в приложении: [AndroidScriptHost] (уведомления, HTTP, задержки).
 * В тестах: мок-реализация без Android.
 */
interface ScriptHost {
    /** Показать уведомление пользователю. */
    fun notify(title: String, text: String)

    /** Записать строку в лог выполнения. */
    fun log(message: String)

    /** Выполнить HTTP-запрос. */
    suspend fun httpRequest(method: String, url: String, body: String?, headers: Map<String, String>): HttpResult

    /** Текущее время в миллисекундах (для записей журнала). */
    fun now(): Long
}

/** Результат HTTP-запроса. */
data class HttpResult(
    val statusCode: Int,
    val body: String?,
    val error: String? = null
) {
    val isSuccess: Boolean get() = statusCode in 200..299
}

/** Результат исполнения сценария. */
data class ExecutionResult(
    val status: ScriptStatus,
    val log: List<String>,
    val durationMs: Long,
    val error: String? = null
)

/**
 * Движок исполнения сценариев.
 *
 * Интерпретирует [ScriptStep] последовательно:
 * - SetVariable / Notification / Delay / Log — линейные шаги
 * - Condition — ветвление (исполняется onTrue или onFalse по результату сравнения)
 * - Foreach — цикл по элементам коллекции (разделённой запятыми)
 * - HttpRequest — сетевой запрос через [ScriptHost]
 *
 * Ошибки: сетевые ошибки и исключения фиксируются в логе и приводят
 * к статусу FAILED. Подстановки {{var}} и {{secret:NAME}} разрешаются
 * через [PlaceholderResolver] до передачи хосту.
 */
class ScriptEngine(private val host: ScriptHost) {

    private val variables = mutableMapOf<String, ScriptValue>()
    private val logLines = mutableListOf<String>()

    suspend fun execute(script: ScriptDefinition): ExecutionResult {
        val startTime = host.now()
        variables.clear()
        logLines.clear()

        return try {
            executeSteps(script.steps)
            ExecutionResult(
                status = ScriptStatus.COMPLETED,
                log = logLines.toList(),
                durationMs = host.now() - startTime
            )
        } catch (e: ScriptExecutionException) {
            log("Ошибка: ${e.message}")
            ExecutionResult(
                status = ScriptStatus.FAILED,
                log = logLines.toList(),
                durationMs = host.now() - startTime,
                error = e.message
            )
        }
    }

    private suspend fun executeSteps(steps: List<ScriptStep>) {
        steps.forEach { step -> executeStep(step) }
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
                host.notify(title, text)
            }

            is ScriptStep.Delay -> {
                log("Задержка ${step.ms} мс")
                delay(step.ms)
            }

            is ScriptStep.Log -> {
                log("Лог: ${resolve(step.message)}")
                host.log(resolve(step.message))
            }

            is ScriptStep.HttpRequest -> {
                val url = resolve(step.url)
                val body = step.body?.let { resolve(it) }
                val headers = step.headers.mapValues { resolve(it.value) }
                log("HTTP ${step.method} $url")
                val result = host.httpRequest(step.method, url, body, headers)
                if (result.isSuccess) {
                    log("HTTP ${result.statusCode} OK")
                    step.storeResponseAs?.let { name ->
                        variables[name] = ScriptValue.Str(result.body ?: "")
                        log("Ответ сохранён в $name (${result.body?.length ?: 0} байт)")
                    }
                } else {
                    throw ScriptExecutionException("HTTP ${result.statusCode}: ${result.error ?: "ошибка запроса"}")
                }
            }

            is ScriptStep.Condition -> {
                val left = resolveValue(step.left)
                val right = resolveValue(step.right)
                val passed = compare(left, step.operator, right)
                val branch = if (passed) step.onTrue else step.onFalse
                log("Условие ${left.toLogString()} ${step.operator} ${right.toLogString()} -> ${if (passed) "TRUE" else "FALSE"}")
                executeSteps(branch)
            }

            is ScriptStep.Foreach -> {
                val collection = variables[step.collectionVariable]
                val items = when (collection) {
                    is ScriptValue.Str -> collection.value.split(",").map { it.trim() }.filter { it.isNotEmpty() }
                    else -> emptyList()
                }
                log("Цикл по ${step.collectionVariable}: ${items.size} элементов")
                items.forEach { item ->
                    variables[step.itemVariable] = ScriptValue.Str(item)
                    executeSteps(step.body)
                }
            }
        }
    }

    private fun resolve(text: String): String = PlaceholderResolver.resolve(text, variables)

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
        host.log(message)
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

private fun ScriptValue.toNumberOrNull(): Double? = when (this) {
    is ScriptValue.Num -> value
    is ScriptValue.Str -> value.trim().toDoubleOrNull()
    is ScriptValue.Bool -> null
}