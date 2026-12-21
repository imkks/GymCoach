package com.evertrail.gymcoach.ui.screens

import androidx.compose.foundation.background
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.evertrail.gymcoach.data.RoutineEntity
import com.evertrail.gymcoach.feature.today.TodayViewModel
import com.evertrail.gymcoach.ui.components.BannerTone
import com.evertrail.gymcoach.ui.components.ExerciseDisplayNames
import com.evertrail.gymcoach.ui.components.GymCard
import com.evertrail.gymcoach.ui.components.GymIcons
import com.evertrail.gymcoach.ui.components.GymPillChip
import com.evertrail.gymcoach.ui.components.GymPrimaryButton
import com.evertrail.gymcoach.ui.components.GymSecondaryButton
import com.evertrail.gymcoach.ui.components.ScoreRing
import com.evertrail.gymcoach.ui.components.StatusBanner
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
    transferStatus: String?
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
            .padding(horizontal = 16.dp)
            .padding(top = 20.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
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
                    imageVector = GymIcons.Home,
                    contentDescription = null,
                    tint = GymColors.OnPrimary,
                    modifier = Modifier.size(20.dp)
                )
            }
            Column {
                Text(
                    text = "Today",
                    style = MaterialTheme.typography.headlineLarge,
                    color = GymColors.OnSurface
                )
                Text(
                    text = "$greeting • $todayLabel",
                    style = GymMono.Small,
                    color = GymColors.OnSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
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
                contentPadding = PaddingValues(16.dp)
            ) {
                Text(
                    text = "WORKOUT IN PROGRESS",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.8.sp
                    ),
                    color = GymColors.Primary
                )
                Text(
                    text = workoutDisplayName(active),
                    style = MaterialTheme.typography.titleLarge,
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
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        // Suggested next workout, with start-empty as the fallback path.
        GymCard(contentPadding = PaddingValues(16.dp)) {
            Text(
                text = "SUGGESTED NEXT WORKOUT",
                style = MaterialTheme.typography.labelSmall.copy(
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.8.sp
                ),
                color = GymColors.Primary
            )
            val suggested = state.suggestedRoutine
            if (suggested != null) {
                Text(
                    text = suggested.name,
                    style = MaterialTheme.typography.titleLarge,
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
                    text = "Start ${suggested.name}",
                    icon = GymIcons.PlayCircle,
                    onClick = { onStartRoutine(suggested) },
                    modifier = Modifier.fillMaxWidth()
                )
                GymSecondaryButton(
                    text = "Start empty workout",
                    icon = GymIcons.Add,
                    onClick = onStartEmpty,
                    modifier = Modifier.fillMaxWidth()
                )
            } else {
                Text(
                    text = "Start a workout",
                    style = MaterialTheme.typography.titleLarge,
                    color = GymColors.OnSurface
                )
                Text(
                    text = "No routine to suggest yet. Start empty and add " +
                        "exercises as you go, or pick a routine below.",
                    style = MaterialTheme.typography.bodySmall,
                    color = GymColors.OnSurfaceVariant
                )
                GymPrimaryButton(
                    text = "Start empty workout",
                    icon = GymIcons.PlayCircle,
                    onClick = onStartEmpty,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        // Pick a routine directly; Train holds editing and history.
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "PICK A ROUTINE",
                style = MaterialTheme.typography.labelSmall.copy(
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.8.sp
                ),
                color = GymColors.OnSurfaceVariant
            )
            GymPillChip(
                label = "Open Train",
                selected = false,
                onClick = onOpenTrain,
                modifier = Modifier.heightIn(min = 40.dp)
            )
        }
        if (state.routines.isEmpty()) {
            GymCard(contentPadding = PaddingValues(16.dp)) {
                Text(
                    text = "No routines yet",
                    style = MaterialTheme.typography.titleMedium,
                    color = GymColors.OnSurface
                )
                Text(
                    text = "Create one in Train, or start an empty workout " +
                        "and build it as you train.",
                    style = MaterialTheme.typography.bodySmall,
                    color = GymColors.OnSurfaceVariant
                )
                GymSecondaryButton(
                    text = "Open Train",
                    icon = GymIcons.Bolt,
                    onClick = onOpenTrain,
                    modifier = Modifier.fillMaxWidth()
                )
            }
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
                            .heightIn(min = 52.dp)
                            .clickable { onStartRoutine(routine) }
                            .padding(vertical = 8.dp),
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
                                    "Template • tap to start"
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
                            modifier = Modifier.size(24.dp)
                        )
                    }
                }
            }
        }

        // Consistency: streak plus rolling 7/28-day counts.
        GymCard(contentPadding = PaddingValues(16.dp)) {
            TodayCardLabel("Consistency")
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                TodayStat(
                    value = "${state.streak?.currentStreakDays ?: 0}",
                    label = "day streak"
                )
                TodayStat(
                    value = "${state.workoutsThisWeek}",
                    label = "workouts / 7 days"
                )
                TodayStat(
                    value = "${state.streak?.workoutsLast28Days ?: 0}",
                    label = "workouts / 28 days"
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
        GymCard(contentPadding = PaddingValues(16.dp)) {
            TodayCardLabel("Last workout")
            val last = state.lastWorkout
            if (last == null) {
                Text(
                    text = "No finished workouts yet",
                    style = MaterialTheme.typography.titleMedium,
                    color = GymColors.OnSurface
                )
                Text(
                    text = "Finish a session and it will show up here with " +
                        "its volume and set count.",
                    style = MaterialTheme.typography.bodySmall,
                    color = GymColors.OnSurfaceVariant
                )
            } else {
                Text(
                    text = workoutDisplayName(last),
                    style = MaterialTheme.typography.titleMedium,
                    color = GymColors.OnSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = listOf(
                        formatTodayDateTime(last.startedAt),
                        formatVolumeKg(state.lastWorkoutVolumeKg),
                        if (state.lastWorkoutSetCount == 1) {
                            "1 set"
                        } else {
                            "${state.lastWorkoutSetCount} sets"
                        }
                    ).joinToString(" • "),
                    style = GymMono.Small,
                    color = GymColors.OnSurfaceVariant
                )
            }
        }

        // Last form fix to carry into the next session, or a Live CTA.
        GymCard(contentPadding = PaddingValues(16.dp)) {
            TodayCardLabel("Form focus")
            val analysis = state.lastFormAnalysis
            val topFault = analysis?.topFault?.trim().orEmpty()
            if (analysis != null && (topFault.isNotEmpty() || analysis.score != null)) {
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
                        ScoreRing(score = analysis.score, size = 54.dp)
                    }
                }
                GymSecondaryButton(
                    text = "Open Live coach",
                    icon = GymIcons.Videocam,
                    onClick = onOpenLiveCoach,
                    modifier = Modifier.fillMaxWidth()
                )
            } else {
                Text(
                    text = "No form check yet",
                    style = MaterialTheme.typography.titleMedium,
                    color = GymColors.OnSurface
                )
                Text(
                    text = "Run a set past the Live coach and your top fix " +
                        "will wait for you here before the next session.",
                    style = MaterialTheme.typography.bodySmall,
                    color = GymColors.OnSurfaceVariant
                )
                GymPrimaryButton(
                    text = "Open Live coach",
                    icon = GymIcons.Videocam,
                    onClick = onOpenLiveCoach,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        // Quick tools (Batch 3): calculators + body metrics.
        GymCard(contentPadding = PaddingValues(16.dp)) {
            TodayCardLabel("Quick calculators")
            Text(
                text = "Plate loading, estimated 1RM, warm-up sets, " +
                    "BMI/TDEE and calorie targets.",
                style = MaterialTheme.typography.bodySmall,
                color = GymColors.OnSurfaceVariant
            )
            GymSecondaryButton(
                text = "Open calculators",
                icon = GymIcons.Ruler,
                onClick = onOpenCalculators,
                modifier = Modifier.fillMaxWidth()
            )
            GymSecondaryButton(
                text = "Body metrics",
                onClick = onOpenBodyMetrics,
                modifier = Modifier.fillMaxWidth()
            )
        }

        // Your data: export/import entry points (transfer wired by caller).
        GymCard(contentPadding = PaddingValues(16.dp)) {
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
    Text(
        text = text.uppercase(),
        style = MaterialTheme.typography.labelSmall.copy(
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.8.sp
        ),
        color = GymColors.Primary
    )
}

@Composable
private fun TodayStat(value: String, label: String) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = value,
            style = MaterialTheme.typography.headlineMedium,
            color = GymColors.OnSurface
        )
        Text(
            text = label,
            style = GymMono.Small,
            color = GymColors.OnSurfaceVariant
        )
    }
}

private fun formatTodayDateTime(epochMillis: Long): String =
    SimpleDateFormat("EEE, d MMM • HH:mm", Locale.US).format(Date(epochMillis))
