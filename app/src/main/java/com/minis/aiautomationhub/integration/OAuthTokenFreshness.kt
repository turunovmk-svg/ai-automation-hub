package com.minis.aiautomationhub.integration

/**
 * Treat access-token freshness as proven only when a valid expiry is known
 * and there is more than one minute of lifetime remaining. Missing/corrupt
 * expiry metadata must not turn a stale token into a permanent session.
 */
internal fun isAccessTokenFresh(expiresAtMillis: Long?, nowMillis: Long): Boolean {
    if (expiresAtMillis == null || nowMillis < 0L) return false
    // Avoid subtraction overflow when parsing malformed persisted metadata.
    return expiresAtMillis > nowMillis && expiresAtMillis - nowMillis > 60_000L
}
