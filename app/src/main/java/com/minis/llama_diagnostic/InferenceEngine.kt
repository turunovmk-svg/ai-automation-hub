package com.minis.llama.diagnostic

import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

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
        object ContextReady : EngineState()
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


/** Explicit unavailable state when this build has no optional llama.cpp native library. */
internal class UnavailableInferenceEngine(private val reason: String) : InferenceEngine {
    private val unavailableState = MutableStateFlow<InferenceEngine.EngineState>(InferenceEngine.EngineState.Error(reason))
    override val state: StateFlow<InferenceEngine.EngineState> = unavailableState.asStateFlow()
    private fun unavailable(): Nothing = throw IllegalStateException(reason)
    override fun loadModel(modelPath: String): Unit = unavailable()
    override fun prepareContext(): Int = unavailable()
    override fun processSystemPrompt(prompt: String): Int = unavailable()
    override fun processUserPrompt(prompt: String, nPredict: Int): Int = unavailable()
    override fun generateNextToken(): String? = unavailable()
    override fun cancelGeneration() = Unit
    override fun getMetrics(): String = unavailable()
    override fun getPssKb(): String = "N/A"
    override fun unload() = Unit
    override fun shutdown() = Unit
}
