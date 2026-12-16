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
data class ToolResult(
    val success: Boolean,
    val output: String? = null,
    val error: String? = null,
    val metadata: Map<String, Any> = emptyMap()
) {
    companion object {
        /** Успешное выполнение с выводом. */
        fun success(output: String? = null, metadata: Map<String, Any> = emptyMap()): ToolResult =
            ToolResult(true, output, null, metadata)

        /** Ошибка выполнения. */
        fun error(message: String, metadata: Map<String, Any> = emptyMap()): ToolResult =
            ToolResult(false, null, message, metadata)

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
                ToolResult(
                    success = false,
                    // Transport error text may contain URLs, headers, or response fragments.
                    error = "HTTP ${httpResult.statusCode}: request failed",
                    metadata = metadata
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
        // Resolve tokens from the original template only. Replacement values may
        // themselves contain braces (JSON, templates, passwords) and must not be
        // re-interpreted as new variable or secret references.
        return TEMPLATE_TOKEN_PATTERN.replace(text) { match ->
            val secretName = match.groups[1]?.value
            if (secretName != null) {
                val secretValue = host.resolveSecret(secretName)
                if (maskSecrets) {
                    if (secretValue != null) "***" else "{{не задан}}"
                } else {
                    secretValue ?: ""
                }
            } else {
                val name = match.groups[2]?.value.orEmpty()
                if (maskSecrets && name in secretDerivedVariables) {
                    "***"
                } else {
                    variables[name]?.toLogString() ?: ""
                }
            }
        }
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
        val text = (rawValue as? ScriptValue.Str)?.value
        val tainted = text != null && (
            SECRET_PATTERN.containsMatchIn(text) ||
                VARIABLE_PATTERN.findAll(text).any { it.groupValues[1] in secretDerivedVariables }
            )
        // Reassignment replaces the old taint state even when the new value is not a string.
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
internal val TEMPLATE_TOKEN_PATTERN = Regex("""\{\{secret:([^}]+)}}|\{\{([A-Za-z_][A-Za-z0-9_]*)}}""")
internal val SECRET_PATTERN = Regex("""\{\{secret:([^}]+)}}""")

internal fun ScriptValue.toLogString(): String = when (this) {
    is ScriptValue.Str -> value
    is ScriptValue.Num -> if (value % 1.0 == 0.0) value.toLong().toString() else value.toString()
    is ScriptValue.Bool -> value.toString()
    is ScriptValue.JsonNull -> ""
}