package com.evertrail.gymcoach.feature.today

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.evertrail.gymcoach.data.FormAnalysisEntity
import com.evertrail.gymcoach.data.ProgressData
import com.evertrail.gymcoach.data.ProgressRepository
import com.evertrail.gymcoach.data.RoutineEntity
import com.evertrail.gymcoach.data.WorkoutEntity
import com.evertrail.gymcoach.domain.LoggingMath
import com.evertrail.gymcoach.domain.ProgressMath
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class TodayUiState(
    val isLoading: Boolean = true,
    val suggestedRoutine: RoutineEntity? = null,
    val routines: List<RoutineEntity> = emptyList(),
    val activeWorkout: WorkoutEntity? = null,
    val lastWorkout: WorkoutEntity? = null,
    val lastWorkoutVolumeKg: Double = 0.0,
    val lastWorkoutSetCount: Int = 0,
    val streak: ProgressMath.StreakInfo? = null,
    val lastFormAnalysis: FormAnalysisEntity? = null,
    /** Finished workouts in the last 7 days (from [ProgressMath.StreakInfo]). */
    val workoutsThisWeek: Int = 0
)

/**
 * Today tab (Batch 5): a read-only summary over [ProgressRepository.data] —
 * suggested next routine, active/last workout, streak/consistency, and the
 * most recent form fix. Starting workouts and data transfer are handled by
 * the caller via callbacks; this ViewModel never writes.
 */
class TodayViewModel(
    private val repository: ProgressRepository
) : ViewModel() {

    private val _state = MutableStateFlow(TodayUiState())
    val state: StateFlow<TodayUiState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            try {
                repository.data.collect { data ->
                    _state.value = data.toUiState()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Leave whatever summary we already have rather than
                // spinning forever; an empty state is still actionable.
                _state.value = _state.value.copy(isLoading = false)
            }
        }
    }

    private fun ProgressData.toUiState(): TodayUiState {
        val liveRoutines = routines
            .filter { it.deletedAt == null }
            .sortedWith(compareBy<RoutineEntity> { it.orderIndex }.thenBy { it.name })
        val finished = finishedWorkouts.filter { it.deletedAt == null }
        val lastWorkout = finished.maxByOrNull { it.startedAt }

        // Sets belonging to the last workout, via its workout-exercise rows.
        val lastSets = if (lastWorkout == null) {
            emptyList()
        } else {
            val workoutExerciseIds = workoutExercises
                .filter { it.workoutId == lastWorkout.id && it.deletedAt == null }
                .map { it.id }
                .toSet()
            sets.filter {
                it.workoutExerciseId in workoutExerciseIds && it.deletedAt == null
            }
        }

        val streak = ProgressMath.streakInfo(
            finished.map { it.startedAt },
            System.currentTimeMillis()
        )

        return TodayUiState(
            isLoading = false,
            suggestedRoutine = ProgressMath.suggestedRoutineId(liveRoutines, finished)
                ?.let { id -> liveRoutines.firstOrNull { it.id == id } },
            routines = liveRoutines,
            activeWorkout = activeWorkout?.takeIf { it.deletedAt == null },
            lastWorkout = lastWorkout,
            lastWorkoutVolumeKg = LoggingMath.workoutVolumeKg(lastSets),
            lastWorkoutSetCount = lastSets.count { it.completedAt != null },
            streak = streak,
            // Latest analysis that actually carries a fix or a score, so an
            // empty analysis row cannot hide an earlier useful cue.
            lastFormAnalysis = formAnalyses
                .filter {
                    it.deletedAt == null &&
                        (!it.topFault.isNullOrBlank() || it.score != null)
                }
                .maxByOrNull { it.createdAt },
            workoutsThisWeek = streak.workoutsLast7Days
        )
    }

    companion object {
        fun factory(context: Context): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    require(modelClass.isAssignableFrom(TodayViewModel::class.java)) {
                        "Unknown ViewModel class: ${modelClass.name}"
                    }
                    return TodayViewModel(
                        ProgressRepository.create(context.applicationContext)
                    ) as T
                }
            }
    }
}
