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
import androidx.compose.runtime.saveable
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/**
 * Корневой навигационный компонент приложения AI Automation Hub.
 *
 * Объединяет:
 * - HubTheme (светлая / тёмная / системная тема)
 * - Адаптивную навигацию: BottomNavigation для телефонов, NavigationRail для планшетов
 * - Scaffold (основная структура экрана с contentArea)
 * - Анимации переходов между экранами (fade-in / slide-in / slide-out)
 *
 * Все 8 экранов подключены:
 * - Главная (HomeScreen) — операционный лист, следующий запуск, телеметрия
 * - Маршруты (RoutesScreen) — визуальный редактор шагов сценария
 * - Журнал (HistoryScreen) — история запусков, детализация, лог
 * - Интеграции (IntegrationsScreen) — сервисы, секреты, вебхуки
 * - Настройки (SettingsScreen) — общие, исполнение, аккаунт
 * - Аккаунт (AccountScreen) — вход, синхронизация, безопасность
 * - Онбординг (OnboardingScreen) — приветствие, демо-сценарий
 * - Детальный просмотр сценария (ScenarioDetailScreen) — параметры шагов, лог
 */
@Composable
fun AIAutomationHubApp(activity: ComponentActivity) {
    val context: Context = activity.applicationContext
    val themeMode by rememberThemeMode()
    val colors = hubColors()

    // Определяем размер окна для адаптивности (планшет vs телефон)
    val windowSizeClass = calculateWindowSizeClass(activity)
    val isTablet = windowSizeClass.widthSizeClass == WindowWidthSizeClass.Expanded

    var selectedRoute by remember { mutableStateOf(HubScreenRoute.Home) }

    // ID открытого сценария для детального просмотра (null = не открыт)
    var scenarioIdToView by remember { mutableStateOf<String?>(null) }

    // Флаг первого запуска — показывает онбординг вместо основного экрана
    val prefs: SharedPreferences = context.getSharedPreferences("ai_automation_hub_app", Context.MODE_PRIVATE)
    val firstRun by remember { mutableStateOf(prefs.getBoolean("first_run", true)) }

    // Если первый запуск — показываем онбординг вместо основного навигатора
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
    } else {
        HubTheme(
            themeMode = themeMode,
        ) {
            if (isTablet) {
                // Планшет: двухпанельный макет — навигация слева, контент справа
                Row(
                    modifier = Modifier.fillMaxSize()
                ) {
                    // Левая панель: навигация
                    Column(
                        modifier = Modifier
                            .width(280.dp)
                            .fillMaxHeight()
                    ) {
                        BottomNavigationBar(
                            selectedRoute = selectedRoute,
                            onRouteSelected = { route ->
                                selectedRoute = route
                                if (route != HubScreenRoute.History) {
                                    scenarioIdToView = null
                                }
                            }
                        )
                    }
                    // Правая панель: контент
                    Column(
                        modifier = Modifier.fillMaxSize()
                    ) {
                        // Детальный просмотр сценария имеет приоритет над историей
                        if (selectedRoute == HubScreenRoute.History && scenarioIdToView != null) {
                            ScenarioDetailScreen(
                                context = context,
                                scenarioId = scenarioIdToView!!,
                                onExportLog = { /* TODO: экспорт лога */ }
                            )
                        } else {
                            when (selectedRoute) {
                                HubScreenRoute.Home -> {
                                    AnimatedVisibility(
                                        visible = selectedRoute == HubScreenRoute.Home,
                                        enter = fadeIn(animationSpec = tween(300)) + slideInVertically(
                                            initialOffsetY = { it -> 20.dp },
                                            animationSpec = tween(300)
                                        ),
                                        exit = slideOutVertically(
                                            targetOffsetY = { it -> 20.dp },
                                            animationSpec = tween(200)
                                        )
                                    ) {
                                        HomeScreen(
                                            context = context,
                                            onCreateScript = { selectedRoute = HubScreenRoute.Scenarios },
                                            onScriptClick = { script ->
                                                scenarioIdToView = script.id
                                                selectedRoute = HubScreenRoute.History
                                            },
                                            onTemplateClick = { selectedRoute = HubScreenRoute.Templates },
                                            onHistoryClick = { selectedRoute = HubScreenRoute.History }
                                        )
                                    }
                                }
                                HubScreenRoute.Scenarios -> {
                                    AnimatedVisibility(
                                        visible = selectedRoute == HubScreenRoute.Scenarios,
                                        enter = fadeIn(animationSpec = tween(300)) + slideInHorizontally(
                                            initialOffsetX = { it -> 40.dp },
                                            animationSpec = tween(300)
                                        ),
                                        exit = slideOutHorizontally(
                                            targetOffsetX = { it -> -40.dp },
                                            animationSpec = tween(200)
                                        )
                                    } {
                                        RoutesScreen(
                                            context = context,
                                            onScriptClick = { script ->
                                                scenarioIdToView = script.id
                                                selectedRoute = HubScreenRoute.History
                                            },
                                            onCreateScript = { /* TODO: создать новый сценарий */ },
                                            onSaveRoute = { /* TODO: сохранить маршрут */ },
                                            onAddStep = { /* TODO: добавить шаг */ }
                                        )
                                    }
                                }
                                HubScreenRoute.Templates -> {
                                    AnimatedVisibility(
                                        visible = selectedRoute == HubScreenRoute.Templates,
                                        enter = fadeIn(animationSpec = tween(300)),
                                        exit = fadeOut(animationSpec = tween(200))
                                    ) {
                                        TemplatesScreen(
                                            context = context,
                                            onCreateFromTemplate = { script ->
                                                val repository = com.minis.aiautomationhub.script.ScriptRepository.getInstance(context)
                                                repository.saveScript(script)
                                                selectedRoute = HubScreenRoute.Scenarios
                                            }
                                        )
                                    }
                                }
                                HubScreenRoute.History -> {
                                    if (scenarioIdToView == null) {
                                        AnimatedVisibility(
                                            visible = selectedRoute == HubScreenRoute.History,
                                            enter = fadeIn(animationSpec = tween(300)) + slideInVertically(
                                                initialOffsetY = { it -> 20.dp },
                                                animationSpec = tween(300)
                                            ),
                                            exit = slideOutVertically(
                                                targetOffsetY = { it -> 20.dp },
                                                animationSpec = tween(200)
                                            )
                                        } {
                                            HistoryScreen(
                                                context = context,
                                                onScriptClick = { script ->
                                                    scenarioIdToView = script.id
                                                    selectedRoute = HubScreenRoute.History
                                                },
                                                onExportLog = { /* TODO: экспорт лога */ }
                                            )
                                        }
                                    }
                                }
                                HubScreenRoute.Integrations -> {
                                    AnimatedVisibility(
                                        visible = selectedRoute == HubScreenRoute.Integrations,
                                        enter = fadeIn(animationSpec = tween(300)),
                                        exit = fadeOut(animationSpec = tween(200))
                                    ) {
                                        IntegrationsScreen(
                                            context = context,
                                            onAddIntegration = { /* TODO: добавить интеграцию */ }
                                        )
                                    }
                                }
                                HubScreenRoute.Settings -> {
                                    AnimatedVisibility(
                                        visible = selectedRoute == HubScreenRoute.Settings,
                                        enter = fadeIn(animationSpec = tween(300)) + slideInHorizontally(
                                            initialOffsetX = { it -> 40.dp },
                                            animationSpec = tween(300)
                                        ),
                                        exit = slideOutHorizontally(
                                            targetOffsetX = { it -> -40.dp },
                                            animationSpec = tween(200)
                                        )
                                    } {
                                        SettingsScreen(
                                            context = context,
                                            onThemeChange = { /* TODO: сменить тему */ },
                                            onNotificationsToggle = { enabled -> /* TODO: уведомления */ },
                                            onLanguageChange = { /* TODO: сменить язык */ },
                                            onTimeoutChange = { /* TODO: сменить таймаут */ },
                                            onBackgroundEnable = { /* TODO: включить фон */ },
                                            onSyncToggle = { enabled -> /* TODO: синхронизация */ },
                                            onClearCache = { /* TODO: очистить кэш */ },
                                            onAccountClick = { selectedRoute = HubScreenRoute.Account }
                                        )
                                    }
                                }
                                HubScreenRoute.Account -> {
                                    AnimatedVisibility(
                                        visible = selectedRoute == HubScreenRoute.Account,
                                        enter = fadeIn(animationSpec = tween(300)) + slideInHorizontally(
                                            initialOffsetX = { it -> 40.dp },
                                            animationSpec = tween(300)
                                        ),
                                        exit = slideOutHorizontally(
                                            targetOffsetX = { it -> -40.dp },
                                            animationSpec = tween(200)
                                        )
                                    } {
                                        AccountScreen(
                                            context = context,
                                            onLogin = { /* TODO: вход */ },
                                            onContinueLocal = { /* TODO: продолжить локально */ },
                                            onClearCache = { /* TODO: очистить кэш */ }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            } else {
                // Телефон: однопанельный макет с BottomNavigation
                Scaffold(
                    modifier = Modifier.fillMaxSize(),
                    containerColor = colors.background,
                    bottomBar = {
                        BottomNavigationBar(
                            selectedRoute = selectedRoute,
                            onRouteSelected = { route ->
                                selectedRoute = route
                                if (route != HubScreenRoute.History) {
                                    scenarioIdToView = null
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
                        // Детальный просмотр сценария имеет приоритет над историей
                        if (selectedRoute == HubScreenRoute.History && scenarioIdToView != null) {
                            ScenarioDetailScreen(
                                context = context,
                                scenarioId = scenarioIdToView!!,
                                onExportLog = { /* TODO: экспорт лога */ }
                            )
                        } else {
                            when (selectedRoute) {
                                HubScreenRoute.Home -> {
                                    AnimatedVisibility(
                                        visible = selectedRoute == HubScreenRoute.Home,
                                        enter = fadeIn(animationSpec = tween(300)) + slideInVertically(
                                            initialOffsetY = { it -> 20.dp },
                                            animationSpec = tween(300)
                                        ),
                                        exit = slideOutVertically(
                                            targetOffsetY = { it -> 20.dp },
                                            animationSpec = tween(200)
                                        )
                                    } {
                                        HomeScreen(
                                            context = context,
                                            onCreateScript = { selectedRoute = HubScreenRoute.Scenarios },
                                            onScriptClick = { script ->
                                                scenarioIdToView = script.id
                                                selectedRoute = HubScreenRoute.History
                                            },
                                            onTemplateClick = { selectedRoute = HubScreenRoute.Templates },
                                            onHistoryClick = { selectedRoute = HubScreenRoute.History }
                                        )
                                    }
                                }
                                HubScreenRoute.Scenarios -> {
                                    AnimatedVisibility(
                                        visible = selectedRoute == HubScreenRoute.Scenarios,
                                        enter = fadeIn(animationSpec = tween(300)) + slideInHorizontally(
                                            initialOffsetX = { it -> 40.dp },
                                            animationSpec = tween(300)
                                        ),
                                        exit = slideOutHorizontally(
                                            targetOffsetX = { it -> -40.dp },
                                            animationSpec = tween(200)
                                        )
                                    } {
                                        RoutesScreen(
                                            context = context,
                                            onScriptClick = { script ->
                                                scenarioIdToView = script.id
                                                selectedRoute = HubScreenRoute.History
                                            },
                                            onCreateScript = { /* TODO: создать новый сценарий */ },
                                            onSaveRoute = { /* TODO: сохранить маршрут */ },
                                            onAddStep = { /* TODO: добавить шаг */ }
                                        )
                                    }
                                }
                                HubScreenRoute.Templates -> {
                                    AnimatedVisibility(
                                        visible = selectedRoute == HubScreenRoute.Templates,
                                        enter = fadeIn(animationSpec = tween(300)),
                                        exit = fadeOut(animationSpec = tween(200))
                                    ) {
                                        TemplatesScreen(
                                            context = context,
                                            onCreateFromTemplate = { script ->
                                                val repository = com.minis.aiautomationhub.script.ScriptRepository.getInstance(context)
                                                repository.saveScript(script)
                                                selectedRoute = HubScreenRoute.Scenarios
                                            }
                                        )
                                    }
                                }
                                HubScreenRoute.History -> {
                                    if (scenarioIdToView == null) {
                                        AnimatedVisibility(
                                            visible = selectedRoute == HubScreenRoute.History,
                                            enter = fadeIn(animationSpec = tween(300)) + slideInVertically(
                                                initialOffsetY = { it -> 20.dp },
                                                animationSpec = tween(300)
                                            ),
                                            exit = slideOutVertically(
                                                targetOffsetY = { it -> 20.dp },
                                                animationSpec = tween(200)
                                            )
                                        } {
                                            HistoryScreen(
                                                context = context,
                                                onScriptClick = { script ->
                                                    scenarioIdToView = script.id
                                                    selectedRoute = HubScreenRoute.History
                                                },
                                                onExportLog = { /* TODO: экспорт лога */ }
                                            )
                                        }
                                    }
                                }
                                HubScreenRoute.Integrations -> {
                                    AnimatedVisibility(
                                        visible = selectedRoute == HubScreenRoute.Integrations,
                                        enter = fadeIn(animationSpec = tween(300)),
                                        exit = fadeOut(animationSpec = tween(200))
                                    ) {
                                        IntegrationsScreen(
                                            context = context,
                                            onAddIntegration = { /* TODO: добавить интеграцию */ }
                                        )
                                    }
                                }
                                HubScreenRoute.Settings -> {
                                    AnimatedVisibility(
                                        visible = selectedRoute == HubScreenRoute.Settings,
                                        enter = fadeIn(animationSpec = tween(300)) + slideInHorizontally(
                                            initialOffsetX = { it -> 40.dp },
                                            animationSpec = tween(300)
                                        ),
                                        exit = slideOutHorizontally(
                                            targetOffsetX = { it -> -40.dp },
                                            animationSpec = tween(200)
                                        )
                                    } {
                                        SettingsScreen(
                                            context = context,
                                            onThemeChange = { /* TODO: сменить тему */ },
                                            onNotificationsToggle = { enabled -> /* TODO: уведомления */ },
                                            onLanguageChange = { /* TODO: сменить язык */ },
                                            onTimeoutChange = { /* TODO: сменить таймаут */ },
                                            onBackgroundEnable = { /* TODO: включить фон */ },
                                            onSyncToggle = { enabled -> /* TODO: синхронизация */ },
                                            onClearCache = { /* TODO: очистить кэш */ },
                                            onAccountClick = { selectedRoute = HubScreenRoute.Account }
                                        )
                                    }
                                }
                                HubScreenRoute.Account -> {
                                    AnimatedVisibility(
                                        visible = selectedRoute == HubScreenRoute.Account,
                                        enter = fadeIn(animationSpec = tween(300)) + slideInHorizontally(
                                            initialOffsetX = { it -> 40.dp },
                                            animationSpec = tween(300)
                                        ),
                                        exit = slideOutHorizontally(
                                            targetOffsetX = { it -> -40.dp },
                                            animationSpec = tween(200)
                                        )
                                    } {
                                        AccountScreen(
                                            context = context,
                                            onLogin = { /* TODO: вход */ },
                                            onContinueLocal = { /* TODO: продолжить локально */ },
                                            onClearCache = { /* TODO: очистить кэш */ }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Сохранение флага первого запуска через rememberSaveable. */
private val FirstRunSaver: Saver<Boolean, Any> = listSaver(
    save = { listOf(it) },
    restore = { list -> list.firstOrNull() ?: true }
)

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

@Composable
private fun TemplatesScreenPlaceholder() = ScreenPlaceholder(HubScreenRoute.Templates, "Экран в разработке")
@Composable
private fun HistoryScreenPlaceholder() = ScreenPlaceholder(HubScreenRoute.History, "Экран в разработке")
@Composable
private fun IntegrationsScreenPlaceholder() = ScreenPlaceholder(HubScreenRoute.Integrations, "Экран в разработке")
