package com.minis.aiautomationhub.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WorkflowValidatorBoundsTest {
    @Test
    fun `extractor ignores braces inside JSON strings`() {
        val json = """{"id":"ai-1","name":"literal { brace and } close","version":1,"steps":[]}"""
        assertEquals(json, WorkflowValidator.extractJsonObject("Generated workflow: $json"))
    }

    @Test
    fun `extractor rejects excessive JSON nesting and response size`() {
        val tooDeep = "{\"x\":".repeat(65) + "null" + "}".repeat(65)
        val depthError = runCatching { WorkflowValidator.extractJsonObject(tooDeep) }.exceptionOrNull()
        assertTrue(depthError is IllegalArgumentException)

        val sizeError = runCatching {
            WorkflowValidator.extractJsonObject("x".repeat(256_001))
        }.exceptionOrNull()
        assertTrue(sizeError is IllegalArgumentException)
    }

    @Test
    fun `validator rejects AI workflows with literal sensitive HTTP headers`() {
        val unsafe = """{"id":"ai-http","name":"Unsafe HTTP","version":1,"steps":[{"type":"http-request","method":"GET","url":"https://example.com","headers":{"Authorization":"Bearer literal-token"}}]}"""
        val error = runCatching { WorkflowValidator.validate(unsafe, emptySet()) }.exceptionOrNull()
        assertTrue(error is IllegalArgumentException)
        assertTrue(error?.message.orEmpty().contains("unsafe sensitive HTTP header"))
    }

    @Test
    fun `validator accepts AI workflows with approved sensitive header placeholders`() {
        val safe = """{"id":"ai-http-safe","name":"Safe HTTP","version":1,"steps":[{"type":"http-request","method":"GET","url":"https://example.com","headers":{"Authorization":"Bearer {{secret:API_KEY}}"}}]}"""
        val parsed = WorkflowValidator.validate(safe, emptySet())
        assertEquals("ai-http-safe", parsed.id)
    }

    @Test
    fun `validator rejects workflows with too many steps`() {
        val steps = (1..501).joinToString(",") { """{"type":"delay","ms":1}""" }
        val json = """{"id":"ai-test","name":"Bounded","version":1,"steps":[$steps]}"""
        val error = runCatching { WorkflowValidator.validate(json, emptySet()) }.exceptionOrNull()

        assertTrue(error is IllegalArgumentException)
        assertTrue(error?.message.orEmpty().contains("too many steps"))
    }
}
