package com.minis.aiautomationhub.template

import com.minis.aiautomationhub.script.ScriptStep
import com.minis.aiautomationhub.script.ScriptValue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BuiltinTemplatesTest {
    @Test
    fun telegramTemplateStoresUserMessageAsVariableAndUsesEncodedQueryFields() {
        val script = BuiltinTemplates.createScenarioWithParams(
            "telegram-notification",
            mapOf("message" to "Привет, мир & status=ok")
        )
        assertTrue(script.steps.first() is ScriptStep.SetVariable)
        val variable = script.steps.first() as ScriptStep.SetVariable
        assertEquals("messageText", variable.name)
        assertEquals(ScriptValue.Str("Привет, мир & status=ok"), variable.value)

        val request = script.steps[1] as ScriptStep.HttpRequest
        assertEquals("POST", request.method)
        assertEquals("{{secret:CHAT_ID}}", request.query["chat_id"])
        assertEquals("{{messageText}}", request.query["text"])
        assertTrue(request.url.contains("{{secret:BOT_TOKEN}}"))
        assertTrue(request.body == null)
    }
}
