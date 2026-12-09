package com.minis.aiautomationhub.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.background
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import com.minis.aiautomationhub.ui.hubColors
import com.minis.aiautomationhub.ui.hubTypography
import com.minis.aiautomationhub.ui.RouteStep
import com.minis.aiautomationhub.ui.CommonIcons
import com.minis.aiautomationhub.ui.HubComponent
import com.minis.aiautomationhub.ui.HubShape

@Composable
fun OnboardingScreen(
    onRunDemo: () -> Unit = {},
    onOpenScenario: () -> Unit = {},
    onSkip: () -> Unit = {},
) {
    val colors = hubColors()
    val typography = hubTypography()
    val context = LocalContext.current
    val settings = remember {
        context.getSharedPreferences("ai_automation_hub_settings", android.content.Context.MODE_PRIVATE)
    }
    var selectedExperience by remember {
        mutableStateOf(settings.getString("experience_mode", "simple") ?: "simple")
    }

    Column(modifier = Modifier.fillMaxSize()) {
        // Статус-бар
        commonStatusBar()

        // Основное полотно
        commonSheet(scrollable = true) {
            commonMarginalia("ЛИСТ 000 · ПУСК · HUB/07")

            commonMasthead(
                title = "Автоматизация с первого шага",
                subtitle = "ЛОКАЛЬНЫЙ ДЕМО-СЦЕНАРИЙ БЕЗ ВНЕШНИХ API"
            )

            Text(
                text = "ВЫБЕРИТЕ РЕЖИМ — ЕГО МОЖНО ПОМЕНЯТЬ ПОЗЖЕ",
                style = typography.monoSmall,
                color = colors.onSurfaceVariant,
                modifier = Modifier.padding(
                    start = HubSpacing.screenPadding,
                    top = 12.dp,
                    end = HubSpacing.screenPadding,
                    bottom = 6.dp
                )
            )
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = HubSpacing.screenPadding),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .background(
                            if (selectedExperience == "simple") colors.plot.copy(alpha = 0.14f) else colors.surfaceElevated,
                            RoundedCornerShape(2.dp)
                        )
                        .clickable {
                            selectedExperience = "simple"
                            settings.edit().putString("experience_mode", "simple").commit()
                        }
                        .padding(12.dp)
                ) {
                    Text("ПРОСТОЙ", style = typography.monoMedium, color = colors.onSurface)
                    Text(
                        "Начните с понятных шагов и подсказок.",
                        style = typography.bodySmall,
                        color = colors.onSurfaceVariant
                    )
                }
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .background(
                            if (selectedExperience == "professional") colors.plot.copy(alpha = 0.14f) else colors.surfaceElevated,
                            RoundedCornerShape(2.dp)
                        )
                        .clickable {
                            selectedExperience = "professional"
                            settings.edit().putString("experience_mode", "professional").commit()
                        }
                        .padding(12.dp)
                ) {
                    Text("ПРОФИ", style = typography.monoMedium, color = colors.onSurface)
                    Text(
                        "Схема, связи и расширенные настройки.",
                        style = typography.bodySmall,
                        color = colors.onSurfaceVariant
                    )
                }
            }

            // Блок демо-сценария
            commonRunBlock(
                label = "Демо-сценарий",
                number = "№ 000-Д",
                time = "14:32",
                suffix = "сейчас",
                name = "Проверка условия → уведомление",
                meta = "2 шага · переменная · условие · уведомление",
                steps = listOf(
                    RouteStep("VAR", commonIcons.routeApi, done = true, active = true),
                    RouteStep("IF", commonIcons.routeCheck, done = true, active = true)
                ),
                onRunNow = onRunDemo,
                onOpenScenario = onOpenScenario
            )

            // Что дальше — индекс без LazyColumn (фиксированные 4 строки)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = HubSpacing.screenPadding, top = 28.dp, end = HubSpacing.screenPadding)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Bottom
                ) {
                    Text(text = "Что дальше", style = typography.titleLarge, color = colors.onSurface)
                }

                onboardingRow("01", "Пульс системы", "запуски, ошибки, телеметрия", commonIcons.dockPulse)
                dividerRule()
                onboardingRow("02", "Маршруты", "создание и правка сценариев", commonIcons.dockRoutes)
                dividerRule()
                onboardingRow("03", "Журнал", "история всех запусков", commonIcons.dockJournal)
                dividerRule()
                onboardingRow("04", "Интеграции", "Telegram, AI, HTTP, почта", commonIcons.dockIntegrations)
            }

            Button(
                onClick = onRunDemo,
                modifier = Modifier.fillMaxWidth().height(HubComponent.buttonHeight),
                colors = ButtonDefaults.buttonColors(
                    containerColor = colors.plot,
                    contentColor = colors.plotInverse
                ),
                shape = HubShape.none
            ) {
                Row(horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = commonIcons.routeTg,
                        contentDescription = null
                    )
                    Text(text = "ЗАПУСТИТЬ ДЕМО", style = typography.monoMedium, color = colors.plotInverse)
                }
            }

            Button(
                onClick = onSkip,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(HubComponent.ghostButtonHeight)
                    .padding(top = 10.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = Color.Transparent
                ),
                shape = HubShape.none
            ) {
                Row(horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                    Text(text = "ПРОПУСТИТЬ →", style = typography.monoMedium, color = colors.onSurface)
                }
            }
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

// =============================================================================
// Локальные компоненты OnboardingScreen
// =============================================================================

@Composable
private fun onboardingRow(
    num: String,
    name: String,
    meta: String,
    icon: ImageVector
) {
    val colors = hubColors()
    val typography = hubTypography()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 15.dp, horizontal = 2.dp)
    ) {
        Text(
            text = num,
            style = typography.monoSmall,
            color = colors.onSurfaceVariant,
            modifier = Modifier.width(20.dp).padding(top = 2.dp)
        )

        Box(
            modifier = Modifier
                .size(38.dp)
                .background(colors.surfaceElevated, RoundedCornerShape(2.dp)),
            contentAlignment = Alignment.Center
        ) {
                    Icon(
                        imageVector = commonIcons.routeTg,
                        contentDescription = null
                    )
        }

        Column(modifier = Modifier.weight(1f).padding(horizontal = 13.dp)) {
            Text(
                text = name,
                style = typography.headlineLarge.copy(fontSize = 15.sp, fontWeight = FontWeight.W600),
                color = colors.onSurface,
                maxLines = 1
            )
            Text(
                text = meta,
                style = typography.monoSmall,
                color = colors.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun dividerRule() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(1.dp)
            .background(hubColors().outlineVariant)
    )
}
