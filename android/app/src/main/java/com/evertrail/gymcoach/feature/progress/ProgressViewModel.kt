package com.evertrail.gymcoach.feature.progress

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.evertrail.gymcoach.data.ProgressData
import com.evertrail.gymcoach.data.ProgressRepository
import com.evertrail.gymcoach.domain.ProgressMath
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.DayOfWeek
import java.time.Instant
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters

/** An exercise that has at least one completed set, for the picker. */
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
    val metric: ProgressMath.ExerciseMetric = ProgressMath.ExerciseMetric.E1RM,
    /** Series for [selectedExerciseId] under [metric], oldest first. */
    val series: List<ProgressMath.SeriesPoint> = emptyList(),
    /** Current week (Monday start, local) sets per muscle vs 10–20 target. */
    val weeklyMuscles: List<ProgressMath.MuscleWeek> = emptyList(),
    val weekStartMillis: Long = 0L,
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
    private val repository: ProgressRepository
) : ViewModel() {

    private val _state = MutableStateFlow(ProgressUiState())
    val state: StateFlow<ProgressUiState> = _state.asStateFlow()

    private var latestData: ProgressData? = null
    private var selectedExerciseId: String? = null
    private var metric: ProgressMath.ExerciseMetric = ProgressMath.ExerciseMetric.E1RM

    init {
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
        publish()
    }

    fun selectMetric(metric: ProgressMath.ExerciseMetric) {
        this.metric = metric
        publish()
    }

    private fun publish() {
        val data = latestData
        if (data == null) {
            _state.update {
                it.copy(selectedExerciseId = selectedExerciseId, metric = metric)
            }
            return
        }

        val completedSets = data.timedSets.filter {
            it.set.completedAt != null && it.set.deletedAt == null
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
        val weekStartMillis = currentWeekStartMillis(nowMillis, zoneId)

        val series = selectedId
            ?.let { ProgressMath.exerciseSeries(completedSets, it, metric) }
            .orEmpty()
            .filter { it.value.isFinite() }
            .sortedBy { it.timestamp }

        val weeklyMuscles = ProgressMath
            .weeklyMuscleSets(completedSets, weekStartMillis)
            .sortedWith(
                compareByDescending<ProgressMath.MuscleWeek> { it.sets }
                    .thenBy { it.muscle.lowercase() }
            )

        val prs = ProgressMath.prList(completedSets)
            .filter { entry ->
                val records = entry.records
                records.heaviestKg != null || records.bestE1rmKg != null ||
                    records.bestVolumeSetKg != null || records.mostRepsAtWeight != null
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
            metric = metric,
            series = series,
            weeklyMuscles = weeklyMuscles,
            weekStartMillis = weekStartMillis,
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
                        ProgressRepository.create(context.applicationContext)
                    ) as T
                }
            }
    }
}

/** Epoch millis of Monday 00:00 local time for the week containing [nowMillis]. */
private fun currentWeekStartMillis(nowMillis: Long, zoneId: ZoneId): Long =
    Instant.ofEpochMilli(nowMillis)
        .atZone(zoneId)
        .toLocalDate()
        .with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        .atStartOfDay(zoneId)
        .toInstant()
        .toEpochMilli()
