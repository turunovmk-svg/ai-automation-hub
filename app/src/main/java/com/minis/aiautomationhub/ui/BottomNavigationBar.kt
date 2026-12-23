package com.minis.aiautomationhub.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.selection.selectable
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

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
    Confirmations("Подтверждения", { Notifications }),
    AiGenerate("AI", { AutoAwesome }),
    Browser("Браузер", { Language }),
    Diagnostics("Диагностика", { Build })
}

/** Phone-first navigation: four clear destinations plus a real overflow menu. */
@Composable
fun BottomNavigationBar(
    selectedRoute: HubScreenRoute,
    onRouteSelected: (HubScreenRoute) -> Unit,
) {
    val colors = hubColors()
    val primary = listOf(
        HubScreenRoute.Home,
        HubScreenRoute.Scenarios,
        HubScreenRoute.Templates,
        HubScreenRoute.History
    )
    // Routes is a legacy alias for the same editor/list shown by Scenarios; exposing both
    // created two navigation entries that opened identical content.
    val hidden = HubScreenRoute.values().filterNot { it in primary || it == HubScreenRoute.Routes }
    var moreExpanded by remember { mutableStateOf(false) }

    Surface(
        color = colors.surface,
        shape = RoundedCornerShape(topStart = 14.dp, topEnd = 14.dp),
        shadowElevation = 6.dp,
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .height(68.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            primary.forEach { route ->
                NavigationItem(
                    route = route,
                    selected = selectedRoute == route,
                    onClick = { onRouteSelected(route) }
                )
            }
            Column(
                modifier = Modifier
                    .weight(1f)
                    .clickable(role = Role.Button) { moreExpanded = true }
                    .background(
                        color = if (selectedRoute !in primary) colors.plotContainer else androidx.compose.ui.graphics.Color.Transparent,
                        shape = HubShape.small
                    )
                    .padding(vertical = 8.dp)
                    .then(Modifier),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Icon(
                    imageVector = HubScreenRoute.Settings.icon(Icons.Filled),
                    contentDescription = "Ещё",
                    tint = if (selectedRoute !in primary) colors.onSurface else colors.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "Ещё",
                    color = if (selectedRoute !in primary) colors.onSurface else colors.onSurfaceVariant,
                    style = hubTypography().monoSmall.copy(fontSize = 11.sp, lineHeight = 14.sp),
                    maxLines = 1
                )
                DropdownMenu(
                    expanded = moreExpanded,
                    onDismissRequest = { moreExpanded = false }
                ) {
                    hidden.forEach { route ->
                        DropdownMenuItem(
                            text = { Text(route.label, maxLines = 1) },
                            leadingIcon = {
                                Icon(
                                    imageVector = route.icon(Icons.Filled),
                                    contentDescription = null
                                )
                            },
                            onClick = {
                                moreExpanded = false
                                onRouteSelected(route)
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
    onClick: () -> Unit
) {
    val colors = hubColors()
    Column(
        modifier = Modifier
            .weight(1f)
            .selectable(selected = selected, role = Role.Tab, onClick = onClick)
            .background(
                color = if (selected) colors.plotContainer else androidx.compose.ui.graphics.Color.Transparent,
                shape = HubShape.small
            )
            .padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(
            imageVector = route.icon(Icons.Filled),
            contentDescription = route.label,
            tint = if (selected) colors.onSurface else colors.onSurfaceVariant
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = route.label,
            style = hubTypography().monoSmall.copy(
                color = if (selected) colors.onSurface else colors.onSurfaceVariant,
                fontSize = 11.sp,
                lineHeight = 14.sp
            ),
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Clip
        )
    }
}
