package com.minis.aiautomationhub.script.scheduling

import com.minis.aiautomationhub.script.ScriptStatus
import java.time.Instant

/**
 * Конфигурация расписания сценария.
 *
 * Хранится в SharedPreferences и восстанавливается после перезапуска
 * процесса или устройства (в пределах возможностей Android).
 *
 * @param id уникальный идентификатор расписания
 * @param scriptId идентификатор сценария
 * @param intervalMinutes интервал между запусками в минутах (15 мин — 7 дней, clamping через WorkManager)
 * @param requiresNetwork требует ли сетевое подключение для выполнения
 * @param enabled включено ли расписание пользователем
 * @param createdAt время создания расписания
 * @param updatedAt время последнего изменения
 */
data class ScheduleConfig(
    val id: String,
    val scriptId: String,
    val intervalMinutes: Long,
    val requiresNetwork: Boolean,
    val enabled: Boolean,
    val createdAt: Instant,
    val updatedAt: Instant
) {
    /** Проверяет, что интервал в допустимых границах WorkManager. */
    fun isValidInterval(): Boolean = intervalMinutes in 15L..10_080L
}

/**
 * Статус отдельного выполнения задания (Job).
 */
enum class JobExecutionStatus {
    /** Задание запланировано, но еще не запущено */
    PLANNED,
    /** Задание запущено (воркер стартовал) */
    RUNNING,
    /** Задание успешно завершено */
    COMPLETED,
    /** Задание завершилось с ошибкой */
    FAILED,
    /** Задание отменено пользователем или системой */
    CANCELLED,
    /** Задание ожидает подтверждения пользователя */
    WAITING_CONFIRMATION,
    /** Задание отложено системой (Android может задержать фоновый запуск) */
    DEFERRED
}

/**
 * Запись о фактическом выполнении задания.
 *
 * Используется для отображения пользователю запланированного и фактического
 * времени запуска, состояния и причины задержки или ошибки.
 *
 * @param id уникальный идентификатор записи
 * @param scheduleId идентификатор расписания
 * @param scriptId идентификатор сценария
 * @param plannedTime запланированное время запуска (UTC)
 * @param actualTime фактическое время старта (UTC), null если ещё не запущено
 * @param status текущий статус выполнения
 * @param delayReason причина задержки (сетевые условия, Battery Saver, и т.д.)
 * @param error сообщение об ошибке, если выполнение завершилось неудачно
 * @param durationMs время выполнения в мс
 */
data class JobExecutionRecord(
    val id: String,
    val scheduleId: String,
    val scriptId: String,
    val plannedTime: Instant,
    val actualTime: Instant?,
    val status: JobExecutionStatus,
    val delayReason: String? = null,
    val error: String? = null,
    val durationMs: Long? = null
)

/**
 * Результат операции планировщика.
 */
sealed class SchedulerResult {
    data class Success(val data: Any?) : SchedulerResult()
    data class Failed(val message: String, val code: String? = null) : SchedulerResult()
    data class Cancelled(val message: String) : SchedulerResult()
}

/**
 * Информация о расписании для отображения в UI (без секретов).
 */
data class ScheduleInfo(
    val config: ScheduleConfig,
    val status: com.minis.aiautomationhub.script.ScheduleStatus,
    val nextRun: Instant?,
    val lastRun: JobExecutionRecord?,
    val requiresNetwork: Boolean,
    val canRunInBackground: Boolean,
    /** Человекочитаемое описание ограничений для пользователя на русском языке. */
    val limitationsDescription: String
)

/**
 * Ограничения Android на фоновое выполнение.
 *
 * Эти ограничения документируются в приложении на русском языке, чтобы
 * пользователь понимал, почему задание может быть отложено или отменено.
 */
object AndroidBackgroundLimitations {

    /**
     * Возвращает описание ограничений для пользователя на русском языке.
     * Должно показываться в настройках расписания.
     */
    fun getLimitationsDescription(requiresNetwork: Boolean, isBatteryOptimizationEnabled: Boolean = true): String {
        val reasons = mutableListOf<String>()
        reasons.add("Фоновое выполнение ограничено системой Android.")
        reasons.add("Задание может быть отложено, если устройство в режиме энергосбережения.")
        if (requiresNetwork) {
            reasons.add("Запуск возможен только при наличии сетевого подключения.")
        }
        if (isBatteryOptimizationEnabled) {
            reasons.add("Рекомендуется исключить приложение из оптимизации батареи для надежного фонового выполнения.")
        }
        reasons.add("Минимальный интервал между запусками — 15 минут (ограничение WorkManager).")
        return reasons.joinToString("\n")
    }

    /**
     * Честное предупреждение: точное время выполнения не гарантируется.
     */
    fun getExactTimeDisclaimer(): String =
        "Точное время выполнения фонового задания не гарантируется. " +
            "Android может отложить запуск в зависимости от состояния батареи, сети и нагрузки на систему."
}

/**
 * Состояние планировщика (обобщённое для UI).
 */
enum class SchedulerState {
    IDLE,           // Нет активных расписаний
    SCHEDULED,      // Есть запланированные задания
    RUNNING,        // Выполняется хотя бы одно задание
    PAUSED,         // Все расписания приостановлены
    DISABLED        // Фоновое выполнение полностью отключено
}
