package com.evertrail.gymcoach.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.evertrail.gymcoach.domain.ProgressMath
import com.evertrail.gymcoach.feature.progress.ProgressUiState
import com.evertrail.gymcoach.feature.progress.ProgressViewModel
import com.evertrail.gymcoach.ui.components.GymCard
import com.evertrail.gymcoach.ui.components.GymIcons
import com.evertrail.gymcoach.ui.components.GymPillChip
import com.evertrail.gymcoach.ui.components.LineChart
import com.evertrail.gymcoach.ui.components.MuscleBarChart
import com.evertrail.gymcoach.ui.theme.GymColors
import com.evertrail.gymcoach.ui.theme.GymMono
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
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 20.dp, bottom = 24.dp),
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
                Column(modifier = Modifier.weight(1f)) {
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
            }
        }

        state.errorMessage?.let { message ->
            item(key = "error") {
                GymCard(
                    containerColor = GymColors.ErrorContainer,
                    borderColor = GymColors.Error,
                    contentPadding = PaddingValues(16.dp)
                ) {
                    Text(
                        text = message,
                        style = MaterialTheme.typography.bodySmall,
                        color = GymColors.OnErrorContainer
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
                    GymCard(contentPadding = PaddingValues(20.dp)) {
                        Text(
                            text = "No finished workouts yet",
                            style = MaterialTheme.typography.titleMedium,
                            color = GymColors.OnSurface
                        )
                        Text(
                            text = "Log and finish a workout in Train, and your strength " +
                                "trends, weekly muscle volume, streaks and personal " +
                                "records will show up here.",
                            style = MaterialTheme.typography.bodySmall,
                            color = GymColors.OnSurfaceVariant
                        )
                    }
                }
            } else {
                item(key = "streak") { StreakCard(state) }
                item(key = "exercise") {
                    ExerciseProgressCard(
                        state = state,
                        onSelectExercise = viewModel::selectExercise,
                        onSelectMetric = viewModel::selectMetric
                    )
                }
                item(key = "weekly") { WeeklyMuscleCard(state) }

                item(key = "prs-header") {
                    ProgressSectionHeader(title = "Personal records")
                }
                if (state.prs.isEmpty()) {
                    item(key = "prs-empty") {
                        GymCard(contentPadding = PaddingValues(20.dp)) {
                            Text(
                                text = "No PRs yet — complete a working set with weight " +
                                    "and reps to set your first records.",
                                style = MaterialTheme.typography.bodySmall,
                                color = GymColors.OnSurfaceVariant
                            )
                        }
                    }
                } else {
                    items(state.prs, key = { "pr-${it.exerciseId}" }) { entry ->
                        PrCard(entry)
                    }
                }
            }

            item(key = "bodyweight") { BodyweightCard(state) }

            if (state.formScores.isNotEmpty()) {
                item(key = "form") { FormScoreCard(state) }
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
            Text(
                text = "Consistency",
                style = MaterialTheme.typography.titleMedium,
                color = GymColors.OnSurface
            )
            Text(
                text = if ((streak?.currentStreakDays ?: 0) > 0) {
                    "${streak?.currentStreakDays}-day streak"
                } else {
                    "Train today to start a streak"
                },
                style = GymMono.Small,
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
                label = plural(streak?.currentStreakDays ?: 0, "day") + " current streak",
                modifier = Modifier.weight(1f)
            )
            ProgressStat(
                value = "${streak?.longestStreakDays ?: 0}",
                label = plural(streak?.longestStreakDays ?: 0, "day") + " longest streak",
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
                label = plural(streak?.workoutsLast7Days ?: 0, "workout") + " in last 7 days",
                modifier = Modifier.weight(1f)
            )
            ProgressStat(
                value = "${streak?.workoutsLast28Days ?: 0}",
                label = plural(streak?.workoutsLast28Days ?: 0, "workout") +
                    " in last 28 days (${streak?.activeDaysLast28 ?: 0} active " +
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
        Text(
            text = "Exercise progress",
            style = MaterialTheme.typography.titleMedium,
            color = GymColors.OnSurface
        )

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
                    onClick = { onSelectExercise(exercise.id) },
                    modifier = Modifier.heightIn(min = 40.dp)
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
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "${metricLabel(state.metric)} • " +
                            (state.selectedExercise?.name ?: ""),
                        style = MaterialTheme.typography.bodySmall,
                        color = GymColors.OnSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${formatProgressKg(latest.value)} kg",
                        style = MaterialTheme.typography.headlineMedium,
                        color = GymColors.OnSurface
                    )
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = formatProgressDate(latest.timestamp),
                        style = GymMono.Small,
                        color = GymColors.OnSurfaceVariant
                    )
                    if (state.series.size > 1) {
                        val delta = latest.value - first.value
                        Text(
                            text = "${formatSignedKg(delta)} kg since " +
                                formatProgressDate(first.timestamp),
                            style = GymMono.Small,
                            color = when {
                                delta > 0.0 -> GymColors.Success
                                delta < 0.0 -> GymColors.Error
                                else -> GymColors.OnSurfaceVariant
                            }
                        )
                    }
                }
            }
        }

        LineChart(
            points = state.series,
            modifier = Modifier.fillMaxWidth().height(190.dp),
            emptyText = "No ${metricLabel(state.metric)} data for this exercise yet — " +
                "log a completed set with weight and reps.",
            valueLabel = { formatProgressKg(it) }
        )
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
                    .padding(vertical = 9.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = metricLabel(metric),
                    style = MaterialTheme.typography.labelMedium,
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
        Text(
            text = "Weekly sets by muscle",
            style = MaterialTheme.typography.titleMedium,
            color = GymColors.OnSurface
        )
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
    GymCard(contentPadding = PaddingValues(14.dp)) {
        Text(
            text = entry.exerciseName,
            style = MaterialTheme.typography.titleMedium,
            color = GymColors.OnSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            PrStat(
                label = "Heaviest",
                value = records.heaviestKg?.let { "${formatProgressKg(it)} kg" } ?: "—",
                modifier = Modifier.weight(1f)
            )
            PrStat(
                label = "Best e1RM",
                value = records.bestE1rmKg?.let { "${formatProgressKg(it)} kg" } ?: "—",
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
    GymCard(contentPadding = PaddingValues(16.dp)) {
        Text(
            text = "Bodyweight",
            style = MaterialTheme.typography.titleMedium,
            color = GymColors.OnSurface
        )
        val latest = state.bodyweight.lastOrNull()
        if (latest == null) {
            Text(
                text = "No bodyweight logged yet. Log bodyweight in Profile / " +
                    "body metrics to see your trend here.",
                style = MaterialTheme.typography.bodySmall,
                color = GymColors.OnSurfaceVariant
            )
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "${formatProgressKg(latest.value)} kg",
                    style = MaterialTheme.typography.headlineMedium,
                    color = GymColors.OnSurface
                )
                Text(
                    text = formatProgressDate(latest.timestamp),
                    style = GymMono.Small,
                    color = GymColors.OnSurfaceVariant
                )
            }
            LineChart(
                points = state.bodyweight,
                modifier = Modifier.fillMaxWidth().height(170.dp),
                lineColor = GymColors.Secondary,
                emptyText = "No bodyweight logged yet.",
                valueLabel = { formatProgressKg(it) }
            )
        }
    }
}

@Composable
private fun FormScoreCard(state: ProgressUiState) {
    GymCard(contentPadding = PaddingValues(16.dp)) {
        Text(
            text = "Form score",
            style = MaterialTheme.typography.titleMedium,
            color = GymColors.OnSurface
        )
        val latest = state.formScores.lastOrNull()
        if (latest != null) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "${formatProgressKg(latest.value)} / 100",
                    style = MaterialTheme.typography.headlineMedium,
                    color = GymColors.OnSurface
                )
                Text(
                    text = formatProgressDate(latest.timestamp),
                    style = GymMono.Small,
                    color = GymColors.OnSurfaceVariant
                )
            }
        }
        LineChart(
            points = state.formScores,
            modifier = Modifier.fillMaxWidth().height(170.dp),
            emptyText = "No form analyses yet.",
            valueLabel = { formatProgressKg(it) }
        )
    }
}

@Composable
private fun ProgressSectionHeader(title: String) {
    Text(
        text = title.uppercase(),
        style = MaterialTheme.typography.labelSmall.copy(
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.8.sp
        ),
        color = GymColors.OnSurfaceVariant,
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
        Text(
            text = value,
            style = MaterialTheme.typography.headlineMedium,
            color = GymColors.OnSurface,
            maxLines = 1
        )
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = GymColors.OnSurfaceVariant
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
        Text(
            text = label.uppercase(),
            style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 0.6.sp),
            color = GymColors.OnSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = value,
            style = GymMono.Medium,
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
