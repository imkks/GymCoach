package com.evertrail.gymcoach.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.evertrail.gymcoach.reference.ExerciseCapabilities
import com.evertrail.gymcoach.reference.ExerciseCapability
import com.evertrail.gymcoach.ui.theme.GymStatus
import com.evertrail.gymcoach.ui.theme.GymTokens
import com.evertrail.gymcoach.ui.theme.color
import com.evertrail.gymcoach.ui.theme.containerColor
import com.evertrail.gymcoach.ui.theme.onContainerColor

/**
 * GymCoach design-system components (Batch 6), built only on [GymTokens]
 * so a Stitch reskin is a token edit, not a component rewrite.
 *
 * Already existing in GymComponents.kt (same package, do not duplicate):
 * `GymPrimaryButton` (volt, dark text, 52dp min), `GymSecondaryButton`,
 * `GymCard`, `GymPillChip`, `GymIconCircleButton`, `ScoreRing`,
 * `StatusBanner`, `GymBottomNavBar`. This file adds the missing pieces:
 * [StatBlock], [CapabilityBadge], [GymSetTypeChip] + [gymSetRowColors],
 * [SectionHeader], [TelemetryLabel], [StatusChip].
 *
 * Rules enforced here:
 * - Emerald/amber/crimson ([GymStatus]) appear ONLY for biomechanical
 *   verdicts. Set types and exercise tiers use volt/neutrals.
 * - Interactive elements are at least [GymTokens.Size.MinTouchTarget].
 * - Numbers are tabular. Telemetry (mono uppercase) is reserved for live
 *   numeric readouts; section titles and stat labels are plain quiet text.
 * - No fixed heights around text: minimums only, so font scaling grows
 *   the layout instead of clipping it.
 */

/** Enforces the 48dp minimum touch target on any control. */
fun Modifier.minTouchTarget(): Modifier = this.sizeIn(
    minWidth = GymTokens.Size.MinTouchTarget,
    minHeight = GymTokens.Size.MinTouchTarget
)

/** Monospace uppercase telemetry label, e.g. "VOLUME · 7D". */
@Composable
fun TelemetryLabel(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = GymTokens.Palette.OnSurfaceVariant
) {
    Text(
        text = text.uppercase(),
        style = GymTokens.Type.TelemetryLabel,
        color = color,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier
    )
}

/**
 * Section header: plain title text plus an optional trailing action with a
 * full 48dp target. The title is exposed as a heading for screen readers.
 */
@Composable
fun SectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null
) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
            color = GymTokens.Palette.OnSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .weight(1f, fill = false)
                .semantics { heading() }
        )
        if (actionLabel != null && onAction != null) {
            Box(
                modifier = Modifier
                    .minTouchTarget()
                    .clip(GymTokens.Shape.Pill)
                    .clickable(onClick = onAction)
                    .semantics { role = Role.Button }
                    .padding(horizontal = GymTokens.Spacing.Md),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = actionLabel,
                    style = MaterialTheme.typography.labelLarge,
                    color = GymTokens.Palette.Volt,
                    maxLines = 1
                )
            }
        }
    }
}

/**
 * Label + huge tabular number + unit, e.g. "VOLUME / 12,480 kg".
 * Merged into one screen-reader announcement ("Volume: 12,480 kg").
 * [accentColor] is for volt/neutral emphasis — pass a [GymStatus] color
 * only when the stat itself is a biomechanical verdict.
 */
@Composable
fun StatBlock(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    unit: String? = null,
    accentColor: Color = GymTokens.Palette.OnSurface,
    compact: Boolean = false,
    contentDescription: String? = null
) {
    val description = contentDescription
        ?: buildString {
            append(label)
            append(": ")
            append(value)
            if (!unit.isNullOrBlank()) {
                append(' ')
                append(unit)
            }
        }
    Column(
        modifier = modifier.semantics(mergeDescendants = true) {
            this.contentDescription = description
        },
        verticalArrangement = Arrangement.spacedBy(GymTokens.Spacing.Xxs)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = GymTokens.Palette.OnSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Row(verticalAlignment = Alignment.Bottom) {
            Text(
                text = value,
                style = if (compact) {
                    GymTokens.Type.StatNumberCompact
                } else {
                    GymTokens.Type.StatNumber
                },
                color = accentColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (!unit.isNullOrBlank()) {
                Spacer(Modifier.width(GymTokens.Spacing.Xs))
                Text(
                    text = unit,
                    style = GymTokens.Type.StatUnit,
                    color = GymTokens.Palette.OnSurfaceVariant,
                    maxLines = 1,
                    modifier = Modifier.padding(bottom = 6.dp)
                )
            }
        }
    }
}

/**
 * Capability badge with plain-words labels derived from actual evidence
 * (trainer preset or linked standard audit gate — see
 * [ExerciseCapabilities]). Volt for full form scoring/checks, stepped
 * neutrals below — amber is a biomechanical warning and must not imply
 * a thinner reference is a fault state.
 */
@Composable
fun CapabilityBadge(
    capability: ExerciseCapability,
    modifier: Modifier = Modifier
) {
    val (background, foreground) = when (capability) {
        ExerciseCapability.FULL_FORM_AI, ExerciseCapability.FULL_FORM_CHECK -> Pair(
            GymTokens.Palette.Volt,
            GymTokens.Palette.OnVolt
        )
        ExerciseCapability.GUIDED_COMPARISON -> Pair(
            GymTokens.Palette.SurfaceHighest,
            GymTokens.Palette.OnSurface
        )
        ExerciseCapability.BASIC_ROM -> Pair(
            GymTokens.Palette.SurfaceHigh,
            GymTokens.Palette.OnSurface
        )
        ExerciseCapability.LOG_ONLY -> Pair(
            GymTokens.Palette.SurfaceHigh,
            GymTokens.Palette.OnSurfaceVariant
        )
    }
    Box(
        modifier = modifier
            .clip(GymTokens.Shape.Pill)
            .background(background)
            .semantics { contentDescription = capability.description }
            .padding(
                horizontal = GymTokens.Spacing.Md - 2.dp,
                vertical = GymTokens.Spacing.Xs
            ),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = capability.label,
            style = GymTokens.Type.TelemetryLabel,
            color = foreground,
            maxLines = 1
        )
    }
}

/** Capability badge for a catalog exercise, derived from its slug + preset. */
@Composable
fun ExerciseCapabilityBadge(
    slug: String,
    formPresetKey: String?,
    modifier: Modifier = Modifier
) {
    CapabilityBadge(
        capability = ExerciseCapabilities.forCatalogExercise(slug, formPresetKey),
        modifier = modifier
    )
}

/** Set kinds as stored in Room (`SetEntryEntity.setType`). */
enum class GymSetType(val storedValue: String, val label: String, val description: String) {
    WARMUP("warmup", "Warm", "Warm-up set"),
    WORKING("working", "Work", "Working set"),
    DROP("drop", "Drop", "Drop set"),
    FAILURE("failure", "Fail", "Set to failure");

    companion object {
        fun parse(raw: String?): GymSetType =
            entries.firstOrNull { it.storedValue == raw?.trim()?.lowercase() } ?: WORKING
    }
}

/** Colors for one set row + its type chip, per set type and done state. */
data class GymSetRowColors(
    val rowContainer: Color,
    val chipContainer: Color,
    val chipContent: Color,
    val chipBorder: Color
)

/**
 * Set-row state colors. Working = volt container, warm-up/drop/failure =
 * stepped neutrals (failure gets the strongest neutral border + bold label
 * in the chip, not crimson — reaching failure is a plan, not a fault).
 * Completed rows use the emerald good-container wash: done is a positive
 * completion state. The chip itself keeps its type colors when done so
 * the set kind stays readable.
 */
fun gymSetRowColors(setType: String?, completed: Boolean): GymSetRowColors {
    val chip = when (GymSetType.parse(setType)) {
        GymSetType.WARMUP -> Triple(
            GymTokens.Palette.SurfaceLow,
            GymTokens.Palette.OnSurfaceVariant,
            GymTokens.Palette.OutlineVariant
        )
        GymSetType.WORKING -> Triple(
            GymTokens.Palette.VoltContainer,
            GymTokens.Palette.OnVoltContainer,
            GymTokens.Palette.Volt
        )
        GymSetType.DROP -> Triple(
            GymTokens.Palette.SurfaceHighest,
            GymTokens.Palette.OnSurface,
            GymTokens.Palette.NeutralAccent
        )
        GymSetType.FAILURE -> Triple(
            GymTokens.Palette.SurfaceHigh,
            GymTokens.Palette.OnSurface,
            GymTokens.Palette.Outline
        )
    }
    return GymSetRowColors(
        rowContainer = if (completed) {
            GymTokens.Status.GoodContainer.copy(alpha = 0.55f)
        } else {
            Color.Transparent
        },
        chipContainer = chip.first,
        chipContent = chip.second,
        chipBorder = chip.third
    )
}

/**
 * Set-type chip (warmup / working / drop / failure). Pass [onClick] to
 * make it cycle types; it then gets a 48dp+ target and button semantics.
 * Without [onClick] it is a passive label sized by [modifier].
 */
@Composable
fun GymSetTypeChip(
    setType: String?,
    modifier: Modifier = Modifier,
    completed: Boolean = false,
    onClick: (() -> Unit)? = null,
    contentDescription: String? = null
) {
    val type = GymSetType.parse(setType)
    val colors = gymSetRowColors(setType, completed)
    val base = modifier
        .heightIn(min = GymTokens.Size.SetRowHeight)
        .clip(GymTokens.Shape.Medium)
        .background(colors.chipContainer)
        .border(1.dp, colors.chipBorder, GymTokens.Shape.Medium)
    val interactive = if (onClick != null) {
        base
            .defaultMinSize(minWidth = GymTokens.Size.MinTouchTarget)
            .clickable(onClick = onClick)
            .semantics {
                role = Role.Button
                this.contentDescription = contentDescription
                    ?: "${type.description}. Tap to change set type."
            }
    } else {
        base.semantics {
            this.contentDescription = contentDescription ?: (type.description +
                if (completed) ", completed" else "")
        }
    }
    Box(
        modifier = interactive.padding(horizontal = GymTokens.Spacing.Xs),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = type.label,
            style = GymTokens.Type.TelemetryLabel.copy(
                fontSize = GymTokens.Type.TelemetryValue.fontSize,
                fontWeight = if (type == GymSetType.FAILURE) {
                    FontWeight.ExtraBold
                } else {
                    FontWeight.Bold
                }
            ),
            color = colors.chipContent,
            maxLines = 1
        )
    }
}

/**
 * Biomechanical status chip — the ONLY chip allowed emerald/amber/crimson.
 * Use for form verdicts ("Good depth", "Knees caving", "Back rounding"),
 * never for generic success/error chrome.
 */
@Composable
fun StatusChip(
    status: GymStatus,
    label: String,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .clip(GymTokens.Shape.Pill)
            .background(status.containerColor)
            .semantics {
                contentDescription = when (status) {
                    GymStatus.GOOD -> "Good: $label"
                    GymStatus.WARN -> "Warning: $label"
                    GymStatus.FAULT -> "Fault: $label"
                }
            }
            .padding(
                horizontal = GymTokens.Spacing.Md - 2.dp,
                vertical = GymTokens.Spacing.Xs
            ),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = GymTokens.Type.TelemetryLabel,
            color = status.onContainerColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
