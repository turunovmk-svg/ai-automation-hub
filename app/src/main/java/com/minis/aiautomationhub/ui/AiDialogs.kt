package com.minis.aiautomationhub.ui

import android.content.Intent
import android.net.Uri
import android.speech.RecognizerIntent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.platform.LocalContext

import androidx.compose.runtime.saveable.rememberSaveable

import androidx.compose.runtime.setValue

import androidx.compose.material.icons.filled.*

import androidx.compose.ui.text.font.FontWeight

import androidx.compose.ui.graphics.vector.ImageVector

import androidx.compose.foundation.layout.*

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.Button
import androidx.compose.material.Checkbox
import androidx.compose.material.RadioButton
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.minis.aiautomationhub.script.ScriptDefinition
import com.minis.aiautomationhub.script.ScriptJsonParser

private val AiCardBg: Color @Composable get() = LocalHubColors.current.card
private val AiOnSurface: Color @Composable get() = LocalHubColors.current.onSurface
private val AiVariant: Color @Composable get() = LocalHubColors.current.onSurfaceVariant
private val AiError: Color @Composable get() = LocalHubColors.current.error

/**
 * Диалог генерации сценария из текста через AI-провайдера.
 *
 * Требует явного согласия на отправку описания провайдеру. Без настроенного
 * провайдера честно сообщает об ограничении — ручное создание всегда доступно.
 */
@Composable
fun AiGenerateDialog(
    description: String,
    endpoint: String,
    model: String,
    secretName: String,
    providerMode: String,
    localModelReady: Boolean,
    consent: Boolean,
    busy: Boolean,
    error: String?,
    onDescriptionChange: (String) -> Unit,
    onEndpointChange: (String) -> Unit,
    onModelChange: (String) -> Unit,
    onSecretNameChange: (String) -> Unit,
    onProviderModeChange: (String) -> Unit,
    onConsentChange: (Boolean) -> Unit,
    onGenerate: () -> Unit,
    onCancel: () -> Unit,
) {
    val context = LocalContext.current
    val fileInputLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            try {
                val fileText = readPromptAttachment(context, uri)
                val combined = listOf(description.trim(), "Содержимое прикреплённого файла:\n$fileText")
                    .filter { it.isNotBlank() }.joinToString("\n\n")
                require(combined.length <= 100_000) { "общий размер запроса с вложениями превышает 100 000 символов" }
                onDescriptionChange(combined)
                onConsentChange(false)
            } catch (e: Exception) {
                Toast.makeText(
                    context,
                    "Не удалось прочитать файл: ${e.message ?: "ошибка чтения"}",
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }
    val voiceInputLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == android.app.Activity.RESULT_OK) {
            val spokenText = result.data
                ?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
                ?.firstOrNull()
                .orEmpty()
            if (spokenText.isNotBlank()) {
                onDescriptionChange(
                    listOf(description.trim(), spokenText).filter { it.isNotBlank() }.joinToString(" ")
                )
                onConsentChange(false)
            }
        }
    }
    androidx.compose.ui.window.Dialog(onDismissRequest = onCancel) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 600.dp)
                .background(AiCardBg)
                .clip(RoundedCornerShape(16.dp))
                .padding(16.dp)
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            BasicText(text = "Создать сценарий из текста (AI)", style = TextStyle(fontSize = 18.sp, color = AiOnSurface))
            Spacer(modifier = Modifier.height(8.dp))
            BasicText(
                text = if (providerMode == "local")
                    "Текст обрабатывается локальной моделью. Голосовой ввод использует системное распознавание речи и может зависеть от его сетевых настроек."
                else
                    "Описание и текст прикреплённых файлов отправятся выбранному сетевому AI-провайдеру только после вашего согласия. Секреты приложения автоматически в промпт не добавляются.",
                style = TextStyle(fontSize = 12.sp, color = AiVariant)
            )
            Spacer(modifier = Modifier.height(8.dp))
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth().clickable(enabled = !busy) { onProviderModeChange("local"); onConsentChange(false) },
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    RadioButton(selected = providerMode == "local", onClick = null, enabled = !busy)
                    BasicText(text = "Локально на телефоне", style = TextStyle(fontSize = 13.sp, color = AiOnSurface))
                }
                Row(
                    modifier = Modifier.fillMaxWidth().clickable(enabled = !busy) { onProviderModeChange("http"); onConsentChange(false) },
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    RadioButton(selected = providerMode == "http", onClick = null, enabled = !busy)
                    BasicText(text = "Через API", style = TextStyle(fontSize = 13.sp, color = AiOnSurface))
                }
            }
            if (providerMode == "local") {
                BasicText(
                    text = if (localModelReady) "GGUF-модель выбрана. Генерация может потребовать много памяти и времени."
                    else "Модель ещё не выбрана. Откройте Настройки → Локальная модель llama.cpp.",
                    style = TextStyle(fontSize = 12.sp, color = if (localModelReady) AiVariant else AiError)
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                BasicText(text = "Описание:", style = TextStyle(fontSize = 13.sp, color = AiVariant))
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Button(
                        onClick = { fileInputLauncher.launch(arrayOf("text/plain", "text/markdown", "application/json")) },
                        enabled = !busy
                    ) { Text("📎 Файл") }
                    Button(
                        onClick = {
                            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ru-RU")
                            putExtra(RecognizerIntent.EXTRA_PROMPT, "Продиктуйте сценарий автоматизации")
                        }
                        try {
                            voiceInputLauncher.launch(intent)
                            } catch (_: android.content.ActivityNotFoundException) {
                                Toast.makeText(context, "На устройстве нет доступного распознавания речи", Toast.LENGTH_LONG).show()
                            }
                        },
                        enabled = !busy
                    ) { Text("🎙 Диктовать") }
                }
            }
            BasicTextField(
                value = description,
                onValueChange = { updated ->
                    onDescriptionChange(updated)
                    onConsentChange(false)
                },
                modifier = Modifier.fillMaxWidth().height(120.dp)
                    .background(LocalHubColors.current.surfaceVariant, RoundedCornerShape(8.dp))
                    .padding(10.dp),
                textStyle = TextStyle(fontSize = 14.sp, color = AiOnSurface),
                enabled = !busy
            )
            Spacer(modifier = Modifier.height(8.dp))
            if (providerMode == "http") {
                BasicText(text = "Endpoint провайдера (OpenAI-совместимый):", style = TextStyle(fontSize = 12.sp, color = AiVariant))
                BasicTextField(value = endpoint, onValueChange = { updated -> onEndpointChange(updated); onConsentChange(false) }, modifier = Modifier.fillMaxWidth().background(LocalHubColors.current.surfaceVariant, RoundedCornerShape(8.dp)).padding(10.dp), textStyle = TextStyle(fontSize = 14.sp, color = AiOnSurface), singleLine = true, enabled = !busy)
                BasicText(text = "Модель:", style = TextStyle(fontSize = 12.sp, color = AiVariant))
                BasicTextField(value = model, onValueChange = { updated -> onModelChange(updated); onConsentChange(false) }, modifier = Modifier.fillMaxWidth().background(LocalHubColors.current.surfaceVariant, RoundedCornerShape(8.dp)).padding(10.dp), textStyle = TextStyle(fontSize = 14.sp, color = AiOnSurface), singleLine = true, enabled = !busy)
                BasicText(text = "Имя секрета с API-ключом (экран «Секреты»):", style = TextStyle(fontSize = 12.sp, color = AiVariant))
                BasicTextField(value = secretName, onValueChange = { updated -> onSecretNameChange(updated); onConsentChange(false) }, modifier = Modifier.fillMaxWidth().background(LocalHubColors.current.surfaceVariant, RoundedCornerShape(8.dp)).padding(10.dp), textStyle = TextStyle(fontSize = 14.sp, color = AiOnSurface), singleLine = true, enabled = !busy)
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth().clickable(enabled = !busy) { onConsentChange(!consent) },
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Checkbox(checked = consent, onCheckedChange = null, enabled = !busy)
                    BasicText(
                        text = "Разрешаю отправить это описание AI-провайдеру",
                        style = TextStyle(fontSize = 13.sp, color = AiOnSurface)
                    )
                }
            }
            error?.let {
                Spacer(modifier = Modifier.height(8.dp))
                BasicText(text = it, style = TextStyle(fontSize = 13.sp, color = AiError))
            }
            Spacer(modifier = Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.Center) {
                Button(
                    onClick = onGenerate,
                    enabled = !busy && description.isNotBlank() && (providerMode == "local" && localModelReady || providerMode == "http" && consent)
                ) { Text(text = if (busy) "Генерация..." else "Сгенерировать") }
                Spacer(modifier = Modifier.width(8.dp))
                Button(onClick = onCancel) { Text(text = "Отмена") }
            }
        }
    }
}

/**
 * Предпросмотр сгенерированного сценария: JSON можно отредактировать перед сохранением.
 */
@Composable
fun AiPreviewDialog(
    script: ScriptDefinition,
    jsonText: String,
    nameText: String,
    error: String?,
    onJsonChange: (String) -> Unit,
    onNameChange: (String) -> Unit,
    onSave: () -> Unit,
    onCancel: () -> Unit,
) {
    androidx.compose.ui.window.Dialog(onDismissRequest = onCancel) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 600.dp)
                .background(AiCardBg)
                .clip(RoundedCornerShape(16.dp))
                .padding(16.dp)
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            BasicText(text = "Предпросмотр сгенерированного сценария", style = TextStyle(fontSize = 18.sp, color = AiOnSurface))
            Spacer(modifier = Modifier.height(8.dp))
            BasicText(text = "Название:", style = TextStyle(fontSize = 13.sp, color = AiVariant))
            BasicTextField(value = nameText, onValueChange = onNameChange, modifier = Modifier.fillMaxWidth().background(LocalHubColors.current.surfaceVariant, RoundedCornerShape(8.dp)).padding(10.dp), textStyle = TextStyle(fontSize = 14.sp, color = AiOnSurface), singleLine = true)
            Spacer(modifier = Modifier.height(8.dp))
            BasicText(text = "JSON (можно редактировать перед сохранением):", style = TextStyle(fontSize = 13.sp, color = AiVariant))
            BasicTextField(value = jsonText, onValueChange = onJsonChange, modifier = Modifier.fillMaxWidth().height(220.dp).background(LocalHubColors.current.surfaceVariant, RoundedCornerShape(8.dp)).padding(10.dp), textStyle = TextStyle(fontSize = 12.sp, color = AiOnSurface))
            error?.let {
                Spacer(modifier = Modifier.height(8.dp))
                BasicText(text = it, style = TextStyle(fontSize = 13.sp, color = AiError))
            }
            Spacer(modifier = Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.Center) {
                Button(onClick = onSave) { Text(text = "Сохранить сценарий") }
                Spacer(modifier = Modifier.width(8.dp))
                Button(onClick = onCancel) { Text(text = "Отмена") }
            }
        }
    }
}


private fun readPromptAttachment(context: android.content.Context, uri: android.net.Uri): String {
    val input = context.contentResolver.openInputStream(uri)
        ?: throw IllegalArgumentException("файл недоступен")
    val result = StringBuilder()
    input.bufferedReader(Charsets.UTF_8).use { reader ->
        val buffer = CharArray(4096)
        while (result.length <= 100_000) {
            val remaining = 100_001 - result.length
            val count = reader.read(buffer, 0, minOf(buffer.size, remaining))
            if (count < 0) break
            result.append(buffer, 0, count)
        }
    }
    require(result.isNotBlank()) { "файл пуст" }
    require(result.length <= 100_000) { "максимальный размер текстового вложения — 100 000 символов" }
    return result.toString()
}
