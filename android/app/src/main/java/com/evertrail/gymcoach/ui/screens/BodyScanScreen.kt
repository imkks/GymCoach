package com.evertrail.gymcoach.ui.screens

import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.evertrail.gymcoach.profile.BodyProfile
import com.evertrail.gymcoach.profile.BodySegment
import com.evertrail.gymcoach.ui.components.*
import com.evertrail.gymcoach.ui.theme.GymColors
import com.evertrail.gymcoach.ui.theme.GymTokens
import com.evertrail.gymcoach.ui.theme.GymMono
import com.evertrail.gymcoach.ui.theme.GymMotion
import com.evertrail.gymcoach.ui.theme.tabular
import java.util.Locale

@Composable
fun BodyScanScreen(
    bodyProfile: BodyProfile?,
    heightText: String,
    splitScanMode: Boolean,
    scanFullUri: Uri?,
    scanUpperUri: Uri?,
    scanLowerUri: Uri?,
    scanRunning: Boolean,
    scanStatus: String,
    onHeightChange: (String) -> Unit,
    onModeChange: (Boolean) -> Unit,
    onStartLiveScan: () -> Unit,
    onPickFullClip: () -> Unit,
    onPickUpperClip: () -> Unit,
    onPickLowerClip: () -> Unit,
    onRunScanFromClips: () -> Unit,
    onClearProfile: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val canRunFromClips = if (!splitScanMode) scanFullUri != null else (scanUpperUri != null && scanLowerUri != null)
    var showClipPicker by remember { mutableStateOf(false) }
    var showWhy by remember { mutableStateOf(false) }

    LaunchedEffect(scanFullUri, scanUpperUri, scanLowerUri, scanRunning) {
        if (scanFullUri != null || scanUpperUri != null || scanLowerUri != null || scanRunning) {
            showClipPicker = true
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(GymColors.Background)
    ) {
        // Contextual Header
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
                    Text(
                        text = "One-Time Body Scan",
                        style = MaterialTheme.typography.titleLarge,
                        color = GymColors.OnSurface
                    )
                }
                TelemetryLabel(text = "Optional", color = GymTokens.Palette.Volt)
            }
            HorizontalDivider(thickness = 1.dp, color = GymColors.OutlineVariant)
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = GymTokens.Spacing.ScreenPadding, vertical = 16.dp)
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Calm headline + privacy-first card (Stitch)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                TelemetryLabel(text = "Optional calibration", color = GymTokens.Palette.Volt)
                Text(
                    text = "60 seconds, once. Better form checks forever.",
                    style = MaterialTheme.typography.headlineLarge.copy(fontWeight = FontWeight.Bold),
                    color = GymColors.OnSurface
                )
            }
            GymCard(containerColor = GymColors.SurfaceContainerLow) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(
                        imageVector = GymIcons.Lock,
                        contentDescription = null,
                        tint = GymTokens.Palette.Volt,
                        modifier = Modifier.size(22.dp)
                    )
                    Text(
                        text = "Scan runs on-device. Stores bone-length ratios only — no photos or videos saved, never uploaded. Delete anytime.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = GymColors.OnSurface
                    )
                }
            }

            // Mode Selector (Full Body 5s vs Small-Room Split)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(GymColors.SurfaceContainerLow)
                    .border(1.dp, GymColors.OutlineVariant, RoundedCornerShape(12.dp))
                    .padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                val modes = listOf(false to "Full Body (5s)", true to "Small-Room Split")
                modes.forEach { (isSplit, label) ->
                    val selected = splitScanMode == isSplit
                    val bg by animateColorAsState(
                        targetValue = if (selected) GymColors.Primary else Color.Transparent,
                        animationSpec = tween(GymMotion.STATE_CHANGE_MS, easing = GymMotion.EaseStateChange),
                        label = "scanModeBg"
                    )
                    val fg by animateColorAsState(
                        targetValue = if (selected) GymColors.OnPrimary else GymColors.OnSurfaceVariant,
                        animationSpec = tween(GymMotion.STATE_CHANGE_MS, easing = GymMotion.EaseStateChange),
                        label = "scanModeFg"
                    )
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(bg)
                            .clickable(enabled = !scanRunning) { onModeChange(isSplit) }
                            .semantics { role = Role.Tab; this.selected = selected }
                            .padding(vertical = 10.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelMedium,
                            color = fg
                        )
                    }
                }
            }

            // 2-Step Stance Guide + Minimalist Vector Silhouette Canvas
            GymCard(contentPadding = PaddingValues(0.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TelemetryLabel(text = "Pose sequence")
                    Text(
                        text = "2 steps",
                        style = GymMono.Small,
                        color = GymTokens.Palette.Volt
                    )
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(196.dp)
                        .background(GymColors.SurfaceContainerLowest),
                    contentAlignment = Alignment.Center
                ) {
                    BodyScanSilhouetteCanvas(modifier = Modifier.fillMaxSize())
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    StanceStepCard(
                        step = "STEP 1",
                        title = "Face front ~2s",
                        subtitle = if (splitScanMode) "Upper clip: head to hips" else "Arms relaxed at sides",
                        modifier = Modifier.weight(1f)
                    )
                    StanceStepCard(
                        step = "STEP 2",
                        title = "Turn sideways ~2s",
                        subtitle = if (splitScanMode) "Lower clip: hips to ankles" else "Neutral standing profile",
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            // Compact Height Field
            OutlinedTextField(
                value = heightText,
                onValueChange = onHeightChange,
                label = { Text("Your Height (cm)") },
                supportingText = {
                    Text("Ratios are measured from your scan; cm values are scaled by the height you enter.")
                },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                singleLine = true,
                textStyle = GymMono.Medium.copy(color = GymColors.OnSurface),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            )

            // Calibrated Proportions Preview Card
            GymCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SectionHeader(title = "Measurements detected", modifier = Modifier.weight(1f))
                    if (bodyProfile != null) {
                        Text(
                            text = "● Calibrated",
                            style = GymMono.Small,
                            color = GymTokens.Palette.Volt
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    ProportionMetricTile(
                        label = "Height",
                        value = bodyProfile?.let { String.format(Locale.US, "%.0f cm", it.heightCm) }
                            ?: heightText.toDoubleOrNull()?.let { String.format(Locale.US, "%.0f cm", it) }
                            ?: "--",
                        valueColor = GymColors.OnSurface,
                        modifier = Modifier.weight(1f)
                    )
                    ProportionMetricTile(
                        label = "Femur/Torso",
                        value = bodyProfile?.let { String.format(Locale.US, "%.2f", it.thighToTorso) } ?: "--",
                        valueColor = if (bodyProfile != null) GymColors.Primary else GymColors.OnSurfaceVariant,
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(GymColors.SurfaceContainerLow)
                        .border(1.dp, GymColors.OutlineVariant, RoundedCornerShape(12.dp))
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Camera Yaw Guard",
                        style = MaterialTheme.typography.bodySmall,
                        color = GymColors.OnSurfaceVariant
                    )
                    Text(
                        text = "±25°",
                        style = GymMono.Medium,
                        color = GymColors.OnSurface
                    )
                }
                if (bodyProfile != null) {
                    val prof = bodyProfile
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = if (prof.qualityScore.isFinite()) {
                                "Scan quality: ${prof.qualityLabel} (${prof.qualityScore.toInt()}/100) · " +
                                    "${prof.measuredCount}/${BodySegment.ALL.size} segments measured from scan"
                            } else {
                                "Saved before scan-quality tracking; rescan to see measured vs estimated segments."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = GymColors.OnSurfaceVariant
                        )
                        if (prof.assumedSegments.isNotEmpty()) {
                            Text(
                                text = "Estimated from average (not measured): " +
                                    prof.assumedSegments.joinToString(", ") { BodySegment.label(it) },
                                style = MaterialTheme.typography.bodySmall,
                                color = GymColors.OnSurfaceVariant
                            )
                        }
                        prof.warnings
                            .filterNot { it.startsWith("Estimated from average") }
                            .forEach { warning ->
                                StatusBanner(
                                    text = warning,
                                    tone = BannerTone.WARNING,
                                    icon = GymIcons.CustomTune
                                )
                            }
                    }
                }
                AnimatedVisibility(
                    visible = bodyProfile != null,
                    enter = fadeIn(tween(GymMotion.SURFACE_ENTER_MS)) + expandVertically(),
                    exit = fadeOut(tween(GymMotion.SURFACE_EXIT_MS)) + shrinkVertically()
                ) {
                    StatusBanner(
                        text = "Segment lengths calibrate squat depth and hinge angles to your proportions. Squat & Lunge thresholds calibrated.",
                        tone = BannerTone.NEUTRAL,
                        icon = GymIcons.CustomTune
                    )
                }
            }

            // Dual Stitch CTAs: Primary Start Body Scan (live camera) + Secondary Pick Scan Clip (gallery)
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                GymPrimaryButton(
                    text = "Start Body Scan",
                    icon = GymIcons.BodyScan,
                    onClick = onStartLiveScan,
                    enabled = !scanRunning,
                    modifier = Modifier.fillMaxWidth()
                )
                GymSecondaryButton(
                    text = "Pick Scan Clip",
                    icon = GymIcons.VideoLibrary,
                    onClick = {
                        if (!splitScanMode) {
                            showClipPicker = true
                            onPickFullClip()
                        } else {
                            showClipPicker = !showClipPicker
                        }
                    },
                    enabled = !scanRunning,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            // Why we ask (expandable) + quiet skip
            GymCard(
                onClick = { showWhy = !showWhy },
                containerColor = GymColors.SurfaceContainerLow
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Why we ask",
                        style = MaterialTheme.typography.titleSmall,
                        color = GymColors.OnSurface
                    )
                    Icon(
                        imageVector = if (showWhy) GymIcons.ChevronUp else GymIcons.ChevronDown,
                        contentDescription = if (showWhy) "Collapse" else "Expand",
                        tint = GymColors.OnSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                }
                AnimatedVisibility(
                    visible = showWhy,
                    enter = fadeIn(tween(GymMotion.SURFACE_ENTER_MS)) + expandVertically(),
                    exit = fadeOut(tween(GymMotion.SURFACE_EXIT_MS)) + shrinkVertically()
                ) {
                    Text(
                        text = "Femur and torso proportions change what good depth and hinge angles look like for your body. Calibrating once keeps form thresholds honest for your build — no weight or body-fat judgement.",
                        style = MaterialTheme.typography.bodySmall,
                        color = GymColors.OnSurfaceVariant
                    )
                }
            }
            Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                TextButton(onClick = onBack, enabled = !scanRunning) {
                    Text(
                        text = "Skip for now",
                        style = MaterialTheme.typography.labelLarge,
                        color = GymColors.OnSurfaceVariant
                    )
                }
            }

            // Animated gallery clip import section
            AnimatedVisibility(
                visible = showClipPicker,
                enter = fadeIn(tween(GymMotion.SURFACE_ENTER_MS)) + expandVertically(),
                exit = fadeOut(tween(GymMotion.SURFACE_EXIT_MS)) + shrinkVertically()
            ) {
                GymCard(containerColor = GymColors.SurfaceContainerLow) {
                    Text(
                        text = "Import From Gallery",
                        style = MaterialTheme.typography.labelLarge,
                        color = GymColors.OnSurface
                    )
                    if (!splitScanMode) {
                        GymSecondaryButton(
                            text = if (scanFullUri == null) "Choose Full-Body Clip" else "Full-Body Clip ✓",
                            icon = if (scanFullUri == null) GymIcons.VideoLibrary else GymIcons.CheckCircle,
                            onClick = onPickFullClip,
                            enabled = !scanRunning,
                            modifier = Modifier.fillMaxWidth()
                        )
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            GymSecondaryButton(
                                text = if (scanUpperUri == null) "Upper Clip" else "Upper ✓",
                                onClick = onPickUpperClip,
                                enabled = !scanRunning,
                                modifier = Modifier.weight(1f)
                            )
                            GymSecondaryButton(
                                text = if (scanLowerUri == null) "Lower Clip" else "Lower ✓",
                                onClick = onPickLowerClip,
                                enabled = !scanRunning,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                    if (canRunFromClips) {
                        GymPrimaryButton(
                            text = if (scanRunning) "Scanning..." else "Run Scan from Clip",
                            icon = GymIcons.CheckCircle,
                            onClick = onRunScanFromClips,
                            enabled = !scanRunning,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    if (scanRunning) {
                        LinearProgressIndicator(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(CircleShape),
                            color = GymColors.Primary,
                            trackColor = GymColors.SurfaceContainerHighest
                        )
                    }
                    if (scanStatus.isNotBlank()) {
                        Text(
                            text = scanStatus,
                            style = MaterialTheme.typography.bodySmall,
                            color = GymColors.OnSurfaceVariant
                        )
                    }
                }
            }

            if (bodyProfile != null) {
                Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    TextButton(
                        onClick = onClearProfile,
                        enabled = !scanRunning
                    ) {
                        Text(
                            text = "Clear Body Profile",
                            style = MaterialTheme.typography.labelMedium,
                            color = GymColors.OnErrorContainer
                        )
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}

@Composable
private fun StanceStepCard(
    step: String,
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(GymColors.SurfaceContainerLow)
            .border(1.dp, GymColors.OutlineVariant, RoundedCornerShape(12.dp))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        TelemetryLabel(text = step, color = GymTokens.Palette.Volt)
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = GymColors.OnSurface
        )
        Text(
            text = subtitle,
            style = MaterialTheme.typography.labelSmall,
            color = GymColors.OnSurfaceVariant
        )
    }
}

@Composable
private fun ProportionMetricTile(
    label: String,
    value: String,
    valueColor: Color,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(GymColors.SurfaceContainerLow)
            .border(1.dp, GymColors.OutlineVariant, RoundedCornerShape(12.dp))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        TelemetryLabel(text = label)
        Text(
            text = value,
            style = GymTokens.Type.StatNumberCompact,
            color = valueColor
        )
    }
}

@Composable
private fun BodyScanSilhouetteCanvas(modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val cx = size.width / 2f
        val topY = size.height * 0.12f
        val headR = size.height * 0.085f
        val neckY = topY + headR * 2f + 4f
        val shoY = neckY + size.height * 0.045f
        val hipY = shoY + size.height * 0.25f
        val kneeY = hipY + size.height * 0.18f
        val ankY = kneeY + size.height * 0.18f
        val shoHalf = size.width * 0.11f
        val hipHalf = size.width * 0.068f

        val dash = PathEffect.dashPathEffect(floatArrayOf(10f, 8f), 0f)

        listOf(topY, shoY, hipY, kneeY, ankY).forEach { y ->
            drawLine(
                color = GymColors.Primary.copy(alpha = 0.28f),
                start = Offset(cx - size.width * 0.24f, y),
                end = Offset(cx + size.width * 0.24f, y),
                strokeWidth = 2f,
                pathEffect = dash
            )
        }

        drawCircle(color = GymColors.SurfaceContainerHighest, radius = headR, center = Offset(cx, topY + headR))
        drawCircle(color = GymColors.OutlineVariant, radius = headR, center = Offset(cx, topY + headR), style = Stroke(width = 3f))
        drawLine(GymColors.Outline, Offset(cx - shoHalf, shoY), Offset(cx + shoHalf, shoY), 5f, StrokeCap.Round)
        drawLine(GymColors.Outline, Offset(cx - shoHalf, shoY), Offset(cx - hipHalf, hipY), 5f, StrokeCap.Round)
        drawLine(GymColors.Outline, Offset(cx + shoHalf, shoY), Offset(cx + hipHalf, hipY), 5f, StrokeCap.Round)
        drawLine(GymColors.Outline, Offset(cx - hipHalf, hipY), Offset(cx + hipHalf, hipY), 5f, StrokeCap.Round)
        drawLine(GymColors.Outline, Offset(cx - hipHalf * 0.85f, hipY), Offset(cx - hipHalf * 0.72f, kneeY), 5f, StrokeCap.Round)
        drawLine(GymColors.Outline, Offset(cx - hipHalf * 0.72f, kneeY), Offset(cx - hipHalf * 0.78f, ankY), 5f, StrokeCap.Round)
        drawLine(GymColors.Outline, Offset(cx + hipHalf * 0.85f, hipY), Offset(cx + hipHalf * 0.72f, kneeY), 5f, StrokeCap.Round)
        drawLine(GymColors.Outline, Offset(cx + hipHalf * 0.72f, kneeY), Offset(cx + hipHalf * 0.78f, ankY), 5f, StrokeCap.Round)
        drawLine(GymColors.Outline, Offset(cx - shoHalf, shoY), Offset(cx - shoHalf - 16f, hipY + 10f), 4f, StrokeCap.Round)
        drawLine(GymColors.Outline, Offset(cx + shoHalf, shoY), Offset(cx + shoHalf + 16f, hipY + 10f), 4f, StrokeCap.Round)

        drawLine(GymColors.Primary, Offset(cx, topY), Offset(cx, ankY), 3.5f, StrokeCap.Round)
        listOf(topY, shoY, hipY, kneeY, ankY).forEachIndexed { i, y ->
            drawCircle(
                color = GymColors.Primary,
                radius = 7f,
                center = Offset(cx, y)
            )
            drawCircle(
                color = GymColors.SurfaceContainerLowest,
                radius = 7f,
                center = Offset(cx, y),
                style = Stroke(width = 2f)
            )
        }
    }
}
