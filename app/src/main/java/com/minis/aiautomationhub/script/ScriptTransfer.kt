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
 * Импорт валидируется через [ScriptDefinition.fromJsonSafe]. Если хотя бы одна
 * запись повреждена, весь документ отклоняется, чтобы не допустить тихой частичной потери данных.
 * Экспорт содержит только валидные сценарии.
 */
data class ScriptImportItem(
    val id: String,
    val name: String
)

/**
 * Read-only import/restore preview. It deliberately exposes metadata only—not step
 * payloads, headers, secret references, or any other potentially sensitive workflow data.
 */
data class ScriptImportPreview(
    val newScripts: List<ScriptImportItem>,
    val replacements: List<ScriptImportItem>,
    val unchanged: List<ScriptImportItem>
) {
    val totalCount: Int get() = newScripts.size + replacements.size + unchanged.size
    val requiresOverwriteConfirmation: Boolean get() = replacements.isNotEmpty()
}

/**
 * Safe workflow diff: exposes only field-level change flags, never actual values or action
 * payloads. The UI can present a review summary before a controlled promotion.
 */
data class ScriptDiffPreview(
    val id: String,
    val nameChanged: Boolean,
    val versionChanged: Boolean,
    val stepsChanged: Boolean,
    val connectionsChanged: Boolean,
    val layoutChanged: Boolean
) {
    val hasChanges: Boolean
        get() = nameChanged || versionChanged || stepsChanged || connectionsChanged || layoutChanged
}

object ScriptTransfer {

    const val APP_ID = "ai-automation-hub"
    const val FORMAT_VERSION = 1
    const val MAX_IMPORT_CHARS = 5_000_000
    const val MAX_SCRIPTS_PER_DOCUMENT = 500
    private const val MAX_JSON_NESTING_DEPTH = 66 // script limit 64 plus wrapper object/array

    private val gson = ModelGson.gson

    /** Bound nesting and reject unbalanced JSON before Gson allocates the wrapper object graph. */
    private fun hasSafeJsonNesting(json: String): Boolean {
        val stack = ArrayList<Char>()
        var inString = false
        var escaped = false
        for (char in json) {
            if (inString) {
                when {
                    escaped -> escaped = false
                    char == '\\\\' -> escaped = true
                    char == '"' -> inString = false
                }
                continue
            }
            when (char) {
                '"' -> inString = true
                '{', '[' -> {
                    stack.add(char)
                    if (stack.size > MAX_JSON_NESTING_DEPTH) return false
                }
                '}', ']' -> {
                    val opening = stack.lastOrNull() ?: return false
                    if ((char == '}' && opening != '{') || (char == ']' && opening != '[')) return false
                    stack.removeAt(stack.lastIndex)
                }
            }
        }
        return stack.isEmpty() && !inString && !escaped
    }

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

    /**
     * Validate the complete document and produce a metadata-only restore preview.
     * No repository writes occur here. Existing IDs with changed content are reported
     * as replacements so callers must obtain explicit overwrite consent before saving.
     */
    fun previewImport(json: String, existingScripts: List<ScriptDefinition>): ScriptImportPreview {
        val incoming = parse(json)
        val existingById = existingScripts.associateBy { it.id }
        val additions = mutableListOf<ScriptImportItem>()
        val replacements = mutableListOf<ScriptImportItem>()
        val unchanged = mutableListOf<ScriptImportItem>()

        for (script in incoming) {
            val item = ScriptImportItem(id = script.id, name = script.name)
            val existing = existingById[script.id]
            when {
                existing == null -> additions += item
                gson.toJson(existing) == gson.toJson(script) -> unchanged += item
                else -> replacements += item
            }
        }
        return ScriptImportPreview(additions, replacements, unchanged)
    }

    /**
     * Compare two versions of the same workflow without exposing step arguments or secrets.
     * This is a pure preview; persistence/promotion remains the caller's responsibility.
     */
    fun previewDiff(existing: ScriptDefinition, incoming: ScriptDefinition): ScriptDiffPreview {
        require(existing.id == incoming.id) {
            "Нельзя сравнивать сценарии с разными идентификаторами"
        }
        return ScriptDiffPreview(
            id = existing.id,
            nameChanged = existing.name != incoming.name,
            versionChanged = existing.version != incoming.version,
            stepsChanged = gson.toJson(existing.steps) != gson.toJson(incoming.steps),
            connectionsChanged = gson.toJson(existing.connections) != gson.toJson(incoming.connections),
            layoutChanged = gson.toJson(existing.layout) != gson.toJson(incoming.layout)
        )
    }

    /**
     * Export files are portable and may leave the device. Reject literal credential-bearing
     * headers rather than serializing provider keys, cookies, tokens, or session values.
     * Secret references are portable; secret-derived runtime variables are not safe to
     * export as a credential source because their provenance cannot be proven here.
     */
    private fun containsUnsafeSensitiveHeaders(root: List<ScriptStep>): Boolean {
        val pending = java.util.ArrayDeque<List<ScriptStep>>()
        pending.addLast(root)
        while (pending.isNotEmpty()) {
            for (step in pending.removeLast()) {
                when (step) {
                    is ScriptStep.HttpRequest -> {
                        if (HeaderSecretValidator.hasUnsafeSensitiveHeaders(step.headers)) return true
                    }
                    is ScriptStep.Condition -> {
                        pending.addLast(step.onTrue)
                        pending.addLast(step.onFalse)
                    }
                    is ScriptStep.Foreach -> pending.addLast(step.body)
                    is ScriptStep.Loop -> pending.addLast(step.body)
                    is ScriptStep.UserConfirmation -> {
                        pending.addLast(step.onConfirm)
                        pending.addLast(step.onCancel)
                    }
                    else -> Unit
                }
            }
        }
        return false
    }

    /** Сформировать документ экспорта. */
    fun export(scripts: List<ScriptDefinition>, exportedAt: Long = System.currentTimeMillis()): String {
        require(scripts.isNotEmpty()) { "Нельзя экспортировать пустой список сценариев" }
        require(scripts.size <= MAX_SCRIPTS_PER_DOCUMENT) {
            "В одном документе можно экспортировать не более $MAX_SCRIPTS_PER_DOCUMENT сценариев"
        }
        val scriptMaps = ArrayList<Map<*, *>>(scripts.size)
        val scriptIds = mutableSetOf<String>()
        var serializedChars = 256 // reserve room for the envelope and JSON punctuation
        for (script in scripts) {
            require(!containsUnsafeSensitiveHeaders(script.steps)) {
                "Экспорт остановлен: удалите секретные значения из HTTP-заголовков и используйте ссылки на секреты"
            }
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
            // Imported metadata is untrusted; never echo it into user-visible errors.
            throw IllegalArgumentException("Документ создан другим приложением")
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
        require(scriptsRaw.size <= MAX_SCRIPTS_PER_DOCUMENT) {
            "В одном документе можно импортировать не более $MAX_SCRIPTS_PER_DOCUMENT сценариев"
        }

        // Reject the whole document on any malformed entry. Silently skipping records
        // makes a successful-looking import lose user data without an explicit warning.
        val parsed = scriptsRaw.map { raw ->
            val scriptMap = raw as? Map<*, *>
                ?: throw IllegalArgumentException("Документ содержит некорректную запись сценария")
            ScriptDefinition.fromJsonSafe(gson, gson.toJson(scriptMap))
                ?: throw IllegalArgumentException("Документ содержит некорректный сценарий")
        }
        require(parsed.isNotEmpty()) { "В документе нет сценариев" }
        if (parsed.map { it.id }.toSet().size != parsed.size) {
            throw IllegalArgumentException("Документ содержит повторяющиеся идентификаторы сценариев")
        }
        return parsed
    }
}