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
    fun `condition branch exits reconnect to next top-level step`() {
        val condition = ScriptStep.Condition(
            left = ScriptValue.Num(1.0), operator = "==", right = ScriptValue.Num(1.0),
            onTrue = listOf(ScriptStep.Log("inside true", id = "true-child")),
            onFalse = emptyList(),
            id = "condition"
        )
        val script = ScriptDefinition(
            "s", "Продолжение после условия",
            steps = listOf(condition, ScriptStep.Log("after", id = "after"))
        )

        val graph = ScriptGraphBuilder.build(script)
        assertTrue(graph.edges.any { it.fromStepId == "true-child" && it.toStepId == "after" })
        assertTrue(graph.edges.any { it.fromStepId == "condition" && it.fromPortId == "false" && it.toStepId == "after" })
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
    fun `wire reorder changes executable top-level order`() {
        val script = ScriptDefinition(
            "s", "Переупорядочивание",
            steps = listOf(
                ScriptStep.Notification("A", "a", id = "a"),
                ScriptStep.Notification("B", "b", id = "b"),
                ScriptStep.Notification("C", "c", id = "c")
            )
        )

        val reordered = reorderTopLevelStepAfter(script, "a", "c")!!

        assertEquals(listOf("a", "c", "b"), reordered.steps.map { it.id })
        val graph = ScriptGraphBuilder.build(reordered)
        assertTrue(graph.edges.any { it.fromStepId == "a" && it.toStepId == "c" })
        assertTrue(graph.edges.any { it.fromStepId == "c" && it.toStepId == "b" })

        val host = FakeHost()
        runTest { ScriptEngine(host).execute(reordered) }
        assertEquals(listOf("a", "c", "b"), host.notifications)
    }

    @Test
    fun `wire reorder rejects condition branch and non top-level nodes`() {
        val condition = ScriptStep.Condition(
            left = ScriptValue.Num(1.0), operator = "==", right = ScriptValue.Num(1.0),
            onTrue = listOf(ScriptStep.Log("nested", id = "nested")),
            onFalse = emptyList(),
            id = "condition"
        )
        val script = ScriptDefinition(
            "s", "Условие",
            steps = listOf(condition, ScriptStep.Log("tail", id = "tail"))
        )

        assertEquals(null, reorderTopLevelStepAfter(script, "condition", "tail"))
        assertEquals(null, reorderTopLevelStepAfter(script, "tail", "nested"))
        assertEquals(null, reorderTopLevelStepAfter(script, "tail", "tail"))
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
}