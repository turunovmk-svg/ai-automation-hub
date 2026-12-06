package com.minis.aiautomationhub.ui

import androidx.compose.runtime.saveable.rememberSaveable

import androidx.compose.runtime.setValue

import androidx.compose.material.icons.filled.*

import androidx.compose.ui.text.font.FontWeight

import androidx.compose.ui.graphics.vector.ImageVector

import androidx.compose.foundation.layout.*

import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.PlayCircleOutline
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.minis.aiautomationhub.script.ScriptRepository.ExecutionRecord
import com.minis.aiautomationhub.script.ScriptRepository
import com.minis.aiautomationhub.script.ScriptStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Экран истории запусков сценариев (P0: пункт 14 OVERHAUL-108).
 *
 * Показывает:
 * - список всех запусков со статусом и временем (реальные данные из ScriptRepository)
 * - подробные логи каждого запуска
 * - фильтрацию по статусу (все / успешные / ошибки)
 * - удаление отдельной записи или всей истории
 *
 * Данные загружаются из ScriptRepository (реальные записи истории запусков).
 */
@Composable
fun HistoryScreen(
    context: Context,
    onScriptClick: (String) -> Unit = {},
    onClearAll: () -> Unit = {},
) {
    val colors = hubColors()
    val typography = hubTypography()
    val repository = ScriptRepository.getInstance(context)

    // Load the potentially large history snapshot away from the UI thread.
    var history by remember { mutableStateOf(emptyList<ExecutionRecord>()) }
    var scriptNames by remember { mutableStateOf(emptyMap<String, String>()) }
    LaunchedEffect(repository) {
        val snapshot = withContext(Dispatchers.IO) {
            val scripts = repository.listScripts()
            val records = scripts.flatMap { script -> repository.getExecutionHistory(script.id) }
                .sortedWith(compareByDescending<ExecutionRecord> { it.startedAt }.thenByDescending { it.id })
            scripts.associate { script -> script.id to script.name } to records
        }
        scriptNames = snapshot.first
        history = snapshot.second
    }

    var filter by remember { mutableStateOf<HistoryFilter>(HistoryFilter.All) }
    var showClearDialog by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier.fillMaxSize().padding(16.dp)
    ) {
        Text(
            text = "История запусков",
            style = typography.headlineSmall,
            color = colors.onSurface,
            modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)
        )
        Text(
            text = "Подробные логи выполнения сценариев и результаты шагов",
            style = typography.bodyMedium,
            color = colors.onSurfaceVariant,
            modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp)
        )

        // Фильтр по статусу
        Row(
            modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
            horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Фильтр",
                style = typography.labelMedium,
                color = colors.onSurfaceVariant
            )
            androidx.compose.foundation.layout.Row(
                modifier = Modifier.weight(1f).horizontalScroll(rememberScrollState()),
                horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilterChip(
                    label = "Все",
                    selected = filter == HistoryFilter.All,
                    onClick = { filter = HistoryFilter.All }
                )
                FilterChip(
                    label = "Успешные",
                    selected = filter == HistoryFilter.Completed,
                    onClick = { filter = HistoryFilter.Completed }
                )
                FilterChip(
                    label = "Ошибки",
                    selected = filter == HistoryFilter.Failed,
                    onClick = { filter = HistoryFilter.Failed }
                )
            }
        }

        val filtered = history.filter { record ->
            when (filter) {
                HistoryFilter.All -> true
                HistoryFilter.Completed -> record.status == ScriptStatus.COMPLETED
                HistoryFilter.Failed -> record.status == ScriptStatus.FAILED
            }
        }

        if (filtered.isEmpty()) {
            EmptyState(
                icon = Icons.Default.History,
                title = if (history.isEmpty()) "Запусков пока нет" else "Ничего не найдено",
                subtitle = if (history.isEmpty()) "Сценарии ещё не выполнялись" else "Попробуйте изменить фильтр",
                color = colors.onSurfaceVariant
            )
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxWidth().weight(1f),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp)
            ) {
                items(
                    items = filtered,
                    key = { it.id }
                ) { record ->
                    HistoryItem(
                        record = record,
                        scriptName = scriptNames[record.scriptId] ?: record.scriptId,
                        onClick = { onScriptClick(record.scriptId) },
                        onDelete = {
                            if (repository.deleteExecutionHistoryEntry(record.id)) {
                                history = history.filterNot { it.id == record.id }
                            }
                        }
                    )
                }
            }
        }

        if (history.isNotEmpty()) {
            androidx.compose.foundation.layout.Spacer(modifier = Modifier.height(16.dp))
            Button(
                onClick = { showClearDialog = true },
                colors = androidx.compose.material3.ButtonDefaults.buttonColors(
                    containerColor = colors.errorContainer,
                    contentColor = colors.onErrorContainer
                )
            ) {
                Icon(
                    imageVector = Icons.Default.Delete,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Text(text = "Очистить всю историю")
            }
        }

        if (showClearDialog) {
            ClearHistoryDialog(
                onConfirm = {
                    if (repository.clearAllExecutionHistory()) {
                        history = emptyList()
                    }
                    onClearAll()
                    showClearDialog = false
                },
                onCancel = { showClearDialog = false }
            )
        }
    }
}

private enum class HistoryFilter {
    All, Completed, Failed
}

@Composable
private fun FilterChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    val colors = hubColors()
    val typography = hubTypography()
    androidx.compose.material3.FilterChip(
        selected = selected,
        onClick = onClick,
        label = {
            Text(
                text = label,
                style = typography.labelMedium,
                color = if (selected) colors.onPrimaryContainer else colors.onSurfaceVariant
            )
        },
        colors = androidx.compose.material3.FilterChipDefaults.filterChipColors(
            containerColor = Color.Transparent,
            selectedContainerColor = colors.primaryContainer,
            labelColor = colors.onSurfaceVariant,
            selectedLabelColor = colors.onPrimaryContainer
        )
    )
}

@Composable
private fun HistoryItem(
    record: ExecutionRecord,
    scriptName: String,
    onClick: () -> Unit,
    onDelete: () -> Unit
) {
    val colors = hubColors()
    val typography = hubTypography()
    var expanded by rememberSaveable(record.id) { mutableStateOf(false) }
    val statusColor = when (record.status) {
        ScriptStatus.COMPLETED -> colors.completedStatus
        ScriptStatus.FAILED -> colors.error
        ScriptStatus.RUNNING -> colors.activeStatus
        ScriptStatus.QUEUED, ScriptStatus.WAITING_CONFIRMATION -> colors.primary
        else -> colors.idleStatus
    }

    androidx.compose.foundation.layout.Column(modifier = Modifier.fillMaxWidth()) {
        ListItem(
            modifier = Modifier.fillMaxWidth().clickable { onClick() },
            leadingContent = {
                Icon(
                    imageVector = when (record.status) {
                        ScriptStatus.COMPLETED -> Icons.Default.CheckCircle
                        ScriptStatus.FAILED -> Icons.Default.Error
                        else -> Icons.Default.PlayCircleOutline
                    },
                    contentDescription = null,
                    tint = statusColor,
                    modifier = Modifier.size(24.dp)
                )
            },
            headlineContent = {
                Text(
                    text = scriptName,
                    style = typography.bodyMedium,
                    color = colors.onSurface,
                    maxLines = 1
                )
            },
            supportingContent = {
                androidx.compose.foundation.layout.Column(modifier = Modifier.fillMaxWidth()) {
                    val durationMs = (record.finishedAt - record.startedAt).coerceAtLeast(0L)
                    val durationText = if (durationMs < 1000L) "$durationMs мс" else "%.1f с".format(durationMs / 1000.0)
                    Text(
                        text = "${java.text.DateFormat.getDateTimeInstance().format(java.util.Date(record.startedAt))} · $durationText",
                        style = typography.bodySmall,
                        color = colors.onSurfaceVariant
                    )
                    Text(
                        text = when (record.status) {
                            ScriptStatus.COMPLETED -> "Успешно"
                            ScriptStatus.FAILED -> "Ошибка выполнения"
                            ScriptStatus.RUNNING -> "Выполняется"
                            ScriptStatus.QUEUED -> "В очереди"
                            ScriptStatus.CANCELLED -> "Отменено"
                            ScriptStatus.WAITING_CONFIRMATION -> "Ожидает подтверждения"
                        },
                        style = typography.bodySmall.copy(
                            color = statusColor,
                            fontWeight = androidx.compose.ui.text.font.FontWeight.Bold
                        )
                    )
                }
            },
            trailingContent = {
                androidx.compose.foundation.layout.Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { expanded = !expanded }) {
                        Icon(
                            imageVector = if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                            contentDescription = if (expanded) "Скрыть лог" else "Показать лог",
                            tint = colors.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    IconButton(onClick = onDelete) {
                        Icon(
                            imageVector = Icons.Default.Delete,
                            contentDescription = "Удалить запись",
                            tint = colors.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            },
            colors = androidx.compose.material3.ListItemDefaults.colors(
                containerColor = colors.surface,
                headlineColor = colors.onSurface,
                supportingColor = colors.onSurfaceVariant,
                leadingIconColor = colors.primary,
                trailingIconColor = colors.onSurfaceVariant
            )
        )
        if (expanded) {
            Surface(
                modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, bottom = 8.dp),
                color = colors.surfaceVariant,
                shape = RoundedCornerShape(10.dp)
            ) {
                androidx.compose.foundation.layout.Column(
                    modifier = Modifier.fillMaxWidth()
                        .heightIn(max = 240.dp)
                        .verticalScroll(rememberScrollState())
                        .padding(12.dp)
                ) {
                    if (record.executionLog.isEmpty()) {
                        Text(
                            text = "Подробный лог для этого запуска не сохранён.",
                            style = typography.bodySmall,
                            color = colors.onSurfaceVariant
                        )
                    } else {
                        record.executionLog.forEachIndexed { index, line ->
                            Text(
                                text = "${index + 1}. $line",
                                style = typography.bodySmall,
                                color = colors.onSurfaceVariant
                            )
                        }
                    }
                    record.errorMessage?.takeIf { it.isNotBlank() }?.let { message ->
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(text = "Ошибка: $message", style = typography.bodySmall, color = colors.error)
                    }
                }
            }
        }
    }
}

/** Пустое состояние для истории. */
@Composable
private fun EmptyState(
    icon: ImageVector,
    title: String,
    subtitle: String,
    color: Color
) {
    val typography = hubTypography()
    val colors = hubColors()
    Surface(
        color = colors.surfaceVariant,
        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
        shape = androidx.compose.foundation.shape.RoundedCornerShape(8.dp)
    ) {
        Column(
            modifier = Modifier.padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = color,
                modifier = Modifier.size(48.dp)
            )
            androidx.compose.foundation.layout.Spacer(modifier = Modifier.height(16.dp))
            Text(
                text = title,
                style = typography.titleMedium,
                color = colors.onSurface
            )
            androidx.compose.foundation.layout.Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = subtitle,
                style = typography.bodyMedium,
                color = colors.onSurfaceVariant
            )
        }
    }
}

/** Диалог подтверждения очистки всей истории. */
@Composable
private fun ClearHistoryDialog(
    onConfirm: () -> Unit,
    onCancel: () -> Unit
) {
    val colors = hubColors()
    val typography = hubTypography()
    androidx.compose.ui.window.Dialog(onDismissRequest = onCancel) {
        Surface(
            color = colors.surface,
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp)
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = "Очистить всю историю?",
                    style = typography.titleMedium,
                    color = colors.onSurface
                )
                androidx.compose.foundation.layout.Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "Все записи запусков будут удалены безвозвратно. Это действие нельзя отменить.",
                    style = typography.bodySmall,
                    color = colors.onSurfaceVariant,
                    modifier = Modifier.fillMaxWidth()
                )
                androidx.compose.foundation.layout.Spacer(modifier = Modifier.height(16.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = androidx.compose.foundation.layout.Arrangement.End
                ) {
                    TextButton(onClick = onCancel) {
                        Text(text = "Отмена")
                    }
                    Button(
                        onClick = onConfirm,
                        colors = androidx.compose.material3.ButtonDefaults.buttonColors(
                            containerColor = colors.error,
                            contentColor = colors.onError
                        )
                    ) {
                        Text(text = "Удалить всё")
                    }
                }
            }
        }
    }
}
