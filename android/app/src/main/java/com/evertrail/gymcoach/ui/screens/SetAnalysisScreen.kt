package com.evertrail.gymcoach.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.evertrail.gymcoach.BuildConfig
import com.evertrail.gymcoach.llm.LlmCoachResponse
import com.evertrail.gymcoach.trainer.AnalysisTypes
import com.evertrail.gymcoach.trainer.Rep
import com.evertrail.gymcoach.ui.components.*
import com.evertrail.gymcoach.ui.models.AnalyzedSetRecord
import com.evertrail.gymcoach.ui.theme.GymColors
import com.evertrail.gymcoach.ui.theme.GymStatus
import com.evertrail.gymcoach.ui.theme.GymTokens
import com.evertrail.gymcoach.ui.theme.GymMono
import com.evertrail.gymcoach.ui.theme.GymMotion
import com.evertrail.gymcoach.ui.theme.tabular
import java.util.Locale
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private fun Rep.timeRange(fps: Double): String =
    String.format(Locale.US, "%.1f–%.1f s", t0 / fps, t1 / fps)

/**
 * Score count-up 0 -> [score] over ~700ms ease-out, keyed by [key] so
 * it runs once per record. Null score stays null ("--"); reduced
 * motion shows the final score immediately.
 */
@Composable
private fun rememberCountUpScore(score: Int?, key: Any): Int? {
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
    return score?.let {
        animated.value.roundToInt().coerceIn(0, maxOf(it, 0))
    }
}

/**
 * Count-up score text, isolated so the per-frame value read only
 * recomposes this Text, not the whole screen.
 */
@Composable
private fun CountUpScoreText(score: Int?, key: Any) {
    val animatedScore = rememberCountUpScore(score, key)
    Text(
        text = animatedScore?.toString() ?: "--",
        style = GymTokens.Type.StatNumber.copy(
            fontSize = 44.sp, lineHeight = 44.sp
        ).tabular(),
        color = GymColors.OnSurface
    )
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

/**
 * Set analysis, decluttered: one grouped hero card (count-up score +
 * the one fix + a quiet not-measured line that expands), measured
 * bars in a grouped card, then collapsed grouped sections
 * for measurement details, rep-by-rep checks and the AI coach.
 * Skeleton replay and warnings stay visible — they are the evidence.
 * Every fact is rendered once; nothing honest is hidden, only folded.
 */
@Composable
fun SetAnalysisScreen(
    record: AnalyzedSetRecord,
    deepseekKey: String,
    hasEnvKey: Boolean,
    llmLoading: Boolean,
    onDeepSeekKeyChange: (String) -> Unit,
    onAskCoach: () -> Unit,
    onOpenProfileLab: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    onCheckAnotherSet: () -> Unit = onBack
) {
    val context = LocalContext.current
    val out = record.output
    val r = out.result
    val countOnly = r.analysisType == AnalysisTypes.COUNT_REPS
    val review = r.analysisType == AnalysisTypes.REVIEW
    val llmResp: LlmCoachResponse? = record.llmResp
    val gate = rememberCoachGate(r.exercise)
    var snapIndex by remember(record.id) { mutableIntStateOf(0) }
    val reportScroll = rememberScrollState()
    val replayScope = rememberCoroutineScope()
    var expandedRepIdx by remember(record.id) { mutableIntStateOf(-1) }
    var notMeasuredExpanded by rememberSaveable(record.id) { mutableStateOf(false) }
    var detailsExpanded by rememberSaveable(record.id) { mutableStateOf(false) }
    var repsExpanded by rememberSaveable(record.id) { mutableStateOf(false) }
    // Open by default once a coach reply exists, so the result of
    // tapping Ask is never hidden behind the fold it came from.
    var aiExpanded by rememberSaveable(record.id, llmResp != null) {
        mutableStateOf(llmResp != null)
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(GymColors.Background)
    ) {
        // Fixed header: back, title, overflow (dev/AI actions demoted).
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
                text = "${ExerciseDisplayNames.labelFor(r.exercise)} analysis",
                style = MaterialTheme.typography.titleLarge,
                color = GymColors.OnSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
                textAlign = androidx.compose.ui.text.style.TextAlign.Center
            )
            GymOverflowButton(
                contentDescription = "More analysis options",
                containerColor = GymColors.Background,
                actions = buildList {
                    add(GymMenuAction("Ask AI coach", onClick = { aiExpanded = true }))
                    if (BuildConfig.DEBUG) {
                        add(
                            GymMenuAction("Copy JSON", onClick = {
                                val cm = context.getSystemService(
                                    Context.CLIPBOARD_SERVICE
                                ) as ClipboardManager
                                cm.setPrimaryClip(
                                    ClipData.newPlainText("workout_json", out.jsonString)
                                )
                                Toast.makeText(
                                    context,
                                    "Copied JSON (${out.jsonString.length} chars)",
                                    Toast.LENGTH_SHORT
                                ).show()
                            })
                        )
                    }
                }
            )
        }

        // Scrollable report
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(reportScroll)
                .padding(horizontal = GymTokens.Spacing.ScreenPadding, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            // Skeleton evidence first: what the camera actually saw.
            if (out.snapshots.isNotEmpty()) {
                SkeletonAlignmentCard(
                    snapshots = out.snapshots,
                    track = r.track,
                    fps = r.fps,
                    snapIndex = snapIndex,
                    onSnapIndexChange = { snapIndex = it }
                )
            }

            // Verdict hero card: one count-up score, real gate
            // qualifier, one fix. Count-up and verdict fade are
            // unchanged; the card is only the surface.
            val verdictAlpha = rememberVerdictAlpha(record.id)
            GymGroupedCard {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (!review) CountUpScoreText(r.summary.score, record.id)
                    Text(
                        text = "${r.scopeLabel(gate)} · ${r.reps.size} reps",
                        style = MaterialTheme.typography.bodyMedium,
                        color = GymColors.OnSurfaceVariant,
                        modifier = Modifier
                            .weight(1f)
                            .graphicsLayer { alpha = verdictAlpha.value }
                    )
                }
                val fix = r.summary.fixFirst
                if (fix != null) {
                    Text(
                        text = fix,
                        style = MaterialTheme.typography.displaySmall.copy(
                            fontWeight = FontWeight.Bold, lineHeight = 34.sp
                        ),
                        color = GymColors.OnSurface,
                        modifier = Modifier.graphicsLayer { alpha = verdictAlpha.value }
                    )
                    r.summary.repeated?.let { rep ->
                        Text(
                            text = "${rep.label} · ${rep.count} of ${rep.nReps} checked reps",
                            style = MaterialTheme.typography.bodyMedium,
                            color = GymColors.OnWarningContainer
                        )
                    }
                    r.summary.fixFirstRep?.let { index ->
                        val example = r.reps[index - 1].rep
                        Text(
                            text = "Rep $index · ${example.timeRange(r.fps)}",
                            style = MaterialTheme.typography.bodyMedium.tabular(),
                            color = GymColors.OnSurfaceVariant
                        )
                    }
                } else {
                    Text(
                        text = r.verdictText(gate),
                        style = MaterialTheme.typography.displaySmall.copy(
                            fontWeight = FontWeight.Bold, lineHeight = 34.sp
                        ),
                        color = GymColors.OnSurface,
                        modifier = Modifier.graphicsLayer { alpha = verdictAlpha.value }
                    )
                }
            }
            }

            CoachingDataExport(out.recording, r, out.benchmark, record.catalogSlug)
            r.observations.forEach { observation ->
                GymGroupedCard {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(observation.title, style = MaterialTheme.typography.titleMedium,
                            color = GymColors.OnSurface)
                        Text(observation.text, style = MaterialTheme.typography.bodyMedium,
                            color = GymColors.OnSurfaceVariant)
                        observation.rep?.let { index ->
                            r.reps.getOrNull(index - 1)?.let { example ->
                                Text("Rep $index · ${example.rep.timeRange(r.fps)}",
                                    style = MaterialTheme.typography.bodySmall.tabular(), color = GymColors.Primary)
                                Row {
                                    val rep = example.rep
                                    listOf(rep.t0 to "Start", rep.tMid to "Turn", rep.t1 to "End").forEach { (frame, label) ->
                                        val snap = out.snapshots.indexOfFirst { it.frameIndex == frame }
                                        if (snap >= 0) TextButton(onClick = {
                                            snapIndex = snap
                                            replayScope.launch { reportScroll.scrollTo(0) }
                                        }) { Text(label) }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // What was measured: at most three plain-language rows,
            // worst first, averaged over the reps that measured them.
            if (!review) Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = "What was measured",
                    style = MaterialTheme.typography.titleMedium,
                    color = GymColors.OnSurface
                )
                val measuredRows = remember(r) {
                    r.reps.flatMap { it.items }
                        .filter { it.score != null }
                        .groupBy { it.id }
                        .map { (_, items) ->
                            items.first().label to
                                items.mapNotNull { it.score }.average()
                        }
                        .sortedBy { it.second }
                        .take(3)
                }
                GymGroupedCard {
                if (measuredRows.isEmpty()) {
                    Text(
                        text = when {
                            countOnly -> "Only complete rep times are shown."
                            r.reps.any { rep -> rep.items.any { it.value != null } } ->
                                "Expand each rep to compare your angles with the reference."
                            else -> "No checks could be measured from this clip."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = GymColors.OnSurfaceVariant,
                        modifier = Modifier.padding(16.dp)
                    )
                }
                measuredRows.forEachIndexed { index, (label, avgScore) ->
                    if (index > 0) {
                        HorizontalDivider(
                            thickness = 1.dp, color = GymColors.OutlineVariant
                        )
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 56.dp)
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.bodyLarge,
                            color = GymColors.OnSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        val barColor = when {
                            avgScore >= 0.85 -> GymColors.Success
                            avgScore >= 0.6 -> GymColors.Warning
                            else -> GymColors.Error
                        }
                        key(label) {
                            val reducedMotion = rememberReducedMotion()
                            var barStarted by remember(label) {
                                mutableStateOf(false)
                            }
                            LaunchedEffect(label) { barStarted = true }
                            val barFraction by animateFloatAsState(
                                targetValue = if (barStarted || reducedMotion) {
                                    avgScore.toFloat().coerceIn(0.04f, 1f)
                                } else {
                                    0.04f
                                },
                                animationSpec = if (reducedMotion) {
                                    snap()
                                } else {
                                    tween(
                                        600,
                                        easing = GymMotion.EaseSurfaceEnter
                                    )
                                },
                                label = "measuredBar"
                            )
                            Box(
                                modifier = Modifier
                                    .width(96.dp)
                                    .height(6.dp)
                                    .clip(CircleShape)
                                    .background(GymColors.SurfaceContainerHighest)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .fillMaxHeight()
                                        .graphicsLayer {
                                            scaleX = barFraction
                                            transformOrigin =
                                                TransformOrigin(0f, 0.5f)
                                        }
                                        .background(barColor)
                                )
                            }
                        }
                        Text(
                            text = when {
                                avgScore >= 0.85 -> "Good"
                                avgScore >= 0.6 -> "Watch"
                                else -> "Check"
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = barColor,
                            modifier = Modifier.width(52.dp),
                            textAlign = androidx.compose.ui.text.style.TextAlign.End
                        )
                    }
                }
                }
            }

            // Not-measured honesty: one quiet line, expandable.
            if (review) {
                Text("Angles are estimates from this camera view. Expand each rep for measurements.",
                    style = MaterialTheme.typography.bodyMedium, color = GymColors.OnSurfaceVariant)
            } else if (r.notMeasured.isEmpty() && r.observations.none { it.id == "back_unavailable" } && !countOnly) {
                Text(
                    text = if (r.reps.any { rep -> rep.items.any { it.value == null } }) {
                        "Some checks were only visible on part of the set."
                    } else "All checks measured from this angle.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = GymColors.OnSurfaceVariant
                )
            } else if (r.notMeasured.isNotEmpty()) {
                GymGroupedCard {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .clickable { notMeasuredExpanded = !notMeasuredExpanded }
                            .semantics {
                                role = Role.Button
                                stateDescription =
                                    if (notMeasuredExpanded) "Expanded" else "Collapsed"
                            }
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "${r.notMeasured.size} check(s) not measured from this " +
                                "angle — we show what we cannot see",
                            style = MaterialTheme.typography.bodyMedium,
                            color = GymColors.OnSurfaceVariant,
                            modifier = Modifier.weight(1f)
                        )
                        Icon(
                            imageVector = if (notMeasuredExpanded) {
                                GymIcons.ChevronUp
                            } else {
                                GymIcons.ChevronDown
                            },
                            contentDescription = if (notMeasuredExpanded) {
                                "Hide not-measured checks"
                            } else {
                                "Show not-measured checks"
                            },
                            tint = GymColors.OnSurfaceVariant,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                    AnimatedVisibility(
                        visible = notMeasuredExpanded,
                        enter = fadeIn(tween(GymMotion.SURFACE_ENTER_MS)) + expandVertically(),
                        exit = fadeOut(tween(GymMotion.SURFACE_EXIT_MS)) + shrinkVertically()
                    ) {
                        Column(
                            modifier = Modifier.padding(
                                start = 16.dp, end = 16.dp, bottom = 16.dp
                            ),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            r.notMeasured.forEach { nm ->
                                Text(
                                    text = "${nm.label}: ${nm.reason}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = GymColors.OnSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }

            // Warnings (if any) stay visible — safety-relevant.
            if (r.warnings.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    r.warnings.forEach { w ->
                        StatusBanner(
                            text = w,
                            tone = BannerTone.WARNING,
                            icon = GymIcons.Warning
                        )
                    }
                }
            }

            // Folded sections: details, reps, AI — one grouped
            // card each.
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                AnalysisExpandSection(
                    title = "Measurement details",
                    leading = { GymIconChip(icon = GymIcons.Ruler) },
                    expanded = detailsExpanded,
                    onToggle = { detailsExpanded = !detailsExpanded }
                ) {
                    val viewPretty = r.view.replaceFirstChar { it.uppercaseChar() } + " View"
                    val yawTxt = r.cameraYawErrorDeg?.let {
                        String.format(Locale.US, "Yaw ~%.0f°", it)
                    } ?: "Yaw --"
                    Text(
                        text = "$viewPretty • ${r.angleMode} Angles • $yawTxt",
                        style = GymMono.Small,
                        color = GymColors.OnSurfaceVariant
                    )
                    val velLoss = r.summary.velocityLossPct
                    val trend = r.summary.scoreTrendDelta
                    if (velLoss != null || trend != null) {
                        val parts = buildList {
                            if (velLoss != null) {
                                add(
                                    if (velLoss >= 5.0) {
                                        String.format(Locale.US, "Velocity drop %.0f%%", velLoss)
                                    } else {
                                        "Steady velocity"
                                    }
                                )
                            }
                            if (trend != null) {
                                val sign = if (trend > 0) "+" else ""
                                add("Form $sign$trend pts")
                            }
                        }
                        Text(
                            text = parts.joinToString(" • "),
                            style = GymMono.Small,
                            color = if ((velLoss ?: 0.0) >= 20.0 || (trend ?: 0) <= -10) {
                                GymColors.Warning
                            } else {
                                GymColors.OnSurfaceVariant
                            }
                        )
                    }
                    val calibrationText = if (r.anatomyAdjustments.isNotEmpty()) {
                        r.anatomyAdjustments.joinToString("\n")
                    } else {
                        String.format(
                            Locale.US,
                            "Scale %.3f cm/px (%s) • Outliers cleaned: %d",
                            r.calibration.cmPerPx,
                            r.calibration.method,
                            r.sanitizedOutliers
                        )
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = GymIcons.Ruler,
                            contentDescription = null,
                            tint = GymColors.OnSurfaceVariant,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = calibrationText,
                            style = MaterialTheme.typography.bodyMedium.tabular(),
                            color = GymColors.OnSurfaceVariant,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                AnalysisExpandSection(
                    title = "Rep-by-rep",
                    leading = { GymIconChip(icon = GymIcons.Repeat) },
                    subtitle = if (countOnly) "Rep times" else "${r.reps.size} reps · tap a rep for details",
                    expanded = repsExpanded,
                    onToggle = { repsExpanded = !repsExpanded }
                ) {
                    r.reps.forEachIndexed { idx, rep ->
                        val lift = rep.metrics["lift_s"]
                            ?.let { String.format(Locale.US, "%.1fs", it) } ?: "--"
                        val lower = rep.metrics[if (review) "return_s" else "lower_s"]
                            ?.let { String.format(Locale.US, "%.1fs", it) } ?: "--"
                        val accent = scoreAccentColor(rep.score)
                        val isExpanded = expandedRepIdx == idx
                        if (idx > 0) {
                            HorizontalDivider(
                                thickness = 1.dp,
                                color = GymColors.OutlineVariant
                            )
                        }
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(enabled = !countOnly && rep.items.isNotEmpty()) {
                                    expandedRepIdx = if (isExpanded) -1 else idx
                                }
                                .semantics {
                                    role = Role.Button
                                    stateDescription =
                                        if (isExpanded) "Expanded" else "Collapsed"
                                }
                                .padding(vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Rep ${idx + 1}",
                                        style = MaterialTheme.typography.titleSmall,
                                        color = GymColors.OnSurface
                                    )
                                    Text(
                                        text = rep.rep.timeRange(r.fps) + when {
                                            lift == "--" && lower == "--" -> ""
                                            review -> " · $lift lift / $lower return"
                                            else -> " · $lift up / $lower down"
                                        },
                                        style = GymMono.XSmall,
                                        color = GymColors.OnSurfaceVariant
                                    )
                                }
                                if (rep.score != null) {
                                    Text(
                                        text = rep.score.toString(),
                                        style = GymTokens.Type.StatNumberCompact.tabular(),
                                        color = accent
                                    )
                                    Spacer(Modifier.width(8.dp))
                                }
                                if (!countOnly && rep.items.isNotEmpty()) Icon(
                                    imageVector = if (isExpanded) {
                                        GymIcons.ChevronUp
                                    } else {
                                        GymIcons.ChevronDown
                                    },
                                    contentDescription = if (isExpanded) {
                                        "Collapse checks"
                                    } else {
                                        "Expand checks"
                                    },
                                    tint = GymColors.OnSurfaceVariant,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                            val checked = rep.items.count { it.passed != null }
                            Text(
                                text = rep.trackingNote ?: rep.topFix ?: when {
                                    countOnly -> "Rep counted"
                                    review -> "Movement and timing"
                                    checked > 0 -> "Passed $checked measured checks"
                                    rep.items.any { it.value != null } -> "Range compared with the reference"
                                    else -> "Form could not be measured"
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = when {
                                    rep.topFix != null -> GymColors.OnWarningContainer
                                    checked > 0 -> GymColors.OnSuccessContainer
                                    else -> GymColors.OnSurfaceVariant
                                }
                            )
                            rep.metrics["back_outline_change_pct"]?.let { change ->
                                Text(String.format(Locale.US, "Back outline shift · %+.1f%% of torso length", change),
                                    style = MaterialTheme.typography.bodySmall, color = GymColors.OnSurfaceVariant)
                            }
                            AnimatedVisibility(
                                visible = isExpanded && !countOnly && rep.items.isNotEmpty(),
                                enter = fadeIn(tween(GymMotion.SURFACE_ENTER_MS)) + expandVertically(),
                                exit = fadeOut(tween(GymMotion.SURFACE_EXIT_MS)) + shrinkVertically()
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = 8.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    rep.items.forEach { item ->
                                        val itemScore = item.score
                                        val itemColor = when {
                                            item.passed == true -> GymColors.Success
                                            item.passed == false && (itemScore ?: 0.0) < 0.55 ->
                                                GymColors.Error
                                            item.passed == false -> GymColors.Warning
                                            else -> GymColors.Outline
                                        }
                                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                    modifier = Modifier.weight(1f)
                                                ) {
                                                    Box(
                                                        modifier = Modifier
                                                            .size(8.dp)
                                                            .clip(CircleShape)
                                                            .background(itemColor)
                                                    )
                                                    Text(
                                                        text = item.label,
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = GymColors.OnSurface,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                }
                                                Spacer(Modifier.width(8.dp))
                                                Text(
                                                    text = item.value
                                                        ?.let { String.format(Locale.US, "%.1f", it) }
                                                        ?: "--",
                                                    style = GymMono.XSmall,
                                                    color = itemColor
                                                )
                                            }
                                            val frac = (itemScore ?: 0.0).toFloat()
                                                .coerceIn(0.04f, 1f)
                                            if (itemScore != null) Box(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .height(4.dp)
                                                    .clip(CircleShape)
                                                    .background(GymColors.SurfaceContainerHighest)
                                            ) {
                                                Box(
                                                    modifier = Modifier
                                                        .fillMaxWidth(frac)
                                                        .fillMaxHeight()
                                                        .clip(CircleShape)
                                                        .background(itemColor)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                AnalysisExpandSection(
                    title = "Ask AI coach",
                    leading = { GymIconChip(icon = GymIcons.Bolt) },
                    subtitle = if (llmResp != null) "Coach reply ready" else null,
                    expanded = aiExpanded,
                    onToggle = { aiExpanded = !aiExpanded }
                ) {
                    if (deepseekKey.isBlank() && !hasEnvKey) {
                        Text(
                            text = "Add your AI coach key in Profile",
                            style = MaterialTheme.typography.labelMedium,
                            color = GymColors.Primary,
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .clickable(onClick = onOpenProfileLab)
                                .semantics { role = Role.Button }
                                .padding(vertical = 12.dp)
                        )
                        if (BuildConfig.DEBUG) {
                            OutlinedTextField(
                                value = deepseekKey,
                                onValueChange = onDeepSeekKeyChange,
                                label = { Text("DeepSeek API Key") },
                                visualTransformation = PasswordVisualTransformation(),
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        GymPrimaryButton(
                            text = if (llmLoading) "Analyzing..." else "Ask AI coach",
                            onClick = onAskCoach,
                            enabled = deepseekKey.isNotBlank() && !llmLoading,
                            modifier = Modifier.weight(1f)
                        )
                        if (BuildConfig.DEBUG) {
                        GymSecondaryButton(
                            text = "Copy JSON",
                            icon = GymIcons.Copy,
                            onClick = {
                                val cm = context.getSystemService(
                                    Context.CLIPBOARD_SERVICE
                                ) as ClipboardManager
                                cm.setPrimaryClip(
                                    ClipData.newPlainText("workout_json", out.jsonString)
                                )
                                Toast.makeText(
                                    context,
                                    "Copied JSON (${out.jsonString.length} chars)",
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                        )
                        }
                    }
                    if (BuildConfig.DEBUG) {
                        Text(
                            text = String.format(
                                Locale.US,
                                "%.1f KB JSON",
                                out.jsonString.toByteArray().size / 1024.0
                            ),
                            style = GymMono.XSmall,
                            color = GymColors.OnSurfaceVariant
                        )
                    }

                    llmResp?.let { resp ->
                        val verified = resp.validationProblems.isEmpty() && !resp.usedFallback
                        val badgeText = when {
                            resp.usedFallback -> "Fallback template report (LLM unavailable)"
                            verified -> "All numbers verified"
                            else -> "Validator flags: " +
                                resp.validationProblems.joinToString("; ")
                        }
                        Text(
                            text = if (BuildConfig.DEBUG) "$badgeText · ${resp.latencyMs} ms" else badgeText,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (verified) {
                                GymColors.OnSuccessContainer
                            } else {
                                GymColors.OnSurfaceVariant
                            }
                        )

                        val cr = resp.report
                        if (cr.summary.isNotBlank()) {
                            Text(
                                text = cr.summary,
                                style = MaterialTheme.typography.bodyMedium,
                                color = GymColors.OnSurface
                            )
                        }

                        cr.fixes.take(1).forEachIndexed { idx, fx ->
                            if (idx > 0) {
                                HorizontalDivider(
                                    thickness = 1.dp,
                                    color = GymColors.OutlineVariant
                                )
                            }
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    text = fx.title,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = GymColors.OnSurface
                                )
                                if (fx.why.isNotBlank()) {
                                    Text(
                                        text = fx.why,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = GymColors.OnSurfaceVariant
                                    )
                                }
                                if (fx.cue.isNotBlank()) {
                                    Text(
                                        text = "Cue: ${fx.cue}",
                                        style = MaterialTheme.typography.bodyMedium
                                            .copy(fontWeight = FontWeight.SemiBold),
                                        color = GymColors.OnSurface
                                    )
                                }
                                if (fx.drill.isNotBlank()) {
                                    Text(
                                        text = "Drill: ${fx.drill}",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = GymColors.OnSurfaceVariant
                                    )
                                }
                                if (fx.evidence.isNotEmpty()) {
                                    Text(
                                        text = fx.evidence.joinToString(" · ") { ev ->
                                            "${ev.metric}=${ev.value}"
                                        },
                                        style = GymMono.XSmall,
                                        color = GymColors.OnSurfaceVariant
                                    )
                                }
                            }
                        }

                        if (cr.fixes.size > 1) {
                            Text(
                                text = "The coach noted ${cr.fixes.size - 1} more " +
                                    "suggestion(s); start with the one fix above.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = GymColors.OnSurfaceVariant
                            )
                        }
                        if (cr.goodNews.isNotBlank()) {
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    text = "What went well",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = GymColors.OnSurface
                                )
                                Text(
                                    text = cr.goodNews,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = GymColors.OnSurfaceVariant
                                )
                            }
                        }

                        // The AI's not-measured note stays as quiet text;
                        // the hero line above is the one canonical list.
                        if (cr.notMeasuredNote.isNotBlank()) {
                            Text(
                                text = "Not measured: ${cr.notMeasuredNote}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = GymColors.OnSurfaceVariant
                            )
                        }

                        if (cr.safetyNote.isNotBlank()) {
                            Text(
                                text = cr.safetyNote,
                                style = MaterialTheme.typography.labelSmall
                                    .copy(fontStyle = FontStyle.Italic),
                                color = GymColors.OnSurfaceVariant
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
        }

        // Sticky thumb-zone primary above the nav.
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(GymColors.Background)
                .navigationBarsPadding()
                .padding(horizontal = GymTokens.Spacing.ScreenPadding, vertical = 12.dp)
        ) {
            GymPrimaryButton(
                text = "Check another set",
                onClick = onCheckAnotherSet,
                modifier = Modifier.fillMaxWidth().heightIn(min = 60.dp)
            )
        }
    }
}

/** One collapsed section in a grouped card: header row (icon chip,
 * title, chevron) expanding content in place inside the card. */
@Composable
private fun AnalysisExpandSection(
    title: String,
    subtitle: String? = null,
    expanded: Boolean,
    onToggle: () -> Unit,
    leading: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    GymGroupedCard {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .clickable(onClick = onToggle)
                .semantics {
                    role = Role.Button
                    stateDescription = if (expanded) "Expanded" else "Collapsed"
                }
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (leading != null) leading()
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium
                        .copy(fontWeight = FontWeight.SemiBold),
                    color = GymColors.OnSurface
                )
                if (subtitle != null) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodyMedium,
                        color = GymColors.OnSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Icon(
                imageVector = if (expanded) GymIcons.ChevronUp else GymIcons.ChevronDown,
                contentDescription = if (expanded) "Collapse $title" else "Expand $title",
                tint = GymColors.OnSurfaceVariant,
                modifier = Modifier.size(18.dp)
            )
        }
        AnimatedVisibility(
            visible = expanded,
            enter = fadeIn(tween(GymMotion.SURFACE_ENTER_MS)) + expandVertically(),
            exit = fadeOut(tween(GymMotion.SURFACE_EXIT_MS)) + shrinkVertically()
        ) {
            Column(
                modifier = Modifier.padding(
                    start = 16.dp, end = 16.dp, bottom = 16.dp
                ),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                content = content
            )
        }
    }
}
