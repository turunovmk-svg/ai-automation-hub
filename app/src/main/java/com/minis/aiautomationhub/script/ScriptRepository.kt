package com.minis.aiautomationhub.script

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.database.sqlite.SQLiteException
import android.util.Log
import org.json.JSONArray

internal const val DATABASE_NAME = "ai_automation_hub.db"
internal const val DATABASE_VERSION = 8

internal const val TABLE_SCRIPTS = "scripts"
internal const val TABLE_EXECUTION_HISTORY = "execution_history"
internal const val TABLE_SCRIPT_SCHEDULES = "script_schedules"
internal const val TABLE_SCRIPT_LOCKS = "script_locks"
internal const val TABLE_SCRIPT_SYNC_TOMBSTONES = "script_sync_tombstones"
internal const val TABLE_EVENT_TRIGGERS = "script_event_triggers"
internal const val TABLE_PENDING_CONFIRMATIONS = "pending_confirmations"
internal const val TABLE_EXECUTION_CHECKPOINTS = "execution_checkpoints"

internal const val COLUMN_SCHEDULE_ID = "id"
internal const val COLUMN_SCHEDULE_SCRIPT_ID = "script_id"
internal const val COLUMN_SCHEDULE_TRIGGER_TYPE = "trigger_type"
internal const val COLUMN_SCHEDULE_INTERVAL_MS = "interval_ms"
internal const val COLUMN_SCHEDULE_TRIGGER_TIME = "trigger_time"
internal const val COLUMN_SCHEDULE_ENABLED = "enabled"
internal const val COLUMN_SCHEDULE_CREATED_AT = "created_at"
internal const val COLUMN_SCHEDULE_UPDATED_AT = "updated_at"

internal const val COLUMN_LOCK_SCRIPT_ID = "script_id"
internal const val COLUMN_LOCK_OWNER_ID = "owner_id"
internal const val COLUMN_LOCK_ACQUIRED_AT = "acquired_at"
internal const val COLUMN_LOCK_EXPIRES_AT = "expires_at"

// TTL for script execution locks: 5 minutes. After a process crash,
// stale locks expire automatically and can be safely re-acquired.
internal const val LOCK_TTL_MS = 300_000L

// Heartbeat interval for lease renewal: substantially less than TTL (1 minute).
internal const val LOCK_HEARTBEAT_INTERVAL_MS = 60_000L

internal const val COLUMN_SCRIPT_ID = "id"
private const val COLUMN_SCRIPT_NAME = "name"
private const val COLUMN_SCRIPT_VERSION = "version"
private const val COLUMN_SCRIPT_JSON = "json"
private const val COLUMN_SCRIPT_CREATED_AT = "created_at"

private const val COLUMN_HISTORY_ID = "id"
private const val COLUMN_HISTORY_SCRIPT_ID = "script_id"
private const val COLUMN_HISTORY_STARTED_AT = "started_at"
private const val COLUMN_HISTORY_FINISHED_AT = "finished_at"
private const val COLUMN_HISTORY_STATUS = "status"
private const val COLUMN_HISTORY_STEPS_COMPLETED = "steps_completed"
private const val COLUMN_HISTORY_ERROR_MESSAGE = "error_message"
private const val COLUMN_HISTORY_EXECUTION_LOG = "execution_log"

private const val MAX_HISTORY_RECORDS = 1000
private const val MAX_EXECUTION_LOG_LINES = 60
private const val MAX_EXECUTION_LOG_LINE_CHARS = 300

/**
 * Локальное хранилище сценариев и истории выполнений.
 * Использует SQLiteOpenHelper (встроено в Android, нет новых зависимостей).
 *
 * ВАЖНО: SQLiteDatabase из SQLiteOpenHelper НЕ закрывается вручную —
 * соединение управляется пулом SQLiteOpenHelper и живёт всё время жизни процесса.
 * Закрываем только Cursor. Закрытие базы через .use{} приводило к
 * "connection pool has been closed" при повторных чтениях (дефект 95D-2C).
 *
 * Не хранит пароли, cookies, токены или другие секреты.
 */
class ScriptRepository internal constructor(
    private val openHelper: ScriptDatabaseHelper
) {

    companion object {
        @Volatile private var instance: ScriptRepository? = null

        fun getInstance(context: Context): ScriptRepository {
            return instance ?: synchronized(this) {
                instance ?: ScriptRepository(ScriptDatabaseHelper(context.applicationContext)).also {
                    instance = it
                }
            }
        }
    }

    /**
     * Сохраняет сценарий (создаёт или обновляет).
     * Возвращает true при успехе.
     */
    fun saveScript(script: ScriptDefinition): Boolean = saveScriptAt(script, System.currentTimeMillis())

    /** Сохраняет синхронизированный сценарий, сохраняя серверную метку времени для LWW. */
    fun saveSyncedScript(script: ScriptDefinition, updatedAtMillis: Long): Boolean =
        saveScriptAt(script, updatedAtMillis.coerceAtLeast(0L))

    private fun saveScriptAt(script: ScriptDefinition, createdAtMillis: Long): Boolean {
        // Не закрываем db — пул управляется SQLiteOpenHelper
        val db = openHelper.writableDatabase
        return try {
            db.beginTransaction()
            try {
                val values = ContentValues()
                values.put(COLUMN_SCRIPT_ID, script.id)
                values.put(COLUMN_SCRIPT_NAME, script.name)
                values.put(COLUMN_SCRIPT_VERSION, script.version)
                values.put(COLUMN_SCRIPT_JSON, ScriptJsonParser.serialize(script))
                values.put(COLUMN_SCRIPT_CREATED_AT, createdAtMillis)

                // Update existing rows in place. CONFLICT_REPLACE deletes the old row
                // before inserting a replacement and can cascade-delete history, schedules,
                // and pending confirmations that reference this script.
                val updatedRows = db.update(
                    TABLE_SCRIPTS,
                    values,
                    "$COLUMN_SCRIPT_ID = ?",
                    arrayOf(script.id)
                )
                val persistedId = if (updatedRows > 0) {
                    updatedRows.toLong()
                } else {
                    db.insertWithOnConflict(
                        TABLE_SCRIPTS, null, values, SQLiteDatabase.CONFLICT_ABORT
                    )
                }
                if (persistedId == -1L) {
                    Log.e("ScriptRepository", "Script insert/update returned -1 for id=${script.id}")
                    return false
                }
                db.delete(TABLE_SCRIPT_SYNC_TOMBSTONES, "script_id = ?", arrayOf(script.id))
                db.setTransactionSuccessful()
                true
            } finally {
                db.endTransaction()
            }
        } catch (e: SQLiteException) {
            Log.e("ScriptRepository", "Failed to save script", e)
            false
        }
    }

    /** Сценарии с серверной меткой последнего локального изменения для синхронизации. */
    fun getScriptsForSync(): List<ScriptSyncRecord> {
        val db = openHelper.readableDatabase
        val result = mutableListOf<ScriptSyncRecord>()
        val cursor = db.query(
            TABLE_SCRIPTS,
            arrayOf(COLUMN_SCRIPT_ID, COLUMN_SCRIPT_NAME, COLUMN_SCRIPT_VERSION, COLUMN_SCRIPT_JSON, COLUMN_SCRIPT_CREATED_AT),
            null, null, null, null, "$COLUMN_SCRIPT_CREATED_AT ASC"
        )
        cursor.use {
            while (it.moveToNext()) {
                val id = it.getString(it.getColumnIndexOrThrow(COLUMN_SCRIPT_ID))
                val name = it.getString(it.getColumnIndexOrThrow(COLUMN_SCRIPT_NAME))
                val version = it.getInt(it.getColumnIndexOrThrow(COLUMN_SCRIPT_VERSION))
                val json = it.getString(it.getColumnIndexOrThrow(COLUMN_SCRIPT_JSON))
                val updatedAt = it.getLong(it.getColumnIndexOrThrow(COLUMN_SCRIPT_CREATED_AT))
                result.add(ScriptSyncRecord(id, name, version, json, updatedAt))
            }
        }
        val tombstones = db.query(
            TABLE_SCRIPT_SYNC_TOMBSTONES,
            arrayOf("script_id", "updated_at"),
            null, null, null, null, "updated_at ASC"
        )
        tombstones.use {
            while (it.moveToNext()) {
                val id = it.getString(it.getColumnIndexOrThrow("script_id"))
                val updatedAt = it.getLong(it.getColumnIndexOrThrow("updated_at"))
                result.add(ScriptSyncRecord(id, id, 1, "", updatedAt, deleted = true))
            }
        }
        return result
    }

    /** Применяет удаление из сервера и сохраняет tombstone, чтобы оно распространилось на другие устройства. */
    fun deleteSyncedScript(scriptId: String, updatedAtMillis: Long): Boolean =
        deleteScriptAt(scriptId, updatedAtMillis.coerceAtLeast(0L))

    /**
     * Получает сценарий по id. null — если не найден или JSON повреждён.
     */
    fun getScript(scriptId: String): ScriptDefinition? {
        val db = openHelper.readableDatabase
        return try {
            val cursor = db.query(
                TABLE_SCRIPTS,
                arrayOf(COLUMN_SCRIPT_ID, COLUMN_SCRIPT_NAME, COLUMN_SCRIPT_VERSION, COLUMN_SCRIPT_JSON),
                "$COLUMN_SCRIPT_ID = ?",
                arrayOf(scriptId),
                null, null, null
            )
            try {
                if (cursor.moveToFirst()) {
                    val json = cursor.getString(cursor.getColumnIndexOrThrow(COLUMN_SCRIPT_JSON))
                    return ScriptJsonParser.parseScriptRowSafe(json).also { parsed ->
                        if (parsed == null) {
                            Log.e("ScriptRepository", "Corrupted script JSON for id=$scriptId — возвращаем null, сценарий пропускается")
                        }
                    }
                } else null
            } finally {
                cursor.close()
            }
        } catch (e: SQLiteException) {
            Log.e("ScriptRepository", "Failed to get script", e)
            null
        }
    }

    /**
     * Возвращает список всех сохранённых сценариев с полным содержимым.
     */
    fun listScripts(): List<ScriptDefinition> {
        val db = openHelper.readableDatabase
        return try {
            val cursor = db.query(
                TABLE_SCRIPTS,
                arrayOf(COLUMN_SCRIPT_ID, COLUMN_SCRIPT_NAME, COLUMN_SCRIPT_VERSION, COLUMN_SCRIPT_JSON, COLUMN_SCRIPT_CREATED_AT),
                null, null, null, null,
                "$COLUMN_SCRIPT_CREATED_AT DESC"
            )
            try {
                val results = mutableListOf<ScriptDefinition>()
                while (cursor.moveToNext()) {
                    val json = cursor.getString(cursor.getColumnIndexOrThrow(COLUMN_SCRIPT_JSON))
                    // Повреждённая запись пропускается, остальные сценарии не теряются
                    val parsed = ScriptJsonParser.parseScriptRowSafe(json)
                    if (parsed != null) {
                        results.add(parsed)
                    } else {
                        Log.e("ScriptRepository", "Skipping corrupted script row")
                    }
                }
                results
            } finally {
                cursor.close()
            }
        } catch (e: SQLiteException) {
            Log.e("ScriptRepository", "Failed to list scripts", e)
            emptyList()
        }
    }

    /**
     * Удаляет сценарий по id вместе с историей.
     */
    fun deleteScript(scriptId: String): Boolean = deleteScriptAt(scriptId, System.currentTimeMillis())

    private fun deleteScriptAt(scriptId: String, tombstoneAtMillis: Long): Boolean {
        val db = openHelper.writableDatabase
        return try {
            db.beginTransaction()
            try {
                val tombstone = ContentValues().apply {
                    put("script_id", scriptId)
                    put("updated_at", tombstoneAtMillis)
                }
                db.insertWithOnConflict(TABLE_SCRIPT_SYNC_TOMBSTONES, null, tombstone, SQLiteDatabase.CONFLICT_REPLACE)
                db.delete(TABLE_EXECUTION_HISTORY, "$COLUMN_HISTORY_SCRIPT_ID = ?", arrayOf(scriptId))
                db.delete(TABLE_SCRIPT_SCHEDULES, "$COLUMN_SCHEDULE_SCRIPT_ID = ?", arrayOf(scriptId))
                db.delete(TABLE_SCRIPT_LOCKS, "$COLUMN_LOCK_SCRIPT_ID = ?", arrayOf(scriptId))
                val rows = db.delete(TABLE_SCRIPTS, "$COLUMN_SCRIPT_ID = ?", arrayOf(scriptId))
                db.setTransactionSuccessful()
                rows > 0
            } finally {
                db.endTransaction()
            }
        } catch (e: SQLiteException) {
            Log.e("ScriptRepository", "Failed to delete script", e)
            false
        }
    }

    /**
     * Сохраняет запись истории выполнения.
     */
    fun saveExecutionRecord(record: ExecutionRecord): Boolean {
        val db = openHelper.writableDatabase
        return try {
            db.beginTransaction()
            try {
                val values = ContentValues()
                values.put(COLUMN_HISTORY_SCRIPT_ID, record.scriptId)
                values.put(COLUMN_HISTORY_STARTED_AT, record.startedAt)
                values.put(COLUMN_HISTORY_FINISHED_AT, record.finishedAt)
                values.put(COLUMN_HISTORY_STATUS, record.status.name)
                values.put(COLUMN_HISTORY_STEPS_COMPLETED, record.stepsCompleted)
                values.put(COLUMN_HISTORY_ERROR_MESSAGE, record.errorMessage)
                val truncatedLog = record.executionLog.size > MAX_EXECUTION_LOG_LINES
                val boundedLog = record.executionLog
                    .takeLast(if (truncatedLog) MAX_EXECUTION_LOG_LINES - 1 else MAX_EXECUTION_LOG_LINES)
                    .map { line -> line.take(MAX_EXECUTION_LOG_LINE_CHARS) }
                    .toMutableList()
                if (truncatedLog) {
                    boundedLog.add(0, "Лог сокращён: показаны последние ${MAX_EXECUTION_LOG_LINES - 1} строк.")
                }
                values.put(COLUMN_HISTORY_EXECUTION_LOG, JSONArray(boundedLog).toString())

                // SQLiteDatabase.insert() returns -1 on constraint/insert failure without throwing.
                // Do not report a successful history write unless the row was actually inserted.
                val insertedId = db.insert(TABLE_EXECUTION_HISTORY, null, values)
                if (insertedId == -1L) {
                    Log.e("ScriptRepository", "Execution history insert returned -1 for scriptId=${record.scriptId}")
                    return false
                }
                trimHistory(db)
                db.setTransactionSuccessful()
                true
            } finally {
                db.endTransaction()
            }
        } catch (e: SQLiteException) {
            Log.e("ScriptRepository", "Failed to save execution record", e)
            false
        }
    }

    /**
     * Атомарно пытается получить блокировку выполнения сценария.
     * Блокировка хранится в SQLite с уникальным ограничением на script_id (PRIMARY KEY),
     * что гарантирует отсутствие окна гонки между проверкой и захватом.
     *
     * @param scriptId идентификатор сценария
     * @param ownerId уникальный идентификатор владельца (запуска). Только владелец может освободить блокировку.
     * @param ttlMs время жизни блокировки в мс. После истечения блокировка считается просроченной
     *              и может быть безопасно перехвачена другим запуском (защита от зависания после краша процесса).
     * @return true если блокировка получена, false если сценарий уже заблокирован другим активным запуском.
     */
    fun acquireScriptLock(scriptId: String, ownerId: String, ttlMs: Long): Boolean {
        if (scriptId.isBlank() || ownerId.isBlank() || ttlMs <= 0L) return false
        val db = openHelper.writableDatabase
        return try {
            db.beginTransaction()
            val now = System.currentTimeMillis()
            if (ttlMs > Long.MAX_VALUE - now) return false
            val expiresAt = now + ttlMs

            // Проверяем существующую блокировку в рамках одной транзакции — нет окна гонки.
            val cursor = db.query(
                TABLE_SCRIPT_LOCKS,
                arrayOf(COLUMN_LOCK_OWNER_ID, COLUMN_LOCK_EXPIRES_AT),
                "$COLUMN_LOCK_SCRIPT_ID = ?",
                arrayOf(scriptId),
                null, null, null
            )
            try {
                if (cursor.moveToFirst()) {
                    val existingOwnerId = cursor.getString(cursor.getColumnIndexOrThrow(COLUMN_LOCK_OWNER_ID))
                    val existingExpiresAt = cursor.getLong(cursor.getColumnIndexOrThrow(COLUMN_LOCK_EXPIRES_AT))
                    if (existingExpiresAt >= now && existingOwnerId == ownerId) {
                        // UI уже захватил lease перед enqueue. Worker получает тот же
                        // ownerId и должен подтвердить/продлить собственную блокировку,
                        // а не отклонять запуск как конкурирующий.
                        val values = ContentValues()
                        values.put(COLUMN_LOCK_EXPIRES_AT, expiresAt)
                        val updated = db.update(
                            TABLE_SCRIPT_LOCKS,
                            values,
                            "$COLUMN_LOCK_SCRIPT_ID = ? AND $COLUMN_LOCK_OWNER_ID = ?",
                            arrayOf(scriptId, ownerId)
                        )
                        if (updated == 1) {
                            db.setTransactionSuccessful()
                            true
                        } else {
                            Log.e("ScriptRepository", "Failed to renew existing lock for id=$scriptId")
                            false
                        }
                    } else if (existingExpiresAt >= now) {
                        // Активная блокировка принадлежит другому запуску.
                        false
                    } else {
                        // Блокировка просрочена (краш процесса) — перехватываем её.
                        val values = ContentValues()
                        values.put(COLUMN_LOCK_OWNER_ID, ownerId)
                        values.put(COLUMN_LOCK_ACQUIRED_AT, now)
                        values.put(COLUMN_LOCK_EXPIRES_AT, expiresAt)
                        val updated = db.update(TABLE_SCRIPT_LOCKS, values, "$COLUMN_LOCK_SCRIPT_ID = ?", arrayOf(scriptId))
                        if (updated == 1) {
                            db.setTransactionSuccessful()
                            true
                        } else {
                            Log.e("ScriptRepository", "Failed to take over expired lock for id=$scriptId")
                            false
                        }
                    }
                } else {
                    // Нет существующей блокировки — вставляем новую.
                    val values = ContentValues()
                    values.put(COLUMN_LOCK_SCRIPT_ID, scriptId)
                    values.put(COLUMN_LOCK_OWNER_ID, ownerId)
                    values.put(COLUMN_LOCK_ACQUIRED_AT, now)
                    values.put(COLUMN_LOCK_EXPIRES_AT, expiresAt)
                    // insert() can return -1 without throwing; never report a lock
                    // acquired unless SQLite confirms the row was inserted.
                    val insertedId = db.insert(TABLE_SCRIPT_LOCKS, null, values)
                    if (insertedId == -1L) {
                        Log.e("ScriptRepository", "Script lock insert returned -1 for id=$scriptId")
                        false
                    } else {
                        db.setTransactionSuccessful()
                        true
                    }
                }
            } finally {
                cursor.close()
            }
        } catch (e: SQLiteException) {
            Log.e("ScriptRepository", "Failed to acquire script lock for id=$scriptId", e)
            false
        } finally {
            db.endTransaction()
        }
    }

    /**
     * Освобождает блокировку сценария. Только владелец (проверка по ownerId) может освободить.
     * Возвращает true если блокировка была освобождена, false если не найдена или владелец не совпадает.
     */
    fun releaseScriptLock(scriptId: String, ownerId: String): Boolean {
        val db = openHelper.writableDatabase
        return try {
            db.beginTransaction()
            val rows = db.delete(
                TABLE_SCRIPT_LOCKS,
                "$COLUMN_LOCK_SCRIPT_ID = ? AND $COLUMN_LOCK_OWNER_ID = ?",
                arrayOf(scriptId, ownerId)
            )
            db.setTransactionSuccessful()
            rows > 0
        } catch (e: SQLiteException) {
            Log.e("ScriptRepository", "Failed to release script lock for id=$scriptId", e)
            false
        } finally {
            db.endTransaction()
        }
    }

    /**
     * Продлевает срок жизни блокировки выполнения сценария.
     * Продление возможно только если блокировка существует, принадлежит указанному ownerId
     * и ещё не истекла. Атомарно обновляет expires_at.
     *
     * @param scriptId идентификатор сценария
     * @param ownerId идентификатор владельца, который запрашивает продление
     * @param ttlMs новое время жизни блокировки от текущего момента
     * @return true если продление успешно, false если блокировки нет, владелец не совпадает или она уже истекла
     */
    fun renewScriptLock(scriptId: String, ownerId: String, ttlMs: Long): Boolean {
        if (scriptId.isBlank() || ownerId.isBlank() || ttlMs <= 0L) return false
        val db = openHelper.writableDatabase
        return try {
            db.beginTransaction()
            val now = System.currentTimeMillis()
            if (ttlMs > Long.MAX_VALUE - now) return false
            val expiresAt = now + ttlMs

            val cursor = db.query(
                TABLE_SCRIPT_LOCKS,
                arrayOf(COLUMN_LOCK_OWNER_ID, COLUMN_LOCK_EXPIRES_AT),
                "$COLUMN_LOCK_SCRIPT_ID = ? AND $COLUMN_LOCK_OWNER_ID = ?",
                arrayOf(scriptId, ownerId),
                null, null, null
            )
            try {
                if (!cursor.moveToFirst()) {
                    // Нет блокировки с таким ownerId
                    false
                } else {
                    val existingExpiresAt = cursor.getLong(cursor.getColumnIndexOrThrow(COLUMN_LOCK_EXPIRES_AT))
                    if (existingExpiresAt < now) {
                        // Блокировка уже истекла — не продляем
                        false
                    } else {
                        // Атомарно продлеваем expires_at
                        val values = ContentValues()
                        values.put(COLUMN_LOCK_EXPIRES_AT, expiresAt)
                        val updated = db.update(
                            TABLE_SCRIPT_LOCKS,
                            values,
                            "$COLUMN_LOCK_SCRIPT_ID = ? AND $COLUMN_LOCK_OWNER_ID = ?",
                            arrayOf(scriptId, ownerId)
                        )
                        if (updated == 1) {
                            db.setTransactionSuccessful()
                            true
                        } else {
                            Log.e("ScriptRepository", "Failed to renew lock for id=$scriptId ownerId=$ownerId")
                            false
                        }
                    }
                }
            } finally {
                cursor.close()
            }
        } catch (e: SQLiteException) {
            Log.e("ScriptRepository", "Failed to renew script lock for id=$scriptId ownerId=$ownerId", e)
            false
        } finally {
            db.endTransaction()
        }
    }

    /**
     * Проверяет, принадлежит ли текущая блокировка сценария указанному ownerId и не истекла ли она.
     * Не 변경яет состояние блокировки.
     */
    fun isScriptLockOwner(scriptId: String, ownerId: String): Boolean {
        val db = openHelper.readableDatabase
        return try {
            val cursor = db.query(
                TABLE_SCRIPT_LOCKS,
                arrayOf(COLUMN_LOCK_OWNER_ID, COLUMN_LOCK_EXPIRES_AT),
                "$COLUMN_LOCK_SCRIPT_ID = ? AND $COLUMN_LOCK_OWNER_ID = ?",
                arrayOf(scriptId, ownerId),
                null, null, null
            )
            try {
                if (!cursor.moveToFirst()) {
                    false
                } else {
                    val existingExpiresAt = cursor.getLong(cursor.getColumnIndexOrThrow(COLUMN_LOCK_EXPIRES_AT))
                    existingExpiresAt >= System.currentTimeMillis()
                }
            } finally {
                cursor.close()
            }
        } catch (e: SQLiteException) {
            Log.e("ScriptRepository", "Failed to check script lock owner for id=$scriptId", e)
            false
        }
    }

    /**
     * Возвращает историю выполнения для сценария.
     */
    fun getExecutionHistory(scriptId: String, limit: Int = 50): List<ExecutionRecord> {
        val db = openHelper.readableDatabase
        return try {
            val cursor = db.query(
                TABLE_EXECUTION_HISTORY,
                arrayOf(COLUMN_HISTORY_ID, COLUMN_HISTORY_SCRIPT_ID, COLUMN_HISTORY_STARTED_AT,
                    COLUMN_HISTORY_FINISHED_AT, COLUMN_HISTORY_STATUS, COLUMN_HISTORY_STEPS_COMPLETED,
                    COLUMN_HISTORY_ERROR_MESSAGE, COLUMN_HISTORY_EXECUTION_LOG),
                "$COLUMN_HISTORY_SCRIPT_ID = ?",
                arrayOf(scriptId),
                null, null,
                "$COLUMN_HISTORY_STARTED_AT DESC, $COLUMN_HISTORY_ID DESC",
                limit.toString()
            )
            try {
                val results = mutableListOf<ExecutionRecord>()
                while (cursor.moveToNext()) {
                    val rawStatus = cursor.getString(cursor.getColumnIndexOrThrow(COLUMN_HISTORY_STATUS))
                    val status = try {
                        ScriptStatus.valueOf(rawStatus)
                    } catch (e: IllegalArgumentException) {
                        Log.e("ScriptRepository", "Unknown status in history: $rawStatus", e)
                        ScriptStatus.FAILED
                    }
                    val rawExecutionLog = cursor.getString(cursor.getColumnIndexOrThrow(COLUMN_HISTORY_EXECUTION_LOG))
                    val executionLog = try {
                        val array = JSONArray(rawExecutionLog ?: "[]")
                        List(array.length()) { index -> array.optString(index) }
                    } catch (_: Exception) {
                        emptyList()
                    }
                    results.add(ExecutionRecord(
                        id = cursor.getLong(cursor.getColumnIndexOrThrow(COLUMN_HISTORY_ID)),
                        scriptId = cursor.getString(cursor.getColumnIndexOrThrow(COLUMN_HISTORY_SCRIPT_ID)),
                        startedAt = cursor.getLong(cursor.getColumnIndexOrThrow(COLUMN_HISTORY_STARTED_AT)),
                        finishedAt = cursor.getLong(cursor.getColumnIndexOrThrow(COLUMN_HISTORY_FINISHED_AT)),
                        status = status,
                        stepsCompleted = cursor.getInt(cursor.getColumnIndexOrThrow(COLUMN_HISTORY_STEPS_COMPLETED)),
                        errorMessage = if (cursor.isNull(cursor.getColumnIndexOrThrow(COLUMN_HISTORY_ERROR_MESSAGE))) null else
                            cursor.getString(cursor.getColumnIndexOrThrow(COLUMN_HISTORY_ERROR_MESSAGE)),
                        executionLog = executionLog
                    ))
                }
                results
            } finally {
                cursor.close()
            }
        } catch (e: SQLiteException) {
            Log.e("ScriptRepository", "Failed to get execution history", e)
            emptyList()
        }
    }

    /** Удаляет одну запись истории, не затрагивая сам сценарий. */
    fun deleteExecutionHistoryEntry(historyId: Long): Boolean {
        return try {
            openHelper.writableDatabase.delete(
                TABLE_EXECUTION_HISTORY,
                "$COLUMN_HISTORY_ID = ?",
                arrayOf(historyId.toString())
            ) > 0
        } catch (e: SQLiteException) {
            Log.e("ScriptRepository", "Failed to delete execution history entry", e)
            false
        }
    }

    /** Очищает только историю запусков; определения сценариев сохраняются. */
    fun clearAllExecutionHistory(): Boolean {
        return try {
            openHelper.writableDatabase.delete(TABLE_EXECUTION_HISTORY, null, null) >= 0
        } catch (e: SQLiteException) {
            Log.e("ScriptRepository", "Failed to clear execution history", e)
            false
        }
    }

    /**
     * Возвращает последнюю запись выполнения для сценария.
     */
    fun getLastExecution(scriptId: String): ExecutionRecord? {
        return getExecutionHistory(scriptId, limit = 1).firstOrNull()
    }

    private fun trimHistory(db: SQLiteDatabase) {
        try {
            val countCursor = db.rawQuery("SELECT COUNT(*) FROM $TABLE_EXECUTION_HISTORY", null)
            try {
                if (countCursor.moveToFirst() && countCursor.getLong(0) > MAX_HISTORY_RECORDS) {
                    val excess = countCursor.getLong(0) - MAX_HISTORY_RECORDS
                    db.delete(
                        TABLE_EXECUTION_HISTORY,
                        "$COLUMN_HISTORY_ID IN (SELECT $COLUMN_HISTORY_ID FROM $TABLE_EXECUTION_HISTORY ORDER BY $COLUMN_HISTORY_STARTED_AT ASC LIMIT ?)",
                        arrayOf(excess.toString())
                    )
                }
            } finally {
                countCursor.close()
            }
        } catch (e: SQLiteException) {
            Log.w("ScriptRepository", "Failed to trim history", e)
        }
    }

    /**
     * Очищает все данные (для тестов).
     */
    // ---------- Событийные триггеры ----------

    fun createEventTrigger(trigger: EventTrigger): Boolean {
        val db = openHelper.writableDatabase
        return try {
            val values = ContentValues()
            values.put("id", trigger.id)
            values.put("script_id", trigger.scriptId)
            values.put("event_type", trigger.type.wireValue)
            values.put("package_filter", trigger.packageFilter)
            values.put("enabled", if (trigger.enabled) 1 else 0)
            values.put("created_at", trigger.createdAt)
            db.insertWithOnConflict(TABLE_EVENT_TRIGGERS, null, values, SQLiteDatabase.CONFLICT_REPLACE) >= 0
        } catch (e: SQLiteException) {
            Log.e("ScriptRepository", "Failed to create event trigger", e)
            false
        }
    }

    fun listEventTriggers(): List<EventTrigger> {
        val db = openHelper.readableDatabase
        return try {
            val cursor = db.query(TABLE_EVENT_TRIGGERS, null, null, null, null, null, "created_at DESC")
            try {
                val result = mutableListOf<EventTrigger>()
                while (cursor.moveToNext()) {
                    result.add(
                        EventTrigger(
                            id = cursor.getString(cursor.getColumnIndexOrThrow("id")),
                            scriptId = cursor.getString(cursor.getColumnIndexOrThrow("script_id")),
                            type = EventTriggerType.fromWire(cursor.getString(cursor.getColumnIndexOrThrow("event_type")))
                                ?: EventTriggerType.BOOT_COMPLETED,
                            packageFilter = cursor.getString(cursor.getColumnIndexOrThrow("package_filter")).ifBlank { null },
                            enabled = cursor.getInt(cursor.getColumnIndexOrThrow("enabled")) == 1,
                            createdAt = cursor.getLong(cursor.getColumnIndexOrThrow("created_at"))
                        )
                    )
                }
                result
            } finally {
                cursor.close()
            }
        } catch (e: SQLiteException) {
            Log.e("ScriptRepository", "Failed to list event triggers", e)
            emptyList()
        }
    }

    /** Все включённые триггеры, подходящие под событие. */
    fun eventTriggersMatching(event: TriggerEvent): List<EventTrigger> {
        return listEventTriggers().filter { it.matches(event) }
    }

    fun deleteEventTrigger(id: String): Boolean {
        val db = openHelper.writableDatabase
        return try {
            db.delete(TABLE_EVENT_TRIGGERS, "id = ?", arrayOf(id)) > 0
        } catch (e: SQLiteException) {
            false
        }
    }

    fun setEventTriggerEnabled(id: String, enabled: Boolean): Boolean {
        val db = openHelper.writableDatabase
        return try {
            val values = ContentValues()
            values.put("enabled", if (enabled) 1 else 0)
            db.update(TABLE_EVENT_TRIGGERS, values, "id = ?", arrayOf(id)) > 0
        } catch (e: SQLiteException) {
            false
        }
    }

    // ---------- Ожидающие подтверждения ----------

    fun savePendingConfirmation(confirmation: PendingConfirmation): Boolean {
        val db = openHelper.writableDatabase
        return try {
            val values = ContentValues()
            values.put("id", confirmation.id)
            values.put("script_id", confirmation.scriptId)
            values.put("owner_id", confirmation.ownerId)
            values.put("prompt", confirmation.prompt)
            values.put("created_at", confirmation.createdAt)
            values.put("status", confirmation.status)
            values.put("run_id", confirmation.runId)
            db.insertWithOnConflict(TABLE_PENDING_CONFIRMATIONS, null, values, SQLiteDatabase.CONFLICT_REPLACE) >= 0
        } catch (e: SQLiteException) {
            Log.e("ScriptRepository", "Failed to save pending confirmation", e)
            false
        }
    }

    fun listPendingConfirmations(): List<PendingConfirmation> {
        val db = openHelper.readableDatabase
        return try {
            val cursor = db.query(
                TABLE_PENDING_CONFIRMATIONS, null,
                "status = ?", arrayOf(PendingConfirmation.STATUS_PENDING),
                null, null, "created_at DESC"
            )
            try {
                val result = mutableListOf<PendingConfirmation>()
                while (cursor.moveToNext()) {
                    result.add(
                        PendingConfirmation(
                            id = cursor.getString(cursor.getColumnIndexOrThrow("id")),
                            scriptId = cursor.getString(cursor.getColumnIndexOrThrow("script_id")),
                            ownerId = cursor.getString(cursor.getColumnIndexOrThrow("owner_id")),
                            prompt = cursor.getString(cursor.getColumnIndexOrThrow("prompt")),
                            createdAt = cursor.getLong(cursor.getColumnIndexOrThrow("created_at")),
                            status = cursor.getString(cursor.getColumnIndexOrThrow("status")),
                            runId = try {
                                cursor.getString(cursor.getColumnIndexOrThrow("run_id"))
                            } catch (e: Exception) {
                                ""
                            }
                        )
                    )
                }
                result
            } finally {
                cursor.close()
            }
        } catch (e: SQLiteException) {
            emptyList()
        }
    }

    fun resolvePendingConfirmation(id: String, approved: Boolean): Boolean {
        val db = openHelper.writableDatabase
        return try {
            val values = ContentValues()
            values.put("status", if (approved) PendingConfirmation.STATUS_APPROVED else PendingConfirmation.STATUS_CANCELLED)
            db.update(TABLE_PENDING_CONFIRMATIONS, values, "id = ?", arrayOf(id)) > 0
        } catch (e: SQLiteException) {
            false
        }
    }

    // ---------- Чекпоинты выполнения (resume) ----------

    fun saveCheckpoint(checkpoint: ExecutionCheckpoint): Boolean {
        val db = openHelper.writableDatabase
        return try {
            val values = ContentValues()
            values.put("run_id", checkpoint.runId)
            values.put("script_id", checkpoint.scriptId)
            values.put("owner_id", checkpoint.ownerId)
            values.put("next_step_index", checkpoint.nextStepIndex)
            values.put("variables_json", ScriptJsonParser.serializeVariables(checkpoint.variables))
            values.put("updated_at", checkpoint.updatedAt)
            db.insertWithOnConflict(TABLE_EXECUTION_CHECKPOINTS, null, values, SQLiteDatabase.CONFLICT_REPLACE) >= 0
        } catch (e: SQLiteException) {
            Log.e("ScriptRepository", "Failed to save checkpoint", e)
            false
        }
    }

    fun loadCheckpoint(runId: String): ExecutionCheckpoint? {
        val db = openHelper.readableDatabase
        return try {
            val cursor = db.query(
                TABLE_EXECUTION_CHECKPOINTS, null,
                "run_id = ?", arrayOf(runId), null, null, null
            )
            try {
                if (cursor.moveToFirst()) {
                    ExecutionCheckpoint(
                        runId = cursor.getString(cursor.getColumnIndexOrThrow("run_id")),
                        scriptId = cursor.getString(cursor.getColumnIndexOrThrow("script_id")),
                        ownerId = cursor.getString(cursor.getColumnIndexOrThrow("owner_id")),
                        nextStepIndex = cursor.getInt(cursor.getColumnIndexOrThrow("next_step_index")),
                        variables = ScriptJsonParser.parseVariables(
                            cursor.getString(cursor.getColumnIndexOrThrow("variables_json"))
                        ),
                        updatedAt = cursor.getLong(cursor.getColumnIndexOrThrow("updated_at"))
                    )
                } else null
            } finally {
                cursor.close()
            }
        } catch (e: Exception) {
            Log.e("ScriptRepository", "Failed to load checkpoint", e)
            null
        }
    }

    fun deleteCheckpoint(runId: String): Boolean {
        val db = openHelper.writableDatabase
        return try {
            db.delete(TABLE_EXECUTION_CHECKPOINTS, "run_id = ?", arrayOf(runId)) > 0
        } catch (e: SQLiteException) {
            false
        }
    }

    fun listCheckpointsForScript(scriptId: String): List<ExecutionCheckpoint> {
        val db = openHelper.readableDatabase
        return try {
            val cursor = db.query(
                TABLE_EXECUTION_CHECKPOINTS, null,
                "script_id = ?", arrayOf(scriptId), null, null, "updated_at DESC"
            )
            try {
                val result = mutableListOf<ExecutionCheckpoint>()
                while (cursor.moveToNext()) {
                    result.add(
                        ExecutionCheckpoint(
                            runId = cursor.getString(cursor.getColumnIndexOrThrow("run_id")),
                            scriptId = cursor.getString(cursor.getColumnIndexOrThrow("script_id")),
                            ownerId = cursor.getString(cursor.getColumnIndexOrThrow("owner_id")),
                            nextStepIndex = cursor.getInt(cursor.getColumnIndexOrThrow("next_step_index")),
                            variables = ScriptJsonParser.parseVariables(
                                cursor.getString(cursor.getColumnIndexOrThrow("variables_json"))
                            ),
                            updatedAt = cursor.getLong(cursor.getColumnIndexOrThrow("updated_at"))
                        )
                    )
                }
                result
            } finally {
                cursor.close()
            }
        } catch (e: Exception) {
            emptyList()
        }
    }

    fun clearAll(): Boolean {
        val db = openHelper.writableDatabase
        return try {
            db.beginTransaction()
            try {
                // Clear dependent runtime state as well as scripts/history. Otherwise
                // tests or a full reset can leave stale leases, schedules, triggers,
                // pending confirmations, and checkpoints behind.
                db.delete(TABLE_SCRIPT_SCHEDULES, null, null)
                db.delete(TABLE_SCRIPT_LOCKS, null, null)
                db.delete(TABLE_EVENT_TRIGGERS, null, null)
                db.delete(TABLE_PENDING_CONFIRMATIONS, null, null)
                db.delete(TABLE_EXECUTION_CHECKPOINTS, null, null)
                db.delete(TABLE_SCRIPT_SYNC_TOMBSTONES, null, null)
                db.delete(TABLE_EXECUTION_HISTORY, null, null)
                db.delete(TABLE_SCRIPTS, null, null)
                db.setTransactionSuccessful()
                true
            } finally {
                db.endTransaction()
            }
        } catch (e: SQLiteException) {
            Log.e("ScriptRepository", "Failed to clear all", e)
            false
        }
    }

    /** Краткая информация о сценарии для списка. */
    data class ScriptSummary(
        val id: String,
        val name: String,
        val version: Int,
        val createdAt: Long
    )

    /** Запись истории выполнения. */
    data class ExecutionRecord(
        val id: Long,
        val scriptId: String,
        val startedAt: Long,
        val finishedAt: Long,
        val status: ScriptStatus,
        val stepsCompleted: Int,
        val errorMessage: String?,
        val executionLog: List<String> = emptyList()
    )
}

internal class ScriptDatabaseHelper(
    context: Context,
    dbName: String = DATABASE_NAME
) : SQLiteOpenHelper(context, dbName, null, DATABASE_VERSION) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("""
            CREATE TABLE IF NOT EXISTS $TABLE_SCRIPTS (
                $COLUMN_SCRIPT_ID TEXT PRIMARY KEY,
                $COLUMN_SCRIPT_NAME TEXT NOT NULL,
                $COLUMN_SCRIPT_VERSION INTEGER NOT NULL,
                $COLUMN_SCRIPT_JSON TEXT NOT NULL,
                $COLUMN_SCRIPT_CREATED_AT INTEGER NOT NULL
            )
        """.trimIndent())

        db.execSQL("""
            CREATE TABLE IF NOT EXISTS $TABLE_EXECUTION_HISTORY (
                $COLUMN_HISTORY_ID INTEGER PRIMARY KEY AUTOINCREMENT,
                $COLUMN_HISTORY_SCRIPT_ID TEXT NOT NULL,
                $COLUMN_HISTORY_STARTED_AT INTEGER NOT NULL,
                $COLUMN_HISTORY_FINISHED_AT INTEGER NOT NULL,
                $COLUMN_HISTORY_STATUS TEXT NOT NULL,
                $COLUMN_HISTORY_STEPS_COMPLETED INTEGER NOT NULL DEFAULT 0,
                $COLUMN_HISTORY_ERROR_MESSAGE TEXT,
                $COLUMN_HISTORY_EXECUTION_LOG TEXT NOT NULL DEFAULT '[]',
                FOREIGN KEY ($COLUMN_HISTORY_SCRIPT_ID) REFERENCES $TABLE_SCRIPTS($COLUMN_SCRIPT_ID) ON DELETE CASCADE
            )
        """.trimIndent())

        db.execSQL("CREATE INDEX IF NOT EXISTS idx_history_script_id ON $TABLE_EXECUTION_HISTORY($COLUMN_HISTORY_SCRIPT_ID)")
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_history_started_at ON $TABLE_EXECUTION_HISTORY($COLUMN_HISTORY_STARTED_AT DESC)")

        createSchedulesTable(db)
        createScriptLocksTable(db)
        createEventTriggersTable(db)
        createPendingConfirmationsTable(db)
        createExecutionCheckpointsTable(db)
        createSyncTombstonesTable(db)
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) {
            // v1 -> v2: добавляем таблицу расписаний, существующие данные не трогаем
            createSchedulesTable(db)
        }
        if (oldVersion < 3) {
            // v2 -> v3: добавляем таблицу блокировок сценариев для координации запусков
            createScriptLocksTable(db)
        }
        if (oldVersion < 4) {
            // v3 -> v4: гарантируем существование таблицы блокировок сценариев (исправление дефекта 95D-T11)
            createScriptLocksTable(db)
        }
        if (oldVersion < 5) {
            // v4 -> v5: событийные триггеры и ожидающие подтверждения; данные не трогаем
            createEventTriggersTable(db)
            createPendingConfirmationsTable(db)
        }
        if (oldVersion < 6) {
            // v5 -> v6: чекпоинты выполнения + run_id у ожидающих подтверждений; данные не трогаем
            createExecutionCheckpointsTable(db)
            try {
                db.execSQL("ALTER TABLE $TABLE_PENDING_CONFIRMATIONS ADD COLUMN run_id TEXT NOT NULL DEFAULT ''")
            } catch (e: SQLiteException) {
                // колонка уже есть (dev-базы) — ок
            }
        }
        if (oldVersion < 7) {
            createSyncTombstonesTable(db)
        }
        if (oldVersion < 8) {
            // v7 -> v8: persist per-step logs without discarding existing history.
            val columns = db.rawQuery("PRAGMA table_info($TABLE_EXECUTION_HISTORY)", null)
            val hasExecutionLog = try {
                val nameIndex = columns.getColumnIndexOrThrow("name")
                var found = false
                while (columns.moveToNext()) {
                    if (columns.getString(nameIndex) == COLUMN_HISTORY_EXECUTION_LOG) {
                        found = true
                        break
                    }
                }
                found
            } finally {
                columns.close()
            }
            if (!hasExecutionLog) {
                db.execSQL("ALTER TABLE $TABLE_EXECUTION_HISTORY ADD COLUMN $COLUMN_HISTORY_EXECUTION_LOG TEXT NOT NULL DEFAULT '[]'")
            }
        }
    }

    private fun createScriptLocksTable(db: SQLiteDatabase) {
        db.execSQL("""
            CREATE TABLE IF NOT EXISTS $TABLE_SCRIPT_LOCKS (
                $COLUMN_LOCK_SCRIPT_ID TEXT PRIMARY KEY,
                $COLUMN_LOCK_OWNER_ID TEXT NOT NULL,
                $COLUMN_LOCK_ACQUIRED_AT INTEGER NOT NULL,
                $COLUMN_LOCK_EXPIRES_AT INTEGER NOT NULL
            )
        """.trimIndent())
    }

    private fun createSchedulesTable(db: SQLiteDatabase) {
        db.execSQL("""
            CREATE TABLE IF NOT EXISTS $TABLE_SCRIPT_SCHEDULES (
                $COLUMN_SCHEDULE_ID TEXT PRIMARY KEY,
                $COLUMN_SCHEDULE_SCRIPT_ID TEXT NOT NULL,
                $COLUMN_SCHEDULE_TRIGGER_TYPE TEXT NOT NULL,
                $COLUMN_SCHEDULE_INTERVAL_MS INTEGER,
                $COLUMN_SCHEDULE_TRIGGER_TIME TEXT,
                $COLUMN_SCHEDULE_ENABLED INTEGER NOT NULL DEFAULT 1,
                $COLUMN_SCHEDULE_CREATED_AT INTEGER NOT NULL,
                $COLUMN_SCHEDULE_UPDATED_AT INTEGER NOT NULL,
                FOREIGN KEY ($COLUMN_SCHEDULE_SCRIPT_ID) REFERENCES $TABLE_SCRIPTS($COLUMN_SCRIPT_ID) ON DELETE CASCADE
            )
        """.trimIndent())
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_schedules_script_id ON $TABLE_SCRIPT_SCHEDULES($COLUMN_SCHEDULE_SCRIPT_ID)")
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_schedules_enabled ON $TABLE_SCRIPT_SCHEDULES($COLUMN_SCHEDULE_ENABLED)")
    }

    private fun createEventTriggersTable(db: SQLiteDatabase) {
        db.execSQL("""
            CREATE TABLE IF NOT EXISTS $TABLE_EVENT_TRIGGERS (
                id TEXT PRIMARY KEY,
                script_id TEXT NOT NULL,
                event_type TEXT NOT NULL,
                package_filter TEXT,
                enabled INTEGER NOT NULL DEFAULT 1,
                created_at INTEGER NOT NULL,
                FOREIGN KEY (script_id) REFERENCES $TABLE_SCRIPTS($COLUMN_SCRIPT_ID) ON DELETE CASCADE
            )
        """.trimIndent())
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_event_triggers_script_id ON $TABLE_EVENT_TRIGGERS(script_id)")
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_event_triggers_enabled ON $TABLE_EVENT_TRIGGERS(enabled)")
    }

    private fun createPendingConfirmationsTable(db: SQLiteDatabase) {
        db.execSQL("""
            CREATE TABLE IF NOT EXISTS $TABLE_PENDING_CONFIRMATIONS (
                id TEXT PRIMARY KEY,
                script_id TEXT NOT NULL,
                owner_id TEXT NOT NULL,
                prompt TEXT NOT NULL,
                created_at INTEGER NOT NULL,
                status TEXT NOT NULL DEFAULT 'pending',
                run_id TEXT NOT NULL DEFAULT '',
                FOREIGN KEY (script_id) REFERENCES $TABLE_SCRIPTS($COLUMN_SCRIPT_ID) ON DELETE CASCADE
            )
        """.trimIndent())
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_pending_conf_status ON $TABLE_PENDING_CONFIRMATIONS(status)")
    }

    private fun createSyncTombstonesTable(db: SQLiteDatabase) {
        db.execSQL("""
            CREATE TABLE IF NOT EXISTS $TABLE_SCRIPT_SYNC_TOMBSTONES (
                script_id TEXT PRIMARY KEY,
                updated_at INTEGER NOT NULL
            )
        """.trimIndent())
    }

    private fun createExecutionCheckpointsTable(db: SQLiteDatabase) {
        db.execSQL("""
            CREATE TABLE IF NOT EXISTS $TABLE_EXECUTION_CHECKPOINTS (
                run_id TEXT PRIMARY KEY,
                script_id TEXT NOT NULL,
                owner_id TEXT NOT NULL,
                next_step_index INTEGER NOT NULL,
                variables_json TEXT NOT NULL,
                updated_at INTEGER NOT NULL,
                FOREIGN KEY (script_id) REFERENCES $TABLE_SCRIPTS($COLUMN_SCRIPT_ID) ON DELETE CASCADE
            )
        """.trimIndent())
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_checkpoints_script_id ON $TABLE_EXECUTION_CHECKPOINTS(script_id)")
    }
}

/** Sync projection excludes execution history, schedules and local secrets. */
data class ScriptSyncRecord(
    val id: String,
    val name: String,
    val version: Int,
    val payload: String,
    val updatedAtMillis: Long,
    val deleted: Boolean = false
)
