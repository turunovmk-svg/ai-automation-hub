package com.minis.aiautomationhub.script

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

/**
 * Модель сценария автоматизации AI Automation Hub.
 *
 * Сценарий — именованный набор шагов, которые выполняются последовательно.
 * Шаги описываются моделью [ScriptStep]. Сценарий может содержать ветвления
 * и циклы через вложенные [ScriptStep.Condition] и [ScriptStep.Foreach].
 *
 * @property id уникальный идентификатор сценария
 * @property name человекочитаемое имя
 * @property version версия для разрешения конфликтов синхронизации
 * @property steps список шагов верхнего уровня
 * @property status текущий статус (idle, queued, running и т.д.)
 * @property layout позиции узлов для визуального редактора (x, y, width, height)
 * @property connections связи узлов визуального редактора (источник → цели)
 */
data class ScriptDefinition(
    val id: String,
    val name: String,
    val version: Int = 1,
    val steps: List<ScriptStep> = emptyList(),
    val status: ScriptStatus = ScriptStatus.QUEUED,
    val layout: Map<String, NodePosition>? = null,
    val connections: Map<String, List<String>> = emptyMap()
) {
    companion object {
        /**
         * Null-safe разбор JSON сценария.
         *
         * Gson не вызывает Kotlin-конструктор, поэтому default values
         * (steps, connections, version, status) НЕ применяются при отсутствии
         * полей в JSON — старая запись без connections дала бы null и NPE.
         * Здесь результат нормализуется: отсутствующие поля заменяются на
         * значения по умолчанию, битые записи (без id/name) отбрасываются.
         */
        fun fromJsonSafe(gson: com.google.gson.Gson, json: String): ScriptDefinition? {
            return try {
                val parsed = gson.fromJson(json, ScriptDefinition::class.java) ?: return null
                val steps = parsed.steps ?: emptyList()
                val connections = parsed.connections ?: emptyMap()
                val version = if (parsed.version <= 0) 1 else parsed.version
                val status = parsed.status ?: ScriptStatus.QUEUED
                if (parsed.id.isNullOrBlank() || parsed.name.isNullOrBlank()) return null
                parsed.copy(
                    steps = steps,
                    connections = connections,
                    version = version,
                    status = status
                )
            } catch (e: Exception) {
                null
            }
        }
    }
}

/** Позиция и размер узла на визуальной схеме редактора. */
data class NodePosition(
    val x: Float,
    val y: Float,
    val width: Float = 200f,
    val height: Float = 80f
)

/**
 * Значение переменной сценария.
 *
 * Используется для параметров шагов, условий и подстановок.
 */
sealed class ScriptValue {
    data class Str(val value: String) : ScriptValue()
    data class Num(val value: Double) : ScriptValue()
    data class Bool(val value: Boolean) : ScriptValue()
    /** Отсутствующее/нулевое JSON-поле (результат [JsonPath.extract]). */
    object JsonNull : ScriptValue() {
        override fun toString(): String = "JsonNull"
    }
}

/**
 * Шаг сценария.
 *
 * Все шаги поддерживают параметры через подстановки:
 * - {{variableName}} — значение переменной
 * - {{secret:NAME}} — секрет из защищённого хранилища
 *
 * Каждый шаг реализует [executeTool] — контракт единого результата
 * выполнения инструмента (Microsoft Tool Use pattern).
 */
sealed class ScriptStep {

    /** Уникальный идентификатор шага для связей в графе редактора. */
    abstract val id: String

    /**
     * Выполнить шаг и вернуть ToolResult.
     *
     * @param ctx контекст исполнения (хост, переменные, логи, подстановки,
     *            вложенное выполнение, чекпоинты)
     * @return ToolResult выполнения шага
     */
    abstract suspend fun executeTool(ctx: ToolExecutionContext): ToolResult

    /**
     * Удобный вызов executeTool без движка: только листовые шаги.
     * Condition/Loop/Foreach/UserConfirmation требуют полный [ScriptEngine]
     * (бросают CancellationException).
     */
    suspend fun executeTool(host: ScriptHost, variables: MutableMap<String, ScriptValue>): ToolResult =
        executeTool(SimpleToolContext(host, variables))

    /** Установить переменную. */
    data class SetVariable(
        val name: String,
        val value: ScriptValue,
        override val id: String = java.util.UUID.randomUUID().toString()
    ) : ScriptStep() {
        override suspend fun executeTool(ctx: ToolExecutionContext): ToolResult {
            val confirmedOrigin = if (operation != BrowserOperation.READ_TEXT) {
                if (selector.isBlank()) throw ScriptExecutionException("Browser action requires a CSS selector")
                val origin = BrowserAutomationCoordinator.currentOrigin()
                    ?: throw ScriptExecutionException("Browser Manager has no active HTTPS page")
                val prompt = operation.confirmationPrompt(origin, ctx.resolveMasked(selector).take(160))
                val handler = ctx.confirmationHandler
                    ?: throw ConfirmationRequiredException(prompt, id)
                if (!handler(prompt)) throw CancellationException("Browser action rejected by user")
                origin
            } else null
            if (operation != BrowserOperation.READ_TEXT && selector.isBlank()) {
                throw ScriptExecutionException("Browser action requires a CSS selector")
            }
            val resolvedSelector = ctx.resolve(selector)
            val resolvedValue = ctx.resolve(value)
            val result = ctx.host.executeBrowser(
                BrowserActionRequest(
                    operation = operation,
                    selector = resolvedSelector,
                    value = resolvedValue,
                    maxChars = 12_000,
                    confirmationAlreadyGranted = confirmedOrigin != null,
                    confirmedOrigin = confirmedOrigin
                )
            )
            if (!result.success) throw ScriptExecutionException("Browser action failed")
            if (operation == BrowserOperation.READ_TEXT && !storeAs.isNullOrBlank()) {
                ctx.variables[storeAs] = ScriptValue.Str(result.output.take(12_000))
                // Page text can contain authenticated account data and tokens.
                ctx.markSecretDerived(storeAs)
            }
            // Never place form values or page contents in the execution log.
            val summary = if (operation == BrowserOperation.READ_TEXT) {
                "Browser read completed (${result.output.length} characters)"
            } else {
                "Browser action ${operation.wireName} completed"
            }
            ctx.log(summary)
            return ToolResult.success(
                output = summary,
                metadata = mapOf("operation" to operation.wireName, "characterCount" to result.output.length)
            )
        }
    }

    data class HttpRequest(
        val method: String,
        val url: String,
        val body: String? = null,
        val headers: Map<String, String> = emptyMap(),
        val query: Map<String, String> = emptyMap(),
        val timeoutMs: Long = 15_000,
        val maxRetries: Int = 0,
        val retryDelayMs: Long = 1_000,
        val storeResponseAs: String? = null,
        val storeStatusAs: String? = null,
        val extract: Map<String, String> = emptyMap(),
        val failOnHttpError: Boolean = true,
        override val id: String = java.util.UUID.randomUUID().toString()
    ) : ScriptStep() {
        override suspend fun executeTool(ctx: ToolExecutionContext): ToolResult {
            val resolvedUrl = ctx.resolve(url)
            val resolvedBody = body?.let { ctx.resolve(it) }
            val resolvedHeaders = headers.mapValues { ctx.resolve(it.value) }
            val resolvedQuery = query.mapValues { ctx.resolve(it.value) }

            val spec = HttpRequestSpec(
                method = method,
                url = resolvedUrl,
                headers = resolvedHeaders,
                body = resolvedBody,
                timeoutMs = minOf(
                    timeoutMs.coerceIn(1L, 300_000L),
                    ctx.maxHttpTimeoutMs.coerceIn(15_000L, 60_000L)
                ),
                query = resolvedQuery
            )

            val retryLimit = maxRetries.coerceIn(0, MAX_HTTP_RETRIES)
            val boundedRetryDelay = retryDelayMs.coerceIn(0L, MAX_RETRY_DELAY_MS)
            var attempt = 0
            var lastResult: HttpResult
            while (true) {
                attempt++
                ctx.log("HTTP $method ${maskUrlForLog(ctx.resolveMasked(url))} (попытка $attempt)")
                lastResult = ctx.host.executeHttp(spec) { ctx.isCancelled() }
                val retryableStatus = !lastResult.success &&
                    (lastResult.statusCode == 0 || lastResult.statusCode == 429 || lastResult.statusCode in 500..599)
                // Retrying a non-idempotent request after a lost response can duplicate a
                // payment/post/publish side effect. POST/PATCH retries require an explicit
                // Idempotency-Key; safe/idempotent HTTP methods may use bounded retries.
                val normalizedMethod = method.uppercase()
                val methodAllowsRetry = normalizedMethod in setOf("GET", "HEAD", "OPTIONS", "PUT", "DELETE") ||
                    (normalizedMethod in setOf("POST", "PATCH") &&
                        resolvedHeaders.any { (key, value) ->
                            key.equals("Idempotency-Key", ignoreCase = true) && value.isNotBlank()
                        })
                val retryable = retryableStatus && methodAllowsRetry
                if (!retryable || attempt > retryLimit || ctx.isCancelled()) break
                ctx.log("Повтор через ${boundedRetryDelay} мс")
                delay(boundedRetryDelay)
            }
            if (ctx.isCancelled()) throw CancellationException("Выполнение отменено")

            val httpResult = ToolResult.fromHttp(lastResult)
            if (lastResult.success) {
                ctx.log("HTTP ${lastResult.statusCode} OK")
                storeResponseAs?.let { name ->
                    ctx.variables[name] = ScriptValue.Str(lastResult.body)
                    // Ответ может содержать токены/персональные данные; держим его и
                    // производные подстановки замаскированными в журналах.
                    ctx.markSecretDerived(name)
                    ctx.log("Ответ сохранён в $name (${lastResult.body.length} байт)")
                }
                storeStatusAs?.let { name ->
                    ctx.variables[name] = ScriptValue.Num(lastResult.statusCode.toDouble())
                    ctx.log("Статус сохранён в $name (${lastResult.statusCode})")
                }
                extract.forEach { (jsonPath, varName) ->
                    val extracted = JsonPath.extract(lastResult.body, jsonPath)
                    // extract возвращает ScriptValue; JSON_NULL означает «поле отсутствует»
                    if (extracted !is ScriptValue.JsonNull) {
                        ctx.variables[varName] = extracted
                        // Поля из HTTP-ответа также считаются чувствительными по умолчанию.
                        ctx.markSecretDerived(varName)
                        ctx.log("Извлечено $jsonPath -> $varName")
                    } else {
                        ctx.log("Поле $jsonPath не найдено в ответе")
                    }
                }
                val extraMetadata = mutableMapOf<String, Any>()
                storeResponseAs?.let { extraMetadata["storedResponseAs"] = it }
                storeStatusAs?.let { extraMetadata["storedStatusAs"] = it }
                if (extract.isNotEmpty()) {
                    extraMetadata["extractedKeys"] = extract.keys
                }
                return httpResult.copy(metadata = httpResult.metadata + extraMetadata)
            } else {
                return if (failOnHttpError) {
                    // Host/network implementations may return exception details containing
                    // user data, request fragments or credentials. Keep persisted errors generic.
                    throw ScriptExecutionException(
                        "HTTP ${lastResult.statusCode}: запрос не выполнен"
                    )
                } else {
                    // Do not persist arbitrary transport error details in execution history.
                    ctx.log("HTTP ошибка проигнорирована (failOnHttpError=false), статус ${lastResult.statusCode}")
                    httpResult.copy(
                        metadata = httpResult.metadata + mapOf("failOnHttpError" to false)
                    )
                }
            }
        }
    }
}

/**
 * Сравнение двух значений по оператору (числа сравниваются как числа,
 * иначе — как строки).
 */
internal fun compareScriptValues(left: ScriptValue, operator: String, right: ScriptValue): Boolean {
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

/** Убирает параметры запроса из URL в логах, чтобы секреты не попадали в журнал. */
internal fun maskUrlForLog(url: String): String {
    val qIndex = url.indexOf('?')
    return if (qIndex >= 0) url.substring(0, qIndex) + "?***" else url
}

/**
 * Числовое представление значения (для сравнения).
 */
internal fun ScriptValue.toNumberOrNull(): Double? = when (this) {
    is ScriptValue.Num -> value
    is ScriptValue.Str -> value.trim().toDoubleOrNull()
    is ScriptValue.Bool -> null
    is ScriptValue.JsonNull -> null
}