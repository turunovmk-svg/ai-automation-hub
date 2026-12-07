package com.minis.aiautomationhub.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.runtime.Composable
import androidx.compose.ui.text.FontWeight

@Composable
fun OnboardingScreen(
    onRunDemo: () -> Unit = {},
    onSkip: () -> Unit = {},
) {
    val colors = hubColors()
    val typography = hubTypography()

    Column(modifier = Modifier.fillMaxSize()) {
        // Статус-бар
        onboardingStatusBar()

        // Основное полотно
        onboardingSheet {
            onboardingMarginalia()

            onboardingMasthead(
                title = "Автоматизация с первого шага",
                subtitle = "ДЕМО-СЦЕНАРИЙ В ОДИН КЛИК"
            )

            // Блок демо-сценария
            onboardingRunBlock(
                label = "Демо-сценарий",
                number = "№ 000-Д",
                time = "14:32",
                suffix = "сейчас",
                name = "Проверка условия → уведомление",
                meta = "2 шага · HTTP-запрос · Telegram",
                steps = listOf(
                    RouteStep("API", icons.routeApi, done = true, active = true),
                    RouteStep("TG", icons.routeTg, done = true, active = true)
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

                onboardingRow("01", "Пульс системы", "запуски, ошибки, телеметрия", icons.dockPulse)
                dividerRule()
                onboardingRow("02", "Маршруты", "создание и правка сценариев", icons.dockRoutes)
                dividerRule()
                onboardingRow("03", "Журнал", "история всех запусков", icons.dockJournal)
                dividerRule()
                onboardingRow("04", "Интеграции", "Telegram, AI, HTTP, почта", icons.dockIntegrations)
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
        onboardingDock(
            items = listOf(
                DockItem(icon = icons.dockPulse, label = "Пульс", active = true),
                DockItem(icon = icons.dockRoutes, label = "Маршруты", active = false),
                DockItem(icon = icons.dockJournal, label = "Журнал", active = false),
                DockItem(icon = icons.dockIntegrations, label = "Интеграции", active = false),
                DockItem(icon = icons.dockSettings, label = "Настройки", active = false)
            )
        )
    }
}

// =============================================================================
// Локальные компоненты OnboardingScreen (копия общих элементов из HomeScreen)
// =============================================================================

@Composable
private fun onboardingStatusBar() {
    val colors = hubColors()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 14.dp, start = 22.dp, end = 20.dp, bottom = 8.dp)
            .height(52.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = "09:41",
            style = typography.monoMedium,
            color = colors.onSurface
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            onboardingSignalDots()
            androidx.compose.foundation.layout.Spacer(modifier = Modifier.width(6.dp))
            onboardingBattery()
        }
    }
}

@Composable
private fun onboardingSignalDots() {
    val colors = hubColors()
    Row(verticalAlignment = Alignment.Bottom) {
        repeat(4) { i ->
            androidx.compose.foundation.layout.Spacer(modifier = Modifier.width(2.dp))
            androidx.compose.foundation.layout.Box(
                modifier = Modifier
                    .width(2.dp)
                    .height(when (i) { 0 -> 4.dp; 1 -> 6.dp; 2 -> 8.dp; 3 -> 11.dp; else -> 4.dp })
                    .drawBehind {
                        drawRect(color = colors.onSurface)
                    }
            )
        }
    }
}

@Composable
private fun onboardingBattery() {
    val colors = hubColors()
    Row(verticalAlignment = Alignment.CenterVertically) {
        androidx.compose.foundation.layout.Box(
            modifier = Modifier
                .width(24.dp)
                .height(12.dp)
                .drawBehind {
                    drawRoundRect(
                        color = Color.Transparent,
                        strokeWidth = 1.5f,
                        style = androidx.compose.ui.graphics.DrawStyle.Stroke,
                        cornerRadius = androidx.compose.ui.graphics.CornerRadius(2.dp)
                    )
                    val borderColor = colors.onSurface.copy(alpha = 0.5f)
                    drawRoundRect(
                        color = borderColor,
                        strokeWidth = 1.5f,
                        style = androidx.compose.ui.graphics.DrawStyle.Stroke,
                        cornerRadius = androidx.compose.ui.graphics.CornerRadius(2.dp)
                    )
                    drawRect(
                        color = colors.onSurface,
                        top = 1.dp, left = 1.dp, right = 18.dp, bottom = 11.dp
                    )
                    androidx.compose.ui.graphics.drawContext.canvas.drawRect(
                        androidx.compose.ui.graphics.Rect(
                            left = 21f, top = 3f, right = 23f, bottom = 9f
                        ),
                        color = borderColor
                    )
                }
        )
    }
}

@Composable
private fun onboardingSheet(content: @Composable () -> Unit) {
    val colors = hubColors()
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(bottom = HubSpacing.bottomNavHeight)
            .drawBehind {
                val size = size
                val ruleColor = colors.outline.copy(alpha = 0.55f)
                var y = 0f
                while (y < size.height) {
                    drawLine(
                        color = ruleColor,
                        start = androidx.compose.ui.graphics.Offset(0f, y),
                        end = androidx.compose.ui.graphics.Offset(11f, y),
                        strokeWidth = 1f
                    )
                    y += 1f + 17f
                }
                drawLine(
                    color = ruleColor,
                    start = androidx.compose.ui.graphics.Offset(11f, 0f),
                    end = androidx.compose.ui.graphics.Offset(11f, size.height),
                    strokeWidth = 1f
                )
            }
    ) {
        content()
    }
}

@Composable
private fun onboardingMarginalia() {
    val colors = hubColors()
    val typography = hubTypography()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 12.dp)
            .wrapContentWidth(Alignment.End),
        horizontalArrangement = Arrangement.End
    ) {
        Text(
            text = "ЛИСТ 000 · ПУСК · HUB/07",
            style = typography.monoSmall,
            color = colors.onSurfaceVariant,
            modifier = Modifier.rotate(270f)
        )
    }
}

@Composable
private fun onboardingMasthead(title: String, subtitle: String) {
    val colors = hubColors()
    val typography = hubTypography()
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = HubSpacing.screenPadding, top = 8.dp, end = HubSpacing.screenPadding)
            .drawBehind {
                val size = size
                drawLine(
                    color = colors.outline,
                    start = androidx.compose.ui.graphics.Offset(0f, size.height),
                    end = androidx.compose.ui.graphics.Offset(size.width, size.height),
                    strokeWidth = 1f
                )
            }
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Bottom
        ) {
            Text(
                text = "Оперативный лист · 000",
                style = typography.monoSmall,
                color = colors.onSurfaceVariant
            )
            Text(
                text = "07.12.2026",
                style = typography.monoSmall,
                color = colors.onSurfaceVariant
            )
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 14.dp)
                .drawBehind {
                    val size = size
                    drawLine(
                        color = colors.outline,
                        start = androidx.compose.ui.graphics.Offset(0f, 0f),
                        end = androidx.compose.ui.graphics.Offset(size.width, 0f),
                        strokeWidth = 1f
                    )
                }
        ) {
            Text(
                text = title,
                style = typography.displayLarge,
                color = colors.onSurface,
                modifier = Modifier.padding(bottom = 12.dp)
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                androidx.compose.foundation.layout.Box(
                    modifier = Modifier
                        .size(7.dp)
                        .drawBehind { drawCircle(color = colors.plot) }
                )
                Text(
                    text = subtitle,
                    style = typography.monoMedium,
                    color = colors.onSurfaceVariant,
                    modifier = Modifier.padding(start = 9.dp)
                )
            }
        }
    }
}

@Composable
private fun onboardingRunBlock(
    label: String,
    number: String,
    time: String,
    suffix: String,
    name: String,
    meta: String,
    steps: List<RouteStep>,
    onRunNow: () -> Unit,
    onOpenScenario: () -> Unit
) {
    val colors = hubColors()
    val typography = hubTypography()
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = HubSpacing.screenPadding, top = 22.dp, end = HubSpacing.screenPadding)
            .drawBehind {
                val size = size
                drawRoundRect(
                    color = colors.surfaceElevated,
                    cornerRadius = RoundedCornerShape(0.dp),
                    style = androidx.compose.ui.graphics.DrawStyle.Fill
                )
                drawRoundRect(
                    color = colors.outlineVariant,
                    strokeWidth = 1f,
                    style = androidx.compose.ui.graphics.DrawStyle.Stroke,
                    cornerRadius = RoundedCornerShape(0.dp)
                )
            }
    ) {
        Row(horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text(text = label, style = typography.monoSmall, color = colors.onSurfaceVariant)
            Text(text = number, style = typography.monoSmall, color = colors.plot)
        }

        Text(
            text = time,
            style = typography.monoLarge.copy(fontWeight = FontWeight.W600),
            color = colors.onSurface,
            modifier = Modifier.padding(top = 16.dp, bottom = 4.dp)
        )
        Text(
            text = suffix,
            style = typography.monoMedium,
            color = colors.onSurfaceVariant,
            modifier = Modifier.padding(bottom = 8.dp, start = 8.dp)
        )

        Text(
            text = name,
            style = typography.headlineLarge.copy(fontWeight = FontWeight.W700),
            color = colors.onSurface,
            modifier = Modifier.padding(top = 10.dp, bottom = 6.dp).fillMaxWidth()
        )

        Text(
            text = meta,
            style = typography.monoSmall,
            color = colors.onSurfaceVariant,
            modifier = Modifier.padding(top = 6.dp, bottom = 20.dp)
        )

        Column(
            modifier = Modifier.fillMaxWidth().padding(bottom = 14.dp).drawBehind {
                val size = size
                drawLine(color = colors.outlineVariant, start = androidx.compose.ui.graphics.Offset(0f, 18f), end = androidx.compose.ui.graphics.Offset(size.width, 18f), strokeWidth = 1f)
            }
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                steps.forEachIndexed { index, step ->
                    if (index > 0) {
                        onboardingRouteLink(done = step.done)
                    }
                    onboardingRouteNode(
                        label = step.label,
                        icon = step.icon,
                        active = step.active,
                        done = step.done
                    )
                }
            }
        }

        Button(
            onClick = onRunNow,
            modifier = Modifier.fillMaxWidth().height(HubComponent.buttonHeight),
            colors = androidx.compose.material3.ButtonDefaults.buttonColors(
                containerColor = colors.plot,
                contentColor = colors.plotInverse
            ),
            shape = HubShape.none
        ) {
            Row(horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                androidx.compose.material.icons.filled.PlayArrow(Icons.Default, contentDescription = null, tint = colors.plotInverse)
                Text(text = "ЗАПУСТИТЬ СЕЙЧАС", style = typography.monoMedium, color = colors.plotInverse)
            }
        }

        Button(
            onClick = onOpenScenario,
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
                Text(
                    text = "ОТКРЫТЬ СЦЕНАРИЙ →",
                    style = typography.monoMedium,
                    color = colors.onSurface
                )
            }
        }
    }
}

@Composable
private fun onboardingRouteLink(done: Boolean) {
    val colors = hubColors()
    androidx.compose.foundation.layout.Box(
        modifier = Modifier
            .weight(1f)
            .height(1.dp)
            .drawBehind {
                drawRect(color = if (done) colors.plot.copy(alpha = 0.30f) else colors.outlineVariant)
            }
    )
}

@Composable
private fun onboardingRouteNode(
    label: String,
    icon: androidx.compose.ui.graphics.ImageVector,
    active: Boolean,
    done: Boolean
) {
    val colors = hubColors()
    val typography = hubTypography()
    Column(verticalAlignment = Alignment.CenterHorizontally) {
        androidx.compose.foundation.layout.Box(
            modifier = Modifier
                .size(34.dp)
                .drawBehind {
                    drawRoundRect(
                        color = if (active) colors.plot.copy(alpha = 0.08f) else Color(0xFF0A0B0C),
                        cornerRadius = RoundedCornerShape(2.dp),
                        style = androidx.compose.ui.graphics.DrawStyle.Fill
                    )
                    drawRoundRect(
                        color = if (active) colors.plot else colors.outlineVariant,
                        strokeWidth = 1.5f,
                        style = androidx.compose.ui.graphics.DrawStyle.Stroke,
                        cornerRadius = RoundedCornerShape(2.dp)
                    )
                },
            contentAlignment = Alignment.Center
        ) {
            androidx.compose.material.icons.filled.PlayArrow(Icons.Default, contentDescription = null, tint = if (active) colors.plot else colors.onSurfaceVariant)
        }
        Text(
            text = label,
            style = typography.monoSmall,
            color = if (active) colors.plot else colors.onSurfaceVariant
        )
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
private fun onboardingDock(items: List<DockItem>) {
    val colors = hubColors()
    val typography = hubTypography()
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 10.dp, bottom = 18.dp, start = 18.dp, end = 12.dp)
            .drawBehind {
                val size = size
                drawLine(color = colors.outlineVariant, start = androidx.compose.ui.graphics.Offset(0f, 0f), end = androidx.compose.ui.graphics.Offset(size.width, 0f), strokeWidth = 1f)
                drawRect(
                    color = colors.background.copy(alpha = 0.96f),
                    top = 0f, left = 0f, right = size.width, bottom = size.height
                )
            }
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            items.forEach { item ->
                onboardingDockItemComposable(
                    icon = item.icon,
                    label = item.label,
                    active = item.active
                )
            }
        }
    }
}

@Composable
private fun onboardingDockItemComposable(
    icon: androidx.compose.ui.graphics.ImageVector,
    label: String,
    active: Boolean
) {
    val colors = hubColors()
    val typography = hubTypography()
    Column(
        modifier = Modifier.weight(1f),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        androidx.compose.material.icons.filled.PlayArrow(Icons.Default, contentDescription = null, tint = if (active) colors.plot else colors.onSurfaceVariant)
        Text(
            text = label,
            style = typography.monoSmall,
            color = if (active) colors.onSurface else colors.onSurfaceVariant,
            modifier = Modifier.padding(top = 6.dp)
        )
        if (active) {
            Box(
                modifier = Modifier
                    .width(22.dp)
                    .height(2.dp)
                    .drawBehind { drawRect(color = colors.plot) }
                    .padding(top = -10.dp)
            )
        }
    }
}

// =============================================================================
// Вспомогательные модели
// =============================================================================

private data class RouteStep(
    val label: String,
    val icon: androidx.compose.ui.graphics.ImageVector,
    val done: Boolean = false,
    val active: Boolean = false
)

private data class DockItem(
    val icon: androidx.compose.ui.graphics.ImageVector,
    val label: String,
    val active: Boolean
)

private object icons {
    val routeApi = androidx.compose.material.icons.filled.Link
    val routeTg = androidx.compose.material.icons.filled.Send
    val dockPulse = androidx.compose.material.icons.filled.GridView
    val dockRoutes = androidx.compose.material.icons.filled.List
    val dockJournal = androidx.compose.material.icons.filled.History
    val dockIntegrations = androidx.compose.material.icons.filled.AutoAwesome
    val dockSettings = androidx.compose.material.icons.filled.Settings
}
