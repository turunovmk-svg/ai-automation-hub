package com.minis.aiautomationhub.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.tween
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.runtime.Composable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import com.minis.aiautomationhub.script.ExecutionRecord
import com.minis.aiautomationhub.script.ScriptDefinition
import com.minis.aiautomationhub.script.ScriptStatus
import com.minis.aiautomationhub.ui.HubSpacing

@Composable
fun androidx.compose.foundation.layout.ColumnScope.commonSheet(
    scrollable: Boolean = false,
    fillAvailableHeight: Boolean = true,
    content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit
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
fun commonStatusBar() {
    val colors = hubColors()
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(3.dp)
            .background(colors.plot)
    )
}

@Composable
fun commonMarginalia(text: String = "AI AUTOMATION HUB · WORKSPACE") {
    val colors = hubColors()
    val typography = hubTypography()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp, start = HubSpacing.screenPadding, end = HubSpacing.screenPadding),
        horizontalArrangement = Arrangement.Start
    ) {
        Text(
            text = text,
            style = typography.monoSmall,
            color = colors.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun commonMasthead(title: String, subtitle: String) {
    val colors = hubColors()
    val typography = hubTypography()
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(
                start = HubSpacing.screenPadding,
                top = 8.dp,
                end = HubSpacing.screenPadding,
                bottom = 8.dp
            )
    ) {
        Text(
            text = title,
            style = typography.headlineLarge.copy(fontSize = 24.sp, lineHeight = 30.sp),
            color = colors.onSurface,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        if (subtitle.isNotBlank()) {
            Text(
                text = subtitle,
                style = typography.bodySmall,
                color = colors.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp),
                maxLines = 3,
                overflow = TextOverflow.Ellipsis
            )
        }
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
            .animateContentSize(animationSpec = tween(durationMillis = hubMotionDuration(220)))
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
            scripts.forEachIndexed { index, script ->
                androidx.compose.runtime.key(script.id) {
                    AnimatedVisibility(
                        visible = true,
                        enter = fadeIn(tween(durationMillis = hubMotionDuration(240), delayMillis = hubMotionDuration(index * 42))) +
                            slideInVertically(tween(durationMillis = hubMotionDuration(240), delayMillis = hubMotionDuration(index * 42))) { it / 12 },
                        exit = fadeOut(tween(durationMillis = hubMotionDuration(140))) +
                            shrinkVertically(tween(durationMillis = hubMotionDuration(140)))
                    ) {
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
    }
}

object commonIcons {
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
    val dockPulse = Icons.Filled.Poll
    val dockRoutes = Icons.Filled.Directions
    val dockJournal = Icons.Filled.History
    val dockIntegrations = Icons.Filled.Extension
    val dockSettings = Icons.Filled.Settings
}

/**
 * Item for the bottom dock navigation.
 */
data class DockItem(
    val icon: ImageVector,
    val label: String,
    val active: Boolean
)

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
    val colors = hubColors()
    val typography = hubTypography()

    // A fixed four-column row pushes long labels off narrow phones. Two equal
    // columns keep values and labels inside the viewport at common font scales.
    Column(modifier = Modifier.fillMaxWidth()) {
        items.chunked(2).forEach { rowItems ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(HubSpacing.m)
            ) {
                rowItems.forEach { item ->
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(vertical = HubSpacing.s)
                    ) {
                        AnimatedContent(
                            targetState = item.value,
                            transitionSpec = {
                                (fadeIn(tween(durationMillis = hubMotionDuration(180))) +
                                    slideInVertically(tween(durationMillis = hubMotionDuration(180))) { it / 3 }) togetherWith
                                    (fadeOut(tween(durationMillis = hubMotionDuration(120))) +
                                        slideOutVertically(tween(durationMillis = hubMotionDuration(120))) { -it / 3 })
                            },
                            label = "metric-${item.label}"
                        ) { animatedValue ->
                            Text(
                                text = animatedValue,
                                style = typography.headlineLarge,
                                color = if (item.lime) colors.plot else colors.onSurface,
                                maxLines = 1,
                                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                            )
                        }
                        Text(
                            text = item.label,
                            style = typography.bodySmall,
                            color = colors.onSurfaceVariant,
                            maxLines = 2,
                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                        )
                    }
                }
                if (rowItems.size == 1) {
                    Spacer(modifier = Modifier.weight(1f))
                }
            }
        }
    }
}

/**
 * Реальная лента последних запусков. Никаких синтетических графиков:
 * пустое состояние явно говорит, что история ещё не накоплена.
 */


/**
 * Bottom dock navigation bar.
 * Shows a row of DockItem icons at the bottom of the screen.
 */
@Composable
fun commonDock(
    items: List<DockItem>,
    modifier: Modifier = Modifier
) {
    val colors = hubColors()
    val typography = hubTypography()
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = HubSpacing.s),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically
    ) {
        items.forEach { dockItem ->
            Box(modifier = Modifier.clickable { }) {
                Icon(
                    imageVector = dockItem.icon,
                    contentDescription = dockItem.label,
                    tint = if (dockItem.active) colors.plot else colors.onSurface
                )
                Text(
                    text = dockItem.label,
                    style = typography.bodySmall,
                    color = if (dockItem.active) colors.plot else colors.onSurfaceVariant,
                    modifier = Modifier.padding(top = 2.dp)
                )
            }
        }
    }
}@Composable
fun commonRecentExecutions(
    records: List<ExecutionRecord>,
    onOpenHistory: () -> Unit
) {
    val colors = hubColors()
    val typography = hubTypography()
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = HubSpacing.screenPadding, vertical = HubSpacing.m)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text("ПОСЛЕДНИЕ ОПЕРАЦИИ", style = typography.monoMedium, color = colors.onSurface)
            Text(
                "ЖУРНАЛ →",
                modifier = Modifier.clickable(onClick = onOpenHistory).padding(start = 12.dp, top = 8.dp, bottom = 8.dp),
                style = typography.monoSmall,
                color = colors.plot
            )
        }
        Spacer(modifier = Modifier.height(4.dp))
        if (records.isEmpty()) {
            Text(
                "История появится после первого запуска сценария.",
                style = typography.bodySmall,
                color = colors.onSurfaceVariant,
                modifier = Modifier.padding(vertical = 12.dp)
            )
        } else {
            records.take(4).forEachIndexed { index, record ->
                val (statusLabel, statusColor) = when (record.status) {
                    ScriptStatus.COMPLETED -> "УСПЕШНО" to colors.plot
                    ScriptStatus.FAILED -> "ОШИБКА" to colors.error
                    ScriptStatus.CANCELLED -> "ОТМЕНЕНО" to colors.warning
                    ScriptStatus.WAITING_CONFIRMATION -> "ЖДЁТ" to colors.warning
                    ScriptStatus.RUNNING -> "В РАБОТЕ" to colors.plot
                    ScriptStatus.QUEUED -> "В ОЧЕРЕДИ" to colors.onSurfaceVariant
                }
                AnimatedVisibility(
                    visible = true,
                    enter = fadeIn(tween(durationMillis = hubMotionDuration(220), delayMillis = hubMotionDuration(index * 38))) +
                        slideInVertically(tween(durationMillis = hubMotionDuration(220), delayMillis = hubMotionDuration(index * 38))) { it / 10 },
                    exit = fadeOut(tween(durationMillis = hubMotionDuration(120))) +
                        shrinkVertically(tween(durationMillis = hubMotionDuration(120)))
                ) {
                Column(modifier = Modifier.animateContentSize()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClick = onOpenHistory)
                        .padding(vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            record.scriptName,
                            style = typography.bodyMedium,
                            color = colors.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        val time = record.startedAt.substringAfter(" ", record.startedAt)
                        val duration = if (record.durationMs >= 1000L) {
                            "%.1f с".format(java.util.Locale.ROOT, record.durationMs / 1000.0)
                        } else {
                            "${record.durationMs} мс"
                        }
                        Text(
                            "$time · $duration",
                            style = typography.monoSmall,
                            color = colors.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Text(
                        statusLabel,
                        style = typography.monoSmall,
                        color = statusColor,
                        modifier = Modifier.padding(start = 8.dp)
                    )
                }
                if (index < records.take(4).lastIndex) {
                    androidx.compose.foundation.layout.Box(
                        modifier = Modifier.fillMaxWidth().height(1.dp).background(colors.outlineVariant)
                    )
                }
                }
                }
            }
        }
    }
}
