package com.minis.aiautomationhub.script

import org.json.JSONArray
import org.json.JSONObject

/**
 * Разбор и сериализация JSON-сценариев.
 * Использует org.json (доступно в Android SDK без новых зависимостей).
 * Все сценарии валидируются перед созданием ScriptDefinition.
 */
object ScriptJsonParser {

    private const val MAX_JSON_SIZE = 64 * 1024 // 64 KiB
    private const val MAX_STEPS = 1000
    private const val MAX_NESTING_DEPTH = 10

    private data class ParseBudget(var totalSteps: Int = 0)
    private const val MAX_STRING_LENGTH = 10_000
    private const val MAX_LOOP_ITERATIONS = 1000

    /**
     * Парсит JSON-строку в ScriptDefinition.
     * Бросает IllegalArgumentException при некорректном формате.
     */
    fun parse(json: String): ScriptDefinition {
        if (json.isBlank()) {
            throw IllegalArgumentException("JSON is empty")
        }
        if (json.length > MAX_JSON_SIZE) {
            throw IllegalArgumentException("JSON exceeds maximum size of $MAX_JSON_SIZE bytes")
        }

        val obj = try {
            JSONObject(json)
        } catch (e: Exception) {
            throw IllegalArgumentException("Invalid JSON: ${e.message}")
        }

        val id = getStringField(obj, "id", required = true)
        if (id.isBlank()) throw IllegalArgumentException("Script id cannot be blank")
        val name = getStringField(obj, "name", required = true)
        if (name.isBlank()) throw IllegalArgumentException("Script name cannot be blank")
        val version = getIntField(obj, "version", required = true)
        if (version < 1) throw IllegalArgumentException("Script version must be positive")
        val stepsArray = getArrayField(obj, "steps", required = true)

        if (stepsArray.length() == 0) {
            throw IllegalArgumentException("Script must have at least one step")
        }
        if (stepsArray.length() > MAX_STEPS) {
            throw IllegalArgumentException("Script exceeds maximum of $MAX_STEPS steps")
        }

        val steps = mutableListOf<ScriptStep>()
        val budget = ParseBudget()
        for (i in 0 until stepsArray.length()) {
            val stepObj = stepsArray.getJSONObject(i)
            val step = parseStep(stepObj, i, depth = 0, budget = budget)
            steps.add(step)
        }

        // Опциональный layout графового редактора (обратная совместимость: может отсутствовать)
        val layout = mutableMapOf<String, NodePos>()
        val layoutObj = obj.optJSONObject("layout")
        if (layoutObj != null) {
            for (key in layoutObj.keys()) {
                val arr = layoutObj.optJSONArray(key) ?: continue
                if (arr.length() == 2) {
                    layout[key] = NodePos(arr.getDouble(0).toFloat(), arr.getDouble(1).toFloat())
                }
            }
        }

        return ScriptDefinition(id = id, name = name, version = version, steps = steps, layout = layout)
    }

    /**
     * Сериализует ScriptDefinition в JSON-строку.
     */
    fun serialize(script: ScriptDefinition): String {
        val obj = JSONObject()
        obj.put("id", script.id)
        obj.put("name", script.name)
        obj.put("version", script.version)
        val stepsArray = JSONArray()
        for (step in script.steps) {
            stepsArray.put(serializeStep(step))
        }
        obj.put("steps", stepsArray)
        if (script.layout.isNotEmpty()) {
            val layoutObj = JSONObject()
            for ((nodeId, pos) in script.layout) {
                layoutObj.put(nodeId, JSONArray().put(pos.x.toDouble()).put(pos.y.toDouble()))
            }
            obj.put("layout", layoutObj)
        }
        return obj.toString()
    }

    private fun parseStep(obj: JSONObject, index: Int, depth: Int, budget: ParseBudget): ScriptStep {
        if (depth > MAX_NESTING_DEPTH) {
            throw IllegalArgumentException("Script nesting exceeds maximum depth of $MAX_NESTING_DEPTH")
        }
        budget.totalSteps++
        if (budget.totalSteps > MAX_STEPS) {
            throw IllegalArgumentException("Script exceeds maximum of $MAX_STEPS total steps")
        }
        val type = getStringField(obj, "type", required = true)
        return when (type) {
            "set-variable" -> {
                val key = getStringField(obj, "key", required = true)
                val value = parseValue(obj.getJSONObject("value"))
                ScriptStep.SetVariable(key = key, value = value)
            }
            "delay" -> {
                val ms = obj.getLong("ms")
                ScriptStep.Delay(ms = ms)
            }
            "condition" -> {
                val left = parseValue(obj.getJSONObject("left"))
                val op = getStringField(obj, "operator", required = true)
                val right = parseValue(obj.getJSONObject("right"))
                val onTrue = parseSteps(obj.getJSONArray("onTrue"), index, depth + 1, budget)
                val onFalse = parseSteps(obj.getJSONArray("onFalse"), index, depth + 1, budget)
                ScriptStep.Condition(left = left, operator = op, right = right, onTrue = onTrue, onFalse = onFalse)
            }
            "notification" -> {
                val title = getStringField(obj, "title", required = true)
                val message = getStringField(obj, "message", required = true)
                ScriptStep.Notification(title = title, message = message)
            }
            "user-confirmation" -> {
                val prompt = getStringField(obj, "prompt", required = true)
                val onConfirm = parseSteps(obj.getJSONArray("onConfirm"), index, depth + 1, budget)
                val onCancel = parseSteps(obj.getJSONArray("onCancel"), index, depth + 1, budget)
                ScriptStep.UserConfirmation(prompt = prompt, onConfirm = onConfirm, onCancel = onCancel)
            }
            "launch-app" -> {
                val packageName = getStringField(obj, "packageName", required = true)
                ScriptStep.LaunchApp(packageName = packageName)
            }
            "open-url" -> {
                val url = getStringField(obj, "url", required = true)
                ScriptStep.OpenUrl(url = url)
            }
            "browser-open" -> {
                val url = getStringField(obj, "url", required = true)
                val timeoutMs = obj.optLong("timeoutMs", 20_000).coerceIn(1_000, 60_000)
                ScriptStep.BrowserOpen(url = url, timeoutMs = timeoutMs)
            }
            "browser-wait" -> {
                val selector = obj.optString("selector", "").ifBlank { null }
                val timeoutMs = obj.optLong("timeoutMs", 15_000).coerceIn(1_000, 60_000)
                ScriptStep.BrowserWait(selector = selector, timeoutMs = timeoutMs)
            }
            "browser-click" -> ScriptStep.BrowserClick(selector = getStringField(obj, "selector", required = true))
            "browser-type" -> ScriptStep.BrowserType(
                selector = getStringField(obj, "selector", required = true),
                text = getStringField(obj, "text", required = true)
            )
            "browser-extract-text" -> {
                val selector = getStringField(obj, "selector", required = true)
                val storeAs = getStringField(obj, "storeAs", required = true)
                validateVariableName(storeAs, index)
                ScriptStep.BrowserExtractText(selector = selector, storeAs = storeAs)
            }
            "browser-exists" -> {
                val selector = getStringField(obj, "selector", required = true)
                val storeAs = getStringField(obj, "storeAs", required = true)
                validateVariableName(storeAs, index)
                ScriptStep.BrowserExists(selector = selector, storeAs = storeAs)
            }
            "browser-close" -> ScriptStep.BrowserClose
            "http-request" -> {
                val method = getStringField(obj, "method", required = true).uppercase()
                if (method !in setOf("GET", "POST", "PUT", "PATCH", "DELETE", "HEAD")) {
                    throw IllegalArgumentException("Unsupported HTTP method at index $index: $method")
                }
                val url = getStringField(obj, "url", required = true)
                if (url.length > UrlGuard.MAX_URL_LENGTH) {
                    throw IllegalArgumentException("HTTP url exceeds maximum length of ${UrlGuard.MAX_URL_LENGTH}")
                }
                val headers = toStringMap(obj.optJSONObject("headers"))
                val query = toStringMap(obj.optJSONObject("query"))
                val body = if (obj.has("body") && !obj.isNull("body")) {
                    val b = obj.getString("body")
                    if (b.length > MAX_STRING_LENGTH) {
                        throw IllegalArgumentException("HTTP body exceeds maximum length of $MAX_STRING_LENGTH")
                    }
                    b
                } else null
                val timeoutMs = obj.optLong("timeoutMs", 15_000).coerceIn(1_000, 120_000)
                val maxRetries = obj.optInt("maxRetries", 0).coerceIn(0, 5)
                val retryDelayMs = obj.optLong("retryDelayMs", 1_000).coerceIn(500, 30_000)
                val allowUnsafeRetry = obj.optBoolean("allowUnsafeRetry", false)
                val storeResponseAs = obj.optString("storeResponseAs", "").ifBlank { null }
                val storeStatusAs = obj.optString("storeStatusAs", "").ifBlank { null }
                val extract = toStringMap(obj.optJSONObject("extract"))
                val failOnHttpError = obj.optBoolean("failOnHttpError", true)
                validateVariableNames(listOfNotNull(storeResponseAs, storeStatusAs) + extract.keys, index)
                ScriptStep.HttpRequest(
                    method = method,
                    url = url,
                    headers = headers,
                    query = query,
                    body = body,
                    timeoutMs = timeoutMs,
                    maxRetries = maxRetries,
                    retryDelayMs = retryDelayMs,
                    allowUnsafeRetry = allowUnsafeRetry,
                    storeResponseAs = storeResponseAs,
                    storeStatusAs = storeStatusAs,
                    extract = extract,
                    failOnHttpError = failOnHttpError
                )
            }
            "loop" -> {
                val count = obj.getInt("count")
                if (count < 1 || count > MAX_LOOP_ITERATIONS) {
                    throw IllegalArgumentException(
                        "Loop count at index $index must be between 1 and $MAX_LOOP_ITERATIONS"
                    )
                }
                val body = parseSteps(obj.getJSONArray("body"), index, depth + 1, budget)
                ScriptStep.Loop(count = count, body = body)
            }
            "foreach" -> {
                val listVariable = getStringField(obj, "listVariable", required = true)
                val itemVariable = getStringField(obj, "itemVariable", required = true)
                if (listVariable == itemVariable) {
                    throw IllegalArgumentException("listVariable and itemVariable must differ at index $index")
                }
                val body = parseSteps(obj.getJSONArray("body"), index, depth + 1, budget)
                validateVariableName(listVariable, index)
                validateVariableName(itemVariable, index)
                ScriptStep.ForEach(listVariable = listVariable, itemVariable = itemVariable, body = body)
            }
            else -> throw IllegalArgumentException("Unknown step type at index $index: $type")
        }
    }

    private fun toStringMap(obj: JSONObject?): Map<String, String> {
        if (obj == null) return emptyMap()
        val map = mutableMapOf<String, String>()
        for (key in obj.keys()) {
            map[key] = obj.get(key).toString()
        }
        return map
    }

    private fun validateVariableName(name: String, index: Int) {
        val pattern = Regex("^[a-zA-Z_][a-zA-Z0-9_]*$")
        if (!pattern.matches(name)) {
            throw IllegalArgumentException("Invalid variable name at index $index: $name")
        }
    }

    private fun validateVariableNames(names: Collection<String>, index: Int) {
        for (name in names) validateVariableName(name, index)
    }

    private fun parseSteps(array: JSONArray, parentIndex: Int, depth: Int, budget: ParseBudget): List<ScriptStep> {
        if (depth > MAX_NESTING_DEPTH) {
            throw IllegalArgumentException("Script nesting exceeds maximum depth of $MAX_NESTING_DEPTH")
        }
        val steps = mutableListOf<ScriptStep>()
        for (i in 0 until array.length()) {
            steps.add(parseStep(array.getJSONObject(i), parentIndex, depth, budget))
        }
        return steps
    }

    private fun parseValue(obj: JSONObject): ScriptValue {
        val type = getStringField(obj, "type", required = true)
        return when (type) {
            "null" -> ScriptValue.Null
            "boolean" -> ScriptValue.Bool(value = obj.getBoolean("value"))
            "number" -> ScriptValue.Num(value = obj.getDouble("value"))
            "string" -> {
                val s = obj.getString("value")
                if (s.length > MAX_STRING_LENGTH) {
                    throw IllegalArgumentException("Value exceeds maximum length of $MAX_STRING_LENGTH")
                }
                ScriptValue.Str(value = s)
            }
            else -> throw IllegalArgumentException("Unknown value type: $type")
        }
    }

    private fun serializeStep(step: ScriptStep): JSONObject {
        val obj = JSONObject()
        when (step) {
            is ScriptStep.SetVariable -> {
                obj.put("type", "set-variable")
                obj.put("key", step.key)
                obj.put("value", serializeValue(step.value))
            }
            is ScriptStep.Delay -> {
                obj.put("type", "delay")
                obj.put("ms", step.ms)
            }
            is ScriptStep.Condition -> {
                obj.put("type", "condition")
                obj.put("left", serializeValue(step.left))
                obj.put("operator", step.operator)
                obj.put("right", serializeValue(step.right))
                val onTrueArray = JSONArray()
                for (s in step.onTrue) onTrueArray.put(serializeStep(s))
                obj.put("onTrue", onTrueArray)
                val onFalseArray = JSONArray()
                for (s in step.onFalse) onFalseArray.put(serializeStep(s))
                obj.put("onFalse", onFalseArray)
            }
            is ScriptStep.Notification -> {
                obj.put("type", "notification")
                obj.put("title", step.title)
                obj.put("message", step.message)
            }
            is ScriptStep.UserConfirmation -> {
                obj.put("type", "user-confirmation")
                obj.put("prompt", step.prompt)
                val onConfirmArray = JSONArray()
                for (s in step.onConfirm) onConfirmArray.put(serializeStep(s))
                obj.put("onConfirm", onConfirmArray)
                val onCancelArray = JSONArray()
                for (s in step.onCancel) onCancelArray.put(serializeStep(s))
                obj.put("onCancel", onCancelArray)
            }
            is ScriptStep.LaunchApp -> {
                obj.put("type", "launch-app")
                obj.put("packageName", step.packageName)
            }
            is ScriptStep.OpenUrl -> {
                obj.put("type", "open-url")
                obj.put("url", step.url)
            }
            is ScriptStep.BrowserOpen -> {
                obj.put("type", "browser-open")
                obj.put("url", step.url)
                obj.put("timeoutMs", step.timeoutMs)
            }
            is ScriptStep.BrowserWait -> {
                obj.put("type", "browser-wait")
                if (step.selector != null) obj.put("selector", step.selector)
                obj.put("timeoutMs", step.timeoutMs)
            }
            is ScriptStep.BrowserClick -> {
                obj.put("type", "browser-click")
                obj.put("selector", step.selector)
            }
            is ScriptStep.BrowserType -> {
                obj.put("type", "browser-type")
                obj.put("selector", step.selector)
                obj.put("text", step.text)
            }
            is ScriptStep.BrowserExtractText -> {
                obj.put("type", "browser-extract-text")
                obj.put("selector", step.selector)
                obj.put("storeAs", step.storeAs)
            }
            is ScriptStep.BrowserExists -> {
                obj.put("type", "browser-exists")
                obj.put("selector", step.selector)
                obj.put("storeAs", step.storeAs)
            }
            is ScriptStep.BrowserClose -> obj.put("type", "browser-close")
            is ScriptStep.HttpRequest -> {
                obj.put("type", "http-request")
                obj.put("method", step.method)
                obj.put("url", step.url)
                if (step.headers.isNotEmpty()) obj.put("headers", JSONObject(step.headers))
                if (step.query.isNotEmpty()) obj.put("query", JSONObject(step.query))
                if (step.body != null) obj.put("body", step.body)
                obj.put("timeoutMs", step.timeoutMs)
                obj.put("maxRetries", step.maxRetries)
                obj.put("retryDelayMs", step.retryDelayMs)
                obj.put("allowUnsafeRetry", step.allowUnsafeRetry)
                if (step.storeResponseAs != null) obj.put("storeResponseAs", step.storeResponseAs)
                if (step.storeStatusAs != null) obj.put("storeStatusAs", step.storeStatusAs)
                if (step.extract.isNotEmpty()) obj.put("extract", JSONObject(step.extract))
                obj.put("failOnHttpError", step.failOnHttpError)
            }
            is ScriptStep.Loop -> {
                obj.put("type", "loop")
                obj.put("count", step.count)
                val bodyArray = JSONArray()
                for (s in step.body) bodyArray.put(serializeStep(s))
                obj.put("body", bodyArray)
            }
            is ScriptStep.ForEach -> {
                obj.put("type", "foreach")
                obj.put("listVariable", step.listVariable)
                obj.put("itemVariable", step.itemVariable)
                val bodyArray = JSONArray()
                for (s in step.body) bodyArray.put(serializeStep(s))
                obj.put("body", bodyArray)
            }
        }
        return obj
    }

    private fun serializeValue(value: ScriptValue): JSONObject {
        val obj = JSONObject()
        when (value) {
            is ScriptValue.Null -> obj.put("type", "null")
            is ScriptValue.Bool -> {
                obj.put("type", "boolean")
                obj.put("value", value.value)
            }
            is ScriptValue.Num -> {
                obj.put("type", "number")
                obj.put("value", value.value)
            }
            is ScriptValue.Str -> {
                obj.put("type", "string")
                obj.put("value", value.value)
            }
        }
        return obj
    }

    private fun getStringField(obj: JSONObject, field: String, required: Boolean): String {
        if (!obj.has(field)) {
            if (required) throw IllegalArgumentException("Missing required field: $field")
            return ""
        }
        val value = obj.getString(field)
        if (value.length > MAX_STRING_LENGTH) {
            throw IllegalArgumentException("Field $field exceeds maximum length of $MAX_STRING_LENGTH")
        }
        return value
    }

    private fun getIntField(obj: JSONObject, field: String, required: Boolean): Int {
        if (!obj.has(field)) {
            if (required) throw IllegalArgumentException("Missing required field: $field")
            return 0
        }
        return obj.getInt(field)
    }

    private fun getArrayField(obj: JSONObject, field: String, required: Boolean): JSONArray {
        if (!obj.has(field)) {
            if (required) throw IllegalArgumentException("Missing required field: $field")
            return JSONArray()
        }
        return obj.getJSONArray(field)
    }

    /**
     * Добавляет метод toJsonString к ScriptDefinition.
     */
    fun ScriptDefinition.toJsonString(): String = serialize(this)

    /**
     * Сериализует карту переменных выполнения в JSON (для чекпоинтов).
     */
    fun serializeVariables(variables: Map<String, ScriptValue>): String {
        val obj = JSONObject()
        for ((key, value) in variables) {
            obj.put(key, serializeValue(value))
        }
        return obj.toString()
    }

    /**
     * Разбирает карту переменных из JSON чекпоинта.
     */
    fun parseVariables(json: String): Map<String, ScriptValue> {
        val obj = JSONObject(json)
        val result = linkedMapOf<String, ScriptValue>()
        for (key in obj.keys()) {
            result[key] = parseValue(obj.getJSONObject(key))
        }
        return result
    }

    /**
     * Безопасный разбор одной строки сценария из БД: повреждённый JSON → null
     * (а не исключение), чтобы одна битая запись не скрывала все остальные сценарии.
     */
    fun parseScriptRowSafe(json: String): ScriptDefinition? {
        return try {
            parse(json)
        } catch (e: Exception) {
            null
        }
    }
}
