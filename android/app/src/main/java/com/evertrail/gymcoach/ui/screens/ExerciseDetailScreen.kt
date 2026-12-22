package com.evertrail.gymcoach.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.evertrail.gymcoach.data.ExerciseEntity
import com.evertrail.gymcoach.domain.FormHistorySummary
import com.evertrail.gymcoach.feature.form.CameraSetupGuide
import com.evertrail.gymcoach.feature.form.CameraSetupGuides
import com.evertrail.gymcoach.ui.components.*
import com.evertrail.gymcoach.ui.theme.GymColors
import com.evertrail.gymcoach.ui.theme.GymMono
import com.evertrail.gymcoach.ui.theme.GymStatus
import com.evertrail.gymcoach.ui.theme.GymTokens
import java.util.Locale

/**
 * Exercise detail (Batch 1). Stateless: the caller resolves [alternatives]
 * from the exercise's slug list and handles navigation/favorites.
 *
 * Batch 4: for Tier A exercises the caller should also pass [formSummary]
 * (even when its count is 0, so the "no form checks yet" hint can show)
 * and [onOpenFormHistory]. Both default to null, which hides the form
 * history section, so existing call sites keep compiling unchanged.
 * Tier B/C exercises never show the camera guide or form history.
 */
@Composable
fun ExerciseDetailScreen(
    exercise: ExerciseEntity,
    alternatives: List<ExerciseEntity>,
    onToggleFavorite: () -> Unit,
    onOpenAlternative: (String) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    onStartFormCheck: ((String) -> Unit)? = null,
    formSummary: FormHistorySummary? = null,
    onOpenFormHistory: (() -> Unit)? = null
) {
    val cues = exercise.cues.lines().map { it.trim() }.filter { it.isNotEmpty() }
    val mistakes = exercise.commonMistakes.lines().map { it.trim() }.filter { it.isNotEmpty() }
    val secondaryMuscles = exercise.secondaryMuscles
        .split(',')
        .map { prettyExerciseValue(it) }
        .filter { it.isNotBlank() }
    val presetKey = exercise.formPresetKey?.takeIf { it.isNotBlank() }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(GymColors.Background)
            .verticalScroll(rememberScrollState())
            .statusBarsPadding()
            .padding(horizontal = GymTokens.Spacing.ScreenPadding)
            .padding(top = 20.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Top bar: back + favorite
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            GymIconCircleButton(
                icon = GymIcons.ArrowBack,
                contentDescription = "Back",
                onClick = onBack,
                size = 48.dp
            )
            TelemetryLabel(text = "Exercise detail")
            ExerciseFavoriteStar(
                exerciseName = exercise.name,
                isFavorite = exercise.isFavorite,
                onToggleFavorite = onToggleFavorite
            )
        }

        // Title block: honest tier first (Stitch), then name and muscles.
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ExerciseFormTierBadge(formTier = exercise.formTier)
                Text(
                    text = tierCapabilityCaption(exercise.formTier),
                    style = GymMono.Small,
                    color = GymColors.OnSurfaceVariant,
                    maxLines = 1
                )
            }
            Text(
                text = exercise.name,
                style = MaterialTheme.typography.displayMedium,
                color = GymColors.OnSurface
            )
            MuscleChipRow(
                label = "Primary",
                muscles = listOf(prettyExerciseValue(exercise.primaryMuscle))
                    .filter { it.isNotBlank() },
                emphasized = true
            )
            MuscleChipRow(
                label = "Secondary",
                muscles = secondaryMuscles,
                emphasized = false
            )
            val telemetry = listOf(
                prettyExerciseValue(exercise.equipment),
                prettyExerciseValue(exercise.difficulty),
                if (exercise.isCustom) "Custom exercise" else ""
            ).filter { it.isNotBlank() }.joinToString(" • ")
            if (telemetry.isNotBlank()) {
                TelemetryLabel(text = telemetry)
            }
        }

        // Honest capability explanation for the form tier
        GymCard {
            val (title, body) = when (exercise.formTier.uppercase()) {
                "A" -> "Form AI — full form scoring" to
                    "Point your camera at the set and GymCoach scores every rep, " +
                    "checks your joint angles, and flags form faults in real time."
                "B" -> "Rep count — basic checks coming" to
                    "Camera rep counting and basic range-of-motion checks are coming " +
                    "for this exercise. There is no form score yet, so log your sets " +
                    "manually and use the cues below."
                else -> "Log only — no camera analysis" to
                    "GymCoach doesn't analyze this exercise on camera. Log your " +
                    "weight and reps, and use the cues below to keep your form honest."
            }
            TelemetryLabel(text = "Form capability")
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = GymColors.OnSurface
            )
            Text(
                text = body,
                style = MaterialTheme.typography.bodyMedium,
                color = GymColors.OnSurfaceVariant
            )
        }

        // Tier A only: camera setup guide + form history summary.
        // Tier B/C keep the honest capability copy above and nothing more.
        if (exercise.formTier.equals("A", ignoreCase = true)) {
            CameraSetupGuides.forPreset(presetKey)?.let { guide ->
                CameraSetupGuideCard(guide = guide)
            }
            if (formSummary != null) {
                FormHistorySummaryCard(
                    summary = formSummary,
                    onOpenFormHistory = onOpenFormHistory
                )
            }
        }

        // Facts
        GymCard {
            SectionHeader(title = "Details")
            DetailInfoRow("Primary muscle", prettyExerciseValue(exercise.primaryMuscle))
            if (secondaryMuscles.isNotEmpty()) {
                DetailInfoRow("Secondary muscles", secondaryMuscles.joinToString(", "))
            }
            DetailInfoRow("Equipment", prettyExerciseValue(exercise.equipment))
            DetailInfoRow("Difficulty", prettyExerciseValue(exercise.difficulty))
            DetailInfoRow("Movement pattern", prettyExerciseValue(exercise.movementPattern))
            DetailInfoRow("Logging", prettyLoggingType(exercise.loggingType))
            if (exercise.defaultRestSec > 0) {
                DetailInfoRow("Default rest", formatRest(exercise.defaultRestSec))
            }
            if (exercise.incrementKg > 0.0) {
                DetailInfoRow("Weight increment", "+${formatKg(exercise.incrementKg)} kg")
            }
        }

        // Coaching cues: numbered setup sequence (Stitch).
        if (cues.isNotEmpty()) {
            GymCard {
                SectionHeader(title = "Setup cues")
                cues.forEachIndexed { index, cue ->
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .clip(GymTokens.Shape.Small)
                                .background(GymColors.PrimaryContainer)
                                .border(1.dp, GymColors.Primary, GymTokens.Shape.Small),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "${index + 1}",
                                style = GymMono.Small.copy(fontWeight = FontWeight.Bold),
                                color = GymColors.OnPrimaryContainer
                            )
                        }
                        Text(
                            text = cue,
                            style = MaterialTheme.typography.bodyMedium,
                            color = GymColors.OnSurface,
                            modifier = Modifier
                                .weight(1f)
                                .padding(top = 4.dp)
                        )
                    }
                }
            }
        }

        // Common mistakes: inset fault rows (warning = biomechanical).
        if (mistakes.isNotEmpty()) {
            GymCard {
                SectionHeader(title = "Common mistakes")
                mistakes.forEach { mistake ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(GymTokens.Shape.Medium)
                            .background(GymColors.SurfaceContainerLow)
                            .border(1.dp, GymColors.OutlineVariant, GymTokens.Shape.Medium)
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Icon(
                            imageVector = GymIcons.Warning,
                            contentDescription = null,
                            tint = GymColors.Warning,
                            modifier = Modifier
                                .size(18.dp)
                                .padding(top = 1.dp)
                        )
                        Text(
                            text = mistake,
                            style = MaterialTheme.typography.bodyMedium,
                            color = GymColors.OnSurface,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }

        // Alternatives
        if (alternatives.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SectionHeader(title = "Alternatives")
                Text(
                    text = "Swap this exercise for one that trains the same muscles.",
                    style = MaterialTheme.typography.bodySmall,
                    color = GymColors.OnSurfaceVariant
                )
                alternatives.forEach { alternative ->
                    GymCard(
                        onClick = { onOpenAlternative(alternative.id) },
                        contentPadding = PaddingValues(14.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = alternative.name,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = GymColors.OnSurface,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = listOf(
                                        prettyExerciseValue(alternative.primaryMuscle),
                                        prettyExerciseValue(alternative.equipment)
                                    ).filter { it.isNotBlank() }
                                        .joinToString(" • ").uppercase(),
                                    style = GymMono.Small,
                                    color = GymColors.OnSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Column(
                                horizontalAlignment = Alignment.End,
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                ExerciseFormTierBadge(formTier = alternative.formTier)
                                Text(
                                    text = tierCapabilityCaption(alternative.formTier),
                                    style = GymMono.XSmall,
                                    color = GymColors.OnSurfaceVariant,
                                    maxLines = 1
                                )
                            }
                            Icon(
                                imageVector = GymIcons.ChevronRight,
                                contentDescription = "Open ${alternative.name}",
                                tint = GymColors.OnSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
        }
        // One-thumb primary action at the bottom of the scroll (Stitch).
        if (presetKey != null && onStartFormCheck != null) {
            GymPrimaryButton(
                text = "Start form check",
                icon = GymIcons.Videocam,
                onClick = { onStartFormCheck(presetKey) },
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

/** Primary/secondary muscle chips with a telemetry row label. */
@Composable
private fun MuscleChipRow(label: String, muscles: List<String>, emphasized: Boolean) {
    if (muscles.isEmpty()) return
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        TelemetryLabel(text = label, modifier = Modifier.width(76.dp))
        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier
                .weight(1f)
                .horizontalScroll(rememberScrollState())
        ) {
            muscles.forEach { muscle ->
                Box(
                    modifier = Modifier
                        .clip(GymTokens.Shape.Pill)
                        .background(
                            if (emphasized) {
                                GymColors.PrimaryContainer
                            } else {
                                GymColors.SurfaceContainerHigh
                            }
                        )
                        .border(
                            1.dp,
                            if (emphasized) GymColors.Primary else GymColors.OutlineVariant,
                            GymTokens.Shape.Pill
                        )
                        .padding(horizontal = 10.dp, vertical = 5.dp)
                ) {
                    Text(
                        text = muscle,
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontWeight = if (emphasized) FontWeight.Bold else FontWeight.Normal
                        ),
                        color = if (emphasized) {
                            GymColors.OnPrimaryContainer
                        } else {
                            GymColors.OnSurface
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

/** Camera placement guidance for a Tier A preset (Batch 4). */
@Composable
private fun CameraSetupGuideCard(guide: CameraSetupGuide) {
    GymCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = GymIcons.Videocam,
                contentDescription = null,
                tint = GymColors.Primary,
                modifier = Modifier.size(20.dp)
            )
            SectionHeader(title = "Camera setup", modifier = Modifier.weight(1f))
            Box(
                modifier = Modifier
                    .clip(GymTokens.Shape.Pill)
                    .background(GymColors.PrimaryContainer)
                    .padding(horizontal = 10.dp, vertical = 4.dp)
            ) {
                Text(
                    text = guide.angle,
                    style = GymMono.XSmall.copy(fontWeight = FontWeight.Bold),
                    color = GymColors.OnPrimaryContainer,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        // Angle / distance / height as glanceable tiles (Stitch).
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            CameraGuideTile("Distance", guide.distance, Modifier.weight(1f))
            CameraGuideTile("Phone height", guide.height, Modifier.weight(1f))
        }
        TelemetryLabel(text = "Before you start")
        guide.framingChecklist.forEach { item ->
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.Top
            ) {
                Icon(
                    imageVector = GymIcons.CheckCircle,
                    contentDescription = null,
                    tint = GymColors.Primary,
                    modifier = Modifier
                        .size(18.dp)
                        .padding(top = 1.dp)
                )
                Text(
                    text = item,
                    style = MaterialTheme.typography.bodyMedium,
                    color = GymColors.OnSurface,
                    modifier = Modifier.weight(1f)
                )
            }
        }
        if (guide.commonSetupMistakes.isNotEmpty()) {
            TelemetryLabel(text = "Setup mistakes to avoid")
            guide.commonSetupMistakes.forEach { mistake ->
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Icon(
                        imageVector = GymIcons.Warning,
                        contentDescription = null,
                        tint = GymColors.Warning,
                        modifier = Modifier
                            .size(18.dp)
                            .padding(top = 1.dp)
                    )
                    Text(
                        text = mistake,
                        style = MaterialTheme.typography.bodyMedium,
                        color = GymColors.OnSurface,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

/** Inset camera-guide tile: telemetry label over the guidance value. */
@Composable
private fun CameraGuideTile(label: String, value: String, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .clip(GymTokens.Shape.Medium)
            .background(GymColors.SurfaceContainerLow)
            .border(1.dp, GymColors.OutlineVariant, GymTokens.Shape.Medium)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        TelemetryLabel(text = label)
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            color = GymColors.OnSurface
        )
    }
}

/**
 * Form history summary for a Tier A exercise (Batch 4). Tappable via
 * [onOpenFormHistory] when there are checks to show; otherwise an honest
 * empty hint.
 */
@Composable
private fun FormHistorySummaryCard(
    summary: FormHistorySummary,
    onOpenFormHistory: (() -> Unit)?
) {
    if (summary.count <= 0) {
        EmptyState(
            title = "No form checks yet",
            body = "Run \u201cStart form check\u201d below and your scores, trend " +
                "and recurring faults will show up here.",
            icon = GymIcons.Videocam,
            telemetryLabel = "FORM HISTORY"
        )
        return
    }
    GymCard(onClick = onOpenFormHistory) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                SectionHeader(title = "Form history")
                Text(
                    text = if (summary.count == 1) {
                        "1 form check"
                    } else {
                        "${summary.count} form checks"
                    } + if (onOpenFormHistory != null) " • tap to view trend" else "",
                    style = GymMono.Small,
                    color = GymColors.OnSurfaceVariant
                )
            }
            if (onOpenFormHistory != null) {
                Icon(
                    imageVector = GymIcons.ChevronRight,
                    contentDescription = "Open form history",
                    tint = GymColors.OnSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            StatBlock(
                label = "Latest",
                value = formScoreText(summary.latestScore),
                unit = "/ 100",
                compact = true,
                modifier = Modifier.weight(1f)
            )
            StatBlock(
                label = "Best",
                value = formScoreText(summary.bestScore),
                unit = "/ 100",
                compact = true,
                modifier = Modifier.weight(1f)
            )
            StatBlock(
                label = "Trend",
                value = formTrendText(summary.trendDelta),
                unit = "pts",
                accentColor = formTrendColor(summary.trendDelta),
                compact = true,
                modifier = Modifier.weight(1f)
            )
        }
        val recurringFault = summary.recurringFault?.takeIf { it.isNotBlank() }
        if (recurringFault != null && summary.recurringFaultCount >= 2) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.Top
            ) {
                Icon(
                    imageVector = GymIcons.Warning,
                    contentDescription = null,
                    tint = GymColors.Warning,
                    modifier = Modifier
                        .size(16.dp)
                        .padding(top = 1.dp)
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    StatusChip(status = GymStatus.WARN, label = "Recurring fault")
                    Text(
                        text = "${prettyFormFault(recurringFault)} " +
                            "(${summary.recurringFaultCount} of ${summary.count} checks)",
                        style = MaterialTheme.typography.bodySmall,
                        color = GymColors.OnSurface
                    )
                }
            }
        }
    }
}

@Composable
private fun DetailInfoRow(label: String, value: String) {
    if (value.isBlank()) return
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top
    ) {
        TelemetryLabel(
            text = label,
            modifier = Modifier.padding(end = 16.dp, top = 2.dp)
        )
        Text(
            text = value,
            style = GymMono.Medium,
            color = GymColors.OnSurface,
            modifier = Modifier.weight(1f, fill = false)
        )
    }
}

private fun prettyLoggingType(raw: String): String = when (raw.trim().lowercase()) {
    "weight_reps" -> "Weight × reps"
    "reps" -> "Reps only"
    "time" -> "Time"
    "distance" -> "Distance"
    else -> prettyExerciseValue(raw)
}

private fun formatRest(totalSec: Int): String = when {
    totalSec < 60 -> "$totalSec sec"
    totalSec % 60 == 0 -> "${totalSec / 60} min"
    else -> "${totalSec / 60} min ${totalSec % 60} sec"
}

private fun formatKg(kg: Double): String =
    if (kg % 1.0 == 0.0) {
        String.format(Locale.US, "%.0f", kg)
    } else {
        String.format(Locale.US, "%.2f", kg).trimEnd('0').trimEnd('.')
    }
