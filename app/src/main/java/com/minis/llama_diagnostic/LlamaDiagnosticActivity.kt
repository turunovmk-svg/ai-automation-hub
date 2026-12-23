package com.minis.llama.diagnostic

import android.app.Activity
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
import androidx.activity.ComponentActivity
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts.OpenDocument
import androidx.activity.ComponentActivity

class LlamaDiagnosticActivity : ComponentActivity() {

    private lateinit var viewModel: DiagnosticViewModel
    private lateinit var modelPathText: TextView
    private lateinit var logText: TextView
    private lateinit var deviceInfoText: TextView
    private lateinit var metricsText: TextView
    private val actionButtons = mutableListOf<Button>()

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
        layout.setPadding(16, 16, 16, 16)

        deviceInfoText = TextView(this)
        deviceInfoText.text = viewModel.deviceInfo
        layout.addView(deviceInfoText)

        val selectBtn = Button(this)
        selectBtn.text = "Select GGUF file"
        selectBtn.setOnClickListener { pickFileLauncher.launch(arrayOf("*/*")) }
        actionButtons.add(selectBtn)
        layout.addView(selectBtn)

        modelPathText = TextView(this)
        modelPathText.text = "Path: <not selected>"
        layout.addView(modelPathText)

        val loadBtn = Button(this)
        loadBtn.text = "Load model"
        loadBtn.setOnClickListener { viewModel.loadModel() }
        actionButtons.add(loadBtn)
        layout.addView(loadBtn)

        val prepareBtn = Button(this)
        prepareBtn.text = "Prepare context"
        prepareBtn.setOnClickListener { viewModel.prepareContext() }
        actionButtons.add(prepareBtn)
        layout.addView(prepareBtn)

        val runBtn = Button(this)
        runBtn.text = "Run diagnostic"
        runBtn.setOnClickListener { viewModel.runDiagnostic() }
        actionButtons.add(runBtn)
        layout.addView(runBtn)

        val cancelBtn = Button(this)
        cancelBtn.text = "Cancel generation"
        cancelBtn.setOnClickListener { viewModel.cancelGeneration() }
        actionButtons.add(cancelBtn)
        layout.addView(cancelBtn)

        val unloadBtn = Button(this)
        unloadBtn.text = "Unload model"
        unloadBtn.setOnClickListener { viewModel.unloadModel() }
        actionButtons.add(unloadBtn)
        layout.addView(unloadBtn)

        val exportBtn = Button(this)
        exportBtn.text = "Export report"
        exportBtn.setOnClickListener {
            try {
                val report = viewModel.exportReport()
                val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                clipboard.setPrimaryClip(ClipData.newPlainText("diagnostic-report", report))
                viewModel.logMessage("Report copied to clipboard")
                Toast.makeText(this, "Report copied to clipboard", Toast.LENGTH_SHORT).show()
            } catch (e: Exception) {
                viewModel.logMessage("Export failed: ${e.message}")
                Toast.makeText(this, "Export failed: ${e.message}", Toast.LENGTH_SHORT).show()
            }
        }
        actionButtons.add(exportBtn)
        layout.addView(exportBtn)

        metricsText = TextView(this)
        layout.addView(metricsText)

        logText = TextView(this)
        logText.isSingleLine = false
        logText.maxLines = 20
        layout.addView(logText)

        scroll.addView(layout)
        setContentView(scroll)

        updateUI()
    }

    override fun onDestroy() {
        viewModel.shutdown()
        super.onDestroy()
    }

    private fun updateUI() {
        val busy = viewModel.isBusy
        actionButtons.forEach { it.isEnabled = !busy }
        modelPathText.text = "Path: ${viewModel.modelPath.ifEmpty { "<not selected>" }} (${viewModel.modelSizeBytes / 1024 / 1024.0} MB)"
        metricsText.text = "Load: ${viewModel.loadTimeMs} ms | TTFT: ${viewModel.ttftMs} ms | Tokens: ${viewModel.tokensGenerated} | Speed: ${viewModel.speedTps} tok/s | PSS: ${viewModel.pssKb} KB"
        logText.text = viewModel.generationLog
    }
}
