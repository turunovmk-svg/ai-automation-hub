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
fun AccountScreen(
    context: Context,
    onLogin: () -> Unit = {},
    onContinueLocal: () -> Unit = {},
    onClearCache: () -> Unit = {},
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
            commonMarginalia("ЛИСТ 014 · АККАУНТ · HUB/07")

            commonMasthead(
                title = "Аккаунт",
                subtitle = "ВХОД · СИНХРОНИЗАЦИЯ · ВЫХОД"
            )

            // Сессия
            commonIndexBlock(
                title = "Сессия",
                linkLabel = "",
                scripts = listOf(
                    scriptRow("01", "Пользователь", "не авторизован · локальный режим", IndexStatus.Warn, commonIcons.theme, active = false),
                    scriptRow("02", "Синхронизация", "облако · отключена", IndexStatus.Error, commonIcons.sync, active = false),
                    scriptRow("03", "Backend API", "не настроен · локально", IndexStatus.Ok, commonIcons.routeApi, active = true),
                ),
                onScriptClick = {}
            )

            // Действия
            commonRunBlock(
                label = "Действия",
                number = "аккаунт",
                time = "",
                suffix = "",
                name = "Войти в аккаунт",
                meta = "регистрация / вход через backend",
                steps = listOf(),
                onRunNow = onLogin,
                onOpenScenario = {}
            )

            accountEmptyState()

            Button(
                onClick = onLogin,
                modifier = Modifier.fillMaxWidth().height(HubComponent.buttonHeight),
                colors = androidx.compose.material3.ButtonDefaults.buttonColors(
                    containerColor = colors.plot,
                    contentColor = colors.plotInverse
                ),
                shape = HubShape.none
            ) {
                Row(horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                    androidx.compose.material.icons.filled.PlayArrow(Icons.Default, contentDescription = null, tint = colors.plotInverse)
                    Text(text = "ВОЙТИ", style = typography.monoMedium, color = colors.plotInverse)
                }
            }

            Button(
                onClick = onContinueLocal,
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
                    Text(text = "ПРОДОЛЖИТЬ ЛОКАЛЬНО →", style = typography.monoMedium, color = colors.onSurface)
                }
            }

            // Безопасность
            commonIndexBlock(
                title = "Безопасность",
                linkLabel = "",
                scripts = listOf(
                    scriptRow("04", "Хранилище секретов", "AES-GCM · KeyStore устройства", IndexStatus.Ok, commonIcons.routeCheck, active = true),
                    scriptRow("05", "Очистить локальные данные", "сброс кэша · без аккаунта", IndexStatus.Ok, commonIcons.trash, active = true),
                ),
                onScriptClick = {}
            )
        }

        // Фиксированный док
        commonDock(
            items = listOf(
                DockItem(icon = commonIcons.dockPulse, label = "Пульс", active = false),
                DockItem(icon = commonIcons.dockRoutes, label = "Маршруты", active = false),
                DockItem(icon = commonIcons.dockJournal, label = "Журнал", active = false),
                DockItem(icon = commonIcons.dockIntegrations, label = "Интеграции", active = false),
                DockItem(icon = commonIcons.dockSettings, label = "Настройки", active = true)
            )
        )
    }
}

// =============================================================================
// Вспомогательные компоненты для AccountScreen
// =============================================================================

@Composable
private fun accountEmptyState() {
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
            text = "Вход не выполнен",
            style = typography.headlineLarge.copy(fontSize = 14.sp, fontWeight = androidx.compose.ui.text.FontWeight.W600),
            color = colors.onSurfaceVariant
        )
        androidx.compose.foundation.layout.Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = "В локальном режиме все данные хранятся на устройстве. Синхронизация с сервером недоступна.",
            style = typography.monoSmall,
            color = colors.onSurfaceVariant,
            lineHeight = 1.6f
        )
    }
}

// =============================================================================
// Вспомогательные модели
// =============================================================================

private fun scriptRow(
    num: String,
    name: String,
    meta: String,
    status: IndexStatus,
    icon: androidx.compose.ui.graphics.ImageVector,
    active: Boolean = false
): ScriptDefinition {
    return ScriptDefinition(
        id = num,
        name = name,
        steps = emptyList(),
        status = when (status) {
            IndexStatus.Ok -> ScriptStatus.RUNNING
            IndexStatus.Error -> ScriptStatus.FAILED
            IndexStatus.Warn -> ScriptStatus.QUEUED
        },
        version = 1,
        layout = null
    )
}
