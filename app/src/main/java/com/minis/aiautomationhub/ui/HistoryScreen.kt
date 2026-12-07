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
        commonStatusBar()

        // Основное полотно
        commonSheet {
            commonMarginalia("ЛИСТ 014 · ЖУРНАЛ · HUB/07")

            commonMasthead(
                title = "Журнал",
                subtitle = "ПОСЛЕДНИЕ ЗАПУСКИ · 24 ЧАСА"
            )

            // Индекс записей
            commonIndexBlock(
                title = "Записи",
                linkLabel = "фильтр →",
                scripts = scripts,
                onScriptClick = onScriptClick
            )

            // Детали запуска
            commonRunBlock(
                label = "Детали запуска",
                number = "№ 014-А",
                time = "14:32",
                suffix = "длительность 2.4s",
                name = "Отчёт в Telegram",
                meta = "запущен 14:32 · статус: успешно",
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
                title = "Лог выполнения",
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
                    androidx.compose.material.icons.filled.Save(Icons.Default, contentDescription = null, tint = colors.onSurface)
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
