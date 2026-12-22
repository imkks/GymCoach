package com.evertrail.gymcoach.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.evertrail.gymcoach.reference.StandardGate
import com.evertrail.gymcoach.reference.TraitComparison
import com.evertrail.gymcoach.ui.theme.GymColors
import com.evertrail.gymcoach.ui.theme.GymMono
import com.evertrail.gymcoach.ui.theme.GymTokens
import com.evertrail.gymcoach.ui.theme.tabular
import java.util.Locale
import kotlin.math.abs

/**
 * Plain-words label for a bundled standard's audit gate. The gate — not
 * the gold/silver/bronze tier name — decides how confident the coach is
 * allowed to sound (V1 plan, Phase 2).
 */
fun StandardGate.plainLabel(): String = when (this) {
    StandardGate.A_CUE_READY -> "A · Full form check"
    StandardGate.B_LIMITED -> "B · Limited check"
    StandardGate.C_LIMITED -> "C · Basic check"
}

fun StandardGate.plainDescription(): String = when (this) {
    StandardGate.A_CUE_READY ->
        "Reference built from enough good video to give specific form cues."
    StandardGate.B_LIMITED ->
        "Reference is thinner, so feedback stays general: range and tempo, " +
            "no confident fault claims."
    StandardGate.C_LIMITED ->
        "Reference is weak (few clips or photo-based), so feedback is " +
            "limited to range of motion and labelled lower confidence."
}

/** Gate badge: volt for A, stepped neutrals for B/C (never amber/red —
 *  a thinner reference is not a user fault). */
@Composable
fun StandardGateBadge(
    gate: StandardGate,
    modifier: Modifier = Modifier
) {
    val (background, foreground, border) = when (gate) {
        StandardGate.A_CUE_READY -> Triple(
            GymTokens.Palette.Volt,
            GymTokens.Palette.OnVolt,
            GymTokens.Palette.Volt
        )
        StandardGate.B_LIMITED -> Triple(
            GymTokens.Palette.SurfaceHighest,
            GymTokens.Palette.OnSurface,
            GymTokens.Palette.NeutralAccent
        )
        StandardGate.C_LIMITED -> Triple(
            GymTokens.Palette.SurfaceHigh,
            GymTokens.Palette.OnSurfaceVariant,
            GymTokens.Palette.OutlineVariant
        )
    }
    Box(
        modifier = modifier
            .clip(CircleShape)
            .background(background)
            .border(1.dp, border, CircleShape)
            .semantics { contentDescription = gate.plainDescription() }
            .padding(horizontal = 10.dp, vertical = 4.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = gate.plainLabel(),
            style = GymMono.XSmall,
            color = foreground,
            maxLines = 1
        )
    }
}

/**
 * Set-median vs reference z-score bars for the top angle traits.
 *
 * Bar length is |z|/3 capped at full; warning colour when the trait is
 * outside tolerance or |z| >= 2, success otherwise. The reference
 * p10–p90 envelope is shown as text when the standard carries it.
 * Tempo traits are excluded here (tempo is reported separately and is
 * suppressed entirely for standards whose tempo is an artefact).
 *
 * Renders nothing when no trait carries a z-score, so callers can fall
 * back to plain angle-diff bars for self-recorded templates.
 */
@Composable
fun ZScoreTraitBars(
    traits: List<TraitComparison>,
    modifier: Modifier = Modifier,
    rmsZScore: Double? = null,
    maxTraits: Int = 5
) {
    val shown = remember(traits, maxTraits) {
        traits
            .filter { it.zScore != null && !it.joint.contains("tempo", ignoreCase = true) }
            .sortedByDescending { it.weight * abs(it.zScore ?: 0.0) }
            .take(maxTraits)
    }
    if (shown.isEmpty()) return

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "You vs reference (z-score)",
                style = MaterialTheme.typography.titleMedium,
                color = GymColors.OnSurface,
                modifier = Modifier.weight(1f)
            )
            if (rmsZScore != null) {
                Text(
                    text = String.format(Locale.US, "RMS z %.1f", rmsZScore),
                    style = GymMono.Small,
                    color = if (rmsZScore >= 2.0) GymColors.Warning else GymColors.Success
                )
            }
        }
        Text(
            text = "z near 0 = inside normal good-form variation. " +
                "|z| of 2+ is unusual enough to flag.",
            style = MaterialTheme.typography.bodySmall,
            color = GymColors.OnSurfaceVariant
        )
        shown.forEach { trait ->
            ZScoreTraitRow(trait)
        }
    }
}

@Composable
private fun ZScoreTraitRow(trait: TraitComparison) {
    val z = trait.zScore ?: return
    val warning = trait.outsideTolerance || abs(z) >= 2.0
    val barColor = if (warning) GymColors.Warning else GymColors.Success
    val frac = (abs(z) / 3.0).toFloat().coerceIn(0.04f, 1f)
    val jointLabel = trait.joint
        .removeSuffix("_deg")
        .replace('_', ' ')
        .replaceFirstChar { it.uppercaseChar() }
    val phaseLabel = trait.phase.replace('_', ' ')
    val envelope = if (trait.refP10Deg != null && trait.refP90Deg != null) {
        String.format(
            Locale.US,
            " · ref range %.0f–%.0f°",
            trait.refP10Deg,
            trait.refP90Deg
        )
    } else {
        ""
    }
    val sign = if (trait.diffDeg >= 0) "+" else ""

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(GymColors.SurfaceContainerLow)
            .border(1.dp, GymColors.OutlineVariant, RoundedCornerShape(12.dp))
            .semantics {
                contentDescription = String.format(
                    Locale.US,
                    "%s at %s: you %.0f degrees, reference %.0f degrees, " +
                        "difference %s%.0f degrees, z score %+.1f%s",
                    jointLabel,
                    phaseLabel,
                    trait.userMedianDeg,
                    trait.refMedianDeg,
                    sign,
                    trait.diffDeg,
                    z,
                    if (warning) ", flagged" else ""
                )
            }
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = String.format(
                    Locale.US,
                    "%s @ %s: %.0f° vs ref %.0f° (%s%.0f°)%s",
                    jointLabel,
                    phaseLabel,
                    trait.userMedianDeg,
                    trait.refMedianDeg,
                    sign,
                    trait.diffDeg,
                    envelope
                ),
                style = MaterialTheme.typography.bodySmall.tabular(),
                color = GymColors.OnSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Spacer(Modifier.width(8.dp))
            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(GymColors.SurfaceContainerHigh)
                    .border(1.dp, barColor, CircleShape)
                    .padding(horizontal = 8.dp, vertical = 3.dp)
            ) {
                Text(
                    text = String.format(Locale.US, "z = %+.1f", z),
                    style = GymMono.XSmall,
                    color = barColor,
                    maxLines = 1
                )
            }
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(CircleShape)
                .background(GymColors.SurfaceContainerHighest)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(frac)
                    .fillMaxHeight()
                    .clip(CircleShape)
                    .background(barColor)
            )
        }
    }
}
