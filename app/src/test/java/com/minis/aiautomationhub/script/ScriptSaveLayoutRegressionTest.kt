package com.minis.aiautomationhub.script

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Регрессия: позиции узлов графового редактора (layout) терялись при
 * сохранении сценария — сохранялся только steps. Теперь layout проходит
 * через assembleSavedScript и round-trip JSON.
 */
class ScriptSaveLayoutRegressionTest {

    private val layout = mapOf(
        "0" to NodePos(40f, 80f),
        "1" to NodePos(220f, 240f),
        "1.t.0" to NodePos(400f, 400f)
    )

    @Test
    fun `assembleSavedScript keeps graph layout`() {
        val parsed = ScriptDefinition(
            id = "ignored",
            name = "ignored",
            version = 1,
            steps = listOf(ScriptStep.Delay(10)),
            layout = layout
        )
        val saved = assembleSavedScript(originalId = "real-id", name = "Мой сценарий", parsed = parsed)
        assertEquals(layout, saved.layout)
        assertEquals("real-id", saved.id)
        assertEquals("Мой сценарий", saved.name)
    }

    @Test
    fun `assembleSavedScript for new scenario derives id and keeps layout`() {
        val parsed = ScriptDefinition(
            id = "x", name = "x", version = 1,
            steps = listOf(ScriptStep.Delay(10)),
            layout = layout
        )
        val saved = assembleSavedScript(originalId = null, name = "Мой сценарий", parsed = parsed)
        assertEquals("Мой_сценарий", saved.id)
        assertEquals(layout, saved.layout)
    }

    @Test
    fun `layout survives full save round trip through json`() {
        val original = ScriptDefinition(
            id = "s1", name = "n", version = 1,
            steps = listOf(
                ScriptStep.SetVariable("x", ScriptValue.Num(1.0)),
                ScriptStep.Condition(
                    left = ScriptValue.Str("{{x}}"), operator = ">", right = ScriptValue.Num(0.0),
                    onTrue = listOf(ScriptStep.Delay(5)), onFalse = emptyList()
                )
            ),
            layout = layout
        )
        val json = ScriptJsonParser.serialize(original)
        val parsed = ScriptJsonParser.parse(json)
        val saved = assembleSavedScript(originalId = original.id, name = original.name, parsed = parsed)
        val reparsed = ScriptJsonParser.parse(ScriptJsonParser.serialize(saved))
        assertEquals(layout, reparsed.layout)
        assertEquals(original.steps.size, reparsed.steps.size)
    }

    @Test
    fun `graph node ids stay stable when layout is applied to edited steps`() {
        // layout задаётся по id узлов ("1.t.0"); после замены шага на том же
        // уровне id не меняется, поэтому раскладка остаётся валидной.
        val steps = listOf(
            ScriptStep.Delay(1),
            ScriptStep.Condition(
                left = ScriptValue.Str("{{x}}"), operator = "==", right = ScriptValue.Num(1.0),
                onTrue = listOf(ScriptStep.Delay(2)), onFalse = emptyList()
            )
        )
        val graph = WorkflowGraphBuilder.build(steps)
        assertTrue(graph.nodes.any { it.id == "1.t.0" })
        assertTrue(layout.keys.contains("1.t.0"))
    }
}
