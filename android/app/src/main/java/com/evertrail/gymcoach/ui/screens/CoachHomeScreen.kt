package com.evertrail.gymcoach.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.evertrail.gymcoach.profile.BodyProfile
import com.evertrail.gymcoach.trainer.Exercises
import com.evertrail.gymcoach.ui.components.*
import com.evertrail.gymcoach.ui.models.AnalyzedSetRecord
import com.evertrail.gymcoach.ui.theme.GymColors
import com.evertrail.gymcoach.ui.theme.GymMono
import com.evertrail.gymcoach.ui.theme.GymMotion
import com.evertrail.gymcoach.ui.theme.tabular
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CoachHomeScreen(
    bodyProfile: BodyProfile?,
    selectedExercise: String,
    exerciseOptions: List<String>,
    recentSets: List<AnalyzedSetRecord>,
    analyzing: Boolean,
    analyzeProgress: Float,
    analyzeStatus: String,
    analyzeError: String?,
    onSelectExercise: (String) -> Unit,
    onStartLiveCoaching: () -> Unit,
    onAnalyzeVideo: () -> Unit,
    onOpenBodyScan: () -> Unit,
    onOpenSet: (Long) -> Unit,
    modifier: Modifier = Modifier,
    hasLastVideo: Boolean = false,
    onRerunLastVideo: () -> Unit = {},
    hasActiveWorkout: Boolean = false,
    readyMuscleCount: Int = 18,
    onOpenTrain: () -> Unit = {},
    onOpenCustomStudio: () -> Unit = {},
    todayPlanLabel: String? = null,
    todayPlanIsDeload: Boolean = false,
    onStartTodayWorkout: (() -> Unit)? = null
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(GymColors.Background)
            .verticalScroll(rememberScrollState())
            .statusBarsPadding()
            .padding(horizontal = 16.dp)
            .padding(top = 20.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        // Top Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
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
                        imageVector = GymIcons.Dumbbell,
                        contentDescription = null,
                        tint = GymColors.OnPrimary,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Text(
                    text = "GymCoach",
                    style = MaterialTheme.typography.headlineLarge,
                    color = GymColors.OnSurface
                )
            }
            GymIconCircleButton(
                icon = GymIcons.BodyScan,
                contentDescription = "Body scan calibration",
                onClick = onOpenBodyScan
            )
        }

        // Body Profile Status Pill
        val isCalibrated = bodyProfile != null
        val pillText = if (bodyProfile != null) {
            String.format(
                Locale.US,
                "Body Profile Active • %.0f cm • Femur/Torso %.2f",
                bodyProfile.heightCm,
                bodyProfile.thighToTorso
            )
        } else {
            "One-Time Body Scan • Calibrate proportions"
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(CircleShape)
                .background(GymColors.SurfaceContainerLow)
                .border(1.dp, GymColors.OutlineVariant, CircleShape)
                .clickable(onClick = onOpenBodyScan)
                .padding(horizontal = 14.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f)
            ) {
                Icon(
                    imageVector = if (isCalibrated) GymIcons.CheckCircle else GymIcons.Warning,
                    contentDescription = null,
                    tint = if (isCalibrated) GymColors.Success else GymColors.Warning,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = pillText,
                    style = MaterialTheme.typography.labelMedium.tabular(),
                    color = GymColors.OnSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Icon(
                imageVector = GymIcons.ChevronRight,
                contentDescription = null,
                tint = GymColors.OnSurfaceVariant,
                modifier = Modifier.size(16.dp)
            )
        }

        // Primary Hero Actions
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            GymPrimaryButton(
                text = "Start Live Coaching",
                icon = GymIcons.Videocam,
                onClick = onStartLiveCoaching,
                enabled = !analyzing,
                modifier = Modifier.fillMaxWidth()
            )
            GymSecondaryButton(
                text = if (analyzing) "Analyzing Video..." else "Analyze Gym Video",
                icon = GymIcons.VideoLibrary,
                onClick = onAnalyzeVideo,
                enabled = !analyzing,
                modifier = Modifier.fillMaxWidth()
            )
            if (hasLastVideo && !analyzing) {
                GymSecondaryButton(
                    text = "Re-run Last Video",
                    icon = GymIcons.PlayCircle,
                    onClick = onRerunLastVideo,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        // Quick Train Logger & Custom DTW Studio Fusion Cards
        if (!todayPlanLabel.isNullOrBlank()) {
            GymCard(
                onClick = { onStartTodayWorkout?.invoke() ?: onOpenTrain() },
                borderColor = if (todayPlanIsDeload) GymColors.Warning else GymColors.Primary,
                containerColor = GymColors.SurfaceContainerLow,
                contentPadding = PaddingValues(14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp), modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (todayPlanIsDeload) "TODAY • DELOAD WEEK" else "TODAY'S PLAN",
                            style = GymMono.XSmall,
                            color = if (todayPlanIsDeload) GymColors.Warning else GymColors.Primary
                        )
                        Text(todayPlanLabel, style = MaterialTheme.typography.titleMedium, color = GymColors.OnSurface)
                    }
                    Icon(GymIcons.PlayCircle, contentDescription = "Start today's workout", tint = GymColors.Primary, modifier = Modifier.size(26.dp))
                }
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            GymCard(
                onClick = onOpenTrain,
                containerColor = GymColors.SurfaceContainerLow,
                contentPadding = PaddingValues(14.dp),
                modifier = Modifier.weight(1f)
            ) {
                Icon(GymIcons.Dumbbell, contentDescription = null, tint = GymColors.Primary, modifier = Modifier.size(20.dp))
                Text(
                    text = if (hasActiveWorkout) "Resume Workout" else "Log Workout",
                    style = MaterialTheme.typography.titleMedium,
                    color = GymColors.OnSurface
                )
                Text(
                    text = "$readyMuscleCount/18 muscles ready",
                    style = GymMono.XSmall,
                    color = GymColors.Primary
                )
            }
            GymCard(
                onClick = onOpenCustomStudio,
                containerColor = GymColors.SurfaceContainerLow,
                contentPadding = PaddingValues(14.dp),
                modifier = Modifier.weight(1f)
            ) {
                Icon(GymIcons.CustomTune, contentDescription = null, tint = GymColors.Secondary, modifier = Modifier.size(20.dp))
                Text(
                    text = "Custom DTW",
                    style = MaterialTheme.typography.titleMedium,
                    color = GymColors.OnSurface
                )
                Text(
                    text = "Learn any new lift",
                    style = GymMono.XSmall,
                    color = GymColors.OnSurfaceVariant
                )
            }
        }

        // Active video analysis progress or error state
        AnimatedVisibility(
            visible = analyzing,
            enter = fadeIn(tween(GymMotion.SURFACE_ENTER_MS)) + expandVertically(),
            exit = fadeOut(tween(GymMotion.SURFACE_EXIT_MS)) + shrinkVertically()
        ) {
            GymCard(
                containerColor = GymColors.SurfaceContainerLow,
                contentPadding = PaddingValues(14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = analyzeStatus,
                        style = MaterialTheme.typography.bodySmall,
                        color = GymColors.OnSurface,
                        modifier = Modifier.weight(1f),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "${(analyzeProgress * 100).toInt()}%",
                        style = GymMono.Small,
                        color = GymColors.Primary
                    )
                }
                LinearProgressIndicator(
                    progress = { analyzeProgress.coerceIn(0.02f, 1f) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(CircleShape),
                    color = GymColors.Primary,
                    trackColor = GymColors.SurfaceContainerHighest
                )
            }
        }
        AnimatedVisibility(
            visible = analyzeError != null,
            enter = fadeIn(tween(GymMotion.SURFACE_ENTER_MS)) + expandVertically(),
            exit = fadeOut(tween(GymMotion.SURFACE_EXIT_MS)) + shrinkVertically()
        ) {
            analyzeError?.let { err ->
                StatusBanner(
                    text = err,
                    tone = BannerTone.ERROR,
                    title = "Analysis Failed",
                    icon = GymIcons.Warning
                )
            }
        }

        // Select Lift (all 10 built-in lifts + Auto)
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Select Lift",
                    style = MaterialTheme.typography.titleMedium,
                    color = GymColors.OnSurface
                )
                Text(
                    text = "${Exercises.PRESETS.size} lifts + Auto",
                    style = MaterialTheme.typography.labelMedium,
                    color = GymColors.OnSurfaceVariant
                )
            }
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                exerciseOptions.forEach { key ->
                    GymPillChip(
                        label = ExerciseDisplayNames.labelFor(key),
                        selected = selectedExercise == key,
                        onClick = { onSelectExercise(key) }
                    )
                }
            }
        }

        // Recent Analyzed Sets
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Recent Analyzed Sets",
                    style = MaterialTheme.typography.titleMedium,
                    color = GymColors.OnSurface
                )
                if (recentSets.isNotEmpty()) {
                    Text(
                        text = "Today • ${recentSets.size}",
                        style = GymMono.Small,
                        color = GymColors.OnSurfaceVariant
                    )
                }
            }

            if (recentSets.isEmpty()) {
                GymCard(
                    containerColor = GymColors.SurfaceContainerLow,
                    contentPadding = PaddingValues(18.dp)
                ) {
                    Text(
                        text = "No analyzed sets yet",
                        style = MaterialTheme.typography.titleMedium,
                        color = GymColors.OnSurface
                    )
                    Text(
                        text = "Start a live coached session or pick a gym clip from your gallery to get instant per-rep scores and biomechanics cues.",
                        style = MaterialTheme.typography.bodySmall,
                        color = GymColors.OnSurfaceVariant
                    )
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    recentSets.forEach { rec ->
                        val res = rec.output.result
                        GymCard(
                            onClick = { onOpenSet(rec.id) },
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Text(
                                            text = ExerciseDisplayNames.labelFor(res.exercise),
                                            style = MaterialTheme.typography.titleMedium.copy(
                                                fontWeight = FontWeight.SemiBold
                                            ),
                                            color = GymColors.OnSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "${res.reps.size} reps",
                                            style = GymMono.Small,
                                            color = GymColors.OnSurfaceVariant
                                        )
                                        Box(
                                            modifier = Modifier
                                                .clip(CircleShape)
                                                .background(GymColors.SurfaceContainerHigh)
                                                .padding(horizontal = 7.dp, vertical = 2.dp)
                                        ) {
                                            Text(
                                                text = rec.sourceLabel,
                                                style = GymMono.XSmall,
                                                color = if (rec.sourceLabel == "Live") GymColors.Primary else GymColors.OnSurfaceVariant
                                            )
                                        }
                                    }
                                    Text(
                                        text = res.summary.fixFirst ?: "Clean form — all checks passed",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = if (res.summary.fixFirst != null) {
                                            GymColors.OnSurfaceVariant
                                        } else {
                                            GymColors.OnSuccessContainer
                                        },
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Spacer(Modifier.width(12.dp))
                                ScoreRing(
                                    score = res.summary.score,
                                    size = 54.dp,
                                    strokeWidth = 4.5.dp
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
