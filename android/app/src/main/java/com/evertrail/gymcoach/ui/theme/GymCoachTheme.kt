package com.evertrail.gymcoach.ui.theme

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import com.evertrail.gymcoach.core.units.AppThemeMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Exact color tokens from Stitch DESIGN.md ("GymCoach — Athletic Precision").
 */
object GymColors {
    val Primary = Color(0xFFB1F722)
    val OnPrimary = Color(0xFF131F00)
    val PrimaryContainer = Color(0xFF2A3E00)
    val OnPrimaryContainer = Color(0xFFD5FF8D)

    val Secondary = Color(0xFFACD467)
    val OnSecondary = Color(0xFF131F00)
    val SecondaryContainer = Color(0xFF263314)
    val OnSecondaryContainer = Color(0xFFD5FF8D)

    val Tertiary = Color(0xFF938EA4)
    val OnTertiary = Color(0xFF111316)

    val Background = Color(0xFF111316)
    val OnBackground = Color(0xFFE2E2E6)
    val Surface = Color(0xFF111316)
    val SurfaceContainerLowest = Color(0xFF0C0E11)
    val SurfaceContainerLow = Color(0xFF1A1C1F)
    val SurfaceContainer = Color(0xFF1E2023)
    val SurfaceContainerHigh = Color(0xFF282A2D)
    val SurfaceContainerHighest = Color(0xFF333538)
    val OnSurface = Color(0xFFF0F0F4)
    val OnSurfaceVariant = Color(0xFFA8AAB0)

    val Outline = Color(0xFF5D5E62)
    val OutlineVariant = Color(0xFF2F3034)

    val Success = Color(0xFF22C55E)
    val OnSuccess = Color(0xFF052E16)
    val SuccessContainer = Color(0xFF0F291A)
    val OnSuccessContainer = Color(0xFF86EFAC)

    val Warning = Color(0xFFF59E0B)
    val OnWarning = Color(0xFF451A03)
    val WarningContainer = Color(0xFF2D2006)
    val OnWarningContainer = Color(0xFFFCD34D)

    val Error = Color(0xFFEF4444)
    val OnError = Color(0xFF1C1C1C)
    val ErrorContainer = Color(0xFF3B1214)
    val OnErrorContainer = Color(0xFFFCA5A5)

    val Scrim = Color(0xFF000000)
}

private val GymCoachColorScheme = darkColorScheme(
    primary = GymColors.Primary,
    onPrimary = GymColors.OnPrimary,
    primaryContainer = GymColors.PrimaryContainer,
    onPrimaryContainer = GymColors.OnPrimaryContainer,
    secondary = GymColors.Secondary,
    onSecondary = GymColors.OnSecondary,
    secondaryContainer = GymColors.SecondaryContainer,
    onSecondaryContainer = GymColors.OnSecondaryContainer,
    tertiary = GymColors.Tertiary,
    onTertiary = GymColors.OnTertiary,
    background = GymColors.Background,
    onBackground = GymColors.OnBackground,
    surface = GymColors.Surface,
    onSurface = GymColors.OnSurface,
    surfaceVariant = GymColors.SurfaceContainerHigh,
    onSurfaceVariant = GymColors.OnSurfaceVariant,
    surfaceContainerLowest = GymColors.SurfaceContainerLowest,
    surfaceContainerLow = GymColors.SurfaceContainerLow,
    surfaceContainer = GymColors.SurfaceContainer,
    surfaceContainerHigh = GymColors.SurfaceContainerHigh,
    surfaceContainerHighest = GymColors.SurfaceContainerHighest,
    outline = GymColors.Outline,
    outlineVariant = GymColors.OutlineVariant,
    error = GymColors.Error,
    onError = GymColors.OnError,
    errorContainer = GymColors.ErrorContainer,
    onErrorContainer = GymColors.OnErrorContainer,
    scrim = GymColors.Scrim
)

private val AmoledColorScheme = GymCoachColorScheme.copy(
    background = Color(0xFF000000),
    surface = Color(0xFF000000),
    surfaceContainerLowest = Color(0xFF000000),
    surfaceContainerLow = Color(0xFF0D0F12),
    surfaceContainer = Color(0xFF141619)
)

private val LightAthleticColorScheme = lightColorScheme(
    primary = Color(0xFF4D7C0F),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFD9F99D),
    onPrimaryContainer = Color(0xFF1A2E05),
    secondary = Color(0xFF65A30D),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFECFCCB),
    onSecondaryContainer = Color(0xFF1A2E05),
    tertiary = Color(0xFF6B657B),
    onTertiary = Color(0xFFFFFFFF),
    background = Color(0xFFF6F7F9),
    onBackground = Color(0xFF111316),
    surface = Color(0xFFF6F7F9),
    onSurface = Color(0xFF111316),
    surfaceVariant = Color(0xFFE5E7EB),
    onSurfaceVariant = Color(0xFF4B5563),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF9FAFB),
    surfaceContainer = Color(0xFFFFFFFF),
    surfaceContainerHigh = Color(0xFFF3F4F6),
    surfaceContainerHighest = Color(0xFFE5E7EB),
    outline = Color(0xFF9CA3AF),
    outlineVariant = Color(0xFFD1D5DB),
    error = Color(0xFFDC2626),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFEE2E2),
    onErrorContainer = Color(0xFF7F1D1D),
    scrim = Color(0xFF000000)
)

val GymCoachShapes = Shapes(
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(16.dp),
    extraLarge = RoundedCornerShape(24.dp)
)

object GymMono {
    val Medium = TextStyle(
        fontFamily = FontFamily.Monospace,
        fontSize = 13.sp,
        fontWeight = FontWeight.Medium,
        lineHeight = 18.sp,
        letterSpacing = 0.sp,
        fontFeatureSettings = "tnum"
    )
    val Small = TextStyle(
        fontFamily = FontFamily.Monospace,
        fontSize = 11.5.sp,
        fontWeight = FontWeight.Medium,
        lineHeight = 14.sp,
        letterSpacing = 0.2.sp,
        fontFeatureSettings = "tnum"
    )
    val XSmall = TextStyle(
        fontFamily = FontFamily.Monospace,
        fontSize = 10.5.sp,
        fontWeight = FontWeight.Medium,
        lineHeight = 13.sp,
        letterSpacing = 0.2.sp,
        fontFeatureSettings = "tnum"
    )
}

fun TextStyle.tabular(): TextStyle = copy(fontFeatureSettings = "tnum")

val GymCoachTypography = Typography(
    displayLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontSize = 36.sp,
        fontWeight = FontWeight.Bold,
        lineHeight = 40.sp,
        letterSpacing = (-0.75).sp,
        fontFeatureSettings = "tnum"
    ),
    displayMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontSize = 28.sp,
        fontWeight = FontWeight.Bold,
        lineHeight = 32.sp,
        letterSpacing = (-0.5).sp,
        fontFeatureSettings = "tnum"
    ),
    headlineLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontSize = 24.sp,
        fontWeight = FontWeight.Bold,
        lineHeight = 30.sp,
        letterSpacing = (-0.25).sp
    ),
    headlineMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontSize = 20.sp,
        fontWeight = FontWeight.SemiBold,
        lineHeight = 26.sp,
        letterSpacing = (-0.15).sp
    ),
    titleLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontSize = 18.sp,
        fontWeight = FontWeight.SemiBold,
        lineHeight = 24.sp,
        letterSpacing = 0.sp
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontSize = 16.sp,
        fontWeight = FontWeight.SemiBold,
        lineHeight = 22.sp,
        letterSpacing = 0.sp
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontSize = 14.sp,
        fontWeight = FontWeight.Normal,
        lineHeight = 20.sp,
        letterSpacing = 0.sp
    ),
    bodySmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontSize = 13.sp,
        fontWeight = FontWeight.Normal,
        lineHeight = 18.sp,
        letterSpacing = 0.sp
    ),
    labelLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontSize = 14.sp,
        fontWeight = FontWeight.SemiBold,
        lineHeight = 18.sp,
        letterSpacing = 0.1.sp
    ),
    labelMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontSize = 12.sp,
        fontWeight = FontWeight.SemiBold,
        lineHeight = 16.sp,
        letterSpacing = 0.2.sp
    ),
    labelSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontSize = 11.sp,
        fontWeight = FontWeight.Medium,
        lineHeight = 14.sp,
        letterSpacing = 0.3.sp
    )
)

/**
 * Motion & micro-interaction timings from DESIGN.md.
 */
object GymMotion {
    const val STATE_CHANGE_MS = 100
    const val SURFACE_ENTER_MS = 220
    const val SURFACE_EXIT_MS = 150

    val EaseStateChange: Easing = CubicBezierEasing(0f, 0f, 0.2f, 1f)
    val EaseSurfaceEnter: Easing = CubicBezierEasing(0.2f, 0f, 0f, 1f)
    val EaseSurfaceExit: Easing = CubicBezierEasing(0.3f, 0f, 1f, 1f)
}

@Composable
fun GymCoachTheme(
    themeMode: AppThemeMode = AppThemeMode.DARK,
    content: @Composable () -> Unit
) {
    val scheme = when (themeMode) {
        AppThemeMode.DARK -> GymCoachColorScheme
        AppThemeMode.AMOLED -> AmoledColorScheme
        AppThemeMode.LIGHT -> LightAthleticColorScheme
    }
    MaterialTheme(
        colorScheme = scheme,
        typography = GymCoachTypography,
        shapes = GymCoachShapes,
        content = content
    )
}
