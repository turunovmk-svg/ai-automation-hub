package com.minis.aiautomationhub.script

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ShiftStepEditorTest {

    @Test
    fun `replaces only selected nested step and increments version`() {
        val target = ScriptStep.Log("old prompt", id = "target")
        val untouched = ScriptStep.Notification("title", "body", id = "untouched")
        val nested = ScriptStep.Condition(
            left = ScriptValue.Bool(true),
            operator = "==",
            right = ScriptValue.Bool(true),
            onTrue = listOf(target),
            onFalse = listOf(untouched),
            id = "condition"
        )
        val script = ScriptDefinition(id = "workflow", name = "Test", version = 4, steps = listOf(nested))
        val result = ShiftStepEditor.apply(
            current = script,
            expectedScriptId = script.id,
            expectedVersion = script.version,
            expectedFingerprint = workflowFingerprint(script),
            targetStepId = "target",
            replacement = ScriptStep.Log("new prompt", id = "target")
        )

        assertTrue(result is ShiftStepEditor.Result.Applied)
        val updated = (result as ShiftStepEditor.Result.Applied).script
        assertEquals(5, updated.version)
        val updatedCondition = updated.steps.single() as ScriptStep.Condition
        assertEquals("new prompt", (updatedCondition.onTrue.single() as ScriptStep.Log).message)
        assertEquals(untouched, updatedCondition.onFalse.single())
        assertEquals("old prompt", (nested.onTrue.single() as ScriptStep.Log).message)
    }

    @Test
    fun `rejects stale workflow fingerprint`() {
        val script = ScriptDefinition(
            id = "workflow", name = "Test",
            steps = listOf(ScriptStep.Log("edited after scheduling", id = "target"))
        )
        val result = ShiftStepEditor.apply(
            script, script.id, script.version, "0".repeat(64), "target",
            ScriptStep.Log("new", id = "target")
        )
        assertEquals(
            ShiftStepEditor.Failure.WORKFLOW_CHANGED,
            (result as ShiftStepEditor.Result.Conflict).reason
        )
    }

    @Test
    fun `rejects changed version before applying`() {
        val script = ScriptDefinition(
            id = "workflow", name = "Test", version = 3,
            steps = listOf(ScriptStep.Log("old", id = "target"))
        )
        val result = ShiftStepEditor.apply(
            script, script.id, 2, workflowFingerprint(script), "target",
            ScriptStep.Log("new", id = "target")
        )
        assertEquals(
            ShiftStepEditor.Failure.SCRIPT_VERSION_CHANGED,
            (result as ShiftStepEditor.Result.Conflict).reason
        )
    }

    @Test
    fun `rejects duplicate stable IDs rather than changing multiple steps`() {
        val script = ScriptDefinition(
            id = "workflow", name = "Test",
            steps = listOf(
                ScriptStep.Log("one", id = "duplicate"),
                ScriptStep.Condition(
                    left = ScriptValue.Bool(true), operator = "==", right = ScriptValue.Bool(true),
                    onTrue = listOf(ScriptStep.Log("two", id = "duplicate")), onFalse = emptyList(),
                    id = "condition"
                )
            )
        )
        val result = ShiftStepEditor.apply(
            script, script.id, script.version, workflowFingerprint(script), "duplicate",
            ScriptStep.Log("replacement", id = "duplicate")
        )
        assertEquals(
            ShiftStepEditor.Failure.TARGET_AMBIGUOUS,
            (result as ShiftStepEditor.Result.Conflict).reason
        )
    }

    @Test
    fun `rejects changing step type or stable ID`() {
        val script = ScriptDefinition(
            id = "workflow", name = "Test",
            steps = listOf(ScriptStep.Log("old", id = "target"))
        )
        val wrongType = ShiftStepEditor.apply(
            script, script.id, script.version, workflowFingerprint(script), "target",
            ScriptStep.Delay(100, id = "target")
        )
        assertEquals(
            ShiftStepEditor.Failure.STEP_TYPE_CHANGED,
            (wrongType as ShiftStepEditor.Result.Conflict).reason
        )

        val wrongId = ShiftStepEditor.apply(
            script, script.id, script.version, workflowFingerprint(script), "target",
            ScriptStep.Log("new", id = "another")
        )
        assertEquals(
            ShiftStepEditor.Failure.REPLACEMENT_ID_MISMATCH,
            (wrongId as ShiftStepEditor.Result.Conflict).reason
        )
    }
}
