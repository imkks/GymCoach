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
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.evertrail.gymcoach.data.RoutineEntity
import com.evertrail.gymcoach.data.SetEntryEntity
import com.evertrail.gymcoach.domain.Calculators
import com.evertrail.gymcoach.domain.LoggingMath
import com.evertrail.gymcoach.feature.workout.ActiveExerciseUi
import com.evertrail.gymcoach.feature.workout.ActiveWorkoutUiState
import com.evertrail.gymcoach.feature.workout.ActiveWorkoutViewModel
import com.evertrail.gymcoach.feature.workout.RestTimerState
import com.evertrail.gymcoach.feature.workout.WorkoutSummaryUi
import com.evertrail.gymcoach.ui.components.GymIcons
import com.evertrail.gymcoach.ui.components.GymMenuAction
import com.evertrail.gymcoach.ui.components.GymOverflowButton
import com.evertrail.gymcoach.ui.components.TrackerIcons
import com.evertrail.gymcoach.ui.components.GymPrimaryButton
import com.evertrail.gymcoach.ui.components.GymSecondaryButton
import com.evertrail.gymcoach.ui.components.GymSetTypeChip
import com.evertrail.gymcoach.ui.components.StatBlock
import com.evertrail.gymcoach.ui.components.scoreAccentColor
import com.evertrail.gymcoach.ui.theme.GymColors
import com.evertrail.gymcoach.ui.theme.GymMono
import com.evertrail.gymcoach.ui.theme.GymTokens
import com.evertrail.gymcoach.ui.theme.tabular
import java.util.Locale

/**
 * Active workout logging, final design. With no workout in progress
 * this is the start screen (empty workout or a routine/template);
 * with one, it is the logging surface: fixed header (name + elapsed,
 * overflow), rest timer strip sticky under the header, scrolling
 * flat exercise sections with big-tap set rows (previous performance
 * ghosted into empty fields), collapsed exercises as one-line
 * "0 / 3 sets" rows, and Finish workout as the sticky thumb-zone
 * primary above the bottom nav. State lives in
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
        { _, _, _ -> },
    onLaunchStandardCheck: (standardBaseId: String) -> Unit = {}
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
                formScores = formScores,
                onLaunchLiveFormCheck = onLaunchLiveFormCheck,
                onLaunchUploadFormCheck = onLaunchUploadFormCheck,
                onLaunchStandardCheck = onLaunchStandardCheck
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
            .padding(horizontal = 20.dp),
        contentPadding = PaddingValues(top = 20.dp, bottom = 32.dp)
    ) {
        item(key = "header") {
            Column(
                verticalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.padding(bottom = 16.dp)
            ) {
                Text(
                    text = "Workout",
                    style = MaterialTheme.typography.displayMedium,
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
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 60.dp)
            )
        }
        item(key = "routines-label") {
            Text(
                text = "Routines",
                style = MaterialTheme.typography.titleMedium,
                color = GymColors.OnSurface,
                modifier = Modifier.padding(top = 24.dp, bottom = 4.dp)
            )
        }
        if (state.routines.isEmpty()) {
            item(key = "routines-empty") {
                Text(
                    text = "No routines yet — starter templates will " +
                        "appear here once they finish loading. You can " +
                        "always start an empty workout and add " +
                        "exercises as you go.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = GymColors.OnSurfaceVariant,
                    modifier = Modifier.padding(vertical = 12.dp)
                )
            }
        } else {
            items(state.routines, key = { it.id }) { routine ->
                RoutineStartRow(
                    routine = routine,
                    exerciseCount = state.routineExerciseCounts[routine.id],
                    enabled = !state.isBusy,
                    onStart = { onStartRoutine(routine) }
                )
                HorizontalDivider(
                    thickness = 1.dp,
                    color = GymColors.OutlineVariant
                )
            }
        }
        item(key = "library") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clickable(role = Role.Button, onClick = onOpenLibrary)
                    .padding(vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Browse exercise library",
                    style = MaterialTheme.typography.labelLarge,
                    color = GymColors.OnSurface
                )
            }
        }
    }
}

/** Flat routine row on the start screen; tap starts the routine. */
@Composable
private fun RoutineStartRow(
    routine: RoutineEntity,
    exerciseCount: Int?,
    enabled: Boolean,
    onStart: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .clickable(role = Role.Button, enabled = enabled, onClick = onStart)
            .semantics { contentDescription = "Start ${routine.name}" }
            .padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = routine.name,
                style = MaterialTheme.typography.titleMedium,
                color = GymColors.OnSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = listOf(
                    if (routine.isTemplate) "Starter template" else "My routine",
                    exerciseCount?.let {
                        if (it == 1) "1 exercise" else "$it exercises"
                    } ?: "",
                    routine.notes.trim()
                ).filter { it.isNotBlank() }.joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = GymColors.OnSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Icon(
            imageVector = GymIcons.PlayCircle,
            contentDescription = null,
            tint = GymColors.OnSurfaceVariant,
            modifier = Modifier.size(24.dp)
        )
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
    formScores: Map<String, Int>,
    onLaunchLiveFormCheck: (exerciseId: String, setEntryId: String?, presetKey: String) -> Unit,
    onLaunchUploadFormCheck: (exerciseId: String, setEntryId: String?, presetKey: String) -> Unit,
    onLaunchStandardCheck: (standardBaseId: String) -> Unit = {}
) {
    val workout = state.workout ?: return
    // Only one exercise expanded: by default the first with an
    // incomplete set (the current exercise, auto-advancing as sets are
    // completed); tapping a summary row pins that exercise open, and
    // collapsing the open one pins "none" until another row is tapped.
    // Keyed by workout so a new session starts from the default again.
    var expandedOverride by rememberSaveable(workout.id) {
        mutableStateOf<String?>(null)
    }
    var hasExpandedOverride by rememberSaveable(workout.id) {
        mutableStateOf(false)
    }
    val currentExerciseId = state.exercises.firstOrNull { active ->
        active.sets.isEmpty() || active.sets.any { it.completedAt == null }
    }?.workoutExercise?.id
    val expandedExerciseId = if (hasExpandedOverride) {
        expandedOverride?.takeIf { id ->
            state.exercises.any { it.workoutExercise.id == id }
        }
    } else {
        currentExerciseId
    }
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
        // Fixed header: name + elapsed inline, overflow (discard).
        // Finish is the sticky thumb-zone primary at the bottom.
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(top = 12.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = workout.name.ifBlank { "Workout" },
                style = MaterialTheme.typography.titleLarge,
                color = GymColors.OnSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false)
            )
            val totalSets = state.exercises.sumOf { it.sets.size }
            val doneSets = state.exercises.sumOf { active ->
                active.sets.count { it.completedAt != null }
            }
            Text(
                text = LoggingMath.formatDuration(state.elapsedSec) +
                    if (totalSets > 0) "  ·  $doneSets/$totalSets sets" else "",
                style = MaterialTheme.typography.bodyMedium.tabular(),
                color = GymColors.OnSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            GymOverflowButton(
                contentDescription = "Workout actions",
                containerColor = Color.Transparent,
                enabled = !state.isBusy,
                actions = listOf(
                    GymMenuAction(
                        label = "Discard workout",
                        icon = GymIcons.Delete,
                        destructive = true,
                        onClick = onDiscard
                    )
                )
            )
        }

        // Rest strip sticky under the header while resting.
        if (state.rest.running) {
            RestTimerBar(
                rest = state.rest,
                onAdjust = viewModel::adjustRest,
                onSkip = viewModel::skipRest,
                modifier = Modifier.padding(horizontal = 20.dp)
            )
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .padding(horizontal = 20.dp),
            contentPadding = PaddingValues(bottom = 16.dp)
        ) {
            if (state.exercises.isEmpty()) {
                item(key = "no-exercises") {
                    Text(
                        text = "No exercises yet. Add your first " +
                            "exercise to start logging sets.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = GymColors.OnSurfaceVariant,
                        modifier = Modifier.padding(vertical = 12.dp)
                    )
                }
            }
            items(state.exercises, key = { it.workoutExercise.id }) { active ->
                HorizontalDivider(
                    thickness = 1.dp,
                    color = GymColors.OutlineVariant
                )
                if (active.workoutExercise.id == expandedExerciseId) {
                    ExerciseLogSection(
                        active = active,
                        supersetLabel = active.workoutExercise.supersetGroupId
                            ?.let { supersetLabels[it] },
                        viewModel = viewModel,
                        onRemove = { onRemoveExercise(active) },
                        onCollapse = {
                            expandedOverride = null
                            hasExpandedOverride = true
                        },
                        formScores = formScores,
                        onLaunchLiveFormCheck = onLaunchLiveFormCheck,
                        onLaunchUploadFormCheck = onLaunchUploadFormCheck,
                        onLaunchStandardCheck = onLaunchStandardCheck
                    )
                } else {
                    ExerciseSummaryRow(
                        active = active,
                        supersetLabel = active.workoutExercise.supersetGroupId
                            ?.let { supersetLabels[it] },
                        onExpand = {
                            expandedOverride = active.workoutExercise.id
                            hasExpandedOverride = true
                        }
                    )
                }
            }
            item(key = "add-exercise") {
                HorizontalDivider(
                    thickness = 1.dp,
                    color = GymColors.OutlineVariant
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 56.dp)
                        .clickable(role = Role.Button, onClick = onAddExercise)
                        .semantics { contentDescription = "Add exercise" }
                        .padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = GymIcons.Add,
                        contentDescription = null,
                        tint = GymColors.OnSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = "Add exercise",
                        style = MaterialTheme.typography.bodyLarge,
                        color = GymColors.OnSurfaceVariant
                    )
                }
            }
        }

        // Sticky thumb-zone primary above the bottom nav.
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 16.dp)
        ) {
            GymPrimaryButton(
                text = "Finish workout",
                onClick = viewModel::finish,
                enabled = !state.isBusy,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 60.dp)
            )
        }
    }
}

/**
 * Slim rest strip under the header: huge glanceable countdown, thin
 * progress, compact text adjustments. No card border, no telemetry
 * label, no exercise name (the exercise below names it).
 */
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
            .padding(vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Huge glanceable countdown, total ghosted beside it.
            // Volt lives in the progress line, not the digits.
            Text(
                text = LoggingMath.formatDuration(rest.remainingSec.toLong()),
                style = GymTokens.Type.StatNumber,
                color = GymColors.OnSurface,
                maxLines = 1,
                modifier = Modifier.semantics {
                    contentDescription =
                        "Rest ${rest.remainingSec} seconds remaining"
                }
            )
            if (rest.totalSec > 0) {
                Text(
                    text = "/ ${LoggingMath.formatDuration(rest.totalSec.toLong())}",
                    style = GymMono.Medium,
                    color = GymColors.OnSurfaceVariant,
                    maxLines = 1
                )
            }
            Spacer(Modifier.weight(1f))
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
private fun RestAdjustButton(
    label: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Row(
        modifier = modifier
            .heightIn(min = 48.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics {
                contentDescription = when (label) {
                    "−15s" -> "Rest 15 seconds less"
                    "+15s" -> "Rest 15 seconds more"
                    else -> "Skip rest"
                }
            }
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = GymColors.OnSurface,
            maxLines = 1
        )
    }
}

/**
 * One-line summary for a collapsed exercise: name, sets done, top set.
 * Tap expands it (accordion — see ActiveWorkoutContent).
 */
@Composable
private fun ExerciseSummaryRow(
    active: ActiveExerciseUi,
    supersetLabel: String?,
    onExpand: () -> Unit
) {
    val doneCount = active.sets.count { it.completedAt != null }
    val allDone = active.sets.isNotEmpty() && doneCount == active.sets.size
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .clickable(role = Role.Button, onClick = onExpand)
            .semantics {
                contentDescription = "Expand ${active.displayName}"
                stateDescription = "Collapsed"
            }
            .padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (allDone) {
            Icon(
                imageVector = TrackerIcons.Check,
                contentDescription = null,
                tint = GymColors.OnSurfaceVariant,
                modifier = Modifier.size(20.dp)
            )
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = active.displayName,
                style = MaterialTheme.typography.titleMedium,
                color = GymColors.OnSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (supersetLabel != null) {
                Text(
                    text = supersetLabel,
                    style = MaterialTheme.typography.bodySmall,
                    color = GymColors.OnSurfaceVariant,
                    maxLines = 1
                )
            }
        }
        Text(
            text = if (active.sets.isEmpty()) {
                "No sets yet"
            } else {
                "$doneCount / ${active.sets.size} sets"
            },
            style = MaterialTheme.typography.bodyMedium.tabular(),
            color = GymColors.OnSurfaceVariant,
            maxLines = 1
        )
    }
}

/**
 * The expanded (current) exercise, flat section: name + muted
 * "Form check" text action, set rows up front with previous
 * performance ghosted into empty fields, and plate hint / warm-up /
 * RPE / set type / delete-set / remove-exercise behind the
 * "Set options" expand.
 */
@Composable
private fun ExerciseLogSection(
    active: ActiveExerciseUi,
    supersetLabel: String?,
    viewModel: ActiveWorkoutViewModel,
    onRemove: () -> Unit,
    onCollapse: () -> Unit,
    formScores: Map<String, Int>,
    onLaunchLiveFormCheck: (exerciseId: String, setEntryId: String?, presetKey: String) -> Unit,
    onLaunchUploadFormCheck: (exerciseId: String, setEntryId: String?, presetKey: String) -> Unit,
    onLaunchStandardCheck: (standardBaseId: String) -> Unit = {}
) {
    val exercise = active.exercise
    var showFormChoice by rememberSaveable { mutableStateOf(false) }
    // Capability from evidence: trainer preset (live/upload full scoring)
    // or linked reference standard (video comparison + rep counting in
    // the standards library). Neither = log only, never a fake score.
    val formPresetKey = exercise?.formPresetKey?.takeIf { it.isNotBlank() }
    val standardBaseId = exercise?.let {
        com.evertrail.gymcoach.reference.ExerciseCapabilities
            .standardBaseIdForSlug(it.slug)
    }
    val formCheckAvailable = formPresetKey != null
    val standardCheckAvailable = !formCheckAvailable && standardBaseId != null
    // Set options start open only when RPE is already logged, so logged
    // data is never hidden behind the expand.
    var showSetOptions by rememberSaveable(active.workoutExercise.id) {
        mutableStateOf(active.sets.any { it.rpe != null })
    }
    val hint = plateHint(active)
    val warmup = warmupHint(active)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .clickable(role = Role.Button, onClick = onCollapse)
                    .semantics {
                        contentDescription = "Collapse ${active.displayName}"
                        stateDescription = "Expanded"
                    }
                    .padding(vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = active.displayName,
                    style = MaterialTheme.typography.titleLarge,
                    color = GymColors.OnSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                // One quiet meta line: muscle · equipment · superset.
                // Capability is carried by the muted Form check
                // action; log-only exercises get silence, not a
                // repeated apology every workout (honesty text
                // lives on the exercise detail screen).
                val meta = listOf(
                    exercise?.let { prettyExerciseValue(it.primaryMuscle) } ?: "",
                    exercise?.let { prettyExerciseValue(it.equipment) } ?: "",
                    supersetLabel ?: ""
                ).filter { it.isNotBlank() }.joinToString(" · ")
                if (meta.isNotBlank()) {
                    Text(
                        text = meta,
                        style = MaterialTheme.typography.bodySmall,
                        color = GymColors.OnSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            if (formCheckAvailable || standardCheckAvailable) {
                Box(
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .clickable(role = Role.Button) {
                            if (formCheckAvailable) {
                                showFormChoice = true
                            } else if (standardBaseId != null) {
                                onLaunchStandardCheck(standardBaseId)
                            }
                        }
                        .semantics {
                            contentDescription =
                                "Form check ${active.displayName} set"
                        }
                        .padding(horizontal = 8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Form check",
                        style = MaterialTheme.typography.bodyMedium,
                        color = GymColors.Muted,
                        maxLines = 1
                    )
                }
            }
        }

        if (active.sets.isEmpty() && active.previousSets.isNotEmpty()) {
            // No sets yet to ghost into: previous performance, one
            // quiet line. Otherwise it ghosts into the set fields.
            Text(
                text = "Last time " + active.previousSets.joinToString("  ·  ") { set ->
                    val weight = set.weightKg?.let {
                        "${formatNumber(it)} kg"
                    } ?: "BW"
                    "$weight × ${set.reps ?: "–"}"
                },
                style = MaterialTheme.typography.bodySmall,
                color = GymColors.OnSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }

        active.sets.forEachIndexed { index, set ->
            if (index > 0) {
                HorizontalDivider(
                    thickness = 1.dp,
                    color = GymColors.OutlineVariant
                )
            }
            SetRow(
                setNumber = index + 1,
                previousSet = active.previousSets.getOrNull(index),
                set = set,
                exerciseName = active.displayName,
                formScore = formScores[set.id],
                showOptions = showSetOptions,
                onCycleType = { viewModel.cycleSetType(set) },
                onWeightChange = { viewModel.updateWeight(set, it) },
                onRepsChange = { viewModel.updateReps(set, it) },
                onRpeChange = { viewModel.updateRpe(set, it) },
                onToggleComplete = { viewModel.toggleComplete(set) },
                onDelete = { viewModel.deleteSet(set.id) }
            )
        }

        // Plate hint, RPE, set type and delete-set behind one expand.
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .clickable(role = Role.Button) {
                    showSetOptions = !showSetOptions
                }
                .semantics {
                    contentDescription = "Set options for ${active.displayName}"
                    stateDescription = if (showSetOptions) "Expanded" else "Collapsed"
                }
                .padding(vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = if (hint != null) {
                    "Plates · warm-up · RPE · set type"
                } else {
                    "RPE · set type"
                },
                style = MaterialTheme.typography.labelLarge,
                color = GymColors.OnSurfaceVariant,
                modifier = Modifier.weight(1f)
            )
            Icon(
                imageVector = if (showSetOptions) {
                    GymIcons.ChevronUp
                } else {
                    GymIcons.ChevronDown
                },
                contentDescription = null,
                tint = GymColors.OnSurfaceVariant,
                modifier = Modifier.size(20.dp)
            )
        }
        if (showSetOptions && hint != null) {
            Text(
                text = hint,
                style = GymMono.Small,
                color = GymColors.OnSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (showSetOptions && warmup != null) {
            Text(
                text = warmup,
                style = GymMono.Small,
                color = GymColors.OnSurfaceVariant,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (showSetOptions) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clickable(role = Role.Button, onClick = onRemove)
                    .semantics {
                        contentDescription = "Remove ${active.displayName}"
                    }
                    .padding(vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = GymIcons.Delete,
                    contentDescription = null,
                    tint = GymColors.OnSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
                Text(
                    text = "Remove exercise",
                    style = MaterialTheme.typography.bodyLarge,
                    color = GymColors.OnSurfaceVariant
                )
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .clickable(role = Role.Button) {
                    viewModel.addSet(active.workoutExercise.id)
                }
                .semantics {
                    contentDescription = "Add set to ${active.displayName}"
                }
                .padding(vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = GymIcons.Add,
                contentDescription = null,
                tint = GymColors.OnSurfaceVariant,
                modifier = Modifier.size(20.dp)
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = "Add set",
                style = MaterialTheme.typography.bodyLarge,
                color = GymColors.OnSurfaceVariant
            )
        }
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
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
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

/** Latest form score for a set, inline at the end of the set row. */
@Composable
private fun FormScoreBadge(score: Int, exerciseName: String) {
    Text(
        text = "Form $score",
        style = MaterialTheme.typography.bodySmall.copy(
            fontWeight = FontWeight.Bold
        ),
        color = scoreAccentColor(score),
        maxLines = 1,
        textAlign = TextAlign.Center,
        modifier = Modifier
            .width(56.dp)
            .semantics {
                contentDescription = "Form score $score for $exerciseName set"
            }
    )
}

/**
 * Set row: number, kg, reps and done up front (logging speed
 * first), previous performance ghosted into empty fields. Completed
 * rows go quiet (plain muted check, no filled boxes); the current
 * row keeps boxed inputs and a boxed check. A non-working set type
 * stays visible as a passive label; cycling the type, RPE and
 * delete-set appear in a sub-row when [showOptions] is on.
 */
@Composable
private fun SetRow(
    setNumber: Int,
    previousSet: SetEntryEntity?,
    set: SetEntryEntity,
    exerciseName: String,
    formScore: Int?,
    showOptions: Boolean,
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
                .padding(vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = setNumber.toString(),
                style = MaterialTheme.typography.bodyMedium.tabular(),
                color = GymColors.OnSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.width(24.dp)
            )
            if (set.setType != ActiveWorkoutViewModel.SET_TYPE_WORKING) {
                // Passive label so warmup/drop/failure sets stay
                // identifiable without the options expand.
                GymSetTypeChip(
                    setType = set.setType,
                    completed = completed,
                    modifier = Modifier.width(52.dp)
                )
            }
            SetNumberField(
                resetKey = "${set.id}-weight",
                initialText = set.weightKg?.let { formatNumber(it) } ?: "",
                placeholder = previousSet?.weightKg?.let { formatNumber(it) }
                    ?: "kg",
                decimal = true,
                quiet = completed,
                contentDescription = "Weight in kg for $exerciseName set" +
                    (previousSet?.weightKg?.let {
                        ", last time ${formatNumber(it)} kg"
                    } ?: ""),
                onCommit = { text -> onWeightChange(text.toDoubleOrNull()) },
                modifier = Modifier.weight(1.1f)
            )
            Text(
                text = "kg ×",
                style = MaterialTheme.typography.bodyMedium,
                color = GymColors.OnSurfaceVariant,
                maxLines = 1
            )
            SetNumberField(
                resetKey = "${set.id}-reps",
                initialText = set.reps?.toString() ?: "",
                placeholder = previousSet?.reps?.toString() ?: "reps",
                decimal = false,
                quiet = completed,
                contentDescription = "Reps for $exerciseName set" +
                    (previousSet?.reps?.let { ", last time $it reps" } ?: ""),
                onCommit = { text -> onRepsChange(text.toIntOrNull()) },
                modifier = Modifier.weight(0.9f)
            )
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(
                        if (completed) Color.Transparent
                        else GymColors.SurfaceContainerHigh
                    )
                    .border(
                        1.dp,
                        if (completed) Color.Transparent
                        else GymColors.OutlineVariant,
                        RoundedCornerShape(12.dp)
                    )
                    .clickable(role = Role.Button, onClick = onToggleComplete)
                    .semantics {
                        contentDescription = if (completed) {
                            "Mark $exerciseName set not done"
                        } else {
                            "Mark $exerciseName set done"
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = TrackerIcons.Check,
                    contentDescription = null,
                    tint = if (completed) {
                        GymColors.OnSurfaceVariant
                    } else {
                        GymColors.OnSurface
                    },
                    modifier = Modifier.size(24.dp)
                )
            }
            if (formScore != null) {
                FormScoreBadge(score = formScore, exerciseName = exerciseName)
            }
        }
        if (showOptions) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                SetTypeChip(
                    setType = set.setType,
                    onClick = onCycleType,
                    modifier = Modifier.width(72.dp)
                )
                SetNumberField(
                    resetKey = "${set.id}-rpe",
                    initialText = set.rpe?.let { formatNumber(it) } ?: "",
                    placeholder = "RPE",
                    decimal = true,
                    contentDescription = "RPE for $exerciseName set",
                    onCommit = { text -> onRpeChange(text.toDoubleOrNull()) },
                    modifier = Modifier.width(88.dp)
                )
                Spacer(Modifier.weight(1f))
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .clickable(role = Role.Button, onClick = onDelete)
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
        }
    }
}

/** Set-type chip: delegates to the design-system [GymSetTypeChip]
 *  (volt/neutrals only — amber/crimson are biomechanical status). */
@Composable
private fun SetTypeChip(
    setType: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    GymSetTypeChip(setType = setType, modifier = modifier, onClick = onClick)
}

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
    modifier: Modifier = Modifier,
    quiet: Boolean = false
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
        textStyle = MaterialTheme.typography.titleLarge.tabular().copy(
            color = if (quiet) GymColors.OnSurfaceVariant else GymColors.OnSurface,
            textAlign = TextAlign.Center
        ),
        cursorBrush = SolidColor(GymColors.Primary),
        modifier = modifier
            .heightIn(min = 56.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(
                if (quiet && !focused) Color.Transparent
                else GymColors.SurfaceContainerHigh
            )
            .border(
                1.dp,
                when {
                    focused -> GymColors.Primary
                    quiet -> Color.Transparent
                    else -> GymColors.OutlineVariant
                },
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
                    .heightIn(min = 56.dp)
                    .padding(horizontal = 4.dp, vertical = 12.dp),
                contentAlignment = Alignment.Center
            ) {
                if (value.text.isEmpty()) {
                    Text(
                        text = placeholder,
                        style = MaterialTheme.typography.titleLarge.tabular(),
                        color = GymColors.OnSurfaceVariant.copy(alpha = 0.45f),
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
        containerColor = GymColors.SurfaceContainerLow,
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = summary.workoutName,
                    style = MaterialTheme.typography.displaySmall,
                    color = GymColors.OnSurface,
                    maxLines = 2,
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
                // Two hero stats; sets/exercises as one meta line.
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    StatBlock(
                        label = "Duration",
                        value = LoggingMath.formatDuration(summary.durationSec),
                        modifier = Modifier.weight(1f),
                        compact = true
                    )
                    StatBlock(
                        label = "Total volume",
                        value = formatVolume(summary.volumeKg),
                        unit = "kg",
                        modifier = Modifier.weight(1f),
                        accentColor = GymColors.Primary,
                        compact = true
                    )
                }
                Text(
                    text = "${summary.totalSets} sets · " +
                        "${summary.exerciseCount} exercises",
                    style = MaterialTheme.typography.bodyMedium,
                    color = GymColors.OnSurfaceVariant
                )
                if (summary.prs.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        // PRs are volt celebration, never status colors.
                        summary.prs.forEach { pr ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = TrackerIcons.Star,
                                    contentDescription = null,
                                    tint = GymColors.Primary,
                                    modifier = Modifier.size(20.dp)
                                )
                                Text(
                                    text = pr.label,
                                    style = MaterialTheme.typography.bodyMedium.copy(
                                        fontWeight = FontWeight.SemiBold
                                    ),
                                    color = GymColors.OnSurface,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    text = formatNumber(pr.value),
                                    style = GymMono.Medium,
                                    color = GymColors.OnSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            GymPrimaryButton(
                text = "Done",
                icon = GymIcons.CheckCircle,
                onClick = onDone,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 60.dp)
            )
        }
    )
}

// ---- Formatting helpers ----

/**
 * Warm-up ramp toward the first working weight, e.g.
 * "Warm-up: 20 kg × 8 · 40 kg × 5 · 60 kg × 3". Barbell work only,
 * same gate as [plateHint]; null when there is nothing to ramp to.
 * This (with the plate hint above it) is the in-workout home of the
 * Plates + Warm-up calculators.
 */
private fun warmupHint(active: ActiveExerciseUi): String? {
    val equipment = active.exercise?.equipment ?: return null
    if (!equipment.equals("barbell", ignoreCase = true)) return null
    val firstWorkingWeight = active.sets
        .firstOrNull {
            it.setType == ActiveWorkoutViewModel.SET_TYPE_WORKING &&
                it.weightKg != null
        }
        ?.weightKg ?: return null
    val sets = Calculators.warmupSets(firstWorkingWeight, BAR_KG)
    if (sets.isEmpty()) return null
    return "Warm-up: " + sets.joinToString(" · ") { set ->
        "${formatNumber(set.weightKg)} kg × ${set.reps}"
    }
}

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
