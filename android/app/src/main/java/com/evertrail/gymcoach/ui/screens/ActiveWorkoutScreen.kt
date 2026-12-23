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
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.evertrail.gymcoach.data.RoutineEntity
import com.evertrail.gymcoach.data.SetEntryEntity
import com.evertrail.gymcoach.data.UnitSystem
import com.evertrail.gymcoach.domain.Calculators
import com.evertrail.gymcoach.domain.LoggingMath
import com.evertrail.gymcoach.feature.workout.ActiveExerciseUi
import com.evertrail.gymcoach.feature.workout.ActiveWorkoutUiState
import com.evertrail.gymcoach.feature.workout.ActiveWorkoutViewModel
import com.evertrail.gymcoach.feature.workout.RestTimerState
import com.evertrail.gymcoach.feature.workout.SetLoggingGuard
import com.evertrail.gymcoach.feature.workout.WorkoutSummaryUi
import com.evertrail.gymcoach.ui.components.GymCard
import com.evertrail.gymcoach.ui.components.GymIcons
import com.evertrail.gymcoach.ui.components.GymPrimaryButton
import com.evertrail.gymcoach.ui.components.GymSecondaryButton
import com.evertrail.gymcoach.ui.components.StatBlock
import com.evertrail.gymcoach.ui.components.gymSetRowColors
import com.evertrail.gymcoach.ui.components.scoreAccentColor
import com.evertrail.gymcoach.ui.theme.GymColors
import com.evertrail.gymcoach.ui.theme.GymMono
import com.evertrail.gymcoach.ui.theme.GymTokens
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
            units = state.units,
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
                    color = GymColors.Primary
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
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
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
            tint = if (enabled) GymColors.Primary else GymColors.OnSurfaceVariant,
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
    // Finishing with sets still open is the one accidental tap that
    // ends a session early, so it confirms; an all-done workout
    // finishes in one tap as before.
    var showFinishConfirm by rememberSaveable(workout.id) {
        mutableStateOf(false)
    }
    val incompleteSets = state.exercises.sumOf { active ->
        active.sets.count { it.completedAt == null }
    }
    val completedSets = state.exercises.sumOf { active ->
        active.sets.count { it.completedAt != null }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        // Header: name, elapsed, discard / finish.
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(top = 16.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = workout.name.ifBlank { "Workout" },
                    style = MaterialTheme.typography.displaySmall,
                    color = GymColors.OnSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                // Live elapsed + set progress, glanceable mid-workout.
                val totalSets = state.exercises.sumOf { it.sets.size }
                val doneSets = state.exercises.sumOf { active ->
                    active.sets.count { it.completedAt != null }
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(GymColors.Primary)
                    )
                    Text(
                        text = LoggingMath.formatDuration(state.elapsedSec) +
                            if (totalSets > 0) {
                                "  ·  $doneSets/$totalSets sets done"
                            } else {
                                ""
                            },
                        style = GymMono.Medium.copy(fontWeight = FontWeight.Bold),
                        color = GymColors.Primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Box(
                modifier = Modifier
                    .size(52.dp)
                    .clip(CircleShape)
                    .background(GymColors.SurfaceContainerHigh)
                    .clickable(enabled = !state.isBusy, onClick = onDiscard)
                    .semantics { contentDescription = "Discard workout" },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = GymIcons.Delete,
                    contentDescription = null,
                    tint = GymColors.OnSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
            }
            GymPrimaryButton(
                text = "Finish",
                icon = GymIcons.CheckCircle,
                onClick = {
                    if (incompleteSets > 0 || completedSets == 0) {
                        showFinishConfirm = true
                    } else {
                        viewModel.finish()
                    }
                },
                enabled = !state.isBusy,
                modifier = Modifier.heightIn(min = 56.dp)
            )
        }

        if (state.rest.running) {
            RestTimerBar(
                rest = state.rest,
                onAdjust = viewModel::adjustRest,
                onSkip = viewModel::skipRest,
                modifier = Modifier.padding(horizontal = 20.dp)
            )
            Spacer(Modifier.height(12.dp))
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(bottom = 32.dp)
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
                if (active.workoutExercise.id == expandedExerciseId) {
                    ExerciseLogCard(
                        active = active,
                        units = state.units,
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
                        units = state.units,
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
                // Finish (header) is the screen's one volt primary; the
                // add-exercise picker is the library, so no separate
                // browse button here.
                GymSecondaryButton(
                    text = "Add exercise",
                    icon = GymIcons.Add,
                    onClick = onAddExercise,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 56.dp)
                )
            }
        }

        // Deleted-set undo: delete is one tap (speed), this bar is the
        // safety net for a sweaty mis-tap. Auto-expires in the VM.
        if (state.lastDeletedSet != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 16.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(GymColors.SurfaceContainerHigh)
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "Set deleted",
                    style = MaterialTheme.typography.bodyMedium,
                    color = GymColors.OnSurface,
                    modifier = Modifier.weight(1f)
                )
                Row(
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .clickable(role = Role.Button) {
                            viewModel.undoDeleteSet()
                        }
                        .semantics { contentDescription = "Undo set delete" }
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Undo",
                        style = MaterialTheme.typography.labelLarge,
                        color = GymColors.Primary
                    )
                }
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .clickable(role = Role.Button) {
                            viewModel.dismissDeletedSet()
                        }
                        .semantics { contentDescription = "Dismiss undo" },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "✕",
                        style = MaterialTheme.typography.titleMedium,
                        color = GymColors.OnSurfaceVariant
                    )
                }
            }
        }
    }

    if (showFinishConfirm) {
        AlertDialog(
            onDismissRequest = { showFinishConfirm = false },
            containerColor = GymColors.SurfaceContainer,
            title = {
                Text(
                    text = "Finish workout?",
                    style = MaterialTheme.typography.titleLarge,
                    color = GymColors.OnSurface
                )
            },
            text = {
                Text(
                    text = when {
                        completedSets == 0 ->
                            "No sets are marked done yet. Finishing now " +
                                "saves an empty session."
                        incompleteSets == 1 ->
                            "1 set is not marked done. It will stay " +
                                "unlogged in the finished workout."
                        else ->
                            "$incompleteSets sets are not marked done. " +
                                "They will stay unlogged in the " +
                                "finished workout."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = GymColors.OnSurfaceVariant
                )
            },
            confirmButton = {
                GymPrimaryButton(
                    text = "Finish",
                    onClick = {
                        showFinishConfirm = false
                        viewModel.finish()
                    }
                )
            },
            dismissButton = {
                GymSecondaryButton(
                    text = "Keep going",
                    onClick = { showFinishConfirm = false }
                )
            }
        )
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
            .clip(RoundedCornerShape(16.dp))
            .background(GymColors.SurfaceContainerLow)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "Rest",
                style = MaterialTheme.typography.bodyMedium,
                color = GymColors.OnSurfaceVariant
            )
            // Huge glanceable countdown, total ghosted beside it.
            Text(
                text = LoggingMath.formatDuration(rest.remainingSec.toLong()),
                style = GymTokens.Type.StatNumber,
                color = GymColors.Primary,
                maxLines = 1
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
            color = GymColors.Primary,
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
    units: UnitSystem,
    supersetLabel: String?,
    onExpand: () -> Unit
) {
    val doneCount = active.sets.count { it.completedAt != null }
    val allDone = active.sets.isNotEmpty() && doneCount == active.sets.size
    val topSet = active.sets
        .filter { it.weightKg != null }
        .maxByOrNull { it.weightKg ?: 0.0 }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clickable(role = Role.Button, onClick = onExpand)
            .semantics {
                contentDescription = "Expand ${active.displayName}"
                stateDescription = "Collapsed"
            }
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (allDone) {
            Icon(
                imageVector = GymIcons.CheckCircle,
                contentDescription = null,
                tint = GymColors.Primary,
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
            Text(
                text = buildString {
                    if (active.sets.isEmpty()) {
                        append("No sets yet")
                    } else {
                        append("$doneCount/${active.sets.size} sets")
                        if (topSet != null) {
                            append(
                                " · top " +
                                    SetLoggingGuard.formatDisplayWeight(
                                        topSet.weightKg ?: 0.0, units
                                    ) +
                                    " ${SetLoggingGuard.unitLabel(units)}" +
                                    (topSet.reps?.let { " × $it" } ?: "")
                            )
                        }
                    }
                    if (supersetLabel != null) append(" · $supersetLabel")
                },
                style = MaterialTheme.typography.bodySmall,
                color = GymColors.OnSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Icon(
            imageVector = GymIcons.ChevronDown,
            contentDescription = null,
            tint = GymColors.OnSurfaceVariant,
            modifier = Modifier.size(20.dp)
        )
    }
}

/**
 * The expanded (current) exercise: set rows up front, everything else
 * demoted — form check is a header icon, tier is quiet meta text, last
 * time is one line, and plate hint / RPE / set type / delete-set live
 * behind the "Set options" expand.
 */
@Composable
private fun ExerciseLogCard(
    active: ActiveExerciseUi,
    units: UnitSystem,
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
    val capability = exercise?.let {
        com.evertrail.gymcoach.reference.ExerciseCapabilities
            .forCatalogExercise(it.slug, formPresetKey)
    }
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
    val hint = plateHint(active, units)
    val warmupHint = warmupHint(active, units)
    // A set that looks like a typo (extra zero, huge jump vs last time)
    // confirms before it is logged; normal sets never prompt.
    var pendingSuspicious by remember {
        mutableStateOf<Pair<SetEntryEntity, SetLoggingGuard.Suspicion>?>(null)
    }
    fun requestToggleComplete(set: SetEntryEntity) {
        if (set.completedAt != null) {
            viewModel.toggleComplete(set)
            return
        }
        val index = active.sets.indexOfFirst { it.id == set.id }
        val ghost = active.previousSets.getOrNull(index)
        val (weightKg, reps) = SetLoggingGuard.fillBlanksFromGhost(
            set.weightKg, set.reps, ghost?.weightKg, ghost?.reps
        )
        val previousWorking = active.previousSets
            .filter { it.setType != ActiveWorkoutViewModel.SET_TYPE_WARMUP }
        val suspicion = SetLoggingGuard.suspicion(
            weightKg = weightKg,
            reps = reps,
            previousTopWeightKg = previousWorking
                .mapNotNull { it.weightKg }.maxOrNull(),
            previousTopReps = previousWorking
                .mapNotNull { it.reps }.maxOrNull()
        )
        if (suspicion == null) {
            viewModel.toggleComplete(set)
        } else {
            pendingSuspicious = set.copy(weightKg = weightKg, reps = reps) to
                suspicion
        }
    }
    GymCard(contentPadding = PaddingValues(16.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Top,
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
                // One quiet meta line: muscle · equipment · form honesty
                // · superset plan state. No tier pill mid-workout.
                val meta = listOf(
                    exercise?.let { prettyExerciseValue(it.primaryMuscle) } ?: "",
                    exercise?.let { prettyExerciseValue(it.equipment) } ?: "",
                    capability?.label ?: "",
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
                        .size(48.dp)
                        .clip(CircleShape)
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
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = GymIcons.Videocam,
                        contentDescription = null,
                        tint = GymColors.Primary,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .clickable(role = Role.Button, onClick = onRemove)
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
            // Previous performance, one quiet line.
            Text(
                text = "Last time " + active.previousSets.joinToString("  ·  ") { set ->
                    val weight = set.weightKg?.let {
                        "${SetLoggingGuard.formatDisplayWeight(it, units)} " +
                            SetLoggingGuard.unitLabel(units)
                    } ?: "BW"
                    "$weight × ${set.reps ?: "–"}"
                },
                style = MaterialTheme.typography.bodySmall,
                color = GymColors.OnSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }

        // Quiet column labels for the set rows below.
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            SetColumnHeader("Set", Modifier.width(48.dp))
            SetColumnHeader(
                SetLoggingGuard.unitLabel(units), Modifier.weight(1.1f)
            )
            SetColumnHeader("Reps", Modifier.weight(0.9f))
            SetColumnHeader("Done", Modifier.width(56.dp))
        }

        active.sets.forEachIndexed { index, set ->
            SetRow(
                set = set,
                setNumber = index + 1,
                ghost = active.previousSets.getOrNull(index),
                units = units,
                exerciseName = active.displayName,
                formScore = formScores[set.id],
                showOptions = showSetOptions,
                onCycleType = { viewModel.cycleSetType(set) },
                onWeightChange = { viewModel.updateWeight(set, it) },
                onRepsChange = { viewModel.updateReps(set, it) },
                onRpeChange = { viewModel.updateRpe(set, it) },
                onToggleComplete = { requestToggleComplete(set) },
                onDelete = { viewModel.deleteSet(set) }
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
                    "Plates · warmup · RPE"
                } else {
                    "RPE"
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
        if (showSetOptions && warmupHint != null) {
            Text(
                text = warmupHint,
                style = GymMono.Small,
                color = GymColors.OnSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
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
            Text(
                text = "+ Add set",
                style = MaterialTheme.typography.labelLarge,
                color = GymColors.Primary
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

    pendingSuspicious?.let { (set, suspicion) ->
        val unit = SetLoggingGuard.unitLabel(units)
        val weightText = set.weightKg?.let {
            "${SetLoggingGuard.formatDisplayWeight(it, units)} $unit"
        } ?: "Bodyweight"
        val previousTop = active.previousSets
            .filter { it.setType != ActiveWorkoutViewModel.SET_TYPE_WARMUP }
            .mapNotNull { it.weightKg }.maxOrNull()
        AlertDialog(
            onDismissRequest = { pendingSuspicious = null },
            containerColor = GymColors.SurfaceContainer,
            title = {
                Text(
                    text = "Check this set",
                    style = MaterialTheme.typography.titleLarge,
                    color = GymColors.OnSurface
                )
            },
            text = {
                Text(
                    text = buildString {
                        append("$weightText × ${set.reps ?: "–"}")
                        append(
                            when (suspicion) {
                                SetLoggingGuard.Suspicion.ABSURD_WEIGHT ->
                                    " is beyond a plausible gym load — " +
                                        "extra zero?"
                                SetLoggingGuard.Suspicion.ABSURD_REPS ->
                                    " is a lot of reps for one set — typo?"
                                SetLoggingGuard.Suspicion.HEAVY_JUMP ->
                                    " is far above last time's top set" +
                                        (previousTop?.let {
                                            " (${SetLoggingGuard.formatDisplayWeight(it, units)} $unit)"
                                        } ?: "") + " — typo?"
                                SetLoggingGuard.Suspicion.REP_JUMP ->
                                    " is far more reps than last time — typo?"
                            }
                        )
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = GymColors.OnSurfaceVariant
                )
            },
            confirmButton = {
                GymPrimaryButton(
                    text = "Log it",
                    onClick = {
                        pendingSuspicious = null
                        viewModel.toggleComplete(set)
                    }
                )
            },
            dismissButton = {
                GymSecondaryButton(
                    text = "Edit",
                    onClick = { pendingSuspicious = null }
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

@Composable
private fun SetColumnHeader(label: String, modifier: Modifier = Modifier) {
    Text(
        text = label,
        style = MaterialTheme.typography.bodySmall,
        color = GymColors.OnSurfaceVariant,
        textAlign = TextAlign.Center,
        maxLines = 1,
        modifier = modifier
    )
}

/**
 * Set row: set number/type, weight, reps and done up front (logging
 * speed first). The left box shows the set number for working sets and
 * W/D/F for warmup/drop/failure; tapping it cycles the type in one tap.
 * Blank fields show the previous performance as ghost placeholders —
 * marking the set done adopts them. RPE and delete-set live in a
 * sub-row when [showOptions] is on.
 */
@Composable
private fun SetRow(
    set: SetEntryEntity,
    setNumber: Int,
    ghost: SetEntryEntity?,
    units: UnitSystem,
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
    val rowColors = gymSetRowColors(set.setType, completed)
    val typeLabel = when (set.setType) {
        ActiveWorkoutViewModel.SET_TYPE_WARMUP -> "W"
        ActiveWorkoutViewModel.SET_TYPE_DROP -> "D"
        ActiveWorkoutViewModel.SET_TYPE_FAILURE -> "F"
        else -> setNumber.toString()
    }
    val typeDescription = when (set.setType) {
        ActiveWorkoutViewModel.SET_TYPE_WARMUP -> "warm-up"
        ActiveWorkoutViewModel.SET_TYPE_DROP -> "drop"
        ActiveWorkoutViewModel.SET_TYPE_FAILURE -> "failure"
        else -> "working"
    }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(rowColors.rowContainer)
                .padding(vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(width = 48.dp, height = 56.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(
                        if (set.setType ==
                            ActiveWorkoutViewModel.SET_TYPE_WORKING
                        ) {
                            GymColors.SurfaceContainerLow
                        } else {
                            rowColors.chipContainer
                        }
                    )
                    .border(
                        1.dp,
                        if (set.setType ==
                            ActiveWorkoutViewModel.SET_TYPE_WORKING
                        ) {
                            Color.Transparent
                        } else {
                            rowColors.chipBorder
                        },
                        RoundedCornerShape(12.dp)
                    )
                    .clickable(role = Role.Button, onClick = onCycleType)
                    .semantics {
                        contentDescription =
                            "Set $setNumber, $typeDescription set. " +
                                "Tap to change set type."
                    },
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = typeLabel,
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontWeight = FontWeight.Bold
                    ),
                    color = if (set.setType ==
                        ActiveWorkoutViewModel.SET_TYPE_WORKING
                    ) {
                        GymColors.OnSurfaceVariant
                    } else {
                        rowColors.chipContent
                    },
                    maxLines = 1
                )
            }
            SetNumberField(
                resetKey = "${set.id}-weight-$units",
                initialText = set.weightKg?.let {
                    SetLoggingGuard.formatDisplayWeight(it, units)
                } ?: "",
                placeholder = ghost?.weightKg?.let {
                    SetLoggingGuard.formatDisplayWeight(it, units)
                } ?: SetLoggingGuard.unitLabel(units),
                decimal = true,
                contentDescription = "Weight in " +
                    "${SetLoggingGuard.unitLabel(units)} for " +
                    "$exerciseName set $setNumber",
                onCommit = { text ->
                    onWeightChange(
                        text.toDoubleOrNull()?.let {
                            SetLoggingGuard.fromDisplayWeight(it, units)
                        }
                    )
                },
                modifier = Modifier.weight(1.1f)
            )
            SetNumberField(
                resetKey = "${set.id}-reps",
                initialText = set.reps?.toString() ?: "",
                placeholder = ghost?.reps?.toString() ?: "reps",
                decimal = false,
                contentDescription = "Reps for $exerciseName set $setNumber",
                onCommit = { text -> onRepsChange(text.toIntOrNull()) },
                modifier = Modifier.weight(0.9f)
            )
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(
                        if (completed) GymColors.Primary else GymColors.SurfaceContainerHigh
                    )
                    .clickable(role = Role.Button, onClick = onToggleComplete)
                    .semantics {
                        contentDescription = if (completed) {
                            "Mark $exerciseName set $setNumber not done"
                        } else {
                            "Mark $exerciseName set $setNumber done"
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
                Spacer(Modifier.width(48.dp))
                SetNumberField(
                    resetKey = "${set.id}-rpe",
                    initialText = set.rpe?.let { formatNumber(it) } ?: "",
                    placeholder = "RPE",
                    decimal = true,
                    contentDescription = "RPE for $exerciseName set $setNumber",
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
                            contentDescription =
                                "Delete $exerciseName set $setNumber"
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
        textStyle = MaterialTheme.typography.titleLarge.tabular().copy(
            color = GymColors.OnSurface,
            textAlign = TextAlign.Center
        ),
        cursorBrush = SolidColor(GymColors.Primary),
        modifier = modifier
            .heightIn(min = 56.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(GymColors.SurfaceContainerHigh)
            .border(
                1.dp,
                if (focused) GymColors.Primary
                else Color.Transparent,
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
    units: UnitSystem,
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
                        value = formatVolume(
                            SetLoggingGuard.toDisplayWeight(
                                summary.volumeKg, units
                            )
                        ),
                        unit = SetLoggingGuard.unitLabel(units),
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
                                    color = GymColors.OnSurface,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    // PR values are kg except reps PRs.
                                    text = if (pr.kind == "reps") {
                                        formatNumber(pr.value)
                                    } else {
                                        SetLoggingGuard.formatDisplayWeight(
                                            pr.value, units
                                        ) + " " +
                                            SetLoggingGuard.unitLabel(units)
                                    },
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

/** Weight of the set being worked toward: first open working set, else
 *  the first working set, else the previous top set. */
private fun targetWorkingWeightKg(active: ActiveExerciseUi): Double? {
    val working = active.sets.filter {
        it.setType == ActiveWorkoutViewModel.SET_TYPE_WORKING &&
            it.weightKg != null
    }
    return (working.firstOrNull { it.completedAt == null }
        ?: working.firstOrNull())?.weightKg
        ?: active.previousSets
            .filter { it.setType != ActiveWorkoutViewModel.SET_TYPE_WARMUP }
            .mapNotNull { it.weightKg }.maxOrNull()
}

private fun isBarbell(active: ActiveExerciseUi): Boolean =
    active.exercise?.equipment.equals("barbell", ignoreCase = true)

/**
 * "Plates/side: 20 + 10 + 2.5 kg · 20 kg bar" for the current target
 * set, in the lifter's units (45 lb bar + lb plates for LB). When the
 * exact load cannot be made with standard plates, the load that can
 * be made is named instead of pretending.
 */
private fun plateHint(active: ActiveExerciseUi, units: UnitSystem): String? {
    if (!isBarbell(active)) return null
    val targetKg = targetWorkingWeightKg(active) ?: return null
    val unit = SetLoggingGuard.unitLabel(units)
    val bar = if (units == UnitSystem.LB) 45.0 else 20.0
    val plates = if (units == UnitSystem.LB) {
        listOf(45.0, 35.0, 25.0, 10.0, 5.0, 2.5)
    } else {
        listOf(25.0, 20.0, 15.0, 10.0, 5.0, 2.5, 1.25)
    }
    val target = SetLoggingGuard.toDisplayWeight(targetKg, units)
    if (target < bar - 0.01) return null
    if (kotlin.math.abs(target - bar) <= 0.01) {
        return "Empty bar · ${formatNumber(bar)} $unit"
    }
    val loading = Calculators.plateLoading(target, bar, plates)
    if (loading.perSideKg.isEmpty()) return null
    val base = "Plates/side: " +
        loading.perSideKg.joinToString(" + ") { formatNumber(it) } +
        " $unit · ${formatNumber(bar)} $unit bar"
    return if (loading.remainderKg > 0.01) {
        base + " · loads ${formatNumber(loading.achievedKg)} $unit"
    } else {
        base
    }
}

/** "Warmup: 20×8 · 40×5 · 60×3 · 80×2 kg" ramp to the target set. */
private fun warmupHint(active: ActiveExerciseUi, units: UnitSystem): String? {
    if (!isBarbell(active)) return null
    val targetKg = targetWorkingWeightKg(active) ?: return null
    val ramp = Calculators.warmupSets(targetKg)
    if (ramp.isEmpty()) return null
    return "Warmup: " + ramp.joinToString(" · ") { set ->
        "${SetLoggingGuard.formatDisplayWeight(set.weightKg, units)}×${set.reps}"
    } + " ${SetLoggingGuard.unitLabel(units)}"
}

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
