package com.minis.aiautomationhub.ui

import android.content.Context
import android.content.ComponentName
import android.content.Intent
import android.provider.Settings
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import com.minis.aiautomationhub.script.ScriptTransfer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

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

    var scripts by remember { mutableStateOf(repository.getScripts()) }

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
    var transferMessage by remember { mutableStateOf<String?>(null) }
    var pendingExportJson by remember { mutableStateOf<String?>(null) }
    var importPreview by remember { mutableStateOf<List<ScriptDefinition>?>(null) }
    var importError by remember { mutableStateOf<String?>(null) }
    var importingScripts by remember { mutableStateOf(false) }
    var accessibilityEnabled by remember { mutableStateOf(isAccessibilityServiceEnabled(context)) }

    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri: Uri? ->
        val json = pendingExportJson
        if (uri != null && json != null) {
            scope.launch {
                val saved = withContext(Dispatchers.IO) {
                    runCatching {
                        context.contentResolver.openOutputStream(uri, "wt")?.bufferedWriter(Charsets.UTF_8)?.use {
                            it.write(json)
                        } ?: error("Unable to open export destination")
                    }.isSuccess
                }
                transferMessage = if (saved) "Экспорт сценариев сохранён." else "Ошибка: не удалось записать файл экспорта."
                pendingExportJson = null
            }
        } else {
            pendingExportJson = null
        }
    }
    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                val parsed = withContext(Dispatchers.IO) {
                    runCatching {
                        val input = context.contentResolver.openInputStream(uri)
                            ?: error("Unable to open import source")
                        input.bufferedReader(Charsets.UTF_8).use { reader ->
                            val text = StringBuilder()
                            val buffer = CharArray(8192)
                            while (true) {
                                val count = reader.read(buffer)
                                if (count < 0) break
                                require(text.length + count <= ScriptTransfer.MAX_IMPORT_CHARS) {
                                    "Import document exceeds size limit"
                                }
                                text.append(buffer, 0, count)
                            }
                            ScriptTransfer.parse(text.toString())
                        }
                    }
                }
                parsed.onSuccess { imported ->
                    importError = null
                    importPreview = imported
                }.onFailure {
                    importPreview = null
                    importError = null
                    transferMessage = "Ошибка: файл не удалось проверить. Проверьте формат, размер и структуру JSON."
                }
            }
        }
    }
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
                title = "Настройки",
                subtitle = "ОБЩИЕ · ИСПОЛНЕНИЕ · АККАУНТ"
            )

            SettingRow(
                label = "Llama Diagnostic · Проверка системы",
                value = "Открыть диагностику",
                onClick = onDiagnosticsClick
            )

            // --- Основные настройки ---
            SettingsSection(title = "Основные")

            SettingRow(
                label = "Тема оформления",
                value = when (themeMode) {
                    "light" -> "Светлая"
                    "dark" -> "Тёмная"
                    else -> "Системная"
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
                label = "Уведомления",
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
                value = if (experienceMode == "professional") "Профессиональный" else "Простой",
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
            SettingsSection(title = "Исполнение")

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

            // --- Безопасный перенос сценариев ---
            SettingsSection(title = "Импорт и экспорт")

            SettingRow(
                label = "Экспорт сценариев",
                value = if (scripts.isEmpty()) "нет сценариев" else "${scripts.size} шт. · JSON",
                onClick = {
                    if (scripts.isEmpty()) {
                        transferMessage = "Нет сценариев для экспорта."
                    } else {
                        runCatching { ScriptTransfer.export(scripts) }
                            .onSuccess { json ->
                                pendingExportJson = json
                                exportLauncher.launch("ai-automation-hub-scripts.json")
                            }
                            .onFailure {
                                transferMessage = "Ошибка: сценарии не удалось подготовить к экспорту."
                            }
                    }
                }
            )
            SettingRow(
                label = "Импорт сценариев",
                value = "выбрать JSON",
                onClick = { importLauncher.launch(arrayOf("application/json", "text/json", "text/plain")) }
            )
            Text(
                text = "Импорт сначала проверяется и показывается для подтверждения. Существующие сценарии не перезаписываются; при конфликте импорт отклоняется целиком.",
                style = typography.monoSmall,
                color = colors.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = HubSpacing.screenPadding, vertical = 6.dp)
            )
            transferMessage?.let { message ->
                Text(
                    text = message,
                    style = typography.monoSmall,
                    color = if (message.startsWith("Ошибка")) colors.error else colors.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = HubSpacing.screenPadding, vertical = 6.dp)
                )
            }

            // --- Дополнительно ---
            SettingsSection(title = "Дополнительно")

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
            SettingsSection(title = "Аккаунт")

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
                DockItem(icon = commonIcons.dockPulse, label = "Пульс", active = false),
                DockItem(icon = commonIcons.dockRoutes, label = "Маршруты", active = false),
                DockItem(icon = commonIcons.dockJournal, label = "Журнал", active = false),
                DockItem(icon = commonIcons.dockIntegrations, label = "Интеграции", active = false),
                DockItem(icon = commonIcons.dockSettings, label = "Настройки", active = true)
            )
        )
    }
    
    importPreview?.let { imported ->
        val invalidIds = imported.filterNot { it.id.matches(Regex("^[A-Za-z0-9_.:-]{1,128}$")) }
        val invalidNames = imported.filter { it.name.isBlank() }
        val conflicts = imported.filter { repository.getScriptById(it.id) != null }
        val canImport = conflicts.isEmpty() && invalidIds.isEmpty() && invalidNames.isEmpty()
        AlertDialog(
            onDismissRequest = { importPreview = null },
            containerColor = colors.surface,
            title = { Text("Проверить импорт", color = colors.onSurface, style = typography.titleLarge) },
            text = {
                Column {
                    Text(
                        text = "Найдено сценариев: ${imported.size}. Будут добавлены новые сценарии; существующие данные не перезаписываются.",
                        color = colors.onSurfaceVariant,
                        style = typography.bodyMedium
                    )
                    Text(
                        text = imported.take(5).joinToString("\n") {
                            "• " + it.name.take(80) + if (it.name.length > 80) "…" else ""
                        } + if (imported.size > 5) "\n… и ещё ${imported.size - 5}" else "",
                        color = colors.onSurface,
                        style = typography.bodyMedium,
                        modifier = Modifier.padding(top = 8.dp)
                    )
                    if (conflicts.isNotEmpty()) {
                        Text(
                            text = "Конфликт ID: ${conflicts.take(5).joinToString { it.id.take(40) }}. Импорт целиком заблокирован, чтобы не потерять данные.",
                            color = colors.error,
                            style = typography.bodyMedium,
                            modifier = Modifier.padding(top = 8.dp)
                        )
                    }
                    if (invalidIds.isNotEmpty()) {
                        Text(
                            text = "Некорректный ID у ${invalidIds.size} сценариев. Импорт целиком заблокирован.",
                            color = colors.error,
                            style = typography.bodyMedium,
                            modifier = Modifier.padding(top = 8.dp)
                        )
                    }
                    if (invalidNames.isNotEmpty()) {
                        Text(
                            text = "Пустое название у ${invalidNames.size} сценариев. Заполните названия и повторите экспорт; импорт целиком заблокирован.",
                            color = colors.error,
                            style = typography.bodyMedium,
                            modifier = Modifier.padding(top = 8.dp)
                        )
                    }
                    importError?.let { Text(it, color = colors.error, style = typography.bodySmall) }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = canImport && !importingScripts,
                    onClick = {
                        if (!importingScripts) {
                            importingScripts = true
                            scope.launch {
                                val saved = withContext(Dispatchers.IO) {
                                    runCatching {
                                        repository.saveScriptsBatch(imported, overwrite = false)
                                    }.getOrDefault(false)
                                }
                                if (saved) {
                                    scripts = repository.getScripts()
                                    transferMessage = "Импорт завершён: добавлено сценариев — ${imported.size}."
                                    importPreview = null
                                    importError = null
                                } else {
                                    importError = "Ошибка: сценарии не сохранены. Данные не были подтверждены как импортированные."
                                }
                                importingScripts = false
                            }
                        }
                    }
                ) { Text(if (importingScripts) "Сохранение…" else "Добавить", color = if (canImport) colors.plot else colors.onSurfaceVariant) }
            },
            dismissButton = {
                TextButton(onClick = { importPreview = null }) {
                    Text("Отмена", color = colors.onSurfaceVariant)
                }
            }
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
                    Text("Отмена", color = colors.onSurfaceVariant)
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