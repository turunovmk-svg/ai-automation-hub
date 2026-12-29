package com.minis.aiautomationhub.ui

import androidx.compose.ui.graphics.vector.ImageVector
import com.minis.aiautomationhub.script.ScriptStatus
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Send

/**
 * Статус индикатора состояния компонента.
 */
enum class IndexStatus {
    Ok, Warn, Error
}

/**
 * Шаг маршрута для визуализации в экранах онбординга, интеграций, деталей сценария.
 */
data class RouteStep(
    val label: String,
    val icon: ImageVector,
    val done: Boolean = false,
    val active: Boolean = false
)

/**
 * Элемент телеметрии на домашнем экране.
 */
data class TelemetryItem(
    val value: String,
    val label: String,
    val lime: Boolean = false
)

/**
 * Иконки общего назначения для UI.
 */
object CommonIcons {
    val theme: ImageVector = Icons.Filled.CheckCircle
    val sync: ImageVector = Icons.Filled.Sync
    val routeApi: ImageVector = Icons.Filled.Link
    val routeCheck: ImageVector = Icons.Filled.CheckCircle
    val routeTg: ImageVector = Icons.Filled.Send
    val routeLock: ImageVector = Icons.Filled.Lock
    val routeJournal: ImageVector = Icons.Filled.History
    val routeAi: ImageVector = Icons.Filled.Info
    val trash: ImageVector = Icons.Filled.Delete
}

/**
 * Преобразование IndexStatus в ScriptStatus (для отображения в UI).
 */
fun IndexStatus.toScriptStatus(): ScriptStatus = when (this) {
    IndexStatus.Ok -> ScriptStatus.RUNNING
    IndexStatus.Error -> ScriptStatus.FAILED
    IndexStatus.Warn -> ScriptStatus.QUEUED
}
