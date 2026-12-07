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
fun RoutesScreen(
    context: Context,
    onScriptClick: (ScriptDefinition) -> Unit = {},
    onCreateScript: () -> Unit = {},
    onSaveRoute: () -> Unit = {},
    onAddStep: () -> Unit = {},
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
            commonMarginalia("ЛИСТ 014 · МАРШРУТЫ · HUB/07")

            commonMasthead(
                title = "Маршруты",
                subtitle = "ВИЗУАЛЬНЫЙ РЕДАКТОР ШАГОВ"
            )

            // Индекс сценариев
            commonIndexBlock(
                title = "Сценарии",
                linkLabel = "все 05 →",
                scripts = scripts,
                onScriptClick = onScriptClick
            )

            // Редактор шагов (route)
            commonRunBlock(
                label = "Редактор шагов",
                number = "сценарий №01",
                time = "14:32",
                suffix = "пройден · 6 шагов",
                name = "Отчёт в Telegram",
                meta = "последнее выполнение 14:30",
                steps = listOf(
                    RouteStep("API", commonIcons.routeApi, done = true, active = true),
                    RouteStep("AI", commonIcons.routeAi, done = true),
                    RouteStep("TG", commonIcons.routeTg, done = true),
                    RouteStep("ЖУРН", commonIcons.routeJournal, done = false)
                ),
                onRunNow = {},
                onOpenScenario = {}
            )

            // Пустое состояние редактора
            commonEmptyState(
                title = "Редактор шагов",
                subtitle = "Перетащите узлы, измените порядок или добавьте новый шаг. Сохранение фиксирует граф автоматически.",
                icon = commonIcons.dockPulse
            )

            Button(
                onClick = onSaveRoute,
                modifier = Modifier.fillMaxWidth().height(HubComponent.buttonHeight),
                colors = androidx.compose.material3.ButtonDefaults.buttonColors(
                    containerColor = colors.plot,
                    contentColor = colors.plotInverse
                ),
                shape = HubShape.none
            ) {
                Row(horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                    androidx.compose.material.icons.filled.Save(Icons.Default, contentDescription = null, tint = colors.plotInverse)
                    Text(text = "СОХРАНИТЬ МАРШРУТ", style = typography.monoMedium, color = colors.plotInverse)
                }
            }

            Button(
                onClick = onAddStep,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(HubComponent.ghostButtonHeight)
                    .padding(top = 10.dp),
                colors = androidx.compose.material3.ButtonDefaults.buttonColors(
                    containerColor = Color.Transparent
                ),
                shape = HubShape.none
            ) {
                Row(horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                    androidx.compose.material.icons.filled.Add(Icons.Default, contentDescription = null, tint = colors.onSurface)
                    Text(text = "ДОБАВИТЬ ШАГ →", style = typography.monoMedium, color = colors.onSurface)
                }
            }
        }

        // Фиксированный док
        commonDock(
            items = listOf(
                DockItem(icon = commonIcons.dockPulse, label = "Пульс", active = false),
                DockItem(icon = commonIcons.dockRoutes, label = "Маршруты", active = true),
                DockItem(icon = commonIcons.dockJournal, label = "Журнал", active = false),
                DockItem(icon = commonIcons.dockIntegrations, label = "Интеграции", active = false),
                DockItem(icon = commonIcons.dockSettings, label = "Настройки", active = false)
            )
        )
    }
}
