package com.minis.aiautomationhub.script

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import android.app.NotificationChannel
import android.app.NotificationManager
import java.net.InetAddress

/**
 * Android-реализация [ScriptHost].
 *
 * - Уведомления: NotificationManager (канал "script_execution")
 * - launchApp: PackageManager launchIntentForPackage
 * - openUrl: Intent ACTION_VIEW с проверкой scheme (SSRF-guard через UrlGuard)
 * - executeHttp: [HttpEngine] — SSRF, DNS-проверка, re-check редиректов,
 *   таймауты, лимит ответа 2 MiB, маскирование URL в ошибках
 * - resolveSecret: [AppSecrets], backed by Android Keystore/AES-GCM after app initialization
 */
class AndroidScriptHost(private val context: Context) : ScriptHost {

    private val notificationManager =
        context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    private val httpEngine = HttpEngine()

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

    override fun postNotification(title: String, message: String): HostResult {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED
            ) {
                return HostResult(false, "POST_NOTIFICATIONS не выдано")
            }
        }
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle(title)
            .setContentText(message)
            .setStyle(NotificationCompat.BigTextStyle().bigText(message))
            .setAutoCancel(true)
            .build()
        notificationManager.notify(System.currentTimeMillis().toInt(), notification)
        return HostResult(true, "delivered")
    }

    override fun launchApp(packageName: String): HostResult {
        val intent = context.packageManager.getLaunchIntentForPackage(packageName)
            ?: return HostResult(false, "Приложение $packageName не установлено")
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return try {
            context.startActivity(intent)
            HostResult(true, "launched")
        } catch (e: Exception) {
            HostResult(false, "Не удалось запустить: ${e.message}")
        }
    }

    override fun openUrl(url: String): HostResult {
        // SSRF-guard: только http/https, без credentials (чистая проверка без сети)
        val syntax = UrlGuard.checkSyntax(url)
        if (!syntax.valid) {
            return HostResult(false, syntax.error ?: "Недопустимый URL")
        }
        val credentialError = UrlGuard.checkOpenUrlCredentialSafety(url)
        if (credentialError != null) {
            return HostResult(false, credentialError)
        }
        // ACTION_VIEW bypasses HttpEngine, so perform a DNS preflight here too.
        // Every returned address must be public; never open a hostname whose answer
        // includes a private/reserved destination. The external browser still owns
        // its own DNS lookup, so sensitive automation must use the pinned Browser Manager.
        val host = syntax.host ?: return HostResult(false, "URL must contain a host")
        val addresses = try {
            InetAddress.getAllByName(host).toList()
        } catch (_: Exception) {
            return HostResult(false, "Не удалось проверить DNS-адрес URL")
        }
        val addressError = UrlGuard.checkResolvedAddresses(host, addresses)
        if (addressError != null) {
            return HostResult(false, "Открытие URL заблокировано: адрес не является публичным")
        }
        return try {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
            HostResult(true, "opened")
        } catch (_: Exception) {
            // Intent/URI exceptions can echo the target URL; never return them to
            // workflow history, logs, or an AI agent.
            HostResult(false, "Не удалось открыть URL")
        }
    }

    override fun executeHttp(request: HttpRequestSpec): HttpResult =
        httpEngine.execute(request)

    override fun executeHttp(request: HttpRequestSpec, isCancelled: () -> Boolean): HttpResult =
        httpEngine.execute(request, isCancelled)

    override suspend fun publishXText(text: String): HostResult =
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            val message = com.minis.aiautomationhub.integration.XOAuthManager.publishText(context, text)
            HostResult(message.startsWith("Публикация создана в X"), message)
        }

    override suspend fun publishXText(text: String, isCancelled: () -> Boolean): HostResult =
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            if (isCancelled()) return@withContext HostResult(false, "X publication cancelled before sending")
            val message = com.minis.aiautomationhub.integration.XOAuthManager.publishText(context, text, isCancelled)
            HostResult(message.startsWith("Публикация создана в X"), message)
        }

    override suspend fun executeBrowser(request: BrowserActionRequest): BrowserActionResult =
        BrowserAutomationCoordinator.execute(request)

    override fun resolveSecret(name: String): String? = AppSecrets.get(name)

    override fun isSecretCorrupted(name: String): Boolean =
        AppSecrets.corruptedNames().contains(name)

    companion object {
        const val CHANNEL_ID = "script_execution"
    }
}