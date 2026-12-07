package com.minis.aiautomationhub.ui

import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import com.minis.aiautomationhub.script.ScriptDefinition
import com.minis.aiautomationhub.script.ScriptRepository
import com.minis.aiautomationhub.script.ScriptStatus

@Composable
fun HomeScreen(
    context: Context,
    onCreateScript: () -> Unit = {},
    onScriptClick: (ScriptDefinition) -> Unit = {},
    onTemplateClick: () -> Unit = {},
    onHistoryClick: () -> Unit = {},
) {
    val colors = hubColors()
    val typography = hubTypography()
    val repository = ScriptRepository.getInstance(context)

    val scripts by remember { mutableStateOf(repository.getScripts()) }

    val activeCount = scripts.count { it.status == ScriptStatus.RUNNING }
    val scheduledCount = scripts.count { it.status == ScriptStatus.QUEUED }
    val errorCount = scripts.count { it.status == ScriptStatus.FAILED }

    Column(modifier = Modifier.fillMaxSize()) {
        // Статус-бар
        commonStatusBar()

        // Основное полотно
        commonSheet {
            commonMarginalia("ЛИСТ 014 · ОПЕРАТИВНЫЙ · HUB/07")

            commonMasthead(
                title = "АВТОМАТИЗАЦИЯ",
                subtitle = "СИСТЕМА В СЕТИ · 3 СЦЕНАРИЯ АКТИВНЫ"
            )

            // Блок следующего запуска
            commonRunBlock(
                label = "Следующий запуск",
                number = "№ 014-А",
                time = "14:32",
                suffix = "через 18 мин",
                name = "Ежедневный отчёт в Telegram",
                meta = "schedule · ежедневно 14:30 · 6 шагов · предыдущий 14:30 ✓",
                steps = listOf(
                    RouteStep("API", commonIcons.routeApi, done = true, active = true),
                    RouteStep("AI", commonIcons.routeAi, done = true),
                    RouteStep("TG", commonIcons.routeTg, done = true),
                    RouteStep("ЖУРН", commonIcons.routeJournal, done = false)
                ),
                onRunNow = {},
                onOpenScenario = {}
            )

            // Телеметрия
            commonTelemetryBlock(
                items = listOf(
                    TelemetryItem("12", "запусков сегодня"),
                    TelemetryItem("98.2%", "успешных запусков", lime = true),
                    TelemetryItem("2.4s", "среднее время"),
                    TelemetryItem("0", "ошибок за сутки")
                ),
                sparkPoints = listOf(40f, 36f, 39f, 30f, 33f, 21f, 26f, 18f, 22f, 12f, 17f, 9f, 13f)
            )

            // Индекс сценариев
            commonIndexBlock(
                title = "Сценарии",
                linkLabel = "все 07 →",
                scripts = scripts,
                onScriptClick = onScriptClick
            )
        }

        // Фиксированный док
        commonDock(
            items = listOf(
                DockItem(icon = commonIcons.dockPulse, label = "Пульс", active = true),
                DockItem(icon = commonIcons.dockRoutes, label = "Маршруты", active = false),
                DockItem(icon = commonIcons.dockJournal, label = "Журнал", active = false),
                DockItem(icon = commonIcons.dockIntegrations, label = "Интеграции", active = false),
                DockItem(icon = commonIcons.dockSettings, label = "Настройки", active = false)
            )
        )
    }
}
