package com.evertrail.gymcoach.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.evertrail.gymcoach.domain.ProgressMath
import com.evertrail.gymcoach.feature.progress.ProgressUiState
import com.evertrail.gymcoach.feature.progress.ProgressViewModel
import com.evertrail.gymcoach.ui.components.EmptyState
import com.evertrail.gymcoach.ui.components.GymCard
import com.evertrail.gymcoach.ui.components.GymIcons
import com.evertrail.gymcoach.ui.components.GymPillChip
import com.evertrail.gymcoach.ui.components.LineChart
import com.evertrail.gymcoach.ui.components.MuscleBarChart
import com.evertrail.gymcoach.ui.components.SectionHeader
import com.evertrail.gymcoach.ui.components.StatBlock
import com.evertrail.gymcoach.ui.components.TelemetryLabel
import com.evertrail.gymcoach.ui.components.scoreAccentColor
import com.evertrail.gymcoach.ui.theme.GymColors
import com.evertrail.gymcoach.ui.theme.GymMono
import com.evertrail.gymcoach.ui.theme.GymTokens
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

/**
 * Progress tab (Batch 5): consistency/streak, per-exercise strength trend,
 * weekly sets per muscle vs the 10–20 target, personal records, bodyweight
 * and form-score trends. All derivation lives in [ProgressViewModel] /
 * [ProgressMath]; this screen only renders [ProgressUiState]. Weights in kg.
 */
@Composable
fun ProgressScreen(
    viewModel: ProgressViewModel,
    modifier: Modifier = Modifier
) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(GymColors.Background)
            .statusBarsPadding(),
        contentPadding = PaddingValues(
            start = GymTokens.Spacing.ScreenPadding,
            end = GymTokens.Spacing.ScreenPadding,
            top = 20.dp,
            bottom = 24.dp
        ),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item(key = "header") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(GymColors.Primary),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = GymIcons.Bolt,
                        contentDescription = null,
                        tint = GymColors.OnPrimary,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    TelemetryLabel(text = "Strength · volume · form")
                    Text(
                        text = "Progress",
                        style = MaterialTheme.typography.headlineLarge,
                        color = GymColors.OnSurface
                    )
                    Text(
                        text = when {
                            state.isLoading -> "Loading your training…"
                            !state.hasFinishedWorkouts -> "Log a workout to see trends"
                            else -> "${state.finishedWorkoutCount} " +
                                "${plural(state.finishedWorkoutCount, "finished workout")} • " +
                                "${state.exercisesWithData.size} " +
                                plural(state.exercisesWithData.size, "exercise") + " tracked"
                        },
                        style = GymMono.Small,
                        color = GymColors.OnSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                val streakDays = state.streak?.currentStreakDays ?: 0
                if (streakDays > 0) {
                    Box(
                        modifier = Modifier
                            .clip(GymTokens.Shape.Pill)
                            .background(GymColors.PrimaryContainer)
                            .border(1.dp, GymColors.Primary, GymTokens.Shape.Pill)
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = "$streakDays-day streak",
                            style = GymMono.Small.copy(fontWeight = FontWeight.Bold),
                            color = GymColors.OnPrimaryContainer,
                            maxLines = 1
                        )
                    }
                }
            }
        }

        state.errorMessage?.let { message ->
            item(key = "error") {
                GymCard(
                    containerColor = GymColors.SurfaceContainerLow,
                    borderColor = GymColors.Outline,
                    contentPadding = PaddingValues(16.dp)
                ) {
                    TelemetryLabel(text = "Couldn't load progress")
                    Text(
                        text = message,
                        style = MaterialTheme.typography.bodySmall,
                        color = GymColors.OnSurface
                    )
                }
            }
        }

        if (state.isLoading && !state.hasAnyData) {
            item(key = "loading") {
                GymCard(contentPadding = PaddingValues(24.dp)) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        CircularProgressIndicator(color = GymColors.Primary)
                        Text(
                            text = "Loading progress…",
                            style = MaterialTheme.typography.bodyMedium,
                            color = GymColors.OnSurfaceVariant
                        )
                    }
                }
            }
        } else {
            if (!state.hasFinishedWorkouts) {
                item(key = "empty") {
                    EmptyState(
                        title = "No finished workouts yet",
                        body = "Log and finish a workout in Train, and your strength " +
                            "trends, weekly muscle volume, streaks and personal " +
                            "records will show up here.",
                        icon = GymIcons.Chart,
                        telemetryLabel = "NO DATA YET"
                    )
                }
            } else {
                item(key = "exercise") {
                    ExerciseProgressCard(
                        state = state,
                        onSelectExercise = viewModel::selectExercise,
                        onSelectMetric = viewModel::selectMetric
                    )
                }
                item(key = "weekly") { WeeklyMuscleCard(state) }
            }

            if (state.formScores.isNotEmpty()) {
                item(key = "form") { FormScoreCard(state) }
            }

            item(key = "bodyweight") { BodyweightCard(state) }

            if (state.hasFinishedWorkouts) {
                item(key = "streak") { StreakCard(state) }
                item(key = "prs-header") {
                    ProgressSectionHeader(title = "PR board")
                }
                if (state.prs.isEmpty()) {
                    item(key = "prs-empty") {
                        EmptyState(
                            title = "No PRs yet",
                            body = "Complete a working set with weight and reps " +
                                "to set your first records.",
                            icon = GymIcons.Bolt,
                            telemetryLabel = "PERSONAL RECORDS"
                        )
                    }
                } else {
                    items(state.prs, key = { "pr-${it.exerciseId}" }) { entry ->
                        PrCard(entry)
                    }
                }
            }
        }
    }
}

@Composable
private fun StreakCard(state: ProgressUiState) {
    val streak = state.streak
    GymCard(contentPadding = PaddingValues(16.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            SectionHeader(title = "Consistency", modifier = Modifier.weight(1f))
            Text(
                text = if ((streak?.currentStreakDays ?: 0) > 0) {
                    "${streak?.currentStreakDays}-day streak"
                } else {
                    "Train today to start a streak"
                },
                style = GymMono.Small.copy(fontWeight = FontWeight.Bold),
                color = GymColors.Primary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            ProgressStat(
                value = "${streak?.currentStreakDays ?: 0}",
                label = "Current streak · " + plural(streak?.currentStreakDays ?: 0, "day"),
                modifier = Modifier.weight(1f)
            )
            ProgressStat(
                value = "${streak?.longestStreakDays ?: 0}",
                label = "Longest streak · " + plural(streak?.longestStreakDays ?: 0, "day"),
                modifier = Modifier.weight(1f)
            )
        }
        HorizontalDivider(color = GymColors.OutlineVariant)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            ProgressStat(
                value = "${streak?.workoutsLast7Days ?: 0}",
                label = "Last 7 days · " + plural(streak?.workoutsLast7Days ?: 0, "workout"),
                modifier = Modifier.weight(1f)
            )
            ProgressStat(
                value = "${streak?.workoutsLast28Days ?: 0}",
                label = "Last 28 days · " + plural(streak?.workoutsLast28Days ?: 0, "workout") +
                    " (${streak?.activeDaysLast28 ?: 0} active " +
                    plural(streak?.activeDaysLast28 ?: 0, "day") + ")",
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun ExerciseProgressCard(
    state: ProgressUiState,
    onSelectExercise: (String) -> Unit,
    onSelectMetric: (ProgressMath.ExerciseMetric) -> Unit
) {
    GymCard(contentPadding = PaddingValues(16.dp)) {
        SectionHeader(title = "Strength trend")

        if (state.exercisesWithData.isEmpty()) {
            Text(
                text = "No completed sets yet. Finish a workout with completed sets " +
                    "and each exercise you train will chart here.",
                style = MaterialTheme.typography.bodySmall,
                color = GymColors.OnSurfaceVariant
            )
            return@GymCard
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            state.exercisesWithData.forEach { exercise ->
                GymPillChip(
                    label = exercise.name,
                    selected = exercise.id == state.selectedExerciseId,
                    onClick = { onSelectExercise(exercise.id) }
                )
            }
        }

        MetricSegmentedControl(
            selected = state.metric,
            onSelect = onSelectMetric
        )

        val latest = state.series.lastOrNull()
        if (latest != null) {
            val first = state.series.first()
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                StatBlock(
                    label = "${metricLabel(state.metric)} · " +
                        (state.selectedExercise?.name ?: ""),
                    value = formatProgressKg(latest.value),
                    unit = "kg",
                    accentColor = GymColors.Primary,
                    modifier = Modifier.weight(1f)
                )
                Column(
                    horizontalAlignment = Alignment.End,
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    TelemetryLabel(text = formatProgressDate(latest.timestamp))
                    if (state.series.size > 1) {
                        val delta = latest.value - first.value
                        Box(
                            modifier = Modifier
                                .clip(GymTokens.Shape.Pill)
                                .background(
                                    if (delta > 0.0) {
                                        GymColors.PrimaryContainer
                                    } else {
                                        GymColors.SurfaceContainerHigh
                                    }
                                )
                                .padding(horizontal = 10.dp, vertical = 4.dp)
                        ) {
                            Text(
                                text = "${formatSignedKg(delta)} kg since " +
                                    formatProgressDate(first.timestamp),
                                style = GymMono.XSmall.copy(fontWeight = FontWeight.Bold),
                                color = if (delta > 0.0) {
                                    GymColors.OnPrimaryContainer
                                } else {
                                    GymColors.OnSurfaceVariant
                                },
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }

        ChartFrame {
            LineChart(
                points = state.series,
                modifier = Modifier.fillMaxWidth().height(190.dp),
            emptyText = "No ${metricLabel(state.metric)} data for this exercise yet — " +
                "log a completed set with weight and reps.",
                valueLabel = { formatProgressKg(it) }
            )
        }
    }
}

/** Inset frame around a chart (Charts.kt itself is used as-is). */
@Composable
private fun ChartFrame(content: @Composable () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(GymTokens.Shape.Medium)
            .background(GymColors.SurfaceContainerLow)
            .border(1.dp, GymColors.OutlineVariant, GymTokens.Shape.Medium)
            .padding(horizontal = 8.dp, vertical = 6.dp)
    ) {
        content()
    }
}

@Composable
private fun MetricSegmentedControl(
    selected: ProgressMath.ExerciseMetric,
    onSelect: (ProgressMath.ExerciseMetric) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(GymColors.SurfaceContainerHigh)
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        ProgressMath.ExerciseMetric.entries.forEach { metric ->
            val isSelected = metric == selected
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(9.dp))
                    .background(if (isSelected) GymColors.Primary else GymColors.SurfaceContainerHigh)
                    .clickable { onSelect(metric) }
                    .heightIn(min = GymTokens.Size.MinTouchTarget)
                    .padding(vertical = 9.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = metricLabel(metric),
                    style = GymMono.Small.copy(fontWeight = FontWeight.Bold),
                    color = if (isSelected) GymColors.OnPrimary else GymColors.OnSurfaceVariant,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun WeeklyMuscleCard(state: ProgressUiState) {
    GymCard(contentPadding = PaddingValues(16.dp)) {
        SectionHeader(title = "Weekly sets vs target")
        Text(
            text = buildString {
                if (state.weekStartMillis > 0L) {
                    append("Week of ${formatProgressDate(state.weekStartMillis)} • ")
                }
                append("Target 10–20 sets per muscle")
            },
            style = GymMono.Small,
            color = GymColors.OnSurfaceVariant
        )
        MuscleBarChart(
            weeks = state.weeklyMuscles,
            modifier = Modifier.fillMaxWidth()
        )
        Text(
            text = "Aim for the shaded 10–20 set range for each muscle you train. " +
                "Below it may be too little stimulus; well above it needs the " +
                "recovery to match.",
            style = MaterialTheme.typography.bodySmall,
            color = GymColors.OnSurfaceVariant
        )
    }
}

@Composable
private fun PrCard(entry: ProgressMath.ExercisePrs) {
    val records = entry.records
    GymCard(contentPadding = PaddingValues(16.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = entry.exerciseName,
                style = MaterialTheme.typography.titleMedium,
                color = GymColors.OnSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            TelemetryLabel(text = "PR")
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            StatBlock(
                label = "Heaviest",
                value = records.heaviestKg?.let { formatProgressKg(it) } ?: "—",
                unit = if (records.heaviestKg != null) "kg" else null,
                compact = true,
                modifier = Modifier.weight(1f)
            )
            StatBlock(
                label = "Best e1RM",
                value = records.bestE1rmKg?.let { formatProgressKg(it) } ?: "—",
                unit = if (records.bestE1rmKg != null) "kg" else null,
                accentColor = GymColors.Primary,
                compact = true,
                modifier = Modifier.weight(1f)
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            PrStat(
                label = "Best set volume",
                value = records.bestVolumeSetKg?.let { "${formatProgressKg(it)} kg" } ?: "—",
                modifier = Modifier.weight(1f)
            )
            PrStat(
                label = "Most reps",
                value = records.mostRepsAtWeight?.let { (weightKg, reps) ->
                    "$reps × ${formatProgressKg(weightKg)} kg"
                } ?: "—",
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun BodyweightCard(state: ProgressUiState) {
    val latest = state.bodyweight.lastOrNull()
    if (latest == null) {
        EmptyState(
            title = "No bodyweight logged yet",
            body = "Log bodyweight in Profile / body metrics to see your trend here.",
            icon = GymIcons.Ruler,
            telemetryLabel = "BODYWEIGHT"
        )
        return
    }
    GymCard(contentPadding = PaddingValues(16.dp)) {
        SectionHeader(title = "Bodyweight")
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top
        ) {
            StatBlock(
                label = "Latest",
                value = formatProgressKg(latest.value),
                unit = "kg",
                modifier = Modifier.weight(1f)
            )
            Column(
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                TelemetryLabel(text = formatProgressDate(latest.timestamp))
                if (state.bodyweight.size > 1) {
                    val first = state.bodyweight.first()
                    Text(
                        text = "${formatSignedKg(latest.value - first.value)} kg since " +
                            formatProgressDate(first.timestamp),
                        style = GymMono.Small,
                        color = GymColors.OnSurfaceVariant,
                        maxLines = 1
                    )
                }
            }
        }
        ChartFrame {
            LineChart(
                points = state.bodyweight,
                modifier = Modifier.fillMaxWidth().height(170.dp),
                lineColor = GymColors.Primary,
                emptyText = "No bodyweight logged yet.",
                valueLabel = { formatProgressKg(it) }
            )
        }
    }
}

@Composable
private fun FormScoreCard(state: ProgressUiState) {
    GymCard(contentPadding = PaddingValues(16.dp)) {
        SectionHeader(title = "Form score")
        val latest = state.formScores.lastOrNull()
        if (latest != null) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                StatBlock(
                    label = "Latest · AI biomechanical score",
                    value = formatProgressKg(latest.value),
                    unit = "/ 100",
                    accentColor = scoreAccentColor(latest.value.toInt()),
                    modifier = Modifier.weight(1f)
                )
                Column(
                    horizontalAlignment = Alignment.End,
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    TelemetryLabel(text = formatProgressDate(latest.timestamp))
                    if (state.formScores.size > 1) {
                        val first = state.formScores.first()
                        val delta = latest.value - first.value
                        Text(
                            text = "${formatSignedKg(delta)} pts since " +
                                formatProgressDate(first.timestamp),
                            style = GymMono.Small.copy(fontWeight = FontWeight.Bold),
                            color = if (delta > 0.0) {
                                GymColors.Primary
                            } else {
                                GymColors.OnSurfaceVariant
                            },
                            maxLines = 1
                        )
                    }
                }
            }
        }
        ChartFrame {
            LineChart(
                points = state.formScores,
                modifier = Modifier.fillMaxWidth().height(170.dp),
                emptyText = "No form analyses yet.",
                valueLabel = { formatProgressKg(it) }
            )
        }
    }
}

/** Section header: delegates to the design-system [SectionHeader]. */
@Composable
private fun ProgressSectionHeader(title: String) {
    SectionHeader(
        title = title,
        modifier = Modifier.padding(top = 6.dp)
    )
}

@Composable
private fun ProgressStat(
    value: String,
    label: String,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        TelemetryLabel(text = label)
        Text(
            text = value,
            style = GymTokens.Type.StatNumberCompact,
            color = GymColors.OnSurface,
            maxLines = 1
        )
    }
}

@Composable
private fun PrStat(
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        TelemetryLabel(text = label)
        Text(
            text = value,
            style = GymMono.Medium.copy(fontWeight = FontWeight.Bold),
            color = GymColors.OnSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

private fun metricLabel(metric: ProgressMath.ExerciseMetric): String = when (metric) {
    ProgressMath.ExerciseMetric.E1RM -> "e1RM"
    ProgressMath.ExerciseMetric.TOP_SET -> "Top set"
    ProgressMath.ExerciseMetric.VOLUME -> "Volume"
}

/** 1240.0 -> "1,240"; 82.5 -> "82.5"; 80.0 -> "80". */
private fun formatProgressKg(value: Double): String = when {
    !value.isFinite() -> "—"
    abs(value) >= 1000.0 -> String.format(Locale.US, "%,.0f", value)
    value == value.toLong().toDouble() -> value.toLong().toString()
    else -> String.format(Locale.US, "%.1f", value)
}

private fun formatSignedKg(value: Double): String = when {
    value > 0.0 -> "+${formatProgressKg(value)}"
    value < 0.0 -> "−${formatProgressKg(abs(value))}"
    else -> "±0"
}

private fun formatProgressDate(epochMillis: Long): String =
    SimpleDateFormat("MMM d", Locale.US).format(Date(epochMillis))

private fun plural(count: Int, noun: String): String =
    if (count == 1) noun else noun + "s"
