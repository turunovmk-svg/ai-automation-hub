package com.minis.aiautomationhub.ui

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Shared semantic palette for every app screen. */
data class HubColors(
    val background: Color,
    val surface: Color,
    val surfaceVariant: Color,
    val onSurface: Color,
    val onSurfaceVariant: Color,
    val onSurfaceInverse: Color,
    val primary: Color,
    val onPrimary: Color,
    val primaryContainer: Color,
    val onPrimaryContainer: Color,
    val secondary: Color,
    val onSecondary: Color,
    val tertiary: Color,
    val onTertiary: Color,
    val error: Color,
    val onError: Color,
    val errorContainer: Color,
    val success: Color,
    val onSuccess: Color,
    val successContainer: Color,
    val warning: Color,
    val onWarning: Color,
    val warningContainer: Color,
    val outline: Color,
    val outlineVariant: Color,
    val scrim: Color,
    val activeStatus: Color,
    val completedStatus: Color,
    val idleStatus: Color,
    val bannerBackground: Color,
    val indicator: Color,
    val card: Color = surface,
    val indentBackground: Color = surfaceVariant,
    val codeBackground: Color = surfaceVariant,
    val onErrorContainer: Color = onError,
    val divider: Color = outlineVariant
)

val LightHubColors = HubColors(
    background = Color(0xFFF8F7FA), surface = Color(0xFFFFFFFF), surfaceVariant = Color(0xFFF3F1F5),
    onSurface = Color(0xFF1C1B1F), onSurfaceVariant = Color(0xFF4F4D53), onSurfaceInverse = Color(0xFFF8F7FA),
    primary = Color(0xFF7B2CBF), onPrimary = Color.White, primaryContainer = Color(0xFFEBDDFF), onPrimaryContainer = Color(0xFF3B0764),
    secondary = Color(0xFF625B71), onSecondary = Color.White, tertiary = Color(0xFF6D577C), onTertiary = Color.White,
    error = Color(0xFFBA1A1A), onError = Color.White, errorContainer = Color(0xFFF9DEDE),
    success = Color(0xFF2E7D32), onSuccess = Color.White, successContainer = Color(0xFFE8F5E9),
    warning = Color(0xFFF57C00), onWarning = Color.White, warningContainer = Color(0xFFFFF3E0),
    outline = Color(0xFF7F7C84), outlineVariant = Color(0xFFC4C1C9), scrim = Color(0x80000000),
    activeStatus = Color(0xFF7B2CBF), completedStatus = Color(0xFF2E7D32), idleStatus = Color(0xFF9E9AA3),
    bannerBackground = Color(0xFFFFF3E0), indicator = Color(0xFF7B2CBF),
    card = Color.White, indentBackground = Color(0xFFF3F1F5), codeBackground = Color(0xFFF0EEF2),
    onErrorContainer = Color(0xFF410E0B)
)

val DarkHubColors = HubColors(
    background = Color(0xFF121114), surface = Color(0xFF1C1B1F), surfaceVariant = Color(0xFF29282D),
    onSurface = Color(0xFFE6E1E5), onSurfaceVariant = Color(0xFFCAC4D0), onSurfaceInverse = Color(0xFF343138),
    primary = Color(0xFFD0BCFF), onPrimary = Color(0xFF381E72), primaryContainer = Color(0xFF4F378B), onPrimaryContainer = Color(0xFFEADDFF),
    secondary = Color(0xFFB0A9B9), onSecondary = Color(0xFF343138), tertiary = Color(0xFFEDD6E6), onTertiary = Color(0xFF3E2259),
    error = Color(0xFFFFB4AB), onError = Color(0xFF690005), errorContainer = Color(0xFF93000A),
    success = Color(0xFF81C784), onSuccess = Color(0xFF1B311D), successContainer = Color(0xFF234322),
    warning = Color(0xFFFFD18A), onWarning = Color(0xFF3A2800), warningContainer = Color(0xFF42310D),
    outline = Color(0xFF938F99), outlineVariant = Color(0xFF49454F), scrim = Color(0x80000000),
    activeStatus = Color(0xFFD0BCFF), completedStatus = Color(0xFF81C784), idleStatus = Color(0xFF6E6971),
    bannerBackground = Color(0xFF3E2F23), indicator = Color(0xFFD0BCFF),
    card = Color(0xFF1C1B1F), indentBackground = Color(0xFF252329), codeBackground = Color(0xFF18171B),
    onErrorContainer = Color(0xFFFFDAD6)
)

data class HubTypography(
    val displayLarge: TextStyle, val displayMedium: TextStyle, val displaySmall: TextStyle,
    val headlineLarge: TextStyle, val headlineMedium: TextStyle, val headlineSmall: TextStyle,
    val titleLarge: TextStyle, val titleMedium: TextStyle, val titleSmall: TextStyle,
    val bodyLarge: TextStyle, val bodyMedium: TextStyle, val bodySmall: TextStyle,
    val labelLarge: TextStyle, val labelMedium: TextStyle, val labelSmall: TextStyle,
    val caption: TextStyle
)

fun HubTextStyle(
    fontSize: Int,
    fontWeight: FontWeight = FontWeight.Normal,
    lineHeight: Int? = null,
    letterSpacing: Float = 0f
): TextStyle = TextStyle(
    fontSize = fontSize.sp,
    fontWeight = fontWeight,
    lineHeight = lineHeight?.sp ?: androidx.compose.ui.unit.TextUnit.Unspecified,
    letterSpacing = letterSpacing.sp
)

val LightHubTypography = HubTypography(
    displayLarge = HubTextStyle(57, lineHeight = 64),
    displayMedium = HubTextStyle(45, lineHeight = 52),
    displaySmall = HubTextStyle(36, lineHeight = 44),
    headlineLarge = HubTextStyle(32, lineHeight = 40),
    headlineMedium = HubTextStyle(28, lineHeight = 36),
    headlineSmall = HubTextStyle(24, lineHeight = 32),
    titleLarge = HubTextStyle(22, lineHeight = 28),
    titleMedium = HubTextStyle(16, FontWeight.Medium, 24),
    titleSmall = HubTextStyle(14, FontWeight.Medium, 20),
    bodyLarge = HubTextStyle(16, lineHeight = 24),
    bodyMedium = HubTextStyle(14, lineHeight = 20),
    bodySmall = HubTextStyle(12, lineHeight = 16),
    labelLarge = HubTextStyle(14, FontWeight.Medium, 20),
    labelMedium = HubTextStyle(12, FontWeight.Medium, 16),
    labelSmall = HubTextStyle(11, FontWeight.Medium, 16),
    caption = HubTextStyle(10, lineHeight = 14)
)
val DarkHubTypography = LightHubTypography

object HubSpacing {
    val xs = 4.dp; val s = 8.dp; val m = 12.dp; val l = 16.dp
    val xl = 20.dp; val xxl = 24.dp; val xxxl = 32.dp
    val screenPadding = 16.dp; val cardPadding = 16.dp; val dialogPadding = 24.dp
    val listItemVerticalPadding = 8.dp; val listItemHorizontalPadding = 16.dp
    val fieldVerticalPadding = 12.dp; val fieldHorizontalPadding = 12.dp
    val bottomNavHeight = 64.dp; val topAppBarHeight = 56.dp
    val fabSize = 56.dp; val minTouchTarget = 48.dp
}
object HubShape {
    val small = RoundedCornerShape(4.dp)
    val medium = RoundedCornerShape(8.dp)
    val large = RoundedCornerShape(12.dp)
    val full = RoundedCornerShape(percent = 50)
    val card = RoundedCornerShape(12.dp)
    val dialog = RoundedCornerShape(16.dp)
}
object HubComponent {
    val iconSizeSmall = 18.dp; val iconSizeMedium = 24.dp; val iconSizeLarge = 32.dp
    val buttonHeight = 36.dp; val buttonHeightLarge = 48.dp; val fieldHeight = 48.dp
    val chipHeight = 32.dp; val avatarSize = 40.dp; val listItemHeight = 48.dp
    val listItemHeightLarge = 56.dp; val switchWidth = 48.dp; val switchHeight = 24.dp
    val checkboxSize = 24.dp; val radioSize = 24.dp
    val bottomNavHeight: Dp = HubSpacing.bottomNavHeight
}
object HubDuration { const val fast = 150; const val normal = 250; const val slow = 375 }
