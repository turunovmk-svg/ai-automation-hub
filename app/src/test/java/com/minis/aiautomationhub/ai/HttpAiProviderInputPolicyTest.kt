package com.minis.aiautomationhub.ai

import com.minis.aiautomationhub.script.InMemorySecretStore
import org.junit.Assert.assertTrue
import org.junit.Test

class HttpAiProviderInputPolicyTest {
    @Test
    fun rejectsCleartextNetworkEndpointsBeforeSendingBearerCredentials() {
        assertTrue(isAllowedAiEndpoint("https://api.example.com/v1"))
        assertTrue(isAllowedAiEndpoint("http://localhost:11434/v1"))
        assertTrue(isAllowedAiEndpoint("http://127.0.0.1:11434/v1"))
        assertTrue(isAllowedAiEndpoint("http://127.22.1.9:8080/v1"))
        assertTrue(isAllowedAiEndpoint("http://[::1]:11434/v1"))
        assertTrue(!isAllowedAiEndpoint("https://api.example.com:99999/v1"))
        assertTrue(!isAllowedAiEndpoint("http://localhost:99999/v1"))
        assertTrue(!isAllowedAiEndpoint("http://192.168.1.20:11434/v1"))
        assertTrue(!isAllowedAiEndpoint("http://api.example.com/v1"))
        assertTrue(!isAllowedAiEndpoint("file:///tmp/endpoint"))
        assertTrue(!isAllowedAiEndpoint("https://user:password@api.example.com/v1"))
        assertTrue(!isAllowedAiEndpoint("https://api.example.com/v1?token=leak"))
        assertTrue(!isAllowedAiEndpoint("https://api.example.com/v1#fragment"))
    }

    @Test
    fun chatRejectsInsecureEndpointBeforeLookingUpSecret() = kotlinx.coroutines.test.runTest {
        val provider = HttpAiProvider(
            baseUrl = "http://192.168.1.20:11434/v1",
            model = "model-x",
            apiKeySecretName = "MISSING_KEY",
            secretStore = InMemorySecretStore()
        )
        val result = provider.chat(AiTask(description = "hello"))
        assertTrue(result is AiChatResult.Error)
        assertTrue((result as AiChatResult.Error).message.contains("endpoint"))
    }
    @Test
    fun rejectsOversizedDescriptionBeforeLookingUpApiKey() {
        val provider = HttpAiProvider(
            baseUrl = "https://api.example.com/v1",
            model = "model-x",
            apiKeySecretName = "MISSING_KEY",
            secretStore = InMemorySecretStore()
        )

        val result = provider.generate("x".repeat(HttpAiProvider.MAX_DESCRIPTION_CHARS + 1), emptySet())

        assertTrue(result is AiResult.Error)
        assertTrue((result as AiResult.Error).message.contains("8000"))
    }

    @Test
    fun rejectsOversizedModelAndEndpointBeforeNetworkRequest() {
        val provider = HttpAiProvider(
            baseUrl = "https://api.example.com/v1",
            model = "m".repeat(HttpAiProvider.MAX_MODEL_NAME_CHARS + 1),
            apiKeySecretName = "MISSING_KEY",
            secretStore = InMemorySecretStore()
        )
        val modelResult = provider.generate("Build a small workflow", emptySet())
        assertTrue(modelResult is AiResult.Error)
        assertTrue((modelResult as AiResult.Error).message.contains("модели"))

        val endpointProvider = HttpAiProvider(
            baseUrl = "https://" + "a".repeat(HttpAiProvider.MAX_BASE_URL_CHARS),
            model = "model-x",
            apiKeySecretName = "MISSING_KEY",
            secretStore = InMemorySecretStore()
        )
        val endpointResult = endpointProvider.generate("Build a small workflow", emptySet())
        assertTrue(endpointResult is AiResult.Error)
        assertTrue((endpointResult as AiResult.Error).message.contains("endpoint"))
    }

    @Test
    fun cancellationReachesProviderBeforeSecretLookupOrNetworkIo() {
        val provider = HttpAiProvider(
            baseUrl = "https://api.example.com/v1",
            model = "model-x",
            apiKeySecretName = "MISSING_KEY",
            secretStore = InMemorySecretStore()
        )

        val failure = runCatching {
            provider.generate("Build a workflow", emptySet(), isCancelled = { true })
        }.exceptionOrNull()

        assertTrue(failure is java.util.concurrent.CancellationException)
    }
}
