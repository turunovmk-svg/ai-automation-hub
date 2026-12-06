package com.minis.aiautomationhub

import androidx.compose.runtime.saveable.rememberSaveable

import androidx.compose.runtime.setValue

import androidx.compose.material.icons.filled.*

import androidx.compose.ui.text.font.FontWeight

import androidx.compose.ui.graphics.vector.ImageVector

import androidx.compose.foundation.layout.*

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.content.Intent
import android.widget.Toast
import com.minis.aiautomationhub.integration.XOAuthClient
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import com.minis.aiautomationhub.ui.AIAutomationHubApp

class MainActivity : ComponentActivity() {

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { /* результат не требуется для работы: при отказе шаг уведомления вернёт понятную ошибку */ }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestNotificationPermissionIfNeeded()
        setContent {
            AIAutomationHubApp(activity = this)
        }
        handleXOAuthCallback(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleXOAuthCallback(intent)
    }

    private fun handleXOAuthCallback(intent: Intent?) {
        val callback = intent?.data ?: return
        if (callback.scheme != "aiautomationhub" || callback.host != "oauth" || callback.path != "/x") return
        intent.data = null
        Thread {
            val message = try {
                XOAuthClient(applicationContext).finish(callback)
            } catch (error: Exception) {
                "Подключение X не завершено: ${error.message ?: "неизвестная ошибка"}"
            }
            runOnUiThread {
                Toast.makeText(this, message, Toast.LENGTH_LONG).show()
            }
        }.start()
    }

    /**
     * На Android 13+ запрашивает POST_NOTIFICATIONS, чтобы шаги уведомлений
     * сценариев могли показывать системные уведомления.
     */
    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT < 33) return
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
            == PackageManager.PERMISSION_GRANTED
        ) return
        notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
    }
}
