package com.evertrail.gymcoach.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.evertrail.gymcoach.data.ExerciseEntity
import com.evertrail.gymcoach.feature.library.LibraryUiState
import com.evertrail.gymcoach.ui.components.*
import com.evertrail.gymcoach.ui.theme.GymColors
import com.evertrail.gymcoach.ui.theme.GymMono

/**
 * Exercise catalog library (Batch 1). Stateless: all state lives in
 * [LibraryUiState] and every interaction is hoisted to the caller.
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

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(GymColors.Background)
            .statusBarsPadding()
            .padding(horizontal = 16.dp)
            .padding(top = 20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Header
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
                        text = "Exercises",
                        style = MaterialTheme.typography.headlineLarge,
                        color = GymColors.OnSurface
                    )
                    Text(
                        text = when {
                            state.isLoading && state.allCount == 0 -> "Loading catalog…"
                            state.exercises.size != state.allCount ->
                                "${state.exercises.size} of ${state.allCount} exercises"
                            state.allCount == 1 -> "1 exercise"
                            else -> "${state.allCount} exercises"
                        },
                        style = GymMono.Small,
                        color = GymColors.OnSurfaceVariant
                    )
                }
            }
            GymIconCircleButton(
                icon = GymIcons.Add,
                contentDescription = "Add custom exercise",
                onClick = { showCreateDialog = true },
                size = 44.dp
            )
        }

        // Search
        OutlinedTextField(
            value = state.query,
            onValueChange = onQueryChange,
            placeholder = {
                Text(
                    text = "Search exercises, muscles, equipment",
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

        // Favorites toggle
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            GymPillChip(
                label = "★ Favorites",
                selected = state.favoritesOnly,
                onClick = { onFavoritesOnlyChange(!state.favoritesOnly) },
                modifier = Modifier.heightIn(min = 40.dp)
            )
            Text(
                text = "Tap ★ to favorite",
                style = MaterialTheme.typography.labelSmall,
                color = GymColors.OnSurfaceVariant
            )
        }

        // Filters
        if (state.muscles.isNotEmpty()) {
            LibraryFilterRow(
                label = "Muscle",
                options = state.muscles,
                selected = state.selectedMuscle,
                onSelect = onMuscleChange
            )
        }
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
                    GymCard(contentPadding = PaddingValues(20.dp)) {
                        Text(
                            text = if (state.favoritesOnly) {
                                "No favorites match"
                            } else {
                                "No exercises match"
                            },
                            style = MaterialTheme.typography.titleMedium,
                            color = GymColors.OnSurface
                        )
                        Text(
                            text = if (state.favoritesOnly) {
                                "Star an exercise to pin it here, or clear the search " +
                                    "and filters to see the full catalog."
                            } else {
                                "Try a different search or clear the filters to see " +
                                    "the full catalog."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = GymColors.OnSurfaceVariant
                        )
                        GymSecondaryButton(
                            text = "Clear search & filters",
                            onClick = {
                                onQueryChange("")
                                onMuscleChange(null)
                                onEquipmentChange(null)
                                onDifficultyChange(null)
                                onFavoritesOnlyChange(false)
                            },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    GymSecondaryButton(
                        text = "Add custom exercise",
                        icon = GymIcons.Add,
                        onClick = { showCreateDialog = true },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            else -> {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(bottom = 24.dp)
                ) {
                    items(state.exercises, key = { it.id }) { exercise ->
                        ExerciseLibraryRow(
                            exercise = exercise,
                            onToggleFavorite = { onToggleFavorite(exercise.id) },
                            onOpen = { onOpenExercise(exercise.id) }
                        )
                    }
                    item(key = "add-custom") {
                        GymSecondaryButton(
                            text = "Add custom exercise",
                            icon = GymIcons.Add,
                            onClick = { showCreateDialog = true },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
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
            text = label.uppercase(),
            style = MaterialTheme.typography.labelSmall.copy(
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.8.sp
            ),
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
                onClick = { onSelect(null) },
                modifier = Modifier.heightIn(min = 40.dp)
            )
            options.forEach { option ->
                GymPillChip(
                    label = prettyExerciseValue(option),
                    selected = selected == option,
                    // Tapping the active chip again clears the filter.
                    onClick = { onSelect(if (selected == option) null else option) },
                    modifier = Modifier.heightIn(min = 40.dp)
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
    GymCard(onClick = onOpen, contentPadding = PaddingValues(14.dp)) {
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
                    style = MaterialTheme.typography.bodySmall,
                    color = GymColors.OnSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ExerciseFormTierBadge(formTier = exercise.formTier)
                    if (exercise.difficulty.isNotBlank()) {
                        Text(
                            text = prettyExerciseValue(exercise.difficulty),
                            style = GymMono.Small,
                            color = GymColors.OnSurfaceVariant,
                            maxLines = 1
                        )
                    }
                }
            }
            ExerciseFavoriteStar(
                exerciseName = exercise.name,
                isFavorite = exercise.isFavorite,
                onToggleFavorite = onToggleFavorite
            )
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
                Text(
                    text = "Custom exercises are log-only (no camera form scoring).",
                    style = MaterialTheme.typography.bodySmall,
                    color = GymColors.OnSurfaceVariant
                )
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
                                onClick = { muscle = option },
                                modifier = Modifier.heightIn(min = 40.dp)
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
                                onClick = { equipment = option },
                                modifier = Modifier.heightIn(min = 40.dp)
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

/** Honest capability badge: A = Form AI, B = Rep count, C (or unknown) = Log only. */
@Composable
internal fun ExerciseFormTierBadge(formTier: String, modifier: Modifier = Modifier) {
    val (label, background, foreground, border) = when (formTier.uppercase()) {
        "A" -> TierBadgeStyle(
            "Form AI", GymColors.Primary, GymColors.OnPrimary, GymColors.Primary
        )
        "B" -> TierBadgeStyle(
            "Rep count",
            GymColors.WarningContainer,
            GymColors.OnWarningContainer,
            GymColors.Warning
        )
        else -> TierBadgeStyle(
            "Log only",
            GymColors.SurfaceContainerHigh,
            GymColors.OnSurfaceVariant,
            GymColors.OutlineVariant
        )
    }
    Box(
        modifier = modifier
            .clip(CircleShape)
            .background(background)
            .border(1.dp, border, CircleShape)
            .padding(horizontal = 10.dp, vertical = 4.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
            color = foreground,
            maxLines = 1
        )
    }
}

private data class TierBadgeStyle(
    val label: String,
    val background: androidx.compose.ui.graphics.Color,
    val foreground: androidx.compose.ui.graphics.Color,
    val border: androidx.compose.ui.graphics.Color
)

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
