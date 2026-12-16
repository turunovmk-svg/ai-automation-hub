package com.minis.aiautomationhub.ai

import com.minis.aiautomationhub.script.SecretStore
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HttpAiProviderTest {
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
        assertTrue((result as AiResult.Error).message.contains("12000"))
        assertFalse(result.message.contains("private secret detail"))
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
        assertTrue((result as AiResult.Error).message.contains("Не удалось прочитать секрет"))
        assertFalse(result.message.contains("private secret detail"))
    }
}
