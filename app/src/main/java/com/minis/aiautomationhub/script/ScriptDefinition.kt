package com.minis.aiautomationhub.script

/**
 * Описание детерминированного JSON-сценария.
 *
 * @param id устойчивый идентификатор сценария
 * @param name человекочитаемое имя
 * @param version версия формата сценария
 * @param steps последовательность шагов (непустой список)
 */
data class ScriptDefinition(
    val id: String,
    val name: String,
    val version: Int,
    val steps: List<ScriptStep>,
    /** Позиции узлов графового редактора по id узла (путь "0.t.1"). Опционально, обратно совместимо. */
    val layout: Map<String, NodePos> = emptyMap()
)

/**
 * Сборка сценария, готового к сохранению, из разобранного JSON.
 *
 * Ключевой момент: сохраняется [ScriptDefinition.layout] — позиции узлов
 * графового редактора. Раньше при сохранении layout отбрасывался, и раскладка
 * графа молча терялась при каждом сохранении сценария.
 *
 * @param originalId id существующего сценария (null — создаётся новый)
 * @param name имя сценария из поля редактора
 * @param parsed сценарий, разобранный из JSON (уже провалидированный)
 */
fun assembleSavedScript(
    originalId: String?,
    name: String,
    parsed: ScriptDefinition
): ScriptDefinition = ScriptDefinition(
    id = originalId ?: name.trim().replace(" ", "_"),
    name = name.trim(),
    version = 1,
    steps = parsed.steps,
    layout = parsed.layout
)
