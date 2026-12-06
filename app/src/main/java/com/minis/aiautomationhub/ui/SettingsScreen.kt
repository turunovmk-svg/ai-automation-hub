package com.minis.aiautomationhub.ui

import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp

/**
 * Settings backed by app-local preferences. Features without an implemented runtime
 * integration are deliberately not presented as working controls.
 */
@Composable
fun SettingsScreen(
    context: Context,
    onAccountClick: () -> Unit = {},
    onThemeChange: (Boolean) -> Unit = {},
    onLocalAiClick: () -> Unit = {}
) {
    val colors = hubColors()
    val typography = hubTypography()
    val prefs = remember(context) {
        context.getSharedPreferences("ai_automation_hub_settings", Context.MODE_PRIVATE)
    }
    val systemDarkTheme = isSystemInDarkTheme()
    var darkTheme by remember { mutableStateOf(prefs.getBoolean("dark_theme", systemDarkTheme)) }
    var notifications by remember { mutableStateOf(prefs.getBoolean("notifications_enabled", true)) }
    var confirmDelete by remember { mutableStateOf(prefs.getBoolean("confirm_delete", true)) }
    var backgroundRuns by remember { mutableStateOf(prefs.getBoolean("background_runs", true)) }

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
                title = "Тёмная тема",
                subtitle = "Применить тёмное оформление",
                icon = Icons.Default.DarkMode,
                trailing = {
                    Switch(checked = darkTheme, onCheckedChange = {
                        darkTheme = it
                        prefs.edit().putBoolean("dark_theme", it).apply()
                        onThemeChange(it)
                    })
                }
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
        item { SectionHeader("Локальный ИИ") }
        item {
            PreferenceRow(
                title = "Локальная модель llama.cpp",
                subtitle = "Выбрать GGUF-модель и открыть диагностику в этом приложении",
                icon = Icons.Default.Settings,
                onClick = onLocalAiClick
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
                subtitle = "AI Automation Hub · локальное выполнение сценариев",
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
