package com.jarves.mh.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat

// ═══════════════════════════════════════════════════════════════════════════════
// BRAND COLORS — Core palette
// ═══════════════════════════════════════════════════════════════════════════════
val PocketOrange = Color(0xFF8EA4FF)
val PocketOrangeDeep = Color(0xFF667FE3)
val PocketOrangeLight = Color(0xFFBCC8FF)
val PocketBlue = Color(0xFF64D8C6)
val PocketBlueLight = Color(0xFFA5EEE3)
val PocketGreen = Color(0xFF75DDB8)
val PocketGreenLight = Color(0xFFB0F0D5)
val PocketRed = Color(0xFFFF718A)
val PocketPurple = Color(0xFFC6A5FF)
val PocketYellow = Color(0xFFF5C66B)

// ═══════════════════════════════════════════════════════════════════════════════
// SEMANTIC COLOR ROLES — Dark theme (primary)
// ═══════════════════════════════════════════════════════════════════════════════
private val DarkColors = darkColorScheme(
    // Primary — Brand orange
    primary = PocketOrange,
    onPrimary = Color(0xFF10172A),
    primaryContainer = Color(0xFF25345D),
    onPrimaryContainer = Color(0xFFE1E8FF),

    // Secondary — Brand blue
    secondary = PocketBlue,
    onSecondary = Color(0xFF082B2A),
    secondaryContainer = Color(0xFF173C3B),
    onSecondaryContainer = Color(0xFFD0F6F0),

    // Tertiary — Brand green
    tertiary = PocketGreen,
    onTertiary = Color(0xFF073B2B),
    tertiaryContainer = Color(0xFF174936),
    onTertiaryContainer = Color(0xFFC8F8E4),

    // Error
    error = PocketRed,
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFF5A1D30),
    onErrorContainer = Color(0xFFFFDCE5),

    // Background / Surface
    background = Color(0xFF090F1A),       // Deeper, richer background
    onBackground = Color(0xFFEAF0FA),
    surface = Color(0xFF111A2A),          // Card/surface base
    onSurface = Color(0xFFEAF0FA),
    surfaceVariant = Color(0xFF19263A),   // Subtle variant
    onSurfaceVariant = Color(0xFFA0AEC2),
    surfaceContainer = Color(0xFF151F31), // Elevated surface
    surfaceContainerLow = Color(0xFF101A2A),
    surfaceContainerHigh = Color(0xFF1A2940),
    surfaceContainerHighest = Color(0xFF20304A),

    // Outline
    outline = Color(0xFF34445E),
    outlineVariant = Color(0xFF26354C),

    // Scrim / Shadow
    scrim = Color(0xFF000000),
    inverseSurface = Color(0xFFEAF0FA),
    inverseOnSurface = Color(0xFF111A2A),
    inversePrimary = Color(0xFF667FE3),
)

// ═══════════════════════════════════════════════════════════════════════════════
// SEMANTIC COLOR ROLES — Light theme
// ═══════════════════════════════════════════════════════════════════════════════
private val LightColors = lightColorScheme(
    primary = Color(0xFF475FD8),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFE3E9FF),
    onPrimaryContainer = Color(0xFF18234D),

    secondary = Color(0xFF087F78),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFDDF4F0),
    onSecondaryContainer = Color(0xFF082B2A),

    tertiary = Color(0xFF1B8A5A),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFD2F5DD),
    onTertiaryContainer = Color(0xFF073B2B),

    error = Color(0xFFDC2626),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFFE8E8),
    onErrorContainer = Color(0xFF5A1D30),

    background = Color(0xFFF7F9FC),
    onBackground = Color(0xFF1A1D21),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF1A1D21),
    surfaceVariant = Color(0xFFE9EEF7),
    onSurfaceVariant = Color(0xFF5E6B80),
    surfaceContainer = Color(0xFFEEF2F8),
    surfaceContainerLow = Color(0xFFF8FAFD),
    surfaceContainerHigh = Color(0xFFE5EBF4),
    surfaceContainerHighest = Color(0xFFD9E1ED),

    outline = Color(0xFFC7D0DF),
    outlineVariant = Color(0xFFD7DFEB),

    scrim = Color(0xFF000000),
    inverseSurface = Color(0xFF1A1D21),
    inverseOnSurface = Color(0xFFF7F9FC),
    inversePrimary = Color(0xFF8EA4FF),
)

// ═══════════════════════════════════════════════════════════════════════════════
// TYPOGRAPHY — Material 3 type scale with custom adjustments
// ═══════════════════════════════════════════════════════════════════════════════
val AppTypography = androidx.compose.material3.Typography(
    displayLarge = androidx.compose.ui.text.TextStyle(
        fontFamily = androidx.compose.ui.text.font.FontFamily.Default,
        fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
        fontSize = 57.sp,
        lineHeight = 64.sp,
        letterSpacing = -0.25.sp,
    ),
    displayMedium = androidx.compose.ui.text.TextStyle(
        fontFamily = androidx.compose.ui.text.font.FontFamily.Default,
        fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
        fontSize = 45.sp,
        lineHeight = 52.sp,
        letterSpacing = 0.sp,
    ),
    displaySmall = androidx.compose.ui.text.TextStyle(
        fontFamily = androidx.compose.ui.text.font.FontFamily.Default,
        fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
        fontSize = 36.sp,
        lineHeight = 44.sp,
        letterSpacing = 0.sp,
    ),

    headlineLarge = androidx.compose.ui.text.TextStyle(
        fontFamily = androidx.compose.ui.text.font.FontFamily.Default,
        fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
        fontSize = 32.sp,
        lineHeight = 40.sp,
        letterSpacing = 0.sp,
    ),
    headlineMedium = androidx.compose.ui.text.TextStyle(
        fontFamily = androidx.compose.ui.text.font.FontFamily.Default,
        fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
        fontSize = 28.sp,
        lineHeight = 36.sp,
        letterSpacing = 0.sp,
    ),
    headlineSmall = androidx.compose.ui.text.TextStyle(
        fontFamily = androidx.compose.ui.text.font.FontFamily.Default,
        fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
        fontSize = 24.sp,
        lineHeight = 32.sp,
        letterSpacing = 0.sp,
    ),

    titleLarge = androidx.compose.ui.text.TextStyle(
        fontFamily = androidx.compose.ui.text.font.FontFamily.Default,
        fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
        fontSize = 22.sp,
        lineHeight = 28.sp,
        letterSpacing = 0.sp,
    ),
    titleMedium = androidx.compose.ui.text.TextStyle(
        fontFamily = androidx.compose.ui.text.font.FontFamily.Default,
        fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 24.sp,
        letterSpacing = 0.15.sp,
    ),
    titleSmall = androidx.compose.ui.text.TextStyle(
        fontFamily = androidx.compose.ui.text.font.FontFamily.Default,
        fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        letterSpacing = 0.1.sp,
    ),

    bodyLarge = androidx.compose.ui.text.TextStyle(
        fontFamily = androidx.compose.ui.text.font.FontFamily.Default,
        fontWeight = androidx.compose.ui.text.font.FontWeight.Normal,
        fontSize = 16.sp,
        lineHeight = 24.sp,
        letterSpacing = 0.5.sp,
    ),
    bodyMedium = androidx.compose.ui.text.TextStyle(
        fontFamily = androidx.compose.ui.text.font.FontFamily.Default,
        fontWeight = androidx.compose.ui.text.font.FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        letterSpacing = 0.25.sp,
    ),
    bodySmall = androidx.compose.ui.text.TextStyle(
        fontFamily = androidx.compose.ui.text.font.FontFamily.Default,
        fontWeight = androidx.compose.ui.text.font.FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.4.sp,
    ),

    labelLarge = androidx.compose.ui.text.TextStyle(
        fontFamily = androidx.compose.ui.text.font.FontFamily.Default,
        fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        letterSpacing = 0.1.sp,
    ),
    labelMedium = androidx.compose.ui.text.TextStyle(
        fontFamily = androidx.compose.ui.text.font.FontFamily.Default,
        fontWeight = androidx.compose.ui.text.font.FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.5.sp,
    ),
    labelSmall = androidx.compose.ui.text.TextStyle(
        fontFamily = androidx.compose.ui.text.font.FontFamily.Default,
        fontWeight = androidx.compose.ui.text.font.FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.5.sp,
    ),
)

// ═══════════════════════════════════════════════════════════════════════════════
// SHAPES — Consistent corner radius system
// ═══════════════════════════════════════════════════════════════════════════════
val AppShapes = androidx.compose.material3.Shapes(
    extraSmall = androidx.compose.foundation.shape.RoundedCornerShape(4.dp),
    small = androidx.compose.foundation.shape.RoundedCornerShape(9.dp),
    medium = androidx.compose.foundation.shape.RoundedCornerShape(14.dp),
    large = androidx.compose.foundation.shape.RoundedCornerShape(20.dp),
    extraLarge = androidx.compose.foundation.shape.RoundedCornerShape(28.dp),
)

// ═══════════════════════════════════════════════════════════════════════════════
// ELEVATION — Consistent elevation tokens
// ═══════════════════════════════════════════════════════════════════════════════
val ElevationSm = 1.dp
val ElevationMd = 2.dp
val ElevationLg = 4.dp
val ElevationXl = 8.dp
val Elevation2xl = 16.dp

// ═══════════════════════════════════════════════════════════════════════════════
// SPACING — Consistent spacing scale (4dp base)
// ═══════════════════════════════════════════════════════════════════════════════
val SpaceXs = 4.dp
val SpaceSm = 8.dp
val SpaceMd = 12.dp
val SpaceLg = 16.dp
val SpaceXl = 20.dp
val Space2xl = 24.dp
val Space3xl = 32.dp
val Space4xl = 40.dp

// ═══════════════════════════════════════════════════════════════════════════════
// RADIUS — Consistent border radius tokens
// ═══════════════════════════════════════════════════════════════════════════════
val RadiusXs = 4.dp
val RadiusSm = 8.dp
val RadiusMd = 12.dp
val RadiusLg = 16.dp
val RadiusXl = 20.dp
val Radius2xl = 24.dp
val Radius3xl = 28.dp
val RadiusPill = 999.dp

// ═══════════════════════════════════════════════════════════════════════════════
// DURATION — Consistent animation durations
// ═══════════════════════════════════════════════════════════════════════════════
val DurationXs = 50
val DurationSm = 150
val DurationMd = 250
val DurationLg = 350
val DurationXl = 500

// ═══════════════════════════════════════════════════════════════════════════════
// MAIN THEME COMPOSABLE
// ═══════════════════════════════════════════════════════════════════════════════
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
            val insetsController = WindowCompat.getInsetsController(window, view)
            insetsController.isAppearanceLightStatusBars = !isDark
            insetsController.isAppearanceLightNavigationBars = !isDark
        }
    }

    MaterialTheme(
        colorScheme = if (isDark) DarkColors else LightColors,
        typography = AppTypography,
        shapes = AppShapes,
        content = content,
    )
}