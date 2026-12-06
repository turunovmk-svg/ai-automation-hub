package com.minis.aiautomationhub.script

/**
 * Типы локальных событий-триггеров, которые реально доступны на Android
 * без сторонних разрешений (кроме стандартного RECEIVE_BOOT_COMPLETED).
 */
enum class EventTriggerType(val wireValue: String, val label: String) {
    BOOT_COMPLETED("boot_completed", "После перезагрузки устройства"),
    PACKAGE_ADDED("package_added", "При установке приложения"),
    PACKAGE_REMOVED("package_removed", "При удалении приложения");

    companion object {
        fun fromWire(value: String): EventTriggerType? =
            values().firstOrNull { it.wireValue == value }
    }
}

/**
 * Событийный триггер: запуск сценария при наступлении локального события.
 *
 * @property packageFilter для событий пакетов — имя пакета (или null = любой пакет)
 */
data class EventTrigger(
    val id: String,
    val scriptId: String,
    val type: EventTriggerType,
    val packageFilter: String?,
    val enabled: Boolean = true,
    val createdAt: Long = System.currentTimeMillis()
) {
    init {
        require(id.isNotBlank()) { "Trigger id must not be blank" }
        require(scriptId.isNotBlank()) { "Trigger scriptId must not be blank" }
        if (type != EventTriggerType.BOOT_COMPLETED) {
            require(!packageFilter.isNullOrBlank()) { "packageFilter обязателен для событий пакетов" }
        }
    }

    companion object {
        private val PACKAGE_PATTERN = Regex("^[a-zA-Z][a-zA-Z0-9_]*(\\.[a-zA-Z][a-zA-Z0-9_]*)+$")

        fun validatePackageFilter(filter: String?) {
            if (filter != null && !PACKAGE_PATTERN.matches(filter)) {
                throw IllegalArgumentException("Некорректное имя пакета: $filter")
            }
        }
    }
}

/**
 * Событие, пришедшее в [EventTriggerReceiver].
 */
data class TriggerEvent(
    val type: EventTriggerType,
    val packageName: String? = null
)

/**
 * Проверяет, должен ли триггер сработать на событии.
 */
fun EventTrigger.matches(event: TriggerEvent): Boolean {
    if (!enabled || type != event.type) return false
    return when (type) {
        EventTriggerType.BOOT_COMPLETED -> true
        EventTriggerType.PACKAGE_ADDED, EventTriggerType.PACKAGE_REMOVED ->
            packageFilter == null || packageFilter == event.packageName
    }
}

/**
 * Ожидающее подтверждения пользователя выполнение (создаётся при запуске
 * user-confirmation шага в фоне; UI предлагает подтвердить/отклонить).
 */
data class PendingConfirmation(
    val id: String,
    val scriptId: String,
    val ownerId: String,
    val prompt: String,
    val createdAt: Long,
    val status: String = STATUS_PENDING,
    /** Идентификатор run чекпоинта, с которого продолжать выполнение после подтверждения. */
    val runId: String = ""
) {
    init {
        require(id.isNotBlank()) { "id must not be blank" }
        require(scriptId.isNotBlank()) { "scriptId must not be blank" }
        require(prompt.isNotBlank()) { "prompt must not be blank" }
        require(status in listOf(STATUS_PENDING, STATUS_APPROVED, STATUS_CANCELLED)) {
            "Unknown status: $status"
        }
    }

    companion object {
        const val STATUS_PENDING = "pending"
        const val STATUS_APPROVED = "approved"
        const val STATUS_CANCELLED = "cancelled"
    }
}
