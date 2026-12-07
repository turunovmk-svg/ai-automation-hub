package com.minis.aiautomationhub.ui

import androidx.compose.runtime.saveable.rememberSaveable

import androidx.compose.runtime.setValue

import androidx.compose.material.icons.filled.*

import androidx.compose.foundation.layout.*

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccessAlarm
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.Surface
import androidx.compose.material.Text
import androidx.compose.material.Icon
import androidx.compose.material.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

enum class HubScreenRoute(
    val label: String,
    val icon: ImageVector
) {
    Home("Главная", Icons.Default.Home),
    Scenarios("Сценарии", Icons.Default.Add),
    Templates("Шаблоны", Icons.Default.AutoAwesome),
    History("История", Icons.Default.History),
    Integrations("Интеграции", Icons.Default.Link),
    Browser("Браузер", Icons.Default.Language),
    Agents("Агенты", Icons.Default.AutoAwesome),
    Workspace("Рабочее место", Icons.Default.ViewQuilt),
    Settings("Настройки", Icons.Default.Settings),
    LocalAi("Локальный ИИ", Icons.Default.AutoAwesome),
    Account("Аккаунт", Icons.Default.Person)
}

@Composable
fun BottomNavigationBar(
    selectedRoute: HubScreenRoute,
    onRouteSelected: (HubScreenRoute) -> Unit,
) {
    val colors = hubColors()
    val visible = HubScreenRoute.values().take(5)

    Surface(
        color = colors.surface,
        modifier = Modifier
            .fillMaxWidth()
            .height(HubComponent.bottomNavHeight)
            .clip(HubShape.card)
            .border(
                width = 1.dp,
                color = colors.outlineVariant,
                shape = HubShape.card
            ),
        shape = HubShape.card
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = androidx.compose.foundation.layout.Arrangement.SpaceEvenly
        ) {
            visible.forEach { route ->
                val selected = selectedRoute == route
                NavigationItem(
                    route = route,
                    selected = selected,
                    onClick = { onRouteSelected(route) }
                )
            }
            NavigationItem(
                route = HubScreenRoute.Settings,
                selected = selectedRoute == HubScreenRoute.Settings,
                label = "Ещё",
                icon = Icons.Default.Settings,
                onClick = { onRouteSelected(HubScreenRoute.Settings) }
            )
        }
    }
}

@Composable
private fun RowScope.NavigationItem(
    route: HubScreenRoute,
    selected: Boolean,
    onClick: () -> Unit,
    label: String = route.label,
    icon: ImageVector = route.icon
) {
    val colors = hubColors()
    val typography = hubTypography()
    Column(
        modifier = Modifier
            .weight(1f)
            .padding(horizontal = 3.dp, vertical = 4.dp)
            .clip(androidx.compose.foundation.shape.RoundedCornerShape(15.dp))
            .background(if (selected) colors.primary.copy(alpha = 0.13f) else Color.Transparent)
            .clickable { onClick() }
            .padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = if (selected) colors.primary else colors.onSurfaceVariant,
            modifier = Modifier.size(22.dp)
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = label,
            style = typography.caption.copy(
                color = if (selected) colors.primary else colors.onSurfaceVariant
            ),
            fontSize = 9.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

