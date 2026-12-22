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
    private const val MAX_JSON_NESTING_DEPTH = 66 // script limit 64 plus the wrapper object/array

    private val gson = ModelGson.gson

    /** Reject deeply nested or structurally unbalanced JSON before Gson parses the wrapper. */
    private fun hasSafeJsonNesting(json: String): Boolean {
        var depth = 0
        var inString = false
        var escaped = false
        for (char in json) {
            if (inString) {
                when {
                    escaped -> escaped = false
                    char == '\\' -> escaped = true
                    char == '"' -> inString = false
                }
                continue
            }
            when (char) {
                '"' -> inString = true
                '{', '[' -> {
                    depth++
                    if (depth > MAX_JSON_NESTING_DEPTH) return false
                }
                '}', ']' -> {
                    depth--
                    if (depth < 0) return false
                }
            }
        }
        return depth == 0 && !inString
    }

    /**
     * An Appendable that refuses output as soon as the configured character budget
     * is exceeded. This prevents Gson from first allocating an arbitrarily large
     * serialized String for a single hostile/accidentally huge script.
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
        var serializedChars = 256 // envelope and JSON punctuation budget
        for (script in scripts) {
            // Reserve one character for the separator/envelope budget and cap the
            // serializer itself, not merely the String after serialization.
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
        // Enforce the wrapper limit before Gson parses/allocates its object graph.
        if (json.length > MAX_IMPORT_CHARS) {
            throw IllegalArgumentException("Документ импорта превышает допустимый размер")
        }
        if (!hasSafeJsonNesting(json)) {
            throw IllegalArgumentException("Некорректная или слишком глубоко вложенная структура JSON")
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
        val version = when (val rawVersion = map["version"]) {
            null -> FORMAT_VERSION
            is Number -> {
                val numeric = rawVersion.toDouble()
                if (numeric != numeric.toLong().toDouble() || numeric < 1 || numeric > FORMAT_VERSION) {
                    throw IllegalArgumentException("Версия формата не поддерживается")
                }
                numeric.toInt()
            }
            else -> throw IllegalArgumentException("Некорректная версия формата")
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