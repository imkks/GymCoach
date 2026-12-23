package com.evertrail.gymcoach.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.evertrail.gymcoach.profile.BodyProfile
import com.evertrail.gymcoach.ui.components.*
import com.evertrail.gymcoach.ui.models.AnalyzedSetRecord
import com.evertrail.gymcoach.ui.theme.GymColors
import com.evertrail.gymcoach.ui.theme.GymStatus
import com.evertrail.gymcoach.ui.theme.GymTokens
import com.evertrail.gymcoach.ui.theme.GymMono
import com.evertrail.gymcoach.ui.theme.GymMotion
import com.evertrail.gymcoach.ui.theme.tabular

/**
 * Coach home, decluttered: one hero (last set = score + the one fix),
 * one primary CTA directly under it, lift selection collapsed to a
 * single quiet row, and recent analyses as flat divider rows.
 * The latest set is rendered exactly once (in the hero).
 */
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
    autoDetectWhy: String? = null,
    onPickExerciseForLastVideo: (String) -> Unit = {},
    onSelectExercise: (String) -> Unit,
    onStartLiveCoaching: () -> Unit,
    onAnalyzeVideo: () -> Unit,
    onOpenBodyScan: () -> Unit,
    onOpenSet: (Long) -> Unit,
    onOpenCustom: () -> Unit = {},
    onOpenStandards: () -> Unit = {},
    onOpenChat: () -> Unit = {},
    modifier: Modifier = Modifier,
    hasLastVideo: Boolean = false,
    onRerunLastVideo: () -> Unit = {}
) {
    var liftsExpanded by rememberSaveable { mutableStateOf(false) }
    var recentExpanded by rememberSaveable { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(GymColors.Background)
            .verticalScroll(rememberScrollState())
            .statusBarsPadding()
            .padding(horizontal = GymTokens.Spacing.ScreenPadding)
            .padding(top = 20.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        // Title only — the bottom nav already names this tab.
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Coach",
                style = MaterialTheme.typography.displaySmall.copy(fontWeight = FontWeight.Bold),
                color = GymColors.OnSurface
            )
            GymIconCircleButton(
                icon = GymIcons.BodyScan,
                contentDescription = if (bodyProfile != null) {
                    "Body scan calibration, calibrated"
                } else {
                    "Body scan calibration, not calibrated yet"
                },
                onClick = onOpenBodyScan,
                size = 48.dp
            )
        }

        // Calibration nudge only while uncalibrated; once calibrated the
        // header icon carries it and the numbers live in Profile.
        if (bodyProfile == null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onOpenBodyScan)
                    .semantics { role = Role.Button }
                    .padding(horizontal = 4.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = GymIcons.Warning,
                    contentDescription = null,
                    tint = GymColors.OnSurfaceVariant,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = "One-time body scan — calibrate proportions for accurate scoring",
                    style = MaterialTheme.typography.bodySmall,
                    color = GymColors.OnSurfaceVariant,
                    modifier = Modifier.weight(1f)
                )
                Icon(
                    imageVector = GymIcons.ChevronRight,
                    contentDescription = null,
                    tint = GymColors.OnSurfaceVariant,
                    modifier = Modifier.size(16.dp)
                )
            }
        }

        // Hero: last set, score + one fix, one surface. Tapping opens it.
        recentSets.firstOrNull()?.let { latest ->
            val res = latest.output.result
            val fix = res.summary.fixFirst
            GymCard(
                onClick = { onOpenSet(latest.id) },
                contentPadding = PaddingValues(GymTokens.Spacing.CardPadding)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = "Last set",
                            style = MaterialTheme.typography.labelMedium,
                            color = GymColors.OnSurfaceVariant
                        )
                        Text(
                            text = ExerciseDisplayNames.labelFor(res.exercise),
                            style = MaterialTheme.typography.titleLarge,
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
                    Spacer(Modifier.width(12.dp))
                    Text(
                        text = res.summary.score?.toString() ?: "--",
                        style = GymTokens.Type.StatNumber.copy(fontSize = 56.sp, lineHeight = 56.sp),
                        color = scoreAccentColor(res.summary.score)
                    )
                }
                HorizontalDivider(thickness = 1.dp, color = GymColors.OutlineVariant)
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

        // Actions, near the top: one primary, one secondary, rest as text.
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                GymPrimaryButton(
                    text = "Form check now",
                    icon = GymIcons.Videocam,
                    onClick = onStartLiveCoaching,
                    enabled = !analyzing,
                    modifier = Modifier.weight(1.2f)
                )
                GymSecondaryButton(
                    text = if (analyzing) "Analyzing…" else "Analyze video",
                    icon = GymIcons.VideoLibrary,
                    onClick = onAnalyzeVideo,
                    enabled = !analyzing,
                    modifier = Modifier.weight(1f)
                )
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(
                    onClick = onOpenStandards,
                    enabled = !analyzing,
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("Reference standards")
                }
                TextButton(
                    onClick = onOpenChat,
                    enabled = !analyzing,
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("Ask coach")
                }
                TextButton(
                    onClick = onOpenCustom,
                    enabled = !analyzing,
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("Custom exercise (DTW)")
                }
                if (hasLastVideo && !analyzing) {
                    TextButton(
                        onClick = onRerunLastVideo,
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Text("Re-run last video")
                    }
                }
            }
        }

        // Lift selection: collapsed quiet row; chips only when expanded.
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clickable { liftsExpanded = !liftsExpanded }
                    .semantics {
                        role = Role.Button
                        stateDescription = if (liftsExpanded) "Expanded" else "Collapsed"
                    }
                    .padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "Lift",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = GymColors.OnSurface,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = ExerciseDisplayNames.labelFor(selectedExercise),
                    style = MaterialTheme.typography.bodyMedium,
                    color = GymColors.OnSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Icon(
                    imageVector = if (liftsExpanded) GymIcons.ChevronUp else GymIcons.ChevronDown,
                    contentDescription = if (liftsExpanded) "Hide lifts" else "Choose lift",
                    tint = GymColors.OnSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
            }
            AnimatedVisibility(
                visible = liftsExpanded,
                enter = fadeIn(tween(GymMotion.SURFACE_ENTER_MS)) + expandVertically(),
                exit = fadeOut(tween(GymMotion.SURFACE_EXIT_MS)) + shrinkVertically()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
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
        }

        // Active video analysis progress or error state
        AnimatedVisibility(
            visible = analyzing,
            enter = fadeIn(tween(GymMotion.SURFACE_ENTER_MS)) + expandVertically(),
            exit = fadeOut(tween(GymMotion.SURFACE_EXIT_MS)) + shrinkVertically()
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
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
        // Auto-ID couldn't name the lift: explain in plain words and
        // let one tap pick the exercise and re-run the same video.
        AnimatedVisibility(
            visible = autoDetectWhy != null && !analyzing,
            enter = fadeIn(tween(GymMotion.SURFACE_ENTER_MS)) + expandVertically(),
            exit = fadeOut(tween(GymMotion.SURFACE_EXIT_MS)) + shrinkVertically()
        ) {
            autoDetectWhy?.let { why ->
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    StatusBanner(
                        text = autoDetectReasonText(why) +
                            " Pick the exercise and we'll re-run the same video.",
                        tone = BannerTone.WARNING,
                        title = "Couldn't auto-detect the exercise",
                        icon = GymIcons.Warning
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        exerciseOptions.filter { it != "auto" }.forEach { key ->
                            GymPillChip(
                                label = ExerciseDisplayNames.labelFor(key),
                                selected = false,
                                onClick = { onPickExerciseForLastVideo(key) }
                            )
                        }
                    }
                }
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

        // Recent analyses: flat rows, starting after the hero's set.
        val earlierSets = recentSets.drop(1)
        if (recentSets.isEmpty()) {
            Text(
                text = "No analyzed sets yet. Your first form check will show up here with a per-rep score and one fix to work on.",
                style = MaterialTheme.typography.bodyMedium,
                color = GymColors.OnSurfaceVariant
            )
        } else if (earlierSets.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "Recent",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = GymColors.OnSurface
                )
                val visibleSets = if (recentExpanded) earlierSets else earlierSets.take(3)
                visibleSets.forEachIndexed { index, rec ->
                    val res = rec.output.result
                    if (index > 0) {
                        HorizontalDivider(thickness = 1.dp, color = GymColors.OutlineVariant)
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .clickable { onOpenSet(rec.id) }
                            .semantics { role = Role.Button }
                            .padding(vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = ExerciseDisplayNames.labelFor(res.exercise),
                                style = MaterialTheme.typography.titleMedium,
                                color = GymColors.OnSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${res.reps.size} reps · ${rec.sourceLabel} · " +
                                    (res.summary.fixFirst ?: "Clean form — all checks passed"),
                                style = MaterialTheme.typography.bodySmall,
                                color = GymColors.OnSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Text(
                            text = res.summary.score?.toString() ?: "--",
                            style = GymTokens.Type.StatNumberCompact.tabular(),
                            color = scoreAccentColor(res.summary.score)
                        )
                        Icon(
                            imageVector = GymIcons.ChevronRight,
                            contentDescription = null,
                            tint = GymColors.OnSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
                if (earlierSets.size > 3) {
                    TextButton(
                        onClick = { recentExpanded = !recentExpanded },
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Text(if (recentExpanded) "Show fewer" else "Show all ${earlierSets.size} earlier sets")
                    }
                }
            }
        }

        // Quiet honesty footer (tier info stays, volume down).
        Text(
            text = "Form scores are only for supported lifts (Form AI tier). Video never leaves your phone.",
            style = MaterialTheme.typography.bodySmall,
            color = GymColors.OnSurfaceVariant,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

/** Plain-words version of identifyExercise's identWhy for the fallback banner. */
internal fun autoDetectReasonText(identWhy: String): String =
    if (identWhy == "no clear pattern") {
        "The movement pattern wasn't clear enough to name the lift. " +
            "A side-on clip with your whole body in frame works best."
    } else {
        "We saw: $identWhy, but that wasn't enough to name the lift confidently."
    }
