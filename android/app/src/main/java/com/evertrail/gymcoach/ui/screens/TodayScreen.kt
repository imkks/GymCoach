package com.evertrail.gymcoach.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.evertrail.gymcoach.data.RoutineEntity
import com.evertrail.gymcoach.domain.AdaptationAction
import com.evertrail.gymcoach.domain.NextTarget
import com.evertrail.gymcoach.feature.today.TodayViewModel
import com.evertrail.gymcoach.ui.components.BannerTone
import com.evertrail.gymcoach.ui.components.EmptyState
import com.evertrail.gymcoach.ui.components.ExerciseDisplayNames
import com.evertrail.gymcoach.ui.components.GymCard
import com.evertrail.gymcoach.ui.components.GymIcons
import com.evertrail.gymcoach.ui.components.GymPrimaryButton
import com.evertrail.gymcoach.ui.components.GymSecondaryButton
import com.evertrail.gymcoach.ui.components.NextTargetsCard
import com.evertrail.gymcoach.ui.components.ScoreRing
import com.evertrail.gymcoach.ui.components.SectionHeader
import com.evertrail.gymcoach.ui.components.StatBlock
import com.evertrail.gymcoach.ui.components.StatusBanner
import com.evertrail.gymcoach.ui.components.TelemetryLabel
import com.evertrail.gymcoach.ui.theme.GymColors
import com.evertrail.gymcoach.ui.theme.GymMono
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * Today tab (Batch 5): what to train next, consistency at a glance, the
 * last workout and last form fix, plus data export/import entry points.
 * All actions are caller callbacks — starting a workout, navigation and
 * file transfer are wired by the coordinator, not here.
 *
 * Batch 7 adds optional adaptation inputs, all defaulted so existing
 * callers compile and behave exactly as before: [targets] for the
 * suggested routine (AdaptationViewModel), [deloadActive]/[onToggleDeload]
 * for the deload week, and a [readinessContent] slot near the top for the
 * readiness card. The targets card renders when [showNextTargets] is true
 * (by default: whenever targets exist; pass true explicitly to also show
 * its empty state).
 */
@Composable
fun TodayScreen(
    viewModel: TodayViewModel,
    onStartEmpty: () -> Unit,
    onStartRoutine: (RoutineEntity) -> Unit,
    onResumeActive: () -> Unit,
    onOpenTrain: () -> Unit,
    onOpenProgress: () -> Unit,
    onOpenLiveCoach: () -> Unit,
    onOpenCalculators: () -> Unit,
    onOpenBodyMetrics: () -> Unit,
    onExportJson: () -> Unit,
    onExportCsv: () -> Unit,
    onImport: () -> Unit,
    transferStatus: String?,
    targets: List<NextTarget> = emptyList(),
    deloadActive: Boolean = false,
    onToggleDeload: () -> Unit = {},
    showNextTargets: Boolean = targets.isNotEmpty(),
    readinessContent: @Composable () -> Unit = {}
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val greeting = remember {
        when (Calendar.getInstance().get(Calendar.HOUR_OF_DAY)) {
            in 5..11 -> "Good morning"
            in 12..16 -> "Good afternoon"
            in 17..21 -> "Good evening"
            else -> "Still up"
        }
    }
    val todayLabel = remember {
        SimpleDateFormat("EEEE, d MMMM", Locale.US).format(Date())
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(GymColors.Background)
            .verticalScroll(rememberScrollState())
            .statusBarsPadding()
            .padding(horizontal = 20.dp)
            .padding(top = 20.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            TelemetryLabel(
                text = "Today · $todayLabel",
                color = GymColors.Primary
            )
            Text(
                text = greeting,
                style = MaterialTheme.typography.displayMedium,
                color = GymColors.OnSurface,
                modifier = Modifier.semantics { heading() }
            )
        }

        // Batch 7: readiness check-in slot, near the top so it is answered
        // before training decisions below. Empty by default.
        readinessContent()

        // Batch 7: an active deload week is announced up top, with the way
        // out. Targets below already reflect the deload.
        if (deloadActive) {
            GymCard(
                containerColor = GymColors.SurfaceContainerLow,
                borderColor = GymColors.Primary,
                contentPadding = PaddingValues(20.dp)
            ) {
                TelemetryLabel(text = "Deload week", color = GymColors.Primary)
                Text(
                    text = "Loads and sets are cut back this week so you " +
                        "come back fresh. It ends on its own after 7 days.",
                    style = MaterialTheme.typography.bodySmall,
                    color = GymColors.OnSurfaceVariant
                )
                GymSecondaryButton(
                    text = "End deload week",
                    onClick = onToggleDeload,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        if (state.isLoading) {
            GymCard(contentPadding = PaddingValues(20.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    CircularProgressIndicator(
                        color = GymColors.Primary,
                        modifier = Modifier.size(22.dp)
                    )
                    Text(
                        text = "Loading your training…",
                        style = MaterialTheme.typography.bodyMedium,
                        color = GymColors.OnSurfaceVariant
                    )
                }
            }
            return@Column
        }

        // Resume takes priority over starting anything new.
        state.activeWorkout?.let { active ->
            GymCard(
                containerColor = GymColors.PrimaryContainer,
                borderColor = GymColors.Primary,
                contentPadding = PaddingValues(20.dp)
            ) {
                TelemetryLabel(
                    text = "Workout in progress",
                    color = GymColors.Primary
                )
                Text(
                    text = workoutDisplayName(active),
                    style = MaterialTheme.typography.displaySmall,
                    color = GymColors.OnPrimaryContainer,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "Started ${formatTodayDateTime(active.startedAt)}",
                    style = GymMono.Small,
                    color = GymColors.OnPrimaryContainer
                )
                GymPrimaryButton(
                    text = "Resume workout",
                    icon = GymIcons.PlayCircle,
                    onClick = onResumeActive,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 60.dp)
                )
            }
        }

        // Suggested next workout (Stitch "Today's Session" hero), with
        // start-empty as the fallback path.
        val suggested = state.suggestedRoutine
        if (suggested != null) {
            GymCard(contentPadding = PaddingValues(20.dp)) {
                TelemetryLabel(
                    text = "Today's session",
                    color = GymColors.Primary
                )
                Text(
                    text = suggested.name,
                    style = MaterialTheme.typography.displayMedium,
                    color = GymColors.OnSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = suggested.notes.trim().ifEmpty {
                        if (suggested.isTemplate) {
                            "Starter template — next up in your rotation."
                        } else {
                            "Next up in your rotation."
                        }
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = GymColors.OnSurfaceVariant
                )
                GymPrimaryButton(
                    text = "Start workout",
                    icon = GymIcons.PlayCircle,
                    onClick = { onStartRoutine(suggested) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 60.dp)
                )
                GymSecondaryButton(
                    text = "Start empty workout",
                    icon = GymIcons.Add,
                    onClick = onStartEmpty,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        } else {
            EmptyState(
                title = "Start a workout",
                body = "No routine to suggest yet. Start empty and add " +
                    "exercises as you go, or pick a routine below.",
                icon = GymIcons.Dumbbell,
                telemetryLabel = "TODAY'S SESSION",
                actionLabel = "Start empty workout",
                onAction = onStartEmpty,
                modifier = Modifier.fillMaxWidth()
            )
        }

        // Batch 7: prescribed targets for the suggested routine, directly
        // under the start button they belong to.
        if (showNextTargets) {
            NextTargetsCard(
                targets = targets,
                routineName = state.suggestedRoutine?.name
            )
        }

        // Batch 7: when the engine calls for a deload (stall) and none is
        // running, offer to start the deload week. VARIATION targets are
        // not offered this — their rationale already says to swap exercise.
        if (!deloadActive &&
            targets.any { it.action == AdaptationAction.DELOAD }
        ) {
            GymCard(
                containerColor = GymColors.SurfaceContainerLow,
                borderColor = GymColors.Primary,
                contentPadding = PaddingValues(20.dp)
            ) {
                TelemetryLabel(text = "A deload is due", color = GymColors.Primary)
                Text(
                    text = "Progress has stalled. A deload week cuts loads " +
                        "and sets for 7 days, then targets build back up.",
                    style = MaterialTheme.typography.bodySmall,
                    color = GymColors.OnSurfaceVariant
                )
                GymSecondaryButton(
                    text = "Start deload week",
                    onClick = onToggleDeload,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        // Pick a routine directly; Train holds editing and history.
        SectionHeader(
            title = "Pick a routine",
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 6.dp),
            actionLabel = "Open Train",
            onAction = onOpenTrain
        )
        if (state.routines.isEmpty()) {
            EmptyState(
                title = "No routines yet",
                body = "Create one in Train, or start an empty workout " +
                    "and build it as you train.",
                icon = GymIcons.Dumbbell,
                actionLabel = "Open Train",
                onAction = onOpenTrain,
                modifier = Modifier.fillMaxWidth()
            )
        } else {
            GymCard(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp)) {
                state.routines.forEachIndexed { index, routine ->
                    if (index > 0) {
                        HorizontalDivider(
                            thickness = 1.dp,
                            color = GymColors.OutlineVariant
                        )
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 60.dp)
                            .clickable { onStartRoutine(routine) }
                            .padding(vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = routine.name,
                                style = MaterialTheme.typography.titleMedium,
                                color = GymColors.OnSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = if (routine.isTemplate) {
                                    "Starter template • tap to start"
                                } else {
                                    "My routine • tap to start"
                                },
                                style = GymMono.Small,
                                color = GymColors.OnSurfaceVariant
                            )
                        }
                        Icon(
                            imageVector = GymIcons.PlayCircle,
                            contentDescription = "Start ${routine.name}",
                            tint = GymColors.Primary,
                            modifier = Modifier.size(28.dp)
                        )
                    }
                }
            }
        }

        // Consistency: streak plus rolling 7/28-day counts.
        GymCard(contentPadding = PaddingValues(20.dp)) {
            TodayCardLabel("Consistency")
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                StatBlock(
                    label = "Day streak",
                    value = "${state.streak?.currentStreakDays ?: 0}",
                    modifier = Modifier.weight(1f),
                    accentColor = GymColors.Primary,
                    compact = true
                )
                StatBlock(
                    label = "Workouts · 7d",
                    value = "${state.workoutsThisWeek}",
                    modifier = Modifier.weight(1f),
                    compact = true
                )
                StatBlock(
                    label = "Workouts · 28d",
                    value = "${state.streak?.workoutsLast28Days ?: 0}",
                    modifier = Modifier.weight(1f),
                    compact = true
                )
            }
            Text(
                text = "Longest streak ${state.streak?.longestStreakDays ?: 0} days • " +
                    "${state.streak?.activeDaysLast28 ?: 0} active days in the last 28",
                style = GymMono.Small,
                color = GymColors.OnSurfaceVariant
            )
            GymSecondaryButton(
                text = "View progress",
                icon = GymIcons.Bolt,
                onClick = onOpenProgress,
                modifier = Modifier.fillMaxWidth()
            )
        }

        // Last finished workout summary.
        val last = state.lastWorkout
        if (last == null) {
            EmptyState(
                title = "No finished workouts yet",
                body = "Finish a session and it will show up here with " +
                    "its volume and set count.",
                icon = GymIcons.Calendar,
                telemetryLabel = "LAST WORKOUT",
                modifier = Modifier.fillMaxWidth()
            )
        } else {
            GymCard(contentPadding = PaddingValues(20.dp)) {
                TodayCardLabel("Last workout")
                Text(
                    text = workoutDisplayName(last),
                    style = MaterialTheme.typography.titleLarge,
                    color = GymColors.OnSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = formatTodayDateTime(last.startedAt),
                    style = GymMono.Small,
                    color = GymColors.OnSurfaceVariant
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    StatBlock(
                        label = "Volume",
                        value = formatVolumeKg(state.lastWorkoutVolumeKg)
                            .removeSuffix(" kg"),
                        unit = "kg",
                        modifier = Modifier.weight(1f),
                        accentColor = GymColors.Primary,
                        compact = true
                    )
                    StatBlock(
                        label = "Sets",
                        value = "${state.lastWorkoutSetCount}",
                        modifier = Modifier.weight(1f),
                        compact = true
                    )
                }
            }
        }

        // Last form fix to carry into the next session (Stitch "Coach
        // Memory"), or a Live CTA when there is no analysis yet.
        val analysis = state.lastFormAnalysis
        val topFault = analysis?.topFault?.trim().orEmpty()
        if (analysis != null && (topFault.isNotEmpty() || analysis.score != null)) {
            GymCard(contentPadding = PaddingValues(20.dp)) {
                TodayCardLabel("Coach memory")
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = if (topFault.isNotEmpty()) {
                                "Remember: $topFault"
                            } else {
                                "Last form check scored ${analysis.score} — " +
                                    "keep that standard."
                            },
                            style = MaterialTheme.typography.titleMedium,
                            color = GymColors.OnSurface
                        )
                        Text(
                            text = "${ExerciseDisplayNames.labelFor(analysis.exerciseKey)} • " +
                                formatTodayDateTime(analysis.createdAt),
                            style = GymMono.Small,
                            color = GymColors.OnSurfaceVariant
                        )
                    }
                    if (analysis.score != null) {
                        ScoreRing(score = analysis.score, size = 64.dp)
                    }
                }
                GymSecondaryButton(
                    text = "Open Live coach",
                    icon = GymIcons.Videocam,
                    onClick = onOpenLiveCoach,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        } else {
            EmptyState(
                title = "No form check yet",
                body = "Run a set past the Live coach and your top fix " +
                    "will wait for you here before the next session.",
                icon = GymIcons.Videocam,
                telemetryLabel = "COACH MEMORY",
                actionLabel = "Open Live coach",
                onAction = onOpenLiveCoach,
                modifier = Modifier.fillMaxWidth()
            )
        }

        // Quick tools (Batch 3): calculators + body metrics.
        GymCard(contentPadding = PaddingValues(20.dp)) {
            TodayCardLabel("Quick tools")
            Text(
                text = "Plate loading, estimated 1RM, warm-up sets, " +
                    "BMI/TDEE and calorie targets.",
                style = MaterialTheme.typography.bodySmall,
                color = GymColors.OnSurfaceVariant
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                GymSecondaryButton(
                    text = "Calculators",
                    icon = GymIcons.Ruler,
                    onClick = onOpenCalculators,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 56.dp)
                )
                GymSecondaryButton(
                    text = "Body metrics",
                    onClick = onOpenBodyMetrics,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 56.dp)
                )
            }
        }

        // Your data: export/import entry points (transfer wired by caller).
        GymCard(contentPadding = PaddingValues(20.dp)) {
            TodayCardLabel("Your data")
            Text(
                text = "Export your training log, or import a backup " +
                    "exported from GymCoach.",
                style = MaterialTheme.typography.bodySmall,
                color = GymColors.OnSurfaceVariant
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                GymSecondaryButton(
                    text = "Export JSON",
                    onClick = onExportJson,
                    modifier = Modifier.weight(1f)
                )
                GymSecondaryButton(
                    text = "Export CSV",
                    onClick = onExportCsv,
                    modifier = Modifier.weight(1f)
                )
            }
            GymSecondaryButton(
                text = "Import",
                onClick = onImport,
                modifier = Modifier.fillMaxWidth()
            )
            if (transferStatus != null) {
                StatusBanner(
                    text = transferStatus,
                    tone = BannerTone.NEUTRAL
                )
            }
        }

        Spacer(Modifier.height(4.dp))
    }
}

@Composable
private fun TodayCardLabel(text: String) {
    TelemetryLabel(text = text, color = GymColors.Primary)
}

private fun formatTodayDateTime(epochMillis: Long): String =
    SimpleDateFormat("EEE, d MMM • HH:mm", Locale.US).format(Date(epochMillis))
