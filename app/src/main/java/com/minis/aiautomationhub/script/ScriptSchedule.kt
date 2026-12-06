package com.minis.aiautomationhub.script

/**
 * Типы расписаний.
 */
object ScheduleTriggerType {
    const val INTERVAL = "interval"
    const val DAILY = "daily"
    val ALL = setOf(INTERVAL, DAILY)
}

/**
 * Минимальный интервал для интервального расписания (15 минут).
 *
 * Совпадает с WorkManager PeriodicWorkRequest.MIN_PERIODIC_INTERVAL_MILLIS.
 * Это МИНИМАЛЬНЫЙ ПЕРИОД, а не гарантия точного времени выполнения:
 * Android может отложить запуск из-за Doze, App Standby и энергосбережения.
 */
const val MIN_INTERVAL_MS = 900_000L

/**
 * Максимальная длина строковых идентификаторов.
 */
const val MAX_ID_LENGTH = 255

/**
 * Локальное расписание запуска сценария.
 *
 * Модель хранится в отдельной таблице script_schedules (миграция БД v2).
 * Не добавляет полей в ScriptDefinition.
 *
 * @param id уникальный идентификатор расписания
 * @param scriptId ссылка на сценарий (scripts.id)
 * @param triggerType тип: "interval" или "daily"
 * @param intervalMs интервал в миллисекундах (обязателен для interval, null для daily)
 * @param triggerTime локальное время "HH:mm" (обязателен для daily, null для interval)
 * @param enabled включено ли расписание
 * @param createdAt время создания (мс)
 * @param updatedAt время последнего обновления (мс)
 */
data class ScriptSchedule(
    val id: String,
    val scriptId: String,
    val triggerType: String,
    val intervalMs: Long?,
    val triggerTime: String?,
    val enabled: Boolean,
    val createdAt: Long,
    val updatedAt: Long
) {
    companion object {
        private val TIME_PATTERN = Regex("^([01][0-9]|2[0-3]):[0-5][0-9]$")

        /**
         * Проверяет валидность расписания. Бросает IllegalArgumentException с понятным сообщением.
         */
        fun validate(schedule: ScriptSchedule) {
            if (schedule.id.isBlank()) throw IllegalArgumentException("Schedule id must not be blank")
            if (schedule.id.length > MAX_ID_LENGTH) throw IllegalArgumentException("Schedule id exceeds max length of $MAX_ID_LENGTH")
            if (schedule.scriptId.isBlank()) throw IllegalArgumentException("Schedule scriptId must not be blank")
            if (schedule.scriptId.length > MAX_ID_LENGTH) throw IllegalArgumentException("Schedule scriptId exceeds max length of $MAX_ID_LENGTH")

            when (schedule.triggerType) {
                ScheduleTriggerType.INTERVAL -> {
                    val ms = schedule.intervalMs
                        ?: throw IllegalArgumentException("intervalMs is required for interval trigger")
                    if (ms < MIN_INTERVAL_MS) throw IllegalArgumentException("intervalMs must be at least $MIN_INTERVAL_MS ms")
                    if (schedule.triggerTime != null) throw IllegalArgumentException("triggerTime must be null for interval trigger")
                }
                ScheduleTriggerType.DAILY -> {
                    val time = schedule.triggerTime
                        ?: throw IllegalArgumentException("triggerTime is required for daily trigger")
                    if (!TIME_PATTERN.matches(time)) throw IllegalArgumentException("triggerTime must be in HH:mm format, got: $time")
                    if (schedule.intervalMs != null) throw IllegalArgumentException("intervalMs must be null for daily trigger")
                }
                else -> throw IllegalArgumentException("Unknown triggerType: ${schedule.triggerType}")
            }
        }
    }
}
