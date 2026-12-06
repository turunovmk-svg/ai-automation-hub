package com.minis.aiautomationhub.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material.MaterialTheme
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
    CompositionLocalProvider(
        LocalHubColors provides if (dark) DarkHubColors else LightHubColors,
        LocalHubTypography provides if (dark) DarkHubTypography else LightHubTypography
    ) {
        MaterialTheme(content = content)
    }
}
