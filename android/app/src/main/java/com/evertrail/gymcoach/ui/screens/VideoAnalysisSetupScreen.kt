package com.evertrail.gymcoach.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.ui.platform.LocalContext
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.evertrail.gymcoach.data.ExerciseEntity
import com.evertrail.gymcoach.data.catalog.ExerciseCatalog
import com.evertrail.gymcoach.reference.ExerciseCapabilities
import com.evertrail.gymcoach.reference.BundledStandard
import com.evertrail.gymcoach.reference.BundledStandards
import com.evertrail.gymcoach.reference.fullCheckExplanation
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.evertrail.gymcoach.reference.StandardGate
import com.evertrail.gymcoach.trainer.AnalysisTypes
import com.evertrail.gymcoach.trainer.PersonalReview
import com.evertrail.gymcoach.ui.components.GymGroupedCard
import com.evertrail.gymcoach.ui.components.GymIconChip
import com.evertrail.gymcoach.ui.components.GymIconCircleButton
import com.evertrail.gymcoach.ui.components.GymIcons
import com.evertrail.gymcoach.ui.components.GymPrimaryButton
import com.evertrail.gymcoach.ui.components.TrackerIcons
import com.evertrail.gymcoach.ui.theme.GymColors
import com.evertrail.gymcoach.ui.theme.GymTokens

/**
 * Values passed to [VideoAnalysisSetupScreen]'s `onAnalyze`:
 * - exerciseId: catalog exercise id (slug), e.g. "barbell-back-squat".
 * - view: [VIDEO_VIEW_SIDE] / [VIDEO_VIEW_FRONT] / [VIDEO_VIEW_DIAGONAL].
 * - analysisType: [VIDEO_ANALYSIS_FULL] / [VIDEO_ANALYSIS_RANGE_TEMPO] /
 *   [VIDEO_ANALYSIS_COUNT_REPS] / [AnalysisTypes.REVIEW].
 *
 * Rep review uses the catalog slug. For other scopes map exerciseId
 * to its catalog `formPresetKey` (squat + front view -> "squat_front")
 * and, for catalog exercises without a preset, route range/count analysis
 * through the standards comparison (DtwAligner / StandardRepCounter).
 * `view` and `analysisType` must scope what the result screen claims:
 * a range_tempo or count_reps run must never present a full form score.
 */
const val VIDEO_VIEW_SIDE = "side"
const val VIDEO_VIEW_FRONT = "front"
const val VIDEO_VIEW_DIAGONAL = "diagonal"
const val VIDEO_ANALYSIS_FULL = "full"
const val VIDEO_ANALYSIS_RANGE_TEMPO = "range_tempo"
const val VIDEO_ANALYSIS_COUNT_REPS = "count_reps"

private data class AnalysisOption(
    val type: String,
    val title: String,
    val subtitle: String
)

private val ANALYSIS_OPTIONS = listOf(
    AnalysisOption(
        VIDEO_ANALYSIS_FULL,
        "Full form check",
        "Score and fix-first cue"
    ),
    AnalysisOption(
        AnalysisTypes.REVIEW,
        "Compare my reps",
        "Compare movement and timing within this set, without a score."
    ),
    AnalysisOption(
        VIDEO_ANALYSIS_RANGE_TEMPO,
        "Range and tempo",
        "Depth and pacing only"
    ),
    AnalysisOption(
        VIDEO_ANALYSIS_COUNT_REPS,
        "Count reps only",
        "Rep count, no form score"
    )
)

/**
 * Why an analysis type is unavailable for [exercise], or null when it is
 * available. Availability comes from the exercise's real audit gate
 * ([ExerciseCapabilities.BEST_GATE_BY_CATALOG_SLUG]): full form check
 * only where the gate is A (cue-ready), range+tempo where the gate is
 * A or B, rep counting wherever a reference standard or trainer preset
 * exists. Before an exercise is selected, full is disabled.
 */
internal fun videoAnalysisUnavailableReason(
    exercise: ExerciseEntity?,
    analysisType: String,
    view: String? = null,
    standards: List<BundledStandard> = emptyList()
): String? {
    if (exercise == null) {
        return if (analysisType == VIDEO_ANALYSIS_FULL) {
            "Select an exercise first · not available for every exercise"
        } else {
            null
        }
    }
    val gate = ExerciseCapabilities.BEST_GATE_BY_CATALOG_SLUG[exercise.slug]
    val hasPreset = !exercise.formPresetKey.isNullOrBlank()
    if (analysisType == VIDEO_ANALYSIS_FULL && view != null) {
        val available = standards.filter { it.catalogSlug == exercise.slug }
        val record = available.firstOrNull { it.cameraView == view }
        if (record?.gate == StandardGate.A_CUE_READY) return null
        val fullViews = available.filter { it.gate == StandardGate.A_CUE_READY }.map { it.cameraView }
        val reason = record?.fullCheckExplanation() ?: "No full reference for the $view view."
        return reason + if (fullViews.isEmpty()) "" else " For a full check, film from the ${fullViews.joinToString(" or ")}."
    }
    return when (analysisType) {
        AnalysisTypes.REVIEW -> if (PersonalReview.movement(exercise.slug) != null) null
            else "Rep comparison is unavailable for this exercise."
        VIDEO_ANALYSIS_FULL -> when (gate) {
            StandardGate.A_CUE_READY -> null
            StandardGate.B_LIMITED ->
                "Not available for this exercise — its reference supports range and tempo only"
            StandardGate.C_LIMITED ->
                "Not available for this exercise — its reference supports basic range only"
            null -> "Not available for this exercise — no trusted reference yet"
        }
        VIDEO_ANALYSIS_RANGE_TEMPO -> when (gate) {
            StandardGate.A_CUE_READY, StandardGate.B_LIMITED -> null
            StandardGate.C_LIMITED ->
                "Not available for this exercise — its reference measures range only, not tempo"
            null -> if (hasPreset) null
            else "Not available for this exercise — no camera reference yet"
        }
        else -> if (gate != null || hasPreset) null
        else "Not available for this exercise — no camera reference yet"
    }
}

/**
 * Analyze-a-video setup, shown when auto-detect was not sure what the
 * exercise is. The user names the exercise (real catalog, searchable),
 * the camera view, and the analysis type; availability of each analysis
 * type follows the selected exercise's real gate, with the honest reason
 * shown when an option is disabled. Analyze stays disabled until an
 * exercise is selected and the chosen analysis type is available for it.
 */
@Composable
fun VideoAnalysisSetupScreen(
    onBack: () -> Unit,
    onAnalyze: (exerciseId: String, view: String, analysisType: String) -> Unit,
    modifier: Modifier = Modifier,
    // True only when opened because auto-detect was unsure; the
    // proactive Coach entry must not claim a failure happened.
    autoDetectFailed: Boolean = false
) {
    val catalog = remember { ExerciseCatalog.seedEntities(0L) }
    val context = LocalContext.current.applicationContext
    val standards by produceState<List<BundledStandard>>(emptyList(), context) {
        value = withContext(Dispatchers.IO) {
            runCatching { BundledStandards.load(context) }.getOrDefault(emptyList())
        }
    }
    // Plain remember: each open starts fresh instead of resurrecting
    // a previous video's exercise/view/type/query.
    var query by remember { mutableStateOf("") }
    var selectedId by remember { mutableStateOf<String?>(null) }
    var view by remember { mutableStateOf(VIDEO_VIEW_SIDE) }
    var analysisType by remember { mutableStateOf(VIDEO_ANALYSIS_RANGE_TEMPO) }
    // Catalog collapses once an exercise is chosen so Camera view
    // and Analysis are reachable without scrolling the whole list.
    var catalogExpanded by remember { mutableStateOf(true) }

    val selectedExercise = catalog.firstOrNull { it.id == selectedId }
    val filtered = remember(query, catalog) {
        val q = query.trim().lowercase()
        if (q.isEmpty()) catalog
        else catalog.filter {
            it.name.lowercase().contains(q) ||
                it.aliases.lowercase().contains(q) ||
                it.primaryMuscle.lowercase().contains(q) ||
                it.equipment.lowercase().contains(q)
        }
    }
    // Grouped cards per chunk, as in the library/picker.
    val filteredChunks = remember(filtered) {
        filtered.chunked(EXERCISE_CHUNK_SIZE)
    }
    val analyzeEnabled = selectedExercise != null &&
        videoAnalysisUnavailableReason(selectedExercise, analysisType, view, standards) == null

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(GymColors.Background)
    ) {
        // Fixed header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            GymIconCircleButton(
                icon = GymIcons.ArrowBack,
                contentDescription = "Back",
                onClick = onBack,
                size = 48.dp,
                containerColor = GymColors.Background
            )
            Text(
                text = "Analyze a video",
                style = MaterialTheme.typography.titleLarge,
                color = GymColors.OnSurface
            )
        }

        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = GymTokens.Spacing.ScreenPadding),
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            item {
                // Specific auto-detect banner: what happened, what
                // to do, as a grouped card with a camera chip.
                GymGroupedCard {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        GymIconChip(icon = GymIcons.Videocam)
                        Text(
                            text = if (autoDetectFailed) {
                                "Auto-detect was not sure what this exercise is. " +
                                    "Tell us, so the analysis is accurate."
                            } else {
                                "Tell us the exercise, camera view and analysis " +
                                    "type, so the analysis is accurate."
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = GymColors.OnSurface,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Exercise",
                        style = MaterialTheme.typography.titleMedium,
                        color = GymColors.OnSurfaceVariant
                    )
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it; catalogExpanded = true },
                        placeholder = {
                            Text(
                                text = selectedExercise?.name ?: "Select exercise",
                                color = GymColors.OnSurfaceVariant
                            )
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(16.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = GymColors.SurfaceContainer,
                            unfocusedContainerColor = GymColors.SurfaceContainer,
                            focusedBorderColor = GymColors.Outline,
                            unfocusedBorderColor = GymColors.OutlineVariant,
                            focusedTextColor = GymColors.OnSurface,
                            unfocusedTextColor = GymColors.OnSurface,
                            cursorColor = GymColors.OnSurface
                        ),
                        trailingIcon = if (query.isNotEmpty()) {
                            {
                                Box(
                                    modifier = Modifier
                                        .size(48.dp)
                                        .clip(CircleShape)
                                        .clickable { query = "" }
                                        .semantics { contentDescription = "Clear search" },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = TrackerIcons.Close,
                                        contentDescription = null,
                                        tint = GymColors.OnSurfaceVariant,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        } else null,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            if (!catalogExpanded && selectedExercise != null) {
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 56.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(GymColors.SurfaceContainer)
                            .border(1.dp, GymColors.Primary, RoundedCornerShape(16.dp))
                            .clickable { catalogExpanded = true }
                            .semantics {
                                contentDescription =
                                    "Selected exercise ${selectedExercise.name}. " +
                                        "Tap to change"
                            }
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        GymIconChip(icon = GymIcons.Dumbbell)
                        Text(
                            text = selectedExercise.name,
                            style = MaterialTheme.typography.bodyLarge,
                            color = GymColors.OnSurface,
                            modifier = Modifier.weight(1f)
                        )
                        Icon(
                            imageVector = TrackerIcons.Check,
                            contentDescription = null,
                            tint = GymColors.Primary,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = "Change",
                            style = MaterialTheme.typography.labelLarge,
                            color = GymColors.OnSurfaceVariant
                        )
                    }
                }
            }
            if (catalogExpanded && filtered.isEmpty()) {
                item {
                    Text(
                        text = "No exercises match \"$query\".",
                        style = MaterialTheme.typography.bodyMedium,
                        color = GymColors.OnSurfaceVariant
                    )
                }
            }
            if (catalogExpanded) itemsIndexed(
                filteredChunks,
                key = { _, chunk -> chunk.first().id }
            ) { _, chunk ->
                GymGroupedCard {
                chunk.forEachIndexed { index, exercise ->
                val isSelected = exercise.id == selectedId
                val capability = ExerciseCapabilities.forCatalogExercise(
                    exercise.slug, exercise.formPresetKey
                )
                if (index > 0) {
                    HorizontalDivider(
                        thickness = 1.dp, color = GymColors.OutlineVariant
                    )
                }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                            .heightIn(min = 56.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(
                                if (isSelected) GymColors.SurfaceContainerHigh
                                else androidx.compose.ui.graphics.Color.Transparent
                            )
                            .border(
                                1.dp,
                                if (isSelected) GymColors.Primary
                                else androidx.compose.ui.graphics.Color.Transparent,
                                RoundedCornerShape(12.dp)
                            )
                            .clickable {
                                selectedId = exercise.id
                                catalogExpanded = false
                                query = ""
                                // Keep the chosen analysis honest for the
                                // new exercise: fall back to the strongest
                                // type its gate actually supports.
                                if (videoAnalysisUnavailableReason(exercise, analysisType, view, standards) != null) {
                                    analysisType = ANALYSIS_OPTIONS.firstOrNull {
                                        videoAnalysisUnavailableReason(exercise, it.type, view, standards) == null
                                    }?.type ?: VIDEO_ANALYSIS_COUNT_REPS
                                }
                            }
                            .semantics {
                                role = Role.RadioButton
                                selected = isSelected
                                stateDescription = if (isSelected) "Selected" else "Not selected"
                            }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        GymIconChip(icon = GymIcons.Dumbbell)
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = exercise.name,
                                style = MaterialTheme.typography.bodyLarge,
                                color = GymColors.OnSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = if (PersonalReview.movement(exercise.slug) != null &&
                                    exercise.slug in ExerciseCapabilities.BEST_GATE_BY_CATALOG_SLUG)
                                    "${capability.label} · Rep comparison" else capability.label,
                                style = MaterialTheme.typography.bodySmall,
                                color = GymColors.Muted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (isSelected) {
                            Icon(
                                imageVector = TrackerIcons.Check,
                                contentDescription = null,
                                tint = GymColors.Primary,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
                }
            }

            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Camera view",
                        style = MaterialTheme.typography.titleMedium,
                        color = GymColors.OnSurfaceVariant
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(GymColors.SurfaceContainer)
                            .border(1.dp, GymColors.OutlineVariant, RoundedCornerShape(16.dp))
                            .padding(4.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        listOf(
                            VIDEO_VIEW_SIDE to "Side",
                            VIDEO_VIEW_FRONT to "Front",
                            VIDEO_VIEW_DIAGONAL to "Diagonal"
                        ).forEach { (value, label) ->
                            val isSelected = view == value
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(
                                        if (isSelected) GymColors.SurfaceContainerHighest
                                        else GymColors.SurfaceContainer
                                    )
                                    .border(
                                        1.dp,
                                        if (isSelected) GymColors.Primary
                                        else androidx.compose.ui.graphics.Color.Transparent,
                                        RoundedCornerShape(12.dp)
                                    )
                                    .clickable { view = value }
                                    .semantics {
                                        role = Role.RadioButton
                                        selected = isSelected
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = if (isSelected) GymColors.OnSurface
                                    else GymColors.OnSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }

            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Analysis",
                        style = MaterialTheme.typography.titleMedium,
                        color = GymColors.OnSurfaceVariant
                    )
                    Text(
                        text = "A, B and C rate the reference footage for each view. You can save coaching data from any result.",
                        style = MaterialTheme.typography.bodySmall,
                        color = GymColors.OnSurfaceVariant
                    )
                    GymGroupedCard {
                    ANALYSIS_OPTIONS.filter {
                        it.type != AnalysisTypes.REVIEW || PersonalReview.movement(selectedExercise?.slug) != null
                    }.forEachIndexed { index, option ->
                        val reason = videoAnalysisUnavailableReason(selectedExercise, option.type, view, standards)
                        val enabled = reason == null
                        val isSelected = analysisType == option.type
                        if (index > 0) {
                            HorizontalDivider(
                                thickness = 1.dp, color = GymColors.OutlineVariant
                            )
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                                .heightIn(min = 56.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(
                                    if (isSelected && enabled) {
                                        GymColors.SurfaceContainerHigh
                                    } else {
                                        androidx.compose.ui.graphics.Color.Transparent
                                    }
                                )
                                .border(
                                    1.dp,
                                    if (isSelected && enabled) GymColors.Primary
                                    else androidx.compose.ui.graphics.Color.Transparent,
                                    RoundedCornerShape(12.dp)
                                )
                                .clickable(enabled = enabled) { analysisType = option.type }
                                .semantics {
                                    role = Role.RadioButton
                                    selected = isSelected
                                    stateDescription = when {
                                        !enabled -> "Unavailable. $reason"
                                        isSelected -> "Selected"
                                        else -> "Not selected"
                                    }
                                }
                                .padding(horizontal = 12.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            GymIconChip(
                                icon = when (option.type) {
                                    VIDEO_ANALYSIS_FULL -> GymIcons.Videocam
                                    VIDEO_ANALYSIS_RANGE_TEMPO -> GymIcons.Timer
                                    else -> GymIcons.Repeat
                                }
                            )
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    text = option.title,
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = if (enabled) GymColors.OnSurface
                                    else GymColors.Muted
                                )
                                Text(
                                    text = if (option.type == VIDEO_ANALYSIS_FULL && reason == null)
                                        "A · This view supports a score and a priority cue."
                                    else if (option.type == AnalysisTypes.REVIEW && selectedExercise != null)
                                        option.subtitle + " " + PersonalReview.setupTip(selectedExercise.slug)
                                    else reason ?: option.subtitle,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = GymColors.Muted
                                )
                            }
                            // Quiet radio: volt ring + check only
                            // for the selected, available option.
                            Box(
                                modifier = Modifier
                                    .size(24.dp)
                                    .clip(CircleShape)
                                    .border(
                                        2.dp,
                                        when {
                                            isSelected && enabled -> GymColors.Primary
                                            enabled -> GymColors.Outline
                                            else -> GymColors.OutlineVariant
                                        },
                                        CircleShape
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                if (isSelected && enabled) {
                                    Icon(
                                        imageVector = TrackerIcons.Check,
                                        contentDescription = null,
                                        tint = GymColors.Primary,
                                        modifier = Modifier.size(14.dp)
                                    )
                                }
                            }
                        }
                    }
                    }
                    if (selectedExercise != null && !analyzeEnabled) {
                        Text(
                            text = if (analysisType == VIDEO_ANALYSIS_FULL)
                                "Select an available analysis or change the camera view to match your video."
                            else "Choose an available analysis or another exercise.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = GymColors.OnSurfaceVariant,
                            modifier = Modifier.padding(top = 4.dp)
                        )
                    }
                }
            }

            item { Spacer(Modifier.height(4.dp)) }
        }

        // Sticky Analyze footer, disabled until an exercise is selected.
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(GymColors.Background)
                .navigationBarsPadding()
                .padding(horizontal = GymTokens.Spacing.ScreenPadding, vertical = 12.dp)
        ) {
            GymPrimaryButton(
                text = "Analyze",
                onClick = {
                    selectedExercise?.let { onAnalyze(it.id, view, analysisType) }
                },
                enabled = analyzeEnabled,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 56.dp)
            )
        }
    }
}
