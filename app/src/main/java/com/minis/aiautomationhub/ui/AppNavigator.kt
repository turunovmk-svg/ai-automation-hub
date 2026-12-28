@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.material3.windowsizeclass.ExperimentalMaterial3WindowSizeClassApi::class)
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
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.material3.windowsizeclass.WindowSizeClass
import androidx.compose.material3.windowsizeclass.calculateWindowSizeClass
import androidx.compose.material3.windowsizeclass.WindowWidthSizeClass
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.minis.aiautomationhub.script.NodePosition
import com.minis.aiautomationhub.ui.hubColors
import com.minis.aiautomationhub.ui.hubTypography
import com.minis.aiautomationhub.script.ScriptDefinition
import com.minis.aiautomationhub.script.ScriptRepository
import com.minis.aiautomationhub.script.ScriptRunner
import com.minis.aiautomationhub.script.ScheduleManager
import com.minis.aiautomationhub.script.ScriptStep
import com.minis.aiautomationhub.script.ScriptValue
import com.minis.aiautomationhub.script.ScriptStatus
import com.minis.aiautomationhub.mcp.McpClientImpl
import com.minis.aiautomationhub.mcp.McpServerConfig
import com.minis.aiautomationhub.secret.CredentialStore
import com.minis.aiautomationhub.security.AuthorizationChecker
import com.minis.aiautomationhub.security.SecurityGuard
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
@androidx.compose.material3.windowsizeclass.ExperimentalMaterial3WindowSizeClassApi
@Composable
fun AppNavigator(activity: ComponentActivity) {
    val context: Context = activity.applicationContext
    // Тема из SharedPreferences с применением при переключении
    val settingsPrefs = remember { context.getSharedPreferences("ai_automation_hub_settings", Context.MODE_PRIVATE) }
    val initialThemeMode: ThemeMode = modeFromPrefs(settingsPrefs.getString("theme_mode", "system"))
    var themeMode = remember { androidx.compose.runtime.mutableStateOf(initialThemeMode) }
    val colors = hubColors()
    val scope = rememberCoroutineScope()

    val windowSizeClass = calculateWindowSizeClass(activity)
    val isTablet = windowSizeClass.widthSizeClass == WindowWidthSizeClass.Expanded

    // P0-fix PC-01: prefs должен быть объявлен ДО использования в startRoute
    val prefs: SharedPreferences = context.getSharedPreferences("ai_automation_hub_app", Context.MODE_PRIVATE)
    var firstRun by remember { mutableStateOf(prefs.getBoolean("first_run", true)) }

    val startRoute = remember {
        when (prefs.getString("start_route", null)) {
            "confirmations" -> {
                prefs.edit().remove("start_route").apply()
                HubScreenRoute.Confirmations
            }
            else -> HubScreenRoute.Home
        }
    }
    var selectedRoute by remember { mutableStateOf(startRoute) }

    // PC-17: при живом Activity маршрут из onNewIntent попадает в prefs —
    // реагируем на его изменение и переключаем экран (одноразово).
    DisposableEffect(prefs) {
        val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == "start_route") {
                val route = prefs.getString("start_route", null)
                prefs.edit().remove("start_route").apply()
                when (route) {
                    "confirmations" -> selectedRoute = HubScreenRoute.Confirmations
                }
            }
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    var scenarioIdToView by remember { mutableStateOf<String?>(null) }
    var currentEditingScript by remember { mutableStateOf<ScriptDefinition?>(null) }

    fun ensureWelcomeDemo(): ScriptDefinition? {
        val repository = ScriptRepository.getInstance(context)
        val demoId = "demo-welcome"
        repository.getScriptById(demoId)?.let { return it }
        val demo = ScriptDefinition(
            id = demoId,
            name = "Демо: проверка условия",
            version = 1,
            steps = listOf(
                ScriptStep.SetVariable("score", ScriptValue.Num(42.0), id = "demo-v1"),
                ScriptStep.Condition(
                    left = ScriptValue.Str("{{score}}"),
                    operator = ">=",
                    right = ScriptValue.Num(30.0),
                    onTrue = listOf(
                        ScriptStep.Notification("Демо", "Порог пройден: {{score}}", id = "demo-t1")
                    ),
                    onFalse = listOf(
                        ScriptStep.Notification("Демо", "Порог не пройден: {{score}}", id = "demo-f1")
                    ),
                    id = "demo-c1"
                )
            ),
            layout = mapOf(
                "demo-v1" to NodePosition(24f, 24f),
                "demo-c1" to NodePosition(24f, 150f),
                "demo-t1" to NodePosition(280f, 240f),
                "demo-f1" to NodePosition(24f, 340f)
            )
        )
        return if (repository.saveScript(demo)) demo else repository.getScriptById(demoId)
    }

    if (firstRun) {
        OnboardingScreen(
            onRunDemo = {
                prefs.edit().putBoolean("first_run", false).commit()
                firstRun = false
                val demo = ensureWelcomeDemo()
                if (demo != null) scope.launch { ScriptRunner(context).run(demo) }
                selectedRoute = HubScreenRoute.Home
            },
            onOpenScenario = {
                val demo = ensureWelcomeDemo()
                if (demo != null) {
                    prefs.edit().putBoolean("first_run", false).commit()
                    firstRun = false
                    scenarioIdToView = demo.id
                    selectedRoute = HubScreenRoute.History
                }
            },
            onSkip = {
                prefs.edit().putBoolean("first_run", false).commit()
                firstRun = false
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
        themeMode.value = modeFromPrefs(next)
    }

    val onSettingsRestored: () -> Unit = {
        themeMode.value = modeFromPrefs(settingsPrefs.getString("theme_mode", "system"))
        val scheduleManager = ScheduleManager(context)
        if (settingsPrefs.getBoolean("background_enabled", false)) {
            scheduleManager.resumeEnabledSchedules()
        } else {
            scheduleManager.pauseAll()
        }
    }

    val confirmDecision: (ScriptDefinition, Boolean) -> Unit = { script, approved ->
        scope.launch {
            val runner = ScriptRunner(context)
            if (approved) {
                runner.approvePending(script)
            } else {
                runner.rejectPending(script)
            }
        }
    }

    HubTheme(themeMode = themeMode.value) {
        if (isTablet) {
            TabletLayout(
                context = context,
                selectedRoute = selectedRoute,
                onRunScript = runScript,
                scenarioIdToView = scenarioIdToView,
                currentEditingScript = currentEditingScript,
                onRouteChange = { selectedRoute = it },
                onScenarioIdChange = { scenarioIdToView = it },
                onEditingScriptChange = { currentEditingScript = it },
                onThemeSwitch = switchTheme,
                onSettingsRestored = onSettingsRestored,
                onConfirmDecision = confirmDecision,
                prefs = prefs
            )
        } else {
            PhoneLayout(
                context = context,
                selectedRoute = selectedRoute,
                onRunScript = runScript,
                scenarioIdToView = scenarioIdToView,
                currentEditingScript = currentEditingScript,
                onRouteChange = { selectedRoute = it },
                onScenarioIdChange = { scenarioIdToView = it },
                onEditingScriptChange = { currentEditingScript = it },
                onThemeSwitch = switchTheme,
                onSettingsRestored = onSettingsRestored,
                prefs = prefs
            )
        }
    }
}

/** Макет для планшета: навигация слева, контент справа. */
@Composable
private fun TabletLayout(
    context: Context,
    selectedRoute: HubScreenRoute,
    scenarioIdToView: String?,
    currentEditingScript: ScriptDefinition?,
    onRouteChange: (HubScreenRoute) -> Unit,
    onScenarioIdChange: (String?) -> Unit,
    onEditingScriptChange: (ScriptDefinition?) -> Unit,
    onRunScript: (ScriptDefinition) -> Unit,
    onThemeSwitch: () -> Unit,
    onSettingsRestored: () -> Unit,
    onConfirmDecision: (ScriptDefinition, Boolean) -> Unit = { _, _ -> },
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
                onSettingsRestored = onSettingsRestored,
                onConfirmDecision = onConfirmDecision,
                prefs = prefs
            )
        }
    }
}

/** Макет для телефона: BottomNavigation снизу, контент сверху. */
@Composable
private fun PhoneLayout(
    context: Context,
    selectedRoute: HubScreenRoute,
    scenarioIdToView: String?,
    currentEditingScript: ScriptDefinition?,
    onRouteChange: (HubScreenRoute) -> Unit,
    onScenarioIdChange: (String?) -> Unit,
    onEditingScriptChange: (ScriptDefinition?) -> Unit,
    onRunScript: (ScriptDefinition) -> Unit,
    onThemeSwitch: () -> Unit,
    onSettingsRestored: () -> Unit,
    onConfirmDecision: (ScriptDefinition, Boolean) -> Unit = { _, _ -> },
    prefs: SharedPreferences
) {
    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = androidx.compose.material3.MaterialTheme.colorScheme.background,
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
                onSettingsRestored = onSettingsRestored,
                onConfirmDecision = onConfirmDecision,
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
    onSettingsRestored: () -> Unit,
    onConfirmDecision: (ScriptDefinition, Boolean) -> Unit = { _, _ -> },
    prefs: SharedPreferences
) {
    val colors = hubColors()
    val scope = rememberCoroutineScope()

    if (selectedRoute == HubScreenRoute.History && scenarioIdToView != null) {
        ScenarioDetailScreen(
            context = context,
            scenarioId = scenarioIdToView,
            onExportLog = { exportLogToClipboard(context) },
            onRunNow = { script -> ScriptRunner(context).run(script) },
            onOpenEditor = { script ->
                onEditingScriptChange(script)
                onRouteChange(HubScreenRoute.Scenarios)
            },
            onBackToHistory = { onScenarioIdChange(null) }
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
                    onHistoryClick = { onRouteChange(HubScreenRoute.History) },
                    onAiGenerate = { onRouteChange(HubScreenRoute.AiGenerate) },
                    pendingCount = ScriptRepository.getInstance(context)
                        .listPendingConfirmations()
                        .count { it.confirmed == null },
                    onOpenConfirmations = { onRouteChange(HubScreenRoute.Confirmations) }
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
                    onScriptChanged = onEditingScriptChange,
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
                    },                    onAiGenerate = { onRouteChange(HubScreenRoute.AiGenerate) },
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
                    onScriptChanged = onEditingScriptChange,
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
                    },                    onAiGenerate = { onRouteChange(HubScreenRoute.AiGenerate) },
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
                        onRouteChange(HubScreenRoute.Secrets)
                    },
                    onOpenBrowser = { onRouteChange(HubScreenRoute.Browser) }
                )
            }
        }
        HubScreenRoute.Diagnostics -> {
            AnimatedVisibility(
                visible = true,
                enter = fadeIn(animationSpec = tween(250)) + slideInHorizontally(
                    initialOffsetX = { fullWidth -> fullWidth / 12 },
                    animationSpec = tween(250)
                ),
                exit = slideOutHorizontally(
                    targetOffsetX = { fullWidth -> -fullWidth / 12 },
                    animationSpec = tween(180)
                )
            ) {
                DiagnosticsScreen(
                    context = context,
                    onOpenSettings = { onRouteChange(HubScreenRoute.Settings) },
                    onOpenAi = { onRouteChange(HubScreenRoute.AiGenerate) }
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
                    onBackgroundEnable = { enabled -> setBackgroundEnabled(context, enabled) },
                    onSyncToggle = { enabled ->
                        if (!enabled) null else {
                            val repository = ScriptRepository.getInstance(context)
                            val response = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                                repository.syncWithBackend()
                            }
                            when {
                                response.success -> "Синхронизация завершена."
                                response.statusCode == 409 -> "Конфликт версий. Откройте «Аккаунт», чтобы выбрать локальную или серверную копию."
                                response.statusCode == 401 -> "Ошибка: сессия истекла. Войдите в аккаунт повторно."
                                else -> "Ошибка: синхронизация не завершена. Проверьте HTTPS backend и подключение."
                            }
                        }
                    },
                    onClearCache = {
                        val repository = ScriptRepository.getInstance(context)
                        repository.clearExecutionHistory()
                    },
                    onAccountClick = { onRouteChange(HubScreenRoute.Account) },
                    onSecretsClick = { onRouteChange(HubScreenRoute.Secrets) },
                    onSchedulesClick = { onRouteChange(HubScreenRoute.Schedules) },
                    onConfirmationsClick = { onRouteChange(HubScreenRoute.Confirmations) },
                    onDiagnosticsClick = { onRouteChange(HubScreenRoute.Diagnostics) }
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
                SecretsScreen(
                    context = context,
                    onBack = { onRouteChange(HubScreenRoute.Settings) },
                    onSettingsRestored = onSettingsRestored
                )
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
        HubScreenRoute.AiGenerate -> {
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
                AiScreen(
                    onDraftSaved = { onRouteChange(HubScreenRoute.Scenarios) }
                )
            }
        }
        HubScreenRoute.Confirmations -> {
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
                ConfirmationsScreen(
                    context = context,
                    onApprove = { script, _, done ->
                        scope.launch {
                            val result = ScriptRunner(context).approvePending(script)
                            done(confirmationDecisionError(approved = true, result = result))
                        }
                    },
                    onReject = { script, _, done ->
                        scope.launch {
                            val saved = ScriptRunner(context).rejectPending(script)
                            done(confirmationDecisionError(approved = false, rejectionSaved = saved))
                        }
                    }
                )
            }
        }
        HubScreenRoute.Browser -> {
            BrowserScreen()
        }
        HubScreenRoute.McpTools -> {
            AnimatedVisibility(
                visible = true,
                enter = fadeIn(animationSpec = tween(300)),
                exit = fadeOut(animationSpec = tween(200))
            ) {
                McpToolsScreen(
                    context = context,
                    mcpClient = com.minis.aiautomationhub.mcp.McpClientImpl.getInstance(),
                    onToolClick = { tool ->
                        // На будущее: вызов инструмента через AI Runtime
                    },
                    onRefresh = {},
                    onConnectServer = { onRouteChange(HubScreenRoute.Connections) }
                )
            }
        }
        HubScreenRoute.Connections -> {
            AnimatedVisibility(
                visible = true,
                enter = fadeIn(animationSpec = tween(300)),
                exit = fadeOut(animationSpec = tween(200))
            ) {
                ConnectionsScreen(
                    context = context,
                    mcpClient = com.minis.aiautomationhub.mcp.McpClientImpl.getInstance(),
                    credentialStore = CredentialStore.getInstance(context),
                    onAddMcpServer = {},
                    onTestConnection = { config ->
                        scope.launch {
                            val result = McpClientImpl.getInstance().connect(config)
                            when (result) {
                                is com.minis.aiautomationhub.mcp.McpConnectionResult.Success -> {
                                    // Успех
                                }
                                is com.minis.aiautomationhub.mcp.McpConnectionResult.AuthFailed -> {
                                    // Ошибка авторизации
                                }
                                is com.minis.aiautomationhub.mcp.McpConnectionResult.Error -> {
                                    // Ошибка подключения
                                }
                            }
                        }
                    },
                    onRemoveServer = { serverId ->
                        scope.launch {
                            McpClientImpl.getInstance().removeServer(serverId)
                        }
                    }
                )
            }
        }
        HubScreenRoute.Permissions -> {
            AnimatedVisibility(
                visible = true,
                enter = fadeIn(animationSpec = tween(300)),
                exit = fadeOut(animationSpec = tween(200))
            ) {
                PermissionsScreen(
                    context = context,
                    securityGuard = com.minis.aiautomationhub.security.SecurityGuard(
                        authorizationChecker = com.minis.aiautomationhub.security.AuthorizationChecker(
                            credentialStore = CredentialStore.getInstance(context),
                            mcpClient = com.minis.aiautomationhub.mcp.McpClientImpl.getInstance(),
                            connectorRegistry = null
                        )
                    ),
                    authorizationChecker = com.minis.aiautomationhub.security.AuthorizationChecker(
                        credentialStore = CredentialStore.getInstance(context),
                        mcpClient = com.minis.aiautomationhub.mcp.McpClientImpl.getInstance(),
                        connectorRegistry = null
                    ),
                    onRequestPermission = {},
                    onRevokePermission = {}
                )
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
                    },
                    onOpenSettings = { onRouteChange(HubScreenRoute.Settings) },
                    onOpenSecrets = { onRouteChange(HubScreenRoute.Secrets) }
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

/** Сохранить точное состояние фонового режима, не инвертировать устаревшее значение. */
private fun setBackgroundEnabled(context: Context, enabled: Boolean) {
    val prefs = context.getSharedPreferences("ai_automation_hub_settings", Context.MODE_PRIVATE)
    check(prefs.edit().putBoolean("background_enabled", enabled).commit()) {
        "Не удалось сохранить настройку фонового выполнения"
    }
    val schedules = com.minis.aiautomationhub.script.ScheduleManager(context)
    if (enabled) schedules.resumeEnabledSchedules() else schedules.pauseAll()
}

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
            imageVector = route.icon(androidx.compose.material.icons.Icons.Filled),
            contentDescription = null,
            tint = colors.plot,
            modifier = Modifier.size(48.dp)
        )
        androidx.compose.foundation.layout.Spacer(modifier = Modifier.height(16.dp))
        Text(
            text = androidx.compose.ui.res.stringResource(route.labelRes),
            style = typography.titleLarge,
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

/** Режим темы из строкового значения preference. */
private fun modeFromPrefs(value: String?): ThemeMode {
    if (value == "light") return ThemeMode.Light
    if (value == "dark") return ThemeMode.Dark
    return ThemeMode.System
}


/** Первый запуск: объясняет безопасный старт и даёт выбрать следующий шаг. */
@Composable
private fun OnboardingScreen(
    onRunDemo: () -> Unit,
    onOpenScenario: () -> Unit,
    onSkip: () -> Unit
) {
    val colors = hubColors()
    val typography = hubTypography()
    Column(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        horizontalAlignment = Alignment.Start,
        verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center
    ) {
        commonStatusBar()
        Text("AI AUTOMATION HUB · ПЕРВЫЙ ЗАПУСК", style = typography.monoSmall, color = colors.plot)
        Text("Сначала — безопасный сценарий", style = typography.titleLarge, color = colors.onSurface)
        Text(
            "Проверьте интерфейс на локальном демо. Внешние действия и публикации требуют отдельной настройки и подтверждения.",
            style = typography.bodyMedium,
            color = colors.onSurfaceVariant,
            modifier = Modifier.padding(vertical = 16.dp)
        )
        Button(onClick = onRunDemo, modifier = Modifier.fillMaxWidth()) { Text("ЗАПУСТИТЬ ДЕМО") }
        Button(onClick = onOpenScenario, modifier = Modifier.fillMaxWidth()) { Text("ОТКРЫТЬ ДЕМО-СЦЕНАРИЙ") }
        Button(onClick = onSkip, modifier = Modifier.fillMaxWidth()) { Text("ПРОПУСТИТЬ") }
    }
}
