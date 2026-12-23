package com.evertrail.gymcoach.feature.progress

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.evertrail.gymcoach.data.ProgressData
import com.evertrail.gymcoach.data.ProgressRepository
import com.evertrail.gymcoach.data.SettingsRepository
import com.evertrail.gymcoach.data.UnitSystem
import com.evertrail.gymcoach.domain.LoggingMath
import com.evertrail.gymcoach.domain.ProgressMath
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.ZoneId

/**
 * Chartable per-exercise metrics. BEST_REPS is separate from
 * [ProgressMath.ExerciseMetric] because it also counts bodyweight sets,
 * which the weighted metrics deliberately omit.
 */
enum class ProgressMetric { E1RM, TOP_SET, VOLUME, BEST_REPS }

/** An exercise that has at least one counted (non-warmup) set, for the picker. */
data class ProgressExerciseOption(
    val id: String,
    val name: String,
    val completedSetCount: Int
)

data class ProgressUiState(
    val isLoading: Boolean = true,
    /** Exercises with completed sets, sorted by name. */
    val exercisesWithData: List<ProgressExerciseOption> = emptyList(),
    val selectedExerciseId: String? = null,
    val metric: ProgressMetric = ProgressMetric.E1RM,
    /** Display units from settings; all series values stay in kg. */
    val units: UnitSystem = UnitSystem.KG,
    /** Series for [selectedExerciseId] under [metric], oldest first. */
    val series: List<ProgressMath.SeriesPoint> = emptyList(),
    /** Current week (Monday start, local) sets per muscle vs 10–20 target. */
    val weeklyMuscles: List<ProgressMath.MuscleWeek> = emptyList(),
    val weekStartMillis: Long = 0L,
    /** Last 8 Monday-start weeks of training totals, zero-filled. */
    val weeklyTraining: List<ProgressMath.WeekBucket> = emptyList(),
    val streak: ProgressMath.StreakInfo? = null,
    val prs: List<ProgressMath.ExercisePrs> = emptyList(),
    val bodyweight: List<ProgressMath.SeriesPoint> = emptyList(),
    val formScores: List<ProgressMath.SeriesPoint> = emptyList(),
    val finishedWorkoutCount: Int = 0,
    val hasFinishedWorkouts: Boolean = false,
    /** True when there is anything to chart (workouts, bodyweight, or form). */
    val hasAnyData: Boolean = false,
    val errorMessage: String? = null
) {
    val selectedExercise: ProgressExerciseOption?
        get() = exercisesWithData.firstOrNull { it.id == selectedExerciseId }
}

/**
 * Progress tab (Batch 5): observes [ProgressRepository.data] and derives
 * every chart/table via [ProgressMath]. Only completed, non-deleted sets
 * count (same convention as LoggingMath). The default exercise is the one
 * with the most completed sets; an explicit user selection is kept while
 * that exercise still has data.
 */
class ProgressViewModel(
    private val repository: ProgressRepository,
    private val settingsRepository: SettingsRepository? = null
) : ViewModel() {

    private val _state = MutableStateFlow(ProgressUiState())
    val state: StateFlow<ProgressUiState> = _state.asStateFlow()

    private var latestData: ProgressData? = null
    private var selectedExerciseId: String? = null
    private var metric: ProgressMetric = ProgressMetric.E1RM
    /** True once the user picks a metric; until then a bodyweight-only
     *  exercise falls back to BEST_REPS instead of an empty e1RM chart. */
    private var metricExplicit: Boolean = false
    private var units: UnitSystem = UnitSystem.KG

    init {
        settingsRepository?.let { settings ->
            viewModelScope.launch {
                try {
                    settings.settings.collect { appSettings ->
                        units = appSettings.units
                        publish()
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    // Keep the last known units; progress data still loads.
                }
            }
        }
        viewModelScope.launch {
            try {
                repository.data.collect { data ->
                    latestData = data
                    publish()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                _state.update {
                    it.copy(
                        isLoading = false,
                        errorMessage = "Couldn't load your progress. " +
                            "Your logged workouts are still saved."
                    )
                }
            }
        }
    }

    fun selectExercise(id: String) {
        selectedExerciseId = id
        metricExplicit = false
        publish()
    }

    fun selectMetric(metric: ProgressMetric) {
        this.metric = metric
        metricExplicit = true
        publish()
    }

    private fun publish() {
        val data = latestData
        if (data == null) {
            _state.update {
                it.copy(selectedExerciseId = selectedExerciseId, metric = metric, units = units)
            }
            return
        }

        // Counted sets only: warmups must not put an exercise in the
        // picker, inflate its set count, or win the default selection.
        val completedSets = data.timedSets.filter {
            it.set.completedAt != null && it.set.deletedAt == null &&
                !LoggingMath.isWarmup(it.set)
        }

        val exercisesWithData = completedSets
            .groupBy { it.exercise.id }
            .map { (id, sets) ->
                ProgressExerciseOption(
                    id = id,
                    name = sets.first().exercise.name,
                    completedSetCount = sets.size
                )
            }
            .sortedWith(
                compareBy<ProgressExerciseOption> { it.name.lowercase() }
                    .thenBy { it.id }
            )

        if (exercisesWithData.none { it.id == selectedExerciseId }) {
            selectedExerciseId = exercisesWithData
                .sortedWith(
                    compareByDescending<ProgressExerciseOption> { it.completedSetCount }
                        .thenBy { it.name.lowercase() }
                        .thenBy { it.id }
                )
                .firstOrNull()?.id
        }
        val selectedId = selectedExerciseId

        val nowMillis = System.currentTimeMillis()
        val zoneId = ZoneId.systemDefault()
        val weekStartMillis = ProgressMath.weekStartMillisFor(nowMillis, zoneId)

        fun seriesFor(m: ProgressMetric): List<ProgressMath.SeriesPoint> =
            selectedId?.let { id ->
                when (m) {
                    ProgressMetric.E1RM -> ProgressMath.exerciseSeries(
                        completedSets, id, ProgressMath.ExerciseMetric.E1RM
                    )
                    ProgressMetric.TOP_SET -> ProgressMath.exerciseSeries(
                        completedSets, id, ProgressMath.ExerciseMetric.TOP_SET
                    )
                    ProgressMetric.VOLUME -> ProgressMath.exerciseSeries(
                        completedSets, id, ProgressMath.ExerciseMetric.VOLUME
                    )
                    ProgressMetric.BEST_REPS ->
                        ProgressMath.bestRepsSeries(completedSets, id)
                }
            }.orEmpty()
                .filter { it.value.isFinite() }
                .sortedBy { it.timestamp }

        var effectiveMetric = metric
        var series = seriesFor(metric)
        if (series.isEmpty() && !metricExplicit &&
            metric != ProgressMetric.BEST_REPS
        ) {
            val repsSeries = seriesFor(ProgressMetric.BEST_REPS)
            if (repsSeries.isNotEmpty()) {
                effectiveMetric = ProgressMetric.BEST_REPS
                series = repsSeries
            }
        }

        val weeklyMuscles = ProgressMath.weeklyMuscleSetsIncludingRecent(
            completedSets, weekStartMillis, zoneId = zoneId
        )

        val prs = ProgressMath.prBoard(completedSets)
            .filter { entry ->
                val records = entry.records
                records.heaviestKg != null || records.bestE1rmKg != null ||
                    records.bestVolumeSetKg != null ||
                    records.mostRepsAtWeight != null || records.bestReps != null
            }
            .sortedBy { it.exerciseName.lowercase() }

        val bodyweight = ProgressMath.bodyweightSeries(data.bodyMetrics)
            .filter { it.value.isFinite() }
            .sortedBy { it.timestamp }

        val formScores = ProgressMath.formScoreSeries(data.formAnalyses)
            .filter { it.value.isFinite() }
            .sortedBy { it.timestamp }

        val hasFinishedWorkouts = data.finishedWorkouts.isNotEmpty()

        _state.value = ProgressUiState(
            isLoading = false,
            exercisesWithData = exercisesWithData,
            selectedExerciseId = selectedId,
            metric = effectiveMetric,
            units = units,
            series = series,
            weeklyMuscles = weeklyMuscles,
            weekStartMillis = weekStartMillis,
            weeklyTraining = ProgressMath.weeklyTraining(
                sets = completedSets,
                finishedWorkoutStartedAt =
                    data.finishedWorkouts.map { it.startedAt },
                nowMillis = nowMillis,
                weeks = 8,
                zoneId = zoneId
            ),
            streak = ProgressMath.streakInfo(
                data.finishedWorkouts.map { it.startedAt },
                nowMillis,
                zoneId
            ),
            prs = prs,
            bodyweight = bodyweight,
            formScores = formScores,
            finishedWorkoutCount = data.finishedWorkouts.size,
            hasFinishedWorkouts = hasFinishedWorkouts,
            hasAnyData = hasFinishedWorkouts ||
                bodyweight.isNotEmpty() || formScores.isNotEmpty(),
            errorMessage = null
        )
    }

    companion object {
        fun factory(context: Context): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    require(modelClass.isAssignableFrom(ProgressViewModel::class.java)) {
                        "Unknown ViewModel class: ${modelClass.name}"
                    }
                    return ProgressViewModel(
                        ProgressRepository.create(context.applicationContext),
                        SettingsRepository(context.applicationContext)
                    ) as T
                }
            }
    }
}
