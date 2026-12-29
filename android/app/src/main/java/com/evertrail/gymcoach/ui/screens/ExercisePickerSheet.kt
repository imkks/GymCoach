package com.evertrail.gymcoach.ui.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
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
import com.evertrail.gymcoach.ui.components.GymGroupedCard
import com.evertrail.gymcoach.ui.components.GymIcons
import com.evertrail.gymcoach.ui.components.GymPillChip
import com.evertrail.gymcoach.ui.components.GymPrimaryButton
import com.evertrail.gymcoach.ui.components.TrackerIcons
import com.evertrail.gymcoach.ui.components.rememberReducedMotion
import com.evertrail.gymcoach.ui.theme.GymColors
import com.evertrail.gymcoach.ui.theme.GymMono
import kotlinx.coroutines.launch

/**
 * Reusable exercise picker (Batch 2): search + list over the exercise
 * catalog, reporting the picked exercise id via [onPick]. Self-contained
 * overload: loads (and seeds) from [ExerciseRepository] itself, so any
 * screen can drop it in with just dismiss/pick callbacks.
 *
 * Final design: ~85% sheet, sticky search + muscle chips (equipment
 * / difficulty / favorites behind the same Filters chip as the
 * library), scrolling rows grouped into hairline cards identical to
 * the library
 * ([ExerciseFlatRow], muted "Form check" marker only for full
 * checks), tap to select (volt check), and a sticky thumb-zone
 * "Add to workout" footer that confirms the selection. [onPick]
 * fires once per selected exercise, in selection order.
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
    onCreateCustom: ((name: String) -> Unit)? = null,
    // Footer names the real destination (workout vs routine).
    addDestinationLabel: String = "workout"
) {
    var query by rememberSaveable { mutableStateOf("") }
    var selectedMuscle by rememberSaveable { mutableStateOf<String?>(null) }
    var selectedEquipment by rememberSaveable { mutableStateOf<String?>(null) }
    var selectedDifficulty by rememberSaveable { mutableStateOf<String?>(null) }
    var favoritesOnly by rememberSaveable { mutableStateOf(false) }
    var filtersExpanded by rememberSaveable { mutableStateOf(false) }
    var selectedIds by remember { mutableStateOf<List<String>>(emptyList()) }

    val muscles = remember(exercises) {
        exercises.map { it.primaryMuscle }.filter { it.isNotBlank() }
            .distinct().sorted()
    }
    val equipments = remember(exercises) {
        exercises.map { it.equipment }.filter { it.isNotBlank() }
            .distinct().sorted()
    }
    val difficulties = remember(exercises) {
        exercises.map { it.difficulty }.filter { it.isNotBlank() }
            .distinct().sorted()
    }
    val hiddenFilterCount = listOf(
        selectedEquipment != null,
        selectedDifficulty != null,
        favoritesOnly
    ).count { it }
    val results = remember(
        exercises, query, selectedMuscle, selectedEquipment,
        selectedDifficulty, favoritesOnly, priorityIds
    ) {
        ExerciseFilter.filter(
            exercises = exercises,
            query = query,
            muscle = selectedMuscle,
            equipment = selectedEquipment,
            difficulty = selectedDifficulty,
            favoritesOnly = favoritesOnly,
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
                .fillMaxHeight(0.85f)
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Sticky sheet header: title + plain close.
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = "Add exercise",
                        style = MaterialTheme.typography.headlineMedium,
                        color = GymColors.OnSurface
                    )
                    Text(
                        text = when {
                            isLoading -> "Loading catalog…"
                            selectedIds.isNotEmpty() ->
                                if (selectedIds.size == 1) {
                                    "1 selected"
                                } else {
                                    "${selectedIds.size} selected"
                                }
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
                        .clickable(onClick = onDismiss)
                        .semantics { contentDescription = "Close exercise picker" },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = TrackerIcons.Close,
                        contentDescription = null,
                        tint = GymColors.OnSurfaceVariant,
                        modifier = Modifier.size(24.dp)
                    )
                }
            }

            // Sticky search + chips; only the list below scrolls.
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = {
                    Text(
                        text = "Search exercises",
                        color = GymColors.OnSurfaceVariant
                    )
                },
                singleLine = true,
                // Card treatment, matching the library search field.
                shape = RoundedCornerShape(16.dp),
                colors = libraryTextFieldColors(),
                leadingIcon = {
                    Icon(
                        imageVector = GymIcons.Search,
                        contentDescription = null,
                        tint = GymColors.OnSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                },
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
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 56.dp)
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                GymPillChip(
                    label = "All",
                    selected = selectedMuscle == null,
                    onClick = { selectedMuscle = null }
                )
                muscles.forEach { muscle ->
                    GymPillChip(
                        label = prettyExerciseValue(muscle),
                        selected = selectedMuscle == muscle,
                        onClick = {
                            selectedMuscle =
                                if (selectedMuscle == muscle) null else muscle
                        }
                    )
                }
                FiltersToggleChip(
                    activeCount = hiddenFilterCount,
                    expanded = filtersExpanded,
                    onToggle = { filtersExpanded = !filtersExpanded }
                )
            }

            if (filtersExpanded) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    GymPillChip(
                        label = "Favorites",
                        selected = favoritesOnly,
                        onClick = { favoritesOnly = !favoritesOnly },
                        leadingIcon = TrackerIcons.Star
                    )
                    if (equipments.isNotEmpty()) {
                        LibraryFilterRow(
                            label = "Equipment",
                            options = equipments,
                            selected = selectedEquipment,
                            onSelect = { selectedEquipment = it }
                        )
                    }
                    if (difficulties.isNotEmpty()) {
                        LibraryFilterRow(
                            label = "Difficulty",
                            options = difficulties,
                            selected = selectedDifficulty,
                            onSelect = { selectedDifficulty = it }
                        )
                    }
                }
            }

            when {
                isLoading -> {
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
                            text = "Loading exercises…",
                            style = MaterialTheme.typography.bodyMedium,
                            color = GymColors.OnSurfaceVariant
                        )
                    }
                }

                results.isEmpty() && !canCreateCustom -> {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                    ) {
                        EmptyState(
                            title = "No exercises match",
                            body = "Try a different search or clear the filters, " +
                                "or create a custom exercise from your search.",
                            icon = GymIcons.Search,
                            actionLabel = "Clear search & filters",
                            onAction = {
                                query = ""
                                selectedMuscle = null
                                selectedEquipment = null
                                selectedDifficulty = null
                                favoritesOnly = false
                            },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }

                else -> {
                    // Grouped cards per chunk, as in the library, so
                    // the LazyColumn still recycles.
                    val chunks = remember(results) {
                        results.chunked(EXERCISE_CHUNK_SIZE)
                    }
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        contentPadding = PaddingValues(bottom = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        if (canCreateCustom) {
                            item(key = "create-custom") {
                                GymGroupedCard {
                                    CreateCustomRow(
                                        name = trimmedQuery,
                                        onCreate = {
                                            onCreateCustom?.invoke(trimmedQuery)
                                        }
                                    )
                                }
                            }
                        }
                        itemsIndexed(
                            chunks,
                            key = { _, chunk -> chunk.first().id }
                        ) { _, chunk ->
                            GymGroupedCard {
                                chunk.forEachIndexed { index, exercise ->
                                    if (index > 0) {
                                        HorizontalDivider(
                                            thickness = 1.dp,
                                            color = GymColors.OutlineVariant
                                        )
                                    }
                                    val isSelected = exercise.id in selectedIds
                                    ExerciseFlatRow(
                                        exercise = exercise,
                                        selected = isSelected,
                                        showCapabilityMarker = !isSelected,
                                        onClick = {
                                            selectedIds = if (isSelected) {
                                                selectedIds - exercise.id
                                            } else {
                                                selectedIds + exercise.id
                                            }
                                        }
                                    ) {
                                        if (isSelected) {
                                            SelectedCheckBadge()
                                        } else if (exercise.isFavorite) {
                                            Icon(
                                                imageVector = TrackerIcons.Star,
                                                contentDescription = "Favorite",
                                                tint = GymColors.OnSurfaceVariant,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Sticky thumb-zone footer: confirms the selection.
            GymPrimaryButton(
                text = when (selectedIds.size) {
                    0, 1 -> "Add to $addDestinationLabel"
                    else -> "Add ${selectedIds.size} to $addDestinationLabel"
                },
                onClick = {
                    selectedIds.forEach { onPick(it) }
                    onDismiss()
                },
                enabled = selectedIds.isNotEmpty(),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 60.dp)
            )
        }
    }
}

/** One-tap custom exercise creation from the search text, so a missing
 *  exercise never forces a trip to the library mid-workout. Flat
 *  hairline row matching [ExerciseFlatRow], not a card. */
@Composable
private fun CreateCustomRow(name: String, onCreate: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .clickable(onClick = onCreate)
            .semantics { contentDescription = "Create custom exercise $name" }
            .padding(vertical = 12.dp),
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
                style = MaterialTheme.typography.bodySmall,
                color = GymColors.OnSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Icon(
            imageVector = GymIcons.Add,
            contentDescription = null,
            tint = GymColors.OnSurfaceVariant,
            modifier = Modifier.size(24.dp)
        )
    }
}

/**
 * Volt selected check with a short scale pop on selection. Scale is
 * applied in the layer phase only; animator scale 0 (reduced
 * motion) shows it settled at full size.
 */
@Composable
private fun SelectedCheckBadge() {
    val reducedMotion = rememberReducedMotion()
    val scale = remember {
        Animatable(if (reducedMotion) 1f else 0.6f)
    }
    LaunchedEffect(scale, reducedMotion) {
        if (!reducedMotion && scale.value < 1f) {
            scale.animateTo(
                targetValue = 1f,
                animationSpec = spring(
                    dampingRatio = 0.55f,
                    stiffness = 700f
                )
            )
        }
    }
    Box(
        modifier = Modifier
            .size(28.dp)
            .graphicsLayer {
                scaleX = scale.value
                scaleY = scale.value
            }
            .clip(CircleShape)
            .background(GymColors.Primary),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = TrackerIcons.Check,
            contentDescription = null,
            tint = GymColors.OnPrimary,
            modifier = Modifier.size(16.dp)
        )
    }
}
