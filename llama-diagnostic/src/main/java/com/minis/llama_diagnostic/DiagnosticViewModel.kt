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
import java.util.concurrent.TimeUnit
import java.util.concurrent.Executors
import kotlin.jvm.Volatile

class DiagnosticViewModel(application: Application) : AndroidViewModel(application) {

    private val ctx = application

    private val engine: InferenceEngine = InferenceEngineImpl.getInstance(ctx)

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
    @Volatile var chatResponse = ""
    var exportReport = ""
    @Volatile var modelCopyActive = false
        private set

    @Volatile var engineState: InferenceEngine.EngineState = InferenceEngine.EngineState.Uninitialized
        private set

    init {
        val savedPath = ctx.getSharedPreferences("llama_diagnostic_settings", android.content.Context.MODE_PRIVATE)
            .getString("model_path", null)
        if (!savedPath.isNullOrBlank()) {
            val savedFile = File(savedPath)
            if (savedFile.isFile && savedFile.canRead()) {
                modelPath = savedFile.absolutePath
                modelSizeBytes = savedFile.length()
                appendLog("Restored selected model: ${savedFile.name}")
            }
        }
        refreshDeviceInfo()
    }

    private fun appendLog(msg: String) {
        val timestamp = SimpleDateFormat("HH:mm:ss.SSS", Locale.getDefault()).format(Date())
        generationLog = "$generationLog[$timestamp] $msg\n"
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
        bg {
            // A new file invalidates the native model/context currently in memory.
            if (isModelLoaded) {
                engine.unload()
                isModelLoaded = false
                isContextPrepared = false
                engineState = InferenceEngine.EngineState.Initialized
            }
            modelCopyActive = true
            postUi { uiCallback?.invoke() }
            try {
                loadModelFromUri(uri)
            } finally {
                modelCopyActive = false
            }
        }
    }

    fun cancelModelCopy() {
        modelCopyActive = false
    }

    private fun loadModelFromUri(uri: Uri): Boolean {
        val resolver = ctx.contentResolver
        val input = resolver.openInputStream(uri) ?: return false
        val rawDisplayName = getDisplayName(resolver, uri) ?: "model.gguf"
        // Treat provider-supplied document names as untrusted; never allow a path
        // separator or traversal component to escape the app-private files directory.
        val displayName = rawDisplayName
            .substringAfterLast('/')
            .substringAfterLast(92.toChar())
            .replace(Regex("[^A-Za-z0-9._-]"), "_")
            .take(120)
            .takeIf { it.isNotBlank() && it != "." && it != ".." }
            ?: "model.gguf"
        if (!displayName.endsWith(".gguf", ignoreCase = true)) {
            appendLog("Rejected model: select a .gguf file")
            input.close()
            return false
        }
        val destDir = ctx.filesDir

        val stat = StatFs(destDir.path)
        val blockSize = stat.blockSizeLong
        val availableBlocks = stat.availableBlocksLong
        val freeBytes = blockSize * availableBlocks
        val descriptor = resolver.openAssetFileDescriptor(uri, "r")
        val size = descriptor?.declaredLength ?: -1L
        descriptor?.close()
        val neededBytes = if (size > 0) size * 2L + 50L * 1024 * 1024 else 2L * 1024 * 1024 * 1024L
        if (freeBytes < neededBytes) {
            appendLog("Not enough free space (need ~${neededBytes / 1024 / 1024} MB, have ${freeBytes / 1024 / 1024} MB)")
            input.close()
            return false
        }

        val destFile = File(destDir, displayName)
        val existingIsValid = destFile.isFile && destFile.length() == size && size > 0 &&
            destFile.inputStream().use { stream ->
                val magic = ByteArray(4)
                stream.read(magic) == 4 && String(magic, Charsets.US_ASCII) == "GGUF"
            }
        if (existingIsValid) {
            modelPath = destFile.absolutePath
            rememberModelPath(modelPath)
            modelSizeBytes = destFile.length()
            appendLog("Model already present: $modelPath (${destFile.length() / 1024 / 1024} MB). Press «Загрузить» to load it.")
            input.close()
            return true
        }
        val tempFile = File(destDir, ".model_copy.tmp")
        var cancelled = false
        try {
            val buf = ByteArray(64 * 1024)
            tempFile.outputStream().use { out ->
                var read: Int
                while (true) {
                    if (!modelCopyActive) {
                        cancelled = true
                        appendLog("Model copy cancelled")
                        break
                    }
                    read = input.read(buf)
                    if (read == -1) break
                    out.write(buf, 0, read)
                }
            }
            input.close()
            if (cancelled) {
                tempFile.delete()
                return false
            }
            val hasGgufMagic = tempFile.inputStream().use { stream ->
                val magic = ByteArray(4)
                stream.read(magic) == 4 && String(magic, Charsets.US_ASCII) == "GGUF"
            }
            if (!hasGgufMagic) {
                tempFile.delete()
                appendLog("Rejected model: file does not have the GGUF header")
                return false
            }
            if (destFile.exists() && !destFile.delete()) {
                throw IOException("Could not replace the existing model file")
            }
            if (!tempFile.renameTo(destFile)) {
                throw IOException("Failed to rename temporary model file")
            }
            modelPath = destFile.absolutePath
            rememberModelPath(modelPath)
            modelSizeBytes = destFile.length()
            appendLog("Model copied: $modelPath (${destFile.length() / 1024 / 1024} MB). Press «Загрузить» to load it.")
            return true
        } catch (e: IOException) {
            input.close()
            tempFile.delete()
            appendLog("Copy failed: ${e.message}")
            return false
        }
    }

    private fun rememberModelPath(path: String) {
        ctx.getSharedPreferences("llama_diagnostic_settings", android.content.Context.MODE_PRIVATE)
            .edit().putString("model_path", path).apply()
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
        bg { loadModelInternal() }
    }

    private fun loadModelInternal() {
        if (modelPath.isEmpty()) {
            isModelLoaded = false
            isContextPrepared = false
            appendLog("No model path selected")
            return
        }
        isModelLoaded = false
        isContextPrepared = false
        engineState = InferenceEngine.EngineState.LoadingModel
        try {
            val t0 = System.currentTimeMillis()
            engine.loadModel(modelPath)
            loadTimeMs = (System.currentTimeMillis() - t0).toDouble()
            isModelLoaded = true
            engineState = InferenceEngine.EngineState.ModelReady
            appendLog("Model loaded successfully: ${modelPath.substringAfterLast('/')}")
        } catch (e: Exception) {
            isModelLoaded = false
            isContextPrepared = false
            engineState = InferenceEngine.EngineState.Error(e.message ?: "Model load failed")
            appendLog("Load failed: ${e.message}")
        }
    }

    fun prepareContext() {
        bg {
            if (!isModelLoaded) {
                isContextPrepared = false
                appendLog("Load a model before preparing the context")
                return@bg
            }
            try {
                val result = engine.prepareContext()
                isContextPrepared = result == 0
                engineState = if (isContextPrepared) InferenceEngine.EngineState.ModelReady
                    else InferenceEngine.EngineState.Error("Context preparation failed: $result")
                if (isContextPrepared) appendLog("Context prepared")
                else appendLog("Prepare failed: $result")
            } catch (e: Exception) {
                isContextPrepared = false
                engineState = InferenceEngine.EngineState.Error(e.message ?: "Context preparation failed")
                appendLog("Prepare error: ${e.message}")
            }
        }
    }

    fun runDiagnostic() {
        bg {
            if (!isContextPrepared) {
                appendLog("Load a model and prepare the context before generation")
                return@bg
            }
            engineState = InferenceEngine.EngineState.Processing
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
                isGenerating = true
                engineState = InferenceEngine.EngineState.Generating
                postUi { uiCallback?.invoke() }

                val tokens = mutableListOf<String>()
                var token = engine.generateNextToken()
                while (token != null && !isShuttingDown) {
                    if (token.isNotEmpty()) {
                        tokens.add(token)
                        generationLog = generationLog + token
                    }
                    if (isShuttingDown) break
                    token = engine.generateNextToken()
                }

                val metrics = engine.getMetrics()
                parseMetrics(metrics)
                tokensGenerated = tokens.size
                pssKb = engine.getPssKb()

                appendLog("Diagnostic complete: ${tokens.size} tokens")
            } catch (e: Exception) {
                appendLog("Diagnostic error: ${e.message}")
            } finally {
                isGenerating = false
                if (isModelLoaded && !isShuttingDown) engineState = InferenceEngine.EngineState.ModelReady
            }
        }
    }

    /**
     * Runs one private on-device chat turn on the same serial executor as model
     * operations. Callers may include previous turns in [prompt].
     */
    fun generateChat(prompt: String) {
        if (!isContextPrepared) {
            chatResponse = "Сначала загрузите модель и подготовьте контекст."
            postUi { uiCallback?.invoke() }
            return
        }
        if (prompt.isBlank()) {
            chatResponse = "Введите сообщение."
            postUi { uiCallback?.invoke() }
            return
        }
        bg {
            chatResponse = ""
            try {
                val prepare = engine.prepareContext()
                if (prepare != 0) {
                    chatResponse = "Не удалось подготовить контекст модели (код $prepare)."
                    return@bg
                }
                val system = engine.processSystemPrompt(
                    "Ты — полезный русскоязычный помощник. Отвечай ясно и по делу. " +
                        "Работай локально; не утверждай, что выполнил действия на устройстве, если это не подтверждено."
                )
                if (system != 0) {
                    chatResponse = "Не удалось задать системную инструкцию (код $system)."
                    return@bg
                }
                val accepted = engine.processUserPrompt(prompt.take(12_000), 512)
                if (accepted <= 0) {
                    chatResponse = "Модель не приняла сообщение (код $accepted)."
                    return@bg
                }
                isGenerating = true
                engineState = InferenceEngine.EngineState.Generating
                postUi { uiCallback?.invoke() }
                val output = StringBuilder()
                var token = engine.generateNextToken()
                while (token != null && !isShuttingDown && output.length < 24_000) {
                    output.append(token)
                    token = engine.generateNextToken()
                }
                chatResponse = output.toString().trim().ifBlank {
                    "Модель не вернула текст. Проверьте модель и контекст."
                }
                parseMetrics(engine.getMetrics())
                pssKb = engine.getPssKb()
                appendLog("Local chat turn completed (${output.length} characters)")
            } catch (e: Exception) {
                chatResponse = "Ошибка локального чата: ${e.message ?: e.javaClass.simpleName}"
                appendLog(chatResponse)
            } finally {
                isGenerating = false
                if (isModelLoaded && !isShuttingDown) engineState = InferenceEngine.EngineState.ModelReady
            }
        }
    }

    fun cancelGeneration() {
        engine.cancelGeneration()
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
                isModelLoaded = false
                isContextPrepared = false
                engineState = InferenceEngine.EngineState.Initialized
                modelPath = ""
                ctx.getSharedPreferences("llama_diagnostic_settings", android.content.Context.MODE_PRIVATE).edit().remove("model_path").apply()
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
        isModelLoaded = false
        isContextPrepared = false
        engineState = InferenceEngine.EngineState.Uninitialized
        cancelGeneration()
        uiCallback = null
        appendLog("Shutting down diagnostic engine...")
        bgExecutor.shutdown()
        // Do not destroy native llama state while the single worker may still be
        // inside inference. Cancellation is requested first; native shutdown only
        // follows a completed worker. If cancellation stalls, prefer process-level
        // cleanup over racing native memory from two threads.
        Thread({
            try {
                if (bgExecutor.awaitTermination(30, TimeUnit.SECONDS)) {
                    engine.shutdown()
                } else {
                    appendLog("Inference did not stop in time; native shutdown deferred to process teardown")
                }
            } catch (_: InterruptedException) {
                Thread.currentThread().interrupt()
            } finally {
                uiCallback = null
            }
        }, "llama-diagnostic-shutdown").apply { isDaemon = true }.start()
    }
}
