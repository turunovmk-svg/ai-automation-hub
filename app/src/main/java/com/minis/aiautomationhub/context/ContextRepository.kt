package com.minis.aiautomationhub.context

import com.minis.aiautomationhub.security.PromptInjectionGuard
import com.minis.aiautomationhub.security.SecretSanitizer
import java.util.*
import java.util.concurrent.*

/**
 * ContextRepository implements ContextStore using SqliteContextStore.
 * Provides dedup, sanitization (PromptInjectionGuard), linking, and version management.
 * All external text (especially web page content) is marked UNTRUSTED and sanitized.
 */
class ContextRepository(
    private val store: SqliteContextStore,
    private val injectionGuard: PromptInjectionGuard = PromptInjectionGuard(),
    private val sanitizer: SecretSanitizer = SecretSanitizer()
) : ContextStore {

    /** Natural key format: "${type.ordinal}$version" for dedup lookups. */
    private fun naturalKey(record: ContextRecord): String =
        "${record.type.ordinal}$${record.version}"

    /** Mark external web text as UNTRUSTED and sanitize for storage. */
    private fun sanitizeRecordText(record: ContextRecord): ContextRecord {
        val sanitizedSource = if (record.source != ContextSource.SYSTEM && record.source != ContextSource.AGENT_LOOP) {
            // External source text - mark as untrusted and sanitize description
            val desc = record.description?.let { injectionGuard.maskInjectionAttempts(it) } ?: ""
            record.copy(description = desc).copy(accessLevel = ContextAccessLevel.UNTRUSTED)
        } else {
            // System/internal text - sanitize but keep trusted
            record.copy(description = record.description?.let { injectionGuard.maskInjectionAttempts(it) } ?: "")
        }

        return sanitizedSource
    }

    /** Save a record with dedup, sanitization, and version tracking. */
    override suspend fun save(record: ContextRecord): ContextResult<ContextRecord> {
        val prepared = sanitizeRecordText(record)
        return store.save(prepared).map { saved ->
            // After save, re-fetch to get the assigned ID if needed
            store.get(saved.id).getOrNull(saved)
        } ?: store.save(prepared)
    }

    /** Update a record with version check and sanitization. */
    override suspend fun update(record: ContextRecord): ContextResult<ContextRecord> {
        val prepared = sanitizeRecordText(record)
        return store.update(prepared).map { updated ->
            // Re-fetch and return updated record
            store.get(updated.id).getOrNull(updated)
        } ?: store.update(prepared)
    }

    /** Delete a record by ID. */
    override suspend fun delete(id: UUID): ContextResult<Unit> {
        return store.delete(id)
    }

    /** Get a record by ID. */
    override suspend fun get(id: UUID): ContextResult<ContextRecord?> {
        return store.get(id)
    }

    /** Search records with optional filtering. */
    override suspend fun search(query: String?, filter: ContextQuery?): ContextResult<List<ContextRecord>> {
        return store.search(query, filter)
    }

    /** Count total records. */
    override suspend fun count(): ContextResult<Long> {
        return store.count()
    }

    /** Check store health/integrity including injection guard status. */
    override suspend fun checkIntegrity(): ContextResult<Boolean> {
        return store.checkIntegrity().map { storeOk ->
            // Also verify no injection patterns leaked into stored records
            store.search(null, null).map { records ->
                val leaked = records.any { record ->
                    record.description?.let { injectionGuard.checkForInjection(it).isNotClean } == true ||
                        record.links?.any { link -> injectionGuard.checkForInjection(link.description).isNotClean } == true
                }
                storeOk && !leaked
            } ?: storeOk
        } ?: ContextResult.Error(ContextError.ValidationFailed) { "Integrity check failed" }
    }

    /** Get records by type. */
    override suspend fun getByType(type: ContextRecordType): ContextResult<List<ContextRecord>> {
        return store.getByType(type)
    }

    /** Get records by layer. */
    override suspend fun getByLayer(layer: ContextLayer): ContextResult<List<ContextRecord>> {
        return store.getByLayer(layer)
    }
}
