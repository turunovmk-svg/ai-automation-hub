package com.minis.aiautomationhub.ai

import com.minis.aiautomationhub.script.ModelGson
import com.minis.aiautomationhub.script.ScriptDefinition
import com.minis.aiautomationhub.script.ScriptStatus
import com.minis.aiautomationhub.script.ScriptStep
import com.minis.aiautomationhub.script.ScriptValue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Шаг 3: текстовая генерация -> редактируемые блоки без потерь.
 * JSON от модели валидируется (WorkflowValidator) и парсится в модель,
 * затем модель сериализуется тем же Gson, что использует редактор/хранилище,
 * и разбирается обратно. Реальные типы шагов проверяются по wire-формату адаптера.
 */
class GeneratedScriptRoundTripTest {

    private val generatedJson = """
        {
          "id": "gen-1",
          "name": "Daily report",
          "version": 1,
          "status": "QUEUED",
          "steps": [
            {
              "type": "http-request",
              "id": "s1",
              "stepName": "Fetch status",
              "url": "https://example.com/status",
              "method": "GET"
            },
            {
              "type": "delay",
              "id": "s2",
              "stepName": "Pause",
              "ms": 250
            },
            {
              "type": "condition",
              "id": "s3",
              "stepName": "Check",
              "left": {"type": "str", "value": "ok {{token}}"},
              "operator": "==",
              "right": {"type": "str", "value": "ok abc"},
              "onTrue": [{"type":"log","id":"s3-true","message":"condition true"}],
              "onFalse": [{"type":"log","id":"s3-false","message":"condition false"}]
            }
          ]
        }
    """.trimIndent()

    @Test
    fun `generated script survives editor round-trip without loss`() {
        val parsed = WorkflowValidator.validate(generatedJson, existingIds = emptySet())
        val serialized = ModelGson.gson.toJson(parsed)
        val restored = ScriptDefinition.fromJsonSafe(ModelGson.gson, serialized)
            ?: error("round-trip parse returned null")

        assertEquals(parsed.id, restored.id)
        assertEquals(parsed.name, restored.name)
        assertEquals(parsed.version, restored.version)
        assertEquals(parsed.status, restored.status)
        assertEquals(3, restored.steps.size)

        val http = restored.steps[0] as ScriptStep.HttpRequest
        assertEquals("s1", http.id)
        assertEquals("https://example.com/status", http.url)
        assertEquals("GET", http.method)

        val delay = restored.steps[1] as ScriptStep.Delay
        assertEquals(250L, delay.ms)

        val condition = restored.steps[2] as ScriptStep.Condition
        assertEquals(ScriptValue.Str("ok {{token}}"), condition.left)
        assertEquals("==", condition.operator)
        assertEquals(ScriptValue.Str("ok abc"), condition.right)
        assertEquals(1, condition.onTrue.size)
        assertEquals("s3-true", condition.onTrue.single().id)
        assertEquals(1, condition.onFalse.size)
        assertEquals("s3-false", condition.onFalse.single().id)
    }

    @Test
    fun `extracted json from markdown wrapper validates and round-trips`() {
        val wrapped = "Вот сценарий:\n```json\n$generatedJson\n```\nГотово."
        val extracted = WorkflowValidator.extractJsonObject(wrapped)
        val parsed = WorkflowValidator.validate(extracted, existingIds = emptySet())
        assertEquals("gen-1", parsed.id)
        val restored = ScriptDefinition.fromJsonSafe(ModelGson.gson, ModelGson.gson.toJson(parsed))
        assertEquals(parsed.steps.size, restored?.steps?.size)
    }

    @Test
    fun `JSON extraction ignores braces inside quoted template strings`() {
        val json = """{"id":"brace-string","name":"Template braces","version":1,"steps":[{"type":"log","id":"log-1","message":"Keep {{token}} and } as text"}]}"""
        val wrapped = "model response before $json after"
        assertEquals(json, WorkflowValidator.extractJsonObject(wrapped))
        val parsed = WorkflowValidator.validate(WorkflowValidator.extractJsonObject(wrapped), emptySet())
        assertEquals(1, parsed.steps.size)
    }

}