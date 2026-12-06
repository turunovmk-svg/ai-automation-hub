package com.minis.aiautomationhub.ui

import androidx.compose.runtime.saveable.rememberSaveable

import androidx.compose.runtime.setValue

import androidx.compose.material.icons.filled.*

import androidx.compose.ui.text.font.FontWeight

import androidx.compose.ui.graphics.vector.ImageVector

import androidx.compose.foundation.layout.*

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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.PlayCircleOutline
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.minis.aiautomationhub.script.ScriptDefinition
import com.minis.aiautomationhub.script.ScriptRepository
import com.minis.aiautomationhub.script.ScriptStatus

/**
 * Главный экран AI Automation Hub (P0: пункт 5 OVERHAUL-108).
 *
 * Помогает понять состояние приложения и быстро начать работу:
 * - действие «Создать сценарий»
 * - быстрый доступ к существующим сценариям
 * - шаблоны и недавние запуски
 * - состояние активных и запланированных сценариев
 * - видимые ошибки и незавершённые операции
 *
 * Данные загружаются из ScriptRepository (реальные сценарии и история запусков).
 */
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

    // Загружаем реальные сценарии из репозитория
    val scripts by remember { mutableStateOf(repository.listScripts()) }

    // Вычисляем статистику из реальных данных
    val executionHistory = remember(scripts) {
        scripts.flatMap { script -> repository.getExecutionHistory(script.id) }
    }
    val activeCount = executionHistory.count { it.status == ScriptStatus.RUNNING }
    val scheduledCount = com.minis.aiautomationhub.script.ScriptSchedulerRepository
        .getInstance(context).listSchedules().count { it.enabled }
    val errorCount = executionHistory.count { it.status == ScriptStatus.FAILED }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp)
    ) {
        // Приветствие
        Text(
            text = "Добро пожаловать",
            style = typography.headlineSmall,
            color = colors.onSurface,
            modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp)
        )
        Text(
            text = "Создавайте и запускайте сценарии автоматизации на вашем устройстве",
            style = typography.bodyMedium,
            color = colors.onSurfaceVariant,
            modifier = Modifier.fillMaxWidth().padding(bottom = 24.dp)
        )

        // Быстрые действия
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            QuickActionCard(
                icon = Icons.Default.Add,
                label = "Новый сценарий",
                color = colors.primary,
                onClick = onCreateScript
            )
            QuickActionCard(
                icon = Icons.Default.AutoAwesome,
                label = "Шаблоны",
                color = colors.secondary,
                onClick = onTemplateClick
            )
            QuickActionCard(
                icon = Icons.Default.History,
                label = "История",
                color = colors.tertiary,
                onClick = onHistoryClick
            )
            QuickActionCard(
                icon = Icons.Default.Schedule,
                label = "Расписания",
                color = colors.tertiary,
                onClick = {}
            )
        }

        androidx.compose.foundation.layout.Spacer(modifier = Modifier.height(20.dp))

        // Статусные карточки с реальными данными
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            StatusCard(
                title = "Активных сценариев",
                value = activeCount.toString(),
                subtitle = "Выполняются сейчас",
                color = colors.activeStatus
            )
            StatusCard(
                title = "Запланировано",
                value = scheduledCount.toString(),
                subtitle = "Запустятся по расписанию",
                color = colors.tertiary
            )
            StatusCard(
                title = "Ошибок",
                value = errorCount.toString(),
                subtitle = "Требуют внимания",
                color = colors.error
            )
        }

        androidx.compose.foundation.layout.Spacer(modifier = Modifier.height(20.dp))

        // Недавние сценарии (реальные данные из репозитория)
        Text(
            text = "Недавние сценарии",
            style = typography.titleMedium,
            color = colors.onSurface,
            modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)
        )
        if (scripts.isEmpty()) {
            EmptyState(
                icon = Icons.Default.Add,
                title = "Сценариев пока нет",
                subtitle = "Создайте первый сценарий или используйте шаблон",
                color = colors.onSurfaceVariant,
                onAction = onCreateScript,
                actionLabel = "Создать сценарий"
            )
        } else {
            LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                modifier = Modifier.fillMaxWidth().weight(1f),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp)
            ) {
                items(
                    items = scripts.take(6),
                    key = { it.id }
                ) { script ->
                    RecentScriptCard(
                        script = script,
                        onClick = { onScriptClick(script) }
                    )
                }
            }
        }
    }
}

@Composable
private fun RowScope.QuickActionCard(
    icon: ImageVector,
    label: String,
    color: Color,
    onClick: () -> Unit
) {
    val typography = hubTypography()
    Card(
        modifier = Modifier
            .weight(1f)
            .clickable { onClick() }
            .padding(4.dp),
        shape = androidx.compose.foundation.shape.RoundedCornerShape(12.dp),
        colors = androidx.compose.material3.CardDefaults.cardColors(
            containerColor = color.copy(alpha = 0.1f)
        )
    ) {
        androidx.compose.foundation.layout.Column(
            modifier = Modifier.fillMaxSize().padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = color,
                modifier = Modifier.size(32.dp)
            )
            androidx.compose.foundation.layout.Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = label,
                style = typography.titleSmall,
                color = color,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun RowScope.StatusCard(
    title: String,
    value: String,
    subtitle: String,
    color: Color
) {
    val colors = hubColors()
    val typography = hubTypography()
    Card(
        modifier = Modifier
            .weight(1f)
            .padding(4.dp),
        shape = androidx.compose.foundation.shape.RoundedCornerShape(12.dp),
        colors = androidx.compose.material3.CardDefaults.cardColors(
            containerColor = colors.surface
        )
    ) {
        androidx.compose.foundation.layout.Column(
            modifier = Modifier.fillMaxSize().padding(16.dp)
        ) {
            Text(
                text = value,
                style = typography.headlineSmall,
                color = color
            )
            Text(
                text = title,
                style = typography.bodyMedium,
                color = colors.onSurfaceVariant
            )
            Text(
                text = subtitle,
                style = typography.bodySmall,
                color = colors.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun RecentScriptCard(
    script: ScriptDefinition,
    onClick: () -> Unit
) {
    val colors = hubColors()
    val typography = hubTypography()
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() }
            .padding(vertical = 4.dp),
        shape = androidx.compose.foundation.shape.RoundedCornerShape(12.dp),
        colors = androidx.compose.material3.CardDefaults.cardColors(
            containerColor = colors.surface
        )
    ) {
        androidx.compose.foundation.layout.Row(
            modifier = Modifier.fillMaxWidth().padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Default.PlayCircleOutline,
                contentDescription = "Запустить сценарий",
                tint = colors.primary,
                modifier = Modifier.size(24.dp)
            )
            androidx.compose.foundation.layout.Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = script.name,
                    style = typography.bodyMedium,
                    color = colors.onSurface,
                    maxLines = 1
                )
                Text(
                    text = "${script.steps.size} шаг(ов) • v${script.version}",
                    style = typography.bodySmall,
                    color = colors.onSurfaceVariant
                )
            }
            IconButton(
                onClick = { onClick() }
            ) {
                Icon(
                    imageVector = Icons.Default.ArrowForward,
                    contentDescription = null,
                    tint = colors.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

@Composable
private fun EmptyState(
    icon: ImageVector,
    title: String,
    subtitle: String,
    color: Color,
    onAction: () -> Unit,
    actionLabel: String
) {
    val colors = hubColors()
    val typography = hubTypography()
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
            androidx.compose.foundation.layout.Spacer(modifier = Modifier.height(16.dp))
            Button(onClick = onAction) {
                Text(text = actionLabel)
            }
        }
    }
}
