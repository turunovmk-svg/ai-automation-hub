package com.minis.aiautomationhub.script

/**
 * Разрешение подстановок в строках шагов.
 *
 * Форматы:
 * - {{variableName}}   — значение переменной сценария
 * - {{secret:NAME}}    — секрет из защищённого хранилища
 *
 * Неизвестные переменные разрешаются в пустую строку,
 * неизвестные секреты — в пустую строку (без утечки в логи).
 */
object PlaceholderResolver {

    private val VARIABLE_PATTERN = Regex("""\{\{([A-Za-z_][A-Za-z0-9_]*)}}""")
    private val SECRET_PATTERN = Regex("""\{\{secret:([^}]+)}}""")

    /** Разрешить подстановки переменных. */
    fun resolve(text: String, variables: Map<String, ScriptValue>): String {
        if (text.isEmpty()) return text
        var result = text
        // Секреты
        SECRET_PATTERN.findAll(result).forEach { match ->
            val name = match.groupValues[1]
            val secretValue = SecretStore.get(name) ?: ""
            result = result.replace(match.value, secretValue)
        }
        // Переменные
        VARIABLE_PATTERN.findAll(result).forEach { match ->
            val name = match.groupValues[1]
            val value = variables[name]?.toDisplayString() ?: ""
            result = result.replace(match.value, value)
        }
        return result
    }

    /** Строковое представление значения переменной. */
    private fun ScriptValue.toDisplayString(): String = when (this) {
        is ScriptValue.Str -> value
        is ScriptValue.Num -> {
            if (value % 1.0 == 0.0) value.toLong().toString() else value.toString()
        }
        is ScriptValue.Bool -> value.toString()
    }

    /** Извлечь имена всех секретов, используемых в шаге (для UI). */
    fun extractSecretNames(step: ScriptStep): List<String> {
        return when (step) {
            is ScriptStep.SetVariable -> secretNamesIn(step.value)
            is ScriptStep.Notification -> secretNamesIn(step.text) + secretNamesIn(step.title)
            is ScriptStep.Delay -> emptyList()
            is ScriptStep.Condition ->
                secretNamesIn(step.left) + secretNamesIn(step.right) +
                    step.onTrue.flatMap { extractSecretNames(it) } +
                    step.onFalse.flatMap { extractSecretNames(it) }
            is ScriptStep.Foreach ->
                step.body.flatMap { extractSecretNames(it) }
            is ScriptStep.HttpRequest ->
                secretNamesIn(step.url) + secretNamesIn(step.body ?: "") +
                    step.headers.values.flatMap { secretNamesIn(it) }
            is ScriptStep.Log -> secretNamesIn(step.message)
        }
    }

    private fun secretNamesIn(text: String): List<String> =
        SECRET_PATTERN.findAll(text).map { it.groupValues[1] }.toList()

    private fun secretNamesIn(value: ScriptValue): List<String> =
        if (value is ScriptValue.Str) secretNamesIn(value.value) else emptyList()
}

/**
 * Хранилище секретов.
 *
 * Интерфейс для изоляции движка от Android API.
 * Реализация по умолчанию — in-memory (для тестов);
 * в приложении используется [EncryptedSecretStore].
 */
object SecretStore {
    private val secrets: MutableMap<String, String> = mutableMapOf()

    fun get(name: String): String? = secrets[name]

    fun put(name: String, value: String) {
        secrets[name] = value
    }

    fun has(name: String): Boolean = secrets.containsKey(name)

    fun remove(name: String) {
        secrets.remove(name)
    }

    fun clear() {
        secrets.clear()
    }

    fun allNames(): Set<String> = secrets.keys.toSet()
}