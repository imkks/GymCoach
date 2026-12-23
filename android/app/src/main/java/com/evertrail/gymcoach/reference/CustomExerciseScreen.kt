package com.evertrail.gymcoach.reference

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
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
import com.evertrail.gymcoach.BuildConfig
import com.evertrail.gymcoach.llm.LlmCoachClient
import com.evertrail.gymcoach.llm.LlmCoachResponse
import com.evertrail.gymcoach.pose.AccelMode
import com.evertrail.gymcoach.pose.BackendKind
import com.evertrail.gymcoach.profile.BodyProfile
import com.evertrail.gymcoach.ui.components.*
import com.evertrail.gymcoach.ui.theme.GymColors
import com.evertrail.gymcoach.ui.theme.GymTokens
import com.evertrail.gymcoach.ui.theme.GymMono
import com.evertrail.gymcoach.ui.theme.GymMotion
import com.evertrail.gymcoach.ui.theme.tabular
import com.evertrail.gymcoach.video.CustomWorkoutOutput
import com.evertrail.gymcoach.video.VideoBenchmarkRunner
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.abs

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CustomExerciseScreen(
    heightCm: Double,
    backendKind: BackendKind,
    accelMode: AccelMode,
    profile: BodyProfile?,
    deepseekKey: String,
    onBack: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var templates by remember { mutableStateOf<List<ReferenceTemplate>>(emptyList()) }
    var selectedTemplate by remember { mutableStateOf<ReferenceTemplate?>(null) }
    var showCreator by remember { mutableStateOf(false) }

    var exName by remember { mutableStateOf("") }
    var viewMode by remember { mutableStateOf("auto") }
    var toleranceDeg by remember { mutableFloatStateOf(14f) }
    var refVideoUri by remember { mutableStateOf<Uri?>(null) }
    var refBusy by remember { mutableStateOf(false) }
    var refStatus by remember { mutableStateOf("Pick a clean 2–5 rep demo clip to create a custom exercise.") }

    var userVideoUri by remember { mutableStateOf<Uri?>(null) }
    var cmpBusy by remember { mutableStateOf(false) }
    var cmpProgress by remember { mutableFloatStateOf(0f) }
    var cmpStatus by remember { mutableStateOf("") }
    var cmpOutput by remember { mutableStateOf<CustomWorkoutOutput?>(null) }
    var dtwSnapIndex by remember { mutableIntStateOf(0) }

    var llmBusy by remember { mutableStateOf(false) }
    var llmResp by remember { mutableStateOf<LlmCoachResponse?>(null) }
    var localKey by remember(deepseekKey) { mutableStateOf(deepseekKey) }

    LaunchedEffect(Unit) {
        val loaded = ReferenceTemplateStore.listAll(context)
        templates = loaded
        selectedTemplate = loaded.firstOrNull()
        showCreator = loaded.isEmpty()
    }

    fun runComparison(uri: Uri, tpl: ReferenceTemplate) {
        if (cmpBusy || refBusy) return
        cmpBusy = true
        cmpProgress = 0.02f
        llmResp = null
        dtwSnapIndex = 0
        scope.launch {
            try {
                val out = VideoBenchmarkRunner.runCustomTemplate(
                    context = context,
                    videoUri = uri,
                    heightCm = heightCm,
                    template = tpl,
                    backendKind = backendKind,
                    accelMode = accelMode,
                    profile = profile,
                    onProgress = { msg, p -> cmpStatus = msg; cmpProgress = p }
                )
                cmpOutput = out
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                cmpStatus = "Error: ${t.javaClass.simpleName}: ${t.message}"
            } finally {
                cmpBusy = false
            }
        }
    }

    val refPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) { refVideoUri = uri; refStatus = "Reference clip selected." }
    }
    val userPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            userVideoUri = uri
            cmpStatus = "User set clip selected."
            selectedTemplate?.let { runComparison(uri, it) }
        }
    }

    Box(modifier = Modifier.fillMaxSize().background(GymColors.Background)) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .statusBarsPadding()
            .padding(horizontal = GymTokens.Spacing.ScreenPadding)
            .padding(top = if (onBack != null) 76.dp else 20.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Header with + New Template pill button
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top
        ) {
            Column(
                modifier = Modifier.weight(1f).padding(end = 10.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = "Custom exercises",
                    style = MaterialTheme.typography.headlineLarge,
                    color = GymColors.OnSurface
                )
                Text(
                    text = "Compare your sets with your own demo clip",
                    style = MaterialTheme.typography.bodyMedium,
                    color = GymColors.OnSurfaceVariant
                )
                Text(
                        text = "${templates.size} saved",
                        style = MaterialTheme.typography.bodyMedium,
                        color = GymColors.OnSurfaceVariant
                    )
            }
            GymPillChip(
                label = if (showCreator) "Close" else "New exercise",
                selected = true,
                onClick = { showCreator = !showCreator }
            )
        }

        // Honest tiering: DTW templates are not Tier A presets
        GymCard(containerColor = GymColors.SurfaceContainerLow) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Icon(
                    imageVector = GymIcons.Lock,
                    contentDescription = null,
                    tint = GymColors.OnSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = "Custom exercises compare you with your own demo clip. They do not get a full form-check score.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = GymColors.OnSurfaceVariant
                )
            }
        }

        // Collapsible New Template Creator
        AnimatedVisibility(
            visible = showCreator,
            enter = fadeIn(tween(GymMotion.SURFACE_ENTER_MS)) + expandVertically(),
            exit = fadeOut(tween(GymMotion.SURFACE_EXIT_MS)) + shrinkVertically()
        ) {
            GymCard {
                SectionHeader(title = "Create custom exercise")
                OutlinedTextField(
                    value = exName,
                    onValueChange = { exName = it },
                    label = { Text("Exercise name (e.g. Face Pull)") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "View:",
                        style = MaterialTheme.typography.labelMedium,
                        color = GymColors.OnSurfaceVariant
                    )
                    listOf("auto", "side", "front").forEach { v ->
                        GymPillChip(
                            label = v.replaceFirstChar { it.uppercaseChar() },
                            selected = viewMode == v,
                            onClick = { viewMode = v }
                        )
                    }
                }
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Body-proportion tolerance",
                            style = MaterialTheme.typography.labelMedium,
                            color = GymColors.OnSurfaceVariant
                        )
                        Text(
                            text = String.format(Locale.US, "±%.0f°", toleranceDeg),
                            style = GymMono.Small,
                            color = GymColors.OnSurface
                        )
                    }
                    Slider(
                        value = toleranceDeg,
                        onValueChange = { toleranceDeg = it },
                        valueRange = 10f..20f,
                        colors = SliderDefaults.colors(
                            thumbColor = GymColors.Primary,
                            activeTrackColor = GymColors.Primary,
                            inactiveTrackColor = GymColors.SurfaceContainerHighest
                        )
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    GymSecondaryButton(
                        text = if (refVideoUri == null) "Pick demo clip" else "Demo clip selected",
                        onClick = {
                            try {
                                refPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly))
                            } catch (t: Throwable) {
                                refStatus = "Could not open picker: ${t.message}"
                            }
                        },
                        enabled = !refBusy && !cmpBusy,
                        modifier = Modifier.weight(1f)
                    )
                    GymPrimaryButton(
                        text = if (refBusy) "Extracting…" else "Extract and save",
                        onClick = {
                            val uri = refVideoUri ?: return@GymPrimaryButton
                            refBusy = true
                            refStatus = "Extracting reference template..."
                            scope.launch {
                                try {
                                    val tr = VideoBenchmarkRunner.extractTrackOnly(
                                        context, uri, backendKind, accelMode
                                    ) { msg, _ -> refStatus = msg }
                                    val tpl = TemplateExtractor.extract(
                                        raw = tr,
                                        name = exName,
                                        heightCm = heightCm,
                                        profile = profile,
                                        cameraViewOverride = viewMode.takeIf { it != "auto" },
                                        toleranceDeg = toleranceDeg.toDouble()
                                    )
                                    ReferenceTemplateStore.save(context, tpl)
                                    templates = ReferenceTemplateStore.listAll(context)
                                    selectedTemplate = tpl
                                    showCreator = false
                                    refStatus = "Saved '${tpl.name}' (${tpl.refRepCount} ref reps, primary joint: ${tpl.primaryJoint})."
                                } catch (ce: CancellationException) {
                                    throw ce
                                } catch (t: Throwable) {
                                    refStatus = "Error: ${t.javaClass.simpleName}: ${t.message}"
                                } finally {
                                    refBusy = false
                                }
                            }
                        },
                        enabled = refVideoUri != null && exName.isNotBlank() && !refBusy && !cmpBusy,
                        modifier = Modifier.weight(1f)
                    )
                }
                Text(
                    text = refStatus,
                    style = MaterialTheme.typography.bodyMedium,
                    color = GymColors.OnSurfaceVariant
                )
            }
        }

        // Saved Templates Section
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            SectionHeader(title = "Your custom exercises")

            if (templates.isEmpty()) {
                EmptyState(
                    title = "No custom templates yet",
                    body = "Use the form above to extract your first lift from a clean 2–5 rep demo video.",
                    icon = GymIcons.CustomTune,
                    telemetryLabel = null
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    templates.forEach { tpl ->
                        val selected = selectedTemplate?.id == tpl.id
                        GymCard(
                            onClick = {
                                selectedTemplate = tpl
                                cmpOutput = null
                                llmResp = null
                            },
                            borderColor = if (selected) GymTokens.Palette.Volt else GymTokens.Palette.OutlineVariant,
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Text(
                                            text = tpl.name,
                                            style = MaterialTheme.typography.titleMedium,
                                            color = GymColors.OnSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Box(
                                            modifier = Modifier
                                                .clip(CircleShape)
                                                .background(GymColors.SurfaceContainerHigh)
                                                .border(1.dp, GymColors.OutlineVariant, CircleShape)
                                                .padding(horizontal = 8.dp, vertical = 4.dp)
                                        ) {
                                            Text(
                                                text = "Own demo",
                                                style = GymMono.XSmall,
                                                color = GymColors.OnSurfaceVariant
                                            )
                                        }
                                    }
                                    Text(
                                        text = "${tpl.cameraView.replaceFirstChar { it.uppercaseChar() }} view · ${tpl.refRepCount} ref reps · ±${tpl.toleranceDeg.toInt()}° tolerance",
                                        style = GymMono.Small,
                                        color = GymColors.OnSurfaceVariant
                                    )
                                }
                                if (selected) {
                                    Icon(
                                        imageVector = GymIcons.CheckCircle,
                                        contentDescription = "Selected",
                                        tint = GymColors.OnSurfaceVariant,
                                        modifier = Modifier.size(22.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                // 2x2 Template Spec Card
                selectedTemplate?.let { tpl ->
                    GymCard(containerColor = GymColors.SurfaceContainerLow) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            SpecCell(
                                label = "Camera View",
                                value = tpl.cameraView.replaceFirstChar { it.uppercaseChar() } + " View",
                                modifier = Modifier.weight(1f)
                            )
                            SpecCell(
                                label = "Primary Joint",
                                value = tpl.primaryJoint.replaceFirstChar { it.uppercaseChar() },
                                modifier = Modifier.weight(1f)
                            )
                        }
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            SpecCell(
                                label = "Reference Tempo",
                                value = String.format(Locale.US, "%.1fs up / %.1fs down", tpl.avgLiftS, tpl.avgLowerS),
                                isMono = true,
                                modifier = Modifier.weight(1f)
                            )
                            SpecCell(
                                label = "Tolerance",
                                value = String.format(Locale.US, "±%.0f°", tpl.toleranceDeg),
                                isMono = true,
                                valueColor = GymColors.OnSurface,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        HorizontalDivider(thickness = 1.dp, color = GymColors.OutlineVariant)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Weights: ${tpl.topWeightedSummary()}",
                                style = GymMono.XSmall,
                                color = GymColors.OnSurfaceVariant,
                                modifier = Modifier.weight(1f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            TextButton(
                                onClick = {
                                    ReferenceTemplateStore.delete(context, tpl.id)
                                    val updated = ReferenceTemplateStore.listAll(context)
                                    templates = updated
                                    selectedTemplate = updated.firstOrNull()
                                    cmpOutput = null
                                },
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                            ) {
                                Icon(
                                    imageVector = GymIcons.Delete,
                                    contentDescription = null,
                                    tint = GymColors.OnErrorContainer,
                                    modifier = Modifier.size(14.dp)
                                )
                                Spacer(Modifier.width(4.dp))
                                Text(
                                    text = "Delete",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = GymColors.OnErrorContainer
                                )
                            }
                        }
                    }
                }
            }
        }

        // Compare Your Set Card
        selectedTemplate?.let { tpl ->
            GymCard {
                Text(
                    text = "Compare Set vs '${tpl.name}'",
                    style = MaterialTheme.typography.titleMedium,
                    color = GymColors.OnSurface
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    GymSecondaryButton(
                        text = if (userVideoUri == null) "Pick your video" else "Your video selected",
                        onClick = {
                            try {
                                userPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly))
                            } catch (t: Throwable) {
                                cmpStatus = "Could not open picker: ${t.message}"
                            }
                        },
                        enabled = !cmpBusy && !refBusy,
                        modifier = Modifier.weight(1f)
                    )
                    GymPrimaryButton(
                        text = if (cmpBusy) "Comparing…" else "Compare new set",
                        icon = GymIcons.Videocam,
                        onClick = {
                            val uri = userVideoUri ?: return@GymPrimaryButton
                            runComparison(uri, tpl)
                        },
                        enabled = userVideoUri != null && !cmpBusy && !refBusy,
                        modifier = Modifier.weight(1f)
                    )
                }
                if (cmpBusy) {
                    LinearProgressIndicator(
                        progress = { cmpProgress.coerceIn(0.02f, 1f) },
                        color = GymColors.Primary,
                        trackColor = GymColors.SurfaceContainerHighest,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(4.dp)
                            .clip(CircleShape)
                    )
                }
                if (cmpStatus.isNotBlank()) {
                    Text(
                        text = cmpStatus,
                        style = MaterialTheme.typography.bodyMedium,
                        color = GymColors.OnSurfaceVariant
                    )
                }
            }
        }

        // Active DTW Result Card
        cmpOutput?.let { out ->
            val dtw = out.dtw
            val meanDiffAvg = if (dtw.reps.isNotEmpty()) dtw.reps.map { it.dtwMeanErrorDeg }.average() else 0.0
            val liftRatioAvg = if (dtw.reps.isNotEmpty()) dtw.reps.map { it.tempoLiftRatio }.average() else 1.0
            val lowerRatioAvg = if (dtw.reps.isNotEmpty()) dtw.reps.map { it.tempoLowerRatio }.average() else 1.0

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
                        Text(
                            text = "Comparison with your demo",
                            style = MaterialTheme.typography.bodyMedium,
                            color = GymColors.OnSurfaceVariant
                        )
                        Text(
                            text = dtw.template.name,
                            style = MaterialTheme.typography.headlineLarge,
                            color = GymColors.OnSurface
                        )
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (BuildConfig.DEBUG) {
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(GymColors.SurfaceContainerHigh)
                                .border(1.dp, GymColors.OutlineVariant, CircleShape)
                                .clickable {
                                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                    cm.setPrimaryClip(ClipData.newPlainText("dtw_json", out.jsonString))
                                    Toast.makeText(context, "Copied JSON (${out.jsonString.length} chars)", Toast.LENGTH_SHORT).show()
                                }
                                .padding(horizontal = 12.dp, vertical = 8.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = GymIcons.Copy,
                                    contentDescription = "Copy JSON",
                                    tint = GymColors.OnSurfaceVariant,
                                    modifier = Modifier.size(13.dp)
                                )
                                Text(
                                    text = "JSON",
                                    style = GymMono.XSmall,
                                    color = GymColors.OnSurfaceVariant
                                )
                            }
                        }
                        }
                        ScoreRing(score = dtw.setScore, size = 60.dp, strokeWidth = 5.dp)
                    }
                }

                // Mono Summary Banner
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(GymColors.SurfaceContainerLow)
                        .border(1.dp, GymColors.OutlineVariant, RoundedCornerShape(12.dp))
                        .padding(12.dp)
                ) {
                    Text(
                        text = String.format(
                            Locale.US,
                            "%d reps • %s/100 • Mean diff %.1f° • Tempo %.2fx up / %.2fx down",
                            dtw.reps.size,
                            dtw.setScore?.toString() ?: "--",
                            meanDiffAvg,
                            liftRatioAvg,
                            lowerRatioAvg
                        ),
                        style = GymMono.Small,
                        color = GymColors.OnSurface
                    )
                }
                dtw.repCount?.let { repCount ->
                    Text(
                        text = StandardRepCounter.describe(repCount),
                        style = GymMono.Small,
                        color = GymColors.OnSurfaceVariant
                    )
                }

                // Z-score trait bars when the template carries reference
                // spread (bundled standards / stats-aware templates);
                // self-recorded templates without stats keep diff bars.
                val hasZTraits = dtw.traitComparisons.any { it.zScore != null }
                if (hasZTraits) {
                    ZScoreTraitBars(
                        traits = dtw.traitComparisons,
                        rmsZScore = dtw.rmsZScore
                    )
                }

                // Phase-by-Phase Angle Diff Bars
                val representativeDiffs = remember(dtw) {
                    dtw.reps.flatMap { it.keyDiffs }
                        .groupBy { "${it.joint}_${it.phase}" }
                        .values
                        .map { group -> group.maxBy { abs(it.diffDeg) } }
                        .sortedByDescending { abs(it.diffDeg) }
                        .take(4)
                }
                if (!hasZTraits && representativeDiffs.isNotEmpty()) {
                    Text(
                        text = "Angle differences by phase",
                        style = MaterialTheme.typography.titleMedium,
                        color = GymColors.OnSurface
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        val maxBarDeg = (dtw.template.toleranceDeg * 1.4).coerceAtLeast(18.0)
                        representativeDiffs.forEach { kd ->
                            val frac = (abs(kd.diffDeg) / maxBarDeg).toFloat().coerceIn(0.06f, 1f)
                            val barColor = if (kd.outsideTolerance) GymColors.Warning else GymColors.Success
                            val sign = if (kd.diffDeg >= 0) "+" else ""
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(GymColors.SurfaceContainerLow)
                                    .border(1.dp, GymColors.OutlineVariant, RoundedCornerShape(12.dp))
                                    .padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = String.format(
                                            Locale.US,
                                            "%s @ %s: %.0f° vs ref %.0f°",
                                            kd.joint.replaceFirstChar { it.uppercaseChar() },
                                            kd.phase.replace('_', ' '),
                                            kd.userDeg,
                                            kd.refDeg
                                        ),
                                        style = MaterialTheme.typography.bodyMedium.tabular(),
                                        color = GymColors.OnSurface
                                    )
                                    Text(
                                        text = String.format(Locale.US, "(%s%.0f°)", sign, kd.diffDeg),
                                        style = GymMono.Small,
                                        color = barColor
                                    )
                                }
                                Box(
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
                                            .background(barColor)
                                    )
                                }
                            }
                        }
                    }
                }

                // Fix First Banner
                dtw.topRepeatedFix?.let {
                    StatusBanner(
                        text = it,
                        title = "One fix first",
                        tone = BannerTone.WARNING,
                        icon = GymIcons.Warning
                    )
                }

                dtw.notMeasured.forEach { nm ->
                    Text(
                        text = "• Not measured: ${nm.label} (${nm.reason})",
                        style = MaterialTheme.typography.bodyMedium,
                        color = GymColors.OnSurfaceVariant
                    )
                }
                dtw.warnings.forEach { w ->
                    StatusBanner(text = w, tone = BannerTone.WARNING, icon = GymIcons.Warning)
                }

                // Compact Per-Rep DTW Breakdown
                HorizontalDivider(thickness = 1.dp, color = GymColors.OutlineVariant)
                dtw.reps.forEach { r ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(GymColors.SurfaceContainerLow)
                            .padding(horizontal = 12.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = String.format(
                                    Locale.US,
                                    "Rep %d • %.2fx up / %.2fx down • %.1f° diff",
                                    r.repIndex, r.tempoLiftRatio, r.tempoLowerRatio, r.dtwMeanErrorDeg
                                ),
                                style = GymMono.XSmall,
                                color = GymColors.OnSurface
                            )
                            Text(
                                text = r.topFix ?: "Within tolerance of your demo",
                                style = MaterialTheme.typography.bodyMedium,
                                color = if (r.topFix != null) GymColors.OnWarningContainer else GymColors.OnSuccessContainer
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "${r.score}",
                            style = GymTokens.Type.StatNumberCompact,
                            color = scoreAccentColor(r.score)
                        )
                    }
                }

                // Skeleton alignment scrubber for DTW comparison clips
                if (out.snapshots.isNotEmpty()) {
                    SkeletonAlignmentCard(
                        snapshots = out.snapshots,
                        track = dtw.track,
                        fps = dtw.track.meta.fps,
                        snapIndex = dtwSnapIndex,
                        onSnapIndexChange = { dtwSnapIndex = it }
                    )
                }

                // DeepSeek AI Coach Integration + Stitch dual action row
                if (deepseekKey.isBlank() && BuildConfig.DEBUG) {
                    OutlinedTextField(
                        value = localKey,
                        onValueChange = { localKey = it },
                        label = { Text("DeepSeek API Key") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    GymSecondaryButton(
                        text = if (llmBusy) "Asking…" else "Ask AI coach",
                        onClick = {
                            llmBusy = true
                            scope.launch {
                                try {
                                    llmResp = LlmCoachClient.askDeepSeek(localKey, out.jsonString)
                                } finally {
                                    llmBusy = false
                                }
                            }
                        },
                        enabled = localKey.isNotBlank() && !llmBusy,
                        modifier = Modifier.weight(1f)
                    )
                    GymPrimaryButton(
                        text = if (cmpBusy) "Comparing…" else "Compare new set",
                        icon = GymIcons.Videocam,
                        onClick = {
                            try {
                                userPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly))
                            } catch (t: Throwable) {
                                cmpStatus = "Could not open picker: ${t.message}"
                            }
                        },
                        enabled = !cmpBusy && !refBusy,
                        modifier = Modifier.weight(1f)
                    )
                }

                llmResp?.let { resp ->
                    val ok = resp.validationProblems.isEmpty() && !resp.usedFallback
                    StatusBanner(
                        text = if (ok && BuildConfig.DEBUG) {
                            "All numbers verified (${resp.latencyMs} ms)"
                        } else if (ok) {
                            "All numbers verified"
                        }
                        else resp.validationProblems.joinToString("; "),
                        tone = BannerTone.NEUTRAL,
                        icon = if (ok) GymIcons.CheckCircle else GymIcons.Warning
                    )
                    Text(
                        text = resp.report.summary,
                        style = MaterialTheme.typography.bodyMedium,
                        color = GymColors.OnSurface
                    )
                    resp.report.fixes.take(1).forEachIndexed { idx, fx ->
                        Text(
                            text = "${fx.title} — Cue: ${fx.cue}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = GymColors.OnSurfaceVariant
                        )
                    }
                    if (resp.report.safetyNote.isNotBlank()) {
                        Text(
                            text = resp.report.safetyNote,
                            style = MaterialTheme.typography.labelSmall.copy(fontStyle = FontStyle.Italic),
                            color = GymColors.OnSurfaceVariant
                        )
                    }
                }
            }
        }
    }
    if (onBack != null) {
        GymIconCircleButton(
            icon = GymIcons.ArrowBack,
            contentDescription = "Back",
            onClick = onBack,
            size = 48.dp,
            containerColor = GymColors.Background,
            modifier = Modifier.statusBarsPadding().padding(start = 12.dp, top = 8.dp)
        )
    }
    }

}

@Composable
private fun SpecCell(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    isMono: Boolean = false,
    valueColor: androidx.compose.ui.graphics.Color = GymColors.OnSurface
) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(text = label, style = MaterialTheme.typography.bodyMedium, color = GymColors.OnSurfaceVariant)
        Text(
            text = value,
            style = if (isMono) GymMono.Small else MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
            color = valueColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
