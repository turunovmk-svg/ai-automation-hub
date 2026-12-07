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
        StatusBar()

        // Основное полотно
        Sheet {
            Marginalia()

            Masthead(
                title = "Маршруты",
                subtitle = "ВИЗУАЛЬНЫЙ РЕДАКТОР ШАГОВ"
            )

            // Индекс сценариев
            IndexBlock(
                title = "Сценарии",
                linkLabel = "все 05 →",
                scripts = scripts,
                onScriptClick = onScriptClick
            )

            // Редактор шагов (route)
            RunBlock(
                label = "Редактор шагов",
                number = "сценарий №01",
                time = "14:32",
                suffix = "пройден · 6 шагов",
                name = "Отчёт в Telegram",
                meta = "последнее выполнение 14:30",
                steps = listOf(
                    RouteStep("API", icons.routeApi, done = true, active = true),
                    RouteStep("AI", icons.routeAi, done = true),
                    RouteStep("TG", icons.routeTg, done = true),
                    RouteStep("ЖУРН", icons.routeJournal, done = false)
                ),
                onRunNow = {},
                onOpenScenario = {}
            )

            // Пустое состояние редактора
            EditorEmptyState()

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
        Dock(
            items = listOf(
                DockItem(icon = icons.dockPulse, label = "Пульс", active = false),
                DockItem(icon = icons.dockRoutes, label = "Маршруты", active = true),
                DockItem(icon = icons.dockJournal, label = "Журнал", active = false),
                DockItem(icon = icons.dockIntegrations, label = "Интеграции", active = false),
                DockItem(icon = icons.dockSettings, label = "Настройки", active = false)
            )
        )
    }
}

// =============================================================================
// Вспомогательные компоненты для RoutesScreen
// =============================================================================

@Composable
private fun EditorEmptyState() {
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
            text = "Редактор шагов",
            style = typography.headlineLarge.copy(fontSize = 14.sp, fontWeight = androidx.compose.ui.text.FontWeight.W600),
            color = colors.onSurfaceVariant
        )
        androidx.compose.foundation.layout.Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = "Перетащите узлы, измените порядок или добавьте новый шаг. Сохранение фиксирует граф автоматически.",
            style = typography.monoSmall,
            color = colors.onSurfaceVariant,
            lineHeight = 1.6f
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
    val dockPulse = androidx.compose.material.icons.filled.GridView
    val dockRoutes = androidx.compose.material.icons.filled.List
    val dockJournal = androidx.compose.material.icons.filled.History
    val dockIntegrations = androidx.compose.material.icons.filled.AutoAwesome
    val dockSettings = androidx.compose.material.icons.filled.Settings
}
