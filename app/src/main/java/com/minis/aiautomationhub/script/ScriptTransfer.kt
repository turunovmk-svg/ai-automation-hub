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
 * Импорт проходит структурную проверку и [ScriptGraphValidator]; если хотя бы одна
 * запись повреждена или содержит критическую ошибку графа, отклоняется весь пакет.
 * Это не заменяет повторную проверку на границе исполнения.
 */
object ScriptTransfer {

    const val APP_ID = "ai-automation-hub"
    const val FORMAT_VERSION = 1
    const val MAX_IMPORT_CHARS = 1_000_000
    const val MAX_IMPORTED_SCRIPTS = 1_000

    private val gson = ModelGson.gson

    /** Сформировать документ экспорта. */
    fun export(scripts: List<ScriptDefinition>, exportedAt: Long = System.currentTimeMillis()): String {
        require(scripts.size <= MAX_IMPORTED_SCRIPTS) { "Слишком много сценариев для экспорта" }
        val serializedScripts = ArrayList<Map<*, *>>(scripts.size)
        var serializedChars = 0L
        scripts.forEachIndexed { index, script ->
            validateImportedScript(script, index + 1)
            val serialized = gson.toJson(script)
            serializedChars += serialized.length
            require(serializedChars <= MAX_IMPORT_CHARS) {
                "Экспорт слишком большой для безопасного импорта"
            }
            serializedScripts += gson.fromJson(serialized, Map::class.java)
        }
        val doc = mapOf(
            "app" to APP_ID,
            "version" to FORMAT_VERSION,
            "exportedAt" to exportedAt,
            "scripts" to serializedScripts
        )
        val json = gson.toJson(doc)
        require(json.length <= MAX_IMPORT_CHARS) { "Экспорт слишком большой для безопасного импорта" }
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
        if (json.length > MAX_IMPORT_CHARS) {
            throw IllegalArgumentException("Документ импорта слишком большой (максимум 1 000 000 символов)")
        }

        val root = ScriptDefinition.fromJsonSafe(gson, json)
        if (root != null) {
            // Одиночный сценарий без обёртки: не импортировать граф, который
            // движок впоследствии отклонит или не сможет выполнить безопасно.
            validateImportedScript(root, 1)
            return listOf(root)
        }

        val parsedRoot: Any? = try {
            gson.fromJson(json, object : TypeToken<Map<*, *>>() {}.type)
        } catch (_: Exception) {
            throw IllegalArgumentException("Некорректный JSON")
        }
        val map = parsedRoot as? Map<*, *>
            ?: throw IllegalArgumentException("Документ должен быть JSON-объектом")

        val app = map["app"]
        if (app != null && app != APP_ID) {
            throw IllegalArgumentException("Документ от другого приложения: $app")
        }
        val rawVersion = map["version"] as? Number
            ?: throw IllegalArgumentException("Документ не содержит корректную версию формата")
        val numericVersion = rawVersion.toDouble()
        if (!numericVersion.isFinite() || numericVersion % 1.0 != 0.0 ||
            numericVersion < Int.MIN_VALUE.toDouble() || numericVersion > Int.MAX_VALUE.toDouble()
        ) {
            throw IllegalArgumentException("Документ не содержит корректную версию формата")
        }
        val version = numericVersion.toInt()
        if (version != FORMAT_VERSION) {
            throw IllegalArgumentException("Неподдерживаемая версия формата: " + version)
        }

        val scriptsRaw = map["scripts"] as? List<*>
            ?: throw IllegalArgumentException("Документ не содержит массива scripts")
        if (scriptsRaw.isEmpty()) throw IllegalArgumentException("В документе нет сценариев")
        if (scriptsRaw.size > MAX_IMPORTED_SCRIPTS) throw IllegalArgumentException("Слишком много сценариев")

        val parsed = scriptsRaw.mapIndexed { index, raw ->
            val item = raw as? Map<*, *>
                ?: throw IllegalArgumentException("Неверный формат сценария №" + (index + 1))
            val script = ScriptDefinition.fromJsonSafe(gson, gson.toJson(item))
                ?: throw IllegalArgumentException("Повреждён сценарий №" + (index + 1))
            validateImportedScript(script, index + 1)
            script
        }
        if (parsed.map { it.id }.toSet().size != parsed.size) {
            throw IllegalArgumentException("Повторяющиеся ID сценариев в импорте")
        }
        return parsed
    }

    /**
     * Import is an untrusted-data boundary. Reject critical graph errors before any
     * caller can persist the document; warnings remain visible to the editor and are
     * not treated as a fatal import failure.
     */
    private fun validateImportedScript(script: ScriptDefinition, index: Int) {
        val issues = try {
            ScriptGraphValidator.validate(script)
        } catch (_: Exception) {
            throw IllegalArgumentException("Не удалось проверить сценарий №$index")
        }
        val errors = issues.count { it.severity == Severity.ERROR }
        if (errors > 0) {
            throw IllegalArgumentException("Сценарий №$index содержит критические ошибки: $errors")
        }
    }
}