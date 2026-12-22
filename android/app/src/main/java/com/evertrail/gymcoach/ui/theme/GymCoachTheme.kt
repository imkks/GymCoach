package com.evertrail.gymcoach.ui.theme

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/**
 * Raw palette from Stitch DESIGN.md ("GymCoach — Athletic Precision").
 * Screens/components should prefer the semantic names in [GymTokens]
 * (Tokens.kt) so a reskin edits tokens, not call sites.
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

    val Outline = Color(0xFF6E6F73) // 3.71:1 on obsidian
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

val GymCoachShapes = Shapes(
    extraSmall = GymTokens.Shape.ExtraSmall,
    small = GymTokens.Shape.Small,
    medium = GymTokens.Shape.Medium,
    large = GymTokens.Shape.Large,
    extraLarge = GymTokens.Shape.ExtraLarge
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
    displaySmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontSize = 24.sp,
        fontWeight = FontWeight.Bold,
        lineHeight = 28.sp,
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
    headlineSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontSize = 18.sp,
        fontWeight = FontWeight.SemiBold,
        lineHeight = 24.sp,
        letterSpacing = 0.sp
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
    titleSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontSize = 14.sp,
        fontWeight = FontWeight.SemiBold,
        lineHeight = 18.sp,
        letterSpacing = 0.1.sp
    ),
    bodyLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontSize = 16.sp,
        fontWeight = FontWeight.Normal,
        lineHeight = 24.sp,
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

/**
 * Dark-first theme: obsidian/volt in every system mode (gym + camera use,
 * and screens read [GymColors] directly). A light palette is staged in
 * [GymTokens.Light]; enabling it requires migrating screen color reads to
 * MaterialTheme.colorScheme first — do not just flip this scheme.
 */
@Composable
fun GymCoachTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = GymCoachColorScheme,
        typography = GymCoachTypography,
        shapes = GymCoachShapes,
        content = content
    )
}
