package com.minis.aiautomationhub.script

/**
 * Типизированное значение переменной сценария.
 * Ограниченный набор типов вместо произвольного Any?.
 */
sealed class ScriptValue {
    object Null : ScriptValue()
    data class Bool(val value: Boolean) : ScriptValue()
    data class Num(val value: Double) : ScriptValue()
    data class Str(val value: String) : ScriptValue()

    companion object {
        fun fromAny(value: Any?): ScriptValue {
            return when (value) {
                null -> Null
                is Boolean -> Bool(value)
                is Int -> Num(value.toDouble())
                is Long -> Num(value.toDouble())
                is Double -> Num(value)
                is Float -> Num(value.toDouble())
                is String -> Str(value)
                else -> Str(value.toString())
            }
        }

        fun toAny(scriptValue: ScriptValue): Any? {
            return when (scriptValue) {
                is Null -> null
                is Bool -> scriptValue.value
                is Num -> scriptValue.value
                is Str -> scriptValue.value
            }
        }
    }
}
