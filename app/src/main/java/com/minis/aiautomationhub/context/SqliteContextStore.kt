package com.minis.aiautomationhub.context

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import java.util.UUID

/**
 * SQLite-backed implementation of ContextStore.
 * Follows the same patterns as SqliteScriptStore:
 * - SQLiteOpenHelper with DATABASE_NAME/DATABASE_VERSION
 * - onCreate schema migration (additive only)
 * - Transactional commit via beginTransaction/setTransactionSuccessful/endTransaction
 * - Records stored as JSON strings (Gson)
 */
internal class SqliteContextStore(private val appContext: Context) :
    SQLiteOpenHelper(appContext.applicationContext, DATABASE_NAME, null, DATABASE_VERSION),
    ContextStore {

    private val gson = com.minis.aiautomationhub.script.ModelGson.gson

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS $TABLE_RECORDS (" +
                "$COLUMN_ID TEXT NOT NULL PRIMARY KEY, " +
                "$COLUMN_TYPE TEXT NOT NULL, " +
                "$COLUMN_VERSION INTEGER NOT NULL DEFAULT 0, " +
                "$COLUMN_CREATED_AT INTEGER NOT NULL, " +
                "$COLUMN_UPDATED_AT INTEGER NOT NULL, " +
                "$COLUMN_EXPIRES_AT INTEGER, " +
                "$COLUMN_CONFIDENCE REAL NOT NULL DEFAULT 1.0, " +
                "$COLUMN_IS_ACTIVE INTEGER NOT NULL DEFAULT 1, " +
                "$COLUMN_SOURCE TEXT NOT NULL, " +
                "$COLUMN_ACCESS_LEVEL TEXT NOT NULL DEFAULT 'PRIVATE', " +
                "$COLUMN_LINKS TEXT NOT NULL DEFAULT '[]', " +
                "$COLUMN_PAYLOAD TEXT NOT NULL)"
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS $IDX_TYPE ON $TABLE_RECORDS ($COLUMN_TYPE)")
        db.execSQL("CREATE INDEX IF NOT EXISTS $IDX_UPDATED_AT ON $TABLE_RECORDS ($COLUMN_UPDATED_AT DESC)")
        db.execSQL("CREATE INDEX IF NOT EXISTS $IDX_SOURCE ON $TABLE_RECORDS ($COLUMN_SOURCE)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        // Additive schema changes only; existing entries must survive every upgrade.
        // Add new columns here when evolving the schema.
        // Example pattern:
        // if (oldVersion < 2) {
        //     db.execSQL("ALTER TABLE $TABLE_RECORDS ADD COLUMN $COLUMN_LAYER TEXT")
        //     db.execSQL("CREATE INDEX IF NOT EXISTS $IDX_LAYER ON $TABLE_RECORDS ($COLUMN_LAYER)")
        // }
    }

    override suspend fun save(record: ContextRecord): ContextResult<ContextRecord> {
        try {
            val db = writableDatabase
            db.beginTransaction()
            try {
                val row = ContentValues().apply {
                    put(COLUMN_ID, record.id.toString())
                    put(COLUMN_TYPE, record.type.name)
                    put(COLUMN_VERSION, record.version)
                    put(COLUMN_CREATED_AT, record.createdAt)
                    put(COLUMN_UPDATED_AT, record.updatedAt)
                    put(COLUMN_EXPIRES_AT, record.expiresAt)
                    put(COLUMN_CONFIDENCE, record.confidence.toDouble())
                    put(COLUMN_IS_ACTIVE, if (record.isActive) 1 else 0)
                    put(COLUMN_SOURCE, record.source.name)
                    put(COLUMN_ACCESS_LEVEL, record.accessLevel.name)
                    put(COLUMN_LINKS, gson.toJson(record.links))
                    put(COLUMN_PAYLOAD, gson.toJson(record))
                }
                val rowId = db.insertWithOnConflict(
                    TABLE_RECORDS, null, row, SQLiteDatabase.CONFLICT_REPLACE
                )
                if (rowId == -1L) {
                    return ContextResult.Error(
                        ContextError.NotInitialized,
                        "Save failed: SQLite did not write the context record"
                    )
                }
                db.setTransactionSuccessful()
                return ContextResult.Success(record)
            } finally {
                db.endTransaction()
            }
        } catch (e: Exception) {
            return ContextResult.Error(ContextError.NotInitialized, "Save failed: ${e.message}")
        }
    }

    override suspend fun update(record: ContextRecord): ContextResult<ContextRecord> {
        return save(record)
    }

    override suspend fun delete(id: UUID): ContextResult<Unit> {
        try {
            val db = writableDatabase
            val deleted = db.delete(TABLE_RECORDS, "$COLUMN_ID = ?", arrayOf(id.toString()))
            return if (deleted > 0) ContextResult.Success(Unit) else ContextResult.Error(ContextError.NotFound)
        } catch (e: Exception) {
            return ContextResult.Error(ContextError.NotInitialized, "Delete failed: ${e.message}")
        }
    }

    override suspend fun get(id: UUID): ContextResult<ContextRecord?> {
        return try {
            val db = readableDatabase
            db.query(TABLE_RECORDS, arrayOf(COLUMN_PAYLOAD), "$COLUMN_ID = ?",
                arrayOf(id.toString()), null, null, null, "1").use { cursor ->
                if (cursor.moveToFirst()) {
                    val json = cursor.getString(0)
                    val record = gson.fromJson(json, ContextRecord::class.java)
                    ContextResult.Success(record)
                } else {
                    ContextResult.Success(null)
                }
            }
        } catch (e: Exception) {
            ContextResult.Error(ContextError.NotInitialized, "Get failed: ${e.message}")
        }
    }

    override suspend fun getByNaturalKey(naturalKey: String): ContextResult<ContextRecord?> {
        return try {
            val db = readableDatabase
            db.query(TABLE_RECORDS, arrayOf(COLUMN_PAYLOAD), null, null, null, null, null).use { cursor ->
                while (cursor.moveToNext()) {
                    val record = gson.fromJson(cursor.getString(0), ContextRecord::class.java)
                    if (record.getNaturalKey() == naturalKey) return ContextResult.Success(record)
                }
                ContextResult.Success(null)
            }
        } catch (e: Exception) {
            ContextResult.Error(ContextError.NotInitialized, "GetByNaturalKey failed: ${e.message}")
        }
    }

    override suspend fun search(query: String?, filter: ContextQuery?): ContextResult<List<ContextRecord>> {
        return try {
            val db = readableDatabase
            val sqlBuilder = StringBuilder("SELECT $COLUMN_PAYLOAD FROM $TABLE_RECORDS WHERE 1=1")
            val params = mutableListOf<String>()

            if (!query.isNullOrBlank()) {
                sqlBuilder.append(" AND $COLUMN_PAYLOAD LIKE ?")
                params.add("%$query%")
            }

            filter?.types?.takeIf { it.isNotEmpty() }?.let { types ->
                sqlBuilder.append(" AND $COLUMN_TYPE IN (${types.joinToString(",") { "?" }})")
                params.addAll(types.map { it.name })
            }
            filter?.confidenceMin?.let {
                sqlBuilder.append(" AND $COLUMN_CONFIDENCE >= ?")
                params.add(it.toString())
            }
            filter?.confidenceMax?.let {
                sqlBuilder.append(" AND $COLUMN_CONFIDENCE <= ?")
                params.add(it.toString())
            }
            filter?.isActive?.let {
                sqlBuilder.append(" AND $COLUMN_IS_ACTIVE = ?")
                params.add(if (it) "1" else "0")
            }
            filter?.dateFrom?.let {
                sqlBuilder.append(" AND $COLUMN_UPDATED_AT >= ?")
                params.add(it.toString())
            }
            filter?.dateTo?.let {
                sqlBuilder.append(" AND $COLUMN_UPDATED_AT <= ?")
                params.add(it.toString())
            }
            sqlBuilder.append(" ORDER BY $COLUMN_UPDATED_AT DESC")

            db.rawQuery(sqlBuilder.toString(), params.toTypedArray()).use { cursor ->
                val records = mutableListOf<ContextRecord>()
                while (cursor.moveToNext()) {
                    records.add(gson.fromJson(cursor.getString(0), ContextRecord::class.java))
                }

                // Fields embedded in the JSON payload cannot be safely expressed as
                // ordinary indexed columns. Apply these residual filters to decoded
                // records so every ContextQuery field has consistent semantics.
                val filtered = records.filter { record ->
                    val layer = record.type.toContextLayer()
                    val matchesLayers = filter?.layers.isNullOrEmpty() ||
                        layer in filter!!.layers!!
                    val matchesTags = filter?.tags.isNullOrEmpty() ||
                        filter!!.tags!!.any { requested ->
                            record.tags.any { actual -> actual.equals(requested, ignoreCase = true) }
                        }
                    val matchesLinkTarget = filter?.linkTarget == null ||
                        record.links.any { it.targetRecordId == filter.linkTarget }
                    val matchesLinkType = filter?.linkType == null ||
                        record.links.any { it.linkType == filter.linkType }
                    matchesLayers && matchesTags && matchesLinkTarget && matchesLinkType
                }
                ContextResult.Success(filtered)
            }
        } catch (e: Exception) {
            ContextResult.Error(ContextError.NotInitialized, "Search failed: ${e.message}")
        }
    }

    override suspend fun count(): ContextResult<Long> {
        return try {
            val db = readableDatabase
            db.query(TABLE_RECORDS, arrayOf("COUNT(*)"), null, null, null, null, null).use { cursor ->
                val count = if (cursor.moveToFirst()) cursor.getLong(0) else 0L
                ContextResult.Success(count)
            }
        } catch (e: Exception) {
            ContextResult.Error(ContextError.NotInitialized, "Count failed: ${e.message}")
        }
    }

    override suspend fun checkIntegrity(): ContextResult<Boolean> {
        return try {
            val db = readableDatabase
            db.rawQuery("PRAGMA integrity_check", null).use { cursor ->
                val result = if (cursor.moveToFirst()) cursor.getString(0) == "ok" else false
                ContextResult.Success(result)
            }
        } catch (e: Exception) {
            ContextResult.Error(ContextError.NotInitialized, "Integrity check failed: ${e.message}")
        }
    }

    private fun ContextRecordType.toContextLayer(): ContextLayer = when (this) {
        ContextRecordType.IDENTITY -> ContextLayer.IDENTITY
        ContextRecordType.KNOWLEDGE -> ContextLayer.KNOWLEDGE
        ContextRecordType.TASK -> ContextLayer.TASK
        ContextRecordType.EVENT -> ContextLayer.EVENT
        ContextRecordType.LINK -> ContextLayer.LINK
        ContextRecordType.SKILL -> ContextLayer.SKILL
    }

    companion object {
        private const val DATABASE_NAME = "ai_automation_hub_context.db"
        private const val DATABASE_VERSION = 1
        private const val TABLE_RECORDS = "context_records"
        private const val COLUMN_ID = "record_id"
        private const val COLUMN_TYPE = "record_type"
        private const val COLUMN_VERSION = "record_version"
        private const val COLUMN_CREATED_AT = "created_at"
        private const val COLUMN_UPDATED_AT = "updated_at"
        private const val COLUMN_EXPIRES_AT = "expires_at"
        private const val COLUMN_CONFIDENCE = "confidence"
        private const val COLUMN_IS_ACTIVE = "is_active"
        private const val COLUMN_SOURCE = "source"
        private const val COLUMN_ACCESS_LEVEL = "access_level"
        private const val COLUMN_LINKS = "links"
        private const val COLUMN_PAYLOAD = "payload"
        private const val IDX_TYPE = "idx_context_records_type"
        private const val IDX_UPDATED_AT = "idx_context_records_updated_at"
        private const val IDX_SOURCE = "idx_context_records_source"
    }
}
