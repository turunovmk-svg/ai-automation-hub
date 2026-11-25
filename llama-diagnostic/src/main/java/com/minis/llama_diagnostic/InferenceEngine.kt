package com.minis.llama.diagnostic

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

interface InferenceEngine {

    val state: StateFlow<EngineState>

    fun loadModel(modelPath: String)
    fun prepareContext(): Int
    fun processSystemPrompt(prompt: String): Int
    fun processUserPrompt(prompt: String, nPredict: Int): Int
    fun generateNextToken(): String?
    fun cancelGeneration()
    fun getMetrics(): String
    fun getPssKb(): String
    fun unload()
    fun shutdown()

    sealed class EngineState {
        object Uninitialized : EngineState()
        object Initializing : EngineState()
        object Initialized : EngineState()
        object LoadingModel : EngineState()
        object ModelReady : EngineState()
        object Processing : EngineState()
        object Generating : EngineState()
        data class Error(val message: String) : EngineState()
    }

    companion object {
        const val DEFAULT_N_PREDICT = 128
        const val DEFAULT_CONTEXT_SIZE = 2048
        const val FIXED_SYSTEM_PROMPT = "You are a helpful diagnostic assistant. Answer concisely."
        const val FIXED_USER_PROMPT = "Explain the concept of automated workflow execution in one paragraph."
    }
}
