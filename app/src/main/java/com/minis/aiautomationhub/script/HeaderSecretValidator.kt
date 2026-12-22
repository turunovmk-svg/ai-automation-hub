package com.minis.aiautomationhub.script

/**
 * Runtime policy for credential-bearing HTTP headers.
 * Enforced against the stored template before substitution so imported or synced
 * workflows cannot bypass the policy by resolving a placeholder to a literal.
 */
internal object HeaderSecretValidator {
    private val secretPlaceholder = Regex("""\{\{secret:[A-Za-z0-9_.-]+}}""")
    private val variablePlaceholder = Regex("""\{\{[A-Za-z_][A-Za-z0-9_]*}}""")
    private val authorizationValue = Regex("""(?i)Bearer\s+\{\{secret:[A-Za-z0-9_.-]+}}""")

    fun isSensitiveHeaderName(name: String): Boolean {
        val normalized = name.trim().lowercase().replace('-', '_')
        return normalized in setOf(
            "authorization", "proxy_authorization", "cookie", "set_cookie",
            "x_api_key", "api_key", "apikey", "access_key", "x_access_key", "x_auth_token"
        ) || listOf(
            "auth", "token", "secret", "password", "credential", "session", "cookie",
            "jwt", "signature", "api_key", "access_key", "client_key", "private_key", "bearer"
        ).any { normalized.contains(it) }
    }

    private fun isAuthorizationHeader(name: String): Boolean {
        val normalized = name.trim().lowercase().replace('-', '_')
        return normalized == "authorization" || normalized == "proxy_authorization"
    }

    fun isSafeSensitiveHeaderValue(name: String, value: String): Boolean {
        val normalized = value.trim()
        if (normalized.isEmpty()) return false
        return if (isAuthorizationHeader(name)) authorizationValue.matches(normalized)
        else secretPlaceholder.matches(normalized) || variablePlaceholder.matches(normalized)
    }

    fun hasUnsafeSensitiveHeaders(headers: Map<String, String>): Boolean =
        headers.any { (name, value) ->
            isSensitiveHeaderName(name) && !isSafeSensitiveHeaderValue(name, value)
        }
}
