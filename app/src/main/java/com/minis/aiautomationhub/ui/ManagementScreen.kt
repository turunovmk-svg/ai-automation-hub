package com.minis.aiautomationhub.ui

import androidx.compose.foundation.clickable
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

internal data class ManagementRouteGroup(
    val titleRes: Int,
    val routes: List<HubScreenRoute>
)

internal fun managementNavigationGroups(): List<ManagementRouteGroup> = listOf(
    ManagementRouteGroup(
        titleRes = com.minis.aiautomationhub.R.string.management_group_workflows,
        routes = listOf(HubScreenRoute.Templates, HubScreenRoute.Schedules, HubScreenRoute.Confirmations)
    ),
    ManagementRouteGroup(
        titleRes = com.minis.aiautomationhub.R.string.management_group_tools,
        routes = listOf(
            HubScreenRoute.Integrations, HubScreenRoute.Connections, HubScreenRoute.McpTools,
            HubScreenRoute.Browser, HubScreenRoute.Secrets, HubScreenRoute.Workspace
        )
    ),
    ManagementRouteGroup(
        titleRes = com.minis.aiautomationhub.R.string.management_group_app,
        routes = listOf(
            HubScreenRoute.Account, HubScreenRoute.Settings, HubScreenRoute.Permissions,
            HubScreenRoute.Diagnostics
        )
    )
)

@Composable
fun ManagementScreen(
    pendingConfirmations: Int,
    onRouteSelected: (HubScreenRoute) -> Unit
) {
    val colors = hubColors()
    val typography = hubTypography()
    val context = LocalContext.current
    var query by remember { mutableStateOf("") }
    val normalizedQuery = query.trim().lowercase()
    val groups = managementNavigationGroups()
    val filtered = groups.mapNotNull { group ->
        val matches = group.routes.filter { route ->
            normalizedQuery.isEmpty() ||
                context.getString(route.labelRes).lowercase().contains(normalizedQuery) ||
                context.getString(group.titleRes).lowercase().contains(normalizedQuery)
        }
        if (matches.isEmpty()) null else group.copy(routes = matches)
    }

    Column(
        modifier = Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 16.dp)
    ) {
        Text(
            text = "AI AUTOMATION HUB / CONTROL",
            style = typography.monoSmall,
            color = colors.plot
        )
        Text(
            text = stringResource(com.minis.aiautomationhub.R.string.management_title),
            style = typography.titleLarge,
            color = colors.onSurface
        )
        Text(
            text = stringResource(com.minis.aiautomationhub.R.string.management_subtitle),
            style = typography.bodyMedium,
            color = colors.onSurfaceVariant,
            modifier = Modifier.padding(top = 4.dp, bottom = 12.dp)
        )
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            label = { Text(stringResource(com.minis.aiautomationhub.R.string.management_search_hint)) }
        )
        Spacer(Modifier.height(12.dp))
        if (normalizedQuery.isNotEmpty() && filtered.isEmpty()) {
            Text(
                text = stringResource(com.minis.aiautomationhub.R.string.management_no_results),
                style = typography.bodyMedium,
                color = colors.onSurfaceVariant,
                modifier = Modifier.padding(vertical = 16.dp)
            )
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                filtered.forEach { group ->
                    item(key = "header-" + group.titleRes) {
                        Text(
                            text = stringResource(group.titleRes).uppercase(),
                            style = typography.monoSmall,
                            color = colors.onSurfaceVariant,
                            modifier = Modifier.padding(top = 12.dp, bottom = 4.dp)
                        )
                    }
                    items(group.routes, key = { it.name }) { route ->
                        val pending = route == HubScreenRoute.Confirmations && pendingConfirmations > 0
                        Column {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable(role = Role.Button, onClickLabel = context.getString(route.labelRes)) { onRouteSelected(route) }
                                    .padding(vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = route.icon(Icons.Filled),
                                    contentDescription = null,
                                    tint = if (pending) colors.warning else colors.plot,
                                    modifier = Modifier.size(22.dp)
                                )
                                Column(
                                    modifier = Modifier.weight(1f).padding(start = 12.dp, end = 8.dp)
                                ) {
                                    Text(
                                        text = stringResource(route.labelRes),
                                        style = typography.bodyLarge,
                                        color = colors.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (pending) {
                                        Text(
                                            text = stringResource(
                                                com.minis.aiautomationhub.R.string.management_pending_count,
                                                pendingConfirmations
                                            ),
                                            style = typography.monoSmall,
                                            color = colors.warning
                                        )
                                    }
                                }
                                if (pending) {
                                    Icon(
                                        imageVector = Icons.Filled.Notifications,
                                        contentDescription = null,
                                        tint = colors.warning,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                            HorizontalDivider(color = colors.outlineVariant)
                        }
                    }
                }
            }
        }
    }
}
