package com.minis.aiautomationhub.script

import com.google.gson.Gson
import com.google.gson.TypeAdapter
import com.google.gson.TypeAdapterFactory
import com.google.gson.reflect.TypeToken
import com.google.gson.stream.JsonReader
import com.google.gson.stream.JsonToken
import com.google.gson.stream.JsonWriter

/**
 * Gson-адаптер для sealed-иерархий ScriptValue и ScriptStep.
 * Работает и для базовых типов, и для конкретных подтипов при прямом gson.toJson(step).
 */
class ScriptStepTypeAdapterFactory : TypeAdapterFactory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : Any> create(gson: Gson, type: TypeToken<T>): TypeAdapter<T>? {
        val raw = type.rawType
        return when {
            ScriptValue::class.java.isAssignableFrom(raw) -> ScriptValueAdapter(gson) as TypeAdapter<T>
            ScriptStep::class.java.isAssignableFrom(raw) -> ScriptStepAdapter(gson) as TypeAdapter<T>
            else -> null
        }
    }
}

private class ScriptValueAdapter(private val gson: Gson) : TypeAdapter<ScriptValue>() {
    override fun write(out: JsonWriter, value: ScriptValue?) {
        if (value == null) { out.nullValue(); return }
        out.beginObject()
        when (value) {
            is ScriptValue.Str -> { out.name("type").value("str"); out.name("value").value(value.value) }
            is ScriptValue.Num -> { out.name("type").value("num"); out.name("value").value(value.value) }
            is ScriptValue.Bool -> { out.name("type").value("bool"); out.name("value").value(value.value) }
            is ScriptValue.JsonNull -> out.name("type").value("json-null")
        }
        out.endObject()
    }

    override fun read(reader: JsonReader): ScriptValue? {
        if (reader.peek() == JsonToken.NULL) { reader.nextNull(); return null }
        var type: String? = null
        var strValue: String? = null
        var numValue: Double? = null
        var boolValue: Boolean? = null
        reader.beginObject()
        while (reader.hasNext()) {
            when (reader.nextName()) {
                "type" -> type = reader.nextString()
                "value" -> when (reader.peek()) {
                    JsonToken.STRING -> strValue = reader.nextString()
                    JsonToken.NUMBER -> numValue = reader.nextDouble()
                    JsonToken.BOOLEAN -> boolValue = reader.nextBoolean()
                    else -> reader.skipValue()
                }
                else -> reader.skipValue()
            }
        }
        reader.endObject()
        return when (type ?: "str") {
            "num" -> ScriptValue.Num(numValue ?: 0.0)
            "bool" -> ScriptValue.Bool(boolValue ?: false)
            "json-null" -> ScriptValue.JsonNull
            else -> ScriptValue.Str(strValue ?: "")
        }
    }
}

private class ScriptStepAdapter(private val gson: Gson) : TypeAdapter<ScriptStep>() {
    private val stepListAdapter: TypeAdapter<List<ScriptStep>> =
        gson.getAdapter(object : TypeToken<List<ScriptStep>>() {})
    private val valueAdapter = ScriptValueAdapter(gson)
    private val stringMapAdapter: TypeAdapter<Map<String, String>> =
        gson.getAdapter(object : TypeToken<Map<String, String>>() {})
    private val stringListAdapter: TypeAdapter<List<String>> =
        gson.getAdapter(object : TypeToken<List<String>>() {})

    override fun write(out: JsonWriter, step: ScriptStep?) {
        if (step == null) { out.nullValue(); return }
        out.beginObject()
        out.name("type").value(typeOf(step))
        out.name("id").value(step.id)
        when (step) {
            is ScriptStep.SetVariable -> { out.name("key").value(step.name); out.name("value"); valueAdapter.write(out, step.value) }
            is ScriptStep.Notification -> { out.name("title").value(step.title); out.name("message").value(step.text) }
            is ScriptStep.Delay -> out.name("ms").value(step.ms)
            is ScriptStep.Log -> out.name("message").value(step.message)
            is ScriptStep.LaunchApp -> out.name("packageName").value(step.packageName)
            is ScriptStep.TermuxCommand -> {
                out.name("executable").value(step.executable)
                out.name("arguments"); stringListAdapter.write(out, step.arguments)
                out.name("workingDirectory").value(step.workingDirectory)
                out.name("timeoutMs").value(step.timeoutMs)
                out.name("maxOutputChars").value(step.maxOutputChars)
                out.name("label").value(step.label)
                step.storeStdoutAs?.let { out.name("storeStdoutAs").value(it) }
                step.storeStderrAs?.let { out.name("storeStderrAs").value(it) }
                step.storeExitCodeAs?.let { out.name("storeExitCodeAs").value(it) }
            }
            is ScriptStep.XPublishText -> out.name("text").value(step.text)
            is ScriptStep.AndroidAppAction -> {
                out.name("operation").value(step.operation.wireName)
                out.name("targetPackage").value(step.targetPackage)
                out.name("selector").value(step.selector)
                out.name("value").value(step.value)
                step.storeAs?.let { out.name("storeAs").value(it) }
                out.name("timeoutMs").value(step.timeoutMs)
                out.name("requireConfirmation").value(step.requireConfirmation)
                out.name("allowPasswordField").value(step.allowPasswordField)
                out.name("sensitiveOutput").value(step.sensitiveOutput)
            }
            is ScriptStep.OpenUrl -> out.name("url").value(step.url)
            is ScriptStep.Condition -> {
                out.name("operator").value(step.operator)
                out.name("left"); valueAdapter.write(out, step.left)
                out.name("right"); valueAdapter.write(out, step.right)
                out.name("onTrue"); stepListAdapter.write(out, step.onTrue)
                out.name("onFalse"); stepListAdapter.write(out, step.onFalse)
            }
            is ScriptStep.UserConfirmation -> {
                out.name("prompt").value(step.prompt)
                out.name("onConfirm"); stepListAdapter.write(out, step.onConfirm)
                out.name("onCancel"); stepListAdapter.write(out, step.onCancel)
            }
            is ScriptStep.Loop -> { out.name("count").value(step.count); out.name("body"); stepListAdapter.write(out, step.body) }
            is ScriptStep.Foreach -> {
                out.name("listVariable").value(step.collectionVariable)
                out.name("itemVariable").value(step.itemVariable)
                out.name("body"); stepListAdapter.write(out, step.body)
            }
            is ScriptStep.BrowserAction -> {
                out.name("operation").value(step.operation.wireName)
                out.name("selector").value(step.selector)
                out.name("value").value(step.value)
                step.storeAs?.let { out.name("storeAs").value(it) }
            }
            is ScriptStep.HttpRequest -> {
                out.name("method").value(step.method)
                out.name("url").value(step.url)
                step.body?.let { out.name("body").value(it) }
                out.name("headers"); stringMapAdapter.write(out, step.headers)
                out.name("query"); stringMapAdapter.write(out, step.query)
                out.name("timeoutMs").value(step.timeoutMs)
                out.name("maxRetries").value(step.maxRetries)
                out.name("retryDelayMs").value(step.retryDelayMs)
                step.storeResponseAs?.let { out.name("storeResponseAs").value(it) }
                step.storeStatusAs?.let { out.name("storeStatusAs").value(it) }
                if (step.extract.isNotEmpty()) { out.name("extract"); stringMapAdapter.write(out, step.extract) }
                out.name("failOnHttpError").value(step.failOnHttpError)
            }
        }
        out.endObject()
    }

    override fun read(reader: JsonReader): ScriptStep? {
        if (reader.peek() == JsonToken.NULL) { reader.nextNull(); return null }
        val mapType = object : TypeToken<Map<String, Any>>() {}.type
        val map = gson.fromJson<Map<String, Any>>(reader, mapType) ?: return null
        val type = map["type"] as? String ?: return null
        val id = map["id"] as? String ?: java.util.UUID.randomUUID().toString()
        val str: (String) -> String? = { map[it] as? String }
        val long: (String) -> Long = { (map[it] as? Number)?.toLong() ?: 0L }
        val int: (String) -> Int = { (map[it] as? Number)?.toInt() ?: 0 }
        val bool: (String) -> Boolean = { map[it] as? Boolean ?: false }
        val steps: (String) -> List<ScriptStep> = { parseSteps(map[it]) }
        val value: (String) -> ScriptValue = { parseValue(map[it]) ?: ScriptValue.Str("") }
        return when (type) {
            "set-variable" -> ScriptStep.SetVariable(str("key") ?: str("name") ?: "", value("value"), id)
            "notification" -> ScriptStep.Notification(str("title") ?: "", str("message") ?: "", id)
            "delay" -> ScriptStep.Delay(long("ms"), id)
            "log" -> ScriptStep.Log(str("message") ?: "", id)
            "launch-app" -> ScriptStep.LaunchApp(str("packageName") ?: "", id)
            "termux-command" -> ScriptStep.TermuxCommand(
                executable = str("executable") ?: "",
                arguments = stringList(map["arguments"]),
                workingDirectory = str("workingDirectory") ?: "~",
                timeoutMs = long("timeoutMs").takeIf { it > 0 } ?: 30_000L,
                maxOutputChars = int("maxOutputChars").takeIf { it > 0 } ?: 12_000,
                label = str("label") ?: "",
                storeStdoutAs = str("storeStdoutAs"),
                storeStderrAs = str("storeStderrAs"),
                storeExitCodeAs = str("storeExitCodeAs"),
                id = id
            )
            "x-publish-text" -> ScriptStep.XPublishText(str("text") ?: "", id)
            "android-app-action" -> ScriptStep.AndroidAppAction(
                operation = try { AndroidActionOperation.fromWireName(str("operation") ?: "") }
                    catch (_: Exception) { throw com.google.gson.JsonParseException("Invalid Android action operation") },
                targetPackage = str("targetPackage") ?: "",
                selector = str("selector") ?: "",
                value = str("value") ?: "",
                storeAs = str("storeAs"),
                timeoutMs = long("timeoutMs").takeIf { it > 0 } ?: 5_000,
                requireConfirmation = map["requireConfirmation"] as? Boolean ?: true,
                allowPasswordField = bool("allowPasswordField"),
                sensitiveOutput = map["sensitiveOutput"] as? Boolean ?: true,
                id = id
            )
            "open-url" -> ScriptStep.OpenUrl(str("url") ?: "", id)
            "condition" -> ScriptStep.Condition(value("left"), str("operator") ?: "==", value("right"), steps("onTrue"), steps("onFalse"), id)
            "user-confirmation" -> ScriptStep.UserConfirmation(str("prompt") ?: "", steps("onConfirm"), steps("onCancel"), id)
            "loop" -> ScriptStep.Loop(int("count"), steps("body"), id)
            "foreach" -> ScriptStep.Foreach(str("listVariable") ?: "", str("itemVariable") ?: "", steps("body"), id)
            "browser-action" -> ScriptStep.BrowserAction(
                operation = try { BrowserOperation.fromWireName(str("operation") ?: "read-text") }
                    catch (_: Exception) { throw com.google.gson.JsonParseException("Invalid browser operation") },
                selector = str("selector") ?: "",
                value = str("value") ?: "",
                storeAs = str("storeAs"),
                id = id
            )
            "http-request" -> ScriptStep.HttpRequest(
                method = str("method") ?: "GET", url = str("url") ?: "", body = str("body"),
                headers = stringMap(map["headers"]), query = stringMap(map["query"]),
                timeoutMs = long("timeoutMs").takeIf { it > 0 } ?: 15_000,
                maxRetries = int("maxRetries"), retryDelayMs = long("retryDelayMs").takeIf { it > 0 } ?: 1_000,
                storeResponseAs = str("storeResponseAs"), storeStatusAs = str("storeStatusAs"),
                extract = stringMap(map["extract"]), failOnHttpError = bool("failOnHttpError"), id = id
            )
            else -> throw com.google.gson.JsonParseException("Неизвестный тип шага: '$type'")
        }
    }

    private fun typeOf(step: ScriptStep): String = when (step) {
        is ScriptStep.SetVariable -> "set-variable"
        is ScriptStep.Notification -> "notification"
        is ScriptStep.Delay -> "delay"
        is ScriptStep.Log -> "log"
        is ScriptStep.LaunchApp -> "launch-app"
        is ScriptStep.TermuxCommand -> "termux-command"
        is ScriptStep.XPublishText -> "x-publish-text"
        is ScriptStep.AndroidAppAction -> "android-app-action"
        is ScriptStep.OpenUrl -> "open-url"
        is ScriptStep.Condition -> "condition"
        is ScriptStep.UserConfirmation -> "user-confirmation"
        is ScriptStep.Loop -> "loop"
        is ScriptStep.Foreach -> "foreach"
        is ScriptStep.BrowserAction -> "browser-action"
        is ScriptStep.HttpRequest -> "http-request"
    }

    private fun parseSteps(raw: Any?): List<ScriptStep> {
        if (raw == null) return emptyList()
        val list = raw as? List<*> ?: throw com.google.gson.JsonParseException(
            "Invalid nested workflow step list"
        )
        return list.map { item ->
            val map = item as? Map<*, *> ?: throw com.google.gson.JsonParseException(
                "Workflow step must be a JSON object"
            )
            val copy = map.mapKeys { it.key.toString() }.toMutableMap()
            if (!copy.containsKey("id")) copy["id"] = java.util.UUID.randomUUID().toString()
            gson.getAdapter(ScriptStep::class.java).fromJson(gson.toJsonTree(copy).toString())
                ?: throw com.google.gson.JsonParseException("Workflow step could not be decoded")
        }
    }

    private fun parseValue(raw: Any?): ScriptValue? {
        val map = raw as? Map<*, *> ?: return null
        return gson.getAdapter(ScriptValue::class.java).fromJson(gson.toJsonTree(map).toString())
    }

    private fun stringList(raw: Any?): List<String> {
        if (raw == null) return emptyList()
        val list = raw as? List<*> ?: throw com.google.gson.JsonParseException("Invalid string list")
        return list.map { it as? String ?: throw com.google.gson.JsonParseException("Expected string list item") }
    }

    private fun stringMap(raw: Any?): Map<String, String> {
        val map = raw as? Map<*, *> ?: return emptyMap()
        return map.entries.associate { (k, v) -> k.toString() to v.toString() }
    }
}