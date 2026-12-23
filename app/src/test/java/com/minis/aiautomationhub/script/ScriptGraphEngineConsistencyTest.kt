package com.minis.aiautomationhub.script

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Согласованность модели графа, портов, связей, валидатора и движка.
 *
 * Требование: ветвления исполняются по правильным рёбрам, а не по
 * порядку элементов списка.
 */
class ScriptGraphEngineConsistencyTest {

    private class FakeHost : ScriptHost {
        val notifications = mutableListOf<String>()
        override fun postNotification(title: String, message: String) =
            HostResult(true, "ok").also { notifications.add(message) }
        override fun launchApp(packageName: String) = HostResult(true, "ok")
        override fun openUrl(url: String) = HostResult(true, "ok")
        override fun executeHttp(request: HttpRequestSpec) = HttpResult(true, 200, "{}")
        override fun resolveSecret(name: String): String? = null
    }

    @Test
    fun `condition true edge points to onTrue first step`() {
        val condition = ScriptStep.Condition(
            left = ScriptValue.Num(50.0), operator = ">=", right = ScriptValue.Num(30.0),
            onTrue = listOf(ScriptStep.Notification("T", "TRUE-BRANCH", id = "t1")),
            onFalse = listOf(ScriptStep.Notification("F", "FALSE-BRANCH", id = "f1")),
            id = "c1"
        )
        val script = ScriptDefinition("s", "Условие", steps = listOf(condition))
        val graph = ScriptGraphBuilder.build(script)

        val trueEdge = graph.edges.first { it.fromPortId == "true" }
        val falseEdge = graph.edges.first { it.fromPortId == "false" }
        assertEquals("t1", trueEdge.toStepId)
        assertEquals("f1", falseEdge.toStepId)

        // Движок исполняет ровно ту ветвь, куда указывает ребро TRUE
        val host = FakeHost()
        runTest { ScriptEngine(host).execute(script) }
        assertEquals(listOf("TRUE-BRANCH"), host.notifications)
    }

    @Test
    fun `condition false edge executes onFalse`() {
        val condition = ScriptStep.Condition(
            left = ScriptValue.Num(10.0), operator = ">=", right = ScriptValue.Num(30.0),
            onTrue = listOf(ScriptStep.Notification("T", "T", id = "t1")),
            onFalse = listOf(ScriptStep.Notification("F", "FALSE-BRANCH", id = "f1")),
            id = "c1"
        )
        val script = ScriptDefinition("s", "Условие", steps = listOf(condition))
        val host = FakeHost()
        runTest { ScriptEngine(host).execute(script) }
        assertEquals(listOf("FALSE-BRANCH"), host.notifications)
    }

    @Test
    fun `sequential steps chain matches validator graph`() {
        val script = ScriptDefinition(
            "s", "Последовательность",
            steps = listOf(
                ScriptStep.Log("1", id = "a"),
                ScriptStep.Log("2", id = "b"),
                ScriptStep.Log("3", id = "c")
            )
        )
        val graph = ScriptGraphBuilder.build(script)
        val chain = graph.edges.filter { it.fromPortId == "out" }.sortedBy { it.fromStepId }
        assertEquals(2, chain.size)
        assertEquals("b", chain[0].toStepId)
        assertEquals("c", chain[1].toStepId)
        // Валидатор: нет ошибок на линейном графе
        val errors = ScriptGraphValidator.validate(script)
            .filter { it.severity == Severity.ERROR }
        assertTrue(errors.isEmpty())
    }

    @Test
    fun `both condition branch leaves connect to the next sibling`() {
        val script = ScriptDefinition(
            "s", "Продолжение ветвей",
            steps = listOf(
                ScriptStep.Condition(
                    left = ScriptValue.Num(1.0), operator = "==", right = ScriptValue.Num(1.0),
                    onTrue = listOf(ScriptStep.Log("true", id = "true-tail")),
                    onFalse = listOf(ScriptStep.Log("false", id = "false-tail")),
                    id = "condition"
                ),
                ScriptStep.Log("after", id = "after")
            )
        )

        val graph = ScriptGraphBuilder.build(script)

        assertTrue(graph.edges.contains(GraphEdge("true-tail", "out", "after")))
        assertTrue(graph.edges.contains(GraphEdge("false-tail", "out", "after")))
    }

    @Test
    fun `loop and foreach body leaves return to parent and parent continues`() {
        val script = ScriptDefinition(
            "s", "Циклы",
            steps = listOf(
                ScriptStep.Loop(
                    count = 2,
                    body = listOf(ScriptStep.Log("loop body", id = "loop-tail")),
                    id = "loop"
                ),
                ScriptStep.Log("after loop", id = "after-loop"),
                ScriptStep.Foreach(
                    collectionVariable = "items",
                    itemVariable = "item",
                    body = listOf(ScriptStep.Log("foreach body", id = "foreach-tail")),
                    id = "foreach"
                ),
                ScriptStep.Log("after foreach", id = "after-foreach")
            )
        )

        val graph = ScriptGraphBuilder.build(script)

        assertTrue(graph.edges.contains(GraphEdge("loop-tail", "out", "loop")))
        assertTrue(graph.edges.contains(GraphEdge("loop", "done", "after-loop")))
        assertTrue(graph.edges.contains(GraphEdge("foreach-tail", "out", "foreach")))
        assertTrue(graph.edges.contains(GraphEdge("foreach", "done", "after-foreach")))
    }

    @Test
    fun `manual condition connections preserve selected output port`() {
        val script = ScriptDefinition(
            id = "port-aware",
            name = "Port-aware graph",
            steps = listOf(
                ScriptStep.Condition(
                    left = ScriptValue.Bool(true), operator = "==", right = ScriptValue.Bool(true),
                    onTrue = emptyList(), onFalse = emptyList(), id = "condition"
                ),
                ScriptStep.Log("target", id = "target")
            ),
            connections = mapOf("condition" to listOf("target")),
            connectionPorts = mapOf("condition" to mapOf("false" to listOf("target")))
        )

        val graph = ScriptGraphBuilder.build(script)
        assertTrue(graph.edges.contains(GraphEdge("condition", "false", "target")))
        assertTrue(graph.edges.none { it.fromStepId == "condition" && it.fromPortId == "out" && it.toStepId == "target" })

        val restored = ScriptDefinition.fromJsonSafe(ModelGson.gson, ModelGson.gson.toJson(script))!!
        assertEquals(listOf("target"), restored.connectionPorts["condition"]?.get("false"))
    }

    @Test
    fun `legacy connections without port metadata still load as out edges`() {
        val script = ScriptDefinition(
            id = "legacy-edges",
            name = "Legacy graph",
            steps = listOf(ScriptStep.Log("source", id = "source"), ScriptStep.Log("target", id = "target")),
            connections = mapOf("source" to listOf("target"))
        )
        val graph = ScriptGraphBuilder.build(script)
        assertTrue(graph.edges.contains(GraphEdge("source", "out", "target")))
    }

    @Test
    fun `connection validator rejects a port absent from source step`() {
        val script = ScriptDefinition(
            id = "invalid-port",
            name = "Invalid port",
            steps = listOf(ScriptStep.Log("source", id = "source"), ScriptStep.Log("target", id = "target")),
            connections = mapOf("source" to listOf("target")),
            connectionPorts = mapOf("source" to mapOf("false" to listOf("target")))
        )
        val issues = ScriptGraphValidator.validate(script)
        assertTrue(issues.any { it.stepId == "source" && it.severity == Severity.ERROR && it.message.contains("порт") })
    }
    @Test
    fun `connection validator treats unknown port source as an error`() {
        val script = ScriptDefinition(
            id = "unknown-port-source",
            name = "Unknown port source",
            steps = listOf(ScriptStep.Log("target", id = "target")),
            connectionPorts = mapOf("missing-source" to mapOf("out" to listOf("target")))
        )

        val issues = ScriptGraphValidator.validate(script)

        assertTrue(issues.any {
            it.stepId == "missing-source" &&
                it.severity == Severity.ERROR &&
                it.message.contains("неизвестного шага")
        })
    }

    @Test
    fun `graph visualization does not show implicit successor when leaf has manual edges`() {
        val script = ScriptDefinition(
            id = "manual-visual-parity",
            name = "Manual graph visual parity",
            steps = listOf(
                ScriptStep.Log("A", id = "a"),
                ScriptStep.Log("B", id = "b"),
                ScriptStep.Log("C", id = "c")
            ),
            connections = mapOf("a" to listOf("c"))
        )

        val graph = ScriptGraphBuilder.build(script)

        assertTrue(graph.edges.contains(GraphEdge("a", "out", "c")))
        assertTrue(graph.edges.none { it.fromStepId == "a" && it.toStepId == "b" })
        assertTrue(graph.edges.contains(GraphEdge("b", "out", "c")))
    }

    @Test
    fun `manual leaf graph follows explicit edges instead of list order`() = runTest {
        val script = ScriptDefinition(
            id = "manual-leaf-graph",
            name = "Manual leaf graph",
            steps = listOf(
                ScriptStep.Notification("A", "A", id = "a"),
                ScriptStep.Notification("B", "B-MUST-NOT-RUN", id = "b"),
                ScriptStep.Notification("C", "C", id = "c")
            ),
            connections = mapOf("a" to listOf("c"))
        )

        val host = FakeHost()
        val result = ScriptEngine(host).execute(script)

        assertEquals(ScriptStatus.COMPLETED, result.status)
        assertEquals(listOf("A", "C"), host.notifications)
        assertTrue(result.error == null)
    }

    @Test
    fun `manual graph resume skips completed nodes without replaying side effects`() = runTest {
        val script = ScriptDefinition(
            id = "manual-resume",
            name = "Manual graph resume",
            steps = listOf(
                ScriptStep.Notification("A", "A-MUST-NOT-REPEAT", id = "a"),
                ScriptStep.Notification("B", "B-UNREACHABLE", id = "b"),
                ScriptStep.Notification("C", "C", id = "c")
            ),
            connections = mapOf("a" to listOf("c"))
        )
        val checkpoint = ExecutionCheckpoint(
            scriptId = script.id,
            stepIndex = 0,
            completedStepIds = setOf("a"),
            workflowFingerprint = executionFingerprint(script)
        )
        val host = FakeHost()

        val result = ScriptEngine(host).execute(script, resumeFrom = checkpoint)

        assertEquals(ScriptStatus.COMPLETED, result.status)
        assertEquals(listOf("C"), host.notifications)
    }

    @Test
    fun `manual graph fan out executes every reachable leaf once`() = runTest {
        val script = ScriptDefinition(
            id = "manual-fan-out",
            name = "Manual fan out",
            steps = listOf(
                ScriptStep.Notification("A", "A", id = "a"),
                ScriptStep.Notification("B", "B", id = "b"),
                ScriptStep.Notification("C", "C", id = "c")
            ),
            connections = mapOf("a" to listOf("b", "c"))
        )

        val host = FakeHost()
        val result = ScriptEngine(host).execute(script)

        assertEquals(ScriptStatus.COMPLETED, result.status)
        assertEquals(listOf("A", "B", "C"), host.notifications)
        assertTrue(result.error == null)
    }

    @Test
    fun `oversized manual graph is rejected before host side effects`() = runTest {
        val steps = (0..MAX_STEPS_PER_RUN).map { index ->
            ScriptStep.Notification("N$index", "SHOULD-NOT-RUN", id = "node-$index")
        }
        val script = ScriptDefinition(
            id = "manual-oversized",
            name = "Manual oversized graph",
            steps = steps,
            // Activates manual graph execution while retaining deterministic list-order fallback.
            connections = mapOf("node-0" to listOf("node-1"))
        )

        val host = FakeHost()
        val result = ScriptEngine(host).execute(script)

        assertEquals(ScriptStatus.FAILED, result.status)
        assertTrue(result.error?.contains("лимит", ignoreCase = true) == true)
        assertTrue(host.notifications.isEmpty())
    }

    @Test
    fun `manual graph cycle is rejected before host side effects`() = runTest {
        val script = ScriptDefinition(
            id = "manual-cycle",
            name = "Manual cycle",
            steps = listOf(
                ScriptStep.Notification("A", "SHOULD-NOT-RUN", id = "a"),
                ScriptStep.Notification("B", "SHOULD-NOT-RUN", id = "b")
            ),
            connections = mapOf("a" to listOf("b"), "b" to listOf("a"))
        )

        val host = FakeHost()
        val result = ScriptEngine(host).execute(script)

        assertEquals(ScriptStatus.FAILED, result.status)
        assertTrue(result.error?.contains("цикл", ignoreCase = true) == true)
        assertTrue(host.notifications.isEmpty())
    }

    @Test
    fun `manual graph rejects invalid leaf output port before side effects`() = runTest {
        val script = ScriptDefinition(
            id = "manual-invalid-leaf-port",
            name = "Manual invalid leaf port",
            steps = listOf(
                ScriptStep.Log("source", id = "source"),
                ScriptStep.Notification("target", "SHOULD-NOT-RUN", id = "target")
            ),
            connectionPorts = mapOf("source" to mapOf("false" to listOf("target")))
        )

        val host = FakeHost()
        val result = ScriptEngine(host).execute(script)

        assertEquals(ScriptStatus.FAILED, result.status)
        assertTrue(result.error?.contains("порт", ignoreCase = true) == true)
        assertTrue(host.notifications.isEmpty())
    }

    @Test
    fun `manual graph with structured control fails before side effects`() = runTest {
        val script = ScriptDefinition(
            id = "manual-structured-graph",
            name = "Manual structured graph",
            steps = listOf(
                ScriptStep.Condition(
                    left = ScriptValue.Bool(true), operator = "==", right = ScriptValue.Bool(true),
                    onTrue = listOf(ScriptStep.Notification("T", "SHOULD-NOT-RUN", id = "t")),
                    onFalse = emptyList(), id = "condition"
                ),
                ScriptStep.Notification("N", "SHOULD-NOT-RUN", id = "next")
            ),
            connectionPorts = mapOf("condition" to mapOf("true" to listOf("next")))
        )

        val host = FakeHost()
        val result = ScriptEngine(host).execute(script)

        assertEquals(ScriptStatus.FAILED, result.status)
        assertEquals("UNSUPPORTED_STRUCTURED_GRAPH", result.error)
        assertTrue(host.notifications.isEmpty())
    }

    @Test
    fun `validator rejects manual graph with structured control before runtime`() {
        val script = ScriptDefinition(
            id = "manual-structured-validation",
            name = "Manual structured validation",
            steps = listOf(
                ScriptStep.Condition(
                    left = ScriptValue.Bool(true), operator = "==", right = ScriptValue.Bool(true),
                    onTrue = listOf(ScriptStep.Log("nested", id = "nested")),
                    onFalse = emptyList(), id = "condition"
                ),
                ScriptStep.Log("next", id = "next")
            ),
            connectionPorts = mapOf("condition" to mapOf("true" to listOf("next")))
        )

        val issues = ScriptGraphValidator.validate(script)

        assertTrue(issues.any {
            it.severity == Severity.ERROR &&
                it.stepId == "condition" &&
                it.message.contains("плоского графа")
        })
    }

    @Test
    fun `validator rejects manual edges that target nested steps`() {
        val script = ScriptDefinition(
            id = "manual-nested-target",
            name = "Manual nested target",
            steps = listOf(
                ScriptStep.Condition(
                    left = ScriptValue.Bool(true), operator = "==", right = ScriptValue.Bool(true),
                    onTrue = listOf(ScriptStep.Log("nested", id = "nested")),
                    onFalse = emptyList(), id = "condition"
                ),
                ScriptStep.Log("next", id = "next")
            ),
            connections = mapOf("next" to listOf("nested"))
        )

        val issues = ScriptGraphValidator.validate(script)

        assertTrue(issues.any {
            it.severity == Severity.ERROR &&
                it.message.contains("вложенные шаги")
        })
    }

    @Test
    fun `saved layout survives json round trip of graph script`() {
        val script = ScriptDefinition(
            "s", "С графом",
            steps = listOf(ScriptStep.Log("1", id = "a")),
            layout = mapOf("a" to NodePosition(40f, 80f, 200f, 80f))
        )
        val json = ModelGson.gson.toJson(script)
        val back = ScriptDefinition.fromJsonSafe(ModelGson.gson, json)!!
        assertEquals(40f, back.layout?.get("a")?.x)
        assertEquals(80f, back.layout?.get("a")?.y)
    }

    @Test
    fun `resume validation handles deeply nested imported workflows without stack overflow`() = runTest {
        var nested: ScriptStep = ScriptStep.Log("deep leaf", id = "deep-leaf")
        repeat(5_000) { depth ->
            nested = ScriptStep.Condition(
                left = ScriptValue.Bool(true),
                operator = "==",
                right = ScriptValue.Bool(true),
                onTrue = listOf(nested),
                onFalse = emptyList(),
                id = "condition-$depth"
            )
        }
        val script = ScriptDefinition(
            id = "deep-resume",
            name = "Deep imported workflow",
            steps = listOf(nested)
        )

        val result = ScriptEngine(FakeHost()).execute(
            script,
            ExecutionCheckpoint(
                scriptId = script.id,
                stepIndex = 0,
                completedStepIds = setOf("unknown-completed-step")
            )
        )

        assertEquals(ScriptStatus.FAILED, result.status)
        assertEquals("INVALID_RESUME_CHECKPOINT", result.error)
    }
}