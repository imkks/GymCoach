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
import androidx.compose.foundation.lazy.items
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
import com.evertrail.gymcoach.reference.StandardGate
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
 *   [VIDEO_ANALYSIS_COUNT_REPS].
 *
 * Pipeline hook (coordinator): `VideoBenchmarkRunner.run` currently takes
 * only a trainer preset key or "auto", so the caller must map exerciseId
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
    analysisType: String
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
    return when (analysisType) {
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
    modifier: Modifier = Modifier
) {
    val catalog = remember { ExerciseCatalog.seedEntities(0L) }
    var query by rememberSaveable { mutableStateOf("") }
    var selectedId by rememberSaveable { mutableStateOf<String?>(null) }
    var view by rememberSaveable { mutableStateOf(VIDEO_VIEW_SIDE) }
    var analysisType by rememberSaveable { mutableStateOf(VIDEO_ANALYSIS_RANGE_TEMPO) }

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
    val analyzeEnabled = selectedExercise != null &&
        videoAnalysisUnavailableReason(selectedExercise, analysisType) == null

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
                // Specific auto-detect banner: what happened, what to do.
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(GymColors.SurfaceContainer)
                        .padding(16.dp)
                ) {
                    Text(
                        text = "Auto-detect was not sure what this exercise is. " +
                            "Tell us, so the analysis is accurate.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = GymColors.OnSurface
                    )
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
                        onValueChange = { query = it },
                        placeholder = {
                            Text(
                                text = selectedExercise?.name ?: "Select exercise",
                                color = GymColors.OnSurfaceVariant
                            )
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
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

            if (filtered.isEmpty()) {
                item {
                    Text(
                        text = "No exercises match \"$query\".",
                        style = MaterialTheme.typography.bodyMedium,
                        color = GymColors.OnSurfaceVariant
                    )
                }
            }
            items(filtered, key = { it.id }) { exercise ->
                val isSelected = exercise.id == selectedId
                val capability = ExerciseCapabilities.forCatalogExercise(
                    exercise.slug, exercise.formPresetKey
                )
                Column {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 56.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(
                                if (isSelected) GymColors.SurfaceContainerHigh
                                else GymColors.Background
                            )
                            .clickable {
                                selectedId = exercise.id
                                // Keep the chosen analysis honest for the
                                // new exercise: fall back to the strongest
                                // type its gate actually supports.
                                if (videoAnalysisUnavailableReason(exercise, analysisType) != null) {
                                    analysisType = ANALYSIS_OPTIONS.firstOrNull {
                                        videoAnalysisUnavailableReason(exercise, it.type) == null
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
                                text = capability.label,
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
                    HorizontalDivider(thickness = 1.dp, color = GymColors.OutlineVariant)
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
                            .clip(RoundedCornerShape(12.dp))
                            .background(GymColors.SurfaceContainer)
                            .border(1.dp, GymColors.OutlineVariant, RoundedCornerShape(12.dp))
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
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(
                                        if (isSelected) GymColors.SurfaceContainerHighest
                                        else GymColors.SurfaceContainer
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
                Column {
                    Text(
                        text = "Analysis",
                        style = MaterialTheme.typography.titleMedium,
                        color = GymColors.OnSurfaceVariant,
                        modifier = Modifier.padding(bottom = 4.dp)
                    )
                    ANALYSIS_OPTIONS.forEach { option ->
                        val reason = videoAnalysisUnavailableReason(selectedExercise, option.type)
                        val enabled = reason == null
                        val isSelected = analysisType == option.type
                        HorizontalDivider(thickness = 1.dp, color = GymColors.OutlineVariant)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 56.dp)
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
                                .padding(vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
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
                                    text = reason ?: option.subtitle,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = GymColors.Muted
                                )
                            }
                            // Quiet radio: volt only for the selected dot.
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
                                    Box(
                                        modifier = Modifier
                                            .size(12.dp)
                                            .clip(CircleShape)
                                            .background(GymColors.Primary)
                                    )
                                }
                            }
                        }
                    }
                    HorizontalDivider(thickness = 1.dp, color = GymColors.OutlineVariant)
                    if (selectedExercise != null && !analyzeEnabled) {
                        Text(
                            text = "Camera analysis isn't available for ${selectedExercise.name} yet. " +
                                "Pick another exercise, or log the set instead.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = GymColors.OnSurfaceVariant,
                            modifier = Modifier.padding(top = 12.dp)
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
