package com.evertrail.gymcoach.ui.screens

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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.evertrail.gymcoach.data.RoutineEntity
import com.evertrail.gymcoach.data.WorkoutEntity
import com.evertrail.gymcoach.domain.LoggingMath
import com.evertrail.gymcoach.feature.train.RoutineSummary
import com.evertrail.gymcoach.feature.train.TrainViewModel
import com.evertrail.gymcoach.feature.train.WorkoutSummary
import com.evertrail.gymcoach.ui.components.GymCard
import com.evertrail.gymcoach.ui.components.GymIconCircleButton
import com.evertrail.gymcoach.ui.components.GymIcons
import com.evertrail.gymcoach.ui.components.GymPillChip
import com.evertrail.gymcoach.ui.components.GymPrimaryButton
import com.evertrail.gymcoach.ui.components.GymSecondaryButton
import com.evertrail.gymcoach.ui.theme.GymColors
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Train tab: routines (starter templates + mine) and workout history
 * grouped by date, as flat divider-separated rows — no card per routine,
 * one create entry (the header +), and edit/duplicate/delete behind each
 * row's overflow. Routine/workout detail navigation is internal state
 * via [TrainViewModel] selection; starting a routine creates the active
 * workout in the ViewModel, then [onStartRoutine] lets the caller switch
 * to the active-workout tab.
 */
@Composable
fun TrainScreen(
    viewModel: TrainViewModel,
    onStartRoutine: (RoutineEntity) -> Unit,
    onResumeActive: () -> Unit,
    hasActiveWorkout: Boolean,
    modifier: Modifier = Modifier
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var tab by rememberSaveable { mutableStateOf("routines") }
    var showCreateDialog by rememberSaveable { mutableStateOf(false) }
    var pendingStart by remember { mutableStateOf<RoutineEntity?>(null) }
    var pendingDeleteRoutine by remember { mutableStateOf<RoutineEntity?>(null) }

    fun requestStart(routine: RoutineEntity) {
        if (hasActiveWorkout) {
            pendingStart = routine
        } else {
            viewModel.startRoutine(routine) { onStartRoutine(routine) }
        }
    }

    when {
        state.selectedRoutineId != null -> {
            val routine = state.selectedRoutine
            if (routine == null) {
                TrainNotFound(
                    message = "This routine is no longer available.",
                    onBack = { viewModel.selectRoutine(null) },
                    modifier = modifier
                )
            } else {
                RoutineDetailScreen(
                    routine = routine,
                    items = state.selectedRoutineItems,
                    exercises = state.exercises,
                    hasActiveWorkout = hasActiveWorkout,
                    onBack = { viewModel.selectRoutine(null) },
                    onRename = { viewModel.renameRoutine(routine.id, it) },
                    onUpdateItem = { viewModel.updateRoutineExercise(it) },
                    onRemoveItem = { viewModel.removeRoutineExercise(it) },
                    onAddExercise = { viewModel.addExerciseToRoutine(routine.id, it) },
                    onDuplicate = { viewModel.duplicateRoutine(routine.id) },
                    onDelete = {
                        viewModel.deleteRoutine(routine.id)
                    },
                    onStart = { requestStart(routine) },
                    modifier = modifier
                )
            }
        }

        state.selectedWorkoutId != null -> {
            val workout = state.selectedWorkout
            if (workout == null) {
                TrainNotFound(
                    message = "This workout is no longer available.",
                    onBack = { viewModel.selectWorkout(null) },
                    modifier = modifier
                )
            } else {
                WorkoutDetailScreen(
                    workout = workout,
                    exercisesWithSets = state.selectedWorkoutExercises,
                    exercises = state.exercises,
                    onBack = { viewModel.selectWorkout(null) },
                    onRename = { viewModel.renameWorkout(workout.id, it) },
                    onNotesChange = { viewModel.updateWorkoutNotes(workout.id, it) },
                    onUpdateSet = { viewModel.updateSet(it) },
                    onAddSet = { viewModel.addSet(it) },
                    onDeleteSet = { viewModel.deleteSet(it) },
                    onAddExercise = { viewModel.addExerciseToWorkout(workout.id, it) },
                    onRemoveExercise = { viewModel.removeWorkoutExercise(it) },
                    onDuplicate = {
                        viewModel.duplicateWorkout(workout.id) { becameActive ->
                            if (becameActive) onResumeActive()
                        }
                    },
                    onDelete = { viewModel.deleteWorkout(workout.id) },
                    formScores = state.formScores,
                    modifier = modifier
                )
            }
        }

        else -> {
            Column(
                modifier = modifier
                    .fillMaxSize()
                    .background(GymColors.Background)
                    .statusBarsPadding()
                    .padding(horizontal = 20.dp)
                    .padding(top = 20.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Train",
                        style = MaterialTheme.typography.displayMedium,
                        color = GymColors.OnSurface,
                        modifier = Modifier
                            .weight(1f)
                            .semantics { heading() }
                    )
                    GymIconCircleButton(
                        icon = GymIcons.Add,
                        contentDescription = "Create routine",
                        onClick = { showCreateDialog = true },
                        size = 48.dp
                    )
                }

                if (hasActiveWorkout) {
                    GymCard(
                        containerColor = GymColors.PrimaryContainer,
                        contentPadding = PaddingValues(20.dp)
                    ) {
                        Text(
                            text = "Workout in progress",
                            style = MaterialTheme.typography.bodySmall,
                            color = GymColors.OnPrimaryContainer
                        )
                        Text(
                            text = state.activeWorkout?.name?.takeIf { it.isNotBlank() }
                                ?: "Your current session is still open.",
                            style = MaterialTheme.typography.titleLarge,
                            color = GymColors.OnPrimaryContainer
                        )
                        GymPrimaryButton(
                            text = "Resume workout",
                            icon = GymIcons.PlayCircle,
                            onClick = onResumeActive,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 60.dp)
                        )
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GymPillChip(
                        label = "Routines",
                        selected = tab == "routines",
                        onClick = { tab = "routines" },
                        modifier = Modifier.heightIn(min = 48.dp)
                    )
                    GymPillChip(
                        label = "History",
                        selected = tab == "history",
                        onClick = { tab = "history" },
                        modifier = Modifier.heightIn(min = 48.dp)
                    )
                }

                if (state.isLoading && state.routines.isEmpty() && state.history.isEmpty()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        CircularProgressIndicator(color = GymColors.Primary)
                        Spacer(Modifier.height(12.dp))
                        Text(
                            text = "Loading routines…",
                            style = MaterialTheme.typography.bodyMedium,
                            color = GymColors.OnSurfaceVariant
                        )
                    }
                } else if (tab == "routines") {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        contentPadding = PaddingValues(bottom = 24.dp)
                    ) {
                        item(key = "my-routines-header") {
                            TrainSectionHeader(title = "My routines")
                        }
                        if (state.myRoutines.isEmpty()) {
                            item(key = "my-routines-empty") {
                                Text(
                                    text = "No routines of your own yet — tap + " +
                                        "to create one, or duplicate a starter " +
                                        "routine below and make it yours.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = GymColors.OnSurfaceVariant,
                                    modifier = Modifier.padding(vertical = 12.dp)
                                )
                            }
                        } else {
                            itemsIndexed(
                                state.myRoutines,
                                key = { _, it -> it.routine.id }
                            ) { index, summary ->
                                RoutineRow(
                                    summary = summary,
                                    startEmphasised = !hasActiveWorkout,
                                    onOpen = { viewModel.selectRoutine(summary.routine.id) },
                                    onStart = { requestStart(summary.routine) },
                                    onDuplicate = {
                                        viewModel.duplicateRoutine(summary.routine.id)
                                    },
                                    onDelete = { pendingDeleteRoutine = summary.routine }
                                )
                                if (index < state.myRoutines.lastIndex) {
                                    HorizontalDivider(
                                        thickness = 1.dp,
                                        color = GymColors.OutlineVariant
                                    )
                                }
                            }
                        }

                        if (state.templates.isNotEmpty()) {
                            item(key = "templates-header") {
                                TrainSectionHeader(title = "Starter routines")
                            }
                            itemsIndexed(
                                state.templates,
                                key = { _, it -> it.routine.id }
                            ) { index, summary ->
                                RoutineRow(
                                    summary = summary,
                                    startEmphasised = !hasActiveWorkout,
                                    onOpen = { viewModel.selectRoutine(summary.routine.id) },
                                    onStart = { requestStart(summary.routine) },
                                    onDuplicate = {
                                        viewModel.duplicateRoutine(summary.routine.id)
                                    },
                                    onDelete = { pendingDeleteRoutine = summary.routine }
                                )
                                if (index < state.templates.lastIndex) {
                                    HorizontalDivider(
                                        thickness = 1.dp,
                                        color = GymColors.OutlineVariant
                                    )
                                }
                            }
                        }
                    }
                } else {
                    if (state.history.isEmpty()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f)
                                .padding(top = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = "No finished workouts yet. Start a " +
                                    "routine and finish the session — it will " +
                                    "show up here with its duration and volume.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = GymColors.OnSurfaceVariant
                            )
                            Row(
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .clickable(role = Role.Button) { tab = "routines" }
                                    .padding(vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Browse routines",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = GymColors.Primary
                                )
                            }
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f),
                            contentPadding = PaddingValues(bottom = 24.dp)
                        ) {
                            item(key = "history-summary") {
                                // One quiet line, from the already-loaded
                                // history (no new data).
                                val workoutCount =
                                    state.history.sumOf { it.workouts.size }
                                val totalVolume = state.history.sumOf { day ->
                                    day.workouts.sumOf { it.volumeKg }
                                }
                                Text(
                                    text = (if (workoutCount == 1) {
                                        "1 workout"
                                    } else {
                                        "$workoutCount workouts"
                                    }) + " · ${formatVolumeKg(totalVolume)} total volume",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = GymColors.OnSurfaceVariant,
                                    modifier = Modifier.padding(vertical = 8.dp)
                                )
                            }
                            state.history.forEach { day ->
                                item(key = "day-${day.dateLabel}") {
                                    Text(
                                        text = day.dateLabel,
                                        style = MaterialTheme.typography.titleSmall,
                                        color = GymColors.OnSurfaceVariant,
                                        modifier = Modifier
                                            .padding(top = 16.dp, bottom = 4.dp)
                                            .semantics { heading() }
                                    )
                                }
                                itemsIndexed(
                                    day.workouts,
                                    key = { _, it -> it.workout.id }
                                ) { index, summary ->
                                    HistoryRow(
                                        summary = summary,
                                        onOpen = { viewModel.selectWorkout(summary.workout.id) }
                                    )
                                    if (index < day.workouts.lastIndex) {
                                        HorizontalDivider(
                                            thickness = 1.dp,
                                            color = GymColors.OutlineVariant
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

    if (showCreateDialog) {
        TrainNameDialog(
            title = "Create routine",
            initialName = "",
            confirmLabel = "Create",
            placeholder = "e.g. Upper Body A",
            onDismiss = { showCreateDialog = false },
            onConfirm = { name ->
                viewModel.createRoutine(name)
                showCreateDialog = false
                tab = "routines"
            }
        )
    }

    pendingStart?.let { routine ->
        // The repository keeps a single active workout: starting another
        // routine would just return the in-progress one, so offer to
        // resume it instead of pretending a second session can start.
        TrainConfirmDialog(
            title = "Workout already in progress",
            text = "Finish or discard the current workout before starting " +
                "\"${routine.name}\".",
            confirmLabel = "Resume current",
            dismissLabel = "Cancel",
            onDismiss = { pendingStart = null },
            onConfirm = {
                pendingStart = null
                onResumeActive()
            }
        )
    }

    pendingDeleteRoutine?.let { routine ->
        TrainConfirmDialog(
            title = "Delete routine?",
            text = "\"${routine.name}\" will be removed. Past workouts logged " +
                "from it stay in your history.",
            confirmLabel = "Delete",
            destructive = true,
            onDismiss = { pendingDeleteRoutine = null },
            onConfirm = {
                pendingDeleteRoutine = null
                viewModel.deleteRoutine(routine.id)
            }
        )
    }

    state.errorMessage?.let { message ->
        AlertDialog(
            onDismissRequest = { viewModel.clearError() },
            containerColor = GymColors.SurfaceContainer,
            title = {
                Text(
                    text = "Something went wrong",
                    style = MaterialTheme.typography.titleLarge,
                    color = GymColors.OnSurface
                )
            },
            text = {
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = GymColors.OnSurfaceVariant
                )
            },
            confirmButton = {
                GymPrimaryButton(text = "OK", onClick = { viewModel.clearError() })
            }
        )
    }
}

/**
 * Flat routine row: name + one meta line, a quiet Start text action, and
 * edit/duplicate/delete behind the overflow. Tapping the row opens the
 * routine detail (the edit surface). [startEmphasised] is false while a
 * workout is in progress, when Resume owns the volt emphasis.
 */
@Composable
private fun RoutineRow(
    summary: RoutineSummary,
    startEmphasised: Boolean,
    onOpen: () -> Unit,
    onStart: () -> Unit,
    onDuplicate: () -> Unit,
    onDelete: () -> Unit
) {
    var menuExpanded by remember { mutableStateOf(false) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .heightIn(min = 48.dp)
                .clickable(role = Role.Button, onClick = onOpen)
                .semantics {
                    contentDescription = "Open ${summary.routine.name}"
                }
                .padding(vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = summary.routine.name,
                style = MaterialTheme.typography.titleMedium,
                color = GymColors.OnSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = buildString {
                    append(
                        if (summary.exerciseCount == 1) "1 exercise"
                        else "${summary.exerciseCount} exercises"
                    )
                    if (summary.exerciseNames.isNotEmpty()) {
                        append(" · ")
                        append(
                            summary.exerciseNames.take(3).joinToString(", ") +
                                if (summary.exerciseNames.size > 3) "…" else ""
                        )
                    }
                },
                style = MaterialTheme.typography.bodySmall,
                color = GymColors.OnSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Row(
            modifier = Modifier
                .heightIn(min = 48.dp)
                .clickable(role = Role.Button, onClick = onStart)
                .semantics {
                    contentDescription = "Start ${summary.routine.name}"
                }
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(
                imageVector = GymIcons.PlayCircle,
                contentDescription = null,
                tint = if (startEmphasised) GymColors.Primary
                else GymColors.OnSurfaceVariant,
                modifier = Modifier.size(20.dp)
            )
            Text(
                text = "Start",
                style = MaterialTheme.typography.labelLarge,
                color = if (startEmphasised) GymColors.Primary
                else GymColors.OnSurfaceVariant,
                fontWeight = FontWeight.SemiBold
            )
        }
        Box {
            Row(
                modifier = Modifier
                    .size(48.dp)
                    .clickable(role = Role.Button) { menuExpanded = true }
                    .semantics {
                        contentDescription = "More actions for ${summary.routine.name}"
                    },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                Text(
                    text = "⋯",
                    style = MaterialTheme.typography.titleLarge,
                    color = GymColors.OnSurfaceVariant
                )
            }
            DropdownMenu(
                expanded = menuExpanded,
                onDismissRequest = { menuExpanded = false }
            ) {
                DropdownMenuItem(
                    text = { Text("Edit routine") },
                    onClick = {
                        menuExpanded = false
                        onOpen()
                    }
                )
                DropdownMenuItem(
                    text = { Text("Duplicate routine") },
                    onClick = {
                        menuExpanded = false
                        onDuplicate()
                    }
                )
                DropdownMenuItem(
                    text = { Text("Delete routine") },
                    onClick = {
                        menuExpanded = false
                        onDelete()
                    }
                )
            }
        }
    }
}

/** Flat history row: name + one meta line; tap opens the workout. */
@Composable
private fun HistoryRow(
    summary: WorkoutSummary,
    onOpen: () -> Unit
) {
    val workout = summary.workout
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .clickable(role = Role.Button, onClick = onOpen)
            .semantics {
                contentDescription = "Open ${workoutDisplayName(workout)} workout"
            }
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = workoutDisplayName(workout),
                style = MaterialTheme.typography.titleMedium,
                color = GymColors.OnSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = listOf(
                    formatTimeOfDay(workout.startedAt),
                    LoggingMath.formatDuration(summary.durationSec),
                    formatVolumeKg(summary.volumeKg),
                    if (summary.completedSetCount == 1) "1 set"
                    else "${summary.completedSetCount} sets"
                ).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = GymColors.OnSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (summary.exerciseNames.isNotEmpty()) {
                Text(
                    text = summary.exerciseNames.take(3).joinToString(", ") +
                        if (summary.exerciseNames.size > 3) "…" else "",
                    style = MaterialTheme.typography.bodySmall,
                    color = GymColors.OnSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        Icon(
            imageVector = GymIcons.ChevronRight,
            contentDescription = null,
            tint = GymColors.OnSurfaceVariant,
            modifier = Modifier.size(20.dp)
        )
    }
}

/** Plain section title (no telemetry eyebrow), heading semantics, and an
 *  optional 48dp text action. Shared with the routine detail screen. */
@Composable
internal fun TrainSectionHeader(
    title: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 16.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = GymColors.OnSurface,
            modifier = Modifier
                .weight(1f)
                .semantics { heading() }
        )
        if (actionLabel != null && onAction != null) {
            Row(
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .clickable(role = Role.Button, onClick = onAction)
                    .padding(horizontal = 4.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = actionLabel,
                    style = MaterialTheme.typography.labelLarge,
                    color = GymColors.Primary
                )
            }
        }
    }
}

@Composable
private fun TrainNotFound(
    message: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(GymColors.Background)
            .statusBarsPadding()
            .padding(horizontal = 20.dp)
            .padding(top = 20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        GymIconCircleButton(
            icon = GymIcons.ArrowBack,
            contentDescription = "Back",
            onClick = onBack,
            size = 48.dp
        )
        Text(
            text = message,
            style = MaterialTheme.typography.titleLarge,
            color = GymColors.OnSurface
        )
        Text(
            text = "It may have been deleted. Head back to Train to " +
                "pick another one.",
            style = MaterialTheme.typography.bodyMedium,
            color = GymColors.OnSurfaceVariant
        )
        Row(
            modifier = Modifier
                .heightIn(min = 48.dp)
                .clickable(role = Role.Button, onClick = onBack)
                .padding(vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Back to Train",
                style = MaterialTheme.typography.labelLarge,
                color = GymColors.Primary
            )
        }
    }
}

/** Single-name entry dialog shared by create/rename flows in this package. */
@Composable
internal fun TrainNameDialog(
    title: String,
    initialName: String,
    confirmLabel: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
    placeholder: String = ""
) {
    var name by rememberSaveable(initialName) { mutableStateOf(initialName) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = GymColors.SurfaceContainer,
        title = {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                color = GymColors.OnSurface
            )
        },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text("Name") },
                placeholder = if (placeholder.isNotEmpty()) {
                    { Text(placeholder) }
                } else null,
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                colors = libraryTextFieldColors(),
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            GymPrimaryButton(
                text = confirmLabel,
                onClick = { onConfirm(name.trim()) },
                enabled = name.isNotBlank()
            )
        },
        dismissButton = {
            GymSecondaryButton(text = "Cancel", onClick = onDismiss)
        }
    )
}

@Composable
internal fun TrainConfirmDialog(
    title: String,
    text: String,
    confirmLabel: String,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
    dismissLabel: String = "Cancel",
    destructive: Boolean = false
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = GymColors.SurfaceContainer,
        title = {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                color = GymColors.OnSurface
            )
        },
        text = {
            Text(
                text = text,
                style = MaterialTheme.typography.bodyMedium,
                color = GymColors.OnSurfaceVariant
            )
        },
        confirmButton = {
            if (destructive) {
                GymPrimaryButton(
                    text = confirmLabel,
                    onClick = onConfirm,
                    containerColor = GymColors.Error,
                    contentColor = GymColors.OnSurface
                )
            } else {
                GymPrimaryButton(text = confirmLabel, onClick = onConfirm)
            }
        },
        dismissButton = {
            GymSecondaryButton(text = dismissLabel, onClick = onDismiss)
        }
    )
}

// ---- Shared formatting (same package: detail screens) ----

internal fun workoutDisplayName(workout: WorkoutEntity): String =
    workout.name.trim().ifEmpty { "Workout" }

internal fun formatTimeOfDay(epochMillis: Long): String =
    SimpleDateFormat("HH:mm", Locale.US).format(Date(epochMillis))

internal fun formatDateTime(epochMillis: Long): String =
    SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date(epochMillis))

/** 1240.0 -> "1,240 kg"; 82.5 -> "82.5 kg". */
internal fun formatVolumeKg(volumeKg: Double): String =
    if (volumeKg == volumeKg.toLong().toDouble()) {
        String.format(Locale.US, "%,d kg", volumeKg.toLong())
    } else {
        String.format(Locale.US, "%,.1f kg", volumeKg)
    }

/** Editable weight text: 80.0 -> "80", 82.5 -> "82.5", null -> "". */
internal fun formatWeightInput(weightKg: Double?): String = when {
    weightKg == null -> ""
    weightKg == weightKg.toLong().toDouble() -> weightKg.toLong().toString()
    else -> String.format(Locale.US, "%.2f", weightKg).trimEnd('0').trimEnd('.')
}
