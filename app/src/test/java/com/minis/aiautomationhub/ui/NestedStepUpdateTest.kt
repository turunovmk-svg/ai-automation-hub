package com.minis.aiautomationhub.ui

import com.minis.aiautomationhub.script.ScriptDefinition
import com.minis.aiautomationhub.script.ScriptStep
import com.minis.aiautomationhub.script.ScriptValue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NestedStepUpdateTest {
    @Test
    fun `removes nested step without dropping siblings and returns descendant ids`() {
        val target = ScriptStep.Log("remove", id = "target")
        val sibling = ScriptStep.Log("keep", id = "sibling")
        val nested = ScriptStep.Loop(2, listOf(target, sibling), id = "loop")
        val condition = ScriptStep.Condition(
            left = ScriptValue.Num(1.0), operator = "==", right = ScriptValue.Num(1.0),
            onTrue = listOf(nested), onFalse = listOf(ScriptStep.Log("other", id = "false")),
            id = "condition"
        )

        val removed = removeStepRecursively(listOf(condition), "target").single() as ScriptStep.Condition
        val loop = removed.onTrue.single() as ScriptStep.Loop
        assertEquals(listOf("sibling"), loop.body.map { it.id })
        assertEquals(listOf("false"), removed.onFalse.map { it.id })
        assertEquals(setOf("loop", "target", "sibling"), collectStepIdsRecursively(nested))
    }

    @Test
    fun `script version advancement avoids integer overflow`() {
        assertEquals(6, nextScriptVersion(5, 5))
        assertEquals(9, nextScriptVersion(5, 9))
        assertTrue(nextScriptVersion(Int.MAX_VALUE, Int.MAX_VALUE) == null)
    }

    @Test
    fun `updates a step nested in condition branch without dropping sibling branch`() {
        val nested = ScriptStep.Log("before", id = "nested")
        val sibling = ScriptStep.Log("false", id = "false")
        val condition = ScriptStep.Condition(
            left = ScriptValue.Num(1.0), operator = "==", right = ScriptValue.Num(1.0),
            onTrue = listOf(nested), onFalse = listOf(sibling), id = "condition"
        )

        val updated = replaceStepRecursively(listOf(condition), nested.copy(message = "after")).single() as ScriptStep.Condition
        assertEquals("after", (updated.onTrue.single() as ScriptStep.Log).message)
        assertEquals("false", (updated.onFalse.single() as ScriptStep.Log).message)
    }

    @Test
    fun `updates steps nested in loop and confirmation bodies`() {
        val target = ScriptStep.Log("before", id = "target")
        val script = ScriptDefinition(
            id = "script", name = "nested",
            steps = listOf(
                ScriptStep.Loop(1, listOf(target), id = "loop"),
                ScriptStep.UserConfirmation(
                    "Continue?",
                    listOf(ScriptStep.Log("other", id = "other")),
                    listOf(target.copy(message = "cancel-copy", id = "cancel")),
                    id = "confirm"
                )
            )
        )
        val result = replaceStepRecursively(script.steps, target.copy(message = "after"))
        val loop = result[0] as ScriptStep.Loop
        assertEquals("after", (loop.body.single() as ScriptStep.Log).message)
        val confirmation = result[1] as ScriptStep.UserConfirmation
        assertTrue(confirmation.onConfirm.isNotEmpty())
        assertEquals("cancel-copy", (confirmation.onCancel.single() as ScriptStep.Log).message)
    }
}
