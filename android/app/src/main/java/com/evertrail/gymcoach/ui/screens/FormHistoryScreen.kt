package com.evertrail.gymcoach.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.evertrail.gymcoach.data.FormAnalysisEntity
import com.evertrail.gymcoach.feature.form.FormHistoryUiState
import com.evertrail.gymcoach.reference.StandardGate
import com.evertrail.gymcoach.ui.components.EmptyState
import com.evertrail.gymcoach.ui.components.GymGroupedCard
import com.evertrail.gymcoach.ui.components.GymIconChip
import com.evertrail.gymcoach.ui.components.GymIconCircleButton
import com.evertrail.gymcoach.ui.components.GymIcons
import com.evertrail.gymcoach.ui.components.GymMenuAction
import com.evertrail.gymcoach.ui.components.GymOverflowButton
import com.evertrail.gymcoach.ui.components.scoreAccentColor
import com.evertrail.gymcoach.ui.theme.GymColors
import com.evertrail.gymcoach.ui.theme.GymMono
import com.evertrail.gymcoach.ui.theme.GymTokens
import com.evertrail.gymcoach.ui.theme.tabular
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Form history for one exercise (final design): fixed header, scrolling
 * content — recurring fault first in a grouped hero card, neutral
 * score trend in a card, then grouped divider rows with
 * limited-check qualifiers from the real gate.
 * Stateless: the caller owns the `feature.form.FormHistoryViewModel`.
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
    val gate = rememberCoachGate(
        exerciseKey = state.analyses.firstOrNull()?.exerciseKey,
        exerciseId = state.analyses.firstOrNull()?.exerciseId
    )
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(GymColors.Background)
    ) {
        // Fixed header: back, title, overflow.
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            GymIconCircleButton(
                icon = GymIcons.ArrowBack,
                contentDescription = "Back",
                onClick = onBack,
                size = 48.dp,
                containerColor = GymColors.Background
            )
            Text(
                text = "Form history",
                style = MaterialTheme.typography.titleLarge,
                color = GymColors.OnSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
                textAlign = androidx.compose.ui.text.style.TextAlign.Center
            )
            if (onStartFormCheck != null) {
                GymOverflowButton(
                    contentDescription = "More form history options",
                    containerColor = GymColors.Background,
                    actions = listOf(
                        GymMenuAction("Start form check", onStartFormCheck)
                    )
                )
            } else {
                Spacer(Modifier.size(48.dp))
            }
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = GymTokens.Spacing.ScreenPadding)
                .padding(top = 12.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            when {
                state.isLoading && state.analyses.isEmpty() -> {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        CircularProgressIndicator(
                            color = GymColors.Primary,
                            modifier = Modifier.size(28.dp)
                        )
                        Text(
                            text = "Loading your form checks…",
                            style = MaterialTheme.typography.bodyMedium,
                            color = GymColors.OnSurfaceVariant
                        )
                    }
                }
                state.analyses.isEmpty() -> {
                    FormHistoryEmptyState(onStartFormCheck = onStartFormCheck)
                }
                else -> {
                    // Recurring fault first: the one thing to cue,
                    // in the grouped hero card with the gate line.
                    val recurringFault = summary.recurringFault?.takeIf { it.isNotBlank() }
                    GymGroupedCard {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                    GymIconChip(icon = GymIcons.Videocam)
                    if (recurringFault != null && summary.recurringFaultCount >= 2) {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = prettyFormFault(recurringFault),
                                style = MaterialTheme.typography.displaySmall.copy(
                                    fontWeight = FontWeight.Bold, lineHeight = 34.sp
                                ),
                                color = GymColors.OnSurface
                            )
                            Text(
                                text = "Seen in ${summary.recurringFaultCount} of your " +
                                    "last ${summary.count} ${exerciseName.lowercase()} checks",
                                style = MaterialTheme.typography.bodyMedium,
                                color = GymColors.OnSurfaceVariant
                            )
                        }
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = exerciseName,
                                style = MaterialTheme.typography.displaySmall.copy(
                                    fontWeight = FontWeight.Bold, lineHeight = 34.sp
                                ),
                                color = GymColors.OnSurface
                            )
                            Text(
                                text = if (summary.count == 1) "1 form check"
                                else "${summary.count} form checks",
                                style = MaterialTheme.typography.bodyMedium,
                                color = GymColors.OnSurfaceVariant
                            )
                        }
                    }
                    Text(
                        text = coachGateQualifier(gate),
                        style = MaterialTheme.typography.bodyMedium,
                        color = GymColors.OnSurfaceVariant
                    )
                    }
                    }

                    GymGroupedCard {
                        Column(modifier = Modifier.padding(16.dp)) {
                            FormScoreTrend(
                                analyses = state.analyses,
                                trendDelta = summary.trendDelta
                            )
                        }
                    }

                    // Past checks, newest first, grouped divider rows.
                    GymGroupedCard {
                        state.analyses.forEachIndexed { index, analysis ->
                            if (index > 0) {
                                HorizontalDivider(
                                    thickness = 1.dp,
                                    color = GymColors.OutlineVariant
                                )
                            }
                            FormAnalysisRow(
                                analysis = analysis,
                                exerciseName = exerciseName,
                                gate = gate
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Neutral score trend: muted line over the most recent scored checks
 * (oldest left), latest score labelled. A dip is information, not a
 * fault verdict, so nothing here is status-coloured.
 */
@Composable
private fun FormScoreTrend(analyses: List<FormAnalysisEntity>, trendDelta: Int?) {
    val scored = analyses.filter { it.score != null }.reversed().takeLast(MAX_TREND_POINTS)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (scored.isEmpty()) {
            Text(
                text = "None of these checks produced a score, so there's no " +
                    "trend to show yet. A clearer camera angle usually fixes that.",
                style = MaterialTheme.typography.bodyMedium,
                color = GymColors.OnSurfaceVariant
            )
            return@Column
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = if (trendDelta == null) "Score trend"
                else "Score trend · ${formTrendText(trendDelta)} pts",
                style = MaterialTheme.typography.bodyMedium,
                color = GymColors.OnSurfaceVariant
            )
            Text(
                text = scored.last().score.toString(),
                style = GymMono.Small.copy(fontWeight = FontWeight.SemiBold).tabular(),
                color = GymColors.OnSurface
            )
        }
        val lineColor = GymColors.OnSurfaceVariant
        val dotColor = GymColors.Primary
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(96.dp)
        ) {
            if (scored.size == 1) {
                drawCircle(
                    color = dotColor,
                    radius = 6f,
                    center = Offset(size.width / 2f, size.height / 2f)
                )
                return@Canvas
            }
            val stepX = size.width / (scored.size - 1)
            fun point(index: Int, score: Int): Offset {
                val y = size.height - (score.coerceIn(0, 100) / 100f) * size.height
                return Offset(index * stepX, y.coerceIn(6f, size.height - 6f))
            }
            val path = Path()
            scored.forEachIndexed { index, analysis ->
                val pt = point(index, analysis.score ?: 0)
                if (index == 0) path.moveTo(pt.x, pt.y) else path.lineTo(pt.x, pt.y)
            }
            drawPath(
                path = path,
                color = lineColor,
                style = Stroke(width = 4f, cap = StrokeCap.Round)
            )
            drawCircle(
                color = dotColor,
                radius = 7f,
                center = point(scored.lastIndex, scored.last().score ?: 0)
            )
        }
        HorizontalDivider(thickness = 1.dp, color = GymColors.OutlineVariant)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = formatFormDateShort(scored.first().createdAt),
                style = MaterialTheme.typography.bodySmall,
                color = GymColors.OnSurfaceVariant
            )
            Text(
                text = formatFormDateShort(scored.last().createdAt),
                style = MaterialTheme.typography.bodySmall,
                color = GymColors.OnSurfaceVariant
            )
        }
    }
}

@Composable
private fun FormAnalysisRow(
    analysis: FormAnalysisEntity,
    exerciseName: String,
    gate: StandardGate?
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Status glyph mirrors the score band; tint stays muted so
        // the tabular score carries the status colour.
        GymIconChip(
            icon = when {
                analysis.score == null -> GymIcons.Videocam
                analysis.score >= 70 -> GymIcons.CheckCircle
                else -> GymIcons.Warning
            }
        )
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = exerciseName,
                style = MaterialTheme.typography.bodyLarge,
                color = GymColors.OnSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            val meta = listOf(
                formatFormDateShort(analysis.createdAt),
                if (analysis.repCount > 0) {
                    if (analysis.repCount == 1) "1 rep" else "${analysis.repCount} reps"
                } else "",
                prettyFormSource(analysis.source)
            ).filter { it.isNotBlank() }.joinToString(" · ")
            Text(
                text = meta,
                style = MaterialTheme.typography.bodySmall,
                color = GymColors.OnSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            // Limited/basic qualifier from the real gate, never a full claim.
            if (gate != StandardGate.A_CUE_READY) {
                Text(
                    text = coachGateQualifier(gate),
                    style = MaterialTheme.typography.bodySmall,
                    color = GymColors.Muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            val topFault = analysis.topFault?.takeIf { it.isNotBlank() }
            if (topFault != null) {
                Text(
                    text = "Top fault: ${prettyFormFault(topFault)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = GymColors.OnSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (analysis.setEntryId != null) {
                Text(
                    text = "Linked to logged set",
                    style = MaterialTheme.typography.bodySmall,
                    color = GymColors.Muted
                )
            }
        }
        scoreWord(analysis.score)?.let { word ->
            Text(
                text = word,
                style = MaterialTheme.typography.bodyMedium,
                color = GymColors.OnSurfaceVariant
            )
        }
        Text(
            text = formScoreText(analysis.score),
            style = GymTokens.Type.StatNumberCompact.tabular(),
            color = scoreAccentColor(analysis.score)
        )
    }
}

@Composable
private fun FormHistoryEmptyState(onStartFormCheck: (() -> Unit)?) {
    EmptyState(
        title = "No form checks yet",
        body = "Record a set on camera and GymCoach checks the reps it can " +
            "measure, flags form faults, and saves the result here. Some " +
            "lifts get a limited or basic check only. Start one from " +
            "\u201cStart form check\u201d on the " +
            "exercise page, or attach a form check to a set during a " +
            "workout — follow the camera setup guide on the exercise page " +
            "so the scoring can see your whole body.",
        icon = GymIcons.Videocam,
        actionLabel = if (onStartFormCheck != null) "Start form check" else null,
        onAction = onStartFormCheck
    )
}

private const val MAX_TREND_POINTS = 12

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
