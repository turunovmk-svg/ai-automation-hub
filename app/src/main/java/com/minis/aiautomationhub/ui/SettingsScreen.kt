package com.minis.aiautomationhub.ui

import android.content.Context
import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.Switch
import androidx.compose.material3.TextButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.compose.ui.platform.LocalLifecycleOwner

/**
 * Settings backed by app-local preferences. Features without an implemented runtime
 * integration are deliberately not presented as working controls.
 */
@Composable
fun SettingsScreen(
    context: Context,
    onAccountClick: () -> Unit = {},
    onThemeChange: (ThemeMode) -> Unit = {},
    onLocalAiClick: () -> Unit = {}
) {
    val colors = hubColors()
    val typography = hubTypography()
    val prefs = remember(context) {
        context.getSharedPreferences("ai_automation_hub_settings", Context.MODE_PRIVATE)
    }
    val appVersion = remember(context) {
        runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName
        }.getOrNull() ?: "неизвестна"
    }
    val systemDarkTheme = isSystemInDarkTheme()
    var themeMode by remember {
        mutableStateOf(
            prefs.getString("theme_mode", null)?.let {
                runCatching { ThemeMode.valueOf(it) }.getOrNull()
            } ?: if (!prefs.contains("dark_theme")) ThemeMode.System
                else if (prefs.getBoolean("dark_theme", systemDarkTheme)) ThemeMode.Dark else ThemeMode.Light
        )
    }
    var notifications by remember { mutableStateOf(prefs.getBoolean("notifications_enabled", true)) }
    var confirmDelete by remember { mutableStateOf(prefs.getBoolean("confirm_delete", true)) }
    var backgroundRuns by remember { mutableStateOf(prefs.getBoolean("background_runs", true)) }
    var notificationPermissionGranted by remember {
        mutableStateOf(
            Build.VERSION.SDK_INT < 33 ||
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        )
    }
    var notificationPermissionStatus by remember { mutableStateOf<String?>(null) }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                notificationPermissionGranted = Build.VERSION.SDK_INT < 33 ||
                    ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        notificationPermissionGranted = granted
        notificationPermissionStatus = if (granted) "Разрешение уведомлений выдано." else "Разрешение отклонено; системные уведомления могут не показываться."
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        item {
            Text("Настройки", style = typography.headlineSmall, color = colors.onSurface)
            Text(
                "Параметры приложения и выполнения сценариев",
                style = typography.bodyMedium,
                color = colors.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp, bottom = 16.dp)
            )
        }
        item { SectionHeader("Внешний вид") }
        item {
            PreferenceRow(
                title = "Тема приложения",
                subtitle = "Системная, светлая или тёмная",
                icon = Icons.Default.DarkMode,
                trailing = {
                    Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                        listOf(
                            ThemeMode.System to "Авто",
                            ThemeMode.Light to "Свет",
                            ThemeMode.Dark to "Тёмн."
                        ).forEach { (mode, label) ->
                            TextButton(
                                onClick = {
                                    themeMode = mode
                                    prefs.edit().putString("theme_mode", mode.name).apply()
                                    if (mode == ThemeMode.System) {
                                        prefs.edit().remove("dark_theme").apply()
                                    } else {
                                        prefs.edit().putBoolean("dark_theme", mode == ThemeMode.Dark).apply()
                                    }
                                    onThemeChange(mode)
                                },
                                enabled = themeMode != mode
                            ) { Text(label, style = typography.labelSmall) }
                        }
                    }
                }
            )
        }
        item {
            PreferenceRow(
                title = "Язык интерфейса",
                subtitle = "Русский · единственный доступный язык в этой версии",
                icon = Icons.Default.Language
            )
        }
        item { SectionHeader("Выполнение") }
        item {
            PreferenceRow(
                title = "Фоновые запуски",
                subtitle = "Разрешить ручной запуск сценариев в фоне через WorkManager",
                icon = Icons.Default.PowerSettingsNew,
                trailing = {
                    Switch(checked = backgroundRuns, onCheckedChange = {
                        backgroundRuns = it
                        prefs.edit().putBoolean("background_runs", it).apply()
                    })
                }
            )
        }
        item {
            PreferenceRow(
                title = "Подтверждать удаление",
                subtitle = "Показывать подтверждение перед удалением сценария",
                icon = Icons.Default.Delete,
                trailing = {
                    Switch(checked = confirmDelete, onCheckedChange = {
                        confirmDelete = it
                        prefs.edit().putBoolean("confirm_delete", it).apply()
                    })
                }
            )
        }
        item {
            PreferenceRow(
                title = "Уведомления",
                subtitle = "Разрешить сценариям показывать системные уведомления",
                icon = Icons.Default.Notifications,
                trailing = {
                    Switch(checked = notifications, onCheckedChange = {
                        notifications = it
                        prefs.edit().putBoolean("notifications_enabled", it).apply()
                    })
                }
            )
        }
        item {
            PreferenceRow(
                title = "Разрешение Android для уведомлений",
                subtitle = if (Build.VERSION.SDK_INT < 33) "На этой версии Android отдельное разрешение не требуется."
                    else if (notificationPermissionGranted) "Разрешение выдано."
                    else "Запрос показывается только после нажатия; можно оставить выключенным.",
                icon = Icons.Default.Notifications,
                trailing = {
                    Button(
                        onClick = {
                            if (Build.VERSION.SDK_INT < 33) {
                                notificationPermissionGranted = true
                                notificationPermissionStatus = "На этой версии Android разрешение не требуется."
                            } else if (ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) {
                                notificationPermissionGranted = true
                                notificationPermissionStatus = "Разрешение уже выдано."
                            } else {
                                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            }
                        },
                        enabled = !notificationPermissionGranted
                    ) { Text(if (notificationPermissionGranted) "Выдано" else "Разрешить") }
                }
            )
        }
        notificationPermissionStatus?.let { status ->
            item { Text(status, style = typography.bodySmall, color = colors.onSurfaceVariant) }
        }
        item { SectionHeader("Локальный ИИ") }
        item {
            PreferenceRow(
                title = "Локальная модель llama.cpp",
                subtitle = "Выбрать GGUF-модель и открыть диагностику в этом приложении",
                icon = Icons.Default.Settings,
                onClick = onLocalAiClick
            )
        }
        item { SectionHeader("Безопасность и приватность") }
        item {
            Text(
                "Обычные сценарии выполняются локально. Сеть используется шагами HTTP/браузера, подключёнными интеграциями или удалённым AI после отдельного согласия. Системное распознавание речи может обрабатывать аудио отдельно от локальной модели. Секреты интеграций хранятся в защищённом хранилище Android. В зависимости от версии WebView cookies вкладок изолируются или используют общий профиль; режим показан в браузере, там же можно очистить данные. Фоновые запуски и уведомления можно отключить выше.",
                style = typography.bodySmall,
                color = colors.onSurfaceVariant,
                modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)
            )
        }
        item { SectionHeader("Аккаунт и данные") }
        item {
            PreferenceRow(
                title = "Аккаунт и синхронизация",
                subtitle = "Вход и синхронизация между устройствами",
                icon = Icons.Default.Person,
                onClick = onAccountClick
            )
        }
        item {
            PreferenceRow(
                title = "О приложении",
                subtitle = "AI Automation Hub · версия $appVersion · локальное выполнение сценариев",
                icon = Icons.Default.Info
            )
        }
        item {
            Text(
                "API-ключи и сетевые интеграции должны быть настроены отдельно. Не вводите секреты в обычные поля или журналы.",
                style = typography.bodySmall,
                color = colors.onSurfaceVariant,
                modifier = Modifier.padding(top = 16.dp, bottom = 24.dp)
            )
        }
    }
}

@Composable
private fun SectionHeader(text: String) {
    val colors = hubColors()
    val typography = hubTypography()
    Text(
        text = text,
        style = typography.titleMedium,
        color = colors.primary,
        modifier = Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 4.dp)
    )
}

@Composable
private fun PreferenceRow(
    title: String,
    subtitle: String,
    icon: ImageVector,
    trailing: @Composable () -> Unit = {},
    onClick: (() -> Unit)? = null
) {
    val colors = hubColors()
    val typography = hubTypography()
    ListItem(
        modifier = if (onClick != null) Modifier.fillMaxWidth().clickable(onClick = onClick) else Modifier.fillMaxWidth(),
        leadingContent = {
            Icon(imageVector = icon, contentDescription = null, tint = colors.primary)
        },
        headlineContent = {
            Text(text = title, style = typography.bodyMedium, color = colors.onSurface)
        },
        supportingContent = {
            Text(text = subtitle, style = typography.bodySmall, color = colors.onSurfaceVariant)
        },
        trailingContent = trailing,
        colors = androidx.compose.material3.ListItemDefaults.colors(
            containerColor = colors.card,
            headlineColor = colors.onSurface,
            supportingColor = colors.onSurfaceVariant,
            leadingIconColor = colors.primary,
            trailingIconColor = colors.onSurfaceVariant
        )
    )
}
