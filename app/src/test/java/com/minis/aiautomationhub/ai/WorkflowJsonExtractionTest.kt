package com.minis.aiautomationhub.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WorkflowJsonExtractionTest {
    @Test
    fun extractsObjectWhenStringValuesContainBraces() {
        val response = """Here is the workflow:
            {"id":"draft","name":"Brace } and { in text","version":1,"steps":[{"type":"log","message":"literal } { braces"}]}
            I hope this helps.
        """.trimIndent()

        val extracted = WorkflowValidator.extractJsonObject(response)

        assertEquals(
            """{"id":"draft","name":"Brace } and { in text","version":1,"steps":[{"type":"log","message":"literal } { braces"}]}""",
            extracted
        )
    }

    @Test
    fun extractsObjectWhenQuotedStringContainsEscapedQuoteAndBrace() {
        val response = """prefix {"id":"draft","name":"quote: \" and brace }","version":1,"steps":[{"type":"log","message":"ok"}]} suffix"""

        val extracted = WorkflowValidator.extractJsonObject(response)

        assertTrue(extracted.startsWith("{"))
        assertTrue(extracted.endsWith("}"))
        assertEquals("""{"id":"draft","name":"quote: \\" and brace }","version":1,"steps":[{"type":"log","message":"ok"}]}""", extracted)
    }

    @Test
    fun rejectsMissingOrUnclosedObject() {
        assertTrue(runCatching { WorkflowValidator.extractJsonObject("no json here") }
            .exceptionOrNull() is IllegalArgumentException)
        assertTrue(runCatching { WorkflowValidator.extractJsonObject("prefix {\\\"id\\\":\\\"draft\\\"") }
            .exceptionOrNull() is IllegalArgumentException)
    }
}
