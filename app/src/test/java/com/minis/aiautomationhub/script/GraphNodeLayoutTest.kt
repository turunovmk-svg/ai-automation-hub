package com.minis.aiautomationhub.script

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GraphNodeLayoutTest {
    @Test
    fun `saved positions are retained and stale positions are omitted`() {
        val step = ScriptStep.Notification("title", "body", id = "root")
        val saved = mapOf(
            "root" to NodePosition(410f, 275f),
            "deleted" to NodePosition(900f, 900f)
        )

        val layout = buildGraphNodeLayout(listOf(step), saved)

        assertEquals(NodePosition(410f, 275f), layout["root"])
        assertFalse(layout.containsKey("deleted"))
    }

    @Test
    fun `missing nested positions are generated for every supported container`() {
        val conditionChild = ScriptStep.Notification("true", "child", id = "condition-child")
        val confirmChild = ScriptStep.Notification("confirm", "child", id = "confirm-child")
        val cancelChild = ScriptStep.Notification("cancel", "child", id = "cancel-child")
        val loopChild = ScriptStep.Notification("loop", "child", id = "loop-child")
        val foreachChild = ScriptStep.Notification("foreach", "child", id = "foreach-child")
        val steps = listOf(
            ScriptStep.Condition(
                ScriptValue.Bool(true), "==", ScriptValue.Bool(true),
                onTrue = listOf(conditionChild), onFalse = emptyList(), id = "condition"
            ),
            ScriptStep.UserConfirmation(
                "confirm?", listOf(confirmChild), listOf(cancelChild), id = "confirmation"
            ),
            ScriptStep.Loop(1, listOf(loopChild), id = "loop"),
            ScriptStep.Foreach("items", "item", listOf(foreachChild), id = "foreach")
        )

        val layout = buildGraphNodeLayout(steps, savedLayout = null)

        listOf(
            "condition", "condition-child", "confirmation", "confirm-child", "cancel-child",
            "loop", "loop-child", "foreach", "foreach-child"
        ).forEach { assertTrue("Missing layout for $it", layout.containsKey(it)) }
        assertEquals(NodePosition(260f, 90f), layout["condition-child"])
        assertEquals(NodePosition(24f, 250f), layout["cancel-child"])
        assertEquals(NodePosition(260f, 410f), layout["loop-child"])
        assertEquals(NodePosition(260f, 570f), layout["foreach-child"])
    }

    @Test
    fun `generated nested positions follow a saved parent position`() {
        val leaf = ScriptStep.Notification("leaf", "body", id = "leaf")
        val child = ScriptStep.Loop(count = 1, body = listOf(leaf), id = "child")
        val root = ScriptStep.Condition(
            ScriptValue.Bool(true), "==", ScriptValue.Bool(true),
            onTrue = listOf(child), onFalse = emptyList(), id = "root"
        )

        val layout = buildGraphNodeLayout(
            listOf(root),
            savedLayout = mapOf("root" to NodePosition(500f, 400f))
        )

        assertEquals(NodePosition(500f, 400f), layout["root"])
        assertEquals(NodePosition(736f, 490f), layout["child"])
        assertEquals(NodePosition(972f, 580f), layout["leaf"])
    }

    @Test
    fun `deeply nested graph layout does not use recursive stack growth`() {
        var nested: ScriptStep = ScriptStep.Notification("deep", "leaf", id = "deep-leaf")
        repeat(2_500) { index ->
            nested = ScriptStep.Loop(count = 1, body = listOf(nested), id = "layout-loop-$index")
        }

        val layout = buildGraphNodeLayout(listOf(nested), savedLayout = null)

        assertEquals(2_501, layout.size)
        assertTrue(layout.containsKey("deep-leaf"))
        assertTrue(layout.containsKey("layout-loop-2499"))
    }

    @Test
    fun `non finite saved positions fall back to generated positions without poisoning children`() {
        val child = ScriptStep.Notification("child", "body", id = "child")
        val root = ScriptStep.Loop(count = 1, body = listOf(child), id = "root")

        val layout = buildGraphNodeLayout(
            listOf(root),
            mapOf(
                "root" to NodePosition(Float.NaN, Float.POSITIVE_INFINITY),
                "child" to NodePosition(777f, Float.NaN)
            )
        )

        assertEquals(NodePosition(24f, 0f), layout["root"])
        assertEquals(NodePosition(260f, 90f), layout["child"])
        assertTrue(layout.values.all { it.x.isFinite() && it.y.isFinite() })
    }

    @Test
    fun `saved layout overrides generated position for nested steps`() {
        val child = ScriptStep.Notification("child", "body", id = "child")
        val root = ScriptStep.Condition(
            ScriptValue.Bool(true), "==", ScriptValue.Bool(true),
            onTrue = listOf(child), onFalse = emptyList(), id = "root"
        )

        val layout = buildGraphNodeLayout(
            listOf(root),
            mapOf("child" to NodePosition(777f, 333f))
        )

        assertEquals(NodePosition(777f, 333f), layout["child"])
    }
}
