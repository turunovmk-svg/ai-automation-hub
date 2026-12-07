package com.minis.aiautomationhub.ui

import androidx.compose.runtime.saveable.rememberSaveable

import androidx.compose.material.icons.filled.*

import androidx.compose.ui.text.font.FontWeight

import androidx.compose.ui.graphics.vector.ImageVector

import androidx.compose.foundation.layout.*

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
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
 * Разделы приложения:
 * - Сценарии, граф, шаблоны, расписания и история выполнения
 * - Настройки, локальная llama.cpp-модель и сохраняемая история чата
 * - Браузер с вкладками и очисткой данных, адаптивное рабочее место
 * - AI Agent-профили, интеграции и аккаунт
 *
 * Реальные ограничения и незавершённые требования перечислены в
 * docs/APP_PASSPORT_IMPLEMENTATION.md.
 */
@Composable
fun AIAutomationHubApp(activity: ComponentActivity) {
    val context: Context = activity.applicationContext
    val themeMode = rememberThemeMode()
    val settingsPrefs = remember(context) {
        context.getSharedPreferences("ai_automation_hub_settings", Context.MODE_PRIVATE)
    }
    LaunchedEffect(settingsPrefs) {
        val savedMode = settingsPrefs.getString("theme_mode", null)
        themeMode.value = savedMode?.let {
            runCatching { ThemeMode.valueOf(it) }.getOrNull()
        } ?: if (settingsPrefs.contains("dark_theme")) {
            if (settingsPrefs.getBoolean("dark_theme", false)) ThemeMode.Dark else ThemeMode.Light
        } else ThemeMode.System
    }
    // Preserve the selected destination and pending hand-off when Android recreates the Activity.
    var selectedRoute by rememberSaveable { mutableStateOf(HubScreenRoute.Home) }
    var createRequestId by rememberSaveable { mutableStateOf(0) }
    var pendingScriptId by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingAgentPrompt by rememberSaveable { mutableStateOf<String?>(null) }

    BackHandler(enabled = selectedRoute != HubScreenRoute.Home) {
        selectedRoute = when (selectedRoute) {
            HubScreenRoute.LocalAi, HubScreenRoute.Account -> HubScreenRoute.Settings
            else -> HubScreenRoute.Home
        }
    }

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
                            pendingAgentPrompt = null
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
                            pendingAgentPrompt = null
                            createRequestId += 1
                            selectedRoute = HubScreenRoute.Scenarios
                        },
                        onScriptClick = { script ->
                            createRequestId = 0
                            pendingAgentPrompt = null
                            pendingScriptId = script.id
                            selectedRoute = HubScreenRoute.Scenarios
                        },
                        onTemplateClick = { selectedRoute = HubScreenRoute.Templates },
                        onHistoryClick = { selectedRoute = HubScreenRoute.History },
                        onBrowserClick = { selectedRoute = HubScreenRoute.Browser },
                        onAgentsClick = { selectedRoute = HubScreenRoute.Agents },
                        onLocalAiClick = { selectedRoute = HubScreenRoute.LocalAi },
                        onWorkspaceClick = { selectedRoute = HubScreenRoute.Workspace },
                        onIntegrationsClick = { selectedRoute = HubScreenRoute.Integrations }
                    )
                    HubScreenRoute.Scenarios -> Column(modifier = Modifier.fillMaxSize()) {
                        TextButton(onClick = {
                            createRequestId = 0
                            pendingScriptId = null
                            pendingAgentPrompt = null
                            selectedRoute = HubScreenRoute.Home
                        }) {
                            Text("← На главную")
                        }
                        androidx.compose.foundation.layout.Box(
                            modifier = Modifier.fillMaxSize().weight(1f)
                        ) {
                            AIAutomationHubApp(context = context, startCreateSignal = createRequestId, initialScriptId = pendingScriptId, initialAiDescription = pendingAgentPrompt)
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
                    HubScreenRoute.Browser -> BrowserScreen(
                        context = activity,
                        onBack = { selectedRoute = HubScreenRoute.Home }
                    )
                    HubScreenRoute.Agents -> AgentsScreen(context = context) { prompt ->
                        pendingAgentPrompt = prompt
                        createRequestId = 0
                        pendingScriptId = null
                        selectedRoute = HubScreenRoute.Scenarios
                    }
                    HubScreenRoute.Workspace -> WorkspaceScreen(
                        context = activity,
                        onBack = { selectedRoute = HubScreenRoute.Home }
                    )
                    HubScreenRoute.Settings -> SettingsScreen(
                        context = context,
                        onLocalAiClick = { selectedRoute = HubScreenRoute.LocalAi },
                        onAccountClick = { selectedRoute = HubScreenRoute.Account },
                        onThemeChange = { themeMode.value = it }
                    )
                    HubScreenRoute.LocalAi -> LocalAiScreen(
                        context = context,
                        onBack = { selectedRoute = HubScreenRoute.Settings }
                    )
                    HubScreenRoute.Account -> AccountScreen(context = context)
                }
            }
        }
    }
}
