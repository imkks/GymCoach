package com.evertrail.gymcoach.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.evertrail.gymcoach.data.ExerciseEntity
import com.evertrail.gymcoach.feature.library.LibraryUiState
import com.evertrail.gymcoach.ui.components.*
import com.evertrail.gymcoach.ui.theme.GymColors
import com.evertrail.gymcoach.ui.theme.GymMono
import com.evertrail.gymcoach.ui.theme.GymMotion
import com.evertrail.gymcoach.ui.theme.GymTokens

/**
 * Exercise catalog library. Stateless: all state lives in
 * [LibraryUiState] and every interaction is hoisted to the caller.
 *
 * Decluttered: title + search first, only the muscle filter row shows
 * by default (equipment / difficulty / favorites live behind one
 * Filters expand), results are flat divider rows, and the capability
 * explainer is a quiet footer instead of a card on every visit.
 */
@Composable
fun ExerciseLibraryScreen(
    state: LibraryUiState,
    onQueryChange: (String) -> Unit,
    onMuscleChange: (String?) -> Unit,
    onEquipmentChange: (String?) -> Unit,
    onDifficultyChange: (String?) -> Unit,
    onFavoritesOnlyChange: (Boolean) -> Unit,
    onToggleFavorite: (String) -> Unit,
    onOpenExercise: (String) -> Unit,
    onCreateCustom: (name: String, muscle: String, equipment: String) -> Unit,
    modifier: Modifier = Modifier
) {
    var showCreateDialog by rememberSaveable { mutableStateOf(false) }
    var filtersExpanded by rememberSaveable { mutableStateOf(false) }
    // Filters hidden behind the expand (muscle stays visible by default).
    val hiddenFilterCount = listOf(
        state.selectedEquipment != null,
        state.selectedDifficulty != null,
        state.favoritesOnly
    ).count { it }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(GymColors.Background)
            .statusBarsPadding()
            .padding(horizontal = GymTokens.Spacing.ScreenPadding)
            .padding(top = 20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Header: title only (search placeholder carries the count).
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Exercises",
                style = MaterialTheme.typography.headlineLarge,
                color = GymColors.OnSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            GymIconCircleButton(
                icon = GymIcons.Add,
                contentDescription = "Add custom exercise",
                onClick = { showCreateDialog = true },
                size = 48.dp
            )
        }

        // Search
        OutlinedTextField(
            value = state.query,
            onValueChange = onQueryChange,
            placeholder = {
                Text(
                    text = if (state.allCount > 0) {
                        "Search ${state.allCount} exercises"
                    } else {
                        "Search exercises, muscles, equipment"
                    },
                    color = GymColors.OnSurfaceVariant
                )
            },
            singleLine = true,
            shape = RoundedCornerShape(12.dp),
            colors = libraryTextFieldColors(),
            trailingIcon = if (state.query.isNotEmpty()) {
                {
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .clickable { onQueryChange("") }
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
            modifier = Modifier.fillMaxWidth()
        )

        // One Filters expand for equipment / difficulty / favorites;
        // only the muscle row shows by default.
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .clip(CircleShape)
                    .background(
                        if (hiddenFilterCount > 0) GymColors.Primary
                        else GymColors.SurfaceContainerHigh
                    )
                    .border(
                        1.dp,
                        if (hiddenFilterCount > 0) GymColors.Primary
                        else GymColors.OutlineVariant,
                        CircleShape
                    )
                    .clickable { filtersExpanded = !filtersExpanded }
                    .semantics {
                        role = Role.Button
                        stateDescription = if (filtersExpanded) "Expanded" else "Collapsed"
                        contentDescription = if (hiddenFilterCount > 0) {
                            "Filters, $hiddenFilterCount active"
                        } else {
                            "Filters"
                        }
                    }
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = if (hiddenFilterCount > 0) "Filters · $hiddenFilterCount" else "Filters",
                    style = MaterialTheme.typography.labelLarge,
                    color = if (hiddenFilterCount > 0) GymColors.OnPrimary else GymColors.OnSurface,
                    maxLines = 1
                )
                Icon(
                    imageVector = if (filtersExpanded) GymIcons.ChevronUp else GymIcons.ChevronDown,
                    contentDescription = null,
                    tint = if (hiddenFilterCount > 0) GymColors.OnPrimary else GymColors.OnSurfaceVariant,
                    modifier = Modifier.size(16.dp)
                )
            }
            if (state.isLoading && state.allCount == 0) {
                Text(
                    text = "Loading catalog…",
                    style = GymMono.Small,
                    color = GymColors.OnSurfaceVariant,
                    maxLines = 1
                )
            } else if (state.exercises.size != state.allCount) {
                Text(
                    text = "${state.exercises.size} of ${state.allCount}",
                    style = GymMono.Small,
                    color = GymColors.OnSurfaceVariant,
                    maxLines = 1
                )
            }
        }

        AnimatedVisibility(
            visible = filtersExpanded,
            enter = fadeIn(tween(GymMotion.SURFACE_ENTER_MS)) + expandVertically(),
            exit = fadeOut(tween(GymMotion.SURFACE_EXIT_MS)) + shrinkVertically()
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                GymPillChip(
                    label = "★ Favorites",
                    selected = state.favoritesOnly,
                    onClick = { onFavoritesOnlyChange(!state.favoritesOnly) }
                )
                if (state.equipments.isNotEmpty()) {
                    LibraryFilterRow(
                        label = "Equipment",
                        options = state.equipments,
                        selected = state.selectedEquipment,
                        onSelect = onEquipmentChange
                    )
                }
                if (state.difficulties.isNotEmpty()) {
                    LibraryFilterRow(
                        label = "Difficulty",
                        options = state.difficulties,
                        selected = state.selectedDifficulty,
                        onSelect = onDifficultyChange
                    )
                }
            }
        }

        if (state.muscles.isNotEmpty()) {
            LibraryFilterRow(
                label = "Muscle",
                options = state.muscles,
                selected = state.selectedMuscle,
                onSelect = onMuscleChange
            )
        }

        // Results
        when {
            state.isLoading && state.exercises.isEmpty() -> {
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

            state.exercises.isEmpty() -> {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    EmptyState(
                        title = if (state.favoritesOnly) {
                            "No favorites match"
                        } else {
                            "No exercises match"
                        },
                        body = if (state.favoritesOnly) {
                            "Star an exercise to pin it here, or clear the search " +
                                "and filters to see the full catalog."
                        } else {
                            "Try a different search or clear the filters to see " +
                                "the full catalog."
                        },
                        icon = GymIcons.Dumbbell,
                        actionLabel = "Clear search & filters",
                        onAction = {
                            onQueryChange("")
                            onMuscleChange(null)
                            onEquipmentChange(null)
                            onDifficultyChange(null)
                            onFavoritesOnlyChange(false)
                        }
                    )
                }
            }

            else -> {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentPadding = PaddingValues(bottom = 24.dp)
                ) {
                    itemsIndexed(state.exercises, key = { _, it -> it.id }) { index, exercise ->
                        if (index > 0) {
                            HorizontalDivider(
                                thickness = 1.dp,
                                color = GymColors.OutlineVariant
                            )
                        }
                        ExerciseLibraryRow(
                            exercise = exercise,
                            onToggleFavorite = { onToggleFavorite(exercise.id) },
                            onOpen = { onOpenExercise(exercise.id) }
                        )
                    }
                    item(key = "add-custom") {
                        TextButton(
                            onClick = { showCreateDialog = true },
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) {
                            Text("+ Create custom exercise")
                        }
                    }
                    item(key = "capability-explainer") { CapabilityExplainerFooter() }
                }
            }
        }
    }

    if (showCreateDialog) {
        CreateCustomExerciseDialog(
            muscles = state.muscles,
            equipments = state.equipments,
            onDismiss = { showCreateDialog = false },
            onCreate = { name, muscle, equipment ->
                onCreateCustom(name, muscle, equipment)
                showCreateDialog = false
            }
        )
    }
}

@Composable
private fun LibraryFilterRow(
    label: String,
    options: List<String>,
    selected: String?,
    onSelect: (String?) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = GymColors.OnSurfaceVariant
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            GymPillChip(
                label = "All",
                selected = selected == null,
                onClick = { onSelect(null) }
            )
            options.forEach { option ->
                GymPillChip(
                    label = prettyExerciseValue(option),
                    selected = selected == option,
                    // Tapping the active chip again clears the filter.
                    onClick = { onSelect(if (selected == option) null else option) }
                )
            }
        }
    }
}

@Composable
private fun ExerciseLibraryRow(
    exercise: ExerciseEntity,
    onToggleFavorite: () -> Unit,
    onOpen: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable(onClick = onOpen)
            .semantics { role = Role.Button }
            .padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp)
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
                ).filter { it.isNotBlank() }.joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = GymColors.OnSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        // Badge only — its label already states the honest capability.
        ExerciseCapabilityBadge(slug = exercise.slug, formPresetKey = exercise.formPresetKey)
        ExerciseFavoriteStar(
            exerciseName = exercise.name,
            isFavorite = exercise.isFavorite,
            onToggleFavorite = onToggleFavorite
        )
    }
}

/** Short honest caption for a capability; never implies a score. */
internal fun capabilityCaption(capability: com.evertrail.gymcoach.reference.ExerciseCapability): String =
    when (capability) {
        com.evertrail.gymcoach.reference.ExerciseCapability.FULL_FORM_AI -> "Full scoring"
        com.evertrail.gymcoach.reference.ExerciseCapability.FULL_FORM_CHECK -> "Full comparison"
        com.evertrail.gymcoach.reference.ExerciseCapability.GUIDED_COMPARISON -> "Range + tempo"
        com.evertrail.gymcoach.reference.ExerciseCapability.BASIC_ROM -> "Range only"
        com.evertrail.gymcoach.reference.ExerciseCapability.LOG_ONLY -> "Can't judge"
    }

/**
 * Quiet footer version of the capability explainer: honest capability
 * info stays on the screen, as one small line at the end of the list
 * instead of a card above the first result on every visit. Labels come
 * from the trainer preset or the linked reference standard's audit
 * gate, not a stale catalog tier.
 */
@Composable
private fun CapabilityExplainerFooter() {
    Text(
        text = "Form AI = full form scoring · Full form check = trusted " +
            "reference comparison · Guided check = rep count + range/tempo · " +
            "Basic check = rep count + range, lower confidence · " +
            "Log only = camera cannot judge. We never fake a score.",
        style = MaterialTheme.typography.bodySmall,
        color = GymColors.OnSurfaceVariant,
        modifier = Modifier.padding(top = 16.dp)
    )
}

@Composable
private fun CreateCustomExerciseDialog(
    muscles: List<String>,
    equipments: List<String>,
    onDismiss: () -> Unit,
    onCreate: (name: String, muscle: String, equipment: String) -> Unit
) {
    var name by rememberSaveable { mutableStateOf("") }
    var muscle by rememberSaveable { mutableStateOf("") }
    var equipment by rememberSaveable { mutableStateOf("") }
    val canCreate = name.isNotBlank() && muscle.isNotBlank() && equipment.isNotBlank()

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = GymColors.SurfaceContainer,
        title = {
            Text(
                text = "Add custom exercise",
                style = MaterialTheme.typography.titleLarge,
                color = GymColors.OnSurface
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    CapabilityBadge(capability = com.evertrail.gymcoach.reference.ExerciseCapability.LOG_ONLY)
                    Text(
                        text = "Custom exercises are log-only (no camera form scoring).",
                        style = MaterialTheme.typography.bodySmall,
                        color = GymColors.OnSurfaceVariant,
                        modifier = Modifier.weight(1f)
                    )
                }
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Name") },
                    placeholder = { Text("e.g. Cable Woodchop") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    colors = libraryTextFieldColors(),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = muscle,
                    onValueChange = { muscle = it },
                    label = { Text("Primary muscle") },
                    placeholder = { Text("e.g. Core") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    colors = libraryTextFieldColors(),
                    modifier = Modifier.fillMaxWidth()
                )
                if (muscles.isNotEmpty()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        muscles.forEach { option ->
                            GymPillChip(
                                label = prettyExerciseValue(option),
                                selected = muscle == option,
                                onClick = { muscle = option }
                            )
                        }
                    }
                }
                OutlinedTextField(
                    value = equipment,
                    onValueChange = { equipment = it },
                    label = { Text("Equipment") },
                    placeholder = { Text("e.g. Cable") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    colors = libraryTextFieldColors(),
                    modifier = Modifier.fillMaxWidth()
                )
                if (equipments.isNotEmpty()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        equipments.forEach { option ->
                            GymPillChip(
                                label = prettyExerciseValue(option),
                                selected = equipment == option,
                                onClick = { equipment = option }
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            GymPrimaryButton(
                text = "Add exercise",
                onClick = { onCreate(name.trim(), muscle.trim(), equipment.trim()) },
                enabled = canCreate
            )
        },
        dismissButton = {
            GymSecondaryButton(text = "Cancel", onClick = onDismiss)
        }
    )
}

// ---- Shared with ExerciseDetailScreen (same package) ----

/** Honest capability badge for a catalog exercise (same package use). */
@Composable
internal fun ExerciseCapabilityBadgeFor(
    exercise: ExerciseEntity,
    modifier: Modifier = Modifier
) {
    ExerciseCapabilityBadge(
        slug = exercise.slug,
        formPresetKey = exercise.formPresetKey,
        modifier = modifier
    )
}

/** 48dp star toggle. Text star: the repo has no material-icons dependency. */
@Composable
internal fun ExerciseFavoriteStar(
    exerciseName: String,
    isFavorite: Boolean,
    onToggleFavorite: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .size(48.dp)
            .clip(CircleShape)
            .background(
                if (isFavorite) GymColors.PrimaryContainer else GymColors.SurfaceContainerHigh
            )
            .clickable(onClick = onToggleFavorite)
            .semantics {
                contentDescription = if (isFavorite) {
                    "Remove $exerciseName from favorites"
                } else {
                    "Add $exerciseName to favorites"
                }
            },
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = if (isFavorite) "★" else "☆",
            fontSize = 26.sp,
            color = if (isFavorite) GymColors.Primary else GymColors.OnSurfaceVariant
        )
    }
}

/** "upper_back" -> "Upper back"; already-pretty values pass through unchanged. */
internal fun prettyExerciseValue(raw: String): String {
    val cleaned = raw.trim().replace('_', ' ').replace('-', ' ')
    if (cleaned.isEmpty()) return ""
    return cleaned.replaceFirstChar { it.uppercaseChar() }
}

@Composable
internal fun libraryTextFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = GymColors.Primary,
    unfocusedBorderColor = GymColors.OutlineVariant,
    focusedContainerColor = GymColors.SurfaceContainer,
    unfocusedContainerColor = GymColors.SurfaceContainer,
    cursorColor = GymColors.Primary,
    focusedTextColor = GymColors.OnSurface,
    unfocusedTextColor = GymColors.OnSurface,
    focusedLabelColor = GymColors.Primary,
    unfocusedLabelColor = GymColors.OnSurfaceVariant,
    focusedPlaceholderColor = GymColors.OnSurfaceVariant,
    unfocusedPlaceholderColor = GymColors.OnSurfaceVariant
)
