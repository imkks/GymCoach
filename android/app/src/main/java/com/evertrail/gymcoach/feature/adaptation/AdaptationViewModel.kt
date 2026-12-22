package com.evertrail.gymcoach.feature.adaptation

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.evertrail.gymcoach.data.ExerciseEntity
import com.evertrail.gymcoach.data.FormAnalysisEntity
import com.evertrail.gymcoach.data.GymCoachDatabase
import com.evertrail.gymcoach.data.ProgressData
import com.evertrail.gymcoach.data.ProgressRepository
import com.evertrail.gymcoach.data.RoutineEntity
import com.evertrail.gymcoach.data.RoutineExerciseDao
import com.evertrail.gymcoach.data.SettingsRepository
import com.evertrail.gymcoach.domain.AdaptationEngine
import com.evertrail.gymcoach.domain.FormSignal
import com.evertrail.gymcoach.domain.NextTarget
import com.evertrail.gymcoach.domain.ProgressMath
import com.evertrail.gymcoach.domain.SessionPerformance
import com.evertrail.gymcoach.domain.SetPerformance
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/**
 * Batch 7 adaptation: next-session targets for the suggested routine,
 * computed by the pure [AdaptationEngine] over logged history.
 *
 * Mirrors TodayViewModel's shape: one observable [ProgressRepository] flow
 * in, StateFlows out, factory(context) for the coordinator. Routine
 * exercises are not part of [ProgressData], so they are read through
 * [RoutineExerciseDao] for whichever routine is currently suggested (the
 * same least-recently-used suggestion Today shows, via
 * [ProgressMath.suggestedRoutineId]).
 *
 * Readiness is an input, not owned here: the coordinator forwards the
 * readiness score (Batch 7 readiness feature) through [setReadinessScore];
 * null = unknown, which the engine treats as "never blocks progression".
 *
 * Deload state lives in settings (persisted, survives restart). Starting a
 * deload stamps an end time one week out; an expired stamp reads as
 * inactive even if nobody flipped the flag back off.
 */
class AdaptationViewModel(
    private val repository: ProgressRepository,
    private val routineExerciseDao: RoutineExerciseDao,
    private val settingsRepository: SettingsRepository
) : ViewModel() {

    private val _targets = MutableStateFlow<List<NextTarget>>(emptyList())
    /** Targets for the suggested routine's exercises, in routine order. */
    val targets: StateFlow<List<NextTarget>> = _targets.asStateFlow()

    private val _targetsByExerciseId =
        MutableStateFlow<Map<String, NextTarget>>(emptyMap())
    /**
     * Same targets keyed by exercise id, for routine auto-fill integration
     * (prefilling set weight/reps when a workout starts from the routine).
     */
    val targetsByExerciseId: StateFlow<Map<String, NextTarget>> =
        _targetsByExerciseId.asStateFlow()

    private val _suggestedRoutine = MutableStateFlow<RoutineEntity?>(null)
    /** The routine [targets] were computed for, if any. */
    val suggestedRoutine: StateFlow<RoutineEntity?> = _suggestedRoutine.asStateFlow()

    private val _deloadActive = MutableStateFlow(false)
    /** Effective deload state: stored flag on and end time not yet passed. */
    val deloadActive: StateFlow<Boolean> = _deloadActive.asStateFlow()

    private val _isLoading = MutableStateFlow(true)
    val isLoading: StateFlow<Boolean> = _isLoading.asStateFlow()

    private val readinessScore = MutableStateFlow<Int?>(null)

    init {
        viewModelScope.launch {
            try {
                combine(
                    repository.data,
                    settingsRepository.settings,
                    readinessScore
                ) { data, settings, readiness ->
                    Triple(data, settings, readiness)
                }.collect { (data, settings, readiness) ->
                    val deloadUntil = settings.deloadUntilMillis
                    val deload = settings.deloadActive &&
                        (deloadUntil == null ||
                            deloadUntil > System.currentTimeMillis())
                    _deloadActive.value = deload
                    recompute(data, readiness, deload)
                    _isLoading.value = false
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Keep whatever targets we already have rather than spinning
                // forever; Today still works without adaptation targets.
                _isLoading.value = false
            }
        }
    }

    /** Forward the current readiness score (0..100), or null if unknown. */
    fun setReadinessScore(score: Int?) {
        readinessScore.value = score?.coerceIn(0, 100)
    }

    /**
     * Start a one-week deload if none is running, otherwise end the current
     * one early. Persisted via a transform on the stored settings so it
     * cannot clobber unrelated keys.
     */
    fun toggleDeload() {
        setDeload(!_deloadActive.value)
    }

    fun setDeload(active: Boolean) {
        viewModelScope.launch {
            try {
                settingsRepository.update { settings ->
                    if (active) {
                        settings.copy(
                            deloadActive = true,
                            deloadUntilMillis =
                                System.currentTimeMillis() + DELOAD_DURATION_MILLIS
                        )
                    } else {
                        settings.copy(deloadActive = false, deloadUntilMillis = null)
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Settings write failed; the settings flow remains the
                // source of truth and the UI keeps showing the old state.
            }
        }
    }

    private suspend fun recompute(
        data: ProgressData,
        readiness: Int?,
        deload: Boolean
    ) {
        val liveRoutines = data.routines.filter { it.deletedAt == null }
        val suggestedId = ProgressMath.suggestedRoutineId(
            liveRoutines,
            data.finishedWorkouts
        )
        val suggested = liveRoutines.firstOrNull { it.id == suggestedId }
        _suggestedRoutine.value = suggested
        if (suggested == null) {
            publish(emptyList())
            return
        }

        val exerciseById: Map<String, ExerciseEntity> = data.exercises
            .filter { it.deletedAt == null }
            .associateBy { it.id }
        val historyByExerciseId = buildHistory(data)
        val formByExerciseId = buildFormSignals(data)

        val targets = routineExerciseDao.getForRoutine(suggested.id)
            .mapNotNull { routineExercise ->
                val exercise = exerciseById[routineExercise.exerciseId]
                    ?: return@mapNotNull null
                // The engine prescribes load/reps; time- and distance-logged
                // work has no rep target to adapt, so it is omitted rather
                // than shown a meaningless HOLD.
                if (exercise.loggingType != "weight_reps" &&
                    exercise.loggingType != "reps"
                ) {
                    return@mapNotNull null
                }
                val repsMin = routineExercise.targetRepsMin
                    ?: routineExercise.targetRepsMax?.let { (it - 4).coerceAtLeast(1) }
                    ?: DEFAULT_REPS_MIN
                val repsMax = routineExercise.targetRepsMax
                    ?: (repsMin + 4)
                AdaptationEngine.nextTarget(
                    exerciseId = exercise.id,
                    exerciseName = exercise.name,
                    incrementKg = exercise.incrementKg,
                    targetSets = routineExercise.targetSets,
                    repsMin = repsMin,
                    repsMax = repsMax,
                    history = historyByExerciseId[exercise.id].orEmpty(),
                    form = formByExerciseId[exercise.id] ?: FormSignal(),
                    readinessScore = readiness,
                    deloadActive = deload
                )
            }
        publish(targets)
    }

    private fun publish(targets: List<NextTarget>) {
        _targets.value = targets
        _targetsByExerciseId.value = targets.associateBy { it.exerciseId }
    }

    /**
     * Per-exercise session history from finished workouts only. Sets must be
     * completed and non-warmup ("working" / "drop" / "failure" — the set
     * types the engine counts). Capped at the most recent
     * [MAX_HISTORY_SESSIONS] sessions per exercise: enough for the engine's
     * stall detection (3 recent + prior best) without unbounded growth.
     */
    private fun buildHistory(
        data: ProgressData
    ): Map<String, List<SessionPerformance>> {
        val finishedStartedAt: Map<String, Long> =
            data.finishedWorkouts.associate { it.id to it.startedAt }
        val workoutExerciseById = data.workoutExercises
            .filter { it.deletedAt == null }
            .associateBy { it.id }

        // exerciseId -> workoutId -> sets
        val sessionsByExercise =
            mutableMapOf<String, MutableMap<String, MutableList<SetPerformance>>>()
        for (set in data.sets) {
            if (set.deletedAt != null || set.completedAt == null) continue
            if (set.setType.trim().lowercase() !in COUNTED_SET_TYPES) continue
            if ((set.reps ?: 0) <= 0) continue
            val workoutExercise = workoutExerciseById[set.workoutExerciseId] ?: continue
            if (workoutExercise.workoutId !in finishedStartedAt) continue
            sessionsByExercise
                .getOrPut(workoutExercise.exerciseId) { mutableMapOf() }
                .getOrPut(workoutExercise.workoutId) { mutableListOf() }
                .add(
                    SetPerformance(
                        weightKg = set.weightKg,
                        reps = set.reps,
                        rpe = set.rpe,
                        setType = set.setType
                    )
                )
        }

        return sessionsByExercise.mapValues { (_, sessionsByWorkout) ->
            sessionsByWorkout.entries
                .map { (workoutId, sets) ->
                    SessionPerformance(
                        dateMillis = finishedStartedAt.getValue(workoutId),
                        sets = sets
                    )
                }
                .sortedByDescending { it.dateMillis }
                .take(MAX_HISTORY_SESSIONS)
        }
    }

    /**
     * Per-exercise form signal from persisted analyses. An analysis matches
     * an exercise by exerciseId, or — for analyses saved before the
     * form↔log link — by trainer preset key. latestScore is the most recent
     * analysis's score (null when that check produced none); the recurring
     * fault is the most frequent topFault across the last
     * [FORM_SIGNAL_WINDOW] checks, with its occurrence count (the engine
     * decides what count gates progression).
     */
    private fun buildFormSignals(data: ProgressData): Map<String, FormSignal> {
        val analyses = data.formAnalyses.filter { it.deletedAt == null }
        if (analyses.isEmpty()) return emptyMap()

        val byExerciseId = analyses
            .filter { it.exerciseId != null }
            .groupBy { it.exerciseId!! }
        val unlinkedByPresetKey = analyses
            .filter { it.exerciseId == null }
            .groupBy { it.exerciseKey }

        return data.exercises
            .filter { it.deletedAt == null }
            .mapNotNull { exercise ->
                val matched = (byExerciseId[exercise.id].orEmpty() +
                    exercise.formPresetKey
                        ?.let { unlinkedByPresetKey[it].orEmpty() }
                        .orEmpty())
                    .sortedByDescending { it.createdAt }
                if (matched.isEmpty()) return@mapNotNull null
                exercise.id to matched.toFormSignal()
            }
            .toMap()
    }

    private fun List<FormAnalysisEntity>.toFormSignal(): FormSignal {
        val recent = take(FORM_SIGNAL_WINDOW)
        val faultCounts = recent
            .mapNotNull { it.topFault?.trim()?.takeIf { fault -> fault.isNotEmpty() } }
            .groupingBy { it }
            .eachCount()
        val recurring = faultCounts.maxByOrNull { it.value }
        return FormSignal(
            latestScore = first().score,
            recurringFault = recurring?.key,
            faultOccurrences = recurring?.value ?: 0
        )
    }

    companion object {
        private const val DEFAULT_REPS_MIN = 8
        private const val MAX_HISTORY_SESSIONS = 12
        private const val FORM_SIGNAL_WINDOW = 10
        private const val DELOAD_DURATION_MILLIS = 7L * 24L * 60L * 60L * 1000L
        private val COUNTED_SET_TYPES = setOf("working", "drop", "failure")

        fun factory(context: Context): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    require(modelClass.isAssignableFrom(AdaptationViewModel::class.java)) {
                        "Unknown ViewModel class: ${modelClass.name}"
                    }
                    val appContext = context.applicationContext
                    return AdaptationViewModel(
                        repository = ProgressRepository.create(appContext),
                        routineExerciseDao =
                            GymCoachDatabase.get(appContext).routineExerciseDao(),
                        settingsRepository = SettingsRepository(appContext)
                    ) as T
                }
            }
    }
}
