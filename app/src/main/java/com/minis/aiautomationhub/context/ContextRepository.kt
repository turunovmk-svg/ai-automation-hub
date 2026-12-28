package com.minis.aiautomationhub.context

import com.minis.aiautomationhub.security.PromptInjectionGuard
import com.minis.aiautomationhub.security.SecurityGuard
import java.util.UUID

/**
 * Repository layer for Context Engine operations.
 * Combines ContextStore with deduplication, search, validation, and provenance tracking.
 */
class ContextRepository(
    private val store: ContextStore,
    private val securityGuard: SecurityGuard? = null,
    private val injectionGuard: PromptInjectionGuard = PromptInjectionGuard
) {

    /** Save a record with deduplication (by natural key). */
    suspend fun saveOrUpdate(record: ContextRecord): ContextResult<ContextRecord> {
        // Sanitize external input before storage
        val sanitized = sanitizeRecord(record)

        // Check for existing record by natural key (dedup)
        val existing = store.getByNaturalKey(record.getNaturalKey())
        val existingRecord = if (existing is ContextResult.Success) existing.data else null

        if (existingRecord != null) {
            // Update existing record (increment version, preserve original id and createdAt)
            val updated = existingRecord.copy(
                type = sanitized.type,
                subtype = sanitized.subtype,
                naturalKey = sanitized.naturalKey,
                content = sanitized.content,
                tags = sanitized.tags,
                version = sanitized.version + 1,
                updatedAt = sanitized.updatedAt,
                expiresAt = sanitized.expiresAt,
                confidence = sanitized.confidence,
                isActive = sanitized.isActive,
                source = sanitized.source,
                accessLevel = sanitized.accessLevel,
                links = sanitized.links
            )
            return store.update(updated)
        }

        // New record
        return store.save(sanitized)
    }

    /** Get record by ID. */
    suspend fun getRecord(id: UUID): ContextResult<ContextRecord?> {
        return store.get(id)
    }

    /** Delete record by ID. */
    suspend fun deleteRecord(id: UUID): ContextResult<Unit> {
        return store.delete(id)
    }

    /** Search records matching query with optional filters. */
    suspend fun searchRecords(query: String?, filter: ContextQuery?): ContextResult<List<ContextRecord>> {
        return store.search(query, filter)
    }

    /** Get active (non-stale, non-expired) records matching filter. */
    suspend fun getActiveRecords(filter: ContextQuery?): ContextResult<List<ContextRecord>> {
        val activeFilter = filter?.copy(isActive = true) ?: ContextQuery(isActive = true)
        val result = store.search(null, activeFilter)
        return result.map { records ->
            records.filter { !it.isStale() }
        }
    }

    /** Count total records. */
    suspend fun countRecords(): ContextResult<Long> {
        return store.count()
    }

    /** Check store integrity. */
    suspend fun checkIntegrity(): ContextResult<Boolean> {
        return store.checkIntegrity()
    }

    /** Get records by type. */
    suspend fun getByType(type: ContextRecordType): ContextResult<List<ContextRecord>> {
        return store.search(null, ContextQuery(types = listOf(type)))
    }

    /** Get records by layer. */
    suspend fun getByLayer(layer: ContextLayer): ContextResult<List<ContextRecord>> {
        return store.search(null, ContextQuery(layers = listOf(layer)))
    }

    /** Get links from/to a record */
    suspend fun getLinkedRecords(recordId: UUID): ContextResult<List<ContextRecord>> {
        val record = store.get(recordId)
        val recordList = if (record is ContextResult.Success) record.data?.let { listOf(it) } ?: emptyList() else emptyList()
        val linkIds = recordList.flatMap { it.links.map { it.targetRecordId } }

        if (linkIds.isEmpty()) return ContextResult.Success(recordList)

        // Fetch each linked record
        val linkedRecords = mutableListOf<ContextRecord>()
        for (id in linkIds) {
            val result = store.get(id)
            if (result is ContextResult.Success && result.data != null) {
                linkedRecords.add(result.data!!)
            }
        }

        return ContextResult.Success(recordList + linkedRecords)
    }

    /** Sanitize record before storage - remove suspicious patterns from external input */
    private fun sanitizeRecord(record: ContextRecord): ContextRecord {
        if (record.source != ContextSource.SYSTEM && record.source != ContextSource.AGENT_LOOP) {
            // Sanitize links descriptions and any text fields
            val sanitizedLinks = record.links.map { link ->
                val safeDesc = injectionGuard.maskInjectionAttempts(link.description ?: "")
                link.copy(description = if (safeDesc.isBlank()) null else safeDesc)
            }
            val safeContent = injectionGuard.maskInjectionAttempts(record.content)
            val safeSubtype = record.subtype?.let(injectionGuard::maskInjectionAttempts)
            val safeTags = record.tags.map(injectionGuard::maskInjectionAttempts).filter { it.isNotBlank() }

            return record.copy(
                content = safeContent,
                subtype = safeSubtype,
                tags = safeTags,
                links = sanitizedLinks
            )
        }
        return record
    }

    /** Map successful results without changing the error contract. */
    private inline fun <R, T> ContextResult<R>.map(transform: (R) -> T): ContextResult<T> {
        return when (this) {
            is ContextResult.Success -> ContextResult.Success(transform(data))
            is ContextResult.Error -> ContextResult.Error(code, message)
        }
    }
}
