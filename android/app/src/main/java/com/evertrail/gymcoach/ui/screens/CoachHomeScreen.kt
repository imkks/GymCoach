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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
import com.evertrail.gymcoach.ui.components.BannerTone
import com.evertrail.gymcoach.ui.components.ExerciseDisplayNames
import com.evertrail.gymcoach.ui.components.GymIconCircleButton
import com.evertrail.gymcoach.ui.components.GymIcons
import com.evertrail.gymcoach.ui.components.GymMenuAction
import com.evertrail.gymcoach.ui.components.GymOverflowButton
import com.evertrail.gymcoach.ui.components.GymPillChip
import com.evertrail.gymcoach.ui.components.GymPrimaryButton
import com.evertrail.gymcoach.ui.components.StatusBanner
import com.evertrail.gymcoach.ui.components.gateQualifierLabel
import com.evertrail.gymcoach.ui.components.scoreAccentColor
import com.evertrail.gymcoach.ui.models.AnalyzedSetRecord
import com.evertrail.gymcoach.ui.theme.GymColors
import com.evertrail.gymcoach.ui.theme.GymMono
import com.evertrail.gymcoach.ui.theme.GymMotion
import com.evertrail.gymcoach.ui.theme.GymTokens
import com.evertrail.gymcoach.ui.theme.tabular
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Coach home (final design): fixed header (profile + overflow), then
 * scrolling content — verdict hero (one score, one fix, real gate
 * qualifier), in-flow "Form check now" primary, muted "Analyze a
 * video" secondary, recent checks as flat rows, next targets when the
 * caller supplies real ones. The latest set renders exactly once.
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
    LaunchedEffect(autoDetectWhy, analyzing) {
        if (autoDetectWhy != null && !analyzing) showVideoSetup = true
    }
    if (showVideoSetup && autoDetectWhy != null && !analyzing) {
        VideoAnalysisSetupScreen(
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

            // Verdict hero: exercise + one score, one fix, real gate.
            recentSets.firstOrNull()?.let { latest ->
                val res = latest.output.result
                val fix = res.summary.fixFirst
                val latestGate = rememberCoachGate(res.exercise)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onOpenSet(latest.id) }
                        .semantics { role = Role.Button },
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = ExerciseDisplayNames.labelFor(res.exercise),
                            style = MaterialTheme.typography.bodyLarge,
                            color = GymColors.OnSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = res.summary.score?.toString() ?: "--",
                            style = GymTokens.Type.StatNumber.copy(
                                fontSize = 44.sp, lineHeight = 44.sp
                            ).tabular(),
                            color = GymColors.OnSurface
                        )
                    }
                    Text(
                        text = fix ?: cleanSetText(latestGate, res.notMeasured.size),
                        style = MaterialTheme.typography.displaySmall.copy(
                            fontWeight = FontWeight.Bold, lineHeight = 34.sp
                        ),
                        color = GymColors.OnSurface
                    )
                    res.summary.repeated?.let { rep ->
                        Text(
                            text = "${rep.label} · ${rep.count} of ${rep.nReps} reps",
                            style = MaterialTheme.typography.bodyMedium,
                            color = GymColors.OnWarningContainer
                        )
                    }
                    Text(
                        text = coachGateQualifier(latestGate),
                        style = MaterialTheme.typography.bodyMedium,
                        color = GymColors.OnSurfaceVariant
                    )
                    Text(
                        text = "${res.reps.size} reps · ${latest.sourceLabel}",
                        style = GymMono.Small,
                        color = GymColors.OnSurfaceVariant
                    )
                }
            }

            // Actions: form check in-flow primary; analyze muted text.
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                GymPrimaryButton(
                    text = "Form check now",
                    onClick = onStartLiveCoaching,
                    enabled = !analyzing,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 60.dp)
                )
                TextButton(
                    onClick = onAnalyzeVideo,
                    enabled = !analyzing,
                    modifier = Modifier
                        .align(Alignment.CenterHorizontally)
                        .heightIn(min = 48.dp)
                ) {
                    Text(
                        text = if (analyzing) "Analyzing…" else "Analyze a video",
                        style = MaterialTheme.typography.bodyLarge,
                        color = GymColors.OnSurfaceVariant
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

            // Recent checks: flat rows after the hero's set.
            val earlierSets = recentSets.drop(1)
            if (recentSets.isEmpty()) {
                Text(
                    text = "No analyzed sets yet. Your first form check will show up " +
                        "here with a per-rep score and one fix to work on.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = GymColors.OnSurfaceVariant
                )
            } else if (earlierSets.isNotEmpty()) {
                Column {
                    Text(
                        text = "Recent checks",
                        style = MaterialTheme.typography.titleMedium,
                        color = GymColors.OnSurfaceVariant,
                        modifier = Modifier.padding(bottom = 4.dp)
                    )
                    val visibleSets = if (recentExpanded) earlierSets
                    else earlierSets.take(3)
                    visibleSets.forEach { rec ->
                        val res = rec.output.result
                        HorizontalDivider(
                            thickness = 1.dp, color = GymColors.OutlineVariant
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 56.dp)
                                .clickable { onOpenSet(rec.id) }
                                .semantics { role = Role.Button }
                                .padding(vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    text = ExerciseDisplayNames.labelFor(res.exercise),
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = GymColors.OnSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${res.reps.size} reps · ${rec.sourceLabel} · " +
                                        (res.summary.fixFirst
                                            ?: "No faults flagged in the checks we could measure"),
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
                                    color = GymColors.OnSurfaceVariant
                                )
                            }
                            Text(
                                text = res.summary.score?.toString() ?: "--",
                                style = GymTokens.Type.StatNumberCompact.tabular(),
                                color = scoreAccentColor(res.summary.score)
                            )
                        }
                    }
                    HorizontalDivider(thickness = 1.dp, color = GymColors.OutlineVariant)
                    if (earlierSets.size > 3) {
                        TextButton(
                            onClick = { recentExpanded = !recentExpanded },
                            modifier = Modifier.heightIn(min = 48.dp)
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

            // Next targets only when the caller supplies real ones.
            if (nextTargets.isNotEmpty()) {
                Column {
                    Text(
                        text = "Next targets",
                        style = MaterialTheme.typography.titleMedium,
                        color = GymColors.OnSurfaceVariant,
                        modifier = Modifier.padding(bottom = 4.dp)
                    )
                    nextTargets.forEach { (name, prescription) ->
                        HorizontalDivider(
                            thickness = 1.dp, color = GymColors.OutlineVariant
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 56.dp)
                                .padding(vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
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
                                style = GymMono.Small,
                                color = GymColors.OnSurfaceVariant,
                                textAlign = TextAlign.End,
                                modifier = Modifier.widthIn(max = 180.dp)
                            )
                        }
                    }
                    HorizontalDivider(thickness = 1.dp, color = GymColors.OutlineVariant)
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
internal fun coachGateQualifier(gate: StandardGate?): String =
    gateQualifierLabel(gate)

/**
 * Clean-set wording scoped to what was actually checked. Only an
 * A-class full check with nothing unmeasured may claim all checks
 * passed; B/C/unknown/not-measured stay scoped.
 */
internal fun cleanSetText(gate: StandardGate?, notMeasuredCount: Int): String =
    when {
        gate == StandardGate.A_CUE_READY && notMeasuredCount == 0 ->
            "Clean form \u2014 all checks passed."
        gate == StandardGate.B_LIMITED ->
            "No faults flagged in the range and tempo checks."
        gate == StandardGate.C_LIMITED ->
            "No faults flagged in the range-of-motion check."
        else ->
            "No faults flagged in the checks we could measure."
    }

/** Plain-words version of identifyExercise's identWhy for the fallback banner. */
internal fun autoDetectReasonText(identWhy: String): String =
    if (identWhy == "no clear pattern") {
        "The movement pattern wasn't clear enough to name the lift. " +
            "A side-on clip with your whole body in frame works best."
    } else {
        "We saw: $identWhy, but that wasn't enough to name the lift confidently."
    }
