package com.minis.aiautomationhub.ai

import com.minis.aiautomationhub.script.ScriptStep
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AiToolRegistryTest {

    @Test
    fun `registry contains default tools`() {
        val names = AiToolRegistry.names()
        assertTrue(names.contains("http.request"))
        assertTrue(names.contains("launch.app"))
        assertTrue(names.contains("android.action"))
        assertTrue(names.contains("x.publish"))
        assertTrue(names.contains("delay"))
        assertTrue(names.contains("log"))
    }

    @Test
    fun `get returns tool by name`() {
        val tool = AiToolRegistry.get("http.request")
        assertNotNull(tool)
        assertEquals("http.request", tool!!.name)
        assertTrue(tool.description.isNotEmpty())
    }

    @Test
    fun `get returns null for unknown tool`() {
        assertNull(AiToolRegistry.get("unknown.tool"))
    }

    @Test
    fun `all returns all tools`() {
        val all = AiToolRegistry.all()
        assertTrue(all.size >= 6)
    }

    @Test
    fun `description for prompt is non-empty and contains tool names`() {
        val desc = AiToolRegistry.descriptionForPrompt()
        assertFalse(desc.isBlank())
        assertTrue(desc.contains("http.request"))
        assertTrue(desc.contains("launch.app"))
    }

    @Test
    fun `register and unregister works`() {
        AiToolRegistry.register(
            AiTool(name = "test.tool", description = "тестовый инструмент")
        )
        assertNotNull(AiToolRegistry.get("test.tool"))
        AiToolRegistry.unregister("test.tool")
        assertNull(AiToolRegistry.get("test.tool"))
    }

    @Test
    fun `tool for step maps known step types`() {
        assertEquals("http.request", AiToolRegistry.toolForStep(
            ScriptStep.HttpRequest(method = "GET", url = "https://example.com")
        )!!.name)
        assertEquals("launch.app", AiToolRegistry.toolForStep(
            ScriptStep.LaunchApp(packageName = "com.example.app")
        )!!.name)
        assertEquals("x.publish", AiToolRegistry.toolForStep(
            ScriptStep.XPublishText(text = "привет")
        )!!.name)
        assertEquals("delay", AiToolRegistry.toolForStep(
            ScriptStep.Delay(ms = 1000)
        )!!.name)
        assertEquals("log", AiToolRegistry.toolForStep(
            ScriptStep.Log(message = "лог")
        )!!.name)
        assertEquals("android.action", AiToolRegistry.toolForStep(
            ScriptStep.AndroidAppAction(
                operation = com.minis.aiautomationhub.script.AndroidActionOperation.CLICK_TEXT,
                targetPackage = "com.example.app",
                selector = "кнопка",
                requireConfirmation = true,
                allowPasswordField = false,
                sensitiveOutput = true
            )
        )!!.name)
        // Unknown step type -> null
        assertNull(AiToolRegistry.toolForStep(ScriptStep.SetVariable(name = "x", value = com.minis.aiautomationhub.script.ScriptValue.Str("1"))))
    }

    @Test
    fun `names returns an immutable snapshot of registry membership`() {
        val before = AiToolRegistry.names()
        AiToolRegistry.register(AiTool(name = "snapshot.test.tool", description = "snapshot"))
        try {
            assertFalse(before.contains("snapshot.test.tool"))
            assertTrue(AiToolRegistry.names().contains("snapshot.test.tool"))
        } finally {
            AiToolRegistry.unregister("snapshot.test.tool")
        }
    }

    @Test
    fun `all returns a detached snapshot when registry changes`() {
        val before = AiToolRegistry.all()
        AiToolRegistry.register(AiTool(name = "snapshot.list.tool", description = "snapshot"))
        try {
            assertFalse(before.any { it.name == "snapshot.list.tool" })
            assertTrue(AiToolRegistry.all().any { it.name == "snapshot.list.tool" })
        } finally {
            AiToolRegistry.unregister("snapshot.list.tool")
        }
    }

    @Test
    fun `dangerous tools are marked`() {
        val androidAction = AiToolRegistry.get("android.action")
        assertNotNull(androidAction)
        assertTrue(androidAction!!.requiresConfirmation)
        assertTrue(androidAction.isDangerous)

        val httpRequest = AiToolRegistry.get("http.request")
        assertNotNull(httpRequest)
        assertFalse(httpRequest!!.isDangerous)
    }
}
