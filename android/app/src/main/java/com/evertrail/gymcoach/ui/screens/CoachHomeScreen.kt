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
import androidx.compose.ui.unit.sp
import com.evertrail.gymcoach.profile.BodyProfile
import com.evertrail.gymcoach.trainer.Exercises
import com.evertrail.gymcoach.ui.components.*
import com.evertrail.gymcoach.ui.models.AnalyzedSetRecord
import com.evertrail.gymcoach.ui.theme.GymColors
import com.evertrail.gymcoach.ui.theme.GymStatus
import com.evertrail.gymcoach.ui.theme.GymTokens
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
    onOpenCustom: () -> Unit = {},
    modifier: Modifier = Modifier,
    hasLastVideo: Boolean = false,
    onRerunLastVideo: () -> Unit = {}
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(GymColors.Background)
            .verticalScroll(rememberScrollState())
            .statusBarsPadding()
            .padding(horizontal = GymTokens.Spacing.ScreenPadding)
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
                Column {
                    TelemetryLabel(text = "GymCoach · Form first", color = GymTokens.Palette.Volt)
                    Text(
                        text = "Coach",
                        style = MaterialTheme.typography.displaySmall.copy(fontWeight = FontWeight.Bold),
                        color = GymColors.OnSurface
                    )
                }
            }
            GymIconCircleButton(
                icon = GymIcons.BodyScan,
                contentDescription = "Body scan calibration",
                onClick = onOpenBodyScan,
                size = 48.dp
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
                    tint = if (isCalibrated) GymTokens.Palette.Volt else GymTokens.Palette.OnSurfaceVariant,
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

        // Last form score + one fix first (Stitch Coach hierarchy, real data only)
        recentSets.firstOrNull()?.let { latest ->
            val res = latest.output.result
            GymCard(
                onClick = { onOpenSet(latest.id) },
                contentPadding = PaddingValues(GymTokens.Spacing.CardPadding)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TelemetryLabel(text = "Last form score")
                    TierBadge(formTier = "A")
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Bottom
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = ExerciseDisplayNames.labelFor(res.exercise),
                            style = MaterialTheme.typography.titleMedium,
                            color = GymColors.OnSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = buildString {
                                append("${res.reps.size} reps · ${latest.sourceLabel}")
                                res.summary.scoreTrendDelta?.let { d ->
                                    append(if (d >= 0) " · form +$d pts in set" else " · form $d pts in set")
                                }
                            },
                            style = GymMono.Small,
                            color = GymColors.OnSurfaceVariant
                        )
                    }
                    Text(
                        text = res.summary.score?.toString() ?: "--",
                        style = GymTokens.Type.StatNumber.copy(fontSize = 56.sp, lineHeight = 56.sp),
                        color = scoreAccentColor(res.summary.score)
                    )
                }
            }
            val fix = res.summary.fixFirst
            GymCard(
                onClick = { onOpenSet(latest.id) },
                borderColor = if (fix != null) GymTokens.Status.Warn else GymTokens.Status.Good,
                contentPadding = PaddingValues(GymTokens.Spacing.CardPadding)
            ) {
                if (fix != null) {
                    StatusChip(status = GymStatus.WARN, label = "One fix first")
                    Text(
                        text = fix,
                        style = MaterialTheme.typography.titleMedium,
                        color = GymColors.OnSurface
                    )
                    res.summary.repeated?.let { rep ->
                        Text(
                            text = "${rep.label} · ${rep.count} of ${rep.nReps} reps",
                            style = GymMono.Small,
                            color = GymColors.OnSurfaceVariant
                        )
                    }
                } else {
                    StatusChip(status = GymStatus.GOOD, label = "Clean set")
                    Text(
                        text = "Clean form — all checks passed on your last set.",
                        style = MaterialTheme.typography.titleMedium,
                        color = GymColors.OnSurface
                    )
                }
            }
        }

        // Primary Hero Actions
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            SectionHeader(title = "Quick actions")
            GymPrimaryButton(
                text = "Form check now",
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
            GymSecondaryButton(
                text = "Custom Exercise (DTW)",
                icon = GymIcons.CustomTune,
                onClick = onOpenCustom,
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
                SectionHeader(title = "Select lift · Tier A", modifier = Modifier.weight(1f))
                Text(
                    text = "${Exercises.PRESETS.size} lifts + Auto",
                    style = GymMono.Small,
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
                SectionHeader(title = "Recent analyses", modifier = Modifier.weight(1f))
                if (recentSets.isNotEmpty()) {
                    Text(
                        text = "Today • ${recentSets.size}",
                        style = GymMono.Small,
                        color = GymColors.OnSurfaceVariant
                    )
                }
            }

            if (recentSets.isEmpty()) {
                EmptyState(
                    title = "No analyzed sets yet",
                    body = "Start a live coached session or pick a gym clip from your gallery to get instant per-rep scores and biomechanics cues.",
                    icon = GymIcons.Videocam,
                    telemetryLabel = "TIER A · ON-DEVICE",
                    actionLabel = if (analyzing) null else "Form check now",
                    onAction = if (analyzing) null else onStartLiveCoaching
                )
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
        Text(
            text = "Scores only for Tier A exercises. Video never leaves your phone.",
            style = MaterialTheme.typography.bodySmall,
            color = GymColors.OnSurfaceVariant,
            modifier = Modifier.fillMaxWidth()
        )
    }
}
