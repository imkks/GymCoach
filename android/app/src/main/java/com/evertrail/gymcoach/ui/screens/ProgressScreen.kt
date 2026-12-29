package com.evertrail.gymcoach.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.evertrail.gymcoach.data.UnitSystem
import com.evertrail.gymcoach.domain.LoggingMath
import com.evertrail.gymcoach.domain.ProgressMath
import com.evertrail.gymcoach.feature.progress.ProgressMetric
import com.evertrail.gymcoach.feature.progress.ProgressUiState
import com.evertrail.gymcoach.feature.progress.ProgressViewModel
import com.evertrail.gymcoach.ui.components.BarPoint
import com.evertrail.gymcoach.ui.components.EmptyState
import com.evertrail.gymcoach.ui.components.GymGroupedCard
import com.evertrail.gymcoach.ui.components.GymIconChip
import com.evertrail.gymcoach.ui.components.GymIcons
import com.evertrail.gymcoach.ui.components.GymMenuAction
import com.evertrail.gymcoach.ui.components.GymOverflowButton
import com.evertrail.gymcoach.ui.components.MuscleBarChart
import com.evertrail.gymcoach.ui.components.SectionHeader
import com.evertrail.gymcoach.ui.components.WeeklyBarChart
import com.evertrail.gymcoach.ui.components.rememberReducedMotion
import com.evertrail.gymcoach.ui.theme.GymColors
import com.evertrail.gymcoach.ui.theme.GymMotion
import com.evertrail.gymcoach.ui.theme.GymTokens
import com.evertrail.gymcoach.ui.theme.tabular
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max

/**
 * Progress tab (rich Stitch language): fixed header (profile +
 * overflow), sticky exercise selector + range in a grouped card under
 * it, then scrolling content — hero chart card (one key figure,
 * delta, draw-in line over a flat low-alpha volt tint, volt latest
 * point), individual stat cards with icon chips, weekly training
 * totals, and grouped weekly / personal-record cards. All derivation
 * lives in [ProgressViewModel] / [ProgressMath]; the range filter is
 * a local view filter over the real series. Series values are kg;
 * display follows the units setting (kg / lb), and best-reps charts
 * count bodyweight sets too.
 */
@Composable
fun ProgressScreen(
    viewModel: ProgressViewModel,
    modifier: Modifier = Modifier,
    onOpenProfile: () -> Unit = {}
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var chartMode by rememberSaveable { mutableStateOf(ProgressChart.STRENGTH) }
    var rangeChoice by rememberSaveable { mutableStateOf<ProgressRange?>(null) }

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
    val hasChart = state.hasFinishedWorkouts || state.formScores.isNotEmpty() ||
        state.bodyweight.isNotEmpty()

    // Default to 3M like the final design, but fall back to All when
    // nothing was logged in that window so the chart is never empty
    // by default. An explicit user choice always wins.
    val range = rangeChoice ?: if (
        state.series.any { it.timestamp >= rangeCutoff(ProgressRange.THREE_MONTHS) } ||
        state.formScores.any { it.timestamp >= rangeCutoff(ProgressRange.THREE_MONTHS) } ||
        state.bodyweight.any { it.timestamp >= rangeCutoff(ProgressRange.THREE_MONTHS) }
    ) {
        ProgressRange.THREE_MONTHS
    } else {
        ProgressRange.ALL
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(GymColors.Background)
            .statusBarsPadding()
    ) {
        ProgressHeader(
            availableCharts = availableCharts,
            selectedChart = effectiveChart,
            onSelectChart = { chartMode = it },
            metric = state.metric,
            showMetricActions = effectiveChart == ProgressChart.STRENGTH &&
                state.exercisesWithData.isNotEmpty(),
            onSelectMetric = viewModel::selectMetric,
            onOpenProfile = onOpenProfile
        )

        if (hasChart && !state.isLoading) {
            // Sticky under the header: selector + range in one
            // grouped card stay put while figures scroll beneath.
            GymGroupedCard(
                modifier = Modifier.padding(
                    horizontal = GymTokens.Spacing.ScreenPadding
                )
            ) {
                if (effectiveChart == ProgressChart.STRENGTH &&
                    state.exercisesWithData.isNotEmpty()
                ) {
                    ExerciseSelector(
                        state = state,
                        onSelectExercise = viewModel::selectExercise
                    )
                    HorizontalDivider(thickness = 1.dp, color = GymColors.Hairline)
                }
                Box(modifier = Modifier.padding(12.dp)) {
                    QuietSegmentedControl(
                        options = ProgressRange.entries.map { it.label },
                        selectedIndex = ProgressRange.entries.indexOf(range),
                        onSelect = { rangeChoice = ProgressRange.entries[it] },
                        contentDescription = "Time range"
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
        }

        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentPadding = PaddingValues(
                start = GymTokens.Spacing.ScreenPadding,
                end = GymTokens.Spacing.ScreenPadding,
                top = 8.dp,
                bottom = 24.dp
            ),
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            state.errorMessage?.let { message ->
                item(key = "error") {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = "Couldn't load progress",
                            style = MaterialTheme.typography.titleMedium,
                            color = GymColors.OnSurface
                        )
                        Text(
                            text = message,
                            style = MaterialTheme.typography.bodyMedium,
                            color = GymColors.OnSurfaceVariant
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
                        CircularProgressIndicator(color = GymColors.OnSurfaceVariant)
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

                if (hasChart) {
                    item(key = "chart") {
                        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                            if (availableCharts.size > 1) {
                                QuietSegmentedControl(
                                    options = availableCharts.map { it.label },
                                    selectedIndex = availableCharts.indexOf(effectiveChart),
                                    onSelect = { chartMode = availableCharts[it] },
                                    contentDescription = "Chart"
                                )
                            }
                            when (effectiveChart) {
                                ProgressChart.STRENGTH -> ExerciseProgressContent(
                                    state = state,
                                    range = range,
                                    onSelectMetric = viewModel::selectMetric
                                )
                                ProgressChart.FORM -> FormScoreContent(state, range)
                                ProgressChart.BODYWEIGHT -> BodyweightContent(state, range)
                            }
                        }
                    }
                }

                if (state.hasFinishedWorkouts) {
                    item(key = "stats") { ProgressStatCards(state) }
                    item(key = "weekly-training") { WeeklyTrainingSection(state) }
                    item(key = "weekly") { WeeklyMuscleSection(state) }
                    item(key = "prs") {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            SectionHeader(title = "Personal records")
                            if (state.prs.isEmpty()) {
                                GymGroupedCard {
                                    Text(
                                        text = "No personal records yet — complete a " +
                                            "working set with weight and reps to set " +
                                            "your first records.",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = GymColors.OnSurfaceVariant,
                                        modifier = Modifier.padding(16.dp)
                                    )
                                }
                            } else {
                                GymGroupedCard {
                                    state.prs.forEachIndexed { index, entry ->
                                        if (index > 0) {
                                            HorizontalDivider(
                                                color = GymColors.Hairline
                                            )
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
    }
}

private enum class ProgressChart(val label: String) {
    STRENGTH("Strength"), FORM("Form"), BODYWEIGHT("Bodyweight")
}

/** Local view filter over the real series; [days] null means all time. */
private enum class ProgressRange(val label: String, val days: Int?, val phrase: String?) {
    ONE_MONTH("1M", 30, "in 1 month"),
    THREE_MONTHS("3M", 90, "in 3 months"),
    SIX_MONTHS("6M", 180, "in 6 months"),
    ALL("All", null, null)
}

private fun rangeCutoff(range: ProgressRange): Long {
    val days = range.days ?: return Long.MIN_VALUE
    return System.currentTimeMillis() - days * 24L * 60L * 60L * 1000L
}

private fun List<ProgressMath.SeriesPoint>.inRange(
    range: ProgressRange
): List<ProgressMath.SeriesPoint> {
    val cutoff = rangeCutoff(range)
    return filter { it.value.isFinite() && it.timestamp >= cutoff }
        .sortedBy { it.timestamp }
}

@Composable
private fun ProgressHeader(
    availableCharts: List<ProgressChart>,
    selectedChart: ProgressChart,
    onSelectChart: (ProgressChart) -> Unit,
    metric: ProgressMetric,
    showMetricActions: Boolean,
    onSelectMetric: (ProgressMetric) -> Unit,
    onOpenProfile: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(
                start = GymTokens.Spacing.ScreenPadding,
                end = GymTokens.Spacing.ScreenPadding,
                top = 12.dp,
                bottom = 4.dp
            ),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = "Progress",
            style = MaterialTheme.typography.headlineLarge,
            color = GymColors.OnSurface,
            modifier = Modifier.weight(1f)
        )
        Box(
            modifier = Modifier
                .size(GymTokens.Size.MinTouchTarget)
                .clip(CircleShape)
                .clickable(onClick = onOpenProfile)
                .semantics {
                    role = Role.Button
                    contentDescription = "Profile"
                },
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = GymIcons.Profile,
                contentDescription = null,
                tint = GymColors.OnSurfaceVariant,
                modifier = Modifier.size(24.dp)
            )
        }
        val actions = buildList {
            availableCharts.forEach { chart ->
                add(
                    GymMenuAction(
                        label = "${chart.label} chart",
                        subtitle = if (chart == selectedChart) "Selected" else null,
                        onClick = { onSelectChart(chart) }
                    )
                )
            }
            if (showMetricActions) {
                ProgressMetric.entries.forEach { option ->
                    add(
                        GymMenuAction(
                            label = metricLabel(option),
                            subtitle = if (option == metric) {
                                "Selected metric"
                            } else {
                                "Metric"
                            },
                            onClick = { onSelectMetric(option) }
                        )
                    )
                }
            }
        }
        GymOverflowButton(
            contentDescription = "Progress options",
            actions = actions,
            containerColor = GymColors.Background
        )
    }
}

/**
 * Segmented control: hairline-bordered neutral track, raised
 * selected segment with its own hairline. Volt stays rationed to
 * the chart tint and latest point on this screen.
 */
@Composable
private fun QuietSegmentedControl(
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    contentDescription: String,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(GymColors.SurfaceContainer)
            .border(1.dp, GymColors.Hairline, RoundedCornerShape(16.dp))
            .padding(4.dp)
            .semantics { this.contentDescription = contentDescription },
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        options.forEachIndexed { index, label ->
            val isSelected = index == selectedIndex
            Box(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = GymTokens.Size.MinTouchTarget)
                    .clip(RoundedCornerShape(12.dp))
                    .background(
                        if (isSelected) {
                            GymColors.Raised
                        } else {
                            GymColors.SurfaceContainer
                        }
                    )
                    .border(
                        1.dp,
                        if (isSelected) {
                            GymColors.Hairline
                        } else {
                            androidx.compose.ui.graphics.Color.Transparent
                        },
                        RoundedCornerShape(12.dp)
                    )
                    .clickable { onSelect(index) }
                    .semantics {
                        role = Role.Tab
                        selected = isSelected
                    }
                    .padding(vertical = 8.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelLarge.tabular(),
                    color = if (isSelected) {
                        GymColors.OnSurface
                    } else {
                        GymColors.OnSurfaceVariant
                    },
                    maxLines = 1
                )
            }
        }
    }
}

/** Exercise selector row inside the sticky grouped card. */
@Composable
private fun ExerciseSelector(
    state: ProgressUiState,
    onSelectExercise: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    val selectedName = state.exercisesWithData
        .firstOrNull { it.id == state.selectedExerciseId }?.name
        ?: state.exercisesWithData.firstOrNull()?.name
        ?: "Exercise"
    Box(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .clip(RoundedCornerShape(8.dp))
                .clickable { expanded = true }
                .semantics {
                    role = Role.Button
                    contentDescription = "Exercise: $selectedName. Change exercise"
                }
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = selectedName,
                style = MaterialTheme.typography.titleLarge,
                color = GymColors.OnSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Icon(
                imageVector = GymIcons.ChevronDown,
                contentDescription = null,
                tint = GymColors.OnSurfaceVariant,
                modifier = Modifier.size(24.dp)
            )
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false }
        ) {
            state.exercisesWithData.forEach { exercise ->
                DropdownMenuItem(
                    text = { Text(exercise.name) },
                    onClick = {
                        expanded = false
                        onSelectExercise(exercise.id)
                    }
                )
            }
        }
    }
}

/**
 * The one key figure: large tabular value in neutral, delta in muted
 * underneath. No volt here — the chart's latest point carries it.
 */
@Composable
private fun KeyFigure(
    label: String,
    value: String,
    unit: String,
    deltaText: String?,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.semantics(mergeDescendants = true) {
            contentDescription = buildString {
                append(label)
                append(": ")
                append(value)
                append(' ')
                append(unit)
                if (deltaText != null) {
                    append(". ")
                    append(deltaText)
                }
            }
        },
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = GymColors.OnSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Row(verticalAlignment = Alignment.Bottom) {
            val reducedMotion = rememberReducedMotion()
            AnimatedContent(
                targetState = value,
                transitionSpec = {
                    if (reducedMotion) {
                        fadeIn(tween(0)) togetherWith fadeOut(tween(0))
                    } else {
                        fadeIn(
                            tween(
                                GymMotion.SURFACE_ENTER_MS,
                                easing = GymMotion.EaseSurfaceEnter
                            )
                        ) togetherWith fadeOut(
                            tween(
                                GymMotion.SURFACE_EXIT_MS,
                                easing = GymMotion.EaseSurfaceExit
                            )
                        )
                    }
                },
                label = "keyFigureValue"
            ) { animatedValue ->
                Text(
                    text = animatedValue,
                    style = MaterialTheme.typography.displayLarge.copy(
                        fontSize = 44.sp,
                        lineHeight = 48.sp
                    ).tabular(),
                    color = GymColors.OnSurface,
                    maxLines = 1
                )
            }
            Spacer(Modifier.size(6.dp))
            Text(
                text = unit,
                style = MaterialTheme.typography.bodyLarge,
                color = GymColors.OnSurfaceVariant,
                maxLines = 1,
                modifier = Modifier.padding(bottom = 6.dp)
            )
        }
        if (deltaText != null) {
            Text(
                text = deltaText,
                style = MaterialTheme.typography.bodyMedium.tabular(),
                color = GymColors.OnSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

private fun deltaText(
    points: List<ProgressMath.SeriesPoint>,
    range: ProgressRange,
    unit: String
): String? {
    if (points.size < 2) return null
    val delta = points.last().value - points.first().value
    val signed = formatSignedKg(delta)
    return if (range.phrase != null) {
        "$signed $unit ${range.phrase}"
    } else {
        "$signed $unit since ${formatProgressDateWithYear(points.first().timestamp)}"
    }
}

/**
 * Hero line chart: hairline gridlines, bright neutral line over a
 * flat low-alpha volt area tint (no gradient), volt latest point.
 * First/last dates below; the last reads "Today" when it is today.
 */
@Composable
private fun NeutralLineChart(
    points: List<ProgressMath.SeriesPoint>,
    emptyText: String,
    valueLabel: (Double) -> String,
    modifier: Modifier = Modifier,
    zeroBaseline: Boolean = false
) {
    val sorted = points.filter { it.value.isFinite() }.sortedBy { it.timestamp }
    val reducedMotion = rememberReducedMotion()
    val drawProgress = remember { Animatable(if (reducedMotion) 1f else 0f) }
    LaunchedEffect(sorted, reducedMotion) {
        if (reducedMotion) {
            drawProgress.snapTo(1f)
        } else {
            drawProgress.snapTo(0f)
            drawProgress.animateTo(
                1f,
                tween(600, easing = GymMotion.EaseSurfaceEnter)
            )
        }
    }
    if (sorted.isEmpty()) {
        Box(
            modifier = modifier
                .fillMaxWidth()
                .heightIn(min = 120.dp)
                .semantics { contentDescription = emptyText },
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = emptyText,
                style = MaterialTheme.typography.bodyMedium,
                color = GymColors.OnSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp)
            )
        }
        return
    }

    val rawMin = sorted.minOf { it.value }
    val rawMax = sorted.maxOf { it.value }
    // Zero baseline for volume / reps, where a truncated axis would
    // exaggerate small changes; strength / bodyweight keep a fitted
    // axis with breathing room so peaks don't sit on the gridline.
    val axisMin: Double
    val axisMax: Double
    if (zeroBaseline) {
        axisMin = minOf(0.0, rawMin)
        axisMax = if (rawMax > axisMin) {
            rawMax + (rawMax - axisMin) * 0.08
        } else {
            axisMin + 1.0
        }
    } else {
        val pad = if (rawMax - rawMin < 1e-9) {
            max(1.0, abs(rawMax) * 0.05)
        } else {
            (rawMax - rawMin) * 0.06
        }
        axisMin = rawMin - pad
        axisMax = rawMax + pad
    }
    val axisMid = (axisMin + axisMax) / 2.0

    Column(modifier = modifier.fillMaxWidth()) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(190.dp)
                .semantics {
                    contentDescription = "Line chart, ${sorted.size} points, " +
                        "from ${valueLabel(sorted.first().value)} to " +
                        valueLabel(sorted.last().value)
                }
        ) {
            val padLeft = 4.dp.toPx()
            val padRight = 10.dp.toPx()
            val padTop = 10.dp.toPx()
            val padBottom = 10.dp.toPx()
            val plotWidth = (size.width - padLeft - padRight).coerceAtLeast(1f)
            val plotHeight = (size.height - padTop - padBottom).coerceAtLeast(1f)
            val valueRange = (axisMax - axisMin).takeIf { it > 0.0 && it.isFinite() } ?: 1.0
            val firstTime = sorted.first().timestamp
            val timeRange = sorted.last().timestamp - firstTime

            fun xFor(index: Int, point: ProgressMath.SeriesPoint): Float = when {
                sorted.size == 1 -> padLeft + plotWidth / 2f
                timeRange > 0L -> padLeft + plotWidth *
                    ((point.timestamp - firstTime).toFloat() / timeRange.toFloat())
                else -> padLeft + plotWidth * (index.toFloat() / (sorted.size - 1))
            }

            fun yFor(value: Double): Float =
                padTop + plotHeight * (1f - ((value - axisMin) / valueRange).toFloat())

            listOf(axisMin, axisMid, axisMax).forEach { value ->
                val y = yFor(value)
                drawLine(
                    color = GymColors.Hairline,
                    start = Offset(padLeft, y),
                    end = Offset(padLeft + plotWidth, y),
                    strokeWidth = 1.dp.toPx()
                )
            }

            val coords = sorted.mapIndexed { index, point ->
                Offset(xFor(index, point), yFor(point.value))
            }
            val progress = drawProgress.value
            if (coords.size > 1) {
                val line = Path().apply {
                    moveTo(coords.first().x, coords.first().y)
                    coords.drop(1).forEach { lineTo(it.x, it.y) }
                }
                // Draw-in: stroke only the measured segment up to
                // the animated fraction; data and scale are
                // untouched. The flat volt tint under the line
                // follows the same animated endpoint.
                val measure = PathMeasure().apply { setPath(line, false) }
                if (progress > 0f) {
                    val endOffset = measure.getPosition(measure.length * progress)
                    val endPos = floatArrayOf(endOffset.x, endOffset.y)
                    val baseline = yFor(axisMin)
                    val area = Path().apply {
                        moveTo(coords.first().x, coords.first().y)
                        coords.drop(1).forEachIndexed { i, point ->
                            if ((i + 1).toFloat() / coords.lastIndex <= progress) {
                                lineTo(point.x, point.y)
                            }
                        }
                        lineTo(endPos[0], endPos[1])
                        lineTo(endPos[0], baseline)
                        lineTo(coords.first().x, baseline)
                        close()
                    }
                    drawPath(
                        path = area,
                        color = GymColors.Primary.copy(alpha = 0.10f)
                    )
                }
                val segment = Path()
                measure.getSegment(0f, measure.length * progress, segment)
                drawPath(
                    path = segment,
                    color = GymColors.OnSurface,
                    style = Stroke(
                        width = 2.dp.toPx(),
                        cap = StrokeCap.Round,
                        join = StrokeJoin.Round
                    )
                )
            }
            coords.forEachIndexed { index, center ->
                if (index == coords.lastIndex) {
                    // End dot pops in as the line reaches it.
                    val endScale = if (coords.size == 1) {
                        progress
                    } else {
                        ((progress - 0.8f) / 0.2f).coerceIn(0f, 1f)
                    }
                    if (endScale > 0f) {
                        drawCircle(
                            color = GymColors.SurfaceContainer,
                            radius = 7.dp.toPx() * endScale,
                            center = center
                        )
                        drawCircle(
                            color = GymColors.Primary,
                            radius = 5.dp.toPx() * endScale,
                            center = center
                        )
                    }
                } else if (coords.size <= 40 &&
                    index.toFloat() / coords.lastIndex <= progress
                ) {
                    drawCircle(
                        color = GymColors.Muted,
                        radius = 2.dp.toPx(),
                        center = center
                    )
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = formatProgressDate(sorted.first().timestamp),
                style = MaterialTheme.typography.bodySmall.tabular(),
                color = GymColors.OnSurfaceVariant,
                maxLines = 1
            )
            Spacer(Modifier.weight(1f))
            Text(
                text = if (isToday(sorted.last().timestamp)) {
                    "Today"
                } else {
                    formatProgressDate(sorted.last().timestamp)
                },
                style = MaterialTheme.typography.bodySmall.tabular(),
                color = GymColors.OnSurfaceVariant,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun ExerciseProgressContent(
    state: ProgressUiState,
    range: ProgressRange,
    onSelectMetric: (ProgressMetric) -> Unit
) {
    if (state.exercisesWithData.isEmpty()) {
        GymGroupedCard {
            Text(
                text = "No completed sets yet. Finish a workout with completed sets " +
                    "and each exercise you train will chart here.",
                style = MaterialTheme.typography.bodyMedium,
                color = GymColors.OnSurfaceVariant,
                modifier = Modifier.padding(20.dp)
            )
        }
        return
    }
    // Display units from here down (reps pass through unchanged), so
    // the key figure, delta and chart semantics all agree.
    val points = displaySeries(state).inRange(range)
    val unit = metricUnit(state.metric, state.units)
    GymGroupedCard {
        Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            val latest = points.lastOrNull()
            if (latest != null) {
                KeyFigure(
                    label = "${metricLabel(state.metric)} · latest",
                    value = formatProgressKg(latest.value),
                    unit = unit,
                    deltaText = deltaText(points, range, unit)
                )
            }
            NeutralLineChart(
                points = points,
                emptyText = if (state.series.isEmpty()) {
                    "No ${metricLabel(state.metric)} data for this exercise yet — " +
                        "log a completed set" +
                        if (state.metric == ProgressMetric.BEST_REPS) {
                            " with reps."
                        } else {
                            " with weight and reps."
                        }
                } else {
                    "No ${metricLabel(state.metric)} data in this range. " +
                        "Try a longer range."
                },
                valueLabel = { "${formatProgressKg(it)} $unit" },
                zeroBaseline = state.metric == ProgressMetric.VOLUME ||
                    state.metric == ProgressMetric.BEST_REPS
            )
            if (points.isNotEmpty()) {
                Text(
                    text = buildString {
                        append(
                            if (points.size == 1) "1 session"
                            else "${points.size} sessions"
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
            QuietSegmentedControl(
                options = ProgressMetric.entries.map { metricLabel(it) },
                selectedIndex = ProgressMetric.entries.indexOf(state.metric),
                onSelect = { onSelectMetric(ProgressMetric.entries[it]) },
                contentDescription = "Metric"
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

@Composable
private fun BodyweightContent(state: ProgressUiState, range: ProgressRange) {
    if (state.bodyweight.isEmpty()) {
        GymGroupedCard {
            Text(
                text = "No bodyweight logged yet — log it in Profile / body " +
                    "metrics to see your trend here.",
                style = MaterialTheme.typography.bodyMedium,
                color = GymColors.OnSurfaceVariant,
                modifier = Modifier.padding(20.dp)
            )
        }
        return
    }
    val points = state.bodyweight
        .map { it.copy(value = displayWeight(it.value, state.units)) }
        .inRange(range)
    val unit = unitLabel(state.units)
    GymGroupedCard {
        Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            points.lastOrNull()?.let { latest ->
                KeyFigure(
                    label = "Bodyweight · latest",
                    value = formatProgressKg(latest.value),
                    unit = unit,
                    deltaText = deltaText(points, range, unit)
                )
            }
            NeutralLineChart(
                points = points,
                emptyText = "No bodyweight logged in this range. Try a longer range.",
                valueLabel = { "${formatProgressKg(it)} $unit" }
            )
        }
    }
}

@Composable
private fun FormScoreContent(state: ProgressUiState, range: ProgressRange) {
    val points = state.formScores.inRange(range)
    GymGroupedCard {
        Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            points.lastOrNull()?.let { latest ->
                KeyFigure(
                    label = "Form score · latest",
                    value = formatProgressKg(latest.value),
                    unit = "/ 100",
                    deltaText = deltaText(points, range, "pts")
                )
            }
            NeutralLineChart(
                points = points,
                emptyText = if (state.formScores.isEmpty()) {
                    "No form analyses yet."
                } else {
                    "No form analyses in this range. Try a longer range."
                },
                valueLabel = { "${formatProgressKg(it)} / 100" }
            )
            if (points.isNotEmpty()) {
                Text(
                    text = if (points.size == 1) {
                        "1 form analysis · score out of 100"
                    } else {
                        "${points.size} form analyses · score out of 100"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = GymColors.OnSurfaceVariant
                )
            }
        }
    }
}

private enum class WeeklyMeasure(val label: String) {
    TONNAGE("Tonnage"), SETS("Sets"), WORKOUTS("Workouts")
}

/**
 * Last 8 weeks of training totals, flat like the rest of the screen.
 * Zero weeks are real bars; the current (partial) week carries the
 * volt bar and is labelled in progress so it is never compared
 * like-for-like with full weeks.
 */
@Composable
private fun WeeklyTrainingSection(state: ProgressUiState) {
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
    GymGroupedCard {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
        SectionHeader(title = "Weekly training")
        QuietSegmentedControl(
            options = WeeklyMeasure.entries.map { it.label },
            selectedIndex = WeeklyMeasure.entries.indexOf(effective),
            onSelect = { measure = WeeklyMeasure.entries[it] },
            contentDescription = "Weekly measure"
        )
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
}

/**
 * Individual stat cards under the hero chart, from real state only:
 * weekly volume is this week's counted sets (the state carries no
 * weekly kg total, so none is invented), sessions are workouts in
 * the last 7 days (no weekly target exists in state), and the PR
 * card shows the heaviest recorded lift.
 */
@Composable
private fun ProgressStatCards(state: ProgressUiState) {
    val weeklySets = state.weeklyMuscles.sumOf { it.sets }
    val sessions = state.streak?.workoutsLast7Days
    val topPr = state.prs
        .filter { it.records.heaviestKg != null }
        .maxByOrNull { it.records.heaviestKg ?: 0.0 }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        ProgressStatCard(
            icon = GymIcons.Chart,
            label = "Weekly volume",
            subtitle = "Sets this week",
            value = "$weeklySets ${plural(weeklySets, "set")}"
        )
        ProgressStatCard(
            icon = GymIcons.Calendar,
            label = "Sessions, last 7 days",
            subtitle = null,
            value = sessions?.toString() ?: "—"
        )
        ProgressStatCard(
            icon = GymIcons.Trophy,
            label = "Personal records",
            subtitle = topPr?.exerciseName,
            value = topPr?.records?.heaviestKg
                ?.let { "${formatProgressKg(displayWeight(it, state.units))} ${unitLabel(state.units)}" } ?: "—"
        )
    }
}

@Composable
private fun ProgressStatCard(
    icon: ImageVector,
    label: String,
    subtitle: String?,
    value: String
) {
    GymGroupedCard {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 72.dp)
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            GymIconChip(icon = icon)
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.bodyLarge,
                    color = GymColors.OnSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (subtitle != null) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = GymColors.OnSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Text(
                text = value,
                style = MaterialTheme.typography.bodyLarge.tabular()
                    .copy(fontWeight = FontWeight.Medium),
                color = GymColors.OnSurface,
                maxLines = 1
            )
        }
    }
}

/** Weekly section in a grouped card: header, muscle bars, consistency. */
@Composable
private fun WeeklyMuscleSection(state: ProgressUiState) {
    GymGroupedCard {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                SectionHeader(title = "Weekly sets")
                Text(
                    text = buildString {
                        if (state.weekStartMillis > 0L) {
                            append("Week of ${formatProgressDate(state.weekStartMillis)} · ")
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
            }
            MuscleBarChart(
                weeks = state.weeklyMuscles,
                modifier = Modifier.fillMaxWidth()
            )
            HorizontalDivider(color = GymColors.Hairline)
            ConsistencyLine(state)
        }
    }
}

/**
 * The one home for streak facts on this screen: an icon-chip row
 * that expands to longest streak and recent workout counts.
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
                .clip(RoundedCornerShape(8.dp))
                .clickable { expanded = !expanded }
                .semantics {
                    role = Role.Button
                    contentDescription = if (expanded) {
                        "Hide consistency details"
                    } else {
                        "Show consistency details"
                    }
                }
                .padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            GymIconChip(icon = GymIcons.Calendar)
            Text(
                text = "Sessions and streak",
                style = MaterialTheme.typography.bodyLarge,
                color = GymColors.OnSurface,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = if (current > 0) {
                    "$current-day streak"
                } else {
                    "No streak yet"
                },
                style = MaterialTheme.typography.bodyMedium.tabular(),
                color = GymColors.OnSurfaceVariant,
                maxLines = 1
            )
            Icon(
                imageVector = if (expanded) GymIcons.ChevronUp else GymIcons.ChevronDown,
                contentDescription = null,
                tint = GymColors.OnSurfaceVariant,
                modifier = Modifier.size(20.dp)
            )
        }
        if (expanded) {
            Column(
                modifier = Modifier.padding(start = 52.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
            FlatStatRow(
                label = "Longest streak",
                value = "${streak?.longestStreakDays ?: 0} " +
                    plural(streak?.longestStreakDays ?: 0, "day")
            )
            FlatStatRow(
                label = "Workouts, last 7 days",
                value = "${streak?.workoutsLast7Days ?: 0}"
            )
            FlatStatRow(
                label = "Workouts, last 28 days",
                value = "${streak?.workoutsLast28Days ?: 0} " +
                    "(${streak?.activeDaysLast28 ?: 0} active " +
                    plural(streak?.activeDaysLast28 ?: 0, "day") + ")"
            )
            FlatStatRow(
                label = "Workouts per week, last 28 days",
                value = "≈ " +
                    formatProgressKg((streak?.workoutsLast28Days ?: 0) / 4.0)
            )
            if (current == 0) {
                Text(
                    text = "Train today to start a streak.",
                    style = MaterialTheme.typography.bodySmall,
                    color = GymColors.OnSurfaceVariant
                )
            }
            }
        }
    }
}

/** Flat label/value row, tabular value right-aligned. */
@Composable
private fun FlatStatRow(label: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = GymColors.OnSurfaceVariant,
            modifier = Modifier.weight(1f)
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium.tabular()
                .copy(fontWeight = FontWeight.Medium),
            color = GymColors.OnSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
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
            .clip(RoundedCornerShape(8.dp))
            .clickable { expanded = !expanded }
            .semantics {
                role = Role.Button
                contentDescription = if (expanded) {
                    "Hide more records for ${entry.exerciseName}"
                } else {
                    "Show more records for ${entry.exerciseName}"
                }
            }
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            GymIconChip(icon = GymIcons.Trophy)
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = entry.exerciseName,
                    style = MaterialTheme.typography.bodyLarge,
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
                    style = MaterialTheme.typography.bodySmall.tabular(),
                    color = GymColors.OnSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Text(
                text = records.heaviestKg?.let { formatWeight(it, units) }
                    ?: records.bestReps?.let { "$it reps" }
                    ?: "—",
                style = MaterialTheme.typography.bodyLarge.tabular()
                    .copy(fontWeight = FontWeight.Medium),
                color = GymColors.OnSurface,
                maxLines = 1
            )
            Icon(
                imageVector = if (expanded) GymIcons.ChevronUp else GymIcons.ChevronDown,
                contentDescription = null,
                tint = GymColors.OnSurfaceVariant,
                modifier = Modifier.size(20.dp)
            )
        }
        if (expanded) {
            Column(
                modifier = Modifier.padding(start = 52.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
            FlatStatRow(
                label = "Best set volume",
                value = records.bestVolumeSetKg?.let {
                    formatWeight(it, units)
                } ?: "—"
            )
            FlatStatRow(
                label = "Most reps",
                value = records.mostRepsAtWeight?.let { (weightKg, reps) ->
                    "$reps × ${formatWeight(weightKg, units)}"
                } ?: records.bestReps?.let { "$it reps" } ?: "—"
            )
            }
        }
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

/** 12400.0 -> "12.4k"; 850.0 -> "850". For weekly bar labels. */
private fun formatCompact(value: Double): String = when {
    !value.isFinite() -> "—"
    abs(value) >= 10_000.0 -> String.format(Locale.US, "%.1fk", value / 1000.0)
    else -> formatProgressKg(value)
}

private fun formatWeekLabel(epochMillis: Long): String =
    SimpleDateFormat("MMM d", Locale.US).format(Date(epochMillis))

private fun isToday(epochMillis: Long): Boolean {
    val then = Calendar.getInstance().apply { timeInMillis = epochMillis }
    val now = Calendar.getInstance()
    return then.get(Calendar.YEAR) == now.get(Calendar.YEAR) &&
        then.get(Calendar.DAY_OF_YEAR) == now.get(Calendar.DAY_OF_YEAR)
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

/** For "since" phrases over long history, where the year matters. */
private fun formatProgressDateWithYear(epochMillis: Long): String =
    SimpleDateFormat("MMM d, yyyy", Locale.US).format(Date(epochMillis))

private fun plural(count: Int, noun: String): String =
    if (count == 1) noun else noun + "s"
