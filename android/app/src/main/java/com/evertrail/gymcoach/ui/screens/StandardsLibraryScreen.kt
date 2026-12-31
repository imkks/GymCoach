package com.evertrail.gymcoach.ui.screens

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.evertrail.gymcoach.pose.AccelMode
import com.evertrail.gymcoach.pose.BackendKind
import com.evertrail.gymcoach.profile.BodyProfile
import com.evertrail.gymcoach.reference.BundledStandard
import com.evertrail.gymcoach.reference.BundledStandards
import com.evertrail.gymcoach.reference.DtwAnalysisResult
import com.evertrail.gymcoach.reference.StandardGate
import com.evertrail.gymcoach.reference.fullCheckExplanation
import com.evertrail.gymcoach.trainer.AnalysisTypes
import com.evertrail.gymcoach.ui.components.BannerTone
import com.evertrail.gymcoach.ui.components.EmptyState
import com.evertrail.gymcoach.ui.components.GymCard
import com.evertrail.gymcoach.ui.components.GymIcons
import com.evertrail.gymcoach.ui.components.GymPillChip
import com.evertrail.gymcoach.ui.components.GymPrimaryButton
import com.evertrail.gymcoach.ui.components.ScoreRing
import com.evertrail.gymcoach.ui.components.SectionHeader
import com.evertrail.gymcoach.ui.components.StandardGateBadge
import com.evertrail.gymcoach.ui.components.StatusBanner
import com.evertrail.gymcoach.ui.components.ZScoreTraitBars
import com.evertrail.gymcoach.ui.theme.GymColors
import com.evertrail.gymcoach.ui.theme.GymMono
import com.evertrail.gymcoach.ui.theme.GymTokens
import com.evertrail.gymcoach.video.CustomWorkoutOutput
import com.evertrail.gymcoach.video.VideoBenchmarkRunner
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.math.abs

/**
 * Reference-standards library (V1 Phase 2): searchable list of bundled
 * exercise standards with honest audit-gate badges, camera-view guidance
 * before filming, and a gate-aware comparison result.
 *
 * Gate A gets the full treatment (score, RMS z, z-trait bars, fix-first
 * cue). Gate B gets range/tempo feedback in "different from reference"
 * wording with no confident fault cue. Gate C/bronze gets limited
 * range-of-motion feedback, labelled lower confidence, with no z or
 * tempo claims. Tempo is suppressed whenever the standard says so.
 */
@Composable
fun StandardsLibraryScreen(
    heightCm: Double,
    backendKind: BackendKind,
    accelMode: AccelMode,
    profile: BodyProfile?,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    initialStandardBaseId: String? = null
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var standards by remember { mutableStateOf<List<BundledStandard>?>(null) }
    var loadError by remember { mutableStateOf<String?>(null) }
    var query by remember { mutableStateOf("") }
    var gateFilter by remember { mutableStateOf<StandardGate?>(null) }
    var selected by remember { mutableStateOf<BundledStandard?>(null) }

    var busy by remember { mutableStateOf(false) }
    var progress by remember { mutableFloatStateOf(0f) }
    var status by remember { mutableStateOf("") }
    var output by remember { mutableStateOf<CustomWorkoutOutput?>(null) }

    LaunchedEffect(Unit) {
        try {
            val loaded = withContext(Dispatchers.IO) { BundledStandards.load(context) }
            standards = loaded
            // Deep link from exercise detail / active workout: pre-select
            // the linked standard's primary-view record (best gate first).
            if (initialStandardBaseId != null && selected == null) {
                selected = loaded
                    .filter { it.baseExerciseId == initialStandardBaseId }
                    .sortedWith(
                        compareBy<BundledStandard> { it.gate.ordinal }
                            .thenByDescending { it.isPrimaryView }
                    )
                    .firstOrNull()
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            loadError = "Could not load reference standards: ${t.message ?: "unknown error"}"
            standards = emptyList()
        }
    }

    fun runComparison(uri: Uri, standard: BundledStandard) {
        if (busy) return
        busy = true
        progress = 0.02f
        status = "Preparing comparison..."
        output = null
        scope.launch {
            try {
                output = VideoBenchmarkRunner.runCustomTemplate(
                    context = context,
                    videoUri = uri,
                    heightCm = heightCm,
                    template = standard.template,
                    backendKind = backendKind,
                    accelMode = accelMode,
                    profile = profile,
                    onProgress = { msg, p -> status = msg; progress = p }
                )
                status = ""
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                status = "Could not compare that video: " +
                    (t.message ?: "something went wrong analyzing it.")
            } finally {
                busy = false
            }
        }
    }

    val videoPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        val standard = selected
        if (uri != null && standard != null) {
            runComparison(uri, standard)
        }
        // Picker cancelled: stay on the guidance screen, nothing pending.
    }

    BackHandler(enabled = selected != null && !busy) {
        selected = null
        output = null
        status = ""
    }

    val current = selected
    if (current != null) {
        StandardDetail(
            standard = current,
            busy = busy,
            progress = progress,
            status = status,
            output = output,
            onPickVideo = {
                try {
                    videoPicker.launch(
                        PickVisualMediaRequest(
                            ActivityResultContracts.PickVisualMedia.VideoOnly
                        )
                    )
                } catch (t: Throwable) {
                    status = "Could not open video picker: ${t.message}"
                }
            },
            onBack = {
                selected = null
                output = null
                status = ""
            },
            modifier = modifier
        )
        return
    }

    val all = standards
    val filtered = remember(all, query, gateFilter) {
        (all ?: emptyList()).filter { standard ->
            (gateFilter == null || standard.gate == gateFilter) &&
                (query.isBlank() ||
                    standard.name.contains(query.trim(), ignoreCase = true))
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(GymColors.Background)
            .statusBarsPadding()
            .padding(horizontal = GymTokens.Spacing.ScreenPadding)
            .padding(top = 12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(GymTokens.Size.MinTouchTarget)
                    .clip(CircleShape)
                    .clickable(onClick = onBack)
                    .semantics { role = Role.Button },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = GymIcons.ArrowBack,
                    contentDescription = "Back to Coach",
                    tint = GymColors.OnSurface,
                    modifier = Modifier.size(22.dp)
                )
            }
            Spacer(Modifier.width(4.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Reference standards",
                    style = MaterialTheme.typography.headlineLarge,
                    color = GymColors.OnSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "Compare your set against good-form reference data",
                    style = MaterialTheme.typography.bodyMedium,
                    color = GymColors.OnSurfaceVariant
                )
            }
        }

        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            label = { Text("Search exercises") },
            singleLine = true,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth()
        )

        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            GymPillChip(
                label = "All",
                selected = gateFilter == null,
                onClick = { gateFilter = null }
            )
            GymPillChip(
                label = "A · Full",
                selected = gateFilter == StandardGate.A_CUE_READY,
                onClick = { gateFilter = StandardGate.A_CUE_READY }
            )
            GymPillChip(
                label = "B · Limited",
                selected = gateFilter == StandardGate.B_LIMITED,
                onClick = { gateFilter = StandardGate.B_LIMITED }
            )
            GymPillChip(
                label = "C · Basic",
                selected = gateFilter == StandardGate.C_LIMITED,
                onClick = { gateFilter = StandardGate.C_LIMITED }
            )
        }

        Text(
            "Letters rate the reference for each view. A supports full checks, B compares range and sometimes tempo, and C offers basic range estimates.",
            style = MaterialTheme.typography.bodySmall, color = GymColors.OnSurfaceVariant
        )
        when {
            all == null -> {
                Text(
                    text = "Loading standards...",
                    style = MaterialTheme.typography.bodyMedium,
                    color = GymColors.OnSurfaceVariant
                )
            }
            loadError != null -> {
                StatusBanner(
                    text = loadError ?: "",
                    tone = BannerTone.WARNING,
                    icon = GymIcons.Warning
                )
            }
            filtered.isEmpty() -> {
                EmptyState(
                    title = "No standards match",
                    body = if (all.isEmpty()) {
                        "No reference standards are bundled in this build yet."
                    } else {
                        "Try a different search or gate filter."
                    },
                    icon = GymIcons.Dumbbell,
                )
            }
            else -> {
                Text(
                    text = "${filtered.size} exercises",
                    style = MaterialTheme.typography.bodyMedium,
                    color = GymColors.OnSurfaceVariant
                )
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    contentPadding = PaddingValues(bottom = 24.dp)
                ) {
                    items(filtered, key = { it.id }) { standard ->
                        StandardRow(
                            standard = standard,
                            onClick = {
                                selected = standard
                                output = null
                                status = ""
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun StandardRow(
    standard: BundledStandard,
    onClick: () -> Unit
) {
    GymCard(
        onClick = onClick,
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = standard.name,
                    style = MaterialTheme.typography.titleMedium,
                    color = GymColors.OnSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = cameraViewLabel(standard.cameraView) + " view · " +
                        coachGateQualifier(standard.gate),
                    style = GymMono.Small,
                    color = GymColors.OnSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            StandardGateBadge(gate = standard.gate)
            Icon(
                imageVector = GymIcons.ChevronRight,
                contentDescription = null,
                tint = GymColors.OnSurfaceVariant,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@Composable
private fun StandardDetail(
    standard: BundledStandard,
    busy: Boolean,
    progress: Float,
    status: String,
    output: CustomWorkoutOutput?,
    onPickVideo: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(GymColors.Background)
            .verticalScroll(rememberScrollState())
            .statusBarsPadding()
            .padding(horizontal = GymTokens.Spacing.ScreenPadding)
            .padding(top = 12.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(GymTokens.Size.MinTouchTarget)
                    .clip(CircleShape)
                    .clickable(enabled = !busy, onClick = onBack)
                    .semantics { role = Role.Button },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = GymIcons.ArrowBack,
                    contentDescription = "Back to standards",
                    tint = GymColors.OnSurface,
                    modifier = Modifier.size(22.dp)
                )
            }
            Spacer(Modifier.width(4.dp))
            Text(
                text = standard.name,
                style = MaterialTheme.typography.headlineLarge,
                color = GymColors.OnSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            StandardGateBadge(gate = standard.gate)
            Text(
                text = "${standard.refClipCount} ref clips · " +
                    "${standard.refRepCount} ref reps" +
                    (standard.qualityScore?.let {
                        String.format(Locale.US, " · quality %.0f", it)
                    } ?: ""),
                style = GymMono.Small,
                color = GymColors.OnSurfaceVariant
            )
        }
        Text(
            text = standard.fullCheckExplanation(),
            style = MaterialTheme.typography.bodyMedium,
            color = GymColors.OnSurfaceVariant
        )

        GymCard(containerColor = GymColors.SurfaceContainerLow) {
            SectionHeader(title = "Film it like this")
            Text(
                text = cameraGuidance(standard.cameraView),
                style = MaterialTheme.typography.bodyMedium,
                color = GymColors.OnSurface
            )
            Text(
                text = "Whole body in frame, phone still, 3–8 clean reps. " +
                    "The camera view must match the reference — a " +
                    "${cameraViewLabel(standard.cameraView).lowercase(Locale.US)}-view " +
                    "reference cannot judge a clip filmed from another angle.",
                style = MaterialTheme.typography.bodyMedium,
                color = GymColors.OnSurfaceVariant
            )
        }

        GymPrimaryButton(
            text = if (busy) "Comparing..." else "Upload set video",
            icon = GymIcons.VideoLibrary,
            onClick = onPickVideo,
            enabled = !busy,
            modifier = Modifier.fillMaxWidth()
        )
        if (busy) {
            LinearProgressIndicator(
                progress = { progress.coerceIn(0.02f, 1f) },
                color = GymColors.Primary,
                trackColor = GymColors.SurfaceContainerHighest,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(4.dp)
                    .clip(CircleShape)
            )
        }
        if (status.isNotBlank()) {
            Text(
                text = status,
                style = MaterialTheme.typography.bodyMedium,
                color = GymColors.OnSurfaceVariant
            )
        }

        output?.let { out ->
            StandardResult(standard = standard, dtw = out.dtw)
            val report = remember(out, standard) {
                val matches = out.dtw.view == standard.cameraView
                VideoBenchmarkRunner.standardResult(
                    out.dtw, standard.catalogSlug ?: standard.baseExerciseId, standard.name,
                    standard, matches, standard.cameraView,
                    if (standard.gate == StandardGate.A_CUE_READY && matches) AnalysisTypes.FULL
                    else AnalysisTypes.RANGE_TEMPO,
                    out.dtw.calibration?.heightCm ?: 0.0
                )
            }
            CoachingDataExport(out.recording, report, out.benchmark, standard.catalogSlug)
        }
    }
}

@Composable
private fun StandardResult(
    standard: BundledStandard,
    dtw: DtwAnalysisResult
) {
    val viewMismatch = !dtw.view.equals(standard.cameraView, ignoreCase = true) &&
        dtw.view.isNotBlank() && standard.cameraView.isNotBlank()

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
                    text = standard.name,
                    style = MaterialTheme.typography.headlineLarge,
                    color = GymColors.OnSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${dtw.reps.size} reps compared · " +
                        "${cameraViewLabel(dtw.view)} view",
                    style = GymMono.Small,
                    color = GymColors.OnSurfaceVariant
                )
                // Generic rep count with honesty gating: partial and
                // uncertain reps are named, never silently added.
                dtw.repCount?.let { repCount ->
                    Text(
                        text = com.evertrail.gymcoach.reference.StandardRepCounter
                            .describe(repCount),
                        style = GymMono.Small,
                        color = GymColors.OnSurfaceVariant
                    )
                }
            }
            // Only gate A earns a headline score; thinner references
            // must not present a precise-looking number.
            if (standard.gate == StandardGate.A_CUE_READY && !viewMismatch) {
                ScoreRing(score = dtw.setScore, size = 60.dp, strokeWidth = 5.dp)
            }
        }

        if (viewMismatch) {
            StatusBanner(
                text = "This clip looks ${cameraViewLabel(dtw.view).lowercase(Locale.US)}-view " +
                    "but the reference is ${cameraViewLabel(standard.cameraView).lowercase(Locale.US)}-view. " +
                    "Treat the comparison as unreliable and re-film from the " +
                    "${cameraViewLabel(standard.cameraView).lowercase(Locale.US)}.",
                title = "Camera view mismatch",
                tone = BannerTone.WARNING,
                icon = GymIcons.Warning
            )
        }

        when (if (viewMismatch && standard.gate == StandardGate.A_CUE_READY) StandardGate.B_LIMITED else standard.gate) {
            StandardGate.A_CUE_READY -> {
                ZScoreTraitBars(
                    traits = dtw.traitComparisons,
                    rmsZScore = dtw.rmsZScore
                )
                dtw.topRepeatedFix?.let { fix ->
                    StatusBanner(
                        text = fix,
                        title = "Fix first",
                        tone = BannerTone.WARNING,
                        icon = GymIcons.Warning
                    )
                }
            }
            StandardGate.B_LIMITED -> {
                Text(
                    text = "How your set differed from the reference. " +
                        "This reference is too thin for confident fault " +
                        "cues, so read these as differences, not errors.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = GymColors.OnSurfaceVariant
                )
                RomDiffList(dtw = dtw)
                if (!standard.suppressTempo) {
                    TempoSummary(standard = standard, dtw = dtw)
                }
            }
            StandardGate.C_LIMITED -> {
                StatusBanner(
                    text = "Lower-confidence reference: range-of-motion " +
                        "feedback only. No score, tempo, or fault claims " +
                        "are made from this standard.",
                    tone = BannerTone.NEUTRAL,
                    icon = GymIcons.Lock
                )
                RomDiffList(dtw = dtw)
            }
        }

        dtw.notMeasured.forEach { nm ->
            Text(
                text = "• Not measured: ${nm.label} (${nm.reason})",
                style = MaterialTheme.typography.labelSmall,
                color = GymColors.OnSurfaceVariant
            )
        }
        dtw.warnings.forEach { warning ->
            StatusBanner(
                text = warning,
                tone = BannerTone.WARNING,
                icon = GymIcons.Warning
            )
        }
    }
}

/** Largest per-phase angle differences vs the reference, plain wording. */
@Composable
private fun RomDiffList(dtw: DtwAnalysisResult) {
    val diffs = remember(dtw) {
        dtw.reps.flatMap { it.keyDiffs }
            .groupBy { "${it.joint}_${it.phase}" }
            .values
            .map { group -> group.maxBy { abs(it.diffDeg) } }
            .sortedByDescending { abs(it.diffDeg) }
            .take(4)
    }
    if (diffs.isEmpty()) {
        Text(
            text = "No measurable angle differences in this clip.",
            style = MaterialTheme.typography.bodyMedium,
            color = GymColors.OnSurfaceVariant
        )
        return
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SectionHeader(title = "Range vs reference")
        diffs.forEach { kd ->
            val sign = if (kd.diffDeg >= 0) "+" else ""
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "${kd.joint.replace('_', ' ')
                        .replaceFirstChar { it.uppercaseChar() }} " +
                        "@ ${kd.phase.replace('_', ' ')}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = GymColors.OnSurface,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = String.format(
                        Locale.US,
                        "%.0f° vs ref %.0f° (%s%.0f°)",
                        kd.userDeg,
                        kd.refDeg,
                        sign,
                        kd.diffDeg
                    ),
                    style = GymMono.Small,
                    color = GymColors.OnSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun TempoSummary(
    standard: BundledStandard,
    dtw: DtwAnalysisResult
) {
    if (dtw.reps.isEmpty()) return
    val liftAvg = dtw.reps.map { it.liftS }.average()
    val lowerAvg = dtw.reps.map { it.lowerS }.average()
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        SectionHeader(title = "Tempo vs reference")
        Text(
            text = String.format(
                Locale.US,
                "You: %.1fs up / %.1fs down · Reference: %.1fs up / %.1fs down",
                liftAvg,
                lowerAvg,
                standard.template.avgLiftS,
                standard.template.avgLowerS
            ),
            style = GymMono.Small,
            color = GymColors.OnSurfaceVariant
        )
    }
}

private fun cameraViewLabel(view: String): String =
    view.replace('_', ' ')
        .replaceFirstChar { it.uppercaseChar() }
        .ifBlank { "Unknown" }

private fun cameraGuidance(view: String): String = when (view.lowercase(Locale.US)) {
    "front" ->
        "Film from the front, facing the camera, far enough back that " +
            "head to feet stay in frame for every rep."
    "side" ->
        "Film from the side, camera at about hip height, far enough " +
            "back that head to feet stay in frame for every rep."
    "diagonal" ->
        "Film from a diagonal (about 45° between front and side), far " +
            "enough back that head to feet stay in frame for every rep. " +
            "This reference only judges diagonal clips — for a front or " +
            "side clip, pick that view's standard instead."
    else ->
        "Film from the ${cameraViewLabel(view).lowercase(Locale.US)}, " +
            "far enough back that head to feet stay in frame for every rep."
}
