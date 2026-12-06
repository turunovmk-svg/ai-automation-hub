package com.minis.aiautomationhub.script

/**
 * Переменные одного запуска сценария.
 * Каждый запуск получает независимый контекст.
 */
class ExecutionContext {
    private val variables = mutableMapOf<String, ScriptValue>()

    fun get(key: String): ScriptValue? {
        return variables[key]
    }

    fun put(key: String, value: ScriptValue) {
        variables[key] = value
    }

    fun remove(key: String) {
        variables.remove(key)
    }

    fun clear() {
        variables.clear()
    }

    fun keys(): Set<String> {
        return variables.keys
    }

    fun snapshot(): Map<String, ScriptValue> {
        return variables.toMap()
    }
}
