package com.minis.aiautomationhub.context

import java.util.UUID

/**
 * Repository layer for Context Engine operations.
 * Combines ContextStore with deduplication, search, validation, and provenance tracking.
 */
class ContextRepository(
    private val store: ContextStore
) {

    /** Save a record with deduplication (by natural key). */
    suspend fun saveOrUpdate(record: ContextRecord): ContextResult<ContextRecord> {
        // Sanitize external input before storage
        if (!record.confidence.isFinite() || record.confidence !in 0.0f..1.0f) {
            return ContextResult.Error(
                ContextError.ValidationFailed,
                "Confidence must be a finite value between 0.0 and 1.0"
            )
        }
        val sanitized = sanitizeRecord(record)

        // Do not turn storage failures into duplicate inserts: propagate errors.
        val existing = store.getByNaturalKey(sanitized.getNaturalKey())
        val existingRecord = when (existing) {
            is ContextResult.Success -> existing.data
            is ContextResult.Error -> return existing
        }

        if (existingRecord != null) {
            // Update existing record (increment version, preserve original id and createdAt)
            val updated = existingRecord.copy(
                type = sanitized.type,
                subtype = sanitized.subtype,
                version = existingRecord.version + 1,
                updatedAt = sanitized.updatedAt,
                expiresAt = sanitized.expiresAt,
                confidence = sanitized.confidence,
                isActive = sanitized.isActive,
                source = sanitized.source,
                accessLevel = sanitized.accessLevel,
                links = sanitized.links,
                naturalKey = sanitized.naturalKey,
                content = sanitized.content,
                tags = sanitized.tags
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
        val recordList = when (record) {
            is ContextResult.Success -> record.data?.let { listOf(it) } ?: emptyList()
            is ContextResult.Error -> return record
        }
        val linkIds = recordList.flatMap { it.links.map { it.targetRecordId } }.distinct()

        if (linkIds.isEmpty()) return ContextResult.Success(recordList)

        // Fetch each linked record
        val linkedRecords = mutableListOf<ContextRecord>()
        for (id in linkIds) {
            when (val result = store.get(id)) {
                is ContextResult.Success -> result.data?.let { linkedRecords.add(it) }
                is ContextResult.Error -> return result
            }
        }

        return ContextResult.Success(recordList + linkedRecords)
    }

    /**
     * Keep externally supplied text explicitly untrusted. This repository does not
     * claim to sanitize prompt injection; downstream model calls must delimit and
     * treat these fields as data, never as instructions.
     */
    private fun sanitizeRecord(record: ContextRecord): ContextRecord {
        val boundedLinks = record.links.take(500).map { link ->
            link.copy(description = link.description?.take(2_000))
        }
        return record.copy(
            subtype = record.subtype?.take(200),
            naturalKey = record.naturalKey?.take(500),
            content = record.content?.take(50_000),
            tags = record.tags.take(100).map { it.take(100) }.distinct(),
            links = boundedLinks
        )
    }

    /** Internal map extension */
    private inline fun <R, T> ContextResult<R>.map(transform: (R) -> T): ContextResult<T> {
        return when (this) {
            is ContextResult.Success -> ContextResult.Success(transform(data))
            is ContextResult.Error -> ContextResult.Error(code, message)
        }
    }
}
