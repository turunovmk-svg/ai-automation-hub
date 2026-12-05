package com.minis.aiautomationhub.script

/**
 * Исполнение отдельных шагов сценария.
 * Все шаги с внешними побочными эффектами делегируются [host];
 * сам исполнитель остаётся детерминированным и тестируемым.
 */
class StepExecutor(
    val context: ExecutionContext,
    private val evaluator: ExpressionEvaluator = ExpressionEvaluator(),
    private val host: ScriptHost = UnsupportedScriptHost
) {

    /**
     * Результат выполнения одного шага.
     */
    data class StepResult(
        val success: Boolean,
        val errorMessage: String? = null,
        val logMessage: String? = null,
        val waitingConfirmation: Boolean = false,
        val confirmationPrompt: String? = null,
        val onConfirm: List<ScriptStep> = emptyList(),
        val onCancel: List<ScriptStep> = emptyList()
    )

    /**
     * Выполняет один шаг.
     * Возвращает StepResult с признаком успеха/ошибки.
     *
     * Шаги цикла (Loop / ForEach) не исполняются здесь — они обрабатываются
     * движком на уровне ветвления.
     */
    fun execute(step: ScriptStep): StepResult {
        return when (step) {
            is ScriptStep.SetVariable -> executeSetVariable(step)
            is ScriptStep.Delay -> executeDelay(step)
            is ScriptStep.Condition -> executeCondition(step)
            is ScriptStep.Notification -> executeNotification(step)
            is ScriptStep.UserConfirmation -> executeUserConfirmation(step)
            is ScriptStep.LaunchApp -> executeLaunchApp(step)
            is ScriptStep.OpenUrl -> executeOpenUrl(step)
            is ScriptStep.HttpRequest -> executeHttp(step)
            is ScriptStep.Loop -> unsupportedLoopStep()
            is ScriptStep.ForEach -> unsupportedLoopStep()
        }
    }

    /**
     * Сбрасывает контекст перед новым запуском.
     * Гарантирует, что переменные предыдущего запуска не просачиваются в следующий.
     */
    fun resetContext() {
        context.clear()
    }

    /**
     * Разрешает строку с подстановками переменных и секретов.
     */
    fun resolve(text: String): String? {
        return PlaceholderResolver.resolveOrNull(text, context) { name -> host.resolveSecret(name) }
    }

    /**
     * Строгая резолюция: при неизвестной переменной или секрете бросает
     * исключение с понятным сообщением (значения секретов не раскрываются).
     */
    private fun resolveStrict(text: String): String {
        return PlaceholderResolver.resolve(text, context) { name -> host.resolveSecret(name) }
    }

    private fun executeSetVariable(step: ScriptStep.SetVariable): StepResult {
        validateVariableName(step.key)
        context.put(step.key, step.value)
        return StepResult(
            success = true,
            logMessage = "Variable '${step.key}' set"
        )
    }

    private fun executeDelay(step: ScriptStep.Delay): StepResult {
        val maxDelayMs = 60_000L // 1 минута максимум
        if (step.ms < 0) {
            return StepResult(success = false, errorMessage = "Delay ms must be non-negative")
        }
        if (step.ms > maxDelayMs) {
            return StepResult(success = false, errorMessage = "Delay ms exceeds maximum of $maxDelayMs")
        }
        Thread.sleep(step.ms)
        return StepResult(
            success = true,
            logMessage = "Delayed ${step.ms} ms"
        )
    }

    private fun executeCondition(step: ScriptStep.Condition): StepResult {
        val result = evaluator.evaluate(
            "${renderValue(step.left)} ${step.operator} ${renderValue(step.right)}",
            context
        )
        if (!result.success) {
            return StepResult(success = false, errorMessage = result.errorMessage)
        }
        return StepResult(
            success = true,
            logMessage = "Condition evaluated to ${result.booleanValue}, branch=${if (result.booleanValue == true) "onTrue" else "onFalse"}",
            // Возвращаем ветвь для выполнения движком
            waitingConfirmation = false
        )
    }

    /**
     * Оценивает условие без выполнения веток.
     * Движок использует это для выбора ветки.
     */
    fun evaluateCondition(step: ScriptStep.Condition): ExpressionEvaluator.EvaluationResult {
        return evaluator.evaluate(
            "${renderValue(step.left)} ${step.operator} ${renderValue(step.right)}",
            context
        )
    }

    private fun executeNotification(step: ScriptStep.Notification): StepResult {
        if (step.title.isBlank()) {
            return StepResult(success = false, errorMessage = "Notification title cannot be blank")
        }
        // Разрешаем подстановки переменных в заголовке и тексте; неразрешённые
        // оставляем как есть (не падаем) — уведомление не должно ломать сценарий.
        val title = resolve(step.title) ?: step.title
        val message = resolve(step.message) ?: step.message
        return host.postNotification(title, message).let { outcome ->
            if (!outcome.success) {
                StepResult(success = false, errorMessage = outcome.message)
            } else {
                StepResult(success = true, logMessage = "Notification posted: ${step.title}")
            }
        }
    }

    private fun executeUserConfirmation(step: ScriptStep.UserConfirmation): StepResult {
        if (step.prompt.isBlank()) {
            return StepResult(success = false, errorMessage = "Confirmation prompt cannot be blank")
        }
        return StepResult(
            success = true,
            waitingConfirmation = true,
            confirmationPrompt = step.prompt,
            onConfirm = step.onConfirm,
            onCancel = step.onCancel
        )
    }

    private fun executeLaunchApp(step: ScriptStep.LaunchApp): StepResult {
        if (step.packageName.isBlank()) {
            return StepResult(success = false, errorMessage = "LaunchApp package name cannot be blank")
        }
        val packagePattern = Regex("^[a-zA-Z][a-zA-Z0-9_]*(\\.[a-zA-Z][a-zA-Z0-9_]*)+$")
        if (!packagePattern.matches(step.packageName)) {
            return StepResult(success = false, errorMessage = "Invalid package name format: ${step.packageName}")
        }
        return host.launchApp(step.packageName).let { outcome ->
            if (!outcome.success) {
                StepResult(success = false, errorMessage = outcome.message)
            } else {
                StepResult(success = true, logMessage = "Launched ${step.packageName}")
            }
        }
    }

    private fun executeOpenUrl(step: ScriptStep.OpenUrl): StepResult {
        if (step.url.isBlank()) {
            return StepResult(success = false, errorMessage = "OpenUrl URL cannot be blank")
        }
        val resolvedUrl = resolveStrict(step.url)
        // Безопасность: только http/https, без приватных адресов — как для HTTP-шага
        val check = UrlGuard.checkSyntax(resolvedUrl)
        if (!check.valid) {
            return StepResult(success = false, errorMessage = check.error)
        }
        return host.openUrl(resolvedUrl).let { outcome ->
            if (!outcome.success) {
                StepResult(success = false, errorMessage = outcome.message)
            } else {
                StepResult(success = true, logMessage = "Opened URL (scheme=${check.scheme})")
            }
        }
    }

    private fun executeHttp(step: ScriptStep.HttpRequest): StepResult {
        val resolvedUrl: String
        val headers: Map<String, String>
        val query: Map<String, String>
        val resolvedBody: String?
        try {
            resolvedUrl = resolveStrict(step.url)
            headers = step.headers.mapValues { resolveStrict(it.value) }
            query = step.query.mapValues { resolveStrict(it.value) }
            resolvedBody = step.body?.let { resolveStrict(it) }
        } catch (e: PlaceholderResolver.ResolutionException) {
            return StepResult(success = false, errorMessage = e.message)
        }

        val spec = HttpRequestSpec(
            method = step.method.uppercase(),
            url = resolvedUrl,
            headers = headers,
            body = resolvedBody,
            timeoutMs = step.timeoutMs.coerceIn(1_000, 120_000),
            query = query
        )

        var result = host.executeHttp(spec)
        var attempts = 1
        val maxAttempts = step.maxRetries.coerceIn(0, 5) + 1

        while (!result.success && attempts < maxAttempts) {
            val isTransportFailure = result.statusCode == 0
            val isSafeRetry = step.method.uppercase() in listOf("GET", "HEAD") || step.allowUnsafeRetry
            if (isTransportFailure || (result.statusCode >= 500 && isSafeRetry)) {
                Thread.sleep(step.retryDelayMs.coerceIn(500, 30_000))
                result = host.executeHttp(spec)
                attempts++
            } else {
                break
            }
        }

        if (result.success) {
            step.storeStatusAs?.let { context.put(it, ScriptValue.Num(result.statusCode.toDouble())) }
            step.storeResponseAs?.let { context.put(it, ScriptValue.Str(result.body)) }
            step.extract.forEach { varName, path ->
                JsonPath.extractOrNull(result.body, path)?.let { context.put(varName, it) }
            }
            val httpError = step.failOnHttpError && result.statusCode >= 400
            return if (httpError) {
                StepResult(
                    success = false,
                    errorMessage = "HTTP ${result.statusCode}: ${result.body.take(200)}"
                )
            } else {
                StepResult(
                    success = true,
                    // Логируем шаблон URL, а не резолвнутый: в резолвнутом могут быть
                    // значения секретов (например, токен в пути), их нельзя раскрывать.
                    logMessage = "HTTP ${step.method} ${step.url} -> ${result.statusCode}"
                )
            }
        }
        return StepResult(
            success = false,
            errorMessage = result.errorMessage ?: "HTTP request failed with status ${result.statusCode}"
        )
    }

    private fun unsupportedLoopStep(): StepResult {
        return StepResult(
            success = false,
            errorMessage = "UNSUPPORTED_STEP: loop steps are executed by ScriptEngine"
        )
    }

    private fun validateVariableName(name: String) {
        if (name.isBlank()) {
            throw IllegalArgumentException("Variable name cannot be blank")
        }
        val pattern = Regex("^[a-zA-Z_][a-zA-Z0-9_]*$")
        if (!pattern.matches(name)) {
            throw IllegalArgumentException("Invalid variable name: $name")
        }
    }

    private fun renderValue(value: ScriptValue): String {
        return when (value) {
            is ScriptValue.Null -> "null"
            is ScriptValue.Bool -> value.value.toString()
            is ScriptValue.Num -> value.value.toString()
            is ScriptValue.Str -> {
                val s = value.value
                if (s.startsWith("{{") && s.endsWith("}}")) s else "\"$s\""
            }
        }
    }
}
