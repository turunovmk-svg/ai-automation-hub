package com.minis.aiautomationhub.script

import com.google.gson.Gson
import com.google.gson.GsonBuilder
import com.google.gson.JsonDeserializationContext
import com.google.gson.JsonDeserializer
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.reflect.TypeToken
import java.lang.reflect.Type

/**
 * Единый Gson с адаптером sealed-модели ([ScriptStepTypeAdapterFactory]).
 *
 * Без адаптера сериализация сценариев с шагами не Round-Trip'ится
 * (Gson создаёт LinkedTreeMap вместо sealed-классов).
 * Использовать везде вместо `Gson()`.
 */
object ModelGson {
    val gson: Gson = GsonBuilder()
        .registerTypeAdapterFactory(ScriptStepTypeAdapterFactory())
        .registerTypeAdapter(
            object : TypeToken<ExecutionCheckpoint>() {}.type,
            ExecutionCheckpointDeserializer()
        )
        .create()
}

/**
 * Десериализатор [ExecutionCheckpoint] с обратной совместимостью:
 * для старых чекпоинтов (без поля `completedStepIds`) заполняет пустое множество,
 * чтобы избежать NPE при доступе к `completedStepIds.isEmpty()`.
 */
private class ExecutionCheckpointDeserializer : JsonDeserializer<ExecutionCheckpoint> {
    override fun deserialize(
        json: JsonElement,
        typeOfT: Type,
        context: JsonDeserializationContext
    ): ExecutionCheckpoint {
        val obj = json.asJsonObject
        val scriptId: String = obj.get("scriptId").asString
        val stepIndex: Int = obj.get("stepIndex").asInt
        val variablesType = object : TypeToken<Map<String, ScriptValue>>() {}.type
        val variablesElement = obj.get("variables")
        val variables: Map<String, ScriptValue> = if (variablesElement == null || variablesElement.isJsonNull) {
            emptyMap()
        } else {
            context.deserialize(variablesElement, variablesType) ?: emptyMap()
        }
        val completedStepIds: Set<String> = if (obj.has("completedStepIds") && !obj.get("completedStepIds").isJsonNull) {
            val idsType = object : TypeToken<Set<String>>() {}.type
            context.deserialize(obj.get("completedStepIds"), idsType)
        } else {
            emptySet<String>()
        }
        val secretDerivedVariables: Set<String> = if (obj.has("secretDerivedVariables") && !obj.get("secretDerivedVariables").isJsonNull) {
            val namesType = object : TypeToken<Set<String>>() {}.type
            context.deserialize(obj.get("secretDerivedVariables"), namesType)
        } else {
            emptySet<String>()
        }
        // New checkpoints are bound to the exact executable workflow. Preserve this
        // field during encrypted checkpoint round-trips; missing values remain empty
        // and are rejected by the resume validation (fail closed).
        val workflowFingerprint = obj.get("workflowFingerprint")
            ?.takeUnless { it.isJsonNull }
            ?.asString
            ?: ""
        // Gson uses this custom deserializer, so constructor defaults are NOT applied
        // to omitted fields. Missing resumeSafe must fail closed: older checkpoints
        // cannot prove that their cursor is outside a repeated loop body.
        val resumeSafe = obj.get("resumeSafe")
            ?.takeUnless { it.isJsonNull }
            ?.asBoolean
            ?: false
        return ExecutionCheckpoint(
            scriptId,
            stepIndex,
            variables,
            completedStepIds,
            secretDerivedVariables,
            workflowFingerprint,
            resumeSafe
        )
    }
}
