package com.minis.aiautomationhub.ui

import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.fillMaxSize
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
        commonStatusBar()

        // Основное полотно
        commonSheet {
            commonMarginalia("ЛИСТ 014 · ИНТЕГРАЦИИ · HUB/07")

            commonMasthead(
                title = "Интеграции",
                subtitle = "АВТОРИЗАЦИЯ · СЕКРЕТЫ · ВЕБХУКИ"
            )

            // Индекс сервисов
            commonIndexBlock(
                title = "Сервисы",
                linkLabel = "добавить →",
                scripts = scripts,
                onScriptClick = {}
            )

            // Безопасность секретов
            commonRunBlock(
                label = "Безопасность секретов",
                number = "KeyStore",
                time = "",
                suffix = "",
                name = "Шифрование AES-GCM",
                meta = "все токены и пароли хранятся в зашифрованном хранилище устройства",
                steps = listOf(
                    RouteStep("OK", commonIcons.routeCheck, done = true, active = true),
                    RouteStep("OK", commonIcons.routeCheck, done = true, active = true),
                    RouteStep("LOCK", commonIcons.routeLock, done = false, active = false)
                ),
                onRunNow = {},
                onOpenScenario = {}
            )

            // Пустое состояние маскирования
            commonEmptyState(
                title = "Маскирование в логах",
                subtitle = "Секреты автоматически маскируются (*****) в журнале выполнения и уведомлениях."
            )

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
        commonDock(
            items = listOf(
                DockItem(icon = commonIcons.dockPulse, label = "Пульс", active = false),
                DockItem(icon = commonIcons.dockRoutes, label = "Маршруты", active = false),
                DockItem(icon = commonIcons.dockJournal, label = "Журнал", active = false),
                DockItem(icon = commonIcons.dockIntegrations, label = "Интеграции", active = true),
                DockItem(icon = commonIcons.dockSettings, label = "Настройки", active = false)
            )
        )
    }
}
