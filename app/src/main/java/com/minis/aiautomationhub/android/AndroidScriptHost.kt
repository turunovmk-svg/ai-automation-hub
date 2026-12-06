package com.minis.aiautomationhub.android

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import com.minis.aiautomationhub.script.HttpEngine
import com.minis.aiautomationhub.script.HttpRequestSpec
import com.minis.aiautomationhub.script.HttpResult
import com.minis.aiautomationhub.script.HostResult
import com.minis.aiautomationhub.script.ScriptHost
import com.minis.aiautomationhub.script.SecretStore
import java.util.concurrent.atomic.AtomicInteger

/**
 * Android-реализация [ScriptHost]: реальные системные уведомления,
 * запуск приложений и HTTP-запросы с защитой от SSRF.
 *
 * Все сетевые запросы проходят через [UrlGuard] — блокируются
 * приватные, loopback, link-local и зарезервированные адреса,
 * credentials в URL и схемы кроме http/https.
 */
class AndroidScriptHost(
    private val context: Context,
    private val secrets: SecretStore
) : ScriptHost {

    companion object {
        const val NOTIFICATION_CHANNEL_ID = "script_execution"
        const val MAX_RESPONSE_BYTES = 2 * 1024 * 1024 // 2 MiB
        const val MAX_REDIRECTS = 3
    }

    private val notificationId = AtomicInteger(1000)

    override fun postNotification(title: String, message: String): HostResult {
        val settings = context.getSharedPreferences("ai_automation_hub_settings", Context.MODE_PRIVATE)
        if (!settings.getBoolean("notifications_enabled", true)) {
            return HostResult(true, "Notification skipped: notifications are disabled in Settings")
        }
        return try {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val channel = NotificationChannel(
                    NOTIFICATION_CHANNEL_ID,
                    "Script execution",
                    NotificationManager.IMPORTANCE_DEFAULT
                )
                nm.createNotificationChannel(channel)
            }
            if (Build.VERSION.SDK_INT >= 33) {
                val granted = context.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) ==
                    PackageManager.PERMISSION_GRANTED
                if (!granted) {
                    return HostResult(false, "POST_NOTIFICATIONS permission not granted")
                }
            }
            val notification = NotificationCompat.Builder(context, NOTIFICATION_CHANNEL_ID)
                .setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentTitle(title)
                .setContentText(message)
                .setStyle(NotificationCompat.BigTextStyle().bigText(message))
                .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                .setAutoCancel(true)
                .build()
            nm.notify(notificationId.incrementAndGet(), notification)
            HostResult(true, "Notification posted")
        } catch (e: Exception) {
            HostResult(false, "Notification failed: ${e.message}")
        }
    }

    override fun launchApp(packageName: String): HostResult {
        return try {
            val intent = context.packageManager.getLaunchIntentForPackage(packageName)
                ?: return HostResult(false, "App not installed or has no launcher activity: $packageName")
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
            HostResult(true, "Launched $packageName")
        } catch (e: Exception) {
            HostResult(false, "Launch failed: ${e.message}")
        }
    }

    override fun openUrl(url: String): HostResult {
        return try {
            val intent = Intent(Intent.ACTION_VIEW, android.net.Uri.parse(url))
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
            HostResult(true, "Opened URL in browser")
        } catch (e: Exception) {
            HostResult(false, "Open URL failed: ${e.message}")
        }
    }

    override fun resolveSecret(name: String): String? = secrets.get(name)

    /**
     * HTTP выполняется через [HttpEngine] с дефолтной SSRF-проверкой
     * (блокировка приватных адресов после DNS и после каждого редиректа,
     * лимит размера ответа, таймауты, маскирование URL в ошибках).
     */
    private val httpEngine = HttpEngine()

    override fun executeHttp(request: HttpRequestSpec): HttpResult {
        return httpEngine.execute(request)
    }
}
