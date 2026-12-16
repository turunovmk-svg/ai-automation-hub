package com.minis.aiautomationhub.script

import java.net.URI

private val secretTemplate = Regex("""\{\{\s*([^{}]+?)\s*}}""")
private val sensitiveBodyField = Regex(
    """(?i)["']?(?:[a-z0-9]+[_-])*(?:access[_-]?token|refresh[_-]?token|api[_-]?key|access[_-]?key|client[_-]?secret|session[_-]?id|password|passwd|authorization|proxy[_-]?authorization|auth[_-]?token|cookie|set[_-]?cookie|session|credential|signature)["']?\s*[:=]\s*["']?[^"'&\s,}]+"""
)

private val sensitiveNames = setOf(
    "authorization", "proxy_authorization", "token", "access_token", "refresh_token",
    "secret", "client_secret", "password", "api_key", "access_key", "cookie",
    "set_cookie", "session", "credential", "signature"
)

private fun hasLiteralSensitiveUrlPath(rawUrl: String): Boolean {
    val uri = runCatching { URI(rawUrl) }.getOrNull() ?: return false
    val path = uri.path.orEmpty()
    if (Regex("""(?i)/bot[0-9]{6,}:[A-Za-z0-9_-]{20,}""").containsMatchIn(path)) return true
    val segments = uri.path.orEmpty().split('/').filter { it.isNotBlank() }
    for (index in 0 until (segments.size - 1).coerceAtLeast(0)) {
        val name = segments[index]
        val value = segments[index + 1]
        if (isSensitiveCredentialName(name) && value.isNotBlank() &&
            !value.matches(Regex("""(?i)\{\{\s*secret:[A-Za-z0-9_.-]+}}"""))
        ) return true
    }
    return false
}

private fun isSensitiveCredentialName(raw: String): Boolean {
    // Canonicalize camelCase, separators and bracketed/namespaced forms consistently.
    val camelSeparated = raw.trim().replace(Regex("([a-z0-9])([A-Z])")) { match ->
        "${match.groupValues[1]}_${match.groupValues[2]}"
    }
    val normalized = camelSeparated.lowercase()
        .replace(Regex("[^a-z0-9]+"), "_")
        .trim('_')
    // Some APIs use XApiKey/XAccessKey without a separator after the X prefix.
    val candidates = listOf(normalized, normalized.removePrefix("x_"), normalized.removePrefix("x"))
    return candidates.any { candidate ->
        candidate in sensitiveNames ||
            Regex("""(?:^|_)(?:token|secret|password|passwd|api_key|access_key|authorization|cookie|session|credential|signature)(?:$|_)""")
                .containsMatchIn(candidate)
    }
}

internal fun hasSecretDerivedSubstitution(
    template: String,
    isSecretDerived: (String) -> Boolean
): Boolean = secretTemplate.findAll(template).any { match ->
    val expression = match.groupValues[1].trim()
    expression.startsWith("secret:", ignoreCase = true) ||
        (expression.isNotBlank() && isSecretDerived(expression))
}

/** URLs are a poor secret transport even over HTTPS: they may enter browser history, logs or Referer headers. */
internal fun containsSensitiveUrlCredential(rawUrl: String): Boolean {
    val rawQuery = runCatching { URI(rawUrl).rawQuery }.getOrNull().orEmpty()
    return rawQuery.split('&').any { part ->
        val name = part.substringBefore('=')
        val value = part.substringAfter('=', "")
        value.isNotBlank() && isSensitiveCredentialName(
            runCatching { java.net.URLDecoder.decode(name, "UTF-8") }.getOrDefault(name)
        )
    }
}

/**
 * Plain HTTP is permitted only for requests that do not carry credentials or
 * secret-derived data. This is evaluated after substitutions, while template
 * inspection preserves taint information that is no longer visible afterward.
 */
internal fun requiresHttpsForSensitiveHttpRequest(
    resolvedUrl: String,
    body: String?,
    headers: Map<String, String>,
    query: Map<String, String>,
    containsSecretDerivedSubstitution: Boolean
): Boolean {
    val scheme = runCatching { URI(resolvedUrl).scheme?.lowercase() }.getOrNull()
    if (scheme != "http") return false
    if (containsSecretDerivedSubstitution) return true
    if (hasLiteralSensitiveUrlPath(resolvedUrl)) return true
    if (headers.any { (name, value) -> value.isNotBlank() && isSensitiveCredentialName(name) }) return true
    if (query.any { (name, value) -> value.isNotBlank() && isSensitiveCredentialName(name) }) return true
    val parsedUrl = runCatching { URI(resolvedUrl) }.getOrNull()
    val rawPath = parsedUrl?.rawPath.orEmpty()
    if (Regex("""(?i)/bot[0-9]{6,}:[A-Za-z0-9_-]{20,}""").containsMatchIn(rawPath) ||
        Regex("""(?i)/(?:access[_-]?token|refresh[_-]?token|api[_-]?key|secret|password)/[^/?#]+""")
            .containsMatchIn(rawPath)
    ) return true
    val rawQuery = parsedUrl?.rawQuery.orEmpty()
    if (rawQuery.split('&').any { part ->
        val name = part.substringBefore('=')
        val value = part.substringAfter('=', "")
        value.isNotBlank() && isSensitiveCredentialName(
            runCatching { java.net.URLDecoder.decode(name, "UTF-8") }.getOrDefault(name)
        )
    }) return true
    return body?.let { sensitiveBodyField.containsMatchIn(it) } == true
}
