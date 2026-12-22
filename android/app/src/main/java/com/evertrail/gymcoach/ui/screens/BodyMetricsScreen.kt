package com.evertrail.gymcoach.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDefaults
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.evertrail.gymcoach.data.BodyMetricEntity
import com.evertrail.gymcoach.data.BodyMetricType
import com.evertrail.gymcoach.feature.body.BodyMetricsUiState
import com.evertrail.gymcoach.feature.body.BodyMetricsViewModel
import com.evertrail.gymcoach.ui.components.EmptyState
import com.evertrail.gymcoach.ui.components.GymCard
import com.evertrail.gymcoach.ui.components.GymIconCircleButton
import com.evertrail.gymcoach.ui.components.GymIcons
import com.evertrail.gymcoach.ui.components.GymPillChip
import com.evertrail.gymcoach.ui.components.GymPrimaryButton
import com.evertrail.gymcoach.ui.components.GymSecondaryButton
import com.evertrail.gymcoach.ui.components.SectionHeader
import com.evertrail.gymcoach.ui.components.StatBlock
import com.evertrail.gymcoach.ui.components.TelemetryLabel
import com.evertrail.gymcoach.ui.theme.GymColors
import com.evertrail.gymcoach.ui.theme.GymMono
import com.evertrail.gymcoach.ui.theme.GymTokens
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * Body metrics (Batch 3): latest-value summary cards per metric, a weight
 * trend chart, and history for the selected metric with add/edit/delete.
 * Navigation is the coordinator's concern; this screen is self-contained.
 */
@Composable
fun BodyMetricsScreen(
    viewModel: BodyMetricsViewModel,
    modifier: Modifier = Modifier
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var showAddDialog by rememberSaveable { mutableStateOf(false) }
    var editingEntry by remember { mutableStateOf<BodyMetricEntity?>(null) }
    var pendingDelete by remember { mutableStateOf<BodyMetricEntity?>(null) }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .statusBarsPadding(),
        contentPadding = PaddingValues(
            start = GymTokens.Spacing.ScreenPadding,
            end = GymTokens.Spacing.ScreenPadding,
            top = 20.dp,
            bottom = 24.dp
        ),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Body Metrics",
                        style = MaterialTheme.typography.headlineLarge,
                        color = GymColors.OnSurface
                    )
                    Row(
                        modifier = Modifier
                            .clip(GymTokens.Shape.Pill)
                            .background(GymColors.SurfaceContainerHigh)
                            .border(1.dp, GymColors.OutlineVariant, GymTokens.Shape.Pill)
                            .padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            imageVector = GymIcons.Lock,
                            contentDescription = null,
                            tint = GymColors.Primary,
                            modifier = Modifier.size(13.dp)
                        )
                        Text(
                            text = "On-device private",
                            style = GymMono.XSmall.copy(fontWeight = FontWeight.Bold),
                            color = GymColors.OnSurfaceVariant,
                            maxLines = 1
                        )
                    }
                }
                Text(
                    text = "Track weight and measurements over time.",
                    style = GymMono.Small,
                    color = GymColors.OnSurfaceVariant
                )
            }
        }

        if (state.isLoading) {
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 32.dp),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(color = GymColors.Primary)
                }
            }
        } else if (!state.hasAnyEntries) {
            item {
                EmptyState(
                    title = "No measurements yet",
                    body = "Log your weight or a circumference to start " +
                        "seeing trends here.",
                    icon = GymIcons.Ruler,
                    telemetryLabel = "BODY METRICS",
                    actionLabel = "Add entry",
                    onAction = { showAddDialog = true }
                )
            }
        } else {
            if (state.latestPerType[BodyMetricType.WEIGHT] != null) {
                item { LatestWeightHero(state = state) }
            }
            item { WeightTrendCard(state = state) }
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SectionHeader(title = "Latest measurements")
                    LatestSummaryGrid(state = state, onSelectType = viewModel::selectType)
                }
            }
        }

        if (!state.isLoading) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        BodyMetricType.entries.forEach { type ->
                            GymPillChip(
                                label = type.label,
                                selected = type == state.selectedType,
                                onClick = { viewModel.selectType(type) }
                            )
                        }
                    }
                    SelectedDeltaLine(state = state)
                }
            }

            if (state.entries.isEmpty()) {
                item {
                    EmptyState(
                        title = "No ${state.selectedType.label.lowercase()} entries yet",
                        body = "Tap “Add entry” to log your first one.",
                        icon = GymIcons.Ruler,
                        telemetryLabel = state.selectedType.label.uppercase(),
                        actionLabel = "Add entry",
                        onAction = { showAddDialog = true }
                    )
                }
            } else {
                items(state.entries, key = { it.id }) { entry ->
                    HistoryRow(
                        entry = entry,
                        onEdit = { editingEntry = entry },
                        onDelete = { pendingDelete = entry }
                    )
                }
            }

            // One-thumb primary action at the bottom of the scroll.
            item(key = "add-entry") {
                GymPrimaryButton(
                    text = "Add entry",
                    icon = GymIcons.Add,
                    onClick = { showAddDialog = true },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }

    if (showAddDialog) {
        BodyMetricEntryDialog(
            title = "Add entry",
            confirmLabel = "Add",
            initialType = state.selectedType,
            initialValue = "",
            initialRecordedAt = System.currentTimeMillis(),
            initialNotes = "",
            typeEditable = true,
            onDismiss = { showAddDialog = false },
            onConfirm = { type, value, recordedAt, notes ->
                viewModel.addEntry(type, value, recordedAt, notes)
                viewModel.selectType(type)
                showAddDialog = false
            }
        )
    }

    editingEntry?.let { entry ->
        BodyMetricEntryDialog(
            title = "Edit ${BodyMetricType.fromKey(entry.type)?.label ?: "entry"}",
            confirmLabel = "Save",
            initialType = BodyMetricType.fromKey(entry.type) ?: BodyMetricType.WEIGHT,
            initialValue = formatMetricValue(entry.value),
            initialRecordedAt = entry.recordedAt,
            initialNotes = entry.notes,
            typeEditable = false,
            onDismiss = { editingEntry = null },
            onConfirm = { _, value, recordedAt, notes ->
                viewModel.updateEntry(entry, value, recordedAt, notes)
                editingEntry = null
            }
        )
    }

    pendingDelete?.let { entry ->
        val type = BodyMetricType.fromKey(entry.type)
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            containerColor = GymColors.SurfaceContainer,
            title = {
                Text(
                    text = "Delete entry?",
                    style = MaterialTheme.typography.titleLarge,
                    color = GymColors.OnSurface
                )
            },
            text = {
                Text(
                    text = "${type?.label ?: "Entry"} of " +
                        "${formatMetricValue(entry.value)} ${entry.unit} on " +
                        "${formatMetricDate(entry.recordedAt)} will be removed.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = GymColors.OnSurfaceVariant
                )
            },
            confirmButton = {
                GymPrimaryButton(
                    text = "Delete",
                    containerColor = GymColors.SurfaceContainerHighest,
                    contentColor = GymColors.OnSurface,
                    onClick = {
                        viewModel.deleteEntry(entry)
                        pendingDelete = null
                    }
                )
            },
            dismissButton = {
                GymSecondaryButton(text = "Cancel", onClick = { pendingDelete = null })
            }
        )
    }
}

/**
 * Latest-bodyweight hero (Stitch): huge tabular value, delta vs previous
 * and vs 30 days ago, recorded date. Only rendered when weight exists.
 */
@Composable
private fun LatestWeightHero(state: BodyMetricsUiState) {
    val latest = state.latestPerType[BodyMetricType.WEIGHT] ?: return
    GymCard(contentPadding = PaddingValues(16.dp)) {
        SectionHeader(title = "Bodyweight")
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top
        ) {
            StatBlock(
                label = "Latest",
                value = formatMetricValue(latest.value),
                unit = BodyMetricType.WEIGHT.unit,
                modifier = Modifier.weight(1f)
            )
            Column(
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                TelemetryLabel(text = formatMetricDate(latest.recordedAt))
                state.deltaVsPreviousPerType[BodyMetricType.WEIGHT]?.let { delta ->
                    Text(
                        text = "${formatDelta(delta)} kg vs prev",
                        style = GymMono.Small.copy(fontWeight = FontWeight.Bold),
                        color = GymColors.Primary,
                        maxLines = 1
                    )
                }
                state.weightDeltaVs30Days?.let { delta ->
                    Text(
                        text = "${formatDelta(delta)} kg / 30d",
                        style = GymMono.Small,
                        color = GymColors.OnSurfaceVariant,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

/** Two-column grid of latest-value cards; tapping one selects that metric. */
@Composable
private fun LatestSummaryGrid(
    state: BodyMetricsUiState,
    onSelectType: (BodyMetricType) -> Unit
) {
    // Weight already has the hero above; don't repeat it in the grid.
    val gridTypes = if (state.latestPerType[BodyMetricType.WEIGHT] != null) {
        BodyMetricType.entries.filter { it != BodyMetricType.WEIGHT }
    } else {
        BodyMetricType.entries
    }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        gridTypes.chunked(2).forEach { rowTypes ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                rowTypes.forEach { type ->
                    val latest = state.latestPerType[type]
                    val selected = type == state.selectedType
                    GymCard(
                        modifier = Modifier.weight(1f),
                        containerColor = if (selected) {
                            GymColors.PrimaryContainer
                        } else {
                            GymColors.SurfaceContainer
                        },
                        borderColor = if (selected) {
                            GymColors.Primary
                        } else {
                            GymColors.OutlineVariant
                        },
                        onClick = { onSelectType(type) },
                        contentPadding = PaddingValues(14.dp)
                    ) {
                        if (latest == null) {
                            TelemetryLabel(text = type.label)
                            Text(
                                text = "—",
                                style = GymTokens.Type.StatNumberCompact,
                                color = GymColors.OnSurfaceVariant
                            )
                            TelemetryLabel(text = "Not logged")
                        } else {
                            StatBlock(
                                label = type.label,
                                value = formatMetricValue(latest.value),
                                unit = type.unit,
                                compact = true
                            )
                            val delta = state.deltaVsPreviousPerType[type]
                            Text(
                                text = if (delta != null) {
                                    "${formatDelta(delta)} ${type.unit} vs prev"
                                } else {
                                    formatMetricDate(latest.recordedAt)
                                },
                                style = GymMono.XSmall.copy(
                                    fontWeight = FontWeight.Bold
                                ),
                                color = if (delta != null) {
                                    GymColors.Primary
                                } else {
                                    GymColors.OnSurfaceVariant
                                },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
                if (rowTypes.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun WeightTrendCard(state: BodyMetricsUiState) {
    val points = state.weightTrend
    GymCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            SectionHeader(title = "Weight trend", modifier = Modifier.weight(1f))
            state.weightDeltaVs30Days?.let { delta ->
                Box(
                    modifier = Modifier
                        .clip(GymTokens.Shape.Pill)
                        .background(GymColors.PrimaryContainer)
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = "${formatDelta(delta)} kg / 30d",
                        style = GymMono.XSmall.copy(fontWeight = FontWeight.Bold),
                        color = GymColors.OnPrimaryContainer,
                        maxLines = 1
                    )
                }
            }
        }
        when {
            points.isEmpty() -> Text(
                text = "Log your weight to see the trend here.",
                style = MaterialTheme.typography.bodyMedium,
                color = GymColors.OnSurfaceVariant
            )
            points.size == 1 -> {
                TrendChartFrame(points = points)
                Text(
                    text = "One entry so far — add another weigh-in to see a trend line.",
                    style = MaterialTheme.typography.bodySmall,
                    color = GymColors.OnSurfaceVariant
                )
            }
            else -> {
                TrendChartFrame(points = points)
                Text(
                    text = "Weight moves daily. Judge the trend, not a single weigh-in.",
                    style = MaterialTheme.typography.bodySmall,
                    color = GymColors.OnSurfaceVariant
                )
            }
        }
    }
}

/** Inset frame around the weight trend chart. */
@Composable
private fun TrendChartFrame(points: List<BodyMetricEntity>) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(GymTokens.Shape.Medium)
            .background(GymColors.SurfaceContainerLow)
            .border(1.dp, GymColors.OutlineVariant, GymTokens.Shape.Medium)
            .padding(horizontal = 12.dp, vertical = 10.dp)
    ) {
        WeightTrendChart(points = points)
    }
}

/**
 * Line + dots chart of weight over time, drawn with Compose Canvas.
 * X is time-based, Y spans the value range with padding; min/max and
 * first/last date labels flank the plot. Handles 0/1 points (0 renders
 * nothing, 1 renders a centered dot).
 */
@Composable
private fun WeightTrendChart(points: List<BodyMetricEntity>) {
    if (points.isEmpty()) return
    val minValue = points.minOf { it.value }
    val maxValue = points.maxOf { it.value }
    val description = "Weight trend chart, ${points.size} entries, " +
        "from ${formatMetricValue(points.first().value)} to " +
        "${formatMetricValue(points.last().value)} kilograms"

    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = "${formatMetricValue(maxValue)} kg",
            style = GymMono.XSmall,
            color = GymColors.OnSurfaceVariant
        )
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(140.dp)
                .semantics { contentDescription = description }
        ) {
            val padX = 10.dp.toPx()
            val padY = 10.dp.toPx()
            val plotWidth = (size.width - padX * 2).coerceAtLeast(1f)
            val plotHeight = (size.height - padY * 2).coerceAtLeast(1f)

            // Horizontal gridlines at top / middle / bottom of the plot.
            repeat(3) { i ->
                val y = padY + plotHeight * i / 2f
                drawLine(
                    color = GymColors.OutlineVariant,
                    start = Offset(padX, y),
                    end = Offset(padX + plotWidth, y),
                    strokeWidth = 1.dp.toPx()
                )
            }

            // Y range padded so the line never hugs the edges; a flat
            // series still gets a visible band.
            val range = maxValue - minValue
            val yPad = if (range > 0.0) range * 0.15 else 1.0
            val yMin = minValue - yPad
            val ySpan = (maxValue + yPad - yMin).coerceAtLeast(0.001)

            val firstAt = points.first().recordedAt
            val timeSpan = (points.last().recordedAt - firstAt).toFloat()

            fun xFor(index: Int, entry: BodyMetricEntity): Float = when {
                points.size == 1 -> padX + plotWidth / 2f
                timeSpan > 0f -> padX + plotWidth * (entry.recordedAt - firstAt) / timeSpan
                else -> padX + plotWidth * index / (points.size - 1)
            }

            fun yFor(entry: BodyMetricEntity): Float =
                padY + plotHeight * (1f - ((entry.value - yMin) / ySpan).toFloat())

            val offsets = points.mapIndexed { index, entry ->
                Offset(xFor(index, entry), yFor(entry))
            }

            if (offsets.size > 1) {
                val path = Path().apply {
                    moveTo(offsets.first().x, offsets.first().y)
                    offsets.drop(1).forEach { lineTo(it.x, it.y) }
                }
                drawPath(
                    path = path,
                    color = GymColors.Primary,
                    style = Stroke(
                        width = 2.5.dp.toPx(),
                        cap = StrokeCap.Round,
                        join = StrokeJoin.Round
                    )
                )
            }
            offsets.forEach { center ->
                drawCircle(color = GymColors.Primary, radius = 4.dp.toPx(), center = center)
                drawCircle(
                    color = GymColors.SurfaceContainer,
                    radius = 4.dp.toPx(),
                    center = center,
                    style = Stroke(width = 1.5.dp.toPx())
                )
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "${formatMetricValue(minValue)} kg",
                style = GymMono.XSmall,
                color = GymColors.OnSurfaceVariant
            )
            Text(
                text = if (points.size == 1) {
                    formatMetricDate(points.first().recordedAt)
                } else {
                    "${formatMetricDate(points.first().recordedAt)} – " +
                        formatMetricDate(points.last().recordedAt)
                },
                style = GymMono.XSmall,
                color = GymColors.OnSurfaceVariant
            )
        }
    }
}

/** "−0.4 kg vs previous · +1.2 kg vs 30 days ago" for the selected metric. */
@Composable
private fun SelectedDeltaLine(state: BodyMetricsUiState) {
    val unit = state.selectedType.unit
    val parts = buildList {
        state.selectedDeltaVsPrevious?.let { add("${formatDelta(it)} $unit vs previous") }
        state.selectedDeltaVs30Days?.let { add("${formatDelta(it)} $unit vs 30 days ago") }
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        SectionHeader(title = "${state.selectedType.label} history")
        if (parts.isNotEmpty()) {
            Text(
                text = parts.joinToString("  ·  "),
                style = GymMono.Small,
                color = GymColors.OnSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun HistoryRow(
    entry: BodyMetricEntity,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    GymCard(
        onClick = onEdit,
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = formatMetricValue(entry.value),
                        style = GymTokens.Type.StatNumberCompact,
                        color = GymColors.OnSurface,
                        maxLines = 1
                    )
                    Text(
                        text = entry.unit,
                        style = GymTokens.Type.StatUnit,
                        color = GymColors.OnSurfaceVariant,
                        modifier = Modifier.padding(bottom = 4.dp)
                    )
                }
                TelemetryLabel(text = formatMetricDate(entry.recordedAt))
                if (entry.notes.isNotBlank()) {
                    Text(
                        text = entry.notes,
                        style = MaterialTheme.typography.bodySmall,
                        color = GymColors.OnSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            GymIconCircleButton(
                icon = GymIcons.Delete,
                contentDescription = "Delete entry",
                onClick = onDelete,
                size = 48.dp,
                iconTint = GymColors.OnSurfaceVariant
            )
        }
    }
}

/**
 * Add/edit dialog: type selector (add only), decimal value, date
 * (defaults to today / the entry's date), and optional notes.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BodyMetricEntryDialog(
    title: String,
    confirmLabel: String,
    initialType: BodyMetricType,
    initialValue: String,
    initialRecordedAt: Long,
    initialNotes: String,
    typeEditable: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (BodyMetricType, Double, Long, String) -> Unit
) {
    var type by remember { mutableStateOf(initialType) }
    var valueText by rememberSaveable { mutableStateOf(initialValue) }
    var notes by rememberSaveable { mutableStateOf(initialNotes) }
    var recordedAt by remember { mutableLongStateOf(initialRecordedAt) }
    var showDatePicker by rememberSaveable { mutableStateOf(false) }

    val parsedValue = valueText.trim().replace(',', '.').toDoubleOrNull()
    val valueValid = parsedValue != null && parsedValue.isFinite() && parsedValue > 0.0

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = GymColors.SurfaceContainer,
        title = {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                color = GymColors.OnSurface
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (typeEditable) {
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        BodyMetricType.entries.forEach { candidate ->
                            GymPillChip(
                                label = candidate.label,
                                selected = candidate == type,
                                onClick = { type = candidate }
                            )
                        }
                    }
                }
                OutlinedTextField(
                    value = valueText,
                    onValueChange = { valueText = it },
                    label = { Text("${type.label} (${type.unit})") },
                    placeholder = { Text(if (type == BodyMetricType.WEIGHT) "72.5" else "84") },
                    singleLine = true,
                    isError = valueText.isNotBlank() && !valueValid,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    textStyle = GymMono.Medium.copy(
                        color = GymColors.OnSurface,
                        fontWeight = FontWeight.Bold
                    ),
                    shape = RoundedCornerShape(12.dp),
                    colors = bodyMetricTextFieldColors(),
                    modifier = Modifier.fillMaxWidth()
                )
                GymSecondaryButton(
                    text = "Date: ${formatMetricDate(recordedAt)}",
                    icon = GymIcons.Ruler,
                    onClick = { showDatePicker = true },
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text("Notes (optional)") },
                    shape = RoundedCornerShape(12.dp),
                    colors = bodyMetricTextFieldColors(),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            GymPrimaryButton(
                text = confirmLabel,
                enabled = valueValid,
                onClick = {
                    // valueValid implies parsedValue != null.
                    onConfirm(type, parsedValue!!, recordedAt, notes.trim())
                }
            )
        },
        dismissButton = {
            GymSecondaryButton(text = "Cancel", onClick = onDismiss)
        }
    )

    if (showDatePicker) {
        val datePickerState = rememberDatePickerState(
            initialSelectedDateMillis = localDateToUtcMillis(recordedAt)
        )
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            colors = DatePickerDefaults.colors(
                containerColor = GymColors.SurfaceContainer
            ),
            confirmButton = {
                GymPrimaryButton(
                    text = "OK",
                    onClick = {
                        datePickerState.selectedDateMillis?.let { utcMillis ->
                            recordedAt = utcDateToLocalNoonMillis(utcMillis)
                        }
                        showDatePicker = false
                    }
                )
            },
            dismissButton = {
                GymSecondaryButton(text = "Cancel", onClick = { showDatePicker = false })
            }
        ) {
            DatePicker(state = datePickerState)
        }
    }
}

@Composable
private fun bodyMetricTextFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = GymColors.Primary,
    unfocusedBorderColor = GymColors.OutlineVariant,
    focusedContainerColor = GymColors.SurfaceContainer,
    unfocusedContainerColor = GymColors.SurfaceContainer,
    cursorColor = GymColors.Primary,
    focusedTextColor = GymColors.OnSurface,
    unfocusedTextColor = GymColors.OnSurface,
    focusedLabelColor = GymColors.Primary,
    unfocusedLabelColor = GymColors.OnSurfaceVariant,
    focusedPlaceholderColor = GymColors.OnSurfaceVariant,
    unfocusedPlaceholderColor = GymColors.OnSurfaceVariant,
    // Status colors are biomechanical only; invalid input gets a strong
    // neutral border (isError semantics still announce the problem).
    errorBorderColor = GymColors.OnSurface,
    errorLabelColor = GymColors.OnSurface
)

/** 72.0 -> "72", 72.50 -> "72.5", 72.55 -> "72.55". */
private fun formatMetricValue(value: Double): String {
    val formatted = String.format(Locale.US, "%.2f", value)
    return formatted.trimEnd('0').trimEnd('.')
}

/** Signed delta: 0.5 -> "+0.5", -0.5 -> "-0.5", 0.0 -> "0". */
private fun formatDelta(delta: Double): String {
    val magnitude = formatMetricValue(kotlin.math.abs(delta))
    return when {
        delta > 0.0 -> "+$magnitude"
        delta < 0.0 -> "-$magnitude"
        else -> "0"
    }
}

/** Epoch millis -> "22 Dec 2026" in the local timezone. */
private fun formatMetricDate(epochMillis: Long): String =
    SimpleDateFormat("d MMM yyyy", Locale.US).format(Date(epochMillis))

/**
 * Material3's date picker works in UTC-midnight millis; convert the local
 * calendar date of [epochMillis] to that representation for seeding it.
 */
private fun localDateToUtcMillis(epochMillis: Long): Long {
    val local = Calendar.getInstance().apply { timeInMillis = epochMillis }
    val utc = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
        clear()
        set(
            local.get(Calendar.YEAR),
            local.get(Calendar.MONTH),
            local.get(Calendar.DAY_OF_MONTH)
        )
    }
    return utc.timeInMillis
}

/**
 * Inverse of [localDateToUtcMillis]: the picked UTC date at local noon, so
 * the stored instant formats back to the same calendar day in any timezone.
 */
private fun utcDateToLocalNoonMillis(utcMillis: Long): Long {
    val utc = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
        timeInMillis = utcMillis
    }
    val local = Calendar.getInstance().apply {
        clear()
        set(
            utc.get(Calendar.YEAR),
            utc.get(Calendar.MONTH),
            utc.get(Calendar.DAY_OF_MONTH),
            12, 0, 0
        )
    }
    return local.timeInMillis
}
