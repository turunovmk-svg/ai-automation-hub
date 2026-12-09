package com.minis.aiautomationhub.script

import com.google.gson.Gson
import com.google.gson.reflect.TypeToken

/**
 * Формат обмена сценариями (импорт/экспорт).
 *
 * Формат файла (версия 1):
 * ```json
 * {
 *   "app": "ai-automation-hub",
 *   "version": 1,
 *   "exportedAt": 1700000000000,
 *   "scripts": [ {id, name, version, steps, connections, layout} ]
 * }
 * ```
 * Принимается также одиночный сценарий (объект с id/name/version/steps).
 *
 * Импорт валидируется через [ScriptDefinition.fromJsonSafe] — битые
 * записи отбрасываются. Экспорт содержит только валидные сценарии.
 */
object ScriptTransfer {

    const val APP_ID = "ai-automation-hub"
    const val FORMAT_VERSION = 1

    private val gson = ModelGson.gson

    /** Сформировать документ экспорта. */
    fun export(scripts: List<ScriptDefinition>, exportedAt: Long = System.currentTimeMillis()): String {
        val doc = mapOf(
            "app" to APP_ID,
            "version" to FORMAT_VERSION,
            "exportedAt" to exportedAt,
            "scripts" to scripts.map { gson.fromJson(gson.toJson(it), Map::class.java) }
        )
        return gson.toJson(doc)
    }

    /**
     * Разобрать документ экспорта (или одиночный сценарий).
     * Бросает IllegalArgumentException при некорректных данных.
     */
    fun parse(json: String): List<ScriptDefinition> {
        if (json.isBlank()) {
            throw IllegalArgumentException("Импортируемый документ пуст")
        }

        val root = ScriptDefinition.fromJsonSafe(gson, json)
        if (root != null) {
            // Одиночный сценарий без обёртки
            return listOf(root)
        }

        val map: Map<*, *> = try {
            gson.fromJson(json, object : TypeToken<Map<*, *>>() {}.type)
        } catch (e: Exception) {
            throw IllegalArgumentException("Некорректный JSON: ${e.message}")
        }

        val app = map["app"]
        if (app != null && app != APP_ID) {
            throw IllegalArgumentException("Документ от другого приложения: $app")
        }
        val version = (map["version"] as? Number)?.toInt() ?: FORMAT_VERSION
        if (version > FORMAT_VERSION) {
            throw IllegalArgumentException("Версия формата $version не поддерживается (максимум $FORMAT_VERSION)")
        }

        @Suppress("UNCHECKED_CAST")
        val scriptsRaw = map["scripts"] as? List<Map<String, Any>>
            ?: throw IllegalArgumentException("Документ не содержит массива scripts")

        val parsed = scriptsRaw.mapNotNull { raw ->
            ScriptDefinition.fromJsonSafe(gson, gson.toJson(raw))
        }
        if (parsed.isEmpty()) {
            throw IllegalArgumentException("В документе нет валидных сценариев")
        }
        return parsed
    }
}