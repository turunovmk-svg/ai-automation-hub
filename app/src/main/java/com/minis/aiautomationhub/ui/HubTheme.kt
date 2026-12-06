package com.minis.aiautomationhub.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.FontWeight
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.sp

val LocalHubColors = compositionLocalOf { LightHubColors }

/**
 * Текущие цвета темы (удобный доступ из любого composable внутри HubTheme).
 * Использует [LocalHubColors].
 */
@Composable
fun hubColors(): HubColors = LocalHubColors.current

/**
 * Режим темы (светлая / тёмная / системная).
 */
sealed object ThemeMode {
    object Light : ThemeMode()
    object Dark : ThemeMode()
    object System : ThemeMode()
}

/**
 * Запоминает выбор темы между перезапусками через [rememberSaveable].
 */
@Composable
fun rememberThemeMode(): MutableState<ThemeMode> {
    return rememberSaveable(
        stateSaver = ThemeModeSaver
    ) {
        mutableStateOf(ThemeMode.System)
    }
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
 * Тема приложения: предоставляет [LocalHubColors] и оборачивает контент.
 *
 * @param themeMode выбранный режим темы (Light / Dark / System)
 * @param content контент экрана
 */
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
    CompositionLocalProvider(LocalHubColors provides colors) {
        MaterialTheme {
            content()
        }
    }
}

/**
 * Типографика темы.
 */
data class HubTypography(
    val displayLarge: TextStyle,
    val displayMedium: TextStyle,
    val displaySmall: TextStyle,
    val headlineLarge: TextStyle,
    val headlineMedium: TextStyle,
    val headlineSmall: TextStyle,
    val titleLarge: TextStyle,
    val titleMedium: TextStyle,
    val titleSmall: TextStyle,
    val bodyLarge: TextStyle,
    val bodyMedium: TextStyle,
    val bodySmall: TextStyle,
    val labelLarge: TextStyle,
    val labelMedium: TextStyle,
    val labelSmall: TextStyle,
)

fun HubTextStyle(
    fontSize: Int,
    fontWeight: FontWeight = FontWeight.Normal,
    lineHeight: Int? = null,
    letterSpacing: Float = 0f
): TextStyle =
    TextStyle(
        fontSize = fontSize.sp,
        fontWeight = fontWeight,
        lineHeight = lineHeight?.let { it.sp },
        letterSpacing = letterSpacing
    )

val LightHubTypography = HubTypography(
    displayLarge = HubTextStyle(57, FontWeight.Normal, lineHeight = 64),
    displayMedium = HubTextStyle(45, FontWeight.Normal, lineHeight = 52),
    displaySmall = HubTextStyle(36, FontWeight.Normal, lineHeight = 44),
    headlineLarge = HubTextStyle(32, FontWeight.Normal, lineHeight = 40),
    headlineMedium = HubTextStyle(28, FontWeight.Normal, lineHeight = 36),
    headlineSmall = HubTextStyle(24, FontWeight.Normal, lineHeight = 32),
    titleLarge = HubTextStyle(22, FontWeight.Normal, lineHeight = 28),
    titleMedium = HubTextStyle(16, FontWeight.Medium, lineHeight = 24),
    titleSmall = HubTextStyle(14, FontWeight.Medium, lineHeight = 20),
    bodyLarge = HubTextStyle(16, FontWeight.Normal, lineHeight = 24),
    bodyMedium = HubTextStyle(14, FontWeight.Normal, lineHeight = 20),
    bodySmall = HubTextStyle(12, FontWeight.Normal, lineHeight = 16),
    labelLarge = HubTextStyle(14, FontWeight.Medium, lineHeight = 20),
    labelMedium = HubTextStyle(12, FontWeight.Medium, lineHeight = 16),
    labelSmall = HubTextStyle(11, FontWeight.Medium, lineHeight = 16)
)

val DarkHubTypography = LightHubTypography

val LocalHubTypography = compositionLocalOf { LightHubTypography }

/**
 * Текущая типографика темы (удобный доступ из любого composable внутри HubTheme).
 */
@Composable
fun hubTypography(): HubTypography = LocalHubTypography.current
