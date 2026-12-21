package com.evertrail.gymcoach.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.evertrail.gymcoach.data.ExerciseEntity
import com.evertrail.gymcoach.domain.FormHistorySummary
import com.evertrail.gymcoach.feature.form.CameraSetupGuide
import com.evertrail.gymcoach.feature.form.CameraSetupGuides
import com.evertrail.gymcoach.ui.components.*
import com.evertrail.gymcoach.ui.theme.GymColors
import com.evertrail.gymcoach.ui.theme.GymMono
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
            .padding(horizontal = 16.dp)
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
                size = 44.dp
            )
            ExerciseFavoriteStar(
                exerciseName = exercise.name,
                isFavorite = exercise.isFavorite,
                onToggleFavorite = onToggleFavorite
            )
        }

        // Title block
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                text = exercise.name,
                style = MaterialTheme.typography.displayMedium,
                color = GymColors.OnSurface
            )
            val subtitle = listOf(
                prettyExerciseValue(exercise.primaryMuscle),
                prettyExerciseValue(exercise.equipment),
                if (exercise.isCustom) "Custom exercise" else ""
            ).filter { it.isNotBlank() }.joinToString(" • ")
            if (subtitle.isNotBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = GymColors.OnSurfaceVariant
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ExerciseFormTierBadge(formTier = exercise.formTier)
                if (exercise.difficulty.isNotBlank()) {
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(GymColors.SurfaceContainerHigh)
                            .padding(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = prettyExerciseValue(exercise.difficulty),
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = FontWeight.Bold
                            ),
                            color = GymColors.OnSurface,
                            maxLines = 1
                        )
                    }
                }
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
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = GymColors.OnSurface
            )
            Text(
                text = body,
                style = MaterialTheme.typography.bodySmall,
                color = GymColors.OnSurfaceVariant
            )
            if (presetKey != null && onStartFormCheck != null) {
                GymPrimaryButton(
                    text = "Check my form",
                    icon = GymIcons.Videocam,
                    onClick = { onStartFormCheck(presetKey) },
                    modifier = Modifier.fillMaxWidth()
                )
            }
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
            Text(
                text = "Details",
                style = MaterialTheme.typography.titleMedium,
                color = GymColors.OnSurface
            )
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

        // Coaching cues
        if (cues.isNotEmpty()) {
            GymCard {
                Text(
                    text = "Form cues",
                    style = MaterialTheme.typography.titleMedium,
                    color = GymColors.OnSurface
                )
                cues.forEach { cue ->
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
                            text = cue,
                            style = MaterialTheme.typography.bodyMedium,
                            color = GymColors.OnSurface,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }

        // Common mistakes
        if (mistakes.isNotEmpty()) {
            GymCard {
                Text(
                    text = "Common mistakes",
                    style = MaterialTheme.typography.titleMedium,
                    color = GymColors.OnSurface
                )
                mistakes.forEach { mistake ->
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

        // Alternatives
        if (alternatives.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Alternatives",
                    style = MaterialTheme.typography.titleMedium,
                    color = GymColors.OnSurface
                )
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
                                    ).filter { it.isNotBlank() }.joinToString(" • "),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = GymColors.OnSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                ExerciseFormTierBadge(formTier = alternative.formTier)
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
    }
}

/** Camera placement guidance for a Tier A preset (Batch 4). */
@Composable
private fun CameraSetupGuideCard(guide: CameraSetupGuide) {
    GymCard {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = GymIcons.Videocam,
                contentDescription = null,
                tint = GymColors.Primary,
                modifier = Modifier.size(20.dp)
            )
            Text(
                text = "Camera setup",
                style = MaterialTheme.typography.titleMedium,
                color = GymColors.OnSurface
            )
        }
        DetailInfoRow("Angle", guide.angle)
        DetailInfoRow("Distance", guide.distance)
        DetailInfoRow("Phone height", guide.height)
        Text(
            text = "Before you start",
            style = MaterialTheme.typography.labelLarge,
            color = GymColors.OnSurface
        )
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
            Text(
                text = "Setup mistakes to avoid",
                style = MaterialTheme.typography.labelLarge,
                color = GymColors.OnSurface
            )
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
        GymCard {
            Text(
                text = "Form history",
                style = MaterialTheme.typography.titleMedium,
                color = GymColors.OnSurface
            )
            Text(
                text = "No form checks yet. Run \"Check my form\" and your " +
                    "scores, trend and recurring faults will show up here.",
                style = MaterialTheme.typography.bodySmall,
                color = GymColors.OnSurfaceVariant
            )
        }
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
                Text(
                    text = "Form history",
                    style = MaterialTheme.typography.titleMedium,
                    color = GymColors.OnSurface
                )
                Text(
                    text = if (summary.count == 1) {
                        "1 form check"
                    } else {
                        "${summary.count} form checks"
                    } + if (onOpenFormHistory != null) " • tap to view trend" else "",
                    style = MaterialTheme.typography.bodySmall,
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
            FormSummaryStat(
                label = "Latest",
                value = formScoreText(summary.latestScore)
            )
            FormSummaryStat(
                label = "Best",
                value = formScoreText(summary.bestScore)
            )
            FormSummaryStat(
                label = "Trend",
                value = formTrendText(summary.trendDelta),
                valueColor = formTrendColor(summary.trendDelta)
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
                Text(
                    text = "Recurring fault: ${prettyFormFault(recurringFault)} " +
                        "(${summary.recurringFaultCount} of ${summary.count} checks)",
                    style = MaterialTheme.typography.bodySmall,
                    color = GymColors.OnSurface,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun FormSummaryStat(
    label: String,
    value: String,
    valueColor: androidx.compose.ui.graphics.Color = GymColors.OnSurface
) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = label.uppercase(),
            style = MaterialTheme.typography.labelSmall.copy(
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.8.sp
            ),
            color = GymColors.OnSurfaceVariant
        )
        Text(
            text = value,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            color = valueColor
        )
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
        Text(
            text = label.uppercase(),
            style = MaterialTheme.typography.labelSmall.copy(
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.8.sp
            ),
            color = GymColors.OnSurfaceVariant,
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
