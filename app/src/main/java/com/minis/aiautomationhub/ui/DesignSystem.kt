package com.minis.aiautomationhub.ui

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.FontWeight
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.percent
import androidx.compose.ui.unit.sp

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
    val indicator: Color
)

val LightHubColors = HubColors(
    background = Color(0xFFF8F7FA), surface = Color(0xFFFFFFFF), surfaceVariant = Color(0xFFF3F1F5),
    onSurface = Color(0xFF1C1B1F), onSurfaceVariant = Color(0xFF4F4D53), onSurfaceInverse = Color(0xFFF8F7FA),
    primary = Color(0xFFB462F1), onPrimary = Color(0xFFFFFFFF), primaryContainer = Color(0xFFF0E7FF), onPrimaryContainer = Color(0xFF8E29B9),
    secondary = Color(0xFF625B71), onSecondary = Color(0xFFFFFFFF), tertiary = Color(0xFF6D577C), onTertiary = Color(0xFFFFFFFF),
    error = Color(0xFFBA1A1A), onError = Color(0xFFFFFFFF), errorContainer = Color(0xFFF9DEDE),
    success = Color(0xFF2E7D32), onSuccess = Color(0xFFFFFFFF), successContainer = Color(0xFFE8F5E9),
    warning = Color(0xFFF57C00), onWarning = Color(0xFFFFFFFF), warningContainer = Color(0xFFFFF3E0),
    outline = Color(0xFF7F7C84), outlineVariant = Color(0xFFC4C1C9), scrim = Color(0x80000000),
    activeStatus = Color(0xFFB462F1), completedStatus = Color(0xFF2E7D32), idleStatus = Color(0xFF9E9AA3),
    bannerBackground = Color(0xFFFFF3E0), indicator = Color(0xFFBC7AFF)
)

val DarkHubColors = HubColors(
    background = Color(0xFF121114), surface = Color(0xFF1C1B1F), surfaceVariant = Color(0xFF29282D),
    onSurface = Color(0xFFE6E1E5), onSurfaceVariant = Color(0xFFCAC4D0), onSurfaceInverse = Color(0xFF343138),
    primary = Color(0xFFB462F1), onPrimary = Color(0xFFFFFFFF), primaryContainer = Color(0xFF683B9B), onPrimaryContainer = Color(0xFF8E29B9),
    secondary = Color(0xFFB0A9B9), onSecondary = Color(0xFF343138), tertiary = Color(0xFFEDD6E6), onTertiary = Color(0xFF3E2259),
    error = Color(0xFFCF6679), onError = Color(0xFF371218), errorContainer = Color(0xFF4A1E24),
    success = Color(0xFF81C784), onSuccess = Color(0xFF1B311D), successContainer = Color(0xFF234322),
    warning = Color(0xFFFFD18A), onWarning = Color(0xFF3A2800), warningContainer = Color(0xFF42310D),
    outline = Color(0xFF4F4D53), outlineVariant = Color(0xFF333138), scrim = Color(0x80000000),
    activeStatus = Color(0xFFB462F1), completedStatus = Color(0xFF81C784), idleStatus = Color(0xFF6E6971),
    bannerBackground = Color(0xFF3E2F23), indicator = Color(0xFFB462F1)
)

data class HubTypography(
    val displayLarge: TextStyle, val displayMedium: TextStyle, val displaySmall: TextStyle,
    val headlineLarge: TextStyle, val headlineMedium: TextStyle, val headlineSmall: TextStyle,
    val titleLarge: TextStyle, val titleMedium: TextStyle, val titleSmall: TextStyle,
    val bodyLarge: TextStyle, val bodyMedium: TextStyle, val bodySmall: TextStyle,
    val labelLarge: TextStyle, val labelMedium: TextStyle, val labelSmall: TextStyle, val caption: TextStyle
)

fun HubTextStyle(fontSize: Int, fontWeight: FontWeight = FontWeight.Normal, lineHeight: Int? = null, letterSpacing: Float = 0f): TextStyle =
    TextStyle(fontSize = fontSize.sp, fontWeight = fontWeight, lineHeight = lineHeight?.let { it.sp }, letterSpacing = letterSpacing)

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
    labelSmall = HubTextStyle(11, FontWeight.Medium, lineHeight = 16),
    caption = HubTextStyle(10, FontWeight.Normal, lineHeight = 14)
)

val DarkHubTypography = LightHubTypography

object HubSpacing {
    val xs = 4.dp; val s = 8.dp; val m = 12.dp; val l = 16.dp; val xl = 20.dp; val xxl = 24.dp; val xxxl = 32.dp
    val screenPadding = 16.dp; val cardPadding = 16.dp; val dialogPadding = 24.dp
    val listItemVerticalPadding = 8.dp; val listItemHorizontalPadding = 16.dp
    val fieldVerticalPadding = 12.dp; val fieldHorizontalPadding = 12.dp
    val bottomNavHeight = 56.dp; val topAppBarHeight = 56.dp; val fabSize = 56.dp; val minTouchTarget = 48.dp
}

object HubShape {
    val small = RoundedCornerShape(4.dp); val medium = RoundedCornerShape(8.dp); val large = RoundedCornerShape(12.dp)
    val full = RoundedCornerShape(50.percent); val card = RoundedCornerShape(12.dp); val dialog = RoundedCornerShape(16.dp)
}

object HubComponent {
    val iconSizeSmall = 18.dp; val iconSizeMedium = 24.dp; val iconSizeLarge = 32.dp
    val buttonHeight = 36.dp; val buttonHeightLarge = 48.dp; val fieldHeight = 48.dp; val chipHeight = 32.dp
    val avatarSize = 40.dp; val listItemHeight = 48.dp; val listItemHeightLarge = 56.dp
    val switchWidth = 48.dp; val switchHeight = 24.dp; val checkboxSize = 24.dp; val radioSize = 24.dp
}

object HubDuration { val fast = 150; val normal = 250; val slow = 375 }
