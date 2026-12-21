package com.evertrail.gymcoach.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.evertrail.gymcoach.data.RoutineEntity
import com.evertrail.gymcoach.data.SetEntryEntity
import com.evertrail.gymcoach.domain.LoggingMath
import com.evertrail.gymcoach.feature.workout.ActiveExerciseUi
import com.evertrail.gymcoach.feature.workout.ActiveWorkoutUiState
import com.evertrail.gymcoach.feature.workout.ActiveWorkoutViewModel
import com.evertrail.gymcoach.feature.workout.RestTimerState
import com.evertrail.gymcoach.feature.workout.WorkoutSummaryUi
import com.evertrail.gymcoach.ui.components.GymCard
import com.evertrail.gymcoach.ui.components.GymIcons
import com.evertrail.gymcoach.ui.components.scoreAccentColor
import com.evertrail.gymcoach.ui.components.GymPrimaryButton
import com.evertrail.gymcoach.ui.components.GymSecondaryButton
import com.evertrail.gymcoach.ui.theme.GymColors
import com.evertrail.gymcoach.ui.theme.GymMono
import com.evertrail.gymcoach.ui.theme.tabular
import java.util.Locale

/**
 * Active workout logging (Batch 2). With no workout in progress this is
 * the start screen (empty workout or a routine/template); with one, it
 * is the logging surface: exercise cards with big-tap set rows, plate
 * hints, and the rest timer bar. State lives in
 * [ActiveWorkoutViewModel] backed by Room, so leaving and returning
 * (or process death) restores the workout.
 *
 * [onFinished] fires after the post-finish summary is dismissed.
 *
 * Form-check integration (Batch 4): [formScores] maps a set entry id to
 * its latest form score, shown as a badge on that set row. Tier A
 * exercises offer a "Check form" action that launches either the live
 * camera or the upload flow via [onLaunchLiveFormCheck] /
 * [onLaunchUploadFormCheck] with (exerciseId, targetSetEntryId,
 * presetKey); the target set is the first incomplete set, else the last
 * set, else null when the exercise has no sets yet.
 */
@Composable
fun ActiveWorkoutScreen(
    viewModel: ActiveWorkoutViewModel,
    onFinished: () -> Unit,
    onOpenLibrary: () -> Unit,
    formScores: Map<String, Int> = emptyMap(),
    onLaunchLiveFormCheck: (exerciseId: String, setEntryId: String?, presetKey: String) -> Unit =
        { _, _, _ -> },
    onLaunchUploadFormCheck: (exerciseId: String, setEntryId: String?, presetKey: String) -> Unit =
        { _, _, _ -> }
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var showPicker by rememberSaveable { mutableStateOf(false) }
    var showDiscardConfirm by rememberSaveable { mutableStateOf(false) }
    var pendingRemove by remember { mutableStateOf<ActiveExerciseUi?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(GymColors.Background)
            .statusBarsPadding()
    ) {
        when {
            state.isLoading && state.workout == null && state.summary == null -> {
                Column(
                    modifier = Modifier.fillMaxSize(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    CircularProgressIndicator(color = GymColors.Primary)
                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = "Loading workout…",
                        style = MaterialTheme.typography.bodyMedium,
                        color = GymColors.OnSurfaceVariant
                    )
                }
            }

            state.workout == null -> StartWorkoutContent(
                state = state,
                onStartEmpty = viewModel::startEmpty,
                onStartRoutine = viewModel::startFromRoutine,
                onOpenLibrary = onOpenLibrary
            )

            else -> ActiveWorkoutContent(
                state = state,
                viewModel = viewModel,
                onAddExercise = { showPicker = true },
                onRemoveExercise = { pendingRemove = it },
                onDiscard = { showDiscardConfirm = true },
                onOpenLibrary = onOpenLibrary,
                formScores = formScores,
                onLaunchLiveFormCheck = onLaunchLiveFormCheck,
                onLaunchUploadFormCheck = onLaunchUploadFormCheck
            )
        }
    }

    if (showPicker) {
        ExercisePickerSheet(
            onDismiss = { showPicker = false },
            onPick = { exerciseId ->
                viewModel.addExercise(exerciseId)
                showPicker = false
            }
        )
    }

    if (showDiscardConfirm) {
        AlertDialog(
            onDismissRequest = { showDiscardConfirm = false },
            containerColor = GymColors.SurfaceContainer,
            title = {
                Text(
                    text = "Discard workout?",
                    style = MaterialTheme.typography.titleLarge,
                    color = GymColors.OnSurface
                )
            },
            text = {
                Text(
                    text = "This deletes the in-progress workout and its " +
                        "logged sets. This cannot be undone.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = GymColors.OnSurfaceVariant
                )
            },
            confirmButton = {
                GymPrimaryButton(
                    text = "Discard",
                    onClick = {
                        showDiscardConfirm = false
                        viewModel.discard()
                    },
                    containerColor = GymColors.Error,
                    contentColor = GymColors.OnError
                )
            },
            dismissButton = {
                GymSecondaryButton(
                    text = "Keep going",
                    onClick = { showDiscardConfirm = false }
                )
            }
        )
    }

    pendingRemove?.let { active ->
        AlertDialog(
            onDismissRequest = { pendingRemove = null },
            containerColor = GymColors.SurfaceContainer,
            title = {
                Text(
                    text = "Remove ${active.displayName}?",
                    style = MaterialTheme.typography.titleLarge,
                    color = GymColors.OnSurface
                )
            },
            text = {
                Text(
                    text = "Its logged sets in this workout will be deleted.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = GymColors.OnSurfaceVariant
                )
            },
            confirmButton = {
                GymPrimaryButton(
                    text = "Remove",
                    onClick = {
                        viewModel.removeExercise(active.workoutExercise.id)
                        pendingRemove = null
                    },
                    containerColor = GymColors.Error,
                    contentColor = GymColors.OnError
                )
            },
            dismissButton = {
                GymSecondaryButton(
                    text = "Cancel",
                    onClick = { pendingRemove = null }
                )
            }
        )
    }

    state.summary?.let { summary ->
        WorkoutSummaryDialog(
            summary = summary,
            onDone = {
                viewModel.dismissSummary()
                onFinished()
            }
        )
    }
}

// ---- Start screen ----

@Composable
private fun StartWorkoutContent(
    state: ActiveWorkoutUiState,
    onStartEmpty: () -> Unit,
    onStartRoutine: (RoutineEntity) -> Unit,
    onOpenLibrary: () -> Unit
) {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        contentPadding = PaddingValues(top = 20.dp, bottom = 24.dp)
    ) {
        item(key = "header") {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "Workout",
                    style = MaterialTheme.typography.headlineLarge,
                    color = GymColors.OnSurface
                )
                Text(
                    text = "Start empty, or pick a routine.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = GymColors.OnSurfaceVariant
                )
            }
        }
        item(key = "start-empty") {
            GymPrimaryButton(
                text = "Start empty workout",
                icon = GymIcons.PlayCircle,
                onClick = onStartEmpty,
                enabled = !state.isBusy,
                modifier = Modifier.fillMaxWidth()
            )
        }
        item(key = "routines-label") {
            Text(
                text = "ROUTINES",
                style = MaterialTheme.typography.labelSmall.copy(
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.8.sp
                ),
                color = GymColors.OnSurfaceVariant
            )
        }
        if (state.routines.isEmpty()) {
            item(key = "routines-empty") {
                GymCard(contentPadding = PaddingValues(20.dp)) {
                    Text(
                        text = "No routines yet",
                        style = MaterialTheme.typography.titleMedium,
                        color = GymColors.OnSurface
                    )
                    Text(
                        text = "Starter templates will appear here once " +
                            "they finish loading. You can always start an " +
                            "empty workout and add exercises as you go.",
                        style = MaterialTheme.typography.bodySmall,
                        color = GymColors.OnSurfaceVariant
                    )
                }
            }
        } else {
            items(state.routines, key = { it.id }) { routine ->
                RoutineStartCard(
                    routine = routine,
                    exerciseCount = state.routineExerciseCounts[routine.id],
                    enabled = !state.isBusy,
                    onStart = { onStartRoutine(routine) }
                )
            }
        }
        item(key = "library") {
            GymSecondaryButton(
                text = "Browse exercise library",
                icon = GymIcons.Dumbbell,
                onClick = onOpenLibrary,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
private fun RoutineStartCard(
    routine: RoutineEntity,
    exerciseCount: Int?,
    enabled: Boolean,
    onStart: () -> Unit
) {
    GymCard(
        onClick = if (enabled) onStart else null,
        contentPadding = PaddingValues(16.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = routine.name,
                    style = MaterialTheme.typography.titleMedium,
                    color = GymColors.OnSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = listOf(
                        if (routine.isTemplate) "Template" else "Routine",
                        exerciseCount?.let {
                            if (it == 1) "1 exercise" else "$it exercises"
                        } ?: ""
                    ).filter { it.isNotBlank() }.joinToString(" • "),
                    style = GymMono.Small,
                    color = GymColors.OnSurfaceVariant,
                    maxLines = 1
                )
                if (routine.notes.isNotBlank()) {
                    Text(
                        text = routine.notes,
                        style = MaterialTheme.typography.bodySmall,
                        color = GymColors.OnSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Icon(
                imageVector = GymIcons.PlayCircle,
                contentDescription = "Start ${routine.name}",
                tint = if (enabled) GymColors.Primary else GymColors.OnSurfaceVariant,
                modifier = Modifier.size(28.dp)
            )
        }
    }
}

// ---- Active workout ----

@Composable
private fun ActiveWorkoutContent(
    state: ActiveWorkoutUiState,
    viewModel: ActiveWorkoutViewModel,
    onAddExercise: () -> Unit,
    onRemoveExercise: (ActiveExerciseUi) -> Unit,
    onDiscard: () -> Unit,
    onOpenLibrary: () -> Unit,
    formScores: Map<String, Int>,
    onLaunchLiveFormCheck: (exerciseId: String, setEntryId: String?, presetKey: String) -> Unit,
    onLaunchUploadFormCheck: (exerciseId: String, setEntryId: String?, presetKey: String) -> Unit
) {
    val workout = state.workout ?: return
    // Stable A/B/C labels for superset groups, in order of appearance.
    val supersetLabels = remember(state.exercises) {
        val labels = mutableMapOf<String, String>()
        state.exercises.forEach { active ->
            val groupId = active.workoutExercise.supersetGroupId
            if (groupId != null && groupId !in labels) {
                labels[groupId] = "Superset ${'A' + labels.size}"
            }
        }
        labels
    }

    Column(modifier = Modifier.fillMaxSize()) {
        // Header: name, elapsed, discard / finish.
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(top = 16.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = workout.name.ifBlank { "Workout" },
                    style = MaterialTheme.typography.headlineMedium,
                    color = GymColors.OnSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = LoggingMath.formatDuration(state.elapsedSec),
                    style = GymMono.Medium,
                    color = GymColors.Primary
                )
            }
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(GymColors.SurfaceContainerHigh)
                    .border(1.dp, GymColors.OutlineVariant, CircleShape)
                    .clickable(enabled = !state.isBusy, onClick = onDiscard)
                    .semantics { contentDescription = "Discard workout" },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = GymIcons.Delete,
                    contentDescription = null,
                    tint = GymColors.Error,
                    modifier = Modifier.size(20.dp)
                )
            }
            GymPrimaryButton(
                text = "Finish",
                icon = GymIcons.CheckCircle,
                onClick = viewModel::finish,
                enabled = !state.isBusy
            )
        }

        if (state.rest.running) {
            RestTimerBar(
                rest = state.rest,
                onAdjust = viewModel::adjustRest,
                onSkip = viewModel::skipRest,
                modifier = Modifier.padding(horizontal = 16.dp)
            )
            Spacer(Modifier.height(10.dp))
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            contentPadding = PaddingValues(bottom = 24.dp)
        ) {
            if (state.exercises.isEmpty()) {
                item(key = "no-exercises") {
                    GymCard(contentPadding = PaddingValues(20.dp)) {
                        Text(
                            text = "No exercises yet",
                            style = MaterialTheme.typography.titleMedium,
                            color = GymColors.OnSurface
                        )
                        Text(
                            text = "Add your first exercise to start logging sets.",
                            style = MaterialTheme.typography.bodySmall,
                            color = GymColors.OnSurfaceVariant
                        )
                    }
                }
            }
            items(state.exercises, key = { it.workoutExercise.id }) { active ->
                ExerciseLogCard(
                    active = active,
                    supersetLabel = active.workoutExercise.supersetGroupId
                        ?.let { supersetLabels[it] },
                    viewModel = viewModel,
                    onRemove = { onRemoveExercise(active) },
                    formScores = formScores,
                    onLaunchLiveFormCheck = onLaunchLiveFormCheck,
                    onLaunchUploadFormCheck = onLaunchUploadFormCheck
                )
            }
            item(key = "add-exercise") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    GymPrimaryButton(
                        text = "Add exercise",
                        icon = GymIcons.Add,
                        onClick = onAddExercise,
                        modifier = Modifier.fillMaxWidth()
                    )
                    GymSecondaryButton(
                        text = "Browse exercise library",
                        icon = GymIcons.Dumbbell,
                        onClick = onOpenLibrary,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    }
}

@Composable
private fun RestTimerBar(
    rest: RestTimerState,
    onAdjust: (Int) -> Unit,
    onSkip: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(GymColors.PrimaryContainer)
            .border(1.dp, GymColors.Primary, RoundedCornerShape(16.dp))
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "REST",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.8.sp
                    ),
                    color = GymColors.OnPrimaryContainer
                )
                Text(
                    text = LoggingMath.formatDuration(rest.remainingSec.toLong()) +
                        if (rest.exerciseName.isNotBlank()) {
                            "  ·  ${rest.exerciseName}"
                        } else {
                            ""
                        },
                    style = MaterialTheme.typography.titleLarge.tabular(),
                    color = GymColors.OnPrimaryContainer,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            RestAdjustButton(label = "−15s") { onAdjust(-15) }
            RestAdjustButton(label = "+15s") { onAdjust(15) }
            RestAdjustButton(label = "Skip", onClick = onSkip)
        }
        LinearProgressIndicator(
            progress = {
                if (rest.totalSec > 0) {
                    (rest.remainingSec.toFloat() / rest.totalSec).coerceIn(0f, 1f)
                } else {
                    0f
                }
            },
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(CircleShape),
            color = GymColors.Primary,
            trackColor = GymColors.SurfaceContainerHigh
        )
    }
}

@Composable
private fun RestAdjustButton(label: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(GymColors.SurfaceContainerHigh)
            .border(1.dp, GymColors.OutlineVariant, RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = GymColors.OnSurface,
            maxLines = 1
        )
    }
}

@Composable
private fun ExerciseLogCard(
    active: ActiveExerciseUi,
    supersetLabel: String?,
    viewModel: ActiveWorkoutViewModel,
    onRemove: () -> Unit,
    formScores: Map<String, Int>,
    onLaunchLiveFormCheck: (exerciseId: String, setEntryId: String?, presetKey: String) -> Unit,
    onLaunchUploadFormCheck: (exerciseId: String, setEntryId: String?, presetKey: String) -> Unit
) {
    val exercise = active.exercise
    var showFormChoice by rememberSaveable { mutableStateOf(false) }
    // Full form scoring needs a Tier A exercise with a trainer preset;
    // anything else gets an honest unavailable note, never a fake score.
    val formPresetKey = exercise?.formPresetKey?.takeIf { it.isNotBlank() }
    val formCheckAvailable = exercise?.formTier == "A" && formPresetKey != null
    GymCard(contentPadding = PaddingValues(14.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = active.displayName,
                    style = MaterialTheme.typography.titleLarge,
                    color = GymColors.OnSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                val subtitle = listOf(
                    exercise?.let { prettyExerciseValue(it.primaryMuscle) } ?: "",
                    exercise?.let { prettyExerciseValue(it.equipment) } ?: ""
                ).filter { it.isNotBlank() }.joinToString(" • ")
                if (subtitle.isNotBlank()) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = GymColors.OnSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (supersetLabel != null) {
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(GymColors.WarningContainer)
                            .border(1.dp, GymColors.Warning, CircleShape)
                            .padding(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = supersetLabel,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = FontWeight.Bold
                            ),
                            color = GymColors.OnWarningContainer,
                            maxLines = 1
                        )
                    }
                }
            }
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onRemove)
                    .semantics {
                        contentDescription = "Remove ${active.displayName}"
                    },
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "✕",
                    style = MaterialTheme.typography.titleMedium,
                    color = GymColors.OnSurfaceVariant
                )
            }
        }

        if (active.previousSets.isNotEmpty()) {
            Text(
                text = "Last: " + active.previousSets.joinToString(", ") { set ->
                    val weight = set.weightKg?.let { formatNumber(it) } ?: "BW"
                    "$weight×${set.reps ?: "–"}"
                },
                style = GymMono.Small,
                color = GymColors.OnSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }

        plateHint(active)?.let { hint ->
            Text(
                text = hint,
                style = GymMono.Small,
                color = GymColors.Primary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }

        if (formCheckAvailable) {
            GymSecondaryButton(
                text = "Check form",
                icon = GymIcons.Videocam,
                onClick = { showFormChoice = true },
                modifier = Modifier.fillMaxWidth()
            )
        } else if (exercise != null) {
            Text(
                text = if (exercise.formTier == "B") {
                    "Form AI not available for this exercise yet — " +
                        "rep-count coming; log only for now."
                } else {
                    "Form AI not available for this exercise yet — log only."
                },
                style = MaterialTheme.typography.bodySmall,
                color = GymColors.OnSurfaceVariant
            )
        }

        // Column headers, aligned with the set rows below.
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            SetColumnHeader("Type", Modifier.width(60.dp))
            SetColumnHeader("kg", Modifier.weight(1.1f))
            SetColumnHeader("Reps", Modifier.weight(0.9f))
            SetColumnHeader("RPE", Modifier.weight(0.9f))
            SetColumnHeader("Done", Modifier.width(52.dp))
            Spacer(Modifier.width(44.dp))
        }

        active.sets.forEach { set ->
            SetRow(
                set = set,
                exerciseName = active.displayName,
                formScore = formScores[set.id],
                onCycleType = { viewModel.cycleSetType(set) },
                onWeightChange = { viewModel.updateWeight(set, it) },
                onRepsChange = { viewModel.updateReps(set, it) },
                onRpeChange = { viewModel.updateRpe(set, it) },
                onToggleComplete = { viewModel.toggleComplete(set) },
                onDelete = { viewModel.deleteSet(set.id) }
            )
        }

        GymSecondaryButton(
            text = "Add set",
            icon = GymIcons.Add,
            onClick = { viewModel.addSet(active.workoutExercise.id) },
            modifier = Modifier.fillMaxWidth()
        )
    }

    if (showFormChoice && exercise != null && formPresetKey != null) {
        // Attach the analysis to the set being worked on: the first
        // incomplete set, else the last set, else no set yet.
        val targetSetId = (active.sets.firstOrNull { it.completedAt == null }
            ?: active.sets.lastOrNull())?.id
        AlertDialog(
            onDismissRequest = { showFormChoice = false },
            containerColor = GymColors.SurfaceContainer,
            title = {
                Text(
                    text = "Check form",
                    style = MaterialTheme.typography.titleLarge,
                    color = GymColors.OnSurface
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Score your ${active.displayName} form with " +
                            "the camera, live or from a recorded video." +
                            if (targetSetId != null) {
                                " The score is saved against this set."
                            } else {
                                ""
                            },
                        style = MaterialTheme.typography.bodyMedium,
                        color = GymColors.OnSurfaceVariant
                    )
                    GymPrimaryButton(
                        text = "Live camera",
                        icon = GymIcons.Videocam,
                        onClick = {
                            showFormChoice = false
                            onLaunchLiveFormCheck(
                                exercise.id,
                                targetSetId,
                                formPresetKey
                            )
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                    GymSecondaryButton(
                        text = "Upload video",
                        icon = GymIcons.VideoLibrary,
                        onClick = {
                            showFormChoice = false
                            onLaunchUploadFormCheck(
                                exercise.id,
                                targetSetId,
                                formPresetKey
                            )
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                GymSecondaryButton(
                    text = "Cancel",
                    onClick = { showFormChoice = false }
                )
            }
        )
    }
}

/** Latest form score for a set, e.g. "Form 82", tinted by score band. */
@Composable
private fun FormScoreBadge(score: Int, exerciseName: String) {
    val accent = scoreAccentColor(score)
    Box(
        modifier = Modifier
            .clip(CircleShape)
            .background(GymColors.SurfaceContainerHigh)
            .border(1.dp, accent, CircleShape)
            .semantics {
                contentDescription = "Form score $score for $exerciseName set"
            }
            .padding(horizontal = 10.dp, vertical = 4.dp)
    ) {
        Text(
            text = "Form $score",
            style = MaterialTheme.typography.labelSmall.copy(
                fontWeight = FontWeight.Bold
            ),
            color = accent,
            maxLines = 1
        )
    }
}

@Composable
private fun SetColumnHeader(label: String, modifier: Modifier = Modifier) {
    Text(
        text = label.uppercase(),
        style = MaterialTheme.typography.labelSmall.copy(
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.6.sp
        ),
        color = GymColors.OnSurfaceVariant,
        textAlign = TextAlign.Center,
        maxLines = 1,
        modifier = modifier
    )
}

@Composable
private fun SetRow(
    set: SetEntryEntity,
    exerciseName: String,
    formScore: Int?,
    onCycleType: () -> Unit,
    onWeightChange: (Double?) -> Unit,
    onRepsChange: (Int?) -> Unit,
    onRpeChange: (Double?) -> Unit,
    onToggleComplete: () -> Unit,
    onDelete: () -> Unit
) {
    val completed = set.completedAt != null
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(
                    if (completed) {
                        GymColors.SuccessContainer.copy(alpha = 0.55f)
                    } else {
                        Color.Transparent
                    }
                )
                .padding(vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            SetTypeChip(
                setType = set.setType,
                onClick = onCycleType,
                modifier = Modifier.width(60.dp)
            )
            SetNumberField(
                resetKey = "${set.id}-weight",
                initialText = set.weightKg?.let { formatNumber(it) } ?: "",
                placeholder = "kg",
                decimal = true,
                contentDescription = "Weight in kg for $exerciseName set",
                onCommit = { text -> onWeightChange(text.toDoubleOrNull()) },
                modifier = Modifier.weight(1.1f)
            )
            SetNumberField(
                resetKey = "${set.id}-reps",
                initialText = set.reps?.toString() ?: "",
                placeholder = "reps",
                decimal = false,
                contentDescription = "Reps for $exerciseName set",
                onCommit = { text -> onRepsChange(text.toIntOrNull()) },
                modifier = Modifier.weight(0.9f)
            )
            SetNumberField(
                resetKey = "${set.id}-rpe",
                initialText = set.rpe?.let { formatNumber(it) } ?: "",
                placeholder = "RPE",
                decimal = true,
                contentDescription = "RPE for $exerciseName set",
                onCommit = { text -> onRpeChange(text.toDoubleOrNull()) },
                modifier = Modifier.weight(0.9f)
            )
            Box(
                modifier = Modifier
                    .size(52.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(
                        if (completed) GymColors.Primary else GymColors.SurfaceContainerHigh
                    )
                    .border(
                        1.dp,
                        if (completed) GymColors.Primary else GymColors.OutlineVariant,
                        RoundedCornerShape(12.dp)
                    )
                    .clickable(onClick = onToggleComplete)
                    .semantics {
                        contentDescription = if (completed) {
                            "Mark $exerciseName set not done"
                        } else {
                            "Mark $exerciseName set done"
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "✓",
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (completed) {
                        GymColors.OnPrimary
                    } else {
                        GymColors.OnSurfaceVariant
                    }
                )
            }
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onDelete)
                    .semantics {
                        contentDescription = "Delete $exerciseName set"
                    },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = GymIcons.Delete,
                    contentDescription = null,
                    tint = GymColors.OnSurfaceVariant,
                    modifier = Modifier.size(19.dp)
                )
            }
        }
        if (formScore != null) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                FormScoreBadge(score = formScore, exerciseName = exerciseName)
            }
        }
    }
}

@Composable
private fun SetTypeChip(
    setType: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val (label, background, foreground, border) = when (setType) {
        ActiveWorkoutViewModel.SET_TYPE_WARMUP -> SetTypeStyle(
            "Warm", GymColors.WarningContainer,
            GymColors.OnWarningContainer, GymColors.Warning
        )
        ActiveWorkoutViewModel.SET_TYPE_DROP -> SetTypeStyle(
            "Drop", GymColors.SurfaceContainerHighest,
            GymColors.OnSurface, GymColors.Tertiary
        )
        ActiveWorkoutViewModel.SET_TYPE_FAILURE -> SetTypeStyle(
            "Fail", GymColors.ErrorContainer,
            GymColors.OnErrorContainer, GymColors.Error
        )
        else -> SetTypeStyle(
            "Work", GymColors.PrimaryContainer,
            GymColors.OnPrimaryContainer, GymColors.Primary
        )
    }
    Box(
        modifier = modifier
            .heightIn(min = 52.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(background)
            .border(1.dp, border, RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .semantics {
                contentDescription =
                    "Set type $label. Tap to change set type."
            }
            .padding(horizontal = 4.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium.copy(
                fontWeight = FontWeight.Bold
            ),
            color = foreground,
            maxLines = 1
        )
    }
}

private data class SetTypeStyle(
    val label: String,
    val background: Color,
    val foreground: Color,
    val border: Color
)

/**
 * Numeric set input with local text state keyed by [resetKey] (set id +
 * field), so Room re-emissions never fight the user's typing. Every
 * parseable change is committed immediately; blank commits null.
 * Focusing selects the current value for fast overwrite between sets.
 */
@Composable
private fun SetNumberField(
    resetKey: String,
    initialText: String,
    placeholder: String,
    decimal: Boolean,
    contentDescription: String,
    onCommit: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var value by remember(resetKey) { mutableStateOf(TextFieldValue(initialText)) }
    var focused by remember(resetKey) { mutableStateOf(false) }

    // Follow external changes (e.g. restored state) only while not typing.
    LaunchedEffect(initialText, focused) {
        if (!focused && value.text != initialText) {
            value = TextFieldValue(initialText)
        }
    }

    BasicTextField(
        value = value,
        onValueChange = { newValue ->
            val filtered = filterNumericInput(newValue.text, decimal)
            value = if (filtered == newValue.text) {
                newValue
            } else {
                TextFieldValue(filtered, TextRange(filtered.length))
            }
            onCommit(filtered)
        },
        singleLine = true,
        keyboardOptions = KeyboardOptions(
            keyboardType = if (decimal) KeyboardType.Decimal else KeyboardType.Number,
            imeAction = ImeAction.Next
        ),
        textStyle = MaterialTheme.typography.titleMedium.tabular().copy(
            color = GymColors.OnSurface,
            textAlign = TextAlign.Center
        ),
        cursorBrush = SolidColor(GymColors.Primary),
        modifier = modifier
            .heightIn(min = 52.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(GymColors.SurfaceContainerHigh)
            .border(
                1.dp,
                if (focused) GymColors.Primary else GymColors.OutlineVariant,
                RoundedCornerShape(12.dp)
            )
            .onFocusChanged { focusState ->
                focused = focusState.isFocused
                if (focusState.isFocused && value.text.isNotEmpty()) {
                    value = value.copy(
                        selection = TextRange(0, value.text.length)
                    )
                }
            }
            .semantics { this.contentDescription = contentDescription },
        decorationBox = { innerTextField ->
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 52.dp)
                    .padding(horizontal = 4.dp, vertical = 12.dp),
                contentAlignment = Alignment.Center
            ) {
                if (value.text.isEmpty()) {
                    Text(
                        text = placeholder,
                        style = MaterialTheme.typography.bodyMedium,
                        color = GymColors.OnSurfaceVariant.copy(alpha = 0.6f),
                        textAlign = TextAlign.Center,
                        maxLines = 1
                    )
                }
                innerTextField()
            }
        }
    )
}

private fun filterNumericInput(raw: String, decimal: Boolean): String {
    val normalized = raw.replace(',', '.')
    val builder = StringBuilder()
    var dotSeen = false
    for (ch in normalized) {
        when {
            ch.isDigit() -> builder.append(ch)
            decimal && ch == '.' && !dotSeen -> {
                dotSeen = true
                builder.append(ch)
            }
        }
    }
    return builder.toString().take(8)
}

// ---- Summary ----

@Composable
private fun WorkoutSummaryDialog(
    summary: WorkoutSummaryUi,
    onDone: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDone,
        containerColor = GymColors.SurfaceContainer,
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "Workout complete",
                    style = MaterialTheme.typography.titleLarge,
                    color = GymColors.OnSurface
                )
                Text(
                    text = summary.workoutName,
                    style = MaterialTheme.typography.bodySmall,
                    color = GymColors.OnSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding(),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    SummaryStat("Duration", LoggingMath.formatDuration(summary.durationSec))
                    SummaryStat("Volume", "${formatVolume(summary.volumeKg)} kg")
                    SummaryStat("Sets", summary.totalSets.toString())
                    SummaryStat("Exercises", summary.exerciseCount.toString())
                }
                if (summary.prs.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "NEW PRS",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 0.8.sp
                            ),
                            color = GymColors.Primary
                        )
                        summary.prs.forEach { pr ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(GymColors.PrimaryContainer)
                                    .border(
                                        1.dp,
                                        GymColors.Primary,
                                        RoundedCornerShape(12.dp)
                                    )
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = "★",
                                    fontSize = 18.sp,
                                    color = GymColors.Primary
                                )
                                Text(
                                    text = pr.label,
                                    style = MaterialTheme.typography.bodyMedium.copy(
                                        fontWeight = FontWeight.SemiBold
                                    ),
                                    color = GymColors.OnPrimaryContainer,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    text = formatNumber(pr.value),
                                    style = GymMono.Medium,
                                    color = GymColors.OnPrimaryContainer
                                )
                            }
                        }
                    }
                } else {
                    Text(
                        text = "No new PRs this time — consistency wins.",
                        style = MaterialTheme.typography.bodySmall,
                        color = GymColors.OnSurfaceVariant
                    )
                }
            }
        },
        confirmButton = {
            GymPrimaryButton(
                text = "Done",
                icon = GymIcons.CheckCircle,
                onClick = onDone,
                modifier = Modifier.fillMaxWidth()
            )
        }
    )
}

@Composable
private fun SummaryStat(label: String, value: String) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium.tabular(),
            color = GymColors.OnSurface,
            maxLines = 1
        )
        Text(
            text = label.uppercase(),
            style = MaterialTheme.typography.labelSmall.copy(
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.6.sp
            ),
            color = GymColors.OnSurfaceVariant,
            maxLines = 1
        )
    }
}

// ---- Formatting helpers ----

/** "20 kg bar · plates/side: 20 + 10 + 2.5" for barbell work, else null. */
private fun plateHint(active: ActiveExerciseUi): String? {
    val equipment = active.exercise?.equipment ?: return null
    if (!equipment.equals("barbell", ignoreCase = true)) return null
    val firstWorkingWeight = active.sets
        .firstOrNull {
            it.setType == ActiveWorkoutViewModel.SET_TYPE_WORKING &&
                it.weightKg != null
        }
        ?.weightKg ?: return null
    if (firstWorkingWeight < BAR_KG) return null
    if (firstWorkingWeight == BAR_KG) return "Empty bar · ${formatNumber(BAR_KG)} kg"
    val plates = LoggingMath.plateCalculator(firstWorkingWeight)
    if (plates.isEmpty()) return null
    return "Plates/side: " +
        plates.joinToString(" + ") { formatNumber(it) } +
        " kg · ${formatNumber(BAR_KG)} kg bar"
}

private const val BAR_KG = 20.0

/** 60.0 -> "60", 62.5 -> "62.5", 2.25 -> "2.25". */
private fun formatNumber(value: Double): String {
    if (value == value.toLong().toDouble()) return value.toLong().toString()
    return String.format(Locale.US, "%.2f", value).trimEnd('0').trimEnd('.')
}

/** Grouped volume: 1240.0 -> "1,240", 462.5 -> "462.5". */
private fun formatVolume(value: Double): String =
    if (value == value.toLong().toDouble()) {
        String.format(Locale.US, "%,d", value.toLong())
    } else {
        String.format(Locale.US, "%,.1f", value)
    }
