package com.evertrail.gymcoach.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.evertrail.gymcoach.data.catalog.ExerciseCatalog
import com.evertrail.gymcoach.profile.BodyProfile
import com.evertrail.gymcoach.reference.BundledStandards
import com.evertrail.gymcoach.reference.StandardGate
import com.evertrail.gymcoach.trainer.AnalysisTypes
import com.evertrail.gymcoach.trainer.WorkoutResult
import com.evertrail.gymcoach.ui.components.BannerTone
import com.evertrail.gymcoach.ui.components.ExerciseDisplayNames
import com.evertrail.gymcoach.ui.components.GymGroupedCard
import com.evertrail.gymcoach.ui.components.GymIconChip
import com.evertrail.gymcoach.ui.components.GymIconCircleButton
import com.evertrail.gymcoach.ui.components.GymIcons
import com.evertrail.gymcoach.ui.components.GymMenuAction
import com.evertrail.gymcoach.ui.components.GymOverflowButton
import com.evertrail.gymcoach.ui.components.GymPillChip
import com.evertrail.gymcoach.ui.components.GymPrimaryButton
import com.evertrail.gymcoach.ui.components.StatusBanner
import com.evertrail.gymcoach.ui.components.gateQualifierLabel
import com.evertrail.gymcoach.ui.components.rememberReducedMotion
import com.evertrail.gymcoach.ui.models.AnalyzedSetRecord
import com.evertrail.gymcoach.ui.theme.GymColors
import com.evertrail.gymcoach.ui.theme.GymMono
import com.evertrail.gymcoach.ui.theme.GymMotion
import com.evertrail.gymcoach.ui.theme.GymTokens
import com.evertrail.gymcoach.ui.theme.tabular
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Coach home (rich Stitch language): fixed header (profile +
 * overflow), then scrolling content — verdict hero in a grouped card
 * (count-up score beside its volt ring, one fix, real gate
 * qualifier), in-flow "Form check now" primary, muted "Analyze a
 * video" secondary card-button, recent checks and next targets as
 * hairline-divided grouped cards with icon chips. Volt is rationed
 * to the score ring and the primary. The latest set renders once.
 *
 * When video auto-detect fails ([autoDetectWhy] set), the
 * [VideoAnalysisSetupScreen] opens so the user names the exercise,
 * camera view and analysis type instead of hitting a dead end; the
 * selection re-runs the same video via [onPickExerciseForLastVideo]
 * (catalog id mapped to its trainer preset key; squat + front view
 * maps to "squat_front"). Catalog exercises without a preset cannot
 * re-run through the current video pipeline — see the pipeline hook
 * documented on [VideoAnalysisSetupScreen].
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
    /**
     * Setup-screen selections after auto-detect failure
     * (exerciseId, view, analysisType). When supplied, they are
     * forwarded verbatim so view + analysis type drive the re-run;
     * null keeps the legacy preset-only handling below.
     */
    onVideoSetupSelection: ((String, String, String) -> Unit)? = null,
    onSelectExercise: (String) -> Unit,
    onStartLiveCoaching: () -> Unit,
    onAnalyzeVideo: () -> Unit,
    onOpenBodyScan: () -> Unit,
    onOpenSet: (Long) -> Unit,
    onOpenCustom: () -> Unit = {},
    onOpenStandards: () -> Unit = {},
    onOpenLibrary: () -> Unit = {},
    onOpenChat: () -> Unit = {},
    modifier: Modifier = Modifier,
    hasLastVideo: Boolean = false,
    onRerunLastVideo: () -> Unit = {},
    onOpenProfile: () -> Unit = {},
    nextTargets: List<Pair<String, String>> = emptyList()
) {
    var liftsExpanded by rememberSaveable { mutableStateOf(false) }
    var recentExpanded by rememberSaveable { mutableStateOf(false) }
    var showVideoSetup by rememberSaveable { mutableStateOf(false) }
    var setupNotice by rememberSaveable { mutableStateOf<String?>(null) }

    // Auto-detect failure opens the setup flow, it never dead-ends.
    // Keyed on the failure itself: dismissing setup must not be
    // undone by a later analyzing true->false cycle.
    LaunchedEffect(autoDetectWhy) {
        if (autoDetectWhy != null) showVideoSetup = true
    }
    // System back closes the auto-detect setup instead of exiting
    // the app (this internal state is invisible to MainActivity).
    BackHandler(
        enabled = showVideoSetup && autoDetectWhy != null && !analyzing
    ) { showVideoSetup = false }
    if (showVideoSetup && autoDetectWhy != null && !analyzing) {
        VideoAnalysisSetupScreen(
            autoDetectFailed = true,
            onBack = { showVideoSetup = false },
            onAnalyze = { exerciseId, view, analysisType ->
                val selectionCallback = onVideoSetupSelection
                if (selectionCallback != null) {
                    showVideoSetup = false
                    setupNotice = null
                    selectionCallback(exerciseId, view, analysisType)
                } else {
                    val exercise = ExerciseCatalog.seedEntities(0L)
                        .firstOrNull { it.id == exerciseId }
                    val presetKey = exercise?.formPresetKey?.let { key ->
                        if (key == "squat" && view == VIDEO_VIEW_FRONT) "squat_front" else key
                    }
                    showVideoSetup = false
                    if (presetKey != null) {
                        setupNotice = null
                        onPickExerciseForLastVideo(presetKey)
                    } else {
                        setupNotice = "${exercise?.name ?: "That exercise"} can't be " +
                            "re-analyzed from this video yet — its check runs from the " +
                            "exercise page in the library. Pick a supported lift to " +
                            "re-run this video."
                    }
                }
            },
            modifier = modifier
        )
        return
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(GymColors.Background)
    ) {
        // Fixed header: title, profile, overflow (demoted actions).
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = GymTokens.Spacing.ScreenPadding, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Coach",
                style = MaterialTheme.typography.displaySmall.copy(fontWeight = FontWeight.Bold),
                color = GymColors.OnSurface,
                modifier = Modifier.weight(1f)
            )
            GymIconCircleButton(
                icon = GymIcons.Profile,
                contentDescription = "Profile",
                onClick = onOpenProfile,
                size = 48.dp,
                containerColor = GymColors.Background
            )
            GymOverflowButton(
                contentDescription = "More coach options",
                containerColor = GymColors.Background,
                actions = buildList {
                    add(
                        GymMenuAction(
                            label = "Body scan",
                            subtitle = if (bodyProfile != null) "Calibrated"
                            else "Not calibrated yet",
                            icon = GymIcons.BodyScan,
                            onClick = onOpenBodyScan
                        )
                    )
                    add(GymMenuAction("Ask coach", onOpenChat))
                    add(GymMenuAction("Exercise library", onOpenLibrary))
                    add(GymMenuAction("Reference standards", onOpenStandards))
                    add(GymMenuAction("Compare with your own demo", onOpenCustom))
                    if (hasLastVideo) {
                        add(GymMenuAction("Re-run last video", onRerunLastVideo))
                    }
                }
            )
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = GymTokens.Spacing.ScreenPadding)
                .padding(top = 12.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            // Calibration nudge only while uncalibrated.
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
                        style = MaterialTheme.typography.bodyMedium,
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

            // Verdict hero: grouped card, exercise + count-up score
            // beside its ring, one fix, real gate qualifier.
            recentSets.firstOrNull()?.let { latest ->
                val res = latest.output.result
                val latestGate = rememberCoachGate(res.exercise)
                val verdictAlpha = rememberVerdictAlpha(latest.id)
                val animatedScore = rememberCountUpScore(res.summary.score, latest.id)
                GymGroupedCard {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onOpenSet(latest.id) }
                            .semantics { role = Role.Button }
                            .padding(horizontal = 20.dp, vertical = 20.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = ExerciseDisplayNames.labelFor(res.exercise),
                                style = MaterialTheme.typography.bodyLarge,
                                color = GymColors.OnSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            if (res.analysisType != AnalysisTypes.REVIEW) {
                                CountUpScoreText(res.summary.score, animatedScore)
                                CoachScoreRing(score = res.summary.score, animatedScore = animatedScore)
                            }
                        }
                        Text(
                            text = res.verdictText(latestGate),
                            style = MaterialTheme.typography.displaySmall.copy(
                                fontWeight = FontWeight.Bold, lineHeight = 34.sp
                            ),
                            color = GymColors.OnSurface,
                            modifier = Modifier.graphicsLayer { alpha = verdictAlpha.value }
                        )
                        res.summary.repeated?.let { rep ->
                            Text(
                                text = "${rep.label} · ${rep.count} of ${rep.nReps} checked reps",
                                style = MaterialTheme.typography.bodyMedium,
                                color = GymColors.OnWarningContainer
                            )
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = res.scopeLabel(latestGate),
                                style = MaterialTheme.typography.bodyMedium,
                                color = GymColors.OnSurfaceVariant,
                                modifier = Modifier.graphicsLayer {
                                    alpha = verdictAlpha.value
                                }
                            )
                            Text(
                                text = "${res.reps.size} reps · ${latest.sourceLabel}",
                                style = MaterialTheme.typography.bodyMedium.tabular(),
                                color = GymColors.Muted
                            )
                        }
                    }
                }
            }

            // Actions: form check in-flow primary; analyze as a
            // secondary card-button with an icon chip, muted text.
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                GymPrimaryButton(
                    text = "Form check now",
                    icon = GymIcons.Videocam,
                    onClick = onStartLiveCoaching,
                    enabled = !analyzing,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 60.dp)
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 60.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(GymColors.SurfaceContainer)
                        .border(1.dp, GymColors.Hairline, RoundedCornerShape(16.dp))
                        .clickable(enabled = !analyzing, onClick = onAnalyzeVideo)
                        .semantics { role = Role.Button }
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    GymIconChip(icon = GymIcons.VideoLibrary)
                    Spacer(Modifier.width(12.dp))
                    Text(
                        text = if (analyzing) "Analyzing…" else "Analyze a video",
                        style = MaterialTheme.typography.bodyLarge,
                        color = if (analyzing) {
                            GymColors.OnSurfaceVariant.copy(alpha = 0.5f)
                        } else {
                            GymColors.OnSurfaceVariant
                        }
                    )
                }
            }

            // Lift selection: collapsed quiet row; chips when expanded.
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
                        style = MaterialTheme.typography.titleMedium,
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
                        imageVector = if (liftsExpanded) GymIcons.ChevronUp
                        else GymIcons.ChevronDown,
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

            // Active video analysis progress.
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
                            style = MaterialTheme.typography.bodyMedium,
                            color = GymColors.OnSurface,
                            modifier = Modifier.weight(1f),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "${(analyzeProgress * 100).toInt()}%",
                            style = GymMono.Small,
                            color = GymColors.OnSurfaceVariant
                        )
                    }
                    LinearProgressIndicator(
                        progress = { analyzeProgress.coerceIn(0.02f, 1f) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(4.dp)
                            .clip(CircleShape),
                        color = GymColors.Primary,
                        trackColor = GymColors.SurfaceContainerHighest
                    )
                }
            }

            // Auto-detect failure (setup dismissed): reopen, never dead-end.
            AnimatedVisibility(
                visible = autoDetectWhy != null && !analyzing,
                enter = fadeIn(tween(GymMotion.SURFACE_ENTER_MS)) + expandVertically(),
                exit = fadeOut(tween(GymMotion.SURFACE_EXIT_MS)) + shrinkVertically()
            ) {
                autoDetectWhy?.let { why ->
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        StatusBanner(
                            text = autoDetectReasonText(why),
                            tone = BannerTone.WARNING,
                            title = "Couldn't auto-detect the exercise",
                            icon = GymIcons.Warning
                        )
                        TextButton(
                            onClick = { showVideoSetup = true },
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) {
                            Text(
                                text = "Tell us the exercise",
                                style = MaterialTheme.typography.bodyLarge,
                                color = GymColors.OnSurface
                            )
                        }
                    }
                }
            }
            setupNotice?.let { notice ->
                StatusBanner(
                    text = notice,
                    tone = BannerTone.WARNING,
                    icon = GymIcons.Warning
                )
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

            // Recent checks: grouped card, hairline-divided rows
            // after the hero's set.
            val earlierSets = recentSets.drop(1)
            if (recentSets.isEmpty()) {
                Text(
                    text = "No analyzed sets yet. Your first form check will show up " +
                        "here with a per-rep score and one fix to work on.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = GymColors.OnSurfaceVariant
                )
            } else if (earlierSets.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        text = "Recent checks",
                        style = MaterialTheme.typography.titleLarge
                            .copy(fontWeight = FontWeight.SemiBold),
                        color = GymColors.OnSurface
                    )
                    val visibleSets = if (recentExpanded) earlierSets
                    else earlierSets.take(3)
                    GymGroupedCard {
                        visibleSets.forEachIndexed { index, rec ->
                            val res = rec.output.result
                            if (index > 0) {
                                HorizontalDivider(
                                    thickness = 1.dp, color = GymColors.Hairline
                                )
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 68.dp)
                                    .clickable { onOpenSet(rec.id) }
                                    .semantics { role = Role.Button }
                                    .padding(horizontal = 16.dp, vertical = 14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                GymIconChip(icon = GymIcons.Dumbbell)
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Text(
                                        text = ExerciseDisplayNames
                                            .labelFor(res.exercise),
                                        style = MaterialTheme.typography.bodyLarge,
                                        color = GymColors.OnSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${res.reps.size} reps · " +
                                            "${rec.sourceLabel} · " +
                                            res.verdictText(null),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = GymColors.OnSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                scoreWord(res.summary.score)?.let { word ->
                                    Text(
                                        text = word,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = GymColors.OnSurfaceVariant,
                                        maxLines = 1
                                    )
                                }
                                Text(
                                    text = res.summary.score?.toString() ?: "--",
                                    style = GymTokens.Type.StatNumberCompact.tabular(),
                                    color = GymColors.OnSurface,
                                    maxLines = 1
                                )
                            }
                        }
                        if (earlierSets.size > 3) {
                            HorizontalDivider(
                                thickness = 1.dp, color = GymColors.Hairline
                            )
                            TextButton(
                                onClick = { recentExpanded = !recentExpanded },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                            ) {
                                Text(
                                    text = if (recentExpanded) "Show fewer"
                                    else "Show all ${earlierSets.size} earlier sets",
                                    color = GymColors.OnSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }

            // Next targets only when the caller supplies real ones:
            // grouped card, icon-chip rows, tabular prescription.
            if (nextTargets.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        text = "Next targets",
                        style = MaterialTheme.typography.titleLarge
                            .copy(fontWeight = FontWeight.SemiBold),
                        color = GymColors.OnSurface
                    )
                    GymGroupedCard {
                        nextTargets.forEachIndexed { index, (name, prescription) ->
                            if (index > 0) {
                                HorizontalDivider(
                                    thickness = 1.dp, color = GymColors.Hairline
                                )
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 68.dp)
                                    .padding(horizontal = 16.dp, vertical = 14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                GymIconChip(icon = GymIcons.CheckCircle)
                                Text(
                                    text = name,
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = GymColors.OnSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    text = prescription,
                                    style = MaterialTheme.typography.bodyLarge
                                        .tabular()
                                        .copy(fontWeight = FontWeight.Medium),
                                    color = GymColors.OnSurface,
                                    textAlign = TextAlign.End,
                                    maxLines = 1,
                                    modifier = Modifier.widthIn(max = 180.dp)
                                )
                            }
                        }
                    }
                }
            }

            // Quiet honesty footer.
            Text(
                text = "Form checks cover supported lifts only, and some are limited " +
                    "to range or tempo. Analysis runs on your phone; only set " +
                    "measurements are sent if you use the AI coach.",
                style = MaterialTheme.typography.bodyMedium,
                color = GymColors.OnSurfaceVariant,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

/**
 * Score count-up 0 -> [score] over ~700ms ease-out, keyed by [key] so
 * it runs once per record. Returns the animated value as [State] so
 * the score text and its ring read the same frame and stay in sync;
 * each reader recomposes/redraws alone. Null score stays at 0 (the
 * text shows "--", the ring shows track only); reduced motion shows
 * the final score immediately.
 */
@Composable
private fun rememberCountUpScore(score: Int?, key: Any): State<Float> {
    val reducedMotion = rememberReducedMotion()
    val animated = remember(key) {
        Animatable(if (reducedMotion || score == null) (score ?: 0).toFloat() else 0f)
    }
    LaunchedEffect(key, score, reducedMotion) {
        if (score != null) {
            if (reducedMotion) {
                animated.snapTo(score.toFloat())
            } else {
                animated.snapTo(0f)
                animated.animateTo(
                    score.toFloat(),
                    tween(700, easing = GymMotion.EaseSurfaceEnter)
                )
            }
        }
    }
    return remember(animated) {
        androidx.compose.runtime.derivedStateOf { animated.value }
    }
}

/**
 * Count-up score text, isolated so the per-frame value read only
 * recomposes this Text, not the whole screen.
 */
@Composable
private fun CountUpScoreText(score: Int?, animatedScore: State<Float>) {
    Text(
        text = score?.let {
            animatedScore.value.roundToInt().coerceIn(0, maxOf(it, 0)).toString()
        } ?: "--",
        style = GymTokens.Type.StatNumber.copy(
            fontSize = 44.sp, lineHeight = 44.sp
        ).tabular(),
        color = GymColors.OnSurface,
        maxLines = 1
    )
}

/**
 * Volt score ring beside the count-up: Canvas arc whose sweep is the
 * same animated value the digits show, so ring and number land
 * together. Track is a raised neutral; an unscored set draws track
 * only. (GymComponents' ScoreRing carries its own centered digits
 * and status colors, so it is not reused here.)
 */
@Composable
private fun CoachScoreRing(score: Int?, animatedScore: State<Float>) {
    Canvas(
        modifier = Modifier
            .size(44.dp)
            .semantics {
                stateDescription = if (score == null) {
                    "Form score not measured"
                } else {
                    "Form score $score of 100"
                }
            }
    ) {
        val strokePx = 4.dp.toPx()
        val inset = strokePx / 2f
        val arcSize = Size(size.width - strokePx, size.height - strokePx)
        drawArc(
            color = GymColors.Raised,
            startAngle = 0f,
            sweepAngle = 360f,
            useCenter = false,
            topLeft = Offset(inset, inset),
            size = arcSize,
            style = Stroke(width = strokePx, cap = StrokeCap.Round)
        )
        if (score != null) {
            val sweep = (animatedScore.value.coerceIn(0f, 100f) / 100f) * 360f
            if (sweep > 0f) {
                drawArc(
                    color = GymColors.Primary,
                    startAngle = -90f,
                    sweepAngle = sweep,
                    useCenter = false,
                    topLeft = Offset(inset, inset),
                    size = arcSize,
                    style = Stroke(width = strokePx, cap = StrokeCap.Round)
                )
            }
        }
    }
}

/**
 * Verdict/qualifier fade-in trailing the score count-up. Returned as
 * [State] so callers read it inside graphicsLayer (draw phase).
 */
@Composable
private fun rememberVerdictAlpha(key: Any): State<Float> {
    val reducedMotion = rememberReducedMotion()
    val alpha = remember(key) { Animatable(if (reducedMotion) 1f else 0f) }
    LaunchedEffect(key, reducedMotion) {
        if (reducedMotion) {
            alpha.snapTo(1f)
        } else {
            alpha.snapTo(0f)
            alpha.animateTo(
                1f,
                tween(
                    GymMotion.SURFACE_ENTER_MS,
                    delayMillis = 350,
                    easing = GymMotion.EaseSurfaceEnter
                )
            )
        }
    }
    return remember(alpha) {
        androidx.compose.runtime.derivedStateOf { alpha.value }
    }
}

/** Plain score word shown beside a score; null when unscored. */
internal fun scoreWord(score: Int?): String? = when {
    score == null -> null
    score >= 85 -> "Solid"
    score >= 70 -> "Good"
    score >= 55 -> "Fair"
    else -> "Needs work"
}

/**
 * Real audit gate for a trainer preset key, derived through existing
 * data only: preset key -> catalog exercise (formPresetKey) -> bundled
 * standard whose catalogSlug matches -> its gate_class. Returns null
 * when no confident mapping exists (e.g. squat_front) or while loading;
 * callers must then use scoped wording, never a full-check claim.
 * Loaded off the main thread; BundledStandards caches after first parse.
 */
@Composable
internal fun rememberCoachGate(
    exerciseKey: String?,
    exerciseId: String? = null
): StandardGate? {
    val context = LocalContext.current
    var gate by remember(exerciseKey, exerciseId) {
        mutableStateOf<StandardGate?>(null)
    }
    LaunchedEffect(exerciseKey, exerciseId) {
        gate = withContext(Dispatchers.IO) {
            runCatching {
                val slug = exerciseId?.takeIf { it.isNotBlank() }
                    ?: ExerciseCatalog.seedEntities(0L)
                        .firstOrNull { it.formPresetKey == exerciseKey }
                        ?.slug
                if (slug == null) {
                    null
                } else {
                    BundledStandards.load(context)
                        .firstOrNull { it.catalogSlug == slug }
                        ?.gate
                }
            }.getOrNull()
        }
    }
    return gate
}

/**
 * Quiet gate qualifier shown under a score. Delegates to slice A's
 * [gateQualifierLabel] so wording stays identical app-wide; a null
 * gate (unmapped/loading) gets the basic wording, never a full claim.
 */
internal fun coachGateQualifier(gate: StandardGate?): String = gateQualifierLabel(gate)

internal fun WorkoutResult.scopeLabel(gate: StandardGate?): String = when (analysisType) {
    AnalysisTypes.REVIEW -> "Within-set comparison"
    AnalysisTypes.COUNT_REPS -> "Rep count only"
    AnalysisTypes.RANGE_TEMPO -> if (notMeasured.any { it.id == "tempo" }) {
        "Range of motion only"
    } else "Range and tempo"
    AnalysisTypes.FULL -> "Full form check"
    else -> coachGateQualifier(gate)
}

/**
 * Clean-set wording scoped to what was actually checked. Only an
 * A-class full check with nothing unmeasured may claim all checks
 * passed; B/C/unknown/not-measured stay scoped.
 */
internal fun WorkoutResult.verdictText(gate: StandardGate?): String {
    if (reps.isEmpty()) return "No complete reps confirmed."
    if (analysisType == AnalysisTypes.COUNT_REPS) return "Reps counted without form checks."
    if (analysisType == AnalysisTypes.REVIEW) return when {
        reps.all { it.trackingNote != null } -> "Too little tracking data for a comparison."
        observations.any { it.rep != null } -> "Review the changes in your set."
        reps.count { it.trackingNote == null } < 3 -> "Record three clear reps to compare your set."
        else -> "See your movement and timing across reps."
    }
    summary.fixFirst?.let { return it }
    if (reps.none { rep -> rep.items.any { it.passed != null } }) {
        return when {
            reps.any { rep -> rep.items.any { it.value != null } } -> "See how your range compares with the reference."
            else -> reps.firstNotNullOfOrNull { it.trackingNote } ?: "Too little tracking data to assess form."
        }
    }
    val checked = reps.count { rep -> rep.items.any { it.passed != null } }
    return when {
        checked < reps.size -> "No faults flagged in the $checked of ${reps.size} reps we could check."
        analysisType == AnalysisTypes.RANGE_TEMPO -> "No faults flagged in the measured range and tempo checks."
        gate == StandardGate.A_CUE_READY && notMeasured.isEmpty() &&
            reps.all { rep -> rep.items.isNotEmpty() && rep.items.all { it.passed == true } } ->
            "All form checks passed."
        else -> "No faults flagged in the checks we could measure."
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
