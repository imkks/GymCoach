package com.evertrail.gymcoach.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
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
import com.evertrail.gymcoach.reference.StandardGate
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
 * [SectionHeader], [TelemetryLabel], [StatusChip], and the grouped-list
 * pair [GymGroupedCard] + [GymIconChip].
 *
 * Rules enforced here:
 * - Emerald/amber/crimson ([GymStatus]) appear ONLY for biomechanical
 *   verdicts. Set types and exercise tiers use neutrals; volt is the
 *   primary action, selected state, or one key figure — not chrome.
 * - Interactive elements are at least [GymTokens.Size.MinTouchTarget].
 * - Numbers are tabular. Telemetry (mono uppercase) is reserved for
 *   live numeric readouts ([TelemetryLabel] with `live = true`);
 *   static labels are sentence case. Radius by size: tag 8,
 *   button/input 12, card 16, sheet 20; pills only for filter chips.
 * - No fixed heights around text: minimums only, so font scaling grows
 *   the layout instead of clipping it.
 */

/** Enforces the 48dp minimum touch target on any control. */
fun Modifier.minTouchTarget(): Modifier = this.sizeIn(
    minWidth = GymTokens.Size.MinTouchTarget,
    minHeight = GymTokens.Size.MinTouchTarget
)

/**
 * Quiet label. Sentence case by default: [text] is rendered as given
 * (callers pass sentence case, e.g. "Volume · 7 days") in caption
 * type. Only a live readout (rest timer, elapsed, recording) passes
 * [live] = true, which switches to uppercase tracked mono — the
 * signature stays rationed to numbers that are actually moving.
 */
@Composable
fun TelemetryLabel(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = GymTokens.Palette.Muted,
    live: Boolean = false
) {
    Text(
        text = if (live) text.uppercase() else text,
        style = if (live) {
            GymTokens.Type.TelemetryLabel
        } else {
            MaterialTheme.typography.bodySmall
        },
        color = color,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier
    )
}

/**
 * Honest qualifier for a form-check result, from the bundled
 * standard's audit gate ([StandardGate] in reference/BundledStandards.kt).
 * Put this under every score so a limited check never reads as
 * authoritative as a full one. A null gate (no bundled standard /
 * unknown provenance) gets the basic wording: with no audited
 * reference we cannot honestly claim more than range of motion.
 */
fun gateQualifierLabel(gate: StandardGate?): String = when (gate) {
    StandardGate.A_CUE_READY -> "Full form check"
    StandardGate.B_LIMITED -> "Limited check · range and tempo only"
    StandardGate.C_LIMITED, null -> "Basic check · range of motion only"
}

/** Quiet caption rendering of [gateQualifierLabel], for under a score. */
@Composable
fun GateQualifierText(
    gate: StandardGate?,
    modifier: Modifier = Modifier,
    color: Color = GymTokens.Palette.Muted
) {
    Text(
        text = gateQualifierLabel(gate),
        style = MaterialTheme.typography.bodySmall,
        color = color,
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
            style = MaterialTheme.typography.titleMedium,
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
                    .clip(GymTokens.Shape.Button)
                    .clickable(onClick = onAction)
                    .semantics { role = Role.Button }
                    .padding(horizontal = GymTokens.Spacing.Md),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = actionLabel,
                    style = MaterialTheme.typography.labelLarge,
                    color = GymTokens.Palette.OnSurface,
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
        verticalArrangement = Arrangement.spacedBy(GymTokens.Spacing.Xs)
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
                    modifier = Modifier.padding(bottom = GymTokens.Spacing.Xs)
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
    val (background, foreground, border) = when (capability) {
        ExerciseCapability.FULL_FORM_AI, ExerciseCapability.FULL_FORM_CHECK -> Triple(
            GymTokens.Palette.Volt,
            GymTokens.Palette.OnVolt,
            GymTokens.Palette.Volt
        )
        ExerciseCapability.GUIDED_COMPARISON, ExerciseCapability.PERSONAL_REVIEW -> Triple(
            GymTokens.Palette.Raised,
            GymTokens.Palette.OnSurface,
            GymTokens.Palette.Hairline
        )
        ExerciseCapability.BASIC_ROM -> Triple(
            GymTokens.Palette.Surface,
            GymTokens.Palette.OnSurface,
            GymTokens.Palette.Hairline
        )
        ExerciseCapability.LOG_ONLY -> Triple(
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
            .semantics { contentDescription = capability.description }
            .padding(
                horizontal = GymTokens.Spacing.Md,
                vertical = GymTokens.Spacing.Xs
            ),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = capability.label,
            style = MaterialTheme.typography.labelMedium,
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
 * Set-row state colors, all neutral: the working set is the default
 * and stays quiet (raised chip, primary text); warm-up is muted;
 * drop/failure get a stronger neutral border (failure also a
 * SemiBold label in the chip, not crimson — reaching failure is a
 * plan, not a fault). Completed rows sit on the raised surface —
 * no emerald wash; status color is for form verdicts only. The chip
 * keeps its type colors when done so the set kind stays readable.
 */
fun gymSetRowColors(setType: String?, completed: Boolean): GymSetRowColors {
    val chip = when (GymSetType.parse(setType)) {
        GymSetType.WARMUP -> Triple(
            GymTokens.Palette.Surface,
            GymTokens.Palette.Muted,
            GymTokens.Palette.Hairline
        )
        GymSetType.WORKING -> Triple(
            GymTokens.Palette.Raised,
            GymTokens.Palette.OnSurface,
            GymTokens.Palette.Hairline
        )
        GymSetType.DROP -> Triple(
            GymTokens.Palette.Raised,
            GymTokens.Palette.OnSurface,
            GymTokens.Palette.Outline
        )
        GymSetType.FAILURE -> Triple(
            GymTokens.Palette.Raised,
            GymTokens.Palette.OnSurface,
            GymTokens.Palette.Outline
        )
    }
    return GymSetRowColors(
        rowContainer = if (completed) {
            GymTokens.Palette.Raised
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
            style = MaterialTheme.typography.labelMedium.copy(
                fontWeight = if (type == GymSetType.FAILURE) {
                    FontWeight.SemiBold
                } else {
                    FontWeight.Medium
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
            .clip(GymTokens.Shape.Tag)
            .background(status.containerColor)
            .semantics {
                contentDescription = when (status) {
                    GymStatus.GOOD -> "Good: $label"
                    GymStatus.WARN -> "Warning: $label"
                    GymStatus.FAULT -> "Fault: $label"
                }
            }
            .padding(
                horizontal = GymTokens.Spacing.Md,
                vertical = GymTokens.Spacing.Xs
            ),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = status.onContainerColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/**
 * Icon chip: 40dp rounded square (12dp radius) on the raised surface
 * with a 20dp glyph, muted by default. The leading element of grouped
 * list rows (Train start options, routines, Profile settings): every
 * row in a group gets the same chip treatment and the same muted
 * tint, so no single option is visually nudged over its siblings.
 * Volt tints are reserved for a genuinely selected/primary state,
 * never for one choice among equals.
 *
 * Decorative for accessibility (no content description): the row
 * beside it carries the label and semantics.
 */
@Composable
fun GymIconChip(
    icon: ImageVector,
    modifier: Modifier = Modifier,
    tint: Color = GymTokens.Palette.Muted,
    container: Color = GymTokens.Palette.Raised
) {
    Box(
        modifier = modifier
            .size(40.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(container),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(20.dp)
        )
    }
}

/**
 * Grouped list card: one layered surface (card step over the obsidian
 * background) with a hairline border and 16dp corners, holding rows
 * divided by hairlines inside the card instead of separate floating
 * cards per row. No shadow, no glow — depth comes from the surface
 * steps alone.
 *
 * The card adds no internal padding: rows own their padding
 * (16dp horizontal is the house inset) so dividers between rows can
 * run full-bleed edge to edge, e.g.
 * `HorizontalDivider(color = GymTokens.Palette.Hairline)` between
 * rows. Rows should pair a [GymIconChip] with title/subtitle text
 * and a chevron or trailing action.
 */
@Composable
fun GymGroupedCard(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(
        modifier = modifier
            .clip(GymTokens.Shape.Card)
            .background(GymTokens.Palette.Surface)
            .border(1.dp, GymTokens.Palette.Hairline, GymTokens.Shape.Card),
        content = content
    )
}
