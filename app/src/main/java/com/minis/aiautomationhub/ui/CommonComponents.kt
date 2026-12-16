package com.minis.aiautomationhub.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import com.minis.aiautomationhub.script.ScriptDefinition
import com.minis.aiautomationhub.script.ScriptStatus
import com.minis.aiautomationhub.ui.HubSpacing

@Composable
fun commonStatusBar() {
    val colors = hubColors()
    var currentTime by remember { mutableStateOf(formatHubTime()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(30_000)
            currentTime = formatHubTime()
        }
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 14.dp, start = 22.dp, end = 20.dp, bottom = 8.dp)
            .height(52.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = currentTime,
            color = colors.onSurfaceVariant
        )
    }
}

private fun formatHubTime(): String =
    SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())

@Composable
fun androidx.compose.foundation.layout.ColumnScope.commonSheet(
    scrollable: Boolean = false,
    fillAvailableHeight: Boolean = true,
    content: @Composable () -> Unit
) {
    // Screens with a bottom dock must yield space for it instead of consuming the
    // entire parent height. Standalone scrolling screens can opt out of weight.
    val base = if (fillAvailableHeight) {
        Modifier.fillMaxWidth().weight(1f)
    } else {
        Modifier.fillMaxSize()
    }
    val padded = base.padding(bottom = if (fillAvailableHeight) 0.dp else HubSpacing.dockHeight)
    Column(
        modifier = if (scrollable) padded.verticalScroll(rememberScrollState()) else padded
    ) {
        content()
    }
}

@Composable
fun commonMarginalia(text: String = "ЛИСТ 014 · АККАУНТ · HUB/07") {
    val colors = hubColors()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 12.dp),
        horizontalArrangement = Arrangement.End
    ) {
        Text(
            text = text,
            color = colors.onSurfaceVariant
        )
    }
}

@Composable
fun commonMasthead(title: String, subtitle: String) {
    val colors = hubColors()
    val typography = hubTypography()
    val currentDate = SimpleDateFormat("dd.MM.yyyy", Locale.getDefault()).format(Date())
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = HubSpacing.screenPadding, top = 8.dp, end = HubSpacing.screenPadding)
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
                text = currentDate,
                style = typography.monoSmall,
                color = colors.onSurfaceVariant
            )
        }

        Text(
            text = title,
            style = typography.headlineLarge,
            modifier = Modifier.padding(top = 14.dp, bottom = 12.dp),
            color = colors.onSurface
        )
        Text(
            text = subtitle,
            style = typography.monoSmall,
            color = colors.onSurfaceVariant
        )
    }
}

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
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Bottom
        ) {
            Text(text = title, style = typography.titleMedium, color = colors.onSurface)
            if (linkLabel.isNotBlank()) {
                Text(text = linkLabel, style = typography.monoSmall, color = colors.plot)
            }
        }

        if (scripts.isEmpty()) {
            Text(
                text = "Пока нет элементов",
                style = typography.bodySmall,
                color = colors.onSurfaceVariant,
                modifier = Modifier.padding(top = 12.dp, bottom = 10.dp)
            )
        } else {
            scripts.forEach { script ->
                val (statusLabel, statusColor) = when (script.status) {
                    ScriptStatus.RUNNING -> "ВЫПОЛНЯЕТСЯ" to colors.plot
                    ScriptStatus.COMPLETED -> "ГОТОВО" to colors.plot
                    ScriptStatus.FAILED -> "ОШИБКА" to colors.error
                    ScriptStatus.WAITING_CONFIRMATION -> "ЖДЁТ ПОДТВЕРЖДЕНИЯ" to colors.plot
                    ScriptStatus.CANCELLED -> "ОТМЕНЕНО" to colors.onSurfaceVariant
                    ScriptStatus.QUEUED -> "ОЖИДАЕТ" to colors.onSurfaceVariant
                }
                Column {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onScriptClick(script) }
                            .padding(vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = script.name,
                                style = typography.bodyLarge,
                                color = colors.onSurface
                            )
                            Text(
                                text = "${script.steps.size} шаг(ов) · ${statusLabel}",
                                style = typography.monoSmall,
                                color = statusColor,
                                modifier = Modifier.padding(top = 3.dp)
                            )
                        }
                        androidx.compose.material3.Icon(
                            imageVector = commonIcons.routeCheck,
                            contentDescription = statusLabel,
                            tint = statusColor
                        )
                    }
                    androidx.compose.foundation.layout.Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(1.dp)
                            .background(colors.outlineVariant)
                    )
                }
            }
        }
    }
}

@Composable
fun commonDock(items: List<DockItem>) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 10.dp, bottom = 18.dp, start = 18.dp, end = 12.dp)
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
    icon: ImageVector,
    label: String,
    active: Boolean
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        androidx.compose.material3.Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (active) Color.White else Color.LightGray
        )
        Text(
            text = label,
            color = if (active) Color.White else Color.LightGray,
            modifier = Modifier.padding(top = 6.dp)
        )
    }
}

data class DockItem(
    val icon: ImageVector,
    val label: String,
    val active: Boolean
)

object commonIcons {
    val dockPulse = Icons.Filled.AccessAlarm
    val dockRoutes = Icons.Filled.List
    val dockJournal = Icons.Filled.History
    val dockIntegrations = Icons.Filled.Sync
    val dockSettings = Icons.Filled.Settings
    val routeApi = Icons.Filled.Link
    val routeTg = Icons.Filled.Send
    val routeJournal = Icons.Filled.History
    val routeCheck = Icons.Filled.CheckCircle
    val routeClock = Icons.Filled.AccessAlarm
    val routeLock = Icons.Filled.Lock
    val routeAi = Icons.Filled.AutoAwesome
    val theme = Icons.Filled.AutoAwesome
    val trash = Icons.Filled.Delete
    val sync = Icons.Filled.Sync
}

/**
 * Блок сценария с маршрутом шагов и метаинформацией.
 */
@Composable
fun commonRunBlock(
    label: String,
    number: String,
    time: String,
    suffix: String,
    name: String,
    meta: String,
    steps: List<RouteStep>,
    onRunNow: () -> Unit = {},
    onOpenScenario: () -> Unit = {}
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = HubSpacing.m, vertical = HubSpacing.s)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(text = label, style = hubTypography().bodyLarge)
            Text(text = number, style = hubTypography().labelMedium)
        }
        Text(text = "$time $suffix", style = hubTypography().bodySmall)
        Text(text = name, style = hubTypography().bodyLarge)
        Text(text = meta, style = hubTypography().labelSmall)
        Column(
            modifier = Modifier.fillMaxWidth().padding(top = HubSpacing.s)
        ) {
            steps.forEach { step ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Icon(
                        imageVector = step.icon,
                        contentDescription = null,
                        modifier = Modifier.size(24.dp)
                    )
                    Text(text = step.label, style = hubTypography().labelMedium)
                }
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = HubSpacing.m),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Button(onClick = onRunNow) {
                Text(text = "Запустить")
            }
            Button(onClick = onOpenScenario) {
                Text(text = "Открыть")
            }
        }
    }
}

/**
 * Пустое состояние с заголовком и подзаголовком.
 */
@Composable
fun commonEmptyState(title: String, subtitle: String) {
    Column(
        modifier = Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(text = title, style = hubTypography().titleLarge)
        Text(text = subtitle, style = hubTypography().bodyMedium)
    }
}

/**
 * Блок телеметрии с набором метрик.
 */
@Composable
fun commonTelemetryBlock(items: List<TelemetryItem>) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        items.forEach { item ->
            Column {
                Text(text = item.value, style = hubTypography().headlineLarge)
                Text(text = item.label, style = hubTypography().bodySmall)
            }
        }
    }
}
