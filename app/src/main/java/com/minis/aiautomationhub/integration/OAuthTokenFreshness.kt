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

/**
 * Convert provider lifetime seconds to an absolute timestamp without overflow.
 * Null means missing, invalid, or out-of-range expiry metadata.
 */
internal fun tokenExpiryTimestamp(nowMillis: Long, expiresInSeconds: Long): Long? {
    if (nowMillis < 0L || expiresInSeconds <= 0L) return null
    if (expiresInSeconds > (Long.MAX_VALUE - nowMillis) / 1000L) return null
    return nowMillis + expiresInSeconds * 1000L
}
