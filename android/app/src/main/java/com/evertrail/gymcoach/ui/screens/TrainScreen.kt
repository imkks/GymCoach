package com.evertrail.gymcoach.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.evertrail.gymcoach.data.RoutineEntity
import com.evertrail.gymcoach.data.WorkoutEntity
import com.evertrail.gymcoach.domain.LoggingMath
import com.evertrail.gymcoach.feature.train.RoutineSummary
import com.evertrail.gymcoach.feature.train.TrainViewModel
import com.evertrail.gymcoach.feature.train.WorkoutSummary
import com.evertrail.gymcoach.ui.components.GymIconCircleButton
import com.evertrail.gymcoach.ui.components.GymIcons
import com.evertrail.gymcoach.ui.components.GymMenuAction
import com.evertrail.gymcoach.ui.components.GymOverflowButton
import com.evertrail.gymcoach.ui.components.GymProfileHeaderButton
import com.evertrail.gymcoach.ui.components.GymPrimaryButton
import com.evertrail.gymcoach.ui.components.GymSecondaryButton
import com.evertrail.gymcoach.ui.theme.GymColors
import com.evertrail.gymcoach.ui.theme.tabular
import android.content.Context
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Train tab (final design): fixed header — date eyebrow, "Train",
 * profile icon top-right (no +; Profile is not a tab) — over one
 * scrolling column. The start section is neutral and equal-weight
 * (Choose a routine / Empty workout / Repeat last workout, plus a
 * quiet rest-day option): no assumed-routine hero, no nudge toward a
 * guessed session. Readiness/targets ([todayContent]) sit under it,
 * then a quiet Exercises library row, routines as flat rows with a
 * quiet Start and "+ New routine" inside the section, and Recent
 * workouts below (full history expands under it). Export/import moved
 * to Profile with the rest of the settings.
 *
 * There is no resume card here: the active-workout dock above the
 * bottom bar is the one resume surface, so while a workout is in
 * progress the start options collapse to one quiet line. Routine /
 * workout detail navigation is internal state via [TrainViewModel]
 * selection; [onStartRoutine] lets the caller create the active
 * workout (with adaptation targets applied) and switch to it.
 * Repeat-last duplicates the last finished workout into a new active
 * one (same path as Workout detail's duplicate).
 */
@Composable
fun TrainScreen(
    viewModel: TrainViewModel,
    onStartRoutine: (RoutineEntity) -> Unit,
    onResumeActive: () -> Unit,
    hasActiveWorkout: Boolean,
    modifier: Modifier = Modifier,
    onOpenLibrary: () -> Unit = {},
    onOpenProfile: () -> Unit = {},
    onStartEmpty: () -> Unit = {},
    todayContent: @Composable () -> Unit = {}
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    var showCreateDialog by rememberSaveable { mutableStateOf(false) }
    var showAllHistory by rememberSaveable { mutableStateOf(false) }
    var pendingStart by remember { mutableStateOf<RoutineEntity?>(null) }
    var pendingDeleteRoutine by remember { mutableStateOf<RoutineEntity?>(null) }

    // Rest day persists for the calendar day only (simple prefs flag,
    // keyed by date so it clears itself tomorrow). No streak language
    // anywhere near it.
    val todayKey = remember {
        SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
    }
    val uiPrefs = remember(context) {
        context.getSharedPreferences("gymcoach_ui", Context.MODE_PRIVATE)
    }
    var restDay by rememberSaveable {
        mutableStateOf(uiPrefs.getString("rest_day_date", null) == todayKey)
    }
    fun setRestDay(value: Boolean) {
        restDay = value
        uiPrefs.edit()
            .putString("rest_day_date", if (value) todayKey else null)
            .apply()
    }

    fun requestStart(routine: RoutineEntity) {
        if (hasActiveWorkout) {
            pendingStart = routine
        } else {
            // The caller starts it (MainActivity applies adaptation
            // targets via ActiveWorkoutViewModel.startFromRoutine).
            onStartRoutine(routine)
        }
    }

    val lastWorkout = state.history.firstOrNull()?.workouts?.firstOrNull()
    val recentWorkouts = remember(state.history) {
        state.history.flatMap { it.workouts }.take(5)
    }
    val totalWorkouts = remember(state.history) {
        state.history.sumOf { it.workouts.size }
    }
    // "Last done" per routine, from the already-loaded history.
    val lastDoneByRoutine = remember(state.history) {
        val map = mutableMapOf<String, Long>()
        state.history.forEach { day ->
            day.workouts.forEach { summary ->
                val routineId = summary.workout.routineId ?: return@forEach
                val startedAt = summary.workout.startedAt
                if (startedAt > (map[routineId] ?: 0L)) map[routineId] = startedAt
            }
        }
        map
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
            ) {
                // Fixed header: date, title, profile icon. The content
                // below scrolls; header and bottom nav never move.
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp)
                        .padding(top = 20.dp, bottom = 8.dp)
                ) {
                    Text(
                        text = remember {
                            SimpleDateFormat("EEEE, d MMM", Locale.US)
                                .format(Date())
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = GymColors.OnSurfaceVariant
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Train",
                            style = MaterialTheme.typography.headlineLarge,
                            color = GymColors.OnSurface,
                            modifier = Modifier
                                .weight(1f)
                                .semantics { heading() }
                        )
                        GymProfileHeaderButton(onClick = onOpenProfile)
                    }
                }

                // Item order is fixed at the top (start, today,
                // library, routines header = index 3) so "Choose a
                // routine" can scroll straight to the routines.
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp),
                    contentPadding = PaddingValues(top = 8.dp, bottom = 24.dp)
                ) {
                    item(key = "start") {
                        when {
                            hasActiveWorkout -> Text(
                                text = "Workout in progress — resume it " +
                                    "from the bar below.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = GymColors.OnSurfaceVariant,
                                modifier = Modifier.padding(vertical = 12.dp)
                            )

                            restDay -> Column(
                                modifier = Modifier.padding(bottom = 8.dp)
                            ) {
                                Text(
                                    text = "Rest day — not training today.",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = GymColors.OnSurface,
                                    modifier = Modifier
                                        .padding(top = 8.dp)
                                        .semantics { heading() }
                                )
                                Row(
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .clickable(role = Role.Button) {
                                            setRestDay(false)
                                        }
                                        .padding(vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "Start a workout anyway",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = GymColors.OnSurfaceVariant
                                    )
                                }
                            }

                            else -> Column {
                                Text(
                                    text = "Start a workout",
                                    style = MaterialTheme.typography.titleLarge,
                                    color = GymColors.OnSurface,
                                    modifier = Modifier
                                        .padding(top = 8.dp, bottom = 4.dp)
                                        .semantics { heading() }
                                )
                                StartOptionRow(
                                    title = "Choose a routine",
                                    onClick = {
                                        scope.launch {
                                            listState.animateScrollToItem(3)
                                        }
                                    }
                                )
                                HorizontalDivider(
                                    thickness = 1.dp,
                                    color = GymColors.OutlineVariant
                                )
                                StartOptionRow(
                                    title = "Empty workout",
                                    onClick = onStartEmpty
                                )
                                if (lastWorkout != null) {
                                    HorizontalDivider(
                                        thickness = 1.dp,
                                        color = GymColors.OutlineVariant
                                    )
                                    StartOptionRow(
                                        title = "Repeat last workout",
                                        subtitle = workoutDisplayName(
                                            lastWorkout.workout
                                        ) + " · " + formatDayShort(
                                            lastWorkout.workout.startedAt
                                        ),
                                        onClick = {
                                            viewModel.duplicateWorkout(
                                                lastWorkout.workout.id
                                            ) { becameActive ->
                                                if (becameActive) {
                                                    onResumeActive()
                                                }
                                            }
                                        }
                                    )
                                }
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp)
                                        .clickable(role = Role.Button) {
                                            setRestDay(true)
                                        }
                                        .semantics {
                                            contentDescription =
                                                "Rest day, not training today"
                                        }
                                        .padding(vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "Rest day — not training today",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = GymColors.OnSurfaceVariant
                                    )
                                }
                            }
                        }
                    }

                    // Readiness / deload / targets, under the start
                    // options so they never gate starting.
                    item(key = "today") {
                        Column(modifier = Modifier.padding(bottom = 8.dp)) {
                            todayContent()
                        }
                    }

                    // Exercises demoted out of the tab bar: the library
                    // is one quiet row here (and in the picker
                    // mid-workout).
                    item(key = "library-entry") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .clickable(role = Role.Button, onClick = onOpenLibrary)
                                .semantics {
                                    contentDescription = "Open exercise library"
                                }
                                .padding(top = 8.dp, bottom = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Icon(
                                imageVector = GymIcons.Dumbbell,
                                contentDescription = null,
                                tint = GymColors.OnSurfaceVariant,
                                modifier = Modifier.size(20.dp)
                            )
                            Text(
                                text = "Exercises",
                                style = MaterialTheme.typography.titleMedium,
                                color = GymColors.OnSurface,
                                modifier = Modifier.weight(1f)
                            )
                            Icon(
                                imageVector = GymIcons.ChevronRight,
                                contentDescription = null,
                                tint = GymColors.OnSurfaceVariant,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }

                    item(key = "routines-header") {
                        Text(
                            text = "Routines",
                            style = MaterialTheme.typography.titleLarge,
                            color = GymColors.OnSurface,
                            modifier = Modifier
                                .padding(top = 24.dp, bottom = 4.dp)
                                .semantics { heading() }
                        )
                    }

                    if (state.isLoading && state.routines.isEmpty() &&
                        state.history.isEmpty()
                    ) {
                        item(key = "loading") {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 24.dp),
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
                        }
                    } else {
                        if (state.myRoutines.isNotEmpty() &&
                            state.templates.isNotEmpty()
                        ) {
                            item(key = "my-routines-header") {
                                TrainSectionHeader(title = "My routines")
                            }
                        }
                        if (state.myRoutines.isEmpty() &&
                            state.templates.isEmpty()
                        ) {
                            item(key = "routines-empty") {
                                Text(
                                    text = "No routines yet — create one " +
                                        "below, or start an empty workout " +
                                        "and add exercises as you go.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = GymColors.OnSurfaceVariant,
                                    modifier = Modifier.padding(vertical = 12.dp)
                                )
                            }
                        }
                        itemsIndexed(
                            state.myRoutines,
                            key = { _, it -> "my-" + it.routine.id }
                        ) { index, summary ->
                            RoutineRow(
                                summary = summary,
                                lastDoneAt = lastDoneByRoutine[summary.routine.id],
                                onOpen = { viewModel.selectRoutine(summary.routine.id) },
                                onStart = { requestStart(summary.routine) },
                                onDuplicate = {
                                    viewModel.duplicateRoutine(summary.routine.id)
                                },
                                onDelete = { pendingDeleteRoutine = summary.routine }
                            )
                            if (index < state.myRoutines.lastIndex ||
                                state.templates.isNotEmpty()
                            ) {
                                HorizontalDivider(
                                    thickness = 1.dp,
                                    color = GymColors.OutlineVariant
                                )
                            }
                        }
                        if (state.templates.isNotEmpty()) {
                            if (state.myRoutines.isNotEmpty()) {
                                item(key = "templates-header") {
                                    TrainSectionHeader(title = "Starter routines")
                                }
                            }
                            itemsIndexed(
                                state.templates,
                                key = { _, it -> "tpl-" + it.routine.id }
                            ) { index, summary ->
                                RoutineRow(
                                    summary = summary,
                                    lastDoneAt = lastDoneByRoutine[summary.routine.id],
                                    onOpen = {
                                        viewModel.selectRoutine(summary.routine.id)
                                    },
                                    onStart = { requestStart(summary.routine) },
                                    onDuplicate = {
                                        viewModel.duplicateRoutine(summary.routine.id)
                                    },
                                    onDelete = {
                                        pendingDeleteRoutine = summary.routine
                                    }
                                )
                                if (index < state.templates.lastIndex) {
                                    HorizontalDivider(
                                        thickness = 1.dp,
                                        color = GymColors.OutlineVariant
                                    )
                                }
                            }
                        }

                        // Create lives inside the Routines section, not
                        // in the header.
                        item(key = "new-routine") {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .clickable(role = Role.Button) {
                                        showCreateDialog = true
                                    }
                                    .semantics {
                                        contentDescription = "Create a new routine"
                                    }
                                    .padding(vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "+ New routine",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = GymColors.OnSurfaceVariant
                                )
                            }
                        }

                        item(key = "recent-header") {
                            Text(
                                text = "Recent",
                                style = MaterialTheme.typography.titleLarge,
                                color = GymColors.OnSurface,
                                modifier = Modifier
                                    .padding(top = 24.dp, bottom = 4.dp)
                                    .semantics { heading() }
                            )
                        }
                        if (recentWorkouts.isEmpty()) {
                            item(key = "recent-empty") {
                                Text(
                                    text = "No finished workouts yet. Start " +
                                        "a routine and finish the session — " +
                                        "it will show up here with its " +
                                        "duration and volume.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = GymColors.OnSurfaceVariant,
                                    modifier = Modifier.padding(vertical = 12.dp)
                                )
                            }
                        } else {
                            itemsIndexed(
                                recentWorkouts,
                                key = { _, it -> "recent-" + it.workout.id }
                            ) { index, summary ->
                                HistoryRow(
                                    summary = summary,
                                    showDayPrefix = true,
                                    onOpen = {
                                        viewModel.selectWorkout(summary.workout.id)
                                    }
                                )
                                if (index < recentWorkouts.lastIndex) {
                                    HorizontalDivider(
                                        thickness = 1.dp,
                                        color = GymColors.OutlineVariant
                                    )
                                }
                            }
                            if (totalWorkouts > recentWorkouts.size) {
                                item(key = "all-history-toggle") {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(min = 48.dp)
                                            .clickable(role = Role.Button) {
                                                showAllHistory = !showAllHistory
                                            }
                                            .semantics {
                                                contentDescription = "All history"
                                                stateDescription = if (showAllHistory) {
                                                    "Expanded"
                                                } else {
                                                    "Collapsed"
                                                }
                                            }
                                            .padding(vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Text(
                                            text = "All history",
                                            style = MaterialTheme.typography.labelLarge,
                                            color = GymColors.OnSurfaceVariant,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Icon(
                                            imageVector = if (showAllHistory) {
                                                GymIcons.ChevronUp
                                            } else {
                                                GymIcons.ChevronDown
                                            },
                                            contentDescription = null,
                                            tint = GymColors.OnSurfaceVariant,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }
                            }
                            if (showAllHistory) {
                                item(key = "history-summary") {
                                    val totalVolume = state.history.sumOf { day ->
                                        day.workouts.sumOf { it.volumeKg }
                                    }
                                    Text(
                                        text = (if (totalWorkouts == 1) {
                                            "1 workout"
                                        } else {
                                            "$totalWorkouts workouts"
                                        }) + " · ${formatVolumeKg(totalVolume)}" +
                                            " total volume",
                                        style = MaterialTheme.typography.bodyMedium
                                            .tabular(),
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
                                        key = { _, it -> "hist-" + it.workout.id }
                                    ) { index, summary ->
                                        HistoryRow(
                                            summary = summary,
                                            showDayPrefix = false,
                                            onOpen = {
                                                viewModel.selectWorkout(
                                                    summary.workout.id
                                                )
                                            }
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
 * One neutral start option: flat row, same weight as its siblings, no
 * card, no volt — the choice is the user's, not the app's guess.
 */
@Composable
private fun StartOptionRow(
    title: String,
    subtitle: String? = null,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = title }
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = GymColors.OnSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (subtitle != null) {
                Text(
                    text = subtitle,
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

/**
 * Flat routine row: name + one meta line, a quiet Start text action
 * (muted text, no volt on every row), and
 * edit/duplicate/delete behind the overflow. Tapping the row opens the
 * routine detail (the edit surface).
 */
@Composable
private fun RoutineRow(
    summary: RoutineSummary,
    lastDoneAt: Long?,
    onOpen: () -> Unit,
    onStart: () -> Unit,
    onDuplicate: () -> Unit,
    onDelete: () -> Unit
) {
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
                    if (lastDoneAt != null) {
                        append(" · Last done ")
                        append(formatLastDone(lastDoneAt))
                    } else if (summary.exerciseNames.isNotEmpty()) {
                        append(" · ")
                        append(
                            summary.exerciseNames.take(3).joinToString(", ") +
                                if (summary.exerciseNames.size > 3) "…" else ""
                        )
                    }
                },
                style = MaterialTheme.typography.bodySmall.tabular(),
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
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Start",
                style = MaterialTheme.typography.labelLarge,
                color = GymColors.OnSurfaceVariant
            )
        }
        GymOverflowButton(
            contentDescription = "More actions for ${summary.routine.name}",
            containerColor = Color.Transparent,
            actions = listOf(
                GymMenuAction(label = "Edit routine", onClick = onOpen),
                GymMenuAction(label = "Duplicate routine", onClick = onDuplicate),
                GymMenuAction(
                    label = "Delete routine",
                    onClick = onDelete,
                    destructive = true
                )
            )
        )
    }
}

/**
 * Flat history row. In Recent it reads "Mon · Push Day A" with the
 * duration/volume trailing (tabular); under a day header in All
 * history the day prefix drops and the meta line carries time, sets.
 * Tap opens the workout.
 */
@Composable
private fun HistoryRow(
    summary: WorkoutSummary,
    showDayPrefix: Boolean,
    onOpen: () -> Unit
) {
    val workout = summary.workout
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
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
                text = if (showDayPrefix) {
                    formatDayShort(workout.startedAt) + " · " +
                        workoutDisplayName(workout)
                } else {
                    workoutDisplayName(workout)
                },
                style = MaterialTheme.typography.titleMedium,
                color = GymColors.OnSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (!showDayPrefix) {
                Text(
                    text = listOf(
                        formatTimeOfDay(workout.startedAt),
                        if (summary.completedSetCount == 1) "1 set"
                        else "${summary.completedSetCount} sets"
                    ).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall.tabular(),
                    color = GymColors.OnSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        Text(
            text = LoggingMath.formatDuration(summary.durationSec) +
                " · " + formatVolumeKg(summary.volumeKg),
            style = MaterialTheme.typography.bodyMedium.tabular(),
            color = GymColors.OnSurfaceVariant,
            maxLines = 1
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
                    color = GymColors.OnSurface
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
                .padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Back to Train",
                style = MaterialTheme.typography.labelLarge,
                color = GymColors.OnSurface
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

/** "Mon" for a workout start, for Recent rows and Repeat-last meta. */
internal fun formatDayShort(epochMillis: Long): String =
    SimpleDateFormat("EEE", Locale.US).format(Date(epochMillis))

/**
 * "Last done" label: Today / Yesterday / weekday within the last week,
 * "3w ago" within two months, else a short date. Derived from the
 * real workout timestamp only.
 */
internal fun formatLastDone(epochMillis: Long): String {
    val dayMs = 24L * 60L * 60L * 1000L
    val startOfDay = { millis: Long ->
        val cal = java.util.Calendar.getInstance()
        cal.timeInMillis = millis
        cal.set(java.util.Calendar.HOUR_OF_DAY, 0)
        cal.set(java.util.Calendar.MINUTE, 0)
        cal.set(java.util.Calendar.SECOND, 0)
        cal.set(java.util.Calendar.MILLISECOND, 0)
        cal.timeInMillis
    }
    val daysAgo = ((startOfDay(System.currentTimeMillis()) -
        startOfDay(epochMillis)) / dayMs).toInt()
    return when {
        daysAgo <= 0 -> "today"
        daysAgo == 1 -> "yesterday"
        daysAgo < 7 -> formatDayShort(epochMillis)
        daysAgo < 60 -> "${daysAgo / 7}w ago"
        else -> SimpleDateFormat("d MMM", Locale.US).format(Date(epochMillis))
    }
}
