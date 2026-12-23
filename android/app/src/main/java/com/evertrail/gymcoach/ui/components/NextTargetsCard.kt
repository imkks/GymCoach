package com.evertrail.gymcoach.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.evertrail.gymcoach.domain.AdaptationAction
import com.evertrail.gymcoach.domain.NextTarget
import com.evertrail.gymcoach.ui.theme.GymColors
import com.evertrail.gymcoach.ui.theme.GymMono
import com.evertrail.gymcoach.ui.theme.GymTokens
import com.evertrail.gymcoach.ui.theme.tabular
import kotlin.math.abs
import kotlin.math.round

/**
 * Next-session targets for the suggested routine (Batch 7), in the
 * rich grouped-card language: hairline-divided rows with an icon
 * chip, the prescribed load × reps × sets, an action chip, and the
 * engine's rationale. Pure display — targets come from
 * AdaptationViewModel via the coordinator; deload start/end actions
 * live in TodayScreen.
 */
@Composable
fun NextTargetsCard(
    targets: List<NextTarget>,
    modifier: Modifier = Modifier,
    routineName: String? = null
) {
    GymGroupedCard(modifier = modifier) {
        Text(
            text = if (routineName.isNullOrBlank()) {
                "Next targets"
            } else {
                "Next targets · $routineName"
            },
            style = MaterialTheme.typography.titleMedium,
            color = GymColors.OnSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 16.dp)
        )

        if (targets.isEmpty()) {
            HorizontalDivider(thickness = 1.dp, color = GymColors.Hairline)
            Column(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = "No targets yet",
                    style = MaterialTheme.typography.bodyMedium,
                    color = GymColors.OnSurface
                )
                Text(
                    text = "Finish a session and your next loads will be set " +
                        "from your logged sets, effort and form. Nothing is " +
                        "prescribed before there is history.",
                    style = MaterialTheme.typography.bodySmall,
                    color = GymColors.OnSurfaceVariant
                )
            }
            return@GymGroupedCard
        }

        targets.forEach { target ->
            HorizontalDivider(thickness = 1.dp, color = GymColors.Hairline)
            NextTargetRow(target)
        }
    }
}

@Composable
private fun NextTargetRow(target: NextTarget) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        GymIconChip(icon = GymIcons.CheckCircle)
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = target.exerciseName,
                style = MaterialTheme.typography.bodyLarge,
                color = GymColors.OnSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = prescriptionLabel(target),
                style = GymMono.Medium.tabular(),
                color = GymColors.OnSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (target.rationale.isNotBlank()) {
                Text(
                    text = target.rationale,
                    style = MaterialTheme.typography.bodySmall,
                    color = GymColors.OnSurfaceVariant
                )
            }
        }
        ActionChip(target.action)
    }
}

/** "62.5 kg × 8–12 reps · 3 sets (+2.5 kg)", bodyweight omits the load. */
private fun prescriptionLabel(target: NextTarget): String {
    val reps = if (target.targetRepsMin == target.targetRepsMax) {
        "${target.targetRepsMin} reps"
    } else {
        "${target.targetRepsMin}–${target.targetRepsMax} reps"
    }
    val sets = if (target.targetSets == 1) "1 set" else "${target.targetSets} sets"
    val weight = target.targetWeightKg
    val base = if (weight != null && weight > 0.0) {
        "${formatKg(weight)} kg × $reps · $sets"
    } else {
        "$reps · $sets"
    }
    val delta = target.weightDeltaKg
    return if (weight != null && abs(delta) >= 0.05) {
        val sign = if (delta > 0.0) "+" else "−"
        "$base ($sign${formatKg(abs(delta))} kg)"
    } else {
        base
    }
}

@Composable
private fun ActionChip(action: AdaptationAction) {
    // Color only where the action changes the plan: Add (volt),
    // Reduce/Deload (amber caution). Hold, Add a rep and Try
    // variation are neutral — no emerald, no second lime.
    val (label, container, content, border) = when (action) {
        AdaptationAction.ADD_LOAD ->
            ChipColors("Add load", GymColors.PrimaryContainer,
                GymColors.OnPrimaryContainer, GymColors.Primary)
        AdaptationAction.ADD_REP ->
            ChipColors("Add a rep", GymColors.Raised,
                GymColors.OnSurface, GymColors.Hairline)
        AdaptationAction.HOLD ->
            ChipColors("Hold", GymColors.Raised,
                GymColors.OnSurfaceVariant, GymColors.Hairline)
        AdaptationAction.REDUCE_LOAD ->
            ChipColors("Reduce load", GymColors.WarningContainer,
                GymColors.OnWarningContainer, GymColors.Warning)
        AdaptationAction.DELOAD ->
            ChipColors("Deload", GymColors.WarningContainer,
                GymColors.OnWarningContainer, GymColors.Warning)
        AdaptationAction.VARIATION ->
            ChipColors("Try variation", GymColors.Raised,
                GymColors.OnSurface, GymColors.Hairline)
    }
    // Display-only tag (not GymPillChip, which is a button): no click
    // target, so it does not announce as actionable.
    Text(
        text = label,
        style = MaterialTheme.typography.labelMedium,
        color = content,
        maxLines = 1,
        modifier = Modifier
            .clip(GymTokens.Shape.Tag)
            .background(container)
            .border(1.dp, border, GymTokens.Shape.Tag)
            .padding(horizontal = 12.dp, vertical = 4.dp)
    )
}

private data class ChipColors(
    val label: String,
    val container: Color,
    val content: Color,
    val border: Color
)

/** "60" for 60.0, "62.5" for 62.5. */
private fun formatKg(kg: Double): String {
    val rounded = round(kg * 100.0) / 100.0
    return if (rounded == rounded.toLong().toDouble()) {
        rounded.toLong().toString()
    } else {
        rounded.toString().trimEnd('0').trimEnd('.')
    }
}
