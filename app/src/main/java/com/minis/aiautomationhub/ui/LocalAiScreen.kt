package com.minis.aiautomationhub.ui

import android.app.Application
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import android.widget.Toast
import org.json.JSONArray
import org.json.JSONObject
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.minis.llama.diagnostic.DiagnosticViewModel
import com.minis.llama.diagnostic.InferenceEngine

@Composable
fun LocalAiScreen(context: Context, onBack: () -> Unit, modifier: Modifier = Modifier) {
    val colors = hubColors()
    val typography = hubTypography()
    val app = context.applicationContext as Application
    val viewModel = remember(app) { DiagnosticViewModel(app) }
    var revision by remember { mutableStateOf(0) }
    var chatPrompt by remember { mutableStateOf("") }
    val chatPrefs = remember(context) {
        context.getSharedPreferences("local_ai_chat_history", Context.MODE_PRIVATE)
    }
    var chatHistory by remember {
        mutableStateOf(loadLocalChatHistory(chatPrefs.getString("messages", "[]").orEmpty()))
    }
    var pendingChatPrompt by remember { mutableStateOf<String?>(null) }
    DisposableEffect(viewModel) {
        viewModel.setUiCallback { revision++ }
        onDispose { viewModel.shutdown() }
    }
    val snapshot = remember(revision) {
        LocalAiSnapshot(
            deviceInfo = viewModel.deviceInfo,
            modelPath = viewModel.modelPath,
            modelSizeBytes = viewModel.modelSizeBytes,
            busy = viewModel.isBusy,
            loaded = viewModel.isModelLoaded,
            contextPrepared = viewModel.isContextPrepared,
            copyingModel = viewModel.modelCopyActive,
            generating = viewModel.isGenerating,
            metrics = "Загрузка: ${viewModel.loadTimeMs.toLong()} мс · Первый токен: ${viewModel.ttftMs.toLong()} мс · Токены: ${viewModel.tokensGenerated} · Скорость: ${"%.2f".format(viewModel.speedTps)} ток/с · PSS: ${viewModel.pssKb} КБ",
            log = viewModel.generationLog,
            chatResponse = viewModel.chatResponse
        )
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) viewModel.onModelFileSelected(uri)
    }

    LaunchedEffect(snapshot.busy, snapshot.chatResponse) {
        val pending = pendingChatPrompt
        if (!snapshot.busy && pending != null && snapshot.chatResponse.isNotBlank()) {
            val updatedHistory = (chatHistory + (pending to snapshot.chatResponse)).takeLast(10)
            chatHistory = updatedHistory
            val serialized = JSONArray()
            updatedHistory.forEach { (user, assistant) ->
                serialized.put(JSONObject().put("user", user).put("assistant", assistant))
            }
            chatPrefs.edit().putString("messages", serialized.toString()).apply()
            pendingChatPrompt = null
        }
    }

    Column(
        modifier = modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.Default.ArrowBack, contentDescription = "Назад") }
            Column(modifier = Modifier.weight(1f)) {
                Text("Локальный ИИ", style = typography.headlineSmall, color = colors.onSurface, fontWeight = FontWeight.Bold)
                Text("llama.cpp · GGUF · без отправки промптов в сеть", style = typography.bodySmall, color = colors.onSurfaceVariant)
            }
        }

        Card(
            shape = RoundedCornerShape(22.dp),
            colors = CardDefaults.cardColors(containerColor = colors.primaryContainer),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(Modifier.padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = colors.primary)
                Column(Modifier.weight(1f).padding(start = 12.dp)) {
                    Text("Модель работает на устройстве", style = typography.titleMedium, color = colors.onPrimaryContainer)
                    Text(
                        "Выберите совместимый GGUF-файл. На телефоне с 4 ГБ ОЗУ начинайте с небольшой квантизованной модели; крупные модели могут не загрузиться.",
                        style = typography.bodySmall, color = colors.onPrimaryContainer
                    )
                }
            }
        }

        Card(colors = CardDefaults.cardColors(containerColor = colors.surface), shape = RoundedCornerShape(18.dp)) {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Memory, contentDescription = null, tint = colors.primary)
                    Text("Устройство", style = typography.titleMedium, color = colors.onSurface, modifier = Modifier.padding(start = 8.dp))
                }
                Text(snapshot.deviceInfo, style = typography.bodySmall, color = colors.onSurfaceVariant)
            }
        }

        Card(colors = CardDefaults.cardColors(containerColor = colors.surface), shape = RoundedCornerShape(18.dp)) {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Файл модели", style = typography.titleMedium, color = colors.onSurface)
                Text(
                    if (snapshot.modelPath.isBlank()) "Модель не выбрана" else "${snapshot.modelPath.substringAfterLast('/')} · ${snapshot.modelSizeBytes / 1024 / 1024} МБ",
                    style = typography.bodyMedium, color = colors.onSurfaceVariant
                )
                Text(
                    when {
                        snapshot.contextPrepared -> "Состояние: модель загружена, контекст готов"
                        snapshot.loaded -> "Состояние: модель загружена; подготовьте контекст"
                        snapshot.modelPath.isNotBlank() -> "Состояние: файл выбран, модель не загружена"
                        else -> "Состояние: выберите GGUF-файл"
                    },
                    style = typography.bodySmall, color = colors.onSurfaceVariant
                )
                Text(
                    "Полный путь хранится локально. Выбор файла копирует модель в приватное хранилище приложения.",
                    style = typography.bodySmall, color = colors.onSurfaceVariant
                )
                Button(
                    onClick = { picker.launch(arrayOf("*/*")) },
                    enabled = !snapshot.busy,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.FolderOpen, contentDescription = null)
                    Text("  Выбрать GGUF-файл")
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { viewModel.loadModel() }, enabled = !snapshot.busy && snapshot.modelPath.isNotBlank(), modifier = Modifier.weight(1f)) {
                        Text("Загрузить")
                    }
                    OutlinedButton(onClick = { viewModel.prepareContext() }, enabled = !snapshot.busy && snapshot.loaded, modifier = Modifier.weight(1f)) {
                        Text("Подготовить")
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { viewModel.runDiagnostic() }, enabled = !snapshot.busy && snapshot.contextPrepared, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Default.PlayArrow, contentDescription = null)
                        Text("  Тест генерации")
                    }
                    OutlinedButton(
                        onClick = {
                            if (snapshot.copyingModel) viewModel.cancelModelLoading()
                            else viewModel.cancelGeneration()
                        },
                        enabled = snapshot.copyingModel || snapshot.generating,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Default.Stop, contentDescription = null)
                        Text(if (snapshot.copyingModel) "  Отмена копирования" else "  Отмена генерации")
                    }
                }
                OutlinedButton(onClick = { viewModel.unloadModel() }, enabled = !snapshot.busy && snapshot.modelPath.isNotBlank(), modifier = Modifier.fillMaxWidth()) {
                    Text("Выгрузить модель и освободить память")
                }
                if (snapshot.busy) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator()
                        Text("  Выполняется операция…", style = typography.bodySmall, color = colors.onSurfaceVariant)
                    }
                }
            }
        }

        Card(colors = CardDefaults.cardColors(containerColor = colors.surface), shape = RoundedCornerShape(18.dp)) {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Локальный чат", style = typography.titleMedium, color = colors.onSurface)
                Text(
                    "Сообщение и ответ обрабатываются на устройстве. Для начала выберите модель, нажмите «Загрузить» и «Подготовить».",
                    style = typography.bodySmall, color = colors.onSurfaceVariant
                )
                OutlinedTextField(
                    value = chatPrompt,
                    onValueChange = { chatPrompt = it.take(12_000) },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Сообщение помощнику") },
                    minLines = 2,
                    maxLines = 6,
                    enabled = !snapshot.busy
                )
                Button(
                    onClick = {
                        val currentPrompt = chatPrompt.trim()
                        val conversation = buildLocalChatPrompt(chatHistory, currentPrompt)
                        pendingChatPrompt = currentPrompt
                        chatPrompt = ""
                        viewModel.generateChat(conversation)
                    },
                    enabled = !snapshot.busy && chatPrompt.isNotBlank() && snapshot.contextPrepared,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.AutoAwesome, contentDescription = null)
                    Text("  Отправить локально")
                }
                if (chatHistory.isNotEmpty()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("История диалога", style = typography.titleSmall, color = colors.onSurface, modifier = Modifier.weight(1f))
                        TextButton(onClick = {
                            chatHistory = emptyList()
                            chatPrefs.edit().remove("messages").apply()
                        }, enabled = !snapshot.busy) { Text("Очистить") }
                    }
                }
                chatHistory.forEach { (user, assistant) ->
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("Вы", style = typography.labelMedium, color = colors.primary)
                        Surface(color = colors.surfaceVariant, shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth()) {
                            Text(user, style = typography.bodyMedium, color = colors.onSurface, modifier = Modifier.padding(10.dp))
                        }
                        Text("Локальный помощник", style = typography.labelMedium, color = colors.tertiary)
                        Surface(color = colors.surface, shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth()) {
                            Text(assistant, style = typography.bodyMedium, color = colors.onSurface, modifier = Modifier.padding(10.dp))
                        }
                    }
                }
            }
        }

        Card(colors = CardDefaults.cardColors(containerColor = colors.surface), shape = RoundedCornerShape(18.dp)) {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Производительность", style = typography.titleMedium, color = colors.onSurface)
                Text(snapshot.metrics, style = typography.bodySmall, color = colors.onSurfaceVariant)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Журнал диагностики", style = typography.titleSmall, color = colors.onSurface, modifier = Modifier.weight(1f))
                    TextButton(onClick = {
                        val report = viewModel.exportReport()
                        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        clipboard.setPrimaryClip(ClipData.newPlainText("AI Automation Hub diagnostic report", report))
                        Toast.makeText(context, "Отчёт скопирован", Toast.LENGTH_SHORT).show()
                    }) {
                        Icon(Icons.Default.ContentCopy, contentDescription = null)
                        Text("  Отчёт")
                    }
                }
                Surface(color = colors.surfaceVariant, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                    Text(
                        snapshot.log.ifBlank { "Здесь появятся сообщения о выборе файла, загрузке модели и тестовой генерации." },
                        style = typography.bodySmall,
                        color = colors.onSurfaceVariant,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }
        }
        Spacer(Modifier.height(8.dp))
    }
}

private data class LocalAiSnapshot(
    val deviceInfo: String,
    val modelPath: String,
    val modelSizeBytes: Long,
    val busy: Boolean,
    val loaded: Boolean,
    val contextPrepared: Boolean,
    val copyingModel: Boolean,
    val generating: Boolean,
    val metrics: String,
    val log: String,
    val chatResponse: String
)


private fun loadLocalChatHistory(raw: String): List<Pair<String, String>> = runCatching {
    val array = JSONArray(raw)
    (0 until array.length()).mapNotNull { index ->
        val item = array.optJSONObject(index) ?: return@mapNotNull null
        val user = item.optString("user").takeIf { it.isNotBlank() } ?: return@mapNotNull null
        val assistant = item.optString("assistant").takeIf { it.isNotBlank() } ?: return@mapNotNull null
        user to assistant
    }.takeLast(10)
}.getOrDefault(emptyList())
