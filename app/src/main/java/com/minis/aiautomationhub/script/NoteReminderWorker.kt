package com.minis.aiautomationhub.script

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.app.PendingIntent
import android.net.Uri
import com.minis.aiautomationhub.MainActivity
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.work.Worker
import androidx.work.WorkerParameters

class NoteReminderWorker(context: Context, params: WorkerParameters) : Worker(context, params) {
    override fun doWork(): Result {
        val noteId = inputData.getString(KEY_NOTE_ID) ?: return Result.failure()
        val title = inputData.getString(KEY_TITLE)?.takeIf { it.isNotBlank() } ?: "Напоминание"
        val body = inputData.getString(KEY_BODY)?.takeIf { it.isNotBlank() } ?: "Пора вернуться к заметке."
        return try {
            val manager = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) manager.createNotificationChannel(NotificationChannel(CHANNEL_ID, "Напоминания заметок", NotificationManager.IMPORTANCE_DEFAULT))
            val openNotes = Intent(applicationContext, MainActivity::class.java)
                .putExtra("route", "notes")
                .setData(Uri.parse("aiautomationhub://note-reminder/${Uri.encode(noteId)}"))
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            val pendingIntentFlags = PendingIntent.FLAG_UPDATE_CURRENT or
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) PendingIntent.FLAG_IMMUTABLE else 0
            val contentIntent = PendingIntent.getActivity(
                applicationContext,
                noteId.hashCode(),
                openNotes,
                pendingIntentFlags
            )
            val notification = NotificationCompat.Builder(applicationContext, CHANNEL_ID)
                .setSmallIcon(android.R.drawable.ic_dialog_info).setContentTitle(title).setContentText(body)
                .setStyle(NotificationCompat.BigTextStyle().bigText(body)).setAutoCancel(true)
                .setContentIntent(contentIntent)
                .setPriority(NotificationCompat.PRIORITY_DEFAULT).build()
            // Use the note ID as a notification tag: two different IDs may share hashCode().
            manager.notify(noteId, 0, notification)
            Result.success()
        } catch (_: SecurityException) { Result.failure() } catch (_: Exception) { Result.failure() }
    }
    companion object {
        const val KEY_NOTE_ID = "note_id"
        const val KEY_TITLE = "note_title"
        const val KEY_BODY = "note_body"
        private const val CHANNEL_ID = "hub_note_reminders"
        fun uniqueWorkName(noteId: String): String = "note-reminder-$noteId"
    }
}
