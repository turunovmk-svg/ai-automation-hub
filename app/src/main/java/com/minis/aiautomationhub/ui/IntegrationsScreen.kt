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
fun IntegrationsScreen(
    context: Context,
    onAddIntegration: () -> Unit = {},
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
                title = "Интеграции",
                subtitle = "АВТОРИЗАЦИЯ · СЕКРЕТЫ · ВЕБХУКИ"
            )

            // Индекс сервисов
            IndexBlock(
                title = "Сервисы",
                linkLabel = "добавить →",
                scripts = scripts,
                onScriptClick = {}
            )

            // Безопасность секретов
            RunBlock(
                label = "Безопасность секретов",
                number = "KeyStore",
                time = "",
                suffix = "",
                name = "Шифрование AES-GCM",
                meta = "все токены и пароли хранятся в зашифрованном хранилище устройства",
                steps = listOf(
                    RouteStep("OK", icons.routeCheck, done = true, active = true),
                    RouteStep("OK", icons.routeCheck, done = true, active = true),
                    RouteStep("LOCK", icons.routeLock, done = false, active = false)
                ),
                onRunNow = {},
                onOpenScenario = {}
            )

            // Пустое состояние маскирования
            SecretsEmptyState()

            Button(
                onClick = onAddIntegration,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(HubComponent.ghostButtonHeight),
                colors = androidx.compose.material3.ButtonDefaults.buttonColors(
                    containerColor = Color.Transparent
                ),
                shape = HubShape.none
            ) {
                Row(horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                    androidx.compose.material.icons.filled.Add(Icons.Default, contentDescription = null, tint = colors.onSurface)
                    Text(text = "ДОБАВИТЬ ИНТЕГРАЦИЮ →", style = typography.monoMedium, color = colors.onSurface)
                }
            }
        }

        // Фиксированный док
        Dock(
            items = listOf(
                DockItem(icon = icons.dockPulse, label = "Пульс", active = false),
                DockItem(icon = icons.dockRoutes, label = "Маршруты", active = false),
                DockItem(icon = icons.dockJournal, label = "Журнал", active = false),
                DockItem(icon = icons.dockIntegrations, label = "Интеграции", active = true),
                DockItem(icon = icons.dockSettings, label = "Настройки", active = false)
            )
        )
    }
}

// =============================================================================
// Вспомогательные компоненты для IntegrationsScreen
// =============================================================================

@Composable
private fun SecretsEmptyState() {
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
            text = "Маскирование в логах",
            style = typography.headlineLarge.copy(fontSize = 14.sp, fontWeight = androidx.compose.ui.text.FontWeight.W600),
            color = colors.onSurfaceVariant
        )
        androidx.compose.foundation.layout.Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = "Секреты автоматически маскируются (*****) в журнале выполнения и уведомлениях.",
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
    val routeLock = androidx.compose.material.icons.filled.Lock
    val routeCheck = androidx.compose.material.icons.filled.CheckCircle
    val dockPulse = androidx.compose.material.icons.filled.GridView
    val dockRoutes = androidx.compose.material.icons.filled.List
    val dockJournal = androidx.compose.material.icons.filled.History
    val dockIntegrations = androidx.compose.material.icons.filled.AutoAwesome
    val dockSettings = androidx.compose.material.icons.filled.Settings
}
