package com.minis.aiautomationhub.ui

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.ViewQuilt
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.lifecycle.Observer
import androidx.lifecycle.repeatOnLifecycle
import androidx.compose.ui.platform.LocalLifecycleOwner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.minis.aiautomationhub.script.ScriptDefinition
import com.minis.aiautomationhub.script.ScriptRepository
import com.minis.aiautomationhub.script.ScriptStatus

@Composable
fun HomeScreen(
    context: Context,
    onCreateScript: () -> Unit = {},
    onScriptClick: (ScriptDefinition) -> Unit = {},
    onTemplateClick: () -> Unit = {},
    onHistoryClick: () -> Unit = {},
    onBrowserClick: () -> Unit = {},
    onAgentsClick: () -> Unit = {},
    onLocalAiClick: () -> Unit = {},
    onWorkspaceClick: () -> Unit = {},
    onIntegrationsClick: () -> Unit = {},
) {
    val colors = hubColors()
    val typography = hubTypography()
    val repository = ScriptRepository.getInstance(context)
    var scripts by remember { mutableStateOf(emptyList<ScriptDefinition>()) }
    var executionHistory by remember {
        mutableStateOf(emptyList<ScriptRepository.ExecutionRecord>())
    }
    var scheduledCount by remember { mutableStateOf(0) }
    suspend fun refreshDashboard() {
        val snapshot = withContext(Dispatchers.IO) {
            val loadedScripts = repository.listScripts()
            val loadedHistory = loadedScripts.flatMap { script ->
                repository.getExecutionHistory(script.id)
            }
            val enabledSchedules = com.minis.aiautomationhub.script.ScriptSchedulerRepository
                .getInstance(context).listSchedules().count { it.enabled }
            Triple(loadedScripts, loadedHistory, enabledSchedules)
        }
        scripts = snapshot.first
        executionHistory = snapshot.second
        scheduledCount = snapshot.third
    }
    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(repository, lifecycleOwner) {
        lifecycleOwner.lifecycle.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.RESUMED) {
            refreshDashboard()
            kotlinx.coroutines.awaitCancellation()
        }
    }
    var activeBackgroundCount by remember { mutableStateOf(0) }
    DisposableEffect(context, lifecycleOwner) {
        val liveData = WorkManager.getInstance(context).getWorkInfosByTagLiveData(BACKGROUND_WORK_TAG)
        val observer = Observer<List<WorkInfo>> { infos ->
            activeBackgroundCount = infos.count { info ->
                info.state == WorkInfo.State.ENQUEUED ||
                    info.state == WorkInfo.State.RUNNING ||
                    info.state == WorkInfo.State.BLOCKED
            }
        }
        liveData.observe(lifecycleOwner, observer)
        onDispose { liveData.removeObserver(observer) }
    }
    val errorCount = executionHistory.count { it.status == ScriptStatus.FAILED }

    Column(
        modifier = Modifier.fillMaxSize()
            .background(colors.background)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp)
            .padding(top = 18.dp, bottom = 24.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.weight(1f)) {
                Text("AI AUTOMATION HUB", color = colors.primary, fontSize = 11.sp,
                    fontWeight = FontWeight.Bold, letterSpacing = 2.sp)
                Text("Твоя автоматика.", color = colors.onSurface,
                    style = typography.headlineSmall, fontWeight = FontWeight.Bold)
            }
            Box(
                modifier = Modifier.size(46.dp).clip(RoundedCornerShape(16.dp))
                    .background(Brush.linearGradient(listOf(colors.primary, colors.tertiary))),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Default.AutoAwesome, contentDescription = "AI Automation Hub",
                    tint = Color.White, modifier = Modifier.size(25.dp))
            }
        }
        Spacer(Modifier.height(20.dp))

        Box(
            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp))
                .background(Brush.linearGradient(
                    listOf(Color(0xFF31205D), Color(0xFF5630A4), Color(0xFF176A83))
                )).padding(22.dp)
        ) {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(8.dp).clip(CircleShape).background(Color(0xFF8FF0C8)))
                    Spacer(Modifier.width(8.dp))
                    Text("ТВОЙ ЛОКАЛЬНЫЙ ЦЕНТР УПРАВЛЕНИЯ",
                        color = Color(0xFFD9D0FF), fontSize = 10.sp, letterSpacing = 1.sp,
                        fontWeight = FontWeight.SemiBold)
                }
                Spacer(Modifier.height(16.dp))
                Text("Идеи → действия.", color = Color.White, fontSize = 29.sp,
                    lineHeight = 34.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(8.dp))
                Text("Создавай сценарии, соединяй шаги и автоматизируй рутину прямо на телефоне.",
                    color = Color(0xFFE7E1FA), style = typography.bodyMedium)
                Spacer(Modifier.height(20.dp))
                Button(
                    onClick = onCreateScript,
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color.White, contentColor = Color(0xFF35205E)
                    ),
                    modifier = Modifier.fillMaxWidth().height(52.dp)
                ) {
                    Icon(Icons.Default.Add, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Создать автоматизацию", fontWeight = FontWeight.Bold)
                }
                Spacer(Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.CheckCircle, contentDescription = null,
                        tint = Color(0xFF8FF0C8), modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Сценарии выполняются локально, без обязательного AI",
                        color = Color(0xFFD9D0FF), fontSize = 11.sp)
                }
            }
        }

        Spacer(Modifier.height(24.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Обзор системы", style = typography.titleLarge,
                color = colors.onSurface, fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f))
            Text("ЛОКАЛЬНАЯ СВОДКА", color = colors.onSurfaceVariant,
                fontSize = 9.sp, letterSpacing = 0.5.sp)
        }
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            MetricCard("Сценарии", scripts.size.toString(), "создано", colors.primary,
                Modifier.weight(1f))
            MetricCard("Расписания", scheduledCount.toString(), "активно", colors.success,
                Modifier.weight(1f))
            MetricCard("Ошибки", errorCount.toString(), "в истории", colors.error,
                Modifier.weight(1f))
        }
        Spacer(Modifier.height(10.dp))
        Surface(
            color = colors.surface,
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier.fillMaxWidth().border(1.dp, colors.outlineVariant.copy(alpha = 0.5f),
                RoundedCornerShape(18.dp))
        ) {
            Row(Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(38.dp).clip(RoundedCornerShape(13.dp))
                    .background(colors.primary.copy(alpha = 0.13f)), contentAlignment = Alignment.Center) {
                    Icon(Icons.Default.PlayArrow, contentDescription = null, tint = colors.primary)
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("Фоновые задачи", color = colors.onSurface,
                        style = typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    Text("В очереди или выполняются", color = colors.onSurfaceVariant,
                        style = typography.bodySmall)
                }
                Text(activeBackgroundCount.toString(), color = colors.primary, fontSize = 24.sp,
                    fontWeight = FontWeight.Bold)
            }
        }

        Spacer(Modifier.height(26.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Быстрый доступ", style = typography.titleLarge,
                color = colors.onSurface, fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f))
        }
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            ShortcutCard("Шаблоны", "Готовые идеи", Icons.Default.AutoAwesome, colors.primary,
                Modifier.weight(1f), onTemplateClick)
            ShortcutCard("История", "Запуски и ошибки", Icons.Default.History, colors.tertiary,
                Modifier.weight(1f), onHistoryClick)
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            ShortcutCard("Браузер", "Сайты и авторизация", Icons.Default.Language, colors.secondary,
                Modifier.weight(1f), onBrowserClick)
            ShortcutCard("AI Agents", "Профили задач", Icons.Default.AutoAwesome, colors.primary,
                Modifier.weight(1f), onAgentsClick)
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            ShortcutCard("Сценарии", "Редактор автоматизаций", Icons.Default.PlayArrow, colors.primary,
                Modifier.weight(1f), onCreateScript)
            ShortcutCard("Локальный ИИ", "Чат и GGUF-модель", Icons.Default.AutoAwesome, colors.tertiary,
                Modifier.weight(1f), onLocalAiClick)
        }

        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            ShortcutCard("Рабочее место", "Браузер + ИИ", Icons.Default.ViewQuilt, colors.secondary,
                Modifier.weight(1f), onWorkspaceClick)
            ShortcutCard("Интеграции", "API и сервисы", Icons.Default.Link, colors.primary,
                Modifier.weight(1f), onIntegrationsClick)
        }

        Spacer(Modifier.height(26.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Твои сценарии", style = typography.titleLarge,
                color = colors.onSurface, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            Text(scripts.size.toString(), color = colors.onSurfaceVariant, style = typography.labelMedium)
        }
        Spacer(Modifier.height(12.dp))
        if (scripts.isEmpty()) {
            Surface(color = colors.surface, shape = RoundedCornerShape(22.dp),
                modifier = Modifier.fillMaxWidth().border(1.dp,
                    colors.outlineVariant.copy(alpha = 0.5f), RoundedCornerShape(22.dp))) {
                Column(Modifier.padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(Modifier.size(58.dp).clip(RoundedCornerShape(20.dp))
                        .background(colors.primary.copy(alpha = 0.12f)), contentAlignment = Alignment.Center) {
                        Icon(Icons.Default.AutoAwesome, contentDescription = null,
                            tint = colors.primary, modifier = Modifier.size(29.dp))
                    }
                    Spacer(Modifier.height(14.dp))
                    Text("Начни с первой идеи", color = colors.onSurface,
                        style = typography.titleMedium, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(6.dp))
                    Text("Создай свой первый сценарий или выбери шаблон — дальше всё можно настроить.",
                        color = colors.onSurfaceVariant, style = typography.bodyMedium)
                    Spacer(Modifier.height(16.dp))
                    Button(onClick = onCreateScript, shape = RoundedCornerShape(14.dp)) {
                        Icon(Icons.Default.Add, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text("Создать первый сценарий")
                    }
                }
            }
        } else {
            scripts.take(8).forEach { script ->
                Surface(
                    color = colors.surface,
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier.fillMaxWidth().padding(bottom = 9.dp)
                        .border(1.dp, colors.outlineVariant.copy(alpha = 0.45f), RoundedCornerShape(18.dp))
                        .clickable { onScriptClick(script) }
                ) {
                    Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(44.dp).clip(RoundedCornerShape(14.dp))
                            .background(Brush.linearGradient(listOf(colors.primary.copy(alpha = 0.18f),
                                colors.tertiary.copy(alpha = 0.12f)))), contentAlignment = Alignment.Center) {
                            Icon(Icons.Default.PlayArrow, contentDescription = null,
                                tint = colors.primary, modifier = Modifier.size(24.dp))
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(script.name, color = colors.onSurface, style = typography.titleSmall,
                                fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Spacer(Modifier.height(3.dp))
                            Text("${script.steps.size} шагов · версия ${script.version}",
                                color = colors.onSurfaceVariant, style = typography.bodySmall)
                        }
                        Icon(Icons.Default.ChevronRight, contentDescription = null,
                            tint = colors.onSurfaceVariant, modifier = Modifier.size(18.dp))
                    }
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        Text("Создано для автоматизации без лишней сложности.",
            color = colors.onSurfaceVariant, style = typography.bodySmall,
            modifier = Modifier.align(Alignment.CenterHorizontally))
    }
}

@Composable
private fun MetricCard(
    title: String,
    value: String,
    caption: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    val colors = hubColors()
    Surface(
        modifier = modifier,
        color = colors.surface,
        shape = RoundedCornerShape(18.dp),
        tonalElevation = 1.dp
    ) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 14.dp)) {
            Box(Modifier.size(7.dp).clip(CircleShape).background(accent))
            Spacer(Modifier.height(10.dp))
            Text(value, color = colors.onSurface, fontSize = 25.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(3.dp))
            Text(title, color = colors.onSurface, style = hubTypography().labelMedium,
                fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(caption, color = colors.onSurfaceVariant, fontSize = 10.sp)
        }
    }
}

@Composable
private fun ShortcutCard(
    title: String,
    subtitle: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    accent: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val colors = hubColors()
    Surface(
        modifier = modifier.clickable(onClick = onClick),
        color = colors.surface,
        shape = RoundedCornerShape(20.dp),
        tonalElevation = 1.dp
    ) {
        Column(Modifier.padding(16.dp)) {
            Box(Modifier.size(42.dp).clip(RoundedCornerShape(14.dp))
                .background(accent.copy(alpha = 0.13f)), contentAlignment = Alignment.Center) {
                Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(23.dp))
            }
            Spacer(Modifier.height(13.dp))
            Text(title, color = colors.onSurface, style = hubTypography().titleSmall,
                fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(3.dp))
            Text(subtitle, color = colors.onSurfaceVariant, style = hubTypography().bodySmall,
                maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}
