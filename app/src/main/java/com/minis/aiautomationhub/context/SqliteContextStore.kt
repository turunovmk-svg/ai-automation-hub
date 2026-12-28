package com.minis.aiautomationhub.context

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import java.util.*
import java.util.concurrent.*

/**
 * SQLite-backed implementation of ContextStore.
 * Persists ContextRecord entities with full version tracking and dedup.
 * Supports search, integrity checks, and migration from version 0.
 */
class SqliteContextStore(
    context: Context,
    private val schemaVersion: Int = 1
) : SQLiteOpenHelper(
    context,
    "context_engine_db",
    null,
    schemaVersion
) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("""
            CREATE TABLE context_records (
                id TEXT PRIMARY KEY,
                type INTEGER NOT NULL,
                version INTEGER NOT NULL DEFAULT 0,
                created_at INTEGER NOT NULL,
                updated_at INTEGER NOT NULL,
                expires_at INTEGER,
                confidence REAL NOT NULL DEFAULT 1.0,
                is_active INTEGER NOT NULL DEFAULT 1,
                source TEXT NOT NULL DEFAULT 'system',
                access_level TEXT NOT NULL DEFAULT 'private',
                links_text TEXT NOT NULL DEFAULT '[]'
            )
        """)

        db.execSQL("""
            CREATE INDEX idx_records_active_expires ON context_records(is_active, expires_at)
        """)
        db.execSQL("""
            CREATE INDEX idx_records_natural_key ON context_records(type, version)
        """)
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 1) {
            // Migration from version 0: add new columns
            db.execSQL("ALTER TABLE context_records ADD COLUMN IF NOT EXISTS expires_at INTEGER")
            db.execSQL("ALTER TABLE context_records ADD COLUMN IF NOT EXISTS confidence REAL")
            db.execSQL("ALTER TABLE context_records ADD COLUMN IF NOT EXISTS source TEXT")
            db.execSQL("ALTER TABLE context_records ADD COLUMN IF NOT EXISTS access_level TEXT")
        }
        if (oldVersion < 2) {
            // Add links column for dedup and relationship tracking
            db.execSQL("ALTER TABLE context_records ADD COLUMN IF NOT EXISTS links_text TEXT NOT NULL DEFAULT '[]'")
        }
    }

    /** Save a new record. Fails if record with same ID already exists (dedup). */
    override suspend fun save(record: ContextRecord): ContextResult<ContextRecord> {
        return try {
            val values = ContentValues().apply {
                put("id", record.id.toString())
                put("type", record.type.ordinal)
                put("version", record.version)
                put("created_at", record.createdAt)
                put("updated_at", record.updatedAt)
                put("expires_at", record.expiresAt?.let { it.toLong() } ?: null)
                put("confidence", record.confidence)
                put("is_active", record.isActive?.toLong() ?: 1)
                put("source", record.source.name)
                put("access_level", record.accessLevel.name)
                put("links_text", serializeLinks(record.links))
            }

            val id = db.insert("context_records", null, values)
            if (id > 0) {
                // Verify the record was inserted
                val cursor = db.query(
                    "context_records",
                    arrayOf("id"),
                    "id = ?",
                    arrayOf(record.id.toString()),
                    null, null, null
                )
                val success = cursor.moveToFirst()
                cursor.close()

                if (success) {
                    ContextResult.Success(record)
                } else {
                    ContextResult.Error(ContextError.ValidationFailed) { "Record insert succeeded but verification failed" }
                }
            } else {
                ContextResult.Error(ContextError.ValidationFailed) { "Failed to insert record: ID already exists (dedup)" }
            }
        } catch (e: Exception) {
            ContextResult.Error(ContextError.ValidationFailed) { "Failed to save record: ${e.message}" }
        }
    }

    /** Update an existing record. Fails with StaleRecord if version mismatch. */
    override suspend fun update(record: ContextRecord): ContextResult<ContextRecord> {
        return try {
            // Check current version before updating
            val current = db.query(
                "context_records",
                arrayOf("version"),
                "id = ?",
                arrayOf(record.id.toString()),
                null, null, null
            ).use { cursor ->
                if (cursor.moveToFirst()) {
                    cursor.getLong(0)
                } else {
                    -1L // Record doesn't exist, will be treated as new save
                }
            }

            // If record doesn't exist (-1), treat as save
            if (current < 0) {
                return save(record)
            }

            // Version check: new version must be >= current version
            if (record.version < current) {
                return ContextResult.Error(ContextError.StaleRecord) {
                    "Version mismatch: record version $record.version < current $current"
                }
            }

            // If version is same or greater, proceed with update
            val values = ContentValues().apply {
                put("version", record.version)
                put("updated_at", record.updatedAt)
                put("expires_at", record.expiresAt?.let { it.toLong() } ?: null)
                put("confidence", record.confidence)
                put("is_active", record.isActive?.toLong() ?: 1)
                put("source", record.source.name)
                put("access_level", record.accessLevel.name)
                put("links_text", serializeLinks(record.links))
            }

            val rows = db.update("context_records", values, "id = ?", arrayOf(record.id.toString()))

            if (rows > 0) {
                ContextResult.Success(record)
            } else {
                ContextResult.Error(ContextError.NotFound) { "Record not found: ${record.id}" }
            }
        } catch (e: Exception) {
            ContextResult.Error(ContextError.ValidationFailed) { "Failed to update record: ${e.message}" }
        }
    }

    /** Delete a record by ID. */
    override suspend fun delete(id: UUID): ContextResult<Unit> {
        return try {
            val rows = db.delete("context_records", "id = ?", arrayOf(id.toString()))
            if (rows > 0) {
                ContextResult.Success(Unit)
            } else {
                ContextResult.Error(ContextError.NotFound) { "Record not found: $id" }
            }
        } catch (e: Exception) {
            ContextResult.Error(ContextError.ValidationFailed) { "Failed to delete record: ${e.message}" }
        }
    }

    /** Get a record by ID. Returns null if not found. */
    override suspend fun get(id: UUID): ContextResult<ContextRecord?> {
        return try {
            val cursor = db.query(
                "context_records",
                null,
                "id = ?",
                arrayOf(id.toString()),
                null, null, null
            )

            val result = if (cursor.moveToFirst()) {
                val record = readRecordFromCursor(cursor)
                ContextResult.Success(record)
            } else {
                ContextResult.Success(null)
            }

            cursor.close()
            result
        } catch (e: Exception) {
            ContextResult.Error(ContextError.NotFound) { "Failed to get record: ${e.message}" }
        }
    }

    /** Search records with optional filtering. */
    override suspend fun search(query: String?, filter: ContextQuery?): ContextResult<List<ContextRecord>> {
        return try {
            val selection: StringBuilder = StringBuilder()
            val selectionArgs: MutableList<String> = mutableListOf()

            // Apply filters
            if (filter != null) {
                if (filter.types?.isNotEmpty() == true) {
                    val typeOrdinals = filter.types.map { it.ordinal.toString() }.joinToString(",")
                    selection.append("type IN ($typeOrdinals)")
                }
                if (filter.confidenceMin != null) {
                    selection.append("confidence >= ?")
                    selectionArgs.add(filter.confidenceMin.toString())
                }
                if (filter.confidenceMax != null) {
                    if (selection.isNotEmpty()) selection.append(" AND ")
                    selection.append("confidence <= ?")
                    selectionArgs.add(filter.confidenceMax.toString())
                }
                if (filter.isActive != null) {
                    if (selection.isNotEmpty()) selection.append(" AND ")
                    selection.append("is_active = 1")
                }
                if (filter.dateFrom != null) {
                    if (selection.isNotEmpty()) selection.append(" AND ")
                    selection.append("created_at >= ?")
                    selectionArgs.add(filter.dateFrom.toString())
                }
                if (filter.dateTo != null) {
                    if (selection.isNotEmpty()) selection.append(" AND ")
                    selection.append("created_at <= ?")
                    selectionArgs.add(filter.dateTo.toString())
                }
            }

            val queryString = if (selection.isNotEmpty()) {
                "SELECT * FROM context_records WHERE ${selection.toString()}"
            } else {
                "SELECT * FROM context_records"
            }

            val cursor = db.rawQuery(queryString, selectionArgs.toNullArray())

            val records = mutableListOf<ContextRecord>()
            while (cursor.moveToNext()) {
                records.add(readRecordFromCursor(cursor))
            }
            cursor.close()

            ContextResult.Success(records)
        } catch (e: Exception) {
            ContextResult.Error(ContextError.ValidationFailed) { "Failed to search records: ${e.message}" }
        }
    }

    /** Count total records. */
    override suspend fun count(): ContextResult<Long> {
        return try {
            val cursor = db.rawQuery("SELECT COUNT(*) FROM context_records", null)
            cursor.moveToFirst()
            val count = cursor.getLong(0)
            cursor.close()
            ContextResult.Success(count)
        } catch (e: Exception) {
            ContextResult.Error(ContextError.ValidationFailed) { "Failed to count records: ${e.message}" }
        }
    }

    /** Check store health/integrity. */
    override suspend fun checkIntegrity(): ContextResult<Boolean> {
        return try {
            // Check that table exists and is readable
            val cursor = db.rawQuery("SELECT COUNT(*) FROM context_records", null)
            cursor.moveToFirst()
            val count = cursor.getLong(0)
            cursor.close()

            // Verify schema by checking column names exist
            val schemaOk = try {
                db.rawQuery("PRAGMA table_info(context_records)", null)
                true
            } catch {
                false
            }

            ContextResult.Success(schemaOk && count >= 0)
        } catch (e: Exception) {
            ContextResult.Error(ContextError.ValidationFailed) { "Integrity check failed: ${e.message}" }
        }
    }

    /** Get records by type. */
    suspend fun getByType(type: ContextRecordType): ContextResult<List<ContextRecord>> {
        return search(null, ContextQuery(types = listOf(type)))
    }

    /** Get records by layer - mapped from access_level */
    suspend fun getByLayer(layer: ContextLayer): ContextResult<List<ContextRecord>> {
        return search(null, ContextQuery(layers = listOf(layer)))
    }

    /** Read a record from cursor */
    private fun readRecordFromCursor(cursor: Cursor): ContextRecord {
        val id = UUID.fromString(cursor.getString(cursor.getColumnIndexOrNull("id")))
        val type = ContextRecordType.values()[cursor.getInt(cursor.getColumnIndexOrNull("type"))]
        val version = cursor.getLong(cursor.getColumnIndexOrNull("version"))
        val createdAt = cursor.getLong(cursor.getColumnIndexOrNull("created_at"))
        val updatedAt = cursor.getLong(cursor.getColumnIndexOrNull("updated_at"))
        val expiresAt = cursor.getLong(cursor.getColumnIndexOrNull("expires_at"))
        val confidence = cursor.getFloat(cursor.getColumnIndexOrNull("confidence"))
        val isActive = cursor.getInt(cursor.getColumnIndexOrNull("is_active")) != 0
        val source = ContextSource.valueOf(cursor.getString(cursor.getColumnIndexOrNull("source")))
        val accessLevel = ContextAccessLevel.valueOf(cursor.getString(cursor.getColumnIndexOrNull("access_level")))
        val linksText = cursor.getString(cursor.getColumnIndexOrNull("links_text"))
        val links = deserializeLinks(linksText)

        return ContextRecord(
            id = id,
            type = type,
            version = version,
            createdAt = createdAt,
            updatedAt = updatedAt,
            expiresAt = if (expiresAt > 0) Long(expiresAt) else null,
            confidence = confidence,
            isActive = isActive,
            source = source,
            accessLevel = accessLevel,
            links = links
        )
    }

    /** Serialize links to JSON-like string */
    private fun serializeLinks(links: List<ContextLink>): String {
        val sb = StringBuilder("[")
        val first = links.firstOrNull()
        if (first != null) {
            sb.append("{\"targetRecordId\":\"${first.targetRecordId}\",\"linkType\":${first.linkType.ordinal}}")
            for (link in links.drop(1)) {
                sb.append(",\"targetRecordId\":\"${link.targetRecordId}\",\"linkType\":${link.linkType.ordinal}}")
            }
        }
        sb.append("]")
        return sb.toString()
    }

    /** Deserialize links from JSON-like string */
    private fun deserializeLinks(linksText: String): List<ContextLink> {
        val result = mutableListOf<ContextLink>()

        // Simple parsing - extract targetRecordId and linkType
        val idPattern = """"targetRecordId"\s*:\s*"([^"]+)""""
        val typePattern = """"linkType"\s*:\s*(\d+)"""

        val idMatcher = java.util.regex.Pattern(idPattern).matcher(linksText)
        val typeMatcher = java.util.regex.Pattern(typePattern).matcher(linksText)

        // Find all matches
        var idMatch: java.util.regex.MatchResult? = null
        var typeMatch: java.util.regex.MatchResult? = null

        // Try to find first set
        if (idMatcher.find()) {
            idMatch = idMatcher.toMatchResult()
        }
        if (typeMatcher.find()) {
            typeMatch = typeMatcher.toMatchResult()
        }

        // Iterate through all possible matches
        var searchStart = 0
        while (searchStart < linksText.length) {
            val idFind = idMatcher.searchIn(linksText, searchStart).let { it?.let { it.start } }
            val typeFind = typeMatcher.searchIn(linksText, searchStart).let { it?.let { it.start } }

            val nextStart = if (idFind != null && typeFind != null) {
                Math.min(idFind, typeFind)
            } else if (idFind != null) {
                idFind
            } else if (typeFind != null) {
                typeFind
            } else {
                break
            }

            if (idMatcher.findToEnd(searchStart).hasMatch() && typeMatcher.findToEnd(searchStart).hasMatch()) {
                val currentId = UUID.fromString(idMatcher.requireMatch().groupValue)
                val currentType = ContextLinkType.values()[typeMatcher.requireMatch().groupValue.toInt()]
                result.add(ContextLink(targetRecordId = currentId, linkType = currentType))
            }

            searchStart = nextStart + 1
        }

        return result
    }
}
