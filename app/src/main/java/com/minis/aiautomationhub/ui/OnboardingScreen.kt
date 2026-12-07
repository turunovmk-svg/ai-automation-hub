package com.minis.aiautomationhub.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable

@Composable
fun OnboardingScreen(
    onRunDemo: () -> Unit = {},
    onSkip: () -> Unit = {},
) {
    val colors = hubColors()
    val typography = hubTypography()

    Column(modifier = Modifier.fillMaxSize()) {
        // Статус-бар
        commonStatusBar()

        // Основное полотно
        commonSheet {
            commonMarginalia("ЛИСТ 000 · ПУСК · HUB/07")

            commonMasthead(
                title = "Автоматизация с первого шага",
                subtitle = "ДЕМО-СЦЕНАРИЙ В ОДИН КЛИК"
            )

            // Блок демо-сценария
            commonRunBlock(
                label = "Демо-сценарий",
                number = "№ 000-Д",
                time = "14:32",
                suffix = "сейчас",
                name = "Проверка условия → уведомление",
                meta = "2 шага · HTTP-запрос · Telegram",
                steps = listOf(
                    RouteStep("API", commonIcons.routeApi, done = true, active = true),
                    RouteStep("TG", commonIcons.routeTg, done = true, active = true)
                ),
                onRunNow = onRunDemo,
                onOpenScenario = {}
            )

            // Что дальше — индекс без LazyColumn (фиксированные 4 строки)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = HubSpacing.screenPadding, top = 28.dp, end = HubSpacing.screenPadding)
                    .drawBehind {
                        val size = size
                        drawLine(color = colors.outline, start = androidx.compose.ui.graphics.Offset(0f, 0f), end = androidx.compose.ui.graphics.Offset(size.width, 0f), strokeWidth = 1f)
                    }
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
                colors = androidx.compose.material3.ButtonDefaults.buttonColors(
                    containerColor = colors.plot,
                    contentColor = colors.plotInverse
                ),
                shape = HubShape.none
            ) {
                Row(horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                    androidx.compose.material.icons.filled.PlayArrow(Icons.Default, contentDescription = null, tint = colors.plotInverse)
                    Text(text = "ЗАПУСТИТЬ ДЕМО", style = typography.monoMedium, color = colors.plotInverse)
                }
            }

            Button(
                onClick = onSkip,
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
// Локальные компоненты OnboardingScreen (копия общих элементов из HomeScreen)
// =============================================================================

@Composable
private fun onboardingRow(
    num: String,
    name: String,
    meta: String,
    icon: androidx.compose.ui.graphics.ImageVector
) {
    val colors = hubColors()
    val typography = hubTypography()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 15.dp, start = 2.dp, end = 2.dp)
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
                .drawBehind {
                    drawRoundRect(
                        color = colors.surfaceElevated,
                        cornerRadius = RoundedCornerShape(2.dp),
                        style = androidx.compose.ui.graphics.DrawStyle.Fill
                    )
                    drawRoundRect(
                        color = colors.outlineVariant,
                        strokeWidth = 1f,
                        style = androidx.compose.ui.graphics.DrawStyle.Stroke,
                        cornerRadius = RoundedCornerShape(2.dp)
                    )
                },
            contentAlignment = Alignment.Center
        ) {
            androidx.compose.material.icons.filled.PlayArrow(Icons.Default, contentDescription = null, tint = colors.onSurfaceVariant)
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
            .drawBehind { drawRect(color = hubColors().outlineVariant) }
    )
}
