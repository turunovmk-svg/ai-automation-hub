package com.minis.aiautomationhub.ui

import androidx.compose.runtime.saveable.rememberSaveable

import androidx.compose.material.icons.filled.*

import androidx.compose.ui.text.font.FontWeight

import androidx.compose.ui.graphics.vector.ImageVector

import androidx.compose.foundation.layout.*

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/**
 * Корневой навигационный компонент приложения AI Automation Hub.
 *
 * Объединяет:
 * - HubTheme (светлая / тёмная / системная тема)
 * - BottomNavigationBar (переключение между основными разделами)
 * - Scaffold (основная структура экрана с contentArea)
 *
 * Экраны, уже реализованные (из кодовой базы до OVERHAUL-108):
 * - Сценарии — полный список, редактор, граф, расписания, секреты (ScriptListScreen)
 * - Настройки — полный экран настроек (SettingsScreen)
 * - Аккаунт — вход, синхронизация, статус (AccountScreen)
 *
 * Остальные разделы — на этапе реализации (реальные экраны с данными).
 */
@Composable
fun AIAutomationHubApp(activity: ComponentActivity) {
    val context: Context = activity.applicationContext
    val themeMode = rememberThemeMode()
    val settingsPrefs = remember(context) {
        context.getSharedPreferences("ai_automation_hub_settings", Context.MODE_PRIVATE)
    }
    LaunchedEffect(settingsPrefs) {
        if (settingsPrefs.contains("dark_theme")) {
            themeMode.value = if (settingsPrefs.getBoolean("dark_theme", false)) ThemeMode.Dark else ThemeMode.Light
        }
    }
    var selectedRoute by remember { mutableStateOf(HubScreenRoute.Home) }
    var createRequestId by remember { mutableStateOf(0) }
    var pendingScriptId by remember { mutableStateOf<String?>(null) }

    HubTheme(
        themeMode = themeMode,
    ) {
        val colors = hubColors()
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = colors.background,
            bottomBar = {
                BottomNavigationBar(
                    selectedRoute = selectedRoute,
                    onRouteSelected = {
                        if (it != HubScreenRoute.Scenarios) {
                            createRequestId = 0
                            pendingScriptId = null
                        }
                        selectedRoute = it
                    }
                )
            }
        ) { innerPadding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                when (selectedRoute) {
                    HubScreenRoute.Home -> HomeScreen(
                        context = context,
                        onCreateScript = {
                            pendingScriptId = null
                            createRequestId += 1
                            selectedRoute = HubScreenRoute.Scenarios
                        },
                        onScriptClick = { script ->
                            createRequestId = 0
                            pendingScriptId = script.id
                            selectedRoute = HubScreenRoute.Scenarios
                        },
                        onTemplateClick = { selectedRoute = HubScreenRoute.Templates },
                        onHistoryClick = { selectedRoute = HubScreenRoute.History }
                    )
                    HubScreenRoute.Scenarios -> Column(modifier = Modifier.fillMaxSize()) {
                        TextButton(onClick = {
                            createRequestId = 0
                            pendingScriptId = null
                            selectedRoute = HubScreenRoute.Home
                        }) {
                            Text("← На главную")
                        }
                        androidx.compose.foundation.layout.Box(
                            modifier = Modifier.fillMaxSize().weight(1f)
                        ) {
                            AIAutomationHubApp(context = context, startCreateSignal = createRequestId, initialScriptId = pendingScriptId)
                        }
                    }
                    HubScreenRoute.Templates -> TemplatesScreen(
                        context = context,
                        onCreateFromTemplate = { script ->
                            val repository = com.minis.aiautomationhub.script.ScriptRepository.getInstance(context)
                            repository.saveScript(script)
                            selectedRoute = HubScreenRoute.Scenarios
                        }
                    )
                    HubScreenRoute.History -> HistoryScreen(
                        context = context,
                        onScriptClick = { scriptId ->
                            createRequestId = 0
                            pendingScriptId = scriptId
                            selectedRoute = HubScreenRoute.Scenarios
                        }
                    )
                    HubScreenRoute.Integrations -> IntegrationsScreen(context = context)
                    HubScreenRoute.Settings -> SettingsScreen(
                        context = context,
                        onLocalAiClick = {
                            try {
                                activity.startActivity(
                                    android.content.Intent().setClassName(
                                        activity,
                                        "com.minis.llama.diagnostic.MainActivity"
                                    )
                                )
                            } catch (error: Exception) {
                                android.widget.Toast.makeText(
                                    activity,
                                    "Не удалось открыть локальную диагностику: ${error.message}",
                                    android.widget.Toast.LENGTH_LONG
                                ).show()
                            }
                        },
                        onAccountClick = { selectedRoute = HubScreenRoute.Account },
                        onThemeChange = { themeMode.value = if (it) ThemeMode.Dark else ThemeMode.Light }
                    )
                    HubScreenRoute.Account -> AccountScreen(
                        onLoginClick = {},
                        onSyncClick = {},
                        context = context
                    )
                }
            }
        }
    }
}

/** Заглушка экрана (пока не реализован полноценный экран раздела). */
@Composable
private fun ScreenPlaceholder(
    route: HubScreenRoute,
    message: String
) {
    val colors = hubColors()
    val typography = hubTypography()
    Column(
        modifier = Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center
    ) {
        androidx.compose.material3.Icon(
            imageVector = route.icon,
            contentDescription = null,
            tint = colors.primary,
            modifier = Modifier.size(48.dp)
        )
        androidx.compose.foundation.layout.Spacer(modifier = Modifier.height(16.dp))
        Text(
            text = route.label,
            style = typography.headlineSmall,
            color = colors.onSurface
        )
        androidx.compose.foundation.layout.Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = message,
            style = typography.bodyMedium,
            color = colors.onSurfaceVariant
        )
    }
}

@Composable
private fun TemplatesScreenPlaceholder() = ScreenPlaceholder(HubScreenRoute.Templates, "Экран в разработке")
@Composable
private fun HistoryScreenPlaceholder() = ScreenPlaceholder(HubScreenRoute.History, "Экран в разработке")
@Composable
private fun IntegrationsScreenPlaceholder() = ScreenPlaceholder(HubScreenRoute.Integrations, "Экран в разработке")
