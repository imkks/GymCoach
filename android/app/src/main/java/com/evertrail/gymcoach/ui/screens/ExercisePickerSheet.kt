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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.evertrail.gymcoach.data.ExerciseEntity
import com.evertrail.gymcoach.data.ExerciseFilter
import com.evertrail.gymcoach.data.ExerciseRepository
import com.evertrail.gymcoach.ui.components.EmptyState
import com.evertrail.gymcoach.ui.components.GymCard
import com.evertrail.gymcoach.ui.components.GymIcons
import com.evertrail.gymcoach.ui.components.TelemetryLabel
import com.evertrail.gymcoach.ui.components.ExerciseCapabilityBadge
import com.evertrail.gymcoach.ui.theme.GymColors
import com.evertrail.gymcoach.ui.theme.GymMono

/**
 * Reusable exercise picker (Batch 2): search + list over the exercise
 * catalog, reporting the picked exercise id via [onPick]. Self-contained
 * overload: loads (and seeds) from [ExerciseRepository] itself, so any
 * screen can drop it in with just dismiss/pick callbacks.
 */
@Composable
fun ExercisePickerSheet(
    onDismiss: () -> Unit,
    onPick: (exerciseId: String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val repository = remember(context) {
        ExerciseRepository.create(context.applicationContext)
    }
    var seedAttempted by remember { mutableStateOf(false) }
    LaunchedEffect(repository) {
        try {
            repository.ensureSeeded()
        } catch (_: Exception) {
            // Show whatever is already stored.
        } finally {
            seedAttempted = true
        }
    }
    val exercises by repository.exercises.collectAsStateWithLifecycle(
        initialValue = emptyList()
    )
    // Recent/frequent picks float to the top so the exercises this
    // lifter actually does are one tap away. Stored locally (no schema):
    // a capped recent-id list plus pick counts.
    val prefs = remember(context) {
        context.applicationContext
            .getSharedPreferences(PICKER_PREFS, android.content.Context.MODE_PRIVATE)
    }
    val priorityIds = remember(prefs) {
        val recent = prefs.getString(KEY_RECENT, "")
            ?.split(',')?.filter { it.isNotBlank() } ?: emptyList()
        val counts = prefs.getString(KEY_COUNTS, "")
            ?.split(';')?.mapNotNull { entry ->
                val parts = entry.split('=')
                val count = parts.getOrNull(1)?.toIntOrNull()
                if (parts.size == 2 && count != null) parts[0] to count else null
            }?.toMap() ?: emptyMap()
        ExerciseFilter.priorityIds(recent, counts)
    }
    fun recordPick(exerciseId: String) {
        val recent = (listOf(exerciseId) + priorityIds)
            .distinct().take(MAX_RECENT)
        val counts = prefs.getString(KEY_COUNTS, "")
            ?.split(';')?.mapNotNull { entry ->
                val parts = entry.split('=')
                val count = parts.getOrNull(1)?.toIntOrNull()
                if (parts.size == 2 && count != null) parts[0] to count else null
            }?.toMap()?.toMutableMap() ?: mutableMapOf()
        counts[exerciseId] = (counts[exerciseId] ?: 0) + 1
        prefs.edit()
            .putString(KEY_RECENT, recent.joinToString(","))
            .putString(
                KEY_COUNTS,
                counts.entries.joinToString(";") { "${it.key}=${it.value}" }
            )
            .apply()
    }
    val scope = rememberCoroutineScope()
    ExercisePickerSheet(
        exercises = exercises,
        isLoading = exercises.isEmpty() && !seedAttempted,
        priorityIds = priorityIds,
        onDismiss = onDismiss,
        onPick = { exerciseId ->
            recordPick(exerciseId)
            onPick(exerciseId)
        },
        onCreateCustom = { name ->
            scope.launch {
                try {
                    val created = repository.createCustom(name, "Other", "")
                    recordPick(created.id)
                    onPick(created.id)
                } catch (_: Exception) {
                    // Stay in the picker; the lifter can pick existing.
                }
            }
        },
        modifier = modifier
    )
}

private const val PICKER_PREFS = "exercise_picker"
private const val KEY_RECENT = "recent_ids"
private const val KEY_COUNTS = "pick_counts"
private const val MAX_RECENT = 12

/** Stateless overload for callers that already hold the exercise list. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExercisePickerSheet(
    exercises: List<ExerciseEntity>,
    onDismiss: () -> Unit,
    onPick: (exerciseId: String) -> Unit,
    modifier: Modifier = Modifier,
    isLoading: Boolean = false,
    priorityIds: List<String> = emptyList(),
    /** Creates a custom exercise with this name and picks it; null hides
     *  the create row. */
    onCreateCustom: ((name: String) -> Unit)? = null
) {
    var query by rememberSaveable { mutableStateOf("") }
    val results = remember(exercises, query, priorityIds) {
        ExerciseFilter.filter(
            exercises = exercises,
            query = query,
            muscle = null,
            equipment = null,
            difficulty = null,
            favoritesOnly = false,
            priorityIds = priorityIds
        )
    }
    val trimmedQuery = query.trim()
    val canCreateCustom = onCreateCustom != null &&
        trimmedQuery.length >= 2 &&
        exercises.none { it.name.equals(trimmedQuery, ignoreCase = true) }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = GymColors.SurfaceContainerLow,
        modifier = modifier
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    TelemetryLabel(
                        text = "Exercise library",
                        color = GymColors.Primary
                    )
                    Text(
                        text = "Add exercise",
                        style = MaterialTheme.typography.displaySmall,
                        color = GymColors.OnSurface
                    )
                    Text(
                        text = when {
                            isLoading -> "Loading catalog…"
                            results.size == exercises.size ->
                                "${exercises.size} exercises"
                            else -> "${results.size} of ${exercises.size} exercises"
                        },
                        style = GymMono.Small,
                        color = GymColors.OnSurfaceVariant
                    )
                }
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(GymColors.SurfaceContainerHigh)
                        .border(1.dp, GymColors.OutlineVariant, CircleShape)
                        .clickable(onClick = onDismiss)
                        .semantics { contentDescription = "Close exercise picker" },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "✕",
                        style = MaterialTheme.typography.titleMedium,
                        color = GymColors.OnSurfaceVariant
                    )
                }
            }

            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = {
                    Text(
                        text = "Search exercises, muscles, equipment",
                        color = GymColors.OnSurfaceVariant
                    )
                },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                colors = libraryTextFieldColors(),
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
                            Text(
                                text = "✕",
                                style = MaterialTheme.typography.titleMedium,
                                color = GymColors.OnSurfaceVariant
                            )
                        }
                    }
                } else null,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 56.dp)
            )

            when {
                isLoading -> {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 180.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        CircularProgressIndicator(color = GymColors.Primary)
                        Spacer(Modifier.height(12.dp))
                        Text(
                            text = "Loading exercises…",
                            style = MaterialTheme.typography.bodyMedium,
                            color = GymColors.OnSurfaceVariant
                        )
                    }
                }

                results.isEmpty() && !canCreateCustom -> {
                    EmptyState(
                        title = "No exercises match",
                        body = "Try a different search.",
                        icon = GymIcons.Dumbbell,
                        telemetryLabel = "NO MATCHES",
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                else -> {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 520.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        contentPadding = PaddingValues(bottom = 8.dp)
                    ) {
                        if (canCreateCustom) {
                            item(key = "create-custom") {
                                CreateCustomRow(
                                    name = trimmedQuery,
                                    onCreate = {
                                        onCreateCustom?.invoke(trimmedQuery)
                                    }
                                )
                            }
                        }
                        items(results, key = { it.id }) { exercise ->
                            ExercisePickerRow(
                                exercise = exercise,
                                onPick = { onPick(exercise.id) }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ExercisePickerRow(
    exercise: ExerciseEntity,
    onPick: () -> Unit
) {
    GymCard(onClick = onPick, contentPadding = PaddingValues(16.dp)) {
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
                    text = exercise.name,
                    style = MaterialTheme.typography.titleMedium,
                    color = GymColors.OnSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = listOf(
                        prettyExerciseValue(exercise.primaryMuscle),
                        prettyExerciseValue(exercise.equipment),
                        if (exercise.isCustom) "Custom" else ""
                    ).filter { it.isNotBlank() }.joinToString(" • "),
                    style = GymMono.Small,
                    color = GymColors.OnSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ExerciseCapabilityBadge(slug = exercise.slug, formPresetKey = exercise.formPresetKey)
                    if (exercise.isFavorite) {
                        TelemetryLabel(
                            text = "★ Favorite",
                            color = GymColors.Primary
                        )
                    }
                }
            }
            Icon(
                imageVector = GymIcons.Add,
                contentDescription = "Add ${exercise.name}",
                tint = GymColors.Primary,
                modifier = Modifier.size(26.dp)
            )
        }
    }
}

/** One-tap custom exercise creation from the search text, so a missing
 *  exercise never forces a trip to the library mid-workout. */
@Composable
private fun CreateCustomRow(name: String, onCreate: () -> Unit) {
    GymCard(onClick = onCreate, contentPadding = PaddingValues(16.dp)) {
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
                    text = "Create \"$name\"",
                    style = MaterialTheme.typography.titleMedium,
                    color = GymColors.OnSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "Custom exercise · log only",
                    style = GymMono.Small,
                    color = GymColors.OnSurfaceVariant,
                    maxLines = 1
                )
            }
            Icon(
                imageVector = GymIcons.Add,
                contentDescription = "Create custom exercise $name",
                tint = GymColors.Primary,
                modifier = Modifier.size(26.dp)
            )
        }
    }
}
