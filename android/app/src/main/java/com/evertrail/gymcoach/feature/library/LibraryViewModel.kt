package com.evertrail.gymcoach.feature.library

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.evertrail.gymcoach.data.ExerciseEntity
import com.evertrail.gymcoach.data.ExerciseFilter
import com.evertrail.gymcoach.data.ExerciseRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class LibraryUiState(
    val query: String = "",
    val exercises: List<ExerciseEntity> = emptyList(),
    /** Unfiltered list; detail screen resolves alternatives against it. */
    val allExercises: List<ExerciseEntity> = emptyList(),
    val allCount: Int = 0,
    val muscles: List<String> = emptyList(),
    val equipments: List<String> = emptyList(),
    val difficulties: List<String> = emptyList(),
    val selectedMuscle: String? = null,
    val selectedEquipment: String? = null,
    val selectedDifficulty: String? = null,
    val favoritesOnly: Boolean = false,
    val selectedExercise: ExerciseEntity? = null,
    val isLoading: Boolean = true
)

/**
 * Exercise library (Batch 1): seeds the catalog, observes all exercises,
 * and derives the filtered list plus filter-chip options via
 * [ExerciseFilter]. Alternatives resolution is a UI concern and is
 * deliberately not part of this state.
 */
class LibraryViewModel(
    private val repository: ExerciseRepository
) : ViewModel() {

    private val _state = MutableStateFlow(LibraryUiState())
    val state: StateFlow<LibraryUiState> = _state.asStateFlow()

    /** Latest unfiltered list from the repository. */
    private var allExercises: List<ExerciseEntity> = emptyList()

    private var selectedId: String? = null

    /**
     * Whether [selectedId] has been seen in [allExercises]. Lets a
     * just-created exercise stay selected while the Room flow catches up,
     * while still clearing the selection if a previously present exercise
     * disappears (e.g. soft-delete).
     */
    private var selectedSeenInAll: Boolean = false

    init {
        viewModelScope.launch {
            try {
                repository.ensureSeeded()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Seeding failed; still observe whatever is already stored
                // rather than leaving the library stuck in loading.
            }
            repository.exercises.collect { exercises ->
                allExercises = exercises
                publish(isLoading = false)
            }
        }
    }

    fun onQueryChange(query: String) {
        _state.update { it.copy(query = query) }
        publish()
    }

    fun onMuscleChange(muscle: String?) {
        _state.update { it.copy(selectedMuscle = muscle) }
        publish()
    }

    fun onEquipmentChange(equipment: String?) {
        _state.update { it.copy(selectedEquipment = equipment) }
        publish()
    }

    fun onDifficultyChange(difficulty: String?) {
        _state.update { it.copy(selectedDifficulty = difficulty) }
        publish()
    }

    fun onFavoritesOnlyChange(favoritesOnly: Boolean) {
        _state.update { it.copy(favoritesOnly = favoritesOnly) }
        publish()
    }

    fun toggleFavorite(id: String) {
        viewModelScope.launch { repository.toggleFavorite(id) }
    }

    /** Selects the exercise with [id] from the latest list, or clears with null. */
    fun selectExercise(id: String?) {
        selectedId = id
        selectedSeenInAll = id != null && allExercises.any { it.id == id }
        if (id == null) {
            _state.update { it.copy(selectedExercise = null) }
        }
        publish()
    }

    /** Creates a custom exercise, then selects it. */
    fun createCustom(name: String, muscle: String, equipment: String) {
        viewModelScope.launch {
            val created = repository.createCustom(name, muscle, equipment)
            selectedId = created.id
            selectedSeenInAll = allExercises.any { it.id == created.id }
            _state.update { it.copy(selectedExercise = created) }
            publish()
        }
    }

    /**
     * Recomputes derived state (filtered list, chip options, counts, and
     * the refreshed selection) from [allExercises] and the current
     * query/filter selections.
     */
    private fun publish(isLoading: Boolean = _state.value.isLoading) {
        val current = _state.value
        val refreshedSelected = when (val id = selectedId) {
            null -> null
            else -> {
                val found = allExercises.firstOrNull { it.id == id }
                when {
                    found != null -> {
                        selectedSeenInAll = true
                        found
                    }
                    selectedSeenInAll -> null
                    else -> current.selectedExercise?.takeIf { it.id == id }
                }
            }
        }
        if (refreshedSelected == null && selectedSeenInAll) {
            selectedId = null
            selectedSeenInAll = false
        }
        _state.value = current.copy(
            exercises = ExerciseFilter.filter(
                exercises = allExercises,
                query = current.query,
                muscle = current.selectedMuscle,
                equipment = current.selectedEquipment,
                difficulty = current.selectedDifficulty,
                favoritesOnly = current.favoritesOnly
            ),
            allExercises = allExercises,
            allCount = allExercises.size,
            muscles = distinctSorted(allExercises.map { it.primaryMuscle }),
            equipments = distinctSorted(allExercises.map { it.equipment }),
            difficulties = distinctSorted(allExercises.map { it.difficulty }),
            selectedExercise = refreshedSelected,
            isLoading = isLoading
        )
    }

    private fun distinctSorted(values: List<String>): List<String> =
        values.filter { it.isNotBlank() }.distinct().sorted()

    companion object {
        fun factory(context: Context): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    require(modelClass.isAssignableFrom(LibraryViewModel::class.java)) {
                        "Unknown ViewModel class: ${modelClass.name}"
                    }
                    return LibraryViewModel(
                        ExerciseRepository.create(context.applicationContext)
                    ) as T
                }
            }
    }
}
