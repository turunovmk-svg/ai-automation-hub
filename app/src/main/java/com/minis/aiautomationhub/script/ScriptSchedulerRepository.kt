package com.minis.aiautomationhub.script

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteException
import android.util.Log

/**
 * Локальное хранилище расписаний запуска сценариев.
 * Использует ту же БД (ScriptDatabaseHelper), таблица script_schedules (v2).
 *
 * НЕ вызывает WorkManager и НЕ запускает сценарии — только CRUD расписаний.
 * Не хранит пароли, cookies, токены или другие секреты.
 */
class ScriptSchedulerRepository internal constructor(
    private val openHelper: ScriptDatabaseHelper
) {

    companion object {
        @Volatile private var instance: ScriptSchedulerRepository? = null

        fun getInstance(context: Context): ScriptSchedulerRepository {
            return instance ?: synchronized(this) {
                instance ?: ScriptSchedulerRepository(ScriptDatabaseHelper(context.applicationContext)).also {
                    instance = it
                }
            }
        }
    }

    /**
     * Создаёт новое расписание. Валидирует входные данные.
     *
     * Проверка существования сценария и вставка выполняются в одной транзакции,
     * чтобы расписание-сирота не могло появиться при гонке с удалением сценария.
     *
     * @return id созданного расписания или null при ошибке
     * @throws IllegalArgumentException при некорректных данных или несуществующем scriptId
     */
    fun createSchedule(schedule: ScriptSchedule): String? {
        ScriptSchedule.validate(schedule)
        val db = openHelper.writableDatabase
        return try {
            db.beginTransaction()
            try {
                requireScriptExists(db, schedule.scriptId)
                val values = ContentValues()
                values.put(COLUMN_SCHEDULE_ID, schedule.id)
                values.put(COLUMN_SCHEDULE_SCRIPT_ID, schedule.scriptId)
                values.put(COLUMN_SCHEDULE_TRIGGER_TYPE, schedule.triggerType)
                if (schedule.intervalMs != null) values.put(COLUMN_SCHEDULE_INTERVAL_MS, schedule.intervalMs)
                if (schedule.triggerTime != null) values.put(COLUMN_SCHEDULE_TRIGGER_TIME, schedule.triggerTime)
                values.put(COLUMN_SCHEDULE_ENABLED, if (schedule.enabled) 1 else 0)
                values.put(COLUMN_SCHEDULE_CREATED_AT, schedule.createdAt)
                values.put(COLUMN_SCHEDULE_UPDATED_AT, schedule.updatedAt)
                val rowId = db.insert(TABLE_SCRIPT_SCHEDULES, null, values)
                if (rowId > 0) {
                    db.setTransactionSuccessful()
                    schedule.id
                } else null
            } finally {
                db.endTransaction()
            }
        } catch (e: SQLiteException) {
            Log.e("ScriptSchedulerRepository", "Failed to create schedule", e)
            null
        }
    }

    /**
     * Проверяет, что сценарий с таким id существует.
     * Использует тот же SQLiteOpenHelper, что и операция записи.
     */
    private fun requireScriptExists(db: SQLiteDatabase, scriptId: String) {
        val cursor = db.query(
            TABLE_SCRIPTS,
            arrayOf(COLUMN_SCRIPT_ID),
            "$COLUMN_SCRIPT_ID = ?",
            arrayOf(scriptId),
            null, null, null
        )
        try {
            if (!cursor.moveToFirst()) {
                throw IllegalArgumentException("Script does not exist: $scriptId")
            }
        } finally {
            cursor.close()
        }
    }

    /**
     * Возвращает расписание по id или null.
     * Повреждённая запись пропускается (логируется), возвращается null.
     */
    fun getSchedule(id: String): ScriptSchedule? {
        val db = openHelper.readableDatabase
        val cursor = db.query(
            TABLE_SCRIPT_SCHEDULES,
            null,
            "$COLUMN_SCHEDULE_ID = ?",
            arrayOf(id),
            null, null, null
        )
        return try {
            if (cursor.moveToFirst()) cursorToSchedule(cursor) else null
        } catch (e: Exception) {
            Log.e("ScriptSchedulerRepository", "Corrupted schedule record for id=$id", e)
            null
        } finally {
            cursor.close()
        }
    }

    /**
     * Список всех расписаний (сначала включённые, потом по updatedAt DESC).
     */
    fun listSchedules(): List<ScriptSchedule> {
        val db = openHelper.readableDatabase
        val cursor = db.query(
            TABLE_SCRIPT_SCHEDULES,
            null,
            null, null, null, null,
            "$COLUMN_SCHEDULE_ENABLED DESC, $COLUMN_SCHEDULE_UPDATED_AT DESC"
        )
        return readScheduleList(cursor)
    }

    /**
     * Список расписаний для конкретного сценария.
     */
    fun listSchedulesForScript(scriptId: String): List<ScriptSchedule> {
        val db = openHelper.readableDatabase
        val cursor = db.query(
            TABLE_SCRIPT_SCHEDULES,
            null,
            "$COLUMN_SCHEDULE_SCRIPT_ID = ?",
            arrayOf(scriptId),
            null, null,
            "$COLUMN_SCHEDULE_UPDATED_AT DESC"
        )
        return readScheduleList(cursor)
    }

    /**
     * Обновляет существующее расписание (по id). Валидирует данные.
     *
     * Проверка существования сценария и обновление выполняются в одной транзакции,
     * чтобы расписание-сирота не могло появиться при гонке с удалением сценария.
     *
     * @return true при успехе
     * @throws IllegalArgumentException при некорректных данных или несуществующем scriptId
     */
    fun updateSchedule(schedule: ScriptSchedule): Boolean {
        ScriptSchedule.validate(schedule)
        val db = openHelper.writableDatabase
        return try {
            db.beginTransaction()
            try {
                requireScriptExists(db, schedule.scriptId)
                val values = ContentValues()
                values.put(COLUMN_SCHEDULE_SCRIPT_ID, schedule.scriptId)
                values.put(COLUMN_SCHEDULE_TRIGGER_TYPE, schedule.triggerType)
                if (schedule.intervalMs != null) values.put(COLUMN_SCHEDULE_INTERVAL_MS, schedule.intervalMs) else values.putNull(COLUMN_SCHEDULE_INTERVAL_MS)
                if (schedule.triggerTime != null) values.put(COLUMN_SCHEDULE_TRIGGER_TIME, schedule.triggerTime) else values.putNull(COLUMN_SCHEDULE_TRIGGER_TIME)
                values.put(COLUMN_SCHEDULE_ENABLED, if (schedule.enabled) 1 else 0)
                values.put(COLUMN_SCHEDULE_UPDATED_AT, schedule.updatedAt)
                val rows = db.update(TABLE_SCRIPT_SCHEDULES, values, "$COLUMN_SCHEDULE_ID = ?", arrayOf(schedule.id))
                if (rows > 0) db.setTransactionSuccessful()
                rows > 0
            } finally {
                db.endTransaction()
            }
        } catch (e: SQLiteException) {
            Log.e("ScriptSchedulerRepository", "Failed to update schedule", e)
            false
        }
    }

    /**
     * Включает/выключает расписание по id.
     */
    fun setEnabled(id: String, enabled: Boolean, updatedAt: Long): Boolean {
        val db = openHelper.writableDatabase
        return try {
            val values = ContentValues()
            values.put(COLUMN_SCHEDULE_ENABLED, if (enabled) 1 else 0)
            values.put(COLUMN_SCHEDULE_UPDATED_AT, updatedAt)
            val rows = db.update(TABLE_SCRIPT_SCHEDULES, values, "$COLUMN_SCHEDULE_ID = ?", arrayOf(id))
            rows > 0
        } catch (e: SQLiteException) {
            Log.e("ScriptSchedulerRepository", "Failed to set enabled", e)
            false
        }
    }

    /**
     * Удаляет расписание по id.
     */
    fun deleteSchedule(id: String): Boolean {
        val db = openHelper.writableDatabase
        return try {
            val rows = db.delete(TABLE_SCRIPT_SCHEDULES, "$COLUMN_SCHEDULE_ID = ?", arrayOf(id))
            rows > 0
        } catch (e: SQLiteException) {
            Log.e("ScriptSchedulerRepository", "Failed to delete schedule", e)
            false
        }
    }

    /**
     * Удаляет все расписания для сценария. Вызывается при удалении сценария.
     * @return количество удалённых расписаний
     */
    fun deleteSchedulesForScript(scriptId: String): Int {
        val db = openHelper.writableDatabase
        return try {
            db.delete(TABLE_SCRIPT_SCHEDULES, "$COLUMN_SCHEDULE_SCRIPT_ID = ?", arrayOf(scriptId))
        } catch (e: SQLiteException) {
            Log.e("ScriptSchedulerRepository", "Failed to delete schedules for script", e)
            0
        }
    }

    private fun readScheduleList(cursor: Cursor): List<ScriptSchedule> {
        return try {
            val results = mutableListOf<ScriptSchedule>()
            while (cursor.moveToNext()) {
                try {
                    results.add(cursorToSchedule(cursor))
                } catch (e: Exception) {
                    // Повреждённая запись пропускается, не роняет чтение всего списка
                    Log.e("ScriptSchedulerRepository", "Skipping corrupted schedule row", e)
                }
            }
            results
        } finally {
            cursor.close()
        }
    }

    private fun cursorToSchedule(cursor: Cursor): ScriptSchedule {
        return ScriptSchedule(
            id = cursor.getString(cursor.getColumnIndexOrThrow(COLUMN_SCHEDULE_ID)),
            scriptId = cursor.getString(cursor.getColumnIndexOrThrow(COLUMN_SCHEDULE_SCRIPT_ID)),
            triggerType = cursor.getString(cursor.getColumnIndexOrThrow(COLUMN_SCHEDULE_TRIGGER_TYPE)),
            intervalMs = if (cursor.isNull(cursor.getColumnIndexOrThrow(COLUMN_SCHEDULE_INTERVAL_MS)))
                null else cursor.getLong(cursor.getColumnIndexOrThrow(COLUMN_SCHEDULE_INTERVAL_MS)),
            triggerTime = if (cursor.isNull(cursor.getColumnIndexOrThrow(COLUMN_SCHEDULE_TRIGGER_TIME)))
                null else cursor.getString(cursor.getColumnIndexOrThrow(COLUMN_SCHEDULE_TRIGGER_TIME)),
            enabled = cursor.getInt(cursor.getColumnIndexOrThrow(COLUMN_SCHEDULE_ENABLED)) == 1,
            createdAt = cursor.getLong(cursor.getColumnIndexOrThrow(COLUMN_SCHEDULE_CREATED_AT)),
            updatedAt = cursor.getLong(cursor.getColumnIndexOrThrow(COLUMN_SCHEDULE_UPDATED_AT))
        )
    }
}
