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
