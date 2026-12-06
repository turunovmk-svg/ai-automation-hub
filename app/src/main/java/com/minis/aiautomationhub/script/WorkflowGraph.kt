package com.minis.aiautomationhub.script

/**
 * Каноническая модель workflow как графа узлов и соединений.
 * Строится из дерева шагов (ScriptStep) — визуальный редактор и список
 * используют одну модель, поэтому изменения не теряются при переключении режимов.
 *
 * ID узла — путь в дереве: "0", "1", "2.t.0" (ветка onTrue шага 2), "2.f.1" и т.д.
 */
data class GraphNode(
    val id: String,
    val step: ScriptStep,
    val depth: Int
)

data class GraphEdge(
    val from: String,
    val to: String,
    val label: String? = null
)

data class WorkflowGraph(
    val nodes: List<GraphNode>,
    val edges: List<GraphEdge>
)

object WorkflowGraphBuilder {

    fun build(steps: List<ScriptStep>): WorkflowGraph {
        val nodes = mutableListOf<GraphNode>()
        val edges = mutableListOf<GraphEdge>()

        fun addSteps(list: List<ScriptStep>, prefix: String, depth: Int, parentId: String?, edgeLabel: String?) {
            var prev: String? = parentId
            list.forEachIndexed { i, step ->
                val id = "$prefix$i"
                nodes.add(GraphNode(id, step, depth))
                val p = prev
                if (p != null) {
                    edges.add(GraphEdge(p, id, if (p == parentId && edgeLabel != null) edgeLabel else null))
                }
                when (step) {
                    is ScriptStep.Condition -> {
                        addSteps(step.onTrue, "$id.t.", depth + 1, id, "да")
                        addSteps(step.onFalse, "$id.f.", depth + 1, id, "нет")
                    }
                    is ScriptStep.Loop -> addSteps(step.body, "$id.b.", depth + 1, id, "итерация")
                    is ScriptStep.ForEach -> addSteps(step.body, "$id.b.", depth + 1, id, "элемент")
                    is ScriptStep.UserConfirmation -> {
                        addSteps(step.onConfirm, "$id.c.", depth + 1, id, "да")
                        addSteps(step.onCancel, "$id.x.", depth + 1, id, "нет")
                    }
                    else -> {}
                }
                prev = id
            }
        }

        addSteps(steps, "", 0, null, null)
        return WorkflowGraph(nodes, edges)
    }

    /**
     * Валидация графа до запуска. Возвращает список понятных ошибок (пустой = валидно).
     */
    fun validate(script: ScriptDefinition): List<String> {
        val errors = mutableListOf<String>()
        if (script.steps.isEmpty()) {
            errors.add("Сценарий пуст: нет ни одного шага")
            return errors
        }
        val graph = build(script.steps)
        val nodeIds = graph.nodes.map { it.id }.toSet()
        // Недостижимые узлы (на случай ручной сборки графа)
        val reachable = mutableSetOf<String>()
        val queue = ArrayDeque<String>()
        val first = graph.nodes.firstOrNull()?.id
        if (first != null) queue.add(first)
        while (queue.isNotEmpty()) {
            val cur = queue.removeFirst()
            if (!reachable.add(cur)) continue
            graph.edges.filter { it.from == cur }.forEach { queue.add(it.to) }
        }
        for (node in graph.nodes) {
            if (node.id !in reachable) {
                errors.add("Узел недостижим: ${nodeLabel(node.step)}")
            }
        }
        // Соединения, указывающие на несуществующие узлы
        for (edge in graph.edges) {
            if (edge.to !in nodeIds) errors.add("Соединение в несуществующий узел: ${edge.from} → ${edge.to}")
        }
        // Условия с обеими пустыми ветками
        fun checkSteps(steps: List<ScriptStep>) {
            for (step in steps) {
                when (step) {
                    is ScriptStep.Condition -> {
                        if (step.onTrue.isEmpty() && step.onFalse.isEmpty()) {
                            errors.add("Условие '${step.operator}' без веток — добавьте шаги в onTrue/onFalse")
                        }
                        checkSteps(step.onTrue)
                        checkSteps(step.onFalse)
                    }
                    is ScriptStep.Loop -> {
                        if (step.count < 1) errors.add("Цикл с count < 1")
                        checkSteps(step.body)
                    }
                    is ScriptStep.ForEach -> {
                        if (step.listVariable == step.itemVariable) errors.add("ForEach: listVariable == itemVariable")
                        checkSteps(step.body)
                    }
                    is ScriptStep.UserConfirmation -> {
                        checkSteps(step.onConfirm)
                        checkSteps(step.onCancel)
                    }
                    else -> {}
                }
            }
        }
        checkSteps(script.steps)
        return errors.distinct()
    }

    private fun nodeLabel(step: ScriptStep): String = when (step) {
        is ScriptStep.SetVariable -> "set ${step.key}"
        is ScriptStep.Delay -> "delay ${step.ms}ms"
        is ScriptStep.Notification -> "notify"
        is ScriptStep.Condition -> "if ${step.operator}"
        is ScriptStep.Loop -> "loop x${step.count}"
        is ScriptStep.ForEach -> "foreach ${step.listVariable}"
        is ScriptStep.UserConfirmation -> "confirm"
        is ScriptStep.LaunchApp -> "launch ${step.packageName}"
        is ScriptStep.OpenUrl -> "open-url"
        is ScriptStep.BrowserOpen -> "browser open"
        is ScriptStep.BrowserWait -> "browser wait ${step.selector ?: "load"}"
        is ScriptStep.BrowserClick -> "browser click ${step.selector}"
        is ScriptStep.BrowserType -> "browser type ${step.selector}"
        is ScriptStep.BrowserExtractText -> "browser text→${step.storeAs}"
        is ScriptStep.BrowserExists -> "browser?→${step.storeAs}"
        is ScriptStep.BrowserClose -> "browser close"
        is ScriptStep.HttpRequest -> "http ${step.method}"
    }
}
