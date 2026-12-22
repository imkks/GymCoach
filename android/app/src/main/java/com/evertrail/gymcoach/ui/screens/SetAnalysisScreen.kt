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
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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

@OptIn(ExperimentalLayoutApi::class)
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

    val durationSec = remember(r.track.size, r.fps) {
        if (r.fps > 0.1) (r.track.size / r.fps).toInt().coerceAtLeast(0) else 0
    }
    val durationFormatted = String.format(Locale.US, "%02d:%02d", durationSec / 60, durationSec % 60)

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(GymColors.Background)
    ) {
        // Sticky Contextual Header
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
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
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
                        TelemetryLabel(text = "${r.label} · Tier A · ${record.sourceLabel}")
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

        // Scrollable Report Content
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = GymTokens.Spacing.ScreenPadding, vertical = 16.dp)
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // 1. Hero Set Score Card
            GymCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        TelemetryLabel(text = "Form score", color = GymTokens.Palette.Volt)
                        Text(
                            text = "${r.label} — ${r.reps.size} reps",
                            style = MaterialTheme.typography.headlineLarge.tabular(),
                            color = GymColors.OnSurface
                        )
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
                                        if (velLoss >= 5.0) String.format(Locale.US, "Velocity drop %.0f%%", velLoss)
                                        else "Steady velocity"
                                    )
                                }
                                if (trend != null) {
                                    val sign = if (trend > 0) "+" else ""
                                    add("Form $sign$trend pts")
                                }
                            }
                            Text(
                                text = parts.joinToString(" • "),
                                style = GymMono.XSmall,
                                color = if ((velLoss ?: 0.0) >= 20.0 || (trend ?: 0) <= -10) {
                                    GymColors.Warning
                                } else {
                                    GymColors.Primary
                                }
                            )
                        }
                        Text(
                            text = if (r.notMeasured.isEmpty()) {
                                "All preset checks measured from this angle."
                            } else {
                                "${r.notMeasured.size} check(s) not measured — see honesty card below. We show what we cannot see."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = GymColors.OnSurfaceVariant
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    ScoreRing(
                        score = r.summary.score,
                        size = 116.dp,
                        strokeWidth = 8.dp,
                        showDenominator = true
                    )
                }

                // Anatomy Adjustment / Calibration Callout
                val calloutText = if (r.anatomyAdjustments.isNotEmpty()) {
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
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(GymColors.SurfaceContainerHigh)
                        .border(1.dp, GymColors.OutlineVariant, RoundedCornerShape(12.dp))
                        .padding(horizontal = 12.dp, vertical = 10.dp),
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
                        text = calloutText,
                        style = MaterialTheme.typography.bodySmall.tabular(),
                        color = GymColors.OnSurface
                    )
                }
            }

            // One fix first — dominant, directly under the score (Stitch)
            r.summary.fixFirst?.let { fix ->
                GymCard(
                    borderColor = GymTokens.Palette.Volt,
                    contentPadding = PaddingValues(GymTokens.Spacing.CardPadding)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        StatusChip(status = GymStatus.WARN, label = "One fix first")
                        TelemetryLabel(text = "Priority cue")
                    }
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
                }
            }

            // Skeleton replay (on-device)
            if (out.snapshots.isNotEmpty()) {
                SkeletonAlignmentCard(
                    snapshots = out.snapshots,
                    track = r.track,
                    fps = r.fps,
                    snapIndex = snapIndex,
                    onSnapIndexChange = { snapIndex = it }
                )
            }


            // Warnings (if any)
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

            // Honest Not Measured Transparency Chips (from local analyzer)
            if (r.notMeasured.isNotEmpty()) {
                GymCard(containerColor = GymColors.SurfaceContainerLow) {
                    TelemetryLabel(text = "Not measured — honesty card")
                    Text(
                        text = "We show what we cannot see from this angle.",
                        style = MaterialTheme.typography.bodySmall,
                        color = GymColors.OnSurfaceVariant
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        r.notMeasured.forEach { nm ->
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(GymColors.SurfaceContainerHigh)
                                    .border(1.dp, GymColors.OutlineVariant, RoundedCornerShape(10.dp))
                                    .padding(horizontal = 10.dp, vertical = 6.dp)
                            ) {
                                Text(
                                    text = "${nm.label}: ${nm.reason}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = GymColors.OnSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }

            // AI Coach Card
            GymCard {
                val kb = out.jsonString.toByteArray().size / 1024.0
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = GymIcons.AiSparkle,
                            contentDescription = null,
                            tint = GymColors.Primary,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "DeepSeek AI Coach",
                            style = MaterialTheme.typography.titleMedium,
                            color = GymColors.OnSurface
                        )
                    }
                    Text(
                        text = String.format(Locale.US, "%.1f KB JSON", kb),
                        style = GymMono.XSmall,
                        color = GymColors.OnSurfaceVariant
                    )
                }

                if (deepseekKey.isBlank() && !hasEnvKey) {
                    Text(
                        text = "Configure API key in Profile & Engine Lab",
                        style = MaterialTheme.typography.labelMedium,
                        color = GymColors.Primary,
                        modifier = Modifier.clickable(onClick = onOpenProfileLab)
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
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            cm.setPrimaryClip(ClipData.newPlainText("workout_json", out.jsonString))
                            Toast.makeText(context, "Copied JSON (${out.jsonString.length} chars)", Toast.LENGTH_SHORT).show()
                        }
                    )
                }

                llmResp?.let { resp ->
                    val verified = resp.validationProblems.isEmpty() && !resp.usedFallback
                    val badgeText = when {
                        resp.usedFallback -> "Fallback template report (LLM unavailable)"
                        verified -> "✓ All numbers verified"
                        else -> "⚠ Validator flags: ${resp.validationProblems.joinToString("; ")}"
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(if (verified) GymTokens.Palette.VoltContainer else GymTokens.Palette.SurfaceHighest)
                                .border(
                                    1.dp,
                                    if (verified) GymTokens.Palette.Volt else GymTokens.Palette.Outline,
                                    CircleShape
                                )
                                .padding(horizontal = 10.dp, vertical = 4.dp)
                        ) {
                            Text(
                                text = badgeText,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (verified) GymTokens.Palette.OnVoltContainer else GymTokens.Palette.OnSurfaceVariant
                            )
                        }
                        Text(
                            text = "${resp.latencyMs} ms",
                            style = GymMono.XSmall,
                            color = GymColors.OnSurfaceVariant
                        )
                    }

                    val cr = resp.report
                    if (cr.summary.isNotBlank()) {
                        Text(
                            text = cr.summary,
                            style = MaterialTheme.typography.bodyMedium,
                            color = GymColors.OnSurface
                        )
                    }

                    cr.fixes.forEachIndexed { idx, fx ->
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(GymColors.SurfaceContainerLow)
                                .border(1.dp, GymColors.OutlineVariant, RoundedCornerShape(12.dp))
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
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
                                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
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
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                    modifier = Modifier.padding(top = 4.dp)
                                ) {
                                    fx.evidence.forEach { ev ->
                                        Box(
                                            modifier = Modifier
                                                .clip(CircleShape)
                                                .background(GymColors.SurfaceContainerHigh)
                                                .padding(horizontal = 8.dp, vertical = 3.dp)
                                        ) {
                                            Text(
                                                text = "${ev.metric}=${ev.value}",
                                                style = GymMono.XSmall,
                                                color = GymColors.OnSurfaceVariant
                                            )
                                        }
                                    }
                                }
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

                    if (cr.notMeasuredNote.isNotBlank()) {
                        StatusBanner(
                            text = cr.notMeasuredNote,
                            title = "Not Measured",
                            tone = BannerTone.NEUTRAL
                        )
                    }

                    if (cr.safetyNote.isNotBlank()) {
                        Text(
                            text = cr.safetyNote,
                            style = MaterialTheme.typography.labelSmall.copy(fontStyle = FontStyle.Italic),
                            color = GymColors.OnSurfaceVariant
                        )
                    }
                }
            }


            // 5. Rep-by-Rep Breakdown (tap any rep to expand full biomechanical checklist)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                SectionHeader(title = "Rep-by-rep breakdown", modifier = Modifier.weight(1f))
                Text(
                    text = "${r.reps.size} reps · tap for checks",
                    style = GymMono.Small,
                    color = GymColors.OnSurfaceVariant
                )
            }
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                r.reps.forEachIndexed { idx, rep ->
                    val lift = rep.metrics["lift_s"]?.let { String.format(Locale.US, "%.1fs", it) } ?: "--"
                    val lower = rep.metrics["lower_s"]?.let { String.format(Locale.US, "%.1fs", it) } ?: "--"
                    val accent = scoreAccentColor(rep.score)
                    val isExpanded = expandedRepIdx == idx
                    GymCard(
                        onClick = { expandedRepIdx = if (isExpanded) -1 else idx },
                        contentPadding = PaddingValues(14.dp)
                    ) {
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
                                        .background(GymColors.SurfaceContainerHigh)
                                        .border(1.dp, accent, RoundedCornerShape(10.dp)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = "${idx + 1}",
                                        style = GymMono.Medium.copy(fontWeight = FontWeight.Bold),
                                        color = GymColors.OnSurface
                                    )
                                }
                                Column {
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
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .background(GymColors.SurfaceContainerHigh)
                                        .border(1.dp, accent, CircleShape)
                                        .padding(horizontal = 10.dp, vertical = 4.dp)
                                ) {
                                    Text(
                                        text = "${rep.score ?: "--"}",
                                        style = GymTokens.Type.StatNumberCompact,
                                        color = accent
                                    )
                                }
                                Icon(
                                    imageVector = if (isExpanded) GymIcons.ChevronUp else GymIcons.ChevronDown,
                                    contentDescription = if (isExpanded) "Collapse checks" else "Expand checks",
                                    tint = GymColors.OnSurfaceVariant,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                        Text(
                            text = rep.topFix ?: "Good rep — all checks passed",
                            style = MaterialTheme.typography.bodySmall,
                            color = if (rep.topFix != null) GymColors.OnWarningContainer else GymColors.OnSuccessContainer
                        )
                        AnimatedVisibility(
                            visible = isExpanded && rep.items.isNotEmpty(),
                            enter = fadeIn(tween(GymMotion.SURFACE_ENTER_MS)) + expandVertically(),
                            exit = fadeOut(tween(GymMotion.SURFACE_EXIT_MS)) + shrinkVertically()
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 6.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                HorizontalDivider(thickness = 1.dp, color = GymColors.OutlineVariant)
                                rep.items.forEach { item ->
                                    val itemScore = item.score
                                    val itemColor = when {
                                        item.passed == true -> GymColors.Success
                                        item.passed == false && (itemScore ?: 0.0) < 0.55 -> GymColors.Error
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
                                                text = item.value?.let { String.format(Locale.US, "%.1f", it) } ?: "--",
                                                style = GymMono.XSmall,
                                                color = itemColor
                                            )
                                        }
                                        val frac = (itemScore ?: 0.0).toFloat().coerceIn(0.04f, 1f)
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
            Spacer(Modifier.height(8.dp))
        }
    }
}
