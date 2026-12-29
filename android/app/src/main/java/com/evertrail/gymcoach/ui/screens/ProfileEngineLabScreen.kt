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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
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
import com.evertrail.gymcoach.ui.theme.tabular
import org.json.JSONObject
import java.util.Locale

/**
 * Profile (final design): entered from the profile icon in the
 * Train/Coach/Progress headers — back arrow, no bottom tab selected.
 * An identity card (avatar + real summary only: the app stores no
 * user name, so none is shown; no member-since/streak/PR figures are
 * invented), then all options/settings grouped as cards with icon
 * chips and hairline dividers: "Your body" (body scan, body metrics)
 * and "Settings" (units, training style, notifications, one-rep max,
 * export), with Engine lab last (debug builds only).
 * There is no global rest-timer or voice-cue setting in the app (rest
 * is per-exercise), so no such rows are shown rather than faking them.
 */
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
    onBack: () -> Unit = {},
    units: com.evertrail.gymcoach.data.UnitSystem =
        com.evertrail.gymcoach.data.UnitSystem.KG,
    onUnitsChange: (com.evertrail.gymcoach.data.UnitSystem) -> Unit = {},
    onExportJson: () -> Unit = {},
    onExportCsv: () -> Unit = {},
    onImport: () -> Unit = {},
    transferStatus: String? = null,
    /**
     * Finished-workout count from real history, for the identity
     * summary. Null (unknown/loading) omits it; never estimated.
     */
    workoutCount: Int? = null,
    /**
     * Latest logged body weight in kg, shown as the Body metrics
     * trailing value. Null (nothing logged) shows no value.
     */
    latestWeightKg: Double? = null,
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
    /** Reminder (notification) settings, rendered in the Settings group. */
    extraContent: @Composable () -> Unit = {}
) {
    // Video analysis quality is not a user choice: auto-select the
    // best quality once and keep it there.
    LaunchedEffect(Unit) {
        if (analysisQuality != AnalysisQuality.HIGH) {
            onAnalysisQualityChange(AnalysisQuality.HIGH)
        }
    }
    var showOverrides by remember { mutableStateOf(false) }
    var showEngineLabExpanded by remember { mutableStateOf(false) }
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
            .statusBarsPadding()
    ) {
        // Fixed header: back arrow + title. No tab is selected here.
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp)
                .padding(top = 12.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            GymIconCircleButton(
                icon = GymIcons.ArrowBack,
                contentDescription = "Back",
                onClick = onBack,
                size = 48.dp,
                containerColor = Color.Transparent
            )
            Text(
                text = "Profile",
                style = MaterialTheme.typography.headlineMedium,
                color = GymColors.OnSurface,
                modifier = Modifier.semantics { heading() }
            )
        }
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = GymTokens.Spacing.ScreenPadding)
                .padding(top = 8.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
        // Identity: avatar + real summary only (see ProfileIdentityCard).
        ProfileIdentityCard(
            trainingStyle = trainingStyle,
            units = units,
            heightCm = bodyProfile?.heightCm,
            workoutCount = workoutCount
        )

        // Your body: one grouped card, hairline divider inside.
        ProfileGroupLabel("Your body")
        GymGroupedCard(modifier = Modifier.fillMaxWidth()) {
            ProfileSettingsRow(
                icon = GymIcons.BodyScan,
                title = "Body scan",
                trailingLabel = if (bodyProfile != null) {
                    String.format(Locale.US, "%.0f cm", bodyProfile.heightCm)
                } else {
                    "Not set up"
                },
                onClick = onOpenBodyScan
            )
            HorizontalDivider(thickness = 1.dp, color = GymColors.Hairline)
            ProfileSettingsRow(
                icon = GymIcons.Ruler,
                title = "Body metrics",
                // Trailing value only from a real logged weight.
                trailingLabel = latestWeightKg?.let {
                    formatProfileWeight(it, units)
                },
                onClick = onOpenBodyMetrics
            )
        }

        // Settings: every option lives here. Units + training style
        // share one grouped card; reminders (extraContent, its own
        // card) and export (TodayMoreSection) keep their existing
        // surfaces and order between the grouped cards.
        ProfileGroupLabel("Settings")
        GymGroupedCard(modifier = Modifier.fillMaxWidth()) {
            ProfileSettingsRow(
                icon = GymIcons.CustomTune,
                title = "Units",
                trailingLabel = if (units ==
                    com.evertrail.gymcoach.data.UnitSystem.KG
                ) {
                    "kg"
                } else {
                    "lb"
                },
                onClick = {
                    onUnitsChange(
                        if (units == com.evertrail.gymcoach.data.UnitSystem.KG) {
                            com.evertrail.gymcoach.data.UnitSystem.LB
                        } else {
                            com.evertrail.gymcoach.data.UnitSystem.KG
                        }
                    )
                }
            )
            HorizontalDivider(thickness = 1.dp, color = GymColors.Hairline)

            // Training style, inside Settings.
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    GymIconChip(icon = GymIcons.Dumbbell)
                    Text(
                        text = "Training style",
                        style = MaterialTheme.typography.titleMedium,
                        color = GymColors.OnSurface
                    )
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        // Raised track so it layers on the card surface.
                        .background(GymColors.Raised)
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
                                .padding(vertical = 12.dp),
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
        }

        // Notifications (workout reminders).
        extraContent()
        GymGroupedCard(modifier = Modifier.fillMaxWidth()) {
            ProfileSettingsRow(
                icon = GymIcons.Chart,
                title = "One-rep max calculator",
                mutedTitle = true,
                onClick = onOpenCalculators
            )
        }
        // Export/import, with the rest of the settings.
        TodayMoreSection(
            onExportJson = onExportJson,
            onExportCsv = onExportCsv,
            onImport = onImport,
            transferStatus = transferStatus
        )
        Text(
            text = "Video stays on your phone. Measurements are sent " +
                "to your AI coach.",
            style = MaterialTheme.typography.bodyMedium,
            color = GymColors.OnSurfaceVariant,
            modifier = Modifier.padding(top = 24.dp, bottom = 8.dp)
        )

        // Engine lab last (debug builds only).
        if (showEngineLab) {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = GymTokens.Size.MinTouchTarget)
                        .clickable { showEngineLabExpanded = !showEngineLabExpanded }
                        .padding(vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    GymIconChip(icon = GymIcons.Bolt)
                    Text(
                        text = "Engine lab (debug)",
                        style = MaterialTheme.typography.titleMedium,
                        color = GymColors.OnSurfaceVariant,
                        modifier = Modifier.weight(1f)
                    )
                    Icon(
                        imageVector = if (showEngineLabExpanded) {
                            GymIcons.ChevronUp
                        } else {
                            GymIcons.ChevronDown
                        },
                        contentDescription = if (showEngineLabExpanded) {
                            "Collapse Engine Lab"
                        } else {
                            "Expand Engine Lab"
                        },
                        tint = GymColors.OnSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                }
                AnimatedVisibility(
                    visible = showEngineLabExpanded,
                    enter = fadeIn(tween(GymMotion.SURFACE_ENTER_MS)) + expandVertically(),
                    exit = fadeOut(tween(GymMotion.SURFACE_EXIT_MS)) + shrinkVertically()
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(20.dp)) {
        // On-Device Pose Engine Picker
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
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
                        if (selected) GymColors.Primary else Color.Transparent,
                        animationSpec = animSpec, label = "engineBorder"
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(cardBg)
                            .border(1.dp, cardBorder, RoundedCornerShape(12.dp))
                            .clickable { onBackendChange(kind) }
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = title,
                                style = MaterialTheme.typography.labelLarge,
                                color = if (selected) GymColors.Primary else GymColors.OnSurface
                            )
                            Text(
                                text = subtitle,
                                style = MaterialTheme.typography.bodyMedium,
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
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            SectionHeader(title = "Hardware Accelerator")
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(GymColors.SurfaceContainerLow)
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
                            .padding(vertical = 12.dp),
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


        // Benchmark Comparison (Same Video) Table
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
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
                        modifier = Modifier.heightIn(min = GymTokens.Size.MinTouchTarget)
                            .clickable(onClick = onClearBenchmarks)
                            .padding(horizontal = 8.dp)
                    )
                }
            }
            GymCard(contentPadding = PaddingValues(16.dp)) {
                if (benchmarkHistory.isEmpty()) {
                    Text(
                        text = "No benchmark runs recorded yet. Analyze a video or complete a live set to compare engine latency, FPS, decode, and math times.",
                        style = MaterialTheme.typography.bodyMedium,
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
                    "Configured · $payloadText"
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
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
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
        GymCard(contentPadding = PaddingValues(16.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = GymTokens.Size.MinTouchTarget)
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
                                        if (jsonValidationError == null) Color.Transparent else GymColors.Error,
                                        CircleShape
                                    )
                                    .padding(horizontal = 10.dp, vertical = 4.dp)
                            ) {
                                Text(
                                    text = if (jsonValidationError == null) "Valid JSON" else "Invalid JSON",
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
                    }
                }
            }
        }
        }
    }
}

@Composable
private fun ProfileGroupLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleLarge,
        color = GymColors.OnSurface,
        modifier = Modifier
            .padding(top = 16.dp)
            .semantics { heading() }
    )
}

/**
 * Identity card: avatar circle with the Profile glyph plus a summary
 * built only from real app data — training style, finished-workout
 * count (when known and non-zero), scanned height (when scanned),
 * and units. The app stores no user name, member-since date, streak,
 * or PR count, so none is shown and there is no stat row: a single
 * honest count in the summary line beats three invented figures.
 */
@Composable
private fun ProfileIdentityCard(
    trainingStyle: TrainingStyle,
    units: com.evertrail.gymcoach.data.UnitSystem,
    heightCm: Double?,
    workoutCount: Int?
) {
    val summaryParts = buildList {
        if (workoutCount != null && workoutCount > 0) {
            add(
                if (workoutCount == 1) "1 workout"
                else "$workoutCount workouts"
            )
        }
        if (heightCm != null) {
            add(String.format(Locale.US, "%.0f cm", heightCm))
        }
    }
    val summary = if (summaryParts.isEmpty()) {
        null
    } else {
        (summaryParts + if (units ==
            com.evertrail.gymcoach.data.UnitSystem.KG
        ) {
            "kg"
        } else {
            "lb"
        }).joinToString(" · ")
    }
    GymGroupedCard(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .clip(CircleShape)
                    .background(GymColors.Raised),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = GymIcons.Profile,
                    contentDescription = null,
                    tint = GymColors.Muted,
                    modifier = Modifier.size(28.dp)
                )
            }
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "${trainingStyle.label} training",
                    style = MaterialTheme.typography.titleLarge,
                    color = GymColors.OnSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (summary != null) {
                    Text(
                        text = summary,
                        style = MaterialTheme.typography.bodyMedium.tabular(),
                        color = GymColors.OnSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

/** Latest weight in display units: 78.4 -> "78.4 kg", 80.0 -> "80 kg". */
private fun formatProfileWeight(
    weightKg: Double,
    units: com.evertrail.gymcoach.data.UnitSystem
): String {
    val isLb = units == com.evertrail.gymcoach.data.UnitSystem.LB
    val value = if (isLb) weightKg * 2.20462 else weightKg
    val formatted = String.format(Locale.US, "%.1f", value)
        .removeSuffix(".0")
    return formatted + if (isLb) " lb" else " kg"
}

/**
 * Settings row inside a grouped card: icon chip, title, optional
 * trailing value, chevron. Local to Profile because GymSettingsRow
 * (GymComponents, shared) renders a plain glyph column; the grouped
 * card + chip treatment is what gives these rows their richness.
 * Semantics mirror GymSettingsRow: button role, title as the
 * content description.
 */
@Composable
private fun ProfileSettingsRow(
    icon: ImageVector,
    title: String,
    trailingLabel: String? = null,
    mutedTitle: Boolean = false,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = title }
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        GymIconChip(icon = icon)
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = if (mutedTitle) {
                GymColors.OnSurfaceVariant
            } else {
                GymColors.OnSurface
            },
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        if (trailingLabel != null) {
            Text(
                text = trailingLabel,
                style = MaterialTheme.typography.bodyMedium.tabular(),
                color = GymColors.OnSurfaceVariant,
                maxLines = 1
            )
        }
        Icon(
            imageVector = GymIcons.ChevronRight,
            contentDescription = null,
            tint = GymColors.OnSurfaceVariant,
            modifier = Modifier.size(20.dp)
        )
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
