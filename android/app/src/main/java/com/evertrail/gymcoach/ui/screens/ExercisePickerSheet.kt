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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.evertrail.gymcoach.data.ExerciseEntity
import com.evertrail.gymcoach.data.ExerciseFilter
import com.evertrail.gymcoach.data.ExerciseRepository
import com.evertrail.gymcoach.ui.components.GymCard
import com.evertrail.gymcoach.ui.components.GymIcons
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
    ExercisePickerSheet(
        exercises = exercises,
        isLoading = exercises.isEmpty() && !seedAttempted,
        onDismiss = onDismiss,
        onPick = onPick,
        modifier = modifier
    )
}

/** Stateless overload for callers that already hold the exercise list. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExercisePickerSheet(
    exercises: List<ExerciseEntity>,
    onDismiss: () -> Unit,
    onPick: (exerciseId: String) -> Unit,
    modifier: Modifier = Modifier,
    isLoading: Boolean = false
) {
    var query by rememberSaveable { mutableStateOf("") }
    val results = remember(exercises, query) {
        ExerciseFilter.filter(
            exercises = exercises,
            query = query,
            muscle = null,
            equipment = null,
            difficulty = null,
            favoritesOnly = false
        )
    }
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
                .padding(horizontal = 16.dp)
                .padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Add exercise",
                        style = MaterialTheme.typography.headlineMedium,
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
                shape = RoundedCornerShape(12.dp),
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
                modifier = Modifier.fillMaxWidth()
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

                results.isEmpty() -> {
                    GymCard(contentPadding = PaddingValues(20.dp)) {
                        Text(
                            text = "No exercises match",
                            style = MaterialTheme.typography.titleMedium,
                            color = GymColors.OnSurface
                        )
                        Text(
                            text = "Try a different search, or add a custom " +
                                "exercise from the library.",
                            style = MaterialTheme.typography.bodySmall,
                            color = GymColors.OnSurfaceVariant
                        )
                    }
                }

                else -> {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 520.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        contentPadding = PaddingValues(bottom = 8.dp)
                    ) {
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
    GymCard(onClick = onPick, contentPadding = PaddingValues(14.dp)) {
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
                    if (exercise.isFavorite) {
                        Text(
                            text = "★ Favorite",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 0.3.sp
                            ),
                            color = GymColors.Primary,
                            maxLines = 1
                        )
                    }
                }
            }
            Icon(
                imageVector = GymIcons.Add,
                contentDescription = "Add ${exercise.name}",
                tint = GymColors.Primary,
                modifier = Modifier.size(22.dp)
            )
        }
    }
}
