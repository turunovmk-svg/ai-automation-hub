@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.material3.windowsizeclass.ExperimentalMaterial3WindowSizeClassApi::class)
package com.minis.aiautomationhub



import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import android.widget.Toast
import com.minis.aiautomationhub.integration.XOAuthManager
import com.minis.aiautomationhub.integration.TikTokOAuthManager
import com.minis.aiautomationhub.script.AppSecrets
import com.minis.aiautomationhub.ui.AppNavigator

class MainActivity : ComponentActivity() {

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { /* результат не требуется для работы: при отказе шаг уведомления вернёт понятную ошибку */ }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        runCatching {
            val recovery = com.minis.aiautomationhub.persistent.PersistentTaskRecoveryBootstrap
                .reconcile(applicationContext)
            if (recovery.any { it is com.minis.aiautomationhub.persistent.PersistentCommandResult.Rejected }) {
                android.util.Log.w("PersistentTaskRecovery", "Some task states could not be reconciled")
            }
        }.onFailure {
            android.util.Log.w("PersistentTaskRecovery", "Persistent task recovery check failed")
        }
        requestNotificationPermissionIfNeeded()
        // Постоянное Keystore-хранилище секретов (in-memory до инициализации)
        AppSecrets.init(com.minis.aiautomationhub.android.AndroidSecretStore(this))

        handleRouteIntent(intent)
        handleOAuthIntent(intent)

        setContent {
            AppNavigator(this)
        }
    }

    /**
     * PC-17: обработать маршрут из уведомления подтверждения.
     * Вызывается из [onCreate] и из [onNewIntent] (когда Activity уже жива):
     * уведомление использует FLAG_ACTIVITY_CLEAR_TOP, поэтому без onNewIntent
     * повторный тап терял бы extra-маршрут.
     */
    private fun handleRouteIntent(intent: android.content.Intent?) {
        intent?.getStringExtra("route")?.let { route ->
            getSharedPreferences("ai_automation_hub_app", Context.MODE_PRIVATE)
                .edit().putString("start_route", route).apply()
        }
    }

    /** PC-17: повторный Intent при живой Activity. */
    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleRouteIntent(intent)
        handleOAuthIntent(intent)
    }

    @Deprecated("TikTok OpenSDK 2.2.0 currently returns native authorization through startActivityForResult.")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: android.content.Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != 0) return
        lifecycleScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching { TikTokOAuthManager.completeSdkResult(this@MainActivity, data) }
                    .getOrElse { "Не удалось завершить вход TikTok. Проверьте разрешения и настройки backend." }
            }
            if (result != null) Toast.makeText(this@MainActivity, result, Toast.LENGTH_LONG).show()
        }
    }

    private fun handleOAuthIntent(intent: android.content.Intent?) {
        val callback = intent?.data ?: return
        if (callback.scheme != "aiautomationhub" || callback.host != "oauth" ||
            callback.path !in setOf("/x", "/tiktok")) return
        if (callback.toString().length > 8192) {
            intent.data = null
            return
        }
        // Consume the deep link immediately so Activity recreation cannot replay a code.
        intent.data = null
        lifecycleScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    when (callback.path) {
                        "/x" -> XOAuthManager.completeCallback(this@MainActivity, callback)
                        "/tiktok" -> TikTokOAuthManager.completeCallback(this@MainActivity, callback)
                        else -> "Callback авторизации отклонён."
                    }
                }.getOrElse {
                    "Не удалось завершить OAuth-вход. Проверьте настройки провайдера и backend."
                }
            }
            Toast.makeText(this@MainActivity, result, Toast.LENGTH_LONG).show()
        }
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
