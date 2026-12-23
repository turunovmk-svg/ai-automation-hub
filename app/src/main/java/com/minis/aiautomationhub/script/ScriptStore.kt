package com.minis.aiautomationhub.script

import android.content.Context
import android.content.SharedPreferences
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.content.ContentValues

/**
 * Small synchronous key/value store used by ScriptRepository.
 *
 * Production uses SQLite transactions; tests may inject SharedPreferences to retain
 * deterministic failure-injection coverage. Existing key prefixes are intentionally
 * preserved so the migration is lossless for scripts, history, triggers, pending
 * confirmations and deletion tombstones.
 */
internal interface ScriptStore {
    fun keys(): Set<String>
    fun getString(key: String): String?
    fun commit(changes: Map<String, String?>): Boolean
}

internal class SharedPreferencesScriptStore(
    private val preferences: SharedPreferences
) : ScriptStore {
    override fun keys(): Set<String> = preferences.all.keys

    override fun getString(key: String): String? = try {
        preferences.getString(key, null)
    } catch (_: ClassCastException) {
        null
    }

    override fun commit(changes: Map<String, String?>): Boolean {
        val editor = preferences.edit()
        changes.forEach { (key, value) ->
            if (value == null) editor.remove(key) else editor.putString(key, value)
        }
        return editor.commit()
    }
}

internal class SqliteScriptStore(context: Context) :
    SQLiteOpenHelper(context.applicationContext, DATABASE_NAME, null, DATABASE_VERSION),
    ScriptStore {

    private val appContext = context.applicationContext

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE $TABLE_ENTRIES (" +
                "$COLUMN_KEY TEXT NOT NULL PRIMARY KEY, " +
                "$COLUMN_VALUE TEXT NOT NULL)"
        )
        // SQLiteOpenHelper wraps onCreate in a database transaction. Copying legacy
        // preferences here means process death cannot leave a half-migrated database.
        // Keep the old preferences intact as a recovery source until a later release.
        val legacy = appContext.getSharedPreferences(LEGACY_PREFERENCES, Context.MODE_PRIVATE)
        val values = legacy.all
        values.forEach { (key, value) ->
            if (value is String) {
                val row = ContentValues().apply {
                    put(COLUMN_KEY, key)
                    put(COLUMN_VALUE, value)
                }
                db.insertOrThrow(TABLE_ENTRIES, null, row)
            }
        }
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        // Schema upgrades must be additive and preserve all existing key/value rows.
        // Version 1 has no destructive migration.
    }

    override fun keys(): Set<String> {
        val result = linkedSetOf<String>()
        readableDatabase.query(
            TABLE_ENTRIES,
            arrayOf(COLUMN_KEY),
            null, null, null, null, null
        ).use { cursor ->
            while (cursor.moveToNext()) result += cursor.getString(0)
        }
        return result
    }

    override fun getString(key: String): String? {
        readableDatabase.query(
            TABLE_ENTRIES,
            arrayOf(COLUMN_VALUE),
            "$COLUMN_KEY = ?",
            arrayOf(key),
            null, null, null, "1"
        ).use { cursor ->
            return if (cursor.moveToFirst()) cursor.getString(0) else null
        }
    }

    override fun commit(changes: Map<String, String?>): Boolean {
        if (changes.isEmpty()) return true
        return try {
            val db = writableDatabase
            db.beginTransaction()
            try {
                changes.forEach { (key, value) ->
                    if (value == null) {
                        db.delete(TABLE_ENTRIES, "$COLUMN_KEY = ?", arrayOf(key))
                    } else {
                        val row = ContentValues().apply {
                            put(COLUMN_KEY, key)
                            put(COLUMN_VALUE, value)
                        }
                        db.insertWithOnConflict(
                            TABLE_ENTRIES,
                            null,
                            row,
                            SQLiteDatabase.CONFLICT_REPLACE
                        )
                    }
                }
                db.setTransactionSuccessful()
            } finally {
                db.endTransaction()
            }
            true
        } catch (_: Exception) {
            false
        }
    }

    companion object {
        private const val DATABASE_NAME = "ai_automation_hub_store.db"
        private const val DATABASE_VERSION = 1
        private const val TABLE_ENTRIES = "repository_entries"
        private const val COLUMN_KEY = "entry_key"
        private const val COLUMN_VALUE = "entry_value"
        private const val LEGACY_PREFERENCES = "ai_automation_hub_scripts"
    }
}
