package com.minis.aiautomationhub.integration

import com.minis.aiautomationhub.script.InMemorySecretStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class OAuthAwareSecretStoreTest {
    @Test
    fun xAccessTokenUsesRefreshAwareProvider() {
        val delegate = InMemorySecretStore(mapOf(
            OAuthAwareSecretStore.X_ACCESS_TOKEN_SECRET to "expired-token",
            "ordinary-secret" to "ordinary-value"
        ))
        val store = OAuthAwareSecretStore(delegate) { "refreshed-token" }

        assertEquals("refreshed-token", store.get(OAuthAwareSecretStore.X_ACCESS_TOKEN_SECRET))
        assertEquals("ordinary-value", store.get("ordinary-secret"))
    }

    @Test
    fun expiredXTokenIsNotSilentlyReusedWhenRefreshFails() {
        val delegate = InMemorySecretStore(mapOf(
            OAuthAwareSecretStore.X_ACCESS_TOKEN_SECRET to "expired-token"
        ))
        val store = OAuthAwareSecretStore(delegate) { null }

        assertNull(store.get(OAuthAwareSecretStore.X_ACCESS_TOKEN_SECRET))
    }

    @Test
    fun nonXSecretsRemainAvailableWhenXRefreshIsUnavailable() {
        val delegate = InMemorySecretStore(mapOf("telegramBotToken" to "bot-token"))
        val store = OAuthAwareSecretStore(delegate) { null }

        assertEquals("bot-token", store.get("telegramBotToken"))
    }
}
