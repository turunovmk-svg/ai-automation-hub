package com.minis.aiautomationhub.backend

import com.minis.aiautomationhub.script.ModelGson

data class VaultBundle(
    val formatVersion: Int = 1,
    val secrets: Map<String, String> = emptyMap(),
    val settings: Map<String, String> = emptyMap()
)

/** Validate and serialize the only fields permitted in cross-device encrypted backups. */
object VaultBundleCodec {
    const val FORMAT_VERSION = 1
    const val MAX_PLAINTEXT_BYTES = 350_000
    private const val MAX_SECRETS = 500
    private const val MAX_SECRET_VALUE_CHARS = 100_000
    private val secretName = Regex("""[A-Za-z_][A-Za-z0-9_]{0,127}""")
    private val allowedSettings = setOf(
        "theme_mode", "notifications_enabled", "language", "step_timeout_sec", "background_enabled"
    )

    fun encode(bundle: VaultBundle): String {
        require(isValid(bundle)) { "Invalid vault bundle." }
        val json = ModelGson.gson.toJson(bundle)
        require(json.toByteArray(Charsets.UTF_8).size <= MAX_PLAINTEXT_BYTES) { "Vault bundle is too large." }
        return json
    }

    fun decode(json: String): VaultBundle {
        require(json.toByteArray(Charsets.UTF_8).size <= MAX_PLAINTEXT_BYTES) { "Vault bundle is too large." }
        val bundle = ModelGson.gson.fromJson(json, VaultBundle::class.java)
            ?: throw IllegalArgumentException("Invalid vault bundle.")
        require(isValid(bundle)) { "Invalid vault bundle." }
        return bundle
    }

    fun isValid(bundle: VaultBundle): Boolean {
        if (bundle.formatVersion != FORMAT_VERSION || bundle.secrets.size > MAX_SECRETS) return false
        if (bundle.secrets.any { (name, value) ->
                !secretName.matches(name) || value.length > MAX_SECRET_VALUE_CHARS
            }) return false
        if (bundle.settings.keys != allowedSettings) return false
        if (bundle.settings["theme_mode"] !in setOf("system", "light", "dark")) return false
        if (bundle.settings["language"] !in setOf("ru", "en")) return false
        if (bundle.settings["notifications_enabled"] !in setOf("true", "false")) return false
        if (bundle.settings["background_enabled"] !in setOf("true", "false")) return false
        if (bundle.settings["step_timeout_sec"] !in setOf("15", "30", "60")) return false
        return true
    }
}
