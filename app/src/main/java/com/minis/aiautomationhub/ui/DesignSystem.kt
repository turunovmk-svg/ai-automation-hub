package com.minis.aiautomationhub.ui

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.FontWeight
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.percent
import androidx.compose.ui.unit.sp

/**
 * Единая профессиональная дизайн-система приложения AI Automation Hub.
 *
 * Основана на Material Design 3 principles:
 * - семантические цвета (поверхность, контейнер, акцент, ошибка)
 * - типографическая шкала с чёткой иерархией
 * - интервалы сбалансированы для касания пальцем (минимальный целевой объект 48dp)
 * - радиусы скругления едины для карточек, диалогов, полей ввода
 *
 * Все размеры в dp, шрифты в sp. Цвета заданы для светлой и тёмной тем.
 */

// =============================================================================
// Цвета (семантические)
// =============================================================================

data class HubColors(
    // Поверхности
    val background: Color,
    val surface: Color,
    val surfaceVariant: Color,
    // Контент
    val onSurface: Color,
    val onSurfaceVariant: Color,
    val onSurfaceInverse: Color,
    // Акцент / действие
    val primary: Color,
    val onPrimary: Color,
    val primaryContainer: Color,
    val onPrimaryContainer: Color,
    // Состояния
    val secondary: Color,
    val onSecondary: Color,
    val tertiary: Color,
    val onTertiary: Color,
    // Ошибка / успех / предупреждение
    val error: Color,
    val onError: Color,
    val errorContainer: Color,
    val success: Color,
    val onSuccess: Color,
    val successContainer: Color,
    val warning: Color,
    val onWarning: Color,
    val warningContainer: Color,
    // Разделители и границы
    val outline: Color,
    val outlineVariant: Color,
    val scrim: Color,
    // Состояние выполнения
    val activeStatus: Color,
    val completedStatus: Color,
    val idleStatus: Color,
    // Вспомогательные
    val bannerBackground: Color,
    val indicator: Color,
    val card: Color,
    val indentBackground: Color,
    val divider: Color,
    val codeBackground: Color
)

private val Purple600 = Color(0xFFB462F1)
private val Purple500Dark = Color(0xFFB462F1)
private val Purple900 = Color(0xFF8E29B9)
private val Purple100 = Color(0xFFF0E7FF)
private val Purple300Dark = Color(0xFF683B9B)
private val ErrorDark = Color(0xFFCF6679)
private val SuccessDark = Color(0xFF81C784)
private val WarningDark = Color(0xFFFFD18A)
private val SurfaceLight = Color(0xFFFFFFFF)
private val SurfaceDark = Color(0xFF1C1B1F)
private val BackgroundLight = Color(0xFFF8F7FA)
private val BackgroundDark = Color(0xFF121114)
private val OnSurfaceLight = Color(0xFF1C1B1F)
private val OnSurfaceDark = Color(0xFFE6E1E5)
private val OutlineLight = Color(0xFF7F7C84)
private val OutlineDark = Color(0xFF4F4D53)

val LightHubColors = HubColors(
    background = BackgroundLight,
    surface = SurfaceLight,
    surfaceVariant = Color(0xFFF3F1F5),
    onSurface = OnSurfaceLight,
    onSurfaceVariant = Color(0xFF4F4D53),
    onSurfaceInverse = Color(0xFFF8F7FA),
    primary = Purple600,
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Purple100,
    onPrimaryContainer = Purple900,
    secondary = Color(0xFF625B71),
    onSecondary = Color(0xFFFFFFFF),
    tertiary = Color(0xFF6D577C),
    onTertiary = Color(0xFFFFFFFF),
    error = Color(0xFFBA1A1A),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFF9DEDE),
    success = Color(0xFF2E7D32),
    onSuccess = Color(0xFFFFFFFF),
    successContainer = Color(0xFFE8F5E9),
    warning = Color(0xFFF57C00),
    onWarning = Color(0xFFFFFFFF),
    warningContainer = Color(0xFFFFF3E0),
    outline = OutlineLight,
    outlineVariant = Color(0xFFC4C1C9),
    scrim = Color(0x80000000),
    activeStatus = Purple600,
    completedStatus = Color(0xFF2E7D32),
    idleStatus = Color(0xFF9E9AA3),
    bannerBackground = Color(0xFFFFF3E0),
    indicator = Color(0xFFBC7AFF),
    card = Color(0xFFFFFFFF),
    indentBackground = Color(0xFFF7F5FB),
    divider = Color(0xFFE0E0E0),
    codeBackground = Color(0xFFF0F0F0)
)

val DarkHubColors = HubColors(
    background = BackgroundDark,
    surface = SurfaceDark,
    surfaceVariant = Color(0xFF29282D),
    onSurface = OnSurfaceDark,
    onSurfaceVariant = Color(0xFFCAC4D0),
    onSurfaceInverse = Color(0xFF343138),
    primary = Purple500Dark,
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Purple300Dark,
    onPrimaryContainer = Purple900,
    secondary = Color(0xFFB0A9B9),
    onSecondary = Color(0xFF343138),
    tertiary = Color(0xFFEDD6E6),
    onTertiary = Color(0xFF3E2259),
    error = ErrorDark,
    onError = Color(0xFF371218),
    errorContainer = Color(0xFF4A1E24),
    success = SuccessDark,
    onSuccess = Color(0xFF1B311D),
    successContainer = Color(0xFF234322),
    warning = WarningDark,
    onWarning = Color(0xFF3A2800),
    warningContainer = Color(0xFF42310D),
    outline = OutlineDark,
    outlineVariant = Color(0xFF333138),
    scrim = Color(0x80000000),
    activeStatus = Purple500Dark,
    completedStatus = Color(0xFF81C784),
    idleStatus = Color(0xFF6E6971),
    bannerBackground = Color(0xFF3E2F23),
    indicator = Color(0xFFB462F1),
    card = Color(0xFF1E1E1E),
    indentBackground = Color(0xFF1A1626),
    divider = Color(0xFF333333),
    codeBackground = Color(0xFF252525)
)

// =============================================================================
// Типографика
// =============================================================================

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
    val labelSmall: TextStyle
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

// =============================================================================
// Интервалы (spacing)
// =============================================================================

object HubSpacing {
    val xs = 4.dp
    val s = 8.dp
    val m = 12.dp
    val l = 16.dp
    val xl = 20.dp
    val xxl = 24.dp
    val xxxl = 32.dp

    val screenPadding = 16.dp
    val cardPadding = 16.dp
    val dialogPadding = 24.dp
    val listItemVerticalPadding = 8.dp
    val listItemHorizontalPadding = 16.dp
    val fieldVerticalPadding = 12.dp
    val fieldHorizontalPadding = 12.dp
    val bottomNavHeight = 56.dp
    val topAppBarHeight = 56.dp
    val fabSize = 56.dp
    val minTouchTarget = 48.dp
}

// =============================================================================
// Радиусы скругления
// =============================================================================

object HubShape {
    val small = RoundedCornerShape(4.dp)
    val medium = RoundedCornerShape(8.dp)
    val large = RoundedCornerShape(12.dp)
    val full = RoundedCornerShape(50.percent)
    val card = RoundedCornerShape(12.dp)
    val dialog = RoundedCornerShape(16.dp)
}

// =============================================================================
// Размеры компонентов
// =============================================================================

object HubComponent {
    val iconSizeSmall = 18.dp
    val iconSizeMedium = 24.dp
    val iconSizeLarge = 32.dp
    val buttonHeight = 36.dp
    val buttonHeightLarge = 48.dp
    val fieldHeight = 48.dp
    val chipHeight = 32.dp
    val avatarSize = 40.dp
    val listItemHeight = 48.dp
    val listItemHeightLarge = 56.dp
    val switchWidth = 48.dp
    val switchHeight = 24.dp
    val checkboxSize = 24.dp
    val radioSize = 24.dp
}

// =============================================================================
// Анимация
// =============================================================================

object HubDuration {
    val fast = 150
    val normal = 250
    val slow = 375
}
