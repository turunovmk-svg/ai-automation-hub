package com.minis.aiautomationhub.ai

import android.content.Context
import com.minis.llama.diagnostic.InferenceEngine
import com.minis.llama.diagnostic.InferenceEngineImpl
import com.minis.aiautomationhub.script.ScriptDefinition
import java.io.File

/**
 * On-device workflow generation using the GGUF model selected in the embedded
 * llama diagnostic screen. The model and prompt remain on the device.
 *
 * Generation is synchronous by contract; callers must run it on a worker thread.
 */
class LocalLlamaWorkflowProvider(
    private val context: Context,
    private val maxTokens: Int = 512
) : AiWorkflowProvider {

    override fun generate(description: String, existingScriptIds: Set<String>): AiResult {
        if (description.isBlank()) return AiResult.Error("Введите описание сценария")

        val modelPath = context.getSharedPreferences(
            MODEL_PREFS,
            Context.MODE_PRIVATE
        ).getString(MODEL_PATH_KEY, null)
            ?: return AiResult.Error("Сначала выберите GGUF-модель в Настройки → Локальная модель llama.cpp.")

        if (!File(modelPath).let { it.isFile && it.canRead() }) {
            return AiResult.Error("Файл локальной модели недоступен. Выберите модель заново в настройках.")
        }

        var engine: InferenceEngine? = null
        return try {
            val activeEngine = InferenceEngineImpl.getInstance(context.applicationContext)
            engine = activeEngine
            activeEngine.loadModel(modelPath)

            val prepareResult = activeEngine.prepareContext()
            if (prepareResult != 0) {
                return AiResult.Error("Не удалось подготовить локальную модель (код $prepareResult).")
            }

            val systemResult = activeEngine.processSystemPrompt(HttpAiProvider.SYSTEM_PROMPT)
            if (systemResult != 0) {
                return AiResult.Error("Локальная модель не смогла обработать системную инструкцию (код $systemResult).")
            }

            val userPrompt = """
                Создай один сценарий автоматизации по описанию пользователя.
                Верни только один JSON-объект по заданной схеме, без markdown и пояснений.
                Описание пользователя:
                $description
            """.trimIndent()
            val promptResult = activeEngine.processUserPrompt(userPrompt, maxTokens.coerceIn(64, 1024))
            if (promptResult <= 0) {
                return AiResult.Error("Локальная модель не смогла обработать описание (код $promptResult).")
            }

            val output = StringBuilder()
            var token = activeEngine.generateNextToken()
            while (token != null && output.length < MAX_OUTPUT_CHARS) {
                output.append(token)
                token = activeEngine.generateNextToken()
            }
            if (output.isBlank()) {
                return AiResult.Error("Локальная модель не вернула текст. Попробуйте другую GGUF-модель.")
            }

            val json = WorkflowValidator.extractJsonObject(output.toString())
            AiResult.Success(WorkflowValidator.validate(json, existingScriptIds))
        } catch (e: Exception) {
            AiResult.Error("Ошибка локальной модели: ${e.message ?: e.javaClass.simpleName}")
        } finally {
            try {
                engine?.shutdown()
            } catch (_: Exception) {
                // Preserve the original generation result/error while releasing native state.
            }
        }
    }

    companion object {
        const val MODEL_PREFS = "llama_diagnostic_settings"
        const val MODEL_PATH_KEY = "model_path"
        private const val MAX_OUTPUT_CHARS = 32_000
    }
}
