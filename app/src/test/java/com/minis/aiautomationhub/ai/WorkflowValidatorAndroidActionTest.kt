package com.minis.aiautomationhub.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WorkflowValidatorAndroidActionTest {
    @Test
    fun aiWorkflowCanCreateXPublishingStepButCannotPublishSecrets() {
        val valid = """{"id":"ai-x-post","name":"Post","version":1,"steps":[{"type":"x-publish-text","text":"Hello world"}]}"""
        assertTrue(WorkflowValidator.validate(valid, emptySet()).steps.single() is com.minis.aiautomationhub.script.ScriptStep.XPublishText)
        val unsafe = """{"id":"ai-x-secret","name":"Unsafe post","version":1,"steps":[{"type":"x-publish-text","text":"{{secret:API_KEY}}"}]}"""
        assertTrue(runCatching { WorkflowValidator.validate(unsafe, emptySet()) }.exceptionOrNull() is IllegalArgumentException)
    }

    @Test
    fun aiWorkflowCanCreateConfirmedAndroidAction() {
        val json = """{"id":"ai-android","name":"Wait for button","version":1,"steps":[{"type":"android-app-action","operation":"wait-for-text","targetPackage":"com.example.target","selector":"Continue","timeoutMs":5000,"requireConfirmation":true,"allowPasswordField":false,"sensitiveOutput":true}]}"""
        val script = WorkflowValidator.validate(json, emptySet())
        assertEquals(1, script.steps.size)
        assertTrue(script.steps.single() is com.minis.aiautomationhub.script.ScriptStep.AndroidAppAction)
    }

    @Test
    fun aiWorkflowCannotDisableAndroidConfirmationOrAllowPasswordInput() {
        val unsafe = listOf(
            """{"id":"unsafe1","name":"Unsafe","version":1,"steps":[{"type":"android-app-action","operation":"click-text","targetPackage":"com.example.target","selector":"Pay","requireConfirmation":false}]}""",
            """{"id":"unsafe2","name":"Unsafe","version":1,"steps":[{"type":"android-app-action","operation":"set-text-by-view-id","targetPackage":"com.example.target","selector":"com.example.target:id/password","value":"{{secret:PASSWORD}}","requireConfirmation":true,"allowPasswordField":true}]}"""
        )
        unsafe.forEach { json ->
            val rejected = runCatching { WorkflowValidator.validate(json, emptySet()) }.exceptionOrNull()
            assertTrue(rejected is IllegalArgumentException)
        }
    }

    @Test
    fun aiWorkflowMustPassTheSameGraphValidationAsManualAndImportedWorkflows() {
        val invalidTarget = """{"id":"ai-invalid-target","name":"Invalid target","version":1,"steps":[{"type":"android-app-action","operation":"wait-for-text","targetPackage":"com.example.app","selector":"Continue","timeoutMs":5000,"requireConfirmation":true,"allowPasswordField":false,"sensitiveOutput":true}]}"""
        val missingSelector = """{"id":"ai-missing-selector","name":"Missing selector","version":1,"steps":[{"type":"android-app-action","operation":"wait-for-text","targetPackage":"com.example.target","selector":"","timeoutMs":5000,"requireConfirmation":true,"allowPasswordField":false,"sensitiveOutput":true}]}"""

        listOf(invalidTarget, missingSelector).forEach { json ->
            val rejected = runCatching { WorkflowValidator.validate(json, emptySet()) }.exceptionOrNull()
            assertTrue("Invalid graph must be rejected by AI validation", rejected is IllegalArgumentException)
        }
    }
    @Test
    fun aiWorkflowEnforcesPromptStepCountAndNestingLimits() {
        val tooManySteps = (0..100).joinToString(",") { index ->
            """{"type":"delay","id":"delay-$index","ms":1}"""
        }
        val oversized = """{"id":"ai-many","name":"Too many steps","version":1,"steps":[$tooManySteps]}"""

        var nested = """{"type":"delay","id":"leaf","ms":1}"""
        repeat(6) { depth ->
            nested = """{"type":"loop","id":"loop-$depth","count":1,"body":[$nested]}"""
        }
        val tooDeep = """{"id":"ai-deep","name":"Too deep","version":1,"steps":[$nested]}"""

        listOf(oversized, tooDeep).forEach { json ->
            val rejected = runCatching { WorkflowValidator.validate(json, emptySet()) }.exceptionOrNull()
            assertTrue("AI output must respect its documented size/depth budget", rejected is IllegalArgumentException)
        }
    }

    @Test
    fun extractJsonObjectIgnoresBracesInsideStringsAndHandlesEscapes() {
        val response = """Модель ответила:
            ```json
            {"id":"ai-braces","name":"Click {Continue}","version":1,"steps":[{"type":"delay","id":"step-1","ms":1,"note":"quote: \" and brace }"}]}
            ```
        """.trimIndent()
        val extracted = WorkflowValidator.extractJsonObject(response)
        assertEquals(response.substring(response.indexOf('{'), response.lastIndexOf('}') + 1), extracted)
        assertTrue(extracted.startsWith("{"))
        assertTrue(extracted.endsWith("}"))
        assertTrue(extracted.contains("Click {Continue}"))
        assertTrue(extracted.contains("brace }"))
    }

    @Test
    fun extractJsonObjectRejectsUnterminatedJsonString() {
        val error = runCatching {
            WorkflowValidator.extractJsonObject("""{"name":"unfinished }""")
        }.exceptionOrNull()
        assertTrue(error is IllegalArgumentException)
        assertTrue(error?.message?.contains("незакрытая строка") == true)
    }
}
