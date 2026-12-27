package com.minis.aiautomationhub.ui

import android.content.Context
import android.content.ComponentName
import android.content.Intent
import android.provider.Settings
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.minis.aiautomationhub.android.AutomationAccessibilityService
import androidx.compose.foundation.background
import com.minis.aiautomationhub.ui.hubColors
import com.minis.aiautomationhub.ui.hubTypography
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Switch
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.minis.aiautomationhub.script.ScriptDefinition
import com.minis.aiautomationhub.script.ScriptRepository
import com.minis.aiautomationhub.script.ScriptStatus

/**
 * Экран «Настройки».
 *
 * Значения читаются из SharedPreferences("ai_automation_hub_settings")
 * — те же ключи, которые пишут обработчики в AppNavigator
 * (cycleTheme / setNotificationsEnabled / cycleLanguage / cycleTimeout / toggleBackground).
 */
@Composable
fun SettingsScreen(
    context: Context,
    onThemeChange: () -> Unit = {},
    onNotificationsToggle: (Boolean) -> Unit = {},
    onLanguageChange: () -> Unit = {},
    onTimeoutChange: () -> Unit = {},
    onBackgroundEnable: (Boolean) -> Unit = {},
    onSyncToggle: suspend (Boolean) -> String? = { null },
    onClearCache: () -> Boolean = { false },
    onAccountClick: () -> Unit = {},
    onSecretsClick: () -> Unit = {},
    onSchedulesClick: () -> Unit = {},
    onConfirmationsClick: () -> Unit = {},
    onDiagnosticsClick: () -> Unit = {},
) {
    val colors = hubColors()
    val typography = hubTypography()
    val repository = ScriptRepository.getInstance(context)

    val scripts by remember { mutableStateOf(repository.getScripts()) }

    // Реальные значения настроек из SharedPreferences
    val prefs = remember {
        context.getSharedPreferences("ai_automation_hub_settings", Context.MODE_PRIVATE)
    }
    var themeMode by remember { mutableStateOf(prefs.getString("theme_mode", "system") ?: "system") }
    var notificationsEnabled by remember { mutableStateOf(prefs.getBoolean("notifications_enabled", true)) }
    var language by remember { mutableStateOf(prefs.getString("language", "ru") ?: "ru") }
    var timeoutSec by remember { mutableStateOf(prefs.getInt("step_timeout_sec", 15)) }
    var backgroundEnabled by remember { mutableStateOf(prefs.getBoolean("background_enabled", false)) }
    var experienceMode by remember { mutableStateOf(prefs.getString("experience_mode", "simple") ?: "simple") }
    var pendingConfirmations by remember { mutableStateOf(repository.listPendingConfirmations().count { it.confirmed == null }) }
    val scope = rememberCoroutineScope()
    var syncing by remember { mutableStateOf(false) }
    var syncMessage by remember { mutableStateOf<String?>(null) }
    var backgroundMessage by remember { mutableStateOf<String?>(null) }
    var showClearHistoryConfirm by remember { mutableStateOf(false) }
    var clearHistoryMessage by remember { mutableStateOf<String?>(null) }
    var accessibilityEnabled by remember { mutableStateOf(isAccessibilityServiceEnabled(context)) }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                accessibilityEnabled = isAccessibilityServiceEnabled(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        // Статус-бар
        commonStatusBar()

        // Основное полотно
        commonSheet(scrollable = true) {
            commonMarginalia("ЛИСТ 014 · НАСТРОЙКИ · HUB/07")

            commonMasthead(
                title = stringResource(R.string.settings_title),
                subtitle = "ОБЩИЕ · ИСПОЛНЕНИЕ · АККАУНТ"
            )

            SettingRow(
                label = "Llama Diagnostic · Проверка системы",
                value = "Открыть диагностику",
                onClick = onDiagnosticsClick
            )

            // --- Основные настройки ---
            SettingsSection(title = stringResource(R.string.settings_section_general))

            SettingRow(
                label = "Тема оформления",
                value = when (themeMode) {
                    "light" -> stringResource(R.string.settings_theme_light_label)
                    "dark" -> stringResource(R.string.settings_theme_dark_label)
                    else -> stringResource(R.string.settings_theme_system_label)
                },
                onClick = {
                    themeMode = when (themeMode) {
                        "system" -> "light"
                        "light" -> "dark"
                        else -> "system"
                    }
                    onThemeChange()
                }
            )

            SwitchRow(
                label = stringResource(R.string.settings_notifications),
                value = notificationsEnabled,
                onChange = { enabled ->
                    notificationsEnabled = enabled
                    onNotificationsToggle(enabled)
                }
            )

            // TASK K: полная локализация вне объёма итерации; не имитируем
            // поддержку — честно показываем единственный доступный язык.
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = HubSpacing.screenPadding, top = 14.dp, end = HubSpacing.screenPadding, bottom = 14.dp)
            ) {
                Text(
                    text = "Язык интерфейса",
                    style = typography.bodyLarge,
                    color = colors.onSurface
                )
                Text(
                    text = "Русский (единственный доступный)",
                    style = typography.monoSmall,
                    color = colors.onSurfaceVariant,
                    modifier = Modifier.padding(top = 2.dp)
                )
            }

            SettingRow(
                label = "Макс. HTTP-таймаут",
                value = "$timeoutSec сек",
                onClick = {
                    timeoutSec = when (timeoutSec) {
                        15 -> 30
                        30 -> 60
                        else -> 15
                    }
                    onTimeoutChange()
                }
            )
            Text(
                text = "Ограничивает длительность каждого HTTP-запроса сверху; если у шага задан меньший таймаут, он сохраняется.",
                style = typography.monoSmall,
                color = colors.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = HubSpacing.screenPadding, vertical = 6.dp)
            )

            // --- Режим интерфейса: один движок, разная глубина управления ---
            SettingsSection(title = "Режим работы")

            SettingRow(
                label = "Режим интерфейса",
                value = if (experienceMode == "professional") stringResource(R.string.settings_experience_professional) else stringResource(R.string.settings_experience_simple),
                onClick = {
                    experienceMode = if (experienceMode == "simple") "professional" else "simple"
                    prefs.edit().putString("experience_mode", experienceMode).commit()
                }
            )
            Text(
                text = if (experienceMode == "simple") {
                    "Простой режим скрывает часть технических элементов редактора. Сценарии и движок остаются теми же; переключиться можно здесь в любой момент."
                } else {
                    "Профессиональный режим показывает схему, связи, расширенные типы шагов и импорт/экспорт сценариев."
                },
                style = typography.monoSmall,
                color = colors.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = HubSpacing.screenPadding, vertical = 6.dp)
            )

            // --- Исполнение ---
            SettingsSection(title = stringResource(R.string.settings_section_execution))

            SwitchRow(
                label = "Фоновый запуск",
                value = backgroundEnabled,
                onChange = { enabled ->
                    try {
                        onBackgroundEnable(enabled)
                        backgroundEnabled = enabled
                        backgroundMessage = null
                    } catch (_: Exception) {
                        backgroundMessage = "Ошибка: настройку фонового выполнения не удалось применить."
                    }
                }
            )
            backgroundMessage?.let { message ->
                Text(
                    text = message,
                    style = typography.monoSmall,
                    color = colors.error,
                    modifier = Modifier.padding(horizontal = HubSpacing.screenPadding, vertical = 4.dp)
                )
            }
            Text(
                text = if (backgroundEnabled) {
                    "Фоновые расписания разрешены. Точность запуска зависит от Android и режима энергосбережения."
                } else {
                    "Фоновые сценарии приостановлены. Настроенные расписания сохранятся и возобновятся после включения."
                },
                style = typography.monoSmall,
                color = colors.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = HubSpacing.screenPadding, vertical = 6.dp)
            )
            SettingRow(
                label = "Управление Android-приложениями",
                value = if (accessibilityEnabled) "служба включена" else "нужно разрешение",
                onClick = {
                    runCatching {
                        context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                    }
                }
            )
            Text(
                text = if (accessibilityEnabled) {
                    "Служба выполняет только явно настроенные действия и проверяет, что целевое приложение на переднем плане."
                } else {
                    "Для шагов управления другими приложениями включите AI Automation Hub в системных настройках специальных возможностей."
                },
                style = typography.monoSmall,
                color = colors.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = HubSpacing.screenPadding, vertical = 6.dp)
            )
            if (repository.isBackendAuthenticated()) {
                SettingRow(
                    label = "Синхронизировать сценарии",
                    value = if (syncing) "выполняется…" else "выполнить сейчас",
                    onClick = {
                        if (!syncing) {
                            syncing = true
                            scope.launch {
                                syncMessage = try {
                                    onSyncToggle(true) ?: "Синхронизация не вернула результат."
                                } catch (_: Exception) {
                                    "Ошибка: синхронизация не завершена. Проверьте подключение и аккаунт."
                                } finally {
                                    syncing = false
                                }
                            }
                        }
                    }
                )
                syncMessage?.let { message ->
                    Text(
                        text = message,
                        style = typography.monoSmall,
                        color = if (message.startsWith("Ошибка")) colors.error else colors.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = HubSpacing.screenPadding, vertical = 6.dp)
                    )
                }
            } else {
                SettingRow(
                    label = "Синхронизация сценариев",
                    value = "нужен вход",
                    onClick = onAccountClick
                )
            }

            // --- Дополнительно ---
            SettingsSection(title = stringResource(R.string.settings_section_advanced))

            SettingRow(
                label = "Секреты {{secret:NAME}}",
                value = "управление",
                onClick = onSecretsClick
            )
            SettingRow(
                label = "Расписания сценариев",
                value = "WorkManager",
                onClick = onSchedulesClick
            )

            // --- Аккаунт ---
            SettingsSection(title = stringResource(R.string.settings_section_account))

            SettingRow(
                label = "Подтверждения",
                value = if (pendingConfirmations > 0) "ожидают: $pendingConfirmations" else "нет",
                onClick = onConfirmationsClick
            )

            SettingRow(
                label = "Аккаунт и синхронизация",
                value = if (repository.isBackendAuthenticated()) "авторизован" else "не авторизован",
                onClick = onAccountClick
            )

            SettingRow(
                label = "Очистить историю выполнения",
                value = "только записи запусков",
                onClick = { showClearHistoryConfirm = true }
            )
            clearHistoryMessage?.let { message ->
                Text(
                    text = message,
                    style = typography.monoSmall,
                    color = if (message.startsWith("Ошибка")) colors.error else colors.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = HubSpacing.screenPadding, vertical = 6.dp)
                )
            }
        }

        commonDock(
            items = listOf(
                DockItem(icon = commonIcons.dockPulse, label = stringResource(R.string.dock_pulse), active = false),
                DockItem(icon = commonIcons.dockRoutes, label = stringResource(R.string.dock_routes), active = false),
                DockItem(icon = commonIcons.dockJournal, label = stringResource(R.string.dock_journal), active = false),
                DockItem(icon = commonIcons.dockIntegrations, label = stringResource(R.string.dock_integrations), active = false),
                DockItem(icon = commonIcons.dockSettings, label = stringResource(R.string.dock_settings), active = true)
            )
        )
    }
    
    if (showClearHistoryConfirm) {
        AlertDialog(
            onDismissRequest = { showClearHistoryConfirm = false },
            containerColor = colors.surface,
            title = { Text("Очистить историю выполнения?", color = colors.onSurface, style = typography.titleLarge) },
            text = {
                Text(
                    "Удалятся только записи о запусках. Сценарии, секреты, расписания и настройки останутся на устройстве.",
                    color = colors.onSurfaceVariant,
                    style = typography.bodyMedium
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    val cleared = runCatching { onClearCache() }.getOrDefault(false)
                    clearHistoryMessage = if (cleared) "История выполнения очищена." else "Ошибка: историю выполнения не удалось полностью очистить."
                    showClearHistoryConfirm = false
                }) { Text("Очистить", color = colors.error) }
            },
            dismissButton = {
                TextButton(onClick = { showClearHistoryConfirm = false }) {
                    Text(stringResource(R.string.common_cancel), color = colors.onSurfaceVariant)
                }
            }
        )
    }

}

/** Заголовок секции настроек. */
private fun isAccessibilityServiceEnabled(context: Context): Boolean {
    val expected = ComponentName(context, AutomationAccessibilityService::class.java).flattenToString()
    val enabledServices = Settings.Secure.getString(
        context.contentResolver,
        Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
    ).orEmpty()
    return enabledServices.split(':').any { flattened ->
        ComponentName.unflattenFromString(flattened)?.flattenToString() == expected
    }
}

@Composable
private fun SettingsSection(title: String) {
    val colors = hubColors()
    val typography = hubTypography()
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = HubSpacing.screenPadding, top = 20.dp, end = HubSpacing.screenPadding)
    ) {
        Text(
            text = title.uppercase(),
            style = typography.monoMedium,
            color = colors.plot,
            modifier = Modifier.padding(bottom = 6.dp)
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(colors.outlineVariant)
        )
    }
}

/** Строка настройки с текущим значением. */
@Composable
private fun SettingRow(
    label: String,
    value: String,
    onClick: () -> Unit
) {
    val colors = hubColors()
    val typography = hubTypography()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() }
            .padding(start = HubSpacing.screenPadding, top = 14.dp, end = HubSpacing.screenPadding, bottom = 14.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = typography.bodyLarge,
            color = colors.onSurface,
            modifier = Modifier.weight(1f)
        )
        Text(
            text = value,
            style = typography.monoMedium,
            color = colors.plot,
            modifier = Modifier.padding(start = 12.dp)
        )
    }
}

/** Строка-переключатель. */
@Composable
private fun SwitchRow(
    label: String,
    value: Boolean,
    onChange: (Boolean) -> Unit
) {
    val colors = hubColors()
    val typography = hubTypography()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = HubSpacing.screenPadding, top = 14.dp, end = HubSpacing.screenPadding, bottom = 14.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = typography.bodyLarge,
            color = colors.onSurface,
            modifier = Modifier.weight(1f)
        )
        Switch(
            checked = value,
            onCheckedChange = onChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = colors.plotInverse,
                checkedTrackColor = colors.plot,
                uncheckedTrackColor = colors.surfaceElevated
            )
        )
    }
}