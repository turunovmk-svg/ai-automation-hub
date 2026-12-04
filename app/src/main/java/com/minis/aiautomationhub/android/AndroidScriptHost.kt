package com.minis.aiautomationhub.android

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import com.minis.aiautomationhub.script.HttpRequestSpec
import com.minis.aiautomationhub.script.HttpResult
import com.minis.aiautomationhub.script.HostResult
import com.minis.aiautomationhub.script.ScriptHost
import com.minis.aiautomationhub.script.SecretStore
import com.minis.aiautomationhub.script.UrlGuard
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.URI
import java.net.URL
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

    override fun resolveSecret(name: String): String? = secrets.get(name)

    override fun executeHttp(request: HttpRequestSpec): HttpResult {
        var currentUrl = appendQuery(request.url, request.query)
        var redirects = 0

        while (true) {
            val syntax = UrlGuard.checkSyntax(currentUrl)
            if (!syntax.valid) {
                return HttpResult(false, 0, "", syntax.error)
            }

            // DNS-резолвинг + проверка всех адресов на приватность (SSRF).
            val addresses = try {
                InetAddress.getAllByName(syntax.host)
            } catch (e: Exception) {
                return HttpResult(false, 0, "", "DNS resolution failed for ${syntax.host}: ${e.message}")
            }.toList()
            UrlGuard.checkResolvedAddresses(syntax.host!!, addresses)?.let { error ->
                return HttpResult(false, 0, "", error)
            }

            try {
                val connection = URL(currentUrl).openConnection() as HttpURLConnection
                connection.requestMethod = request.method
                connection.connectTimeout = request.timeoutMs.toInt()
                connection.readTimeout = request.timeoutMs.toInt()
                connection.instanceFollowRedirects = false
                request.headers.forEach { (key, value) ->
                    connection.setRequestProperty(key, value)
                }
                if (request.body != null) {
                    connection.doOutput = true
                    if (request.headers.keys.none { it.equals("Content-Type", ignoreCase = true) }) {
                        connection.setRequestProperty("Content-Type", "application/json; charset=utf-8")
                    }
                    connection.outputStream.use { it.write(request.body.toByteArray(Charsets.UTF_8)) }
                }

                val code = connection.responseCode
                val stream = if (code in 200..299) connection.inputStream else connection.errorStream
                val body = stream?.use { readLimited(it, MAX_RESPONSE_BYTES) } ?: ""
                connection.disconnect()

                if (code in 301..303 || code == 307 || code == 308) {
                    val location = connection.getHeaderField("Location")
                    if (location == null) {
                        return HttpResult(true, code, body)
                    }
                    if (++redirects > MAX_REDIRECTS) {
                        return HttpResult(false, code, body, "Too many redirects (max $MAX_REDIRECTS)")
                    }
                    // Каждый редирект проходит повторную SSRF-проверку на следующей итерации цикла.
                    currentUrl = URI(currentUrl).resolve(location).toString()
                    continue
                }

                return HttpResult(success = true, statusCode = code, body = body)
            } catch (e: Exception) {
                return HttpResult(false, 0, "", "Network error: ${e.message}")
            }
        }
    }

    private fun appendQuery(url: String, query: Map<String, String>): String {
        if (query.isEmpty()) return url
        val sb = StringBuilder(url)
        sb.append(if (url.contains('?')) '&' else '?')
        query.forEach { (k, v) ->
            sb.append(java.net.URLEncoder.encode(k, "UTF-8"))
            sb.append('=')
            sb.append(java.net.URLEncoder.encode(v, "UTF-8"))
            sb.append('&')
        }
        return sb.removeSuffix("&").toString()
    }

    private fun readLimited(stream: java.io.InputStream, maxBytes: Int): String {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        var total = 0
        while (true) {
            val read = stream.read(buffer)
            if (read == -1) break
            if (total + read > maxBytes) {
                out.write(buffer, 0, maxBytes - total)
                break
            }
            out.write(buffer, 0, read)
            total += read
        }
        return out.toString("UTF-8")
    }
}
