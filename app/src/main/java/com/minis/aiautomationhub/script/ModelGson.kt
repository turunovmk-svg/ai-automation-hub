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
        // A malformed/incomplete checkpoint must become an invalid sentinel that
        // ScriptEngine rejects. Never let Gson return null into Kotlin non-null fields.
        val obj = json as? JsonObject ?: return invalidCheckpoint()
        val scriptIdElement = obj.get("scriptId")
        val stepIndexElement = obj.get("stepIndex")
        val variablesElement = obj.get("variables")

        if (scriptIdElement == null || scriptIdElement.isJsonNull ||
            !scriptIdElement.isJsonPrimitive || !scriptIdElement.asJsonPrimitive.isString ||
            scriptIdElement.asString.isBlank() ||
            stepIndexElement == null || stepIndexElement.isJsonNull ||
            !stepIndexElement.isJsonPrimitive || !stepIndexElement.asJsonPrimitive.isNumber ||
            variablesElement == null || variablesElement.isJsonNull || !variablesElement.isJsonObject
        ) {
            return invalidCheckpoint()
        }

        return try {
            val variablesType = object : TypeToken<Map<String, ScriptValue>>() {}.type
            val variables: Map<String, ScriptValue> =
                context.deserialize<Map<String, ScriptValue>>(variablesElement, variablesType)
                    ?: return invalidCheckpoint()

            val completedStepIds: Set<String> = readOptionalStringSet(
                obj, "completedStepIds", context
            ) ?: return invalidCheckpoint()
            val secretDerivedVariables: Set<String> = readOptionalStringSet(
                obj, "secretDerivedVariables", context
            ) ?: return invalidCheckpoint()

            val fingerprintElement = obj.get("workflowFingerprint")
            val workflowFingerprint = if (fingerprintElement != null &&
                !fingerprintElement.isJsonNull && fingerprintElement.isJsonPrimitive &&
                fingerprintElement.asJsonPrimitive.isString
            ) fingerprintElement.asString else null

            ExecutionCheckpoint(
                scriptId = scriptIdElement.asString,
                stepIndex = stepIndexElement.asInt,
                variables = variables,
                completedStepIds = completedStepIds,
                secretDerivedVariables = secretDerivedVariables,
                workflowFingerprint = workflowFingerprint
            )
        } catch (_: Exception) {
            invalidCheckpoint()
        }
    }

    private fun readOptionalStringSet(
        obj: JsonObject,
        name: String,
        context: JsonDeserializationContext
    ): Set<String>? {
        val element = obj.get(name)
        // Older checkpoints omitted these additive fields; retain compatibility.
        if (element == null || element.isJsonNull) return emptySet()
        if (!element.isJsonArray) return null
        val idsType = object : TypeToken<Set<String>>() {}.type
        return try {
            context.deserialize<Set<String>>(element, idsType)
        } catch (_: Exception) {
            null
        }
    }

    private fun invalidCheckpoint() = ExecutionCheckpoint(
        scriptId = "",
        stepIndex = -1,
        variables = emptyMap(),
        completedStepIds = emptySet(),
        secretDerivedVariables = emptySet()
    )
}
