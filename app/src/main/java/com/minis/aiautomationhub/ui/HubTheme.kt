package com.minis.aiautomationhub.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.graphics.Color

/**
 * Единая тема приложения AI Automation Hub.
 *
 * Поддерживает три режима: светлая, тёмная и системная.
 * Цвета следуют метафоре «оперативного листа» (графит + перо).
 */

sealed class ThemeMode {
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
    save = { listOf(it.persistenceKey()) },
    restore = { list ->
        themeModeFromPersistenceKey(list.firstOrNull() as? String)
    }
)

/** Stable values for rememberSaveable; never depend on Any.toString() identity output. */
internal fun ThemeMode.persistenceKey(): String = when (this) {
    ThemeMode.Light -> "Light"
    ThemeMode.Dark -> "Dark"
    ThemeMode.System -> "System"
}

internal fun themeModeFromPersistenceKey(key: String?): ThemeMode = when (key) {
    "Light" -> ThemeMode.Light
    "Dark" -> ThemeMode.Dark
    else -> ThemeMode.System
}

/**
 * Корневая тема приложения.
 */
@Composable
fun HubTheme(
    themeMode: ThemeMode,
    content: @Composable () -> Unit
) {
    val colors = when (themeMode) {
        ThemeMode.Light -> LightHubColors
        ThemeMode.Dark -> DarkHubColors
        ThemeMode.System -> if (isSystemInDarkTheme()) DarkHubColors else LightHubColors
    }

    val typography = if (colors == DarkHubColors) DarkHubTypography else LightHubTypography

    MaterialTheme(
        colorScheme = toColorScheme(colors),
        typography = toMaterialTypography(typography)
    ) {
        CompositionLocalProvider(
            LocalHubColors provides colors,
            LocalHubTypography provides typography,
            content = content
        )
    }
}

/** Преобразование HubColors в Material3 ColorScheme. */
private fun toColorScheme(c: HubColors): ColorScheme {
    val isDark = c == DarkHubColors
    return if (isDark) {
        androidx.compose.material3.darkColorScheme(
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
            inversePrimary = c.plotContainer,
            outline = c.outlineVariant,
            outlineVariant = c.outlineVariant
        )
    } else {
        androidx.compose.material3.lightColorScheme(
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
            inversePrimary = c.plotContainer,
            outline = c.outlineVariant,
            outlineVariant = c.outlineVariant
        )
    }
}

private fun toMaterialTypography(t: HubTypography): Typography =
    Typography(
        displayLarge = t.displayLarge,
        displayMedium = t.headlineLarge,
        headlineLarge = t.headlineLarge,
        headlineMedium = t.headlineLarge,
        titleLarge = t.titleLarge,
        bodyLarge = t.bodyLarge,
        bodyMedium = t.bodyMedium,
        labelLarge = t.labelLarge,
        labelMedium = t.labelMedium,
        labelSmall = t.labelSmall
    )
