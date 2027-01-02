package com.minis.aiautomationhub.script

import kotlinx.coroutines.CancellationException

/**
 * Единый результат выполнения инструмента (шага сценария).
 *
 * Соответствует Microsoft Tool Use pattern: структурированный вывод
 * с указанием успеха, результата и ошибки. Используется для всех типов
 * шагов для унификации обработки и отладки.
 *
 * @property success успешно ли выполнен шаг
 * @property output результат выполнения (текст, данные и т.д.)
 * @property error сообщение об ошибке (если есть)
 * @property metadata дополнительная информация (статус HTTP, размер ответа и т.д.)
 *
 * Важно: значение секрета НИКОГДА не попадает в output/metadata —
 * только маскированное представление.
 */
enum class ToolFailureKind {
    VALIDATION,
    PERMISSION_DENIED,
    AUTHENTICATION,
    RATE_LIMITED,
    NETWORK,
    HTTP_STATUS,
    TIMEOUT,
    CANCELLED,
    UNSUPPORTED,
    HOST_FAILURE,
    UNKNOWN
}

/**
 * A retry is only advisory: callers must also consider idempotency and whether an
 * external side effect may already have happened. Raw transport/provider errors are
 * deliberately excluded from this contract to avoid leaking credentials.
 */
data class ToolResult(
    val success: Boolean,
    val output: String? = null,
    val error: String? = null,
    val metadata: Map<String, Any> = emptyMap(),
    val failureKind: ToolFailureKind? = null,
    val retryable: Boolean = false
) {
    companion object {
        /** Успешное выполнение с выводом. */
        fun success(output: String? = null, metadata: Map<String, Any> = emptyMap()): ToolResult =
            ToolResult(true, output, null, metadata)

        /** Ошибка выполнения. */
        fun error(
            message: String,
            metadata: Map<String, Any> = emptyMap(),
            failureKind: ToolFailureKind = ToolFailureKind.UNKNOWN,
            retryable: Boolean = false
        ): ToolResult = ToolResult(false, null, message, metadata, failureKind, retryable)

        /** HTTP-результат конвертируется в ToolResult без потери информации. */
        fun fromHttp(httpResult: HttpResult): ToolResult {
            val metadata = linkedMapOf<String, Any>(
                "statusCode" to httpResult.statusCode,
                "bodySize" to httpResult.body.length
            )
            return if (httpResult.success) {
                ToolResult(
                    success = true,
                    // Keep response content in explicitly requested workflow variables only.
                    // ExecutionResult.toolResults may be exposed to UI/consumers, so never
                    // duplicate arbitrary server bodies there.
                    output = "HTTP ${httpResult.statusCode} response received (${httpResult.body.length} characters)",
                    metadata = metadata
                )
            } else {
                val failureKind = when (httpResult.statusCode) {
                    401 -> ToolFailureKind.AUTHENTICATION
                    403 -> ToolFailureKind.PERMISSION_DENIED
                    408, 504 -> ToolFailureKind.TIMEOUT
                    429 -> ToolFailureKind.RATE_LIMITED
                    0 -> if (httpResult.retryableNetworkError) ToolFailureKind.NETWORK else ToolFailureKind.UNKNOWN
                    in 400..599 -> ToolFailureKind.HTTP_STATUS
                    else -> ToolFailureKind.UNKNOWN
                }
                ToolResult(
                    success = false,
                    // Transport error text may contain URLs, headers, or response fragments.
                    error = if (httpResult.statusCode == 0) "HTTP transport failed" else "HTTP ${httpResult.statusCode}: request failed",
                    metadata = metadata,
                    failureKind = failureKind,
                    retryable = httpResult.retryableNetworkError
                )
            }
        }

        /** Host result is converted without persisting the adapter's raw message. */
        fun fromHost(hostResult: HostResult): ToolResult {
            val metadata = mapOf<String, Any>(
                "status" to if (hostResult.success) "ok" else "failed"
            )
            return if (hostResult.success) {
                ToolResult(
                    success = true,
                    output = "Host operation completed",
                    metadata = metadata
                )
            } else {
                ToolResult(
                    success = false,
                    error = "Host operation failed",
                    metadata = metadata
                )
            }
        }
    }
}

/**
 * Контекст исполнения шага: всё, что шаг получает от движка.
 *
 * Реализуется [ScriptEngine] (через [ScriptEngine.ToolExecutionContextImpl]),
 * а в JVM-тестах — через [SimpleToolContext].
 */
interface ToolExecutionContext {
    /** Global upper bound for each HTTP request; a step may choose a shorter timeout. */
    val maxHttpTimeoutMs: Long get() = 60_000L
    val host: ScriptHost
    val variables: MutableMap<String, ScriptValue>
    val confirmationHandler: UserConfirmationHandler?

    fun isCancelled(): Boolean
    fun log(message: String)

    /** Полное разрешение подстановок (включая секреты — для внешних побочных эффектов). */
    fun resolve(text: String): String
    /** Маскированное разрешение для логов и вывода (секреты и переменные-секреты → "***"). */
    fun resolveMasked(text: String): String
    fun resolveValue(value: ScriptValue): ScriptValue
    /** Показовое (маскированное) представление значения без раскрытия секретов. */
    fun displayValue(value: ScriptValue): String
    fun trackSecretDerivation(name: String, rawValue: ScriptValue)
    /** Пометить значение как чувствительное даже если секретность пришла из HTTP-ответа. */
    fun markSecretDerived(name: String)
    fun isSecretDerived(name: String): Boolean

    /** Выполнить вложенные шаги (ветки Condition, тело Loop/Foreach, ветки подтверждения). */
    suspend fun executeNested(steps: List<ScriptStep>, trackCompletion: Boolean = true)
    /** Сохранить чекпоинт на текущем шаге (перед паузой подтверждения). */
    suspend fun saveCheckpoint()
}

/**
 * Контекст «одного шага» без движка: поддерживает только листовые шаги
 * (SetVariable, Notification, Delay, Log, LaunchApp, OpenUrl, HttpRequest).
 * Condition/Loop/Foreach/UserConfirmation выбрасывают ошибку — они требуют
 * полный [ScriptEngine].
 */
class SimpleToolContext(
    override val host: ScriptHost,
    override val variables: MutableMap<String, ScriptValue> = mutableMapOf(),
    override val confirmationHandler: UserConfirmationHandler? = null
) : ToolExecutionContext {

    private val secretDerivedVariables = mutableSetOf<String>()

    override fun isCancelled(): Boolean = false

    override fun log(message: String) {
        // Без движка логи не собираются.
    }

    override fun resolve(text: String): String = resolveInner(text, maskSecrets = false)

    override fun resolveMasked(text: String): String = resolveInner(text, maskSecrets = true)

    private fun resolveInner(text: String, maskSecrets: Boolean): String {
        if (text.isEmpty()) return text
        var result = text
        SECRET_PATTERN.findAll(text).forEach { match ->
            val name = match.groupValues[1]
            val secretValue = host.resolveSecret(name)
            val replacement = if (maskSecrets) {
                if (secretValue != null) "***" else "{{не задан}}"
            } else secretValue ?: ""
            result = result.replace(match.value, replacement)
        }
        VARIABLE_PATTERN.findAll(result).forEach { match ->
            val name = match.groupValues[1]
            val value = if (maskSecrets && name in secretDerivedVariables) {
                "***"
            } else {
                variables[name]?.toLogString() ?: ""
            }
            result = result.replace(match.value, value)
        }
        return result
    }

    override fun resolveValue(value: ScriptValue): ScriptValue = when (value) {
        is ScriptValue.Str -> ScriptValue.Str(resolve(value.value))
        else -> value
    }

    override fun displayValue(value: ScriptValue): String = when (value) {
        is ScriptValue.Str -> resolveMasked(value.value)
        else -> value.toLogString()
    }

    override fun trackSecretDerivation(name: String, rawValue: ScriptValue) {
        val text = (rawValue as? ScriptValue.Str)?.value ?: return
        val tainted = SECRET_PATTERN.containsMatchIn(text) ||
            VARIABLE_PATTERN.findAll(text).any { it.groupValues[1] in secretDerivedVariables }
        if (tainted) secretDerivedVariables.add(name) else secretDerivedVariables.remove(name)
    }

    override fun markSecretDerived(name: String) {
        secretDerivedVariables.add(name)
    }

    override fun isSecretDerived(name: String): Boolean = name in secretDerivedVariables

    override suspend fun executeNested(steps: List<ScriptStep>, trackCompletion: Boolean) {
        throw CancellationException("Вложенные шаги требуют полный движок (ScriptEngine)")
    }

    override suspend fun saveCheckpoint() {
        // Контекст без движка не сохраняет чекпоинты.
    }
}

/** Идентификаторы и шаблоны подстановок (общие для движка и тестового контекста). */
internal val VARIABLE_PATTERN = Regex("""\{\{([A-Za-z_][A-Za-z0-9_]*)}}""")
internal val SECRET_PATTERN = Regex("""\{\{secret:([^}]+)}}""")

internal fun ScriptValue.toLogString(): String = when (this) {
    is ScriptValue.Str -> value
    is ScriptValue.Num -> if (value % 1.0 == 0.0) value.toLong().toString() else value.toString()
    is ScriptValue.Bool -> value.toString()
    is ScriptValue.JsonNull -> ""
}

/**
 * Bounds the result exposed by the engine, independently of adapter implementation.
 * Non-string metadata remains typed; string metadata and keys are capped as well.
 */
internal fun ToolResult.bounded(maxChars: Int): ToolResult {
    require(maxChars > 0) { "maxChars must be positive" }
    val boundedMetadata = metadata.entries.take(32).associate { (key, value) ->
        key.take(80) to if (value is String) value.take(maxChars) else value
    }
    return copy(
        output = output?.take(maxChars),
        error = error?.take(maxChars),
        metadata = boundedMetadata
    )
}
