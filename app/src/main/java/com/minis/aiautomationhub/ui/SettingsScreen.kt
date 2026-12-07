package com.minis.aiautomationhub.ui

import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.fillMaxSize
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
    onAccountClick: () -> Unit = {},
) {
    val colors = hubColors()
    val typography = hubTypography()
    val repository = ScriptRepository.getInstance(context)

    val scripts by remember { mutableStateOf(repository.getScripts()) }

    Column(modifier = Modifier.fillMaxSize()) {
        // Статус-бар
        commonStatusBar()

        // Основное полотно
        commonSheet {
            commonMarginalia("ЛИСТ 014 · НАСТРОЙКИ · HUB/07")

            commonMasthead(
                title = "Настройки",
                subtitle = "ОБЩИЕ · ИСПОЛНЕНИЕ · АККАУНТ"
            )

            // Основные настройки
            commonIndexBlock(
                title = "Основные",
                linkLabel = "все →",
                scripts = listOf(
                    scriptRow("01", "Тема оформления", "Системная · светлая / тёмная", IndexStatus.Ok, commonIcons.theme, active = true),
                    scriptRow("02", "Уведомления", "Push · разрешены", IndexStatus.Ok, commonIcons.bell, active = true),
                    scriptRow("03", "Язык интерфейса", "Русский · ISO 639-1", IndexStatus.Ok, commonIcons.language, active = true),
                    scriptRow("04", "Таймаут шага", "15 сек · по умолчанию", IndexStatus.Ok, commonIcons.clock, active = true),
                ),
                onScriptClick = {}
            )

            // Исполнение
            commonRunBlock(
                label = "Исполнение",
                number = "движок",
                time = "",
                suffix = "",
                name = "Фоновый запуск",
                meta = "сценарии выполняются даже когда приложение свёрнуто",
                steps = listOf(
                    RouteStep("ON", commonIcons.routeCheck, done = true, active = true),
                    RouteStep("ON", commonIcons.routeCheck, done = true, active = true),
                    RouteStep("OFF", commonIcons.routeLock, done = false, active = false)
                ),
                onRunNow = onBackgroundEnable,
                onOpenScenario = {}
            )

            commonEmptyState(
                title = "Фоновый режим",
                subtitle = "Требуется разрешение на работу в фоне. Без него сценарии с расписанием могут не сработать."
            )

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
            commonIndexBlock(
                title = "Аккаунт",
                linkLabel = "войти →",
                scripts = listOf(
                    scriptRow("05", "Синхронизация", "облако · выключена", IndexStatus.Warn, commonIcons.sync, active = false),
                    scriptRow("06", "Сбросить кэш", "хранилище · 0 КБ", IndexStatus.Ok, commonIcons.trash, active = true),
                ),
                onScriptClick = {}
            )
        }

        // Фиксированный док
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
}

// =============================================================================
// Вспомогательные модели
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
