package com.minis.aiautomationhub.script

import org.json.JSONArray
import org.json.JSONObject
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

    /**
     * Формирует документ экспорта для набора сценариев.
     */
    fun export(scripts: List<ScriptDefinition>, exportedAt: Long = System.currentTimeMillis()): String {
        val array = JSONArray()
        for (script in scripts) {
            array.put(JSONObject(ScriptJsonParser.serialize(script)))
        }
        val wrapper = JSONObject()
        wrapper.put("app", APP_ID)
        wrapper.put("version", FORMAT_VERSION)
        wrapper.put("exportedAt", exportedAt)
        wrapper.put("scripts", array)
        return wrapper.toString(2)
    }

    /**
     * Разбирает документ экспорта (или одиночный сценарий) в список сценариев.
     * Бросает IllegalArgumentException при некорректных данных.
     */
    fun parse(json: String): List<ScriptDefinition> {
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
        return scripts.map { script ->
            if (existingIds.contains(script.id)) {
                script.copy(id = "imp-${UUID.randomUUID().toString().take(8)}")
            } else {
                script
            }
        }
    }
}
