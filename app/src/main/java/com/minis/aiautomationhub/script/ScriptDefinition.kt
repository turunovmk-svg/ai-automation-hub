package com.minis.aiautomationhub.script

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import com.minis.aiautomationhub.android.AutomationAccessibilityService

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
        private const val MAX_SERIALIZED_SCRIPT_CHARS = 1_000_000
        private const val MAX_JSON_NESTING_DEPTH = 64

        /**
         * A byte/character limit alone does not stop a small, adversarially deeply nested
         * JSON document from exhausting the parser stack. Scan structural nesting while
         * respecting quoted strings and escapes before invoking Gson.
         */
        private fun hasSafeJsonNesting(json: String): Boolean {
            var depth = 0
            var inString = false
            var escaped = false
            for (char in json) {
                if (inString) {
                    when {
                        escaped -> escaped = false
                        char == '\\' -> escaped = true
                        char == '"' -> inString = false
                    }
                    continue
                }
                when (char) {
                    '"' -> inString = true
                    '{', '[' -> {
                        depth++
                        if (depth > MAX_JSON_NESTING_DEPTH) return false
                    }
                    '}', ']' -> {
                        depth--
                        if (depth < 0) return false
                    }
                }
            }
            return depth == 0 && !inString
        }

        fun fromJsonSafe(gson: com.google.gson.Gson, json: String): ScriptDefinition? {
            // Bound input and structural depth before Gson allocates the object graph.
            if (json.length > MAX_SERIALIZED_SCRIPT_CHARS || !hasSafeJsonNesting(json)) return null
            return try {
                val parsed = gson.fromJson(json, ScriptDefinition::class.java) ?: return null
                val steps = parsed.steps ?: emptyList()
                // Gson can populate a Kotlin List<ScriptStep> with null elements even
                // though the declared element type is non-null. Reject corruption before
                // ScriptRunner can dereference a missing step.
                if (steps.any { it == null }) return null
                val connections = parsed.connections ?: emptyMap()
                val layout = parsed.layout
                // Gson can bypass Kotlin non-null declarations. Reject corrupt graph metadata
                // before Compose receives NaN/Infinity coordinates or malformed connection lists.
                if (layout?.any { (nodeId, position) ->
                        nodeId.isBlank() || position == null ||
                            !position.x.isFinite() || !position.y.isFinite() ||
                            !position.width.isFinite() || !position.height.isFinite() ||
                            position.width <= 0f || position.height <= 0f
                    } == true
                ) return null
                if (connections.any { (source, targets) ->
                        source.isBlank() || targets == null || targets.any { it.isNullOrBlank() }
                    }
                ) return null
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
enum class AndroidActionOperation(val wireName: String) {
    CLICK_TEXT("click-text"),
    CLICK_VIEW_ID("click-view-id"),
    SET_TEXT_BY_VIEW_ID("set-text-by-view-id"),
    READ_TEXT_BY_VIEW_ID("read-text-by-view-id"),
    WAIT_FOR_TEXT("wait-for-text"),
    SCROLL_FORWARD("scroll-forward"),
    SCROLL_BACKWARD("scroll-backward"),
    PRESS_BACK("press-back");

    companion object {
        fun fromWireName(value: String): AndroidActionOperation =
            values().firstOrNull { it.wireName == value }
                ?: throw IllegalArgumentException("Unknown Android action operation")
    }
}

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
            val resolved = ctx.resolveValue(value)
            ctx.variables[name] = resolved
            ctx.trackSecretDerivation(name, value)
            val display = ctx.displayValue(value)
            ctx.log("Переменная $name = $display")
            return ToolResult.success(
                output = "Variable $name set to $display",
                metadata = mapOf("variableName" to name, "variableValue" to display)
            )
        }
    }

    /** Показать уведомление. */
    data class Notification(
        val title: String,
        val text: String,
        override val id: String = java.util.UUID.randomUUID().toString()
    ) : ScriptStep() {
        override suspend fun executeTool(ctx: ToolExecutionContext): ToolResult {
            val resolvedTitle = ctx.resolve(title)
            val resolvedText = ctx.resolve(text)
            val result = ctx.host.postNotification(resolvedTitle, resolvedText)
            if (!result.success) {
                throw ScriptExecutionException("Уведомление не доставлено")
            }
            val maskedTitle = ctx.resolveMasked(title)
            val maskedText = ctx.resolveMasked(text)
            if (result.suppressed) {
                ctx.log("Уведомление пропущено: отключено в настройках")
            } else {
                ctx.log("Уведомление: $maskedTitle")
            }
            return ToolResult.fromHost(result).copy(
                output = if (result.suppressed) {
                    "Notification skipped: disabled in app settings"
                } else {
                    "Notification sent: $maskedTitle"
                },
                metadata = ToolResult.fromHost(result).metadata + mapOf(
                    "title" to maskedTitle,
                    "text" to maskedText,
                    "delivered" to !result.suppressed
                )
            )
        }
    }

    /** Задержка выполнения. */
    data class Delay(
        val ms: Long,
        override val id: String = java.util.UUID.randomUUID().toString()
    ) : ScriptStep() {
        override suspend fun executeTool(ctx: ToolExecutionContext): ToolResult {
            val boundedMs = ms.coerceIn(0L, MAX_DELAY_MS)
            ctx.log("Задержка ${boundedMs} мс")
            // Cooperative stop must not wait out a long delay: WorkManager
            // cancellation is signalled only through ctx.isCancelled().
            var remainingMs = boundedMs
            while (remainingMs > 0L) {
                if (ctx.isCancelled()) throw CancellationException("Выполнение отменено")
                val quantumMs = remainingMs.coerceAtMost(DELAY_CANCEL_QUANTUM_MS)
                delay(quantumMs)
                remainingMs -= quantumMs
            }
            if (ctx.isCancelled()) throw CancellationException("Выполнение отменено")
            return ToolResult.success(
                output = "Delay completed: ${ms}ms",
                metadata = mapOf("durationMs" to ms)
            )
        }
    }

    /** Запись в журнал выполнения. */
    data class Log(
        val message: String,
        override val id: String = java.util.UUID.randomUUID().toString()
    ) : ScriptStep() {
        override suspend fun executeTool(ctx: ToolExecutionContext): ToolResult {
            val masked = ctx.resolveMasked(message)
            ctx.log(masked)
            return ToolResult.success(
                output = masked,
                metadata = mapOf("message" to masked)
            )
        }
    }

    /** Условная проверка с ветвлением. */
    data class Condition(
        val left: ScriptValue,
        val operator: String,
        val right: ScriptValue,
        val onTrue: List<ScriptStep>,
        val onFalse: List<ScriptStep>,
        override val id: String = java.util.UUID.randomUUID().toString()
    ) : ScriptStep() {
        override suspend fun executeTool(ctx: ToolExecutionContext): ToolResult {
            val resolvedLeft = ctx.resolveValue(left)
            val resolvedRight = ctx.resolveValue(right)
            val passed = compareScriptValues(resolvedLeft, operator, resolvedRight)
            val branch = if (passed) onTrue else onFalse
            ctx.log(
                "Условие ${ctx.displayValue(left)} $operator ${ctx.displayValue(right)} -> ${if (passed) "TRUE" else "FALSE"}"
            )
            ctx.executeNested(branch)
            return ToolResult.success(
                output = "Condition $operator ${if (passed) "passed" else "failed"}",
                metadata = mapOf(
                    "left" to ctx.displayValue(left),
                    "operator" to operator,
                    "right" to ctx.displayValue(right),
                    "result" to passed
                )
            )
        }
    }

    /** Цикл по коллекции (значение переменной — элементы через запятую). */
    data class Foreach(
        val collectionVariable: String,
        val itemVariable: String,
        val body: List<ScriptStep>,
        override val id: String = java.util.UUID.randomUUID().toString()
    ) : ScriptStep() {
        override suspend fun executeTool(ctx: ToolExecutionContext): ToolResult {
            val collection = ctx.variables[collectionVariable]
            val items = when (collection) {
                is ScriptValue.Str -> collection.value.take(MAX_COLLECTION_CHARS).split(",").map { it.trim() }.filter { it.isNotEmpty() }
                else -> emptyList()
            }
            val limited = items.take(MAX_LOOP_ITERATIONS)
            if (items.size > MAX_LOOP_ITERATIONS) {
                ctx.log("Цикл ограничен лимитом: ${limited.size} из ${items.size}")
            }
            ctx.log("Цикл по $collectionVariable: ${limited.size} элементов")

            limited.forEach { item ->
                if (ctx.isCancelled()) throw CancellationException("Выполнение отменено")
                ctx.variables[itemVariable] = ScriptValue.Str(item)
                // Propagate secret taint from the collection to each item. Otherwise a
                // secret-derived collection could be split into an unmasked loop variable.
                // Recompute the public case too, so an old taint does not leak across runs.
                if (ctx.isSecretDerived(collectionVariable)) {
                    ctx.markSecretDerived(itemVariable)
                } else {
                    ctx.trackSecretDerivation(itemVariable, ScriptValue.Str(item))
                }
                // Тело Foreach выполняется многократно — не отслеживаем шаги в completedStepIds
                ctx.executeNested(body, trackCompletion = false)
            }

            return ToolResult.success(
                output = "Foreach loop completed: ${limited.size} items",
                metadata = mapOf(
                    "collectionVariable" to collectionVariable,
                    "itemVariable" to itemVariable,
                    "itemsProcessed" to limited.size
                )
            )
        }
    }

    /** Цикл с фиксированным числом итераций (ограничен лимитом движка). */
    data class Loop(
        val count: Int,
        val body: List<ScriptStep>,
        override val id: String = java.util.UUID.randomUUID().toString()
    ) : ScriptStep() {
        override suspend fun executeTool(ctx: ToolExecutionContext): ToolResult {
            val iterations = count.coerceIn(0, MAX_LOOP_ITERATIONS)
            ctx.log("Цикл: $iterations итераций (лимит $MAX_LOOP_ITERATIONS)")

            for (i in 0 until iterations) {
                if (ctx.isCancelled()) throw CancellationException("Выполнение отменено")
                ctx.variables["__loop_index"] = ScriptValue.Num(i.toDouble())
                // This public counter can overwrite a previously tainted variable.
                ctx.trackSecretDerivation("__loop_index", ScriptValue.Num(i.toDouble()))
                // Тело Loop выполняется многократно — не отслеживаем шаги в completedStepIds
                ctx.executeNested(body, trackCompletion = false)
            }

            return ToolResult.success(
                output = "Loop completed: $iterations iterations",
                metadata = mapOf("iterations" to iterations)
            )
        }
    }

    /** Запрос подтверждения пользователя с ветками подтвердить/отменить. */
    data class UserConfirmation(
        val prompt: String,
        val onConfirm: List<ScriptStep>,
        val onCancel: List<ScriptStep>,
        override val id: String = java.util.UUID.randomUUID().toString()
    ) : ScriptStep() {
        override suspend fun executeTool(ctx: ToolExecutionContext): ToolResult {
            ctx.log("Запрос подтверждения: ${ctx.resolveMasked(prompt)}")
            val handler = ctx.confirmationHandler
                ?: run {
                    // Фон без UI: сохраняем чекпоинт на этом шаге и приостанавливаемся.
                    // Resume не повторяет подтверждение: handler передаётся при возобновлении.
                    ctx.saveCheckpoint()
                    throw ConfirmationRequiredException(ctx.resolveMasked(prompt), id)
                }
            val confirmed = handler(id, ctx.resolveMasked(prompt))
            ctx.log(if (confirmed) "Подтверждено" else "Отменено пользователем")
            ctx.executeNested(if (confirmed) onConfirm else onCancel)

            return ToolResult.success(
                output = if (confirmed) "User confirmed" else "User cancelled",
                metadata = mapOf("confirmed" to confirmed, "prompt" to ctx.resolveMasked(prompt))
            )
        }
    }

    /** Запустить установленное приложение по имени пакета. */
    data class LaunchApp(
        val packageName: String,
        override val id: String = java.util.UUID.randomUUID().toString()
    ) : ScriptStep() {
        override suspend fun executeTool(ctx: ToolExecutionContext): ToolResult {
            val resolved = ctx.resolve(packageName)
            ctx.log("Запуск приложения: ${ctx.resolveMasked(packageName)}")
            val result = ctx.host.launchApp(resolved)
            if (!result.success) {
                throw ScriptExecutionException("Не удалось запустить приложение")
            }
            return ToolResult.fromHost(result).copy(
                // Do not echo the fully resolved package name: templates may contain secrets.
                output = "App launched",
                metadata = ToolResult.fromHost(result).metadata + mapOf("packageName" to ctx.resolveMasked(packageName))
            )
        }
    }

    /**
     * Publishes a single text post through the user's connected X account.
     * Every run requires an explicit user confirmation; secrets are not allowed in post text.
     */
    data class XPublishText(
        val text: String,
        override val id: String = java.util.UUID.randomUUID().toString()
    ) : ScriptStep() {
        override suspend fun executeTool(ctx: ToolExecutionContext): ToolResult {
            if (text.contains("{{secret:", ignoreCase = true)) {
                throw ScriptExecutionException("X post text cannot contain secret placeholders")
            }
            val resolvedText = ctx.resolve(text).trim()
            val maskedText = ctx.resolveMasked(text).trim()
            if (resolvedText != maskedText) {
                throw ScriptExecutionException("X post text cannot contain secret or secret-derived values")
            }
            if (resolvedText.isEmpty() || resolvedText.codePointCount(0, resolvedText.length) > 280) {
                throw ScriptExecutionException("X post text must contain 1–280 Unicode code points")
            }
            val prompt = "Опубликовать эту запись в X?\n\n$resolvedText"
            val handler = ctx.confirmationHandler ?: run {
                ctx.saveCheckpoint()
                throw ConfirmationRequiredException(prompt, id)
            }
            if (!handler(id, prompt)) throw CancellationException("X publication rejected by user")
            val result = ctx.host.publishXText(resolvedText, ctx::isCancelled)
            if (!result.success) throw ScriptExecutionException(result.message)
            ctx.log("X text post published")
            return ToolResult.success(
                output = "X post published",
                metadata = mapOf("platform" to "x", "status" to "published")
            )
        }
    }

    /**
     * Explicit user-configured accessibility action in one named Android package.
     * Sensitive operations require foreground confirmation by default.
     */
    data class AndroidAppAction(
        val operation: AndroidActionOperation,
        val targetPackage: String,
        val selector: String = "",
        val value: String = "",
        val storeAs: String? = null,
        val timeoutMs: Long = 5_000,
        val requireConfirmation: Boolean = true,
        val allowPasswordField: Boolean = false,
        val sensitiveOutput: Boolean = true,
        override val id: String = java.util.UUID.randomUUID().toString()
    ) : ScriptStep() {
        override suspend fun executeTool(ctx: ToolExecutionContext): ToolResult {
            val packageName = ctx.resolve(targetPackage).trim()
            val resolvedSelector = ctx.resolve(selector)
            val resolvedValue = ctx.resolve(value)
            if (!packageName.matches(Regex("^[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z][A-Za-z0-9_]*)+$"))) {
                throw ScriptExecutionException("Android action requires a valid target package name")
            }
            if (selector.length > 256 || value.length > 16_384 ||
                timeoutMs !in 250L..30_000L ||
                (operation in setOf(
                    AndroidActionOperation.CLICK_TEXT,
                    AndroidActionOperation.CLICK_VIEW_ID,
                    AndroidActionOperation.SET_TEXT_BY_VIEW_ID,
                    AndroidActionOperation.READ_TEXT_BY_VIEW_ID,
                    AndroidActionOperation.WAIT_FOR_TEXT
                ) && resolvedSelector.isBlank())
            ) {
                throw ScriptExecutionException("Android action parameters are invalid")
            }
            if (operation == AndroidActionOperation.SET_TEXT_BY_VIEW_ID && resolvedValue.length > 8_000) {
                throw ScriptExecutionException("Android text input is too long")
            }
            val mutatingOperation = operation !in setOf(
                AndroidActionOperation.READ_TEXT_BY_VIEW_ID,
                AndroidActionOperation.WAIT_FOR_TEXT
            )
            // State-changing Android actions always require approval; a persisted
            // requireConfirmation=false flag must never silently bypass this safety gate.
            if (requireConfirmation || mutatingOperation) {
                val prompt = "Разрешить действие «${operation.wireName}» в приложении $packageName? Значение ввода не показывается."
                val handler = ctx.confirmationHandler ?: run {
                    ctx.saveCheckpoint()
                    throw ConfirmationRequiredException(prompt, id)
                }
                if (!handler(id, prompt)) throw CancellationException("Android action rejected by user")
            }
            ctx.log("Android action ${operation.wireName} · $packageName · selector=${ctx.resolveMasked(selector).take(100)}")
            val result = AutomationAccessibilityService.execute(
                targetPackage = packageName,
                operation = operation,
                selector = resolvedSelector,
                value = resolvedValue,
                timeoutMs = timeoutMs.coerceIn(250L, 30_000L),
                allowPasswordField = allowPasswordField
            )
            if (!result.success) throw ScriptExecutionException(result.safeMessage)
            if (storeAs?.isNotBlank() == true) {
                if (!Regex("^[A-Za-z_][A-Za-z0-9_]{0,127}$").matches(storeAs)) {
                    throw ScriptExecutionException("Android action output variable name is invalid")
                }
                ctx.variables[storeAs] = ScriptValue.Str(result.output.take(5_000))
                if (sensitiveOutput) {
                    ctx.markSecretDerived(storeAs)
                } else {
                    // Recompute taint when a public action overwrites a previously secret value.
                    ctx.trackSecretDerivation(storeAs, ScriptValue.Str(result.output.take(5_000)))
                }
            }
            return ToolResult.success(
                output = "Android action completed",
                metadata = mapOf(
                    "operation" to operation.wireName,
                    "targetPackage" to packageName,
                    "storedOutputAs" to (storeAs ?: "")
                )
            )
        }
    }

    /** Открыть URL во внешнем браузере/приложении по intent. */
    data class OpenUrl(
        val url: String,
        override val id: String = java.util.UUID.randomUUID().toString()
    ) : ScriptStep() {
        override suspend fun executeTool(ctx: ToolExecutionContext): ToolResult {
            if (hasSecretDerivedSubstitution(url, ctx::isSecretDerived) || containsSensitiveUrlCredential(url)) {
                throw ScriptExecutionException(
                    "Credentials and secret-derived values cannot be embedded in URLs. Use a protected HTTP header or explicit form input."
                )
            }
            val safeUrl = safeOriginForConfirmation(ctx.resolveMasked(url))
            val prompt = "Открыть внешний адрес $safeUrl? Проверьте домен назначения; параметры и секреты не показываются."
            val handler = ctx.confirmationHandler ?: run {
                ctx.saveCheckpoint()
                throw ConfirmationRequiredException(prompt, id)
            }
            if (!handler(id, prompt)) throw CancellationException("Opening external URL rejected by user")

            val resolved = ctx.resolve(url)
            if (hasSecretDerivedSubstitution(url, ctx::isSecretDerived) ||
                containsSensitiveUrlCredential(resolved)
            ) {
                throw ScriptExecutionException(
                    "Credentials and secret-derived values cannot be embedded in URLs. Use a protected HTTP header or explicit form input."
                )
            }
            ctx.log("Открытие URL: ${maskUrlForLog(resolved)}")
            val result = ctx.host.openUrl(resolved)
            if (!result.success) {
                throw ScriptExecutionException("Не удалось открыть URL")
            }
            return ToolResult.fromHost(result).copy(
                output = "URL opened: ${maskUrlForLog(resolved)}",
                metadata = ToolResult.fromHost(result).metadata + mapOf("url" to maskUrlForLog(resolved))
            )
        }
    }

    /**
     * HTTP-запрос с защитой (SSRF через [HttpEngine]).
     *
     * Ответ может быть сохранён целиком ([storeResponseAs]), статус —
     * [storeStatusAs], отдельные JSON-поля — [extract] (путь → переменная).
     */
    /** Browser actions only work while the user-controlled Browser Manager is open. */
    data class BrowserAction(
        val operation: BrowserOperation,
        val selector: String = "",
        val value: String = "",
        val storeAs: String? = null,
        override val id: String = java.util.UUID.randomUUID().toString()
    ) : ScriptStep() {
        override suspend fun executeTool(ctx: ToolExecutionContext): ToolResult {
            val confirmedOrigin = if (operation != BrowserOperation.READ_TEXT) {
                if (selector.isBlank()) throw ScriptExecutionException("Browser action requires a CSS selector")
                val origin = BrowserAutomationCoordinator.currentOrigin()
                    ?: throw ScriptExecutionException("Browser Manager has no active HTTPS page")
                val prompt = operation.confirmationPrompt(origin, ctx.resolveMasked(selector).take(160))
                val handler = ctx.confirmationHandler ?: run {
                    // Persist the exact execution state before pausing for approval,
                    // just like other side-effecting confirmation-gated steps.
                    ctx.saveCheckpoint()
                    throw ConfirmationRequiredException(prompt, id)
                }
                if (!handler(id, prompt)) throw CancellationException("Browser action rejected by user")
                origin
            } else null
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
            val normalizedMethod = method.trim().uppercase()
            if (normalizedMethod !in setOf("GET", "HEAD", "OPTIONS")) {
                val safeUrl = safeOriginForConfirmation(ctx.resolveMasked(url))
                val prompt = "Выполнить HTTP-запрос $normalizedMethod к $safeUrl?\n\nЗапрос может изменить данные во внешнем сервисе. Тело и заголовки скрыты."
                val handler = ctx.confirmationHandler ?: run {
                    ctx.saveCheckpoint()
                    throw ConfirmationRequiredException(prompt, id)
                }
                if (!handler(id, prompt)) {
                    throw CancellationException("HTTP write request rejected by user")
                }
            }

            val resolvedUrl = ctx.resolve(url)
            val resolvedBody = body?.let { ctx.resolve(it) }
            val resolvedHeaders = headers.mapValues { ctx.resolve(it.value) }
            val resolvedQuery = query.mapValues { ctx.resolve(it.value) }
            val templates = buildList {
                add(url)
                body?.let { add(it) }
                headers.values.forEach { add(it) }
                query.values.forEach { add(it) }
            }
            val secretDerivedSubstitution = templates.any { template ->
                hasSecretDerivedSubstitution(template, ctx::isSecretDerived)
            }
            if (requiresHttpsForSensitiveHttpRequest(
                    resolvedUrl, resolvedBody, resolvedHeaders, resolvedQuery, secretDerivedSubstitution
                )
            ) {
                throw ScriptExecutionException(
                    "Cleartext HTTP is blocked for credentials or secret-derived data. Use HTTPS."
                )
            }

            val spec = HttpRequestSpec(
                method = method,
                url = resolvedUrl,
                headers = resolvedHeaders,
                body = resolvedBody,
                timeoutMs = minOf(
                    timeoutMs.coerceIn(1L, 300_000L),
                    ctx.maxHttpTimeoutMs.coerceIn(15_000L, 60_000L)
                ),
                query = resolvedQuery,
                containsSecretDerivedSubstitution = secretDerivedSubstitution
            )

            val retryLimit = maxRetries.coerceIn(0, MAX_HTTP_RETRIES)
            val baseRetryDelayMs = retryDelayMs.coerceIn(0L, MAX_RETRY_DELAY_MS)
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
                val methodAllowsRetry = normalizedMethod in setOf("GET", "HEAD", "OPTIONS", "PUT", "DELETE") ||
                    (normalizedMethod in setOf("POST", "PATCH") &&
                        resolvedHeaders.any { (key, value) ->
                            key.equals("Idempotency-Key", ignoreCase = true) && value.isNotBlank()
                        })
                val retryable = retryableStatus && methodAllowsRetry
                if (!retryable || attempt > retryLimit || ctx.isCancelled()) break
                // Bounded exponential backoff: base * 2^(attempt-1), capped at MAX_RETRY_DELAY_MS.
                // Fixed delay when retryDelayMs = 0; grows otherwise, never exceeds the cap.
                val backoffMs = (baseRetryDelayMs * (1 shl (attempt - 1))).coerceAtMost(MAX_RETRY_DELAY_MS)
                ctx.log("Повтор через ${backoffMs} мс (exponential backoff, попытка $attempt)")
                var remainingBackoffMs = backoffMs
                while (remainingBackoffMs > 0L) {
                    if (ctx.isCancelled()) throw CancellationException("Выполнение отменено")
                    val quantumMs = remainingBackoffMs.coerceAtMost(DELAY_CANCEL_QUANTUM_MS)
                    delay(quantumMs)
                    remainingBackoffMs -= quantumMs
                }
                if (ctx.isCancelled()) throw CancellationException("Выполнение отменено")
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
                    // HTTP status is public metadata; clear stale taint on reassignment.
                    ctx.trackSecretDerivation(name, ScriptValue.Num(lastResult.statusCode.toDouble()))
                    ctx.log("Статус сохранён в $name (${lastResult.statusCode})")
                }
                extract.forEach { (jsonPath, varName) ->
                    val extracted = JsonPath.extract(lastResult.body, jsonPath)
                    // Always overwrite the destination: keeping the previous value when a
                    // JSON path is absent can reuse stale data from an earlier request/loop.
                    ctx.variables[varName] = extracted
                    // Extracted values, including an explicit/missing JSON null, originate
                    // from the response and remain tainted so they cannot bypass log masking.
                    ctx.markSecretDerived(varName)
                    if (extracted is ScriptValue.JsonNull) {
                        ctx.log("Поле $jsonPath отсутствует в ответе; $varName очищена")
                    } else {
                        ctx.log("Извлечено $jsonPath -> $varName")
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
 * Safe URL label for confirmation dialogs. Show only the parsed origin:
 * never echo user-info, path tokens, query parameters, fragments or placeholders.
 */
internal fun safeOriginForConfirmation(url: String): String {
    val candidate = url.trim().replace(Regex("""\{\{[^}]+}}"""), "placeholder")
    val uri = runCatching { java.net.URI(candidate) }.getOrNull() ?: return "адрес (детали скрыты)"
    val scheme = uri.scheme?.lowercase()
    val host = uri.host?.lowercase()
    if (scheme !in setOf("http", "https") || host.isNullOrBlank()) {
        return "адрес (детали скрыты)"
    }
    val port = if (uri.port in 1..65535) ":" + uri.port else ""
    return scheme + "://" + host + port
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