package com.minis.aiautomationhub.ui

import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.minis.aiautomationhub.security.AuthorizationChecker
import com.minis.aiautomationhub.security.PermissionRequirement
import com.minis.aiautomationhub.security.PermissionType
import com.minis.aiautomationhub.security.RiskLevel
import com.minis.aiautomationhub.security.SecurityDecision
import com.minis.aiautomationhub.security.SecurityEvent
import com.minis.aiautomationhub.security.StandardPermissionRequirements
import com.minis.aiautomationhub.security.StandardSecurityRules
import com.minis.aiautomationhub.security.SecurityGuard
import com.minis.aiautomationhub.ui.hubColors
import com.minis.aiautomationhub.ui.hubTypography

/**
 * Экран «Разрешения» — управление доступом и подтверждениями.
 *
 * Показывает:
 * - список инструментов и их требования к разрешениям
 * - историю событий безопасности (кто, что, когда, результат)
 * - действующие правила доступа и журнал решений безопасности
 *
 * Все проверки выполняются на уровне исполнения, а не только скрывают
 * элементы в интерфейсе.
 */
@Composable
fun PermissionsScreen(
    context: Context,
    securityGuard: SecurityGuard,
    authorizationChecker: AuthorizationChecker,
) {
    val colors = hubColors()
    val typography = hubTypography()
    val scope = rememberCoroutineScope()

    var events by remember { mutableStateOf(emptyList<SecurityEvent>()) }
    var refreshKey by remember { mutableStateOf(0) }

    // Загружаем события безопасности
    var loaded by remember { mutableStateOf(false) }
    if (!loaded) {
        loaded = true
        scope.launch {
            events = authorizationChecker.getAllSecurityEvents(50)
            refreshKey++
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        commonStatusBar()

        commonSheet(scrollable = true) {
            commonMarginalia("ЛИСТ 014 · РАЗРЕШЕНИЯ · HUB/07")

            commonMasthead(
                title = "Разрешения",
                subtitle = "ПОЛИТИКА ДОСТУПА · АУДИТ"
            )
            Text(
                text = "Этот экран показывает правила исполнения и журнал решений. Системные разрешения Android изменяются в настройках устройства.",
                style = typography.bodySmall,
                color = colors.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = HubSpacing.screenPadding, vertical = 8.dp)
            )

            // Требования к разрешениям по инструментам
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = HubSpacing.screenPadding, top = 12.dp, end = HubSpacing.screenPadding)
            ) {
                Text(
                    text = "ТРЕБОВАНИЯ К РАЗРЕШЕНИЯМ ПО ИНСТРУМЕНТАМ",
                    style = typography.monoSmall,
                    color = colors.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 6.dp)
                )
                StandardSecurityRules.rules.entries.forEach { (toolName, rule) ->
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp)
                            .background(colors.surfaceElevated, RoundedCornerShape(2.dp))
                            .padding(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = toolName,
                                    style = typography.bodyLarge,
                                    color = colors.onSurface
                                )
                                Text(
                                    text = rule.permissionRequirement.description,
                                    style = typography.bodySmall,
                                    color = colors.onSurfaceVariant,
                                    modifier = Modifier.padding(top = 2.dp)
                                )
                                Text(
                                    text = "уровень риска: ${rule.permissionRequirement.riskLevel.name}",
                                    style = typography.monoSmall,
                                    color = colors.plot,
                                )
                            }
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalAlignment = Alignment.End
                            ) {
                                Text(
                                    text = if (rule.permissionRequirement.requiresExplicitConfirmation) "требует подтверждения" else "автоматически",
                                    style = typography.monoSmall,
                                    color = if (rule.permissionRequirement.requiresExplicitConfirmation) colors.warning else colors.plot,
                                )
                                Text(
                                    text = "лимит: ${rule.maxCallsPerHour}/ч",
                                    style = typography.monoSmall,
                                    color = colors.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }

            // История событий безопасности
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = HubSpacing.screenPadding, top = 20.dp, end = HubSpacing.screenPadding)
            ) {
                Text(
                    text = "СОБЫТИЯ БЕЗОПАСНОСТИ (${events.size})",
                    style = typography.monoSmall,
                    color = colors.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 6.dp)
                )
                if (events.isEmpty()) {
                    Text(
                        text = "Событий безопасности не зафиксировано.",
                        style = typography.bodyMedium,
                        color = colors.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 20.dp)
                    )
                } else {
                    LazyColumn(modifier = Modifier.fillMaxWidth()) {
                        items(items = events, key = { it.id }) { event ->
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 4.dp)
                                    .background(colors.surfaceElevated, RoundedCornerShape(2.dp))
                                    .padding(12.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = event.toolName ?: "система",
                                            style = typography.bodyMedium,
                                            color = colors.onSurface
                                        )
                                        Text(
                                            text = event.operation ?: "—",
                                            style = typography.monoSmall,
                                            color = colors.onSurfaceVariant,
                                            modifier = Modifier.padding(top = 2.dp)
                                        )
                                        Text(
                                            text = event.timestamp.toString().substringAfter("T").substringBefore("."),
                                            style = typography.monoSmall,
                                            color = colors.onSurfaceVariant,
                                        )
                                    }
                                    Column(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalAlignment = Alignment.End
                                    ) {
                                        val (statusText, statusColor) = when (event.decision) {
                                            is SecurityDecision.Allowed -> "РАЗРЕШЕНО" to colors.plot
                                            is SecurityDecision.Denied -> "ЗАБЛОКИРОВАНО" to colors.error
                                            is SecurityDecision.RequiresConfirmation -> "ПОДТВЕРЖДЕНИЕ" to colors.warning
                                            is SecurityDecision.Restricted -> "ОГРАНИЧЕНО" to colors.warning
                                        }
                                        Text(
                                            text = statusText,
                                            style = typography.monoSmall,
                                            color = statusColor,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        commonDock(
            items = listOf(
                DockItem(icon = commonIcons.dockPulse, label = "Пульс", active = false),
                DockItem(icon = commonIcons.dockRoutes, label = "Маршруты", active = false),
                DockItem(icon = commonIcons.dockJournal, label = "Журнал", active = false),
                DockItem(icon = commonIcons.dockIntegrations, label = "Интеграции", active = false),
                DockItem(icon = commonIcons.dockSettings, label = "Настройки", active = false)
            )
        )
    }
}

