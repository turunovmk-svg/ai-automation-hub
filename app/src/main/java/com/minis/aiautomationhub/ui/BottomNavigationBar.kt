package com.minis.aiautomationhub.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import com.minis.aiautomationhub.ui.hubColors
import com.minis.aiautomationhub.ui.hubTypography
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.AccessAlarm
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.Surface
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Нижняя навигация приложения AI Automation Hub.
 *
 * Разделы: Главная, Маршруты, Szenarios, История, Интеграции, Настройки, Аккаунт.
 * Для мобильного экрана помещаем 5 наиболее часто используемых, остальные — в «Ещё».
 */
enum class HubScreenRoute(
    val label: String,
    val icon: androidx.compose.material.icons.Icons.Filled.() -> androidx.compose.ui.graphics.vector.ImageVector
) {
    Home("Главная", { Home }),
    Routes("Маршруты", { List }),
    Scenarios("Сценарии", { Add }),
    Templates("Шаблоны", { AutoAwesome }),
    History("История", { History }),
    Integrations("Интеграции", { Sync }),
    Settings("Настройки", { Settings }),
    Account("Аккаунт", { AccountCircle }),
    Secrets("Секреты", { Lock }),
    Schedules("Расписания", { Schedule }),
    Notes("Заметки", { AccessAlarm }),
    Confirmations("Подтверждения", { Notifications }),
    AiGenerate("AI", { AutoAwesome }),
    Browser("Браузер", { Language }),
    Diagnostics("Диагностика", { Build })
}

@Composable
fun BottomNavigationBar(
    selectedRoute: HubScreenRoute,
    onRouteSelected: (HubScreenRoute) -> Unit,
) {
    val colors = hubColors()
    val typography = hubTypography()
    var moreExpanded by remember { mutableStateOf(false) }
    // Показываем пять разных основных разделов; «Сценарии» остаётся совместимым alias редактора «Маршруты».
    val visible = listOf(
        HubScreenRoute.Home,
        HubScreenRoute.Routes,
        HubScreenRoute.Templates,
        HubScreenRoute.History,
        HubScreenRoute.Integrations
    )
    val hidden = HubScreenRoute.values().filterNot {
        it in visible || it == HubScreenRoute.Scenarios
    }

    Surface(
        color = colors.surface,
        modifier = Modifier
            .fillMaxWidth()
            .height(HubComponent.dockHeight)
            .clip(HubShape.large)
            .border(
                width = 1.dp,
                color = colors.outlineVariant,
                shape = HubShape.large
            ),
        shape = HubShape.large
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = androidx.compose.foundation.layout.Arrangement.SpaceEvenly
        ) {
            visible.forEach { route ->
                val selected = selectedRoute == route || (route == HubScreenRoute.Routes && selectedRoute == HubScreenRoute.Scenarios)
                NavigationItem(
                    route = route,
                    selected = selected,
                    onClick = { onRouteSelected(route) }
                )
            }
            Box(modifier = Modifier.weight(1f)) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { moreExpanded = true }
                        .padding(vertical = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(
                        imageVector = Icons.Filled.Settings,
                        contentDescription = "Ещё",
                        tint = if (moreExpanded || selectedRoute in hidden) colors.plot else colors.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "Ещё",
                        style = typography.monoSmall,
                        color = if (moreExpanded || selectedRoute in hidden) colors.plot else colors.onSurfaceVariant
                    )
                }
                DropdownMenu(
                    expanded = moreExpanded,
                    onDismissRequest = { moreExpanded = false }
                ) {
                    hidden.forEach { route ->
                        DropdownMenuItem(
                            text = { Text(route.label) },
                            onClick = {
                                moreExpanded = false
                                onRouteSelected(route)
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = route.icon(Icons.Filled),
                                    contentDescription = null
                                )
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun androidx.compose.foundation.layout.RowScope.NavigationItem(
    route: HubScreenRoute,
    selected: Boolean,
    onClick: () -> Unit,
    label: String = route.label,
    icon: androidx.compose.material.icons.Icons.Filled.() -> androidx.compose.ui.graphics.vector.ImageVector = route.icon
) {
    val colors = hubColors()
    val typography = hubTypography()
    Column(
        modifier = Modifier
            .weight(1f)
            .clickable { onClick() }
            .padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(
            imageVector = icon(Icons.Filled),
            contentDescription = null,
            tint = if (selected) colors.plot else colors.onSurfaceVariant
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = label,
            style = typography.monoSmall.copy(
                color = if (selected) colors.plot else colors.onSurfaceVariant
            )
        )
    }
}

