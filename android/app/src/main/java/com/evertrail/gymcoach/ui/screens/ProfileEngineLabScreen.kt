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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.evertrail.gymcoach.llm.CoachConsentManifest
import com.evertrail.gymcoach.media.CloudflareMediaManager
import com.evertrail.gymcoach.pose.AccelMode
import com.evertrail.gymcoach.pose.BackendKind
import com.evertrail.gymcoach.profile.BodyProfile
import com.evertrail.gymcoach.tracker.CloudflareMediaConfig
import com.evertrail.gymcoach.tracker.ExerciseDef
import com.evertrail.gymcoach.tracker.LlmProviderConfig
import com.evertrail.gymcoach.tracker.RestAlarmMode
import com.evertrail.gymcoach.trainer.AnalysisQuality
import com.evertrail.gymcoach.trainer.TrainingStyle
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.window.Dialog
import kotlinx.coroutines.launch
import com.evertrail.gymcoach.ui.components.*
import com.evertrail.gymcoach.ui.models.HistoryRow
import com.evertrail.gymcoach.ui.theme.GymColors
import com.evertrail.gymcoach.ui.theme.GymMono
import com.evertrail.gymcoach.ui.theme.GymMotion
import org.json.JSONObject
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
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
    restAlarmMode: RestAlarmMode = RestAlarmMode.LOUD,
    mediaConfig: CloudflareMediaConfig = CloudflareMediaConfig(),
    llmConfig: LlmProviderConfig = LlmProviderConfig.DEEPSEEK,
    catalog: List<ExerciseDef> = emptyList(),
    remoteCatalogCount: Int = 0,
    onOpenBodyScan: () -> Unit,
    onBackendChange: (BackendKind) -> Unit,
    onAccelChange: (AccelMode) -> Unit,
    onTrainingStyleChange: (TrainingStyle) -> Unit = {},
    onAnalysisQualityChange: (AnalysisQuality) -> Unit = {},
    onClearBenchmarks: () -> Unit = {},
    onDeepSeekKeyChange: (String) -> Unit,
    onOverridesChange: (String) -> Unit,
    onRestAlarmModeChange: (RestAlarmMode) -> Unit = {},
    onMediaConfigChange: (CloudflareMediaConfig) -> Unit = {},
    onRemoteCatalogSynced: (List<ExerciseDef>, Long) -> Unit = { _, _ -> },
    onLlmConfigChange: (LlmProviderConfig) -> Unit = {},
    onBack: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var showOverrides by remember { mutableStateOf(false) }
    var showKeyInput by remember { mutableStateOf(!hasEnvKey && deepseekKey.isBlank()) }
    var showConsentDialog by remember { mutableStateOf(false) }
    var r2UrlDraft by remember(mediaConfig.baseUrl) { mutableStateOf(mediaConfig.baseUrl) }
    var r2Status by remember { mutableStateOf("") }
    var r2Busy by remember { mutableStateOf(false) }
    var r2Progress by remember { mutableFloatStateOf(0f) }
    var cacheBytes by remember { mutableLongStateOf(CloudflareMediaManager.cacheSizeBytes(context)) }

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
            .padding(horizontal = 16.dp)
            .padding(top = 20.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        // Header
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (onBack != null) {
                GymIconCircleButton(
                    icon = GymIcons.ArrowBack,
                    contentDescription = "Back",
                    onClick = onBack,
                    size = 38.dp
                )
            }
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "Engine Lab & Diagnostics",
                    style = MaterialTheme.typography.headlineLarge,
                    color = GymColors.OnSurface
                )
                Text(
                    text = "Body calibration, on-device pose runtimes, and coach diagnostics",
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
                            tint = if (bodyProfile != null) GymColors.Success else GymColors.Warning,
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

        // On-Device Pose Engine Picker
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                text = "On-Device Pose Engine",
                style = MaterialTheme.typography.titleMedium,
                color = GymColors.OnSurface
            )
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
            Text(
                text = "Hardware Accelerator",
                style = MaterialTheme.typography.titleMedium,
                color = GymColors.OnSurface
            )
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
                            .clip(RoundedCornerShape(8.dp))
                            .background(segBg)
                            .clickable { onAccelChange(mode) }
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

        // Training Style Control
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                text = "Training Style (Tempo)",
                style = MaterialTheme.typography.titleMedium,
                color = GymColors.OnSurface
            )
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
                            .clip(RoundedCornerShape(8.dp))
                            .background(segBg)
                            .clickable { onTrainingStyleChange(style) }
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
            Text(
                text = "Video Analysis Quality",
                style = MaterialTheme.typography.titleMedium,
                color = GymColors.OnSurface
            )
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
                            .clip(RoundedCornerShape(8.dp))
                            .background(segBg)
                            .clickable { onAnalysisQualityChange(quality) }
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

        // Benchmark Comparison (Same Video) Table
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Benchmark Comparison (Same Video)",
                    style = MaterialTheme.typography.titleMedium,
                    color = GymColors.OnSurface
                )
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
                        size = 32.dp,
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
                tone = if (isConfigured) BannerTone.SUCCESS else BannerTone.WARNING,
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
                        label = { Text("${llmConfig.providerName} API Key") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text(
                        text = "Tip: set DEEPSEEK_API_KEY in local.properties or env to bake it into BuildConfig.",
                        style = MaterialTheme.typography.labelSmall,
                        color = GymColors.OnSurfaceVariant
                    )
                }
            }
            // Multi-Provider BYOK Presets
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                LlmProviderConfig.PRESETS.forEach { preset ->
                    GymPillChip(
                        label = preset.providerName,
                        selected = llmConfig.providerName == preset.providerName,
                        onClick = { onLlmConfigChange(preset.copy(consentAccepted = llmConfig.consentAccepted)) }
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = llmConfig.model,
                    onValueChange = { onLlmConfigChange(llmConfig.copy(model = it)) },
                    label = { Text("Model") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                GymSecondaryButton(
                    text = "Data Consent",
                    icon = GymIcons.Verified,
                    onClick = { showConsentDialog = true }
                )
            }
        }

        // Rest Timer Alarm Mode (3 Android notification channels)
        GymCard {
            Text("Rest Timer Alarm Mode", style = MaterialTheme.typography.titleMedium, color = GymColors.OnSurface)
            Text(
                "Choose how background foreground-service rest alerts notify you when the screen is off.",
                style = MaterialTheme.typography.bodySmall,
                color = GymColors.OnSurfaceVariant
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                RestAlarmMode.entries.forEach { mode ->
                    GymPillChip(
                        label = mode.label,
                        selected = restAlarmMode == mode,
                        onClick = { onRestAlarmModeChange(mode) }
                    )
                }
            }
        }

        // Cloudflare R2 Exercise Media & Catalog Sync
        GymCard {
            Text("Cloudflare R2 Media & Catalog", style = MaterialTheme.typography.titleMedium, color = GymColors.OnSurface)
            Text(
                "Stream & cache animated WebP/GIF/PNG exercise demos and expanded catalogs directly from your Cloudflare R2 bucket (zero egress fees).",
                style = MaterialTheme.typography.bodySmall,
                color = GymColors.OnSurfaceVariant
            )
            OutlinedTextField(
                value = r2UrlDraft,
                onValueChange = { r2UrlDraft = it },
                label = { Text("R2 Public Base URL") },
                placeholder = { Text("https://media.yourdomain.com") },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GymSecondaryButton(
                    text = "Save URL",
                    onClick = {
                        onMediaConfigChange(mediaConfig.copy(baseUrl = r2UrlDraft.trim()))
                        r2Status = "Saved R2 URL."
                    }
                )
                GymPrimaryButton(
                    text = if (r2Busy) "Syncing..." else "Sync Catalog",
                    enabled = !r2Busy,
                    onClick = {
                        val cfg = mediaConfig.copy(baseUrl = r2UrlDraft.trim())
                        onMediaConfigChange(cfg)
                        r2Busy = true
                        r2Status = "Fetching catalog.json..."
                        scope.launch {
                            val res = CloudflareMediaManager.syncCatalog(context, cfg)
                            if (res.ok) {
                                onRemoteCatalogSynced(res.exercises, System.currentTimeMillis())
                                r2Status = "Synced ${res.exercises.size} exercises from Cloudflare R2."
                            } else {
                                r2Status = res.error ?: "Sync failed."
                            }
                            r2Busy = false
                        }
                    },
                    modifier = Modifier.weight(1f)
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GymSecondaryButton(
                    text = "Download Media Pack",
                    enabled = !r2Busy && r2UrlDraft.isNotBlank() && catalog.isNotEmpty(),
                    onClick = {
                        val cfg = mediaConfig.copy(baseUrl = r2UrlDraft.trim())
                        onMediaConfigChange(cfg)
                        r2Busy = true
                        r2Progress = 0f
                        scope.launch {
                            val sum = CloudflareMediaManager.prefetchMediaPack(context, catalog, cfg) { d, t ->
                                r2Progress = if (t > 0) d.toFloat() / t else 1f
                                r2Status = "Caching media $d / $t..."
                            }
                            cacheBytes = CloudflareMediaManager.cacheSizeBytes(context)
                            r2Status = "Done: ${sum.downloaded} downloaded, ${sum.cached} already cached, ${sum.failed} missing."
                            r2Busy = false
                        }
                    },
                    modifier = Modifier.weight(1f)
                )
                GymSecondaryButton(
                    text = "Clear Cache",
                    onClick = {
                        val n = CloudflareMediaManager.clearCache(context)
                        cacheBytes = CloudflareMediaManager.cacheSizeBytes(context)
                        r2Status = "Cleared $n cached media file(s)."
                    }
                )
            }
            if (r2Busy && r2Progress > 0f) {
                LinearProgressIndicator(
                    progress = { r2Progress.coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth().height(5.dp).clip(CircleShape),
                    color = GymColors.Primary,
                    trackColor = GymColors.SurfaceContainerHighest
                )
            }
            val cacheMb = String.format(Locale.US, "%.1f MB", cacheBytes / (1024.0 * 1024.0))
            Text(
                text = "Remote catalog: $remoteCatalogCount lifts • Cache: $cacheMb / ${mediaConfig.cacheCapMb} MB" +
                    if (r2Status.isNotBlank()) " • $r2Status" else "",
                style = GymMono.XSmall,
                color = GymColors.OnSurfaceVariant
            )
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
                                        if (jsonValidationError == null) GymColors.SuccessContainer
                                        else GymColors.ErrorContainer
                                    )
                                    .border(
                                        1.dp,
                                        if (jsonValidationError == null) GymColors.Success else GymColors.Error,
                                        CircleShape
                                    )
                                    .padding(horizontal = 10.dp, vertical = 4.dp)
                            ) {
                                Text(
                                    text = if (jsonValidationError == null) "Valid JSON ✓" else "Invalid JSON",
                                    style = GymMono.XSmall,
                                    color = if (jsonValidationError == null) GymColors.OnSuccessContainer else GymColors.OnErrorContainer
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

    if (showConsentDialog) {
        Dialog(onDismissRequest = { showConsentDialog = false }) {
            GymCard(containerColor = GymColors.SurfaceContainer) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("AI Data Consent Manifest", style = MaterialTheme.typography.titleLarge, color = GymColors.OnSurface)
                    GymIconCircleButton(GymIcons.Close, "Close", { showConsentDialog = false }, size = 32.dp)
                }
                Text(
                    "Generated from the exact outbound allowlist used by GymCoach AI requests:",
                    style = MaterialTheme.typography.bodySmall,
                    color = GymColors.OnSurfaceVariant
                )
                CoachConsentManifest.CATEGORIES.forEach { cat ->
                    StatusBanner(
                        title = if (cat.sent) "SENT • ${cat.title}" else "NEVER SENT • ${cat.title}",
                        text = cat.detail,
                        tone = if (cat.sent) BannerTone.NEUTRAL else BannerTone.SUCCESS,
                        icon = if (cat.sent) GymIcons.AiSparkle else GymIcons.Lock
                    )
                }
            }
        }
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
