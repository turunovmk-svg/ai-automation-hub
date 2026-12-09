package com.minis.aiautomationhub.script

import org.junit.Assert.assertEquals
import org.junit.Test

class SecretStoreTest {
    @Test
    fun `replaceAll removes stale secrets and retains only replacement values`() {
        val store = InMemorySecretStore(mapOf("OLD_TOKEN" to "old", "KEEP" to "previous"))
        store.replaceAll(mapOf("BOT_TOKEN" to "new-token", "API_KEY" to "new-key"))

        assertEquals(setOf("BOT_TOKEN", "API_KEY"), store.names().toSet())
        assertEquals("new-token", store.get("BOT_TOKEN"))
        assertEquals("new-key", store.get("API_KEY"))
    }

    @Test
    fun `replaceAll with empty map clears the secret set`() {
        val store = InMemorySecretStore(mapOf("BOT_TOKEN" to "value"))
        store.replaceAll(emptyMap())

        assertEquals(emptyList<String>(), store.names())
    }
}
