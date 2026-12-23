package com.evertrail.gymcoach.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.evertrail.gymcoach.domain.ProgressMath
import com.evertrail.gymcoach.ui.theme.GymColors
import com.evertrail.gymcoach.ui.theme.GymMono
import com.evertrail.gymcoach.ui.theme.GymMotion
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max

/**
 * Dependency-free charts for the Progress tab (Batch 5), drawn with Compose
 * Canvas only. Both charts tolerate empty, single-point and flat series
 * without producing NaN coordinates.
 *
 * Palette: one volt series (the line over a flat, low-alpha volt
 * area tint — no gradient), neutrals for everything else. No
 * amber/lime volume bars, no status colors — volume is not a
 * biomechanical verdict.
 */

/**
 * Line chart over time with min/mid/max axis labels on the left and
 * first/last date labels ("MMM d") below. Points are sorted by timestamp;
 * non-finite values are dropped. A single point renders as a centered dot,
 * and a flat series is padded so the line sits mid-chart.
 *
 * [valueLabel] formats axis values (defaults to a trimmed decimal);
 * callers should include the unit (e.g. "82.5 kg") so the axis is never
 * unitless. [zeroBaseline] anchors the axis at 0 — right for volume,
 * where a truncated axis would exaggerate small changes; strength /
 * bodyweight keep a fitted axis whose labels show the real range.
 */
@Composable
fun LineChart(
    points: List<ProgressMath.SeriesPoint>,
    modifier: Modifier = Modifier.fillMaxWidth().height(180.dp),
    lineColor: Color = GymColors.Primary,
    emptyText: String = "No data yet",
    valueLabel: (Double) -> String = { formatChartValue(it) },
    zeroBaseline: Boolean = false
) {
    val sorted = points
        .filter { it.value.isFinite() }
        .sortedBy { it.timestamp }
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
                style = MaterialTheme.typography.bodySmall,
                color = GymColors.Muted,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 16.dp)
            )
        }
        return
    }

    val rawMin = sorted.minOf { it.value }
    val rawMax = sorted.maxOf { it.value }
    val axisMin: Double
    val axisMax: Double
    if (zeroBaseline) {
        axisMin = minOf(0.0, rawMin)
        // Headroom above the peak; an all-zero series still gets an axis.
        axisMax = if (rawMax > axisMin) {
            rawMax + (rawMax - axisMin) * 0.08
        } else {
            axisMin + 1.0
        }
    } else {
        // Pad flat (or near-flat) series so the range is never zero, and
        // give real series breathing room so peaks don't sit on the
        // gridline. Axis labels always show the padded axis values.
        val pad = if (rawMax - rawMin < 1e-9) {
            max(1.0, abs(rawMax) * 0.05)
        } else {
            (rawMax - rawMin) * 0.06
        }
        axisMin = rawMin - pad
        axisMax = rawMax + pad
    }
    val axisMid = (axisMin + axisMax) / 2.0

    Column(modifier = modifier.fillMaxWidth().heightIn(min = 140.dp)) {
        Row(modifier = Modifier.fillMaxWidth().weight(1f)) {
            Column(
                modifier = Modifier
                    .width(68.dp)
                    .fillMaxHeight()
                    .padding(end = 8.dp, top = 2.dp, bottom = 2.dp),
                verticalArrangement = Arrangement.SpaceBetween,
                horizontalAlignment = Alignment.End
            ) {
                Text(
                    text = valueLabel(axisMax),
                    style = GymMono.XSmall,
                    color = GymColors.Muted,
                    maxLines = 1
                )
                Text(
                    text = valueLabel(axisMid),
                    style = GymMono.XSmall,
                    color = GymColors.Muted,
                    maxLines = 1
                )
                Text(
                    text = valueLabel(axisMin),
                    style = GymMono.XSmall,
                    color = GymColors.Muted,
                    maxLines = 1
                )
            }
            Canvas(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .semantics {
                        contentDescription = "Line chart, ${sorted.size} points, " +
                            "from ${valueLabel(sorted.first().value)} to " +
                            valueLabel(sorted.last().value)
                    }
            ) {
                val padLeft = 4.dp.toPx()
                val padRight = 8.dp.toPx()
                val padTop = 8.dp.toPx()
                val padBottom = 8.dp.toPx()
                val plotWidth = (size.width - padLeft - padRight).coerceAtLeast(1f)
                val plotHeight = (size.height - padTop - padBottom).coerceAtLeast(1f)
                val range = (axisMax - axisMin).takeIf { it > 0.0 && it.isFinite() } ?: 1.0
                val firstTime = sorted.first().timestamp
                val timeRange = sorted.last().timestamp - firstTime

                fun xFor(index: Int, point: ProgressMath.SeriesPoint): Float = when {
                    sorted.size == 1 -> padLeft + plotWidth / 2f
                    timeRange > 0L ->
                        padLeft + plotWidth *
                            ((point.timestamp - firstTime).toFloat() / timeRange.toFloat())
                    else -> padLeft + plotWidth * (index.toFloat() / (sorted.size - 1))
                }

                fun yFor(value: Double): Float =
                    padTop + plotHeight * (1f - ((value - axisMin) / range).toFloat())

                // Hairline gridlines at min / mid / max; no axis frame.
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
                    // Draw-in strokes only the measured segment up to
                    // the animated fraction; data and scale are
                    // untouched. Under it, a flat low-alpha tint of
                    // the series color (no gradient) fills to the
                    // axis, following the same animated endpoint.
                    val line = Path().apply {
                        moveTo(coords.first().x, coords.first().y)
                        coords.drop(1).forEach { lineTo(it.x, it.y) }
                    }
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
                            color = lineColor.copy(alpha = 0.10f)
                        )
                    }
                    val segment = Path()
                    measure.getSegment(0f, measure.length * progress, segment)
                    drawPath(
                        path = segment,
                        color = lineColor,
                        style = Stroke(
                            width = 2.dp.toPx(),
                            cap = StrokeCap.Round,
                            join = StrokeJoin.Round
                        )
                    )
                }

                // History points are neutral; only the latest point
                // carries the series color. It pops in as the line
                // reaches it; history dots appear as the line passes.
                val dotRadius = 2.dp.toPx()
                coords.forEachIndexed { index, center ->
                    if (index == coords.lastIndex) {
                        val endScale = if (coords.size == 1) {
                            progress
                        } else {
                            ((progress - 0.8f) / 0.2f).coerceIn(0f, 1f)
                        }
                        if (endScale > 0f) {
                            drawCircle(
                                color = GymColors.SurfaceContainer,
                                radius = 6.dp.toPx() * endScale,
                                center = center
                            )
                            drawCircle(
                                color = lineColor,
                                radius = 4.dp.toPx() * endScale,
                                center = center
                            )
                        }
                    } else if (coords.size <= 40 &&
                        index.toFloat() / coords.lastIndex <= progress
                    ) {
                        drawCircle(color = GymColors.Muted, radius = dotRadius, center = center)
                    }
                }
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 68.dp, top = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (sorted.size == 1) {
                Spacer(Modifier.weight(1f))
                Text(
                    text = formatChartDate(sorted.first().timestamp),
                    style = GymMono.XSmall,
                    color = GymColors.Muted,
                    maxLines = 1
                )
                Spacer(Modifier.weight(1f))
            } else {
                Text(
                    text = formatChartDate(
                        sorted.first().timestamp,
                        sorted.first().timestamp,
                        sorted.last().timestamp
                    ),
                    style = GymMono.XSmall,
                    color = GymColors.Muted,
                    maxLines = 1
                )
                Spacer(Modifier.weight(1f))
                Text(
                    text = formatChartDate(
                        sorted.last().timestamp,
                        sorted.first().timestamp,
                        sorted.last().timestamp
                    ),
                    style = GymMono.XSmall,
                    color = GymColors.Muted,
                    maxLines = 1
                )
            }
        }
    }
}

/**
 * Horizontal bars of weekly sets per muscle against each muscle's target
 * range, shown as a raised band behind the bar. Bars are neutral and
 * the band is a surface step with outline ticks: below/above target is
 * read from the bar against the band and the set count, not from
 * amber/lime status color. Rows keep the caller's order.
 */
@Composable
fun MuscleBarChart(
    weeks: List<ProgressMath.MuscleWeek>,
    modifier: Modifier = Modifier
) {
    val reducedMotion = rememberReducedMotion()
    val barProgress = remember { Animatable(if (reducedMotion) 1f else 0f) }
    LaunchedEffect(weeks, reducedMotion) {
        if (reducedMotion) {
            barProgress.snapTo(1f)
        } else {
            barProgress.snapTo(0f)
            barProgress.animateTo(
                1f,
                tween(600, easing = GymMotion.EaseSurfaceEnter)
            )
        }
    }
    if (weeks.isEmpty()) {
        Box(
            modifier = modifier
                .fillMaxWidth()
                .heightIn(min = 72.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "No sets logged this week yet.",
                style = MaterialTheme.typography.bodySmall,
                color = GymColors.Muted,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 16.dp)
            )
        }
        return
    }

    val targetMaxOverall = weeks.maxOf { it.targetMax }.coerceAtLeast(1)
    val maxSets = weeks.maxOf { it.sets }.coerceAtLeast(0)
    // Headroom so the target band and the longest bar never touch the edge.
    val scaleMax = max(targetMaxOverall * 1.15, maxSets * 1.08).coerceAtLeast(1.0)

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        weeks.forEach { week ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = week.muscle,
                    style = MaterialTheme.typography.bodySmall,
                    color = GymColors.OnSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.width(92.dp)
                )
                Canvas(
                    modifier = Modifier
                        .weight(1f)
                        .height(24.dp)
                        .semantics {
                            contentDescription = "${week.muscle}: ${week.sets} sets, " +
                                "target ${week.targetMin} to ${week.targetMax}"
                        }
                ) {
                    val trackHeight = 12.dp.toPx()
                    val trackTop = (size.height - trackHeight) / 2f
                    val corner = CornerRadius(trackHeight / 2f, trackHeight / 2f)
                    fun xFor(sets: Double): Float =
                        (size.width * (sets / scaleMax)).toFloat().coerceIn(0f, size.width)

                    // Track.
                    drawRoundRect(
                        color = GymColors.Raised,
                        topLeft = Offset(0f, trackTop),
                        size = Size(size.width, trackHeight),
                        cornerRadius = corner
                    )
                    // Target band.
                    val bandLeft = xFor(week.targetMin.toDouble())
                    val bandRight = xFor(week.targetMax.toDouble())
                    if (bandRight > bandLeft) {
                        drawRect(
                            color = GymColors.Hairline,
                            topLeft = Offset(bandLeft, trackTop - 4.dp.toPx()),
                            size = Size(bandRight - bandLeft, trackHeight + 8.dp.toPx())
                        )
                        listOf(bandLeft, bandRight).forEach { x ->
                            drawLine(
                                color = GymColors.Outline,
                                start = Offset(x, trackTop - 4.dp.toPx()),
                                end = Offset(x, trackTop + trackHeight + 4.dp.toPx()),
                                strokeWidth = 1.5.dp.toPx(),
                                cap = StrokeCap.Round
                            )
                        }
                    }
                    // Sets bar: neutral in every state.
                    if (week.sets > 0) {
                        val barWidth = max(
                            xFor(week.sets.toDouble()) * barProgress.value,
                            trackHeight * barProgress.value
                        )
                        drawRoundRect(
                            color = GymColors.Muted,
                            topLeft = Offset(0f, trackTop),
                            size = Size(barWidth, trackHeight),
                            cornerRadius = corner
                        )
                    }
                }
                Text(
                    text = if (week.sets == 1) "1 set" else "${week.sets} sets",
                    style = GymMono.Small,
                    color = GymColors.Muted,
                    textAlign = TextAlign.End,
                    maxLines = 1,
                    modifier = Modifier.width(64.dp)
                )
            }
        }

        val uniformTarget = weeks.all {
            it.targetMin == weeks.first().targetMin &&
                it.targetMax == weeks.first().targetMax
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 100.dp, top = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .width(12.dp)
                    .height(8.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(GymColors.Hairline)
                    .border(1.dp, GymColors.Outline, RoundedCornerShape(2.dp))
            )
            Text(
                text = if (uniformTarget) {
                    "Target ${weeks.first().targetMin}–${weeks.first().targetMax} sets"
                } else {
                    "Shaded band = target range"
                },
                style = GymMono.XSmall,
                color = GymColors.Muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

data class BarPoint(
    val label: String,
    val value: Double,
    /** The in-progress period: drawn in the accent colour. */
    val highlighted: Boolean = false
)

/**
 * Zero-baseline bars for weekly totals. Every period gets a bar slot —
 * a zero week is an empty slot with a "0" label, never skipped — and
 * each bar carries its value, so the chart needs no y-axis guessing.
 * [valueLabel] formats the value above each bar (include no unit; the
 * caller captions the unit once). Quiet palette like the rest of this
 * file: history bars are neutral, volt marks only the in-progress
 * period's bar — its labels stay neutral-strong, never volt text.
 */
@Composable
fun WeeklyBarChart(
    bars: List<BarPoint>,
    modifier: Modifier = Modifier,
    valueLabel: (Double) -> String = { formatChartValue(it) }
) {
    if (bars.isEmpty()) return
    val maxValue = bars.maxOf { it.value }.coerceAtLeast(0.0)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .semantics {
                contentDescription = bars.joinToString(", ") {
                    "${it.label}: ${valueLabel(it.value)}"
                }
            },
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.Bottom
    ) {
        bars.forEach { bar ->
            Column(
                modifier = Modifier.weight(1f),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = valueLabel(bar.value),
                    style = GymMono.XSmall,
                    color = if (bar.highlighted) {
                        GymColors.OnSurface
                    } else {
                        GymColors.Muted
                    },
                    maxLines = 1
                )
                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(96.dp)
                ) {
                    val barWidth = (size.width * 0.72f).coerceAtLeast(4f)
                    val left = (size.width - barWidth) / 2f
                    val fraction = if (maxValue > 0.0) {
                        (bar.value / maxValue).toFloat().coerceIn(0f, 1f)
                    } else {
                        0f
                    }
                    val barHeight = size.height * fraction
                    val corner = CornerRadius(4.dp.toPx(), 4.dp.toPx())
                    if (barHeight > 0f) {
                        drawRoundRect(
                            color = if (bar.highlighted) {
                                GymColors.Primary
                            } else {
                                GymColors.Muted
                            },
                            topLeft = Offset(left, size.height - barHeight),
                            size = Size(barWidth, barHeight),
                            cornerRadius = corner
                        )
                    }
                    // Baseline tick so zero weeks still read as a slot.
                    drawLine(
                        color = GymColors.Outline,
                        start = Offset(left, size.height - 0.5.dp.toPx()),
                        end = Offset(left + barWidth, size.height - 0.5.dp.toPx()),
                        strokeWidth = 1.dp.toPx()
                    )
                }
                Text(
                    text = bar.label,
                    style = GymMono.XSmall,
                    color = if (bar.highlighted) {
                        GymColors.OnSurface
                    } else {
                        GymColors.Muted
                    },
                    maxLines = 1,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

/** 1240.0 -> "1,240"; 102.5 -> "102.5"; 80.0 -> "80". */
private fun formatChartValue(value: Double): String = when {
    !value.isFinite() -> "—"
    abs(value) >= 1000.0 -> String.format(Locale.US, "%,.0f", value)
    abs(value) >= 100.0 -> String.format(Locale.US, "%.0f", value)
    value == value.toLong().toDouble() -> value.toLong().toString()
    else -> String.format(Locale.US, "%.1f", value)
}

private fun formatChartDate(epochMillis: Long): String =
    SimpleDateFormat("MMM d", Locale.US).format(Date(epochMillis))

/**
 * Axis date for a series spanning [firstMillis]..[lastMillis]: adds the
 * year when the range is long enough that "Mar 4" alone would be
 * ambiguous (multi-year history).
 */
private fun formatChartDate(
    epochMillis: Long,
    firstMillis: Long,
    lastMillis: Long
): String {
    val pattern = if (lastMillis - firstMillis > 270L * 24 * 60 * 60 * 1000) {
        "MMM d, yyyy"
    } else {
        "MMM d"
    }
    return SimpleDateFormat(pattern, Locale.US).format(Date(epochMillis))
}
