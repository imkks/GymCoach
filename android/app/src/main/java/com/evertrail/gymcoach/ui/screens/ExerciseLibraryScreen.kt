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
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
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
 * Final design: fixed centered header, sticky search + muscle chips
 * (equipment / difficulty / favorites behind the Filters chip in the
 * same row — the same finding model as the picker), scrolling rows
 * grouped into hairline cards (chunked so the LazyColumn still
 * recycles) shared with the picker, a muted "Form check" marker
 * only where the real gate supports a full check (silence otherwise),
 * create custom has one entry (the header +), and the capability
 * explainer is a quiet footer instead of a card on every visit.
 * [onBack] is shown when the library is entered as an overlay
 * from Train.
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
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null
) {
    var showCreateDialog by rememberSaveable { mutableStateOf(false) }
    // Saveable so back from exercise detail restores catalog scroll.
    val listState = rememberSaveable(
        saver = androidx.compose.foundation.lazy.LazyListState.Saver
    ) { androidx.compose.foundation.lazy.LazyListState() }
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
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Fixed header: plain back (when overlay), centered title,
        // plain create-custom +. Search + chips below stay sticky;
        // only the results list scrolls.
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (onBack != null) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .clickable(onClick = onBack)
                        .semantics {
                            role = Role.Button
                            contentDescription = "Back"
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = GymIcons.ArrowBack,
                        contentDescription = null,
                        tint = GymColors.OnSurface,
                        modifier = Modifier.size(24.dp)
                    )
                }
            } else {
                Spacer(Modifier.size(48.dp))
            }
            Text(
                text = "Exercises",
                style = MaterialTheme.typography.titleLarge,
                color = GymColors.OnSurface,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .clickable { showCreateDialog = true }
                    .semantics {
                        role = Role.Button
                        contentDescription = "Add custom exercise"
                    },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = GymIcons.Add,
                    contentDescription = null,
                    tint = GymColors.OnSurface,
                    modifier = Modifier.size(24.dp)
                )
            }
        }

        // Search (sticky)
        OutlinedTextField(
            value = state.query,
            onValueChange = onQueryChange,
            placeholder = {
                Text(
                    text = "Search exercises",
                    color = GymColors.OnSurfaceVariant
                )
            },
            singleLine = true,
            // Card treatment: grouped-card radius on the layered
            // surface container (see libraryTextFieldColors).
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

        // Sticky chip row: muscle filters, with the Filters expand
        // (equipment / difficulty / favorites) as its last chip.
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            GymPillChip(
                label = "All",
                selected = state.selectedMuscle == null,
                onClick = { onMuscleChange(null) }
            )
            state.muscles.forEach { muscle ->
                GymPillChip(
                    label = prettyExerciseValue(muscle),
                    selected = state.selectedMuscle == muscle,
                    onClick = {
                        onMuscleChange(
                            if (state.selectedMuscle == muscle) null else muscle
                        )
                    }
                )
            }
            FiltersToggleChip(
                activeCount = hiddenFilterCount,
                expanded = filtersExpanded,
                onToggle = { filtersExpanded = !filtersExpanded }
            )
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
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                GymPillChip(
                    label = "Favorites",
                    selected = state.favoritesOnly,
                    onClick = { onFavoritesOnlyChange(!state.favoritesOnly) },
                    leadingIcon = TrackerIcons.Star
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
                        icon = GymIcons.Search,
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
                // Grouped cards per chunk: one card per chunk keeps
                // LazyColumn recycling (a chunk is about a screenful)
                // instead of composing the whole catalog in one card.
                val chunks = remember(state.exercises) {
                    state.exercises.chunked(EXERCISE_CHUNK_SIZE)
                }
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentPadding = PaddingValues(bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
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
                                ExerciseLibraryRow(
                                    exercise = exercise,
                                    onToggleFavorite = {
                                        onToggleFavorite(exercise.id)
                                    },
                                    onOpen = { onOpenExercise(exercise.id) }
                                )
                            }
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

/**
 * Filters expand toggle, shared by the library and the picker chip
 * rows. Volt only when a hidden filter is actually active.
 */
@Composable
internal fun FiltersToggleChip(
    activeCount: Int,
    expanded: Boolean,
    onToggle: () -> Unit
) {
    Row(
        modifier = Modifier
            .heightIn(min = 48.dp)
            .clip(CircleShape)
            .background(
                if (activeCount > 0) GymColors.Primary
                else GymColors.SurfaceContainerHigh
            )
            .border(
                1.dp,
                if (activeCount > 0) GymColors.Primary
                else GymColors.OutlineVariant,
                CircleShape
            )
            .clickable(onClick = onToggle)
            .semantics {
                role = Role.Button
                stateDescription = if (expanded) "Expanded" else "Collapsed"
                contentDescription = if (activeCount > 0) {
                    "Filters, $activeCount active"
                } else {
                    "Filters"
                }
            }
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Icon(
            imageVector = GymIcons.Filter,
            contentDescription = null,
            tint = if (activeCount > 0) {
                GymColors.OnPrimary
            } else {
                GymColors.OnSurfaceVariant
            },
            modifier = Modifier.size(16.dp)
        )
        Text(
            text = if (activeCount > 0) "Filters · $activeCount" else "Filters",
            style = MaterialTheme.typography.labelLarge,
            color = if (activeCount > 0) GymColors.OnPrimary else GymColors.OnSurface,
            maxLines = 1
        )
        Icon(
            imageVector = if (expanded) GymIcons.ChevronUp else GymIcons.ChevronDown,
            contentDescription = null,
            tint = if (activeCount > 0) GymColors.OnPrimary else GymColors.OnSurfaceVariant,
            modifier = Modifier.size(16.dp)
        )
    }
}

@Composable
internal fun LibraryFilterRow(
    label: String,
    options: List<String>,
    selected: String?,
    onSelect: (String?) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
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
    ExerciseFlatRow(exercise = exercise, onClick = onOpen) {
        ExerciseFavoriteStar(
            exerciseName = exercise.name,
            isFavorite = exercise.isFavorite,
            onToggleFavorite = onToggleFavorite
        )
    }
}

/** Rows per grouped card in the library/picker lists (~a screenful). */
internal const val EXERCISE_CHUNK_SIZE = 8

/**
 * The one exercise list row, shared by the library and the picker:
 * Dumbbell icon chip, name + muscle/equipment meta, muted capability
 * marker only for full form checks, then the trailing action
 * (favorite star in the library, add/favorite in the picker).
 * Lives inside a [GymGroupedCard]; the caller draws the hairline
 * divider between rows.
 */
@Composable
internal fun ExerciseFlatRow(
    exercise: ExerciseEntity,
    onClick: () -> Unit,
    selected: Boolean? = null,
    showCapabilityMarker: Boolean = true,
    trailing: @Composable () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .clickable(onClick = onClick)
            .semantics {
                role = Role.Button
                if (selected != null) this.selected = selected
            }
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        GymIconChip(icon = GymIcons.Dumbbell)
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
                ).filter { it.isNotBlank() }.joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = GymColors.OnSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (showCapabilityMarker) {
            ExerciseCapabilityBadgeIfFull(exercise = exercise)
        }
        trailing()
    }
}

/** Short honest caption for a capability; never implies a score. */
internal fun capabilityCaption(capability: com.evertrail.gymcoach.reference.ExerciseCapability): String =
    when (capability) {
        com.evertrail.gymcoach.reference.ExerciseCapability.FULL_FORM_AI -> "Live checks"
        com.evertrail.gymcoach.reference.ExerciseCapability.PERSONAL_REVIEW -> "Compare reps"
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
        modifier = Modifier.padding(top = 4.dp)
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
                        style = MaterialTheme.typography.bodyMedium,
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

/** Honest capability badge for a catalog exercise (same package use).
 *  Detail surfaces only — lists use [ExerciseCapabilityBadgeIfFull]. */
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

/**
 * List-row marker: muted "Form check" text, full form checks only
 * (Form AI / Full form check, from evidence — preset or A-gate
 * standard, never the stale catalog tier). Guided/basic/log-only
 * rows stay silent instead of repeating a lesser-capability badge
 * on every row; the full honesty text lives on the exercise detail
 * screen and the library footer. Volt is rationed to the primary
 * action and selection, so the marker is muted, not a volt badge.
 */
@Composable
internal fun ExerciseCapabilityBadgeIfFull(
    exercise: ExerciseEntity,
    modifier: Modifier = Modifier
) {
    val capability = com.evertrail.gymcoach.reference.ExerciseCapabilities
        .forCatalogExercise(exercise.slug, exercise.formPresetKey)
    if (capability == com.evertrail.gymcoach.reference.ExerciseCapability.FULL_FORM_AI ||
        capability == com.evertrail.gymcoach.reference.ExerciseCapability.FULL_FORM_CHECK
    ) {
        Row(
            modifier = modifier.semantics {
                contentDescription = capability.description
            },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(
                imageVector = GymIcons.Videocam,
                contentDescription = null,
                tint = GymColors.Muted,
                modifier = Modifier.size(16.dp)
            )
            Text(
                text = "Form check",
                style = MaterialTheme.typography.bodySmall,
                color = GymColors.Muted,
                maxLines = 1
            )
        }
    }
}

/** 48dp star toggle (vector icon, never a text glyph). */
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
        Icon(
            imageVector = if (isFavorite) TrackerIcons.Star else TrackerIcons.StarOutline,
            contentDescription = null,
            tint = if (isFavorite) GymColors.Primary else GymColors.OnSurfaceVariant,
            modifier = Modifier.size(20.dp)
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
