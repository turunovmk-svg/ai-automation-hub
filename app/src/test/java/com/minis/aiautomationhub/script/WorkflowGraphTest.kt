package com.minis.aiautomationhub.script

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Тесты канонической модели графа: построение из дерева шагов и валидация.
 */
class WorkflowGraphTest {

    @Test
    fun `linear steps become chain of nodes and edges`() {
        val script = ScriptDefinition(
            id = "s", name = "n", version = 1,
            steps = listOf(
                ScriptStep.SetVariable("x", ScriptValue.Num(1.0)),
                ScriptStep.Delay(100),
                ScriptStep.Notification("t", "m")
            )
        )
        val graph = WorkflowGraphBuilder.build(script.steps)
        assertEquals(3, graph.nodes.size)
        assertEquals(2, graph.edges.size)
        assertEquals("0", graph.edges[0].from)
        assertEquals("1", graph.edges[0].to)
        assertEquals("1", graph.edges[1].from)
        assertEquals("2", graph.edges[1].to)
        assertTrue(WorkflowGraphBuilder.validate(script).isEmpty())
    }

    @Test
    fun `condition produces labeled branch edges`() {
        val script = ScriptDefinition(
            id = "s", name = "n", version = 1,
            steps = listOf(
                ScriptStep.Condition(
                    left = ScriptValue.Str("{{x}}"), operator = ">", right = ScriptValue.Num(0.0),
                    onTrue = listOf(ScriptStep.Notification("y", "1")),
                    onFalse = listOf(ScriptStep.Notification("n", "0"))
                )
            )
        )
        val graph = WorkflowGraphBuilder.build(script.steps)
        // узлы: условие + 2 ветки
        assertEquals(3, graph.nodes.size)
        val trueEdge = graph.edges.first { it.label == "да" }
        val falseEdge = graph.edges.first { it.label == "нет" }
        assertEquals("0", trueEdge.from)
        assertEquals("0.t.0", trueEdge.to)
        assertEquals("0", falseEdge.from)
        assertEquals("0.f.0", falseEdge.to)
        assertTrue(WorkflowGraphBuilder.validate(script).isEmpty())
    }

    @Test
    fun `loop body becomes child nodes`() {
        val script = ScriptDefinition(
            id = "s", name = "n", version = 1,
            steps = listOf(ScriptStep.Loop(2, listOf(ScriptStep.Notification("t", "m"))))
        )
        val graph = WorkflowGraphBuilder.build(script.steps)
        assertEquals(2, graph.nodes.size)
        assertEquals(1, graph.nodes[1].depth)
        assertTrue(graph.edges.any { it.from == "0" && it.to == "0.b.0" })
    }

    @Test
    fun `validation flags empty script and empty condition branches`() {
        val empty = ScriptDefinition(id = "s", name = "n", version = 1, steps = emptyList())
        assertTrue(WorkflowGraphBuilder.validate(empty).any { it.contains("пуст") })

        val emptyCond = ScriptDefinition(
            id = "s", name = "n", version = 1,
            steps = listOf(
                ScriptStep.Condition(
                    left = ScriptValue.Str("{{x}}"), operator = "==", right = ScriptValue.Num(0.0),
                    onTrue = emptyList(), onFalse = emptyList()
                )
            )
        )
        assertTrue(WorkflowGraphBuilder.validate(emptyCond).any { it.contains("без веток") })
    }

    @Test
    fun `graph round trip via json keeps structure`() {
        val script = ScriptDefinition(
            id = "s", name = "n", version = 1,
            steps = listOf(
                ScriptStep.Condition(
                    left = ScriptValue.Str("{{x}}"), operator = ">=", right = ScriptValue.Num(10.0),
                    onTrue = listOf(ScriptStep.Loop(2, listOf(ScriptStep.Notification("ok", "fine")))),
                    onFalse = emptyList()
                )
            )
        )
        val reloaded = ScriptJsonParser.parse(ScriptJsonParser.serialize(script))
        val g1 = WorkflowGraphBuilder.build(script.steps)
        val g2 = WorkflowGraphBuilder.build(reloaded.steps)
        assertEquals(g1.nodes.size, g2.nodes.size)
        assertEquals(g1.edges.size, g2.edges.size)
        assertEquals(g1.edges.map { it.from to it.to to it.label }, g2.edges.map { it.from to it.to to it.label })
    }
}
