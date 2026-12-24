package com.minis.aiautomationhub.script

import com.google.gson.Gson
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Unit-тесты сериализации модели сценария.
 *
 * Проверяют round-trip и обратную совместимость со старыми JSON
 * без полей connections/version/status.
 */
class ScriptDefinitionSerializationTest {

    private val gson = ModelGson.gson

    @Test
    fun `round trip preserves all fields`() {
        val script = ScriptDefinition(
            id = "script-1",
            name = "Тестовый сценарий",
            version = 3,
            steps = listOf(
                ScriptStep.Delay(1000L, id = "d1"),
                ScriptStep.HttpRequest(method = "GET", url = "https://example.com", id = "h1")
            ),
            status = ScriptStatus.COMPLETED,
            connections = mapOf("d1" to listOf("h1"))
        )

        val json = gson.toJson(script)
        val parsed = ScriptDefinition.fromJsonSafe(gson, json)

        assertEquals(script.id, parsed?.id)
        assertEquals(script.name, parsed?.name)
        assertEquals(script.version, parsed?.version)
        assertEquals(script.status, parsed?.status)
        assertEquals(script.connections, parsed?.connections)
        assertEquals(2, parsed?.steps?.size)
        assertEquals("d1", parsed?.steps?.get(0)?.id)
        assertEquals("h1", parsed?.steps?.get(1)?.id)
    }

    @Test
    fun `old json without connections deserializes with defaults`() {
        val oldJson = """{"id":"script-2","name":"Старый сценарий","version":2,"steps":[]}"""
        val parsed = ScriptDefinition.fromJsonSafe(gson, oldJson)

        assertEquals("script-2", parsed?.id)
        assertEquals("Старый сценарий", parsed?.name)
        assertEquals(2, parsed?.version)
        // Главная проверка: connections не null (Gson не применил бы default)
        assertEquals(emptyMap<String, List<String>>(), parsed?.connections)
        assertEquals(emptyList<ScriptStep>(), parsed?.steps)
        assertEquals(ScriptStatus.QUEUED, parsed?.status)
    }

    @Test
    fun `old json without version and status deserializes with defaults`() {
        val oldJson = """{"id":"script-3","name":"Без версии","steps":[]}"""
        val parsed = ScriptDefinition.fromJsonSafe(gson, oldJson)

        assertEquals(1, parsed?.version)
        assertEquals(ScriptStatus.QUEUED, parsed?.status)
    }

    @Test
    fun `json without steps deserializes with empty steps`() {
        val json = """{"id":"script-4","name":"Без шагов"}"""
        val parsed = ScriptDefinition.fromJsonSafe(gson, json)
        assertEquals(emptyList<ScriptStep>(), parsed?.steps)
    }

    @Test
    fun `broken json without id returns null`() {
        val json = """{"name":"Без id"}"""
        assertNull(ScriptDefinition.fromJsonSafe(gson, json))
    }

    @Test
    fun `broken json without name returns null`() {
        val json = """{"id":"script-5"}"""
        assertNull(ScriptDefinition.fromJsonSafe(gson, json))
    }

    @Test
    fun `oversized scenario JSON is rejected before deserialization`() {
        val oversized = "{" + " ".repeat(1_000_000) + "}"
        assertNull(ScriptDefinition.fromJsonSafe(gson, oversized))
    }

    @Test
    fun `invalid json returns null`() {
        assertNull(ScriptDefinition.fromJsonSafe(gson, "{not a json"))
    }

    @Test
    fun browserActionSurvivesRoundTrip() {
        val script = ScriptDefinition(
            id = "browser-script",
            name = "Browser automation",
            steps = listOf(
                ScriptStep.BrowserAction(
                    operation = BrowserOperation.FILL,
                    selector = "input[name='email']",
                    value = "{{email}}",
                    storeAs = "pageText",
                    id = "browser-step"
                )
            )
        )
        val json = gson.toJson(script)
        val parsed = ScriptDefinition.fromJsonSafe(gson, json)
        val action = parsed?.steps?.single() as? ScriptStep.BrowserAction
        assertEquals(BrowserOperation.FILL, action?.operation)
        assertEquals("input[name='email']", action?.selector)
        assertEquals("{{email}}", action?.value)
        assertEquals("pageText", action?.storeAs)
        assertEquals("browser-step", action?.id)
    }

    @Test
    fun `excessively nested JSON is rejected before Gson parsing`() {
        val deeplyNested = """{"id":"deep","name":"Deep","steps":""" +
            "[".repeat(80) + "null" + "]".repeat(80) + "}"
        assertNull(ScriptDefinition.fromJsonSafe(gson, deeplyNested))
    }

    @Test
    fun `brackets and quotes inside JSON strings do not count as nesting`() {
        val json = """{"id":"safe","name":"Brackets [ and { in text","steps":[{"type":"notification","title":"x","message":"brackets [ and { are text"}]}"""
        val parsed = ScriptDefinition.fromJsonSafe(gson, json)
        assertEquals("safe", parsed?.id)
    }

    @Test
    fun `null top level steps reject the scenario`() {
        assertNull(ScriptDefinition.fromJsonSafe(gson, """{"id":"bad-top-level","name":"Broken","steps":[null]}"""))
    }

    @Test
    fun `malformed nested step entries reject the entire scenario instead of being silently dropped`() {
        val malformedEntry = """{"id":"bad-nested-1","name":"Broken","steps":[{"type":"condition","onTrue":[null],"onFalse":[]}]}"""
        val malformedBranch = """{"id":"bad-nested-2","name":"Broken","steps":[{"type":"condition","onTrue":{"not":"a list"},"onFalse":[]}]}"""
        assertNull(ScriptDefinition.fromJsonSafe(gson, malformedEntry))
        assertNull(ScriptDefinition.fromJsonSafe(gson, malformedBranch))
    }

    @Test
    fun `workflow with more than the execution step budget is rejected on import`() {
        val steps = (0..MAX_STEPS_PER_RUN).map { index ->
            ScriptStep.Delay(0L, id = "delay-$index")
        }
        val json = gson.toJson(
            ScriptDefinition(id = "too-many-steps", name = "Too many steps", steps = steps)
        )

        assertTrue("Fixture must test the step-count limit, not the serialized-size limit",
            json.length < 1_000_000)
        assertNull(ScriptDefinition.fromJsonSafe(gson, json))
    }

    @Test
    fun `null entries in every nested branch type are rejected`() {
        val malformedForeach = """{"id":"bad-foreach","name":"Broken","steps":[{"type":"foreach","collectionVariable":"items","itemVariable":"item","body":[null]}]}"""
        val malformedLoop = """{"id":"bad-loop","name":"Broken","steps":[{"type":"loop","count":1,"body":[null]}]}"""
        val malformedConfirmation = """{"id":"bad-confirm","name":"Broken","steps":[{"type":"user_confirmation","prompt":"Continue?","onConfirm":[null],"onCancel":[]}]}"""

        assertNull(ScriptDefinition.fromJsonSafe(gson, malformedForeach))
        assertNull(ScriptDefinition.fromJsonSafe(gson, malformedLoop))
        assertNull(ScriptDefinition.fromJsonSafe(gson, malformedConfirmation))
    }

    @Test
    fun `duplicate step ids are rejected on import`() {
        val script = ScriptDefinition(
            id = "duplicate-ids",
            name = "Duplicate IDs",
            steps = listOf(
                ScriptStep.Delay(10L, id = "same"),
                ScriptStep.Delay(20L, id = "same")
            )
        )
        assertNull(ScriptDefinition.fromJsonSafe(gson, gson.toJson(script)))
    }

    @Test
    fun `connections to unknown step ids are rejected on import`() {
        val script = ScriptDefinition(
            id = "dangling-edge",
            name = "Dangling edge",
            steps = listOf(ScriptStep.Delay(10L, id = "known")),
            connections = mapOf("known" to listOf("missing"))
        )
        assertNull(ScriptDefinition.fromJsonSafe(gson, gson.toJson(script)))
    }

    @Test
    fun `port connections with unknown source ids are rejected on import`() {
        val script = ScriptDefinition(
            id = "dangling-port",
            name = "Dangling port",
            steps = listOf(ScriptStep.Delay(10L, id = "known")),
            connectionPorts = mapOf("missing" to mapOf("out" to listOf("known")))
        )
        assertNull(ScriptDefinition.fromJsonSafe(gson, gson.toJson(script)))
    }

    @Test
    fun `non finite graph coordinates are rejected on import`() {
        val json = """{"id":"bad-layout","name":"Bad layout","steps":[{"type":"delay","durationMs":10,"id":"d1"}],"layout":{"d1":{"x":1e100,"y":0,"width":200,"height":80}}}"""
        assertNull(ScriptDefinition.fromJsonSafe(gson, json))
    }

    @Test
    fun `invalid graph dimensions are rejected on import`() {
        val json = """{"id":"bad-size","name":"Bad size","steps":[{"type":"delay","durationMs":10,"id":"d1"}],"layout":{"d1":{"x":0,"y":0,"width":0,"height":80}}}"""
        assertNull(ScriptDefinition.fromJsonSafe(gson, json))
    }

    @Test
    fun `condition steps survive round trip`() {
        val condition = ScriptStep.Condition(
            left = ScriptValue.Str("{{score}}"),
            operator = ">=",
            right = ScriptValue.Num(30.0),
            onTrue = listOf(ScriptStep.Notification("Ок", "Порог пройден", id = "n1")),
            onFalse = listOf(ScriptStep.Notification("Ок", "Порог не пройден", id = "n2")),
            id = "c1"
        )
        val script = ScriptDefinition(id = "s", name = "Условие", steps = listOf(condition))
        val json = gson.toJson(script)
        val parsed = ScriptDefinition.fromJsonSafe(gson, json)

        val parsedCondition = parsed?.steps?.firstOrNull() as? ScriptStep.Condition
        assertEquals(">=", parsedCondition?.operator)
        assertEquals(1, parsedCondition?.onTrue?.size)
        assertEquals(1, parsedCondition?.onFalse?.size)
        assertEquals("n1", parsedCondition?.onTrue?.first()?.id)
    }
}