package com.minis.aiautomationhub.script

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Тесты модели графового редактора: layout в JSON (обратная совместимость),
 * история undo/redo, listener выполняемых шагов.
 */
class GraphEditorModelTest {

    @Test
    fun `layout survives json round trip`() {
        val script = ScriptDefinition(
            id = "s", name = "n", version = 1,
            steps = listOf(ScriptStep.Delay(100)),
            layout = mapOf("0" to NodePos(40f, 40f), "0.b.1" to NodePos(120f, 200f))
        )
        val json = ScriptJsonParser.serialize(script)
        val parsed = ScriptJsonParser.parse(json)
        assertEquals(script.layout, parsed.layout)
    }

    @Test
    fun `old json without layout parses with empty layout (backward compatible)`() {
        val oldJson = """{"id":"s","name":"n","version":1,"steps":[{"type":"delay","ms":5}]}"""
        val parsed = ScriptJsonParser.parse(oldJson)
        assertTrue(parsed.layout.isEmpty())
        // и сериализуется обратно без layout
        assertTrue(!ScriptJsonParser.serialize(parsed).contains("layout"))
    }

    @Test
    fun `edit history undo and redo`() {
        val h = EditHistory(listOf("a"))
        h.push(listOf("a", "b"))
        h.push(listOf("a", "b", "c"))
        assertEquals(listOf("a", "b", "c"), h.current)
        assertTrue(h.canUndo)
        assertEquals(listOf("a", "b"), h.undo())
        assertEquals(listOf("a", "b", "c"), h.redo())
        h.undo()
        h.push(listOf("x")) // новая ветка сбрасывает redo
        assertTrue(!h.canRedo)
        assertEquals(listOf("x"), h.current)
        h.undo()
        h.undo()
        assertNull(h.undo()) // дно истории
    }

    @Test
    fun `engine step listener fires for each executed step`() {
        val events = mutableListOf<Pair<Int, String>>()
        val engine = ScriptEngine(stepExecutor = StepExecutor(ExecutionContext()))
        engine.stepListener = { idx, step -> events.add(idx to step::class.simpleName!!) }
        val script = ScriptDefinition(
            id = "s", name = "n", version = 1,
            steps = listOf(
                ScriptStep.SetVariable("x", ScriptValue.Num(1.0)),
                ScriptStep.Condition(
                    left = ScriptValue.Str("{{x}}"), operator = "==", right = ScriptValue.Num(1.0),
                    onTrue = listOf(ScriptStep.Delay(1)),
                    onFalse = emptyList()
                ),
                ScriptStep.Notification("t", "m")
            )
        )
        val result = engine.runSync(script)
        assertEquals(ScriptStatus.COMPLETED, result.status)
        // top-level: 0 (set), 1 (condition), 2 (notification) + ветка: 0 (delay)
        assertTrue(events.any { it.first == 0 && it.second == "SetVariable" })
        assertTrue(events.any { it.first == 1 && it.second == "Condition" })
        assertTrue(events.any { it.first == 2 && it.second == "Notification" })
        assertTrue(events.any { it.second == "Delay" }) // из ветки onTrue
    }
}
