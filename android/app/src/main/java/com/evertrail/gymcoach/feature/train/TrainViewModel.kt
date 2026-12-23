package com.evertrail.gymcoach.feature.train

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.evertrail.gymcoach.data.ExerciseEntity
import com.evertrail.gymcoach.data.ExerciseRepository
import com.evertrail.gymcoach.data.FormAnalysisRepository
import com.evertrail.gymcoach.data.RoutineEntity
import com.evertrail.gymcoach.data.RoutineExerciseEntity
import com.evertrail.gymcoach.data.RoutineRepository
import com.evertrail.gymcoach.data.SetEntryEntity
import com.evertrail.gymcoach.data.WorkoutEntity
import com.evertrail.gymcoach.data.WorkoutExerciseEntity
import com.evertrail.gymcoach.data.WorkoutRepository
import com.evertrail.gymcoach.domain.FormHistory
import com.evertrail.gymcoach.domain.LoggingMath
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** A routine plus the exercise names it contains, for list rows. */
data class RoutineSummary(
    val routine: RoutineEntity,
    val exerciseCount: Int,
    val exerciseNames: List<String>
)

/** A finished workout plus derived stats, for history rows. */
data class WorkoutSummary(
    val workout: WorkoutEntity,
    val durationSec: Long,
    val volumeKg: Double,
    val exerciseNames: List<String>,
    val completedSetCount: Int
)

/** History grouped under a yyyy-MM-dd header. */
data class HistoryDay(
    val dateLabel: String,
    val workouts: List<WorkoutSummary>
)

/** One exercise inside the selected workout, with its sets. */
data class WorkoutExerciseWithSets(
    val workoutExercise: WorkoutExerciseEntity,
    val sets: List<SetEntryEntity>
)

data class TrainUiState(
    val isLoading: Boolean = true,
    /** All exercises; used for the picker and for resolving names. */
    val exercises: List<ExerciseEntity> = emptyList(),
    val routines: List<RoutineSummary> = emptyList(),
    val history: List<HistoryDay> = emptyList(),
    val activeWorkout: WorkoutEntity? = null,
    val selectedRoutineId: String? = null,
    val selectedRoutine: RoutineEntity? = null,
    val selectedRoutineItems: List<RoutineExerciseEntity> = emptyList(),
    val selectedWorkoutId: String? = null,
    val selectedWorkout: WorkoutEntity? = null,
    val selectedWorkoutExercises: List<WorkoutExerciseWithSets> = emptyList(),
    /** Latest form score per set entry id (Batch 4); empty until loaded. */
    val formScores: Map<String, Int> = emptyMap(),
    val errorMessage: String? = null
) {
    val templates: List<RoutineSummary> get() = routines.filter { it.routine.isTemplate }
    val myRoutines: List<RoutineSummary> get() = routines.filter { !it.routine.isTemplate }
}

/**
 * Routines + history (Batch 2 logging core). Seeds the exercise catalog and
 * the starter routine templates on init, then observes routines, finished
 * workouts and the active workout. Routine summaries stay live by combining
 * each routine's exercise flow; history summaries are recomputed whenever
 * the finished-workout list changes or a set/workout edit bumps
 * [historyRefreshTick] (set edits do not re-emit the workout row).
 */
@OptIn(ExperimentalCoroutinesApi::class)
class TrainViewModel(application: Application) : AndroidViewModel(application) {

    private val exerciseRepository = ExerciseRepository.create(application)
    private val routineRepository = RoutineRepository.create(application)
    private val workoutRepository = WorkoutRepository.create(application)
    private val formAnalysisRepository = FormAnalysisRepository.create(application)

    private val _state = MutableStateFlow(TrainUiState())
    val state: StateFlow<TrainUiState> = _state.asStateFlow()

    private val selectedRoutineId = MutableStateFlow<String?>(null)
    private val selectedWorkoutId = MutableStateFlow<String?>(null)
    private val historyRefreshTick = MutableStateFlow(0)

    init {
        viewModelScope.launch {
            try {
                // Catalog first: template routine exercises reference exercise ids.
                exerciseRepository.ensureSeeded()
                routineRepository.ensureTemplatesSeeded()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Seeding failed; still observe whatever is already stored.
            }
        }

        viewModelScope.launch {
            exerciseRepository.exercises.collect { exercises ->
                _state.update { it.copy(exercises = exercises) }
            }
        }

        // Routine summaries: live per-routine exercise flows so counts/names
        // update when items are added or removed in the detail screen.
        viewModelScope.launch {
            combine(
                routineRepository.routines,
                exerciseRepository.exercises
            ) { routines, exercises -> routines to exercises }
                .flatMapLatest { (routines, exercises) ->
                    if (routines.isEmpty()) {
                        flowOf(emptyList())
                    } else {
                        val nameById = exercises.associate { it.id to it.name }
                        combine(
                            routines.map { routine ->
                                routineRepository.observeRoutineExercises(routine.id)
                                    .map { items ->
                                        RoutineSummary(
                                            routine = routine,
                                            exerciseCount = items.size,
                                            exerciseNames = items.mapNotNull {
                                                nameById[it.exerciseId]
                                            }
                                        )
                                    }
                            }
                        ) { summaries -> summaries.toList() }
                    }
                }
                .collect { summaries ->
                    _state.update { current ->
                        current.copy(
                            routines = summaries,
                            isLoading = false,
                            selectedRoutine = summaries
                                .firstOrNull { it.routine.id == current.selectedRoutineId }
                                ?.routine
                        )
                    }
                }
        }

        // History: finished workouts grouped by local date, newest first
        // (repository order is preserved within each day).
        viewModelScope.launch {
            combine(
                workoutRepository.finishedWorkouts,
                exerciseRepository.exercises,
                historyRefreshTick
            ) { workouts, exercises, _ -> workouts to exercises }
                .map { (workouts, exercises) ->
                    val nameById = exercises.associate { it.id to it.name }
                    val summaries = workouts.map { workout ->
                        val workoutExercises = workoutRepository
                            .observeWorkoutExercises(workout.id).first()
                        val completedSets = workoutRepository
                            .completedSetsForWorkout(workout.id)
                        WorkoutSummary(
                            workout = workout,
                            durationSec = durationSecOf(workout),
                            volumeKg = LoggingMath.workoutVolumeKg(completedSets),
                            exerciseNames = workoutExercises.mapNotNull {
                                nameById[it.exerciseId]
                            },
                            completedSetCount = completedSets.size
                        )
                    }
                    val dayFormat = SimpleDateFormat("yyyy-MM-dd", Locale.US)
                    val days = summaries
                        .groupBy { dayFormat.format(Date(it.workout.startedAt)) }
                        .map { (label, dayWorkouts) -> HistoryDay(label, dayWorkouts) }
                    days to workouts
                }
                .collect { (days, workouts) ->
                    _state.update { current ->
                        current.copy(
                            history = days,
                            selectedWorkout = workouts
                                .firstOrNull { it.id == current.selectedWorkoutId }
                        )
                    }
                }
        }

        viewModelScope.launch {
            workoutRepository.activeWorkout.collect { active ->
                _state.update { it.copy(activeWorkout = active) }
            }
        }

        // Form scores (Batch 4): latest score per set entry, for badges
        // on the workout-detail set rows. Ancillary to logging, so a
        // failure here leaves the scores empty instead of breaking Train.
        viewModelScope.launch {
            try {
                formAnalysisRepository.observeAll().collect { analyses ->
                    _state.update {
                        it.copy(formScores = FormHistory.latestScoreBySet(analyses))
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Keep whatever scores (if any) were already loaded.
            }
        }

        viewModelScope.launch {
            selectedRoutineId
                .flatMapLatest { id ->
                    if (id == null) {
                        flowOf(emptyList())
                    } else {
                        routineRepository.observeRoutineExercises(id)
                    }
                }
                .collect { items ->
                    _state.update { it.copy(selectedRoutineItems = items) }
                }
        }

        viewModelScope.launch {
            selectedWorkoutId
                .flatMapLatest { id ->
                    if (id == null) {
                        flowOf(emptyList())
                    } else {
                        workoutRepository.observeWorkoutExercises(id)
                            .flatMapLatest { workoutExercises ->
                                if (workoutExercises.isEmpty()) {
                                    flowOf(emptyList())
                                } else {
                                    combine(
                                        workoutExercises.map { workoutExercise ->
                                            workoutRepository.observeSets(workoutExercise.id)
                                                .map { sets ->
                                                    WorkoutExerciseWithSets(workoutExercise, sets)
                                                }
                                        }
                                    ) { withSets -> withSets.toList() }
                                }
                            }
                    }
                }
                .collect { withSets ->
                    _state.update { it.copy(selectedWorkoutExercises = withSets) }
                }
        }
    }

    // ---- Selection ----

    fun selectRoutine(id: String?) {
        selectedRoutineId.value = id
        _state.update { current ->
            current.copy(
                selectedRoutineId = id,
                selectedRoutine = if (id == null) {
                    null
                } else {
                    current.routines.firstOrNull { it.routine.id == id }?.routine
                },
                // Clear on switch so the previous routine's items do not
                // flash under the new title while its flow loads.
                selectedRoutineItems = if (id == current.selectedRoutineId) {
                    current.selectedRoutineItems
                } else {
                    emptyList()
                }
            )
        }
    }

    fun selectWorkout(id: String?) {
        selectedWorkoutId.value = id
        _state.update { current ->
            current.copy(
                selectedWorkoutId = id,
                selectedWorkout = if (id == null) {
                    null
                } else {
                    current.history.asSequence()
                        .flatMap { it.workouts.asSequence() }
                        .firstOrNull { it.workout.id == id }
                        ?.workout
                },
                selectedWorkoutExercises = if (id == current.selectedWorkoutId) {
                    current.selectedWorkoutExercises
                } else {
                    emptyList()
                }
            )
        }
    }

    fun clearError() {
        _state.update { it.copy(errorMessage = null) }
    }

    // ---- Routines ----

    fun createRoutine(name: String) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return
        launchAction("Could not create routine") {
            routineRepository.createRoutine(trimmed)
        }
    }

    fun renameRoutine(id: String, name: String) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return
        launchAction("Could not rename routine") {
            routineRepository.renameRoutine(id, trimmed)
        }
    }

    fun duplicateRoutine(id: String) {
        launchAction("Could not duplicate routine") {
            routineRepository.duplicateRoutine(id)
        }
    }

    fun deleteRoutine(id: String) {
        if (selectedRoutineId.value == id) selectRoutine(null)
        launchAction("Could not delete routine") {
            routineRepository.deleteRoutine(id)
        }
    }

    fun addExerciseToRoutine(routineId: String, exerciseId: String) {
        launchAction("Could not add exercise") {
            routineRepository.addExercise(routineId, exerciseId)
        }
    }

    fun updateRoutineExercise(item: RoutineExerciseEntity) {
        launchAction("Could not update exercise") {
            routineRepository.updateRoutineExercise(item)
        }
    }

    fun removeRoutineExercise(id: String) {
        launchAction("Could not remove exercise") {
            routineRepository.removeRoutineExercise(id)
        }
    }

    /**
     * Starts a workout from [routine] via the repository, then invokes
     * [onStarted] so the caller can navigate to the active-workout tab.
     * [onStarted] is not invoked if starting fails.
     */
    fun startRoutine(routine: RoutineEntity, onStarted: () -> Unit) {
        viewModelScope.launch {
            try {
                val items = routineRepository.observeRoutineExercises(routine.id).first()
                workoutRepository.startFromRoutine(routine, items)
                onStarted()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                _state.update {
                    it.copy(errorMessage = "Could not start \"${routine.name}\"")
                }
            }
        }
    }

    // ---- Past workouts ----

    fun renameWorkout(id: String, name: String) {
        launchAction("Could not rename workout", refreshHistory = true) {
            workoutRepository.renameWorkout(id, name.trim())
        }
    }

    fun updateWorkoutNotes(id: String, notes: String) {
        launchAction("Could not save notes", refreshHistory = true) {
            workoutRepository.updateWorkoutNotes(id, notes)
        }
    }

    /**
     * Duplicates a past workout. Per the repository contract the copy
     * becomes the active workout when none is in progress, otherwise it is
     * created already finished; [onDuplicated] reports which happened so
     * the caller can navigate to the active-workout tab when appropriate.
     */
    private var duplicateInFlight = false

    fun duplicateWorkout(id: String, onDuplicated: ((becameActive: Boolean) -> Unit)? = null) {
        // Double-tap on Repeat must not create two copies.
        if (duplicateInFlight) return
        duplicateInFlight = true
        viewModelScope.launch {
            try {
                val copy = workoutRepository.duplicateWorkout(id)
                historyRefreshTick.update { it + 1 }
                onDuplicated?.invoke(copy.endedAt == null)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                _state.update { it.copy(errorMessage = "Could not duplicate workout") }
            } finally {
                duplicateInFlight = false
            }
        }
    }

    /** Soft-deletes a past workout (same path as discarding an active one). */
    fun deleteWorkout(id: String) {
        if (selectedWorkoutId.value == id) selectWorkout(null)
        launchAction("Could not delete workout", refreshHistory = true) {
            workoutRepository.discardWorkout(id)
        }
    }

    fun addExerciseToWorkout(workoutId: String, exerciseId: String) {
        launchAction("Could not add exercise", refreshHistory = true) {
            workoutRepository.addExercise(workoutId, exerciseId)
        }
    }

    fun removeWorkoutExercise(id: String) {
        launchAction("Could not remove exercise", refreshHistory = true) {
            workoutRepository.removeWorkoutExercise(id)
        }
    }

    fun updateSet(set: SetEntryEntity) {
        launchAction("Could not update set", refreshHistory = true) {
            workoutRepository.updateSet(set)
        }
    }

    fun addSet(workoutExerciseId: String) {
        launchAction("Could not add set", refreshHistory = true) {
            workoutRepository.addSet(workoutExerciseId)
        }
    }

    fun deleteSet(id: String) {
        launchAction("Could not delete set", refreshHistory = true) {
            workoutRepository.deleteSet(id)
        }
    }

    private fun launchAction(
        failureMessage: String,
        refreshHistory: Boolean = false,
        action: suspend () -> Unit
    ) {
        viewModelScope.launch {
            try {
                action()
                if (refreshHistory) historyRefreshTick.update { it + 1 }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                _state.update { it.copy(errorMessage = failureMessage) }
            }
        }
    }

    private fun durationSecOf(workout: WorkoutEntity): Long {
        val end = workout.endedAt ?: workout.startedAt
        return ((end - workout.startedAt) / 1000L).coerceAtLeast(0L)
    }
}
