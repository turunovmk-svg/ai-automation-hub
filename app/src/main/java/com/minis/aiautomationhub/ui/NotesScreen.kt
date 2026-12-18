package com.minis.aiautomationhub.ui

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.LazyColumn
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
import androidx.core.app.NotificationManagerCompat
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.minis.aiautomationhub.script.NoteReminderWorker
import java.text.DateFormat
import java.util.Calendar
import java.util.concurrent.TimeUnit
import java.util.Date
import java.util.UUID

/**
 * Kept private and backward-compatible with previously persisted JSON notes:
 * Gson leaves the new nullable/primitive fields at null/false when loading old records.
 */
private data class HubNote(
    val id: String,
    val title: String,
    val body: String,
    val createdAt: Long,
    val reminderMinutes: Long?,
    val reminderAtMillis: Long? = null,
    val completed: Boolean = false
)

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

    fun save(notes: List<HubNote>): Boolean = try {
        prefs.edit().putString("notes", gson.toJson(notes)).commit()
    } catch (_: Exception) {
        false
    }
}

/** Local notes with relative or absolute reminders, completion state and overdue visibility. */
@Composable
fun NotesScreen(context: Context) {
    val appContext = context.applicationContext
    val store = remember { HubNotesStore(appContext) }
    var notes by remember { mutableStateOf(store.load()) }
    var title by remember { mutableStateOf("") }
    var body by remember { mutableStateOf("") }
    var minutesText by remember { mutableStateOf("") }
    var reminderAtMillis by remember { mutableStateOf<Long?>(null) }
    var editingNoteId by remember { mutableStateOf<String?>(null) }
    var message by remember { mutableStateOf<String?>(null) }

    fun clearEditor() {
        title = ""
        body = ""
        minutesText = ""
        reminderAtMillis = null
        editingNoteId = null
    }

    fun scheduleReminder(note: HubNote): Boolean {
        val dueAt = note.reminderAtMillis ?: return true
        return try {
            val delayMillis = (dueAt - System.currentTimeMillis()).coerceAtLeast(0L)
            val request = OneTimeWorkRequestBuilder<NoteReminderWorker>()
                .setInputData(
                    Data.Builder()
                        .putString(NoteReminderWorker.KEY_NOTE_ID, note.id)
                        .putString(NoteReminderWorker.KEY_TITLE, note.title)
                        .putString(NoteReminderWorker.KEY_BODY, note.body.ifBlank { "Время вернуться к заметке." })
                        .build()
                )
                .setInitialDelay(delayMillis, TimeUnit.MILLISECONDS)
                .build()
            WorkManager.getInstance(appContext).enqueueUniqueWork(
                NoteReminderWorker.uniqueWorkName(note.id),
                ExistingWorkPolicy.REPLACE,
                request
            )
            true
        } catch (_: Exception) {
            false
        }
    }

    fun cancelReminder(noteId: String): Boolean = try {
        WorkManager.getInstance(appContext).cancelUniqueWork(NoteReminderWorker.uniqueWorkName(noteId))
        true
    } catch (_: Exception) {
        false
    }

    fun chooseReminderDateTime() {
        val initial = Calendar.getInstance().apply {
            timeInMillis = reminderAtMillis ?: System.currentTimeMillis()
            if (reminderAtMillis == null) add(Calendar.MINUTE, 30)
        }
        DatePickerDialog(
            context,
            { _, year, month, day ->
                val date = Calendar.getInstance().apply {
                    timeInMillis = initial.timeInMillis
                    set(Calendar.YEAR, year)
                    set(Calendar.MONTH, month)
                    set(Calendar.DAY_OF_MONTH, day)
                }
                TimePickerDialog(
                    context,
                    { _, hour, minute ->
                        date.set(Calendar.HOUR_OF_DAY, hour)
                        date.set(Calendar.MINUTE, minute)
                        date.set(Calendar.SECOND, 0)
                        date.set(Calendar.MILLISECOND, 0)
                        reminderAtMillis = date.timeInMillis
                        minutesText = ""
                        message = "Выбрано время: ${DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(reminderAtMillis!!))}"
                    },
                    initial.get(Calendar.HOUR_OF_DAY),
                    initial.get(Calendar.MINUTE),
                    android.text.format.DateFormat.is24HourFormat(context)
                ).show()
            },
            initial.get(Calendar.YEAR),
            initial.get(Calendar.MONTH),
            initial.get(Calendar.DAY_OF_MONTH)
        ).show()
    }

    Column(Modifier.fillMaxSize()) {
        commonStatusBar()
        commonMarginalia("ЛИСТ 014 · ЗАМЕТКИ И ТАЙМЕР · HUB/07")
        commonMasthead(
            title = "Заметки и таймер",
            subtitle = "МЫСЛИ · ЗАДАЧИ · НАПОМИНАНИЯ ПО ВРЕМЕНИ"
        )
        Column(
            Modifier.fillMaxWidth()
                .padding(horizontal = HubSpacing.screenPadding)
                .weight(1f),
            verticalArrangement = Arrangement.spacedBy(HubSpacing.m)
        ) {

        if (!NotificationManagerCompat.from(appContext).areNotificationsEnabled()) {
            OutlinedButton(
                onClick = {
                    val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                        .putExtra(Settings.EXTRA_APP_PACKAGE, appContext.packageName)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    appContext.startActivity(intent)
                },
                modifier = Modifier.fillMaxWidth()
            ) { Text("Включить уведомления для таймера") }
        }

        OutlinedTextField(
            value = title,
            onValueChange = { title = it.take(121) },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Заголовок") },
            supportingText = { Text("${title.length}/120") },
            singleLine = true
        )
        OutlinedTextField(
            value = body,
            onValueChange = { body = it.take(12001) },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Текст заметки") },
            supportingText = { Text("${body.length}/12000") },
            minLines = 3
        )
        OutlinedTextField(
            value = minutesText,
            onValueChange = {
                minutesText = it.filter(Char::isDigit).take(7)
                if (minutesText.isNotBlank()) reminderAtMillis = null
            },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Напомнить через N минут (необязательно)") },
            singleLine = true
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
                onClick = { chooseReminderDateTime() },
                modifier = Modifier.weight(1f)
            ) { Text(if (reminderAtMillis == null) "Выбрать дату и время" else "Изменить дату/время") }
            if (reminderAtMillis != null) {
                OutlinedButton(onClick = { reminderAtMillis = null }) { Text("Сбросить") }
            }
        }
        reminderAtMillis?.let { dueAt ->
            Text(
                "Напоминание: ${DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(dueAt))}",
                style = hubTypography().monoSmall
            )
        }

        Button(
            onClick = {
                val cleanTitle = title.trim()
                val cleanBody = body.trim()
                val minutes = minutesText.toLongOrNull()
                val now = System.currentTimeMillis()
                when {
                    cleanTitle.isBlank() -> message = "Добавь заголовок заметки."
                    cleanTitle.length > 120 -> message = "Заголовок должен быть не длиннее 120 символов."
                    cleanBody.length > 12000 -> message = "Текст заметки слишком длинный (максимум 12 000 символов)."
                    minutesText.isNotBlank() && (minutes == null || minutes < 1L) -> message = "Укажи таймер в минутах: число от 1."
                    minutes != null && reminderAtMillis != null -> message = "Выбери только один вариант напоминания: таймер или дата/время."
                    reminderAtMillis != null && reminderAtMillis!! <= now -> message = "Время напоминания должно быть в будущем."
                    minutes != null && minutes > TimeUnit.DAYS.toMinutes(3650) -> message = "Таймер не может быть больше 10 лет."
                    else -> {
                        val editingId = editingNoteId
                        val previous = notes.firstOrNull { it.id == editingId }
                        val isAbsoluteReminder = reminderAtMillis != null
                        val dueAt = when {
                            isAbsoluteReminder -> reminderAtMillis
                            minutes != null -> now + TimeUnit.MINUTES.toMillis(minutes)
                            else -> null
                        }
                        val note = HubNote(
                            id = previous?.id ?: UUID.randomUUID().toString(),
                            title = cleanTitle,
                            body = cleanBody,
                            createdAt = previous?.createdAt ?: now,
                            reminderMinutes = minutes,
                            reminderAtMillis = dueAt,
                            completed = false
                        )
                        val updated = if (editingId == null) listOf(note) + notes else notes.map { if (it.id == editingId) note else it }
                        if (!store.save(updated)) {
                            message = "Не удалось сохранить заметку."
                        } else {
                            notes = updated
                            val reminderOk = if (dueAt == null) cancelReminder(note.id) else scheduleReminder(note)
                            clearEditor()
                            message = when {
                                !reminderOk && dueAt != null -> "Заметка сохранена, но напоминание не удалось поставить. Открой её и попробуй снова."
                                !reminderOk -> "Заметка сохранена, но отмену старого напоминания подтвердить не удалось."
                                editingId != null -> "Изменения сохранены."
                                dueAt == null -> "Заметка сохранена."
                                isAbsoluteReminder -> "Заметка сохранена; напоминание запланировано."
                                else -> "Заметка сохранена; напоминание через $minutes мин."
                            }
                        }
                    }
                }
            },
            modifier = Modifier.fillMaxWidth()
        ) { Text(if (editingNoteId == null) "Сохранить заметку" else "Сохранить изменения") }

        if (editingNoteId != null) {
            OutlinedButton(
                onClick = { clearEditor(); message = "Редактирование отменено." },
                modifier = Modifier.fillMaxWidth()
            ) { Text("Отменить редактирование") }
        }

        message?.let { Text(it) }
        Text("СОХРАНЁННЫЕ ЗАМЕТКИ · ${notes.size}", style = hubTypography().monoMedium)
        LazyColumn(
            Modifier.fillMaxWidth().weight(1f),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(notes, key = { it.id }) { note ->
                val overdue = !note.completed && note.reminderAtMillis?.let { it < System.currentTimeMillis() } == true
                Card(Modifier.fillMaxWidth()) {
                    Column(
                        Modifier.fillMaxWidth().padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(note.title, style = hubTypography().monoMedium)
                        Text(
                            when {
                                note.completed -> "ВЫПОЛНЕНО"
                                overdue -> "ПРОСРОЧЕНО"
                                note.reminderAtMillis != null -> "ЗАПЛАНИРОВАНО · ${DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(note.reminderAtMillis))}"
                                note.reminderMinutes != null -> "ТАЙМЕР · СТАРАЯ ЗАПИСЬ"
                                else -> "БЕЗ НАПОМИНАНИЯ"
                            },
                            style = hubTypography().monoSmall,
                            color = when {
                                note.completed -> hubColors().completedStatus
                                overdue -> hubColors().error
                                else -> hubColors().onSurfaceVariant
                            }
                        )
                        if (note.body.isNotBlank()) Text(note.body)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            OutlinedButton(
                                onClick = {
                                    val reopening = note.completed
                                    val legacyDueAt = if (
                                        reopening && note.reminderAtMillis == null && note.reminderMinutes != null
                                    ) {
                                        System.currentTimeMillis() + TimeUnit.MINUTES.toMillis(note.reminderMinutes)
                                    } else note.reminderAtMillis
                                    val updatedNote = note.copy(
                                        completed = !note.completed,
                                        reminderAtMillis = legacyDueAt
                                    )
                                    val updated = notes.map { if (it.id == note.id) updatedNote else it }
                                    if (store.save(updated)) {
                                        notes = updated
                                        val reminderOk = if (updatedNote.completed) cancelReminder(note.id)
                                            else if (updatedNote.reminderAtMillis != null && updatedNote.reminderAtMillis > System.currentTimeMillis()) scheduleReminder(updatedNote)
                                            else true
                                        message = when {
                                            !reminderOk -> "Статус сохранён, но напоминание не удалось обновить."
                                            updatedNote.completed -> "Заметка отмечена выполненной."
                                            else -> "Заметка возвращена в активные."
                                        }
                                    } else message = "Не удалось обновить статус заметки."
                                },
                                modifier = Modifier.weight(1f)
                            ) { Text(if (note.completed) "Вернуть" else "Готово") }
                            OutlinedButton(
                                onClick = {
                                    title = note.title
                                    body = note.body
                                    minutesText = note.reminderMinutes?.toString() ?: ""
                                    reminderAtMillis = if (note.reminderMinutes == null) note.reminderAtMillis else null
                                    editingNoteId = note.id
                                    message = "Редактирование заметки."
                                },
                                modifier = Modifier.weight(1f)
                            ) { Text("Правка") }
                            OutlinedButton(
                                onClick = {
                                    val updated = notes.filterNot { it.id == note.id }
                                    if (store.save(updated)) {
                                        val cancellationFailed = !cancelReminder(note.id)
                                        notes = updated
                                        if (editingNoteId == note.id) clearEditor()
                                        message = if (cancellationFailed) {
                                            "Заметка удалена, но отмену напоминания подтвердить не удалось; уведомление ещё может прийти."
                                        } else "Заметка удалена."
                                    } else message = "Не удалось удалить заметку."
                                },
                                modifier = Modifier.weight(1f)
                            ) { Text("Удалить") }
                        }
                    }
                }
            }
        }
        }
    }
}
