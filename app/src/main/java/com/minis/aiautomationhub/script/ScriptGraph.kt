package com.minis.aiautomationhub.script

/**
 * Графовая модель сценария для визуального редактора.
 *
 * Строится из [ScriptDefinition]: узлы — шаги (включая шаги внутри ветвей
 * Condition/Foreach), рёбра — переходы. Для Condition определены отдельные
 * порты TRUE и FALSE. Состояния выполнения на узлах НЕ входят в эту модель —
 * они поступают от движка исполнения (см. ScriptEngine, если реализован).
 */

/** Порт выхода узла. */
data class GraphPort(
    val id: String,
    val label: String
)

/** Узел графа. */
data class GraphNode(
    val stepId: String,
    val step: ScriptStep,
    val label: String,
    val ports: List<GraphPort>,
    val isBranchChild: Boolean = false,
    val branchLabel: String? = null
)

/** Ребро графа: от порта одного узла к другому узлу. */
data class GraphEdge(
    val fromStepId: String,
    val fromPortId: String,
    val toStepId: String
)

/** Полная графовая модель. */
data class GraphModel(
    val nodes: List<GraphNode>,
    val edges: List<GraphEdge>
)

/** Серьёзность проблемы валидации. */
enum class Severity { ERROR, WARNING }

/** Проблема, найденная валидатором. */
data class ValidationIssue(
    val severity: Severity,
    val stepId: String?,
    val message: String
)

/** Построитель графа из модели сценария. */
object ScriptGraphBuilder {

    private data class PendingNode(
        val step: ScriptStep,
        val isBranchChild: Boolean = false,
        val branchLabel: String? = null
    )

    fun build(script: ScriptDefinition): GraphModel {
        val nodes = mutableListOf<GraphNode>()
        val edges = linkedSetOf<GraphEdge>()
        val seenIds = HashSet<String>()

        // Connect the completion of a structured branch to the next sibling.
        // Without these continuation edges, a graph such as Condition -> Notify
        // visually ends at the branch leaves even though the runner continues with
        // the following step after the selected branch returns.
        data class PendingContinuation(
            val parentId: String,
            val portId: String,
            val children: List<ScriptStep>,
            val continuationId: String
        )

        fun connectBranchCompletion(
            parentId: String,
            portId: String,
            children: List<ScriptStep>,
            continuationId: String
        ) {
            // Use an explicit stack: imported workflows may contain thousands of nested
            // conditions. Graph construction must not reintroduce recursive stack growth.
            val pendingContinuations = ArrayDeque<PendingContinuation>()
            pendingContinuations.addLast(
                PendingContinuation(parentId, portId, children, continuationId)
            )
            while (pendingContinuations.isNotEmpty()) {
                val pending = pendingContinuations.removeLast()
                if (pending.children.isEmpty()) {
                    // An empty branch is a valid no-op path to the next sibling.
                    edges.add(GraphEdge(pending.parentId, pending.portId, pending.continuationId))
                    continue
                }
                when (val last = pending.children.last()) {
                    is ScriptStep.Condition -> {
                        pendingContinuations.addLast(
                            PendingContinuation(last.id, "true", last.onTrue, pending.continuationId)
                        )
                        pendingContinuations.addLast(
                            PendingContinuation(last.id, "false", last.onFalse, pending.continuationId)
                        )
                    }
                    is ScriptStep.UserConfirmation -> {
                        pendingContinuations.addLast(
                            PendingContinuation(last.id, "confirm", last.onConfirm, pending.continuationId)
                        )
                        pendingContinuations.addLast(
                            PendingContinuation(last.id, "cancel", last.onCancel, pending.continuationId)
                        )
                    }
                    is ScriptStep.Loop -> edges.add(GraphEdge(last.id, "done", pending.continuationId))
                    is ScriptStep.Foreach -> edges.add(GraphEdge(last.id, "done", pending.continuationId))
                    else -> edges.add(GraphEdge(last.id, "out", pending.continuationId))
                }
            }
        }

        fun addSequenceEdges(steps: List<ScriptStep>) {
            for (index in 0 until steps.lastIndex) {
                val current = steps[index]
                val continuationId = steps[index + 1].id
                when (current) {
                    is ScriptStep.Condition -> {
                        connectBranchCompletion(current.id, "true", current.onTrue, continuationId)
                        connectBranchCompletion(current.id, "false", current.onFalse, continuationId)
                    }
                    is ScriptStep.UserConfirmation -> {
                        connectBranchCompletion(current.id, "confirm", current.onConfirm, continuationId)
                        connectBranchCompletion(current.id, "cancel", current.onCancel, continuationId)
                    }
                    is ScriptStep.Loop -> edges.add(GraphEdge(current.id, "done", continuationId))
                    is ScriptStep.Foreach -> edges.add(GraphEdge(current.id, "done", continuationId))
                    else -> {
                        // Match ScriptEngine's manual-graph semantics: once a leaf
                        // has authored outgoing edges, those edges replace its implicit
                        // list-order successor. Showing both edges in the editor would
                        // otherwise misrepresent which nodes can actually execute.
                        val hasManualOutgoing =
                            script.connections[current.id].orEmpty().isNotEmpty() ||
                                script.connectionPorts[current.id].orEmpty().values.any { it.isNotEmpty() }
                        if (!hasManualOutgoing) {
                            edges.add(GraphEdge(current.id, "out", continuationId))
                        }
                    }
                }
            }
        }

        addSequenceEdges(script.steps)
        val pending = ArrayDeque<PendingNode>()
        script.steps.asReversed().forEach { pending.addLast(PendingNode(it)) }

        while (pending.isNotEmpty()) {
            val item = pending.removeLast()
            val step = item.step
            // IDs are the persisted identity used by layout and editor selection.
            // Do not create overlapping visual nodes for duplicate imported IDs.
            if (!seenIds.add(step.id)) continue

            nodes.add(
                GraphNode(
                    stepId = step.id,
                    step = step,
                    label = labelFor(step),
                    ports = portsFor(step),
                    isBranchChild = item.isBranchChild,
                    branchLabel = item.branchLabel
                )
            )

            fun enqueueBranch(children: List<ScriptStep>, portId: String, label: String) {
                if (children.isEmpty()) return
                edges.add(GraphEdge(step.id, portId, children.first().id))
                addSequenceEdges(children)
                children.asReversed().forEach { child ->
                    pending.addLast(PendingNode(child, isBranchChild = true, branchLabel = label))
                }
            }

            when (step) {
                is ScriptStep.Condition -> {
                    enqueueBranch(step.onTrue, "true", "TRUE")
                    enqueueBranch(step.onFalse, "false", "FALSE")
                }
                is ScriptStep.UserConfirmation -> {
                    enqueueBranch(step.onConfirm, "confirm", "CONFIRM")
                    enqueueBranch(step.onCancel, "cancel", "CANCEL")
                }
                is ScriptStep.Loop -> {
                    enqueueBranch(step.body, "body", "LOOP")
                    if (step.body.isNotEmpty()) {
                        connectBranchCompletion(step.id, "body", step.body, step.id)
                    }
                }
                is ScriptStep.Foreach -> {
                    enqueueBranch(step.body, "body", "EACH")
                    if (step.body.isNotEmpty()) {
                        connectBranchCompletion(step.id, "body", step.body, step.id)
                    }
                }
                else -> Unit
            }
        }

        // Port-aware manual connections are authoritative for the port identity.
        // Keep legacy connections supported without creating duplicate "out" edges.
        val portAwarePairs = HashSet<Pair<String, String>>()
        script.connectionPorts.forEach { (fromId, ports) ->
            ports.forEach { (portId, toIds) ->
                toIds.forEach { toId ->
                    portAwarePairs.add(fromId to toId)
                    edges.add(GraphEdge(fromId, portId, toId))
                }
            }
        }
        script.connections.forEach { (fromId, toIds) ->
            toIds.forEach { toId ->
                if ((fromId to toId) !in portAwarePairs) {
                    edges.add(GraphEdge(fromId, "out", toId))
                }
            }
        }

        return GraphModel(nodes = nodes, edges = edges.toList())
    }

    private fun portsFor(step: ScriptStep): List<GraphPort> = when (step) {
        is ScriptStep.Condition -> listOf(
            GraphPort("true", "TRUE"),
            GraphPort("false", "FALSE")
        )
        is ScriptStep.UserConfirmation -> listOf(
            GraphPort("confirm", "CONFIRM"),
            GraphPort("cancel", "CANCEL")
        )
        is ScriptStep.Loop, is ScriptStep.Foreach -> listOf(
            GraphPort("body", "BODY"),
            GraphPort("done", "DONE")
        )
        else -> listOf(GraphPort("out", ""))
    }

    private fun labelFor(step: ScriptStep): String {
        // Graph labels are visible in the editor and must not echo untrusted payloads:
        // URLs may contain credentials, and log/publish text may contain private data.
        // Full editable values remain available in the step property editor.
        return when (step) {
            is ScriptStep.SetVariable -> "Переменная"
            is ScriptStep.Notification -> "Уведомление"
            is ScriptStep.Delay -> "Задержка"
            is ScriptStep.Condition -> "Условие"
            is ScriptStep.Foreach -> "Перебор коллекции"
            is ScriptStep.HttpRequest -> "HTTP-запрос"
            is ScriptStep.BrowserAction -> "Действие в браузере (${step.operation.wireName})"
            is ScriptStep.Log -> "Запись в журнал"
            is ScriptStep.LaunchApp -> "Запуск приложения"
            is ScriptStep.TermuxCommand -> "Команда Termux"
            is ScriptStep.XPublishText -> "Публикация в X"
            is ScriptStep.AndroidAppAction -> "Действие Android (${step.operation.wireName})"
            is ScriptStep.OpenUrl -> "Открыть URL"
            is ScriptStep.UserConfirmation -> "Подтверждение"
            is ScriptStep.Loop -> "Цикл"
        }
    }
}
/** Валидатор графа сценария. */
object ScriptGraphValidator {

    fun validate(script: ScriptDefinition): List<ValidationIssue> {
        val issues = mutableListOf<ValidationIssue>()
        val graph = ScriptGraphBuilder.build(script)
        val allSteps = mutableListOf<ScriptStep>()

        // Imported workflows can be deeply nested. Use an explicit stack rather than
        // recursive calls so validation cannot overflow the JVM stack on hostile input.
        val pending = ArrayDeque<ScriptStep>()
        script.steps.asReversed().forEach(pending::addLast)
        while (pending.isNotEmpty()) {
            val step = pending.removeLast()
            allSteps.add(step)
            val children = when (step) {
                is ScriptStep.Condition -> step.onTrue + step.onFalse
                is ScriptStep.UserConfirmation -> step.onConfirm + step.onCancel
                is ScriptStep.Loop -> step.body
                is ScriptStep.Foreach -> step.body
                else -> emptyList()
            }
            children.asReversed().forEach(pending::addLast)
        }
        val nodeIds = allSteps.map { it.id }.toSet()
        val topLevelIds = script.steps.map { it.id }.toSet()
        val hasManualConnections =
            script.connections.values.any { it.isNotEmpty() } ||
                script.connectionPorts.values.any { ports -> ports.values.any { it.isNotEmpty() } }

        // The runtime supports a flat manual graph with top-level conditions only
        // when their branches are represented by explicit true/false port edges.
        // Structured branch bodies and other control nodes still require the structured runner.
        if (hasManualConnections) {
            val unsupported = script.steps.firstOrNull {
                it is ScriptStep.Loop || it is ScriptStep.Foreach ||
                    it is ScriptStep.UserConfirmation ||
                    (it is ScriptStep.Condition && (it.onTrue.isNotEmpty() || it.onFalse.isNotEmpty()))
            }
            if (unsupported != null) {
                issues.add(
                    ValidationIssue(
                        Severity.ERROR,
                        unsupported.id,
                        "Ручные связи пока поддерживаются только для плоского графа без управляющих блоков"
                    )
                )
            }
        }

        if (script.steps.isEmpty()) {
            issues.add(ValidationIssue(Severity.ERROR, null, "Сценарий пуст: добавьте хотя бы один шаг перед запуском"))
        }

        // Validate every nested step, not only top-level steps.
        allSteps.forEach { step ->
            when (step) {
                is ScriptStep.XPublishText -> {
                    if (step.text.isBlank() || step.text.codePointCount(0, step.text.length) > 280) {
                        issues.add(ValidationIssue(Severity.ERROR, step.id, "X publication text must contain 1–280 Unicode code points"))
                    }
                    if (step.text.contains("{{secret:", ignoreCase = true)) {
                        issues.add(ValidationIssue(Severity.ERROR, step.id, "X publication text must not contain secret placeholders"))
                    }
                }
                is ScriptStep.AndroidAppAction -> {
                    if (!step.targetPackage.matches(Regex("^[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z][A-Za-z0-9_]*)+$"))) {
                        issues.add(ValidationIssue(Severity.ERROR, step.id, "Android action: target package is invalid"))
                    } else if (step.targetPackage.equals("com.example.app", ignoreCase = true)) {
                        issues.add(ValidationIssue(Severity.ERROR, step.id, "Android action: replace the example package with the installed target app"))
                    }
                    if (step.timeoutMs !in 250L..30_000L) {
                        issues.add(ValidationIssue(Severity.ERROR, step.id, "Android action: timeout must be 250–30000 ms"))
                    }
                    if (step.storeAs?.isNotBlank() == true && !Regex("^[A-Za-z_][A-Za-z0-9_]{0,127}$").matches(step.storeAs)) {
                        issues.add(ValidationIssue(Severity.ERROR, step.id, "Android action: invalid output variable name"))
                    }
                    if (step.operation in setOf(
                            AndroidActionOperation.CLICK_TEXT, AndroidActionOperation.CLICK_VIEW_ID,
                            AndroidActionOperation.SET_TEXT_BY_VIEW_ID, AndroidActionOperation.READ_TEXT_BY_VIEW_ID,
                            AndroidActionOperation.WAIT_FOR_TEXT
                        ) && step.selector.isBlank()) {
                        issues.add(ValidationIssue(Severity.ERROR, step.id, "Android action: selector is required"))
                    }
                    if (step.allowPasswordField && step.operation != AndroidActionOperation.SET_TEXT_BY_VIEW_ID) {
                        issues.add(ValidationIssue(Severity.WARNING, step.id, "Password-field permission has no effect for this operation"))
                    }
                }
                is ScriptStep.BrowserAction -> {
                    if (step.operation != BrowserOperation.READ_TEXT && step.selector.isBlank()) {
                        issues.add(ValidationIssue(Severity.ERROR, step.id, "Browser action: CSS selector is required"))
                    }
                    if (step.storeAs?.isNotBlank() == true && !VARIABLE_NAME.matches(step.storeAs)) {
                        issues.add(ValidationIssue(Severity.ERROR, step.id, "Browser action: invalid output variable name"))
                    }
                }
                is ScriptStep.HttpRequest -> {
                    if (step.url.trim().trimEnd('/').equals("https://example.com", ignoreCase = true)) {
                        issues.add(ValidationIssue(Severity.ERROR, step.id, "HTTP-запрос: замените демонстрационный URL на адрес нужного сервиса"))
                    }
                    val normalizedUrl = step.url.replace(Regex("""\{\{[^}]+}}"""), "placeholder")
                    val parsed = runCatching { java.net.URI(normalizedUrl) }.getOrNull()
                    val syntaxCheck = UrlGuard.checkSyntax(normalizedUrl)
                    if (step.url.isBlank() || parsed == null || !syntaxCheck.valid || hasLiteralCredentialInUrl(step.url) ||
                        (parsed.scheme?.lowercase() != "http" && parsed.scheme?.lowercase() != "https") ||
                        parsed.host.isNullOrBlank() || parsed.userInfo != null
                    ) {
                        issues.add(ValidationIssue(Severity.ERROR, step.id, "HTTP-запрос: укажите корректный http(s) URL без учётных данных"))
                    }
                    val inlineHeader = step.headers.any { (name, value) ->
                        isSensitiveCredentialField(name) && !isCredentialPlaceholder(name, value)
                    }
                    val inlineQuery = step.query.any { (name, value) ->
                        isSensitiveCredentialField(name) && value.isNotBlank() && !CREDENTIAL_PLACEHOLDER.matches(value.trim())
                    }
                    val inlineBody = hasLiteralCredentialInBody(step.body.orEmpty())
                    if (inlineHeader || inlineQuery || inlineBody) {
                        issues.add(ValidationIssue(Severity.ERROR, step.id, "HTTP-запрос: замените встроенные учётные данные на {{secret:NAME}}"))
                    }
                }
                is ScriptStep.OpenUrl -> {
                    if (step.url.trim().trimEnd('/').equals("https://example.com", ignoreCase = true)) {
                        issues.add(ValidationIssue(Severity.ERROR, step.id, "Открытие URL: замените демонстрационный адрес на нужный сайт"))
                    }
                    val normalizedUrl = step.url.replace(Regex("""\{\{[^}]+}}"""), "placeholder")
                    val parsed = runCatching { java.net.URI(normalizedUrl) }.getOrNull()
                    val syntaxCheck = UrlGuard.checkSyntax(normalizedUrl)
                    if (parsed == null || !syntaxCheck.valid || hasLiteralCredentialInUrl(step.url) ||
                        (parsed.scheme?.lowercase() != "http" && parsed.scheme?.lowercase() != "https") ||
                        parsed.host.isNullOrBlank() || parsed.userInfo != null
                    ) {
                        issues.add(ValidationIssue(Severity.ERROR, step.id, "Открытие URL: укажите корректный HTTP(S) URL без учётных данных"))
                    }
                }
                is ScriptStep.LaunchApp -> {
                    if (!step.packageName.matches(Regex("^[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z][A-Za-z0-9_]*)+$"))) {
                        issues.add(ValidationIssue(Severity.ERROR, step.id, "Launch app: target package is invalid"))
                    } else if (step.packageName.equals("com.example.app", ignoreCase = true)) {
                        issues.add(ValidationIssue(Severity.ERROR, step.id, "Launch app: replace the example package with the installed target app"))
                    }
                }
                is ScriptStep.TermuxCommand -> {
                    val request = com.minis.aiautomationhub.workspace.TermuxCommandRequest(
                        executable = step.executable,
                        arguments = step.arguments,
                        workingDirectory = step.workingDirectory,
                        timeoutMs = step.timeoutMs,
                        maxOutputChars = step.maxOutputChars,
                        label = step.label
                    )
                    when (val validation = com.minis.aiautomationhub.workspace.TermuxCommandPolicy.validate(request)) {
                        is com.minis.aiautomationhub.workspace.TermuxCommandPolicyResult.Rejected ->
                            issues.add(ValidationIssue(Severity.ERROR, step.id, "Termux command rejected by policy (${validation.code})"))
                        com.minis.aiautomationhub.workspace.TermuxCommandPolicyResult.Allowed -> Unit
                    }
                    if (step.arguments.any { it.contains("{{secret:", ignoreCase = true) }) {
                        issues.add(ValidationIssue(Severity.ERROR, step.id, "Termux command arguments cannot contain secret placeholders"))
                    }
                    val outputNames = listOf(step.storeStdoutAs, step.storeStderrAs, step.storeExitCodeAs).filterNotNull()
                    if (outputNames.any { !VARIABLE_NAME.matches(it) }) {
                        issues.add(ValidationIssue(Severity.ERROR, step.id, "Termux command has an invalid output variable name"))
                    }
                }
                is ScriptStep.SetVariable -> {
                    if (!VARIABLE_NAME.matches(step.name)) {
                        issues.add(ValidationIssue(Severity.ERROR, step.id, "Переменная: имя должно начинаться с буквы или _ и содержать только буквы, цифры и _"))
                    }
                }
                is ScriptStep.Condition -> {
                    val hasManualConditionBranch = hasManualConnections &&
                        script.connectionPorts[step.id].orEmpty().let { ports ->
                            ports["true"].orEmpty().isNotEmpty() || ports["false"].orEmpty().isNotEmpty()
                        }
                    if (step.onTrue.isEmpty() && step.onFalse.isEmpty() && !hasManualConditionBranch) {
                        issues.add(ValidationIssue(Severity.ERROR, step.id, "Условие: обе ветви пусты"))
                    }
                    if (step.operator !in setOf(">=", "<=", ">", "<", "==", "!=")) {
                        issues.add(ValidationIssue(Severity.ERROR, step.id, "Условие: неизвестный оператор сравнения"))
                    }
                }
                is ScriptStep.Loop -> if (step.count !in 0..1000) {
                    issues.add(ValidationIssue(Severity.ERROR, step.id, "Цикл: число итераций должно быть от 0 до 1000"))
                }
                is ScriptStep.Foreach -> {
                    if (!VARIABLE_NAME.matches(step.collectionVariable) || !VARIABLE_NAME.matches(step.itemVariable)) {
                        issues.add(ValidationIssue(Severity.ERROR, step.id, "Перебор: проверьте имена переменных коллекции и элемента"))
                    }
                }
                is ScriptStep.UserConfirmation -> if (step.prompt.isBlank()) {
                    issues.add(ValidationIssue(Severity.ERROR, step.id, "Подтверждение: текст запроса обязателен"))
                }
                else -> Unit
            }
        }

        script.connections.forEach { (fromId, toIds) ->
            if (fromId !in nodeIds) {
                issues.add(ValidationIssue(Severity.ERROR, fromId, "Соединение начинается с неизвестного шага"))
            }
            toIds.forEach { toId ->
                if (toId !in nodeIds) {
                    issues.add(ValidationIssue(Severity.ERROR, fromId, "Соединение указывает на неизвестный шаг"))
                }
            }
        }

        val portsByStep = graph.nodes.associate { node -> node.stepId to node.ports.map { it.id }.toSet() }
        script.connectionPorts.forEach { (fromId, ports) ->
            if (fromId !in nodeIds) {
                issues.add(ValidationIssue(Severity.ERROR, fromId, "Соединение начинается с неизвестного шага"))
            }
            ports.forEach { (portId, toIds) ->
                if (fromId in nodeIds && portId !in portsByStep[fromId].orEmpty()) {
                    issues.add(ValidationIssue(Severity.ERROR, fromId, "У соединения указан выходной порт, которого нет у этого шага"))
                }
                toIds.forEach { toId ->
                    if (toId !in nodeIds) {
                        issues.add(ValidationIssue(Severity.ERROR, fromId, "Соединение указывает на неизвестный шаг"))
                    }
                }
            }
        }

        if (hasManualConnections) {
            (script.connections.entries.flatMap { (from, targets) -> targets.map { from to it } } +
                script.connectionPorts.entries.flatMap { (from, ports) ->
                    ports.values.flatten().map { from to it }
                }).forEach { (fromId, toId) ->
                if (fromId !in topLevelIds || toId !in topLevelIds) {
                    issues.add(
                        ValidationIssue(
                            Severity.ERROR,
                            fromId.takeIf { it in nodeIds },
                            "Ручные связи не могут ссылаться на вложенные шаги; соедините узлы верхнего уровня"
                        )
                    )
                }
            }
        }

        val cycleNode = findCycle(graph, intentionalLoopBackEdges(script))
        if (cycleNode != null) {
            issues.add(ValidationIssue(Severity.ERROR, cycleNode, "Обнаружен цикл in graph — выполнение невозможно"))
        }

        val reachable = reachableFromFirst(graph)
        graph.nodes.forEach { node ->
            if (node.stepId !in reachable && !node.isBranchChild) {
                issues.add(ValidationIssue(Severity.WARNING, node.stepId, "Шаг недостижим из начала сценария"))
            }
        }

        val duplicates = allSteps.groupBy { it.id }.filter { it.value.size > 1 }.keys
        duplicates.forEach { dup ->
            issues.add(ValidationIssue(Severity.ERROR, dup, "Дубликат идентификатора шага"))
        }
        return issues
    }


    private val CREDENTIAL_PLACEHOLDER = Regex("""\{\{secret:[A-Za-z0-9_.-]+}}""")
    private val BEARER_CREDENTIAL_PLACEHOLDER = Regex("""(?i)Bearer\s+\{\{secret:[A-Za-z0-9_.-]+}}""")
    private val SENSITIVE_BODY_CREDENTIAL = Regex(
        """(?i)["']?(?:access[_-]?token|refresh[_-]?token|api[_-]?key|client[_-]?secret|password|authorization|cookie|secret|token)["']?\s*[:=]\s*["']?(Bearer\s+\{\{secret:[A-Za-z0-9_.-]+}}|\{\{secret:[A-Za-z0-9_.-]+}}|[^"'\s,}&]+)"""
    )


    private fun hasLiteralCredentialInUrl(url: String): Boolean {
        val query = url.substringAfter('?', "").substringBefore('#')
        if (query.isBlank()) return false
        val sensitiveNames = setOf(
            "key", "api_key", "apikey", "api-key", "x-api-key", "x_api_key", "token", "access_token",
        "refresh_token", "auth", "authorization", "proxy-authorization", "password", "secret",
        "client_secret", "session", "cookie", "set-cookie", "access-key", "x-access-key", "x-auth-token"
        )
        return query.split('&').any { part ->
            if (part.isBlank()) return@any false
            val pieces = part.split('=', limit = 2)
            val name = runCatching {
                java.net.URLDecoder.decode(pieces[0], Charsets.UTF_8.name())
            }.getOrDefault(pieces[0]).lowercase()
            val value = pieces.getOrElse(1) { "" }.trim()
            name in sensitiveNames && value.isNotBlank() && !CREDENTIAL_PLACEHOLDER.matches(value)
        }
    }

    private fun isSensitiveCredentialField(name: String): Boolean {
        val key = name.trim().lowercase()
        return key in setOf("authorization", "proxy-authorization", "cookie", "set-cookie", "x-api-key", "x_api_key", "api-key", "apikey", "access-key", "x-access-key", "x-auth-token") ||
            key.contains("token") || key.contains("secret") || key.contains("password")
    }

    private fun isCredentialPlaceholder(name: String, value: String): Boolean {
        val trimmed = value.trim()
        return CREDENTIAL_PLACEHOLDER.matches(trimmed) ||
            ((name.equals("authorization", true) || name.equals("proxy-authorization", true)) &&
                BEARER_CREDENTIAL_PLACEHOLDER.matches(trimmed))
    }

    private fun hasLiteralCredentialInBody(body: String): Boolean =
        SENSITIVE_BODY_CREDENTIAL.findAll(body).any { match ->
            val value = match.groupValues[1].trim()
            !(CREDENTIAL_PLACEHOLDER.matches(value) || BEARER_CREDENTIAL_PLACEHOLDER.matches(value))
        }

    private val VARIABLE_NAME = Regex("""[A-Za-z_][A-Za-z0-9_]*""")

    /**
     * Structured Loop/Foreach bodies intentionally return to their owning loop node.
     * Those edges are visual iteration edges, not user-created invalid cycles.
     */
    private fun intentionalLoopBackEdges(script: ScriptDefinition): Set<GraphEdge> {
        data class PendingCompletion(
            val parentId: String,
            val portId: String,
            val children: List<ScriptStep>,
            val continuationId: String
        )

        val result = linkedSetOf<GraphEdge>()
        val completions = ArrayDeque<PendingCompletion>()
        val pendingSteps = ArrayDeque<ScriptStep>()
        script.steps.asReversed().forEach(pendingSteps::addLast)

        while (pendingSteps.isNotEmpty()) {
            val step = pendingSteps.removeLast()
            when (step) {
                is ScriptStep.Condition -> {
                    step.onTrue.asReversed().forEach(pendingSteps::addLast)
                    step.onFalse.asReversed().forEach(pendingSteps::addLast)
                }
                is ScriptStep.UserConfirmation -> {
                    step.onConfirm.asReversed().forEach(pendingSteps::addLast)
                    step.onCancel.asReversed().forEach(pendingSteps::addLast)
                }
                is ScriptStep.Loop -> {
                    step.body.asReversed().forEach(pendingSteps::addLast)
                    if (step.body.isNotEmpty()) {
                        completions.addLast(PendingCompletion(step.id, "body", step.body, step.id))
                    }
                }
                is ScriptStep.Foreach -> {
                    step.body.asReversed().forEach(pendingSteps::addLast)
                    if (step.body.isNotEmpty()) {
                        completions.addLast(PendingCompletion(step.id, "body", step.body, step.id))
                    }
                }
                else -> Unit
            }
        }

        while (completions.isNotEmpty()) {
            val pending = completions.removeLast()
            if (pending.children.isEmpty()) {
                result.add(GraphEdge(pending.parentId, pending.portId, pending.continuationId))
                continue
            }
            when (val last = pending.children.last()) {
                is ScriptStep.Condition -> {
                    completions.addLast(PendingCompletion(last.id, "true", last.onTrue, pending.continuationId))
                    completions.addLast(PendingCompletion(last.id, "false", last.onFalse, pending.continuationId))
                }
                is ScriptStep.UserConfirmation -> {
                    completions.addLast(PendingCompletion(last.id, "confirm", last.onConfirm, pending.continuationId))
                    completions.addLast(PendingCompletion(last.id, "cancel", last.onCancel, pending.continuationId))
                }
                is ScriptStep.Loop -> result.add(GraphEdge(last.id, "done", pending.continuationId))
                is ScriptStep.Foreach -> result.add(GraphEdge(last.id, "done", pending.continuationId))
                else -> result.add(GraphEdge(last.id, "out", pending.continuationId))
            }
        }
        return result
    }

    private fun findCycle(graph: GraphModel, ignoredLoopBackEdges: Set<GraphEdge>): String? {
        // Iterative three-state DFS avoids JVM stack overflow on large imported graphs.
        // 0/unseen, 1/active on the current DFS path, 2/fully processed.
        data class Frame(
            val node: String,
            val neighbors: List<String>,
            var nextIndex: Int = 0
        )

        val adjacency = graph.edges.asSequence().filterNot { it in ignoredLoopBackEdges }.groupBy({ it.fromStepId }, { it.toStepId })
        val state = mutableMapOf<String, Int>()
        val stack = mutableListOf<Frame>()

        for (root in graph.nodes) {
            if ((state[root.stepId] ?: 0) != 0) continue
            state[root.stepId] = 1
            stack.add(Frame(root.stepId, adjacency[root.stepId].orEmpty()))

            while (stack.isNotEmpty()) {
                val frame = stack.last()
                if (frame.nextIndex >= frame.neighbors.size) {
                    state[frame.node] = 2
                    stack.removeAt(stack.lastIndex)
                    continue
                }

                val next = frame.neighbors[frame.nextIndex++]
                when (state[next] ?: 0) {
                    1 -> return next
                    2 -> Unit
                    else -> {
                        state[next] = 1
                        stack.add(Frame(next, adjacency[next].orEmpty()))
                    }
                }
            }
        }
        return null
    }

    private fun reachableFromFirst(graph: GraphModel): Set<String> {
        if (graph.nodes.isEmpty()) return emptySet()
        val first = graph.nodes.first().stepId
        val adjacency = graph.edges.groupBy({ it.fromStepId }, { it.toStepId })
        val reachable = mutableSetOf<String>()
        val queue = ArrayDeque<String>()
        queue.add(first)
        while (queue.isNotEmpty()) {
            val current = queue.removeFirst()
            if (current !in reachable) {
                reachable.add(current)
                adjacency[current]?.forEach { queue.add(it) }
            }
        }
        return reachable
    }
}