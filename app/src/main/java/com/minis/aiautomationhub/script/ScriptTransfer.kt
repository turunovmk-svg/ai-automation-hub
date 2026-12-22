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
    const val MAX_IMPORT_CHARS = 5_000_000
    const val MAX_SCRIPTS_PER_DOCUMENT = 500

    private val gson = ModelGson.gson

    /** Сформировать документ экспорта. */
    fun export(scripts: List<ScriptDefinition>, exportedAt: Long = System.currentTimeMillis()): String {
        require(scripts.size <= MAX_SCRIPTS_PER_DOCUMENT) {
            "В одном документе можно экспортировать не более $MAX_SCRIPTS_PER_DOCUMENT сценариев"
        }
        // Bound aggregate serialized script data before retaining the entire export object graph.
        // Checking only the final document would allocate all large script maps first.
        val scriptMaps = ArrayList<Map<*, *>>(scripts.size)
        var serializedChars = 256 // envelope and JSON punctuation budget
        for (script in scripts) {
            val serialized = gson.toJson(script)
            require(serialized.length <= MAX_IMPORT_CHARS - serializedChars) {
                "Документ экспорта слишком большой"
            }
            serializedChars += serialized.length + 1
            val parsed = gson.fromJson<Map<*, *>>(serialized, Map::class.java)
                ?: throw IllegalArgumentException("Не удалось сериализовать сценарий")
            scriptMaps.add(parsed)
        }
        val doc = mapOf(
            "app" to APP_ID,
            "version" to FORMAT_VERSION,
            "exportedAt" to exportedAt,
            "scripts" to scriptMaps
        )
        val json = gson.toJson(doc)
        require(json.length <= MAX_IMPORT_CHARS) { "Документ экспорта слишком большой" }
        return json
    }

    /**
     * Разобрать документ экспорта (или одиночный сценарий).
     * Бросает IllegalArgumentException при некорректных данных.
     */
    fun parse(json: String): List<ScriptDefinition> {
        if (json.isBlank()) {
            throw IllegalArgumentException("Импортируемый документ пуст")
        }
        // Enforce the wrapper limit before Gson parses/allocates its object graph.
        if (json.length > MAX_IMPORT_CHARS) {
            throw IllegalArgumentException("Документ импорта превышает допустимый размер")
        }

        val root = ScriptDefinition.fromJsonSafe(gson, json)
        if (root != null) {
            // Одиночный сценарий без обёртки
            return listOf(root)
        }

        val map: Map<*, *> = try {
            gson.fromJson<Map<*, *>>(json, object : TypeToken<Map<*, *>>() {}.type)
                ?: throw IllegalArgumentException("Некорректный JSON")
        } catch (e: Exception) {
            throw IllegalArgumentException("Некорректный JSON")
        }

        val app = map["app"]
        if (app != null && app != APP_ID) {
            throw IllegalArgumentException("Документ от другого приложения: $app")
        }
        val version = (map["version"] as? Number)?.toInt() ?: FORMAT_VERSION
        if (version > FORMAT_VERSION) {
            throw IllegalArgumentException("Версия формата $version не поддерживается (максимум $FORMAT_VERSION)")
        }

        val scriptsRaw = map["scripts"] as? List<*>
            ?: throw IllegalArgumentException("Документ не содержит массива scripts")
        if (scriptsRaw.size > MAX_SCRIPTS_PER_DOCUMENT) {
            throw IllegalArgumentException("В одном документе допускается не более $MAX_SCRIPTS_PER_DOCUMENT сценариев")
        }

        // A JSON array may contain primitives or nested arrays despite the expected schema.
        // Ignore malformed entries safely rather than relying on an unchecked generic cast.
        val parsed = scriptsRaw.mapNotNull { raw ->
            val scriptMap = raw as? Map<*, *> ?: return@mapNotNull null
            ScriptDefinition.fromJsonSafe(gson, gson.toJson(scriptMap))
        }
        if (parsed.isEmpty()) {
            throw IllegalArgumentException("В документе нет валидных сценариев")
        }
        // Duplicate IDs make import order-dependent and can silently overwrite scripts
        // when the caller persists the returned list. Reject the ambiguous document.
        if (parsed.map { it.id }.toSet().size != parsed.size) {
            throw IllegalArgumentException("Документ содержит повторяющиеся идентификаторы сценариев")
        }
        return parsed
    }
}