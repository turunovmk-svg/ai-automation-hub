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
    /** Legacy source-to-target map retained for old exports and sync clients. */
    val connections: Map<String, List<String>> = emptyMap(),
    /** Port-aware edges preserve TRUE/FALSE and other named output ports. */
    val connectionPorts: Map<String, Map<String, List<String>>> = emptyMap()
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
        private const val MAX_SERIALIZED_STEP_COUNT = MAX_STEPS_PER_RUN

        /**
         * Validate every nested step list iteratively before returning a parsed workflow.
         * Gson bypasses Kotlin constructors, so malformed nested lists can otherwise contain
         * nulls or unexpected values despite their non-null Kotlin declarations. The same
         * pass bounds total nodes so a small but extremely wide workflow cannot overwhelm
         * graph construction before the execution engine applies its run budget.
         */
        private fun safeStepIds(root: List<ScriptStep>): Set<String>? {
            val pending = java.util.ArrayDeque<List<ScriptStep>>()
            val ids = HashSet<String>()
            pending.addLast(root)
            var count = 0

            fun enqueue(value: Any?): Boolean {
                val nested = value as? List<*> ?: return false
                if (nested.any { it !is ScriptStep }) return false
                @Suppress("UNCHECKED_CAST")
                pending.addLast(nested as List<ScriptStep>)
                return true
            }

            while (pending.isNotEmpty()) {
                for (step in pending.removeLast()) {
                    if (step !is ScriptStep || ++count > MAX_SERIALIZED_STEP_COUNT) return null
                    if (step.id.isBlank() || !ids.add(step.id)) return null
                    when (step) {
                        is ScriptStep.Condition ->
                            if (!enqueue(step.onTrue) || !enqueue(step.onFalse)) return null
                        is ScriptStep.Foreach ->
                            if (!enqueue(step.body)) return null
                        is ScriptStep.Loop ->
                            if (!enqueue(step.body)) return null
                        is ScriptStep.UserConfirmation ->
                            if (!enqueue(step.onConfirm) || !enqueue(step.onCancel)) return null
                        else -> Unit
                    }
                }
            }
            return ids
        }

        /**
         * Imported editor metadata must refer to real nodes and use finite, bounded geometry.
         * Bad edges can otherwise break graph traversal; non-finite coordinates can poison
         * layout/centering calculations and make the editor unusable after opening an export.
         */
        private fun hasSafeGraphMetadata(
            parsed: ScriptDefinition,
            stepIds: Set<String>
        ): Boolean {
            val rawConnections = parsed.connections as? Map<*, *> ?: return false
            for ((source, rawTargets) in rawConnections) {
                if (source !is String || source !in stepIds) return false
                val targets = rawTargets as? List<*> ?: return false
                if (targets.any { it !is String || it !in stepIds }) return false
            }

            val rawPortConnections = parsed.connectionPorts as? Map<*, *> ?: return false
            for ((source, rawPorts) in rawPortConnections) {
                if (source !is String || source !in stepIds) return false
                val ports = rawPorts as? Map<*, *> ?: return false
                for ((port, rawTargets) in ports) {
                    if (port !is String || port.isBlank()) return false
                    val targets = rawTargets as? List<*> ?: return false
                    if (targets.any { it !is String || it !in stepIds }) return false
                }
            }

            val rawLayout = parsed.layout ?: return true
            for ((rawId, rawPosition) in rawLayout as Map<*, *>) {
                if (rawId !is String || rawId.isBlank()) return false
                val position = rawPosition as? NodePosition ?: return false
                if (!position.x.isFinite() || !position.y.isFinite() ||
                    !position.width.isFinite() || !position.height.isFinite()
                ) return false
                if (kotlin.math.abs(position.x) > MAX_LAYOUT_COORDINATE ||
                    kotlin.math.abs(position.y) > MAX_LAYOUT_COORDINATE ||
                    position.width !in MIN_LAYOUT_SIZE..MAX_LAYOUT_SIZE ||
                    position.height !in MIN_LAYOUT_SIZE..MAX_LAYOUT_SIZE
                ) return false
            }
            return true
        }

        private const val MAX_LAYOUT_COORDINATE = 1_000_000f
        private const val MIN_LAYOUT_SIZE = 1f
        private const val MAX_LAYOUT_SIZE = 10_000f

        /**
         * A byte/character limit alone does not stop a small, adversarially deeply nested
         * JSON document from exhausting the parser stack. Scan structural nesting while
         * respecting quoted strings and escapes before invoking Gson.
         */
        private fun hasSafeJsonNesting(json: String): Boolean {
            val stack = ArrayList<Char>()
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
                        stack.add(char)
                        if (stack.size > MAX_JSON_NESTING_DEPTH) return false
                    }
                    '}', ']' -> {
                        val opening = stack.lastOrNull() ?: return false
                        if ((char == '}' && opening != '{') || (char == ']' && opening != '[')) return false
                        stack.removeAt(stack.lastIndex)
                    }
                }
            }
            return stack.isEmpty() && !inString && !escaped
        }

        fun fromJsonSafe(gson: com.google.gson.Gson, json: String): ScriptDefinition? {
            // Bound input and structural depth before Gson allocates the object graph.
            if (json.length > MAX_SERIALIZED_SCRIPT_CHARS || !hasSafeJsonNesting(json)) return null
            return try {
                val parsed = gson.fromJson(json, ScriptDefinition::class.java) ?: return null
                val steps = parsed.steps ?: emptyList()
                // Reject malformed nested branches and excessive node counts before any
                // UI graph builder or background execution path can consume the workflow.
                val stepIds = safeStepIds(steps) ?: return null
                val connections = parsed.connections ?: emptyMap()
                val connectionPorts = parsed.connectionPorts ?: emptyMap()
                val version = if (parsed.version <= 0) 1 else parsed.version
                val status = parsed.status ?: ScriptStatus.QUEUED
                if (parsed.id.isNullOrBlank() || parsed.name.isNullOrBlank()) return null
                val normalized = parsed.copy(
                    steps = steps,
                    connections = connections,
                    connectionPorts = connectionPorts,
                    version = version,
                    status = status
                )
                if (!hasSafeGraphMetadata(normalized, stepIds)) return null
                normalized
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
            val approvalPrompt = "Разрешить показать уведомление?\nЗаголовок: ${ctx.resolveMasked(title).take(120)}\nТекст: ${ctx.resolveMasked(text).take(240)}"
            val handler = ctx.confirmationHandler ?: run {
                ctx.saveCheckpoint()
                throw ConfirmationRequiredException(approvalPrompt, id)
            }
            if (!handler(id, approvalPrompt)) throw ActionRejectedException(id, "Notification rejected by user")
            val resolvedTitle = ctx.resolve(title)
            val resolvedText = ctx.resolve(text)
            ctx.log("Уведомление: ${ctx.resolveMasked(title)}")
            val result = ctx.host.postNotification(resolvedTitle, resolvedText)
            if (!result.success) {
                throw ScriptExecutionException("Уведомление не доставлено")
            }
            val maskedTitle = ctx.resolveMasked(title)
            val maskedText = ctx.resolveMasked(text)
            return ToolResult.fromHost(result).copy(
                output = "Notification sent: $maskedTitle",
                metadata = ToolResult.fromHost(result).metadata + mapOf("title" to maskedTitle, "text" to maskedText)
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
            delay(boundedMs)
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
            val rawItems = when (collection) {
                is ScriptValue.Str -> {
                    if (collection.value.length > MAX_COLLECTION_CHARS) {
                        throw ScriptExecutionException("Коллекция для Foreach превышает лимит $MAX_COLLECTION_CHARS символов")
                    }
                    collection.value
                }
                else -> ""
            }
            val items = rawItems.split(",").map { it.trim() }.filter { it.isNotEmpty() }
            val limited = items.take(MAX_LOOP_ITERATIONS)
            if (items.size > MAX_LOOP_ITERATIONS) {
                ctx.log("Цикл ограничен лимитом: ${limited.size} из ${items.size}")
            }
            ctx.log("Цикл по $collectionVariable: ${limited.size} элементов")

            limited.forEach { item ->
                if (ctx.isCancelled()) throw CancellationException("Выполнение отменено")
                ctx.variables[itemVariable] = ScriptValue.Str(item)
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
            if (count !in 0..MAX_LOOP_ITERATIONS) {
                throw ScriptExecutionException("Количество итераций Loop должно быть от 0 до $MAX_LOOP_ITERATIONS")
            }
            val iterations = count
            ctx.log("Цикл: $iterations итераций (лимит $MAX_LOOP_ITERATIONS)")

            for (i in 0 until iterations) {
                if (ctx.isCancelled()) throw CancellationException("Выполнение отменено")
                ctx.variables["__loop_index"] = ScriptValue.Num(i.toDouble())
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

    /**
     * Run an explicitly approved command in the user's Termux installation.
     * Arguments are passed as argv, never through a shell command string.
     */
    data class TermuxCommand(
        val executable: String,
        val arguments: List<String>,
        val workingDirectory: String = "~",
        val timeoutMs: Long = 30_000L,
        val maxOutputChars: Int = 12_000,
        val label: String,
        val storeStdoutAs: String? = null,
        val storeStderrAs: String? = null,
        val storeExitCodeAs: String? = null,
        override val id: String = java.util.UUID.randomUUID().toString()
    ) : ScriptStep() {
        override suspend fun executeTool(ctx: ToolExecutionContext): ToolResult {
            if (arguments.size > com.minis.aiautomationhub.workspace.TermuxCommandPolicy.MAX_ARGUMENTS ||
                arguments.any { it.contains("{{secret:", ignoreCase = true) ||
                    hasSecretDerivedSubstitution(it, ctx::isSecretDerived) }
            ) {
                throw ScriptExecutionException("Termux command arguments are invalid or contain secret-derived data")
            }
            val resolvedArguments = arguments.map(ctx::resolve)
            if (resolvedArguments.indices.any { resolvedArguments[it] != ctx.resolveMasked(arguments[it]) }) {
                throw ScriptExecutionException("Termux command arguments cannot contain secrets")
            }
            val request = com.minis.aiautomationhub.workspace.TermuxCommandRequest(
                executable = executable,
                arguments = resolvedArguments,
                workingDirectory = ctx.resolve(workingDirectory),
                timeoutMs = timeoutMs,
                maxOutputChars = maxOutputChars,
                label = ctx.resolveMasked(label)
            )
            when (val validation = com.minis.aiautomationhub.workspace.TermuxCommandPolicy.validate(request)) {
                is com.minis.aiautomationhub.workspace.TermuxCommandPolicyResult.Rejected ->
                    throw ScriptExecutionException(validation.message)
                com.minis.aiautomationhub.workspace.TermuxCommandPolicyResult.Allowed -> Unit
            }
            fun validVariable(name: String?): Boolean =
                name == null || Regex("^[A-Za-z_][A-Za-z0-9_]{0,127}$").matches(name)
            if (!validVariable(storeStdoutAs) || !validVariable(storeStderrAs) || !validVariable(storeExitCodeAs)) {
                throw ScriptExecutionException("Termux output variable name is invalid")
            }
            val prompt = "Разрешить выполнить команду в Termux?\nМетка: ${request.label.take(80)}\nИсполняемый файл: ${request.executable.substringAfterLast('/')}\nАргументов: ${request.arguments.size}\nРабочий каталог: ${ctx.resolveMasked(workingDirectory).take(160)}"
            val handler = ctx.confirmationHandler ?: run {
                ctx.saveCheckpoint()
                throw ConfirmationRequiredException(prompt, id)
            }
            if (!handler(id, prompt)) throw ActionRejectedException(id, "Termux command rejected by user")

            return when (val outcome = ctx.host.executeTermux(request, approved = true)) {
                is com.minis.aiautomationhub.workspace.TermuxCommandOutcome.Completed -> {
                    storeStdoutAs?.let {
                        ctx.variables[it] = ScriptValue.Str(outcome.stdout)
                        ctx.markSecretDerived(it)
                    }
                    storeStderrAs?.let {
                        ctx.variables[it] = ScriptValue.Str(outcome.stderr)
                        ctx.markSecretDerived(it)
                    }
                    storeExitCodeAs?.let { ctx.variables[it] = ScriptValue.Num(outcome.exitCode.toDouble()) }
                    if (outcome.exitCode != 0) {
                        ToolResult.error(
                            message = "Termux command exited with a non-zero status",
                            metadata = mapOf("exitCode" to outcome.exitCode, "outputTruncated" to outcome.outputTruncated),
                            failureKind = ToolFailureKind.HOST_FAILURE
                        )
                    } else {
                        ToolResult.success(
                            output = "Termux command completed (exit 0; output ${outcome.stdout.length + outcome.stderr.length} characters)",
                            metadata = mapOf("exitCode" to outcome.exitCode, "outputTruncated" to outcome.outputTruncated)
                        )
                    }
                }
                is com.minis.aiautomationhub.workspace.TermuxCommandOutcome.Failed ->
                    ToolResult.error("Termux command failed (${outcome.code})", metadata = mapOf("code" to outcome.code), failureKind = ToolFailureKind.HOST_FAILURE)
                is com.minis.aiautomationhub.workspace.TermuxCommandOutcome.TimedOutMayStillBeRunning ->
                    ToolResult.error("Termux command timed out; it may still be running", metadata = mapOf("timeoutMs" to outcome.timeoutMs, "mayStillBeRunning" to true), failureKind = ToolFailureKind.TIMEOUT)
            }
        }
    }

    /** Запустить установленное приложение по имени пакета. */
    data class LaunchApp(
        val packageName: String,
        override val id: String = java.util.UUID.randomUUID().toString()
    ) : ScriptStep() {
        override suspend fun executeTool(ctx: ToolExecutionContext): ToolResult {
            val approvalPrompt = "Разрешить запуск приложения ${ctx.resolveMasked(packageName)}?"
            val handler = ctx.confirmationHandler ?: run {
                ctx.saveCheckpoint()
                throw ConfirmationRequiredException(approvalPrompt, id)
            }
            if (!handler(id, approvalPrompt)) throw ActionRejectedException(id, "App launch rejected by user")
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
            if (!handler(id, prompt)) throw ActionRejectedException(id, "X publication rejected by user")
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
            val operationRequiresConsent = operation !in setOf(
                AndroidActionOperation.READ_TEXT_BY_VIEW_ID,
                AndroidActionOperation.WAIT_FOR_TEXT
            )
            // Imported workflows cannot disable confirmation for a mutating Android action.
            if (requireConfirmation || operationRequiresConsent) {
                val prompt = "Разрешить действие «${operation.wireName}» в приложении $packageName? Значение ввода не показывается."
                val handler = ctx.confirmationHandler ?: run {
                    ctx.saveCheckpoint()
                    throw ConfirmationRequiredException(prompt, id)
                }
                if (!handler(id, prompt)) throw ActionRejectedException(id, "Android action rejected by user")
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
                if (sensitiveOutput) ctx.markSecretDerived(storeAs)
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
            val resolved = ctx.resolve(url)
            if (hasSecretDerivedSubstitution(url, ctx::isSecretDerived) ||
                containsSensitiveUrlCredential(resolved)
            ) {
                throw ScriptExecutionException(
                    "Credentials and secret-derived values cannot be embedded in URLs. Use a protected HTTP header or explicit form input."
                )
            }
            val approvalPrompt = "Разрешить открыть веб-адрес ${maskUrlForLog(ctx.resolveMasked(url))}?"
            val handler = ctx.confirmationHandler ?: run {
                ctx.saveCheckpoint()
                throw ConfirmationRequiredException(approvalPrompt, id)
            }
            if (!handler(id, approvalPrompt)) throw ActionRejectedException(id, "Open URL rejected by user")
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
            if (selector.length > 500 || value.length > 4_000) {
                throw ScriptExecutionException("Browser action parameters exceed the allowed size")
            }
            if (operation != BrowserOperation.READ_TEXT && selector.isBlank()) {
                throw ScriptExecutionException("Browser action requires a CSS selector")
            }
            if (operation == BrowserOperation.FILL && isSensitiveBrowserSelector(selector)) {
                throw ScriptExecutionException(
                    "Browser form fill is blocked for password, token, secret and payment fields; sign in manually in Browser Manager."
                )
            }
            if (operation == BrowserOperation.FILL && value.contains("{{secret:", ignoreCase = true)) {
                throw ScriptExecutionException(
                    "Browser form fill cannot use secret placeholders; sign in manually in Browser Manager."
                )
            }
            val resolvedSelector = ctx.resolve(selector)
            val resolvedValue = ctx.resolve(value)
            // Check after template resolution as well: an imported workflow can hide a
            // sensitive CSS selector behind a variable and bypass the raw-selector guard.
            if (operation == BrowserOperation.FILL && isSensitiveBrowserSelector(resolvedSelector)) {
                throw ScriptExecutionException(
                    "Browser form fill is blocked for password, token, secret and payment fields; sign in manually in Browser Manager."
                )
            }
            if (operation == BrowserOperation.FILL) {
                // A variable marked secret-derived is masked by resolveMasked. Reject it at
                // the execution boundary even if an imported workflow bypasses AI validation.
                if (resolvedValue != ctx.resolveMasked(value)) {
                    throw ScriptExecutionException(
                        "Browser form fill cannot use secret or secret-derived values."
                    )
                }
                val knownSecretValues = AppSecrets.names().asSequence()
                    .mapNotNull { name -> runCatching { ctx.host.resolveSecret(name) ?: AppSecrets.get(name) }.getOrNull() }
                    .filter { it.length >= 4 }
                    .toList()
                if (knownSecretValues.any(resolvedValue::contains)) {
                    throw ScriptExecutionException(
                        "Browser form fill cannot contain a stored secret value; sign in manually in Browser Manager."
                    )
                }
            }
            val confirmedPage = if (operation != BrowserOperation.READ_TEXT) {
                val snapshot = BrowserAutomationCoordinator.currentPageSnapshot()
                    ?: throw ScriptExecutionException("Browser Manager has no active HTTPS page snapshot")
                val prompt = operation.confirmationPrompt(snapshot.origin, ctx.resolveMasked(selector).take(160))
                val handler = ctx.confirmationHandler ?: run {
                    // Persist the exact execution state before pausing for approval,
                    // just like other side-effecting confirmation-gated steps.
                    ctx.saveCheckpoint()
                    throw ConfirmationRequiredException(prompt, id)
                }
                if (!handler(id, prompt)) throw ActionRejectedException(id, "Browser action rejected by user")
                snapshot
            } else null
            val result = ctx.host.executeBrowser(
                BrowserActionRequest(
                    operation = operation,
                    selector = resolvedSelector,
                    value = resolvedValue,
                    maxChars = 12_000,
                    confirmationAlreadyGranted = confirmedPage != null,
                    confirmedOrigin = confirmedPage?.origin,
                    confirmedUrl = confirmedPage?.url,
                    confirmedPageGeneration = confirmedPage?.pageGeneration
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
            // Enforce the credential policy on stored templates before substitution.
            // Otherwise a literal token or a placeholder resolving to a literal could bypass it.
            if (HeaderSecretValidator.hasUnsafeSensitiveHeaders(headers, ctx::isSecretDerived)) {
                throw ScriptExecutionException("Unsafe sensitive HTTP header value; use a secret or secret-derived variable")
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

            // Network requests require explicit consent at the execution boundary;
            // preflight/UI metadata alone is not an authorization decision.
            val approvalPrompt = buildString {
                append("Разрешить HTTP-запрос ")
                append(method.uppercase())
                append(" к ")
                append(maskUrlForLog(ctx.resolveMasked(url)))
                append("?")
                val safeBody = body?.let(ctx::resolveMasked)?.take(240).orEmpty()
                if (safeBody.isNotBlank()) append("\nТело (предпросмотр): ").append(safeBody)
                if (headers.isNotEmpty()) append("\nЗаголовки: ").append(headers.keys.sorted().joinToString(", ").take(240))
            }
            val approvalHandler = ctx.confirmationHandler ?: run {
                ctx.saveCheckpoint()
                throw ConfirmationRequiredException(approvalPrompt, id)
            }
            if (!approvalHandler(id, approvalPrompt)) {
                throw ActionRejectedException(id, "HTTP request rejected by user")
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
            val boundedRetryDelay = retryDelayMs.coerceIn(0L, MAX_RETRY_DELAY_MS)
            var attempt = 0
            var lastResult: HttpResult
            while (true) {
                attempt++
                ctx.log("HTTP $method ${maskUrlForLog(ctx.resolveMasked(url))} (попытка $attempt)")
                lastResult = ctx.host.executeHttp(spec) { ctx.isCancelled() }
                // Status 0 also represents permanent preflight/security failures
                // (invalid URL, blocked cleartext, DNS/host validation). Retrying those
                // only burns attempts and can obscure the real reason. Only transport
                // failures explicitly surfaced by HttpEngine as network errors are
                // candidates for a status-0 retry.
                val retryableStatus = !lastResult.success && (
                    lastResult.statusCode == 429 ||
                        lastResult.statusCode in 500..599 ||
                        (lastResult.statusCode == 0 && lastResult.retryableNetworkError)
                    )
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
    // Text operators must stay textual even when both strings happen to look numeric.
    if (operator in setOf("contains", "!contains", "startsWith", "endsWith")) {
        val leftStr = left.toLogString()
        val rightStr = right.toLogString()
        return when (operator) {
            "contains" -> leftStr.contains(rightStr)
            "!contains" -> !leftStr.contains(rightStr)
            "startsWith" -> leftStr.startsWith(rightStr)
            "endsWith" -> leftStr.endsWith(rightStr)
            else -> throw ScriptExecutionException("Неизвестный оператор: $operator")
        }
    }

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