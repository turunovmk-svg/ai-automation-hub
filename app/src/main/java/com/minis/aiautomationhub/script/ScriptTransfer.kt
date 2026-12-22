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

    /**
     * Bounds JSON output while Gson writes it, avoiding an unbounded temporary String
     * for a single oversized workflow before the aggregate document-size check.
     */
    private class BoundedAppendable(private val maxChars: Int) : Appendable {
        private val output = StringBuilder(minOf(maxChars.coerceAtLeast(0), 8192))

        private fun checkBudget(additional: Int) {
            require(additional <= maxChars - output.length) {
                "Документ экспорта слишком большой"
            }
        }

        override fun append(csq: CharSequence?): Appendable {
            val value = csq ?: "null"
            checkBudget(value.length)
            output.append(value)
            return this
        }

        override fun append(csq: CharSequence?, start: Int, end: Int): Appendable {
            val value = csq ?: "null"
            require(start >= 0 && end >= start && end <= value.length) { "Invalid append range" }
            checkBudget(end - start)
            output.append(value, start, end)
            return this
        }

        override fun append(c: Char): Appendable {
            checkBudget(1)
            output.append(c)
            return this
        }

        override fun toString(): String = output.toString()
    }

    private fun serializeWithinLimit(script: ScriptDefinition, maxChars: Int): String {
        require(maxChars > 0) { "Документ экспорта слишком большой" }
        val output = BoundedAppendable(maxChars)
        gson.toJson(script, ScriptDefinition::class.java, output)
        return output.toString()
    }

    /** Сформировать документ экспорта. */
    fun export(scripts: List<ScriptDefinition>, exportedAt: Long = System.currentTimeMillis()): String {
        require(scripts.size <= MAX_SCRIPTS_PER_DOCUMENT) {
            "В одном документе можно экспортировать не более $MAX_SCRIPTS_PER_DOCUMENT сценариев"
        }
        val scriptMaps = ArrayList<Map<*, *>>(scripts.size)
        val scriptIds = mutableSetOf<String>()
        var serializedChars = 256 // reserve room for the envelope and JSON punctuation
        for (script in scripts) {
            val serialized = serializeWithinLimit(script, MAX_IMPORT_CHARS - serializedChars - 1)
            val validated = ScriptDefinition.fromJsonSafe(gson, serialized)
                ?: throw IllegalArgumentException("Экспорт содержит некорректный сценарий")
            require(scriptIds.add(validated.id)) {
                "Экспорт содержит повторяющиеся идентификаторы сценариев"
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
        require(json.length <= MAX_IMPORT_CHARS) {
            "Импортируемый документ слишком большой"
        }

        val root = ScriptDefinition.fromJsonSafe(gson, json)
        if (root != null) {
            // Одиночный сценарий без обёртки
            return listOf(root)
        }

        val map: Map<*, *> = try {
            gson.fromJson(json, object : TypeToken<Map<*, *>>() {}.type)
        } catch (e: Exception) {
            throw IllegalArgumentException("Некорректный JSON")
        }

        val app = map["app"]
        if (app != null && app != APP_ID) {
            // Imported metadata is untrusted; never echo it into user-visible errors.
            throw IllegalArgumentException("Документ создан другим приложением")
        }
        val version = (map["version"] as? Number)?.toInt() ?: FORMAT_VERSION
        if (version > FORMAT_VERSION) {
            throw IllegalArgumentException("Версия формата $version не поддерживается (максимум $FORMAT_VERSION)")
        }

        @Suppress("UNCHECKED_CAST")
        val scriptsRaw = map["scripts"] as? List<Map<String, Any>>
            ?: throw IllegalArgumentException("Документ не содержит массива scripts")
        require(scriptsRaw.size <= MAX_SCRIPTS_PER_DOCUMENT) {
            "В одном документе можно импортировать не более $MAX_SCRIPTS_PER_DOCUMENT сценариев"
        }

        val parsed = scriptsRaw.mapNotNull { raw ->
            ScriptDefinition.fromJsonSafe(gson, gson.toJson(raw))
        }
        if (parsed.isEmpty()) {
            throw IllegalArgumentException("В документе нет валидных сценариев")
        }
        return parsed
    }
}