package com.minis.aiautomationhub.ui

import androidx.compose.runtime.saveable.rememberSaveable

import androidx.compose.runtime.setValue

import androidx.compose.material.icons.filled.*

import androidx.compose.ui.text.font.FontWeight

import androidx.compose.ui.graphics.vector.ImageVector

import androidx.compose.foundation.layout.*

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.Button
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.minis.aiautomationhub.script.EventTriggerType
import com.minis.aiautomationhub.script.ScriptDefinition

private val DialogCardBackground: Color @Composable get() = LocalHubColors.current.card
private val DialogOnSurface: Color @Composable get() = LocalHubColors.current.onSurface
private val DialogOnSurfaceVariant: Color @Composable get() = LocalHubColors.current.onSurfaceVariant
private val DialogErrorColor: Color @Composable get() = LocalHubColors.current.error

/**
 * Экран управления секретами (API-ключи, токены).
 * Значения секретов не отображаются и не логируются — видны только имена.
 */
@Composable
fun SecretsScreen(
    secretNames: List<String>,
    onAdd: () -> Unit,
    onDelete: (String) -> Unit,
    onBack: () -> Unit,
) {
    Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
        BasicText(text = "Секреты (API-ключи, токены)", style = TextStyle(fontSize = 24.sp, color = DialogOnSurface))
        Spacer(modifier = Modifier.height(8.dp))
        BasicText(
            text = "Хранятся в зашифрованном виде (Android Keystore). Значения не отображаются. " +
                "В сценариях используйте подстановку {{secret:имя}} — например в URL или заголовках HTTP-шага.",
            style = TextStyle(fontSize = 13.sp, color = DialogOnSurfaceVariant)
        )
        Spacer(modifier = Modifier.height(16.dp))
        if (secretNames.isEmpty()) {
            BasicText(text = "Секретов пока нет.", style = TextStyle(fontSize = 16.sp, color = DialogOnSurfaceVariant))
        } else {
            LazyColumn(modifier = Modifier.fillMaxWidth().weight(1f)) {
                items(secretNames) { name ->
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        BasicText(
                            text = name,
                            style = TextStyle(fontSize = 16.sp, color = DialogOnSurface),
                            modifier = Modifier.weight(1f)
                        )
                        Button(onClick = { onDelete(name) }) { Text(text = "Удалить") }
                    }
                }
            }
        }
        Spacer(modifier = Modifier.height(16.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
            Button(onClick = onAdd) { Text(text = "Добавить секрет") }
            Spacer(modifier = Modifier.width(8.dp))
            Button(onClick = onBack) { Text(text = "Назад") }
        }
    }
}

/** Диалог добавления секрета. Значение вводится пользователем и не отображается в списке. */
@Composable
fun SecretAddDialog(
    name: String,
    value: String,
    error: String?,
    onNameChange: (String) -> Unit,
    onValueChange: (String) -> Unit,
    onSave: () -> Unit,
    onCancel: () -> Unit,
) {
    androidx.compose.ui.window.Dialog(onDismissRequest = onCancel) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 560.dp)
                .background(DialogCardBackground)
                .clip(RoundedCornerShape(16.dp))
                .padding(16.dp)
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            BasicText(text = "Новый секрет", style = TextStyle(fontSize = 18.sp, color = DialogOnSurface, fontWeight = FontWeight.SemiBold))
            Spacer(modifier = Modifier.height(12.dp))
            BasicText(text = "Имя секрета", style = TextStyle(fontSize = 12.sp, color = DialogOnSurfaceVariant))
            BasicTextField(
                value = name,
                onValueChange = onNameChange,
                modifier = Modifier.fillMaxWidth()
                    .background(LocalHubColors.current.surfaceVariant, RoundedCornerShape(8.dp))
                    .padding(10.dp),
                textStyle = TextStyle(fontSize = 14.sp, color = DialogOnSurface),
                singleLine = true
            )
            Spacer(modifier = Modifier.height(8.dp))
            BasicText(text = "Значение секрета", style = TextStyle(fontSize = 12.sp, color = DialogOnSurfaceVariant))
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                modifier = Modifier.fillMaxWidth()
                    .background(LocalHubColors.current.surfaceVariant, RoundedCornerShape(8.dp))
                    .padding(10.dp),
                textStyle = TextStyle(fontSize = 14.sp, color = DialogOnSurface),
                singleLine = true,
                visualTransformation = PasswordVisualTransformation()
            )
            error?.let {
                Spacer(modifier = Modifier.height(8.dp))
                BasicText(text = it, style = TextStyle(fontSize = 13.sp, color = DialogErrorColor))
            }
            Spacer(modifier = Modifier.height(16.dp))
            Row(horizontalArrangement = Arrangement.Center) {
                Button(onClick = onSave) { Text(text = "Сохранить") }
                Spacer(modifier = Modifier.width(8.dp))
                Button(onClick = onCancel) { Text(text = "Отмена") }
            }
        }
    }
}

/** Диалог подтверждения удаления секрета. */
@Composable
fun DeleteSecretDialog(name: String, onConfirm: () -> Unit, onCancel: () -> Unit) {
    androidx.compose.ui.window.Dialog(onDismissRequest = onCancel) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 560.dp)
                .background(DialogCardBackground)
                .clip(RoundedCornerShape(16.dp))
                .padding(16.dp)
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            BasicText(text = "Удалить секрет \"$name\"?", style = TextStyle(fontSize = 18.sp, color = DialogOnSurface))
            Spacer(modifier = Modifier.height(16.dp))
            Row(horizontalArrangement = Arrangement.Center) {
                Button(onClick = onConfirm) { Text(text = "Удалить") }
                Spacer(modifier = Modifier.width(8.dp))
                Button(onClick = onCancel) { Text(text = "Отмена") }
            }
        }
    }
}

/** Диалог переименования сценария (id и содержимое сохраняются). */
@Composable
fun RenameScriptDialog(
    script: ScriptDefinition,
    newName: String,
    onNameChange: (String) -> Unit,
    onSave: () -> Unit,
    onCancel: () -> Unit,
) {
    androidx.compose.ui.window.Dialog(onDismissRequest = onCancel) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 560.dp)
                .background(DialogCardBackground)
                .clip(RoundedCornerShape(16.dp))
                .padding(16.dp)
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            BasicText(text = "Переименовать сценарий", style = TextStyle(fontSize = 18.sp, color = DialogOnSurface))
            Spacer(modifier = Modifier.height(4.dp))
            BasicText(text = "ID: ${script.id}", style = TextStyle(fontSize = 13.sp, color = DialogOnSurfaceVariant))
            Spacer(modifier = Modifier.height(8.dp))
            BasicText(text = "Новое название", style = TextStyle(fontSize = 12.sp, color = DialogOnSurfaceVariant))
            BasicTextField(
                value = newName,
                onValueChange = onNameChange,
                modifier = Modifier.fillMaxWidth()
                    .background(LocalHubColors.current.surfaceVariant, RoundedCornerShape(8.dp))
                    .padding(10.dp),
                textStyle = TextStyle(fontSize = 14.sp, color = DialogOnSurface),
                singleLine = true
            )
            Spacer(modifier = Modifier.height(16.dp))
            Row(horizontalArrangement = Arrangement.Center) {
                Button(onClick = onSave) { Text(text = "Сохранить") }
                Spacer(modifier = Modifier.width(8.dp))
                Button(onClick = onCancel) { Text(text = "Отмена") }
            }
        }
    }
}

/** Диалог импорта сценариев из JSON (экспорт или одиночный сценарий). */
@Composable
fun ImportDialog(
    text: String,
    error: String?,
    onTextChange: (String) -> Unit,
    onImport: () -> Unit,
    onCancel: () -> Unit,
) {
    androidx.compose.ui.window.Dialog(onDismissRequest = onCancel) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 560.dp)
                .background(DialogCardBackground)
                .clip(RoundedCornerShape(16.dp))
                .padding(16.dp)
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            BasicText(text = "Импорт сценариев", style = TextStyle(fontSize = 18.sp, color = DialogOnSurface))
            Spacer(modifier = Modifier.height(8.dp))
            BasicText(
                text = "Вставьте JSON экспорта (массив scripts) или один сценарий:",
                style = TextStyle(fontSize = 13.sp, color = DialogOnSurfaceVariant)
            )
            Spacer(modifier = Modifier.height(8.dp))
            BasicTextField(
                value = text,
                onValueChange = onTextChange,
                modifier = Modifier.fillMaxWidth()
                    .height(200.dp)
                    .background(LocalHubColors.current.surfaceVariant, RoundedCornerShape(8.dp))
                    .padding(10.dp),
                textStyle = TextStyle(fontSize = 13.sp, color = DialogOnSurface)
            )
            error?.let {
                Spacer(modifier = Modifier.height(8.dp))
                BasicText(text = it, style = TextStyle(fontSize = 13.sp, color = DialogErrorColor))
            }
            Spacer(modifier = Modifier.height(16.dp))
            Row(horizontalArrangement = Arrangement.Center) {
                Button(onClick = onImport) { Text(text = "Импортировать") }
                Spacer(modifier = Modifier.width(8.dp))
                Button(onClick = onCancel) { Text(text = "Отмена") }
            }
        }
    }
}

/**
 * Диалог создания событийного триггера: сценарий + тип события + (для событий
 * пакетов) имя пакета. BOOT_COMPLETED восстанавливает триггеры после перезагрузки.
 */
@Composable
fun EventTriggerDialog(
    scripts: List<ScriptDefinition>,
    selectedScriptId: String?,
    onScriptChange: (String) -> Unit,
    selectedType: EventTriggerType,
    onTypeChange: (EventTriggerType) -> Unit,
    packageFilter: String,
    onPackageChange: (String) -> Unit,
    error: String?,
    onSave: () -> Unit,
    onCancel: () -> Unit,
) {
    androidx.compose.ui.window.Dialog(onDismissRequest = onCancel) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 560.dp)
                .background(DialogCardBackground)
                .clip(RoundedCornerShape(16.dp))
                .padding(16.dp)
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            BasicText(text = "Событийный триггер", style = TextStyle(fontSize = 18.sp, color = DialogOnSurface))
            Spacer(modifier = Modifier.height(8.dp))
            BasicText(text = "Сценарий:", style = TextStyle(fontSize = 13.sp, color = DialogOnSurfaceVariant))
            scripts.forEach { script ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    androidx.compose.material.RadioButton(
                        selected = script.id == selectedScriptId,
                        onClick = { onScriptChange(script.id) }
                    )
                    BasicText(text = script.name, style = TextStyle(fontSize = 14.sp, color = DialogOnSurface))
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
            BasicText(text = "Событие:", style = TextStyle(fontSize = 13.sp, color = DialogOnSurfaceVariant))
            EventTriggerType.values().forEach { type ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    androidx.compose.material.RadioButton(
                        selected = type == selectedType,
                        onClick = { onTypeChange(type) }
                    )
                    BasicText(text = type.label, style = TextStyle(fontSize = 14.sp, color = DialogOnSurface))
                }
            }
            if (selectedType != EventTriggerType.BOOT_COMPLETED) {
                Spacer(modifier = Modifier.height(8.dp))
                BasicText(text = "Имя пакета (например, com.example.app):", style = TextStyle(fontSize = 13.sp, color = DialogOnSurfaceVariant))
                BasicTextField(
                    value = packageFilter,
                    onValueChange = onPackageChange,
                    modifier = Modifier.fillMaxWidth()
                        .background(LocalHubColors.current.surfaceVariant, RoundedCornerShape(8.dp))
                        .padding(10.dp),
                    textStyle = TextStyle(fontSize = 14.sp, color = DialogOnSurface),
                    singleLine = true
                )
            }
            error?.let {
                Spacer(modifier = Modifier.height(8.dp))
                BasicText(text = it, style = TextStyle(fontSize = 13.sp, color = DialogErrorColor))
            }
            Spacer(modifier = Modifier.height(16.dp))
            Row(horizontalArrangement = Arrangement.Center) {
                Button(onClick = onSave) { Text(text = "Сохранить") }
                Spacer(modifier = Modifier.width(8.dp))
                Button(onClick = onCancel) { Text(text = "Отмена") }
            }
        }
    }
}
