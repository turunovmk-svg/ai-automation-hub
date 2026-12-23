package com.minis.aiautomationhub.ui

import com.minis.aiautomationhub.R

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.TextUnitType

/**
 * Единая профессиональная дизайн-система приложения AI Automation Hub.
 *
 * Метрофора: «Оперативный лист» — чертёж на миллиметровке.
 * Графитовый фон, тонкие линии, один сигнальный цвет (перо),
 * контрастная типографика и минимум декоративных карточек без градиентов.
 *
 * Все размеры в dp, шрифты в sp.
 */

// =============================================================================
// Цвета (семантические)
// =============================================================================

data class HubColors(
    // Графит — deepest ink
    val background: Color,
    val surface: Color,
    val surfaceElevated: Color,
    // Бумажные чернила
    val onSurface: Color,
    val onSurfaceVariant: Color,
    val onSurfaceInverse: Color,
    // Волосные линии
    val outline: Color,
    val outlineVariant: Color,
    // Сигнал пера (акцент)
    val plot: Color,
    val plotInverse: Color,
    val plotContainer: Color,
    // Состояния
    val activeStatus: Color,
    val completedStatus: Color,
    val idleStatus: Color,
    val warning: Color,
    val onWarning: Color,
    val error: Color,
    val onError: Color,
    // Дополнительно
    val scrim: Color
)

private val Ink = Color(0xFF0A0B0C)
private val SurfaceDark = Color(0xFF111315)
private val SurfaceElevatedDark = Color(0xFF181B1E)
private val Paper = Color(0xFFF3F0E8)
private val PaperVariant = Color(0xFF9CA3A9)
// Darker neutral for light surfaces: keep secondary text readable at phone sizes.
private val PaperVariantLight = Color(0xFF555B60)
private val PaperTertiary = Color(0xFF5F666C)
private val Plot = Color(0xFFC6F24E)
private val PlotInverse = Color(0xFF0A0B0C)
private val RuleDark = Color(0xFF23272B)
private val RuleVariantDark = Color(0xFF30363B)
private val Warn = Color(0xFFE9A93C)
private val Err = Color(0xFFFF6A55)

private val SurfaceLight = Color(0xFFFFFFFF)
private val SurfaceElevatedLight = Color(0xFFF5F2E8)
private val OutlineLight = Color(0xFFC9C4B8)
private val OutlineVariantLight = Color(0xFFB8B2A5)

val LightHubColors = HubColors(
    background = SurfaceLight,
    surface = SurfaceLight,
    surfaceElevated = SurfaceElevatedLight,
    onSurface = Ink,
    onSurfaceVariant = PaperVariantLight,
    onSurfaceInverse = SurfaceLight,
    outline = OutlineLight,
    outlineVariant = OutlineVariantLight,
    plot = Plot,
    plotInverse = PlotInverse,
    plotContainer = Color(0xFFEFFBDA),
    activeStatus = Plot,
    completedStatus = Color(0xFF2E7D32),
    idleStatus = PaperTertiary,
    warning = Warn,
    onWarning = Ink,
    error = Err,
    onError = Ink,
    scrim = Color(0x80000000)
)

val DarkHubColors = HubColors(
    background = Ink,
    surface = SurfaceDark,
    surfaceElevated = SurfaceElevatedDark,
    onSurface = Paper,
    onSurfaceVariant = PaperVariant,
    onSurfaceInverse = SurfaceDark,
    outline = RuleDark,
    outlineVariant = RuleVariantDark,
    plot = Plot,
    plotInverse = PlotInverse,
    plotContainer = Color(0xFF1B2512),
    activeStatus = Plot,
    completedStatus = Color(0xFF34D399),
    idleStatus = PaperTertiary,
    warning = Warn,
    onWarning = Ink,
    error = Err,
    onError = Ink,
    scrim = Color(0x80000000)
)

// =============================================================================
// Типографика
// =============================================================================

data class HubTypography(
    val displayLarge: TextStyle,
    val headlineLarge: TextStyle,
    val titleLarge: TextStyle,
    val titleMedium: TextStyle,
    val bodyLarge: TextStyle,
    val bodyMedium: TextStyle,
    val bodySmall: TextStyle,
    val labelLarge: TextStyle,
    val labelMedium: TextStyle,
    val labelSmall: TextStyle,
    val monoLarge: TextStyle,
    val monoMedium: TextStyle,
    val monoSmall: TextStyle
)

fun HubTextStyle(
    fontSize: Int,
    fontWeight: FontWeight = FontWeight.Normal,
    lineHeight: Int? = null,
    letterSpacing: Float = 0f,
    fontFamily: androidx.compose.ui.text.font.FontFamily = Archivo
): TextStyle =
    TextStyle(
        fontSize = fontSize.sp,
        fontWeight = fontWeight,
        fontFamily = fontFamily,
        lineHeight = lineHeight?.let { it.sp } ?: TextUnit.Unspecified,
        letterSpacing = TextUnit(letterSpacing, TextUnitType.Sp)
    )

/** Bundled SIL Open Font License typefaces for consistent rendering across devices. */
val Archivo = androidx.compose.ui.text.font.FontFamily(
    androidx.compose.ui.text.font.Font(R.font.archivo_variable, FontWeight.Normal),
    androidx.compose.ui.text.font.Font(R.font.archivo_variable, FontWeight.Bold)
)

val Mono = androidx.compose.ui.text.font.FontFamily(
    androidx.compose.ui.text.font.Font(R.font.ibm_plex_mono_regular, FontWeight.Normal),
    androidx.compose.ui.text.font.Font(R.font.ibm_plex_mono_medium, FontWeight.Medium),
    androidx.compose.ui.text.font.Font(R.font.ibm_plex_mono_bold, FontWeight.Bold)
)

val LightHubTypography = HubTypography(
    displayLarge = HubTextStyle(32, FontWeight.W800, lineHeight = 38, letterSpacing = -0.5f),
    headlineLarge = HubTextStyle(26, FontWeight.W800, lineHeight = 32, letterSpacing = -0.4f),
    titleLarge = HubTextStyle(16, FontWeight.W700, lineHeight = 22, letterSpacing = 0.4f),
    titleMedium = HubTextStyle(14, FontWeight.W600, lineHeight = 20, letterSpacing = 0.2f),
    bodyLarge = HubTextStyle(15, FontWeight.W500, lineHeight = 22, letterSpacing = 0.1f),
    bodyMedium = HubTextStyle(13, FontWeight.W500, lineHeight = 20, letterSpacing = 0.1f),
    bodySmall = HubTextStyle(12, FontWeight.W500, lineHeight = 18, letterSpacing = 0.1f),
    labelLarge = HubTextStyle(13, FontWeight.W600, lineHeight = 18, letterSpacing = 0.3f),
    labelMedium = HubTextStyle(11, FontWeight.W600, lineHeight = 16, letterSpacing = 0.3f),
    labelSmall = HubTextStyle(10, FontWeight.W600, lineHeight = 14, letterSpacing = 0.3f),
    monoLarge = HubTextStyle(16, FontWeight.W500, lineHeight = 22, fontFamily = Mono),
    monoMedium = HubTextStyle(13, FontWeight.W500, lineHeight = 20, fontFamily = Mono),
    monoSmall = HubTextStyle(11, FontWeight.W500, lineHeight = 18, fontFamily = Mono)
)

val DarkHubTypography = LightHubTypography

/**
 * CompositionLocal текущей палитры. Подставляется HubTheme через
 * [androidx.compose.runtime.CompositionLocalProvider].
 */
val LocalHubColors = compositionLocalOf { LightHubColors }

/**
 * CompositionLocal текущей типографики.
 */
val LocalHubTypography = compositionLocalOf { LightHubTypography }

// =============================================================================
// Интервалы (spacing)
// =============================================================================

/**
 * Текущая палитра (чтение CompositionLocal).
 * Доступна на всех экранах: hubColors().plot / .onSurface / …
 */
@androidx.compose.runtime.Composable
fun hubColors(): HubColors = LocalHubColors.current

/** Текущая типографика. */
@androidx.compose.runtime.Composable
fun hubTypography(): HubTypography = LocalHubTypography.current

object HubSpacing {
    val xs = 4.dp
    val s = 8.dp
    val m = 12.dp
    val l = 16.dp
    val xl = 20.dp
    val xxl = 24.dp
    val xxxl = 32.dp

    val screenPadding = 20.dp
    val bottomNavHeight = 80.dp
    val minTouchTarget = 48.dp
    val ruleHeight = 1.dp
    val dockHeight = 64.dp
}

// =============================================================================
// Радиусы скругления (только у маленьких иконок, кнопки — острые)
// =============================================================================

object HubShape {
    val small = RoundedCornerShape(2.dp)
    val medium = RoundedCornerShape(4.dp)
    val large = RoundedCornerShape(8.dp)
    val full = RoundedCornerShape(50.dp)
    val none = RoundedCornerShape(0.dp)
}

// =============================================================================
// Размеры компонентов
// =============================================================================

object HubComponent {
    val iconSize = 20.dp
    val iconSizeSmall = 16.dp
    val routeBoxSize = 34.dp
    val routeBoxStroke = 1.5f
    val buttonHeight = 52.dp
    val ghostButtonHeight = 44.dp
    val dockItemIconSize = 19.dp
    val dockHeight = 64.dp
}

// =============================================================================
// Анимация
// =============================================================================

object HubDuration {
    val fast = 150
    val normal = 250
    val slow = 375
}
