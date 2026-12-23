package com.minis.aiautomationhub.template

import com.minis.aiautomationhub.script.ScriptStep
import com.minis.aiautomationhub.script.ScriptValue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.assertFalse
import org.junit.Test

class BuiltinTemplatesTest {

    @Test
    fun everyBuiltInTemplateCreatesAValidNonEmptyScenarioFromItsDeclaredDefaults() {
        val templates = BuiltinTemplates.all()

        assertEquals(templates.size, templates.map { it.id }.toSet().size)
        templates.forEach { template ->
            val defaults = template.parameters.associate { it.id to it.default }
            val script = BuiltinTemplates.createScenarioWithParams(template.id, defaults)

            assertTrue("Template ${template.id} must create a non-empty id", script.id.isNotBlank())
            assertTrue("Template ${template.id} must create a non-empty name", script.name.isNotBlank())
            assertTrue("Template ${template.id} must create at least one step", script.steps.isNotEmpty())
        }
    }
    @Test
    fun templateSearchAndAudienceFiltersSupportBeginnersAndProfessionals() {
        assertEquals(5, BuiltinTemplates.filter("").size)
        assertTrue(BuiltinTemplates.filter("telegram").any { it.id == "telegram-notification" })
        assertTrue(BuiltinTemplates.filter("URL", TemplateAudience.ADVANCED).any { it.id == "http-get" })
        assertEquals(3, BuiltinTemplates.filter("", TemplateAudience.BEGINNER).size)
        assertEquals(2, BuiltinTemplates.filter("", TemplateAudience.ADVANCED).size)
        assertFalse(BuiltinTemplates.filter("no matching template").isNotEmpty())
    }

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


    @Test(expected = IllegalArgumentException::class)
    fun variableTemplateRejectsUnsafeVariableNames() {
        BuiltinTemplates.createScenarioWithParams(
            "variable-notification",
            mapOf("varName" to "value}};deleteEverything")
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun conditionTemplateRejectsInvalidVariableNames() {
        BuiltinTemplates.createScenarioWithParams(
            "conditional-check",
            mapOf("conditionVar" to "score value")
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun httpTemplateRejectsInvalidResponseVariableNames() {
        BuiltinTemplates.createScenarioWithParams(
            "http-get",
            mapOf("responseVar" to "response-name")
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun delayTemplateRejectsNonNumericDurationInsteadOfSilentlyUsingDefault() {
        BuiltinTemplates.createScenarioWithParams("delay", mapOf("delayMs" to "later"))
    }

    @Test(expected = IllegalArgumentException::class)
    fun delayTemplateRejectsNegativeDuration() {
        BuiltinTemplates.createScenarioWithParams("delay", mapOf("delayMs" to "-5"))
    }

    @Test(expected = IllegalArgumentException::class)
    fun delayTemplateRejectsDurationOverOneDay() {
        BuiltinTemplates.createScenarioWithParams("delay", mapOf("delayMs" to "86400001"))
    }

    @Test(expected = IllegalArgumentException::class)
    fun conditionTemplateRejectsNonNumericThresholdInsteadOfSilentlyUsingDefault() {
        BuiltinTemplates.createScenarioWithParams("conditional-check", mapOf("threshold" to "many"))
    }

    @Test(expected = IllegalArgumentException::class)
    fun httpTemplateRejectsNonHttpScheme() {
        BuiltinTemplates.createScenarioWithParams("http-get", mapOf("url" to "file:///etc/passwd"))
    }

    @Test(expected = IllegalArgumentException::class)
    fun httpTemplateRejectsEmbeddedCredentials() {
        BuiltinTemplates.createScenarioWithParams("http-get", mapOf("url" to "https://user:pass@example.com"))
    }
}
