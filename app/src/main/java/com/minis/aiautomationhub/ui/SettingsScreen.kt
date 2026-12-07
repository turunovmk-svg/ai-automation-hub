package com.minis.aiautomationhub.ui

import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import com.minis.aiautomationhub.script.ScriptDefinition
import com.minis.aiautomationhub.script.ScriptRepository
import com.minis.aiautomationhub.script.ScriptStatus

@Composable
fun SettingsScreen(
    context: Context,
    onThemeChange: () -> Unit = {},
    onNotificationsToggle: (Boolean) -> Unit = {},
    onLanguageChange: () -> Unit = {},
    onTimeoutChange: () -> Unit = {},
    onBackgroundEnable: () -> Unit = {},
    onSyncToggle: (Boolean) -> Unit = {},
    onClearCache: () -> Unit = {},
) {
    val colors = hubColors()
    val typography = hubTypography()
    val repository = ScriptRepository.getInstance(context)

    val scripts by remember { mutableStateOf(repository.getScripts()) }

    Column(modifier = Modifier.fillMaxSize()) {
        // Статус-бар
        StatusBar()

        // Основное полотно
        Sheet {
            Marginalia()

            Masthead(
                title = "Настройки",
                subtitle = "ОБЩИЕ · ИСПОЛНЕНИЕ · АККАУНТ"
            )

            // Основные настройки
            IndexBlock(
                title = "Основные",
                linkLabel = "все →",
                scripts = listOf(
                    scriptRow("01", "Тема оформления", "Системная · светлая / тёмная", IndexStatus.Ok, icons.theme, active = true),
                    scriptRow("02", "Уведомления", "Push · разрешены", IndexStatus.Ok, icons.bell, active = true),
                    scriptRow("03", "Язык интерфейса", "Русский · ISO 639-1", IndexStatus.Ok, icons.language, active = true),
                    scriptRow("04", "Таймаут шага", "15 сек · по умолчанию", IndexStatus.Ok, icons.clock, active = true),
                ),
                onScriptClick = {}
            )

            // Исполнение
            RunBlock(
                label = "Исполнение",
                number = "движок",
                time = "",
                suffix = "",
                name = "Фоновый запуск",
                meta = "сценарии выполняются даже когда приложение свёрнуто",
                steps = listOf(
                    RouteStep("ON", icons.routeCheck, done = true, active = true),
                    RouteStep("ON", icons.routeCheck, done = true, active = true),
                    RouteStep("OFF", icons.routeLock, done = false, active = false)
                ),
                onRunNow = onBackgroundEnable,
                onOpenScenario = {}
            )

            BackgroundEmptyState()

            Button(
                onClick = onBackgroundEnable,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(HubComponent.ghostButtonHeight),
                colors = androidx.compose.material3.ButtonDefaults.buttonColors(
                    containerColor = Color.Transparent
                ),
                shape = HubShape.none
            ) {
                Row(horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                    androidx.compose.material.icons.filled.PlayArrow(Icons.Default, contentDescription = null, tint = colors.onSurface)
                    Text(text = "РАЗРЕШИТЬ ФОН →", style = typography.monoMedium, color = colors.onSurface)
                }
            }

            // Аккаунт
            IndexBlock(
                title = "Аккаунт",
                linkLabel = "войти →",
                scripts = listOf(
                    scriptRow("05", "Синхронизация", "облако · выключена", IndexStatus.Warn, icons.sync, active = false),
                    scriptRow("06", "Сбросить кэш", "хранилище · 0 КБ", IndexStatus.Ok, icons.trash, active = true),
                ),
                onScriptClick = {}
            )
        }

        // Фиксированный док
        Dock(
            items = listOf(
                DockItem(icon = icons.dockPulse, label = "Пульс", active = false),
                DockItem(icon = icons.dockRoutes, label = "Маршруты", active = false),
                DockItem(icon = icons.dockJournal, label = "Журнал", active = false),
                DockItem(icon = icons.dockIntegrations, label = "Интеграции", active = false),
                DockItem(icon = icons.dockSettings, label = "Настройки", active = true)
            )
        )
    }
}

// =============================================================================
// Вспомогательные компоненты для SettingsScreen
// =============================================================================

@Composable
private fun BackgroundEmptyState() {
    val colors = hubColors()
    val typography = hubTypography()
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 20.dp, start = HubSpacing.screenPadding, end = HubSpacing.screenPadding)
    ) {
        androidx.compose.material.icons.filled.GridView(
            Icons.Default,
            contentDescription = null,
            tint = colors.onSurfaceVariant,
            modifier = Modifier.size(26.dp)
        )
        androidx.compose.foundation.layout.Spacer(modifier = Modifier.height(10.dp))
        Text(
            text = "Фоновый режим",
            style = typography.headlineLarge.copy(fontSize = 14.sp, fontWeight = androidx.compose.ui.text.FontWeight.W600),
            color = colors.onSurfaceVariant
        )
        androidx.compose.foundation.layout.Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = "Требуется разрешение на работу в фоне. Без него сценарии с расписанием могут не сработать.",
            style = typography.monoSmall,
            color = colors.onSurfaceVariant,
            lineHeight = 1.6f
        )
    }
}

// =============================================================================
// Вспомогательные модели и иконки
// =============================================================================

private fun scriptRow(
    num: String,
    name: String,
    meta: String,
    status: IndexStatus,
    icon: androidx.compose.ui.graphics.ImageVector,
    active: Boolean = false
): ScriptDefinition {
    return ScriptDefinition(
        id = num,
        name = name,
        steps = emptyList(),
        status = when (status) {
            IndexStatus.Ok -> ScriptStatus.RUNNING
            IndexStatus.Error -> ScriptStatus.FAILED
            IndexStatus.Warn -> ScriptStatus.QUEUED
        },
        version = 1,
        layout = null
    )
}

private object icons {
    val routeApi = androidx.compose.material.icons.filled.Link
    val routeAi = androidx.compose.material.icons.filled.AutoAwesome
    val routeTg = androidx.compose.material.icons.filled.Send
    val routeJournal = androidx.compose.material.icons.filled.History
    val routeLock = androidx.compose.material.icons.filled.Lock
    val routeCheck = androidx.compose.material.icons.filled.CheckCircle
    val dockPulse = androidx.compose.material.icons.filled.GridView
    val dockRoutes = androidx.compose.material.icons.filled.List
    val dockJournal = androidx.compose.material.icons.filled.History
    val dockIntegrations = androidx.compose.material.icons.filled.AutoAwesome
    val dockSettings = androidx.compose.material.icons.filled.Settings
    val theme = androidx.compose.material.icons.filled.BrightnessAuto
    val bell = androidx.compose.material.icons.filled.Notification
    val language = androidx.compose.material.icons.filled.Language
    val clock = androidx.compose.material.icons.filled.AccessTime
    val sync = androidx.compose.material.icons.filled.Sync
    val trash = androidx.compose.material.icons.filled.Delete
}
