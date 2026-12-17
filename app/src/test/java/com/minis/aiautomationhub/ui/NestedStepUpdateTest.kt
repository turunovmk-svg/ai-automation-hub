package com.minis.aiautomationhub.ui

import com.minis.aiautomationhub.script.ScriptDefinition
import com.minis.aiautomationhub.script.ScriptStep
import com.minis.aiautomationhub.script.ScriptValue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NestedStepUpdateTest {
    @Test
    fun `script version advancement avoids integer overflow`() {
        assertEquals(6, nextScriptVersion(5, 5))
        assertEquals(9, nextScriptVersion(5, 9))
        assertTrue(nextScriptVersion(Int.MAX_VALUE, Int.MAX_VALUE) == null)
    }

    @Test
    fun `finds nested steps for graph editor selection`() {
        val nested = ScriptStep.Log("inside", id = "nested")
        val scriptSteps = listOf(
            ScriptStep.Condition(
                left = ScriptValue.Num(1.0), operator = "==", right = ScriptValue.Num(1.0),
                onTrue = listOf(nested), onFalse = emptyList(), id = "condition"
            ),
            ScriptStep.Loop(1, listOf(ScriptStep.Log("loop", id = "loop-child")), id = "loop")
        )

        assertEquals(nested, findStepRecursively(scriptSteps, "nested"))
        assertEquals("loop", (findStepRecursively(scriptSteps, "loop-child") as ScriptStep.Log).message)
        assertNull(findStepRecursively(scriptSteps, "missing"))
    }

    @Test
    fun `collects all descendant IDs before deleting a parent step`() {
        val condition = ScriptStep.Condition(
            left = ScriptValue.Num(1.0), operator = "==", right = ScriptValue.Num(1.0),
            onTrue = listOf(ScriptStep.Log("true", id = "true-child")),
            onFalse = listOf(ScriptStep.Loop(1, listOf(ScriptStep.Log("nested", id = "deep-child")), id = "false-loop")),
            id = "parent"
        )

        assertEquals(
            setOf("parent", "true-child", "false-loop", "deep-child"),
            collectStepIdsRecursively(listOf(condition), "parent")
        )
        assertTrue(collectStepIdsRecursively(listOf(condition), "missing").isEmpty())
    }

    @Test
    fun `deletes a nested step without deleting sibling branch steps`() {
        val target = ScriptStep.Log("remove", id = "remove")
        val sibling = ScriptStep.Log("keep", id = "keep")
        val condition = ScriptStep.Condition(
            left = ScriptValue.Num(1.0), operator = "==", right = ScriptValue.Num(1.0),
            onTrue = listOf(target, sibling), onFalse = listOf(ScriptStep.Log("false", id = "false")),
            id = "condition"
        )

        val result = deleteStepRecursively(listOf(condition), "remove")
        val updated = result.single() as ScriptStep.Condition
        assertEquals(listOf(sibling), updated.onTrue)
        assertEquals("false", (updated.onFalse.single() as ScriptStep.Log).message)
        assertEquals(listOf(condition), deleteStepRecursively(listOf(condition), "missing"))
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
