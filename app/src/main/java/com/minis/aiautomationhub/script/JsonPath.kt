package com.minis.aiautomationhub.script

import org.json.JSONArray
import org.json.JSONObject

/**
 * Извлечение значения из JSON по простому пути.
 *
 * Поддерживаемые пути: `field`, `nested.field`, `items.0.id`, `items[0].id`.
 * Пустой путь означает корень документа.
 */
object JsonPath {

    class PathException(message: String) : IllegalArgumentException(message)

    /**
     * Извлекает значение по пути. Бросает [PathException], если путь
     * не найден или значение не является объектом/массивом.
     */
    fun extract(json: String, path: String): ScriptValue {
        val root = try {
            JSONObject(json)
        } catch (e: Exception) {
            try {
                JSONArray(json)
            } catch (e2: Exception) {
                throw PathException("Response is not valid JSON: ${e.message}")
            }
        }
        return extract(root, path)
    }

    /**
     * Извлекает значение по пути из уже разобранного JSON.
     */
    fun extract(root: Any, path: String): ScriptValue {
        if (path.isBlank()) {
            return toScriptValue(root)
        }
        val segments = splitPath(path)
        var current: Any? = root
        for (segment in segments) {
            if (current == null) {
                throw PathException("JSON path '$path' not found: intermediate value is null")
            }
            current = when (current) {
                is JSONObject -> {
                    if (!current.has(segment)) {
                        throw PathException("JSON path '$path' not found: missing field '$segment'")
                    }
                    current.get(segment)
                }
                is JSONArray -> {
                    val index = segment.toIntOrNull()
                        ?: throw PathException("JSON path '$path' not found: '$segment' is not an array index")
                    if (index < 0 || index >= current.length()) {
                        throw PathException("JSON path '$path' not found: index $index out of bounds")
                    }
                    current.get(index)
                }
                else -> throw PathException("JSON path '$path' not found: cannot traverse into scalar value")
            }
        }
        return toScriptValue(current ?: org.json.JSONObject.NULL)
    }

    /**
     * Извлекает значение, возвращая null вместо исключения.
     */
    fun extractOrNull(json: String, path: String): ScriptValue? {
        return try {
            extract(json, path)
        } catch (e: PathException) {
            null
        }
    }

    private fun splitPath(path: String): List<String> {
        val normalized = path.replace("[", ".").replace("]", "")
        return normalized.split(".").filter { it.isNotBlank() }
    }

    /**
     * Публичная обёртка для преобразования элемента JSON в [ScriptValue]
     * (используется шагом ForEach).
     */
    fun anyToScriptValue(value: Any?): ScriptValue = toScriptValue(value ?: org.json.JSONObject.NULL)

    private fun toScriptValue(value: Any?): ScriptValue {
        return when (value) {
            null, org.json.JSONObject.NULL -> ScriptValue.JsonNull
            is Boolean -> ScriptValue.Bool(value)
            is Int -> ScriptValue.Num(value.toDouble())
            is Long -> ScriptValue.Num(value.toDouble())
            is Double -> ScriptValue.Num(value)
            is JSONObject -> ScriptValue.Str(value.toString())
            is JSONArray -> ScriptValue.Str(value.toString())
            is String -> ScriptValue.Str(value)
            else -> ScriptValue.Str(value.toString())
        }
    }
}
