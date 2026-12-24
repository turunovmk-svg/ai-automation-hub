package com.minis.aiautomationhub.ui

import com.minis.aiautomationhub.script.ScriptDefinition
import com.minis.aiautomationhub.script.ScriptStep
import com.minis.aiautomationhub.script.ScriptValue
import org.junit.Assert.assertEquals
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
    fun `finds nested steps in all supported containers`() {
        val trueChild = ScriptStep.Log("true", id = "true-child")
        val falseChild = ScriptStep.Log("false", id = "false-child")
        val confirmChild = ScriptStep.Log("confirm", id = "confirm-child")
        val loopChild = ScriptStep.Log("loop", id = "loop-child")
        val foreachChild = ScriptStep.Log("foreach", id = "foreach-child")
        val steps = listOf(
            ScriptStep.Condition(
                left = ScriptValue.Num(1.0), operator = "==", right = ScriptValue.Num(1.0),
                onTrue = listOf(trueChild), onFalse = listOf(falseChild), id = "condition"
            ),
            ScriptStep.UserConfirmation(
                prompt = "Continue?", onConfirm = listOf(confirmChild),
                onCancel = emptyList(), id = "confirmation"
            ),
            ScriptStep.Loop(count = 1, body = listOf(loopChild), id = "loop"),
            ScriptStep.Foreach(
                collectionVariable = "items", itemVariable = "item",
                body = listOf(foreachChild), id = "foreach"
            )
        )

        assertEquals(trueChild, findStepRecursively(steps, "true-child"))
        assertEquals(falseChild, findStepRecursively(steps, "false-child"))
        assertEquals(confirmChild, findStepRecursively(steps, "confirm-child"))
        assertEquals(loopChild, findStepRecursively(steps, "loop-child"))
        assertEquals(foreachChild, findStepRecursively(steps, "foreach-child"))
        assertEquals(null, findStepRecursively(steps, "missing"))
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

    @Test
    fun `removes nested steps from every branch while preserving siblings`() {
        val target = ScriptStep.Log("remove me", id = "target")
        val trueSibling = ScriptStep.Log("keep true", id = "true-sibling")
        val falseSibling = ScriptStep.Log("keep false", id = "false-sibling")
        val loopSibling = ScriptStep.Log("keep loop", id = "loop-sibling")
        val confirmSibling = ScriptStep.Log("keep confirm", id = "confirm-sibling")
        val cancelSibling = ScriptStep.Log("keep cancel", id = "cancel-sibling")
        val steps = listOf(
            ScriptStep.Condition(
                left = ScriptValue.Num(1.0), operator = "==", right = ScriptValue.Num(1.0),
                onTrue = listOf(target, trueSibling),
                onFalse = listOf(falseSibling),
                id = "condition"
            ),
            ScriptStep.Loop(count = 2, body = listOf(
                ScriptStep.Log("nested target", id = "loop-target"),
                loopSibling
            ), id = "loop"),
            ScriptStep.UserConfirmation(
                prompt = "Continue?",
                onConfirm = listOf(ScriptStep.Log("confirm target", id = "confirm-target"), confirmSibling),
                onCancel = listOf(ScriptStep.Log("cancel target", id = "cancel-target"), cancelSibling),
                id = "confirmation"
            )
        )

        val removedConditionTarget = removeStepRecursively(steps, "target")
        val condition = removedConditionTarget[0] as ScriptStep.Condition
        assertEquals(listOf("true-sibling"), condition.onTrue.map { it.id })
        assertEquals(listOf("false-sibling"), condition.onFalse.map { it.id })

        val removedLoopTarget = removeStepRecursively(removedConditionTarget, "loop-target")
        val loop = removedLoopTarget[1] as ScriptStep.Loop
        assertEquals(listOf("loop-sibling"), loop.body.map { it.id })

        val removedBranchTargets = removeStepRecursively(
            removeStepRecursively(removedLoopTarget, "confirm-target"),
            "cancel-target"
        )
        val confirmation = removedBranchTargets[2] as ScriptStep.UserConfirmation
        assertEquals(listOf("confirm-sibling"), confirmation.onConfirm.map { it.id })
        assertEquals(listOf("cancel-sibling"), confirmation.onCancel.map { it.id })
        assertTrue("target" !in collectStepIdsRecursively(removedBranchTargets))
        assertTrue("loop-target" !in collectStepIdsRecursively(removedBranchTargets))
        assertTrue("confirm-target" !in collectStepIdsRecursively(removedBranchTargets))
        assertTrue("cancel-target" !in collectStepIdsRecursively(removedBranchTargets))
    }

    @Test
    fun `recursive removal leaves the tree unchanged for an unknown id`() {
        val steps = listOf(
            ScriptStep.Condition(
                left = ScriptValue.Num(1.0), operator = "==", right = ScriptValue.Num(1.0),
                onTrue = listOf(ScriptStep.Log("keep", id = "keep")),
                onFalse = emptyList(),
                id = "condition"
            )
        )
        assertEquals(steps, removeStepRecursively(steps, "missing"))
    }
}
