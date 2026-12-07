package com.minis.aiautomationhub.script

/**
 * Модель сценария автоматизации AI Automation Hub.
 *
 * Сценарий — именованный набор шагов, которые выполняются последовательно.
 * Шаги описываются моделью [ScriptStep]. Сценарий может содержать ветвления
 * и циклы через вложенные [ScriptStep.Condition] и [ScriptStep.Foreach].
 *
 * @property id уникальный идентификатор сценария
 * @property name человекочитаемое имя
 * @property version версия для разрешения конфликтов синхронизации
 * @property steps список шагов верхнего уровня
 * @property status текущий статус (idle, queued, running и т.д.)
 * @property layout позиции узлов для визуального редактора (x, y, width, height)
 */
data class ScriptDefinition(
    val id: String,
    val name: String,
    val version: Int = 1,
    val steps: List<ScriptStep> = emptyList(),
    val status: ScriptStatus = ScriptStatus.QUEUED,
    val layout: Map<String, NodePosition>? = null,
    val connections: Map<String, List<String>> = emptyMap()
) {
    companion object {
        /**
         * Null-safe разбор JSON сценария.
         *
         * Gson не вызывает Kotlin-конструктор, поэтому default values
         * (steps, connections, version, status) НЕ применяются при отсутствии
         * полей в JSON — старая запись без connections дала бы null и NPE.
         * Здесь результат нормализуется: отсутствующие поля заменяются на
         * значения по умолчанию, битые записи (без id/name) отбрасываются.
         */
        fun fromJsonSafe(gson: com.google.gson.Gson, json: String): ScriptDefinition? {
            return try {
                val parsed = gson.fromJson(json, ScriptDefinition::class.java) ?: return null
                val steps = parsed.steps ?: emptyList()
                val connections = parsed.connections ?: emptyMap()
                val version = if (parsed.version <= 0) 1 else parsed.version
                val status = parsed.status ?: ScriptStatus.QUEUED
                if (parsed.id.isNullOrBlank() || parsed.name.isNullOrBlank()) return null
                parsed.copy(
                    steps = steps,
                    connections = connections,
                    version = version,
                    status = status
                )
            } catch (e: Exception) {
                null
            }
        }
    }
}

/** Позиция и размер узла на визуальной схеме редактора. */
data class NodePosition(
    val x: Float,
    val y: Float,
    val width: Float = 200f,
    val height: Float = 80f
)

/**
 * Значение переменной сценария.
 *
 * Используется для параметров шагов, условий и подстановок.
 */
sealed class ScriptValue {
    data class Str(val value: String) : ScriptValue()
    data class Num(val value: Double) : ScriptValue()
    data class Bool(val value: Boolean) : ScriptValue()
}

/**
 * Шаг сценария.
 *
 * Все шаги поддерживают параметры через подстановки:
 * - {{variableName}} — значение переменной
 * - {{secret:NAME}} — секрет из защищённого хранилища
 */
sealed class ScriptStep {
    /** Уникальный идентификатор шага для связей в графе редактора. */
    abstract val id: String

    /** Установить переменную. */
    data class SetVariable(
        val name: String,
        val value: ScriptValue,
        override val id: String = java.util.UUID.randomUUID().toString()
    ) : ScriptStep()

    /** Показать уведомление. */
    data class Notification(
        val title: String,
        val text: String,
        override val id: String = java.util.UUID.randomUUID().toString()
    ) : ScriptStep()

    /** Задержка выполнения. */
    data class Delay(
        val ms: Long,
        override val id: String = java.util.UUID.randomUUID().toString()
    ) : ScriptStep()

    /** Условная проверка с ветвлением. */
    data class Condition(
        val left: ScriptValue,
        val operator: String,
        val right: ScriptValue,
        val onTrue: List<ScriptStep>,
        val onFalse: List<ScriptStep>,
        override val id: String = java.util.UUID.randomUUID().toString()
    ) : ScriptStep()

    /** Цикл по коллекции (значение переменной — элементы через запятую). */
    data class Foreach(
        val collectionVariable: String,
        val itemVariable: String,
        val body: List<ScriptStep>,
        override val id: String = java.util.UUID.randomUUID().toString()
    ) : ScriptStep()

    /** Цикл с фиксированным числом итераций (ограничен лимитом движка). */
    data class Loop(
        val count: Int,
        val body: List<ScriptStep>,
        override val id: String = java.util.UUID.randomUUID().toString()
    ) : ScriptStep()

    /** Запрос подтверждения пользователя с ветками подтвердить/отменить. */
    data class UserConfirmation(
        val prompt: String,
        val onConfirm: List<ScriptStep>,
        val onCancel: List<ScriptStep>,
        override val id: String = java.util.UUID.randomUUID().toString()
    ) : ScriptStep()

    /** Запустить установленное приложение по имени пакета. */
    data class LaunchApp(
        val packageName: String,
        override val id: String = java.util.UUID.randomUUID().toString()
    ) : ScriptStep()

    /** Открыть URL во внешнем браузере/приложении по intent. */
    data class OpenUrl(
        val url: String,
        override val id: String = java.util.UUID.randomUUID().toString()
    ) : ScriptStep()

    /**
     * HTTP-запрос с защитой (SSRF через [HttpEngine]).
     *
     * Ответ может быть сохранён целиком ([storeResponseAs]), статус —
     * [storeStatusAs], отдельные JSON-поля — [extract] (путь → переменная).
     */
    data class HttpRequest(
        val method: String,
        val url: String,
        val body: String? = null,
        val headers: Map<String, String> = emptyMap(),
        val query: Map<String, String> = emptyMap(),
        val timeoutMs: Long = 15_000,
        val maxRetries: Int = 0,
        val retryDelayMs: Long = 1_000,
        val storeResponseAs: String? = null,
        val storeStatusAs: String? = null,
        val extract: Map<String, String> = emptyMap(),
        val failOnHttpError: Boolean = true,
        override val id: String = java.util.UUID.randomUUID().toString()
    ) : ScriptStep()

    /** Запись в журнал выполнения. */
    data class Log(
        val message: String,
        override val id: String = java.util.UUID.randomUUID().toString()
    ) : ScriptStep()
}