package com.minis.llama.diagnostic

import android.content.Context
import android.os.Debug
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File

class InferenceEngineImpl private constructor(
    private val context: Context
) : InferenceEngine {

    companion object {
        private val TAG = InferenceEngineImpl::class.java.simpleName

        @Volatile
        private var instance: InferenceEngine? = null

        fun getInstance(context: Context): InferenceEngine {
            return instance ?: synchronized(this) {
                instance ?: InferenceEngineImpl(context.applicationContext).also { instance = it }
            }
        }
    }

    private val _state = MutableStateFlow(InferenceEngine.EngineState.Uninitialized)
    override val state: StateFlow<InferenceEngine.EngineState> = _state.asStateFlow()

    init {
        try {
            Log.i(TAG, "Loading native library...")

            val nativeLibDir = context.applicationInfo.nativeLibraryDir
            if (nativeLibDir.isBlank()) {
                throw IllegalStateException("Native library directory is blank")
            }

            System.loadLibrary("llama-diagnostic")
            nativeInit(nativeLibDir)

            Log.i(TAG, "Native library initialized")
        } catch (e: Exception) {
            Log.e(TAG, "Failed to initialize native library", e)
            throw e
        }
    }

    override fun loadModel(modelPath: String) {
        File(modelPath).let {
            require(it.exists()) { "Model file not found: $modelPath" }
            require(it.isFile) { "Not a file: $modelPath" }
            require(it.canRead()) { "Cannot read file: $modelPath" }
        }

        Log.i(TAG, "Loading model: $modelPath")

        val result = nativeLoad(modelPath)
        if (result != 0) {
            val msg = "nativeLoad returned error code $result"
            Log.e(TAG, msg)
            throw IllegalStateException(msg)
        }

        Log.i(TAG, "Model loaded successfully")
    }

    override fun prepareContext(): Int {
        return nativePrepare()
    }

    override fun processSystemPrompt(prompt: String): Int {
        require(prompt.isNotBlank()) { "System prompt cannot be blank" }
        return nativeProcessSystemPrompt(prompt)
    }

    override fun processUserPrompt(prompt: String, nPredict: Int): Int {
        require(prompt.isNotEmpty()) { "User prompt cannot be empty" }
        _cancelGeneration = false
        return nativeProcessUserPrompt(prompt, nPredict)
    }

    override fun generateNextToken(): String? {
        return nativeGenerateNextToken()
    }

    override fun cancelGeneration() {
        _cancelGeneration = true
        nativeCancel()
    }

    override fun getMetrics(): String {
        return nativeGetMetrics()
    }

    override fun getPssKb(): String {
        return try {
            val info = Debug.MemoryInfo()
            Debug.getMemoryInfo(info)
            val pssKb = info.totalPss
            if (pssKb > 0) pssKb.toString() else "N/A"
        } catch (e: Exception) {
            Log.w(TAG, "Failed to read memory info", e)
            "N/A"
        }
    }

    override fun unload() {
        _cancelGeneration = true
        nativeUnload()
        Log.i(TAG, "Model unloaded")
    }

    override fun shutdown() {
        _cancelGeneration = true
        nativeShutdown()
        synchronized(Companion) {
            if (instance === this) instance = null
        }
        Log.i(TAG, "Engine shut down")
    }

    @Volatile
    private var _cancelGeneration = false
}
