package com.minis.aiautomationhub.ai

sealed class ScriptStep {
    data class HttpRequest(
        val method: String,
        val url: String,
        val headers: Map<String, String>? = null,
        val body: String? = null
    ) : ScriptStep()
    data class LaunchApp(
        val packageName: String
    ) : ScriptStep()
    data class AndroidAppAction(
        val operation: String,
        val targetPackage: String,
        val targetText: String? = null
    ) : ScriptStep()
    data class XPublishText(
        val text: String
    ) : ScriptStep()
    data class Delay(
        val ms: Long
    ) : ScriptStep()
    data class Log(
        val message: String
    ) : ScriptStep()
}

data class AiTool(
    val name: String,
    val description: String,
    val inputSchema: Map<String, Any>,
    val requiresConfirmation: Boolean,
    val isDangerous: Boolean
)

object AiToolRegistry {

    private val tools = mutableMapOf<String, AiTool>()

    init {
        register(
            AiTool(
                name = "http.request",
                description = "Выполняет HTTP-запрос (GET/POST/PUT/DELETE) к указанному URL.",
                inputSchema = mapOf(
                    "type" to "object",
                    "properties" to mapOf(
                        "method" to mapOf("type" to "string"),
                        "url" to mapOf("type" to "string"),
                        "headers" to mapOf("type" to "object"),
                        "body" to mapOf("type" to "string")
                    ),
                    "required" to listOf("method", "url")
                ),
                requiresConfirmation = false,
                isDangerous = false
            )
        )
        register(
            AiTool(
                name = "launch.app",
                description = "Запускает приложение на устройстве по имени пакета.",
                inputSchema = mapOf(
                    "type" to "object",
                    "properties" to mapOf(
                        "packageName" to mapOf("type" to "string")
                    ),
                    "required" to listOf("packageName")
                ),
                requiresConfirmation = true,
                isDangerous = false
            )
        )
        register(
            AiTool(
                name = "android.action",
                description = "Выполняет действие в Android-приложении через сервис доступности.",
                inputSchema = mapOf(
                    "type" to "object",
                    "properties" to mapOf(
                        "operation" to mapOf("type" to "string"),
                        "targetPackage" to mapOf("type" to "string"),
                        "targetText" to mapOf("type" to "string")
                    ),
                    "required" to listOf("operation", "targetPackage")
                ),
                requiresConfirmation = true,
                isDangerous = true
            )
        )
        register(
            AiTool(
                name = "x.publish",
                description = "Публикует текст в X (Twitter). Максимум 280 символов.",
                inputSchema = mapOf(
                    "type" to "object",
                    "properties" to mapOf(
                        "text" to mapOf("type" to "string")
                    ),
                    "required" to listOf("text")
                ),
                requiresConfirmation = true,
                isDangerous = false
            )
        )
        register(
            AiTool(
                name = "delay",
                description = "Ожидает указанное количество миллисекунд.",
                inputSchema = mapOf(
                    "type" to "object",
                    "properties" to mapOf(
                        "ms" to mapOf("type" to "number")
                    ),
                    "required" to listOf("ms")
                ),
                requiresConfirmation = false,
                isDangerous = false
            )
        )
        register(
            AiTool(
                name = "log",
                description = "Записывает сообщение в лог выполнения сценария.",
                inputSchema = mapOf(
                    "type" to "object",
                    "properties" to mapOf(
                        "message" to mapOf("type" to "string")
                    ),
                    "required" to listOf("message")
                ),
                requiresConfirmation = false,
                isDangerous = false
            )
        )
    }

    fun register(tool: AiTool) {
        tools[tool.name] = tool
    }

    fun unregister(name: String) {
        tools.remove(name)
    }

    fun get(name: String): AiTool? = tools[name]

    fun all(): List<AiTool> = tools.values.toList()

    fun names(): Set<String> = tools.keys

    fun descriptionForPrompt(): String {
        return all().joinToString("\n") { tool ->
            val confirm = if (tool.requiresConfirmation) " (требует подтверждения)" else ""
            val danger = if (tool.isDangerous) " [опасное]" else ""
            "- ${tool.name}: ${tool.description}${confirm}${danger}"
        }
    }

    fun toolForStep(step: ScriptStep): AiTool? {
        return when (step) {
            is ScriptStep.HttpRequest -> get("http.request")
            is ScriptStep.LaunchApp -> get("launch.app")
            is ScriptStep.AndroidAppAction -> get("android.action")
            is ScriptStep.XPublishText -> get("x.publish")
            is ScriptStep.Delay -> get("delay")
            is ScriptStep.Log -> get("log")
            else -> null
        }
    }
}
