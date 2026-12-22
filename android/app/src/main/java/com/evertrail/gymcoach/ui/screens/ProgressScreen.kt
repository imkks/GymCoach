package com.evertrail.gymcoach.ui.screens

import androidx.compose.foundation.background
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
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
import com.evertrail.gymcoach.ui.components.scoreAccentColor
import com.evertrail.gymcoach.ui.theme.GymColors
import com.evertrail.gymcoach.ui.theme.GymTokens
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

/**
 * Progress tab: one chart card (strength / form / bodyweight switcher),
 * weekly sets per muscle vs the 10–20 target, a grouped PR list, and a
 * single expandable consistency line for streak facts. All derivation
 * lives in [ProgressViewModel] / [ProgressMath]; this screen only renders
 * [ProgressUiState]. Weights in kg.
 */
@Composable
fun ProgressScreen(
    viewModel: ProgressViewModel,
    modifier: Modifier = Modifier
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var chartMode by rememberSaveable { mutableStateOf(ProgressChart.STRENGTH) }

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
            Text(
                text = "Progress",
                style = MaterialTheme.typography.headlineLarge,
                color = GymColors.OnSurface
            )
        }

        if (state.hasFinishedWorkouts) {
            item(key = "consistency") { ConsistencyLine(state) }
        }

        state.errorMessage?.let { message ->
            item(key = "error") {
                GymCard(
                    containerColor = GymColors.SurfaceContainerLow,
                    borderColor = GymColors.Error,
                    contentPadding = PaddingValues(16.dp)
                ) {
                    Text(
                        text = "Couldn't load progress",
                        style = MaterialTheme.typography.titleMedium,
                        color = GymColors.OnSurface
                    )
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
                Column(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp),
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
        } else {
            if (!state.hasFinishedWorkouts) {
                item(key = "empty") {
                    EmptyState(
                        title = "No finished workouts yet",
                        body = "Log and finish a workout in Train, and your strength " +
                            "trends, weekly muscle volume, streaks and personal " +
                            "records will show up here.",
                        icon = GymIcons.Chart
                    )
                }
            }

            // One chart card; the switcher picks which series it shows.
            // Bodyweight is always offered (quiet line when unlogged),
            // strength needs finished workouts, form needs analyses.
            val availableCharts = buildList {
                if (state.hasFinishedWorkouts) add(ProgressChart.STRENGTH)
                if (state.formScores.isNotEmpty()) add(ProgressChart.FORM)
                add(ProgressChart.BODYWEIGHT)
            }
            val effectiveChart = if (chartMode in availableCharts) {
                chartMode
            } else {
                availableCharts.first()
            }
            if (state.hasFinishedWorkouts || state.formScores.isNotEmpty() ||
                state.bodyweight.isNotEmpty()
            ) item(key = "chart") {
                GymCard(contentPadding = PaddingValues(16.dp)) {
                    ChartSwitcher(
                        available = availableCharts,
                        selected = effectiveChart,
                        onSelect = { chartMode = it }
                    )
                    when (effectiveChart) {
                        ProgressChart.STRENGTH -> ExerciseProgressContent(
                            state = state,
                            onSelectExercise = viewModel::selectExercise,
                            onSelectMetric = viewModel::selectMetric
                        )
                        ProgressChart.FORM -> FormScoreContent(state)
                        ProgressChart.BODYWEIGHT -> BodyweightContent(state)
                    }
                }
            }

            if (state.hasFinishedWorkouts) {
                item(key = "weekly") { WeeklyMuscleCard(state) }
                item(key = "prs-header") {
                    ProgressSectionHeader(title = "PR board")
                }
                if (state.prs.isEmpty()) {
                    item(key = "prs-empty") {
                        Text(
                            text = "No PRs yet — complete a working set with " +
                                "weight and reps to set your first records.",
                            style = MaterialTheme.typography.bodySmall,
                            color = GymColors.OnSurfaceVariant
                        )
                    }
                } else {
                    item(key = "prs") {
                        GymCard(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp)) {
                            state.prs.forEachIndexed { index, entry ->
                                if (index > 0) {
                                    HorizontalDivider(color = GymColors.OutlineVariant)
                                }
                                PrRow(entry)
                            }
                        }
                    }
                }
            }
        }
    }
}

private enum class ProgressChart(val label: String) {
    STRENGTH("Strength"), FORM("Form"), BODYWEIGHT("Bodyweight")
}

@Composable
private fun ChartSwitcher(
    available: List<ProgressChart>,
    selected: ProgressChart,
    onSelect: (ProgressChart) -> Unit
) {
    if (available.size < 2) return
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(GymColors.SurfaceContainerHigh)
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        available.forEach { chart ->
            val isSelected = chart == selected
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(9.dp))
                    .background(if (isSelected) GymColors.Primary else GymColors.SurfaceContainerHigh)
                    .clickable { onSelect(chart) }
                    .heightIn(min = GymTokens.Size.MinTouchTarget)
                    .padding(vertical = 9.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = chart.label,
                    style = MaterialTheme.typography.labelLarge,
                    color = if (isSelected) GymColors.OnPrimary else GymColors.OnSurfaceVariant,
                    maxLines = 1
                )
            }
        }
    }
}

/**
 * The one home for streak facts on this screen: a quiet line that expands
 * to longest streak and recent workout counts.
 */
@Composable
private fun ConsistencyLine(state: ProgressUiState) {
    val streak = state.streak
    val current = streak?.currentStreakDays ?: 0
    var expanded by rememberSaveable { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = GymTokens.Size.MinTouchTarget)
                .clickable { expanded = !expanded }
                .padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = if (current > 0) {
                    "$current-day streak"
                } else {
                    "Train today to start a streak"
                },
                style = MaterialTheme.typography.titleMedium,
                color = if (current > 0) GymColors.Primary else GymColors.OnSurface,
                modifier = Modifier.weight(1f)
            )
            Icon(
                imageVector = if (expanded) GymIcons.ChevronUp else GymIcons.ChevronDown,
                contentDescription = if (expanded) {
                    "Hide consistency details"
                } else {
                    "Show consistency details"
                },
                tint = GymColors.OnSurfaceVariant,
                modifier = Modifier.size(20.dp)
            )
        }
        if (expanded) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                ProgressStat(
                    value = "${streak?.longestStreakDays ?: 0}",
                    label = "Longest streak · " +
                        plural(streak?.longestStreakDays ?: 0, "day"),
                    modifier = Modifier.weight(1f)
                )
                ProgressStat(
                    value = "${streak?.workoutsLast7Days ?: 0}",
                    label = "Last 7 days · " +
                        plural(streak?.workoutsLast7Days ?: 0, "workout"),
                    modifier = Modifier.weight(1f)
                )
                ProgressStat(
                    value = "${streak?.workoutsLast28Days ?: 0}",
                    label = "Last 28 days · " +
                        plural(streak?.workoutsLast28Days ?: 0, "workout") +
                        " (${streak?.activeDaysLast28 ?: 0} active " +
                        plural(streak?.activeDaysLast28 ?: 0, "day") + ")",
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun ExerciseProgressContent(
    state: ProgressUiState,
    onSelectExercise: (String) -> Unit,
    onSelectMetric: (ProgressMath.ExerciseMetric) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (state.exercisesWithData.isEmpty()) {
            Text(
                text = "No completed sets yet. Finish a workout with completed sets " +
                    "and each exercise you train will chart here.",
                style = MaterialTheme.typography.bodySmall,
                color = GymColors.OnSurfaceVariant
            )
            return@Column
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
                    label = metricLabel(state.metric),
                    value = formatProgressKg(latest.value),
                    unit = "kg",
                    accentColor = GymColors.Primary,
                    modifier = Modifier.weight(1f)
                )
                Column(
                    horizontalAlignment = Alignment.End,
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = formatProgressDate(latest.timestamp),
                        style = MaterialTheme.typography.bodySmall,
                        color = GymColors.OnSurfaceVariant
                    )
                    if (state.series.size > 1) {
                        val delta = latest.value - first.value
                        Text(
                            text = "${formatSignedKg(delta)} kg since " +
                                formatProgressDate(first.timestamp),
                            style = MaterialTheme.typography.bodySmall.copy(
                                fontWeight = FontWeight.Bold
                            ),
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
                points = state.series,
                modifier = Modifier.fillMaxWidth().height(190.dp),
            emptyText = "No ${metricLabel(state.metric)} data for this exercise yet — " +
                "log a completed set with weight and reps.",
                valueLabel = { formatProgressKg(it) }
            )
        }
    }
}

/** Charts sit directly on the card — whitespace, not an inset frame. */
@Composable
private fun ChartFrame(content: @Composable () -> Unit) {
    Box(modifier = Modifier.fillMaxWidth()) { content() }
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
                    style = MaterialTheme.typography.labelLarge,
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
        SectionHeader(title = "Weekly sets")
        Text(
            text = buildString {
                if (state.weekStartMillis > 0L) {
                    append("Week of ${formatProgressDate(state.weekStartMillis)} • ")
                }
                append("Target 10–20 sets per muscle")
            },
            style = MaterialTheme.typography.bodySmall,
            color = GymColors.OnSurfaceVariant
        )
        MuscleBarChart(
            weeks = state.weeklyMuscles,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
private fun PrRow(entry: ProgressMath.ExercisePrs) {
    val records = entry.records
    var expanded by rememberSaveable(entry.exerciseId) { mutableStateOf(false) }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { expanded = !expanded }
            .padding(vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = entry.exerciseName,
                    style = MaterialTheme.typography.titleMedium,
                    color = GymColors.OnSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "Heaviest " +
                        (records.heaviestKg?.let { "${formatProgressKg(it)} kg" } ?: "—") +
                        " · Best e1RM " +
                        (records.bestE1rmKg?.let { "${formatProgressKg(it)} kg" } ?: "—"),
                    style = MaterialTheme.typography.bodySmall,
                    color = GymColors.OnSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Icon(
                imageVector = if (expanded) GymIcons.ChevronUp else GymIcons.ChevronDown,
                contentDescription = if (expanded) {
                    "Hide more records for ${entry.exerciseName}"
                } else {
                    "Show more records for ${entry.exerciseName}"
                },
                tint = GymColors.OnSurfaceVariant,
                modifier = Modifier.size(20.dp)
            )
        }
        if (expanded) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                PrStat(
                    label = "Best set volume",
                    value = records.bestVolumeSetKg?.let {
                        "${formatProgressKg(it)} kg"
                    } ?: "—",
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
}

@Composable
private fun BodyweightContent(state: ProgressUiState) {
    val latest = state.bodyweight.lastOrNull()
    if (latest == null) {
        Text(
            text = "No bodyweight logged yet — log it in Profile / body " +
                "metrics to see your trend here.",
            style = MaterialTheme.typography.bodySmall,
            color = GymColors.OnSurfaceVariant
        )
        return
    }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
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
                Text(
                    text = formatProgressDate(latest.timestamp),
                    style = MaterialTheme.typography.bodySmall,
                    color = GymColors.OnSurfaceVariant
                )
                if (state.bodyweight.size > 1) {
                    val first = state.bodyweight.first()
                    Text(
                        text = "${formatSignedKg(latest.value - first.value)} kg since " +
                            formatProgressDate(first.timestamp),
                        style = MaterialTheme.typography.bodySmall,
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
private fun FormScoreContent(state: ProgressUiState) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        val latest = state.formScores.lastOrNull()
        if (latest != null) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                StatBlock(
                    label = "Latest score",
                    value = formatProgressKg(latest.value),
                    unit = "/ 100",
                    accentColor = scoreAccentColor(latest.value.toInt()),
                    modifier = Modifier.weight(1f)
                )
                Column(
                    horizontalAlignment = Alignment.End,
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = formatProgressDate(latest.timestamp),
                        style = MaterialTheme.typography.bodySmall,
                        color = GymColors.OnSurfaceVariant
                    )
                    if (state.formScores.size > 1) {
                        val first = state.formScores.first()
                        val delta = latest.value - first.value
                        Text(
                            text = "${formatSignedKg(delta)} pts since " +
                                formatProgressDate(first.timestamp),
                            style = MaterialTheme.typography.bodySmall.copy(
                                fontWeight = FontWeight.Bold
                            ),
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
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = GymColors.OnSurfaceVariant
        )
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
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = GymColors.OnSurfaceVariant
        )
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium,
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
