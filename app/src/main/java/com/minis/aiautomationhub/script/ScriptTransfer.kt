package com.minis.aiautomationhub.script

import org.json.JSONArray
import org.json.JSONObject
import java.io.Reader
import java.util.UUID

/**
 * Формат обмена сценариями (импорт/экспорт).
 *
 * Формат файла:
 * ```json
 * {
 *   "app": "ai-automation-hub",
 *   "version": 1,
 *   "exportedAt": 1700000000000,
 *   "scripts": [ { ...сценарий... } ]
 * }
 * ```
 *
 * Для совместимости принимается и одиночный сценарий (объект с полями
 * id/name/version/steps) без обёртки.
 */
object ScriptTransfer {

    const val APP_ID = "ai-automation-hub"
    const val FORMAT_VERSION = 1
    const val MAX_DOCUMENT_CHARS = 5 * 1024 * 1024
    const val MAX_IMPORTED_SCRIPTS = 500

    /** Reads a JSON document with a hard character limit before allocating an unbounded String. */
    internal fun readDocument(reader: Reader, maxChars: Int = MAX_DOCUMENT_CHARS): String {
        require(maxChars > 0) { "maxChars must be positive" }
        val result = StringBuilder(minOf(maxChars, 16 * 1024))
        val buffer = CharArray(8192)
        while (true) {
            val count = reader.read(buffer)
            if (count < 0) break
            require(result.length + count <= maxChars) { "Импортируемый файл превышает лимит размера" }
            result.append(buffer, 0, count)
        }
        return result.toString()
    }

    /**
     * Формирует документ экспорта для набора сценариев.
     */
    fun export(scripts: List<ScriptDefinition>, exportedAt: Long = System.currentTimeMillis()): String {
        require(scripts.size <= MAX_IMPORTED_SCRIPTS) {
            "Экспорт ограничен $MAX_IMPORTED_SCRIPTS сценариями"
        }
        val wrapper = JSONObject()
        wrapper.put("app", APP_ID)
        wrapper.put("formatVersion", FORMAT_VERSION)
        wrapper.put("exportedAt", exportedAt)
        val array = JSONArray()
        var totalScriptChars = 0
        for (script in scripts) {
            val serialized = ScriptJsonParser.serialize(script)
            // Never create an export that the import path itself would reject.
            ScriptJsonParser.parse(serialized)
            totalScriptChars += serialized.length
            require(totalScriptChars <= MAX_DOCUMENT_CHARS) {
                "Экспортируемый файл превышает лимит размера"
            }
            array.put(JSONObject(serialized))
        }
        wrapper.put("scripts", array)
        return wrapper.toString(2).also { json ->
            require(json.length <= MAX_DOCUMENT_CHARS) {
                "Экспортируемый файл превышает лимит размера"
            }
        }
    }

    /**
     * Разбирает документ экспорта (или одиночный сценарий) в список сценариев.
     * Бросает IllegalArgumentException при некорректных данных.
     */
    fun parse(json: String): List<ScriptDefinition> {
        if (json.length > MAX_DOCUMENT_CHARS) {
            throw IllegalArgumentException("Импортируемый файл превышает лимит размера")
        }
        if (json.isBlank()) {
            throw IllegalArgumentException("Импортируемый документ пуст")
        }
        val root = try {
            JSONObject(json.trim())
        } catch (e: Exception) {
            throw IllegalArgumentException("Некорректный JSON: ${e.message}")
        }
        val array = if (root.has("scripts")) {
            root.optJSONArray("scripts") ?: throw IllegalArgumentException("Поле scripts не является массивом")
        } else {
            JSONArray().put(root)
        }
        if (array.length() == 0) {
            throw IllegalArgumentException("В документе нет ни одного сценария")
        }
        if (array.length() > MAX_IMPORTED_SCRIPTS) {
            throw IllegalArgumentException("В документе больше $MAX_IMPORTED_SCRIPTS сценариев")
        }
        val result = mutableListOf<ScriptDefinition>()
        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i) ?: throw IllegalArgumentException("Элемент $i не является объектом сценария")
            result.add(ScriptJsonParser.parse(obj.toString()))
        }
        return result
    }

    /**
     * Готовит сценарии к сохранению: если id уже существует, выдаёт новый id,
     * чтобы импорт не перезаписывал существующий сценарий.
     */
    fun prepareForImport(scripts: List<ScriptDefinition>, existingIds: Set<String>): List<ScriptDefinition> {
        val reservedIds = existingIds.toMutableSet()
        return scripts.map { script ->
            if (script.id in reservedIds) {
                var newId: String
                do {
                    newId = "imp-${UUID.randomUUID().toString().take(8)}"
                } while (newId in reservedIds)
                reservedIds += newId
                script.copy(id = newId)
            } else {
                reservedIds += script.id
                script
            }
        }
    }
}
