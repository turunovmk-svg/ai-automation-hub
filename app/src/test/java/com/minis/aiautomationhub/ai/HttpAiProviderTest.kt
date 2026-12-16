package com.minis.aiautomationhub.ai

import com.minis.aiautomationhub.script.SecretStore
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HttpAiProviderTest {
    @Test
    fun `browser suggestion parser rejects secret placeholders even with whitespace`() {
        val response = """{"operation":"fill","selector":"#email","value":"{{ secret:API_KEY }}","explanation":"fill"}"""
        val error = runCatching { parseBrowserActionSuggestion(response) }.exceptionOrNull()
        assertTrue(error is IllegalArgumentException)
    }

    @Test
    fun `browser suggestion parser rejects provider key echoed in action output`() {
        val response = """{"operation":"fill","selector":"#email","value":"provider-secret-123","explanation":"fill"}"""
        val error = runCatching { parseBrowserActionSuggestion(response, "provider-secret-123") }.exceptionOrNull()
        assertTrue(error is IllegalArgumentException)
    }

    @Test
    fun `browser suggestion parser accepts a bounded read-text suggestion`() {
        val response = """{"operation":"read-text","selector":"","value":"","explanation":"Read visible text"}"""
        val parsed = parseBrowserActionSuggestion(response)
        assertTrue(parsed.operation == "read-text")
        assertTrue(parsed.selector.isEmpty())
    }

    private fun failingSecretStore() = object : SecretStore {
        override fun get(name: String): String? = throw IllegalStateException("private secret detail")
        override fun put(name: String, value: String) = Unit
        override fun delete(name: String) = Unit
        override fun names(): List<String> = emptyList()
        override fun replaceAll(values: Map<String, String>) = Unit
    }

    @Test
    fun `generate rejects oversized descriptions before reading secrets or making requests`() {
        val provider = HttpAiProvider(
            baseUrl = "https://ai.example.com/v1",
            model = "test-model",
            apiKeySecretName = "AI_API_KEY",
            secretStore = failingSecretStore()
        )

        val result = provider.generate("x".repeat(12_001), emptySet())

        assertTrue(result is AiResult.Error)
        val error = result as AiResult.Error
        assertTrue(error.message.contains("12000"))
        assertFalse(error.message.contains("private secret detail"))
    }

    @Test
    fun `generate contains secret store exceptions without exposing exception text`() {
        val provider = HttpAiProvider(
            baseUrl = "https://ai.example.com/v1",
            model = "test-model",
            apiKeySecretName = "AI_API_KEY",
            secretStore = failingSecretStore()
        )

        val result = provider.generate("Create a notification workflow", emptySet())

        assertTrue(result is AiResult.Error)
        val error = result as AiResult.Error
        assertTrue(error.message.contains("Не удалось прочитать секрет"))
        assertFalse(error.message.contains("private secret detail"))
    }
}
