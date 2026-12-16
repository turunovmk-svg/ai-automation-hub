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
    fun aiWorkflowRejectsInlineCredentialsAndGraphCycles() {
        val inlineCredential = """{"id":"ai-unsafe-url","name":"Unsafe URL","version":1,"steps":[{"type":"http-request","method":"GET","url":"https://example.com/api?api_key=literal-secret"}]}"""
        val cycle = """{"id":"ai-cycle","name":"Cycle","version":1,"steps":[{"type":"log","message":"hello","id":"step-a"}],"connections":{"step-a":["step-a"]}}"""

        val credentialError = runCatching {
            WorkflowValidator.validate(inlineCredential, emptySet())
        }.exceptionOrNull()
        val cycleError = runCatching {
            WorkflowValidator.validate(cycle, emptySet())
        }.exceptionOrNull()

        assertTrue("AI output must not smuggle literal URL credentials", credentialError is IllegalArgumentException)
        assertTrue("AI output must not introduce graph cycles", cycleError is IllegalArgumentException)
    }

    @Test
    fun aiWorkflowRejectsDuplicateNestedStepIds() {
        val duplicateIds = """{"id":"ai-duplicate","name":"Duplicate IDs","version":1,"steps":[{"type":"condition","left":{"type":"boolean","value":true},"operator":"==","right":{"type":"boolean","value":true},"onTrue":[{"type":"log","message":"true","id":"same-step"}],"onFalse":[{"type":"log","message":"false","id":"same-step"}],"id":"condition"}]}"""
        val error = runCatching {
            WorkflowValidator.validate(duplicateIds, emptySet())
        }.exceptionOrNull()
        assertTrue("nested duplicate IDs make checkpoint/resume ambiguous", error is IllegalArgumentException)
    }


    @Test
    fun aiWorkflowRejectsUnsafeAndroidActionsInsideNestedContainers() {
        val nestedUnsafe = """{"id":"nested-unsafe","name":"Nested unsafe","version":1,"steps":[{"type":"loop","count":2,"body":[{"type":"android-app-action","operation":"click-text","targetPackage":"com.example.target","selector":"Delete","requireConfirmation":false,"allowPasswordField":false,"sensitiveOutput":true}]}]}"""
        val error = runCatching {
            WorkflowValidator.validate(nestedUnsafe, emptySet())
        }.exceptionOrNull()
        assertTrue("safety checks must traverse nested Loop bodies", error is IllegalArgumentException)
    }

    @Test
    fun aiWorkflowRejectsSecretPublicationInsideNestedBranches() {
        val nestedSecret = """{"id":"nested-secret","name":"Nested secret","version":1,"steps":[{"type":"condition","left":{"type":"boolean","value":true},"operator":"==","right":{"type":"boolean","value":true},"onTrue":[{"type":"x-publish-text","text":"{{secret:API_KEY}}"}],"onFalse":[]}]}"""
        val error = runCatching {
            WorkflowValidator.validate(nestedSecret, emptySet())
        }.exceptionOrNull()
        assertTrue("nested branches must not bypass publication secret checks", error is IllegalArgumentException)
    }


    @Test
    fun aiWorkflowRejectsBlankStepIdentity() {
        val invalid = """{"id":"blank-step","name":"Blank step","version":1,"steps":[{"type":"log","message":"hello","id":""}]}"""
        val error = runCatching { WorkflowValidator.validate(invalid, emptySet()) }.exceptionOrNull()
        assertTrue("AI must not emit steps that cannot be tracked or resumed", error is IllegalArgumentException)
    }


    @Test
    fun aiWorkflowRejectsMoreThanOneHundredSteps() {
        val steps = (0..100).joinToString(",") { index ->
            """{"type":"log","message":"step","id":"step-$index"}"""
        }
        val json = """{"id":"too-many","name":"Too many","version":1,"steps":[$steps]}"""
        val error = runCatching { WorkflowValidator.validate(json, emptySet()) }.exceptionOrNull()
        assertTrue("AI output must be bounded before it can consume resources", error is IllegalArgumentException)
    }

    @Test
    fun aiWorkflowRejectsExcessiveNestedDepth() {
        var nested = """{"type":"log","message":"leaf","id":"leaf"}"""
        repeat(6) { depth ->
            nested = """{"type":"loop","count":1,"id":"loop-$depth","body":[$nested]}"""
        }
        val json = """{"id":"too-deep","name":"Too deep","version":1,"steps":[$nested]}"""
        val error = runCatching { WorkflowValidator.validate(json, emptySet()) }.exceptionOrNull()
        assertTrue("AI output nesting must stay within the supported depth", error is IllegalArgumentException)
    }


    @Test
    fun aiWorkflowCannotInjectSecretsIntoBrowserActions() {
        val unsafe = """{"id":"browser-secret","name":"Browser secret","version":1,"steps":[{"type":"browser-action","operation":"fill","selector":"input[name=email]","value":"{{secret:API_KEY}}","requireConfirmation":true}]}"""
        val error = runCatching { WorkflowValidator.validate(unsafe, emptySet()) }.exceptionOrNull()
        assertTrue("AI must not place application secrets into an authenticated web page", error is IllegalArgumentException)
    }

}