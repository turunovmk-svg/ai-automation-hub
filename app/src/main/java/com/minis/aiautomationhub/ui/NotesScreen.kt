package com.minis.aiautomationhub.ui

import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.core.app.NotificationManagerCompat
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.minis.aiautomationhub.script.NoteReminderWorker
import java.util.UUID
import java.util.concurrent.TimeUnit

private data class HubNote(val id: String, val title: String, val body: String, val createdAt: Long, val reminderMinutes: Long?)

private class HubNotesStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("ai_automation_hub_notes", Context.MODE_PRIVATE)
    private val gson = Gson()
    fun load(): List<HubNote> {
        return try {
            val raw = prefs.getString("notes", null) ?: return emptyList()
            val type = object : TypeToken<List<HubNote>>() {}.type
            (gson.fromJson<List<HubNote>>(raw, type) ?: emptyList())
                .filter { it.id.isNotBlank() && it.title.isNotBlank() }
                .sortedByDescending { it.createdAt }
        } catch (_: Exception) {
            emptyList()
        }
    }
    fun save(notes: List<HubNote>): Boolean = try { prefs.edit().putString("notes", gson.toJson(notes)).commit() } catch (_: Exception) { false }
}

/** Local notes with optional relative-time reminders backed by persistent WorkManager work. */
@Composable
fun NotesScreen(context: Context) {
    val appContext = context.applicationContext
    val store = remember { HubNotesStore(appContext) }
    var notes by remember { mutableStateOf(store.load()) }
    var title by remember { mutableStateOf("") }
    var body by remember { mutableStateOf("") }
    var minutesText by remember { mutableStateOf("") }
    var editingNoteId by remember { mutableStateOf<String?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("ЗАМЕТКИ И ТАЙМЕР", style = hubTypography().monoMedium)
        Text("Сохраняй мысли и ставь напоминание через заданное число минут.")
        if (!NotificationManagerCompat.from(appContext).areNotificationsEnabled()) {
            OutlinedButton(onClick = {
                val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, appContext.packageName)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                appContext.startActivity(intent)
            }, modifier = Modifier.fillMaxWidth()) {
                Text("Включить уведомления для таймера")
            }
        }
        OutlinedTextField(value = title, onValueChange = { title = it }, modifier = Modifier.fillMaxWidth(), label = { Text("Заголовок") }, singleLine = true)
        OutlinedTextField(value = body, onValueChange = { body = it }, modifier = Modifier.fillMaxWidth(), label = { Text("Текст заметки") }, minLines = 3)
        OutlinedTextField(value = minutesText, onValueChange = { minutesText = it.filter(Char::isDigit).take(7) }, modifier = Modifier.fillMaxWidth(), label = { Text("Напомнить через N минут (необязательно)") }, singleLine = true)
        Button(onClick = {
            val cleanTitle = title.trim()
            val cleanBody = body.trim()
            val minutes = minutesText.toLongOrNull()
            when {
                cleanTitle.isBlank() -> message = "Добавь заголовок заметки."
                cleanTitle.length > 120 -> message = "Заголовок должен быть не длиннее 120 символов."
                cleanBody.length > 12000 -> message = "Текст заметки слишком длинный (максимум 12 000 символов)."
                minutesText.isNotBlank() && (minutes == null || minutes < 1L) -> message = "Укажи таймер в минутах: число от 1."
                else -> {
                    val editingId = editingNoteId
                    val previous = notes.firstOrNull { it.id == editingId }
                    val note = HubNote(
                        id = previous?.id ?: UUID.randomUUID().toString(),
                        title = cleanTitle,
                        body = cleanBody,
                        createdAt = previous?.createdAt ?: System.currentTimeMillis(),
                        reminderMinutes = minutes
                    )
                    val updated = if (editingId == null) listOf(note) + notes else notes.map { if (it.id == editingId) note else it }
                    if (!store.save(updated)) message = "Не удалось сохранить заметку." else {
                        notes = updated
                        val workManager = WorkManager.getInstance(appContext)
                        var reminderOperationFailed = false
                        if (minutes == null) {
                            reminderOperationFailed = runCatching {
                                workManager.cancelUniqueWork(NoteReminderWorker.uniqueWorkName(note.id))
                            }.isFailure
                        } else {
                            reminderOperationFailed = runCatching {
                                val request = OneTimeWorkRequestBuilder<NoteReminderWorker>()
                                    .setInputData(Data.Builder().putString(NoteReminderWorker.KEY_NOTE_ID, note.id).putString(NoteReminderWorker.KEY_TITLE, note.title).putString(NoteReminderWorker.KEY_BODY, note.body.ifBlank { "Время вернуться к заметке." }).build())
                                    .setInitialDelay(minutes, TimeUnit.MINUTES).build()
                                workManager.enqueueUniqueWork(NoteReminderWorker.uniqueWorkName(note.id), ExistingWorkPolicy.REPLACE, request)
                            }.isFailure
                        }
                        title = ""; body = ""; minutesText = ""; editingNoteId = null
                        message = when {
                            reminderOperationFailed && minutes != null -> "Заметка сохранена, но таймер не удалось поставить. Измени заметку и попробуй снова."
                            reminderOperationFailed -> "Заметка сохранена, но отмену старого таймера подтвердить не удалось."
                            editingId != null -> "Изменения сохранены."
                            minutes == null -> "Заметка сохранена."
                            else -> "Заметка сохранена; напоминание через $minutes мин."
                        }
                    }
                }
            }
        }, modifier = Modifier.fillMaxWidth()) { Text(if (editingNoteId == null) "Сохранить заметку" else "Сохранить изменения") }
        if (editingNoteId != null) {
            OutlinedButton(onClick = {
                editingNoteId = null; title = ""; body = ""; minutesText = ""; message = "Редактирование отменено."
            }, modifier = Modifier.fillMaxWidth()) { Text("Отменить редактирование") }
        }
        message?.let { Text(it) }
        Text("СОХРАНЁННЫЕ ЗАМЕТКИ · ${notes.size}", style = hubTypography().monoMedium)
        LazyColumn(Modifier.fillMaxWidth().weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(notes, key = { it.id }) { note ->
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(note.title, style = hubTypography().monoMedium)
                        if (note.body.isNotBlank()) Text(note.body)
                        note.reminderMinutes?.let { Text("Таймер: $it мин. от последнего сохранения", style = hubTypography().monoSmall) }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = {
                                title = note.title; body = note.body; minutesText = note.reminderMinutes?.toString() ?: ""; editingNoteId = note.id; message = "Редактирование заметки."
                            }) { Text("Изменить") }
                            OutlinedButton(onClick = {
                                val updated = notes.filterNot { it.id == note.id }
                                if (store.save(updated)) {
                                    val cancellationFailed = runCatching {
                                        WorkManager.getInstance(appContext).cancelUniqueWork(NoteReminderWorker.uniqueWorkName(note.id))
                                    }.isFailure
                                    notes = updated
                                    if (editingNoteId == note.id) {
                                        editingNoteId = null
                                        title = ""
                                        body = ""
                                        minutesText = ""
                                    }
                                    message = if (cancellationFailed) {
                                        "Заметка удалена, но отмену таймера подтвердить не удалось; уведомление ещё может прийти."
                                    } else "Заметка удалена."
                                } else message = "Не удалось удалить заметку."
                            }) { Text("Удалить") }
                        }
                    }
                }
            }
        }
    }
}
