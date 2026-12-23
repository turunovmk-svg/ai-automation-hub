package com.minis.llama.diagnostic

import com.minis.aiautomationhub.R
import androidx.core.content.res.ResourcesCompat

import android.app.Activity
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts.OpenDocument

class LlamaDiagnosticActivity : androidx.activity.ComponentActivity() {

    private lateinit var viewModel: DiagnosticViewModel
    private lateinit var modelPathText: TextView
    private lateinit var logText: TextView
    private lateinit var deviceInfoText: TextView
    private lateinit var metricsText: TextView
    private lateinit var runtimeStatusText: TextView
    private val actionButtons = mutableListOf<Button>()
    private val nativeRequiredButtons = mutableListOf<Button>()

    private val pickFileLauncher: ActivityResultLauncher<Array<String>> =
        registerForActivityResult(OpenDocument()) { uri: Uri? ->
            if (uri != null) {
                viewModel.onModelFileSelected(uri)
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        viewModel = DiagnosticViewModel(application)
        viewModel.setUiCallback { updateUI() }

        val scroll = ScrollView(this)
        val layout = android.widget.LinearLayout(this)
        layout.orientation = android.widget.LinearLayout.VERTICAL
        layout.layoutParams = android.widget.LinearLayout.LayoutParams(
            android.widget.LinearLayout.LayoutParams.MATCH_PARENT,
            android.widget.LinearLayout.LayoutParams.MATCH_PARENT
        )
        layout.setPadding(dp(20), dp(20), dp(20), dp(20))
        layout.setBackgroundColor(Color.rgb(10, 11, 12))
        scroll.setBackgroundColor(Color.rgb(10, 11, 12))

        val eyebrow = TextView(this)
        eyebrow.text = "AI AUTOMATION HUB  /  ДИАГНОСТИКА"
        styleText(eyebrow, Color.rgb(198, 242, 78), "ibm-plex-mono", 10f)
        eyebrow.typeface = ResourcesCompat.getFont(this, R.font.ibm_plex_mono_bold) ?: Typeface.MONOSPACE
        layout.addView(eyebrow)

        val screenTitle = TextView(this)
        screenTitle.text = "Локальная модель"
        styleText(screenTitle, Color.rgb(243, 240, 232), "archivo", 24f)
        screenTitle.typeface = Typeface.create(ResourcesCompat.getFont(this, R.font.archivo_variable) ?: Typeface.DEFAULT, Typeface.BOLD)
        layout.addView(screenTitle)

        val screenSubtitle = TextView(this)
        screenSubtitle.text = "Загрузка GGUF · замеры · отчёт"
        styleText(screenSubtitle, Color.rgb(156, 163, 169), "archivo", 13f)
        layout.addView(screenSubtitle)

        deviceInfoText = TextView(this)
        deviceInfoText.text = viewModel.deviceInfo
        styleText(deviceInfoText, Color.rgb(243, 240, 232), "archivo", 14f)
        layout.addView(deviceInfoText)

        runtimeStatusText = TextView(this)
        runtimeStatusText.setPadding(dp(12), dp(10), dp(12), dp(10))
        runtimeStatusText.setBackgroundColor(Color.rgb(24, 27, 29))
        runtimeStatusText.textSize = 12f
        runtimeStatusText.typeface = ResourcesCompat.getFont(this, R.font.ibm_plex_mono_bold) ?: Typeface.MONOSPACE
        layout.addView(runtimeStatusText, android.widget.LinearLayout.LayoutParams(
            android.widget.LinearLayout.LayoutParams.MATCH_PARENT,
            android.widget.LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(12); bottomMargin = dp(12) })

        val selectBtn = Button(this)
        selectBtn.text = "ВЫБРАТЬ ФАЙЛ GGUF"
        selectBtn.setOnClickListener { pickFileLauncher.launch(arrayOf("*/*")) }
        actionButtons.add(selectBtn)
        nativeRequiredButtons.add(selectBtn)
        layout.addView(selectBtn)

        modelPathText = TextView(this)
        modelPathText.text = "Файл модели не выбран"
        styleText(modelPathText, Color.rgb(156, 163, 169), "ibm-plex-mono", 12f)
        layout.addView(modelPathText)

        val loadBtn = Button(this)
        loadBtn.text = "ЗАГРУЗИТЬ МОДЕЛЬ"
        loadBtn.setOnClickListener { viewModel.loadModel() }
        actionButtons.add(loadBtn)
        nativeRequiredButtons.add(loadBtn)
        layout.addView(loadBtn)

        val prepareBtn = Button(this)
        prepareBtn.text = "ПОДГОТОВИТЬ КОНТЕКСТ"
        prepareBtn.setOnClickListener { viewModel.prepareContext() }
        actionButtons.add(prepareBtn)
        nativeRequiredButtons.add(prepareBtn)
        layout.addView(prepareBtn)

        val runBtn = Button(this)
        runBtn.text = "ЗАПУСТИТЬ ДИАГНОСТИКУ"
        runBtn.setOnClickListener { viewModel.runDiagnostic() }
        actionButtons.add(runBtn)
        nativeRequiredButtons.add(runBtn)
        layout.addView(runBtn)

        val cancelBtn = Button(this)
        cancelBtn.text = "ОТМЕНИТЬ ОПЕРАЦИЮ"
        cancelBtn.setOnClickListener {
            viewModel.cancelModelLoading()
            viewModel.cancelGeneration()
        }
        actionButtons.add(cancelBtn)
        layout.addView(cancelBtn)

        val unloadBtn = Button(this)
        unloadBtn.text = "ВЫГРУЗИТЬ МОДЕЛЬ"
        unloadBtn.setOnClickListener { viewModel.unloadModel() }
        actionButtons.add(unloadBtn)
        nativeRequiredButtons.add(unloadBtn)
        layout.addView(unloadBtn)

        val exportBtn = Button(this)
        exportBtn.text = "КОПИРОВАТЬ ОТЧЁТ"
        exportBtn.setOnClickListener {
            try {
                val report = viewModel.exportReport()
                val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                clipboard.setPrimaryClip(ClipData.newPlainText("Отчёт Llama Diagnostic", report))
                viewModel.logMessage("Отчёт скопирован")
                Toast.makeText(this, "Отчёт скопирован", Toast.LENGTH_SHORT).show()
            } catch (e: Exception) {
                viewModel.logMessage("Не удалось скопировать отчёт: ${e.message}")
                Toast.makeText(this, "Не удалось скопировать отчёт: ${e.message}", Toast.LENGTH_SHORT).show()
            }
        }
        actionButtons.add(exportBtn)
        layout.addView(exportBtn)

        metricsText = TextView(this)
        styleText(metricsText, Color.rgb(198, 242, 78), "ibm-plex-mono", 11f)
        layout.addView(metricsText)

        logText = TextView(this)
        logText.isSingleLine = false
        logText.maxLines = 20
        logText.setTextColor(Color.rgb(243, 240, 232))
        logText.textSize = 12f
        logText.typeface = ResourcesCompat.getFont(this, R.font.ibm_plex_mono_regular) ?: Typeface.MONOSPACE
        logText.setBackgroundColor(Color.rgb(17, 19, 21))
        logText.setPadding(dp(12), dp(12), dp(12), dp(12))
        layout.addView(logText, android.widget.LinearLayout.LayoutParams(
            android.widget.LinearLayout.LayoutParams.MATCH_PARENT,
            android.widget.LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(10) })

        val primaryButtons = setOf("ВЫБРАТЬ ФАЙЛ GGUF", "ЗАГРУЗИТЬ МОДЕЛЬ", "ЗАПУСТИТЬ ДИАГНОСТИКУ")
        actionButtons.forEach { button ->
            val primary = button.text.toString() in primaryButtons
            button.backgroundTintList = ColorStateList.valueOf(if (primary) Color.rgb(198, 242, 78) else Color.rgb(35, 38, 40))
            button.setTextColor(if (primary) Color.rgb(10, 11, 12) else Color.rgb(243, 240, 232))
            button.typeface = Typeface.create(ResourcesCompat.getFont(this, R.font.archivo_variable) ?: Typeface.DEFAULT, Typeface.BOLD)
            button.textSize = 13f
            button.isAllCaps = false
            button.setPadding(dp(16), dp(10), dp(16), dp(10))
            (button.layoutParams as? android.widget.LinearLayout.LayoutParams)?.let { params ->
                params.bottomMargin = dp(6)
                button.layoutParams = params
            }
        }

        scroll.addView(layout)
        setContentView(scroll)

        updateUI()
    }

    override fun onDestroy() {
        viewModel.shutdown()
        super.onDestroy()
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()

    private fun styleText(view: TextView, color: Int, family: String, sizeSp: Float) {
        view.setTextColor(color)
        view.typeface = when (family) {
            "archivo" -> ResourcesCompat.getFont(this, R.font.archivo_variable) ?: Typeface.DEFAULT
            "ibm-plex-mono" -> ResourcesCompat.getFont(this, R.font.ibm_plex_mono_regular) ?: Typeface.MONOSPACE
            else -> Typeface.create(family, Typeface.NORMAL)
        }
        view.textSize = sizeSp
        view.setPadding(0, dp(6), 0, dp(6))
    }

    private fun updateUI() {
        val busy = viewModel.isBusy
        val cancel = actionButtons.firstOrNull { it.text.toString().startsWith("ОТМЕНИТЬ") }
        if (cancel != null) {
            cancel.isEnabled = busy && (viewModel.isGenerating || viewModel.isModelCopyActive)
            cancel.text = when {
                viewModel.isModelCopyActive -> "ОТМЕНИТЬ КОПИРОВАНИЕ"
                viewModel.isGenerating -> "ОТМЕНИТЬ ГЕНЕРАЦИЮ"
                else -> "ОТМЕНИТЬ ОПЕРАЦИЮ"
            }
        }
        actionButtons.forEach { button ->
            if (!button.text.toString().startsWith("ОТМЕНИТЬ")) {
                button.isEnabled = !busy
            }
        }
        nativeRequiredButtons.forEach { it.isEnabled = !busy && viewModel.nativeRuntimeAvailable }
        runtimeStatusText.text = when {
            !viewModel.nativeRuntimeAvailable -> "NATIVE ENGINE · НЕ СОБРАН\\n${viewModel.nativeRuntimeMessage ?: "Нативная библиотека llama.cpp отсутствует."}"
            viewModel.isGenerating -> "NATIVE ENGINE · ИДЁТ ГЕНЕРАЦИЯ"
            viewModel.isContextPrepared -> "NATIVE ENGINE · КОНТЕКСТ ГОТОВ"
            viewModel.isModelLoaded -> "NATIVE ENGINE · МОДЕЛЬ ЗАГРУЖЕНА"
            viewModel.engineState is InferenceEngine.EngineState.Error -> "NATIVE ENGINE · ОШИБКА ОПЕРАЦИИ"
            else -> "NATIVE ENGINE · ДОСТУПЕН\\nВыберите GGUF-модель для локальной диагностики."
        }
        runtimeStatusText.setTextColor(
            if (viewModel.nativeRuntimeAvailable && viewModel.engineState !is InferenceEngine.EngineState.Error) Color.rgb(198, 242, 78)
            else Color.rgb(255, 174, 107)
        )
        modelPathText.text = "Файл: ${viewModel.modelPath.substringAfterLast('/').ifEmpty { "не выбран" }} (${"%.1f".format(java.util.Locale.ROOT, viewModel.modelSizeBytes / 1024 / 1024.0)} МБ)"
        metricsText.text = "ЗАГРУЗКА ${viewModel.loadTimeMs} мс · TTFT ${viewModel.ttftMs} мс\\nТОКЕНЫ ${viewModel.tokensGenerated} · СКОРОСТЬ ${"%.2f".format(java.util.Locale.ROOT, viewModel.speedTps)} ток/с · PSS ${viewModel.pssKb} КБ"
        logText.text = viewModel.generationLog
    }
}
