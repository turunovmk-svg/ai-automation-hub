package com.minis.aiautomationhub.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.graphics.Color

/**
 * Единая цветовая система приложения (единый дизайн-язык).
 * Светлая и тёмная палитры; выбор — по системной теме устройства.
 */
data class HubColors(
    val background: Color,
    val card: Color,
    val onSurface: Color,
    val onSurfaceVariant: Color,
    val primary: Color,
    val onPrimary: Color,
    val error: Color,
    val divider: Color,
    val codeBackground: Color,
    val bannerBackground: Color,
    val activeStatus: Color,
    val indentBackground: Color
)

val LightHubColors = HubColors(
    background = Color(0xFFF5F5F5),
    card = Color(0xFFFFFFFF),
    onSurface = Color(0xFF333333),
    onSurfaceVariant = Color(0xFF666666),
    primary = Color(0xFF6200EE),
    onPrimary = Color(0xFFFFFFFF),
    error = Color(0xFFB00020),
    divider = Color(0xFFE0E0E0),
    codeBackground = Color(0xFFF0F0F0),
    bannerBackground = Color(0xFFFFF3E0),
    activeStatus = Color(0xFF4CAF50),
    indentBackground = Color(0xFFF7F5FB)
)

val DarkHubColors = HubColors(
    background = Color(0xFF121212),
    card = Color(0xFF1E1E1E),
    onSurface = Color(0xFFE8E8E8),
    onSurfaceVariant = Color(0xFFAAAAAA),
    primary = Color(0xFFBB86FC),
    onPrimary = Color(0xFF000000),
    error = Color(0xFFCF6679),
    divider = Color(0xFF333333),
    codeBackground = Color(0xFF252525),
    bannerBackground = Color(0xFF3A2F1A),
    activeStatus = Color(0xFF81C784),
    indentBackground = Color(0xFF1A1626)
)

val LocalHubColors = compositionLocalOf { LightHubColors }

/**
 * Тема приложения: предоставляет [LocalHubColors] и оборачивает контент.
 */
@Composable
fun HubTheme(
    dark: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colors = if (dark) DarkHubColors else LightHubColors
    CompositionLocalProvider(LocalHubColors provides colors) {
        MaterialTheme {
            content()
        }
    }
}
