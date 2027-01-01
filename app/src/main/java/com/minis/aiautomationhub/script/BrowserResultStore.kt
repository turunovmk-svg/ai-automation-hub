package com.minis.aiautomationhub.script

import java.net.URI
import java.util.ArrayDeque
import java.util.concurrent.atomic.AtomicLong

/**
 * In-memory, bounded audit trail for Browser Manager operations.
 *
 * Deliberately excludes page text, selectors, form values, cookies, query strings and
 * exception details. Only operation, allowlisted profile ID, HTTPS origin and output
 * length are retained so diagnostics can establish what happened without copying
 * authenticated page content into logs or metadata.
 */
data class BrowserResultRecord(
    val id: Long,
    val profileId: String,
    val operation: BrowserOperation,
    val origin: String?,
    val success: Boolean,
    val characterCount: Int,
    val completedAtMillis: Long
)

object BrowserResultStore {
    const val MAX_RECORDS = 100
    private val lock = Any()
    private val nextId = AtomicLong(0L)
    private val records = ArrayDeque<BrowserResultRecord>()

    fun record(
        profileId: String,
        operation: BrowserOperation,
        origin: String?,
        result: BrowserActionResult
    ) {
        val record = BrowserResultRecord(
            id = nextId.incrementAndGet(),
            profileId = if (BrowserProfileCatalog.isKnown(profileId)) profileId else "main",
            operation = operation,
            origin = sanitizeOrigin(origin),
            success = result.success,
            characterCount = if (result.success) result.output.length.coerceAtMost(12_000) else 0,
            completedAtMillis = System.currentTimeMillis()
        )
        synchronized(lock) {
            records.addLast(record)
            while (records.size > MAX_RECORDS) records.removeFirst()
        }
    }

    fun snapshot(): List<BrowserResultRecord> = synchronized(lock) { records.toList() }

    fun clear() = synchronized(lock) { records.clear() }

    private fun sanitizeOrigin(raw: String?): String? {
        if (raw.isNullOrBlank() || raw.length > UrlGuard.MAX_URL_LENGTH) return null
        return runCatching {
            val uri = URI(raw.trim())
            if (!uri.isAbsolute || uri.isOpaque ||
                !uri.scheme.equals("https", ignoreCase = true) ||
                uri.host.isNullOrBlank() || uri.rawUserInfo != null ||
                (uri.port != -1 && uri.port !in 1..65535)
            ) return null
            URI("https", null, uri.host.lowercase(), uri.port, null, null, null).toASCIIString()
        }.getOrNull()
    }
}
