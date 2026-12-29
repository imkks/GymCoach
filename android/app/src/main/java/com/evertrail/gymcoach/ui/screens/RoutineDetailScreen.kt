package com.evertrail.gymcoach.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.evertrail.gymcoach.data.ExerciseEntity
import com.evertrail.gymcoach.data.RoutineEntity
import com.evertrail.gymcoach.data.RoutineExerciseEntity
import com.evertrail.gymcoach.ui.components.EmptyState
import com.evertrail.gymcoach.ui.components.GymGroupedCard
import com.evertrail.gymcoach.ui.components.GymIconChip
import com.evertrail.gymcoach.ui.components.GymIconCircleButton
import com.evertrail.gymcoach.ui.components.GymIcons
import com.evertrail.gymcoach.ui.components.GymMenuAction
import com.evertrail.gymcoach.ui.components.GymOverflowButton
import com.evertrail.gymcoach.ui.components.GymPillChip
import com.evertrail.gymcoach.ui.components.GymPrimaryButton
import com.evertrail.gymcoach.ui.theme.GymColors
import com.evertrail.gymcoach.ui.theme.tabular

/**
 * Routine detail, final design: fixed centered header (back, name,
 * overflow — rename / duplicate / delete live only there), honest
 * meta line, scrolling exercise rows grouped into hairline cards
 * (name, muted
 * "Form check" marker only for full checks, sets · reps; tap a row
 * to edit target sets/reps/rest with big steppers or remove it),
 * "+ Add exercise" in-flow, and the one volt primary — Start
 * workout — sticky in the thumb zone above the bottom nav.
 * Stateless; [TrainScreen] wires the callbacks.
 */
@Composable
fun RoutineDetailScreen(
    routine: RoutineEntity,
    items: List<RoutineExerciseEntity>,
    exercises: List<ExerciseEntity>,
    hasActiveWorkout: Boolean,
    onBack: () -> Unit,
    onRename: (String) -> Unit,
    onUpdateItem: (RoutineExerciseEntity) -> Unit,
    onRemoveItem: (String) -> Unit,
    onAddExercise: (String) -> Unit,
    onDuplicate: () -> Unit,
    onDelete: () -> Unit,
    onStart: () -> Unit,
    modifier: Modifier = Modifier
) {
    var showRenameDialog by rememberSaveable { mutableStateOf(false) }
    var showDeleteDialog by rememberSaveable { mutableStateOf(false) }
    var showPicker by rememberSaveable { mutableStateOf(false) }
    var pendingRemoveItem by remember { mutableStateOf<Pair<String, String>?>(null) }
    val exerciseById = remember(exercises) { exercises.associateBy { it.id } }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(GymColors.Background)
            .statusBarsPadding()
            .padding(horizontal = 20.dp)
            .padding(top = 12.dp, bottom = 16.dp)
    ) {
        // Fixed header: back, centered routine name, overflow only
        // (rename / duplicate / delete).
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            GymIconCircleButton(
                icon = GymIcons.ArrowBack,
                contentDescription = "Back",
                onClick = onBack,
                size = 48.dp,
                containerColor = androidx.compose.ui.graphics.Color.Transparent
            )
            Text(
                text = routine.name,
                style = MaterialTheme.typography.titleLarge,
                color = GymColors.OnSurface,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            GymOverflowButton(
                contentDescription = "Routine actions",
                containerColor = androidx.compose.ui.graphics.Color.Transparent,
                actions = listOf(
                    GymMenuAction(
                        label = "Rename routine",
                        onClick = { showRenameDialog = true }
                    ),
                    GymMenuAction(
                        label = "Duplicate routine",
                        icon = GymIcons.Copy,
                        onClick = {
                            // Back to the list so the new copy is visible.
                            onDuplicate()
                            onBack()
                        }
                    ),
                    GymMenuAction(
                        label = "Delete routine",
                        icon = GymIcons.Delete,
                        destructive = true,
                        onClick = { showDeleteDialog = true }
                    )
                )
            )
        }

        Text(
            text = buildString {
                append(
                    if (items.size == 1) "1 exercise" else "${items.size} exercises"
                )
                append(" · ")
                append(items.sumOf { it.targetSets.coerceAtLeast(0) })
                append(" target sets")
                if (routine.isTemplate) append(" · starter routine")
            },
            style = MaterialTheme.typography.bodyMedium.tabular(),
            color = GymColors.OnSurfaceVariant,
            modifier = Modifier.padding(top = 8.dp)
        )
        if (routine.notes.isNotBlank()) {
            Text(
                text = routine.notes,
                style = MaterialTheme.typography.bodyMedium,
                color = GymColors.OnSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp)
            )
        }

        // Grouped cards per chunk, as in the library/picker, so
        // the LazyColumn still recycles on long routines.
        val itemChunks = remember(items) { items.chunked(EXERCISE_CHUNK_SIZE) }
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .padding(top = 12.dp),
            contentPadding = PaddingValues(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (items.isEmpty()) {
                item(key = "routine-empty") {
                    EmptyState(
                        title = "No exercises yet",
                        body = "Add exercises from the library and set target " +
                            "sets, reps and rest for each one.",
                        icon = GymIcons.Dumbbell,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
            itemsIndexed(
                itemChunks,
                key = { _, chunk -> chunk.first().id }
            ) { _, chunk ->
                GymGroupedCard {
                    chunk.forEachIndexed { index, item ->
                        if (index > 0) {
                            HorizontalDivider(
                                thickness = 1.dp,
                                color = GymColors.OutlineVariant
                            )
                        }
                        RoutineExerciseRow(
                            item = item,
                            exercise = exerciseById[item.exerciseId],
                            onUpdateItem = onUpdateItem,
                            onRemove = {
                                pendingRemoveItem =
                                    item.id to (exerciseById[item.exerciseId]?.name
                                        ?: "Exercise")
                            }
                        )
                    }
                }
            }
            item(key = "add-exercise") {
                GymGroupedCard {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 56.dp)
                            .clickable { showPicker = true }
                            .semantics { contentDescription = "Add exercise" }
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        GymIconChip(icon = GymIcons.Add)
                        Text(
                            text = "Add exercise",
                            style = MaterialTheme.typography.bodyLarge,
                            color = GymColors.OnSurfaceVariant
                        )
                    }
                }
            }
        }

        // Sticky thumb-zone primary above the bottom nav.
        if (items.isEmpty()) {
            Text(
                text = "Add at least one exercise to start this routine.",
                style = MaterialTheme.typography.bodyMedium,
                color = GymColors.OnSurfaceVariant,
                modifier = Modifier.padding(bottom = 8.dp)
            )
        }
        GymPrimaryButton(
            text = if (hasActiveWorkout) "Start workout (one in progress)"
            else "Start workout",
            icon = GymIcons.Play,
            onClick = onStart,
            enabled = items.isNotEmpty(),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 60.dp)
        )
    }

    if (showPicker) {
        ExercisePickerSheet(
            addDestinationLabel = "routine",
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
            title = "Rename routine",
            initialName = routine.name,
            confirmLabel = "Save",
            onDismiss = { showRenameDialog = false },
            onConfirm = { name ->
                onRename(name)
                showRenameDialog = false
            }
        )
    }

    pendingRemoveItem?.let { (itemId, exerciseName) ->
        TrainConfirmDialog(
            title = "Remove exercise?",
            text = "$exerciseName and its targets will be removed from " +
                "this routine. Past workouts are not affected.",
            confirmLabel = "Remove",
            destructive = true,
            onDismiss = { pendingRemoveItem = null },
            onConfirm = {
                pendingRemoveItem = null
                onRemoveItem(itemId)
            }
        )
    }

    if (showDeleteDialog) {
        TrainConfirmDialog(
            title = "Delete routine?",
            text = "\"${routine.name}\" will be removed. Past workouts logged " +
                "from it stay in your history.",
            confirmLabel = "Delete",
            destructive = true,
            onDismiss = { showDeleteDialog = false },
            onConfirm = {
                showDeleteDialog = false
                onDelete()
            }
        )
    }
}

/**
 * Routine row inside a grouped card: Dumbbell chip, name + muted
 * Form check marker, sets · reps meta, chevron. Tap expands the
 * target steppers and remove action in place inside the card.
 */
@Composable
private fun RoutineExerciseRow(
    item: RoutineExerciseEntity,
    exercise: ExerciseEntity?,
    onUpdateItem: (RoutineExerciseEntity) -> Unit,
    onRemove: () -> Unit
) {
    val exerciseName = exercise?.name ?: "Exercise"
    val defaultRestSec = exercise?.defaultRestSec ?: 90
    val restSec = item.restSec ?: defaultRestSec
    var expanded by rememberSaveable(item.id) { mutableStateOf(false) }
    val repsLabel = when {
        item.targetRepsMin != null && item.targetRepsMax != null ->
            if (item.targetRepsMin == item.targetRepsMax) {
                "${item.targetRepsMin} reps"
            } else {
                "${item.targetRepsMin}-${item.targetRepsMax} reps"
            }
        item.targetRepsMin != null -> "${item.targetRepsMin}+ reps"
        item.targetRepsMax != null -> "up to ${item.targetRepsMax} reps"
        else -> null
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 64.dp)
                .clickable { expanded = !expanded }
                .semantics {
                    contentDescription =
                        if (expanded) "Collapse $exerciseName targets"
                        else "Edit $exerciseName targets"
                }
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            GymIconChip(icon = GymIcons.Dumbbell)
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = exerciseName,
                        style = MaterialTheme.typography.titleMedium,
                        color = GymColors.OnSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (exercise != null) {
                        ExerciseCapabilityBadgeIfFull(exercise = exercise)
                    }
                }
                Text(
                    text = listOfNotNull(
                        if (item.targetSets == 1) "1 set"
                        else "${item.targetSets} sets",
                        repsLabel
                    ).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall.tabular(),
                    color = GymColors.OnSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Icon(
                imageVector = if (expanded) GymIcons.ChevronUp else GymIcons.ChevronDown,
                contentDescription = null,
                tint = GymColors.OnSurfaceVariant,
                modifier = Modifier.size(20.dp)
            )
        }

        if (expanded) {
            Column(
                modifier = Modifier.padding(
                    start = 16.dp, end = 16.dp, bottom = 16.dp
                ),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
        TargetStepper(
            label = "Sets",
            valueLabel = item.targetSets.toString(),
            onDecrement = {
                onUpdateItem(item.copy(targetSets = (item.targetSets - 1).coerceAtLeast(1)))
            },
            onIncrement = {
                onUpdateItem(item.copy(targetSets = (item.targetSets + 1).coerceAtMost(20)))
            }
        )
        TargetStepper(
            label = "Reps min",
            valueLabel = item.targetRepsMin?.toString() ?: "—",
            onDecrement = {
                val current = item.targetRepsMin
                if (current != null) {
                    onUpdateItem(
                        item.copy(targetRepsMin = if (current <= 1) null else current - 1)
                    )
                }
            },
            onIncrement = {
                val next = ((item.targetRepsMin ?: 7) + 1).coerceAtMost(100)
                val max = item.targetRepsMax
                onUpdateItem(
                    item.copy(
                        targetRepsMin = next,
                        targetRepsMax = if (max != null && max < next) next else max
                    )
                )
            }
        )
        TargetStepper(
            label = "Reps max",
            valueLabel = item.targetRepsMax?.toString() ?: "—",
            onDecrement = {
                val current = item.targetRepsMax
                if (current != null) {
                    val next = if (current <= 1) null else current - 1
                    val min = item.targetRepsMin
                    onUpdateItem(
                        item.copy(
                            targetRepsMax = next,
                            targetRepsMin = if (next != null && min != null && min > next) {
                                next
                            } else {
                                min
                            }
                        )
                    )
                }
            },
            onIncrement = {
                val base = item.targetRepsMax ?: item.targetRepsMin ?: 11
                val next = (base + 1).coerceAtMost(100)
                onUpdateItem(item.copy(targetRepsMax = next))
            }
        )
        TargetStepper(
            label = "Rest",
            valueLabel = if (item.restSec == null) "${restSec}s (default)" else "${restSec}s",
            onDecrement = {
                onUpdateItem(item.copy(restSec = (restSec - 15).coerceAtLeast(0)))
            },
            onIncrement = {
                onUpdateItem(item.copy(restSec = (restSec + 15).coerceAtMost(600)))
            }
        )
        if (item.restSec != null) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                GymPillChip(
                    label = "Use default rest (${defaultRestSec}s)",
                    selected = false,
                    onClick = { onUpdateItem(item.copy(restSec = null)) },
                    modifier = Modifier.heightIn(min = 48.dp)
                )
            }
        }
        if (item.notes.isNotBlank()) {
            Text(
                text = item.notes,
                style = MaterialTheme.typography.bodyMedium,
                color = GymColors.OnSurfaceVariant
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .clickable(onClick = onRemove)
                .semantics {
                    contentDescription = "Remove $exerciseName from routine"
                }
                .padding(vertical = 8.dp),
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
                text = "Remove from routine",
                style = MaterialTheme.typography.bodyLarge,
                color = GymColors.OnSurfaceVariant
            )
        }
            }
        }
    }
}

/** Label + big − / + tap targets for one numeric target. */
@Composable
private fun TargetStepper(
    label: String,
    valueLabel: String,
    onDecrement: () -> Unit,
    onIncrement: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = GymColors.OnSurfaceVariant,
            modifier = Modifier.weight(1f)
        )
        StepperButton(symbol = "−", contentDescription = "Decrease $label", onClick = onDecrement)
        Text(
            text = valueLabel,
            style = MaterialTheme.typography.titleLarge.tabular()
                .copy(fontWeight = FontWeight.Bold),
            color = GymColors.OnSurface,
            textAlign = TextAlign.Center,
            maxLines = 1,
            modifier = Modifier.width(110.dp)
        )
        StepperButton(symbol = "+", contentDescription = "Increase $label", onClick = onIncrement)
    }
}

@Composable
private fun StepperButton(
    symbol: String,
    contentDescription: String,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(52.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(GymColors.SurfaceContainerHigh)
            .border(1.dp, GymColors.OutlineVariant, RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .semantics { this.contentDescription = contentDescription },
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = symbol,
            style = MaterialTheme.typography.headlineMedium,
            color = GymColors.OnSurface
        )
    }
}
