package com.minis.aiautomationhub.script

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * Тесты разбора и сериализации новых типов шагов (http-request, loop, foreach).
 */
class ScriptJsonNewStepsTest {

    private fun parse(json: String): ScriptDefinition {
        return ScriptJsonParser.parse(json)
    }

    @Test
    fun `http request round trip preserves all fields`() {
        val original = ScriptDefinition(
            id = "s1",
            name = "HTTP scenario",
            version = 1,
            steps = listOf(
                ScriptStep.HttpRequest(
                    method = "POST",
                    url = "https://api.telegram.org/bot{{secret:botToken}}/sendMessage",
                    headers = mapOf("Content-Type" to "application/json"),
                    query = mapOf("chat_id" to "{{chatId}}"),
                    body = """{"text":"hello"}""",
                    timeoutMs = 20_000,
                    maxRetries = 3,
                    retryDelayMs = 2_000,
                    allowUnsafeRetry = true,
                    storeResponseAs = "response",
                    storeStatusAs = "status",
                    extract = mapOf("messageId" to "result.message_id"),
                    failOnHttpError = false
                )
            )
        )

        val json = ScriptJsonParser.serialize(original)
        val parsed = parse(json)

        assertEquals(1, parsed.steps.size)
        val step = parsed.steps.first() as ScriptStep.HttpRequest
        assertEquals("POST", step.method)
        assertEquals((original.steps.first() as ScriptStep.HttpRequest).url, step.url)
        assertEquals(mapOf("Content-Type" to "application/json"), step.headers)
        assertEquals(mapOf("chat_id" to "{{chatId}}"), step.query)
        assertEquals("""{"text":"hello"}""", step.body)
        assertEquals(20_000, step.timeoutMs)
        assertEquals(3, step.maxRetries)
        assertEquals(2_000, step.retryDelayMs)
        assertTrue(step.allowUnsafeRetry)
        assertEquals("response", step.storeResponseAs)
        assertEquals("status", step.storeStatusAs)
        assertEquals(mapOf("messageId" to "result.message_id"), step.extract)
        assertEquals(false, step.failOnHttpError)
    }

    @Test
    fun `loop and foreach round trip`() {
        val original = ScriptDefinition(
            id = "s2",
            name = "Loop scenario",
            version = 1,
            steps = listOf(
                ScriptStep.Loop(
                    count = 4,
                    body = listOf(ScriptStep.Notification(title = "tick", message = ""))
                ),
                ScriptStep.ForEach(
                    listVariable = "items",
                    itemVariable = "item",
                    body = listOf(ScriptStep.SetVariable("last", ScriptValue.Str("x")))
                )
            )
        )

        val parsed = parse(ScriptJsonParser.serialize(original))

        val loop = parsed.steps[0] as ScriptStep.Loop
        assertEquals(4, loop.count)
        assertEquals(1, loop.body.size)

        val forEach = parsed.steps[1] as ScriptStep.ForEach
        assertEquals("items", forEach.listVariable)
        assertEquals("item", forEach.itemVariable)
        assertEquals(1, forEach.body.size)
    }

    @Test
    fun `parser rejects unsupported http method`() {
        try {
            parse(
                """{"id":"s","name":"n","version":1,"steps":[{"type":"http-request","method":"TRACE","url":"https://x.example.com"}]}"""
            )
            fail("Expected IllegalArgumentException")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message!!.contains("Unsupported HTTP method"))
        }
    }

    @Test
    fun `parser rejects loop count out of range`() {
        try {
            parse(
                """{"id":"s","name":"n","version":1,"steps":[{"type":"loop","count":0,"body":[]}]}"""
            )
            fail("Expected IllegalArgumentException")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message!!.contains("Loop count"))
        }
    }

    @Test
    fun `parser rejects invalid variable name in extract`() {
        try {
            parse(
                """{"id":"s","name":"n","version":1,"steps":[{"type":"http-request","method":"GET","url":"https://x.example.com","extract":{"bad name":"a"}}]}"""
            )
            fail("Expected IllegalArgumentException")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message!!.contains("Invalid variable name"))
        }
    }

    @Test
    fun `parser clamps retry and timeout limits`() {
        val parsed = parse(
            """{"id":"s","name":"n","version":1,"steps":[{"type":"http-request","method":"GET","url":"https://x.example.com","maxRetries":99,"timeoutMs":5,"retryDelayMs":1}]}"""
        )
        val step = parsed.steps.first() as ScriptStep.HttpRequest
        assertEquals(5, step.maxRetries)
        assertEquals(1_000, step.timeoutMs)
        assertEquals(500, step.retryDelayMs)
    }

    @Test
    fun `parser rejects foreach with same list and item variable`() {
        try {
            parse(
                """{"id":"s","name":"n","version":1,"steps":[{"type":"foreach","listVariable":"x","itemVariable":"x","body":[]}]}"""
            )
            fail("Expected IllegalArgumentException")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message!!.contains("must differ"))
        }
    }
}
