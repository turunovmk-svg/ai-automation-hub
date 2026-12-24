package com.minis.aiautomationhub.script

import android.content.ContentValues
import android.content.Context
import android.content.SharedPreferences
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

/** Storage API that preserves the repository's legacy key prefixes and editor semantics. */
internal interface ScriptStore {
    val all: Map<String, Any?>
    fun getString(key: String, defaultValue: String? = null): String?
    fun edit(): ScriptStoreEditor
}

internal interface ScriptStoreEditor {
    fun putString(key: String, value: String?): ScriptStoreEditor
    fun remove(key: String): ScriptStoreEditor
    fun commit(): Boolean
    fun apply()
}

internal class SharedPreferencesScriptStore(
    private val preferences: SharedPreferences
) : ScriptStore {
    override val all: Map<String, Any?> get() = preferences.all

    override fun getString(key: String, defaultValue: String?): String? = try {
        preferences.getString(key, defaultValue)
    } catch (_: ClassCastException) {
        defaultValue
    }

    override fun edit(): ScriptStoreEditor = object : ScriptStoreEditor {
        private val editor = preferences.edit()
        override fun putString(key: String, value: String?): ScriptStoreEditor {
            if (value == null) editor.remove(key) else editor.putString(key, value)
            return this
        }
        override fun remove(key: String): ScriptStoreEditor {
            editor.remove(key)
            return this
        }
        override fun commit(): Boolean = editor.commit()
        override fun apply() = editor.apply()
    }
}

/**
 * Production SQLite store. Initial migration runs inside SQLiteOpenHelper's creation
 * transaction, copies all legacy String values without renaming keys, and never clears
 * the original SharedPreferences. Every editor commit is a single SQLite transaction.
 */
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
        val legacy = appContext.getSharedPreferences(LEGACY_PREFERENCES, Context.MODE_PRIVATE)
        legacy.all.forEach { (key, value) ->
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
        // Additive schema changes only; existing entries must survive every upgrade.
    }

    override val all: Map<String, Any?>
        get() {
            val values = linkedMapOf<String, Any?>()
            readableDatabase.query(TABLE_ENTRIES, arrayOf(COLUMN_KEY, COLUMN_VALUE),
                null, null, null, null, null).use { cursor ->
                while (cursor.moveToNext()) values[cursor.getString(0)] = cursor.getString(1)
            }
            return values
        }

    override fun getString(key: String, defaultValue: String?): String? {
        readableDatabase.query(TABLE_ENTRIES, arrayOf(COLUMN_VALUE), "$COLUMN_KEY = ?",
            arrayOf(key), null, null, null, "1").use { cursor ->
            return if (cursor.moveToFirst()) cursor.getString(0) else defaultValue
        }
    }

    override fun edit(): ScriptStoreEditor = object : ScriptStoreEditor {
        private val changes = linkedMapOf<String, String?>()
        override fun putString(key: String, value: String?): ScriptStoreEditor {
            changes[key] = value
            return this
        }
        override fun remove(key: String): ScriptStoreEditor {
            changes[key] = null
            return this
        }
        override fun commit(): Boolean {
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
                            db.insertWithOnConflict(TABLE_ENTRIES, null, row, SQLiteDatabase.CONFLICT_REPLACE)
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
        override fun apply() { commit() }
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
