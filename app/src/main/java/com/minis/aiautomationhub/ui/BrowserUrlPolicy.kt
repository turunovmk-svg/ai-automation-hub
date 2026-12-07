package com.minis.aiautomationhub.ui

import java.net.URI

/**
 * Normalizes user-entered browser URLs and rejects non-web schemes and embedded
 * credentials. This policy intentionally permits user-directed private-network
 * destinations; workflow HTTP steps use the stricter SSRF guard instead.
 */
fun normalizeBrowserUrl(raw: String): String? {
    val trimmed = raw.trim()
    if (trimmed.isBlank()) return null
    val candidate = if (trimmed.contains("://")) trimmed else "https://$trimmed"
    val uri = runCatching { URI(candidate) }.getOrNull() ?: return null
    if (!uri.scheme.equals("http", ignoreCase = true) &&
        !uri.scheme.equals("https", ignoreCase = true)
    ) return null
    if (uri.host.isNullOrBlank() || uri.rawUserInfo != null) return null
    return runCatching { uri.normalize().toASCIIString() }.getOrNull()
}
