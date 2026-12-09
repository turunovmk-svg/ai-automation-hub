package com.minis.aiautomationhub.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AiEndpointPolicyTest {
    @Test
    fun `accepts valid https endpoint and named secret`() {
        assertNull(validateAiEndpointConfiguration("https://api.example.com/v1", "model-x", "AI_API_KEY"))
    }

    @Test
    fun `rejects cleartext HTTP endpoints before sending API keys`() {
        assertEquals(
            "Endpoint должен использовать HTTPS: HTTP передаёт API-ключ незашифрованным",
            validateAiEndpointConfiguration("http://api.example.com/v1", "model-x", "AI_API_KEY")
        )
    }

    @Test
    fun `rejects credentials query and fragment in endpoint URL`() {
        assertEquals(
            "Endpoint должен содержать корректный хост и порт без логина, пароля, query и fragment",
            validateAiEndpointConfiguration("https://user:pass@api.example.com/v1", "model-x", "AI_API_KEY")
        )
        assertEquals(
            "Endpoint должен содержать корректный хост и порт без логина, пароля, query и fragment",
            validateAiEndpointConfiguration("https://api.example.com/v1?api_key=secret", "model-x", "AI_API_KEY")
        )
        assertEquals(
            "Endpoint должен содержать корректный хост и порт без логина, пароля, query и fragment",
            validateAiEndpointConfiguration("https://api.example.com/v1#fragment", "model-x", "AI_API_KEY")
        )
    }

    @Test
    fun `rejects endpoint ports outside the TCP range`() {
        assertEquals(
            "Endpoint должен содержать корректный хост и порт без логина, пароля, query и fragment",
            validateAiEndpointConfiguration("https://api.example.com:99999/v1", "model-x", "AI_API_KEY")
        )
    }

    @Test
    fun `rejects invalid schemes missing host and invalid secret names`() {
        assertEquals("Endpoint должен использовать HTTP или HTTPS",
            validateAiEndpointConfiguration("file:///tmp/key", "model-x", "AI_API_KEY"))
        assertEquals("Некорректный endpoint URL",
            validateAiEndpointConfiguration("https://[", "model-x", "AI_API_KEY"))
        assertEquals("Имя секрета: латинские буквы, цифры и _ (до 128 символов)",
            validateAiEndpointConfiguration("https://api.example.com", "model-x", "bad name"))
    }
}
