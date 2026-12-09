package com.minis.aiautomationhub.ui

import android.content.Context
import androidx.compose.foundation.clickable
import com.minis.aiautomationhub.ui.hubColors
import com.minis.aiautomationhub.ui.hubTypography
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
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import com.minis.aiautomationhub.script.ScriptDefinition
import com.minis.aiautomationhub.script.ScriptRepository
import com.minis.aiautomationhub.script.ScriptStatus
import com.minis.aiautomationhub.ui.RouteStep
import com.minis.aiautomationhub.ui.CommonIcons

@Composable
fun ScenarioDetailScreen(
    context: Context,
    scenarioId: String,
    onExportLog: () -> Unit = {},
) {
    val colors = hubColors()
    val typography = hubTypography()
    val repository = ScriptRepository.getInstance(context)

    val scripts by remember { mutableStateOf(repository.getScripts()) }

    // Находим сценарий по ID
    val currentScript by remember { mutableStateOf(scripts.firstOrNull { it.id == scenarioId }) }

    Column(modifier = Modifier.fillMaxSize()) {
        // Статус-бар
        commonStatusBar()

        // Основное полотно
        commonSheet {
            commonMarginalia("ЛИСТ 014 · СЦЕНАРИЙ №$scenarioId · HUB/07")

            commonMasthead(
                title = currentScript?.name ?: "Сценарий",
                subtitle = "${currentScript?.steps?.size ?: 0} ШАГОВ · ЕЖЕДНЕВНО 14:30"
            )

            // Параметры шагов
            commonIndexBlock(
                title = "Параметры шагов",
                linkLabel = "изменить →",
                scripts = scripts.take(6),
                onScriptClick = {}
            )

            // Лог последнего запуска
            commonRunBlock(
                label = "Лог последнего запуска",
                number = "14:32",
                time = "",
                suffix = "",
                name = "Статус: успешно",
                meta = "длительность 7.5с · ошибок 0",
                steps = listOf(
                    RouteStep("API", commonIcons.routeApi, done = true, active = true),
                    RouteStep("AI", commonIcons.routeAi, done = true, active = true),
                    RouteStep("TG", commonIcons.routeTg, done = true, active = true),
                    RouteStep("LOG", commonIcons.routeJournal, done = true, active = true),
                    RouteStep("WAIT", commonIcons.routeClock, done = true, active = true),
                    RouteStep("END", commonIcons.routeCheck, done = true, active = true)
                ),
                onRunNow = {},
                onOpenScenario = {}
            )

            // Лог выполнения
            commonEmptyState(
                title = "Выполнение",
                subtitle = "[14:32:01] HTTP GET /api/v1/status → 200 OK (2.1s)\n[14:32:03] AI summarize → 450 токенов (4.2s)\n[14:32:07] Telegram sendMessage → delivered (0.8s)\n[14:32:08] Запись в журнал → OK (0.3s)\n[14:32:08] Завершение → код 0 (0.1s)"
            )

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
                    Icon(
                        imageVector = commonIcons.routeCheck,
                        contentDescription = null
                    )
                    Text(text = "ЭКСПОРТ ЛОГА →", style = typography.monoMedium, color = colors.onSurface)
                }
            }
        }

        // Фиксированный док
        commonDock(
            items = listOf(
                DockItem(icon = commonIcons.dockPulse, label = "Пульс", active = false),
                DockItem(icon = commonIcons.dockRoutes, label = "Маршруты", active = false),
                DockItem(icon = commonIcons.dockJournal, label = "Журнал", active = true),
                DockItem(icon = commonIcons.dockIntegrations, label = "Интеграции", active = false),
                DockItem(icon = commonIcons.dockSettings, label = "Настройки", active = false)
            )
        )
    }
}
