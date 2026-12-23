package com.minis.aiautomationhub.ui

import android.Manifest
import android.content.ComponentName
import android.content.Intent
import android.content.Context
import android.widget.Toast
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.webkit.WebViewFeature
import com.minis.aiautomationhub.android.AutomationAccessibilityService
import com.minis.aiautomationhub.backend.BackendClient
import com.minis.aiautomationhub.script.AppSecrets
import com.minis.aiautomationhub.script.ScriptRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private data class DiagnosticItem(
    val title: String,
    val status: String,
    val detail: String,
    val healthy: Boolean?
)

@Composable
fun DiagnosticsScreen(
    context: Context,
    onOpenSettings: () -> Unit = {},
    onOpenAi: () -> Unit = {}
) {
    val colors = hubColors()
    val typography = hubTypography()
    val scope = rememberCoroutineScope()
    var items by remember { mutableStateOf<List<DiagnosticItem>>(emptyList()) }
    var busy by remember { mutableStateOf(false) }
    var lastRun by remember { mutableStateOf<String?>(null) }

    fun runDiagnostics() {
        if (busy) return
        scope.launch {
            busy = true
            try {
            val result = withContext(Dispatchers.IO) {
                val repository = ScriptRepository.getInstance(context)
                val backend = BackendClient.getInstance(context)
                val aiPrefs = context.getSharedPreferences("ai_automation_hub_ai", Context.MODE_PRIVATE)
                val aiSecretName = (aiPrefs.getString("secret_name", "AI_API_KEY") ?: "AI_API_KEY").trim()
                val aiEndpoint = runCatching {
                    java.net.URI(aiPrefs.getString("base_url", "").orEmpty().trim())
                }.getOrNull()
                val aiConfigured = aiEndpoint?.scheme.equals("https", ignoreCase = true) &&
                    !aiEndpoint?.host.isNullOrBlank() &&
                    aiPrefs.getString("model", "").orEmpty().isNotBlank() &&
                    aiSecretName.isNotBlank() && AppSecrets.has(aiSecretName)
                val enabledServices = runCatching {
                    Settings.Secure.getString(
                        context.contentResolver,
                        Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
                    ).orEmpty().split(':').mapNotNull { ComponentName.unflattenFromString(it) }
                }.getOrDefault(emptyList())
                val accessibilityClassName = AutomationAccessibilityService::class.java.name.substringAfterLast('.')
                val accessibilityEnabled = enabledServices.any {
                    it.packageName == context.packageName &&
                        it.className.substringAfterLast('.') == accessibilityClassName
                }
                val notificationsEnabled = Build.VERSION.SDK_INT < 33 ||
                    ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
                    PackageManager.PERMISSION_GRANTED
                val proxySupported = runCatching {
                    WebViewFeature.isFeatureSupported(WebViewFeature.PROXY_OVERRIDE)
                }.getOrDefault(false)
                val backendConfigured = backend.isConfigured()
                val backendHealth = if (backendConfigured) runCatching { backend.checkHealth() }.getOrNull() else null
                val scripts = runCatching { repository.getScripts() }.getOrDefault(emptyList())
                val scriptsCount = scripts.size
                val invalidScriptsCount = scripts.count { script ->
                    runCatching {
                        com.minis.aiautomationhub.script.ScriptGraphValidator.validate(script)
                            .any { it.severity == com.minis.aiautomationhub.script.Severity.ERROR }
                    }.getOrDefault(true)
                }
                val corruptedSecrets = runCatching { AppSecrets.corruptedNames().size }.getOrDefault(-1)
                listOf(
                    DiagnosticItem(
                        "Устройство",
                        "Android ${Build.VERSION.RELEASE} · API ${Build.VERSION.SDK_INT}",
                        "Проверка выполнена локально на этом устройстве.",
                        true
                    ),
                    DiagnosticItem(
                        "Сценарии",
                        "$scriptsCount сохранено · ошибок: $invalidScriptsCount",
                        if (invalidScriptsCount == 0) {
                            "Все сценарии прошли структурную проверку; содержимое диагностикой не отправлялось."
                        } else {
                            "$invalidScriptsCount сценариев имеют ошибки структуры. Откройте редактор и исправьте предупреждения перед запуском."
                        },
                        invalidScriptsCount == 0
                    ),
                    DiagnosticItem(
                        "Хранилище секретов",
                        if (corruptedSecrets == 0) "Проверка пройдена" else if (corruptedSecrets < 0) "Не удалось проверить" else "Есть повреждённые записи",
                        if (corruptedSecrets == 0) "Имена и значения секретов не выводятся." else if (corruptedSecrets < 0) "Повторите проверку после перезапуска приложения." else "Повреждённых записей: $corruptedSecrets. Откройте раздел «Секреты».",
                        corruptedSecrets == 0
                    ),
                    DiagnosticItem(
                        "Android Accessibility",
                        if (accessibilityEnabled) "Включён" else "Не включён",
                        "Нужен для действий по экрану в других Android-приложениях.",
                        accessibilityEnabled
                    ),
                    DiagnosticItem(
                        "Уведомления",
                        if (notificationsEnabled) "Разрешены" else "Нет разрешения",
                        if (notificationsEnabled) "Системные уведомления доступны для подтверждений." else "Разрешите уведомления в настройках Android, чтобы получать запросы подтверждения.",
                        notificationsEnabled
                    ),
                    DiagnosticItem(
                        "AI-провайдер",
                        if (aiConfigured) "Настроен" else "Не настроен",
                        if (aiConfigured) "Endpoint, модель и секрет заданы. Генерация использует настроенный HTTP API." else "AI-генерация необязательна: задайте endpoint, модель и ключ в разделе AI. Обычные сценарии работают без AI.",
                        if (aiConfigured) true else null
                    ),
                    val nativeRuntimeLibrary = runCatching {
                        java.io.File(context.applicationInfo.nativeLibraryDir, "libllama-diagnostic.so").isFile
                    }.getOrDefault(false)
                    DiagnosticItem(
                        "Локальный Llama runtime",
                        if (nativeRuntimeLibrary) "Библиотека найдена" else "Native runtime не собран",
                        if (nativeRuntimeLibrary) {
                            "Нативная библиотека обнаружена. Полная готовность инференса подтверждается только загрузкой GGUF-модели и успешным тестовым запуском."
                        } else {
                            "Экран диагностики встроен в :app, но для локальной генерации нужна опциональная сборка с LLAMA_CPP_DIR и совместимым llama.cpp. HTTP-модель не выдаётся за локальную."
                        },
                        nativeRuntimeLibrary
                    ),
                    DiagnosticItem(
                        "Защищённый Browser Manager",
                        if (proxySupported) "Proxy API доступен" else "Не поддерживается",
                        if (proxySupported) "Доступность API WebView проверена; реальное закрепление IP всё равно требует итогового runtime-теста." else "Навигация должна оставаться заблокированной, пока защищённый прокси недоступен.",
                        proxySupported
                    ),
                    DiagnosticItem(
                        "Backend account",
                        if (backend.isAuthenticated()) "Вход выполнен" else "Локальный режим",
                        if (backend.isAuthenticated()) "Сессия аккаунта сохранена на устройстве." else "Сценарии доступны локально; для облачной синхронизации войдите в аккаунт.",
                        null
                    ),
                    DiagnosticItem(
                        "Backend health",
                        when {
                            !backendConfigured -> "Не настроен"
                            backendHealth?.success == true -> "Готов"
                            else -> "Не отвечает или не готов"
                        },
                        when {
                            !backendConfigured -> "Задайте HTTPS URL совместимого backend в настройках интеграций."
                            backendHealth?.success == true -> "Backend подтвердил /health."
                            backendHealth == null -> "Проверка не удалась. Проверьте сеть и URL."
                            else -> "HTTP ${backendHealth.statusCode}: backend или миграции ещё не готовы."
                        },
                        if (backendHealth?.success == true) true else if (backendConfigured) false else null
                    )
                )
            }
            items = result
            lastRun = java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.getDefault()).format(java.util.Date())
            } catch (_: Exception) {
                items = listOf(
                    DiagnosticItem(
                        "Диагностика",
                        "Не завершена",
                        "Не удалось выполнить одну из проверок. Повторите попытку; содержимое сценариев и значения секретов не выводятся.",
                        false
                    )
                )
            } finally {
                busy = false
            }
        }
    }

    LaunchedEffect(Unit) { runDiagnostics() }

    Column(modifier = Modifier.fillMaxSize()) {
        commonSheet(scrollable = true) {
            commonMarginalia("LLAMA DIAGNOSTIC · HUB/07")
            commonMasthead(
                title = "Диагностика системы",
                subtitle = "ЛОКАЛЬНЫЕ ПРОВЕРКИ · БЕЗ ВЫГРУЗКИ СЕКРЕТОВ"
            )
            Text(
                "Единый диагностический центр AI Automation Hub. Проверки не публикуют сценарии, пароли или значения ключей.",
                style = typography.bodySmall,
                color = colors.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = HubSpacing.screenPadding, vertical = 8.dp)
            )
            Button(
                onClick = { runDiagnostics() },
                enabled = !busy,
                modifier = Modifier.fillMaxWidth().padding(horizontal = HubSpacing.screenPadding, vertical = 8.dp),
                colors = ButtonDefaults.buttonColors(containerColor = colors.plot, contentColor = colors.plotInverse),
                shape = HubShape.none
            ) {
                Text(if (busy) "ПРОВЕРКА…" else "ПОВТОРИТЬ ПРОВЕРКУ")
            }
            if (lastRun != null) {
                Text(
                    "Последняя проверка: $lastRun",
                    style = typography.monoSmall,
                    color = colors.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = HubSpacing.screenPadding, vertical = 4.dp)
                )
            }
            items.forEach { item ->
                Column(
                    modifier = Modifier.fillMaxWidth().padding(
                        horizontal = HubSpacing.screenPadding,
                        vertical = 10.dp
                    )
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(item.title, style = typography.titleMedium, color = colors.onSurface)
                        Text(
                            item.status,
                            style = typography.monoSmall,
                            color = when (item.healthy) {
                                true -> colors.plot
                                false -> colors.error
                                null -> colors.onSurfaceVariant
                            }
                        )
                    }
                    Text(
                        item.detail,
                        style = typography.bodySmall,
                        color = colors.onSurfaceVariant,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                }
                androidx.compose.material3.HorizontalDivider(
                    modifier = Modifier.padding(horizontal = HubSpacing.screenPadding),
                    color = colors.outlineVariant
                )
            }
            if (items.any { it.title == "Android Accessibility" && it.healthy == false }) {
                Button(
                    onClick = {
                        runCatching {
                            context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                        }
                    },
                    modifier = Modifier.fillMaxWidth().padding(horizontal = HubSpacing.screenPadding, vertical = 6.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = colors.surfaceElevated, contentColor = colors.onSurface),
                    shape = HubShape.none
                ) { Text("ОТКРЫТЬ НАСТРОЙКИ СПЕЦИАЛЬНЫХ ВОЗМОЖНОСТЕЙ") }
            }
            Row(
                modifier = Modifier.fillMaxWidth().padding(
                    horizontal = HubSpacing.screenPadding,
                    vertical = 14.dp
                ),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = onOpenAi,
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(containerColor = colors.surfaceElevated, contentColor = colors.onSurface),
                    shape = HubShape.none
                ) { Text("AI-ПРОВАЙДЕР") }
                Button(
                    onClick = onOpenSettings,
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(containerColor = colors.surfaceElevated, contentColor = colors.onSurface),
                    shape = HubShape.none
                ) { Text("НАСТРОЙКИ") }
            }
            Button(
                onClick = {
                    runCatching {
                        context.startActivity(Intent().setClassName(context.packageName, "com.minis.llama.diagnostic.LlamaDiagnosticActivity").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    }.onFailure {
                        Toast.makeText(context, "Не удалось открыть Llama Diagnostic: ${it.message}", Toast.LENGTH_LONG).show()
                    }
                },
                modifier = Modifier.fillMaxWidth().padding(horizontal = HubSpacing.screenPadding, vertical = 6.dp),
                colors = ButtonDefaults.buttonColors(containerColor = colors.plotContainer, contentColor = colors.onSurface),
                shape = HubShape.none
            ) { Text("ЛОКАЛЬНАЯ МОДЕЛЬ · LLAMA DIAGNOSTIC") }
        }
    }
}
