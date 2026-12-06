package com.minis.aiautomationhub.integration

import android.content.Context
import com.minis.aiautomationhub.android.AndroidSecretStore

data class IntegrationCredentials(
    val endpoint: String = "",
    val secret: String
)

/**
 * Integration configuration backed by the same Android Keystore vault used by
 * workflow secret placeholders ({{secret:NAME}}). Both endpoints and credentials
 * are encrypted by AndroidSecretStore; values are never written to logs.
 */
class IntegrationSecretStore(context: Context) {
    private val appContext = context.applicationContext
    private val secrets = AndroidSecretStore(appContext)
    private val aiPrefs = appContext.getSharedPreferences("ai_settings", Context.MODE_PRIVATE)

    fun isConfigured(id: String): Boolean = load(id)?.secret?.isNotBlank() == true

    fun load(id: String): IntegrationCredentials? {
        validateId(id)
        val secret = secrets.get(secretName(id))?.takeIf { it.isNotBlank() } ?: return null
        val endpoint = if (id == "ai_provider") aiPrefs.getString("endpoint", null) ?: secrets.get(endpointName(id)).orEmpty() else secrets.get(endpointName(id)).orEmpty()
        return IntegrationCredentials(endpoint = endpoint, secret = secret)
    }

    fun save(id: String, credentials: IntegrationCredentials) {
        validateId(id)
        require(credentials.secret.isNotBlank()) { "Секрет не может быть пустым." }
        secrets.put(endpointName(id), credentials.endpoint)
        secrets.put(secretName(id), credentials.secret)
        if (id == "ai_provider") aiPrefs.edit()
            .putString("endpoint", credentials.endpoint)
            .putString("secretName", "aiApiKey")
            .apply()
    }

    fun clear(id: String) {
        validateId(id)
        secrets.delete(endpointName(id))
        secrets.delete(secretName(id))
        if (id == "ai_provider") {
            // Keep the legacy AI settings in sync with the encrypted vault. Otherwise
            // the previous endpoint remains active after the user disconnects the provider.
            aiPrefs.edit()
                .remove("endpoint")
                .remove("secretName")
                .apply()
        }
    }

    private fun secretName(id: String): String = when (id) {
        "ai_provider" -> "aiApiKey"
        "telegram" -> "telegramBotToken"
        else -> "integration_${id}_secret"
    }

    private fun endpointName(id: String) = "integration_${id}_endpoint"

    private fun validateId(id: String) {
        require(id.matches(Regex("[a-z0-9_]{1,48}"))) { "Некорректный идентификатор интеграции." }
    }
}
