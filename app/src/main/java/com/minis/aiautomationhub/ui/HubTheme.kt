package com.minis.aiautomationhub.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material.MaterialTheme
import androidx.compose.material.darkColors
import androidx.compose.material.lightColors
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.material3.MaterialTheme as Material3Theme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable

enum class ThemeMode { Light, Dark, System }

private val ThemeModeSaver: Saver<ThemeMode, String> = Saver(
    save = { it.name },
    restore = { value -> runCatching { ThemeMode.valueOf(value) }.getOrDefault(ThemeMode.System) }
)

@Composable
fun rememberThemeMode(): MutableState<ThemeMode> =
    rememberSaveable(stateSaver = ThemeModeSaver) { mutableStateOf(ThemeMode.System) }

val LocalHubColors = compositionLocalOf { LightHubColors }
val LocalHubTypography = compositionLocalOf { LightHubTypography }

@Composable
fun hubColors(): HubColors = LocalHubColors.current

@Composable
fun hubTypography(): HubTypography = LocalHubTypography.current

@Composable
fun HubTheme(
    themeMode: MutableState<ThemeMode> = rememberThemeMode(),
    content: @Composable () -> Unit
) {
    val dark = when (themeMode.value) {
        ThemeMode.Light -> false
        ThemeMode.Dark -> true
        ThemeMode.System -> isSystemInDarkTheme()
    }
    val colors = if (dark) DarkHubColors else LightHubColors
    val material2Colors = if (dark) {
        darkColors(
            primary = colors.primary,
            primaryVariant = colors.primaryContainer,
            secondary = colors.secondary,
            background = colors.background,
            surface = colors.surface,
            error = colors.error,
            onPrimary = colors.onPrimary,
            onSecondary = colors.onSecondary,
            onBackground = colors.onSurface,
            onSurface = colors.onSurface,
            onError = colors.onError
        )
    } else {
        lightColors(
            primary = colors.primary,
            primaryVariant = colors.primaryContainer,
            secondary = colors.secondary,
            background = colors.background,
            surface = colors.surface,
            error = colors.error,
            onPrimary = colors.onPrimary,
            onSecondary = colors.onSecondary,
            onBackground = colors.onSurface,
            onSurface = colors.onSurface,
            onError = colors.onError
        )
    }
    val material3Colors = if (dark) {
        darkColorScheme(
            primary = colors.primary,
            onPrimary = colors.onPrimary,
            primaryContainer = colors.primaryContainer,
            onPrimaryContainer = colors.onPrimaryContainer,
            secondary = colors.secondary,
            onSecondary = colors.onSecondary,
            tertiary = colors.tertiary,
            onTertiary = colors.onTertiary,
            background = colors.background,
            onBackground = colors.onSurface,
            surface = colors.surface,
            onSurface = colors.onSurface,
            surfaceVariant = colors.surfaceVariant,
            onSurfaceVariant = colors.onSurfaceVariant,
            error = colors.error,
            onError = colors.onError,
            errorContainer = colors.errorContainer,
            onErrorContainer = colors.onErrorContainer,
            outline = colors.outline,
            outlineVariant = colors.outlineVariant,
            scrim = colors.scrim
        )
    } else {
        lightColorScheme(
            primary = colors.primary,
            onPrimary = colors.onPrimary,
            primaryContainer = colors.primaryContainer,
            onPrimaryContainer = colors.onPrimaryContainer,
            secondary = colors.secondary,
            onSecondary = colors.onSecondary,
            tertiary = colors.tertiary,
            onTertiary = colors.onTertiary,
            background = colors.background,
            onBackground = colors.onSurface,
            surface = colors.surface,
            onSurface = colors.onSurface,
            surfaceVariant = colors.surfaceVariant,
            onSurfaceVariant = colors.onSurfaceVariant,
            error = colors.error,
            onError = colors.onError,
            errorContainer = colors.errorContainer,
            onErrorContainer = colors.onErrorContainer,
            outline = colors.outline,
            outlineVariant = colors.outlineVariant,
            scrim = colors.scrim
        )
    }
    CompositionLocalProvider(
        LocalHubColors provides colors,
        LocalHubTypography provides if (dark) DarkHubTypography else LightHubTypography
    ) {
        MaterialTheme(colors = material2Colors) {
            Material3Theme(colorScheme = material3Colors, content = content)
        }
    }
}
