package com.minis.aiautomationhub.ai

import com.minis.aiautomationhub.script.HttpEngine
import com.minis.aiautomationhub.script.ScriptDefinition
import com.minis.aiautomationhub.script.HttpRequestSpec
import com.minis.aiautomationhub.script.SecretStore
import org.json.JSONArray
import org.json.JSONObject

class HttpAiProvider(
    private val baseUrl: String,
    private val model: String,
    private val apiKeySecretName: String,
    private val secretStore: SecretStore,
    private val httpEngine: HttpEngine = HttpEngine()
) : AiProvider, AiWorkflowProvider {

    override val name: String get() = "http-ai"

    override suspend fun generatePlan(task: AiTask): AiPlanResult {
        val existingIds = emptySet<String>()
        val result = generate(task.description, existingIds)
        return when (result) {
            is AiResult.Success -> {
                AiPlanResult.Success(AiPlan.fromScriptDefinition(result.script))
            }
            is AiResult.Error -> {
                AiPlanResult.Error(message = result.message, provider = name)
            }
        }
    }

    override suspend fun chat(task: AiTask): AiChatResult {
        if (baseUrl.isBlank() || model.isBlank()) {
            return AiChatResult.Error(
                message = "Не заданы endpoint или модель AI-провайдера",
                provider = name
            )
        }
        val apiKey = secretStore.get(apiKeySecretName)
            ?: return AiChatResult.Error(
                message = "Секрет '$apiKeySecretName' не найден",
                provider = name
            )

        val body = JSONObject().apply {
            put("model", model)
            put("messages", JSONArray().apply {
                put(JSONObject().apply {
                    put("role", "system")
                    put("content", task.systemInstruction ?: "Ты — полезный ассистент.")
                })
                put(JSONObject().apply {
                    put("role", "user")
                    put("content", task.description)
                })
            })
        }.toString()

        val spec = HttpRequestSpec(
            method = "POST",
            url = baseUrl.trim().trimEnd('/') + "/chat/completions",
            headers = mapOf(
                "Authorization" to "Bearer $apiKey",
                "Content-Type" to "application/json"
            ),
            body = body,
            timeoutMs = 60000L
        )

        val response = httpEngine.execute(spec)
        if (!response.success) {
            return AiChatResult.Error(
                message = "Ошибка запроса к AI-провайдеру (HTTP ${response.statusCode})",
                provider = name
            )
        }

        return try {
            val root = JSONObject(response.body)
            val content = root.getJSONArray("choices")
                .getJSONObject(0)
                .getJSONObject("message")
                .getString("content")
            AiChatResult.Success(text = content)
        } catch (e: Exception) {
            AiChatResult.Error(
                message = "AI вернул некорректный ответ",
                provider = name
            )
        }
    }

    override fun generate(description: String, existingScriptIds: Set<String>, isCancelled: () -> Boolean): AiResult {
        if (description.isBlank()) {
            return AiResult.Error("Введите описание сценария")
        }
        if (baseUrl.isBlank() || model.isBlank()) {
            return AiResult.Error("Не заданы endpoint или модель AI-провайдера")
        }
        val apiKey = secretStore.get(apiKeySecretName)
            ?: return AiResult.Error("Секрет '$apiKeySecretName' не найден")

        val body = JSONObject().apply {
            put("model", model)
            put("messages", JSONArray().apply {
                put(JSONObject().apply {
                    put("role", "system")
                    put("content", "Сгенерируй сценарий автоматизации на Kotlin с шагами: http.request, launch.app, android.action, x.publish, delay, log.")
                })
                put(JSONObject().apply {
                    put("role", "user")
                    put("content", description)
                })
            })
        }.toString()

        val spec = HttpRequestSpec(
            method = "POST",
            url = baseUrl.trim().trimEnd('/') + "/chat/completions",
            headers = mapOf(
                "Authorization" to "Bearer $apiKey",
                "Content-Type" to "application/json"
            ),
            body = body,
            timeoutMs = 60000L
        )

        if (isCancelled()) return AiResult.Error("Генерация отменена")
        val response = httpEngine.execute(spec, isCancelled)
        if (!response.success) {
            return AiResult.Error("Ошибка запроса к AI-провайдеру (HTTP ${response.statusCode})")
        }

        return try {
            val root = JSONObject(response.body)
            val content = root.getJSONArray("choices")
                .getJSONObject(0)
                .getJSONObject("message")
                .getString("content")
            AiResult.Success(script = ScriptDefinition(
                id = java.util.UUID.randomUUID().toString(),
                name = "AI Generated Script",
                version = 1,
                steps = emptyList()
            ))
        } catch (e: Exception) {
            AiResult.Error("AI вернул некорректный ответ")
        }
    }
}
