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
import androidx.compose.material3.HorizontalDivider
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
            GymTokens.Palette.Raised,
            GymTokens.Palette.OnSurface,
            GymTokens.Palette.Hairline
        )
        StandardGate.C_LIMITED -> Triple(
            GymTokens.Palette.Surface,
            GymTokens.Palette.Muted,
            GymTokens.Palette.Hairline
        )
    }
    Box(
        modifier = modifier
            .clip(GymTokens.Shape.Tag)
            .background(background)
            .border(1.dp, border, GymTokens.Shape.Tag)
            .semantics { contentDescription = gate.plainDescription() }
            .padding(horizontal = 12.dp, vertical = 4.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = gate.plainLabel(),
            style = MaterialTheme.typography.labelMedium,
            color = foreground,
            maxLines = 1
        )
    }
}

/**
 * Set-median vs reference comparison for the top angle traits, capped
 * at three divider rows (not cards): the first row is the biggest
 * difference, and that is the one fix that matters. Plain language
 * leads; the z-score itself stays in the accessibility description,
 * not on screen as a pill, and there is no RMS summary number.
 *
 * Bar length is |z|/3 capped at full. Bars are neutral; only a
 * flagged trait (outside tolerance or |z| >= 2) takes the amber
 * biomechanical warning color, and it is also labelled "flagged" in
 * text so color is never the only cue. The reference p10–p90 range
 * is shown as text when the standard carries it. Tempo traits are
 * excluded here (tempo is reported separately and is suppressed
 * entirely for standards whose tempo is an artefact).
 *
 * Renders nothing when no trait carries a z-score, so callers can fall
 * back to plain angle-diff bars for self-recorded templates.
 * [rmsZScore] is accepted for call-site compatibility but no longer
 * rendered; [maxTraits] is capped at 3.
 */
@Suppress("UNUSED_PARAMETER")
@Composable
fun ZScoreTraitBars(
    traits: List<TraitComparison>,
    modifier: Modifier = Modifier,
    rmsZScore: Double? = null,
    maxTraits: Int = 3
) {
    val shown = remember(traits, maxTraits) {
        traits
            .filter { it.zScore != null && !it.joint.contains("tempo", ignoreCase = true) }
            .sortedByDescending { it.weight * abs(it.zScore ?: 0.0) }
            .take(maxTraits.coerceIn(0, 3))
    }
    if (shown.isEmpty()) return

    Column(modifier = modifier.fillMaxWidth()) {
        Text(
            text = "You vs reference",
            style = MaterialTheme.typography.titleMedium,
            color = GymColors.OnSurface
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = "How far each angle sits from typical good form. " +
                "Longer bar means a bigger difference.",
            style = MaterialTheme.typography.bodySmall,
            color = GymColors.Muted
        )
        shown.forEachIndexed { index, trait ->
            HorizontalDivider(
                thickness = 1.dp,
                color = GymColors.Hairline,
                modifier = Modifier.padding(top = 12.dp)
            )
            ZScoreTraitRow(trait, biggest = index == 0)
        }
    }
}

@Composable
private fun ZScoreTraitRow(trait: TraitComparison, biggest: Boolean) {
    val z = trait.zScore ?: return
    val flagged = trait.outsideTolerance || abs(z) >= 2.0
    val barColor = if (flagged) GymColors.Warning else GymColors.OnSurfaceVariant
    val frac = (abs(z) / 3.0).toFloat().coerceIn(0.04f, 1f)
    val jointLabel = trait.joint
        .removeSuffix("_deg")
        .replace('_', ' ')
        .replaceFirstChar { it.uppercaseChar() }
    val phaseLabel = trait.phase.replace('_', ' ')
    val range = if (trait.refP10Deg != null && trait.refP90Deg != null) {
        String.format(
            Locale.US,
            " · typical range %.0f–%.0f°",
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
            .semantics {
                contentDescription = String.format(
                    Locale.US,
                    "%s%s at %s: you %.0f degrees, reference %.0f degrees, " +
                        "difference %s%.0f degrees, z score %+.1f%s",
                    if (biggest) "Biggest difference. " else "",
                    jointLabel,
                    phaseLabel,
                    trait.userMedianDeg,
                    trait.refMedianDeg,
                    sign,
                    trait.diffDeg,
                    z,
                    if (flagged) ", flagged" else ""
                )
            }
            .padding(top = 12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        if (biggest) {
            Text(
                text = "Biggest difference",
                style = MaterialTheme.typography.bodySmall,
                color = GymColors.Muted,
                maxLines = 1
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "$jointLabel at $phaseLabel",
                style = MaterialTheme.typography.bodyMedium,
                color = GymColors.OnSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = String.format(Locale.US, "%s%.0f° vs reference", sign, trait.diffDeg),
                style = GymMono.Medium,
                color = if (flagged) GymColors.Warning else GymColors.OnSurfaceVariant,
                maxLines = 1
            )
        }
        Text(
            text = String.format(
                Locale.US,
                "You %.0f° · reference %.0f°%s%s",
                trait.userMedianDeg,
                trait.refMedianDeg,
                range,
                if (flagged) " · flagged" else ""
            ),
            style = MaterialTheme.typography.bodySmall,
            color = GymColors.Muted,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.height(4.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(8.dp)
                .clip(GymTokens.Shape.Tag)
                .background(GymColors.Raised)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(frac)
                    .fillMaxHeight()
                    .clip(GymTokens.Shape.Tag)
                    .background(barColor)
            )
        }
    }
}
