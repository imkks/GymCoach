package com.evertrail.gymcoach.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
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
import com.evertrail.gymcoach.llm.LlmCoachResponse
import com.evertrail.gymcoach.ui.components.*
import com.evertrail.gymcoach.ui.models.AnalyzedSetRecord
import com.evertrail.gymcoach.ui.theme.GymColors
import com.evertrail.gymcoach.ui.theme.GymStatus
import com.evertrail.gymcoach.ui.theme.GymTokens
import com.evertrail.gymcoach.ui.theme.GymMono
import com.evertrail.gymcoach.ui.theme.GymMotion
import com.evertrail.gymcoach.ui.theme.tabular
import java.util.Locale

/**
 * Set analysis, decluttered: one hero surface (score + the one fix +
 * a quiet not-measured line that expands), then collapsed sections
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
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val out = record.output
    val r = out.result
    val llmResp: LlmCoachResponse? = record.llmResp
    var snapIndex by remember(record.id) { mutableIntStateOf(0) }
    var expandedRepIdx by remember(record.id) { mutableIntStateOf(-1) }
    var notMeasuredExpanded by rememberSaveable(record.id) { mutableStateOf(false) }
    var detailsExpanded by rememberSaveable(record.id) { mutableStateOf(false) }
    var repsExpanded by rememberSaveable(record.id) { mutableStateOf(false) }
    // Open by default once a coach reply exists, so the result of
    // tapping Ask is never hidden behind the fold it came from.
    var aiExpanded by rememberSaveable(record.id, llmResp != null) {
        mutableStateOf(llmResp != null)
    }

    val durationSec = remember(r.track.size, r.fps) {
        if (r.fps > 0.1) (r.track.size / r.fps).toInt().coerceAtLeast(0) else 0
    }
    val durationFormatted = String.format(Locale.US, "%02d:%02d", durationSec / 60, durationSec % 60)

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(GymColors.Background)
    ) {
        // Sticky header
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(GymColors.Surface)
                .statusBarsPadding()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    GymIconCircleButton(
                        icon = GymIcons.ArrowBack,
                        contentDescription = "Back",
                        onClick = onBack,
                        size = 48.dp
                    )
                    Column {
                        Text(
                            text = "Set Analysis",
                            style = MaterialTheme.typography.titleLarge,
                            color = GymColors.OnSurface
                        )
                        Text(
                            text = "${r.label} · ${record.sourceLabel}",
                            style = MaterialTheme.typography.bodySmall,
                            color = GymColors.OnSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Text(
                    text = durationFormatted,
                    style = GymMono.Small,
                    color = GymColors.OnSurfaceVariant
                )
            }
            HorizontalDivider(thickness = 1.dp, color = GymColors.OutlineVariant)
        }

        // Scrollable report
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = GymTokens.Spacing.ScreenPadding, vertical = 16.dp)
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            // Hero: score + one fix + not-measured, one surface.
            GymCard(contentPadding = PaddingValues(GymTokens.Spacing.CardPadding)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = "Form score",
                            style = MaterialTheme.typography.labelMedium,
                            color = GymColors.OnSurfaceVariant
                        )
                        Text(
                            text = "${r.label} — ${r.reps.size} reps",
                            style = MaterialTheme.typography.headlineLarge.tabular(),
                            color = GymColors.OnSurface
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    ScoreRing(
                        score = r.summary.score,
                        size = 104.dp,
                        strokeWidth = 8.dp,
                        showDenominator = true
                    )
                }

                HorizontalDivider(thickness = 1.dp, color = GymColors.OutlineVariant)

                val fix = r.summary.fixFirst
                if (fix != null) {
                    StatusChip(status = GymStatus.WARN, label = "One fix first")
                    Text(
                        text = fix,
                        style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                        color = GymColors.OnSurface
                    )
                    r.summary.repeated?.let { rep ->
                        Text(
                            text = "${rep.label} · ${rep.count} of ${rep.nReps} reps",
                            style = GymMono.Small,
                            color = GymColors.OnSurfaceVariant
                        )
                    }
                } else if (r.summary.score != null) {
                    StatusChip(status = GymStatus.GOOD, label = "Clean set")
                    Text(
                        text = "Clean form — all checks passed.",
                        style = MaterialTheme.typography.titleMedium,
                        color = GymColors.OnSurface
                    )
                }

                // Not-measured honesty: one quiet line, expandable.
                if (r.notMeasured.isEmpty()) {
                    Text(
                        text = "All preset checks measured from this angle.",
                        style = MaterialTheme.typography.bodySmall,
                        color = GymColors.OnSurfaceVariant
                    )
                } else {
                    Column {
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
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "${r.notMeasured.size} check(s) not measured from this angle — we show what we cannot see",
                                style = MaterialTheme.typography.bodySmall,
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
                                modifier = Modifier.padding(bottom = 4.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                r.notMeasured.forEach { nm ->
                                    Text(
                                        text = "${nm.label}: ${nm.reason}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = GymColors.OnSurfaceVariant
                                    )
                                }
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

            // Skeleton replay (on-device evidence)
            if (out.snapshots.isNotEmpty()) {
                SkeletonAlignmentCard(
                    snapshots = out.snapshots,
                    track = r.track,
                    fps = r.fps,
                    snapIndex = snapIndex,
                    onSnapIndexChange = { snapIndex = it }
                )
            }

            // Folded sections: details, reps, AI.
            Column {
                AnalysisExpandSection(
                    title = "Measurement details",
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
                                GymColors.Primary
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
                            tint = GymColors.Primary,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = calibrationText,
                            style = MaterialTheme.typography.bodySmall.tabular(),
                            color = GymColors.OnSurfaceVariant,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                HorizontalDivider(thickness = 1.dp, color = GymColors.OutlineVariant)

                AnalysisExpandSection(
                    title = "Rep-by-rep",
                    subtitle = "${r.reps.size} reps · tap a rep for its checks",
                    expanded = repsExpanded,
                    onToggle = { repsExpanded = !repsExpanded }
                ) {
                    r.reps.forEachIndexed { idx, rep ->
                        val lift = rep.metrics["lift_s"]
                            ?.let { String.format(Locale.US, "%.1fs", it) } ?: "--"
                        val lower = rep.metrics["lower_s"]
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
                                .clickable {
                                    expandedRepIdx = if (isExpanded) -1 else idx
                                }
                                .semantics {
                                    role = Role.Button
                                    stateDescription =
                                        if (isExpanded) "Expanded" else "Collapsed"
                                }
                                .padding(vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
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
                                        text = "$lift up / $lower down",
                                        style = GymMono.XSmall,
                                        color = GymColors.OnSurfaceVariant
                                    )
                                }
                                Text(
                                    text = "${rep.score ?: "--"}",
                                    style = GymTokens.Type.StatNumberCompact.tabular(),
                                    color = accent
                                )
                                Spacer(Modifier.width(6.dp))
                                Icon(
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
                            Text(
                                text = rep.topFix ?: "Good rep — all checks passed",
                                style = MaterialTheme.typography.bodySmall,
                                color = if (rep.topFix != null) {
                                    GymColors.OnWarningContainer
                                } else {
                                    GymColors.OnSuccessContainer
                                }
                            )
                            AnimatedVisibility(
                                visible = isExpanded && rep.items.isNotEmpty(),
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
                                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                    modifier = Modifier.weight(1f)
                                                ) {
                                                    Box(
                                                        modifier = Modifier
                                                            .size(7.dp)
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
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .height(4.dp)
                                                    .clip(CircleShape)
                                                    .background(GymColors.SurfaceContainerHighest)
                                            ) {
                                                if (itemScore != null) {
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
                }

                HorizontalDivider(thickness = 1.dp, color = GymColors.OutlineVariant)

                AnalysisExpandSection(
                    title = "Ask AI coach",
                    subtitle = if (llmResp != null) "Coach reply ready" else null,
                    expanded = aiExpanded,
                    onToggle = { aiExpanded = !aiExpanded }
                ) {
                    if (deepseekKey.isBlank() && !hasEnvKey) {
                        Text(
                            text = "Configure API key in Profile & Engine Lab",
                            style = MaterialTheme.typography.labelMedium,
                            color = GymColors.Primary,
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .clickable(onClick = onOpenProfileLab)
                                .semantics { role = Role.Button }
                                .padding(vertical = 12.dp)
                        )
                        OutlinedTextField(
                            value = deepseekKey,
                            onValueChange = onDeepSeekKeyChange,
                            label = { Text("DeepSeek API Key") },
                            visualTransformation = PasswordVisualTransformation(),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        GymPrimaryButton(
                            text = if (llmLoading) "Analyzing..." else "Ask AI Coach",
                            icon = GymIcons.AiSparkle,
                            onClick = onAskCoach,
                            enabled = deepseekKey.isNotBlank() && !llmLoading,
                            modifier = Modifier.weight(1f)
                        )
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
                    Text(
                        text = String.format(
                            Locale.US,
                            "%.1f KB JSON",
                            out.jsonString.toByteArray().size / 1024.0
                        ),
                        style = GymMono.XSmall,
                        color = GymColors.OnSurfaceVariant
                    )

                    llmResp?.let { resp ->
                        val verified = resp.validationProblems.isEmpty() && !resp.usedFallback
                        val badgeText = when {
                            resp.usedFallback -> "Fallback template report (LLM unavailable)"
                            verified -> "✓ All numbers verified"
                            else -> "⚠ Validator flags: " +
                                resp.validationProblems.joinToString("; ")
                        }
                        Text(
                            text = "$badgeText · ${resp.latencyMs} ms",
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

                        cr.fixes.forEachIndexed { idx, fx ->
                            if (idx > 0) {
                                HorizontalDivider(
                                    thickness = 1.dp,
                                    color = GymColors.OutlineVariant
                                )
                            }
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    text = "${idx + 1}. ${fx.title}",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = GymColors.OnSurface
                                )
                                if (fx.why.isNotBlank()) {
                                    Text(
                                        text = fx.why,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = GymColors.OnSurfaceVariant
                                    )
                                }
                                if (fx.cue.isNotBlank()) {
                                    Text(
                                        text = "Cue: ${fx.cue}",
                                        style = MaterialTheme.typography.bodySmall
                                            .copy(fontWeight = FontWeight.SemiBold),
                                        color = GymColors.Primary
                                    )
                                }
                                if (fx.drill.isNotBlank()) {
                                    Text(
                                        text = "Drill: ${fx.drill}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = GymColors.Secondary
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

                        if (cr.goodNews.isNotBlank()) {
                            StatusBanner(
                                text = cr.goodNews,
                                title = "Good News",
                                tone = BannerTone.SUCCESS,
                                icon = GymIcons.CheckCircle
                            )
                        }

                        // The AI's not-measured note stays as quiet text;
                        // the hero line above is the one canonical list.
                        if (cr.notMeasuredNote.isNotBlank()) {
                            Text(
                                text = "Not measured: ${cr.notMeasuredNote}",
                                style = MaterialTheme.typography.bodySmall,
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
    }
}

/** One collapsed section: 48dp header row expanding content in place. */
@Composable
private fun AnalysisExpandSection(
    title: String,
    subtitle: String? = null,
    expanded: Boolean,
    onToggle: () -> Unit,
    content: @Composable ColumnScope.() -> Unit
) {
    Column {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .clickable(onClick = onToggle)
                .semantics {
                    role = Role.Button
                    stateDescription = if (expanded) "Expanded" else "Collapsed"
                }
                .padding(vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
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
                        style = MaterialTheme.typography.bodySmall,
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
                modifier = Modifier.padding(bottom = 14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                content = content
            )
        }
    }
}
