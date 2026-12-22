package com.evertrail.gymcoach.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * GymCoach design tokens (Batch 6) — the single reskin surface.
 *
 * Stitch designs land by editing values HERE (and the raw palette in
 * [GymColors]); components in `ui/components/DesignSystem.kt` and the theme
 * read only these semantic names, never raw hex.
 *
 * Identity: obsidian background, volt primary (dark text on volt),
 * stepped surface elevations. Emerald / amber / crimson are reserved
 * EXCLUSIVELY for biomechanical status (good / warn / fault) — never for
 * decoration, set types, tiers, or generic emphasis. Anything that is not
 * a form/biomechanics judgement uses volt or neutrals.
 *
 * Dark-first by design (gym/camera use). There is no light scheme yet;
 * [GymTokens.Light] holds a coherent starting palette so a future light
 * theme is a token swap, not a screen rewrite. Screens currently read
 * [GymColors] directly, so enabling light also requires migrating those
 * reads to MaterialTheme.colorScheme / these tokens.
 *
 * Contrast (WCAG 2.x, verified Batch 6): volt on obsidian 14.35:1,
 * on-volt text on volt 13.24:1, on-surface on surface-container 14.37:1,
 * on-surface-variant on obsidian 8.01:1 (6.20:1 on highest surface),
 * status text on obsidian: emerald 8.17:1, amber 8.66:1, crimson 4.94:1.
 * All pass AA for normal text. Outline is >=3:1 for essential UI borders;
 * outline-variant is decorative only.
 */
object GymTokens {

    object Palette {
        /** App background. */
        val Obsidian: Color = GymColors.Background
        val OnObsidian: Color = GymColors.OnBackground

        /** Primary action / selection. Always pair with [OnVolt]. */
        val Volt: Color = GymColors.Primary
        val OnVolt: Color = GymColors.OnPrimary
        val VoltContainer: Color = GymColors.PrimaryContainer
        val OnVoltContainer: Color = GymColors.OnPrimaryContainer

        /** Secondary emphasis (still not a status color). */
        val Secondary: Color = GymColors.Secondary
        val OnSecondary: Color = GymColors.OnSecondary
        val SecondaryContainer: Color = GymColors.SecondaryContainer
        val OnSecondaryContainer: Color = GymColors.OnSecondaryContainer

        /** Muted neutral accent (tier B, drop sets, inactive telemetry). */
        val NeutralAccent: Color = GymColors.Tertiary
        val OnNeutralAccent: Color = GymColors.OnTertiary

        // Surface elevations, lowest to highest.
        val SurfaceLowest: Color = GymColors.SurfaceContainerLowest
        val SurfaceLow: Color = GymColors.SurfaceContainerLow
        val Surface: Color = GymColors.SurfaceContainer
        val SurfaceHigh: Color = GymColors.SurfaceContainerHigh
        val SurfaceHighest: Color = GymColors.SurfaceContainerHighest
        val OnSurface: Color = GymColors.OnSurface
        val OnSurfaceVariant: Color = GymColors.OnSurfaceVariant

        /** Essential UI boundaries (>=3:1 on obsidian). */
        val Outline: Color = GymColors.Outline

        /** Decorative dividers / card borders only — not essential UI. */
        val OutlineVariant: Color = GymColors.OutlineVariant

        val Scrim: Color = GymColors.Scrim
    }

    /**
     * Biomechanical status ONLY: form checks, rep verdicts, safety cues.
     * Do not use for set types, tiers, PRs, or generic success/error UI
     * chrome beyond an actual good/warn/fault judgement.
     */
    object Status {
        val Good: Color = GymColors.Success
        val OnGood: Color = GymColors.OnSuccess
        val GoodContainer: Color = GymColors.SuccessContainer
        val OnGoodContainer: Color = GymColors.OnSuccessContainer

        val Warn: Color = GymColors.Warning
        val OnWarn: Color = GymColors.OnWarning
        val WarnContainer: Color = GymColors.WarningContainer
        val OnWarnContainer: Color = GymColors.OnWarningContainer

        val Fault: Color = GymColors.Error
        val OnFault: Color = GymColors.OnError
        val FaultContainer: Color = GymColors.ErrorContainer
        val OnFaultContainer: Color = GymColors.OnErrorContainer
    }

    /** 4dp spacing scale. */
    object Spacing {
        val Xxs = 2.dp
        val Xs = 4.dp
        val Sm = 8.dp
        val Md = 12.dp
        val Lg = 16.dp
        val Xl = 20.dp
        val Xxl = 24.dp
        val Xxxl = 32.dp

        /** Default screen horizontal padding. */
        val ScreenPadding = 20.dp

        /** Default card content padding. */
        val CardPadding = 16.dp
    }

    object Shape {
        val ExtraSmall = RoundedCornerShape(6.dp)
        val Small = RoundedCornerShape(8.dp)
        val Medium = RoundedCornerShape(12.dp)
        val Large = RoundedCornerShape(16.dp)
        val ExtraLarge = RoundedCornerShape(24.dp)

        /** Primary/secondary buttons. */
        val Button = RoundedCornerShape(14.dp)

        /** Chips and badges are fully rounded. */
        val Pill = RoundedCornerShape(999.dp)
    }

    object Size {
        /** WCAG / Material minimum touch target. Never go below this. */
        val MinTouchTarget = 48.dp

        /** Primary CTA height (minimum; grows with font scaling). */
        val PrimaryButtonHeight = 52.dp

        /** Set-row input / chip height (minimum). */
        val SetRowHeight = 52.dp

        val IconSmall = 16.dp
        val IconMedium = 20.dp
        val IconLarge = 24.dp
    }

    /**
     * Telemetry type: monospace, tabular figures so numbers never jitter
     * while counting. Huge stat numbers stay sans-serif bold + tnum for
     * legibility at a glance across the gym floor.
     */
    object Type {
        /** Uppercase section / telemetry label, e.g. "VOLUME · 7D". */
        val TelemetryLabel = TextStyle(
            fontFamily = FontFamily.Monospace,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            lineHeight = 14.sp,
            letterSpacing = 1.2.sp,
            fontFeatureSettings = "tnum"
        )

        /** Inline telemetry value, e.g. timers and set inputs. */
        val TelemetryValue = TextStyle(
            fontFamily = FontFamily.Monospace,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            lineHeight = 18.sp,
            fontFeatureSettings = "tnum"
        )

        /** Huge tabular stat number (StatBlock default). */
        val StatNumber = TextStyle(
            fontFamily = FontFamily.SansSerif,
            fontSize = 36.sp,
            fontWeight = FontWeight.Bold,
            lineHeight = 40.sp,
            letterSpacing = (-0.75).sp,
            fontFeatureSettings = "tnum"
        )

        /** Compact stat number for dense rows. */
        val StatNumberCompact = TextStyle(
            fontFamily = FontFamily.SansSerif,
            fontSize = 24.sp,
            fontWeight = FontWeight.Bold,
            lineHeight = 28.sp,
            letterSpacing = (-0.5).sp,
            fontFeatureSettings = "tnum"
        )

        /** Unit suffix next to a stat number, e.g. "kg". */
        val StatUnit = TextStyle(
            fontFamily = FontFamily.Monospace,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            lineHeight = 18.sp,
            fontFeatureSettings = "tnum"
        )
    }

    /**
     * Coherent light palette for a future light theme (unused today —
     * the app is dark-first and screens read [GymColors] directly).
     * Volt darkens for text-on-light contrast; status hues darken to
     * keep AA on white.
     */
    object Light {
        val Background = Color(0xFFF4F5F0)
        val OnBackground = Color(0xFF14161A)
        val Surface = Color(0xFFFFFFFF)
        val SurfaceLow = Color(0xFFECEEE6)
        val SurfaceHigh = Color(0xFFE2E5DA)
        val OnSurface = Color(0xFF14161A)
        val OnSurfaceVariant = Color(0xFF45484F)
        val Primary = Color(0xFF4A6B00)
        val OnPrimary = Color(0xFFFFFFFF)
        val PrimaryContainer = Color(0xFFD5FF8D)
        val OnPrimaryContainer = Color(0xFF1E2E00)
        val Outline = Color(0xFF6E6F73)
        val OutlineVariant = Color(0xFFC9CCC2)
        val StatusGood = Color(0xFF15803D)
        val StatusWarn = Color(0xFFB45309)
        val StatusFault = Color(0xFFB91C1C)
    }
}

/** Biomechanical verdict. The only sanctioned use of emerald/amber/crimson. */
enum class GymStatus { GOOD, WARN, FAULT }

val GymStatus.color: Color
    get() = when (this) {
        GymStatus.GOOD -> GymTokens.Status.Good
        GymStatus.WARN -> GymTokens.Status.Warn
        GymStatus.FAULT -> GymTokens.Status.Fault
    }

val GymStatus.containerColor: Color
    get() = when (this) {
        GymStatus.GOOD -> GymTokens.Status.GoodContainer
        GymStatus.WARN -> GymTokens.Status.WarnContainer
        GymStatus.FAULT -> GymTokens.Status.FaultContainer
    }

val GymStatus.onContainerColor: Color
    get() = when (this) {
        GymStatus.GOOD -> GymTokens.Status.OnGoodContainer
        GymStatus.WARN -> GymTokens.Status.OnWarnContainer
        GymStatus.FAULT -> GymTokens.Status.OnFaultContainer
    }
