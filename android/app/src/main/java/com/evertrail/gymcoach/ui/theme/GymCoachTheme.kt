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
 * Raw palette: Athletic Precision, quieted (clutter-free UX pass).
 * Screens/components should prefer the semantic names in [GymTokens]
 * (Tokens.kt) so a reskin edits tokens, not call sites.
 *
 * Three surfaces only — background #111316, surface #1A1C1F, raised
 * #23262B — plus a hairline (on-surface at 8%). The legacy
 * surface-container names are remapped onto those three values so
 * existing call sites compile unchanged; do not reintroduce steps.
 * Volt is rationed: primary action, selected state, one key figure
 * per screen. There is no second lime and no lavender: [Secondary]
 * and [Tertiary] are neutral greys kept only so old references
 * compile — prefer [Muted] / [OnSurfaceVariant] in new code.
 * Emerald/amber/crimson are biomechanical status only.
 */
object GymColors {
    val Primary = Color(0xFFB1F722)
    val OnPrimary = Color(0xFF131F00)
    val PrimaryContainer = Color(0xFF2A3E00)
    val OnPrimaryContainer = Color(0xFFD5FF8D)

    /** Deprecated: was a second lime. Neutral now; use [Muted]. */
    val Secondary = Color(0xFFA8AAB0)
    val OnSecondary = Color(0xFF111316)
    val SecondaryContainer = Color(0xFF23262B)
    val OnSecondaryContainer = Color(0xFFF0F0F4)

    /** Deprecated: was lavender. Neutral now; use [Muted]. */
    val Tertiary = Color(0xFF8A8D93)
    val OnTertiary = Color(0xFF111316)

    val Background = Color(0xFF111316)
    val OnBackground = Color(0xFFF0F0F4)
    val Surface = Color(0xFF111316)
    // Legacy container names remapped onto the 3 surface steps:
    // background / surface / raised. Keep names, never add steps.
    val SurfaceContainerLowest = Color(0xFF111316)
    val SurfaceContainerLow = Color(0xFF1A1C1F)
    val SurfaceContainer = Color(0xFF1A1C1F)
    val SurfaceContainerHigh = Color(0xFF23262B)
    val SurfaceContainerHighest = Color(0xFF23262B)

    /** Raised surface step (chips, tracks, selected rows on a card). */
    val Raised = Color(0xFF23262B)

    /** Primary text. */
    val OnSurface = Color(0xFFF0F0F4)

    /** Secondary text. */
    val OnSurfaceVariant = Color(0xFFA8AAB0)

    /** Muted text / default icon tint. Caption and metadata only. */
    val Muted = Color(0xFF8A8D93)

    /** Hairline divider/border: on-surface at 8%. */
    val Hairline = Color(0x14F0F0F4)

    val Outline = Color(0xFF6E6F73) // 3.71:1 on obsidian, essential borders
    val OutlineVariant = Hairline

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
    surfaceVariant = GymColors.SurfaceContainer,
    surfaceTint = GymColors.Surface,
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

/**
 * The one mono system: 13sp for values, 11sp for labels. [Small] and
 * [XSmall] are the same 11sp style ([XSmall] kept for call-site
 * compatibility). Mono is for live/numeric readouts, not eyebrows.
 */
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
        fontSize = 11.sp,
        fontWeight = FontWeight.Medium,
        lineHeight = 14.sp,
        letterSpacing = 0.2.sp,
        fontFeatureSettings = "tnum"
    )
    val XSmall = Small
}

fun TextStyle.tabular(): TextStyle = copy(fontFeatureSettings = "tnum")

val GymCoachTypography = Typography(
    // Weights are 400/500/600 only. Title 24 Medium, section 16
    // SemiBold (titleMedium), body 15/22, caption 13/18 (bodySmall),
    // stat/display 32 Medium tabular. System sans throughout.
    displayLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontSize = 32.sp,
        fontWeight = FontWeight.Medium,
        lineHeight = 36.sp,
        letterSpacing = (-0.5).sp,
        fontFeatureSettings = "tnum"
    ),
    displayMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontSize = 28.sp,
        fontWeight = FontWeight.Medium,
        lineHeight = 32.sp,
        letterSpacing = (-0.5).sp,
        fontFeatureSettings = "tnum"
    ),
    displaySmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontSize = 24.sp,
        fontWeight = FontWeight.Medium,
        lineHeight = 28.sp,
        letterSpacing = (-0.5).sp,
        fontFeatureSettings = "tnum"
    ),
    headlineLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontSize = 24.sp,
        fontWeight = FontWeight.Medium,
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
        fontSize = 20.sp,
        fontWeight = FontWeight.SemiBold,
        lineHeight = 26.sp,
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
        fontSize = 15.sp,
        fontWeight = FontWeight.Normal,
        lineHeight = 22.sp,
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
