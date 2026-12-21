package com.evertrail.gymcoach.ui.screens

import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
import com.evertrail.gymcoach.ui.theme.GymMono
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Train tab (Batch 2): routines (starter templates + mine) and workout
 * history grouped by date. Routine/workout detail navigation is internal
 * state via [TrainViewModel] selection; starting a routine creates the
 * active workout in the ViewModel, then [onStartRoutine] lets the caller
 * switch to the active-workout tab.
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
                    .padding(horizontal = 16.dp)
                    .padding(top = 20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(GymColors.Primary),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = GymIcons.Dumbbell,
                                contentDescription = null,
                                tint = GymColors.OnPrimary,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Column {
                            Text(
                                text = "Train",
                                style = MaterialTheme.typography.headlineLarge,
                                color = GymColors.OnSurface
                            )
                            Text(
                                text = "${state.routines.size} routines • " +
                                    "${state.history.sumOf { it.workouts.size }} workouts logged",
                                style = GymMono.Small,
                                color = GymColors.OnSurfaceVariant
                            )
                        }
                    }
                    GymIconCircleButton(
                        icon = GymIcons.Add,
                        contentDescription = "Create routine",
                        onClick = { showCreateDialog = true },
                        size = 44.dp
                    )
                }

                if (hasActiveWorkout) {
                    GymCard(
                        containerColor = GymColors.PrimaryContainer,
                        borderColor = GymColors.Primary,
                        contentPadding = PaddingValues(16.dp)
                    ) {
                        Text(
                            text = "Workout in progress",
                            style = MaterialTheme.typography.titleMedium,
                            color = GymColors.OnPrimaryContainer
                        )
                        Text(
                            text = state.activeWorkout?.name?.takeIf { it.isNotBlank() }
                                ?: "Your current session is still open.",
                            style = MaterialTheme.typography.bodySmall,
                            color = GymColors.OnPrimaryContainer
                        )
                        GymPrimaryButton(
                            text = "Resume workout",
                            icon = GymIcons.PlayCircle,
                            onClick = onResumeActive,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GymPillChip(
                        label = "Routines",
                        selected = tab == "routines",
                        onClick = { tab = "routines" },
                        modifier = Modifier.heightIn(min = 44.dp)
                    )
                    GymPillChip(
                        label = "History",
                        selected = tab == "history",
                        onClick = { tab = "history" },
                        modifier = Modifier.heightIn(min = 44.dp)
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
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        contentPadding = PaddingValues(bottom = 24.dp)
                    ) {
                        item(key = "my-routines-header") {
                            TrainSectionHeader(
                                title = "My routines",
                                actionLabel = "+ New",
                                onAction = { showCreateDialog = true }
                            )
                        }
                        if (state.myRoutines.isEmpty()) {
                            item(key = "my-routines-empty") {
                                GymCard(contentPadding = PaddingValues(20.dp)) {
                                    Text(
                                        text = "No routines of your own yet",
                                        style = MaterialTheme.typography.titleMedium,
                                        color = GymColors.OnSurface
                                    )
                                    Text(
                                        text = "Create one from scratch, or duplicate a " +
                                            "starter template below and make it yours.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = GymColors.OnSurfaceVariant
                                    )
                                    GymSecondaryButton(
                                        text = "Create routine",
                                        icon = GymIcons.Add,
                                        onClick = { showCreateDialog = true },
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                            }
                        } else {
                            items(state.myRoutines, key = { it.routine.id }) { summary ->
                                RoutineRow(
                                    summary = summary,
                                    onOpen = { viewModel.selectRoutine(summary.routine.id) },
                                    onStart = { requestStart(summary.routine) },
                                    onDuplicate = {
                                        viewModel.duplicateRoutine(summary.routine.id)
                                    },
                                    onDelete = { pendingDeleteRoutine = summary.routine }
                                )
                            }
                        }

                        if (state.templates.isNotEmpty()) {
                            item(key = "templates-header") {
                                TrainSectionHeader(title = "Starter templates")
                            }
                            items(state.templates, key = { it.routine.id }) { summary ->
                                RoutineRow(
                                    summary = summary,
                                    onOpen = { viewModel.selectRoutine(summary.routine.id) },
                                    onStart = { requestStart(summary.routine) },
                                    onDuplicate = {
                                        viewModel.duplicateRoutine(summary.routine.id)
                                    },
                                    onDelete = { pendingDeleteRoutine = summary.routine }
                                )
                            }
                        }
                    }
                } else {
                    if (state.history.isEmpty()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            GymCard(contentPadding = PaddingValues(20.dp)) {
                                Text(
                                    text = "No finished workouts yet",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = GymColors.OnSurface
                                )
                                Text(
                                    text = "Start a routine and finish the session — " +
                                        "it will show up here with its duration and volume.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = GymColors.OnSurfaceVariant
                                )
                                GymSecondaryButton(
                                    text = "Browse routines",
                                    onClick = { tab = "routines" },
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            contentPadding = PaddingValues(bottom = 24.dp)
                        ) {
                            state.history.forEach { day ->
                                item(key = "day-${day.dateLabel}") {
                                    Text(
                                        text = day.dateLabel,
                                        style = GymMono.Small.copy(
                                            fontWeight = FontWeight.Bold,
                                            letterSpacing = 0.8.sp
                                        ),
                                        color = GymColors.OnSurfaceVariant,
                                        modifier = Modifier.padding(top = 8.dp)
                                    )
                                }
                                items(day.workouts, key = { it.workout.id }) { summary ->
                                    HistoryRow(
                                        summary = summary,
                                        onOpen = { viewModel.selectWorkout(summary.workout.id) }
                                    )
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

@Composable
private fun RoutineRow(
    summary: RoutineSummary,
    onOpen: () -> Unit,
    onStart: () -> Unit,
    onDuplicate: () -> Unit,
    onDelete: () -> Unit
) {
    GymCard(onClick = onOpen, contentPadding = PaddingValues(16.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = summary.routine.name,
                    style = MaterialTheme.typography.titleMedium,
                    color = GymColors.OnSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = buildString {
                        append(
                            if (summary.exerciseCount == 1) "1 exercise"
                            else "${summary.exerciseCount} exercises"
                        )
                        if (summary.routine.isTemplate) append(" • Template")
                    },
                    style = GymMono.Small,
                    color = GymColors.OnSurfaceVariant
                )
                if (summary.exerciseNames.isNotEmpty()) {
                    Text(
                        text = summary.exerciseNames.joinToString(", "),
                        style = MaterialTheme.typography.bodySmall,
                        color = GymColors.OnSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Icon(
                imageVector = GymIcons.ChevronRight,
                contentDescription = null,
                tint = GymColors.OnSurfaceVariant,
                modifier = Modifier.size(18.dp)
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            GymPrimaryButton(
                text = "Start",
                icon = GymIcons.PlayCircle,
                onClick = onStart,
                modifier = Modifier.weight(1f)
            )
            GymIconCircleButton(
                icon = GymIcons.Copy,
                contentDescription = "Duplicate ${summary.routine.name}",
                onClick = onDuplicate,
                size = 52.dp
            )
            GymIconCircleButton(
                icon = GymIcons.Delete,
                contentDescription = "Delete ${summary.routine.name}",
                onClick = onDelete,
                size = 52.dp,
                iconTint = GymColors.Error
            )
        }
    }
}

@Composable
private fun HistoryRow(
    summary: WorkoutSummary,
    onOpen: () -> Unit
) {
    val workout = summary.workout
    GymCard(onClick = onOpen, contentPadding = PaddingValues(16.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = workoutDisplayName(workout),
                    style = MaterialTheme.typography.titleMedium,
                    color = GymColors.OnSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = listOf(
                        formatTimeOfDay(workout.startedAt),
                        LoggingMath.formatDuration(summary.durationSec),
                        formatVolumeKg(summary.volumeKg),
                        if (summary.completedSetCount == 1) "1 set"
                        else "${summary.completedSetCount} sets"
                    ).joinToString(" • "),
                    style = GymMono.Small,
                    color = GymColors.OnSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (summary.exerciseNames.isNotEmpty()) {
                    Text(
                        text = summary.exerciseNames.joinToString(", "),
                        style = MaterialTheme.typography.bodySmall,
                        color = GymColors.OnSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Icon(
                imageVector = GymIcons.ChevronRight,
                contentDescription = null,
                tint = GymColors.OnSurfaceVariant,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

@Composable
internal fun TrainSectionHeader(
    title: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title.uppercase(),
            style = MaterialTheme.typography.labelSmall.copy(
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.8.sp
            ),
            color = GymColors.OnSurfaceVariant
        )
        if (actionLabel != null && onAction != null) {
            GymPillChip(
                label = actionLabel,
                selected = false,
                onClick = onAction,
                modifier = Modifier.heightIn(min = 40.dp)
            )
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
            .padding(horizontal = 16.dp)
            .padding(top = 20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        GymIconCircleButton(
            icon = GymIcons.ArrowBack,
            contentDescription = "Back",
            onClick = onBack,
            size = 44.dp
        )
        GymCard(contentPadding = PaddingValues(20.dp)) {
            Text(
                text = message,
                style = MaterialTheme.typography.titleMedium,
                color = GymColors.OnSurface
            )
            GymSecondaryButton(
                text = "Back to Train",
                onClick = onBack,
                modifier = Modifier.fillMaxWidth()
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
