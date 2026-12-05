package com.minis.aiautomationhub.script

/**
 * Преобразование текстового представления значения в [ScriptValue] и обратно
 * — используется визуальным редактором (поля ввода) и тестами round-trip.
 *
 * Правила разбора строки:
 *  - `{{имя}}` целиком — ссылка на переменную (Str с плейсхолдером);
 *  - `true` / `false` — Bool;
 *  - целое/дробное число — Num;
 *  - `null` — Null;
 *  - остальное — Str (как введено).
 */
object ScriptValueParser {

    private val PLACEHOLDER = Regex("\\{\\{\\s*[^{}]+?\\s*\\}\\}")
    private val NUMBER = Regex("^-?\\d+(\\.\\d+)?$")

    fun parseValueText(text: String): ScriptValue {
        val trimmed = text.trim()
        return when {
            PLACEHOLDER.matchEntire(trimmed) != null -> ScriptValue.Str(trimmed)
            trimmed == "true" -> ScriptValue.Bool(true)
            trimmed == "false" -> ScriptValue.Bool(false)
            trimmed == "null" -> ScriptValue.Null
            NUMBER.matches(trimmed) -> ScriptValue.Num(trimmed.toDouble())
            else -> ScriptValue.Str(text)
        }
    }

    /**
     * Текстовое представление для редактирования (обратное к parseValueText
     * для поддерживаемых типов).
     */
    fun toValueText(value: ScriptValue): String {
        return when (value) {
            is ScriptValue.Null -> "null"
            is ScriptValue.Bool -> value.value.toString()
            is ScriptValue.Num -> {
                val d = value.value
                if (d == d.toLong().toDouble()) d.toLong().toString() else d.toString()
            }
            is ScriptValue.Str -> value.value
        }
    }

    /**
     * Разбор списка пар "ключ: значение" (по одной на строку) — для заголовков HTTP.
     * Пустые строки и строки без ':' пропускаются.
     */
    fun parseKeyValueLines(text: String): Map<String, String> {
        val result = linkedMapOf<String, String>()
        for (line in text.lines()) {
            val trimmed = line.trim()
            if (trimmed.isEmpty()) continue
            val idx = trimmed.indexOf(':')
            if (idx <= 0) continue
            result[trimmed.substring(0, idx).trim()] = trimmed.substring(idx + 1).trim()
        }
        return result
    }

    /**
     * Разбор списка "имя = путь" (по одной на строку) — для extract HTTP-шага.
     */
    fun parseNamePathLines(text: String): Map<String, String> {
        val result = linkedMapOf<String, String>()
        for (line in text.lines()) {
            val trimmed = line.trim()
            if (trimmed.isEmpty()) continue
            val idx = trimmed.indexOf('=')
            if (idx <= 0) continue
            val name = trimmed.substring(0, idx).trim()
            val path = trimmed.substring(idx + 1).trim()
            if (name.isNotEmpty() && path.isNotEmpty()) result[name] = path
        }
        return result
    }

    fun toKeyValueLines(map: Map<String, String>): String {
        return map.entries.joinToString("\n") { "${it.key}: ${it.value}" }
    }

    fun toNamePathLines(map: Map<String, String>): String {
        return map.entries.joinToString("\n") { "${it.key} = ${it.value}" }
    }
}
