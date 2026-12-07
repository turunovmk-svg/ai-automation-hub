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
fun HistoryScreen(
    context: Context,
    onScriptClick: (ScriptDefinition) -> Unit = {},
    onExportLog: () -> Unit = {},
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
                title = "Журнал",
                subtitle = "ПОСЛЕДНИЕ ЗАПУСКИ · 24 ЧАСА"
            )

            // Индекс записей
            IndexBlock(
                title = "Записи",
                linkLabel = "фильтр →",
                scripts = scripts,
                onScriptClick = onScriptClick
            )

            // Детали запуска
            RunBlock(
                label = "Детали запуска",
                number = "№ 014-А",
                time = "14:32",
                suffix = "длительность 2.4s",
                name = "Отчёт в Telegram",
                meta = "запущен 14:32 · статус: успешно",
                steps = listOf(
                    RouteStep("API", icons.routeApi, done = true, active = true),
                    RouteStep("AI", icons.routeAi, done = true),
                    RouteStep("TG", icons.routeTg, done = true),
                    RouteStep("LOG", icons.routeJournal, done = true),
                    RouteStep("WAIT", icons.routeClock, done = true),
                    RouteStep("END", icons.routeCheck, done = true)
                ),
                onRunNow = {},
                onOpenScenario = {}
            )

            // Лог выполнения
            LogEmptyState()

            Button(
                onClick = onExportLog,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(HubComponent.ghostButtonHeight),
                colors = androidx.compose.material3.ButtonDefaults.buttonColors(
                    containerColor = Color.Transparent
                ),
                shape = HubShape.none
            ) {
                Row(horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                    androidx.compose.material.icons.filled.Save(Icons.Default, contentDescription = null, tint = colors.onSurface)
                    Text(text = "ЭКСПОРТ ЛОГА →", style = typography.monoMedium, color = colors.onSurface)
                }
            }
        }

        // Фиксированный док
        Dock(
            items = listOf(
                DockItem(icon = icons.dockPulse, label = "Пульс", active = false),
                DockItem(icon = icons.dockRoutes, label = "Маршруты", active = false),
                DockItem(icon = icons.dockJournal, label = "Журнал", active = true),
                DockItem(icon = icons.dockIntegrations, label = "Интеграции", active = false),
                DockItem(icon = icons.dockSettings, label = "Настройки", active = false)
            )
        )
    }
}

// =============================================================================
// Вспомогательные компоненты для HistoryScreen
// =============================================================================

@Composable
private fun LogEmptyState() {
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
            text = "Лог выполнения",
            style = typography.headlineLarge.copy(fontSize = 14.sp, fontWeight = androidx.compose.ui.text.FontWeight.W600),
            color = colors.onSurfaceVariant
        )
        androidx.compose.foundation.layout.Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = "[14:32:01] HTTP GET /api/v1/status → 200 OK (2.1s)\n[14:32:03] AI summarize → 450 токенов (4.2s)\n[14:32:07] Telegram sendMessage → delivered (0.8s)\n[14:32:08] Запись в журнал → OK (0.3s)\n[14:32:08] Завершение → код 0 (0.1s)",
            style = typography.monoSmall,
            color = colors.onSurfaceVariant,
            lineHeight = 1.8f
        )
    }
}

// =============================================================================
// Иконки (заглушки Material; заменить на кастомные SVG из HTML)
// =============================================================================

private object icons {
    val routeApi = androidx.compose.material.icons.filled.Link
    val routeAi = androidx.compose.material.icons.filled.AutoAwesome
    val routeTg = androidx.compose.material.icons.filled.Send
    val routeJournal = androidx.compose.material.icons.filled.History
    val routeClock = androidx.compose.material.icons.filled.AccessAlarm
    val routeCheck = androidx.compose.material.icons.filled.CheckCircle
    val dockPulse = androidx.compose.material.icons.filled.GridView
    val dockRoutes = androidx.compose.material.icons.filled.List
    val dockJournal = androidx.compose.material.icons.filled.History
    val dockIntegrations = androidx.compose.material.icons.filled.AutoAwesome
    val dockSettings = androidx.compose.material.icons.filled.Settings
}
