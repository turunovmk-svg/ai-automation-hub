package com.minis.aiautomationhub.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material.MaterialTheme
import androidx.compose.material.ColorScheme
import androidx.compose.material.Typography
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.ui.graphics.Color

/**
 * Единая тема приложения AI Automation Hub.
 *
 * Поддерживает три режима: светлая, тёмная и системная.
 * Цвета следуют метафоре «оперативного листа» (графит + перо).
 */

sealed object ThemeMode {
    object Light : ThemeMode()
    object Dark : ThemeMode()
    object System : ThemeMode()
}

@Composable
fun rememberThemeMode(): MutableState<ThemeMode> {
    val mode = rememberSaveable(stateSaver = ThemeModeSaver) { mutableStateOf(ThemeMode.System) }
    return mode
}

private val ThemeModeSaver: Saver<ThemeMode, Any> = listSaver(
    save = { listOf(it.toString()) },
    restore = { list ->
        val str = list.firstOrNull() ?: "System"
        when (str) {
            "Light" -> ThemeMode.Light
            "Dark" -> ThemeMode.Dark
            else -> ThemeMode.System
        }
    }
)

private fun ThemeMode.toString(): String = when (this) {
    is ThemeMode.Light -> "Light"
    is ThemeMode.Dark -> "Dark"
    is ThemeMode.System -> "System"
}

/**
 * Корневая тема приложения.
 */
@Composable
fun HubTheme(
    themeMode: MutableState<ThemeMode> = rememberThemeMode(),
    content: @Composable () -> Unit
) {
    val colors = when (themeMode.value) {
        ThemeMode.Light -> LightHubColors
        ThemeMode.Dark -> DarkHubColors
        ThemeMode.System -> if (isSystemInDarkTheme()) DarkHubColors else LightHubColors
    }

    CompositionLocalProvider(
        LocalHubColors provides colors,
        LocalHubTypography provides LightHubTypography,
        MaterialTheme(
            colorScheme = toColorScheme(colors),
            typography = toMaterialTypography(LightHubTypography),
            content = content
        )
    )
}

/** Преобразование HubColors в Material ColorScheme. */
private fun toColorScheme(c: HubColors): ColorScheme =
    ColorScheme(
        brightness = if (c == DarkHubColors) Color.Dark else Color.Light,
        primary = c.plot,
        onPrimary = c.plotInverse,
        primaryContainer = c.plotContainer,
        onPrimaryContainer = c.plotInverse,
        secondary = c.onSurfaceVariant,
        onSecondary = c.onSurface,
        secondaryContainer = c.surfaceElevated,
        onSecondaryContainer = c.onSurfaceVariant,
        tertiary = c.outlineVariant,
        onTertiary = c.onSurface,
        error = c.error,
        onError = c.onError,
        errorContainer = c.error,
        background = c.background,
        onBackground = c.onSurface,
        surface = c.surface,
        onSurface = c.onSurface,
        surfaceVariant = c.surfaceElevated,
        onSurfaceVariant = c.onSurfaceVariant,
        inverseSurface = c.surface,
        inverseOnSurface = c.onSurfaceInverse,
        inversePrimary = c.plotContainer
    )

private fun toMaterialTypography(t: HubTypography): Typography =
    Typography(
        displayLarge = t.displayLarge,
        displayMedium = t.headlineLarge,
        displaySmall = t.titleLarge,
        headlineLarge = t.headlineLarge,
        headlineMedium = t.titleLarge,
        headlineSmall = t.titleMedium,
        titleLarge = t.titleLarge,
        titleMedium = t.titleMedium,
        titleSmall = t.bodySmall,
        bodyLarge = t.bodyLarge,
        bodyMedium = t.bodyMedium,
        bodySmall = t.bodySmall,
        labelLarge = t.labelLarge,
        labelMedium = t.labelMedium,
        labelSmall = t.labelSmall
    )

/** Текущие цвета темы. */
@Composable
fun hubColors(): HubColors = LocalHubColors.current

/** Текущая типографика. */
@Composable
fun hubTypography(): HubTypography = LocalHubTypography.current

// =============================================================================
// CompositionLocals
// =============================================================================

val LocalHubColors = androidx.compose.runtime.compositionLocalOf { LightHubColors }
val LocalHubTypography = androidx.compose.runtime.compositionLocalOf { LightHubTypography }
