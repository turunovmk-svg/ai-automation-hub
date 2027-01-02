package com.minis.aiautomationhub.ai

import com.minis.aiautomationhub.script.ModelGson
import com.minis.aiautomationhub.script.ScriptDefinition
import com.minis.aiautomationhub.script.ScriptStep
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WorkflowValidatorTermuxTest {
    @Test
    fun acceptsSafeTermuxWorkflowStep() {
        val script = ScriptDefinition(
            id = "termux-ai",
            name = "Check Python",
            steps = listOf(
                ScriptStep.TermuxCommand(
                    executable = "\$PREFIX/bin/python",
                    arguments = listOf("--version"),
                    workingDirectory = "~/project",
                    timeoutMs = 10_000,
                    maxOutputChars = 2_000,
                    label = "Check Python",
                    id = "termux-step"
                )
            )
        )

        val validated = WorkflowValidator.validate(ModelGson.gson.toJson(script), emptySet())

        assertEquals("termux-ai", validated.id)
        assertTrue(validated.steps.single() is ScriptStep.TermuxCommand)
    }

    @Test
    fun rejectsTermuxSecretsAndPathsOutsideAllowedPrefix() {
        val base = ScriptStep.TermuxCommand(
            executable = "\$PREFIX/bin/python",
            arguments = listOf("--version"),
            label = "Check Python",
            id = "termux-step"
        )
        val secret = ScriptDefinition("termux-secret", "Unsafe", steps = listOf(
            base.copy(arguments = listOf("{{secret:API_TOKEN}}"))
        ))
        val externalPath = ScriptDefinition("termux-path", "Unsafe", steps = listOf(
            base.copy(executable = "/system/bin/sh")
        ))

        assertTrue(runCatching {
            WorkflowValidator.validate(ModelGson.gson.toJson(secret), emptySet())
        }.isFailure)
        assertTrue(runCatching {
            WorkflowValidator.validate(ModelGson.gson.toJson(externalPath), emptySet())
        }.isFailure)
    }
}
