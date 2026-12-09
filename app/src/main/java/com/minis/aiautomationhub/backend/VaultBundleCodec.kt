package com.minis.aiautomationhub.backend

import com.google.gson.GsonBuilder
import java.net.URI

data class VaultBundle(
    val formatVersion: Int = 2,
    val secrets: Map<String, String> = emptyMap(),
    val settings: Map<String, String> = emptyMap()
)

/** Validate and serialize the only fields permitted in cross-device encrypted backups. */
object VaultBundleCodec {
    const val FORMAT_VERSION = 2
    const val MAX_PLAINTEXT_BYTES = 350_000
    private const val MAX_SECRETS = 500
    private const val MAX_SECRET_VALUE_CHARS = 100_000
    private const val MAX_TOTAL_SECRET_BYTES = 100_000
    private val gson = GsonBuilder().disableHtmlEscaping().create()
    private val secretName = Regex("""[A-Za-z_][A-Za-z0-9_]{0,127}""")
    private val legacySettings = setOf(
        "theme_mode", "notifications_enabled", "language", "step_timeout_sec", "background_enabled"
    )
    private val allowedSettings = legacySettings + setOf(
        "ai_base_url", "ai_model", "ai_secret_name", "backend_base_url"
    )

    fun encode(bundle: VaultBundle): String {
        require(bundle.formatVersion == FORMAT_VERSION && isValid(bundle)) { "Invalid vault bundle." }
        val json = gson.toJson(bundle)
        require(json.toByteArray(Charsets.UTF_8).size <= MAX_PLAINTEXT_BYTES) { "Vault bundle is too large." }
        return json
    }

    fun decode(json: String): VaultBundle {
        require(json.toByteArray(Charsets.UTF_8).size <= MAX_PLAINTEXT_BYTES) { "Vault bundle is too large." }
        val parsed = gson.fromJson(json, VaultBundle::class.java)
            ?: throw IllegalArgumentException("Invalid vault bundle.")
        if (parsed.formatVersion == 1) {
            require(isValidLegacyV1(parsed)) { "Invalid legacy vault bundle." }
            val migratedSettings = parsed.settings + mapOf(
                "ai_base_url" to "",
                "ai_model" to "",
                "ai_secret_name" to "AI_API_KEY",
                "backend_base_url" to ""
            )
            return parsed.copy(formatVersion = FORMAT_VERSION, settings = migratedSettings)
                .also { require(isValid(it)) { "Invalid migrated vault bundle." } }
        }
        require(isValid(parsed)) { "Invalid vault bundle." }
        return parsed
    }

    fun isValid(bundle: VaultBundle): Boolean {
        return try {
            if (bundle.formatVersion != FORMAT_VERSION || bundle.settings.keys != allowedSettings) return false
            if (!validSecrets(bundle.secrets)) return false
            if (!validCommonSettings(bundle.settings)) return false
            if (!validAiBaseUrl(bundle.settings["ai_base_url"].orEmpty())) return false
            if (bundle.settings["ai_model"].orEmpty().length > 256 ||
                bundle.settings["ai_model"].orEmpty().any { it.code < 0x20 }) return false
            if (!secretName.matches(bundle.settings["ai_secret_name"].orEmpty())) return false
            if (!validBackendBaseUrl(bundle.settings["backend_base_url"].orEmpty())) return false
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun isValidLegacyV1(bundle: VaultBundle): Boolean = try {
        bundle.formatVersion == 1 &&
            bundle.settings.keys == legacySettings &&
            validSecrets(bundle.secrets) &&
            validCommonSettings(bundle.settings)
    } catch (_: Exception) {
        false
    }

    private fun validSecrets(secrets: Map<String, String>): Boolean {
        if (secrets.size > MAX_SECRETS) return false
        var totalSecretBytes = 0L
        for ((name, value) in secrets) {
            if (!secretName.matches(name) || value == null || value.length > MAX_SECRET_VALUE_CHARS) return false
            if (value.any { it.code < 0x20 && it !in setOf('\n', '\r', '\t') }) return false
            totalSecretBytes += name.toByteArray(Charsets.UTF_8).size + value.toByteArray(Charsets.UTF_8).size
            if (totalSecretBytes > MAX_TOTAL_SECRET_BYTES) return false
        }
        return true
    }

    private fun validCommonSettings(settings: Map<String, String>): Boolean =
        settings["theme_mode"] in setOf("system", "light", "dark") &&
            settings["language"] in setOf("ru", "en") &&
            settings["notifications_enabled"] in setOf("true", "false") &&
            settings["background_enabled"] in setOf("true", "false") &&
            settings["step_timeout_sec"] in setOf("15", "30", "60")

    private fun validAiBaseUrl(value: String): Boolean {
        if (value.isBlank()) return true
        if (value.length > 2048) return false
        val uri = runCatching { URI(value.trim()) }.getOrNull() ?: return false
        return (uri.scheme.equals("https", true) || uri.scheme.equals("http", true)) &&
            !uri.host.isNullOrBlank() && uri.userInfo == null && uri.query == null && uri.fragment == null &&
            (uri.port == -1 || uri.port in 1..65535)
    }

    private fun validBackendBaseUrl(value: String): Boolean {
        if (value.isBlank()) return true
        if (value.length > 2048) return false
        val uri = runCatching { URI(value.trim()) }.getOrNull() ?: return false
        return uri.scheme.equals("https", true) && !uri.host.isNullOrBlank() &&
            uri.userInfo == null && uri.query == null && uri.fragment == null &&
            (uri.port == -1 || uri.port in 1..65535)
    }
}
