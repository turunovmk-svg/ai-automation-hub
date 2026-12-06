package com.minis.aiautomationhub.integration

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import org.json.JSONObject
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

data class IntegrationCredentials(
    val endpoint: String = "",
    val secret: String
)

/**
 * Device-local encrypted storage for integration credentials.
 * Ciphertext is stored in app-private preferences; the AES key never leaves Android Keystore.
 */
class IntegrationSecretStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(
        "ai_automation_hub_integrations_secure",
        Context.MODE_PRIVATE
    )

    fun isConfigured(id: String): Boolean = load(id)?.secret?.isNotBlank() == true

    fun load(id: String): IntegrationCredentials? {
        val ivText = prefs.getString(key(id, "iv"), null) ?: return null
        val cipherText = prefs.getString(key(id, "ciphertext"), null) ?: return null
        return try {
            val iv = Base64.decode(ivText, Base64.NO_WRAP)
            val encrypted = Base64.decode(cipherText, Base64.NO_WRAP)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(128, iv))
            val json = JSONObject(String(cipher.doFinal(encrypted), Charsets.UTF_8))
            IntegrationCredentials(
                endpoint = json.optString("endpoint"),
                secret = json.optString("secret")
            ).takeIf { it.secret.isNotBlank() }
        } catch (_: Exception) {
            clear(id)
            null
        }
    }

    fun save(id: String, credentials: IntegrationCredentials) {
        require(id.matches(Regex("[a-z0-9_]{1,48}"))) { "Некорректный идентификатор интеграции." }
        require(credentials.secret.isNotBlank()) { "Секрет не может быть пустым." }
        val json = JSONObject()
            .put("endpoint", credentials.endpoint)
            .put("secret", credentials.secret)
            .toString()
            .toByteArray(Charsets.UTF_8)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        val encrypted = cipher.doFinal(json)
        prefs.edit()
            .putString(key(id, "iv"), Base64.encodeToString(cipher.iv, Base64.NO_WRAP))
            .putString(key(id, "ciphertext"), Base64.encodeToString(encrypted, Base64.NO_WRAP))
            .apply()
    }

    fun clear(id: String) {
        prefs.edit().remove(key(id, "iv")).remove(key(id, "ciphertext")).apply()
    }

    private fun key(id: String, suffix: String) = "integration_${id}_${suffix}"

    private fun getOrCreateKey(): SecretKey {
        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (keyStore.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true)
                .build()
        )
        return generator.generateKey()
    }

    private companion object {
        const val KEY_ALIAS = "ai_automation_hub_integrations_v1"
    }
}
