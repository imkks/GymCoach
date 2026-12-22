package com.evertrail.gymcoach.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.evertrail.gymcoach.BuildConfig
import com.evertrail.gymcoach.pose.AccelMode
import com.evertrail.gymcoach.pose.BackendKind
import com.evertrail.gymcoach.profile.BodyProfile
import com.evertrail.gymcoach.trainer.AnalysisQuality
import com.evertrail.gymcoach.trainer.TrainingStyle
import com.evertrail.gymcoach.ui.components.*
import com.evertrail.gymcoach.ui.models.HistoryRow
import com.evertrail.gymcoach.ui.theme.GymColors
import com.evertrail.gymcoach.ui.theme.GymTokens
import com.evertrail.gymcoach.ui.theme.GymMono
import com.evertrail.gymcoach.ui.theme.GymMotion
import org.json.JSONObject
import java.util.Locale

@Composable
fun ProfileEngineLabScreen(
    bodyProfile: BodyProfile?,
    backend: BackendKind,
    accel: AccelMode,
    trainingStyle: TrainingStyle = TrainingStyle.BALANCED,
    analysisQuality: AnalysisQuality = AnalysisQuality.BALANCED,
    benchmarkHistory: List<HistoryRow>,
    hasEnvKey: Boolean,
    deepseekKey: String,
    overridesText: String,
    lastJsonBytes: Int? = null,
    onOpenBodyScan: () -> Unit,
    onOpenCalculators: () -> Unit = {},
    onOpenBodyMetrics: () -> Unit = {},
    onBackendChange: (BackendKind) -> Unit,
    onAccelChange: (AccelMode) -> Unit,
    onTrainingStyleChange: (TrainingStyle) -> Unit = {},
    onAnalysisQualityChange: (AnalysisQuality) -> Unit = {},
    onClearBenchmarks: () -> Unit = {},
    onDeepSeekKeyChange: (String) -> Unit,
    onOverridesChange: (String) -> Unit,
    // Engine Lab controls (pose backend, accelerator, benchmarks, API key,
    // threshold overrides) are developer tools: debug builds only.
    showEngineLab: Boolean = BuildConfig.DEBUG,
    modifier: Modifier = Modifier,
    /** Batch 7 slot (reminder settings) rendered under the header. */
    extraContent: @Composable () -> Unit = {}
) {
    var showOverrides by remember { mutableStateOf(false) }
    var showKeyInput by remember { mutableStateOf(!hasEnvKey && deepseekKey.isBlank()) }

    val jsonValidationError = remember(overridesText) {
        if (overridesText.isBlank()) null
        else try {
            JSONObject(overridesText)
            null
        } catch (e: Exception) {
            e.message ?: "Invalid JSON"
        }
    }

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
        // Header
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = if (showEngineLab) "Profile & Engine Lab" else "Profile",
                style = MaterialTheme.typography.headlineLarge,
                color = GymColors.OnSurface
            )
            Text(
                text = if (showEngineLab) {
                    "Body calibration, on-device pose runtimes, and coach diagnostics"
                } else {
                    "Body calibration and training preferences"
                },
                style = MaterialTheme.typography.bodySmall,
                color = GymColors.OnSurfaceVariant
            )
            if (showEngineLab) {
                TelemetryLabel(text = "Engine Lab · Debug / Advanced", color = GymTokens.Palette.Volt)
            }
        }

        extraContent()

        // Tools (Batch 3): calculators + body metrics
        GymCard {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                SectionHeader(title = "Settings · Tools")
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    GymPrimaryButton(
                        text = "Calculators",
                        onClick = onOpenCalculators,
                        modifier = Modifier.weight(1f)
                    )
                    GymSecondaryButton(
                        text = "Body metrics",
                        onClick = onOpenBodyMetrics,
                        modifier = Modifier.weight(1f)
                    )
                }
                Text(
                    text = "1RM, plates, warm-ups, BMI/TDEE, protein — plus weight and measurement tracking.",
                    style = MaterialTheme.typography.bodySmall,
                    color = GymColors.OnSurfaceVariant
                )
            }
        }

        // Active Body Profile Card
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
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = if (bodyProfile != null) GymIcons.CheckCircle else GymIcons.Warning,
                            contentDescription = null,
                            tint = if (bodyProfile != null) GymTokens.Palette.Volt else GymTokens.Palette.OnSurfaceVariant,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = if (bodyProfile != null) "Active Body Profile" else "Body Profile Not Set",
                            style = MaterialTheme.typography.titleMedium,
                            color = GymColors.OnSurface
                        )
                    }
                    Text(
                        text = if (bodyProfile != null) {
                            String.format(
                                Locale.US,
                                "%.0f cm • Femur/Torso %.2f • Yaw ±25°",
                                bodyProfile.heightCm,
                                bodyProfile.thighToTorso
                            )
                        } else {
                            "Run a 5s scan to calibrate femur/torso ratios"
                        },
                        style = GymMono.Small,
                        color = GymColors.OnSurfaceVariant
                    )
                }
                Spacer(Modifier.width(12.dp))
                Box(
                    modifier = Modifier
                        .heightIn(min = GymTokens.Size.MinTouchTarget)
                        .clip(RoundedCornerShape(10.dp))
                        .background(GymColors.SurfaceContainerHigh)
                        .border(1.dp, GymColors.OutlineVariant, RoundedCornerShape(10.dp))
                        .clickable(onClick = onOpenBodyScan)
                        .padding(horizontal = 14.dp, vertical = 8.dp)
                ) {
                    Text(
                        text = if (bodyProfile != null) "Re-scan" else "Setup",
                        style = MaterialTheme.typography.labelMedium,
                        color = GymColors.OnSurface
                    )
                }
            }
        }

        if (showEngineLab) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                SectionHeader(title = "Engine Lab", modifier = Modifier.weight(1f))
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(GymTokens.Palette.VoltContainer)
                        .border(1.dp, GymTokens.Palette.Volt, RoundedCornerShape(6.dp))
                        .padding(horizontal = 8.dp, vertical = 3.dp)
                ) {
                    Text(
                        text = "DEBUG",
                        style = GymMono.XSmall,
                        color = GymTokens.Palette.OnVoltContainer
                    )
                }
            }
            Text(
                text = "Engine Lab is for diagnostics. Scores still show confidence and what was not measured.",
                style = MaterialTheme.typography.bodySmall,
                color = GymColors.OnSurfaceVariant
            )
            // Calibration telemetry row (real state only)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                TelemetryLabel(text = "Camera calibration")
                Text(
                    text = if (bodyProfile != null) "Body scan calibrated" else "Not calibrated",
                    style = GymMono.Small,
                    color = if (bodyProfile != null) GymTokens.Palette.Volt else GymColors.OnSurfaceVariant
                )
            }
        }
        // On-Device Pose Engine Picker
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            SectionHeader(title = "On-Device Pose Engine")
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                BackendKind.entries.forEach { kind ->
                    val selected = backend == kind
                    val (title, subtitle) = when (kind) {
                        BackendKind.MEDIAPIPE_FULL -> "MediaPipe Full" to "Balanced 30 fps real-time tracking (~9 MB)"
                        BackendKind.MEDIAPIPE_HEAVY -> "MediaPipe Heavy" to "Higher keypoint stability for video review (~30 MB)"
                        BackendKind.RTMPOSE_S -> "RTMPose-s ONNX" to "Low-latency ONNX Runtime backend (~20 MB)"
                    }
                    val animSpec = tween<Color>(GymMotion.STATE_CHANGE_MS, easing = GymMotion.EaseStateChange)
                    val cardBg by animateColorAsState(
                        if (selected) GymColors.SurfaceContainer else GymColors.SurfaceContainerLow,
                        animationSpec = animSpec, label = "engineBg"
                    )
                    val cardBorder by animateColorAsState(
                        if (selected) GymColors.Primary else GymColors.OutlineVariant,
                        animationSpec = animSpec, label = "engineBorder"
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(cardBg)
                            .border(1.dp, cardBorder, RoundedCornerShape(12.dp))
                            .clickable { onBackendChange(kind) }
                            .padding(horizontal = 14.dp, vertical = 14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = title,
                                style = MaterialTheme.typography.labelLarge,
                                color = if (selected) GymColors.Primary else GymColors.OnSurface
                            )
                            Text(
                                text = subtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = GymColors.OnSurfaceVariant
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        // Radio circle indicator
                        Box(
                            modifier = Modifier
                                .size(22.dp)
                                .clip(CircleShape)
                                .border(
                                    2.dp,
                                    if (selected) GymColors.Primary else GymColors.Outline,
                                    CircleShape
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            if (selected) {
                                Box(
                                    modifier = Modifier
                                        .size(10.dp)
                                        .clip(CircleShape)
                                        .background(GymColors.Primary)
                                )
                            }
                        }
                    }
                }
            }
        }

        // Hardware Accelerator Control
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            SectionHeader(title = "Hardware Accelerator")
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(GymColors.SurfaceContainerLow)
                    .border(1.dp, GymColors.OutlineVariant, RoundedCornerShape(12.dp))
                    .padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                AccelMode.entries.forEach { mode ->
                    val selected = accel == mode
                    val animSpec = tween<Color>(GymMotion.STATE_CHANGE_MS, easing = GymMotion.EaseStateChange)
                    val segBg by animateColorAsState(
                        if (selected) GymColors.Primary else Color.Transparent,
                        animationSpec = animSpec, label = "accelBg"
                    )
                    val segFg by animateColorAsState(
                        if (selected) GymColors.OnPrimary else GymColors.OnSurfaceVariant,
                        animationSpec = animSpec, label = "accelFg"
                    )
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(segBg)
                            .clickable { onAccelChange(mode) }
                            .semantics { role = Role.Tab; this.selected = selected }
                            .padding(vertical = 10.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = mode.label,
                            style = MaterialTheme.typography.labelMedium,
                            color = segFg
                        )
                    }
                }
            }
        }

        } // end Engine Lab: pose engine + accelerator

        // Training Style Control
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            SectionHeader(title = "Training Style (Tempo)")
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(GymColors.SurfaceContainerLow)
                    .border(1.dp, GymColors.OutlineVariant, RoundedCornerShape(12.dp))
                    .padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                TrainingStyle.entries.forEach { style ->
                    val selected = trainingStyle == style
                    val animSpec = tween<Color>(GymMotion.STATE_CHANGE_MS, easing = GymMotion.EaseStateChange)
                    val segBg by animateColorAsState(
                        if (selected) GymColors.Primary else Color.Transparent,
                        animationSpec = animSpec, label = "styleBg"
                    )
                    val segFg by animateColorAsState(
                        if (selected) GymColors.OnPrimary else GymColors.OnSurfaceVariant,
                        animationSpec = animSpec, label = "styleFg"
                    )
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(segBg)
                            .clickable { onTrainingStyleChange(style) }
                            .semantics { role = Role.Tab; this.selected = selected }
                            .padding(vertical = 10.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = style.label,
                            style = MaterialTheme.typography.labelMedium,
                            color = segFg
                        )
                    }
                }
            }
        }

        // Video Analysis Quality Control
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            SectionHeader(title = "Video Analysis Quality")
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(GymColors.SurfaceContainerLow)
                    .border(1.dp, GymColors.OutlineVariant, RoundedCornerShape(12.dp))
                    .padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                AnalysisQuality.entries.forEach { quality ->
                    val selected = analysisQuality == quality
                    val animSpec = tween<Color>(GymMotion.STATE_CHANGE_MS, easing = GymMotion.EaseStateChange)
                    val segBg by animateColorAsState(
                        if (selected) GymColors.Primary else Color.Transparent,
                        animationSpec = animSpec, label = "qualityBg"
                    )
                    val segFg by animateColorAsState(
                        if (selected) GymColors.OnPrimary else GymColors.OnSurfaceVariant,
                        animationSpec = animSpec, label = "qualityFg"
                    )
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(segBg)
                            .clickable { onAnalysisQualityChange(quality) }
                            .semantics { role = Role.Tab; this.selected = selected }
                            .padding(vertical = 10.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = quality.label,
                            style = MaterialTheme.typography.labelMedium,
                            color = segFg
                        )
                    }
                }
            }
        }

        if (showEngineLab) {
        // Benchmark Comparison (Same Video) Table
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                SectionHeader(title = "Benchmark Comparison (Same Video)", modifier = Modifier.weight(1f))
                if (benchmarkHistory.isNotEmpty()) {
                    Text(
                        text = "Clear",
                        style = MaterialTheme.typography.labelMedium,
                        color = GymColors.OnSurfaceVariant,
                        modifier = Modifier.clickable(onClick = onClearBenchmarks)
                    )
                }
            }
            GymCard(contentPadding = PaddingValues(14.dp)) {
                if (benchmarkHistory.isEmpty()) {
                    Text(
                        text = "No benchmark runs recorded yet. Analyze a video or complete a live set to compare engine latency, FPS, decode, and math times.",
                        style = MaterialTheme.typography.bodySmall,
                        color = GymColors.OnSurfaceVariant
                    )
                } else {
                    Column(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        // Header row
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            TableCell("Engine", Modifier.width(102.dp), isHeader = true)
                            TableCell("Pose ms/f", Modifier.width(66.dp), isHeader = true, alignEnd = true)
                            TableCell("FPS", Modifier.width(44.dp), isHeader = true, alignEnd = true)
                            TableCell("Decode", Modifier.width(52.dp), isHeader = true, alignEnd = true)
                            TableCell("Math", Modifier.width(48.dp), isHeader = true, alignEnd = true)
                            TableCell("Total", Modifier.width(52.dp), isHeader = true, alignEnd = true)
                        }
                        HorizontalDivider(thickness = 1.dp, color = GymColors.OutlineVariant)
                        benchmarkHistory.forEachIndexed { idx, row ->
                            val b = row.bench
                            val shortName = b.backendLabel.substringBefore(" (")
                                .replace("MediaPipe ", "MP ")
                                .replace("RTMPose-s ONNX COCO-17", "RTMPose-s")
                            val accent = if (idx == 0) GymColors.Primary else GymColors.OnSurface
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(vertical = 2.dp)
                            ) {
                                Text(
                                    text = shortName,
                                    style = GymMono.Small,
                                    color = accent,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.width(102.dp)
                                )
                                TableCell(String.format(Locale.US, "%.1f", b.avgPoseMsPerFrame), Modifier.width(66.dp), alignEnd = true)
                                TableCell(String.format(Locale.US, "%.1f", b.effectivePoseFps), Modifier.width(44.dp), alignEnd = true)
                                TableCell("${b.decodeMs}ms", Modifier.width(52.dp), alignEnd = true)
                                TableCell("${b.mathMs}ms", Modifier.width(48.dp), alignEnd = true)
                                Text(
                                    text = String.format(Locale.US, "%.1fs", b.totalMs / 1000.0),
                                    style = GymMono.Small.copy(fontWeight = FontWeight.SemiBold),
                                    color = accent,
                                    modifier = Modifier.width(52.dp)
                                )
                            }
                            if (idx != benchmarkHistory.lastIndex) {
                                HorizontalDivider(
                                    thickness = 0.5.dp,
                                    color = GymColors.OutlineVariant.copy(alpha = 0.6f)
                                )
                            }
                        }
                    }
                }
            }
        }

        // DeepSeek AI Coach Config Card
        GymCard {
            val isConfigured = hasEnvKey || deepseekKey.isNotBlank()
            val payloadText = lastJsonBytes?.let {
                String.format(Locale.US, "~%.1f KB JSON payload", it / 1024.0)
            } ?: "~2–5 KB JSON payload"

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
                if (!hasEnvKey) {
                    GymIconCircleButton(
                        icon = GymIcons.Key,
                        contentDescription = if (showKeyInput) "Hide API key field" else "Edit API key",
                        onClick = { showKeyInput = !showKeyInput },
                        size = 48.dp,
                        iconTint = if (showKeyInput) GymColors.Primary else GymColors.OnSurfaceVariant
                    )
                }
            }
            StatusBanner(
                text = if (isConfigured) {
                    "Configured ✓ • $payloadText"
                } else {
                    "API key not set — tap key icon to enable verified AI cues"
                },
                tone = BannerTone.NEUTRAL,
                icon = if (isConfigured) GymIcons.CheckCircle else GymIcons.Warning
            )
            AnimatedVisibility(
                visible = !hasEnvKey && showKeyInput,
                enter = fadeIn(tween(GymMotion.SURFACE_ENTER_MS)) + expandVertically(),
                exit = fadeOut(tween(GymMotion.SURFACE_EXIT_MS)) + shrinkVertically()
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(
                        value = deepseekKey,
                        onValueChange = onDeepSeekKeyChange,
                        label = { Text("DeepSeek API Key") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text(
                        text = "Tip: set DEEPSEEK_API_KEY in local.properties or env to bake it into the debug BuildConfig (never shipped in release).",
                        style = MaterialTheme.typography.labelSmall,
                        color = GymColors.OnSurfaceVariant
                    )
                }
            }
        }

        // Collapsible Advanced Threshold Overrides (JSON) with live validation
        GymCard(contentPadding = PaddingValues(14.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { showOverrides = !showOverrides }
                    .padding(vertical = 2.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Advanced Threshold Overrides (JSON)",
                    style = MaterialTheme.typography.titleMedium,
                    color = GymColors.OnSurface
                )
                Icon(
                    imageVector = if (showOverrides) GymIcons.ChevronUp else GymIcons.ChevronDown,
                    contentDescription = if (showOverrides) "Collapse" else "Expand",
                    tint = GymColors.OnSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
            }
            AnimatedVisibility(
                visible = showOverrides,
                enter = fadeIn(tween(GymMotion.SURFACE_ENTER_MS)) + expandVertically(),
                exit = fadeOut(tween(GymMotion.SURFACE_EXIT_MS)) + shrinkVertically()
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = overridesText,
                        onValueChange = onOverridesChange,
                        label = { Text("Optional JSON overrides") },
                        placeholder = {
                            Text(
                                """{"curl": {"items": {"no_swing": {"good": 3, "bad": 10}}}}""",
                                style = GymMono.XSmall
                            )
                        },
                        isError = jsonValidationError != null,
                        minLines = 3,
                        maxLines = 8,
                        textStyle = GymMono.Small.copy(fontFamily = FontFamily.Monospace, color = GymColors.OnSurface),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (overridesText.isNotBlank()) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(
                                        if (jsonValidationError == null) GymTokens.Palette.VoltContainer
                                        else GymColors.ErrorContainer
                                    )
                                    .border(
                                        1.dp,
                                        if (jsonValidationError == null) GymTokens.Palette.Volt else GymColors.Error,
                                        CircleShape
                                    )
                                    .padding(horizontal = 10.dp, vertical = 4.dp)
                            ) {
                                Text(
                                    text = if (jsonValidationError == null) "Valid JSON ✓" else "Invalid JSON",
                                    style = GymMono.XSmall,
                                    color = if (jsonValidationError == null) GymTokens.Palette.OnVoltContainer else GymColors.OnErrorContainer
                                )
                            }
                            TextButton(
                                onClick = { onOverridesChange("") },
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                            ) {
                                Text(
                                    text = "Reset",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = GymColors.OnSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }
        } // end Engine Lab: benchmarks, API key, overrides
    }
}

@Composable
private fun TableCell(
    text: String,
    modifier: Modifier = Modifier,
    isHeader: Boolean = false,
    alignEnd: Boolean = false
) {
    Box(
        modifier = modifier,
        contentAlignment = if (alignEnd) Alignment.CenterEnd else Alignment.CenterStart
    ) {
        Text(
            text = text,
            style = if (isHeader) MaterialTheme.typography.labelSmall else GymMono.Small,
            color = if (isHeader) GymColors.OnSurfaceVariant else GymColors.OnSurface,
            maxLines = 1
        )
    }
}
