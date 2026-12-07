package com.minis.aiautomationhub.ui

import android.content.Context
import android.content.SharedPreferences
import androidx.activity.ComponentActivity
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.tween
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.windowsizeclass.WindowSizeClass
import androidx.compose.material3.windowsizeclass.calculateWindowSizeClass
import androidx.compose.material3.windowsizeclass.WindowWidthSizeClass
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.minis.aiautomationhub.script.ScriptDefinition
import com.minis.aiautomationhub.script.ScriptRepository
import com.minis.aiautomationhub.script.ScriptRunner
import com.minis.aiautomationhub.script.ScriptStep
import com.minis.aiautomationhub.script.ScriptStatus
import kotlinx.coroutines.launch

/**
 * Корневой навигационный компонент приложения AI Automation Hub.
 *
 * Объединяет:
 * - HubTheme (светлая / тёмная / системная тема)
 * - Адаптивную навигацию: BottomNavigationBar для телефонов и планшетов
 * - Scaffold (основная структура экрана с contentArea)
 * - Анимации переходов между экранами
 */
@Composable
fun AIAutomationHubApp(activity: ComponentActivity) {
    val context: Context = activity.applicationContext
    // Тема из SharedPreferences с применением при переключении
    val settingsPrefs = remember { context.getSharedPreferences("ai_automation_hub_settings", Context.MODE_PRIVATE) }
    var themeMode by remember {
        mutableStateOf(
            when (settingsPrefs.getString("theme_mode", "system")) {
                "light" -> ThemeMode.Light
                "dark" -> ThemeMode.Dark
                else -> ThemeMode.System
            }
        )
    }
    val colors = hubColors()
    val scope = rememberCoroutineScope()

    val windowSizeClass = calculateWindowSizeClass(activity)
    val isTablet = windowSizeClass.widthSizeClass == WindowWidthSizeClass.Expanded

    var selectedRoute by remember { mutableStateOf(HubScreenRoute.Home) }
    var scenarioIdToView by remember { mutableStateOf<String?>(null) }
    var currentEditingScript by remember { mutableStateOf<ScriptDefinition?>(null) }

    val prefs: SharedPreferences = context.getSharedPreferences("ai_automation_hub_app", Context.MODE_PRIVATE)
    val firstRun by remember { mutableStateOf(prefs.getBoolean("first_run", true)) }

    if (firstRun) {
        OnboardingScreen(
            onRunDemo = {
                prefs.edit().putBoolean("first_run", false).apply()
                selectedRoute = HubScreenRoute.Home
            },
            onSkip = {
                prefs.edit().putBoolean("first_run", false).apply()
            }
        )
        return
    }

    val runScript: (ScriptDefinition) -> Unit = { script ->
        scope.launch {
            val runner = ScriptRunner(context)
            runner.run(script)
        }
    }

    val switchTheme: () -> Unit = {
        val current = settingsPrefs.getString("theme_mode", "system") ?: "system"
        val next = when (current) {
            "system" -> "light"
            "light" -> "dark"
            else -> "system"
        }
        settingsPrefs.edit().putString("theme_mode", next).apply()
        themeMode = when (next) {
            "light" -> ThemeMode.Light
            "dark" -> ThemeMode.Dark
            else -> ThemeMode.System
        }
    }

    HubTheme(themeMode = themeMode) {
        if (isTablet) {
            TabletLayout(
                colors = colors,
                context = context,
                selectedRoute = selectedRoute,
                scenarioIdToView = scenarioIdToView,
                currentEditingScript = currentEditingScript,
                onRouteChange = { selectedRoute = it },
                onScenarioIdChange = { scenarioIdToView = it },
                onEditingScriptChange = { currentEditingScript = it },
                onRunScript = runScript,
                onThemeSwitch = switchTheme,
                prefs = prefs
            )
        } else {
            PhoneLayout(
                colors = colors,
                context = context,
                selectedRoute = selectedRoute,
                scenarioIdToView = scenarioIdToView,
                currentEditingScript = currentEditingScript,
                onRouteChange = { selectedRoute = it },
                onScenarioIdChange = { scenarioIdToView = it },
                onEditingScriptChange = { currentEditingScript = it },
                onRunScript = runScript,
                onThemeSwitch = switchTheme,
                prefs = prefs
            )
        }
    }
}

/** Макет для планшета: навигация слева, контент справа. */
@Composable
private fun TabletLayout(
    colors: androidx.compose.material3.ColorScheme,
    context: Context,
    selectedRoute: HubScreenRoute,
    scenarioIdToView: String?,
    currentEditingScript: ScriptDefinition?,
    onRouteChange: (HubScreenRoute) -> Unit,
    onScenarioIdChange: (String?) -> Unit,
    onEditingScriptChange: (ScriptDefinition?) -> Unit,
    onRunScript: (ScriptDefinition) -> Unit,
    onThemeSwitch: () -> Unit,
    prefs: SharedPreferences
) {
    Row(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .width(280.dp)
                .fillMaxHeight()
        ) {
            BottomNavigationBar(
                selectedRoute = selectedRoute,
                onRouteSelected = { route ->
                    onRouteChange(route)
                    if (route != HubScreenRoute.History) {
                        onScenarioIdChange(null)
                    }
                }
            )
        }
        Column(modifier = Modifier.fillMaxSize()) {
            ScreenContent(
                context = context,
                selectedRoute = selectedRoute,
                scenarioIdToView = scenarioIdToView,
                currentEditingScript = currentEditingScript,
                onRouteChange = onRouteChange,
                onScenarioIdChange = onScenarioIdChange,
                onEditingScriptChange = onEditingScriptChange,
                onRunScript = onRunScript,
                onThemeSwitch = onThemeSwitch,
                prefs = prefs
            )
        }
    }
}

/** Макет для телефона: BottomNavigation снизу, контент сверху. */
@Composable
private fun PhoneLayout(
    colors: androidx.compose.material3.ColorScheme,
    context: Context,
    selectedRoute: HubScreenRoute,
    scenarioIdToView: String?,
    currentEditingScript: ScriptDefinition?,
    onRouteChange: (HubScreenRoute) -> Unit,
    onScenarioIdChange: (String?) -> Unit,
    onEditingScriptChange: (ScriptDefinition?) -> Unit,
    onRunScript: (ScriptDefinition) -> Unit,
    onThemeSwitch: () -> Unit,
    prefs: SharedPreferences
) {
    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = colors.background,
        bottomBar = {
            BottomNavigationBar(
                selectedRoute = selectedRoute,
                onRouteSelected = { route ->
                    onRouteChange(route)
                    if (route != HubScreenRoute.History) {
                        onScenarioIdChange(null)
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            ScreenContent(
                context = context,
                selectedRoute = selectedRoute,
                scenarioIdToView = scenarioIdToView,
                currentEditingScript = currentEditingScript,
                onRouteChange = onRouteChange,
                onScenarioIdChange = onScenarioIdChange,
                onEditingScriptChange = onEditingScriptChange,
                onRunScript = onRunScript,
                onThemeSwitch = onThemeSwitch,
                prefs = prefs
            )
        }
    }
}

/** Контент активного экрана с анимациями перехода. */
@Composable
private fun ScreenContent(
    context: Context,
    selectedRoute: HubScreenRoute,
    scenarioIdToView: String?,
    currentEditingScript: ScriptDefinition?,
    onRouteChange: (HubScreenRoute) -> Unit,
    onScenarioIdChange: (String?) -> Unit,
    onEditingScriptChange: (ScriptDefinition?) -> Unit,
    onRunScript: (ScriptDefinition) -> Unit,
    onThemeSwitch: () -> Unit,
    prefs: SharedPreferences
) {
    val colors = hubColors()

    if (selectedRoute == HubScreenRoute.History && scenarioIdToView != null) {
        ScenarioDetailScreen(
            context = context,
            scenarioId = scenarioIdToView,
            onExportLog = { exportLogToClipboard(context) }
        )
        return
    }

    when (selectedRoute) {
        HubScreenRoute.Home -> {
            AnimatedVisibility(
                visible = true,
                enter = fadeIn(animationSpec = tween(300)) + slideInVertically(
                    initialOffsetY = { fullHeight -> fullHeight / 20 },
                    animationSpec = tween(300)
                ),
                exit = slideOutVertically(
                    targetOffsetY = { fullHeight -> fullHeight / 20 },
                    animationSpec = tween(200)
                )
            ) {
                HomeScreen(
                    context = context,
                    onRunScript = onRunScript,
                    onCreateScript = {
                        val repository = ScriptRepository.getInstance(context)
                        val newScript = ScriptDefinition(
                            id = "script-${java.util.UUID.randomUUID()}",
                            name = "Новый сценарий",
                            version = 1,
                            steps = emptyList(),
                            layout = null
                        )
                        if (repository.saveScript(newScript)) {
                            onEditingScriptChange(newScript)
                            onRouteChange(HubScreenRoute.Scenarios)
                        }
                    },
                    onScriptClick = { script ->
                        onEditingScriptChange(script)
                        onScenarioIdChange(script.id)
                        onRouteChange(HubScreenRoute.History)
                    },
                    onTemplateClick = { onRouteChange(HubScreenRoute.Templates) },
                    onHistoryClick = { onRouteChange(HubScreenRoute.History) }
                )
            }
        }
        HubScreenRoute.Scenarios -> {
            AnimatedVisibility(
                visible = true,
                enter = fadeIn(animationSpec = tween(300)) + slideInHorizontally(
                    initialOffsetX = { fullWidth -> fullWidth / 8 },
                    animationSpec = tween(300)
                ),
                exit = slideOutHorizontally(
                    targetOffsetX = { fullWidth -> -fullWidth / 8 },
                    animationSpec = tween(200)
                )
            ) {
                RoutesScreen(
                    context = context,
                    initialScript = currentEditingScript,
                    onScriptClick = { script ->
                        onEditingScriptChange(script)
                        onScenarioIdChange(script.id)
                        onRouteChange(HubScreenRoute.History)
                    },
                    onCreateScript = {
                        val repository = ScriptRepository.getInstance(context)
                        val newScript = ScriptDefinition(
                            id = "script-${java.util.UUID.randomUUID()}",
                            name = "Новый сценарий",
                            version = 1,
                            steps = emptyList(),
                            layout = null
                        )
                        if (repository.saveScript(newScript)) {
                            onEditingScriptChange(newScript)
                        }
                    },
                    onSaveRoute = {
                        val repository = ScriptRepository.getInstance(context)
                        val scriptToSave = currentEditingScript
                        if (scriptToSave != null) {
                            repository.saveScript(scriptToSave, overwrite = true)
                        }
                    },
                    onRunScript = onRunScript,
                    onAddStep = {
                        val repository = ScriptRepository.getInstance(context)
                        val scriptToEdit = currentEditingScript
                        if (scriptToEdit != null) {
                            val newStep: ScriptStep = ScriptStep.Delay(1000L)
                            val updatedScript = scriptToEdit.copy(
                                steps = scriptToEdit.steps + newStep,
                                version = scriptToEdit.version + 1
                            )
                            if (repository.saveScript(updatedScript, overwrite = true)) {
                                onEditingScriptChange(updatedScript)
                            }
                        }
                    }
                )
            }
        }
        HubScreenRoute.Routes -> {
            AnimatedVisibility(
                visible = true,
                enter = fadeIn(animationSpec = tween(300)) + slideInHorizontally(
                    initialOffsetX = { fullWidth -> fullWidth / 8 },
                    animationSpec = tween(300)
                ),
                exit = slideOutHorizontally(
                    targetOffsetX = { fullWidth -> -fullWidth / 8 },
                    animationSpec = tween(200)
                )
            ) {
                RoutesScreen(
                    context = context,
                    initialScript = currentEditingScript,
                    onScriptClick = { script ->
                        onEditingScriptChange(script)
                        onScenarioIdChange(script.id)
                        onRouteChange(HubScreenRoute.History)
                    },
                    onCreateScript = {
                        val repository = ScriptRepository.getInstance(context)
                        val newScript = ScriptDefinition(
                            id = "script-${java.util.UUID.randomUUID()}",
                            name = "Новый сценарий",
                            version = 1,
                            steps = emptyList(),
                            layout = null
                        )
                        if (repository.saveScript(newScript)) {
                            onEditingScriptChange(newScript)
                        }
                    },
                    onSaveRoute = {
                        val repository = ScriptRepository.getInstance(context)
                        val scriptToSave = currentEditingScript
                        if (scriptToSave != null) {
                            repository.saveScript(scriptToSave, overwrite = true)
                        }
                    },
                    onRunScript = onRunScript,
                    onAddStep = {
                        val repository = ScriptRepository.getInstance(context)
                        val scriptToEdit = currentEditingScript
                        if (scriptToEdit != null) {
                            val newStep: ScriptStep = ScriptStep.Delay(1000L)
                            val updatedScript = scriptToEdit.copy(
                                steps = scriptToEdit.steps + newStep,
                                version = scriptToEdit.version + 1
                            )
                            if (repository.saveScript(updatedScript, overwrite = true)) {
                                onEditingScriptChange(updatedScript)
                            }
                        }
                    }
                )
            }
        }
        HubScreenRoute.Templates -> {
            AnimatedVisibility(
                visible = true,
                enter = fadeIn(animationSpec = tween(300)),
                exit = fadeOut(animationSpec = tween(200))
            ) {
                TemplatesScreen(
                    context = context,
                    onCreateFromTemplate = { script ->
                        val repository = ScriptRepository.getInstance(context)
                        if (repository.saveScript(script)) {
                            onEditingScriptChange(script)
                            onRouteChange(HubScreenRoute.Scenarios)
                        }
                    }
                )
            }
        }
        HubScreenRoute.History -> {
            AnimatedVisibility(
                visible = true,
                enter = fadeIn(animationSpec = tween(300)) + slideInVertically(
                    initialOffsetY = { fullHeight -> fullHeight / 20 },
                    animationSpec = tween(300)
                ),
                exit = slideOutVertically(
                    targetOffsetY = { fullHeight -> fullHeight / 20 },
                    animationSpec = tween(200)
                )
            ) {
                HistoryScreen(
                    context = context,
                    onScriptClick = { script ->
                        onEditingScriptChange(script)
                        onScenarioIdChange(script.id)
                    },
                    onExportLog = { exportLogToClipboard(context) }
                )
            }
        }
        HubScreenRoute.Integrations -> {
            AnimatedVisibility(
                visible = true,
                enter = fadeIn(animationSpec = tween(300)),
                exit = fadeOut(animationSpec = tween(200))
            ) {
                IntegrationsScreen(
                    context = context,
                    onAddIntegration = {
                        val repository = ScriptRepository.getInstance(context)
                        val newIntegration = ScriptDefinition(
                            id = "integration-${java.util.UUID.randomUUID()}",
                            name = "Новая интеграция",
                            version = 1,
                            steps = emptyList(),
                            layout = null
                        )
                        repository.saveScript(newIntegration)
                        onEditingScriptChange(newIntegration)
                        onRouteChange(HubScreenRoute.Scenarios)
                    }
                )
            }
        }
        HubScreenRoute.Settings -> {
            AnimatedVisibility(
                visible = true,
                enter = fadeIn(animationSpec = tween(300)) + slideInHorizontally(
                    initialOffsetX = { fullWidth -> fullWidth / 8 },
                    animationSpec = tween(300)
                ),
                exit = slideOutHorizontally(
                    targetOffsetX = { fullWidth -> -fullWidth / 8 },
                    animationSpec = tween(200)
                )
            ) {
                SettingsScreen(
                    context = context,
                    onThemeChange = { onThemeSwitch() },
                    onNotificationsToggle = { enabled -> setNotificationsEnabled(context, enabled) },
                    onLanguageChange = { cycleLanguage(context) },
                    onTimeoutChange = { cycleTimeout(context) },
                    onBackgroundEnable = { toggleBackground(context) },
                    onSyncToggle = { enabled ->
                        if (enabled) {
                            val repository = ScriptRepository.getInstance(context)
                            val response = repository.syncWithBackend()
                            if (!response.success) {
                                // Ошибка обрабатывается в AccountScreen при следующем открытии
                            }
                        }
                    },
                    onClearCache = {
                        val repository = ScriptRepository.getInstance(context)
                        repository.clearExecutionHistory()
                    },
                    onAccountClick = { onRouteChange(HubScreenRoute.Account) },
                    onSecretsClick = { onRouteChange(HubScreenRoute.Secrets) },
                    onSchedulesClick = { onRouteChange(HubScreenRoute.Schedules) }
                )
            }
        }
        HubScreenRoute.Secrets -> {
            AnimatedVisibility(
                visible = true,
                enter = fadeIn(animationSpec = tween(300)) + slideInHorizontally(
                    initialOffsetX = { fullWidth -> fullWidth / 8 },
                    animationSpec = tween(300)
                ),
                exit = slideOutHorizontally(
                    targetOffsetX = { fullWidth -> -fullWidth / 8 },
                    animationSpec = tween(200)
                )
            ) {
                SecretsScreen(onBack = { onRouteChange(HubScreenRoute.Settings) })
            }
        }
        HubScreenRoute.Schedules -> {
            AnimatedVisibility(
                visible = true,
                enter = fadeIn(animationSpec = tween(300)) + slideInHorizontally(
                    initialOffsetX = { fullWidth -> fullWidth / 8 },
                    animationSpec = tween(300)
                ),
                exit = slideOutHorizontally(
                    targetOffsetX = { fullWidth -> -fullWidth / 8 },
                    animationSpec = tween(200)
                )
            ) {
                SchedulesScreen()
            }
        }
        HubScreenRoute.Account -> {
            AnimatedVisibility(
                visible = true,
                enter = fadeIn(animationSpec = tween(300)) + slideInHorizontally(
                    initialOffsetX = { fullWidth -> fullWidth / 8 },
                    animationSpec = tween(300)
                ),
                exit = slideOutHorizontally(
                    targetOffsetX = { fullWidth -> -fullWidth / 8 },
                    animationSpec = tween(200)
                )
            ) {
                AccountScreen(
                    context = context,
                    onLogin = {
                        prefs.edit().putBoolean("first_run", false).apply()
                        onRouteChange(HubScreenRoute.Home)
                    },
                    onContinueLocal = {
                        prefs.edit().putBoolean("first_run", false).apply()
                        onRouteChange(HubScreenRoute.Home)
                    },
                    onClearCache = {
                        val repository = ScriptRepository.getInstance(context)
                        repository.clearExecutionHistory()
                    }
                )
            }
        }
    }
}

/** Экспорт журнала выполнения в системный буфер обмена. */
private fun exportLogToClipboard(context: Context) {
    val repository = ScriptRepository.getInstance(context)
    val history = repository.getExecutionHistory()
    val logText = history
        .map { record -> "[${record.startedAt}] ${record.scriptName}: ${record.status} (${record.durationMs}ms)" }
        .joinToString(separator = "\n")
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
    val clip = android.content.ClipData.newPlainText("AI Automation Hub Лог", logText)
    clipboard.setPrimaryClip(clip)
}

/** Циклическое переключение темы: system -> light -> dark -> system. */
private fun cycleTheme(context: Context) {
    val prefs = context.getSharedPreferences("ai_automation_hub_settings", Context.MODE_PRIVATE)
    val current = prefs.getString("theme_mode", "system") ?: "system"
    val next = when (current) {
        "system" -> "light"
        "light" -> "dark"
        else -> "system"
    }
    prefs.edit().putString("theme_mode", next).apply()
}

/** Включение / отключение уведомлений. */
private fun setNotificationsEnabled(context: Context, enabled: Boolean) {
    val prefs = context.getSharedPreferences("ai_automation_hub_settings", Context.MODE_PRIVATE)
    prefs.edit().putBoolean("notifications_enabled", enabled).apply()
}

/** Переключение языка интерфейса: ru -> en -> ru. */
private fun cycleLanguage(context: Context) {
    val prefs = context.getSharedPreferences("ai_automation_hub_settings", Context.MODE_PRIVATE)
    val current = prefs.getString("language", "ru") ?: "ru"
    val next = if (current == "ru") "en" else "ru"
    prefs.edit().putString("language", next).apply()
}

/** Циклическое переключение таймаута шага: 15s -> 30s -> 60s -> 15s. */
private fun cycleTimeout(context: Context) {
    val prefs = context.getSharedPreferences("ai_automation_hub_settings", Context.MODE_PRIVATE)
    val current = prefs.getInt("step_timeout_sec", 15)
    val next = when (current) {
        15 -> 30
        30 -> 60
        else -> 15
    }
    prefs.edit().putInt("step_timeout_sec", next).apply()
}

/** Включение / отключение фонового режима. */
private fun toggleBackground(context: Context) {
    val prefs = context.getSharedPreferences("ai_automation_hub_settings", Context.MODE_PRIVATE)
    val current = prefs.getBoolean("background_enabled", false)
    prefs.edit().putBoolean("background_enabled", !current).apply()
}

/** Сохранение флага первого запуска через rememberSaveable. */
private val FirstRunSaver: Saver<Boolean, Any> = listSaver(
    save = { listOf(it) },
    restore = { list -> list.firstOrNull() ?: true }
)

/** Заглушка экрана (для неиспользуемых маршрутов). */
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
            imageVector = route.icon(androidx.compose.material.icons.Icons.Default),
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