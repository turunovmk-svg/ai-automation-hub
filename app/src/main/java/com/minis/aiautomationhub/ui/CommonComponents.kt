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
import androidx.compose.ui.graphics.DrawScope
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.runtime.Composable
import androidx.compose.ui.text.FontWeight
import com.minis.aiautomationhub.script.ScriptDefinition
import com.minis.aiautomationhub.script.ScriptStatus

// =============================================================================
// Статус-бар
// =============================================================================

@Composable
fun commonStatusBar() {
    val colors = hubColors()
    val typography = hubTypography()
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
            commonSignalDots()
            androidx.compose.foundation.layout.Spacer(modifier = Modifier.width(6.dp))
            commonBattery()
        }
    }
}

@Composable
private fun commonSignalDots() {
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
private fun commonBattery() {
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

// =============================================================================
// Sheet (сетка чертёжного листа + засечки)
// =============================================================================

@Composable
fun commonSheet(content: @Composable () -> Unit) {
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

// =============================================================================
// Маргиналия (вертикальная подпись справа)
// =============================================================================

@Composable
fun commonMarginalia(text: String = "ЛИСТ 014 · ОПЕРАТИВНЫЙ · HUB/07") {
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
            text = text,
            style = typography.monoSmall,
            color = colors.onSurfaceVariant,
            modifier = Modifier.rotate(270f)
        )
    }
}

// =============================================================================
// Мастхед
// =============================================================================

@Composable
fun commonMasthead(title: String, subtitle: String) {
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
                text = "Оперативный лист · 014",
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

// =============================================================================
// RunBlock (следующий запуск / детали / редактор)
// =============================================================================

@Composable
fun commonRunBlock(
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
                        commonRouteLink(done = step.done)
                    }
                    commonRouteNode(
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
private fun commonRouteLink(done: Boolean) {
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
private fun commonRouteNode(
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

// =============================================================================
// IndexBlock (список сценариев / записей)
// =============================================================================

@Composable
fun commonIndexBlock(
    title: String,
    linkLabel: String,
    scripts: List<ScriptDefinition>,
    onScriptClick: (ScriptDefinition) -> Unit
) {
    val colors = hubColors()
    val typography = hubTypography()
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
            Text(text = title, style = typography.titleLarge, color = colors.onSurface)
            Text(text = linkLabel, style = typography.monoSmall, color = colors.onSurfaceVariant)
        }

        LazyColumn(
            modifier = Modifier.fillMaxWidth().padding(top = 18.dp)
        ) {
            items(items = scripts, key = { it.id }) { script ->
                commonIndexRow(
                    num = scripts.indexOf(script) + 1,
                    icon = when {
                        script.name.contains("Telegram") -> icons.routeTg
                        script.name.contains("CRM") -> icons.routeApi
                        script.name.contains("AI") -> icons.routeAi
                        script.name.contains("Копия") -> icons.routeJournal
                        else -> icons.routeJournal
                    },
                    name = script.name,
                    meta = "${script.steps.size} шагов",
                    time = "14:30",
                    status = when (script.status) {
                        ScriptStatus.RUNNING -> IndexStatus.Ok
                        ScriptStatus.FAILED -> IndexStatus.Error
                        ScriptStatus.QUEUED -> IndexStatus.Warn
                        else -> IndexStatus.Ok
                    },
                    onClick = { onScriptClick(script) }
                )
                if (it != scripts.last()) {
                    dividerRule()
                }
            }
        }
    }
}

@Composable
private fun commonIndexRow(
    num: Int,
    icon: androidx.compose.ui.graphics.ImageVector,
    name: String,
    meta: String,
    time: String,
    status: IndexStatus,
    onClick: () -> Unit
) {
    val colors = hubColors()
    val typography = hubTypography()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() }
            .padding(vertical = 15.dp, start = 2.dp, end = 2.dp)
    ) {
        Text(
            text = num.toString().padStart(2, '0'),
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
            Row(
                modifier = Modifier.padding(top = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = meta,
                    style = typography.monoSmall,
                    color = colors.onSurfaceVariant
                )
                Box(
                    modifier = Modifier.size(3.dp).drawBehind { drawCircle(color = colors.outlineVariant) }
                )
                Text(
                    text = "6 шагов",
                    style = typography.monoSmall,
                    color = colors.onSurfaceVariant
                )
            }
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
            when (status) {
                IndexStatus.Ok -> {
                    Box(
                        modifier = Modifier.size(7.dp).drawBehind { drawCircle(color = colors.plot) }
                    )
                }
                IndexStatus.Error -> {
                    Box(
                        modifier = Modifier.size(7.dp).drawBehind { drawCircle(color = colors.error) }
                    )
                }
                IndexStatus.Warn -> {
                    Box(
                        modifier = Modifier.size(7.dp).drawBehind { drawCircle(color = colors.warning) }
                    )
                }
            }
            Text(text = time, style = typography.monoSmall, color = colors.onSurfaceVariant)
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

// =============================================================================
// Телеметрия
// =============================================================================

@Composable
fun commonTelemetryBlock(items: List<TelemetryItem>, sparkPoints: List<Float>) {
    val colors = hubColors()
    val typography = hubTypography()
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = HubSpacing.screenPadding, top = 30.dp, end = HubSpacing.screenPadding)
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
            Text(text = "Телеметрия", style = typography.titleLarge, color = colors.onSurface)
            Text(text = "журнал за 24 ч →", style = typography.monoSmall, color = colors.onSurfaceVariant)
        }

        Column(
            modifier = Modifier.fillMaxWidth().padding(top = 14.dp).drawBehind {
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
            Row(modifier = Modifier.fillMaxWidth()) {
                items.forEachIndexed { index, item ->
                    if (index > 0) {
                        verticalRule()
                    }
                    commonTelemetryCell(item)
                }
            }

            commonSparkline(points = sparkPoints, color = colors.plot)
                .modifier(Modifier.padding(top = 14.dp))
        }
    }
}

@Composable
private fun verticalRule() {
    androidx.compose.foundation.layout.Spacer(
        modifier = Modifier.width(1.dp)
            .drawBehind { drawRect(color = hubColors().outlineVariant) }
    )
}

@Composable
private fun commonTelemetryCell(item: TelemetryItem) {
    val colors = hubColors()
    val typography = hubTypography()
    Column(
        modifier = Modifier
            .weight(1f)
            .padding(vertical = 14.dp, horizontal = 10.dp)
    ) {
        Text(
            text = item.value,
            style = typography.monoLarge.copy(fontWeight = FontWeight.W600),
            color = if (item.lime) colors.plot else colors.onSurface
        )
        Text(
            text = item.label,
            style = typography.monoSmall,
            color = colors.onSurfaceVariant,
            modifier = Modifier.padding(top = 8.dp)
        )
    }
}

@Composable
private fun commonSparkline(points: List<Float>, color: Color) {
    val colors = hubColors()
    androidx.compose.ui.graphics.Canvas(modifier = Modifier.fillMaxWidth().height(56.dp)) {
        val width = size.width
        val height = size.height
        val step = width / (points.size - 1)
        val maxY = points.maxOrNull() ?: 40f
        val minY = points.minOrNull() ?: 10f
        val range = if (maxY == minY) 1f else (maxY - minY)

        drawLine(
            color = colors.outlineVariant,
            start = Offset(0f, height - 1f),
            end = Offset(width, height - 1f),
            strokeWidth = 1f
        )

        val path = androidx.compose.ui.graphics.Path()
        points.forEachIndexed { index, value ->
            val x = index * step
            val y = height - 1f - ((value - minY) / range) * (height - 1f - 5f)
            if (index == 0) {
                path.moveTo(x, y)
            } else {
                path.lineTo(x, y)
            }
        }
        drawPath(path = path, color = color, strokeWidth = 1.4f, style = androidx.compose.ui.graphics.DrawStyle.Stroke, cap = StrokeCap.Round)

        val lastIndex = points.size - 1
        val lastX = lastIndex * step
        val lastY = height - 1f - ((points.last() - minY) / range) * (height - 1f - 5f)
        drawCircle(color = color, center = Offset(lastX, lastY), radius = 2.6f)
        val secondLastX = (lastIndex - 1) * step
        val secondLastY = height - 1f - ((points[lastIndex - 1] - minY) / range) * (height - 1f - 5f)
        drawCircle(color = colors.onSurface, center = Offset(secondLastX, secondLastY), radius = 2.6f, style = androidx.compose.ui.graphics.DrawStyle.Stroke, strokeWidth = 1.4f)
    }
}

// =============================================================================
// Док (фиксированная нижняя навигация)
// =============================================================================

@Composable
fun commonDock(items: List<DockItem>) {
    val colors = hubColors()
    val typography = hubTypography()
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 10.dp, bottom = 18.dp, start = 18.dp, end = 12.dp)
            .drawBehind {
                val size = size
                drawLine(color = colors.outlineVariant, start = Offset(0f, 0f), end = Offset(size.width, 0f), strokeWidth = 1f)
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
                commonDockItemComposable(
                    icon = item.icon,
                    label = item.label,
                    active = item.active
                )
            }
        }
    }
}

@Composable
private fun commonDockItemComposable(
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
// Пустые состояния
// =============================================================================

@Composable
fun commonEmptyState(
    title: String,
    subtitle: String,
    icon: androidx.compose.ui.graphics.ImageVector = Icons.Default.GridView
) {
    val colors = hubColors()
    val typography = hubTypography()
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 20.dp, start = HubSpacing.screenPadding, end = HubSpacing.screenPadding)
    ) {
        androidx.compose.material.icons.filled.PlayArrow(Icons.Default, contentDescription = null, tint = colors.onSurfaceVariant)
        androidx.compose.foundation.layout.Spacer(modifier = Modifier.height(10.dp))
        Text(
            text = title,
            style = typography.headlineLarge.copy(fontSize = 14.sp, fontWeight = FontWeight.W600),
            color = colors.onSurfaceVariant
        )
        androidx.compose.foundation.layout.Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = subtitle,
            style = typography.monoSmall,
            color = colors.onSurfaceVariant,
            lineHeight = 1.6f
        )
    }
}

// =============================================================================
// Вспомогательные модели
// =============================================================================

data class RouteStep(
    val label: String,
    val icon: androidx.compose.ui.graphics.ImageVector,
    val done: Boolean = false,
    val active: Boolean = false
)

data class TelemetryItem(
    val value: String,
    val label: String,
    val lime: Boolean = false
)

enum class IndexStatus {
    Ok, Error, Warn
}

data class DockItem(
    val icon: androidx.compose.ui.graphics.ImageVector,
    val label: String,
    val active: Boolean
)

// =============================================================================
// Иконки (заглушки Material; заменить на кастомные SVG из HTML)
// =============================================================================

object commonIcons {
    val routeApi = androidx.compose.material.icons.filled.Link
    val routeAi = androidx.compose.material.icons.filled.AutoAwesome
    val routeTg = androidx.compose.material.icons.filled.Send
    val routeJournal = androidx.compose.material.icons.filled.History
    val routeClock = androidx.compose.material.icons.filled.AccessAlarm
    val routeCheck = androidx.compose.material.icons.filled.CheckCircle
    val routeLock = androidx.compose.material.icons.filled.Lock
    val dockPulse = androidx.compose.material.icons.filled.GridView
    val dockRoutes = androidx.compose.material.icons.filled.List
    val dockJournal = androidx.compose.material.icons.filled.History
    val dockIntegrations = androidx.compose.material.icons.filled.AutoAwesome
    val dockSettings = androidx.compose.material.icons.filled.Settings
    val theme = androidx.compose.material.icons.filled.BrightnessAuto
    val bell = androidx.compose.material.icons.filled.Notification
    val language = androidx.compose.material.icons.filled.Language
    val clock = androidx.compose.material.icons.filled.AccessTime
    val sync = androidx.compose.material.icons.filled.Sync
    val trash = androidx.compose.material.icons.filled.Delete
}
