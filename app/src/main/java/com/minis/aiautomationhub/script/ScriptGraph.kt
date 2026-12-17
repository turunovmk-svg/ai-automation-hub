package com.minis.aiautomationhub.script

/**
 * Графовая модель сценария для визуального редактора.
 *
 * Строится из [ScriptDefinition]: узлы — шаги на всех уровнях вложенности,
 * рёбра — переходы между последовательностями и ветвями. Для Condition,
 * Loop/Foreach и UserConfirmation определены отдельные выходные порты. Состояния выполнения на узлах НЕ входят в эту модель —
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

    fun build(script: ScriptDefinition): GraphModel {
        val nodes = mutableListOf<GraphNode>()
        val edges = mutableListOf<GraphEdge>()
        fun addNode(step: ScriptStep, index: Int, branchLabel: String? = null) {
            nodes.add(GraphNode(step.id, step, labelFor(step, index), portsFor(step), branchLabel != null, branchLabel))
        }
        var renderNestedSequence: ((List<ScriptStep>, String?, String) -> Unit)? = null
        var renderSequence: ((List<ScriptStep>, String?) -> Unit)? = null
        renderNestedSequence = { steps, continuationId, branch ->
            steps.forEachIndexed { index, step ->
                addNode(step, index, branch)
                val next = steps.getOrNull(index + 1)?.id ?: continuationId
                when (step) {
                    is ScriptStep.Condition -> listOf("true" to step.onTrue, "false" to step.onFalse).forEach { (port, children) ->
                        if (children.isEmpty()) { if (next != null) edges.add(GraphEdge(step.id, port, next)) }
                        else { edges.add(GraphEdge(step.id, port, children.first().id)); renderNestedSequence?.invoke(children, next, port.uppercase()) }
                    }
                    is ScriptStep.Loop -> if (step.body.isNotEmpty()) {
                        edges.add(GraphEdge(step.id, "body", step.body.first().id)); renderNestedSequence?.invoke(step.body, next, "LOOP")
                    } else if (next != null) edges.add(GraphEdge(step.id, "out", next))
                    is ScriptStep.Foreach -> if (step.body.isNotEmpty()) {
                        edges.add(GraphEdge(step.id, "body", step.body.first().id)); renderNestedSequence?.invoke(step.body, next, "FOREACH")
                    } else if (next != null) edges.add(GraphEdge(step.id, "out", next))
                    is ScriptStep.UserConfirmation -> listOf("confirm" to step.onConfirm, "cancel" to step.onCancel).forEach { (port, children) ->
                        if (children.isEmpty()) { if (next != null) edges.add(GraphEdge(step.id, port, next)) }
                        else { edges.add(GraphEdge(step.id, port, children.first().id)); renderNestedSequence?.invoke(children, next, port.uppercase()) }
                    }
                    else -> if (next != null) edges.add(GraphEdge(step.id, "out", next))
                }
            }
        }
        renderSequence = { steps, continuationId ->
            steps.forEachIndexed { index, step ->
                addNode(step, index)
                val next = steps.getOrNull(index + 1)?.id ?: continuationId
                when (step) {
                    is ScriptStep.Condition -> listOf("true" to step.onTrue, "false" to step.onFalse).forEach { (port, children) ->
                        if (children.isEmpty()) { if (next != null) edges.add(GraphEdge(step.id, port, next)) }
                        else { edges.add(GraphEdge(step.id, port, children.first().id)); renderNestedSequence?.invoke(children, next, port.uppercase()) }
                    }
                    is ScriptStep.Loop -> if (step.body.isNotEmpty()) {
                        edges.add(GraphEdge(step.id, "body", step.body.first().id)); renderNestedSequence?.invoke(step.body, next, "LOOP")
                    } else if (next != null) edges.add(GraphEdge(step.id, "out", next))
                    is ScriptStep.Foreach -> if (step.body.isNotEmpty()) {
                        edges.add(GraphEdge(step.id, "body", step.body.first().id)); renderNestedSequence?.invoke(step.body, next, "FOREACH")
                    } else if (next != null) edges.add(GraphEdge(step.id, "out", next))
                    is ScriptStep.UserConfirmation -> listOf("confirm" to step.onConfirm, "cancel" to step.onCancel).forEach { (port, children) ->
                        if (children.isEmpty()) { if (next != null) edges.add(GraphEdge(step.id, port, next)) }
                        else { edges.add(GraphEdge(step.id, port, children.first().id)); renderNestedSequence?.invoke(children, next, port.uppercase()) }
                    }
                    else -> if (next != null) edges.add(GraphEdge(step.id, "out", next))
                }
            }
        }
        renderSequence?.invoke(script.steps, null)
        return GraphModel(nodes = nodes, edges = edges.distinct())
    }

    private fun portsFor(step: ScriptStep): List<GraphPort> {
        return when (step) {
            is ScriptStep.Condition -> listOf(
                GraphPort("true", "TRUE"),
                GraphPort("false", "FALSE")
            )
            is ScriptStep.Loop, is ScriptStep.Foreach -> listOf(
                GraphPort("body", "BODY"),
                GraphPort("out", "NEXT")
            )
            is ScriptStep.UserConfirmation -> listOf(
                GraphPort("confirm", "CONFIRM"),
                GraphPort("cancel", "CANCEL")
            )
            else -> listOf(GraphPort("out", ""))
        }
    }

    private fun labelFor(step: ScriptStep, index: Int): String {
        return when (step) {
            is ScriptStep.SetVariable -> "Переменная: ${step.name}"
            is ScriptStep.Notification -> "Уведомление: ${step.title}"
            is ScriptStep.Delay -> "Задержка ${step.ms} мс"
            is ScriptStep.Condition -> "Условие"
            is ScriptStep.Foreach -> "Цикл: ${step.collectionVariable}"
            is ScriptStep.HttpRequest -> "${step.method} ${step.url.take(40)}"
            is ScriptStep.BrowserAction -> "Браузер: ${step.operation.wireName}"
            is ScriptStep.Log -> "Лог: ${step.message.take(30)}"
            is ScriptStep.LaunchApp -> "Запуск: ${step.packageName}"
            is ScriptStep.XPublishText -> "Публикация X: ${step.text.take(24)}"
            is ScriptStep.AndroidAppAction -> "Android: ${step.operation.wireName} · ${step.targetPackage}"
            is ScriptStep.OpenUrl -> "URL: ${step.url.take(30)}"
            is ScriptStep.UserConfirmation -> "Подтверждение"
            is ScriptStep.Loop -> "Цикл ×${step.count}"
        }
    }
}


/**
 * Applies a visual "connect A → B" gesture to the executable top-level sequence.
 *
 * The current engine executes the ordered ScriptStep tree, not arbitrary graph edges.
 * Therefore the only safe free-form connection gesture supported here is reordering
 * two top-level, non-Condition steps. Branches must be edited through Condition's
 * onTrue/onFalse lists so the diagram never promises behavior the engine won't run.
 */
fun reorderTopLevelStepAfter(
    script: ScriptDefinition,
    fromStepId: String,
    toStepId: String
): ScriptDefinition? {
    if (fromStepId == toStepId) return null
    val sourceIndex = script.steps.indexOfFirst { it.id == fromStepId }
    val targetIndex = script.steps.indexOfFirst { it.id == toStepId }
    if (sourceIndex < 0 || targetIndex < 0) return null
    // Free-form graph gestures only reorder ordinary top-level steps. Conditions
    // own explicit true/false child lists, so moving one through this path would
    // make the visual gesture ambiguous and could misrepresent branch semantics.
    if (script.steps[sourceIndex] is ScriptStep.Condition ||
        script.steps[targetIndex] is ScriptStep.Condition
    ) return null

    val reordered = script.steps.toMutableList()
    val target = reordered.removeAt(targetIndex)
    val newSourceIndex = reordered.indexOfFirst { it.id == fromStepId }
    if (newSourceIndex < 0) return null
    reordered.add(newSourceIndex + 1, target)
    if (reordered == script.steps) return script
    // Old arbitrary connection metadata is intentionally not used to drive execution.
    return script.copy(steps = reordered, connections = emptyMap())
}

/** Валидатор графа сценария. */
object ScriptGraphValidator {

    fun validate(script: ScriptDefinition): List<ValidationIssue> {
        val issues = mutableListOf<ValidationIssue>()
        val graph = ScriptGraphBuilder.build(script)
        val allSteps = mutableListOf<ScriptStep>()

        fun collect(steps: List<ScriptStep>) {
            steps.forEach { step ->
                allSteps.add(step)
                when (step) {
                    is ScriptStep.Condition -> { collect(step.onTrue); collect(step.onFalse) }
                    is ScriptStep.UserConfirmation -> { collect(step.onConfirm); collect(step.onCancel) }
                    is ScriptStep.Loop -> collect(step.body)
                    is ScriptStep.Foreach -> collect(step.body)
                    else -> Unit
                }
            }
        }
        collect(script.steps)
        // Validation and the visual graph both traverse every nested step body.
        val allStepIds = allSteps.map { it.id }.toSet()
        allSteps.forEach { step ->
            if (step.id.isBlank() || step.id.length > 128 ||
                !step.id.matches(Regex("^[A-Za-z0-9_.:-]{1,128}$"))) {
                issues.add(ValidationIssue(Severity.ERROR, step.id, "Step ID must be 1–128 safe identifier characters"))
            }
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
                        isSensitiveCredentialField(name) && value.isNotBlank() && !HeaderSecretValidator.isSafeSensitiveHeaderValue(name, value.trim())
                    }
                    val inlineBody = hasLiteralCredentialInBody(step.body.orEmpty())
                    if (inlineHeader || inlineQuery || inlineBody) {
                        issues.add(ValidationIssue(Severity.ERROR, step.id, "HTTP-запрос: замените встроенные учётные данные на {{secret:NAME}}"))
                    }
                }
                is ScriptStep.OpenUrl -> {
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
                is ScriptStep.SetVariable -> {
                    if (!VARIABLE_NAME.matches(step.name)) {
                        issues.add(ValidationIssue(Severity.ERROR, step.id, "Переменная: имя должно начинаться с буквы или _ и содержать только буквы, цифры и _"))
                    }
                }
                is ScriptStep.Condition -> {
                    if (step.onTrue.isEmpty() && step.onFalse.isEmpty()) {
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

        // ScriptEngine executes the ordered nested ScriptStep tree, not arbitrary
        // connection metadata. Reject a custom edge that the engine would ignore so
        // the visual editor/AI cannot claim a route will execute when it will not.
        val executablePairs = graph.edges.map { it.fromStepId to it.toStepId }.toSet()
        script.connections.forEach { (fromId, toIds) ->
            if (fromId !in allStepIds) {
                issues.add(ValidationIssue(Severity.WARNING, fromId, "Соединение из неизвестного шага $fromId"))
            }
            toIds.forEach { toId ->
                if (toId !in allStepIds) {
                    issues.add(ValidationIssue(Severity.WARNING, toId, "Соединение в неизвестный шаг $toId"))
                } else if (fromId in allStepIds && (fromId to toId) !in executablePairs) {
                    issues.add(ValidationIssue(Severity.ERROR, fromId, "Соединение $fromId → $toId не исполняется движком; измените порядок/ветку шагов в структуре сценария"))
                }
            }
        }

        val cycleNode = findCycle(graph, script.connections, allStepIds)
        if (cycleNode != null) {
            issues.add(ValidationIssue(Severity.ERROR, cycleNode, "Обнаружен цикл in graph — выполнение невозможно"))
        }

        val reachable = reachableFromFirst(graph)
        graph.nodes.forEach { node ->
            if (node.stepId !in reachable && !node.isBranchChild) {
                issues.add(ValidationIssue(Severity.WARNING, node.stepId, "Шаг «${node.label}» недостижим из начала сценария"))
            }
        }

        val duplicates = allSteps.groupBy { it.id }.filter { it.value.size > 1 }.keys
        duplicates.forEach { dup ->
            issues.add(ValidationIssue(Severity.ERROR, dup, "Дубликат идентификатора шага: $dup"))
        }
        return issues
    }




    private fun hasLiteralCredentialInUrl(url: String): Boolean {
        val query = url.substringAfter('?', "").substringBefore('#')
        if (query.isBlank()) return false
        val sensitiveNames = setOf(
            "key", "apikey", "token", "accesstoken", "refreshtoken", "auth",
            "authorization", "proxyauthorization", "password", "secret",
            "clientsecret", "session", "cookie", "setcookie", "accesskey",
            "xaccesskey", "xauthtoken"
        )
        return query.split('&').any { part ->
            if (part.isBlank()) return@any false
            val pieces = part.split('=', limit = 2)
            val name = runCatching {
                java.net.URLDecoder.decode(pieces[0], Charsets.UTF_8.name())
            }.getOrDefault(pieces[0]).lowercase()
            // Treat hyphen/underscore variants consistently (access-token,
            // access_token, ACCESS-TOKEN) before checking literal query credentials.
            val canonicalName = name.replace("-", "").replace("_", "")
            val value = pieces.getOrElse(1) { "" }.trim()
            (canonicalName in sensitiveNames || canonicalName.contains("token") ||
                canonicalName.contains("secret") || canonicalName.contains("password")) &&
                value.isNotBlank() &&
                !HeaderSecretValidator.isSafeSensitiveHeaderValue(name, value)
        }
    }

    private fun isSensitiveCredentialField(name: String): Boolean {
        // Normalize separators so imported query/header names cannot bypass the
        // same credential checks by spelling api_key as api-key or APIKEY.
        val key = name.trim().lowercase()
        val canonical = key.replace("-", "").replace("_", "")
        return HeaderSecretValidator.isSensitiveHeaderName(name) ||
            canonical in setOf(
                "key", "apikey", "auth", "session", "clientsecret",
                "refreshtoken", "accesstoken", "accesskey", "secret"
            ) ||
            canonical.contains("token") || canonical.contains("secret") ||
            canonical.contains("password")
    }

    private fun isCredentialPlaceholder(name: String, value: String): Boolean {
        return com.minis.aiautomationhub.script.HeaderSecretValidator.isSafeSensitiveHeaderValue(name, value)
    }

    private fun hasLiteralCredentialInBody(body: String): Boolean =
        HeaderSecretValidator.hasInlineSensitiveBodyCredential(body)

    private val VARIABLE_NAME = Regex("""[A-Za-z_][A-Za-z0-9_]*""")

    private fun findCycle(
        graph: GraphModel,
        connections: Map<String, List<String>>,
        allStepIds: Set<String>
    ): String? {
        // Check executable edges and legacy/manual connection metadata together for
        // cycles, without treating connections as executable graph edges.
        val adjacency = buildMap<String, MutableList<String>> {
            graph.edges.forEach { edge ->
                getOrPut(edge.fromStepId) { mutableListOf() }.add(edge.toStepId)
            }
            connections.forEach { (fromId, toIds) ->
                if (fromId in allStepIds) {
                    toIds.filter { toId -> toId in allStepIds }
                        .forEach { toId ->
                            getOrPut(fromId) { mutableListOf() }.add(toId)
                        }
                }
            }
        }
        val visited = mutableSetOf<String>()
        val inStack = mutableSetOf<String>()
        var cycleFound: String? = null

        fun dfs(node: String): Boolean {
            if (node in inStack) {
                cycleFound = node
                return true
            }
            if (node in visited) return false
            visited.add(node)
            inStack.add(node)
            adjacency[node]?.forEach { next ->
                if (dfs(next)) return true
            }
            inStack.remove(node)
            return false
        }

        allStepIds.forEach { stepId ->
            if (dfs(stepId)) return cycleFound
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