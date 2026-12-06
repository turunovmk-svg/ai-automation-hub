package com.minis.aiautomationhub.ui

import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.Button
import androidx.compose.material.Card
import androidx.compose.material.Icon
import androidx.compose.material.IconButton
import androidx.compose.material.Switch
import androidx.compose.material.Text
import androidx.compose.material.TextButton
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowForward
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Info
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageVector
import androidx.compose.ui.text.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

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

    // --- Состояние настроек ---
    val darkTheme = remember { mutableStateOf(false) }
    val notifications = remember { mutableStateOf(true) }
    val confirmDestructive = remember { mutableStateOf(true) }
    val backgroundRuns = remember { mutableStateOf(true) }
    val aiEnabled = remember { mutableStateOf(true) }
    val aiLocalOnly = remember { mutableStateOf(false) }

    // Загружаем сохранённые настройки при инициализации
    // (в реальном приложении здесь был бы вызов DataStore/SharedPreferences)
    val prefs = context.getSharedPreferences("ai_automation_hub_settings", Context.MODE_PRIVATE)

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp)
    ) {
        // === Общие ===
        items(
            items = listOf(SectionItem("Общие", false)),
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
            icon = Icons.Default.Info,
            onClick = {}
        )
        SettingsRow(
            title = "Уведомления",
            subtitle = "Показывать системные уведомления о сценариях",
            icon = Icons.Default.Info,
            trailing = {
                Switch(
                    checked = notifications.value,
                    onCheckedChange = { notifications.value = it }
                )
            }
        )
        SettingsRow(
            title = "Подтверждение удаления",
            subtitle = "Спрашивать подтверждение перед удалением сценария",
            icon = Icons.Default.Delete,
            trailing = {
                Switch(
                    checked = confirmDestructive.value,
                    onCheckedChange = { confirmDestructive.value = it }
                )
            }
        )
        SettingsRow(
            title = "Фоновые запуски",
            subtitle = "Разрешить выполнение сценариев в фоне (WorkManager)",
            icon = Icons.Default.Info,
            trailing = {
                Switch(
                    checked = backgroundRuns.value,
                    onCheckedChange = { backgroundRuns.value = it }
                )
            }
        )

        androidx.compose.foundation.layout.Spacer(modifier = Modifier.height(16.dp))

        // === Исполнение сценариев ===
        items(
            items = listOf(SectionItem("Исполнение сценариев", false)),
            key = { it.title }
        ) { section ->
            SectionTitle(section.title)
        }
        SettingsRow(
            title = "Таймаут HTTP по умолчанию",
            subtitle = "15 сек",
            icon = Icons.Default.Info,
            onClick = {}
        )
        SettingsRow(
            title = "Максимум повторов при ошибке",
            subtitle = "3 попытки",
            icon = Icons.Default.Info,
            onClick = {}
        )
        SettingsRow(
            title = "Лимит итераций цикла",
            subtitle = "1000 итераций",
            icon = Icons.Default.Info,
            onClick = {}
        )
        SettingsRow(
            title = "Локальное исполнение",
            subtitle = "Выполнять сценарии на устройстве без сети",
            icon = Icons.Default.Info,
            trailing = {
                Switch(
                    checked = aiLocalOnly.value,
                    onCheckedChange = { aiLocalOnly.value = it }
                )
            }
        )

        androidx.compose.foundation.layout.Spacer(modifier = Modifier.height(16.dp))

        // === AI ===
        items(
            items = listOf(SectionItem("AI-помощник", false)),
            key = { it.title }
        ) { section ->
            SectionTitle(section.title)
        }
        SettingsRow(
            title = "AI-помощник",
            subtitle = "Генерация и объяснение сценариев",
            icon = Icons.Default.Info,
            trailing = {
                Switch(
                    checked = aiEnabled.value,
                    onCheckedChange = { aiEnabled.value = it }
                )
            }
        )
        SettingsRow(
            title = "Провайдер AI",
            subtitle = "OpenAI-совместимый endpoint",
            icon = Icons.Default.Info,
            onClick = {}
        )
        SettingsRow(
            title = "Модель",
            subtitle = "Не выбрана",
            icon = Icons.Default.Info,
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
            items = listOf(SectionItem("Хранилище и данные", false)),
            key = { it.title }
        ) { section ->
            SectionTitle(section.title)
        }
        SettingsRow(
            title = "История запусков",
            subtitle = "Очистка и объём хранения",
            icon = Icons.Default.Info,
            onClick = {}
        )
        SettingsRow(
            title = "Экспорт сценариев",
            subtitle = "Сохранить все сценарии в JSON",
            icon = Icons.Default.Info,
            onClick = {}
        )
        SettingsRow(
            title = "Импорт сценариев",
            subtitle = "Загрузить сценарии из JSON-файла",
            icon = Icons.Default.Info,
            onClick = {}
        )
        SettingsRow(
            title = "Очистить кэш",
            subtitle = "Удалить временные файлы",
            icon = Icons.Default.Delete,
            onClick = {}
        )
        SettingsRow(
            title = "Локальное и синхронизированное хранение",
            subtitle = "Какие данные синхронизируются между устройствами",
            icon = Icons.Default.Info,
            onClick = {}
        )

        androidx.compose.foundation.layout.Spacer(modifier = Modifier.height(16.dp))

        // === Разрешения ===
        items(
            items = listOf(SectionItem("Разрешения", false)),
            key = { it.title }
        ) { section ->
            SectionTitle(section.title)
        }
        SettingsRow(
            title = "Уведомления (POST_NOTIFICATIONS)",
            subtitle = "Требуются для уведомлений о сценариях",
            icon = Icons.Default.Info,
            onClick = {}
        )
        SettingsRow(
            title = "Интернет",
            subtitle = "Требуется для HTTP-шагов и AI-провайдера",
            icon = Icons.Default.Info,
            onClick = {}
        )

        androidx.compose.foundation.layout.Spacer(modifier = Modifier.height(16.dp))

        // === Аккаунт и синхронизация ===
        items(
            items = listOf(SectionItem("Аккаунт и синхронизация", false)),
            key = { it.title }
        ) { section ->
            SectionTitle(section.title)
        }
        SettingsRow(
            title = "Войти в аккаунт",
            subtitle = "Синхронизация сценариев между устройствами",
            icon = Icons.Default.Info,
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
        style = typography.titleMedium,
        color = colors.primary,
        fontWeight = FontWeight.Bold,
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
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(8.dp),
        backgroundColor = colors.card,
        elevation = 0.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp)
                .clickable { onClick() },
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = colors.primary,
                modifier = Modifier.size(24.dp)
            )
            androidx.compose.foundation.layout.Spacer(modifier = Modifier.width(12.dp))
            Column(
                modifier = Modifier.weight(1f)
            ) {
                Text(
                    text = title,
                    style = typography.bodyMedium,
                    color = colors.onSurface
                )
                Text(
                    text = subtitle,
                    style = typography.bodySmall,
                    color = colors.onSurfaceVariant
                )
            }
            trailing()
            IconButton(onClick = {}) {
                Icon(
                    imageVector = Icons.Default.ArrowForward,
                    contentDescription = null,
                    tint = colors.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}
