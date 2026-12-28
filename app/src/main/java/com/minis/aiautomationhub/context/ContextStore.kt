package com.minis.aiautomationhub.context

import java.util.UUID

/**
 * Result type for Context Engine operations (follows IntegrationChecker pattern).
 */
sealed class ContextResult<out T> {
    data class Success<T>(val data: T) : ContextResult<T>()
    data class Error(val code: ContextError, val message: String = code.message) : ContextResult<Nothing>()
}

/**
 * Storage interface for Persistent Context Engine records.
 * Follows the same patterns as ScriptStore (SQLite-backed store).
 */
interface ContextStore {
    /** Save a new record. Returns the saved record with ID assigned. */
    suspend fun save(record: ContextRecord): ContextResult<ContextRecord>

    /** Update an existing record by ID. Fails with StaleRecord if version mismatch. */
    suspend fun update(record: ContextRecord): ContextResult<ContextRecord>

    /** Delete a record by ID. */
    suspend fun delete(id: UUID): ContextResult<Unit>

    /** Get a record by ID. Returns null if not found. */
    suspend fun get(id: UUID): ContextResult<ContextRecord?>

    /** Get a record by its natural key (for dedup). Returns null if not found. */
    suspend fun getByNaturalKey(naturalKey: String): ContextResult<ContextRecord?>

    /** Search records matching a text query with optional filters. */
    suspend fun search(query: String?, filter: ContextQuery?): ContextResult<List<ContextRecord>>

    /** Count total records. */
    suspend fun count(): ContextResult<Long>

    /** Check store health/integrity. */
    suspend fun checkIntegrity(): ContextResult<Boolean>
}
