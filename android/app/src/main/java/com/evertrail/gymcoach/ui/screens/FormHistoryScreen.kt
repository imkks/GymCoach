package com.evertrail.gymcoach.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.evertrail.gymcoach.data.FormAnalysisEntity
import com.evertrail.gymcoach.feature.form.FormHistoryUiState
import com.evertrail.gymcoach.ui.components.*
import com.evertrail.gymcoach.ui.theme.GymColors
import com.evertrail.gymcoach.ui.theme.GymMono
import com.evertrail.gymcoach.ui.theme.GymStatus
import com.evertrail.gymcoach.ui.theme.GymTokens
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Form history for one exercise (Batch 4). Stateless like
 * [ExerciseDetailScreen]: the caller owns the
 * `feature.form.FormHistoryViewModel`, collects its state, and handles
 * navigation. [onStartFormCheck], when supplied, is offered from the
 * empty state so a first check is one tap away.
 */
@Composable
fun FormHistoryScreen(
    state: FormHistoryUiState,
    exerciseName: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    onStartFormCheck: (() -> Unit)? = null
) {
    val summary = state.summary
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
        // Top bar: back
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            GymIconCircleButton(
                icon = GymIcons.ArrowBack,
                contentDescription = "Back",
                onClick = onBack,
                size = 48.dp
            )
            TelemetryLabel(text = "Form AI · on-device")
            Spacer(Modifier.size(48.dp))
        }

        // Title block
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            TelemetryLabel(text = "AI biomechanical score")
            Text(
                text = "Form history",
                style = MaterialTheme.typography.displayMedium,
                color = GymColors.OnSurface
            )
            val subtitle = listOf(
                exerciseName,
                when {
                    state.isLoading -> ""
                    summary.count == 1 -> "1 form check"
                    summary.count > 1 -> "${summary.count} form checks"
                    else -> ""
                }
            ).filter { it.isNotBlank() }.joinToString(" • ")
            if (subtitle.isNotBlank()) {
                Text(
                    text = subtitle,
                    style = GymMono.Small,
                    color = GymColors.OnSurfaceVariant
                )
            }
        }

        when {
            state.isLoading && state.analyses.isEmpty() -> {
                GymCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.Center
                    ) {
                        CircularProgressIndicator(
                            color = GymColors.Primary,
                            modifier = Modifier.size(28.dp)
                        )
                    }
                    Text(
                        text = "Loading your form checks…",
                        style = MaterialTheme.typography.bodySmall,
                        color = GymColors.OnSurfaceVariant,
                        modifier = Modifier.align(Alignment.CenterHorizontally)
                    )
                }
            }
            state.analyses.isEmpty() -> {
                FormHistoryEmptyState(onStartFormCheck = onStartFormCheck)
            }
            else -> {
                // Summary stats: glanceable StatBlocks, 2x2.
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        FormStatBox(
                            label = "Latest",
                            value = formScoreText(summary.latestScore),
                            unit = "/ 100",
                            valueColor = scoreAccentColor(summary.latestScore?.toInt()),
                            modifier = Modifier.weight(1f)
                        )
                        FormStatBox(
                            label = "Best",
                            value = formScoreText(summary.bestScore),
                            unit = "/ 100",
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        FormStatBox(
                            label = "Average",
                            value = formScoreText(summary.averageScore),
                            unit = "/ 100",
                            modifier = Modifier.weight(1f)
                        )
                        FormStatBox(
                            label = "Trend",
                            value = formTrendText(summary.trendDelta),
                            unit = "pts",
                            valueColor = formTrendColor(summary.trendDelta),
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                // Recurring fault callout
                val recurringFault = summary.recurringFault?.takeIf { it.isNotBlank() }
                if (recurringFault != null && summary.recurringFaultCount >= 2) {
                    StatusBanner(
                        text = "\"${prettyFormFault(recurringFault)}\" was flagged in " +
                            "${summary.recurringFaultCount} of ${summary.count} checks. " +
                            "Make it the one thing you cue on your next set.",
                        tone = BannerTone.WARNING,
                        title = "Recurring fault",
                        icon = GymIcons.Warning
                    )
                }

                // Score trend
                FormScoreTrendCard(analyses = state.analyses)

                // Past analyses, newest first
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SectionHeader(title = "Past checks")
                    state.analyses.forEach { analysis ->
                        FormAnalysisRow(analysis = analysis)
                    }
                }
            }
        }
    }
}

@Composable
private fun FormHistoryEmptyState(onStartFormCheck: (() -> Unit)?) {
    EmptyState(
        title = "No form checks yet",
        body = "Record a set on camera and GymCoach scores every rep, flags " +
            "form faults, and saves the result here so you can watch your " +
            "score trend over time. Start one from \u201cStart form check\u201d on the " +
            "exercise page, or attach a form check to a set during a " +
            "workout — follow the camera setup guide on the exercise page " +
            "so the scoring can see your whole body.",
        icon = GymIcons.Videocam,
        telemetryLabel = "NO CHECKS YET",
        actionLabel = if (onStartFormCheck != null) "Start form check" else null,
        onAction = onStartFormCheck
    )
}

@Composable
private fun FormStatBox(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    unit: String? = null,
    valueColor: Color = GymColors.OnSurface
) {
    Box(
        modifier = modifier
            .clip(GymTokens.Shape.Medium)
            .background(GymColors.SurfaceContainer)
            .border(1.dp, GymColors.OutlineVariant, GymTokens.Shape.Medium)
            .padding(horizontal = 14.dp, vertical = 12.dp)
    ) {
        StatBlock(
            label = label,
            value = value,
            unit = unit,
            accentColor = valueColor,
            compact = true
        )
    }
}

/**
 * Bar chart of the most recent scored checks, oldest on the left. Plain
 * Compose layout — no chart dependency. Unscored analyses are left out;
 * they still appear in the list below.
 */
@Composable
private fun FormScoreTrendCard(analyses: List<FormAnalysisEntity>) {
    // analyses arrive newest-first; chart reads oldest → newest.
    val scored = analyses.filter { it.score != null }.reversed().takeLast(MAX_TREND_BARS)
    GymCard {
        SectionHeader(title = "Score trend")
        if (scored.isEmpty()) {
            Text(
                text = "None of these checks produced a score, so there's no " +
                    "trend to show yet. A clearer camera angle usually fixes that.",
                style = MaterialTheme.typography.bodySmall,
                color = GymColors.OnSurfaceVariant
            )
            return@GymCard
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(TREND_CHART_HEIGHT),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.Bottom
        ) {
            scored.forEachIndexed { index, analysis ->
                val score = (analysis.score ?: 0).coerceIn(0, 100)
                val isLatest = index == scored.lastIndex
                val barColor = scoreAccentColor(score)
                    .copy(alpha = if (isLatest) 1f else 0.6f)
                Column(
                    modifier = Modifier.weight(1f),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Bottom
                ) {
                    Text(
                        text = score.toString(),
                        style = GymMono.XSmall.copy(
                            fontWeight = if (isLatest) FontWeight.Bold else FontWeight.Medium
                        ),
                        color = if (isLatest) GymColors.OnSurface else GymColors.OnSurfaceVariant,
                        maxLines = 1
                    )
                    Spacer(Modifier.height(4.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height((TREND_BAR_MAX_HEIGHT.value * score / 100f).dp.coerceAtLeast(4.dp))
                            .clip(RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp))
                            .background(barColor)
                    )
                }
            }
        }
        HorizontalDivider(thickness = 1.dp, color = GymColors.OutlineVariant)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = formatFormDateShort(scored.first().createdAt),
                style = GymMono.XSmall,
                color = GymColors.OnSurfaceVariant
            )
            Text(
                text = if (scored.size == 1) {
                    "Record another check to start a trend"
                } else {
                    "Last ${scored.size} scored checks • newest on the right"
                },
                style = MaterialTheme.typography.bodySmall,
                color = GymColors.OnSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 8.dp)
            )
            Text(
                text = formatFormDateShort(scored.last().createdAt),
                style = GymMono.XSmall,
                color = GymColors.OnSurfaceVariant
            )
        }
    }
}

@Composable
private fun FormAnalysisRow(analysis: FormAnalysisEntity) {
    GymCard(contentPadding = PaddingValues(14.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            ScoreRing(score = analysis.score, size = 52.dp, strokeWidth = 5.dp)
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = formatFormDateTime(analysis.createdAt),
                    style = MaterialTheme.typography.titleMedium,
                    color = GymColors.OnSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val meta = listOf(
                    if (analysis.repCount > 0) {
                        if (analysis.repCount == 1) "1 rep" else "${analysis.repCount} reps"
                    } else "",
                    prettyFormSource(analysis.source),
                    analysis.confidence?.let {
                        "${(it.coerceIn(0.0, 1.0) * 100).roundToInt()}% confidence"
                    } ?: ""
                ).filter { it.isNotBlank() }.joinToString(" • ")
                if (meta.isNotBlank()) {
                    Text(
                        text = meta.uppercase(),
                        style = GymMono.XSmall,
                        color = GymColors.OnSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                val topFault = analysis.topFault?.takeIf { it.isNotBlank() }
                if (topFault != null) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        StatusChip(status = GymStatus.WARN, label = "Top fault")
                        Text(
                            text = prettyFormFault(topFault),
                            style = MaterialTheme.typography.bodySmall,
                            color = GymColors.OnSurface
                        )
                    }
                }
                if (analysis.setEntryId != null) {
                    Row(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(GymColors.PrimaryContainer)
                            .padding(horizontal = 9.dp, vertical = 3.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            imageVector = GymIcons.CheckCircle,
                            contentDescription = null,
                            tint = GymColors.OnPrimaryContainer,
                            modifier = Modifier.size(13.dp)
                        )
                        Text(
                            text = "LINKED TO LOGGED SET",
                            style = GymMono.XSmall.copy(fontWeight = FontWeight.Bold),
                            color = GymColors.OnPrimaryContainer,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}

private const val MAX_TREND_BARS = 12
private val TREND_CHART_HEIGHT = 132.dp
private val TREND_BAR_MAX_HEIGHT = 96.dp

private fun formatFormDateTime(epochMillis: Long): String =
    SimpleDateFormat("d MMM yyyy • HH:mm", Locale.US).format(Date(epochMillis))

private fun formatFormDateShort(epochMillis: Long): String =
    SimpleDateFormat("d MMM", Locale.US).format(Date(epochMillis))

private fun prettyFormSource(raw: String): String = when (raw.trim().lowercase()) {
    "live" -> "Live camera"
    "upload" -> "Video upload"
    "custom" -> "Custom"
    else -> raw.trim().replace('_', ' ')
        .replaceFirstChar { it.uppercaseChar() }
}

/**
 * Fault labels may arrive as trainer keys ("knee_valgus") or ready-made
 * sentences; normalize the key form and leave sentences readable.
 * Shared with [ExerciseDetailScreen]'s form history row.
 */
internal fun prettyFormFault(raw: String): String =
    raw.trim().replace('_', ' ')
        .replaceFirstChar { it.uppercaseChar() }

/**
 * Score values are shown as whole points. Accepts any [Number] so callers
 * can pass Int scores and a Double average alike.
 */
internal fun formScoreText(value: Number?): String =
    value?.let { it.toDouble().roundToInt().toString() } ?: "--"

/** Signed trend in points, e.g. "+6" / "-3" / "0"; "--" when unknown. */
internal fun formTrendText(value: Number?): String = when {
    value == null -> "--"
    value.toDouble() > 0.0 -> "+${value.toDouble().roundToInt()}"
    else -> value.toDouble().roundToInt().toString()
}

internal fun formTrendColor(value: Number?): Color = when {
    value == null -> GymColors.OnSurfaceVariant
    value.toDouble() > 0.0 -> GymColors.Primary
    // A dip is information, not a fault verdict: muted, never crimson.
    else -> GymColors.OnSurfaceVariant
}
