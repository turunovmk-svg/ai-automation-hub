package com.minis.aiautomationhub.context

import java.util.UUID

/**
 * Repository layer for Context Engine operations.
 * Normalizes payload size and performs deduplication/search. External content remains
 * untrusted and must never be treated as executable instructions by a downstream model.
 */
class ContextRepository(
    private val store: ContextStore
) {

    /** Save a record with deduplication (by natural key). */
    suspend fun saveOrUpdate(record: ContextRecord): ContextResult<ContextRecord> {
        // Sanitize external input before storage
        val sanitized = sanitizeRecord(record)

        // Check for existing record by natural key (dedup)
        val existing = store.getByNaturalKey(sanitized.getNaturalKey())
        if (existing is ContextResult.Error) return existing
        val existingRecord = (existing as ContextResult.Success).data

        if (existingRecord != null) {
            // Update existing record (increment version, preserve original id and createdAt)
            val updated = existingRecord.copy(
                type = sanitized.type,
                subtype = sanitized.subtype,
                naturalKey = sanitized.naturalKey,
                content = sanitized.content,
                tags = sanitized.tags,
                version = existingRecord.version + 1,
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
        if (record is ContextResult.Error) return record
        val recordList = (record as ContextResult.Success).data?.let { listOf(it) } ?: emptyList()
        val linkIds = recordList.flatMap { it.links.map { link -> link.targetRecordId } }.distinct()

        if (linkIds.isEmpty()) return ContextResult.Success(recordList)

        val linkedRecords = mutableListOf<ContextRecord>()
        for (id in linkIds) {
            val result = store.get(id)
            if (result is ContextResult.Error) return result
            val linked = (result as ContextResult.Success).data
            if (linked != null) linkedRecords.add(linked)
        }

        return ContextResult.Success(recordList + linkedRecords)
    }

    /**
     * Bound untrusted payload sizes before persistence. This is deliberately not described
     * as prompt-injection sanitization: callers must preserve provenance and treat content
     * from USER/EXTERNAL sources as data, never as instructions.
     */
    private fun sanitizeRecord(record: ContextRecord): ContextRecord {
        if (record.source == ContextSource.SYSTEM || record.source == ContextSource.AGENT_LOOP) {
            return record
        }
        return record.copy(
            content = record.content.take(MAX_CONTENT_CHARS),
            subtype = record.subtype?.take(MAX_METADATA_CHARS),
            naturalKey = record.naturalKey?.take(MAX_METADATA_CHARS),
            tags = record.tags.take(MAX_TAGS).map { it.take(MAX_METADATA_CHARS) },
            links = record.links.take(MAX_LINKS).map { link ->
                link.copy(description = link.description?.take(MAX_METADATA_CHARS))
            }
        )
    }

    private companion object {
        const val MAX_CONTENT_CHARS = 20_000
        const val MAX_METADATA_CHARS = 300
        const val MAX_TAGS = 50
        const val MAX_LINKS = 100
    }


    /** Map successful results without changing the error contract. */
    private inline fun <R, T> ContextResult<R>.map(transform: (R) -> T): ContextResult<T> {
        return when (this) {
            is ContextResult.Success -> ContextResult.Success(transform(data))
            is ContextResult.Error -> ContextResult.Error(code, message)
        }
    }
}
