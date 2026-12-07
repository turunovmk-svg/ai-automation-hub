package com.minis.aiautomationhub.script

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.nio.charset.StandardCharsets

/**
 * Android-реализация [ScriptHost].
 *
 * - Уведомления через NotificationManager (канал "script_execution")
 * - HTTP через HttpURLConnection с проверкой схемы и таймаутами
 * - Время — System.currentTimeMillis
 *
 * Секреты не логируются: значения подставляются движком, но в лог
 * попадают только имена (см. [PlaceholderResolver]).
 */
class AndroidScriptHost(private val context: Context) : ScriptHost {

    private val notificationManager =
        context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    init {
        createNotificationChannel()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Выполнение сценариев",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "Уведомления от сценариев автоматизации"
            }
            notificationManager.createNotificationChannel(channel)
        }
    }

    override fun notify(title: String, text: String) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED
            ) {
                // Разрешение не выдано — уведомление не показываем (без ошибки исполнения)
                return
            }
        }
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setAutoCancel(true)
            .build()
        notificationManager.notify(System.currentTimeMillis().toInt(), notification)
    }

    override fun log(message: String) {
        // Лог исполнения собирается движком напрямую; дублирование не требуется
    }

    override suspend fun httpRequest(
        method: String,
        url: String,
        body: String?,
        headers: Map<String, String>
    ): HttpResult = withContext(Dispatchers.IO) {
        try {
            // Проверка схемы до открытия соединения
            if (!url.startsWith("http://") && !url.startsWith("https://")) {
                return@withContext HttpResult(
                    statusCode = -1,
                    body = null,
                    error = "Недопустимая схема URL: $url"
                )
            }
            val connection = URL(url).openConnection() as HttpURLConnection
            connection.requestMethod = method
            connection.connectTimeout = 10_000
            connection.readTimeout = 15_000
            connection.setRequestProperty("Content-Type", "application/json; charset=utf-8")
            connection.setRequestProperty("Accept", "application/json")
            headers.forEach { (key, value) -> connection.setRequestProperty(key, value) }

            body?.let {
                connection.doOutput = true
                OutputStreamWriter(connection.outputStream, StandardCharsets.UTF_8).use { writer ->
                    writer.write(it)
                }
            }

            val statusCode = connection.responseCode
            val responseBody = connection.inputStream.use { it.bufferedReader().readText() }
            connection.disconnect()
            HttpResult(statusCode = statusCode, body = responseBody)
        } catch (e: Exception) {
            HttpResult(statusCode = -1, body = null, error = e.message ?: e.javaClass.simpleName)
        }
    }

    override fun now(): Long = System.currentTimeMillis()

    companion object {
        const val CHANNEL_ID = "script_execution"
    }
}