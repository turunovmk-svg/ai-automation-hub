package com.minis.llama.diagnostic

import android.app.Application
import android.content.ContentResolver
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.StatFs
import android.provider.OpenableColumns
import androidx.lifecycle.AndroidViewModel
import java.io.File
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors
import kotlin.jvm.Volatile

internal fun hasGgufMagic(file: File): Boolean {
    return try {
        file.inputStream().use { input ->
            input.read() == 71 && input.read() == 71 && input.read() == 85 && input.read() == 70
        }
    } catch (_: IOException) {
        false
    }
}

internal fun sanitizeModelFileName(name: String): String {
    val leaf = name.substringAfterLast('/').substringAfterLast('\\')
    val hasGgufExtension = leaf.endsWith(".gguf", ignoreCase = true)
    val stem = if (hasGgufExtension) leaf.dropLast(5) else leaf
    val safeStem = stem
        .replace(Regex("[^\\p{L}\\p{N}._-]"), "_")
        .trim('.', '_')
        .take(if (hasGgufExtension) 115 else 120)
    val sanitized = if (hasGgufExtension) safeStem + leaf.takeLast(5) else safeStem
    return sanitized.ifBlank { "model.gguf" }
}


/** Conservative private-storage estimate; saturates instead of overflowing for hostile metadata. */
internal fun requiredModelStorageBytes(declaredSize: Long): Long {
    val reserveBytes = 50L * 1024 * 1024
    return when {
        declaredSize <= 0L -> 2L * 1024 * 1024 * 1024
        declaredSize > (Long.MAX_VALUE - reserveBytes) / 2L -> Long.MAX_VALUE
        else -> declaredSize * 2L + reserveBytes
    }
}

class DiagnosticViewModel(application: Application) : AndroidViewModel(application) {

    private val ctx = application
    private companion object { const val MAX_LOG_CHARS = 24_000 }

    private val engine: InferenceEngine = runCatching { InferenceEngineImpl.getInstance(ctx) }
        .getOrElse { error ->
            UnavailableInferenceEngine(
                "Локальный native-движок не собран. Соберите :app с LLAMA_CPP_DIR. " +
                    "Причина: ${error.message ?: error.javaClass.simpleName}"
            )
        }

    val nativeRuntimeAvailable: Boolean
        get() = engine !is UnavailableInferenceEngine

    val nativeRuntimeMessage: String?
        get() = (engine.state.value as? InferenceEngine.EngineState.Error)?.message

    var deviceInfo = ""

    // All long-running native operations (model copy, load, context preparation,
    // generation loop) run on this single background thread so the UI thread is
    // never blocked (prevents ANRs and keeps "Cancel generation" responsive).
    private val bgExecutor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "llama-diagnostic-bg").apply { isDaemon = true }
    }
    private val mainHandler = Handler(Looper.getMainLooper())
    @Volatile private var uiCallback: (() -> Unit)? = null
    @Volatile var isBusy = false
        private set
    @Volatile private var isShuttingDown = false

    fun setUiCallback(callback: () -> Unit) {
        uiCallback = callback
    }

    private fun postUi(block: () -> Unit) {
        mainHandler.post(block)
    }

    /** Runs [block] on the background thread; serialises concurrent calls. */
    private fun bg(block: () -> Unit) {
        if (isShuttingDown) {
            postUi { uiCallback?.invoke() }
            return
        }
        if (isBusy) {
            appendLog("Another operation is in progress; try again shortly")
            postUi { uiCallback?.invoke() }
            return
        }
        isBusy = true
        postUi { uiCallback?.invoke() }
        bgExecutor.submit {
            try {
                block()
            } catch (e: Exception) {
                appendLog("Unexpected error: ${e.message}")
            } finally {
                isBusy = false
                postUi { uiCallback?.invoke() }
            }
        }
    }
    var modelPath = ""
    var modelSizeBytes = 0L
    var loadTimeMs = 0.0
    var ttftMs = -1.0
    var tokensGenerated = 0
    var speedTps = 0.0
    var pssKb = "N/A"
    @Volatile var isGenerating = false
        private set
    @Volatile var isModelLoaded = false
        private set
    @Volatile var isContextPrepared = false
        private set
    var generationLog = ""
    var exportReport = ""
    @Volatile private var modelCopyActive = false
    val isModelCopyActive: Boolean get() = modelCopyActive
    @Volatile private var modelCopyCancellationRequested = false

    var engineState: InferenceEngine.EngineState = engine.state.value

    init {
        refreshDeviceInfo()
        (engineState as? InferenceEngine.EngineState.Error)?.let { appendLog(it.message) }
    }

    private fun appendLog(msg: String) {
        val timestamp = SimpleDateFormat("HH:mm:ss.SSS", Locale.getDefault()).format(Date())
        generationLog = ("$generationLog[$timestamp] $msg\n").takeLast(MAX_LOG_CHARS)
    }

    fun logMessage(msg: String) {
        appendLog(msg)
    }

    fun refreshDeviceInfo() {
        val sb = StringBuilder()
        sb.append("Model: ${Build.MODEL}\n")
        sb.append("Android API: ${Build.VERSION.SDK_INT}\n")
        sb.append("ABI: ${Build.SUPPORTED_ABIS.firstOrNull() ?: "unknown"}\n")
        sb.append("Processors: ${Runtime.getRuntime().availableProcessors()}\n")
        sb.append("Max memory: ${Runtime.getRuntime().maxMemory() / 1024 / 1024} MB\n")
        deviceInfo = sb.toString()
        appendLog("Device info refreshed")
    }

    fun onModelFileSelected(uri: Uri) {
        modelCopyCancellationRequested = false
        bg {
            modelCopyActive = true
            try {
                loadModelFromUri(uri)
            } finally {
                modelCopyActive = false
                modelCopyCancellationRequested = false
            }
        }
    }

    fun cancelModelCopy() {
        modelCopyCancellationRequested = true
        modelCopyActive = false
        appendLog("Model operation cancellation requested")
    }

    private fun loadModelFromUri(uri: Uri): Boolean {
        val resolver = ctx.contentResolver
        val input = resolver.openInputStream(uri)
        if (input == null) {
            appendLog("Unable to open selected model")
            return false
        }
        val originalName = getDisplayName(resolver, uri) ?: "model.gguf"
        val displayName = sanitizeModelFileName(originalName)
        if (!displayName.endsWith(".gguf", ignoreCase = true)) {
            appendLog("Unsupported model file name/type; select a GGUF model")
            input.close()
            return false
        }
        val destDir = File(ctx.filesDir, "llama_models")
        if (!destDir.exists() && !destDir.mkdirs()) {
            appendLog("Unable to create private model directory")
            input.close()
            return false
        }
        if (!destDir.isDirectory) {
            appendLog("Private model path is not a directory")
            input.close()
            return false
        }

        val stat = StatFs(destDir.path)
        val freeBytes = stat.availableBytes
        val descriptor = resolver.openAssetFileDescriptor(uri, "r")
        val size = descriptor?.declaredLength ?: -1L
        descriptor?.close()
        val neededBytes = requiredModelStorageBytes(size)
        if (freeBytes < neededBytes) {
            appendLog("Not enough free space (need ~${neededBytes / 1024 / 1024} MB, have ${freeBytes / 1024 / 1024} MB)")
            input.close()
            return false
        }

        val destFile = File(destDir, displayName)
        if (destFile.exists() && destFile.length() == size && size > 0) {
            modelPath = destFile.absolutePath
            modelSizeBytes = destFile.length()
            appendLog("Model already present: $modelPath (${destFile.length() / 1024 / 1024} MB)")
            input.close()
            loadModelNow()
            return true
        }

        val tempFile = File(destDir, ".model_copy.tmp")
        var cancelled = false
        var copiedBytes = 0L
        try {
            val buf = ByteArray(64 * 1024)
            tempFile.outputStream().use { out ->
                var read: Int
                while (true) {
                    if (!modelCopyActive || modelCopyCancellationRequested) {
                        cancelled = true
                        appendLog("Model copy cancelled")
                        break
                    }
                    read = input.read(buf)
                    if (read == -1) break
                    out.write(buf, 0, read)
                    copiedBytes += read.toLong()
                }
                if (!cancelled) out.fd.sync()
            }
            input.close()
            if (cancelled) {
                tempFile.delete()
                return false
            }
            if (size > 0 && copiedBytes != size) {
                tempFile.delete()
                appendLog("Model copy size mismatch: expected $size bytes, copied $copiedBytes")
                return false
            }
            if (!hasGgufMagic(tempFile)) {
                tempFile.delete()
                appendLog("Invalid GGUF file header; model was not loaded")
                return false
            }
            if (!tempFile.renameTo(destFile)) {
                throw IOException("Failed to rename temporary model file")
            }
            modelPath = destFile.absolutePath
            modelSizeBytes = destFile.length()
            appendLog("Model copied: $modelPath (${destFile.length() / 1024 / 1024} MB)")
            loadModelNow()
            return true
        } catch (e: IOException) {
            input.close()
            tempFile.delete()
            appendLog("Copy failed: ${e.message}")
            return false
        }
    }

    private fun getDisplayName(resolver: ContentResolver, uri: Uri): String? {
        return resolver.query(
            uri,
            arrayOf(OpenableColumns.DISPLAY_NAME),
            null, null, null
        ).use { cursor ->
            if (cursor != null && cursor.moveToFirst()) {
                cursor.getString(cursor.getColumnIndexOrThrow(OpenableColumns.DISPLAY_NAME))
            } else null
        }
    }

    fun loadModel() {
        bg { loadModelNow() }
    }

    /** Called only from the serialized background worker. */
    private fun loadModelNow() {
        if (modelPath.isBlank()) {
            appendLog("No model path selected")
            return
        }
        try {
            val startedAt = System.currentTimeMillis()
            engine.loadModel(modelPath)
            loadTimeMs = (System.currentTimeMillis() - startedAt).toDouble()
            isModelLoaded = true
            isContextPrepared = false
            engineState = InferenceEngine.EngineState.ModelReady
            appendLog("Model loaded: $modelPath")
        } catch (e: Exception) {
            isModelLoaded = false
            isContextPrepared = false
            engineState = InferenceEngine.EngineState.Error(e.message ?: "Model loading failed")
            appendLog("Load failed: ${e.message ?: e.javaClass.simpleName}")
        }
    }

    fun prepareContext() {
        bg {
            if (!isModelLoaded) {
                appendLog("Load a model before preparing the context")
                return@bg
            }
            try {
                val result = engine.prepareContext()
                if (result == 0) {
                    isContextPrepared = true
                    engineState = InferenceEngine.EngineState.ContextReady
                    appendLog("Context prepared")
                } else {
                    isContextPrepared = false
                    appendLog("Prepare failed: $result")
                }
            } catch (e: Exception) {
                isContextPrepared = false
                engineState = InferenceEngine.EngineState.Error(e.message ?: "Context preparation failed")
                appendLog("Prepare error: ${e.message ?: e.javaClass.simpleName}")
            }
        }
    }

    fun runDiagnostic() {
        bg {
            if (!isModelLoaded) {
                appendLog("Load a model before running diagnostics")
                return@bg
            }
            if (!isContextPrepared) {
                appendLog("Prepare the context before running diagnostics")
                return@bg
            }
            isGenerating = true
            postUi { uiCallback?.invoke() }
            try {
                val sysResult = engine.processSystemPrompt(InferenceEngine.FIXED_SYSTEM_PROMPT)
                if (sysResult != 0) {
                    appendLog("System prompt failed: $sysResult")
                    return@bg
                }
                appendLog("System prompt processed")
                val userTokens = engine.processUserPrompt(InferenceEngine.FIXED_USER_PROMPT, InferenceEngine.DEFAULT_N_PREDICT)
                if (userTokens <= 0) {
                    appendLog("User prompt processing failed: $userTokens")
                    return@bg
                }
                appendLog("User prompt processed ($userTokens tokens)")
                val tokens = mutableListOf<String>()
                var token = engine.generateNextToken()
                while (token != null && !isShuttingDown) {
                    if (token.isNotEmpty()) {
                        tokens.add(token)
                        generationLog = (generationLog + token).takeLast(MAX_LOG_CHARS)
                    }
                    postUi { uiCallback?.invoke() }
                    if (isShuttingDown) break
                    token = engine.generateNextToken()
                }
                parseMetrics(engine.getMetrics())
                tokensGenerated = tokens.size
                pssKb = engine.getPssKb()
                appendLog("Diagnostic complete: ${tokens.size} tokens")
            } catch (e: Exception) {
                engineState = InferenceEngine.EngineState.Error(e.message ?: "Diagnostic failed")
                appendLog("Diagnostic error: ${e.message ?: e.javaClass.simpleName}")
            } finally {
                isGenerating = false
                postUi { uiCallback?.invoke() }
            }
        }
    }

    fun cancelGeneration() {
        if (!isGenerating) return
        runCatching { engine.cancelGeneration() }
            .onFailure { appendLog("Cancellation failed: ${it.message ?: it.javaClass.simpleName}") }
        appendLog("Cancellation requested")
    }

    fun cancelModelLoading() {
        cancelModelCopy()
    }

    fun unloadModel() {
        bg {
            if (modelPath.isEmpty()) {
                appendLog("No model loaded")
            } else {
                engine.unload()
                modelPath = ""
                isModelLoaded = false
                isContextPrepared = false
                isGenerating = false
                engineState = InferenceEngine.EngineState.Initialized
                modelSizeBytes = 0
                loadTimeMs = 0.0
                ttftMs = -1.0
                tokensGenerated = 0
                speedTps = 0.0
                pssKb = "N/A"
                generationLog = ""
                appendLog("Model unloaded")
            }
        }
    }

    fun exportReport(): String {
        val sb = StringBuilder()
        sb.append("=== Llama.cpp Diagnostic Report ===\n")
        sb.append("Generated: ${SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(Date())}\n")
        sb.append("\n--- Device ---\n")
        sb.append(deviceInfo)
        sb.append("\n--- Model ---\n")
        sb.append("Path: $modelPath\n")
        sb.append("Size: ${modelSizeBytes / 1024 / 1024.0} MB\n")
        sb.append("\n--- Metrics ---\n")
        sb.append("Load time: ${loadTimeMs} ms\n")
        sb.append("TTFT: ${ttftMs} ms\n")
        sb.append("Tokens: $tokensGenerated\n")
        sb.append("Speed: ${speedTps} tok/s\n")
        sb.append("PSS: $pssKb KB\n")
        sb.append("\n--- Generation Log ---\n")
        sb.append(generationLog)
        sb.append("\n=== End of Report ===\n")

        exportReport = sb.toString()
        return exportReport
    }

    private fun parseMetrics(metrics: String) {
        for (pair in metrics.split(";")) {
            val kv = pair.split("=", limit = 2)
            if (kv.size == 2) {
                when (kv[0]) {
                    "load_time_ms" -> loadTimeMs = kv[1].toDoubleOrNull() ?: 0.0
                    "ttft_ms" -> ttftMs = kv[1].toDoubleOrNull() ?: -1.0
                    "tokens" -> tokensGenerated = kv[1].toIntOrNull() ?: 0
                    "speed_tps" -> speedTps = kv[1].toDoubleOrNull() ?: 0.0
                }
            }
        }
    }

    fun clearLog() {
        generationLog = ""
    }

    /// Safely shuts down the diagnostic engine and releases native resources.
    /// Must be called from the UI thread (e.g. Activity.onDestroy).
    /// Does not block the main thread for long native operations — native
    /// shutdown acquires g_state_mutex and completes once the current
    /// generateNextToken call (if any) finishes.
    fun shutdown() {
        if (isShuttingDown) return
        isShuttingDown = true
        // nativeCancel only flips native atomic flags; do not call nativeShutdown
        // on the UI thread because it waits for the active generation mutex.
        engine.cancelGeneration()
        appendLog("Shutting down diagnostic engine...")
        uiCallback = null
        try {
            bgExecutor.execute {
                runCatching { engine.shutdown() }
            }
            bgExecutor.shutdown()
        } catch (_: java.util.concurrent.RejectedExecutionException) {
            // Defensive fallback for an unexpected executor race. Never block
            // Activity.onDestroy while native cleanup waits for an in-flight token.
            Thread({ runCatching { engine.shutdown() } }, "llama-diagnostic-shutdown").apply {
                isDaemon = true
                start()
            }
        }
    }
}
