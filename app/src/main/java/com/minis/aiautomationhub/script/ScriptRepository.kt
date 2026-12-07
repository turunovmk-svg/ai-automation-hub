package com.minis.aiautomationhub.script

import android.content.Context
import android.content.SharedPreferences
import com.google.gson.Gson
import com.minis.aiautomationhub.backend.BackendClient

/**
 * Репозиторий сценариев (P0: пункт 5, 6 OVERHAUL-108).
 *
 * Обеспечивает хранение, загрузку, удаление и поиск сценариев.
 * В прототипе данные хранятся в SharedPreferences (JSON).
 * В продакшене — Room database или DataStore Proto.
 *
 * Все операции потокобезопасны. Секреты не сохраняются в репозитории —
 * они хранятся в AndroidSecretStore (Keystore).
 */
class ScriptRepository private constructor(context: Context) {

    companion object {
        @Volatile private var instance: ScriptRepository? = null

        fun getInstance(context: Context): ScriptRepository {
            return instance ?: synchronized(this) {
                instance ?: ScriptRepository(context.applicationContext).also { instance = it }
            }
        }
    }

    private val prefs: SharedPreferences
    private val gson = com.google.gson.Gson()
    private val backend = BackendClient.getInstance(context.applicationContext)

    private constructor(context: Context) {
        prefs = context.getSharedPreferences("ai_automation_hub_scripts", Context.MODE_PRIVATE)
    }

    /** Все сохранённые сценарии. */
    fun getScripts(): List<ScriptDefinition> {
        return prefs.all.keys
            .mapNotNull { key ->
                if (key.startsWith("script_")) {
                    prefs.getString(key, null)?.let { json ->
                        try {
                            gson.fromJson(json, ScriptDefinition::class.java)
                        } catch (e: Exception) {
                            null
                        }
                    }
                } else null
            }
            .sortedBy { it.name }
    }

    /** Сохранить сценарий. Возвращает false, если сценарий с таким id уже существует и overwrite=false. */
    fun saveScript(script: ScriptDefinition, overwrite: Boolean = true): Boolean {
        if (!overwrite && getScriptById(script.id) != null) return false
        val json = gson.toJson(script)
        val saved = prefs.edit().putString("script_${script.id}", json).apply().booleanValue()
        // Асинхронно отправляем на backend (TODO: coroutine)
        backend.saveScript(mapOf(
            "id" to script.id,
            "name" to script.name,
            "steps" to script.steps.size,
            "version" to script.version
        ))
        return saved
    }

    /** Получить сценарий по id. */
    fun getScriptById(id: String): ScriptDefinition? {
        return prefs.getString("script_$id", null)?.let {
            try {
                gson.fromJson(it, ScriptDefinition::class.java)
            } catch (e: Exception) {
                null
            }
        }
    }

    /** Удалить сценарий по id. */
    fun deleteScript(id: String): Boolean {
        return prefs.edit().remove("script_$id").apply().booleanValue()
    }

    /** Удалить scénario по объекту. */
    fun deleteScript(script: ScriptDefinition): Boolean = deleteScript(script.id)

    /** Все execution records (история запусков). */
    fun getExecutionHistory(): List<ExecutionRecord> {
        return prefs.all.keys
            .mapNotNull { key ->
                if (key.startsWith("exec_")) {
                    prefs.getString(key, null)?.let { json ->
                        try {
                            gson.fromJson(json, ExecutionRecord::class.java)
                        } catch (e: Exception) {
                            null
                        }
                    }
                } else null
            }
            .sortedByDescending { it.startedAt }
    }

    /** Сохранить execution record. */
    fun saveExecutionRecord(record: ExecutionRecord): Boolean {
        val json = gson.toJson(record)
        return prefs.edit().putString("exec_${record.id}", json).apply().booleanValue()
    }

    /** Удалить все execution records. */
    fun clearExecutionHistory(): Boolean {
        return prefs.edit().removeAll { it.key.startsWith("exec_") }.apply().booleanValue()
    }

    // --- Backend sync ---

    /** Синхронизироваться с backend: отправить локальные сценарии, получить удалённые. */
    fun syncWithBackend(): com.minis.aiautomationhub.backend.BackendResponse {
        return backend.sync()
    }

    /** Получить сценарии с backend. */
    fun fetchScriptsFromBackend(): com.minis.aiautomationhub.backend.BackendResponse {
        return backend.fetchScripts()
    }

    /** Войти в backend. */
    fun loginToBackend(username: String, password: String): com.minis.aiautomationhub.backend.BackendResponse {
        return backend.login(username, password)
    }

    /** Проверить, авторизован ли пользователь в backend. */
    fun isBackendAuthenticated(): Boolean = backend.isAuthenticated()

    /** Выйти из backend. */
    fun logoutFromBackend() {
        backend.clearAuthToken()
    }

    // --- Event triggers ---

    fun listEventTriggers(): List<EventTrigger> {
        return prefs.all.keys
            .mapNotNull { key ->
                if (key.startsWith("trigger_")) {
                    prefs.getString(key, null)?.let { json ->
                        try {
                            gson.fromJson(json, EventTrigger::class.java)
                        } catch (e: Exception) {
                            null
                        }
                    }
                } else null
            }
    }

    fun createEventTrigger(trigger: EventTrigger): Boolean {
        val json = gson.toJson(trigger)
        return prefs.edit().putString("trigger_${trigger.id}", json).apply().booleanValue()
    }

    fun deleteEventTrigger(id: String): Boolean {
        return prefs.edit().remove("trigger_$id").apply().booleanValue()
    }

    // --- Pending confirmations ---

    fun listPendingConfirmations(): List<PendingConfirmation> {
        return prefs.all.keys
            .mapNotNull { key ->
                if (key.startsWith("pending_")) {
                    prefs.getString(key, null)?.let { json ->
                        try {
                            gson.fromJson(json, PendingConfirmation::class.java)
                        } catch (e: Exception) {
                            null
                        }
                    }
                } else null
            }
    }

    fun savePendingConfirmation(confirmation: PendingConfirmation): Boolean {
        val json = gson.toJson(confirmation)
        return prefs.edit().putString("pending_${confirmation.id}", json).apply().booleanValue()
    }

    fun deletePendingConfirmation(id: String): Boolean {
        return prefs.edit().remove("pending_$id").apply().booleanValue()
    }
}

/** Запись истории выполнения сценария. */
data class ExecutionRecord(
    val id: String,
    val scriptId: String,
    val scriptName: String,
    val status: ScriptStatus,
    val startedAt: String,
    val finishedAt: String?,
    val durationMs: Long,
    val log: List<String>
)

/** Событийный триггер. */
data class EventTrigger(
    val id: String,
    val scriptId: String,
    val type: EventTriggerType,
    val packageFilter: String?
)

enum class EventTriggerType {
    BOOT_COMPLETED,
    PACKAGE_ADDED,
    PACKAGE_REMOVED
}

/** Ожидающее подтверждение. */
data class PendingConfirmation(
    val id: String,
    val scriptId: String,
    val prompt: String,
    val createdAt: String,
    val confirmed: Boolean? = null
)

/** Статус выполнения шага/сценария. */
enum class ScriptStatus {
    QUEUED, RUNNING, COMPLETED, FAILED, CANCELLED, WAITING_CONFIRMATION
}
