package com.evertrail.gymcoach.ui.screens

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.evertrail.gymcoach.data.ExerciseEntity
import com.evertrail.gymcoach.data.SetEntryEntity
import com.evertrail.gymcoach.data.WorkoutEntity
import com.evertrail.gymcoach.domain.LoggingMath
import com.evertrail.gymcoach.feature.train.WorkoutExerciseWithSets
import com.evertrail.gymcoach.ui.components.EmptyState
import com.evertrail.gymcoach.ui.components.GymCard
import com.evertrail.gymcoach.ui.components.GymIconCircleButton
import com.evertrail.gymcoach.ui.components.GymIcons
import com.evertrail.gymcoach.ui.components.GymPillChip
import com.evertrail.gymcoach.ui.components.GymPrimaryButton
import com.evertrail.gymcoach.ui.components.GymSecondaryButton
import com.evertrail.gymcoach.ui.components.GymSetTypeChip
import com.evertrail.gymcoach.ui.components.StatBlock
import com.evertrail.gymcoach.ui.components.TelemetryLabel
import com.evertrail.gymcoach.ui.components.gymSetRowColors
import com.evertrail.gymcoach.ui.components.scoreAccentColor
import com.evertrail.gymcoach.ui.theme.GymColors
import com.evertrail.gymcoach.ui.theme.GymMono
import com.evertrail.gymcoach.ui.theme.GymTokens
import com.evertrail.gymcoach.ui.theme.tabular

/**
 * Past-workout detail (Batch 2): rename, notes, editable sets
 * (weight / reps / type / completed), add/remove sets and exercises,
 * duplicate and delete. Stateless; [TrainScreen] wires the callbacks.
 * Weight/reps fields commit on focus loss so typing is never fought by
 * database re-emissions. [formScores] maps a set entry id to its latest
 * form score (Batch 4), shown as a badge on that set row.
 */
@Composable
fun WorkoutDetailScreen(
    workout: WorkoutEntity,
    exercisesWithSets: List<WorkoutExerciseWithSets>,
    exercises: List<ExerciseEntity>,
    onBack: () -> Unit,
    onRename: (String) -> Unit,
    onNotesChange: (String) -> Unit,
    onUpdateSet: (SetEntryEntity) -> Unit,
    onAddSet: (String) -> Unit,
    onDeleteSet: (String) -> Unit,
    onAddExercise: (String) -> Unit,
    onRemoveExercise: (String) -> Unit,
    onDuplicate: () -> Unit,
    onDelete: () -> Unit,
    formScores: Map<String, Int> = emptyMap(),
    modifier: Modifier = Modifier
) {
    var showRenameDialog by rememberSaveable { mutableStateOf(false) }
    var showDeleteDialog by rememberSaveable { mutableStateOf(false) }
    var showPicker by rememberSaveable { mutableStateOf(false) }
    var pendingRemoveExercise by remember { mutableStateOf<Pair<String, String>?>(null) }
    var pendingDeleteSet by remember { mutableStateOf<Pair<String, String>?>(null) }
    // Saveable so rotation/process death mid-typing keeps the draft;
    // leaving via Back saves it (below) instead of silently dropping it.
    var notes by rememberSaveable(workout.id) { mutableStateOf(workout.notes) }
    val exerciseById = remember(exercises) { exercises.associateBy { it.id } }

    // System back/gesture saves a notes draft too, same as the arrow.
    BackHandler {
        if (notes != workout.notes) onNotesChange(notes)
        onBack()
    }

    val allSets = exercisesWithSets.flatMap { it.sets }
    val completedSets = allSets.filter { it.completedAt != null }
    val durationSec = (((workout.endedAt ?: workout.startedAt) - workout.startedAt) / 1000L)
        .coerceAtLeast(0L)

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
            GymIconCircleButton(
                icon = GymIcons.ArrowBack,
                contentDescription = "Back",
                onClick = {
                    if (notes != workout.notes) onNotesChange(notes)
                    onBack()
                },
                size = 48.dp
            )
            GymPillChip(
                label = "Rename",
                selected = false,
                onClick = { showRenameDialog = true },
                modifier = Modifier.heightIn(min = 48.dp)
            )
        }

        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            TelemetryLabel(text = "Session logged", color = GymColors.Primary)
            Text(
                text = workoutDisplayName(workout),
                style = MaterialTheme.typography.displayMedium,
                color = GymColors.OnSurface
            )
            Text(
                text = formatDateTime(workout.startedAt),
                style = GymMono.Small,
                color = GymColors.OnSurfaceVariant
            )
        }

        GymCard(contentPadding = PaddingValues(20.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                StatBlock(
                    label = "Duration",
                    value = LoggingMath.formatDuration(durationSec),
                    modifier = Modifier.weight(1f),
                    compact = true
                )
                StatBlock(
                    label = "Total volume",
                    value = formatVolumeKg(
                        LoggingMath.workoutVolumeKg(completedSets)
                    ).removeSuffix(" kg"),
                    unit = "kg",
                    modifier = Modifier.weight(1f),
                    accentColor = GymColors.Primary,
                    compact = true
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                StatBlock(
                    label = "Sets done",
                    value = "${completedSets.size}/${allSets.size}",
                    modifier = Modifier.weight(1f),
                    compact = true
                )
                StatBlock(
                    label = "Exercises",
                    value = "${exercisesWithSets.size}",
                    modifier = Modifier.weight(1f),
                    compact = true
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            GymPrimaryButton(
                text = "Duplicate",
                icon = GymIcons.Copy,
                onClick = {
                    onDuplicate()
                    onBack()
                },
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 56.dp)
            )
            GymSecondaryButton(
                text = "Delete",
                icon = GymIcons.Delete,
                onClick = { showDeleteDialog = true },
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 56.dp)
            )
        }
        Text(
            text = "Duplicate starts a fresh copy as your active workout " +
                "(or a finished copy if one is already in progress).",
            style = MaterialTheme.typography.bodySmall,
            color = GymColors.OnSurfaceVariant
        )

        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            contentPadding = PaddingValues(bottom = 24.dp)
        ) {
            item(key = "notes") {
                GymCard(contentPadding = PaddingValues(20.dp)) {
                    TelemetryLabel(text = "Notes", color = GymColors.Primary)
                    OutlinedTextField(
                        value = notes,
                        onValueChange = { notes = it },
                        placeholder = { Text("How did it feel?") },
                        shape = RoundedCornerShape(12.dp),
                        colors = libraryTextFieldColors(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 72.dp)
                    )
                    if (notes != workout.notes) {
                        GymPrimaryButton(
                            text = "Save notes",
                            onClick = { onNotesChange(notes) },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }

            if (exercisesWithSets.isEmpty()) {
                item(key = "workout-empty") {
                    EmptyState(
                        title = "No exercises in this workout",
                        body = "Add an exercise below to log sets against it.",
                        icon = GymIcons.Dumbbell,
                        telemetryLabel = "SESSION",
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            items(exercisesWithSets, key = { it.workoutExercise.id }) { withSets ->
                val exercise = exerciseById[withSets.workoutExercise.exerciseId]
                WorkoutExerciseCard(
                    exerciseName = exercise?.name ?: "Exercise",
                    exerciseSubtitle = listOfNotNull(
                        exercise?.primaryMuscle?.let { prettyExerciseValue(it) }
                            ?.takeIf { it.isNotBlank() },
                        exercise?.equipment?.let { prettyExerciseValue(it) }
                            ?.takeIf { it.isNotBlank() }
                    ).joinToString(" • "),
                    sets = withSets.sets,
                    formScores = formScores,
                    onUpdateSet = onUpdateSet,
                    onAddSet = { onAddSet(withSets.workoutExercise.id) },
                    onDeleteSet = { setId ->
                        pendingDeleteSet = setId to (exercise?.name ?: "Exercise")
                    },
                    onRemoveExercise = {
                        pendingRemoveExercise =
                            withSets.workoutExercise.id to (exercise?.name ?: "Exercise")
                    }
                )
            }

            item(key = "add-exercise") {
                GymSecondaryButton(
                    text = "Add exercise",
                    icon = GymIcons.Add,
                    onClick = { showPicker = true },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 56.dp)
                )
            }
        }
    }

    if (showPicker) {
        ExercisePickerSheet(
            exercises = exercises,
            onPick = { exerciseId ->
                onAddExercise(exerciseId)
                showPicker = false
            },
            onDismiss = { showPicker = false }
        )
    }

    if (showRenameDialog) {
        TrainNameDialog(
            title = "Rename workout",
            initialName = workout.name,
            confirmLabel = "Save",
            placeholder = "e.g. Push Day",
            onDismiss = { showRenameDialog = false },
            onConfirm = { name ->
                onRename(name)
                showRenameDialog = false
            }
        )
    }

    if (showDeleteDialog) {
        TrainConfirmDialog(
            title = "Delete workout?",
            text = "\"${workoutDisplayName(workout)}\" and its sets will be " +
                "removed from your history.",
            confirmLabel = "Delete",
            destructive = true,
            onDismiss = { showDeleteDialog = false },
            onConfirm = {
                showDeleteDialog = false
                onDelete()
            }
        )
    }

    pendingDeleteSet?.let { (setId, exerciseName) ->
        TrainConfirmDialog(
            title = "Delete set?",
            text = "This $exerciseName set will be removed from the workout.",
            confirmLabel = "Delete",
            destructive = true,
            onDismiss = { pendingDeleteSet = null },
            onConfirm = {
                pendingDeleteSet = null
                onDeleteSet(setId)
            }
        )
    }

    pendingRemoveExercise?.let { (workoutExerciseId, exerciseName) ->
        TrainConfirmDialog(
            title = "Remove exercise?",
            text = "$exerciseName and its sets will be removed from this workout.",
            confirmLabel = "Remove",
            destructive = true,
            onDismiss = { pendingRemoveExercise = null },
            onConfirm = {
                pendingRemoveExercise = null
                onRemoveExercise(workoutExerciseId)
            }
        )
    }
}

@Composable
private fun WorkoutExerciseCard(
    exerciseName: String,
    exerciseSubtitle: String,
    sets: List<SetEntryEntity>,
    formScores: Map<String, Int>,
    onUpdateSet: (SetEntryEntity) -> Unit,
    onAddSet: () -> Unit,
    onDeleteSet: (String) -> Unit,
    onRemoveExercise: () -> Unit
) {
    val bestE1rm = sets
        .filter { it.completedAt != null }
        .mapNotNull { set ->
            val weight = set.weightKg
            val reps = set.reps
            if (weight != null && weight > 0.0 && reps != null && reps > 0) {
                LoggingMath.e1rmEpley(weight, reps)
            } else {
                null
            }
        }
        .maxOrNull()

    GymCard(contentPadding = PaddingValues(20.dp)) {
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
                    text = exerciseName,
                    style = MaterialTheme.typography.titleLarge,
                    color = GymColors.OnSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                val subtitle = listOf(
                    exerciseSubtitle,
                    bestE1rm?.let { "e1RM ~${formatVolumeKg(it)}" } ?: ""
                ).filter { it.isNotBlank() }.joinToString(" • ")
                if (subtitle.isNotBlank()) {
                    Text(
                        text = subtitle,
                        style = GymMono.Small,
                        color = GymColors.OnSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            GymIconCircleButton(
                icon = GymIcons.Delete,
                contentDescription = "Remove $exerciseName from workout",
                onClick = onRemoveExercise,
                size = 48.dp,
                iconTint = GymColors.OnSurfaceVariant
            )
        }

        if (sets.isEmpty()) {
            Text(
                text = "No sets logged.",
                style = MaterialTheme.typography.bodySmall,
                color = GymColors.OnSurfaceVariant
            )
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                SetColumnLabel("Type", Modifier.width(56.dp))
                SetColumnLabel("kg", Modifier.width(76.dp))
                SetColumnLabel("Reps", Modifier.width(56.dp))
                SetColumnLabel("Done", Modifier.width(44.dp))
                Spacer(Modifier.width(36.dp))
            }
            sets.forEach { set ->
                SetRow(
                    set = set,
                    exerciseName = exerciseName,
                    formScore = formScores[set.id],
                    onUpdateSet = onUpdateSet,
                    onDeleteSet = { onDeleteSet(set.id) }
                )
            }
        }

        GymSecondaryButton(
            text = "Add set",
            icon = GymIcons.Add,
            onClick = onAddSet,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
        )
    }
}

@Composable
private fun SetColumnLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text.uppercase(),
        style = GymTokens.Type.TelemetryLabel,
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
    onUpdateSet: (SetEntryEntity) -> Unit,
    onDeleteSet: () -> Unit
) {
    val focusManager = LocalFocusManager.current
    var weightText by remember(set.id) { mutableStateOf(formatWeightInput(set.weightKg)) }
    var repsText by remember(set.id) { mutableStateOf(set.reps?.toString() ?: "") }
    var weightFocused by remember(set.id) { mutableStateOf(false) }
    var repsFocused by remember(set.id) { mutableStateOf(false) }
    val completed = set.completedAt != null

    // Keep the fields in sync with the stored set (e.g. after an
    // import or another edit) without fighting active typing.
    androidx.compose.runtime.LaunchedEffect(set.weightKg, weightFocused) {
        if (!weightFocused) weightText = formatWeightInput(set.weightKg)
    }
    androidx.compose.runtime.LaunchedEffect(set.reps, repsFocused) {
        if (!repsFocused) repsText = set.reps?.toString() ?: ""
    }

    fun commitWeight() {
        // Accept comma decimals; reject non-finite values ("NaN" and
        // "Infinity" parse as doubles and previously got stored,
        // corrupting volume math and making JSON backup impossible)
        // and implausible magnitudes from a stray extra digit.
        val trimmed = weightText.trim().replace(',', '.')
        val parsed = if (trimmed.isEmpty()) null else trimmed.toDoubleOrNull()
        when {
            trimmed.isNotEmpty() &&
                (parsed == null || !parsed.isFinite() || parsed < 0.0 || parsed > 2000.0) ->
                weightText = formatWeightInput(set.weightKg)
            parsed != set.weightKg -> onUpdateSet(set.copy(weightKg = parsed))
        }
    }

    fun commitReps() {
        val trimmed = repsText.trim()
        val parsed = if (trimmed.isEmpty()) null else trimmed.toIntOrNull()
        when {
            trimmed.isNotEmpty() && (parsed == null || parsed < 0 || parsed > 10_000) ->
                repsText = set.reps?.toString() ?: ""
            parsed != set.reps -> onUpdateSet(set.copy(reps = parsed))
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(gymSetRowColors(set.setType, completed).rowContainer)
                .padding(vertical = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Set type: tap to cycle warmup -> working -> drop -> failure.
            GymSetTypeChip(
                setType = set.setType,
                modifier = Modifier.width(56.dp),
                completed = completed,
                onClick = { onUpdateSet(set.copy(setType = nextSetType(set.setType))) },
                contentDescription =
                    "$exerciseName set type ${set.setType}, tap to change"
            )

            OutlinedTextField(
                value = weightText,
                onValueChange = { weightText = it },
                placeholder = { Text("0", textAlign = TextAlign.Center) },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                colors = libraryTextFieldColors(),
                textStyle = MaterialTheme.typography.titleMedium.tabular()
                    .copy(textAlign = TextAlign.Center),
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Decimal,
                    imeAction = ImeAction.Done
                ),
                keyboardActions = KeyboardActions(onDone = { focusManager.clearFocus() }),
                modifier = Modifier
                    .width(76.dp)
                    .heightIn(min = 56.dp)
                    .onFocusChanged { focusState ->
                        val wasFocused = weightFocused
                        weightFocused = focusState.isFocused
                        if (wasFocused && !focusState.isFocused) commitWeight()
                    }
                    .semantics { contentDescription = "$exerciseName weight in kilograms" }
            )

            OutlinedTextField(
                value = repsText,
                onValueChange = { repsText = it },
                placeholder = { Text("0", textAlign = TextAlign.Center) },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                colors = libraryTextFieldColors(),
                textStyle = MaterialTheme.typography.titleMedium.tabular()
                    .copy(textAlign = TextAlign.Center),
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Number,
                    imeAction = ImeAction.Done
                ),
                keyboardActions = KeyboardActions(onDone = { focusManager.clearFocus() }),
                modifier = Modifier
                    .width(56.dp)
                    .heightIn(min = 56.dp)
                    .onFocusChanged { focusState ->
                        val wasFocused = repsFocused
                        repsFocused = focusState.isFocused
                        if (wasFocused && !focusState.isFocused) commitReps()
                    }
                    .semantics { contentDescription = "$exerciseName reps" }
            )

            Box(
                modifier = Modifier
                    .size(52.dp)
                    .clip(CircleShape)
                    .background(if (completed) GymColors.Primary else GymColors.SurfaceContainerHigh)
                    .border(
                        1.dp,
                        if (completed) GymColors.Primary else GymColors.OutlineVariant,
                        CircleShape
                    )
                    .clickable {
                        onUpdateSet(
                            set.copy(
                                completedAt = if (completed) null
                                else System.currentTimeMillis()
                            )
                        )
                    }
                    .semantics {
                        contentDescription = if (completed) {
                            "Mark $exerciseName set not completed"
                        } else {
                            "Mark $exerciseName set completed"
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = GymIcons.CheckCircle,
                    contentDescription = null,
                    tint = if (completed) GymColors.OnPrimary else GymColors.OnSurfaceVariant,
                    modifier = Modifier.size(22.dp)
                )
            }

            Box(
                modifier = Modifier
                    .width(48.dp)
                    .height(52.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onDeleteSet)
                    .semantics { contentDescription = "Delete $exerciseName set" },
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "✕",
                    style = MaterialTheme.typography.titleMedium,
                    color = GymColors.OnSurfaceVariant
                )
            }
        }
        if (formScore != null) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                DetailFormScoreBadge(score = formScore, exerciseName = exerciseName)
            }
        }
    }
}

/** Latest form score for a set, e.g. "Form 82", tinted by score band. */
@Composable
private fun DetailFormScoreBadge(score: Int, exerciseName: String) {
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
            text = "FORM $score",
            style = GymTokens.Type.TelemetryLabel,
            color = accent,
            maxLines = 1
        )
    }
}

private fun nextSetType(setType: String): String = when (setType.lowercase()) {
    "warmup" -> "working"
    "working" -> "drop"
    "drop" -> "failure"
    else -> "warmup"
}
