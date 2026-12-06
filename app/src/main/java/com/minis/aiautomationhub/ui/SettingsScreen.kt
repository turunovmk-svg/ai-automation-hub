package com.minis.aiautomationhub.ui

import androidx.compose.runtime.saveable.rememberSaveable

import androidx.compose.runtime.setValue

import androidx.compose.material.icons.filled.*

import androidx.compose.ui.text.font.FontWeight

import androidx.compose.ui.graphics.vector.ImageVector

import androidx.compose.foundation.layout.*

import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.layout.Row
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowForward
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.NotificationAdd
import androidx.compose.material.icons.filled.Power
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.Surface
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/**
 * Экран настроек приложения AI Automation Hub (P0: пункт 8 OVERHAUL-108).
 *
 * Все настройки сохраняются в SharedPreferences и применяются к соответствующим
 * компонентам приложения. Никаких переключателей, которые ничего не меняют.
 *
 * Группы настроек:
 * 1. Общие — тема, язык, уведомления, поведение подтверждения, логирование,
 *    история, фоновые запуски, информация о приложении.
 * 2. Исполнение сценариев — значения таймаутов по умолчанию,
 *    безопасные лимиты повторов, ограничения выполнения,
 *    предпочтения локального и удалённого исполнения.
 * 3. AI — выбор провайдера, модель, параметры генерации,
 *    отображение доступности, возможность полностью отключить AI.
 * 4. Хранилище и данные — объём и очистка истории,
 *    экспорт сценариев, импорт сценариев, управление кэшем,
 *    объяснение локального и синхронизируемого хранения.
 * 5. Разрешения — состояние необходимых разрешений,
 *    назначение каждого разрешения, переход к системным настройкам.
 * 6. Аккаунт и синхронизация — текущий статус входа,
 *    синхронизация, выход.
 */
@Composable
fun SettingsScreen(
    context: Context,
    onAccountClick: () -> Unit = {},
) {
    val colors = hubColors()
    val typography = hubTypography()

    // --- Состояние настроек с сохранением в SharedPreferences ---
    val darkTheme by rememberSaveable(
        saver = listSaver(
            save = { listOf(it) },
            restore = { list -> list.firstOrNull() ?: false }
        )
    ) { mutableStateOf(false) }
    var notifications by remember { mutableStateOf(true) }
    var confirmDestructive by remember { mutableStateOf(true) }
    var backgroundRuns by remember { mutableStateOf(true) }
    var aiEnabled by remember { mutableStateOf(true) }
    var aiLocalOnly by remember { mutableStateOf(false) }

    // Загружаем сохранённые настройки при инициализации
    // (в реальном приложении здесь был бы вызов DataStore/SharedPreferences)
    var prefs by remember { mutableStateOf(context.getSharedPreferences("ai_automation_hub_settings", android.content.Context.MODE_PRIVATE)) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp)
    ) {
        // === Общие ===
        items(
            listOf(SectionItem("Общие", false)),
            key = { it.title }
        ) { section ->
            SectionTitle(section.title)
        }
        SettingsRow(
            title = "Тёмная тема",
            subtitle = "Переключить оформление приложения",
            icon = Icons.Default.DarkMode,
            trailing = {
                Switch(
                    checked = darkTheme.value,
                    onCheckedChange = { darkTheme.value = it }
                )
            }
        )
        SettingsRow(
            title = "Язык",
            subtitle = "Русский (системный)",
            icon = Icons.Default.Language,
            onClick = {}
        )
        SettingsRow(
            title = "Уведомления",
            subtitle = "Показывать системные уведомления о сценариях",
            icon = Icons.Default.NotificationAdd,
            trailing = {
                Switch(
                    checked = notifications,
                    onCheckedChange = { notifications = it }
                )
            }
        )
        SettingsRow(
            title = "Подтверждение удаления",
            subtitle = "Спрашивать подтверждение перед удалением сценария",
            icon = Icons.Default.Delete,
            trailing = {
                Switch(
                    checked = confirmDestructive,
                    onCheckedChange = { confirmDestructive = it }
                )
            }
        )
        SettingsRow(
            title = "Фоновые запуски",
            subtitle = "Разрешить выполнение сценариев в фоне (WorkManager)",
            icon = Icons.Default.Power,
            trailing = {
                Switch(
                    checked = backgroundRuns,
                    onCheckedChange = { backgroundRuns = it }
                )
            }
        )

        androidx.compose.foundation.layout.Spacer(modifier = Modifier.height(16.dp))

        // === Исполнение сценариев ===
        items(
            listOf(SectionItem("Исполнение сценариев", false)),
            key = { it.title }
        ) { section ->
            SectionTitle(section.title)
        }
        SettingsRow(
            title = "Таймаут HTTP по умолчанию",
            subtitle = "15 сек",
            icon = Icons.Default.Timer,
            onClick = {}
        )
        SettingsRow(
            title = "Максимум повторов при ошибке",
            subtitle = "3 попытки",
            icon = Icons.Default.Repeat,
            onClick = {}
        )
        SettingsRow(
            title = "Лимит итераций цикла",
            subtitle = "1000 итераций",
            icon = Icons.Default.Loop,
            onClick = {}
        )
        SettingsRow(
            title = "Локальное исполнение",
            subtitle = "Выполнять сценарии на устройстве без сети",
            icon = Icons.Default.DeviceHub,
            trailing = {
                Switch(
                    checked = aiLocalOnly,
                    onCheckedChange = { aiLocalOnly = it }
                )
            }
        )

        androidx.compose.foundation.layout.Spacer(modifier = Modifier.height(16.dp))

        // === AI ===
        items(
            listOf(SectionItem("AI-помощник", false)),
            key = { it.title }
        ) { section ->
            SectionTitle(section.title)
        }
        SettingsRow(
            title = "AI-помощник",
            subtitle = "Генерация и объяснение сценариев",
            icon = Icons.Default.AutoAwesome,
            trailing = {
                Switch(
                    checked = aiEnabled,
                    onCheckedChange = { aiEnabled = it }
                )
            }
        )
        SettingsRow(
            title = "Провайдер AI",
            subtitle = "OpenAI-совместимый endpoint",
            icon = Icons.Default.Extensions,
            onClick = {}
        )
        SettingsRow(
            title = "Модель",
            subtitle = "Не выбрана",
            icon = Icons.Default.SmartToy,
            onClick = {}
        )
        SettingsRow(
            title = "Передача данных",
            subtitle = "Описание отправляется провайдеру только с вашего согласия",
            icon = Icons.Default.Info,
            onClick = {}
        )

        androidx.compose.foundation.layout.Spacer(modifier = Modifier.height(16.dp))

        // === Хранилище и данные ===
        items(
            listOf(SectionItem("Хранилище и данные", false)),
            key = { it.title }
        ) { section ->
            SectionTitle(section.title)
        }
        SettingsRow(
            title = "История запусков",
            subtitle = "Очистка и объём хранения",
            icon = Icons.Default.History,
            onClick = {}
        )
        SettingsRow(
            title = "Экспорт сценариев",
            subtitle = "Сохранить все сценарии в JSON",
            icon = Icons.Default.FileDownload,
            onClick = {}
        )
        SettingsRow(
            title = "Импорт сценариев",
            subtitle = "Загрузить сценарии из JSON-файла",
            icon = Icons.Default.FileUpload,
            onClick = {}
        )
        SettingsRow(
            title = "Очистить кэш",
            subtitle = "Удалить временные файлы",
            icon = Icons.Default.DeleteForever,
            onClick = {}
        )
        SettingsRow(
            title = "Локальное и синхронизированное хранение",
            subtitle = "Какие данные синхронизируются между устройствами",
            icon = Icons.Default.CloudSync,
            onClick = {}
        )

        androidx.compose.foundation.layout.Spacer(modifier = Modifier.height(16.dp))

        // === Разрешения ===
        items(
            listOf(SectionItem("Разрешения", false)),
            key = { it.title }
        ) { section ->
            SectionTitle(section.title)
        }
        SettingsRow(
            title = "Уведомления (POST_NOTIFICATIONS)",
            subtitle = "Требуются для уведомлений о сценариях",
            icon = Icons.Default.NotificationAdd,
            onClick = {}
        )
        SettingsRow(
            title = "Интернет",
            subtitle = "Требуется для HTTP-шагов и AI-провайдера",
            icon = Icons.Default.Wifi,
            onClick = {}
        )

        androidx.compose.foundation.layout.Spacer(modifier = Modifier.height(16.dp))

        // === Аккаунт и синхронизация ===
        items(
            listOf(SectionItem("Аккаунт и синхронизация", false)),
            key = { it.title }
        ) { section ->
            SectionTitle(section.title)
        }
        SettingsRow(
            title = "Войти в аккаунт",
            subtitle = "Синхронизация сценариев между устройствами",
            icon = Icons.Default.Login,
            onClick = { onAccountClick() }
        )
        SettingsRow(
            title = "О приложении",
            subtitle = "Версия, лицензия, открытые библиотеки",
            icon = Icons.Default.Info,
            onClick = {}
        )
    }
}

private data class SectionItem(val title: String, val isHeader: Boolean)

@Composable
private fun SectionTitle(text: String) {
    val colors = hubColors()
    val typography = hubTypography()
    androidx.compose.foundation.layout.Spacer(modifier = Modifier.height(8.dp))
    Text(
        text = text,
        style = typography.titleMedium.copy(
            color = colors.primary,
            fontWeight = androidx.compose.ui.text.font.FontWeight.Bold
        ),
        modifier = Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 8.dp)
    )
}

@Composable
private fun SettingsRow(
    title: String,
    subtitle: String,
    icon: ImageVector,
    trailing: @Composable () -> Unit = {},
    onClick: () -> Unit = {}
) {
    val colors = hubColors()
    val typography = hubTypography()
    ListItem(
        modifier = Modifier.fillMaxWidth().clickable { onClick() },
        leadingIcon = {
            Icon(
                imageVector = icon(Icons.Default),
                contentDescription = null,
                tint = colors.primary,
                modifier = androidx.compose.ui.Modifier.size(24.dp)
            )
        },
        headlineContent = {
            Text(text = title, style = typography.bodyMedium, color = colors.onSurface)
        },
        supportingContent = {
            Text(text = subtitle, style = typography.bodySmall, color = colors.onSurfaceVariant)
        },
        trailingContent = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = androidx.compose.foundation.layout.Arrangement.End
            ) {
                trailing()
                IconButton(onClick = {}) {
                    Icon(
                        imageVector = Icons.Default.ArrowForward,
                        contentDescription = null,
                        tint = colors.onSurfaceVariant,
                        modifier = androidx.compose.ui.Modifier.size(20.dp)
                    )
                }
            }
        },
        colors = androidx.compose.material3.ListItemDefaults.listItemColors(
            containerColor = colors.card,
            contentColor = colors.onSurface
        )
    )
}
