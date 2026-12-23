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
import com.evertrail.gymcoach.data.UnitSystem
import com.evertrail.gymcoach.domain.LoggingMath
import com.evertrail.gymcoach.domain.ProgressMath
import com.evertrail.gymcoach.feature.progress.ProgressMetric
import com.evertrail.gymcoach.feature.progress.ProgressUiState
import com.evertrail.gymcoach.feature.progress.ProgressViewModel
import com.evertrail.gymcoach.ui.components.EmptyState
import com.evertrail.gymcoach.ui.components.GymCard
import com.evertrail.gymcoach.ui.components.GymIcons
import com.evertrail.gymcoach.ui.components.BarPoint
import com.evertrail.gymcoach.ui.components.GymPillChip
import com.evertrail.gymcoach.ui.components.LineChart
import com.evertrail.gymcoach.ui.components.MuscleBarChart
import com.evertrail.gymcoach.ui.components.SectionHeader
import com.evertrail.gymcoach.ui.components.WeeklyBarChart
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
 * [ProgressUiState]. Series values are kg; display follows the units
 * setting (kg / lb).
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
                item(key = "weekly-training") { WeeklyTrainingCard(state) }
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
                                PrRow(entry, state.units)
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
            val perWeek = (streak?.workoutsLast28Days ?: 0) / 4.0
            Text(
                text = "≈ ${formatProgressKg(perWeek)} workouts/week " +
                    "over the last 28 days",
                style = MaterialTheme.typography.bodySmall,
                color = GymColors.OnSurfaceVariant
            )
        }
    }
}

@Composable
private fun ExerciseProgressContent(
    state: ProgressUiState,
    onSelectExercise: (String) -> Unit,
    onSelectMetric: (ProgressMetric) -> Unit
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
                    value = formatMetricValue(latest.value, state.metric, state.units),
                    unit = metricUnit(state.metric, state.units),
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
                            text = "${formatSignedMetric(delta, state.metric, state.units)} " +
                                "${metricUnit(state.metric, state.units)} since " +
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
                points = displaySeries(state),
                modifier = Modifier.fillMaxWidth().height(190.dp),
                emptyText = "No ${metricLabel(state.metric)} data for this " +
                    "exercise yet — log a completed set" +
                    if (state.metric == ProgressMetric.BEST_REPS) {
                        " with reps."
                    } else {
                        " with weight and reps."
                    },
                valueLabel = {
                    formatProgressKg(it) + " " +
                        metricUnit(state.metric, state.units)
                },
                zeroBaseline = state.metric == ProgressMetric.VOLUME ||
                    state.metric == ProgressMetric.BEST_REPS
            )
        }
        if (state.series.isNotEmpty()) {
            Text(
                text = buildString {
                    append(
                        if (state.series.size == 1) "1 session"
                        else "${state.series.size} sessions"
                    )
                    append(" · working sets only, warmups excluded")
                    if (state.metric == ProgressMetric.E1RM) {
                        append(
                            " · Epley estimate, reps capped at " +
                                LoggingMath.E1RM_MAX_REPS
                        )
                    }
                    if (state.metric == ProgressMetric.VOLUME) {
                        append(" · per session")
                    }
                },
                style = MaterialTheme.typography.bodySmall,
                color = GymColors.OnSurfaceVariant
            )
        }
    }
}

/** Series converted to display units (reps pass through unchanged). */
private fun displaySeries(
    state: ProgressUiState
): List<ProgressMath.SeriesPoint> =
    if (state.metric == ProgressMetric.BEST_REPS ||
        state.units == UnitSystem.KG
    ) {
        state.series
    } else {
        state.series.map {
            it.copy(value = displayWeight(it.value, state.units))
        }
    }

/** Charts sit directly on the card — whitespace, not an inset frame. */
@Composable
private fun ChartFrame(content: @Composable () -> Unit) {
    Box(modifier = Modifier.fillMaxWidth()) { content() }
}

@Composable
private fun MetricSegmentedControl(
    selected: ProgressMetric,
    onSelect: (ProgressMetric) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(GymColors.SurfaceContainerHigh)
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        ProgressMetric.entries.forEach { metric ->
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
        SectionHeader(title = "Weekly sets")
        Text(
            text = buildString {
                if (state.weekStartMillis > 0L) {
                    append("Week of ${formatProgressDate(state.weekStartMillis)} • ")
                }
                append(
                    "Hard sets by primary muscle (warmups don't count). " +
                        "Guideline 10–20 per muscle; muscles trained in " +
                        "the last 4 weeks with none this week show 0."
                )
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

private enum class WeeklyMeasure(val label: String) {
    TONNAGE("Tonnage"), SETS("Sets"), WORKOUTS("Workouts")
}

/**
 * Last 8 weeks of training totals. Zero weeks are real bars; the
 * current (partial) week is highlighted and labelled as in progress so
 * it is never compared like-for-like with full weeks.
 */
@Composable
private fun WeeklyTrainingCard(state: ProgressUiState) {
    var measure by rememberSaveable { mutableStateOf(WeeklyMeasure.TONNAGE) }
    val buckets = state.weeklyTraining
    if (buckets.isEmpty()) return
    // Bodyweight-only training has no tonnage; default to sets then.
    val effective = if (measure == WeeklyMeasure.TONNAGE &&
        buckets.all { it.tonnageKg <= 0.0 }
    ) {
        WeeklyMeasure.SETS
    } else {
        measure
    }
    GymCard(contentPadding = PaddingValues(16.dp)) {
        SectionHeader(title = "Weekly training")
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            WeeklyMeasure.entries.forEach { option ->
                GymPillChip(
                    label = option.label,
                    selected = option == effective,
                    onClick = { measure = option }
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        WeeklyBarChart(
            bars = buckets.map { bucket ->
                BarPoint(
                    label = formatWeekLabel(bucket.weekStartMillis),
                    value = when (effective) {
                        WeeklyMeasure.TONNAGE ->
                            displayWeight(bucket.tonnageKg, state.units)
                        WeeklyMeasure.SETS -> bucket.hardSets.toDouble()
                        WeeklyMeasure.WORKOUTS -> bucket.workouts.toDouble()
                    },
                    highlighted = bucket.isCurrentWeek
                )
            },
            valueLabel = { formatCompact(it) }
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = buildString {
                append(
                    when (effective) {
                        WeeklyMeasure.TONNAGE ->
                            "Tonnage per week (${unitLabel(state.units)}), " +
                                "working sets only"
                        WeeklyMeasure.SETS -> "Hard sets per week, warmups excluded"
                        WeeklyMeasure.WORKOUTS -> "Finished workouts per week"
                    }
                )
                append(" · weeks start Monday · highlighted week is still in progress")
            },
            style = MaterialTheme.typography.bodySmall,
            color = GymColors.OnSurfaceVariant
        )
    }
}

@Composable
private fun PrRow(entry: ProgressMath.ExercisePrs, units: UnitSystem) {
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
                    text = if (records.heaviestKg != null) {
                        "Heaviest " +
                            formatWeight(records.heaviestKg ?: 0.0, units) +
                            " · Best e1RM " +
                            (records.bestE1rmKg?.let {
                                formatWeight(it, units)
                            } ?: "—")
                    } else {
                        "Best reps ${records.bestReps ?: "—"}" +
                            (records.bestRepsWeightKg?.let {
                                " × ${formatWeight(it, units)}"
                            } ?: " (bodyweight)")
                    },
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
                        formatWeight(it, units)
                    } ?: "—",
                    modifier = Modifier.weight(1f)
                )
                PrStat(
                    label = "Most reps",
                    value = records.mostRepsAtWeight?.let { (weightKg, reps) ->
                        "$reps × ${formatWeight(weightKg, units)}"
                    } ?: records.bestReps?.let { "$it reps" } ?: "—",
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
                value = formatProgressKg(displayWeight(latest.value, state.units)),
                unit = unitLabel(state.units),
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
                        text = "${formatSignedKg(displayWeight(latest.value - first.value, state.units))} " +
                            "${unitLabel(state.units)} since " +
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
                points = state.bodyweight.map {
                    it.copy(value = displayWeight(it.value, state.units))
                },
                modifier = Modifier.fillMaxWidth().height(170.dp),
                lineColor = GymColors.Primary,
                emptyText = "No bodyweight logged yet.",
                valueLabel = {
                    formatProgressKg(it) + " " + unitLabel(state.units)
                }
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
                valueLabel = { formatProgressKg(it) + " / 100" }
            )
        }
        if (state.formScores.isNotEmpty()) {
            Text(
                text = if (state.formScores.size == 1) {
                    "1 form analysis · score out of 100"
                } else {
                    "${state.formScores.size} form analyses · score out of 100"
                },
                style = MaterialTheme.typography.bodySmall,
                color = GymColors.OnSurfaceVariant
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

private fun metricLabel(metric: ProgressMetric): String = when (metric) {
    ProgressMetric.E1RM -> "e1RM"
    ProgressMetric.TOP_SET -> "Top set"
    ProgressMetric.VOLUME -> "Volume"
    ProgressMetric.BEST_REPS -> "Best reps"
}

private fun metricUnit(metric: ProgressMetric, units: UnitSystem): String =
    if (metric == ProgressMetric.BEST_REPS) "reps" else unitLabel(units)

private fun unitLabel(units: UnitSystem): String =
    if (units == UnitSystem.LB) "lb" else "kg"

/** kg -> display units. Storage and series values stay kg. */
private fun displayWeight(kg: Double, units: UnitSystem): Double =
    if (units == UnitSystem.LB) kg / 0.45359237 else kg

private fun formatWeight(kg: Double, units: UnitSystem): String =
    "${formatExactWeight(displayWeight(kg, units))} ${unitLabel(units)}"

/** Exact lifted weight: 101.25 stays "101.25", not rounded to 101.3. */
private fun formatExactWeight(value: Double): String = when {
    !value.isFinite() -> "—"
    abs(value) >= 1000.0 -> String.format(Locale.US, "%,.0f", value)
    value == value.toLong().toDouble() -> value.toLong().toString()
    else -> String.format(Locale.US, "%.2f", value).trimEnd('0').trimEnd('.')
}

private fun formatMetricValue(
    valueKgOrReps: Double,
    metric: ProgressMetric,
    units: UnitSystem
): String = formatProgressKg(
    if (metric == ProgressMetric.BEST_REPS) {
        valueKgOrReps
    } else {
        displayWeight(valueKgOrReps, units)
    }
)

private fun formatSignedMetric(
    deltaKgOrReps: Double,
    metric: ProgressMetric,
    units: UnitSystem
): String = formatSignedKg(
    if (metric == ProgressMetric.BEST_REPS) {
        deltaKgOrReps
    } else {
        displayWeight(deltaKgOrReps, units)
    }
)

/** 12400.0 -> "12.4k"; 850.0 -> "850". For weekly bar labels. */
private fun formatCompact(value: Double): String = when {
    !value.isFinite() -> "—"
    abs(value) >= 10_000.0 -> String.format(Locale.US, "%.1fk", value / 1000.0)
    else -> formatProgressKg(value)
}

private fun formatWeekLabel(epochMillis: Long): String =
    SimpleDateFormat("MMM d", Locale.US).format(Date(epochMillis))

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
    SimpleDateFormat("MMM d, yyyy", Locale.US).format(Date(epochMillis))

private fun plural(count: Int, noun: String): String =
    if (count == 1) noun else noun + "s"
