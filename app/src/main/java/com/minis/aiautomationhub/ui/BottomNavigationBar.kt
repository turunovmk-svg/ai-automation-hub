package com.minis.aiautomationhub.ui

import android.content.Context
import com.minis.aiautomationhub.R
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import com.minis.aiautomationhub.ui.hubColors
import com.minis.aiautomationhub.ui.hubTypography
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Основная мобильная навигация AI Automation Hub.
 * Первые четыре позиции закреплены по пользовательским задачам, а не по порядку enum.
 * Все остальные разделы доступны через «Ещё»; ни один маршрут не теряется.
 */
enum class HubScreenRoute(
    @androidx.annotation.StringRes val labelRes: Int,
    val icon: androidx.compose.material.icons.Icons.Filled.() -> androidx.compose.ui.graphics.vector.ImageVector
) {
    Home(R.string.nav_home, { Home }),
    Routes(R.string.nav_routes, { List }),
    Management(R.string.nav_management, { Build }),
    Scenarios(R.string.nav_scenarios, { Add }),
    Templates(R.string.nav_templates, { AutoAwesome }),
    History(R.string.nav_history, { History }),
    Integrations(R.string.nav_integrations, { Sync }),
    Settings(R.string.nav_settings, { Settings }),
    Account(R.string.nav_account, { AccountCircle }),
    Secrets(R.string.nav_secrets, { Lock }),
    Schedules(R.string.nav_schedules, { Schedule }),
    Confirmations(R.string.nav_confirmations, { Notifications }),
    AiGenerate(R.string.nav_ai, { AutoAwesome }),
    Browser(R.string.nav_browser, { Language }),
    Diagnostics(R.string.nav_diagnostics, { Build }),
    McpTools(R.string.nav_mcp_tools, { Build }),
    Connections(R.string.nav_connections, { Link }),
    Permissions(R.string.nav_permissions, { Lock })
}

internal fun primaryNavigationRoutes(): List<HubScreenRoute> = listOf(
    HubScreenRoute.Home,
    HubScreenRoute.Routes,
    HubScreenRoute.History,
    HubScreenRoute.Management
)

internal fun overflowNavigationRoutes(): List<HubScreenRoute> =
    HubScreenRoute.values().filterNot {
        it in primaryNavigationRoutes() || it == HubScreenRoute.Scenarios || it == HubScreenRoute.AiGenerate
    }

@Composable
fun BottomNavigationBar(
    selectedRoute: HubScreenRoute,
    onRouteSelected: (HubScreenRoute) -> Unit,
) {
    val colors = hubColors()
    // Четыре основных пользовательских задачи + доступ ко всем остальным разделам.
    val visible = primaryNavigationRoutes()
    val hidden = overflowNavigationRoutes()
    var moreExpanded by remember { mutableStateOf(false) }
    val context = LocalContext.current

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
                val selected = selectedRoute == route
                NavigationItem(
                    route = route,
                    selected = selected,
                    onClick = { onRouteSelected(route) }
                )
            }
            // «Ещё» — настоящий список остальных разделов, а не переход в настройки.
            Box(modifier = Modifier.weight(1f)) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = HubSpacing.minTouchTarget)
                        .semantics {
                            selected = selectedRoute in hidden
                            stateDescription = context.getString(
                                if (selectedRoute in hidden) R.string.accessibility_selected
                                else R.string.accessibility_not_selected
                            )
                        }
                        .clickable(role = Role.Button, onClickLabel = context.getString(R.string.nav_more)) { moreExpanded = true }
                        .padding(vertical = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(
                        imageVector = Icons.Filled.MoreHoriz,
                        contentDescription = null,
                        tint = if (selectedRoute in hidden) colors.plot else colors.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = context.getString(R.string.nav_more),
                        style = hubTypography().monoSmall.copy(
                            color = if (selectedRoute in hidden) colors.plot else colors.onSurfaceVariant
                        ),
                        maxLines = 1
                    )
                }
                DropdownMenu(
                    expanded = moreExpanded,
                    onDismissRequest = { moreExpanded = false }
                ) {
                    hidden.forEach { route ->
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = context.getString(route.labelRes),
                                    style = hubTypography().bodyLarge
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = route.icon(Icons.Filled),
                                    contentDescription = null
                                )
                            },
                            onClick = {
                                moreExpanded = false
                                onRouteSelected(route)
                            },
                            modifier = Modifier.heightIn(min = HubSpacing.minTouchTarget)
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
    label: Int = route.labelRes,
    icon: androidx.compose.material.icons.Icons.Filled.() -> androidx.compose.ui.graphics.vector.ImageVector = route.icon
) {
    val colors = hubColors()
    val typography = hubTypography()
    val context = LocalContext.current
    Column(
        modifier = Modifier
            .weight(1f)
            .semantics {
                this.selected = selected
                stateDescription = context.getString(
                    if (selected) R.string.accessibility_selected
                    else R.string.accessibility_not_selected
                )
            }
            .clickable(role = Role.Tab, onClickLabel = context.getString(label)) { onClick() }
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
            text = context.getString(label),
            style = typography.monoSmall.copy(
                color = if (selected) colors.plot else colors.onSurfaceVariant
            ),
            maxLines = 1,
            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
        )
    }
}

