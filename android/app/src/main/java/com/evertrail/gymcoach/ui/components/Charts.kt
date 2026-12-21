package com.evertrail.gymcoach.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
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
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max

/**
 * Dependency-free charts for the Progress tab (Batch 5), drawn with Compose
 * Canvas only. Both charts tolerate empty, single-point and flat series
 * without producing NaN coordinates.
 */

/**
 * Line chart over time with min/mid/max axis labels on the left and
 * first/last date labels ("MMM d") below. Points are sorted by timestamp;
 * non-finite values are dropped. A single point renders as a centered dot,
 * and a flat series is padded so the line sits mid-chart.
 *
 * [valueLabel] formats axis values (defaults to a trimmed decimal).
 */
@Composable
fun LineChart(
    points: List<ProgressMath.SeriesPoint>,
    modifier: Modifier = Modifier.fillMaxWidth().height(180.dp),
    lineColor: Color = GymColors.Primary,
    emptyText: String = "No data yet",
    valueLabel: (Double) -> String = { formatChartValue(it) }
) {
    val sorted = points
        .filter { it.value.isFinite() }
        .sortedBy { it.timestamp }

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
                color = GymColors.OnSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 16.dp)
            )
        }
        return
    }

    val rawMin = sorted.minOf { it.value }
    val rawMax = sorted.maxOf { it.value }
    // Pad flat (or near-flat) series so the range is never zero.
    val pad = if (rawMax - rawMin < 1e-9) max(1.0, abs(rawMax) * 0.05) else 0.0
    val axisMin = rawMin - pad
    val axisMax = rawMax + pad
    val axisMid = (axisMin + axisMax) / 2.0

    Column(modifier = modifier.fillMaxWidth().heightIn(min = 140.dp)) {
        Row(modifier = Modifier.fillMaxWidth().weight(1f)) {
            Column(
                modifier = Modifier
                    .width(54.dp)
                    .fillMaxHeight()
                    .padding(end = 8.dp, top = 2.dp, bottom = 2.dp),
                verticalArrangement = Arrangement.SpaceBetween,
                horizontalAlignment = Alignment.End
            ) {
                Text(
                    text = valueLabel(axisMax),
                    style = GymMono.XSmall,
                    color = GymColors.OnSurfaceVariant,
                    maxLines = 1
                )
                Text(
                    text = valueLabel(axisMid),
                    style = GymMono.XSmall,
                    color = GymColors.OnSurfaceVariant,
                    maxLines = 1
                )
                Text(
                    text = valueLabel(axisMin),
                    style = GymMono.XSmall,
                    color = GymColors.OnSurfaceVariant,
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
                val padLeft = 6.dp.toPx()
                val padRight = 10.dp.toPx()
                val padTop = 10.dp.toPx()
                val padBottom = 10.dp.toPx()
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

                // Gridlines at min / mid / max.
                listOf(axisMin, axisMid, axisMax).forEach { value ->
                    val y = yFor(value)
                    drawLine(
                        color = GymColors.OutlineVariant.copy(alpha = 0.7f),
                        start = Offset(padLeft, y),
                        end = Offset(padLeft + plotWidth, y),
                        strokeWidth = 1.dp.toPx()
                    )
                }
                // Axes.
                drawLine(
                    color = GymColors.Outline,
                    start = Offset(padLeft, padTop),
                    end = Offset(padLeft, padTop + plotHeight),
                    strokeWidth = 1.dp.toPx()
                )
                drawLine(
                    color = GymColors.Outline,
                    start = Offset(padLeft, padTop + plotHeight),
                    end = Offset(padLeft + plotWidth, padTop + plotHeight),
                    strokeWidth = 1.dp.toPx()
                )

                val coords = sorted.mapIndexed { index, point ->
                    Offset(xFor(index, point), yFor(point.value))
                }

                if (coords.size > 1) {
                    val area = Path().apply {
                        moveTo(coords.first().x, padTop + plotHeight)
                        coords.forEach { lineTo(it.x, it.y) }
                        lineTo(coords.last().x, padTop + plotHeight)
                        close()
                    }
                    drawPath(area, color = lineColor.copy(alpha = 0.12f))

                    val line = Path().apply {
                        moveTo(coords.first().x, coords.first().y)
                        coords.drop(1).forEach { lineTo(it.x, it.y) }
                    }
                    drawPath(
                        path = line,
                        color = lineColor,
                        style = Stroke(
                            width = 2.5.dp.toPx(),
                            cap = StrokeCap.Round,
                            join = StrokeJoin.Round
                        )
                    )
                }

                val dotRadius = if (coords.size > 40) 2.dp.toPx() else 3.5.dp.toPx()
                coords.forEachIndexed { index, center ->
                    if (index == coords.lastIndex) {
                        drawCircle(
                            color = GymColors.SurfaceContainer,
                            radius = 6.dp.toPx(),
                            center = center
                        )
                        drawCircle(
                            color = lineColor,
                            radius = 4.5.dp.toPx(),
                            center = center
                        )
                    } else {
                        drawCircle(color = lineColor, radius = dotRadius, center = center)
                    }
                }
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 54.dp, top = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (sorted.size == 1) {
                Spacer(Modifier.weight(1f))
                Text(
                    text = formatChartDate(sorted.first().timestamp),
                    style = GymMono.XSmall,
                    color = GymColors.OnSurfaceVariant,
                    maxLines = 1
                )
                Spacer(Modifier.weight(1f))
            } else {
                Text(
                    text = formatChartDate(sorted.first().timestamp),
                    style = GymMono.XSmall,
                    color = GymColors.OnSurfaceVariant,
                    maxLines = 1
                )
                Spacer(Modifier.weight(1f))
                Text(
                    text = formatChartDate(sorted.last().timestamp),
                    style = GymMono.XSmall,
                    color = GymColors.OnSurfaceVariant,
                    maxLines = 1
                )
            }
        }
    }
}

/**
 * Horizontal bars of weekly sets per muscle against each muscle's target
 * range, shown as a shaded band behind the bar. Bars below target are
 * amber, inside the band primary, above it secondary. Rows keep the
 * caller's order.
 */
@Composable
fun MuscleBarChart(
    weeks: List<ProgressMath.MuscleWeek>,
    modifier: Modifier = Modifier
) {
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
                color = GymColors.OnSurfaceVariant,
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
                        color = GymColors.SurfaceContainerHighest,
                        topLeft = Offset(0f, trackTop),
                        size = Size(size.width, trackHeight),
                        cornerRadius = corner
                    )
                    // Target band.
                    val bandLeft = xFor(week.targetMin.toDouble())
                    val bandRight = xFor(week.targetMax.toDouble())
                    if (bandRight > bandLeft) {
                        drawRect(
                            color = GymColors.Primary.copy(alpha = 0.22f),
                            topLeft = Offset(bandLeft, trackTop - 3.dp.toPx()),
                            size = Size(bandRight - bandLeft, trackHeight + 6.dp.toPx())
                        )
                        listOf(bandLeft, bandRight).forEach { x ->
                            drawLine(
                                color = GymColors.Primary.copy(alpha = 0.85f),
                                start = Offset(x, trackTop - 4.dp.toPx()),
                                end = Offset(x, trackTop + trackHeight + 4.dp.toPx()),
                                strokeWidth = 1.5.dp.toPx(),
                                cap = StrokeCap.Round
                            )
                        }
                    }
                    // Sets bar.
                    if (week.sets > 0) {
                        val barColor = when {
                            week.sets < week.targetMin -> GymColors.Warning
                            week.sets > week.targetMax -> GymColors.Secondary
                            else -> GymColors.Primary
                        }
                        val barWidth = max(xFor(week.sets.toDouble()), trackHeight)
                        drawRoundRect(
                            color = barColor,
                            topLeft = Offset(0f, trackTop),
                            size = Size(barWidth, trackHeight),
                            cornerRadius = corner
                        )
                    }
                }
                Text(
                    text = if (week.sets == 1) "1 set" else "${week.sets} sets",
                    style = GymMono.Small,
                    color = GymColors.OnSurfaceVariant,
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
                .padding(start = 100.dp, top = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Box(
                modifier = Modifier
                    .width(14.dp)
                    .height(8.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(GymColors.Primary.copy(alpha = 0.25f))
                    .border(1.dp, GymColors.Primary.copy(alpha = 0.85f), RoundedCornerShape(2.dp))
            )
            Text(
                text = if (uniformTarget) {
                    "Target ${weeks.first().targetMin}–${weeks.first().targetMax} sets"
                } else {
                    "Shaded band = target range"
                },
                style = GymMono.XSmall,
                color = GymColors.OnSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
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
