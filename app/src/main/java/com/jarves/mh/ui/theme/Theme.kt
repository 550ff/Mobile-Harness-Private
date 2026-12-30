package com.jarves.mh.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat

// ═══════════════════════════════════════════════════════════════════════════════
// MONOCHROME PALETTE — Pure OLED Black & Crisp White (iOS-inspired scale)
// ═══════════════════════════════════════════════════════════════════════════════
val PocketOrange = Color(0xFF8E8E93)
val PocketOrangeDeep = Color(0xFF636366)
val PocketOrangeLight = Color(0xFFD1D1D6)
val PocketBlue = Color(0xFFA1A1A6)
val PocketBlueLight = Color(0xFFE5E5EA)
val PocketGreen = Color(0xFFB8B8BD)
val PocketGreenLight = Color(0xFFE5E5EA)
val PocketRed = Color(0xFFA1A1A6)
val PocketPurple = Color(0xFF8E8E93)
val PocketYellow = Color(0xFFC7C7CC)

// ═══════════════════════════════════════════════════════════════════════════════
// SEMANTIC COLOR ROLES — True OLED Black & iOS Dark Grouped Surfaces
// ═══════════════════════════════════════════════════════════════════════════════
private val DarkColors = darkColorScheme(
    primary = Color(0xFFFFFFFF),
    onPrimary = Color(0xFF000000),
    primaryContainer = Color(0xFF1C1C1E),
    onPrimaryContainer = Color(0xFFFFFFFF),

    secondary = Color(0xFFD1D1D6),
    onSecondary = Color(0xFF000000),
    secondaryContainer = Color(0xFF161618),
    onSecondaryContainer = Color(0xFFF2F2F7),

    tertiary = Color(0xFFE5E5EA),
    onTertiary = Color(0xFF000000),
    tertiaryContainer = Color(0xFF141416),
    onTertiaryContainer = Color(0xFFE5E5EA),

    error = Color(0xFFF2F2F7),
    onError = Color(0xFF000000),
    errorContainer = Color(0xFF242426),
    onErrorContainer = Color(0xFFFFFFFF),

    background = Color(0xFF000000),
    onBackground = Color(0xFFFFFFFF),
    surface = Color(0xFF0E0E10),
    onSurface = Color(0xFFFFFFFF),
    surfaceVariant = Color(0xFF1C1C1E),
    onSurfaceVariant = Color(0xFF8E8E93),
    surfaceContainerLowest = Color(0xFF000000),
    surfaceContainerLow = Color(0xFF0B0B0D),
    surfaceContainer = Color(0xFF141416),
    surfaceContainerHigh = Color(0xFF1C1C1E),
    surfaceContainerHighest = Color(0xFF2C2C2E),

    outline = Color(0xFF3A3A3C),
    outlineVariant = Color(0xFF242426),

    scrim = Color(0xFF000000),
    inverseSurface = Color(0xFFFFFFFF),
    inverseOnSurface = Color(0xFF000000),
    inversePrimary = Color(0xFF000000),
)

// ═══════════════════════════════════════════════════════════════════════════════
// SEMANTIC COLOR ROLES — Pure Gallery White & Ink Black
// ═══════════════════════════════════════════════════════════════════════════════
private val LightColors = lightColorScheme(
    primary = Color(0xFF000000),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFE5E5EA),
    onPrimaryContainer = Color(0xFF000000),

    secondary = Color(0xFF3A3A3C),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFF2F2F7),
    onSecondaryContainer = Color(0xFF000000),

    tertiary = Color(0xFF48484A),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFF2F2F7),
    onTertiaryContainer = Color(0xFF1C1C1E),

    error = Color(0xFF1C1C1E),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFE5E5EA),
    onErrorContainer = Color(0xFF000000),

    background = Color(0xFFFFFFFF),
    onBackground = Color(0xFF000000),
    surface = Color(0xFFF8F8FA),
    onSurface = Color(0xFF000000),
    surfaceVariant = Color(0xFFF2F2F7),
    onSurfaceVariant = Color(0xFF636366),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFFAFAFC),
    surfaceContainer = Color(0xFFF2F2F7),
    surfaceContainerHigh = Color(0xFFE5E5EA),
    surfaceContainerHighest = Color(0xFFD1D1D6),

    outline = Color(0xFFC7C7CC),
    outlineVariant = Color(0xFFE5E5EA),

    scrim = Color(0xFF000000),
    inverseSurface = Color(0xFF000000),
    inverseOnSurface = Color(0xFFFFFFFF),
    inversePrimary = Color(0xFFFFFFFF),
)

// ═══════════════════════════════════════════════════════════════════════════════
// TYPOGRAPHY — Bold iOS Large-Title Hierarchy (Bigger Letters, Tight Tracking)
// ═══════════════════════════════════════════════════════════════════════════════
val AppTypography = Typography(
    displayLarge = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.Bold,
        fontSize = 56.sp,
        lineHeight = 62.sp,
        letterSpacing = (-1.2).sp,
    ),
    displayMedium = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.Bold,
        fontSize = 44.sp,
        lineHeight = 50.sp,
        letterSpacing = (-0.9).sp,
    ),
    displaySmall = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.Bold,
        fontSize = 36.sp,
        lineHeight = 42.sp,
        letterSpacing = (-0.7).sp,
    ),
    headlineLarge = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.Bold,
        fontSize = 34.sp,
        lineHeight = 40.sp,
        letterSpacing = (-0.6).sp,
    ),
    headlineMedium = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.Bold,
        fontSize = 28.sp,
        lineHeight = 34.sp,
        letterSpacing = (-0.5).sp,
    ),
    headlineSmall = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.Bold,
        fontSize = 23.sp,
        lineHeight = 29.sp,
        letterSpacing = (-0.4).sp,
    ),
    titleLarge = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.Bold,
        fontSize = 21.sp,
        lineHeight = 27.sp,
        letterSpacing = (-0.3).sp,
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.SemiBold,
        fontSize = 17.sp,
        lineHeight = 23.sp,
        letterSpacing = (-0.2).sp,
    ),
    titleSmall = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.SemiBold,
        fontSize = 15.sp,
        lineHeight = 20.sp,
        letterSpacing = (-0.1).sp,
    ),
    bodyLarge = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.Normal,
        fontSize = 16.sp,
        lineHeight = 23.sp,
        letterSpacing = (-0.1).sp,
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp,
        lineHeight = 21.sp,
        letterSpacing = 0.sp,
    ),
    bodySmall = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.Normal,
        fontSize = 13.sp,
        lineHeight = 18.sp,
        letterSpacing = 0.sp,
    ),
    labelLarge = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.SemiBold,
        fontSize = 15.sp,
        lineHeight = 20.sp,
        letterSpacing = 0.sp,
    ),
    labelMedium = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.SemiBold,
        fontSize = 13.sp,
        lineHeight = 17.sp,
        letterSpacing = 0.1.sp,
    ),
    labelSmall = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.SemiBold,
        fontSize = 11.5.sp,
        lineHeight = 15.sp,
        letterSpacing = 0.2.sp,
    ),
)

// ═══════════════════════════════════════════════════════════════════════════════
// SHAPES — Smooth iOS Squircle Geometry
// ═══════════════════════════════════════════════════════════════════════════════
val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(30.dp),
)

// ═══════════════════════════════════════════════════════════════════════════════
// ELEVATION — Crisp Hairline Depth
// ═══════════════════════════════════════════════════════════════════════════════
val ElevationSm = 0.dp
val ElevationMd = 0.dp
val ElevationLg = 1.dp
val ElevationXl = 2.dp
val Elevation2xl = 4.dp

// ═══════════════════════════════════════════════════════════════════════════════
// SPACING — Generous Breathing Room
// ═══════════════════════════════════════════════════════════════════════════════
val SpaceXs = 4.dp
val SpaceSm = 8.dp
val SpaceMd = 12.dp
val SpaceLg = 18.dp
val SpaceXl = 22.dp
val Space2xl = 28.dp
val Space3xl = 36.dp
val Space4xl = 44.dp

// ═══════════════════════════════════════════════════════════════════════════════
// RADIUS — Fluid iOS Corners
// ═══════════════════════════════════════════════════════════════════════════════
val RadiusXs = 8.dp
val RadiusSm = 12.dp
val RadiusMd = 16.dp
val RadiusLg = 20.dp
val RadiusXl = 24.dp
val Radius2xl = 28.dp
val Radius3xl = 32.dp
val RadiusPill = 999.dp

// ═══════════════════════════════════════════════════════════════════════════════
// DURATION — Fluid 120Hz-Ready Timings
// ═══════════════════════════════════════════════════════════════════════════════
val DurationXs = 60
val DurationSm = 150
val DurationMd = 220
val DurationLg = 300
val DurationXl = 420

enum class AppThemeMode { SYSTEM, DARK, LIGHT }

@Composable
fun PocketTheme(
    themeMode: AppThemeMode = AppThemeMode.SYSTEM,
    content: @Composable () -> Unit,
) {
    val isDark = when (themeMode) {
        AppThemeMode.DARK -> true
        AppThemeMode.LIGHT -> false
        AppThemeMode.SYSTEM -> isSystemInDarkTheme()
    }
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = !isDark
                isAppearanceLightNavigationBars = !isDark
            }
        }
    }

    MaterialTheme(
        colorScheme = if (isDark) DarkColors else LightColors,
        typography = AppTypography,
        shapes = AppShapes,
        content = content,
    )
}
